/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Show when messages were seen (#754): the time in the Inbox's "Seen 2h ago" line, and in the "Seen"
 * under the last message somebody read in an open chat. TikTok counts the first from when you sent the
 * message, since its servers only ever say how far each person has read, never when, and puts no time
 * in the second. This keeps the moment this phone learned that somebody's place in a chat moved on,
 * and puts that in both instead.
 *
 * <p>There are two ways the phone learns it. {@link #pushed} is TikTok's own message that somebody
 * just read a chat, so with TikTok open on the screen its time is the time they read it. Everything
 * else goes through {@link #learned}, which TikTok calls when it catches up on chats: they read it
 * some time before that, so the line says "Seen by" that time. The same goes for a push that comes
 * while TikTok is off the screen or only just back on it, since Android can hold those back for hours,
 * and for one that comes right after the phone got its connection back.
 * A place that was already there the first time this looked has no time at all, and the line is a
 * plain "Seen".
 *
 * <p>The times stay in a file on this phone, and nothing is asked of TikTok or sent to it. With the
 * switch off, nothing is written down and the line is TikTok's own.
 *
 * <p>A group's open chat shows the pictures of whoever read a message there rather than a line, and
 * stays as it is.
 */
@SuppressWarnings("unused")
public final class SeenTimes {
    private static final String HOOK_FAMILY = "seen times";
    public static final String PREFS_NAME = "hushfeed_seen_times";

    /** The most people in chats kept; whoever read something longest ago goes first. */
    static final int MAX_PLACES = 600;
    /** How many of a person's moves in one chat are kept, newest last. */
    static final int MAX_MOVES = 6;
    /** How long TikTok has to have been on the screen, with a connection, before a push counts as arriving right away. */
    static final long SETTLED_MS = 30_000;
    /** A read this far ahead of the message can't be about it. Anything closer is two clocks. */
    private static final long CLOCKS_APART_MS = 5 * 60_000;

    /** How the id of a chat with one person starts. Both people's ids come after it. */
    private static final String ONE_TO_ONE = "0:1:";
    /** TikTok's name for the label under a message that says it was seen. */
    static final String SEEN_LABEL = "READ_STATUS";
    /** What TikTok wrote in the rows of an open chat that hold a time now. */
    private static final Map<TextView, CharSequence> STOCK_ROWS = new WeakHashMap<>();

    /** The moment somebody read up to a message. */
    static final char READ_AT = 'r';
    /** The moment this phone found out they had. */
    static final char READ_BY = 'b';
    /** Already read that far when this first looked, so there is no time to show. */
    static final char NO_TIME = 'n';

    /** Somebody's place in a chat, and when it got there. */
    static final class Move {
        final long index;
        final long at;
        final char kind;

        Move(long index, long at, char kind) {
            this.index = index;
            this.at = at;
            this.kind = kind;
        }
    }

    private SeenTimes() {
    }

    /** TikTok's handler for "somebody read this chat", with the response body it was handed. */
    public static void pushed(@Nullable Object body) {
        try {
            Context context = Utils.getContext();
            if (body == null || context == null || !Settings.SHOW_SEEN_TIMES.get()) return;
            Object read = field(body, "mark_conversation_read_notify");
            if (read == null) return;
            Object uid = field(read, "user_id");
            Object index = field(read, "read_index");
            Object conversation = field(read, "conversation_id");
            if (!(uid instanceof Long) || !(index instanceof Long) || !(conversation instanceof String)) return;
            HookStatus.bound(HOOK_FAMILY, "read push");
            OnScreen.watch(context);
            Online.watch(context);
            move(context, (String) conversation, (Long) uid, (Long) index, System.currentTimeMillis(),
                    OnScreen.settled() && Online.settled() ? READ_AT : READ_BY, true);
        } catch (Throwable error) {
            HookStatus.threw(HOOK_FAMILY, "read push", error);
            Logger.printDebug(() -> "[SeenTimes] a read push was left out: " + error);
        }
    }

    /** TikTok's record of how far each person has read, each time something is put in it. */
    public static void learned(long uid, long index, @Nullable String conversation) {
        try {
            Context context = Utils.getContext();
            if (context == null || !Settings.SHOW_SEEN_TIMES.get()) return;
            HookStatus.bound(HOOK_FAMILY, "read record");
            OnScreen.watch(context);
            Online.watch(context);
            move(context, conversation, uid, index, System.currentTimeMillis(), READ_BY, false);
        } catch (Throwable error) {
            HookStatus.threw(HOOK_FAMILY, "read record", error);
            Logger.printDebug(() -> "[SeenTimes] a read was left out: " + error);
        }
    }

    /**
     * The line under a chat whose last message was seen, or null for TikTok's own. TikTok asks for
     * it each time it draws the chat's row, and {@link #sentAt} right after when this is null.
     */
    @Nullable
    public static CharSequence text(@Nullable Object conversation) {
        try {
            Context context = Utils.getContext();
            if (context == null || conversation == null || !Settings.SHOW_SEEN_TIMES.get()) return null;
            HookStatus.bound(HOOK_FAMILY, "seen line");
            Object message = call(conversation, "getLastShowMessage");
            Object id = call(conversation, "getConversationId");
            if (message == null || !(id instanceof String)) return null;
            return line(context, (String) id, others((String) id, conversation), message);
        } catch (Throwable error) {
            HookStatus.threw(HOOK_FAMILY, "seen line", error);
            Logger.printDebug(() -> "[SeenTimes] left a seen line without a time: " + error);
            return null;
        }
    }

    /**
     * The send time TikTok counts its "Seen 2h ago" from. 0 while the switch is on, which leaves
     * TikTok's plain "Seen": there was no read time to show, and the send time isn't one.
     */
    public static long sentAt(long created) {
        return Utils.getContext() != null && Settings.SHOW_SEEN_TIMES.get() ? 0L : created;
    }

    /**
     * The words under a message in an open chat. TikTok hands over every label it puts there, so
     * only the one saying a message was seen changes, and only when there is a time for it. The words
     * are part of what TikTok compares before it draws a row again.
     */
    @Nullable
    public static CharSequence chatLabel(@Nullable Object message, @Nullable Object kind, @Nullable CharSequence stock) {
        try {
            if (!(kind instanceof Enum) || !SEEN_LABEL.equals(((Enum<?>) kind).name())) return stock;
            CharSequence line = chatLine(message);
            return line == null ? stock : line;
        } catch (Throwable error) {
            HookStatus.threw(HOOK_FAMILY, "chat label", error);
            Logger.printDebug(() -> "[SeenTimes] left a chat's label without a time: " + error);
            return stock;
        }
    }

    /**
     * TikTok's other way to say it, a row holding nothing but the word "Seen", each time it goes under
     * a message. TikTok never writes the word again, so a row that got a time here gets it back.
     */
    public static void chatRow(@Nullable View row, @Nullable Object message) {
        try {
            if (!(row instanceof TextView)) return;
            TextView label = (TextView) row;
            CharSequence line = chatLine(message);
            CharSequence stock = STOCK_ROWS.get(label);
            if (line != null) {
                if (stock == null) STOCK_ROWS.put(label, label.getText());
                label.setText(line);
            } else if (stock != null) {
                label.setText(stock);
                STOCK_ROWS.remove(label);
            }
        } catch (Throwable error) {
            HookStatus.threw(HOOK_FAMILY, "chat row", error);
            Logger.printDebug(() -> "[SeenTimes] left a chat's Seen without a time: " + error);
        }
    }

    /** When the message was seen, for a chat with one person, or null to leave what TikTok shows. */
    @Nullable
    private static CharSequence chatLine(@Nullable Object message) throws Exception {
        Context context = Utils.getContext();
        if (context == null || message == null || !Settings.SHOW_SEEN_TIMES.get()) return null;
        HookStatus.bound(HOOK_FAMILY, "seen in chat");
        Object id = call(message, "getConversationId");
        if (!(id instanceof String) || !((String) id).startsWith(ONE_TO_ONE)) return null;
        return line(context, (String) id, others((String) id, null), message);
    }

    /** When everybody in {@code uids} had read the message, or null with no time for it. */
    @Nullable
    private static CharSequence line(Context context, String conversation, Set<Long> uids, Object message) throws Exception {
        Move seen = seen(context, conversation, uids, ((Number) call(message, "getIndex")).longValue());
        if (seen == null) return null;
        long sent = ((Number) call(message, "getCreatedAt")).longValue();
        if (seen.at + CLOCKS_APART_MS < sent) return null;
        return line(context, seen, System.currentTimeMillis());
    }

    static String line(Context context, Move seen, long now) {
        String when = ActivityLog.moment(context, seen.at, now, !ActivityLog.day(seen.at).equals(ActivityLog.day(now)));
        return seen.kind == READ_BY ? L10n.f(context, "Seen by %s", when) : L10n.f(context, "Seen %s", when);
    }

    /**
     * Writes down that {@code uid} has read {@code conversation} up to {@code index}. A place no
     * further on than the last one changes nothing. With {@code justRead} the place is where they got
     * to right now, so even the first one seen has a time, for the message at that place and no
     * earlier one.
     */
    static synchronized void move(Context context, @Nullable String conversation, long uid, long index, long now,
                                  char kind, boolean justRead) {
        if (conversation == null || conversation.isEmpty() || uid <= 0 || index <= 0) return;
        if (String.valueOf(uid).equals(SignedInUser.id())) return;
        SharedPreferences preferences = preferences(context);
        String key = key(conversation, uid);
        List<Move> moves = parse(preferences.getString(key, null));
        Move last = moves.isEmpty() ? null : moves.get(moves.size() - 1);
        if (last != null && index <= last.index) return;
        if (last == null && justRead) {
            moves.add(new Move(index - 1, now, NO_TIME));
            moves.add(new Move(index, now, kind));
        } else {
            moves.add(new Move(index, now, last == null ? NO_TIME : kind));
        }
        while (moves.size() > MAX_MOVES) moves.remove(0);
        SharedPreferences.Editor editor = preferences.edit();
        if (last == null) dropOldest(preferences, editor);
        editor.putString(key, join(moves)).apply();
    }

    /**
     * When everybody in {@code uids} had read up to {@code index}: the last of them to get there.
     * Null when any of them has no record of it, or none with a time.
     */
    @Nullable
    static Move seen(Context context, String conversation, Set<Long> uids, long index) {
        if (uids.isEmpty() || index <= 0) return null;
        SharedPreferences preferences = preferences(context);
        Move latest = null;
        for (long uid : uids) {
            Move reached = null;
            boolean earlierKnown = false;
            for (Move move : parse(preferences.getString(key(conversation, uid), null))) {
                if (move.index >= index) {
                    reached = move;
                    break;
                }
                earlierKnown = true;
            }
            // The first move kept may not be the one that got there: older ones are dropped.
            if (reached == null || reached.kind == NO_TIME || !earlierKnown) return null;
            if (latest == null || reached.at > latest.at) latest = reached;
        }
        return latest;
    }

    /** Everybody in the chat but you. A one to one chat's id names both. */
    static Set<Long> others(String conversation, @Nullable Object chat) throws Exception {
        String self = SignedInUser.id();
        Set<Long> uids = new LinkedHashSet<>();
        if (self == null) return uids;
        String[] parts = conversation.split(":");
        if (conversation.startsWith(ONE_TO_ONE) && parts.length == 4) {
            uids.add(Long.parseLong(parts[2]));
            uids.add(Long.parseLong(parts[3]));
        } else if (chat != null) {
            Object members = call(chat, "getMemberIds");
            if (members instanceof List) {
                for (Object member : new ArrayList<>((List<?>) members)) {
                    if (member instanceof Long) uids.add((Long) member);
                }
            }
        }
        // A list without you in it isn't this account's chat.
        return uids.remove(Long.parseLong(self)) ? uids : Collections.<Long>emptySet();
    }

    /** Past {@link #MAX_PLACES}, whoever moved on longest ago goes, a tenth at a time. */
    private static void dropOldest(SharedPreferences preferences, SharedPreferences.Editor editor) {
        Map<String, ?> all = preferences.getAll();
        if (all.size() < MAX_PLACES) return;
        List<Object[]> places = new ArrayList<>();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            List<Move> moves = parse(entry.getValue() instanceof String ? (String) entry.getValue() : null);
            places.add(new Object[]{entry.getKey(), moves.isEmpty() ? 0L : moves.get(moves.size() - 1).at});
        }
        Collections.sort(places, (a, b) -> Long.compare((Long) a[1], (Long) b[1]));
        int gone = all.size() - MAX_PLACES + MAX_PLACES / 10;
        for (Object[] place : places.subList(0, Math.min(gone, places.size()))) editor.remove((String) place[0]);
    }

    private static String key(String conversation, long uid) {
        return conversation + "|" + uid;
    }

    /** The moves as they were written down. A damaged one is skipped. */
    static List<Move> parse(@Nullable String kept) {
        List<Move> moves = new ArrayList<>();
        if (kept == null || kept.isEmpty()) return moves;
        for (String part : kept.split(",")) {
            String[] fields = part.split("/");
            if (fields.length != 3 || fields[2].length() != 1) continue;
            try {
                moves.add(new Move(Long.parseLong(fields[0]), Long.parseLong(fields[1]), fields[2].charAt(0)));
            } catch (NumberFormatException damaged) {
                Logger.printInfo(() -> "[SeenTimes] skipped a damaged entry");
            }
        }
        return moves;
    }

    private static String join(List<Move> moves) {
        StringBuilder text = new StringBuilder();
        for (Move move : moves) {
            if (text.length() > 0) text.append(',');
            text.append(move.index).append('/').append(move.at).append('/').append(move.kind);
        }
        return text.toString();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static Object call(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }

    private static Object field(Object owner, String name) throws Exception {
        return owner.getClass().getField(name).get(owner);
    }

    private static boolean settled(long since) {
        return since > 0 && SystemClock.elapsedRealtime() - since >= SETTLED_MS;
    }

    /**
     * How long the phone has had a working connection. What people read during a gap reaches TikTok
     * once the gap ends, and losing one of two networks makes TikTok connect again too. A phone that
     * won't say counts as never connected, so the line says "Seen by".
     */
    static final class Online extends ConnectivityManager.NetworkCallback {
        private static final Set<Network> WORKING = new HashSet<>();
        private static boolean watching;
        /** When the connection came up or last changed, by the clock that runs through sleep, or 0 with none. */
        private static volatile long since;

        static void watch(Context context) {
            synchronized (WORKING) {
                if (watching) return;
                watching = true;
            }
            try {
                ConnectivityManager networks = (ConnectivityManager) context.getApplicationContext()
                        .getSystemService(Context.CONNECTIVITY_SERVICE);
                // Android reports the networks that are already up as soon as this is registered.
                networks.registerNetworkCallback(new NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                        .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        .build(), new Online());
            } catch (RuntimeException error) {
                Logger.printInfo(() -> "[SeenTimes] can't follow the connection, so every read says by: " + error);
            }
        }

        static boolean settled() {
            return SeenTimes.settled(since);
        }

        /** Stands in for a connection that came up at this time, or for none with 0. */
        static void upSinceForTests(long at) {
            synchronized (WORKING) {
                watching = true;
                WORKING.clear();
                since = at;
            }
        }

        @Override
        public void onAvailable(@NonNull Network network) {
            synchronized (WORKING) {
                if (WORKING.isEmpty()) since = SystemClock.elapsedRealtime();
                WORKING.add(network);
            }
        }

        @Override
        public void onLost(@NonNull Network network) {
            synchronized (WORKING) {
                WORKING.remove(network);
                since = WORKING.isEmpty() ? 0 : SystemClock.elapsedRealtime();
            }
        }
    }

    /**
     * How long TikTok has been on the screen. Android freezes an app that isn't, and hands it what
     * came in meanwhile once it's back, so a push only says when somebody read a message while
     * TikTok has been open for a bit.
     */
    static final class OnScreen implements Application.ActivityLifecycleCallbacks {
        private static final Map<Activity, Boolean> SHOWN = Collections.synchronizedMap(new WeakHashMap<>());
        private static volatile boolean watching;
        /** When the first screen came up, by the clock that runs through sleep, or 0 with none. */
        private static volatile long since;

        static void watch(Context context) {
            if (watching) return;
            synchronized (SHOWN) {
                if (watching) return;
                Context application = context.getApplicationContext();
                if (!(application instanceof Application)) return;
                watching = true;
                ((Application) application).registerActivityLifecycleCallbacks(new OnScreen());
                // A screen that is already up doesn't say so again, so the count starts here.
                ActivityManager.RunningAppProcessInfo state = new ActivityManager.RunningAppProcessInfo();
                ActivityManager.getMyMemoryState(state);
                if (state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
                    since = SystemClock.elapsedRealtime();
                }
            }
        }

        static boolean settled() {
            return SeenTimes.settled(since);
        }

        /** Stands in for a screen that came up at this time, or for none with 0. */
        static void upSinceForTests(long at) {
            watching = true;
            since = at;
            SHOWN.clear();
        }

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            SHOWN.put(activity, true);
            if (since == 0) since = SystemClock.elapsedRealtime();
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            SHOWN.remove(activity);
            if (SHOWN.isEmpty()) since = 0;
        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
        }

        @Override
        public void onActivityPaused(@NonNull Activity activity) {
        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
        }

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {
        }
    }
}
