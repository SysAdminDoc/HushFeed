/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class StreakContacts {
    private StreakContacts() {}

    static final class Friend {
        final String handle;
        final String name;
        final long updated;
        /** The days of the streak this chat has going, or 0 when it has none. */
        final int streak;

        Friend(String handle, String name, long updated) {
            this(handle, name, updated, 0);
        }

        Friend(String handle, String name, long updated, int streak) {
            this.handle = handle;
            this.name = name;
            this.updated = updated;
            this.streak = streak;
        }
    }

    /** Only chat timestamps for this process, keyed by both accounts. No message content. */
    private static final Map<String, Long> RECENT = new LinkedHashMap<String, Long>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > 1000;
        }
    };

    static void seen(String self, String conversationId, Object conversation) {
        String peer = StreakMessenger.peerOf(self, conversationId);
        if (peer.isEmpty()) return;
        Object time = Reflect.invoke(conversation, "getUpdatedTime");
        if (!(time instanceof Long) || (Long) time <= 0) return;
        synchronized (RECENT) {
            String key = self + ":" + peer;
            Long previous = RECENT.get(key);
            if (previous == null || previous < (Long) time) RECENT.put(key, (Long) time);
        }
    }

    /**
     * Read only the active account's existing IM contacts. The Inbox supplies recency, and the
     * streaks TikTok already keeps in the same file put the chats with one first (#804).
     */
    static List<Friend> friends(Context context, String self) {
        return friends(context, self, System.currentTimeMillis() / 1000);
    }

    static List<Friend> friends(Context context, String self, long nowSeconds) {
        if (self == null || !self.matches("[0-9]+")) return Collections.emptyList();
        File file = context.getDatabasePath("db_im_contact-" + self);
        if (!file.isFile()) return Collections.emptyList();
        Map<String, Long> recent;
        synchronized (RECENT) {
            recent = new HashMap<>(RECENT);
        }
        Map<String, Friend> byHandle = new LinkedHashMap<>();
        try (SQLiteDatabase db = ImContacts.openReadOnly(file);
             Cursor rows = db.rawQuery("SELECT UID, NICK_NAME, UNIQUE_ID FROM IM_USER_BASE_INFO", null)) {
            Map<String, Integer> streaks = streaks(db, self, nowSeconds);
            while (rows.moveToNext()) {
                String uid = rows.getString(0);
                String handle = rows.getString(2);
                if (uid == null || uid.isEmpty() || uid.equals(self) || handle == null
                        || handle.isEmpty() || !StreakMessenger.handleOf(handle).equals(handle)) continue;
                handle = handle.toLowerCase(Locale.ROOT);
                if (StreakMessenger.isGroupKey(StreakMessenger.keyOf(handle))) continue;
                String name = rows.getString(1);
                Long when = recent.get(self + ":" + uid);
                Integer days = streaks.get(uid);
                byHandle.put(handle, new Friend(handle, name == null || name.isEmpty() ? handle : name,
                        when == null ? 0 : when, days == null ? 0 : days));
            }
        } catch (RuntimeException failure) {
            Logger.printInfo(() -> "Could not load streak contacts", failure);
            return Collections.emptyList();
        }
        List<Friend> result = new ArrayList<>(byHandle.values());
        Collections.sort(result, (a, b) -> {
            int streak = Boolean.compare(b.streak > 0, a.streak > 0);
            if (streak != 0) return streak;
            int latest = Long.compare(b.updated, a.updated);
            return latest != 0 ? latest : String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name);
        });
        return result;
    }

    /**
     * The handles of the friends this account has a streak with, or null when its contacts can't be
     * read, which isn't the same as having none.
     */
    static List<String> withStreak(Context context, String self, long nowSeconds) {
        if (self == null || !self.matches("[0-9]+") || !context.getDatabasePath("db_im_contact-" + self).isFile()) {
            return null;
        }
        List<Friend> friends = friends(context, self, nowSeconds);
        // An account that has chats has contacts, so an empty list is a file that didn't open.
        if (friends.isEmpty()) return null;
        List<String> handles = new ArrayList<>();
        for (Friend friend : friends) if (friend.streak > 0) handles.add(friend.handle);
        return handles;
    }

    /**
     * The streak days of this account's one-on-one chats, by the friend's uid. TikTok keeps each
     * chat's streak in the contacts file as a USER_INTERACTION row for a conversation (target 2)
     * and the streak business (1), keyed "chat:self", its data the streak as JSON. A streak
     * counts the way TikTok's chat screen counts it: days above 0 with its people listed, not
     * ended yet, and either started or past its active window (the "send today" state). An older
     * TikTok without the table, or a row this can't read, leaves those chats unmarked.
     */
    static Map<String, Integer> streaks(SQLiteDatabase db, String self, long nowSeconds) {
        Map<String, Integer> days = new HashMap<>();
        String suffix = ":" + self;
        try (Cursor rows = db.rawQuery("SELECT ID, DATA FROM USER_INTERACTION WHERE TARGET_TYPE = 2"
                + " AND BUSINESS_TYPE = 1", null)) {
            while (rows.moveToNext()) {
                String id = rows.getString(0);
                String data = rows.getString(1);
                if (id == null || data == null || !id.endsWith(suffix)) continue;
                try {
                    JSONObject streak = new JSONObject(data);
                    int count = streak.optInt("streak", 0);
                    if (count <= 0 || streak.isNull("users")) continue;
                    long end = streak.optLong("end_at", 0);
                    long before = streak.optLong("active_before", 0);
                    long start = streak.optLong("active_start", 0);
                    if (nowSeconds >= end || (nowSeconds < before && start > nowSeconds)) continue;
                    String chat = streak.optString("conv_id", "");
                    if (chat.isEmpty()) chat = id.substring(0, id.length() - suffix.length());
                    String peer = StreakMessenger.peerOf(self, chat);
                    if (!peer.isEmpty()) days.put(peer, count);
                } catch (JSONException unreadable) {
                    Logger.printInfo(() -> "Skipped a streak row that isn't JSON");
                }
            }
        } catch (RuntimeException failure) {
            Logger.printInfo(() -> "Could not read streaks", failure);
        }
        return days;
    }

    /** Leave group names, links and unlisted manual recipients intact. */
    static String update(String original, List<Friend> friends, Set<String> selected) {
        Set<String> listed = new java.util.HashSet<>();
        for (Friend friend : friends) listed.add(friend.handle);
        Map<String, String> edits = new LinkedHashMap<>();
        for (String entry : original.split("[,\\r\\n]+")) {
            String key = StreakMessenger.keyOf(entry);
            if (!key.isEmpty() && (!listed.contains(key) || selected.contains(key))) edits.put(key, entry.trim());
        }
        for (Friend friend : friends) {
            if (selected.contains(friend.handle) && !edits.containsKey(friend.handle)) {
                edits.put(friend.handle, "@" + friend.handle);
            }
        }
        return android.text.TextUtils.join(", ", edits.values());
    }
}
