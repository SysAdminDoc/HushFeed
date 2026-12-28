/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.app.Notification;
import android.content.Context;
import android.os.Bundle;

import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Notification log (#814): the notifications TikTok shows, kept on this phone only.
 *
 * <p>Every notification TikTok posts goes through {@link SuggestedVideoPushBlock#notify}. With the
 * switch on, its time, title and text go into a file in TikTok's private files, so a like or a
 * follow request that's taken back is still listed after TikTok takes its notification away.
 * Nothing is fetched and nothing leaves the phone: only what TikTok itself posted is seen, so a
 * push TikTok never shows (its notifications turned off in Android or in TikTok) isn't here.
 * Ongoing notifications (uploads, LIVE, media controls) and group summaries are left out.</p>
 *
 * <p>TikTok's push process and its main one both post, so each entry is appended as one line
 * rather than rewriting a shared file, and the file is cut back to the newest {@link #MAX_ENTRIES}
 * once it grows past {@link #TRIM_BYTES}.</p>
 */
public final class NotificationLog {
    static final String FILE_NAME = "hushfeed_notification_log.jsonl";
    /** The most entries kept after a trim; the oldest go first. */
    static final int MAX_ENTRIES = 300;
    /** The entries the log shows, newest first. */
    static final int SHOWN_ENTRIES = 100;
    /** Past this size the file is cut back to {@link #MAX_ENTRIES}. */
    static final long TRIM_BYTES = 256 * 1024;
    static final int MAX_TITLE = 200, MAX_TEXT = 600;
    /** The same notification posted again this soon, as TikTok does when it updates one, is kept once. */
    static final long REPEAT_MS = 2 * 60 * 1000;

    private static final Object LOCK = new Object();
    private static String lastKey;
    private static long lastAt;

    private NotificationLog() {
    }

    /** From the notify stand-in, for a notification TikTok is about to post. Never throws. */
    public static void posted(@Nullable Notification notification) {
        try {
            if (notification == null || !SettingsStatus.notificationControlsEnabled || !Settings.NOTIFICATION_LOG.get()) return;
            if ((notification.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE
                    | Notification.FLAG_GROUP_SUMMARY)) != 0) return;
            Bundle extras = notification.extras;
            if (extras == null || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return;
            String title = clip(extras.getCharSequence(Notification.EXTRA_TITLE), MAX_TITLE);
            CharSequence big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
            String text = clip(big != null ? big : extras.getCharSequence(Notification.EXTRA_TEXT), MAX_TEXT);
            if (title.isEmpty() && text.isEmpty()) return;
            Context context = Utils.getContext();
            if (context != null) keep(context, System.currentTimeMillis(), title, text);
        } catch (Throwable error) {
            Logger.printException(() -> "Notification log: could not keep a notification", error);
        }
    }

    static void keep(Context context, long when, String title, String text) throws IOException, JSONException {
        String key = title + "\n" + text;
        synchronized (LOCK) {
            if (key.equals(lastKey) && when - lastAt >= 0 && when - lastAt < REPEAT_MS) return;
            File file = file(context);
            String line = new JSONObject().put("t", when).put("title", title).put("text", text).toString();
            // A line a crash cut short gets its own end, so this entry isn't lost with it.
            String start = endsMidLine(file) ? "\n" : "";
            try (OutputStream out = new FileOutputStream(file, true)) {
                out.write((start + line + "\n").getBytes(StandardCharsets.UTF_8));
            }
            lastKey = key;
            lastAt = when;
            if (file.length() > TRIM_BYTES) trim(context, file);
        }
    }

    private static boolean endsMidLine(File file) {
        if (file.length() == 0) return false;
        try (RandomAccessFile reader = new RandomAccessFile(file, "r")) {
            reader.seek(reader.length() - 1);
            return reader.read() != '\n';
        } catch (IOException unreadable) {
            return false;
        }
    }

    static File file(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }

    public static boolean isEmpty(Context context) {
        return read(context).isEmpty();
    }

    /** Deletes the log. */
    public static void clear(Context context) {
        synchronized (LOCK) {
            File file = file(context);
            if (file.exists() && !file.delete()) Logger.printInfo(() -> "Notification log: could not delete the log");
            lastKey = null;
        }
    }

    /** The log as text, newest first: the time, then the title and text of each notification. */
    public static String text(Context context) {
        List<JSONObject> entries = read(context);
        DateFormat format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        StringBuilder out = new StringBuilder();
        for (int index = entries.size() - 1, shown = 0; index >= 0 && shown < SHOWN_ENTRIES; index--, shown++) {
            JSONObject entry = entries.get(index);
            if (out.length() > 0) out.append("\n\n");
            out.append(format.format(new Date(entry.optLong("t"))));
            String title = entry.optString("title", "");
            String text = entry.optString("text", "");
            if (!title.isEmpty()) out.append('\n').append(title);
            if (!text.isEmpty()) out.append('\n').append(text);
        }
        return out.toString();
    }

    /** Every readable entry, oldest first. A damaged line is skipped. */
    static List<JSONObject> read(Context context) {
        List<JSONObject> entries = new ArrayList<>();
        File file = file(context);
        if (!file.isFile()) return entries;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.isEmpty()) continue;
                try {
                    entries.add(new JSONObject(line));
                } catch (JSONException damaged) {
                    // A line cut short by a crash mid-write. The rest still reads.
                }
            }
        } catch (IOException failure) {
            Logger.printException(() -> "Notification log: could not read the log", failure);
        }
        return entries;
    }

    private static void trim(Context context, File file) throws IOException {
        List<JSONObject> entries = read(context);
        int from = Math.max(0, entries.size() - MAX_ENTRIES);
        File temp = new File(file.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            for (int index = from; index < entries.size(); index++) {
                out.write((entries.get(index).toString() + "\n").getBytes(StandardCharsets.UTF_8));
            }
        }
        if (!temp.renameTo(file) && !(file.delete() && temp.renameTo(file))) {
            if (!temp.delete()) temp.deleteOnExit();
            throw new IOException("Could not trim the notification log");
        }
    }

    private static String clip(@Nullable CharSequence value, int limit) {
        if (value == null) return "";
        String text = value.toString().trim();
        if (text.length() <= limit) return text;
        // Never half an emoji.
        int end = Character.isHighSurrogate(text.charAt(limit - 1)) ? limit - 1 : limit;
        return text.substring(0, end) + (char) 0x2026;
    }
}
