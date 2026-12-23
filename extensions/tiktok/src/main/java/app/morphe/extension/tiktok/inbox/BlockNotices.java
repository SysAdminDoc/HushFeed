/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Say when someone blocks you (#550): a note when an account you follow or chat with, or any other
 * TikTok has shown you before, blocks or unblocks you, and when this phone noticed, kept for
 * Account facts and for the list in settings.
 *
 * <p>TikTok's own answers carry it. Each contact it refreshes has a {@code block_info} saying
 * whether they've blocked you, which TikTok writes to its contacts file ({@code BLOCKED_BY} in
 * {@code db_im_contact-<uid>}) and shows as "Account not found". A profile's answer has
 * {@code is_blocked}. The patch hands over both as they arrive. Nothing is asked for, so a change
 * is noticed when TikTok next loads that chat or profile, and the time kept is when it was
 * noticed, never when it happened.</p>
 *
 * <p>Every other answer with people in it says the same about each of them: the creators in a
 * feed, commenters, follower lists, the activity page ({@link AnsweredPeople}). Whoever is in one
 * without a block is kept in {@link PeopleSeen}, and if a later answer says they block you, that's
 * a change too. A list that has no block to tell of is never taken for an unblock, since TikTok can
 * leave the flag out of one. Only a profile or a chat says that.</p>
 *
 * <p>Only a change counts. What the contacts file already said before the answer is written over
 * it is what a change is measured from, so turning the switch on doesn't announce old blocks; the
 * list shows those without a date. Suggested accounts TikTok keeps in the same file are left out,
 * unless TikTok has shown them somewhere else, and so is an answer for a deleted account, which
 * looks the same on screen and isn't a block.</p>
 *
 * <p>The notes are a preferences file of their own, one entry per person and signed-in account,
 * with at most {@link #MAX_PEOPLE} entries. Nothing leaves the phone.</p>
 */
public final class BlockNotices {
    public static final String PREFS_NAME = "hushfeed_block_notices";
    private static final String HOOK_FAMILY = "block notices";
    /** The most people kept; ones with no block to tell of go first, then the oldest. */
    static final int MAX_PEOPLE = 1000;

    /** A contact TikTok only suggests, by the same test it deletes suggestions with. */
    private static final String KNOWN_CONTACT = "(FOLLOW_STATUS > 0 OR MAF_STATUS IS NULL OR MAF_STATUS <> 1)";

    /** Someone you follow with no block seen, someone who blocked you, someone who took it back. */
    private static final char FOLLOWED = 'k';
    private static final char BLOCKED = 'b';
    private static final char UNBLOCKED = 'u';

    /** So a test can set the clock. */
    static volatile Long nowForTests;

    /** What's kept for one person: the last thing noticed, when, and their @handle then. */
    private static final class Entry {
        final char state;
        final long at;
        final String handle;

        Entry(char state, long at, @Nullable String handle) {
            this.state = state;
            this.at = at;
            this.handle = handle == null ? "" : handle;
        }

        String encode() {
            return state + "|" + at + "|" + handle;
        }

        @Nullable
        static Entry decode(@Nullable Object saved) {
            if (!(saved instanceof String)) return null;
            String[] parts = ((String) saved).split("\\|", 3);
            if (parts.length != 3 || parts[0].length() != 1) return null;
            char state = parts[0].charAt(0);
            if (state != FOLLOWED && state != BLOCKED && state != UNBLOCKED) return null;
            try {
                return new Entry(state, Long.parseLong(parts[1]), parts[2]);
            } catch (NumberFormatException unreadable) {
                return null;
            }
        }
    }

    /**
     * The contacts whose row said they'd blocked {@link #blockersOf}, with their @handles, read
     * once and then kept up with each answer. Null until the first one.
     */
    @Nullable private static Map<String, String> blockers;
    private static String blockersOf = "";

    private BlockNotices() {
    }

    static boolean enabled() {
        return SettingsStatus.blockNoticesEnabled && Settings.SAY_WHEN_BLOCKED.get() && !HushfeedPause.isPaused();
    }

    /**
     * From TikTok's writer of one contact, before it writes: the contact as just answered. The
     * writer's coroutine comes back through here with nothing in hand, which is skipped. Never
     * throws.
     */
    public static void contactAnswered(@Nullable Object contact) {
        try {
            if (contact == null) return;
            HookStatus.bound(HOOK_FAMILY, "contact answer");
            if (!enabled()) {
                forgetBlockers();
                return;
            }
            Object block = Reflect.property(contact, "getBlockInfo", "blockInfo");
            Object blockedBy = Reflect.readField(block, "blockedBy");
            // No block info means this answer didn't say, not that there is no block.
            if (!(blockedBy instanceof Boolean)) return;
            if (number(Reflect.property(contact, "getDeleted", "deleted")) != 0) return;
            long uid = number(Reflect.property(contact, "getUserId", "userId"));
            if (uid <= 0) return;
            learned(String.valueOf(uid), (Boolean) blockedBy, Reflect.string(contact, "getUniqueId", "uniqueId"),
                    number(Reflect.property(contact, "getFollowStatus", "followStatus")) > 0);
        } catch (Throwable error) {
            Logger.printException(() -> "Block notices: could not read a contact", error);
        }
    }

    /** From the profile page as its answer arrives, with TikTok's ProfileUser. Never throws. */
    public static void profileAnswered(@Nullable Object answer) {
        try {
            if (answer == null) return;
            HookStatus.bound(HOOK_FAMILY, "profile answer");
            if (!enabled()) {
                forgetBlockers();
                return;
            }
            Object common = Reflect.readField(answer, "common");
            Object relation = Reflect.property(common, "getUserRelationInfo", "userRelationInfo");
            Object profile = Reflect.property(common, "getUserProfileInfo", "userProfileInfo");
            Object blockedBy = Reflect.property(relation, "isBlocked", "isBlocked");
            String uid = Reflect.string(profile, "getUid", "uid");
            if (!(blockedBy instanceof Boolean) || uid == null || uid.equals("0")) return;
            String handle = Reflect.string(profile, "getUsername", "username");
            boolean followed = number(Reflect.property(relation, "getFollowStatus", "followStatus")) > 0;
            // The contacts file is read for this, and the page is being drawn.
            Utils.runOnBackgroundThread(() -> {
                try {
                    learned(uid, (Boolean) blockedBy, handle, followed);
                    if (!(Boolean) blockedBy) saw(Collections.singletonList(new AnsweredPeople.Person(uid, handle, false, followed, true)));
                } catch (Throwable error) {
                    Logger.printException(() -> "Block notices: could not keep a profile's answer", error);
                }
            });
        } catch (Throwable error) {
            Logger.printException(() -> "Block notices: could not read a profile", error);
        }
    }

    /** False with nothing to do, so the caller needn't look at the answer. */
    public static boolean wantsAnswers() {
        return enabled();
    }

    /**
     * From TikTok's network layer, with each answer it has just read and that request's path: the
     * people in it. Never throws.
     */
    public static void answered(@Nullable String path, @Nullable Object body) {
        try {
            String self = body == null || !enabled() ? null : SignedInUser.id();
            if (self == null) return;
            HookStatus.bound(HOOK_FAMILY, "people in answers");
            List<AnsweredPeople.Person> blocking = new ArrayList<>();
            List<AnsweredPeople.Person> seen = new ArrayList<>();
            for (AnsweredPeople.Person person : AnsweredPeople.in(path, body, self)) {
                if (person.blocksYou) blocking.add(person);
                else if (PeopleSeen.news(self, person)) seen.add(person);
            }
            if (blocking.isEmpty() && seen.isEmpty()) return;
            Utils.runOnBackgroundThread(() -> {
                try {
                    for (AnsweredPeople.Person person : blocking) learned(person.uid, true, person.handle, person.followed);
                    saw(seen);
                } catch (Throwable error) {
                    Logger.printException(() -> "Block notices: could not keep who an answer held", error);
                }
            });
        } catch (Throwable error) {
            Logger.printException(() -> "Block notices: could not read who an answer holds", error);
        }
    }

    /** People TikTok showed without a block. One with a note of their own is kept there already. */
    private static void saw(List<AnsweredPeople.Person> people) {
        Context context = Utils.getContext();
        String self = SignedInUser.id();
        if (context == null || self == null) return;
        synchronized (BlockNotices.class) {
            SharedPreferences preferences = preferences(context);
            List<AnsweredPeople.Person> others = new ArrayList<>();
            for (AnsweredPeople.Person person : people) {
                if (person.uid.equals(self) || preferences.contains(key(self, person.uid))) continue;
                if (PeopleSeen.news(self, person)) others.add(person);
            }
            PeopleSeen.saw(context, self, others, now());
        }
    }

    /** TikTok just said whether {@code uid} blocks you. Says so when that's news. */
    static void learned(String uid, boolean blocks, @Nullable String handle, boolean followed) {
        Context context = Utils.getContext();
        String self = SignedInUser.id();
        if (context == null || self == null || uid.equals(self)) return;
        String name;
        synchronized (BlockNotices.class) {
            Map<String, String> known = blockers(context, self);
            SharedPreferences preferences = preferences(context);
            Entry kept = Entry.decode(preferences.getString(key(self, uid), null));
            boolean blocked = kept == null ? known.containsKey(uid) : kept.state == BLOCKED;
            if (blocks == blocked) {
                if (!blocks && kept == null && followed) keep(preferences, self, uid, new Entry(FOLLOWED, now(), handle));
                return;
            }
            String[] row = blocks && kept == null ? contact(context, self, uid) : null;
            String seen = blocks && kept == null ? PeopleSeen.handle(context, self, uid) : null;
            // Somebody this phone knows nothing about, like a profile that blocked you before you ever saw it.
            if (blocks && kept == null && row == null && seen == null) return;
            name = Reflect.firstNonBlank(handle, kept == null ? null : kept.handle, row == null ? known.get(uid) : row[0], seen);
            if (blocks) PeopleSeen.forget(context, self, uid);
            keep(preferences, self, uid, new Entry(blocks ? BLOCKED : UNBLOCKED, now(), name));
            if (blocks) known.put(uid, name == null ? "" : name);
            else known.remove(uid);
        }
        String who = name == null ? L10n.t(context, "Someone you know") : "@" + name;
        Logger.printInfo(() -> "Block notices: " + (blocks ? "a block" : "an unblock") + " noticed");
        Utils.showToastLong(blocks ? L10n.f(context, "%1$s blocked you", who) : L10n.f(context, "%1$s unblocked you", who));
    }

    /**
     * What Account facts says about {@code uid}: a line's name and its value, or null with the
     * switch off and for anyone who never blocked you as far as this phone knows.
     */
    @Nullable
    public static String[] fact(@Nullable String uid) {
        Context context = Utils.getContext();
        String self = uid == null || context == null || !enabled() ? null : SignedInUser.id();
        if (self == null) return null;
        synchronized (BlockNotices.class) {
            Entry kept = Entry.decode(preferences(context).getString(key(self, uid), null));
            boolean blocks = blockers(context, self).containsKey(uid);
            if (kept == null || kept.state == FOLLOWED || kept.state == UNBLOCKED && blocks) {
                return blocks ? new String[]{"Blocked you", L10n.t(context, "Yes")} : null;
            }
            return new String[]{kept.state == BLOCKED ? "Blocked you" : "Unblocked you",
                    L10n.f(context, "Noticed %1$s", ActivityLog.moment(context, kept.at, now(), true))};
        }
    }

    /**
     * Everyone you know who blocked or unblocked you, as text: the ones noticed on this phone,
     * newest first, then the ones TikTok already had down as blocking you. Empty when there's
     * nobody.
     */
    public static String text(Context context) {
        String self = SignedInUser.id();
        if (self == null) return "";
        StringBuilder text = new StringBuilder();
        synchronized (BlockNotices.class) {
            Map<String, String> undated = new TreeMap<>(blockers(context, self));
            Map<String, Entry> dated = new HashMap<>();
            String prefix = key(self, "");
            for (Map.Entry<String, ?> saved : preferences(context).getAll().entrySet()) {
                Entry entry = Entry.decode(saved.getValue());
                if (entry == null || entry.state == FOLLOWED || !saved.getKey().startsWith(prefix)) continue;
                String uid = saved.getKey().substring(prefix.length());
                // Blocked again while the switch was off: the old date is no use.
                if (entry.state == UNBLOCKED && undated.containsKey(uid)) continue;
                undated.remove(uid);
                dated.put(uid, entry);
            }
            List<String> order = new ArrayList<>(dated.keySet());
            Collections.sort(order, (a, b) -> Long.compare(dated.get(b).at, dated.get(a).at));
            for (String uid : order) {
                Entry entry = dated.get(uid);
                String when = ActivityLog.moment(context, entry.at, now(), true);
                add(text, uid, entry.handle, entry.state == BLOCKED
                        ? L10n.f(context, "Blocked you, noticed %1$s", when)
                        : L10n.f(context, "Unblocked you, noticed %1$s", when));
            }
            for (Map.Entry<String, String> person : undated.entrySet()) {
                add(text, person.getKey(), person.getValue(), L10n.t(context, "Blocked you"));
            }
        }
        return text.toString();
    }

    private static void add(StringBuilder text, String uid, String handle, String what) {
        if (text.length() > 0) text.append("\n\n");
        text.append(handle.isEmpty() ? uid : "@" + handle).append('\n').append(what);
    }

    private static void keep(SharedPreferences preferences, String self, String uid, Entry entry) {
        SharedPreferences.Editor editor = preferences.edit();
        String key = key(self, uid);
        Map<String, ?> all = preferences.getAll();
        if (!all.containsKey(key) && all.size() >= MAX_PEOPLE) {
            String oldest = null;
            Entry least = null;
            for (Map.Entry<String, ?> saved : all.entrySet()) {
                Entry other = Entry.decode(saved.getValue());
                if (oldest == null || other == null || least != null && goesBefore(other, least)) {
                    oldest = saved.getKey();
                    least = other;
                }
                if (other == null) break;
            }
            editor.remove(oldest);
        }
        editor.putString(key, entry.encode()).apply();
    }

    private static boolean goesBefore(Entry one, Entry other) {
        if (one.state == FOLLOWED != (other.state == FOLLOWED)) return one.state == FOLLOWED;
        return one.at < other.at;
    }

    /** The contacts file's own blockers, read the first time each account needs them. */
    private static Map<String, String> blockers(Context context, String self) {
        Map<String, String> known = blockers;
        if (known != null && blockersOf.equals(self)) return known;
        known = new HashMap<>();
        for (String[] row : contacts(context, self, "BLOCKED_BY = 1 AND (DELETED IS NULL OR DELETED = 0) AND " + KNOWN_CONTACT, null)) known.put(row[1], row[0]);
        blockers = known;
        blockersOf = self;
        return known;
    }

    /** {@code uid}'s row, as {@link #contacts} gives it, or null when TikTok has none or only suggests them. */
    @Nullable
    private static String[] contact(Context context, String self, String uid) {
        List<String[]> rows = contacts(context, self, "UID = ? AND " + KNOWN_CONTACT, uid);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** The @handle and ID of each contact {@code where} picks out. None when the file can't be read. */
    private static List<String[]> contacts(Context context, String self, String where, @Nullable String argument) {
        List<String[]> found = new ArrayList<>();
        File file = context.getDatabasePath("db_im_contact-" + self);
        if (!file.isFile()) return found;
        SQLiteDatabase database = null;
        try {
            database = ImContacts.openReadOnly(file);
            try (Cursor row = database.rawQuery("SELECT UNIQUE_ID, UID FROM IM_USER_BASE_INFO WHERE " + where,
                    argument == null ? null : new String[]{argument})) {
                while (row.moveToNext()) {
                    String handle = row.getString(0);
                    found.add(new String[]{handle == null ? "" : handle, row.getString(1)});
                }
            }
        } catch (RuntimeException unreadable) {
            Logger.printInfo(() -> "Block notices: contacts unreadable", unreadable);
        } finally {
            if (database != null) database.close();
        }
        return found;
    }

    /** With the switch off nothing is kept up, so the next time it's on starts from the file again. */
    private static void forgetBlockers() {
        if (blockers == null) return;
        synchronized (BlockNotices.class) {
            blockers = null;
        }
    }

    private static long number(@Nullable Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0;
    }

    private static String key(String self, String uid) {
        return self + ":" + uid;
    }

    private static long now() {
        Long forTests = nowForTests;
        return forTests != null ? forTests : System.currentTimeMillis();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static void clearForTests(Context context) {
        synchronized (BlockNotices.class) {
            blockers = null;
            nowForTests = null;
            preferences(context).edit().clear().commit();
            PeopleSeen.clearForTests(context);
        }
    }
}
