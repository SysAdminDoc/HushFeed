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
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Notification log (#814): what TikTok tells you about, kept on this phone only.
 *
 * <p>With the switch on, the time, title and text go into a file in TikTok's private files, so a
 * like or a follow request that's taken back is still listed after TikTok drops it. Entries come
 * from four places, since TikTok shows most of them only once and somewhere else each time:</p>
 * <ul>
 * <li>{@link #received}: each push as it arrives, before TikTok shows it, turns it into an in-app
 * alert or holds it back. That covers pushes that never reach the drawer (notifications off in
 * Android, new follower notifications hidden).</li>
 * <li>{@link #alerted}: each alert the open app takes in, over its own connection or its poll.</li>
 * <li>{@link #listed}: each page of the Inbox's Activity list, which is where something that
 * happened while the phone was offline first turns up.</li>
 * <li>{@link #posted}: each notification TikTok posts ({@link SuggestedVideoPushBlock#notify}),
 * for the ones it makes up itself.</li>
 * </ul>
 * <p>The same words from two of them within {@link #REPEAT_MS} are kept once, and an Activity row
 * is kept once by its id. Nothing is fetched and nothing leaves the phone, so something sent and
 * taken back before TikTok's server ever told this phone isn't here. Ongoing notifications
 * (uploads, LIVE, media controls) and group summaries are left out.</p>
 *
 * <p>TikTok's push process and its main one both post, so each entry is appended as one line
 * rather than rewriting a shared file, and the file is cut back to the newest {@link #MAX_ENTRIES}
 * once it grows past {@link #TRIM_BYTES}.</p>
 */
public final class NotificationLog {
    static final String FILE_NAME = "hushfeed_notification_log.jsonl";
    /** A line with only this holds a time: Activity rows from it or before aren't added again. */
    private static final String SINCE = "since";
    /** On an entry, when TikTok took its notification back. */
    private static final String GONE = "gone";
    /** The most entries kept after a trim; the oldest go first. */
    static final int MAX_ENTRIES = 300;
    /** The entries the log shows, newest first. */
    static final int SHOWN_ENTRIES = 200;
    /** Past this size the file is cut back to {@link #MAX_ENTRIES}. */
    static final long TRIM_BYTES = 256 * 1024;
    static final int MAX_TITLE = 200, MAX_TEXT = 600;
    /** The same notification posted again this soon, as TikTok does when it updates one, is kept once. */
    static final long REPEAT_MS = 2 * 60 * 1000;

    private static final int MAX_RECENT = 32, MAX_PUSH = 64 * 1024;

    private static final Object LOCK = new Object();
    /** The words kept lately and when, so one event told twice is one entry. */
    private static final Map<String, Long> RECENT = new LinkedHashMap<>();

    private NotificationLog() {
    }

    /** From the notify stand-in, for a notification TikTok is about to post. Never throws. */
    public static void posted(@Nullable Notification notification) {
        try {
            if (notification == null || !on()) return;
            if ((notification.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE
                    | Notification.FLAG_GROUP_SUMMARY)) != 0) return;
            Bundle extras = notification.extras;
            if (extras == null || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return;
            String title = clip(extras.getCharSequence(Notification.EXTRA_TITLE), MAX_TITLE);
            CharSequence big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
            String text = clip(big != null ? big : extras.getCharSequence(Notification.EXTRA_TEXT), MAX_TEXT);
            if (title.isEmpty() && text.isEmpty()) return;
            Context context = Utils.getContext();
            if (context != null) keep(context, System.currentTimeMillis(), title, text, 0);
        } catch (Throwable error) {
            Logger.printException(() -> "Notification log: could not keep a notification", error);
        }
    }

    private static boolean on() {
        return SettingsStatus.notificationControlsEnabled && Settings.NOTIFICATION_LOG.get();
    }

    /** From TikTok's push handler, with the push's own JSON. Never throws. */
    public static void received(@Nullable String push) {
        try {
            if (push == null || push.length() > MAX_PUSH || !on()) return;
            // A push about a video TikTok picked carries its channel's id somewhere in its JSON.
            if (push.contains(SuggestedVideoPushBlock.SUGGESTED_VIDEO_CHANNEL)
                    && SuggestedVideoPushBlock.isOn()) return;
            JSONObject json = new JSONObject(push);
            Context context = Utils.getContext();
            // TikTok takes a notification back with a second push that names the first one's id.
            long takenBack = json.optLong("revoke_id");
            if (takenBack > 0) {
                if (context != null) takeBack(context, takenBack, System.currentTimeMillis());
                return;
            }
            String title = clip(json.optString("title", ""), MAX_TITLE), text = clip(json.optString("text", ""), MAX_TEXT);
            if (context == null || (title.isEmpty() && text.isEmpty())) return;
            keep(context, System.currentTimeMillis(), title, text, json.optLong("id"));
        } catch (JSONException notOurs) {
            Logger.printDebug(() -> "Notification log: a push that isn't JSON");
        } catch (Throwable error) {
            Logger.printException(() -> "Notification log: could not keep a push", error);
        }
    }

    /** From TikTok's in-app alert model, as the open app takes one in. Never throws. */
    public static void alerted(@Nullable Object alert) {
        try {
            if (alert == null || !on()) return;
            Object template = Reflect.property(alert, "getUiTemplate", "uiTemplate");
            Object styled = Reflect.readField(template, "contentChar");
            Object content = styled instanceof CharSequence && ((CharSequence) styled).length() > 0
                    ? styled : Reflect.readField(template, "content");
            Object title = Reflect.readField(template, "title");
            String shownTitle = clip(title instanceof CharSequence ? (CharSequence) title : null, MAX_TITLE);
            String shownText = clip(content instanceof CharSequence ? (CharSequence) content : null, MAX_TEXT);
            Context context = Utils.getContext();
            if (context == null || (shownTitle.isEmpty() && shownText.isEmpty())) return;
            keep(context, System.currentTimeMillis(), shownTitle, shownText, 0);
        } catch (Throwable error) {
            Logger.printException(() -> "Notification log: could not keep an in-app alert", error);
        }
    }

    /**
     * From the Activity list's page handler, with the response TikTok parsed. The words are read
     * here, before the list changes hands, and written on a background thread. Never throws.
     */
    public static void listed(@Nullable Object response) {
        try {
            if (response == null || !on()) return;
            Context context = Utils.getContext();
            Object lists = Reflect.readField(response, "notices");
            if (context == null || !(lists instanceof List)) return;
            List<Entry> rows = new ArrayList<>();
            for (Object list : new ArrayList<>((List<?>) lists)) {
                Object items = Reflect.readField(list, "items");
                if (!(items instanceof List)) continue;
                for (Object notice : new ArrayList<>((List<?>) items)) {
                    Entry row = row(notice);
                    if (row != null) rows.add(row);
                }
            }
            if (!rows.isEmpty()) Utils.runOnBackgroundThread(() -> keepRows(context, rows));
        } catch (Throwable error) {
            Logger.printException(() -> "Notification log: could not read the Activity list", error);
        }
    }

    /** One Activity row: its id, when it happened, who and what. Null when it says none of that. */
    @Nullable
    static Entry row(Object notice) {
        Object id = Reflect.readField(notice, "nid");
        Object seconds = Reflect.readField(notice, "createTime");
        if (id == null || id.toString().isEmpty() || !(seconds instanceof Long) || (Long) seconds <= 0) return null;
        String who = clip(InboxQueryText.people(notice), MAX_TITLE);
        String what = clip(InboxQueryText.words(notice), MAX_TEXT);
        return who.isEmpty() && what.isEmpty() ? null : new Entry(id.toString(), (Long) seconds * 1000, who, what);
    }

    static final class Entry {
        final String id;
        final long when;
        final String title, text;

        Entry(String id, long when, String title, String text) {
            this.id = id;
            this.when = when;
            this.title = title;
            this.text = text;
        }
    }

    /** Adds the rows the log doesn't have yet, oldest first, leaving out any from before a clear or a trim. */
    static void keepRows(Context context, List<Entry> rows) {
        synchronized (LOCK) {
            try {
                Set<String> known = new HashSet<>();
                long since = 0;
                for (JSONObject entry : lines(context)) {
                    since = Math.max(since, entry.optLong(SINCE));
                    String id = entry.optString("id", "");
                    if (!id.isEmpty()) known.add(id);
                }
                List<Entry> fresh = new ArrayList<>();
                for (Entry row : rows) if (row.when > since && known.add(row.id)) fresh.add(row);
                Collections.sort(fresh, (a, b) -> Long.compare(a.when, b.when));
                for (Entry row : fresh) {
                    append(context, new JSONObject().put("t", row.when).put("title", row.title)
                            .put("text", row.text).put("id", row.id));
                }
            } catch (IOException | JSONException failure) {
                Logger.printException(() -> "Notification log: could not keep the Activity list", failure);
            }
        }
    }

    /** @param push the push's own id, which a push that takes it back names, or 0 for none */
    static void keep(Context context, long when, String title, String text, long push) throws IOException, JSONException {
        // A push and the notification built from it can carry different titles for the same words.
        String key = text.isEmpty() ? title : text;
        synchronized (LOCK) {
            Long last = RECENT.get(key);
            if (last != null && when - last >= 0 && when - last < REPEAT_MS) return;
            JSONObject entry = new JSONObject().put("t", when).put("title", title).put("text", text);
            if (push > 0) entry.put("push", push);
            append(context, entry);
            RECENT.remove(key);
            RECENT.put(key, when);
            if (RECENT.size() > MAX_RECENT) RECENT.remove(RECENT.keySet().iterator().next());
        }
    }

    /** Notes on the entry a push made that TikTok has taken it back since. */
    private static void takeBack(Context context, long push, long when) throws IOException, JSONException {
        synchronized (LOCK) {
            List<JSONObject> lines = lines(context);
            boolean found = false;
            for (JSONObject entry : lines) {
                if (entry.optLong("push") != push || entry.has(GONE)) continue;
                entry.put(GONE, when);
                found = true;
            }
            if (found) write(file(context), lines);
        }
    }

    private static void append(Context context, JSONObject entry) throws IOException {
        File file = file(context);
        // A line a crash cut short gets its own end, so this entry isn't lost with it.
        String start = endsMidLine(file) ? "\n" : "";
        try (OutputStream out = new FileOutputStream(file, true)) {
            out.write((start + entry + "\n").getBytes(StandardCharsets.UTF_8));
        }
        if (file.length() > TRIM_BYTES) trim(context, file);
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

    /** Empties the log. The time stays behind, so the Activity list doesn't fill it again with the same rows. */
    public static void clear(Context context) {
        synchronized (LOCK) {
            RECENT.clear();
            File file = file(context);
            if (!file.exists()) return;
            try (OutputStream out = new FileOutputStream(file)) {
                out.write((since(System.currentTimeMillis()) + "\n").getBytes(StandardCharsets.UTF_8));
            } catch (IOException failure) {
                Logger.printException(() -> "Notification log: could not clear the log", failure);
            }
        }
    }

    private static JSONObject since(long when) {
        try {
            return new JSONObject().put(SINCE, when);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The log as text, newest first: the time, then the title and text of each notification. */
    public static String text(Context context) {
        List<JSONObject> entries = read(context);
        // An Activity row carries the time it happened, which can be before entries already here.
        Collections.sort(entries, (a, b) -> Long.compare(a.optLong("t"), b.optLong("t")));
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
            long gone = entry.optLong(GONE);
            if (gone > 0) out.append('\n').append(L10n.f(context, "Taken back at %1$s", format.format(new Date(gone))));
        }
        return out.toString();
    }

    /** Every entry, in the order they were kept. A damaged line is skipped. */
    static List<JSONObject> read(Context context) {
        List<JSONObject> entries = lines(context);
        for (Iterator<JSONObject> each = entries.iterator(); each.hasNext(); ) if (each.next().has(SINCE)) each.remove();
        return entries;
    }

    private static List<JSONObject> lines(Context context) {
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
        // Rows this old were in the log already, so the Activity list can't bring them back.
        long since = 0;
        for (JSONObject entry : lines(context)) since = Math.max(since, entry.optLong(SINCE));
        for (JSONObject entry : entries.subList(0, from)) if (entry.has("id")) since = Math.max(since, entry.optLong("t"));
        List<JSONObject> kept = new ArrayList<>();
        if (since > 0) kept.add(since(since));
        kept.addAll(entries.subList(from, entries.size()));
        write(file, kept);
    }

    private static void write(File file, List<JSONObject> lines) throws IOException {
        File temp = new File(file.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            for (JSONObject line : lines) out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        }
        if (!temp.renameTo(file) && !(file.delete() && temp.renameTo(file))) {
            if (!temp.delete()) temp.deleteOnExit();
            throw new IOException("Could not rewrite the notification log");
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
