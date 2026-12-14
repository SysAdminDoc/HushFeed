/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import android.content.Context;
import android.util.AtomicFile;

import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.comment.CommentExport;
import app.morphe.extension.tiktok.profile.FollowLists.Account;
import app.morphe.extension.tiktok.profile.FollowLists.End;
import app.morphe.extension.tiktok.profile.FollowLists.Kind;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keep a follow history (#689): who follows you and who you follow, as Hushfeed last read the
 * lists, with when each account showed up and when it went. Nothing here asks TikTok for
 * anything. It notes what {@link FollowLists} already read for Export followers and following,
 * the unfollow check (#663) or Update now, and keeps it in a file on the phone.
 *
 * <p>Only a read that reached the end of a list can say someone is gone. A read that stopped
 * early only adds accounts and marks the ones it saw, and before the first whole read of a list
 * nothing is noted at all, since an account first seen then couldn't be told apart from one that
 * was there all along. The accounts a list's first whole read finds are marked as already there
 * when the history started, so they never count as new.
 *
 * <p>Each signed-in account keeps its own history. Main thread or not, every read and write goes
 * through one lock.
 */
public final class FollowHistory {
    static final String FILE_NAME = "hushfeed_follow_history.json";
    /** The most gone accounts a list keeps; the ones gone longest go first. */
    static final int GONE_LIMIT = 5_000;
    /**
     * A whole read that would mark more than this share of the list gone, and more than
     * {@link #MASS_GONE_FLOOR} accounts, is taken as a reply that left people out, not as that
     * many unfollows at once. It adds and marks what it saw and marks nobody gone.
     */
    static final double MASS_GONE_SHARE = 0.5;
    static final int MASS_GONE_FLOOR = 20;

    private static final Object LOCK = new Object();
    /** So a test can keep the file in a folder of its own. */
    @Nullable static volatile File fileForTests;
    @Nullable private static JSONObject loaded;

    private FollowHistory() {
    }

    /** One account in one list's history. */
    public static final class Entry {
        public final String uid;
        public final String handle;
        public final String nickname;
        /** When it showed up on the list, or the history's start for one already there then. */
        public final long since;
        /** The last read that saw it. */
        public final long lastSeen;
        /** When a whole read first missed it, or 0 while it's on the list. */
        public final long gone;
        /** On the list at its first whole read, so its real start is unknown. */
        public final boolean atStart;

        Entry(String uid, String handle, String nickname, long since, long lastSeen, long gone, boolean atStart) {
            this.uid = uid;
            this.handle = handle;
            this.nickname = nickname;
            this.since = since;
            this.lastSeen = lastSeen;
            this.gone = gone;
            this.atStart = atStart;
        }

        public boolean present() {
            return gone == 0;
        }

        /** "@handle", or the user ID for an account TikTok sent no username for. */
        public String label() {
            return handle.isEmpty() ? uid : "@" + handle;
        }
    }

    /** What the history says for one signed-in account. */
    public static final class Summary {
        /** When each list was first and last read whole, 0 for never. */
        public final long followersStarted;
        public final long followersRead;
        public final long followingStarted;
        public final long followingRead;
        /** Followers who showed up after the history started, newest first. */
        public final List<Entry> newFollowers;
        /** Followers a whole read missed, most recent first. */
        public final List<Entry> unfollowedYou;
        /** New followers you follow too, newest first. */
        public final List<Entry> followedBack;
        /** Accounts you follow that aren't on your followers list, or -1 until both lists were read whole. */
        public final int notFollowingBack;

        Summary(long followersStarted, long followersRead, long followingStarted, long followingRead,
                List<Entry> newFollowers, List<Entry> unfollowedYou, List<Entry> followedBack, int notFollowingBack) {
            this.followersStarted = followersStarted;
            this.followersRead = followersRead;
            this.followingStarted = followingStarted;
            this.followingRead = followingRead;
            this.newFollowers = newFollowers;
            this.unfollowedYou = unfollowedYou;
            this.followedBack = followedBack;
            this.notFollowingBack = notFollowingBack;
        }

        public boolean empty() {
            return followersStarted == 0 && followingStarted == 0;
        }
    }

    /**
     * From {@link FollowLists#read}: a read of the signed-in account's list, noted when Keep a
     * follow history is on. Never throws.
     */
    static void readEnded(Kind kind, @Nullable String owner, @Nullable FollowLists.Result result) {
        if (owner == null || result == null || !Settings.FOLLOW_HISTORY.get()) return;
        try {
            record(owner, kind, result.accounts, result.end, System.currentTimeMillis());
        } catch (Throwable failure) {
            Logger.printException(() -> "Follow history couldn't note the " + kind + " read", failure);
        }
    }

    /** Notes one read of {@code owner}'s list, read at {@code now}. */
    static void record(String owner, Kind kind, List<Account> accounts, End end, long now) {
        boolean whole = end == End.DONE;
        if (!whole && end != End.CAPPED && end != End.STOPPED && end != End.FAILED) return;
        synchronized (LOCK) {
            JSONObject root = root();
            JSONObject list = list(root, owner, kind, true);
            long started = list.optLong("started", 0);
            if (started == 0 && !whole) {
                Logger.printInfo(() -> "Follow history: a partial " + kind + " read before the first whole one isn't noted");
                return;
            }
            JSONObject entries = list.optJSONObject("entries");
            if (entries == null) entries = new JSONObject();
            boolean first = started == 0;
            try {
                Map<String, Boolean> seen = new LinkedHashMap<>();
                for (Account account : accounts) {
                    if (account.uid == null || account.uid.isEmpty() || seen.put(account.uid, true) != null) continue;
                    JSONObject entry = entries.optJSONObject(account.uid);
                    if (entry == null || entry.optLong("g", 0) > 0) {
                        // New, or back after a whole read missed it: its time on the list starts now.
                        entry = new JSONObject();
                        entry.put("s", now);
                        if (first) entry.put("b", true);
                        entries.put(account.uid, entry);
                    }
                    entry.put("h", account.handle == null ? "" : account.handle);
                    entry.put("n", account.nickname == null ? "" : account.nickname);
                    entry.put("l", now);
                }
                if (whole && !first) markGone(kind, entries, seen, now);
                trimGone(entries);
                list.put("entries", entries);
                if (first) list.put("started", now);
                if (whole) list.put("read", now);
                else list.put("partial", now);
                save(root);
            } catch (JSONException unwritable) {
                Logger.printException(() -> "Follow history couldn't note the " + kind + " read", unwritable);
            }
        }
    }

    /** Marks gone every account on the list that the whole read didn't see, unless that's most of it. */
    private static void markGone(Kind kind, JSONObject entries, Map<String, Boolean> seen, long now) throws JSONException {
        List<String> missing = new ArrayList<>();
        int present = 0;
        for (Iterator<String> keys = entries.keys(); keys.hasNext(); ) {
            String uid = keys.next();
            JSONObject entry = entries.optJSONObject(uid);
            if (entry == null || entry.optLong("g", 0) > 0) continue;
            present++;
            if (!seen.containsKey(uid)) missing.add(uid);
        }
        if (missing.size() > MASS_GONE_FLOOR && missing.size() > present * MASS_GONE_SHARE) {
            int count = missing.size();
            int of = present;
            Logger.printInfo(() -> "Follow history: a whole " + kind + " read missed " + count + " of " + of
                    + ", so nobody is marked gone this time");
            return;
        }
        for (String uid : missing) entries.getJSONObject(uid).put("g", now);
    }

    /** Keeps at most {@link #GONE_LIMIT} gone accounts, dropping the ones gone longest. */
    private static void trimGone(JSONObject entries) {
        List<Map.Entry<String, Long>> gone = new ArrayList<>();
        for (Iterator<String> keys = entries.keys(); keys.hasNext(); ) {
            String uid = keys.next();
            JSONObject entry = entries.optJSONObject(uid);
            long when = entry == null ? 0 : entry.optLong("g", 0);
            if (when > 0) gone.add(new AbstractMap.SimpleEntry<>(uid, when));
        }
        if (gone.size() <= GONE_LIMIT) return;
        Collections.sort(gone, (a, b) -> Long.compare(a.getValue(), b.getValue()));
        for (int index = 0; index < gone.size() - GONE_LIMIT; index++) entries.remove(gone.get(index).getKey());
    }

    /** What the history holds for {@code owner}. */
    public static Summary summary(String owner) {
        synchronized (LOCK) {
            JSONObject root = root();
            JSONObject followers = list(root, owner, Kind.FOLLOWERS, false);
            JSONObject following = list(root, owner, Kind.FOLLOWING, false);
            List<Entry> followerEntries = entries(followers);
            Map<String, Entry> followed = new LinkedHashMap<>();
            for (Entry entry : entries(following)) if (entry.present()) followed.put(entry.uid, entry);
            List<Entry> fresh = new ArrayList<>();
            List<Entry> left = new ArrayList<>();
            List<Entry> back = new ArrayList<>();
            Map<String, Boolean> followsYou = new LinkedHashMap<>();
            for (Entry entry : followerEntries) {
                if (!entry.present()) {
                    left.add(entry);
                    continue;
                }
                followsYou.put(entry.uid, true);
                if (entry.atStart) continue;
                fresh.add(entry);
                if (followed.containsKey(entry.uid)) back.add(entry);
            }
            Collections.sort(fresh, (a, b) -> Long.compare(b.since, a.since));
            Collections.sort(back, (a, b) -> Long.compare(b.since, a.since));
            Collections.sort(left, (a, b) -> Long.compare(b.gone, a.gone));
            long followersRead = followers == null ? 0 : followers.optLong("read", 0);
            long followingRead = following == null ? 0 : following.optLong("read", 0);
            int notBack = -1;
            if (followersRead > 0 && followingRead > 0) {
                notBack = 0;
                for (String uid : followed.keySet()) if (!followsYou.containsKey(uid)) notBack++;
            }
            return new Summary(followers == null ? 0 : followers.optLong("started", 0), followersRead,
                    following == null ? 0 : following.optLong("started", 0), followingRead,
                    fresh, left, back, notBack);
        }
    }

    static final String[] CSV_COLUMNS = {
            "list", "username", "nickname", "profile_url", "user_id", "on_list_since", "last_seen",
            "gone_since", "there_when_history_started"
    };

    /** Every account in {@code owner}'s history as CSV rows, followers first, with UTC times. */
    public static String csv(String owner) {
        StringBuilder out = new StringBuilder();
        out.append((char) 0xFEFF);
        for (int index = 0; index < CSV_COLUMNS.length; index++) {
            if (index > 0) out.append(',');
            out.append(CSV_COLUMNS[index]);
        }
        out.append("\r\n");
        synchronized (LOCK) {
            JSONObject root = root();
            for (Kind kind : Kind.values()) {
                String name = kind == Kind.FOLLOWERS ? "followers" : "following";
                for (Entry entry : entries(list(root, owner, kind, false))) {
                    CommentExport.appendField(out, name).append(',');
                    CommentExport.appendField(out, entry.handle).append(',');
                    CommentExport.appendField(out, entry.nickname).append(',');
                    CommentExport.appendField(out, FollowLists.profileUrl(entry.handle)).append(',');
                    CommentExport.appendField(out, entry.uid).append(',');
                    CommentExport.appendField(out, entry.atStart ? "" : utc(entry.since)).append(',');
                    CommentExport.appendField(out, utc(entry.lastSeen)).append(',');
                    CommentExport.appendField(out, entry.gone > 0 ? utc(entry.gone) : "").append(',');
                    CommentExport.appendField(out, Boolean.toString(entry.atStart));
                    out.append("\r\n");
                }
            }
        }
        return out.toString();
    }

    /** How many accounts {@code owner}'s history holds, both lists together. */
    public static int size(String owner) {
        synchronized (LOCK) {
            JSONObject root = root();
            return entries(list(root, owner, Kind.FOLLOWERS, false)).size()
                    + entries(list(root, owner, Kind.FOLLOWING, false)).size();
        }
    }

    /** Takes {@code owner}'s history out and hands it back, for Undo, or null when there was none. */
    @Nullable
    public static String clear(String owner) {
        synchronized (LOCK) {
            JSONObject root = root();
            JSONObject accounts = root.optJSONObject("accounts");
            Object taken = accounts == null ? null : accounts.remove(owner);
            if (taken == null) return null;
            save(root);
            return taken.toString();
        }
    }

    /** Puts back what {@link #clear} took. */
    public static void restore(String owner, String taken) {
        synchronized (LOCK) {
            try {
                JSONObject root = root();
                JSONObject accounts = root.optJSONObject("accounts");
                if (accounts == null) {
                    accounts = new JSONObject();
                    root.put("accounts", accounts);
                }
                accounts.put(owner, new JSONObject(taken));
                save(root);
            } catch (JSONException unreadable) {
                Logger.printException(() -> "Follow history couldn't be put back", unreadable);
            }
        }
    }

    private static List<Entry> entries(@Nullable JSONObject list) {
        List<Entry> out = new ArrayList<>();
        JSONObject entries = list == null ? null : list.optJSONObject("entries");
        if (entries == null) return out;
        for (Iterator<String> keys = entries.keys(); keys.hasNext(); ) {
            String uid = keys.next();
            JSONObject entry = entries.optJSONObject(uid);
            if (entry == null) continue;
            out.add(new Entry(uid, entry.optString("h", ""), entry.optString("n", ""), entry.optLong("s", 0),
                    entry.optLong("l", 0), entry.optLong("g", 0), entry.optBoolean("b", false)));
        }
        return out;
    }

    @Nullable
    private static JSONObject list(JSONObject root, String owner, Kind kind, boolean make) {
        try {
            JSONObject accounts = root.optJSONObject("accounts");
            if (accounts == null) {
                if (!make) return null;
                accounts = new JSONObject();
                root.put("accounts", accounts);
            }
            JSONObject account = accounts.optJSONObject(owner);
            if (account == null) {
                if (!make) return null;
                account = new JSONObject();
                accounts.put(owner, account);
            }
            String name = kind == Kind.FOLLOWERS ? "followers" : "following";
            JSONObject list = account.optJSONObject(name);
            if (list == null && make) {
                list = new JSONObject();
                account.put(name, list);
            }
            return list;
        } catch (JSONException unwritable) {
            throw new IllegalStateException(unwritable);
        }
    }

    private static String utc(long time) {
        if (time <= 0) return "";
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(time));
    }

    private static JSONObject root() {
        JSONObject held = loaded;
        if (held != null) return held;
        JSONObject read = new JSONObject();
        File file = file();
        if (file != null && file.exists()) {
            try {
                read = new JSONObject(new String(new AtomicFile(file).readFully(), StandardCharsets.UTF_8));
            } catch (IOException | JSONException unreadable) {
                Logger.printException(() -> "Follow history couldn't be read, so it starts over", unreadable);
                read = new JSONObject();
            }
        }
        loaded = read;
        return read;
    }

    private static void save(JSONObject root) {
        File file = file();
        if (file == null) return;
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream out = null;
        try {
            out = atomic.startWrite();
            out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            atomic.finishWrite(out);
        } catch (IOException failure) {
            if (out != null) atomic.failWrite(out);
            Logger.printException(() -> "Follow history couldn't be saved", failure);
        }
    }

    @Nullable
    private static File file() {
        File forTests = fileForTests;
        if (forTests != null) return forTests;
        Context context = Utils.getContext();
        return context == null ? null : new File(context.getFilesDir(), FILE_NAME);
    }

    /** Forgets what was loaded, so the next use reads the file again. */
    static void resetForTests() {
        synchronized (LOCK) {
            loaded = null;
        }
    }
}
