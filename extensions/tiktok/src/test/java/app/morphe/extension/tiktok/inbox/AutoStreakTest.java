/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlarmManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.sqlite.SQLiteDatabase;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Looper;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.im.sdk.notification.PushQuickActionReceiver;

import java.io.File;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 34)
public class AutoStreakTest {
    private static final int NOON = 12 * 60;
    private TimeZone zone;
    private Context context;

    @Before public void setUp() {
        zone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"));
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        resetProcessState();
        ReflectionHelpers.setStaticField(Setting.class, "pausedForProcess", false);
        Settings.AUTO_STREAK.resetToDefault();
        Settings.AUTO_STREAK_RECIPIENT.resetToDefault();
        Settings.AUTO_STREAK_MINUTE.resetToDefault();
        Settings.AUTO_STREAK_RANDOM.resetToDefault();
        Settings.AUTO_STREAK_LATEST_MINUTE.resetToDefault();
        Settings.AUTO_STREAK_MESSAGE.resetToDefault();
        Settings.AUTO_STREAK_SPARK.resetToDefault();
        resetMixAndLog();
        StreakMessenger.lightInteractionForTests = null;
        StreakMessenger.stickerForTests = null;
        Settings.AUTO_STREAK_STICKER.resetToDefault();
        Settings.AUTO_STREAK_STATE.resetToDefault();
        PushQuickActionReceiver.reset();
        StreakMessenger.answerMillis = 200L;
        StreakMessenger.settleMillis = 0;
        StreakMessenger.warmUpMillis = 0;
        StreakMessenger.readyForTests = true;
        SignedInUser.idForTests = "200";
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 9, 0);
        connected(true);
    }

    private ConnectivityManager networks() {
        return (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    /** A connection that reaches the internet when {@code working}, one Android's check failed when not. */
    private void connected(boolean working) {
        NetworkCapabilities caps = ShadowNetworkCapabilities.newInstance();
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        if (working) shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        shadowOf(networks()).setNetworkCapabilities(networks().getActiveNetwork(), caps);
    }

    @After public void tearDown() {
        TimeZone.setDefault(zone);
        StreakMessenger.readyForTests = null;
        StreakMessenger.settleMillis = 8_000L;
        StreakMessenger.warmUpMillis = 10_000L;
        StreakMessenger.handOffMillis = 10_000L;
        SignedInUser.idForTests = null;
        AutoStreak.nowForTests = null;
        resetProcessState();
        PushQuickActionReceiver.reset();
        StreakMessenger.answerMillis = 15_000L;
        Settings.AUTO_STREAK.resetToDefault();
        Settings.AUTO_STREAK_RECIPIENT.resetToDefault();
        Settings.AUTO_STREAK_MINUTE.resetToDefault();
        Settings.AUTO_STREAK_RANDOM.resetToDefault();
        Settings.AUTO_STREAK_LATEST_MINUTE.resetToDefault();
        Settings.AUTO_STREAK_MESSAGE.resetToDefault();
        Settings.AUTO_STREAK_SPARK.resetToDefault();
        resetMixAndLog();
        StreakMessenger.lightInteractionForTests = null;
        StreakMessenger.stickerForTests = null;
        Settings.AUTO_STREAK_STICKER.resetToDefault();
        Settings.AUTO_STREAK_STATE.resetToDefault();
        ReflectionHelpers.setStaticField(Setting.class, "pausedForProcess", false);
    }

    private static void resetMixAndLog() {
        Settings.AUTO_STREAK_RANDOM_EACH.resetToDefault();
        Settings.AUTO_STREAK_MIX.resetToDefault();
        Settings.AUTO_STREAK_BUILT_IN.resetToDefault();
        Settings.AUTO_STREAK_MISSED.resetToDefault();
        Settings.AUTO_STREAK_EVERYONE.resetToDefault();
        Settings.AUTO_STREAK_FOUND.resetToDefault();
    }

    private static void resetProcessState() {
        AutoStreak.openedHere = false;
        ReflectionHelpers.setStaticField(AutoStreak.class, "openedAt", 0L);
        ReflectionHelpers.setStaticField(AutoStreak.class, "startedHere", false);
        ReflectionHelpers.setStaticField(AutoStreak.class, "noteKey", null);
        ReflectionHelpers.setStaticField(AutoStreak.class, "notePeers", null);
        ReflectionHelpers.setStaticField(AutoStreak.class, "noteMiss", false);
        ReflectionHelpers.setStaticField(AutoStreak.class, "noteAt", 0L);
        StreakMessenger.olderSenderSeen = false;
    }

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month, day, hour, minute);
        return calendar.getTimeInMillis();
    }

    private static AutoStreak.State active(long since) {
        AutoStreak.State state = new AutoStreak.State();
        state.activeSince = since;
        return state;
    }

    @Test public void theStateReadsBackWhatWasWritten() {
        AutoStreak.State state = active(1234L);
        state.sentDay = "2026-09-29";
        state.tryDay = "2026-09-30";
        state.tries = 2;
        state.result = AutoStreak.Result.NOT_READY;
        state.resultAt = 99L;
        state.owner = "200";
        state.sentTo = "matt,friend.one";
        AutoStreak.State read = AutoStreak.State.parse(state.format());
        assertEquals("2026-09-29", read.sentDay);
        assertEquals("2026-09-30", read.tryDay);
        assertEquals(2, read.tries);
        assertEquals(AutoStreak.Result.NOT_READY, read.result);
        assertEquals(99L, read.resultAt);
        assertEquals(1234L, read.activeSince);
        assertEquals("200", read.owner);
        assertEquals("matt,friend.one", read.sentTo);
        // A row written before the list was kept still reads, with nobody on it.
        assertEquals("2026-09-29", AutoStreak.State.parse("1|2026-09-29||0|SENT|0|0|200").sentDay);
        assertEquals("", AutoStreak.State.parse("1|2026-09-29||0|SENT|0|0|200").sentTo);
    }

    @Test public void aStateThisBuildCannotReadStartsOver() {
        AutoStreak.State read = AutoStreak.State.parse("1|2026-09-29||x|SENT|0|0|");
        assertEquals("", read.sentDay);
        assertEquals(0, read.tries);
        assertEquals(AutoStreak.Result.NONE, AutoStreak.State.parse("2|a|b").result);
    }

    @Test public void beforeTheTimeTheAlarmIsSetForToday() {
        long morning = at(2026, Calendar.SEPTEMBER, 30, 9, 0);
        AutoStreak.State state = active(morning - 1);
        assertFalse(AutoStreak.isDue(state, morning, NOON));
        assertEquals(at(2026, Calendar.SEPTEMBER, 30, 12, 0), AutoStreak.nextAlarm(state, morning, NOON));
    }

    @Test public void aTimeAlreadyPastWhenTurnedOnWaitsForTomorrow() {
        long afternoon = at(2026, Calendar.SEPTEMBER, 30, 15, 0);
        AutoStreak.State state = active(afternoon);
        assertFalse(AutoStreak.isDue(state, afternoon + 60_000, NOON));
        assertEquals(at(2026, Calendar.OCTOBER, 1, 12, 0), AutoStreak.nextAlarm(state, afternoon, NOON));
    }

    /**
     * #637: four tries a quarter of an hour apart all fell in the hour after the time, so a phone
     * asleep or offline for that hour missed the day. Each wait now doubles, up to four hours.
     */
    @Test public void aLateMessageRetriesUntilTheDaysTriesRunOut() {
        long late = at(2026, Calendar.SEPTEMBER, 30, 12, 20);
        AutoStreak.State state = active(at(2026, Calendar.SEPTEMBER, 29, 8, 0));
        assertTrue(AutoStreak.isDue(state, late, NOON));
        state.tryDay = "2026-09-30";
        int[] waits = {15, 15, 30, 60, 120, 240};
        assertEquals(waits.length, AutoStreak.TRIES_PER_DAY);
        long minute = 60_000L;
        long span = 0;
        for (int tries = 0; tries < waits.length; tries++) {
            state.tries = tries;
            assertEquals("the wait after " + tries + " tries",
                    late + waits[tries] * minute, AutoStreak.nextAlarm(state, late, NOON));
            if (tries > 0) span += waits[tries];
        }
        assertTrue("the day's tries cover " + span + " minutes", span > 6 * 60);
        state.tries = AutoStreak.TRIES_PER_DAY;
        assertEquals(at(2026, Calendar.OCTOBER, 1, 12, 0), AutoStreak.nextAlarm(state, late, NOON));
        // Yesterday's tries are not today's.
        state.tryDay = "2026-09-29";
        assertEquals(late + AutoStreak.RETRY_MILLIS, AutoStreak.nextAlarm(state, late, NOON));
    }

    /** A wait that would run past midnight gives way to tomorrow's own time, which isn't late. */
    @Test public void aRetryThatWouldFallTomorrowWaitsForTomorrowsTime() {
        int ten = 22 * 60;
        long late = at(2026, Calendar.SEPTEMBER, 30, 23, 0);
        AutoStreak.State state = active(at(2026, Calendar.SEPTEMBER, 29, 8, 0));
        state.tryDay = "2026-09-30";
        state.tries = 1;
        assertEquals(late + 15 * 60_000L, AutoStreak.nextAlarm(state, late, ten));
        state.tries = 4;
        assertEquals(at(2026, Calendar.OCTOBER, 1, 22, 0), AutoStreak.nextAlarm(state, late, ten));
    }

    @Test public void runsThatNeverReachARecipientStillEndTheDaysRetries() {
        // Every run timed out before its first recipient, so no recipient counted a try.
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one, friend.two");
        long late = at(2026, Calendar.SEPTEMBER, 30, 12, 20);
        AutoStreak.State state = active(at(2026, Calendar.SEPTEMBER, 29, 8, 0));
        state.tryDay = "2026-09-30";
        state.tries = 2 * AutoStreak.TRIES_PER_DAY - 1;
        assertEquals(late + AutoStreak.LONGEST_RETRY_MILLIS, AutoStreak.nextAlarm(state, late, NOON));
        state.tries = 2 * AutoStreak.TRIES_PER_DAY;
        assertEquals(at(2026, Calendar.OCTOBER, 1, 12, 0), AutoStreak.nextAlarm(state, late, NOON));
    }

    @Test public void aDayWhoseMessageWentWaitsForTomorrow() {
        long evening = at(2026, Calendar.SEPTEMBER, 30, 20, 0);
        AutoStreak.State state = active(0L);
        state.sentDay = "2026-09-30";
        assertFalse(AutoStreak.isDue(state, evening, NOON));
        assertEquals(at(2026, Calendar.OCTOBER, 1, 12, 0), AutoStreak.nextAlarm(state, evening, NOON));
        // The next day it is due again.
        assertTrue(AutoStreak.isDue(state, at(2026, Calendar.OCTOBER, 1, 12, 0), NOON));
    }

    @Test public void theDayFollowsTheClockAcrossADaylightSavingChange() {
        // US clocks fall back on 1 November 2026. Noon the day after is still noon.
        long saturday = at(2026, Calendar.OCTOBER, 31, 13, 0);
        AutoStreak.State state = active(0L);
        state.sentDay = "2026-10-31";
        assertEquals(at(2026, Calendar.NOVEMBER, 1, 12, 0), AutoStreak.nextAlarm(state, saturday, NOON));
        assertEquals("2026-11-01", AutoStreak.day(at(2026, Calendar.NOVEMBER, 1, 0, 30)));
    }

    // #507: Random time each day.

    @Test public void aRandomTimeStaysInsideTheWindowHoldsAllDayAndMovesTheNext() {
        int from = 16 * 60;
        int to = 20 * 60;
        java.util.Set<Integer> times = new java.util.HashSet<>();
        java.util.Set<Integer> steps = new java.util.HashSet<>();
        Calendar day = Calendar.getInstance();
        day.clear();
        day.set(2026, Calendar.JANUARY, 1, 12, 0);
        int previous = -1;
        for (int i = 0; i < 60; i++) {
            String name = AutoStreak.day(day.getTimeInMillis());
            int minute = AutoStreak.randomMinute(name, from, to, 1234L);
            assertTrue(name + " got " + minute, minute >= from && minute <= to);
            assertEquals("the same all day", minute, AutoStreak.randomMinute(name, from, to, 1234L));
            times.add(minute);
            if (previous >= 0) steps.add(Math.floorMod(minute - previous, to - from + 1));
            previous = minute;
            day.add(Calendar.DAY_OF_YEAR, 1);
        }
        assertTrue("only " + times.size() + " different times in 60 days", times.size() > 40);
        // Not a fixed step through the window either, which friends would still notice.
        assertTrue("only " + steps.size() + " different day-to-day steps", steps.size() > 40);
    }

    @Test public void twoPhonesWithTheSameWindowDontShareTheDaysTime() {
        int same = 0;
        for (long seed = 1; seed <= 30; seed++) {
            if (AutoStreak.randomMinute("2026-11-24", 0, 8 * 60, seed)
                    == AutoStreak.randomMinute("2026-11-24", 0, 8 * 60, seed * 7919)) same++;
        }
        assertTrue(same + " of 30 matched", same <= 2);
    }

    @Test public void aWindowThatEndsWhenItStartsSendsAtWhenToSend() {
        assertEquals(16 * 60, AutoStreak.randomMinute("2026-11-24", 16 * 60, 16 * 60, 7L));
    }

    @Test public void aLatestTimeBeforeWhenToSendRunsPastMidnight() {
        // 23:00 to 02:00 (PR #510): each day's time is late that evening or early that morning,
        // never in the 02:01 to 22:59 gap, and both sides of midnight come up.
        int from = 23 * 60;
        int to = 2 * 60;
        boolean evening = false;
        boolean morning = false;
        Calendar day = Calendar.getInstance();
        day.clear();
        day.set(2026, Calendar.JANUARY, 1, 12, 0);
        for (int i = 0; i < 90; i++) {
            String name = AutoStreak.day(day.getTimeInMillis());
            int minute = AutoStreak.randomMinute(name, from, to, 1234L);
            assertTrue(name + " got " + minute, minute >= from && minute < 24 * 60 || minute >= 0 && minute <= to);
            assertEquals("the same all day", minute, AutoStreak.randomMinute(name, from, to, 1234L));
            if (minute >= from) evening = true;
            if (minute <= to) morning = true;
            day.add(Calendar.DAY_OF_YEAR, 1);
        }
        assertTrue("never before midnight", evening);
        assertTrue("never after midnight", morning);
        // The ends are both reachable: 23:00 through 02:00 is 181 minutes.
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (long seed = 0; seed < 4000; seed++) seen.add(AutoStreak.randomMinute("2026-11-24", from, to, seed));
        assertEquals(181, seen.size());
        assertTrue(seen.contains(from));
        assertTrue(seen.contains(to));
    }

    @Test public void withRandomTimeOffEveryDayGoesAtWhenToSend() {
        Settings.AUTO_STREAK_MINUTE.save(16 * 60);
        Settings.AUTO_STREAK_LATEST_MINUTE.save(20 * 60);
        AutoStreak.Times times = AutoStreak.times();
        assertEquals(16 * 60, times.minuteOn("2026-09-30"));
        assertEquals(16 * 60, times.minuteOn("2026-10-01"));
    }

    @Test public void withRandomTimeOnTheAlarmGoesAtTheDaysTimeAndTomorrowGetsItsOwn() {
        Settings.AUTO_STREAK_MINUTE.save(16 * 60);
        Settings.AUTO_STREAK_RANDOM.save(true);
        Settings.AUTO_STREAK_LATEST_MINUTE.save(20 * 60);
        AutoStreak.Times times = AutoStreak.times();
        int today = times.minuteOn("2026-09-30");
        int tomorrow = times.minuteOn("2026-10-01");
        assertTrue(today >= 16 * 60 && today <= 20 * 60);
        assertTrue(tomorrow >= 16 * 60 && tomorrow <= 20 * 60);
        long morning = at(2026, Calendar.SEPTEMBER, 30, 9, 0);
        long todayAt = at(2026, Calendar.SEPTEMBER, 30, today / 60, today % 60);
        AutoStreak.State state = active(morning - 1);
        assertFalse(AutoStreak.isDue(state, morning, times));
        assertEquals(todayAt, AutoStreak.nextAlarm(state, morning, times));
        assertTrue(AutoStreak.isDue(state, todayAt, times));
        state.sentDay = "2026-09-30";
        assertFalse(AutoStreak.isDue(state, todayAt + 60_000, times));
        assertEquals(at(2026, Calendar.OCTOBER, 1, tomorrow / 60, tomorrow % 60),
                AutoStreak.nextAlarm(state, todayAt + 60_000, times));
    }

    @Test public void theReportNamesTheWindowAndTodaysTime() {
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_MINUTE.save(16 * 60);
        Settings.AUTO_STREAK_RANDOM.save(true);
        Settings.AUTO_STREAK_LATEST_MINUTE.save(20 * 60);
        int today = AutoStreak.times().minuteOn(AutoStreak.day(AutoStreak.now()));
        String expected = String.format(java.util.Locale.US, "Random until: 20:00, today's time %02d:%02d",
                today / 60, today % 60);
        assertTrue(AutoStreak.Report.INSTANCE.lines().contains(expected));
    }

    @Test public void theHandleIsReadOutOfWhatWasTyped() {
        assertEquals("some.name_1", StreakMessenger.handleOf("  @some.name_1 "));
        assertEquals("friend", StreakMessenger.handleOf("friend"));
        assertEquals("some.name", StreakMessenger.handleOf("https://www.tiktok.com/@some.name?lang=en"));
        // A short link doesn't say who it is, and its scheme isn't a handle.
        assertEquals("", StreakMessenger.handleOf("https://vm.tiktok.com/ZMabc123/"));
        assertEquals("", StreakMessenger.handleOf("  "));
        assertEquals("", StreakMessenger.handleOf(null));
    }

    @Test public void theChatIdPutsTheSmallerUidFirst() {
        assertEquals("0:1:6818336315042825222:6961555913413460997",
                StreakMessenger.conversationId("6961555913413460997", "6818336315042825222"));
        assertEquals("0:1:6818336315042825222:6961555913413460997",
                StreakMessenger.conversationId("6818336315042825222", "6961555913413460997"));
        // A shorter uid is a smaller number even where its text sorts later.
        assertEquals("0:1:9:10", StreakMessenger.conversationId("10", "9"));
    }

    @Test public void theReplyLinkCarriesTheChatAndTheTextIntact() {
        Uri link = Uri.parse(StreakMessenger.replyLink("0:1:100:200", "🔥 hi & bye"));
        assertEquals("0:1:100:200", link.getQueryParameter("conv_id"));
        assertEquals("🔥 hi & bye", link.getQueryParameter("reply_text"));
    }

    @Test public void turningItOnArmsTheAlarmAndTheReceiverAndOffTakesThemAway() throws Exception {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        ShadowAlarmManager shadow = shadowOf(alarms);
        ComponentName receiver = new ComponentName(context, AutoStreakReceiver.class);

        Settings.AUTO_STREAK.save(true);
        AutoStreak.settingsChanged(context, true);
        Utils.awaitBackgroundTasksForTests();
        assertNotNull(shadow.peekNextScheduledAlarm());
        assertEquals(at(2026, Calendar.SEPTEMBER, 30, 12, 0), shadow.peekNextScheduledAlarm().getTriggerAtMs());
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                context.getPackageManager().getComponentEnabledSetting(receiver));

        Settings.AUTO_STREAK.save(false);
        AutoStreak.settingsChanged(context, false);
        Utils.awaitBackgroundTasksForTests();
        assertNull(shadow.peekNextScheduledAlarm());
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                context.getPackageManager().getComponentEnabledSetting(receiver));
    }

    @Test public void typingTheSamePersonAgainDoesNotSendThemASecondMessage() throws Exception {
        Settings.AUTO_STREAK.save(true);
        AutoStreak.State sent = active(0);
        sent.sentDay = "2026-09-30";
        sent.owner = "200";
        Settings.AUTO_STREAK_STATE.save(sent.format());

        Settings.AUTO_STREAK_RECIPIENT.save("@Matt");
        AutoStreak.recipientChanged(context, "matt");
        Utils.awaitBackgroundTasksForTests();
        assertEquals("2026-09-30", AutoStreak.state().sentDay);

        // Someone else starts like a switch turned on: at 9:00, today's noon is still theirs.
        Settings.AUTO_STREAK_RECIPIENT.save("@someone");
        AutoStreak.recipientChanged(context, "@Matt");
        Utils.awaitBackgroundTasksForTests();
        AutoStreak.State after = AutoStreak.state();
        assertEquals(AutoStreak.now(), after.recipient("someone").activeSince);
        assertTrue(AutoStreak.isDue(after, at(2026, Calendar.SEPTEMBER, 30, 12, 0), NOON));

        // Going back to the person who already had today's message doesn't send another.
        Settings.AUTO_STREAK_RECIPIENT.save("matt");
        AutoStreak.recipientChanged(context, "@someone");
        Utils.awaitBackgroundTasksForTests();
        assertFalse(AutoStreak.isDue(AutoStreak.state(), at(2026, Calendar.SEPTEMBER, 30, 12, 0), NOON));
    }

    @Test public void everyoneMessagedTodayStaysOnTheDaysList() {
        AutoStreak.State state = active(0);
        state.markSent("2026-09-30", "Matt");
        state.markSent("2026-09-30", "friend.one");
        state.markSent("2026-09-30", "matt");
        assertEquals("matt,friend.one", state.sentTo);
        assertTrue(state.sentOn("2026-09-30", "MATT"));
        assertTrue(state.sentOn("2026-09-30", "friend.one"));
        assertFalse(state.sentOn("2026-09-30", "someone"));
        assertFalse(state.sentOn("2026-10-01", "matt"));
        // A new day starts a new list.
        state.markSent("2026-10-01", "someone");
        assertEquals("someone", state.sentTo);
        assertFalse(state.sentOn("2026-10-01", "matt"));
    }

    @Test public void theReportSaysHowTheLastTryWentWithoutNamingAnyone() {
        assertTrue(AutoStreak.Report.INSTANCE.lines().isEmpty());

        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@matt");
        AutoStreak.State state = active(0);
        state.tryDay = "2026-09-30";
        state.tries = 2;
        state.result = AutoStreak.Result.NOT_READY;
        state.resultAt = at(2026, Calendar.SEPTEMBER, 30, 8, 15);
        state.owner = "200";
        Settings.AUTO_STREAK_STATE.save(state.format());

        String report = String.join("\n", AutoStreak.Report.INSTANCE.lines());
        assertTrue(report, report.contains("Account: the one it was set up on"));
        assertTrue(report, report.contains("Last try: NOT_READY at 2026-09-30 08:15"));
        assertTrue(report, report.contains("Alarm tries today: 2"));
        assertTrue(report, report.contains("Next alarm: 2026-09-30 12:00"));
        assertFalse(report, report.toLowerCase(java.util.Locale.ROOT).contains("matt"));
    }

    /**
     * The contacts file is TikTok's. Android's default handler deletes a database SQLite calls
     * corrupt, so a lookup in one it can't read has to leave it as it was.
     */
    @Test public void aContactsFileSqliteCannotReadIsLeftAlone() throws Exception {
        contacts("100", "200", "alice", "Alice");
        File file = context.getDatabasePath("db_im_contact-100");
        byte[] damaged = DamagedContacts.damagePagesAfterTheFirst(file);

        assertNull(StreakMessenger.findContact(context, "100", "alice"));
        assertTrue("the handle lookup deleted the contacts file", file.isFile());
        assertNull(StreakMessenger.findContactByName(context, "100", "Alice"));
        assertTrue("the name lookup deleted the contacts file", file.isFile());
        assertNull(StreakMessenger.findContactByUid(context, "100", "200"));
        assertTrue("the uid lookup deleted the contacts file", file.isFile());

        assertTrue(java.util.Arrays.equals(damaged, java.nio.file.Files.readAllBytes(file.toPath())));
    }

    private void contacts(String self, String uid, String handle, String name) {
        File file = context.getDatabasePath("db_im_contact-" + self);
        file.getParentFile().mkdirs();
        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            database.execSQL("CREATE TABLE IF NOT EXISTS IM_USER_BASE_INFO (UID TEXT, NICK_NAME TEXT, UNIQUE_ID TEXT)");
            database.execSQL("INSERT INTO IM_USER_BASE_INFO VALUES (?, ?, ?)", new Object[]{uid, name, handle});
        }
    }

    /** Taps Send it now and runs the main thread until it answers. */
    private String sendNow() throws Exception {
        AtomicReference<String> toast = new AtomicReference<>();
        AutoStreak.sendNow(context, toast::set);
        long until = System.currentTimeMillis() + 20_000;
        while (toast.get() == null && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertNotNull("Send it now never answered", toast.get());
        return toast.get();
    }

    @Test public void sendingHandsTheQuickReplyTheChatAndTheMessage() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        Settings.AUTO_STREAK_MESSAGE.save("🔥");

        assertTrue(sendNow().contains("Sent to 1/1 chat. It won't get another message today."));

        assertEquals(1, PushQuickActionReceiver.RECEIVED.size());
        Intent handed = PushQuickActionReceiver.RECEIVED.get(0);
        Uri link = Uri.parse(handed.getStringExtra(StreakMessenger.REPLY_EXTRA));
        assertEquals("0:1:100:200", link.getQueryParameter("conv_id"));
        assertEquals("🔥", link.getQueryParameter("reply_text"));
        AutoStreak.State state = AutoStreak.state();
        assertEquals("2026-09-30", state.sentDay);
        assertEquals(AutoStreak.Result.DISPATCHED, state.result);
        assertEquals("200", state.owner);
        assertEquals("friend.one", state.sentTo);
        assertFalse(AutoStreak.isDue(state, at(2026, Calendar.SEPTEMBER, 30, 13, 0), NOON));
    }

    /**
     * Send a spark instead hands the chat TikTok's spark, addressed to the friend with the spark
     * tracking the chat's streak button sends, and no text. It counts once TikTok's send listener
     * says the spark went (#626).
     */
    public static class RecentChat {
        public String getConversationId() { return "0:1:200:300"; }
        public boolean isGroupChat() { return false; }
        public Object getCoreInfo() { return null; }
        public long getUpdatedTime() { return 123456L; }
    }

    @Test public void thePickerListsThisAccountsContactsWithTheLatestChatsFirst() {
        contacts("200", "100", "Alice", "Alice");
        contacts("200", "300", "Zoe", "Zoe");
        contacts("200", "200", "Me", "Me");
        contacts("201", "400", "Other", "Other account");
        GroupChats.seen(new RecentChat());
        List<StreakContacts.Friend> friends = StreakContacts.friends(context, "200");
        assertEquals(2, friends.size());
        assertEquals("zoe", friends.get(0).handle);
        assertEquals(123456L, friends.get(0).updated);
        assertEquals("alice", friends.get(1).handle);
        assertEquals("Squad chat, @unknown, @zoe", StreakContacts.update(
                "Squad chat, @ALICE, @unknown", friends, java.util.Collections.singleton("zoe")));
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
    }

    /**
     * The picker reads the streaks TikTok already keeps in the same contacts file, with no
     * request (#804): a chat with one comes first and says its days, a streak in its "send
     * today" window still counts, and an ended one or another account's doesn't.
     */
    @Test public void chatsWithAStreakComeFirstWithTheirDays() {
        long now = 1_800_000_000L;
        contacts("200", "100", "alice", "Alice");
        contacts("200", "300", "zoe", "Zoe");
        contacts("200", "500", "max", "Max");
        GroupChats.seen(new RecentChat());
        streak("200", "0:1:100:200:200", "{\"conv_id\":\"0:1:100:200\",\"streak\":7,\"users\":[],"
                + "\"active_start\":" + (now - 100) + ",\"active_before\":" + (now + 1000)
                + ",\"end_at\":" + (now + 2000) + "}");
        streak("200", "0:1:200:500:200", "{\"streak\":2,\"users\":[],\"active_start\":" + (now - 5000)
                + ",\"active_before\":" + (now - 10) + ",\"end_at\":" + (now + 100) + "}");
        streak("200", "0:1:200:300:200", "{\"conv_id\":\"0:1:200:300\",\"streak\":3,\"users\":[],"
                + "\"active_start\":" + (now - 9000) + ",\"active_before\":" + (now - 5000)
                + ",\"end_at\":" + (now - 1) + "}");
        streak("200", "0:1:200:300:201", "{\"conv_id\":\"0:1:200:300\",\"streak\":40,\"users\":[],"
                + "\"active_start\":" + (now - 100) + ",\"active_before\":" + (now + 1000)
                + ",\"end_at\":" + (now + 2000) + "}");
        streak("200", "0:1:200:999:200", "not json");

        List<StreakContacts.Friend> friends = StreakContacts.friends(context, "200", now);
        assertEquals(3, friends.size());
        assertEquals("alice", friends.get(0).handle);
        assertEquals(7, friends.get(0).streak);
        assertEquals("max", friends.get(1).handle);
        assertEquals(2, friends.get(1).streak);
        // The most recent chat, but its streak ended.
        assertEquals("zoe", friends.get(2).handle);
        assertEquals(0, friends.get(2).streak);
    }

    private void streak(String self, String id, String data) {
        File file = context.getDatabasePath("db_im_contact-" + self);
        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            database.execSQL("CREATE TABLE IF NOT EXISTS USER_INTERACTION (ID TEXT NOT NULL, TARGET_TYPE INTEGER"
                    + " NOT NULL, BUSINESS_TYPE INTEGER NOT NULL, DATA TEXT, PRIMARY KEY (ID, TARGET_TYPE, BUSINESS_TYPE))");
            database.execSQL("INSERT INTO USER_INTERACTION VALUES (?, 2, 1, ?)", new Object[]{id, data});
        }
    }

    @Test public void aBlankOrFailedPreviewCannotBeChosen() {
        android.widget.ImageView tile = new android.widget.ImageView(context);
        tile.setImageBitmap(null);
        assertFalse(StreakPicker.canPick(tile));
        android.graphics.Bitmap loaded = android.graphics.Bitmap.createBitmap(16, 16,
                android.graphics.Bitmap.Config.ARGB_8888);
        tile.setImageBitmap(loaded);
        assertTrue(StreakPicker.canPick(tile));
        loaded.recycle();
        assertFalse(StreakPicker.canPick(tile));
    }

    @Test public void aSavedStickerUsesTheSelectedChatAndRequiresTheNativeSendAnswer() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        Settings.AUTO_STREAK_STICKER.save("id 123");
        Object chosen = new Object();
        List<String> sent = new java.util.ArrayList<>();
        StreakMessenger.stickerForTests = new StreakMessenger.SavedSticker() {
            @Override public Object find(String key) { return "id 123".equals(key) ? chosen : null; }
            @Override public boolean send(String chat, Object sticker, StreakMessenger.Listener listener) {
                assertEquals(Looper.getMainLooper(), Looper.myLooper());
                assertTrue(sticker == chosen);
                sent.add(chat);
                listener.heard(new PushQuickActionReceiver.Chat(), new PushQuickActionReceiver.Message(true));
                return true;
            }
        };
        assertTrue(sendNow().contains("Sent to 1/1 chat."));
        assertEquals(List.of("0:1:100:200"), sent);
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().result);
    }

    @Test public void aRemovedStickerDoesNotSendTextOrRecordASend() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        Settings.AUTO_STREAK_STICKER.save("id 123");
        StreakMessenger.stickerForTests = new StreakMessenger.SavedSticker() {
            @Override public Object find(String key) { return null; }
            @Override public boolean send(String chat, Object sticker, StreakMessenger.Listener listener) {
                throw new AssertionError("No sticker is available");
            }
        };
        sendNow();
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals(AutoStreak.Result.FAILED, AutoStreak.state().result);
    }

    @Test public void aSparkGoesToTheChatInPlaceOfTheMessage() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        Settings.AUTO_STREAK_SPARK.save(true);
        List<String> sent = new java.util.ArrayList<>();
        StreakMessenger.lightInteractionForTests = (conversation, peer, name, extras, listener) -> {
            assertEquals("the spark goes out on the main thread, like the button's", Looper.getMainLooper(), Looper.myLooper());
            sent.add(conversation + " " + peer + " " + name + " " + new java.util.TreeMap<>(extras));
            // Added to the chat first, then sent.
            listener.heard(new PushQuickActionReceiver.Chat(), new PushQuickActionReceiver.Message(false));
            listener.heard(new PushQuickActionReceiver.Chat(), new PushQuickActionReceiver.Message(true));
            return true;
        };

        assertTrue(sendNow().contains("Sent to 1/1 chat."));

        assertEquals(List.of("0:1:100:200 100 spark_v1 {interaction_name=spark, interaction_type=quick_reaction, message_from=spark}"), sent);
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().result);
    }

    /**
     * A spark TikTok took but never said went isn't counted as sent (#626). It reads as
     * unconfirmed, and isn't sent again that day in case it went after all.
     */
    @Test public void aQuickReplyInTheSameChatCannotConfirmASpark() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        Settings.AUTO_STREAK_SPARK.save(true);
        StreakMessenger.lightInteractionForTests = (conversation, peer, name, extras, listener) -> {
            StreakMessenger.quickReplyAnswered(conversation, PushQuickActionReceiver.sent());
            return true;
        };
        String toast = sendNow();
        assertFalse(toast, toast.startsWith("Sent to"));
        assertEquals(AutoStreak.Result.UNCONFIRMED, AutoStreak.state().result);
    }

    @Test public void noRetryAloneIsNotASuccessfulMessage() {
        class Pending {
            final PushQuickActionReceiver.Message message = new PushQuickActionReceiver.Message(false);
            final boolean retrying = false;
        }
        assertEquals(StreakMessenger.Answer.RETRYING, StreakMessenger.answerOf(true, new Pending()));
    }

    @Test public void callbackObjectsAreNeverRenderedIntoDiagnostics() throws Exception {
        StreakMessenger.Waiter waiter = new StreakMessenger.Waiter();
        waiter.heard(new PushQuickActionReceiver.Message(true), new Object() {
            @Override public String toString() { throw new AssertionError("private message rendered"); }
        });
        waiter.await("test");
    }

    @Test public void aSparkTikTokNeverAnsweredIsNotCountedAsSent() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        Settings.AUTO_STREAK_SPARK.save(true);
        StreakMessenger.lightInteractionForTests = (conversation, peer, name, extras, listener) -> {
            listener.heard(new PushQuickActionReceiver.Chat(), new PushQuickActionReceiver.Message(false));
            return true;
        };

        String toast = sendNow();

        assertFalse(toast, toast.startsWith("Sent to"));
        assertTrue(toast, toast.contains("Delivery isn't confirmed"));
        assertEquals(AutoStreak.Result.UNCONFIRMED, AutoStreak.state().result);
    }

    /** A spark TikTok's listener says failed is free to go again, and the next try sends it (#626). */
    @Test public void aSparkTikTokRefusedIsTriedAgain() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        Settings.AUTO_STREAK_SPARK.save(true);
        java.util.concurrent.atomic.AtomicInteger tries = new java.util.concurrent.atomic.AtomicInteger();
        StreakMessenger.lightInteractionForTests = (conversation, peer, name, extras, listener) -> {
            if (tries.incrementAndGet() == 1) {
                listener.heard(new PushQuickActionReceiver.Chat(), new PushQuickActionReceiver.Message(false),
                        new PushQuickActionReceiver.StatusError(-1041, "IMSDK proxy unavailable"));
            } else {
                listener.heard(new PushQuickActionReceiver.Chat(), new PushQuickActionReceiver.Message(true));
            }
            return true;
        };

        String first = sendNow();
        assertFalse(first, first.startsWith("Sent to"));
        assertEquals(AutoStreak.Result.FAILED, AutoStreak.state().result);
        assertEquals("", AutoStreak.state().sentDay);

        assertTrue(sendNow().contains("Sent to 1/1 chat."));
        assertEquals(2, tries.get());
    }

    /**
     * Send it now says sent only when TikTok's send says the message went (#626). A send TikTok
     * refused is left free, so the next try, or Send it now again, sends it.
     */
    @Test public void aMessageTikTokRefusedIsNotSentAndGoesNextTime() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        PushQuickActionReceiver.ANSWERS.add(PushQuickActionReceiver.refused());

        String first = sendNow();

        assertFalse(first, first.startsWith("Sent to"));
        assertTrue(first, first.startsWith("The message didn't go through."));
        AutoStreak.State state = AutoStreak.state();
        assertEquals(AutoStreak.Result.FAILED, state.result);
        assertEquals("", state.sentDay);
        assertTrue(AutoStreak.isDue(state, at(2026, Calendar.SEPTEMBER, 30, 13, 0), NOON));
        assertEquals(1, AutoStreak.missed().length());

        assertTrue(sendNow().contains("Sent to 1/1 chat. It won't get another message today."));
        assertEquals(2, PushQuickActionReceiver.RECEIVED.size());
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().result);
    }

    /** A send that threw inside TikTok comes back failed too, and the chat stays free. */
    @Test public void aSendThatThrewInsideTikTokIsNotSent() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        PushQuickActionReceiver.ANSWER = PushQuickActionReceiver.threw();

        assertFalse(sendNow().startsWith("Sent to"));
        assertEquals(AutoStreak.Result.FAILED, AutoStreak.state().result);
        assertEquals("", AutoStreak.state().sentDay);
    }

    /**
     * A message TikTok took over to retry on its own, or never answered for, may still go out, so
     * it reads as unconfirmed and isn't sent a second time (#626).
     */
    @Test public void aMessageTikTokIsRetryingOrNeverAnsweredReadsAsUnconfirmed() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        contacts("200", "101", "Friend.Two", "Two");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one, @friend.two");
        PushQuickActionReceiver.ANSWERS.add(PushQuickActionReceiver.retrying());
        PushQuickActionReceiver.ANSWER = null;

        String toast = sendNow();

        assertTrue(toast, toast.contains("Delivery isn't confirmed"));
        AutoStreak.State state = AutoStreak.state();
        assertEquals(AutoStreak.Result.UNCONFIRMED, state.recipient("friend.one").result);
        assertEquals(AutoStreak.Result.UNCONFIRMED, state.recipient("friend.two").result);

        assertTrue(sendNow().startsWith("Delivery unconfirmed: 2/2 chats."));
        assertEquals("nothing goes out twice", 2, PushQuickActionReceiver.RECEIVED.size());
    }

    /**
     * With TikTok's im_send_msg_refactor setting off, the quick reply goes through TikTok's older
     * sender, which never answers (#626). Every message went, yet read as unconfirmed, wasn't
     * tried again, and Send it now sent nothing. The hand-off now counts as sent, and a chat with
     * no message yet still gets one.
     */
    @Test public void aMessageTikToksOlderSenderTookCountsAsSent() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        contacts("200", "101", "Friend.Two", "Two");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        PushQuickActionReceiver.ANSWER = PushQuickActionReceiver.OLDER_SENDER;

        String toast = sendNow();

        assertTrue(toast, toast.startsWith("Sent to 1/1 chat."));
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().recipient("friend.one").result);
        assertTrue(String.join("\n", AutoStreak.Report.INSTANCE.lines()).contains("TikTok's older sender"));

        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one, @friend.two");
        assertTrue(sendNow().startsWith("Sent to 2/2 chats."));
        assertEquals("only the chat without today's message got one", 2, PushQuickActionReceiver.RECEIVED.size());
    }

    /**
     * TikTok's answer is read by the names its message and error kept, the way TikTok 48.4.2's
     * quick reply returns it and its send listener is told.
     */
    @Test public void tikToksAnswerIsReadFromWhatTheSendReturns() {
        assertEquals(StreakMessenger.Answer.SENT, StreakMessenger.answerOf(true, PushQuickActionReceiver.sent()));
        assertEquals(StreakMessenger.Answer.RETRYING, StreakMessenger.answerOf(true, PushQuickActionReceiver.retrying()));
        assertEquals(StreakMessenger.Answer.FAILED, StreakMessenger.answerOf(true, PushQuickActionReceiver.refused()));
        assertEquals(StreakMessenger.Answer.FAILED, StreakMessenger.answerOf(true, PushQuickActionReceiver.threw()));
        assertNull("nothing to read", StreakMessenger.answerOf(true, new Object()));
        assertNull("the suspended marker", StreakMessenger.answerOf(true, Thread.State.RUNNABLE));

        // The listener: added, then sent or failed. A chat's own older message doesn't count.
        assertNull(StreakMessenger.answerOf(false, new PushQuickActionReceiver.Chat(), new PushQuickActionReceiver.Message(false)));
        assertNull(StreakMessenger.answerOf(false, new PushQuickActionReceiver.Chat()));
        assertEquals(StreakMessenger.Answer.SENT, StreakMessenger.answerOf(false,
                new PushQuickActionReceiver.Chat(), new PushQuickActionReceiver.Message(true)));
        assertEquals(StreakMessenger.Answer.FAILED, StreakMessenger.answerOf(false, new PushQuickActionReceiver.Chat(),
                new PushQuickActionReceiver.Message(false), new PushQuickActionReceiver.StatusError(-1051, "invalid")));
    }

    @Test public void aSparkIsAddressedToTheOtherPersonInAOneToOneChat() {
        assertEquals("100", StreakMessenger.peerOf("200", "0:1:100:200"));
        assertEquals("300", StreakMessenger.peerOf("200", "0:1:200:300"));
        assertEquals("", StreakMessenger.peerOf("200", "0:2:7041:1"));
        assertEquals("", StreakMessenger.peerOf("200", "0:1:100:300"));
        assertEquals("", StreakMessenger.peerOf(null, "0:1:100:200"));
    }

    /** Without TikTok's light interaction service the spark fails like any send and nothing else goes out. */
    @Test public void aSparkWithNoServiceSendsNothingAndCountsAsFailed() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        Settings.AUTO_STREAK_SPARK.save(true);

        sendNow();

        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals(AutoStreak.Result.FAILED, AutoStreak.state().result);
    }

    @Test public void aGroupIsMessagedByTheNameTheInboxShowsWithEmojiIntact() throws Exception {
        GroupChats.resetForTests();
        GroupChats.remember(context, "200", "0:2:99", "Squad D83DDD25");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("squad D83DDD25");
        Settings.AUTO_STREAK_MESSAGE.save("D83DDD25 streak");

        assertTrue(sendNow().contains("Sent to 1/1 chat."));

        assertEquals(1, PushQuickActionReceiver.RECEIVED.size());
        Uri link = Uri.parse(PushQuickActionReceiver.RECEIVED.get(0).getStringExtra(StreakMessenger.REPLY_EXTRA));
        assertEquals("0:2:99", link.getQueryParameter("conv_id"));
        assertEquals("D83DDD25 streak", link.getQueryParameter("reply_text"));
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().result);
        GroupChats.resetForTests();
        context.getSharedPreferences(GroupChats.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void aGroupNobodyLoadedIsNamedInTheAnswer() throws Exception {
        GroupChats.resetForTests();
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("Ghost Crew");

        String toast = sendNow();

        assertTrue(toast, toast.contains("ghost crew"));
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals(AutoStreak.Result.NOT_FOUND, AutoStreak.state().result);
    }

    @Test public void aHandOffTheMainThreadNeverTookIsCalledOffNotSentLate() throws Exception {
        StreakMessenger.handOffMillis = 200L;
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread sender = new Thread(() -> {
            try {
                StreakMessenger.deliver(context, "0:1:100:200", "hi");
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });
        sender.start();
        sender.join(5_000);
        assertNotNull("the hand-off should have timed out", failure.get());
        // The main thread gets to the queued hand-off only now, after the try was counted as failed.
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
    }

    /** A friend who changes their @handle keeps getting the streak in the same chat (#626). */
    @Test public void aFriendWhoRenamedTheirHandleIsFoundByTheChatTheirStreakWentTo() throws Exception {
        contacts("200", "100", "Friend.One", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one");
        assertTrue(sendNow().contains("Sent to 1/1 chat."));

        // They rename. TikTok's contacts carry the new handle under the same uid.
        File file = context.getDatabasePath("db_im_contact-200");
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(file.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            database.execSQL("UPDATE IM_USER_BASE_INFO SET UNIQUE_ID = 'friend.renamed' WHERE UID = '100'");
        }
        assertEquals("Found Friend in your chats.", AutoStreak.recipientNote(context, "@friend.one"));

        AutoStreak.nowForTests = at(2026, Calendar.OCTOBER, 1, 9, 0);
        assertTrue(sendNow().contains("Sent to 1/1 chat."));

        assertEquals(2, PushQuickActionReceiver.RECEIVED.size());
        Uri link = Uri.parse(PushQuickActionReceiver.RECEIVED.get(1).getStringExtra(StreakMessenger.REPLY_EXTRA));
        assertEquals("0:1:100:200", link.getQueryParameter("conv_id"));
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().result);
    }

    /** Only a chat with one other person counts, and only while that person is still a contact. */
    @Test public void aRenamedLookupNeedsAOneToOneChatWithSomeoneStillThere() {
        contacts("200", "100", "friend.one", "Friend");
        assertEquals("0:1:100:200", StreakMessenger.renamed(context, "200", "0:1:100:200").conversationId);
        assertNull("not this account's chat", StreakMessenger.renamed(context, "200", "0:1:100:300"));
        assertNull("nobody with that uid", StreakMessenger.renamed(context, "200", "0:1:200:999"));
        assertNull("a group", StreakMessenger.renamed(context, "200", "0:2:7041:1"));
        assertNull(StreakMessenger.renamed(context, "200", ""));
        assertNull(StreakMessenger.renamed(context, null, "0:1:100:200"));
    }

    @Test public void someoneWithNoChatIsNotMessaged() throws Exception {
        contacts("200", "100", "friend.one", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("stranger");

        String toast = sendNow();

        assertTrue(toast, toast.contains("@stranger"));
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals(AutoStreak.Result.NOT_FOUND, AutoStreak.state().result);
        assertEquals("", AutoStreak.state().sentDay);
    }

    @Test public void anotherAccountDoesNotSendForTheOneItWasSetUpOn() throws Exception {
        contacts("200", "100", "friend.one", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        AutoStreak.State state = AutoStreak.state();
        state.owner = "300";
        Settings.AUTO_STREAK_STATE.save(state.format());

        sendNow();

        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals(AutoStreak.Result.OTHER_ACCOUNT, AutoStreak.state().result);
    }

    @Test public void messagingThatNeverStartsSendsNothing() throws Exception {
        contacts("200", "100", "friend.one", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        StreakMessenger.readyForTests = false;

        sendNow();

        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals(AutoStreak.Result.NOT_READY, AutoStreak.state().result);
    }

    @Test public void theRecipientRowSaysWhoTheHandleIs() {
        contacts("200", "100", "friend.one", "Friend");
        assertEquals("Found Friend in your chats.", AutoStreak.recipientNote(context, "@Friend.One"));
        assertTrue(AutoStreak.recipientNote(context, "nobody").startsWith("No chat with @nobody"));
        assertNull(AutoStreak.recipientNote(context, ""));
    }

    @Test public void eachCommaOrLineEntryHasItsOwnNormalizedHandle() {
        assertEquals(List.of("friend.one", "friend.two", "friend_three"), StreakMessenger.handlesOf(
                " @Friend.One, friend.two\r\nhttps://www.tiktok.com/@friend_three?lang=en\n@FRIEND.ONE,, "));
        assertEquals(List.of(), StreakMessenger.handlesOf(null));
        assertEquals(List.of(), StreakMessenger.handlesOf("https://vm.tiktok.com/ZMabc123/\n,"));
    }

    @Test public void recipientsKeepTheirOwnIdentityAttemptsAndReservationAfterReload() {
        AutoStreak.State state = active(12L);
        state.owner = "200";
        AutoStreak.RecipientState first = state.record("friend.one");
        first.conversation = "0:1:100:200";
        first.dispatchDay = "2026-09-30";
        first.tryDay = "2026-09-30";
        first.tries = 1;
        first.result = AutoStreak.Result.DISPATCHING;
        state.record("friend.two").note("2026-09-30", AutoStreak.Result.NOT_FOUND, true);

        AutoStreak.State read = AutoStreak.State.parse(state.format());
        assertEquals("0:1:100:200", read.recipient("friend.one").conversation);
        assertEquals("2026-09-30", read.recipient("friend.one").dispatchDay);
        assertEquals(AutoStreak.Result.DISPATCHING, read.recipient("friend.one").result);
        assertEquals(1, read.recipient("friend.one").triesOn("2026-09-30"));
        assertEquals("", read.recipient("friend.two").dispatchDay);
        assertEquals(AutoStreak.Result.NOT_FOUND, read.recipient("friend.two").result);
        assertEquals(1, read.recipient("friend.two").triesOn("2026-09-30"));
    }

    /** A chat with a streak that TikTok's contacts file says is still going at the test's time. */
    private void going(String chat) {
        long now = AutoStreak.now() / 1000;
        streak("200", chat + ":200", "{\"conv_id\":\"" + chat + "\",\"streak\":7,\"users\":[],\"active_start\":"
                + (now - 100) + ",\"active_before\":" + (now + 1000) + ",\"end_at\":" + (now + 200_000) + "}");
    }

    /** #626: the switch messages the chats with a streak, nobody else, and reads who they are once a day. */
    @Test public void everyChatWithAStreakIsMessagedOnceADayWithoutNamingIt() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        contacts("200", "500", "no.streak", "Third");
        going("0:1:100:200");
        going("0:1:200:300");
        assertFalse("on without being asked", Settings.AUTO_STREAK_EVERYONE.get());
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_EVERYONE.save(true);
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 12, 0);
        Settings.AUTO_STREAK_STATE.save(active(1).format());
        assertTrue(AutoStreak.isDue(AutoStreak.state(), AutoStreak.now(), NOON));

        assertEquals(AutoStreak.Result.DISPATCHED, attemptOnWorker(true, false));
        assertEquals(java.util.Set.of("0:1:100:200", "0:1:200:300"), new java.util.HashSet<>(receivedChats()));
        assertEquals(2, receivedChats().size());
        assertTrue(AutoStreak.statusLine(context), AutoStreak.statusLine(context).contains("Sent to 2/2 chats."));

        // A streak that starts later the same day isn't on the day's list, and nobody hears twice.
        going("0:1:200:500");
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 18, 0);
        assertFalse(AutoStreak.isDue(AutoStreak.state(), AutoStreak.now(), NOON));
        attemptOnWorker(true, false);
        assertEquals(2, receivedChats().size());
        assertEquals(at(2026, Calendar.OCTOBER, 1, 12, 0),
                AutoStreak.nextAlarm(AutoStreak.state(), AutoStreak.now(), NOON));

        AutoStreak.nowForTests = at(2026, Calendar.OCTOBER, 1, 12, 0);
        assertEquals(AutoStreak.Result.DISPATCHED, attemptOnWorker(true, false));
        assertEquals(5, receivedChats().size());
        assertTrue(receivedChats().contains("0:1:200:500"));

        // Off again, the found chats are nobody's to message.
        Settings.AUTO_STREAK_EVERYONE.save(false);
        AutoStreak.nowForTests = at(2026, Calendar.OCTOBER, 2, 12, 0);
        assertEquals(AutoStreak.Result.NO_RECIPIENT, attemptOnWorker(true, false));
        assertEquals(5, receivedChats().size());
    }

    @Test public void aDayWithNoStreaksSendsNothingAndWaitsForTomorrow() throws Exception {
        contacts("200", "500", "no.streak", "Third");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_EVERYONE.save(true);
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 12, 0);
        Settings.AUTO_STREAK_STATE.save(active(1).format());

        assertEquals(AutoStreak.Result.NO_RECIPIENT, attemptOnWorker(true, false));
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertFalse(AutoStreak.isDue(AutoStreak.state(), AutoStreak.now(), NOON));
        assertEquals(at(2026, Calendar.OCTOBER, 1, 12, 0),
                AutoStreak.nextAlarm(AutoStreak.state(), AutoStreak.now(), NOON));
        assertTrue(AutoStreak.statusLine(context).contains("No chat has a streak right now."));
    }

    @Test public void turningOnEveryChatAfterTheTimeSendsNothingToday() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        going("0:1:100:200");
        going("0:1:200:300");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        long configured = at(2026, Calendar.SEPTEMBER, 30, 9, 0);
        AutoStreak.State state = active(configured);
        state.owner = "200";
        state.record("friend.one").note("2026-09-30", AutoStreak.Result.NOT_FOUND, true);
        Settings.AUTO_STREAK_STATE.save(state.format());
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 13, 0);
        Settings.AUTO_STREAK_EVERYONE.save(true);

        java.util.concurrent.atomic.AtomicBoolean told = new java.util.concurrent.atomic.AtomicBoolean();
        AutoStreak.everyoneChanged(context, () -> told.set(true));
        Utils.awaitBackgroundTasksForTests();
        shadowOf(Looper.getMainLooper()).idle();

        assertTrue(told.get());
        assertEquals("Chats with a streak at the last look: 2.", AutoStreak.everyoneLine(context));
        assertEquals("the entered friend's retry moved", configured,
                AutoStreak.state().recipient("friend.one").activeSince);
        attemptOnWorker(true, false);
        assertEquals("a changed setting sent a message", List.of("0:1:100:200"), receivedChats());
        AutoStreak.nowForTests = at(2026, Calendar.OCTOBER, 1, 12, 0);
        attemptOnWorker(true, false);
        assertEquals(List.of("0:1:100:200", "0:1:100:200", "0:1:200:300"), receivedChats());
    }

    @Test public void contactsThatCannotBeReadAreLookedAtAgain() throws Exception {
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_EVERYONE.save(true);
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 12, 0);
        Settings.AUTO_STREAK_STATE.save(active(1).format());
        assertEquals(AutoStreak.Result.NO_RECIPIENT, attemptOnWorker(true, false));
        assertTrue("a file that wasn't there counted as no streaks",
                AutoStreak.isDue(AutoStreak.state(), AutoStreak.now(), NOON));

        contacts("200", "100", "friend.one", "First");
        going("0:1:100:200");
        assertEquals(AutoStreak.Result.DISPATCHED, attemptOnWorker(true, false));
        assertEquals(List.of("0:1:100:200"), receivedChats());
    }

    /** A long list takes more than one run, and a run that sent until its time was up isn't a failed try. */
    @Test public void aRunThatEndsOnTimeWithChatsLeftGoesOnSoonWithoutUsingUpTheDaysTries() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,friend.two");
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 12, 0);
        Settings.AUTO_STREAK_STATE.save(active(1).format());
        PushQuickActionReceiver.AFTER_RECEIVE = intent -> StreakMessenger.settleMillis = 1_000_000L;

        Thread worker = new Thread(() -> AutoStreak.alarmRun(context));
        worker.start();
        long until = System.currentTimeMillis() + 10_000;
        while (worker.isAlive() && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle();
            worker.join(10);
        }
        assertFalse(worker.isAlive());

        assertEquals(List.of("0:1:100:200"), receivedChats());
        assertEquals(AutoStreak.Result.PARTIAL, AutoStreak.state().result);
        assertEquals(0, AutoStreak.state().triesOn("2026-09-30"));
        assertEquals(AutoStreak.now() + AutoStreak.RETRY_MILLIS,
                AutoStreak.nextAlarm(AutoStreak.state(), AutoStreak.now(), NOON));
    }

    @Test public void twoRecipientsDispatchToTheirOwnChatsWithoutDuplicatingTypedAliases() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@Friend.One, friend.two\n@FRIEND.ONE");

        assertTrue(sendNow().contains("Sent to 2/2 chats. They won't get another message today."));
        assertEquals(List.of("0:1:100:200", "0:1:200:300"), receivedChats());
        assertEquals("0:1:100:200", AutoStreak.state().recipient("friend.one").conversation);
        assertEquals("0:1:200:300", AutoStreak.state().recipient("friend.two").conversation);
        assertEquals(1, AutoStreak.state().recipient("friend.one").triesOn("2026-09-30"));
        sendNow();
        assertEquals("reopening or Send it now doesn't repeat accepted dispatches", 2,
                PushQuickActionReceiver.RECEIVED.size());
    }

    @Test public void aFailedRecipientRetriesWithoutRepeatingTheSuccessfulConversation() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one\nfriend.two");

        assertTrue(sendNow().contains("Sent to 1/2 chats. The rest still need a message."));
        assertEquals(AutoStreak.Result.PARTIAL, AutoStreak.state().result);
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().recipient("friend.one").result);
        assertEquals(AutoStreak.Result.NOT_FOUND, AutoStreak.state().recipient("friend.two").result);
        contacts("200", "300", "friend.two", "Second");

        sendNow();
        assertEquals(List.of("0:1:100:200", "0:1:200:300"), receivedChats());
        assertEquals(1, AutoStreak.state().recipient("friend.one").triesOn("2026-09-30"));
        assertEquals(2, AutoStreak.state().recipient("friend.two").triesOn("2026-09-30"));
    }

    @Test public void distinctHandlesResolvingToOneUidDispatchOnlyOnce() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "100", "old.name", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,old.name");

        assertTrue(sendNow().contains("Sent to 1/1 chat. It won't get another message today."));
        assertEquals(List.of("0:1:100:200"), receivedChats());
        assertEquals("2026-09-30", AutoStreak.state().recipient("old.name").dispatchDay);
    }

    @Test public void anOldSingleRecipientJournalDoesNotReserveEveryNameInANewList() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("@friend.one,@friend.two");
        Settings.AUTO_STREAK_STATE.save("1|2026-09-30||0|SENT|0|0|200");

        sendNow();

        // The old whole-field parser chose the final @handle, so only that chat was reserved.
        assertEquals(List.of("0:1:100:200"), receivedChats());
        assertEquals("2026-09-30", AutoStreak.state().recipient("friend.two").dispatchDay);
        assertEquals(AutoStreak.Result.DISPATCHED,
                AutoStreak.State.parse("1|2026-09-30||0|SENT|0|0|200").result);
    }

    @Test public void rebindingAnAccountKeepsEachAccountsConversationReservation() throws Exception {
        contacts("200", "300", "friend.two", "Second");
        contacts("300", "200", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.two");
        sendNow();

        SignedInUser.idForTests = "300";
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        AutoStreak.recipientChanged(context, "friend.two");
        Utils.awaitBackgroundTasksForTests();
        sendNow();
        assertEquals("the two accounts use the same native chat ID but their own journal", 2,
                PushQuickActionReceiver.RECEIVED.size());
        assertEquals(List.of("0:1:200:300", "0:1:200:300"), receivedChats());

        SignedInUser.idForTests = "200";
        Settings.AUTO_STREAK_RECIPIENT.save("friend.two");
        AutoStreak.recipientChanged(context, "friend.one");
        Utils.awaitBackgroundTasksForTests();
        sendNow();
        assertEquals("switching back cannot repeat this account's dispatch", 2,
                PushQuickActionReceiver.RECEIVED.size());
        assertEquals("2026-09-30", AutoStreak.state().recipient("friend.two").dispatchDay);
    }

    @Test public void aLegacyDispatchSurvivesRebindingAnAccountAndSwitchingBack() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        Settings.AUTO_STREAK_STATE.save("1|2026-09-30||0|SENT|0|0|200|friend.one");

        SignedInUser.idForTests = "300";
        AutoStreak.recipientChanged(context, "friend.one");
        Utils.awaitBackgroundTasksForTests();
        SignedInUser.idForTests = "200";
        AutoStreak.recipientChanged(context, "friend.one");
        Utils.awaitBackgroundTasksForTests();
        sendNow();

        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals("2026-09-30", AutoStreak.state().recipient("friend.one").dispatchDay);
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().recipient("friend.one").result);
    }

    @Test public void aManualSendWithTheSwitchOffStillReportsTheDispatch() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");

        assertTrue(sendNow().contains("Sent to 1/1 chat. It won't get another message today."));
        assertEquals(List.of("0:1:100:200"), receivedChats());
        assertNull(AutoStreak.statusLine(context));
    }

    @Test public void aWarmupThatCannotFitTheBudgetDoesNotCallTheNativeReceiver() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        StreakMessenger.warmUpMillis = 10_000L;

        assertEquals(AutoStreak.Result.NOT_READY, attemptOnWorker(1_000L, true, false));
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals("", AutoStreak.state().recipient("friend.one").dispatchDay);
    }

    @Test public void oneRecipientsExhaustedAlarmRetriesDoNotExhaustAnother() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,friend.two");
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 13, 0);
        AutoStreak.State state = active(0);
        state.owner = "200";
        AutoStreak.RecipientState first = state.record("friend.one");
        first.tryDay = "2026-09-30";
        first.tries = AutoStreak.TRIES_PER_DAY;
        Settings.AUTO_STREAK_STATE.save(state.format());

        assertEquals(AutoStreak.Result.DISPATCHED, attemptOnWorker(true, false));
        assertEquals(List.of("0:1:200:300"), receivedChats());
        assertEquals(AutoStreak.TRIES_PER_DAY, AutoStreak.state().recipient("friend.one").triesOn("2026-09-30"));
        assertEquals(1, AutoStreak.state().recipient("friend.two").triesOn("2026-09-30"));
        assertEquals(at(2026, Calendar.OCTOBER, 1, 12, 0),
                AutoStreak.nextAlarm(AutoStreak.state(), AutoStreak.now(), NOON));
        assertTrue(AutoStreak.statusLine(context).contains("Next message: tomorrow"));
    }

    @Test public void addingARecipientAfterTheTimePreservesAnotherRecipientsRetry() throws Exception {
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        long configured = at(2026, Calendar.SEPTEMBER, 30, 9, 0);
        AutoStreak.State state = active(configured);
        state.owner = "200";
        state.record("friend.one").note("2026-09-30", AutoStreak.Result.NOT_FOUND, true);
        Settings.AUTO_STREAK_STATE.save(state.format());
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 13, 0);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,friend.two");

        AutoStreak.recipientChanged(context, "friend.one");
        Utils.awaitBackgroundTasksForTests();

        assertEquals(configured, AutoStreak.state().activeSince);
        assertEquals(configured, AutoStreak.state().recipient("friend.one").activeSince);
        assertEquals(AutoStreak.now(), AutoStreak.state().recipient("friend.two").activeSince);
        assertEquals(AutoStreak.now() + AutoStreak.RETRY_MILLIS,
                AutoStreak.nextAlarm(AutoStreak.state(), AutoStreak.now(), NOON));
    }

    @Test public void anAccountChangeWhileTheHandoffIsQueuedCancelsNativeInvocation() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        AtomicReference<AutoStreak.Result> outcome = new AtomicReference<>();
        Thread worker = new Thread(() -> outcome.set(AutoStreak.attempt(context, 5_000L, false, true)));
        worker.start();
        try {
            long until = System.currentTimeMillis() + 3_000;
            boolean waiting = false;
            while (!waiting && worker.isAlive() && System.currentTimeMillis() < until) {
                for (StackTraceElement frame : worker.getStackTrace()) {
                    waiting |= frame.getClassName().equals("java.util.concurrent.CountDownLatch")
                            && frame.getMethodName().equals("await");
                }
                if (!waiting) Thread.sleep(10);
            }
            assertTrue("the worker never queued its main-thread handoff", waiting);
            SignedInUser.idForTests = "300";
            shadowOf(Looper.getMainLooper()).idle();
            worker.join(5_000);
            assertEquals(AutoStreak.Result.OTHER_ACCOUNT, outcome.get());
            assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
            assertEquals("", AutoStreak.state().recipient("friend.one").dispatchDay);
        } finally {
            shadowOf(Looper.getMainLooper()).idle();
            worker.join(5_000);
        }
    }

    @Test public void anAccountChangeBetweenRecipientsCannotSendTheRemainingChat() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,friend.two");
        PushQuickActionReceiver.AFTER_RECEIVE = intent -> SignedInUser.idForTests = "400";

        sendNow();

        assertEquals(List.of("0:1:100:200"), receivedChats());
        assertEquals(AutoStreak.Result.OTHER_ACCOUNT, AutoStreak.state().recipient("friend.two").result);
        assertEquals("", AutoStreak.state().recipient("friend.two").dispatchDay);
    }

    @Test public void aReloadOfTheJournalAtNativeHandoffRetriesOnlyTheUnvisitedRecipient() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,friend.two");
        AtomicReference<String> atHandoff = new AtomicReference<>();
        PushQuickActionReceiver.AFTER_RECEIVE = intent -> {
            // The store settings persist to; a fresh context's own prefs file is a different one.
            atHandoff.set(Setting.preferences.preferences.getString(Settings.AUTO_STREAK_STATE.key, ""));
            // Stop the second recipient, leaving a snapshot from before the worker's completion write.
            SignedInUser.idForTests = "";
        };
        sendNow();
        AutoStreak.State persisted = AutoStreak.State.parse(atHandoff.get());
        assertEquals(AutoStreak.Result.DISPATCHING, persisted.recipient("friend.one").result);
        assertEquals("2026-09-30", persisted.recipient("friend.one").dispatchDay);

        // Represents a process killed after native handoff but before its completion write.
        assertTrue(Settings.AUTO_STREAK_STATE.save(atHandoff.get()));
        resetProcessState();
        SignedInUser.idForTests = "200";
        PushQuickActionReceiver.AFTER_RECEIVE = null;
        sendNow();

        assertEquals(List.of("0:1:100:200", "0:1:200:300"), receivedChats());
        assertEquals(AutoStreak.Result.DISPATCHING, AutoStreak.state().recipient("friend.one").result);
        assertEquals(AutoStreak.Result.DISPATCHED, AutoStreak.state().recipient("friend.two").result);
        assertFalse(AutoStreak.statusLine(context).contains("Sent"));
        assertTrue(AutoStreak.statusLine(context).startsWith("Delivery unconfirmed: 2/2 chats."));
    }

    @Test public void aReceiverThrowAfterAcceptingTheMessageDoesNotAuthorizeADuplicateRetry() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        PushQuickActionReceiver.AFTER_RECEIVE = intent -> { throw new IllegalStateException("after enqueue"); };

        sendNow();
        assertEquals(AutoStreak.Result.UNCONFIRMED, AutoStreak.state().recipient("friend.one").result);
        assertTrue("a throw after the hand-off isn't called sent",
                AutoStreak.statusLine(context).startsWith("Delivery unconfirmed: 1/1 chat."));
        PushQuickActionReceiver.AFTER_RECEIVE = null;
        sendNow();
        assertEquals(List.of("0:1:100:200"), receivedChats());
        assertEquals(1, AutoStreak.state().recipient("friend.one").triesOn("2026-09-30"));
    }

    @Test public void theRecipientRowResolvesEveryEnteredHandle() {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        assertEquals("Found First in your chats.\nFound Second in your chats.",
                AutoStreak.recipientNote(context, "friend.one,@Friend.Two,FRIEND.ONE"));
        assertTrue(AutoStreak.recipientNote(context, "friend.one,missing").contains("@missing"));
    }

    // #637: Missed messages, a message per chat and a time per chat.

    @Test public void aMissedTryIsKeptWithTheChatAndWhyAndTheReportLeavesTheChatOut() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,stranger");
        assertNull(AutoStreak.missedText(context));

        sendNow();

        assertEquals(List.of("0:1:100:200"), receivedChats());
        String missed = AutoStreak.missedText(context);
        assertNotNull(missed);
        assertTrue(missed, missed.contains(", @stranger\nThe chat didn't turn up on this account. Try 1 of 6."));
        assertFalse("a chat that got its message isn't missed: " + missed, missed.contains("friend.one"));
        String report = String.join("\n", AutoStreak.Report.INSTANCE.lines());
        assertTrue(report, report.contains("Missed tries kept: 1"));
        assertTrue(report, report.contains("Missed: 2026-09-30 09:00 NOT_FOUND, try 1"));
        assertFalse(report, report.contains("stranger"));
    }

    @Test public void theDaysLastTrySaysSoAndTheListKeepsOnlyTheNewest() throws Exception {
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        StreakMessenger.readyForTests = false;
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 13, 0);
        AutoStreak.State state = active(0);
        state.owner = "200";
        AutoStreak.RecipientState record = state.record("friend.one");
        record.tryDay = "2026-09-30";
        record.tries = AutoStreak.TRIES_PER_DAY - 1;
        Settings.AUTO_STREAK_STATE.save(state.format());
        contacts("200", "100", "friend.one", "First");
        org.json.JSONArray full = new org.json.JSONArray();
        for (int i = 0; i < AutoStreak.MISSED_KEPT; i++) {
            full.put(new org.json.JSONArray().put(at(2026, Calendar.SEPTEMBER, 29, 12, 0) - i * 60_000L)
                    .put("@old." + i).put("FAILED").put(1));
        }
        Settings.AUTO_STREAK_MISSED.save(full.toString());

        assertEquals(AutoStreak.Result.NOT_READY, attemptOnWorker(true, false));

        String missed = AutoStreak.missedText(context);
        String newest = "@friend.one\nTikTok's messages didn't start in time. Try 6 of 6. No more tries that day.";
        assertTrue(missed, missed.contains(newest));
        assertTrue("the newest comes first: " + missed, missed.indexOf(newest) < missed.indexOf("@old.0"));
        assertEquals(AutoStreak.MISSED_KEPT, AutoStreak.missed().length());
        assertFalse("the oldest made room", missed.contains("@old." + (AutoStreak.MISSED_KEPT - 1)));
        assertTrue(missed.contains("@old." + (AutoStreak.MISSED_KEPT - 2) + "\nTikTok didn't take the message. Try 1 of 6."));
        assertTrue(PushQuickActionReceiver.RECEIVED.isEmpty());
    }

    @Test public void eachChatGetsALineOfMessagePickedForItAndTheDay() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,friend.two");
        Settings.AUTO_STREAK_MESSAGE.save(" hi \nhey\n\nyo\nhey");
        assertEquals("off, the message goes as typed", "hi \nhey\n\nyo\nhey", AutoStreak.message("friend.one", "2026-09-30"));

        Settings.AUTO_STREAK_MIX.save(true);
        assertEquals(List.of("hi", "hey", "yo"), AutoStreak.messageChoices());
        java.util.Set<String> days = new java.util.HashSet<>();
        java.util.Set<String> chats = new java.util.HashSet<>();
        Calendar day = Calendar.getInstance();
        day.clear();
        day.set(2026, Calendar.JANUARY, 1, 12, 0);
        for (int i = 0; i < 30; i++) {
            String name = AutoStreak.day(day.getTimeInMillis());
            String picked = AutoStreak.message("friend.one", name);
            assertTrue(picked, AutoStreak.messageChoices().contains(picked));
            assertEquals("a retry sends the same one", picked, AutoStreak.message("friend.one", name));
            days.add(picked);
            for (int chat = 0; chat < 10; chat++) chats.add(AutoStreak.message("chat." + chat, name));
            day.add(Calendar.DAY_OF_YEAR, 1);
        }
        assertEquals("every line comes up over a month", 3, days.size());
        assertEquals(3, chats.size());

        Settings.AUTO_STREAK_BUILT_IN.save(true);
        assertEquals(3 + AutoStreak.BUILT_IN_MESSAGES.size(), AutoStreak.messageChoices().size());
        Settings.AUTO_STREAK_MESSAGE.save("");
        assertEquals(AutoStreak.BUILT_IN_MESSAGES, AutoStreak.messageChoices());
        Settings.AUTO_STREAK_BUILT_IN.save(false);
        assertEquals(List.of("🔥"), AutoStreak.messageChoices());

        Settings.AUTO_STREAK_MESSAGE.save("hi\nhey\nyo");
        sendNow();
        assertEquals(List.of(AutoStreak.message("friend.one", "2026-09-30"),
                AutoStreak.message("friend.two", "2026-09-30")), receivedTexts());
        assertEquals("only the chats picked get a message", List.of("0:1:100:200", "0:1:200:300"), receivedChats());
    }

    @Test public void eachChatsOwnTimeSendsOnlyThatChatAndTheAlarmMovesToTheNext() throws Exception {
        contacts("200", "100", "friend.one", "First");
        contacts("200", "300", "friend.two", "Second");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one,friend.two");
        Settings.AUTO_STREAK_MINUTE.save(16 * 60);
        Settings.AUTO_STREAK_RANDOM.save(true);
        Settings.AUTO_STREAK_LATEST_MINUTE.save(20 * 60);

        AutoStreak.Times shared = AutoStreak.times();
        assertEquals("off, every chat has the day's one time", shared.minuteOn("2026-09-30"),
                shared.forChat("friend.one").minuteOn("2026-09-30"));
        Settings.AUTO_STREAK_RANDOM_EACH.save(true);
        AutoStreak.Times times = AutoStreak.times();
        int differ = 0;
        Calendar day = Calendar.getInstance();
        day.clear();
        day.set(2026, Calendar.JANUARY, 1, 12, 0);
        for (int i = 0; i < 60; i++) {
            String name = AutoStreak.day(day.getTimeInMillis());
            int one = times.forChat("friend.one").minuteOn(name);
            assertTrue(one >= 16 * 60 && one <= 20 * 60);
            if (one != times.forChat("friend.two").minuteOn(name)) differ++;
            day.add(Calendar.DAY_OF_YEAR, 1);
        }
        assertTrue(differ + " of 60 days differ", differ >= 55);

        int one = times.forChat("friend.one").minuteOn("2026-09-30");
        int two = times.forChat("friend.two").minuteOn("2026-09-30");
        assertTrue("these two share today's minute", one != two);
        String first = one < two ? "friend.one" : "friend.two";
        String firstChat = one < two ? "0:1:100:200" : "0:1:200:300";
        long firstAt = at(2026, Calendar.SEPTEMBER, 30, Math.min(one, two) / 60, Math.min(one, two) % 60);
        long secondAt = at(2026, Calendar.SEPTEMBER, 30, Math.max(one, two) / 60, Math.max(one, two) % 60);
        AutoStreak.State state = active(at(2026, Calendar.SEPTEMBER, 30, 8, 0));
        Settings.AUTO_STREAK_STATE.save(state.format());
        assertFalse(AutoStreak.isDue(AutoStreak.state(), AutoStreak.now(), times));
        assertEquals(firstAt, AutoStreak.nextAlarm(AutoStreak.state(), AutoStreak.now(), times));

        AutoStreak.nowForTests = firstAt;
        assertTrue(AutoStreak.isDue(AutoStreak.state(), firstAt, times));
        assertEquals(AutoStreak.Result.DISPATCHED, attemptOnWorker(true, false));
        assertEquals("the other chat's time hasn't come", List.of(firstChat), receivedChats());
        assertEquals("", AutoStreak.state().recipient(first.equals("friend.one") ? "friend.two" : "friend.one").dispatchDay);
        assertEquals(secondAt, AutoStreak.nextAlarm(AutoStreak.state(), firstAt, AutoStreak.times()));
        assertTrue(AutoStreak.statusLine(context), AutoStreak.statusLine(context).contains("Next message: today"));

        AutoStreak.nowForTests = secondAt;
        assertEquals(AutoStreak.Result.DISPATCHED, attemptOnWorker(true, false));
        assertEquals(2, receivedChats().size());
        String report = String.join("\n", AutoStreak.Report.INSTANCE.lines());
        assertTrue(report, report.contains("Each chat's own time: yes"));
        assertTrue(report, report.contains(String.format(java.util.Locale.US, ", time today %02d:%02d", one / 60, one % 60)));
    }

    private List<String> receivedTexts() {
        List<String> texts = new java.util.ArrayList<>();
        for (Intent intent : PushQuickActionReceiver.RECEIVED) {
            texts.add(Uri.parse(intent.getStringExtra(StreakMessenger.REPLY_EXTRA)).getQueryParameter("reply_text"));
        }
        return texts;
    }

    private List<String> receivedChats() {
        List<String> chats = new java.util.ArrayList<>();
        for (Intent intent : PushQuickActionReceiver.RECEIVED) {
            chats.add(Uri.parse(intent.getStringExtra(StreakMessenger.REPLY_EXTRA)).getQueryParameter("conv_id"));
        }
        return chats;
    }

    private AutoStreak.Result attemptOnWorker(boolean alarm, boolean manual) throws Exception {
        return attemptOnWorker(5_000L, alarm, manual);
    }

    private AutoStreak.Result attemptOnWorker(long budget, boolean alarm, boolean manual) throws Exception {
        AtomicReference<AutoStreak.Result> result = new AtomicReference<>();
        Thread worker = new Thread(() -> result.set(AutoStreak.attempt(context, budget, alarm, manual)));
        worker.start();
        long until = System.currentTimeMillis() + 6_000;
        while (worker.isAlive() && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle();
            worker.join(10);
        }
        assertFalse("streak worker did not finish", worker.isAlive());
        return result.get();
    }

    @Test public void aNotificationReplyCannotConfirmAnAutomaticTextInTheSameChat() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 13, 0);
        AutoStreak.State state = active(0);
        state.owner = "200";
        Settings.AUTO_STREAK_STATE.save(state.format());
        PushQuickActionReceiver.AFTER_RECEIVE = intent -> {
            PushQuickActionReceiver.AFTER_RECEIVE = null;
            PushQuickActionReceiver.ANSWERS.add(PushQuickActionReceiver.sent());
            new PushQuickActionReceiver().onReceive(context, intent);
        };
        PushQuickActionReceiver.ANSWER = PushQuickActionReceiver.refused();
        assertEquals(AutoStreak.Result.FAILED, attemptOnWorker(true, false));
        assertEquals("", AutoStreak.state().sentDay);
        PushQuickActionReceiver.ANSWER = PushQuickActionReceiver.sent();
        assertEquals(AutoStreak.Result.DISPATCHED, attemptOnWorker(true, false));
        assertEquals(2, AutoStreak.state().recipient("friend.one").triesOn("2026-09-30"));
    }

    @Test public void aLateRefusalReleasesOnlyItsOwnTextAttempt() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        PushQuickActionReceiver.ANSWER = null;
        assertTrue(sendNow().contains("Delivery isn't confirmed"));
        PushQuickActionReceiver original = PushQuickActionReceiver.last;
        AutoStreak.quickReplyAnswered(original, PushQuickActionReceiver.refused());
        assertEquals("", AutoStreak.state().sentDay);
        PushQuickActionReceiver.ANSWER = PushQuickActionReceiver.sent();
        assertTrue(sendNow().startsWith("Sent to"));
        AutoStreak.quickReplyAnswered(original, PushQuickActionReceiver.refused());
        assertEquals("2026-09-30", AutoStreak.state().sentDay);
    }

    @Test public void anAutomaticSparkCanRetryAfterALateFailure() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_SPARK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 13, 0);
        AutoStreak.State state = active(0);
        state.owner = "200";
        Settings.AUTO_STREAK_STATE.save(state.format());
        AtomicReference<StreakMessenger.Listener> pending = new AtomicReference<>();
        StreakMessenger.lightInteractionForTests = (chat, peer, name, extras, listener) -> {
            pending.set(listener);
            return true;
        };
        assertEquals(AutoStreak.Result.UNCONFIRMED, attemptOnWorker(true, false));
        pending.get().heard(new PushQuickActionReceiver.StatusError(1, "refused"));
        assertEquals("", AutoStreak.state().sentDay);
        StreakMessenger.lightInteractionForTests = (chat, peer, name, extras, listener) -> {
            listener.heard(new PushQuickActionReceiver.Message(true));
            return true;
        };
        assertEquals(AutoStreak.Result.DISPATCHED, attemptOnWorker(true, false));
    }

    @Test public void aChatSnapshotIsNeverTheOutcomeOfATextSend() {
        assertNull(StreakMessenger.answerOf(true, new PushQuickActionReceiver.Chat()));
        class Result { final Object outcome = new PushQuickActionReceiver.Chat(); }
        assertNull(StreakMessenger.answerOf(true, new Result()));
    }


    @Test public void aRetryIsNotFinalWhenALateRefusalArrives() throws Exception {
        contacts("200", "100", "friend.one", "First");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        PushQuickActionReceiver.ANSWER = PushQuickActionReceiver.retrying();
        assertTrue(sendNow().contains("Delivery isn't confirmed"));
        var receiver = PushQuickActionReceiver.last;
        AutoStreak.quickReplyAnswered(receiver, PushQuickActionReceiver.refused());
        assertEquals("", AutoStreak.state().sentDay);
    }

    @Test public void aRetryFlagOnTheResultPreventsPrematureSuccess() {
        class Retrying {
            final Object outcome = new PushQuickActionReceiver.Message(true);
            final boolean retrying = true;
        }
        assertEquals(StreakMessenger.Answer.RETRYING, StreakMessenger.answerOf(true, new Retrying()));
    }

    /**
     * Offline, TikTok took the message and sent it whenever the phone was back, hours late (#626).
     * The alarm now waits for a working connection, spends none of the day's tries, and sends the
     * moment Android says the connection is up.
     */
    @Test public void anAlarmWithNoWorkingConnectionWaitsForOneAndSendsWhenItsBack() throws Exception {
        contacts("200", "100", "friend.one", "Friend");
        Settings.AUTO_STREAK.save(true);
        Settings.AUTO_STREAK_RECIPIENT.save("friend.one");
        AutoStreak.nowForTests = at(2026, Calendar.SEPTEMBER, 30, 13, 0);
        AutoStreak.State state = active(at(2026, Calendar.SEPTEMBER, 30, 8, 0));
        state.owner = "200";
        Settings.AUTO_STREAK_STATE.save(state.format());
        connected(false);

        AutoStreak.onReceive(context, new Intent(AutoStreak.ACTION_SEND), null);
        awaitTrue(() -> shadowOf(networks()).getNetworkCallbackPendingIntents().size() == 1);
        awaitTrue(() -> shadowOf((AlarmManager) context.getSystemService(Context.ALARM_SERVICE))
                .peekNextScheduledAlarm() != null);

        assertTrue("an offline alarm handed TikTok the message", PushQuickActionReceiver.RECEIVED.isEmpty());
        assertEquals("waiting cost a try", 0, AutoStreak.state().triesOn("2026-09-30"));
        assertEquals("the alarm stopped looking in", at(2026, Calendar.SEPTEMBER, 30, 13, 15),
                shadowOf((AlarmManager) context.getSystemService(Context.ALARM_SERVICE))
                        .peekNextScheduledAlarm().getTriggerAtMs());
        android.app.PendingIntent waiting = shadowOf(networks()).getNetworkCallbackPendingIntents().iterator().next();
        Intent back = shadowOf(waiting).getSavedIntent();
        assertEquals(AutoStreak.ACTION_ONLINE, back.getAction());

        connected(true);
        AutoStreak.onReceive(context, back, null);
        java.util.concurrent.atomic.AtomicBoolean sending =
                ReflectionHelpers.getStaticField(AutoStreak.class, "sending");
        awaitTrue(() -> AutoStreak.state().triesOn("2026-09-30") == 1 && !sending.get());

        assertEquals(1, PushQuickActionReceiver.RECEIVED.size());
        assertTrue("the wait outlived the send", shadowOf(networks()).getNetworkCallbackPendingIntents().isEmpty());
    }

    private static void awaitTrue(java.util.function.BooleanSupplier condition) throws Exception {
        long until = System.currentTimeMillis() + 20_000;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertTrue("the streak worker never got there", condition.getAsBoolean());
    }
}
