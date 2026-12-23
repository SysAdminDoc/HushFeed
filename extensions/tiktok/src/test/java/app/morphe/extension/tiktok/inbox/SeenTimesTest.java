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

import android.app.Activity;
import android.content.Context;
import android.net.Network;
import android.os.SystemClock;
import android.preference.Preference;
import android.preference.PreferenceScreen;
import android.widget.TextView;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.shadows.ShadowSystemClock;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.TogglePreference;
import app.morphe.extension.tiktok.settings.preference.categories.InboxPreferenceCategory;

/** #754: Seen, in the Inbox and in an open chat, shows when a message was read, from what this phone learned itself. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SeenTimesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final long ME = 100;
    private static final long ALEX = 200;
    private static final long SAM = 300;
    private static final String CHAT = "0:1:100:200";
    private static final String GROUP = "7123456789012345678";
    /** Noon, 3:07 PM and 3:40 PM in Belgrade on 2026-11-14. */
    private static final long SENT = Instant.parse("2026-11-14T11:00:00Z").toEpochMilli();
    private static final long EARLIER = Instant.parse("2026-11-14T14:07:00Z").toEpochMilli();
    private static final long READ = Instant.parse("2026-11-14T14:40:00Z").toEpochMilli();

    private Locale locale;
    private TimeZone zone;

    /** TikTok's IM message, by the names it keeps. */
    public static final class Message {
        final long index;
        final long createdAt;

        Message(long index, long createdAt) {
            this.index = index;
            this.createdAt = createdAt;
        }

        public long getIndex() {
            return index;
        }

        public long getCreatedAt() {
            return createdAt;
        }
    }

    /** TikTok's chat, by the names it keeps. */
    public static final class Chat {
        final String id;
        final Message last;
        final List<Long> members;

        Chat(String id, Message last, Long... members) {
            this.id = id;
            this.last = last;
            this.members = Arrays.asList(members);
        }

        public String getConversationId() {
            return id;
        }

        public Message getLastShowMessage() {
            return last;
        }

        public List<Long> getMemberIds() {
            return members;
        }
    }

    /** A message in an open chat, which names the chat it's in too. */
    public static final class ChatMessage {
        final String conversation;
        final long index;
        final long createdAt;

        ChatMessage(String conversation, long index, long createdAt) {
            this.conversation = conversation;
            this.index = index;
            this.createdAt = createdAt;
        }

        public String getConversationId() {
            return conversation;
        }

        public long getIndex() {
            return index;
        }

        public long getCreatedAt() {
            return createdAt;
        }
    }

    /** What TikTok calls the labels it can put under a message. */
    public enum LabelKind {
        CUSTOMIZE_LABEL, READ_STATUS
    }

    /** The push's response body and what it holds, by the names TikTok's protocol gives them. */
    public static final class Body {
        public final Read mark_conversation_read_notify;

        Body(Read read) {
            mark_conversation_read_notify = read;
        }
    }

    public static final class Read {
        public final String conversation_id;
        public final Long user_id;
        public final Long read_index;

        Read(String conversation, Long uid, Long index) {
            conversation_id = conversation;
            user_id = uid;
            read_index = index;
        }
    }

    @Before
    public void setUp() {
        locale = Locale.getDefault();
        zone = TimeZone.getDefault();
        Locale.setDefault(Locale.US);
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Belgrade"));
        SignedInUser.idForTests = String.valueOf(ME);
        SeenTimes.OnScreen.upSinceForTests(0);
        SeenTimes.Online.upSinceForTests(SystemClock.elapsedRealtime() + 1);
        Settings.SHOW_SEEN_TIMES.save(true);
    }

    @After
    public void tearDown() {
        Locale.setDefault(locale);
        TimeZone.setDefault(zone);
        SignedInUser.idForTests = null;
        PausedProcess.set(false);
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.SHOW_SEEN_TIMES.resetToDefault();
        SeenTimes.OnScreen.upSinceForTests(0);
        SeenTimes.Online.upSinceForTests(0);
        context().getSharedPreferences(SeenTimes.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
        HookStatus.clear();
    }

    private static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    private static Set<Long> people(Long... uids) {
        return new HashSet<>(Arrays.asList(uids));
    }

    private static String line(SeenTimes.Move seen, long now) {
        return SeenTimes.line(context(), seen, now);
    }

    /** The clock the activity log prints. Robolectric has no locale patterns, so 3:40 PM comes out as "340" here. */
    private static String clock(long millis) {
        return ActivityLog.moment(context(), millis, millis, false);
    }

    private static int kept() {
        return context().getSharedPreferences(SeenTimes.PREFS_NAME, Context.MODE_PRIVATE).getAll().size();
    }

    @Test
    public void theSwitchStartsOffAndIsReadEachTime() {
        assertEquals("show_seen_times", Settings.SHOW_SEEN_TIMES.key);
        assertEquals(Boolean.FALSE, Settings.SHOW_SEEN_TIMES.defaultValue);
        assertFalse(Settings.SHOW_SEEN_TIMES.rebootApp);
    }

    /** The message sent at noon and read at 3:40 PM says 3:40 PM, not how long ago noon was. */
    @Test
    public void aReadWatchedAsItHappensShowsItsOwnTime() {
        SeenTimes.move(context(), CHAT, ALEX, 40, EARLIER, SeenTimes.READ_BY, false);
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_AT, true);

        SeenTimes.Move seen = SeenTimes.seen(context(), CHAT, people(ALEX), 41);
        assertNotNull(seen);
        assertEquals(READ, seen.at);
        assertTrue(clock(READ), clock(READ).contains("40") && !clock(SENT).contains("40"));
        assertEquals("Seen " + clock(READ), line(seen, READ + 60_000));
        // The next day the time alone would read as today's.
        long tomorrow = READ + 24 * 3_600_000;
        String dated = ActivityLog.moment(context(), READ, tomorrow, true);
        assertTrue(dated, dated.contains("Nov"));
        assertEquals("Seen " + dated, line(seen, tomorrow));
    }

    @Test
    public void aReadFoundOutLaterOnlySaysItWasBeforeThat() {
        SeenTimes.move(context(), CHAT, ALEX, 40, EARLIER, SeenTimes.READ_BY, false);
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_BY, false);

        assertEquals("Seen by " + clock(READ),
                line(SeenTimes.seen(context(), CHAT, people(ALEX), 41), READ + 60_000));
    }

    /** A chat already read when the switch goes on: there's no knowing when, so no time shows. */
    @Test
    public void aPlaceThatWasAlreadyThereHasNoTime() {
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_BY, false);

        assertEquals(1, kept());
        assertNull(SeenTimes.seen(context(), CHAT, people(ALEX), 41));
        assertNull(SeenTimes.seen(context(), CHAT, people(ALEX), 40));
        assertNull("nothing about a message past it", SeenTimes.seen(context(), CHAT, people(ALEX), 42));
    }

    /** The first thing learned about a chat is a push: it is about the newest message and no older one. */
    @Test
    public void theFirstPushTimesTheMessageItIsAboutAndNoEarlierOne() {
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_AT, true);

        assertEquals(READ, SeenTimes.seen(context(), CHAT, people(ALEX), 41).at);
        assertNull(SeenTimes.seen(context(), CHAT, people(ALEX), 40));
    }

    /** TikTok hands the same place over again on every sync, and a later one keeps the earlier time. */
    @Test
    public void theFirstTimeAMessageWasReadStays() {
        SeenTimes.move(context(), CHAT, ALEX, 40, EARLIER, SeenTimes.READ_BY, false);
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_AT, true);
        SeenTimes.move(context(), CHAT, ALEX, 41, READ + 5_000, SeenTimes.READ_BY, false);
        SeenTimes.move(context(), CHAT, ALEX, 39, READ + 6_000, SeenTimes.READ_BY, false);
        SeenTimes.move(context(), CHAT, ALEX, 45, READ + 3_600_000, SeenTimes.READ_AT, true);

        assertEquals(READ, SeenTimes.seen(context(), CHAT, people(ALEX), 41).at);
        assertEquals(READ + 3_600_000, SeenTimes.seen(context(), CHAT, people(ALEX), 45).at);
        assertEquals("a message between two reads was read by the later one", READ + 3_600_000,
                SeenTimes.seen(context(), CHAT, people(ALEX), 43).at);
    }

    /** Older moves are let go, and then the oldest one kept can't speak for a message before it. */
    @Test
    public void aMessageOlderThanTheMovesKeptHasNoTime() {
        int moves = SeenTimes.MAX_MOVES + 4;
        for (int at = 1; at <= moves; at++) {
            SeenTimes.move(context(), CHAT, ALEX, at * 10L, READ + at * 1000L, SeenTimes.READ_AT, true);
        }
        assertEquals(READ + moves * 1000L, SeenTimes.seen(context(), CHAT, people(ALEX), moves * 10L).at);
        assertNull(SeenTimes.seen(context(), CHAT, people(ALEX), 10));
    }

    @Test
    public void aGroupShowsTheLastPersonToReadIt() {
        for (long uid : new long[]{ALEX, SAM}) SeenTimes.move(context(), GROUP, uid, 40, EARLIER, SeenTimes.READ_BY, false);
        SeenTimes.move(context(), GROUP, SAM, 41, READ, SeenTimes.READ_BY, false);
        assertNull("Alex hasn't", SeenTimes.seen(context(), GROUP, people(ALEX, SAM), 41));

        SeenTimes.move(context(), GROUP, ALEX, 41, READ - 60_000, SeenTimes.READ_AT, true);
        assertEquals("Seen by " + clock(READ),
                line(SeenTimes.seen(context(), GROUP, people(ALEX, SAM), 41), READ + 60_000));
    }

    @Test
    public void whoIsInAChatComesFromItsIdOrItsMembers() throws Exception {
        assertEquals(people(ALEX), SeenTimes.others(CHAT, new Chat(CHAT, null)));
        assertEquals(people(ALEX, SAM), SeenTimes.others(GROUP, new Chat(GROUP, null, ME, ALEX, SAM)));
        assertEquals("another account's chat", people(), SeenTimes.others("0:1:200:300", new Chat("0:1:200:300", null)));
        assertEquals("a member list that isn't loaded", people(), SeenTimes.others(GROUP, new Chat(GROUP, null)));
        SignedInUser.idForTests = "";
        assertEquals("nobody signed in", people(), SeenTimes.others(CHAT, new Chat(CHAT, null)));
    }

    /** What TikTok's row is handed, from the push all the way to the line. */
    @Test
    public void aPushWhileTikTokIsOpenPutsItsTimeInTheRow() {
        long now = System.currentTimeMillis();
        SeenTimes.OnScreen.upSinceForTests(SystemClock.elapsedRealtime() + 1);
        ShadowSystemClock.advanceBy(Duration.ofMillis(SeenTimes.SETTLED_MS + 1));

        SeenTimes.pushed(new Body(new Read(CHAT, ALEX, 41L)));
        // TikTok's own record of the same read comes right after, and changes nothing.
        SeenTimes.learned(ALEX, 41, CHAT);

        String line = String.valueOf(SeenTimes.text(new Chat(CHAT, new Message(41, now - 3_600_000))));
        assertTrue(line, line.startsWith("Seen ") && !line.startsWith("Seen by "));
    }

    /** Android holds a push back while TikTok is off the screen, so its time only says "by". */
    @Test
    public void aPushRightAfterTikTokComesBackOnlySaysBy() {
        long now = System.currentTimeMillis();
        SeenTimes.pushed(new Body(new Read(CHAT, ALEX, 41L)));
        String offScreen = String.valueOf(SeenTimes.text(new Chat(CHAT, new Message(41, now - 3_600_000))));
        assertTrue(offScreen, offScreen.startsWith("Seen by "));

        SeenTimes.OnScreen.upSinceForTests(SystemClock.elapsedRealtime() + 1);
        ShadowSystemClock.advanceBy(Duration.ofMillis(SeenTimes.SETTLED_MS - 1000));
        SeenTimes.pushed(new Body(new Read(CHAT, ALEX, 42L)));
        String justBack = String.valueOf(SeenTimes.text(new Chat(CHAT, new Message(42, now - 3_600_000))));
        assertTrue(justBack, justBack.startsWith("Seen by "));
    }

    /** With TikTok on the screen all along, a gap in the connection holds a push back just the same. */
    @Test
    public void aPushRightAfterTheConnectionComesBackOnlySaysBy() {
        long now = System.currentTimeMillis();
        SeenTimes.Online online = new SeenTimes.Online();
        Network wifi = ShadowNetwork.newInstance(1);
        Network mobile = ShadowNetwork.newInstance(2);
        SeenTimes.OnScreen.upSinceForTests(SystemClock.elapsedRealtime() + 1);
        SeenTimes.Online.upSinceForTests(0);
        ShadowSystemClock.advanceBy(Duration.ofMillis(SeenTimes.SETTLED_MS + 1));
        assertTrue("on the screen long enough", SeenTimes.OnScreen.settled());
        assertFalse("no connection yet", SeenTimes.Online.settled());

        online.onAvailable(wifi);
        SeenTimes.pushed(new Body(new Read(CHAT, ALEX, 41L)));
        String justBack = String.valueOf(SeenTimes.text(new Chat(CHAT, new Message(41, now - 3_600_000))));
        assertTrue(justBack, justBack.startsWith("Seen by "));

        ShadowSystemClock.advanceBy(Duration.ofMillis(SeenTimes.SETTLED_MS));
        SeenTimes.pushed(new Body(new Read(CHAT, ALEX, 42L)));
        String settled = String.valueOf(SeenTimes.text(new Chat(CHAT, new Message(42, now - 3_600_000))));
        assertTrue(settled, settled.startsWith("Seen ") && !settled.startsWith("Seen by "));

        // A second network changes nothing by itself, and losing one of the two starts over.
        online.onAvailable(mobile);
        assertTrue(SeenTimes.Online.settled());
        online.onLost(wifi);
        assertFalse(SeenTimes.Online.settled());
        ShadowSystemClock.advanceBy(Duration.ofMillis(SeenTimes.SETTLED_MS));
        assertTrue(SeenTimes.Online.settled());
        online.onLost(mobile);
        ShadowSystemClock.advanceBy(Duration.ofMillis(SeenTimes.SETTLED_MS));
        assertFalse("nothing to come through on", SeenTimes.Online.settled());
    }

    @Test
    public void theScreenCountsFromTheFirstActivityUntilTheLastOneStops() {
        SeenTimes.OnScreen screen = new SeenTimes.OnScreen();
        Activity feed = Robolectric.buildActivity(Activity.class).get();
        Activity chat = Robolectric.buildActivity(Activity.class).get();
        ShadowSystemClock.advanceBy(Duration.ofMillis(1));
        screen.onActivityStarted(feed);
        assertFalse(SeenTimes.OnScreen.settled());
        ShadowSystemClock.advanceBy(Duration.ofMillis(SeenTimes.SETTLED_MS));
        assertTrue(SeenTimes.OnScreen.settled());
        // One screen opening over another is still TikTok on the screen.
        screen.onActivityStarted(chat);
        screen.onActivityStopped(feed);
        assertTrue(SeenTimes.OnScreen.settled());
        screen.onActivityStopped(chat);
        assertFalse(SeenTimes.OnScreen.settled());
        screen.onActivityStarted(chat);
        assertFalse("back a moment ago", SeenTimes.OnScreen.settled());
    }

    /** Off, TikTok's line and its send time go through and nothing is written down. */
    @Test
    public void offLeavesTikToksLineAndKeepsNothing() {
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_AT, true);
        int before = kept();
        Settings.SHOW_SEEN_TIMES.save(false);

        SeenTimes.pushed(new Body(new Read(CHAT, SAM, 41L)));
        SeenTimes.learned(SAM, 42, CHAT);
        assertEquals(before, kept());
        assertNull(SeenTimes.text(new Chat(CHAT, new Message(41, SENT))));
        assertEquals(SENT, SeenTimes.sentAt(SENT));

        Settings.SHOW_SEEN_TIMES.save(true);
        assertNotNull("on again", SeenTimes.text(new Chat(CHAT, new Message(41, SENT))));
        PausedProcess.set(true);
        assertNull("paused", SeenTimes.text(new Chat(CHAT, new Message(41, SENT))));
        assertEquals("paused", SENT, SeenTimes.sentAt(SENT));
    }

    /** With no time to show, 0 makes TikTok's own code print its plain Seen instead of the send time's age. */
    @Test
    public void withNoTimeTheRowIsAPlainSeen() {
        assertNull(SeenTimes.text(new Chat(CHAT, new Message(41, SENT))));
        assertEquals(0L, SeenTimes.sentAt(SENT));
        assertNull("no message", SeenTimes.text(new Chat(CHAT, null)));
        assertNull("not a chat", SeenTimes.text(new Object()));
        assertNull("nothing", SeenTimes.text(null));
    }

    /** A time from well before the message was sent is about something else. */
    @Test
    public void aReadFromBeforeTheMessageWasSentIsNotShown() {
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_AT, true);
        assertNotNull(SeenTimes.text(new Chat(CHAT, new Message(41, READ + 60_000))));
        assertNull(SeenTimes.text(new Chat(CHAT, new Message(41, READ + 3_600_000))));
    }

    /** An open chat says only "Seen" under the last message they read, with no time at all (#754). */
    @Test
    public void seenInsideAChatHasTheSameTimeAsTheInbox() {
        SeenTimes.move(context(), CHAT, ALEX, 40, EARLIER, SeenTimes.READ_AT, true);
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_BY, false);
        String inbox = String.valueOf(SeenTimes.text(new Chat(CHAT, new Message(41, SENT))));
        assertTrue(inbox, inbox.startsWith("Seen by "));
        ChatMessage message = new ChatMessage(CHAT, 41, SENT);

        assertEquals(inbox, String.valueOf(SeenTimes.chatLabel(message, LabelKind.READ_STATUS, "Seen")));
        TextView row = new TextView(context());
        row.setText("Seen");
        SeenTimes.chatRow(row, message);
        assertEquals(inbox, String.valueOf(row.getText()));
        // The message before it was read earlier, and says so.
        String earlier = String.valueOf(SeenTimes.chatLabel(new ChatMessage(CHAT, 40, SENT), LabelKind.READ_STATUS, "Seen"));
        assertTrue(earlier, earlier.startsWith("Seen ") && !earlier.startsWith("Seen by "));
    }

    @Test
    public void otherLabelsGroupsAndMessagesWithNoTimeKeepTikToksWords() {
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_AT, true);
        for (long uid : new long[]{ALEX, SAM}) SeenTimes.move(context(), GROUP, uid, 41, READ, SeenTimes.READ_AT, true);
        ChatMessage message = new ChatMessage(CHAT, 41, SENT);

        assertEquals("a sticker maker's tag", "Made with", SeenTimes.chatLabel(message, LabelKind.CUSTOMIZE_LABEL, "Made with"));
        assertEquals("a group", "Seen", SeenTimes.chatLabel(new ChatMessage(GROUP, 41, SENT), LabelKind.READ_STATUS, "Seen"));
        assertEquals("a read from before this was on", "Seen",
                SeenTimes.chatLabel(new ChatMessage(CHAT, 40, SENT), LabelKind.READ_STATUS, "Seen"));
        assertEquals("read before it was sent", "Seen",
                SeenTimes.chatLabel(new ChatMessage(CHAT, 41, READ + 3_600_000), LabelKind.READ_STATUS, "Seen"));
        assertEquals("no message", "Seen", SeenTimes.chatLabel(null, LabelKind.READ_STATUS, "Seen"));
        assertEquals("no kind", "Seen", SeenTimes.chatLabel(message, null, "Seen"));

        Settings.SHOW_SEEN_TIMES.save(false);
        assertEquals("off", "Seen", SeenTimes.chatLabel(message, LabelKind.READ_STATUS, "Seen"));
        Settings.SHOW_SEEN_TIMES.save(true);
        PausedProcess.set(true);
        assertEquals("paused", "Seen", SeenTimes.chatLabel(message, LabelKind.READ_STATUS, "Seen"));
    }

    /** TikTok writes the word once and reuses the row, so a message with no time must not keep the last one's. */
    @Test
    public void aRowUsedAgainGetsTikToksWordBack() {
        SeenTimes.move(context(), CHAT, ALEX, 41, READ, SeenTimes.READ_AT, true);
        ChatMessage timed = new ChatMessage(CHAT, 41, SENT);
        TextView row = new TextView(context());
        row.setText("Vu");

        SeenTimes.chatRow(row, timed);
        assertTrue(String.valueOf(row.getText()), String.valueOf(row.getText()).startsWith("Seen "));
        SeenTimes.chatRow(row, new ChatMessage("0:1:100:300", 7, SENT));
        assertEquals("another chat", "Vu", String.valueOf(row.getText()));

        SeenTimes.chatRow(row, timed);
        SeenTimes.chatRow(row, timed);
        Settings.SHOW_SEEN_TIMES.save(false);
        SeenTimes.chatRow(row, timed);
        assertEquals("off", "Vu", String.valueOf(row.getText()));
        // A view that isn't the row is left alone.
        SeenTimes.chatRow(new android.view.View(context()), timed);
        SeenTimes.chatRow(null, timed);
    }

    @Test
    public void yourOwnReadsAndBrokenPushesAreLeftOut() {
        SeenTimes.pushed(new Body(new Read(CHAT, ME, 41L)));
        SeenTimes.learned(ME, 41, CHAT);
        SeenTimes.pushed(new Body(null));
        SeenTimes.pushed(new Body(new Read(null, ALEX, 41L)));
        SeenTimes.pushed(new Body(new Read(CHAT, null, 41L)));
        SeenTimes.pushed(new Body(new Read(CHAT, ALEX, null)));
        SeenTimes.pushed(new Object());
        SeenTimes.pushed(null);
        SeenTimes.learned(ALEX, 0, CHAT);
        SeenTimes.learned(0, 41, CHAT);
        SeenTimes.learned(ALEX, 41, null);
        assertEquals(0, kept());
    }

    @Test
    public void damagedEntriesAreSkipped() {
        List<Long> indexes = new ArrayList<>();
        for (SeenTimes.Move move : SeenTimes.parse("40/1000/b,oops,x/y/r,41/2000,42/3000/r")) indexes.add(move.index);
        assertEquals(Arrays.asList(40L, 42L), indexes);
        assertEquals(0, SeenTimes.parse(null).size());
    }

    @Test
    public void theFileStopsGrowingAndTheOldestGoFirst() {
        for (int chat = 0; chat < SeenTimes.MAX_PLACES + 5; chat++) {
            SeenTimes.move(context(), "0:1:100:" + (1000 + chat), 1000 + chat, 5, READ + chat, SeenTimes.READ_AT, true);
        }
        assertTrue("kept " + kept(), kept() <= SeenTimes.MAX_PLACES);
        long last = 1000 + SeenTimes.MAX_PLACES + 4;
        assertNotNull(SeenTimes.seen(context(), "0:1:100:" + last, people(last), 5));
        assertNull(SeenTimes.seen(context(), "0:1:100:1000", people(1000L), 5));
    }

    @Test
    public void theRowShowsOnlyWhereTheSeenLineWasHooked() {
        boolean inbox = SettingsStatus.inboxFilterEnabled;
        boolean hooked = SettingsStatus.seenTimesEnabled;
        try (var controller = Robolectric.buildActivity(InboxFilterTabsTest.TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.inboxFilterEnabled = true;

            SettingsStatus.seenTimesEnabled = false;
            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new InboxPreferenceCategory(activity, without);
            assertNull(without.findPreference(Settings.SHOW_SEEN_TIMES.key));

            SettingsStatus.seenTimesEnabled = true;
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new InboxPreferenceCategory(activity, with);
            Preference row = with.findPreference(Settings.SHOW_SEEN_TIMES.key);
            assertTrue(row instanceof TogglePreference);
            assertEquals("Show when messages were seen", String.valueOf(row.getTitle()));
            String summary = String.valueOf(row.getSummary());
            assertFalse(summary, summary.endsWith(TogglePreference.RESTART_SENTENCE));
        } finally {
            SettingsStatus.inboxFilterEnabled = inbox;
            SettingsStatus.seenTimesEnabled = hooked;
        }
    }
}
