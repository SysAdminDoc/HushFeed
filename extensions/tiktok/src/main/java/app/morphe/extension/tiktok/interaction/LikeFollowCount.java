/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.follow.FollowDiagnostics;
import app.morphe.extension.tiktok.profile.FollowLists;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The likes, follows and comments this phone sent TikTok, and the wait between one like or
 * follow and the next (#619, #686).
 *
 * <p>A like or follow is counted as TikTok's network layer sends it, so a heart, a double tap,
 * a story's heart and a follow from a profile or a LIVE all count, and a like Ghost mode keeps
 * on the phone never goes out and doesn't. Unlikes and unfollows carry type 0 and don't count.
 * A comment counts when its publish request goes out, a reply included. Each count is one time
 * on the wall clock in Hushfeed's own file, nothing else: no video, no account, no text. Times
 * older than a day, or ahead of the clock after it was set back, are dropped whenever the file is
 * read. Nothing is kept for a kind while its switch is off.
 *
 * <p>The count shown covers the last 24 hours, or with {@link Settings#COUNT_RESET} at midnight,
 * the local day so far. A day's totals also go into a history of one line a day, kept a year, for
 * the export. The note after each one warns when the last hour reached the hourly number the
 * reader picked, since bursts are what TikTok reacts to.
 *
 * <p>The wait is in memory only. A heart or Follow tap that would like or follow, sooner than the
 * chosen seconds after the last one that went through or was sent, is dropped before TikTok's
 * click runs, so the heart doesn't flip and nothing is sent.
 */
public final class LikeFollowCount {
    public static final String PREFS_NAME = "hushfeed_like_follow_counts";
    static final String LIKE = "like";
    static final String FOLLOW = "follow";
    static final String COMMENT = "comment";
    static final long DAY_MS = 24L * 60 * 60 * 1000;
    static final long HOUR_MS = 60L * 60 * 1000;
    /** A few days of very heavy liking; past this the oldest go first. */
    static final int KEEP_AT_MOST = 5000;
    /** Days of history kept for the export: a year and a day, so last year's same date is in. */
    static final int KEEP_DAYS = 366;
    private static final String LIKES_KEY = "likes";
    private static final String FOLLOWS_KEY = "follows";
    private static final String COMMENTS_KEY = "comments";
    private static final String DAYS_KEY = "days";
    static final String MIDNIGHT = "midnight";
    private static final Object LOCK = new Object();

    /** The wall clock, for tests. */
    static volatile Long nowForTests;
    /** The uptime clock, for tests. */
    static volatile Long uptimeForTests;

    private static List<Long> likes;
    private static List<Long> follows;
    private static List<Long> comments;
    /** Each local day's totals, oldest first: likes, follows, comments. */
    private static TreeMap<String, int[]> days;
    private static long lastActionAt = Long.MIN_VALUE;

    private LikeFollowCount() {
    }

    /**
     * Called for every request TikTok's network layer sends, with its path. Counts a like of a
     * video, a follow and a comment, and starts the wait from a like or follow. Never throws.
     */
    public static void onRequest(Object request, String path) {
        try {
            String kind = kindOf(path);
            if (kind == null) return;
            if (COMMENT.equals(kind)) {
                if (counting(COMMENT)) sent(COMMENT);
                return;
            }
            // Both off (the default, and a paused Hushfeed): the request isn't read at all.
            if (!counting(kind) && waitMs() <= 0) return;
            // Face to face follows have no type: that path only ever follows.
            boolean faceToFace = path.contains("/f2f/follow/");
            if (!faceToFace && !"1".equals(FollowDiagnostics.requestValue(request, "type"))) return;
            sent(kind);
        } catch (Throwable unreadable) {
            Logger.printException(() -> "Could not count a like, follow or comment", unreadable);
        }
    }

    /** "like", "follow", "comment", or null for any other request, by TikTok's own paths. */
    static String kindOf(String path) {
        if (path == null) return null;
        if (path.contains("/commit/item/digg/")) return LIKE;
        if (path.contains("/commit/follow/user/") || path.contains("/f2f/follow/")) return FOLLOW;
        if (path.contains("/comment/publish")) return COMMENT;
        return null;
    }

    /** A like, follow or comment just went out. */
    static void sent(String kind) {
        if (!COMMENT.equals(kind)) noteAction();
        if (!counting(kind)) return;
        int liked;
        int followed;
        int commented;
        int lastHour;
        synchronized (LOCK) {
            load();
            long now = now();
            List<Long> times = timesOf(kind);
            times.add(now);
            pruneAll(now);
            addToDay(kind, now);
            save();
            long from = windowStart(now);
            liked = countSince(likes, from);
            followed = countSince(follows, from);
            commented = countSince(comments, from);
            lastHour = countSince(times, now - HOUR_MS + 1);
        }
        Utils.showToastShort(noteFor(kind, liked, followed, commented, lastHour));
    }

    /** The note after a like, follow or comment, with this kind's limits read from the settings. */
    static String noteFor(String kind, int liked, int followed, int commented, int lastHour) {
        int limit = limit(kind);
        int count = LIKE.equals(kind) ? liked : FOLLOW.equals(kind) ? followed : commented;
        int hourly = hourlyLimit(kind);
        // The day's limit reached says the most; short of it, a burst comes first.
        if ((limit <= 0 || count < limit) && hourly > 0 && lastHour >= hourly) {
            return hourMessage(kind, lastHour);
        }
        if (COMMENT.equals(kind)) return commentMessage(commented, limit);
        return countMessage(kind, liked, followed, limit);
    }

    /**
     * What the toast after a like or follow says. With no limit it names both counts; with one
     * it names this kind's count against it, and from nine tenths of it on, how close it is.
     */
    static String countMessage(String kind, int liked, int followed, int limit) {
        boolean like = LIKE.equals(kind);
        int count = like ? liked : followed;
        if (limit <= 0) return L10n.f("Likes today: %1$d, follows: %2$d", liked, followed);
        if (count >= limit) {
            return like ? L10n.f("%1$d of %2$d likes today. Limit reached.", count, limit)
                    : L10n.f("%1$d of %2$d follows today. Limit reached.", count, limit);
        }
        if (count * 10L >= limit * 9L) {
            return like ? L10n.f("%1$d of %2$d likes today. Close to your limit.", count, limit)
                    : L10n.f("%1$d of %2$d follows today. Close to your limit.", count, limit);
        }
        return like ? L10n.f("%1$d of %2$d likes today", count, limit)
                : L10n.f("%1$d of %2$d follows today", count, limit);
    }

    /** The toast after a comment: the count, or the count against the daily comment limit. */
    static String commentMessage(int count, int limit) {
        if (limit <= 0) return L10n.f("Comments today: %1$d", count);
        if (count >= limit) return L10n.f("%1$d of %2$d comments today. Limit reached.", count, limit);
        if (count * 10L >= limit * 9L) {
            return L10n.f("%1$d of %2$d comments today. Close to your limit.", count, limit);
        }
        return L10n.f("%1$d of %2$d comments today", count, limit);
    }

    /** The toast once the last hour reached the hourly number picked for this kind. */
    static String hourMessage(String kind, int lastHour) {
        // The hourly numbers start at 10, so English never says the one form, but Russian
        // takes another word for 21 or 22 likes than for 25.
        Context context = Utils.getContext();
        if (LIKE.equals(kind)) {
            return L10n.quantity(context, lastHour, "1 like in the last hour. Slow down.",
                    "%1$d likes in the last hour. Slow down.");
        }
        if (FOLLOW.equals(kind)) {
            return L10n.quantity(context, lastHour, "1 follow in the last hour. Slow down.",
                    "%1$d follows in the last hour. Slow down.");
        }
        return L10n.quantity(context, lastHour, "1 comment in the last hour. Slow down.",
                "%1$d comments in the last hour. Slow down.");
    }

    /**
     * Asked by a heart, Follow or double tap that would like or follow. True drops the tap, with
     * a note to wait. Off, or once the wait since the last like or follow is over, false.
     */
    public static boolean tooSoon() {
        long wait = waitMs();
        if (wait <= 0) return false;
        long now = uptime();
        long last;
        synchronized (LOCK) {
            last = lastActionAt;
        }
        if (last == Long.MIN_VALUE || now - last < 0 || now - last >= wait) return false;
        Utils.showToastShort(L10n.t("Wait a moment before your next like or follow"));
        return true;
    }

    /** A tap that likes or follows went through: the wait starts again from it. */
    public static void noteTap() {
        noteAction();
    }

    private static void noteAction() {
        long now = uptime();
        synchronized (LOCK) {
            if (lastActionAt == Long.MIN_VALUE || now > lastActionAt) lastActionAt = now;
        }
    }

    /**
     * The counts for the diagnostics report, numbers only, or null while both switches are off.
     */
    public static String reportLine() {
        boolean likesAndFollows = counting(LIKE);
        boolean commentsToo = counting(COMMENT);
        if (!likesAndFollows && !commentsToo) return null;
        synchronized (LOCK) {
            load();
            long now = now();
            pruneAll(now);
            long from = windowStart(now);
            String span = MIDNIGHT.equals(resetChoice()) ? "since midnight" : "in the last 24 hours";
            if (!likesAndFollows) return "comments sent " + span + ": " + countSince(comments, from);
            return "likes and follows sent " + span + ": " + countSince(likes, from) + " likes, "
                    + countSince(follows, from) + " follows"
                    + (commentsToo ? ", " + countSince(comments, from) + " comments" : "");
        }
    }

    /** One row a day, oldest first: date, likes, follows, comments, as RFC 4180 with a header. */
    public static String historyCsv() {
        StringBuilder out = new StringBuilder("date,likes,follows,comments\r\n");
        for (Map.Entry<String, int[]> day : history().entrySet()) {
            int[] counts = day.getValue();
            out.append(day.getKey()).append(',').append(counts[0]).append(',').append(counts[1])
                    .append(',').append(counts[2]).append("\r\n");
        }
        return out.toString();
    }

    /** The same rows as a JSON array, under the CSV's column names. */
    public static String historyJson() {
        StringBuilder out = new StringBuilder("[");
        boolean first = true;
        for (Map.Entry<String, int[]> day : history().entrySet()) {
            int[] counts = day.getValue();
            out.append(first ? "\n  {" : ",\n  {");
            first = false;
            FollowLists.appendJsonString(out, "date").append(": ");
            FollowLists.appendJsonString(out, day.getKey()).append(", ");
            FollowLists.appendJsonString(out, "likes").append(": ").append(counts[0]).append(", ");
            FollowLists.appendJsonString(out, "follows").append(": ").append(counts[1]).append(", ");
            FollowLists.appendJsonString(out, "comments").append(": ").append(counts[2]).append('}');
        }
        return out.append(first ? "]\n" : "\n]\n").toString();
    }

    /** How many days the history holds. */
    public static int historyDays() {
        return history().size();
    }

    /** A copy of the day totals, oldest first. */
    static TreeMap<String, int[]> history() {
        synchronized (LOCK) {
            load();
            TreeMap<String, int[]> copy = new TreeMap<>();
            for (Map.Entry<String, int[]> day : days.entrySet()) copy.put(day.getKey(), day.getValue().clone());
            return copy;
        }
    }

    private static boolean counting(String kind) {
        try {
            if (Utils.getContext() == null) return false;
            return COMMENT.equals(kind) ? Settings.COUNT_COMMENTS.get() : Settings.COUNT_LIKES_FOLLOWS.get();
        } catch (Throwable unreadable) {
            return false;
        }
    }

    static int limit(String kind) {
        return number((LIKE.equals(kind) ? Settings.DAILY_LIKE_LIMIT
                : FOLLOW.equals(kind) ? Settings.DAILY_FOLLOW_LIMIT : Settings.DAILY_COMMENT_LIMIT).get());
    }

    static int hourlyLimit(String kind) {
        return number((LIKE.equals(kind) ? Settings.HOURLY_LIKE_LIMIT
                : FOLLOW.equals(kind) ? Settings.HOURLY_FOLLOW_LIMIT : Settings.HOURLY_COMMENT_LIMIT).get());
    }

    static long waitMs() {
        return number(Settings.LIKE_FOLLOW_WAIT.get()) * 1000L;
    }

    private static String resetChoice() {
        try {
            return Settings.COUNT_RESET.get();
        } catch (Throwable unreadable) {
            return "rolling";
        }
    }

    /** The first moment the count covers: 24 hours back, or the start of the local day. */
    static long windowStart(long now) {
        if (MIDNIGHT.equals(resetChoice())) return startOfDay(now);
        return now - DAY_MS + 1;
    }

    static long startOfDay(long now) {
        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(now);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        return day.getTimeInMillis();
    }

    /** The local date a time falls on, as 2026-12-13. */
    static String dayOf(long time) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        return format.format(new Date(time));
    }

    private static int countSince(List<Long> times, long from) {
        int count = 0;
        for (Long at : times) {
            if (at >= from) count++;
        }
        return count;
    }

    private static int number(String value) {
        try {
            return value == null ? 0 : Math.max(0, Integer.parseInt(value.trim()));
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }

    private static List<Long> timesOf(String kind) {
        return LIKE.equals(kind) ? likes : FOLLOW.equals(kind) ? follows : comments;
    }

    private static void pruneAll(long now) {
        prune(likes, now);
        prune(follows, now);
        prune(comments, now);
    }

    /** Keeps the times inside the last day, oldest first, and no more than the cap. */
    static void prune(List<Long> times, long now) {
        for (int index = times.size() - 1; index >= 0; index--) {
            long at = times.get(index);
            if (at > now || now - at >= DAY_MS) times.remove(index);
        }
        while (times.size() > KEEP_AT_MOST) times.remove(0);
    }

    private static void addToDay(String kind, long now) {
        int[] counts = days.get(dayOf(now));
        if (counts == null) {
            counts = new int[3];
            days.put(dayOf(now), counts);
        }
        counts[LIKE.equals(kind) ? 0 : FOLLOW.equals(kind) ? 1 : 2]++;
        while (days.size() > KEEP_DAYS) days.remove(days.firstKey());
    }

    private static void load() {
        if (likes != null) return;
        SharedPreferences preferences = preferences();
        likes = parse(preferences == null ? null : preferences.getString(LIKES_KEY, null));
        follows = parse(preferences == null ? null : preferences.getString(FOLLOWS_KEY, null));
        comments = parse(preferences == null ? null : preferences.getString(COMMENTS_KEY, null));
        days = parseDays(preferences == null ? null : preferences.getString(DAYS_KEY, null));
    }

    private static void save() {
        SharedPreferences preferences = preferences();
        if (preferences == null) return;
        preferences.edit().putString(LIKES_KEY, join(likes)).putString(FOLLOWS_KEY, join(follows))
                .putString(COMMENTS_KEY, join(comments)).putString(DAYS_KEY, joinDays(days)).apply();
    }

    static List<Long> parse(String saved) {
        List<Long> times = new ArrayList<>();
        if (saved == null || saved.isEmpty()) return times;
        for (String part : saved.split(",")) {
            try {
                times.add(Long.parseLong(part.trim()));
            } catch (NumberFormatException unreadable) {
                // A damaged entry is one fewer count, not a lost file.
            }
        }
        Collections.sort(times);
        return times;
    }

    /** "2026-12-12,4,1,0;2026-12-13,9,2,1": a damaged day is skipped, the rest kept. */
    static TreeMap<String, int[]> parseDays(String saved) {
        TreeMap<String, int[]> parsed = new TreeMap<>();
        if (saved == null || saved.isEmpty()) return parsed;
        for (String line : saved.split(";")) {
            String[] fields = line.trim().split(",");
            if (fields.length != 4 || !fields[0].matches("\\d{4}-\\d{2}-\\d{2}")) continue;
            try {
                int[] counts = new int[3];
                for (int index = 0; index < 3; index++) counts[index] = Math.max(0, Integer.parseInt(fields[index + 1]));
                parsed.put(fields[0], counts);
            } catch (NumberFormatException unreadable) {
                // Skipped, as above.
            }
        }
        while (parsed.size() > KEEP_DAYS) parsed.remove(parsed.firstKey());
        return parsed;
    }

    static String joinDays(TreeMap<String, int[]> days) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, int[]> day : days.entrySet()) {
            if (out.length() > 0) out.append(';');
            int[] counts = day.getValue();
            out.append(day.getKey()).append(',').append(counts[0]).append(',').append(counts[1])
                    .append(',').append(counts[2]);
        }
        return out.toString();
    }

    private static String join(List<Long> times) {
        StringBuilder out = new StringBuilder();
        for (Long at : times) {
            if (out.length() > 0) out.append(',');
            out.append(at);
        }
        return out.toString();
    }

    private static SharedPreferences preferences() {
        Context context = Utils.getContext();
        return context == null ? null : context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static long now() {
        Long forTests = nowForTests;
        return forTests != null ? forTests : System.currentTimeMillis();
    }

    private static long uptime() {
        Long forTests = uptimeForTests;
        return forTests != null ? forTests : SystemClock.uptimeMillis();
    }

    /** Forgets what this process read and the wait, keeping the saved file, as a restart does. */
    static void forgetForTests() {
        synchronized (LOCK) {
            likes = null;
            follows = null;
            comments = null;
            days = null;
            lastActionAt = Long.MIN_VALUE;
        }
    }
}
