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

        Friend(String handle, String name, long updated) {
            this.handle = handle;
            this.name = name;
            this.updated = updated;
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

    /** Read only the active account's existing IM contacts. The Inbox supplies recency. */
    static List<Friend> friends(Context context, String self) {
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
            while (rows.moveToNext()) {
                String uid = rows.getString(0);
                String handle = rows.getString(2);
                if (uid == null || uid.isEmpty() || uid.equals(self) || handle == null
                        || handle.isEmpty() || !StreakMessenger.handleOf(handle).equals(handle)) continue;
                handle = handle.toLowerCase(Locale.ROOT);
                if (StreakMessenger.isGroupKey(StreakMessenger.keyOf(handle))) continue;
                String name = rows.getString(1);
                Long when = recent.get(self + ":" + uid);
                byHandle.put(handle, new Friend(handle, name == null || name.isEmpty() ? handle : name,
                        when == null ? 0 : when));
            }
        } catch (RuntimeException failure) {
            Logger.printInfo(() -> "Could not load streak contacts", failure);
            return Collections.emptyList();
        }
        List<Friend> result = new ArrayList<>(byHandle.values());
        Collections.sort(result, (a, b) -> {
            int latest = Long.compare(b.updated, a.updated);
            return latest != 0 ? latest : String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name);
        });
        return result;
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
