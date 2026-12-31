/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateFormat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.spoof.region.RegionSpoof;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keeps message streaks going: one message per selected chat every day at a set time.
 *
 * <p>An alarm wakes {@link AutoStreakReceiver}, which the patch adds to the manifest switched
 * off and which is only switched on while this is. The receiver starts TikTok's messaging when
 * the process was not running and hands the message to TikTok's notification quick reply, the
 * same path a reply typed into a notification takes (see {@link StreakMessenger}). Opening
 * TikTok sends a message the alarm missed, and puts the alarm back after a reboot, an update or
 * a force stop that cleared it.
 *
 * <p>Nothing goes out because a setting changed. Turning the switch on, or moving the time, after
 * today's time has passed makes tomorrow the first day; Send it now is there for today.
 *
 * <p>Message every chat with a streak (#626) adds the chats TikTok's own contacts file says have one
 * to the ones entered. The day's first send reads the list, and it stands for the day: the retries,
 * the alarm and the settings row all work from the same names. Each of those chats goes through the
 * same journal, so it gets the one message a day an entered chat gets.
 */
public final class AutoStreak {
    static final String ACTION_SEND = "app.morphe.extension.tiktok.inbox.AUTO_STREAK";
    /** Android's word that a working connection is back, for a send that waited for one (#626). */
    static final String ACTION_ONLINE = "app.morphe.extension.tiktok.inbox.AUTO_STREAK_ONLINE";
    /** The day the wait for a connection was for. */
    static final String EXTRA_DAY = "day";
    /** Between the first failed try and the next. Each wait after that is twice as long. */
    static final long RETRY_MILLIS = 15 * 60_000L;
    /** The longest wait between two tries. */
    static final long LONGEST_RETRY_MILLIS = 4 * 60 * 60_000L;
    /** Tries an alarm makes in one day. Opening TikTok tries again past it. */
    static final int TRIES_PER_DAY = 6;
    /** How many missed tries the Missed messages row keeps. */
    static final int MISSED_KEPT = 30;
    /**
     * Short messages that come with Hushfeed, for Add built-in messages (#637). Emoji, so they
     * read the same whatever language the friend uses.
     */
    static final List<String> BUILT_IN_MESSAGES = java.util.Collections.unmodifiableList(Arrays.asList(
            "🔥", "🔥🔥", "🔥🔥🔥", "👋", "😄", "🙌", "💯", "✨", "😎", "👊"));
    /** An alarm's whole send, inside the minute Android gives a receiver that holds its broadcast. */
    static final long ALARM_BUDGET_MILLIS = 45_000L;
    /** A send from an open app or the settings row, which nothing is timing. */
    static final long OPEN_BUDGET_MILLIS = 60_000L;
    /** How early an alarm may land and still count as on time. */
    static final long EARLY_MILLIS = 60_000L;
    /**
     * How long after TikTok opens a message waits. The launch starts messaging only once its
     * first screen has settled, and the quick reply drops a message handed over before then.
     */
    static final long LAUNCH_SETTLE_MILLIS = 30_000L;
    private static final int REQUEST_CODE = 0x5154;
    private static final int ONLINE_REQUEST_CODE = 0x5155;

    // SENT is read only from the old journal, which used it for a queued dispatch.
    enum Result { NONE, SENT, DISPATCHING, DISPATCHED, UNCONFIRMED, PARTIAL,
        NO_RECIPIENT, SIGNED_OUT, NOT_FOUND, OTHER_ACCOUNT, NOT_READY, FAILED }

    private static final AtomicBoolean sending = new AtomicBoolean();
    /**
     * Whether the last run handed messages over until its time was up, with chats still waiting.
     * Set and read by the one run that holds {@link #sending}.
     */
    private static boolean ranOutSending;
    /** Send it now's wait for a connection in this process, or null. */
    private static ConnectivityManager.NetworkCallback tapWait;

    /** So a test can fix the clock the day and the alarm are worked out from. */
    static volatile Long nowForTests;

    /**
     * Whether TikTok's main screen has been created in this process, whose launch starts
     * messaging. A process an alarm started has had no launch and starts it here.
     */
    static volatile boolean openedHere;
    /** When that was, in {@link SystemClock#elapsedRealtime}. */
    private static volatile long openedAt;
    /** Whether this process has set messaging up and started it itself. */
    private static boolean startedHere;

    private AutoStreak() {}

    /** What {@link Settings#AUTO_STREAK_STATE} holds, one field per line of a bar-separated row. */
    static final class State {
        /** Legacy field name: the last dispatch day, not proof of delivery. */
        String sentDay = "";
        /** The day {@link #tries} counts. */
        String tryDay = "";
        int tries;
        Result result = Result.NONE;
        long resultAt;
        /** When the switch went on or the time moved. A time before it waits for tomorrow. */
        long activeSince;
        /** The uid of the account the recipient was entered on, or empty until one is seen. */
        String owner = "";
        /**
         * The handles {@link #sentDay}'s dispatches were reserved for, lowercase, comma separated. Empty on a
         * row written before this was kept, which reads as whoever is entered now.
         */
        String sentTo = "";
        /** Account and handle to its own attempts and resolved conversation. */
        final Map<String, RecipientState> recipients = new LinkedHashMap<>();

        static State parse(String text) {
            State state = new State();
            if (text == null || text.isEmpty()) return state;
            String[] parts = text.split("\\|", 10);
            if (parts.length < 8 || !("1".equals(parts[0]) || "2".equals(parts[0]))) return state;
            try {
                state.sentDay = parts[1];
                state.tryDay = parts[2];
                state.tries = Integer.parseInt(parts[3]);
                state.result = readResult(parts[4]);
                state.resultAt = Long.parseLong(parts[5]);
                state.activeSince = Long.parseLong(parts[6]);
                state.owner = parts[7];
                if (parts.length > 8) state.sentTo = parts[8];
                if ("2".equals(parts[0])) {
                    if (parts.length != 10) return new State();
                    JSONObject records = new JSONObject(parts[9]);
                    for (java.util.Iterator<String> keys = records.keys(); keys.hasNext();) {
                        String key = keys.next();
                        state.recipients.put(key, RecipientState.parse(records.getJSONArray(key)));
                    }
                }
            } catch (RuntimeException | JSONException unreadable) {
                // A row this build cannot read starts over rather than guessing at a field.
                return new State();
            }
            return state;
        }

        String format() {
            JSONObject records = new JSONObject();
            try {
                for (Map.Entry<String, RecipientState> entry : recipients.entrySet()) {
                    records.put(entry.getKey(), entry.getValue().format());
                }
            } catch (JSONException impossible) {
                throw new IllegalStateException("Could not encode streak state", impossible);
            }
            return "2|" + sentDay + "|" + tryDay + "|" + tries + "|" + result.name() + "|"
                    + resultAt + "|" + activeSince + "|" + owner + "|" + sentTo + "|" + records;
        }

        int triesOn(String day) {
            return day.equals(tryDay) ? tries : 0;
        }

        /** Whether a dispatch was reserved for {@code handle} on {@code day}. */
        boolean sentOn(String day, String handle) {
            if (!day.equals(sentDay)) return false;
            if (sentTo.isEmpty()) return true;
            return Arrays.asList(sentTo.split(",")).contains(handle.toLowerCase(Locale.ROOT));
        }

        /** Keeps the legacy handle ledger alongside the per-conversation journal. */
        void markSent(String day, String handle) {
            if (!day.equals(sentDay)) {
                sentDay = day;
                sentTo = "";
            }
            String key = handle.toLowerCase(Locale.ROOT);
            if (!Arrays.asList(sentTo.split(",")).contains(key)) {
                sentTo = sentTo.isEmpty() ? key : sentTo + "," + key;
            }
        }

        RecipientState recipient(String handle) {
            return recipients.get(owner + ":" + handle.toLowerCase(Locale.ROOT));
        }

        RecipientState record(String handle) {
            return record(owner, handle);
        }

        RecipientState record(String account, String handle) {
            String key = account + ":" + handle.toLowerCase(Locale.ROOT);
            RecipientState record = recipients.get(key);
            if (record == null) {
                record = new RecipientState();
                record.activeSince = activeSince;
                if (account.equals(owner) && sentOn(day(now()), handle)) {
                    record.dispatchDay = sentDay;
                    record.result = Result.DISPATCHED;
                    record.resultAt = resultAt;
                }
                recipients.put(key, record);
            }
            return record;
        }

        RecipientState dispatched(String day, String conversation) {
            for (Map.Entry<String, RecipientState> entry : recipients.entrySet()) {
                RecipientState record = entry.getValue();
                if (entry.getKey().startsWith(owner + ":") && day.equals(record.dispatchDay)
                        && conversation.equals(record.conversation)) return record;
            }
            return null;
        }
    }

    static final class RecipientState {
        long activeSince;
        String conversation = "";
        /** A durable reservation, not proof the message arrived. */
        String dispatchDay = "";
        String tryDay = "";
        int tries;
        Result result = Result.NONE;
        long resultAt;

        static RecipientState parse(JSONArray row) throws JSONException {
            RecipientState record = new RecipientState();
            record.activeSince = row.getLong(0);
            record.conversation = row.getString(1);
            record.dispatchDay = row.getString(2);
            record.tryDay = row.getString(3);
            record.tries = row.getInt(4);
            record.result = readResult(row.getString(5));
            record.resultAt = row.getLong(6);
            return record;
        }

        JSONArray format() {
            return new JSONArray().put(activeSince).put(conversation).put(dispatchDay).put(tryDay)
                    .put(tries).put(result.name()).put(resultAt);
        }

        int triesOn(String day) {
            return day.equals(tryDay) ? tries : 0;
        }

        void note(String day, Result outcome, boolean count) {
            if (count) {
                if (!day.equals(tryDay)) {
                    tryDay = day;
                    tries = 0;
                }
                tries++;
            }
            result = outcome;
            resultAt = now();
        }
    }

    /** What {@link Settings#AUTO_STREAK_FOUND} holds: the chats with a streak and when they were read. */
    static final class Found {
        /** The day a send read them, or empty for a look ahead from the settings page. */
        String day = "";
        /** The uid of the account they belong to. */
        String account = "";
        /** When the switch went on. A time before it waits for tomorrow. */
        long since;
        List<String> handles = new ArrayList<>();

        static Found parse(String text) {
            Found found = new Found();
            String[] parts = text == null ? new String[0] : text.split("\\|", 4);
            if (parts.length != 4) return found;
            try {
                found.since = Long.parseLong(parts[2]);
            } catch (NumberFormatException unreadable) {
                return found;
            }
            found.day = parts[0];
            found.account = parts[1];
            for (String handle : parts[3].split(",")) if (!handle.isEmpty()) found.handles.add(handle);
            return found;
        }

        String format() {
            return day + "|" + account + "|" + since + "|" + TextUtils.join(",", handles);
        }
    }

    static Found found() {
        return Found.parse(Settings.AUTO_STREAK_FOUND.get());
    }

    static long now() {
        Long forTests = nowForTests;
        return forTests != null ? forTests : System.currentTimeMillis();
    }

    private static Result readResult(String text) {
        Result result = Result.valueOf(text);
        return result == Result.SENT ? Result.DISPATCHED : result;
    }

    static synchronized State state() {
        return State.parse(Settings.AUTO_STREAK_STATE.get());
    }

    private static synchronized boolean save(State state) {
        return Settings.AUTO_STREAK_STATE.save(state.format());
    }

    /** The day {@code millis} falls on, in the phone's time zone. */
    static String day(long millis) {
        Calendar calendar = Calendar.getInstance(RegionSpoof.phoneTimeZone());
        calendar.setTimeInMillis(millis);
        return String.format(Locale.US, "%04d-%02d-%02d", calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH));
    }

    /** {@code minute} after midnight on the day {@code now} falls on, {@code days} later. */
    static long at(long now, int minute, int days) {
        Calendar calendar = Calendar.getInstance(RegionSpoof.phoneTimeZone());
        calendar.setTimeInMillis(now);
        calendar.add(Calendar.DAY_OF_YEAR, days);
        calendar.set(Calendar.HOUR_OF_DAY, minute / 60);
        calendar.set(Calendar.MINUTE, minute % 60);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private static final int MINUTES_A_DAY = 24 * 60;

    /** The minute after midnight each day's message is set for, by the day it goes on. */
    interface Times {
        int minuteOn(String day);

        /** The times the chat {@code handle} gets: the same as everyone's unless each has its own. */
        default Times forChat(String handle) {
            return this;
        }
    }

    static Times fixed(int minute) {
        return day -> minute;
    }

    /**
     * The times the settings ask for: When to send every day or, with Random time each day on,
     * a minute from it to Latest time worked out from the day itself, so it stays put all day
     * and moves the next (#507). With A different time for each chat on as well, each chat works
     * its minute out from its own name too, so the messages don't all go in the same minute (#637).
     */
    static Times times() {
        int earliest = Settings.AUTO_STREAK_MINUTE.get();
        if (!Settings.AUTO_STREAK_RANDOM.get()) return fixed(earliest);
        int latest = Settings.AUTO_STREAK_LATEST_MINUTE.get();
        long seed = installSeed();
        if (!Settings.AUTO_STREAK_RANDOM_EACH.get()) return day -> randomMinute(day, earliest, latest, seed);
        return new Times() {
            @Override public int minuteOn(String day) {
                return randomMinute(day, earliest, latest, seed);
            }

            @Override public Times forChat(String handle) {
                long own = seed ^ chatSalt(handle);
                return day -> randomMinute(day, earliest, latest, own);
            }
        };
    }

    /** Whether each chat has a time of its own, which can still be ahead when another's has come. */
    static boolean eachChatOwnTime() {
        return Settings.AUTO_STREAK_RANDOM.get() && Settings.AUTO_STREAK_RANDOM_EACH.get();
    }

    /** Spreads one chat's name over a seed, so two chats on one phone get different picks. */
    static long chatSalt(String handle) {
        return 0xD1B54A32D192ED03L * handle.toLowerCase(Locale.ROOT).hashCode();
    }

    /** SplitMix64's finalizer over a seed and a day, so neighboring days don't step evenly. */
    private static long mix(long seed, String day) {
        long z = seed + 0x9E3779B97F4A7C15L * day.hashCode();
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /**
     * A minute from {@code earliest} to {@code latest}, both included, always the same for one
     * day and seed. A {@code latest} before {@code earliest} runs past midnight, so 23:00 to
     * 02:00 gives that day's late evening or its early morning, one time per calendar day
     * (rimixyz, PR #510). A window that ends where it starts is just {@code earliest}.
     */
    static int randomMinute(String day, int earliest, int latest, long seed) {
        if (latest == earliest) return earliest;
        int length = Math.floorMod(latest - earliest, MINUTES_A_DAY) + 1;
        return (earliest + (int) Math.floorMod(mix(seed, day), (long) length)) % MINUTES_A_DAY;
    }

    /**
     * When TikTok was installed on this phone, so two phones with the same window don't share
     * each day's time. Zero when it can't be read, which still varies by day.
     */
    private static long installSeed() {
        Context context = Utils.getContext();
        if (context == null) return 0;
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).firstInstallTime;
        } catch (PackageManager.NameNotFoundException ex) {
            return 0;
        }
    }

    /** The time {@code times} sets for the day {@code now} falls on, {@code days} later. */
    static long at(long now, Times times, int days) {
        return at(now, times.minuteOn(day(at(now, 0, days))), days);
    }

    /** Whether today's message still has to go and its time has come. */
    static boolean isDue(State state, long now, int minute) {
        return isDue(state, now, fixed(minute));
    }

    static boolean isDue(State state, long now, Times times) {
        String day = day(now);
        List<String> handles = recipients();
        if (handles.isEmpty()) {
            if (noStreakOn(day)) return false;
            long today = at(now, times, 0);
            return now >= today - EARLY_MILLIS && today >= activeSince(state) && !state.sentOn(day, "");
        }
        for (String handle : handles) {
            long today = at(now, times.forChat(handle), 0);
            if (now >= today - EARLY_MILLIS && pending(state, day, today, handle)) return true;
        }
        return false;
    }

    /**
     * Whether the chat {@code handle} still needs the message of {@code day}, whose time for it
     * is {@code today}: that time is one this setup covers and no dispatch was reserved for it.
     */
    private static boolean pending(State state, String day, long today, String handle) {
        if (today < state.activeSince || wasDispatched(state, day, handle)) return false;
        RecipientState record = state.recipient(handle);
        return record == null || (today >= record.activeSince && !day.equals(record.dispatchDay));
    }

    private static boolean wasDispatched(State state, String day, String handle) {
        if (!state.sentOn(day, handle)) return false;
        // The original journal had one recipient and no handle. It did not message a list.
        return !state.sentTo.isEmpty()
                || handle.equalsIgnoreCase(StreakMessenger.handleOf(Settings.AUTO_STREAK_RECIPIENT.get()));
    }

    /** The chats entered. */
    private static List<String> entered() {
        return StreakMessenger.handlesOf(Settings.AUTO_STREAK_RECIPIENT.get());
    }

    /** Everyone a message goes to: the chats entered, then the ones with a streak when they're asked for. */
    private static List<String> recipients() {
        if (!Settings.AUTO_STREAK_EVERYONE.get()) return entered();
        Set<String> all = new LinkedHashSet<>(entered());
        all.addAll(found().handles);
        return new ArrayList<>(all);
    }

    /** Whether {@code day}'s look at the streaks is done and found none, so there's nobody to retry for. */
    private static boolean noStreakOn(String day) {
        return Settings.AUTO_STREAK_EVERYONE.get() && day.equals(found().day);
    }

    /** With nobody entered or found yet: since when a time counts, the switch for every chat included. */
    private static long activeSince(State state) {
        return Settings.AUTO_STREAK_EVERYONE.get() ? Math.max(state.activeSince, found().since) : state.activeSince;
    }

    /**
     * Reads the chats with a streak for {@code today}, once. A contacts file that can't be read
     * leaves the last list standing, and the next try looks again.
     */
    private static synchronized void findStreaks(Context context, String self, String today) {
        Found found = found();
        if (today.equals(found.day) && self.equals(found.account)) return;
        List<String> chats = StreakContacts.withStreak(context, self, now() / 1000);
        if (chats == null) {
            Logger.printInfo(() -> "Auto streak: can't read which chats have a streak");
            return;
        }
        found.day = today;
        found.account = self;
        found.handles = chats;
        Settings.AUTO_STREAK_FOUND.save(found.format());
        Logger.printInfo(() -> "Auto streak: chats with a streak today: " + chats.size());
    }

    /**
     * When the alarm should next go off: the soonest of each chat's time today while it is
     * ahead, a retry while a chat's message is late and tries are left, and tomorrow's times.
     */
    static long nextAlarm(State state, long now, int minute) {
        return nextAlarm(state, now, fixed(minute));
    }

    static long nextAlarm(State state, long now, Times times) {
        List<String> handles = recipients();
        if (handles.isEmpty()) {
            long today = at(now, times, 0);
            if (today >= activeSince(state) && !noStreakOn(day(now)) && !state.sentOn(day(now), "")) {
                if (now < today - EARLY_MILLIS) return today;
                long retry = retryAfter(now, state.triesOn(day(now)), TRIES_PER_DAY);
                if (retry != 0) return retry;
            }
            return at(now, times, 1);
        }
        long next = Long.MAX_VALUE;
        for (String handle : handles) {
            next = Math.min(next, at(now, times.forChat(handle), 1));
            long sooner = nextTry(state, now, times, handle);
            if (sooner != 0) next = Math.min(next, sooner);
        }
        return next;
    }

    /** When the chat {@code handle} is next tried today, or 0 when it isn't today. */
    static long nextTry(State state, long now, Times times, String handle) {
        String day = day(now);
        long today = at(now, times.forChat(handle), 0);
        if (!pending(state, day, today, handle)) return 0;
        if (now < today - EARLY_MILLIS) return today;
        RecipientState record = state.recipient(handle);
        if (record != null && record.triesOn(day) >= TRIES_PER_DAY) return 0;
        // A run that runs out of time before its first recipient counts no recipient's try,
        // so the day's runs are capped too. That cap still leaves each recipient its own tries.
        return retryAfter(now, state.triesOn(day), TRIES_PER_DAY * recipients().size());
    }

    /**
     * The retry after the day's {@code runs} alarm tries, or 0 once they reach {@code cap} or the
     * retry would fall on the next day, which has a time of its own.
     */
    private static long retryAfter(long now, int runs, int cap) {
        if (runs >= cap) return 0;
        long retry = now + retryDelay(runs);
        return day(retry).equals(day(now)) ? retry : 0;
    }

    /**
     * How long the next try waits after the day's {@code runs} tries: a quarter of an hour after
     * the first, then twice as long each time up to four hours. Four tries a quarter of an hour
     * apart all fell inside one hour, and a phone asleep or offline that long missed the day (#637).
     */
    static long retryDelay(int runs) {
        return Math.min(RETRY_MILLIS << Math.min(Math.max(runs - 1, 0), 4), LONGEST_RETRY_MILLIS);
    }

    // ---------------------------------------------------------------------------------------
    // Entry points.

    /** From TikTok's main activity: puts the alarm back, and sends a message the alarm missed. */
    public static void onAppOpened(Activity activity) {
        if (!openedHere) {
            openedHere = true;
            openedAt = SystemClock.elapsedRealtime();
        }
        final Context context = activity.getApplicationContext();
        LogBufferManager.registerReportSection(Report.INSTANCE);
        onSendThread(() -> {
            try {
                reconcile(context);
                if (Settings.AUTO_STREAK.get()
                        && isDue(state(), now(), times())) {
                    run(context, OPEN_BUDGET_MILLIS, false);
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Auto streak: app open failed", ex);
            }
        });
    }

    /** Both the direct quick reply and its suspended continuation retain this receiver. */
    public static void quickReplyAnswered(Object receiver, Object result) {
        try {
            StreakMessenger.quickReplyAnswered(receiver, result);
        } catch (RuntimeException | LinkageError unreadable) {
            Logger.printException(() -> "Auto streak: TikTok's answer unreadable", unreadable);
        }
    }

    /** From the quick reply, as it hands the message to TikTok's older sender, which never answers. */
    public static void quickReplyHandedOver(Object receiver) {
        try {
            StreakMessenger.quickReplyHandedOver(receiver);
        } catch (RuntimeException | LinkageError unreadable) {
            Logger.printException(() -> "Auto streak: the older sender's hand-off unreadable", unreadable);
        }
    }

    /**
     * From {@link AutoStreakReceiver}: an alarm, a reboot, an update, a clock change or a working
     * connection coming back.
     */
    static void onReceive(Context context, Intent intent, BroadcastReceiver.PendingResult pending) {
        final Context app = context.getApplicationContext();
        onSendThread(() -> {
            try {
                Logger.printInfo(() -> "Auto streak: woken by " + intent.getAction());
                if (!Settings.AUTO_STREAK.get()) {
                    reconcile(app);
                    return;
                }
                if (ACTION_ONLINE.equals(intent.getAction())
                        && !day(now()).equals(intent.getStringExtra(EXTRA_DAY))) {
                    // Back online on another day, which has an alarm of its own.
                    stopWaitingForConnection(app);
                    reconcile(app);
                    return;
                }
                alarmRun(app);
            } catch (Exception ex) {
                Logger.printException(() -> "Auto streak: alarm failed", ex);
            } finally {
                if (pending != null) pending.finish();
            }
        });
    }

    /**
     * An alarm's send, or a wait for a working connection when the phone has none (#626). TikTok
     * takes a message offline and sends it whenever the phone is back, hours late, so the wait
     * sends it then instead. A wait costs none of the day's tries, and the alarm still comes back
     * for another look in case Android's word never comes.
     */
    static void alarmRun(Context context) {
        if (!isDue(state(), now(), times())) {
            stopWaitingForConnection(context);
            reconcile(context);
            return;
        }
        if (!online(context)) {
            Logger.printInfo(() -> "Auto streak: no working connection, waiting for one");
            waitForConnection(context);
            reconcile(context);
            return;
        }
        stopWaitingForConnection(context);
        run(context, ALARM_BUDGET_MILLIS, true);
    }

    /**
     * From the settings rows, once a change has been saved. {@code fresh} is true when the
     * switch went on or the time moved, which makes a time already past today wait for tomorrow.
     */
    public static void settingsChanged(Context context, boolean fresh) {
        final Context app = context.getApplicationContext();
        LogBufferManager.registerReportSection(Report.INSTANCE);
        if (fresh) {
            synchronized (AutoStreak.class) {
                State state = state();
                state.activeSince = now();
                save(state);
            }
        }
        Utils.runOnBackgroundThread(() -> reconcile(app));
    }

    /**
     * From the recipient row, once saved, with what it held before: the account signed in now
     * is the one that sends.
     */
    public static void recipientChanged(Context context, String before) {
        synchronized (AutoStreak.class) {
            State state = state();
            migrateLegacyRecipient(state, before);
            String self = SignedInUser.id();
            boolean differentAccount = bindAccount(state, self);
            if (differentAccount && Settings.AUTO_STREAK_EVERYONE.get()) {
                // The other account's friends. The next send reads this one's.
                Found found = new Found();
                found.account = self;
                found.since = now();
                Settings.AUTO_STREAK_FOUND.save(found.format());
            }
            List<String> previous = StreakMessenger.handlesOf(before);
            for (String handle : entered()) {
                RecipientState record = state.record(handle);
                // Adding someone after today's time must not postpone another person's retry.
                if (differentAccount || !previous.contains(handle)) record.activeSince = now();
            }
            save(state);
        }
        settingsChanged(context, false);
    }

    /** Makes {@code self} the account that sends, and whether that's a change. */
    private static boolean bindAccount(State state, String self) {
        if (self == null || self.equals(state.owner)) return false;
        // Keep a legacy dispatch under its original account before clearing its ledger.
        for (String handle : state.sentTo.split(",")) {
            if (!handle.isEmpty()) state.record(handle);
        }
        state.owner = self;
        state.sentDay = "";
        state.sentTo = "";
        return true;
    }

    /**
     * From the Message every chat with a streak row, once saved. Turned on, it looks at the streaks
     * right away so the row can say how many there are, off the main thread, and a time already past
     * today waits for tomorrow, like the main switch. {@code done} runs on the main thread after.
     */
    public static void everyoneChanged(Context context, Runnable done) {
        final Context app = context.getApplicationContext();
        LogBufferManager.registerReportSection(Report.INSTANCE);
        Utils.runOnBackgroundThread(() -> {
            if (Settings.AUTO_STREAK_EVERYONE.get()) lookAhead(app);
            reconcile(app);
            Utils.runOnMainThread(done);
        });
    }

    private static synchronized void lookAhead(Context app) {
        State state = state();
        migrateLegacyRecipient(state, Settings.AUTO_STREAK_RECIPIENT.get());
        String self = SignedInUser.id();
        List<String> entered = entered();
        if (bindAccount(state, self)) {
            for (String handle : entered) state.record(handle).activeSince = now();
        }
        Found found = new Found();
        found.since = now();
        List<String> chats = StreakContacts.withStreak(app, self, now() / 1000);
        if (chats != null) {
            found.account = self;
            found.handles = chats;
        }
        for (String handle : found.handles) {
            if (!entered.contains(handle)) state.record(handle).activeSince = found.since;
        }
        Settings.AUTO_STREAK_FOUND.save(found.format());
        save(state);
    }

    private static void migrateLegacyRecipient(State state, String typed) {
        if (state.sentTo.isEmpty() && !state.sentDay.isEmpty()) {
            state.sentTo = StreakMessenger.handleOf(typed).toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Callback for {@link #sendNow}, on the main thread. A tap while offline hears twice: that it
     * waits, then how the send went once the phone is back online.
     */
    public interface Done {
        void sent(String toast);
    }

    /** From the Send it now row: today's message, straight away. */
    public static void sendNow(Context context, Done done) {
        final Context app = context.getApplicationContext();
        if (!sending.compareAndSet(false, true)) {
            done.sent(L10n.t(app, "A message is already on its way"));
            return;
        }
        if (!online(app)) {
            // Handed to TikTok now, it would sit in the chat until the phone is back (#626).
            sending.set(false);
            sendWhenOnline(app, done);
            done.sent(L10n.t(app, "You're offline. It'll send once you're online."));
            return;
        }
        onSendThread(() -> {
            final String toast = tapSend(app);
            Utils.runOnMainThread(() -> done.sent(toast));
        });
    }

    /** Send it now's try, once {@link #sending} is held, and what its toast says. */
    private static String tapSend(Context app) {
        Result result;
        try {
            result = attempt(app, OPEN_BUDGET_MILLIS, false, true);
            if (result != Result.NONE) finish(result);
            reconcile(app);
        } finally {
            sending.set(false);
        }
        return attemptLine(app, result);
    }

    /**
     * Sends Send it now's message once a working connection is up, the same day only, and hands
     * {@code done} how it went. A tap goes ahead of the day's time, which the receiver's wake for
     * the alarm waits for, and comes from someone in TikTok, so this process waits.
     */
    private static synchronized void sendWhenOnline(Context app, Done done) {
        ConnectivityManager networks = networks(app);
        if (networks == null || tapWait != null) return;
        final String day = day(now());
        ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                if (!stopTapWait(app, this)) return;
                if (!day.equals(day(now())) || !sending.compareAndSet(false, true)) return;
                onSendThread(() -> {
                    final String toast = tapSend(app);
                    Utils.runOnMainThread(() -> done.sent(toast));
                });
            }
        };
        try {
            networks.registerNetworkCallback(workingConnection(), callback);
            tapWait = callback;
        } catch (RuntimeException refused) {
            Logger.printInfo(() -> "Auto streak: can't wait for a connection: " + refused);
        }
    }

    /** Ends {@code callback}'s wait, and whether it was still the one waiting. */
    private static synchronized boolean stopTapWait(Context app, ConnectivityManager.NetworkCallback callback) {
        if (tapWait != callback) return false;
        tapWait = null;
        try {
            ConnectivityManager networks = networks(app);
            if (networks != null) networks.unregisterNetworkCallback(callback);
        } catch (RuntimeException gone) {
            Logger.printInfo(() -> "Auto streak: the connection wait was already gone: " + gone);
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------
    // The connection.

    /**
     * Whether the phone has a connection Android checked reaches the internet. A phone that won't
     * say counts as online, which is how it was before this was asked.
     */
    static boolean online(Context context) {
        try {
            ConnectivityManager networks = networks(context);
            if (networks == null) return true;
            Network network = networks.getActiveNetwork();
            NetworkCapabilities caps = network == null ? null : networks.getNetworkCapabilities(network);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (RuntimeException unreadable) {
            Logger.printInfo(() -> "Auto streak: can't read the connection: " + unreadable);
            return true;
        }
    }

    private static ConnectivityManager networks(Context context) {
        return (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    /** A connection Android checked reaches the internet, a VPN's included. */
    private static NetworkRequest workingConnection() {
        return new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build();
    }

    /**
     * Has Android wake the receiver with {@link #ACTION_ONLINE} once a working connection is up.
     * It comes through even when Android has stopped TikTok since, which a callback in this
     * process would not. Asking again replaces the last request.
     */
    private static void waitForConnection(Context context) {
        ConnectivityManager networks = networks(context);
        if (networks == null) return;
        try {
            networks.registerNetworkCallback(workingConnection(),
                    onlineIntent(context, day(now()), PendingIntent.FLAG_UPDATE_CURRENT));
        } catch (RuntimeException refused) {
            Logger.printInfo(() -> "Auto streak: can't wait for a connection: " + refused);
        }
    }

    private static void stopWaitingForConnection(Context context) {
        PendingIntent waiting = onlineIntent(context, "", PendingIntent.FLAG_NO_CREATE);
        if (waiting == null) return;
        try {
            ConnectivityManager networks = networks(context);
            if (networks != null) networks.unregisterNetworkCallback(waiting);
        } catch (RuntimeException gone) {
            Logger.printInfo(() -> "Auto streak: the connection wait was already gone: " + gone);
        }
        waiting.cancel();
    }

    private static PendingIntent onlineIntent(Context context, String day, int flags) {
        Intent intent = new Intent(ACTION_ONLINE).setClass(context, AutoStreakReceiver.class)
                .putExtra(EXTRA_DAY, day);
        return PendingIntent.getBroadcast(context, ONLINE_REQUEST_CODE, intent,
                flags | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------------------------------------------------------------------------------------

    /**
     * Runs a send on a thread of its own. A send can wait most of a minute for messaging, and the
     * shared background pool's three threads carry every other task Hushfeed has.
     */
    private static void onSendThread(Runnable task) {
        Thread thread = new Thread(task, "hushfeed-auto-streak");
        thread.setDaemon(true);
        thread.start();
    }

    /** Arms or clears the alarm and the receiver to match the switch. */
    static void reconcile(Context context) {
        boolean on = Settings.AUTO_STREAK.get();
        setReceiverEnabled(context, on);
        if (!on) stopWaitingForConnection(context);
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        if (!on) {
            alarms.cancel(alarmIntent(context));
            return;
        }
        State state;
        synchronized (AutoStreak.class) {
            state = state();
            if (state.activeSince == 0) {
                // Turned on by a restore rather than by the switch: the same as turning it on now.
                state.activeSince = now();
                save(state);
            }
        }
        long next = nextAlarm(state, now(), times());
        schedule(alarms, context, next);
        Logger.printInfo(() -> "Auto streak: next alarm " + new Date(next));
    }

    private static void run(Context context, long budget, boolean fromAlarm) {
        if (!sending.compareAndSet(false, true)) return;
        try {
            // An alarm counts its tries; opening the app or tapping the row is a try of its own.
            Result result = attempt(context, budget, fromAlarm, false);
            // NONE is a try called off on the way, which neither went nor counts.
            if (result == Result.DISPATCHED || result == Result.PARTIAL || (fromAlarm && result != Result.NONE)) finish(result);
            else if (result != Result.NONE) note(result);
            reconcile(context);
        } finally {
            sending.set(false);
        }
    }

    /**
     * Records how a try ended and counts it towards today's. One that kept sending until its time
     * was up isn't counted: a long list needs a few of those, and each wait after a counted one is
     * longer than the last. Every such run sends at least one chat's message, so they end by
     * themselves.
     */
    private static synchronized void finish(Result result) {
        long now = now();
        String today = day(now);
        State state = state();
        if (!today.equals(state.tryDay)) {
            state.tryDay = today;
            state.tries = 0;
        }
        if (!ranOutSending) state.tries++;
        state.result = result;
        state.resultAt = now;
        save(state);
    }

    private static synchronized void note(Result result) {
        State state = state();
        state.result = result;
        state.resultAt = now();
        save(state);
    }

    /**
     * One try at today's message. {@code manual} is Send it now, which goes whether or not the
     * switch is on.
     */
    static Result attempt(Context context, long budget, boolean fromAlarm, boolean manual) {
        ranOutSending = false;
        boolean everyone = Settings.AUTO_STREAK_EVERYONE.get();
        List<String> handles = recipients();
        if (handles.isEmpty() && !everyone) return Result.NO_RECIPIENT;
        long deadline = SystemClock.elapsedRealtime() + budget;
        boolean count = fromAlarm || manual;
        try {
            Object service = StreakMessenger.startMessaging();
            boolean cold = !openedHere;
            if (cold && !startedHere) {
                startedHere = true;
                StreakMessenger.initializeMessaging(service);
                StreakMessenger.kickMessaging(context);
            }
            String self = StreakMessenger.awaitSignedIn(deadline);
            if (self == null) return failPending(handles, Result.SIGNED_OUT, count, manual);
            synchronized (AutoStreak.class) {
                State state = state();
                migrateLegacyRecipient(state, Settings.AUTO_STREAK_RECIPIENT.get());
                if (state.owner.isEmpty()) {
                    for (String handle : handles) {
                        RecipientState unbound = state.recipients.remove(":" + handle);
                        if (unbound != null) state.recipients.put(self + ":" + handle, unbound);
                    }
                    state.owner = self;
                } else if (!state.owner.equals(self)) {
                    return failPending(handles, Result.OTHER_ACCOUNT, count, manual);
                }
                if (everyone) findStreaks(context, self, day(now()));
                handles = recipients();
                List<String> entered = entered();
                long since = found().since;
                for (String handle : handles) {
                    RecipientState record = state.record(handle);
                    // A chat only the switch asks for starts no earlier than the switch.
                    if (!entered.contains(handle)) record.activeSince = Math.max(record.activeSince, since);
                }
                if (!save(state)) return Result.FAILED;
            }
            if (handles.isEmpty()) return Result.NO_RECIPIENT;
            boolean ready = false;
            boolean handed = false;
            boolean uncertainDispatch = false;
            boolean spark = Settings.AUTO_STREAK_SPARK.get();
            String stickerKey = spark ? "" : Settings.AUTO_STREAK_STICKER.get();
            Object sticker = null;
            boolean lookedUp = false;
            Result failure = Result.NONE;
            String today = day(now());
            for (String handle : handles) {
                State latest = state();
                RecipientState record = latest.record(self, handle);
                if (wasDispatched(latest, today, handle) || today.equals(record.dispatchDay)
                        || (!manual && at(now(), times().forChat(handle), 0)
                        < Math.max(latest.activeSince, record.activeSince))
                        || notTimeYet(handle, manual)
                        || (fromAlarm && record.triesOn(today) >= TRIES_PER_DAY)) continue;
                if (SystemClock.elapsedRealtime() + StreakMessenger.settleMillis >= deadline) {
                    failure = Result.NOT_READY;
                    ranOutSending = handed || uncertainDispatch;
                    break; // Unvisited recipients keep their own retry allowance.
                }
                StreakMessenger.Target target = StreakMessenger.resolve(context, self, handle);
                // Someone who changed their @handle since: the chat their streak went to finds them.
                if (target == null) target = StreakMessenger.renamed(context, self, record.conversation);
                if (target == null) {
                    recordResult(self, handle, Result.NOT_FOUND, count);
                    if (failure == Result.NONE) failure = Result.NOT_FOUND;
                    continue;
                }
                if (!ready) {
                    if (!StreakMessenger.awaitReady(context, deadline)) {
                        recordResult(self, handle, Result.NOT_READY, count);
                        failure = Result.NOT_READY;
                        break;
                    }
                    long wait = cold ? StreakMessenger.warmUpMillis
                            : openedAt + LAUNCH_SETTLE_MILLIS - SystemClock.elapsedRealtime();
                    long left = deadline - SystemClock.elapsedRealtime() - StreakMessenger.settleMillis;
                    if (wait >= left) {
                        recordResult(self, handle, Result.NOT_READY, count);
                        failure = Result.NOT_READY;
                        break;
                    }
                    SystemClock.sleep(Math.max(0, wait));
                    ready = true;
                }
                String conversation = target.conversationId;
                StreakMessenger.Waiter waiter = new StreakMessenger.Waiter(deadline - StreakMessenger.settleMillis);
                try {
                    if (!stickerKey.isEmpty() && !lookedUp) {
                        lookedUp = true;
                        sticker = StreakMessenger.findSticker(stickerKey);
                    }
                    long left = deadline - SystemClock.elapsedRealtime() - StreakMessenger.settleMillis;
                    StreakMessenger.BeforeDispatch before = () -> {
                        if (spark != Settings.AUTO_STREAK_SPARK.get()
                                || (!spark && !stickerKey.equals(Settings.AUTO_STREAK_STICKER.get()))) {
                            throw new Cancelled(Result.NONE);
                        }
                        beginDispatch(self, handle, conversation, today, count, manual, deadline);
                    };
                    long wait = Math.min(StreakMessenger.handOffMillis, left);
                    if (spark) {
                        StreakMessenger.spark(conversation, StreakMessenger.peerOf(self, conversation), before, wait, waiter);
                    } else if (!stickerKey.isEmpty()) {
                        StreakMessenger.sticker(context, conversation, sticker, before, wait, waiter);
                    } else {
                        StreakMessenger.deliver(context, conversation, message(handle, today), before, wait, waiter);
                    }
                    recordResult(self, handle, Result.DISPATCHED, false);
                    handed = true;
                    Logger.printInfo(() -> "Auto streak: TikTok sent it for " + StreakMessenger.labelOf(handle));
                } catch (StreakMessenger.Refused refused) {
                    // TikTok said it didn't go, so nothing went: the chat is free for the next try.
                    completeDispatch(self, today, conversation, Result.FAILED);
                    logMiss(handle, Result.FAILED, count ? state().record(self, handle).triesOn(today) : 0);
                    if (failure == Result.NONE) failure = Result.FAILED;
                    Logger.printException(() -> "Auto streak: " + refused.getMessage(), refused);
                } catch (Cancelled cancelled) {
                    if (cancelled.result != Result.NONE) {
                        recordResult(self, handle, cancelled.result, count && !cancelled.counted);
                        failure = cancelled.result;
                    }
                    if (cancelled.result == Result.OTHER_ACCOUNT || cancelled.result == Result.SIGNED_OUT) break;
                } catch (StreakMessenger.UnconfirmedDispatch uncertain) {
                    uncertainDispatch = true;
                    recordResult(self, handle, Result.UNCONFIRMED, false);
                    waiter.onLateAnswer(answer -> {
                        if (answer == StreakMessenger.Answer.RETRYING) return;
                        Result result = answer == StreakMessenger.Answer.SENT ? Result.DISPATCHED : Result.FAILED;
                        if (completeDispatch(self, today, conversation, result) && result == Result.FAILED) {
                            // A late refusal changes only the retry time. Re-enabling the feature
                            // here would treat a restored schedule as newly activated.
                            Utils.runOnBackgroundThread(() -> {
                                AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                                if (alarms != null && Settings.AUTO_STREAK.get()) {
                                    schedule(alarms, context, nextAlarm(state(), now(), times()));
                                }
                            });
                        }
                    });
                    failure = Result.UNCONFIRMED;
                    Logger.printException(() -> "Auto streak: native dispatch outcome is unknown", uncertain);
                } catch (Exception rejected) {
                    recordResult(self, handle, Result.FAILED, count);
                    if (failure == Result.NONE) failure = Result.FAILED;
                    Logger.printException(() -> "Auto streak: recipient dispatch failed", rejected);
                }
            }
            if ((handed || uncertainDispatch) && (fromAlarm || cold)) SystemClock.sleep(StreakMessenger.settleMillis);
            if (handed && failure != Result.NONE) return Result.PARTIAL;
            return handed ? Result.DISPATCHED : failure;
        } catch (Exception ex) {
            Logger.printException(() -> "Auto streak: send failed", ex);
            return failPending(handles, Result.FAILED, count, manual);
        }
    }

    /**
     * Whether the chat {@code handle} has a time of its own today that hasn't come yet. Only Send
     * it now goes ahead of it.
     */
    private static boolean notTimeYet(String handle, boolean manual) {
        if (manual || !eachChatOwnTime()) return false;
        long now = now();
        return now < at(now, times().forChat(handle), 0) - EARLY_MILLIS;
    }

    private static final class Cancelled extends Exception {
        final Result result;
        final boolean counted;

        Cancelled(Result result) { this(result, false); }
        Cancelled(Result result, boolean counted) {
            this.result = result;
            this.counted = counted;
        }
    }

    /** Runs on the main thread, after any queued account change and immediately before native code. */
    private static synchronized void beginDispatch(String self, String handle, String conversation,
                                                   String today, boolean count, boolean manual,
                                                   long deadline) throws Exception {
        if ((!manual && !Settings.AUTO_STREAK.get()) || !recipients().contains(handle)) {
            throw new Cancelled(Result.NONE);
        }
        String current = SignedInUser.id();
        if (current == null) throw new Cancelled(Result.SIGNED_OUT);
        State state = state();
        if (!self.equals(current) || !self.equals(state.owner)) throw new Cancelled(Result.OTHER_ACCOUNT);
        if (SystemClock.elapsedRealtime() >= deadline) throw new Cancelled(Result.NOT_READY);
        RecipientState record = state.record(handle);
        if (!today.equals(day(now())) || (!manual && at(now(), times().forChat(handle), 0)
                < Math.max(state.activeSince, record.activeSince))) throw new Cancelled(Result.NONE);
        RecipientState previous = state.dispatched(today, conversation);
        if (previous != null) {
            record.conversation = conversation;
            record.dispatchDay = previous.dispatchDay;
            record.result = previous.result;
            record.resultAt = previous.resultAt;
            save(state);
            throw new Cancelled(Result.NONE);
        }
        if (wasDispatched(state, today, handle) || today.equals(record.dispatchDay)) throw new Cancelled(Result.NONE);
        record.conversation = conversation;
        record.dispatchDay = today;
        record.note(today, Result.DISPATCHING, count);
        state.markSent(today, handle);
        // Setting.save commits synchronously. If storage fails, nothing reaches the receiver.
        if (!save(state)) throw new IllegalStateException("Could not reserve the streak dispatch");
        // Committing can take time too. A change here is a known cancellation, not a delivery.
        current = SignedInUser.id();
        if (!self.equals(current)) {
            record.dispatchDay = "";
            List<String> reserved = new ArrayList<>(Arrays.asList(state.sentTo.split(",")));
            reserved.remove(handle);
            state.sentTo = TextUtils.join(",", reserved);
            if (state.sentTo.isEmpty()) state.sentDay = "";
            save(state); // Failure retains the durable reservation and still sends nothing.
            throw new Cancelled(current == null ? Result.SIGNED_OUT : Result.OTHER_ACCOUNT, count);
        }
    }

    /** A refusal frees this reservation and any renamed handle sharing it. Silence never does. */
    private static synchronized boolean completeDispatch(String account, String day, String conversation, Result outcome) {
        State state = state();
        boolean changed = false;
        List<String> reserved = new ArrayList<>(Arrays.asList(state.sentTo.split(",")));
        String prefix = account + ":";
        for (Map.Entry<String, RecipientState> entry : state.recipients.entrySet()) {
            RecipientState record = entry.getValue();
            if (!entry.getKey().startsWith(prefix) || !conversation.equals(record.conversation)
                    || !day.equals(record.dispatchDay)
                    || (record.result != Result.UNCONFIRMED && record.result != Result.DISPATCHING)) continue;
            record.note(day, outcome, false);
            changed = true;
            if (outcome == Result.FAILED) {
                record.dispatchDay = "";
                if (account.equals(state.owner) && day.equals(state.sentDay)) {
                    reserved.remove(entry.getKey().substring(prefix.length()));
                }
            }
        }
        if (!changed) return false;
        state.sentTo = TextUtils.join(",", reserved);
        if (state.sentTo.isEmpty()) state.sentDay = "";
        return save(state);
    }

    private static synchronized void recordResult(String account, String handle, Result result, boolean count) {
        State state = state();
        RecipientState record = state.record(account, handle);
        String today = day(now());
        record.note(today, result, count);
        save(state);
        logMiss(handle, result, count ? record.triesOn(today) : 0);
    }

    private static synchronized Result failPending(List<String> handles, Result result, boolean count,
                                                   boolean manual) {
        State state = state();
        String today = day(now());
        List<String> missed = new ArrayList<>();
        for (String handle : handles) {
            RecipientState record = state.record(handle);
            if (!wasDispatched(state, today, handle) && !today.equals(record.dispatchDay)
                    && !notTimeYet(handle, manual)) {
                record.note(today, result, count);
                missed.add(handle);
            }
        }
        save(state);
        for (String handle : missed) logMiss(handle, result, count ? state.record(handle).triesOn(today) : 0);
        return result;
    }

    // ---------------------------------------------------------------------------------------
    // Missed messages (#637): each try that didn't go through, with the chat and why.

    private static boolean isMiss(Result result) {
        switch (result) {
            case NOT_FOUND: case SIGNED_OUT: case OTHER_ACCOUNT: case NOT_READY: case UNCONFIRMED: case FAILED:
                return true;
            default:
                return false;
        }
    }

    /** What Missed messages holds, newest first: {@code [when, chat, result, try]} each. */
    static JSONArray missed() {
        try {
            String text = Settings.AUTO_STREAK_MISSED.get();
            return text == null || text.isEmpty() ? new JSONArray() : new JSONArray(text);
        } catch (JSONException unreadable) {
            return new JSONArray();
        }
    }

    /**
     * Puts a try at {@code handle}'s message that didn't go through at the top of Missed messages.
     * {@code attempt} is which of the day's alarm tries it was, or 0 for one that isn't counted.
     */
    private static synchronized void logMiss(String handle, Result result, int attempt) {
        if (!isMiss(result)) return;
        JSONArray kept = missed();
        JSONArray updated = new JSONArray().put(new JSONArray().put(now())
                .put(StreakMessenger.labelOf(handle)).put(result.name()).put(attempt));
        for (int index = 0; index < kept.length() && updated.length() < MISSED_KEPT; index++) {
            updated.put(kept.opt(index));
        }
        Settings.AUTO_STREAK_MISSED.save(updated.toString());
        Logger.printInfo(() -> "Auto streak: missed " + result + (attempt > 0 ? ", try " + attempt : ""));
    }

    /** The Missed messages list for its dialog, newest first, or null while it's empty. */
    public static String missedText(Context context) {
        JSONArray kept = missed();
        java.text.DateFormat date = RegionSpoof.phoneClock(DateFormat.getMediumDateFormat(context));
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < kept.length(); index++) {
            JSONArray entry = kept.optJSONArray(index);
            if (entry == null) continue;
            Result result;
            try {
                result = Result.valueOf(entry.optString(2));
            } catch (IllegalArgumentException unknown) {
                continue;
            }
            long at = entry.optLong(0);
            int attempt = entry.optInt(3);
            if (text.length() > 0) text.append("\n\n");
            text.append(date.format(new Date(at))).append(", ").append(time(context, at))
                    .append(", ").append(entry.optString(1)).append('\n').append(missReason(context, result));
            if (attempt > 0) text.append(' ').append(L10n.f(context, "Try %1$d of %2$d.", attempt, TRIES_PER_DAY));
            if (attempt >= TRIES_PER_DAY) text.append(' ').append(L10n.t(context, "No more tries that day."));
        }
        return text.length() == 0 ? null : text.toString();
    }

    private static String missReason(Context context, Result result) {
        switch (result) {
            case NOT_FOUND:
                return L10n.t(context, "The chat didn't turn up on this account.");
            case SIGNED_OUT:
                return L10n.t(context, "Nobody was signed in to TikTok.");
            case OTHER_ACCOUNT:
                return L10n.t(context, "A different account was signed in.");
            case NOT_READY:
                return L10n.t(context, "TikTok's messages didn't start in time.");
            case UNCONFIRMED:
                return L10n.t(context, "TikTok may have taken it. Delivery isn't confirmed.");
            default:
                return L10n.t(context, "TikTok didn't take the message.");
        }
    }

    static String message() {
        String text = Settings.AUTO_STREAK_MESSAGE.get();
        return text == null || text.trim().isEmpty()
                ? Settings.AUTO_STREAK_MESSAGE.defaultValue : text.trim();
    }

    /**
     * What the chat {@code handle} gets on {@code day}: Message, or with A different message for
     * each chat on, one of its lines picked for that chat and day. A retry picks the same one.
     */
    static String message(String handle, String day) {
        if (!Settings.AUTO_STREAK_MIX.get()) return message();
        List<String> choices = messageChoices();
        long seed = installSeed() ^ chatSalt(handle) ^ 0x632BE59BD9B4E019L;
        return choices.get((int) Math.floorMod(mix(seed, day), (long) choices.size()));
    }

    /** The messages the mix picks from: each line of Message, then the built-in ones when they're on. */
    static List<String> messageChoices() {
        List<String> choices = new ArrayList<>();
        String typed = Settings.AUTO_STREAK_MESSAGE.get();
        if (typed != null) {
            for (String line : typed.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !choices.contains(trimmed)) choices.add(trimmed);
            }
        }
        if (Settings.AUTO_STREAK_BUILT_IN.get()) {
            for (String builtIn : BUILT_IN_MESSAGES) {
                if (!choices.contains(builtIn)) choices.add(builtIn);
            }
        }
        if (choices.isEmpty()) choices.add(Settings.AUTO_STREAK_MESSAGE.defaultValue);
        return choices;
    }

    private static PendingIntent alarmIntent(Context context) {
        Intent intent = new Intent(ACTION_SEND).setClass(context, AutoStreakReceiver.class);
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void schedule(AlarmManager alarms, Context context, long at) {
        PendingIntent pending = alarmIntent(context);
        // The patch asks for exact alarms. Where Android still refuses them the alarm comes a
        // little late rather than not at all.
        if (exactAllowed(alarms)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
        }
    }

    private static boolean exactAllowed(AlarmManager alarms) {
        return Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms();
    }

    private static void setReceiverEnabled(Context context, boolean on) {
        try {
            PackageManager packages = context.getPackageManager();
            ComponentName receiver = new ComponentName(context, AutoStreakReceiver.class);
            int wanted = on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
            if (packages.getComponentEnabledSetting(receiver) != wanted) {
                packages.setComponentEnabledSetting(receiver, wanted, PackageManager.DONT_KILL_APP);
            }
        } catch (IllegalArgumentException | SecurityException missing) {
            // A bundle without the patch has no receiver to switch.
            Logger.printInfo(() -> "Auto streak: no receiver in the manifest");
        }
    }

    /**
     * The streak in the diagnostic export: how the last try went and when the next is, which a
     * report of a missed day needs and the settings row only shows on the phone. It never names
     * the recipient.
     */
    static final class Report implements LogBufferManager.ReportSection {
        static final Report INSTANCE = new Report();

        private Report() {}

        @Override
        public String title() {
            return "AUTO STREAK";
        }

        @Override
        public List<String> lines() {
            List<String> lines = new ArrayList<>();
            boolean on = Settings.AUTO_STREAK.get();
            if (!on && Settings.AUTO_STREAK_STATE.get().isEmpty()) return lines;
            State state = state();
            long now = now();
            int minute = Settings.AUTO_STREAK_MINUTE.get();
            lines.add("On: " + (on ? "yes" : "no"));
            lines.add("Recipients entered: " + entered().size());
            if (Settings.AUTO_STREAK_EVERYONE.get()) {
                Found found = found();
                lines.add("Every chat with a streak: yes, " + found.handles.size() + " found"
                        + (found.day.isEmpty() ? ", not read for a send yet" : ", read " + found.day));
            }
            String self = SignedInUser.id();
            lines.add("Account: " + (state.owner.isEmpty() ? "not seen yet"
                    : self == null ? "signed out" : state.owner.equals(self) ? "the one it was set up on"
                    : "a different one"));
            lines.add(String.format(Locale.US, "Time: %02d:%02d", minute / 60, minute % 60));
            Times times = times();
            if (Settings.AUTO_STREAK_RANDOM.get()) {
                int latest = Settings.AUTO_STREAK_LATEST_MINUTE.get();
                int today = times.minuteOn(day(now));
                lines.add(String.format(Locale.US, "Random until: %02d:%02d, today's time %02d:%02d",
                        latest / 60, latest % 60, today / 60, today % 60));
            }
            lines.add("Last dispatch reserved: " + (state.sentDay.isEmpty() ? "never" : state.sentDay));
            lines.add("Last try: " + state.result.name()
                    + (state.resultAt == 0 ? "" : " at " + stamp(state.resultAt)));
            lines.add("Alarm tries today: " + state.triesOn(day(now)));
            if (eachChatOwnTime()) lines.add("Each chat's own time: yes");
            if (Settings.AUTO_STREAK_MIX.get()) {
                lines.add("Message mix: " + messageChoices().size() + " to pick from"
                        + (Settings.AUTO_STREAK_BUILT_IN.get() ? ", built-in ones included" : ""));
            }
            List<String> handles = recipients();
            for (int index = 0; index < handles.size(); index++) {
                RecipientState record = state.recipient(handles.get(index));
                String own = "";
                if (eachChatOwnTime()) {
                    int chatMinute = times.forChat(handles.get(index)).minuteOn(day(now));
                    own = String.format(Locale.US, ", time today %02d:%02d", chatMinute / 60, chatMinute % 60);
                }
                lines.add("Recipient " + (index + 1) + ": " + (record == null ? "not attempted"
                        : record.result + ", attempts today=" + record.triesOn(day(now))
                        + ", dispatch reserved today=" + day(now).equals(record.dispatchDay)) + own);
            }
            lines.add("Delivery: DISPATCHED once TikTok's send says it went, UNCONFIRMED when it never answered");
            if (StreakMessenger.olderSenderSeen) {
                lines.add("Quick reply: TikTok's older sender, which never answers, so a clean hand-off counts as sent");
            }
            // The chats stay out: a missed try is its time, why and which of the day's tries.
            JSONArray kept = missed();
            lines.add("Missed tries kept: " + kept.length());
            for (int index = 0; index < Math.min(kept.length(), 5); index++) {
                JSONArray entry = kept.optJSONArray(index);
                if (entry == null) continue;
                lines.add("Missed: " + stamp(entry.optLong(0)) + " " + entry.optString(2)
                        + (entry.optInt(3) > 0 ? ", try " + entry.optInt(3) : ""));
            }
            if (on) lines.add("Next alarm: " + stamp(nextAlarm(state, now, times)));
            AlarmManager alarms = (AlarmManager) Utils.getContext().getSystemService(Context.ALARM_SERVICE);
            if (alarms != null) {
                lines.add("Exact alarms: " + (exactAllowed(alarms) ? "allowed" : "refused, so an alarm can come late"));
            }
            return lines;
        }

        private static String stamp(long millis) {
            return String.format(Locale.US, "%1$tF %1$tR", millis);
        }
    }

    // ---------------------------------------------------------------------------------------
    // What the rows say.

    static String time(Context context, long millis) {
        return RegionSpoof.phoneClock(DateFormat.getTimeFormat(context)).format(new Date(millis));
    }

    private static String attemptLine(Context context, Result result) {
        if (result == Result.DISPATCHED || result == Result.PARTIAL || result == Result.NONE) {
            String status = statusLine(context);
            if (status != null) return status;
            String summary = dispatchSummary(context, state(), day(now()));
            if (summary != null) return summary;
            return L10n.t(context, "Nothing was sent. Check the streak settings and try again.");
        }
        return problem(context, result);
    }

    private static String dispatchSummary(Context context, State state, String today) {
        int[] dispatches = dispatchCounts(state, today);
        if (dispatches[0] == 0) return null;
        // TikTok took every one of these without an error. Only a hand-off that threw or never
        // wrote its result stays unconfirmed. A clean one used to read as a failure too (#92).
        // The word for chats counts all of them, so one streak chat reads "1/1 chat".
        int sent = dispatches[0];
        int chats = dispatches[1];
        if (dispatches[2] == 0) {
            return sent == chats
                    ? L10n.quantity(context, chats, "Sent to %1$d/%2$d chat. It won't get another message today.",
                    "Sent to %1$d/%2$d chats. They won't get another message today.", sent, chats)
                    : L10n.quantity(context, chats, "Sent to %1$d/%2$d chat. It still needs a message.",
                    "Sent to %1$d/%2$d chats. The rest still need a message.", sent, chats);
        }
        return sent == chats
                ? L10n.quantity(context, chats, "Delivery unconfirmed: %1$d/%2$d chat. That chat won't be retried today.",
                "Delivery unconfirmed: %1$d/%2$d chats. Those chats won't be retried today.", sent, chats)
                : L10n.quantity(context, chats, "Delivery unconfirmed: %1$d/%2$d chat. It still needs a message.",
                "Delivery unconfirmed: %1$d/%2$d chats. Remaining chats still need a message.", sent, chats);
    }

    /** The line under the switch: what happened last and what happens next. */
    public static String statusLine(Context context) {
        if (!Settings.AUTO_STREAK.get()) return null;
        State state = state();
        long now = now();
        if (recipients().isEmpty()) return nobody(context, nextAlarm(state, now, times()));
        long next = nextAlarm(state, now, times());
        String today = day(now);
        boolean triedToday = today.equals(day(state.resultAt)) && state.resultAt > 0;
        String summary = dispatchSummary(context, state, today);
        if (summary != null) {
            return summary + " " + (day(next).equals(today)
                    ? L10n.f(context, "Next message: today at %1$s.", time(context, next))
                    : L10n.f(context, "Next message: tomorrow at %1$s.", time(context, next)));
        }
        if (triedToday && state.result != Result.NONE) {
            return problem(context, state.result, next);
        }
        return day(next).equals(today)
                ? L10n.f(context, "Next message: today at %1$s.", time(context, next))
                : L10n.f(context, "Next message: tomorrow at %1$s.", time(context, next));
    }

    /** The line with nobody to message: nobody entered, or every chat asked for and none has a streak. */
    private static String nobody(Context context, long next) {
        return Settings.AUTO_STREAK_EVERYONE.get()
                ? L10n.f(context, "No chat has a streak right now. It looks again at %1$s.", time(context, next))
                : L10n.t(context, "Enter who to message below to start.");
    }

    /** The line under Message every chat with a streak: how many the last look found, or null. */
    public static String everyoneLine(Context context) {
        if (!Settings.AUTO_STREAK_EVERYONE.get()) return null;
        Found found = found();
        if (found.account.isEmpty()) return null;
        return L10n.f(context, "Chats with a streak at the last look: %1$d.", found.handles.size());
    }

    private static int[] dispatchCounts(State state, String today) {
        Map<String, Boolean> chats = new LinkedHashMap<>();
        Set<String> uncertain = new HashSet<>();
        for (String handle : recipients()) {
            RecipientState record = state.recipient(handle);
            String identity = record == null || record.conversation.isEmpty() ? StreakMessenger.labelOf(handle) : record.conversation;
            boolean reserved = wasDispatched(state, today, handle)
                    || (record != null && today.equals(record.dispatchDay));
            chats.put(identity, reserved || Boolean.TRUE.equals(chats.get(identity)));
            if (reserved && (record == null || record.result != Result.DISPATCHED)) uncertain.add(identity);
        }
        int reserved = 0;
        for (boolean value : chats.values()) if (value) reserved++;
        return new int[]{reserved, chats.size(), uncertain.size()};
    }

    private static String problem(Context context, Result result) {
        return problem(context, result, nextAlarm(state(), now(), times()));
    }

    private static String notFound(Context context, String key) {
        if (StreakMessenger.isGroupKey(key)) {
            return L10n.f(context, "No group chat named %1$s turned up on this account. "
                    + "Open your Inbox once so TikTok loads it, then try again.", StreakMessenger.labelOf(key));
        }
        return L10n.f(context, "No chat with @%1$s turned up on this account. "
                + "Open your chat with them once, then try again.", key);
    }

    static String problem(Context context, Result result, long next) {
        String handle = "";
        State state = state();
        for (String entered : recipients()) {
            RecipientState record = state.recipient(entered);
            if (record != null && record.result == result) {
                handle = entered;
                break;
            }
        }
        switch (result) {
            case NO_RECIPIENT:
                return nobody(context, next);
            case NOT_FOUND:
                return notFound(context, handle);
            case SIGNED_OUT:
                return L10n.f(context, "Nobody was signed in to TikTok. Sign in, and it tries again at %1$s.",
                        time(context, next));
            case OTHER_ACCOUNT:
                return L10n.t(context, "A different account is signed in. Switch back to the one "
                        + "you set this up on, or enter who to message again.");
            case NOT_READY:
                return L10n.f(context, "TikTok's messages didn't start in time. It tries again at %1$s.",
                        time(context, next));
            case UNCONFIRMED:
                return L10n.t(context, "TikTok may have taken this message. Delivery isn't confirmed, so it won't be retried today.");
            default:
                return L10n.f(context, "The message didn't go through. It tries again at %1$s.",
                        time(context, next));
        }
    }

    /**
     * The last contact lookup for the recipient row, as {@code self TAB handle}, and what it
     * found. The row is drawn again on every scroll, and the lookup opens a database.
     */
    private static String noteKey;
    private static List<StreakMessenger.Target> notePeers;
    private static boolean noteMiss;
    private static long noteAt;
    /** How long a lookup that found nobody is kept, so a chat opened since turns up. */
    private static final long NOTE_MISS_MILLIS = 5_000L;

    /** The line under the recipient row: who the handle turned out to be, or that nobody did. */
    public static synchronized String recipientNote(Context context, String typed) {
        List<String> handles = StreakMessenger.handlesOf(typed);
        if (handles.isEmpty()) return null;
        String self = SignedInUser.id();
        if (self == null) return null;
        String key = self + '\t' + TextUtils.join(",", handles);
        long now = SystemClock.elapsedRealtime();
        if (!key.equals(noteKey) || (noteMiss && now - noteAt >= NOTE_MISS_MILLIS)) {
            notePeers = new ArrayList<>();
            noteMiss = false;
            State state = state();
            for (String handle : handles) {
                StreakMessenger.Target peer = StreakMessenger.resolve(context, self, handle);
                RecipientState record = state.recipients.get(self + ":" + handle.toLowerCase(Locale.ROOT));
                if (peer == null && record != null) peer = StreakMessenger.renamed(context, self, record.conversation);
                notePeers.add(peer);
                noteMiss |= peer == null;
            }
            noteKey = key;
            noteAt = now;
        }
        List<String> notes = new ArrayList<>();
        for (int index = 0; index < handles.size(); index++) {
            String handle = handles.get(index);
            StreakMessenger.Target peer = notePeers.get(index);
            if (peer == null) {
                notes.add(notFound(context, handle));
            } else {
                String name = peer.name == null || peer.name.isEmpty() ? StreakMessenger.labelOf(handle) : peer.name;
                notes.add(L10n.f(context, "Found %1$s in your chats.", name));
            }
        }
        return TextUtils.join("\n", notes);
    }
}
