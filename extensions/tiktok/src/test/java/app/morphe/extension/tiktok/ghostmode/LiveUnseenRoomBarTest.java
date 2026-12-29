package app.morphe.extension.tiktok.ghostmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.app.PictureInPictureParams;
import android.content.Intent;
import android.os.Looper;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.live.LiveControls;
import app.morphe.extension.tiktok.live.LiveMenuSheet;
import app.morphe.extension.tiktok.live.LivePipRecord;
import app.morphe.extension.tiktok.live.LiveRecordChip;
import app.morphe.extension.tiktok.playback.PictureInPicture;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.bytedance.android.live.base.model.ImageModel;
import com.bytedance.android.live.base.model.user.User;
import com.bytedance.android.livesdk.model.FeedItem;
import com.bytedance.android.livesdk.pip.PipVideoViewContainDialog;
import com.bytedance.android.livesdkapi.depend.model.live.Room;
import com.bytedance.android.livesdkapi.session.EnterRoomConfig;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Locale;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

/** #554: a LIVE watched unseen still shows its host, how long it's been on and how many watch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class LiveUnseenRoomBarTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final String ENTER = "https://webcast16-normal-useast5.tiktokv.us/webcast/room/enter/?room_id=7571234567890123456&aid=1233";
    private static final String ROOM = "7571234567890123456";
    /** 2026-11-18, about a year after {@link #ROOM}'s ID was made. */
    private static final long NOW = 1_795_000_000_000L;

    private boolean installed;
    private Locale locale;

    @Before public void setUp() {
        installed = SettingsStatus.ghostModeEnabled;
        locale = Locale.getDefault();
        Locale.setDefault(Locale.US);
        LiveUnseen.resetForTests();
        LiveUnseenButton.resetForTests();
    }

    @After public void tearDown() {
        SettingsStatus.ghostModeEnabled = installed;
        Settings.GHOST_MODE.resetToDefault();
        Settings.GHOST_HIDE_LIVE_VIEWS.resetToDefault();
        Settings.SHOW_EXACT_COUNTS.resetToDefault();
        Locale.setDefault(locale);
        LiveUnseen.resetForTests();
        LiveUnseenButton.resetForTests();
        ReflectionHelpers.callStaticMethod(LiveControls.class, "resetCountedViewersForTests");
    }

    private static void on() {
        SettingsStatus.ghostModeEnabled = true;
        Settings.GHOST_MODE.save(true);
        Settings.GHOST_HIDE_LIVE_VIEWS.save(true);
    }

    @Test public void viewerCountsShortenTheWayTikToksDoAndNeverRoundUp() {
        assertEquals("999", LiveUnseenRoomBar.viewerCount(999, false, Locale.US));
        assertEquals("1K", LiveUnseenRoomBar.viewerCount(1_000, false, Locale.US));
        assertEquals("1.2K", LiveUnseenRoomBar.viewerCount(1_299, false, Locale.US));
        assertEquals("12.3K", LiveUnseenRoomBar.viewerCount(12_345, false, Locale.US));
        assertEquals("999.9K", LiveUnseenRoomBar.viewerCount(999_999, false, Locale.US));
        assertEquals("1M", LiveUnseenRoomBar.viewerCount(1_000_000, false, Locale.US));
        assertEquals("2.5M", LiveUnseenRoomBar.viewerCount(2_599_999, false, Locale.US));
        assertEquals("3B", LiveUnseenRoomBar.viewerCount(3_000_000_000L, false, Locale.US));
        assertEquals("1,2K", LiveUnseenRoomBar.viewerCount(1_234, false, Locale.GERMANY));
        assertEquals("1,234,567", LiveUnseenRoomBar.viewerCount(1_234_567, true, Locale.US));
        assertEquals("1.234.567", LiveUnseenRoomBar.viewerCount(1_234_567, true, Locale.GERMANY));
        assertEquals("12", LiveUnseenRoomBar.viewerCount(12, true, Locale.US));
    }

    @Test public void theLineSaysHowLongTheLiveHasBeenOnAndHowManyWatch() {
        Room room = new Room();
        room.idStr = ROOM;
        room.createTime = NOW / 1000 - (3600 + 2 * 60 + 3);
        room.userCount = 1_234;
        assertEquals("LIVE for 1:02:03 · 1.2K watching", LiveUnseenRoomBar.line(room, NOW, " · "));

        // Whole with Show exact counts on, and one part to a line in the small window.
        Settings.SHOW_EXACT_COUNTS.save(true);
        assertEquals("LIVE for 1:02:03\n1,234 watching", LiveUnseenRoomBar.line(room, NOW, "\n"));
        Settings.SHOW_EXACT_COUNTS.resetToDefault();

        room.userCount = 0;
        assertEquals("no count, no count part", "LIVE for 1:02:03", LiveUnseenRoomBar.line(room, NOW, " · "));

        // The room's start time, in seconds or milliseconds, then its start.
        room.createTime = NOW - 5_000;
        assertEquals("LIVE for 0:05", LiveUnseenRoomBar.line(room, NOW, " · "));
        room.createTime = 0;
        room.startTime = NOW / 1000 - 90;
        assertEquals("LIVE for 1:30", LiveUnseenRoomBar.line(room, NOW, " · "));
    }

    @Test public void aRoomFromTheFeedWithNoStartTimeIsTimedFromItsId() {
        Room room = new Room();
        long made = NOW / 1000 - 600;
        room.idStr = String.valueOf((made << 32) | 0x1234_5678L);
        room.userCount = 87;
        assertEquals(NOW - 600_000, LiveUnseenRoomBar.startedAtMs(room, NOW));
        assertEquals("LIVE for 10:00 · 87 watching", LiveUnseenRoomBar.line(room, NOW, " · "));

        // An ID that reads as more than a week ago is a misread, not a LIVE that long.
        room.idStr = ROOM;
        assertEquals(0, LiveUnseenRoomBar.startedAtMs(room, NOW));
        assertEquals("87 watching", LiveUnseenRoomBar.line(room, NOW, " · "));
        room.idStr = "12345";
        assertEquals(0, LiveUnseenRoomBar.startedAtMs(room, NOW));
        room.userCount = 0;
        assertEquals("", LiveUnseenRoomBar.line(room, NOW, " · "));
        assertEquals("", LiveUnseenRoomBar.line(null, NOW, " · "));
    }

    /** A LIVE room's activity whose pager has {@link #current} selected, as LivePlayActivity's does. */
    public static final class PlayingRoom extends Activity {
        Object current;

        public Object getCurrentFragment() { return current; }
    }

    /** A room page TikTok entered, as its pager holds it: its activity and its Room. */
    public static final class EnteredPage {
        public Room room = new Room();
        private final Activity activity;

        EnteredPage(Activity activity, String id, int loaded) {
            this.activity = activity;
            room.idStr = id;
            room.userCount = loaded;
        }

        public Activity getActivity() { return activity; }
    }

    /** TikTok's room widget making its text for {@code count}, the way the LIVE controls patch hands it over. */
    private static void widgetCounts(long count) {
        LiveControls.noteViewerCount(count);
        LiveControls.viewerCountText(LiveUnseenRoomBar.viewerCount(count, false, Locale.US));
    }

    /**
     * #413: the line's count stayed at the one the room was loaded with. In a room TikTok entered
     * its own room widget counts on as the room's updates come in, so the line follows the
     * widget's newest count for the room TikTok plays. Another room keeps its loaded count, and
     * so does a room watched unseen, where no widget counts and nothing is asked of TikTok.
     */
    @Test public void theLineFollowsTheCountTikToksOwnWidgetMakesInARoomItEntered() {
        PlayingRoom activity = Robolectric.buildActivity(PlayingRoom.class).setup().get();
        EnteredPage entered = new EnteredPage(activity, "7571234567890120001", 1_234);
        EnteredPage next = new EnteredPage(activity, "7571234567890120002", 87);
        activity.current = entered;
        ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(activity));
        try {
            assertEquals("1.2K watching", LiveUnseenRoomBar.line(entered.room, NOW, " · "));
            widgetCounts(5_678);
            assertEquals("5.6K watching", LiveUnseenRoomBar.line(entered.room, NOW, " · "));
            assertEquals("another room keeps its own", "87 watching", LiveUnseenRoomBar.line(next.room, NOW, " · "));
            widgetCounts(5_701);
            assertEquals("5.7K watching", LiveUnseenRoomBar.line(entered.room, NOW, "\n"));

            // Next LIVE: the widget counts the room TikTok plays now.
            activity.current = next;
            widgetCounts(90);
            assertEquals("90 watching", LiveUnseenRoomBar.line(next.room, NOW, " · "));
            assertEquals("1.2K watching", LiveUnseenRoomBar.line(entered.room, NOW, " · "));

            // With no LIVE room open, a count has no room to go to.
            ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(null));
            widgetCounts(12);
            assertEquals("90 watching", LiveUnseenRoomBar.line(next.room, NOW, " · "));
        } finally {
            ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(null));
        }
    }

    @Test public void theHostComesFromTheRoomTikTokLoaded() {
        Room room = new Room();
        assertNull("no owner, no host", LiveUnseenRoomBar.host(room));
        User owner = new User(7_000_000_001L, "Some Host");
        owner.username = "some.host";
        owner.avatarThumb = new ImageModel(Arrays.asList("http://images.example/plain.webp",
                "https://images.example/avatar.webp"));
        room.owner = owner;
        LiveUnseenRoomBar.Host host = LiveUnseenRoomBar.host(room);
        assertNotNull(host);
        assertEquals("Some Host", host.name);
        assertEquals("some.host", host.handle);
        assertEquals("only a secure address", "https://images.example/avatar.webp", host.picture);

        owner.nickName = " ";
        owner.avatarThumb = null;
        host = LiveUnseenRoomBar.host(room);
        assertEquals("no name, the username", "some.host", host.name);
        assertNull(host.picture);
        owner.username = null;
        assertNull(LiveUnseenRoomBar.host(room));

        assertEquals("S", LiveUnseenRoomBar.initial("some host"));
        assertEquals("", LiveUnseenRoomBar.initial(""));
    }

    /** A room page as TikTok's are, with the enter config it was opened with. */
    public static final class ConfigPage {
        final Room room = new Room();
        final EnterRoomConfig config = new EnterRoomConfig();
        private final Activity activity;

        ConfigPage(Activity activity, String id) {
            this.activity = activity;
            room.idStr = id;
        }

        public Activity getActivity() {
            return activity;
        }

        public boolean isResumed() {
            return true;
        }
    }

    /** The room JSON a page can be opened with, for {@code roomId} and its host. */
    private static String roomJson(String roomId, String nickname, String username) {
        return "{\"id_str\":\"" + roomId + "\",\"owner\":{\"id_str\":\"7000000001\",\"nickname\":\""
                + nickname + "\",\"display_id\":\"" + username + "\",\"avatar_thumb\":{\"url_list\":"
                + "[\"http://images.example/plain.webp\",\"https://images.example/pre.webp\"]}}}";
    }

    /**
     * #554: rooms opened from the For You page's LIVE button came with no host, and with their
     * enter held TikTok never filled one in, so the bar had no pill and no menu. The page's enter
     * config has the host: the room it was opened with, the host details passed along, or the
     * room data, each only when it's this room's. A host found once stays for the room and for
     * the host's other rooms, and the room's own host always comes first.
     */
    @Test public void aRoomNamingNoHostTakesItFromItsPagesEnterConfig() {
        ConfigPage page = new ConfigPage(null, ROOM);
        Room room = page.room;
        room.ownerUserId = 7_000_000_001L;
        EnterRoomConfig.RoomsData rooms = page.config.mRoomsData;
        assertNull(LiveUnseenRoomBar.host(room, null));
        assertNull("an empty config", LiveUnseenRoomBar.host(room, page));

        rooms.preLoadRoomInfo = roomJson("7571234567890123999", "Other Host", "other.host");
        assertNull("another room's data", LiveUnseenRoomBar.host(room, page));
        rooms.preLoadRoomInfo = "not json";
        assertNull(LiveUnseenRoomBar.host(room, page));

        rooms.preLoadRoomInfo = roomJson(ROOM, "Pre Host", "pre.host");
        LiveUnseenRoomBar.Host host = LiveUnseenRoomBar.host(room, page);
        assertNotNull(host);
        assertEquals("Pre Host", host.name);
        assertEquals("pre.host", host.handle);
        assertEquals("only a secure address", "https://images.example/pre.webp", host.picture);

        // The host details passed along, only for the room the page was opened for.
        EnterRoomConfig.ConfigRoomExtraInfo extra = new EnterRoomConfig.ConfigRoomExtraInfo();
        extra.nickName = "Extra Host";
        extra.username = "extra.host";
        extra.avatarThumbUrls = Arrays.asList("https://images.example/extra.webp");
        rooms.configRoomExtraInfo = extra;
        rooms.roomId = 7_571_234_567_890_123_999L;
        assertEquals("opened for another room", "Pre Host", LiveUnseenRoomBar.host(room, page).name);
        rooms.enterRoomId = Long.parseLong(ROOM);
        host = LiveUnseenRoomBar.host(room, page);
        assertEquals("Extra Host", host.name);
        assertEquals("extra.host", host.handle);
        assertEquals("https://images.example/extra.webp", host.picture);

        // The room it was opened with, once TikTok loaded it, comes first.
        Room cached = new Room();
        cached.idStr = ROOM;
        User owner = new User(7_000_000_001L, "Cached Host");
        owner.username = "cached.host";
        cached.owner = owner;
        rooms.enterRoomCache = cached;
        assertEquals("Cached Host", LiveUnseenRoomBar.host(room, page).name);

        // Found once, it stays for the room with the config gone, and for the host's next room.
        assertEquals("Cached Host", LiveUnseenRoomBar.host(room, null).name);
        Room next = new Room();
        next.idStr = "7571234567890124000";
        next.ownerUserId = 7_000_000_001L;
        assertEquals("cached.host", LiveUnseenRoomBar.host(next, null).handle);
        Room stranger = new Room();
        stranger.idStr = "7571234567890124001";
        stranger.ownerUserId = 7_000_000_002L;
        assertNull(LiveUnseenRoomBar.host(stranger, null));

        // The room's own host always wins.
        User own = new User(7_000_000_003L, "Own Host");
        own.username = "own.host";
        room.owner = own;
        assertEquals("Own Host", LiveUnseenRoomBar.host(room, page).name);
    }

    /**
     * #554: a room opened from For You's top LIVE icon with TikTok's Discover LIVE tray open named
     * no host, and its enter config had none either, so it showed no pill. The LIVE list the room
     * opens from has the host: each listed room's own, else the room data the server sent with it,
     * each only for that room. The pill takes it from there by the room or by its host's ID, and
     * only with Ghost mode on is the list read.
     */
    @Test public void aRoomNamingNoHostTakesItFromTheLiveListItOpensFrom() {
        Room room = new Room();
        room.idStr = ROOM;
        Room listed = new Room();
        listed.idStr = ROOM;
        User owner = new User(7_000_000_001L, "Listed Host");
        owner.username = "listed.host";
        listed.owner = owner;
        FeedItem first = new FeedItem();
        first.room = listed;

        LiveUnseenRoomBar.noteLiveList(Arrays.asList(first));
        assertNull("Ghost mode off: the list isn't read", LiveUnseenRoomBar.host(room, null));

        on();
        LiveUnseenRoomBar.noteLiveList("not a list");
        LiveUnseenRoomBar.noteLiveList(null);
        LiveUnseenRoomBar.noteLiveList(Arrays.asList(null, new Object(), new FeedItem()));
        assertNull(LiveUnseenRoomBar.host(room, null));

        // Another host's room by its host's ID, and a room named only in the data sent with it.
        Room secondListed = new Room();
        secondListed.idStr = "7571234567890124000";
        User secondOwner = new User(7_000_000_002L, "Second Host");
        secondOwner.username = "second.host";
        secondListed.owner = secondOwner;
        FeedItem second = new FeedItem();
        second.room = secondListed;
        FeedItem third = new FeedItem();
        third.room = new Room();
        third.room.idStr = "7571234567890124003";
        third.data = roomJson("7571234567890124003", "Data Host", "data.host");
        FeedItem stray = new FeedItem();
        stray.room = new Room();
        stray.room.idStr = "7571234567890124004";
        stray.data = roomJson("7571234567890124999", "Stray Host", "stray.host");
        LiveUnseenRoomBar.noteLiveList(Arrays.asList(first, second, third, stray));

        LiveUnseenRoomBar.Host host = LiveUnseenRoomBar.host(room, null);
        assertNotNull(host);
        assertEquals("Listed Host", host.name);
        assertEquals("listed.host", host.handle);
        Room secondsNext = new Room();
        secondsNext.idStr = "7571234567890124002";
        secondsNext.ownerUserId = 7_000_000_002L;
        assertEquals("second.host", LiveUnseenRoomBar.host(secondsNext, null).handle);
        Room thirdOpened = new Room();
        thirdOpened.idStr = "7571234567890124003";
        assertEquals("Data Host", LiveUnseenRoomBar.host(thirdOpened, null).name);
        Room strayOpened = new Room();
        strayOpened.idStr = "7571234567890124004";
        assertNull("data sent for another room", LiveUnseenRoomBar.host(strayOpened, null));

        // The room's own host always wins.
        User own = new User(7_000_000_003L, "Own Host");
        room.owner = own;
        assertEquals("Own Host", LiveUnseenRoomBar.host(room, null).name);
    }

    /**
     * #554, #744: a held room that names no host still offers the menu. The pill fills in as
     * soon as its page's enter config has the host, which the next tick reads. The menu's Copy
     * username and Share take that host too, and nothing is sent.
     */
    @Test public void aHeldRoomShowsThePillOnceItsPageHasTheHost() throws Exception {
        on();
        boolean controls = SettingsStatus.liveControlsEnabled;
        SettingsStatus.liveControlsEnabled = true;
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        ConfigPage page = new ConfigPage(activity, ROOM);
        page.room.createTime = System.currentTimeMillis() / 1000 - 125;
        page.room.userCount = 1_234;
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            LiveUnseenRoomBar.refresh(activity, page);
            LinearLayout bar = bar(content);
            assertNotNull(bar);
            LinearLayout pill = (LinearLayout) bar.getChildAt(0);
            assertEquals("no host yet", View.GONE, pill.getChildAt(1).getVisibility());
            assertEquals(View.VISIBLE, pill.getVisibility());
            assertEquals(View.VISIBLE, pill.getChildAt(2).getVisibility());
            assertFalse(pill.isClickable());
            assertEquals(View.VISIBLE, bar.getChildAt(1).getVisibility());
            assertNull(LiveUnseenRoomBar.knownUsername(page.room));

            EnterRoomConfig.ConfigRoomExtraInfo extra = new EnterRoomConfig.ConfigRoomExtraInfo();
            extra.nickName = "Extra Host";
            extra.username = "extra.host";
            page.config.mRoomsData.roomId = Long.parseLong(ROOM);
            page.config.mRoomsData.configRoomExtraInfo = extra;
            LiveUnseenRoomBar.refresh(activity, page);
            assertEquals(View.VISIBLE, pill.getVisibility());
            assertEquals("Extra Host", ((TextView) pill.getChildAt(1)).getText().toString());
            assertEquals("the menu's dots", View.VISIBLE, pill.getChildAt(2).getVisibility());
            assertEquals("extra.host", LiveUnseenRoomBar.knownUsername(page.room));
            assertEquals("the menu's Share takes that host too", "https://www.tiktok.com/@extra.host/live",
                    ReflectionHelpers.callStaticMethod(LivePipRecord.class, "liveLink",
                            ReflectionHelpers.ClassParameter.from(Object.class, page.room)));

            // A tap shows Hushfeed's card for that host, and its Open profile opens their page.
            assertTrue(pill.performClick());
            Dialog card = LiveHostCard.shownForTests();
            assertNotNull("the host's card", card);
            assertNull("no screen over the room yet", Shadows.shadowOf(activity).getNextStartedActivity());
            assertTrue(LiveHostCardTest.button(card, "Open profile").performClick());
            Intent started = Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals("https://www.tiktok.com/@extra.host", started.getDataString());
            assertTrue("nothing was sent", enter.sentWith.isEmpty());
            assertEquals(1, LiveUnseen.heldForTests());
        } finally {
            SettingsStatus.liveControlsEnabled = controls;
            LiveMenuSheet.dismiss();
            LiveHostCard.dismiss();
            activity.finish();
        }
    }

    @Test public void theHostsProfileOpensInTikTokWithoutTheSmallWindow() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        try {
            Intent intent = LiveUnseenRoomBar.profileIntent(activity, "some.host");
            assertEquals(Intent.ACTION_VIEW, intent.getAction());
            assertEquals("https://www.tiktok.com/@some.host", intent.getDataString());
            assertEquals(activity.getPackageName(), intent.getPackage());
            assertTrue("leaving for the profile isn't leaving TikTok",
                    (intent.getFlags() & Intent.FLAG_ACTIVITY_NO_USER_ACTION) != 0);
            assertNull(LiveUnseenRoomBar.profileIntent(activity, "two words"));
            assertNull(LiveUnseenRoomBar.profileIntent(activity, null));
        } finally {
            activity.finish();
        }
    }

    @Test public void aHeldRoomWithNoHostOrCountsStillOpensTheLocalMenu() throws Exception {
        on();
        boolean controls = SettingsStatus.liveControlsEnabled;
        SettingsStatus.liveControlsEnabled = true;
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        ConfigPage page = new ConfigPage(activity, ROOM);
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            LiveUnseenRoomBar.refresh(activity, page);
            assertNotNull(bar(content));
            LinearLayout pill = (LinearLayout) bar(content).getChildAt(0);
            assertEquals(View.GONE, pill.getChildAt(0).getVisibility());
            assertEquals(View.VISIBLE, pill.getChildAt(2).getVisibility());
            assertTrue(pill.getChildAt(2).performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Dialog dialog = ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            assertTrue(dialog.isShowing());
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
            page.room.idStr = "7571234567890123477";
            LiveUnseenRoomBar.refresh(activity, page);
            assertFalse("the old menu closed", dialog.isShowing());
            assertTrue(enter.sentWith.isEmpty());
            assertEquals(1, LiveUnseen.heldForTests());
        } finally {
            SettingsStatus.liveControlsEnabled = controls;
            LiveMenuSheet.dismiss();
            activity.finish();
        }
    }

    @Test public void aHeldRoomReadsChangesToItsOwnCachedViewersOnly() {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        ConfigPage page = new ConfigPage(activity, ROOM);
        Room cached = new Room();
        page.config.mRoomsData.enterRoomCache = cached;
        cached.idStr = ROOM;
        cached.createTime = System.currentTimeMillis() / 1000 - 120;
        cached.userCount = 321;
        try {
            LiveUnseenRoomBar.refresh(activity, page);
            assertNotNull(bar(content));
            TextView text = (TextView) bar(content).getChildAt(1);
            assertTrue(text.getText().toString().contains("LIVE for "));
            assertTrue(text.getText().toString().contains("321 watching"));
            cached.userCount = 422;
            LiveUnseenRoomBar.refresh(activity, page);
            assertTrue(text.getText().toString().contains("422 watching"));
            page.room.userCount = 523;
            LiveUnseenRoomBar.refresh(activity, page);
            assertTrue(text.getText().toString().contains("523 watching"));
            cached.idStr = "7571234567890123477";
            page.room.userCount = 0;
            page.room.createTime = System.currentTimeMillis() / 1000 - 60;
            LiveUnseenRoomBar.refresh(activity, page);
            assertFalse(text.getText().toString().contains("watching"));
        } finally {
            LiveUnseenRoomBar.paused(activity);
            activity.finish();
        }
    }

    private static LinearLayout bar(ViewGroup content) {
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child instanceof LinearLayout && ((LinearLayout) child).getChildCount() == 2
                    && ((LinearLayout) child).getChildAt(1) instanceof TextView) {
                return (LinearLayout) child;
            }
        }
        return null;
    }

    @Test public void aHeldRoomShowsItsHostAndViewersAndSendsNothing() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        LiveUnseenTest.RoomPage page = new LiveUnseenTest.RoomPage(activity, ROOM);
        User owner = new User(7_000_000_001L, "Some Host");
        owner.username = "some.host";
        page.room.owner = owner;
        page.room.createTime = System.currentTimeMillis() / 1000 - 125;
        page.room.userCount = 1_234;
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            assertEquals(1, LiveUnseen.heldForTests());

            Settings.GHOST_HIDE_LIVE_VIEWS.save(false);
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull("nothing without Watch LIVEs unseen", bar(content));
            Settings.GHOST_HIDE_LIVE_VIEWS.save(true);

            LiveUnseenRoomBar.refresh(activity, page);
            LinearLayout bar = bar(content);
            assertNotNull(bar);
            LinearLayout pill = (LinearLayout) bar.getChildAt(0);
            TextView line = (TextView) bar.getChildAt(1);
            assertEquals(View.VISIBLE, bar.getVisibility());
            assertEquals(View.VISIBLE, pill.getVisibility());
            assertEquals("Some Host", ((TextView) pill.getChildAt(1)).getText().toString());
            ViewGroup picture = (ViewGroup) pill.getChildAt(0);
            assertEquals("no TikTok image view here, so the initial", 1, picture.getChildCount());
            assertEquals("S", ((TextView) picture.getChildAt(0)).getText().toString());
            assertEquals("Show Some Host's profile card", pill.getContentDescription().toString());
            String text = line.getText().toString();
            assertTrue(text, text.startsWith("LIVE for 2:0") && text.endsWith(" · 1.2K watching"));

            // A tap shows the host's card and opens nothing; the card's Open profile opens their
            // page, and the room's held enter stays held.
            assertTrue(pill.performClick());
            Dialog card = LiveHostCard.shownForTests();
            assertNotNull("the host's card", card);
            assertTrue(card.isShowing());
            assertNull("the card isn't the profile page", Shadows.shadowOf(activity).getNextStartedActivity());
            assertTrue(LiveHostCardTest.button(card, "Open profile").performClick());
            assertFalse("the card closes", card.isShowing());
            Intent started = Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals("https://www.tiktok.com/@some.host", started.getDataString());
            assertTrue((started.getFlags() & Intent.FLAG_ACTIVITY_NO_USER_ACTION) != 0);
            assertTrue("nothing was sent", enter.sentWith.isEmpty());
            assertEquals(1, LiveUnseen.heldForTests());

            // Another screen over the room takes the bar away, and the card with it, until the
            // room is back.
            assertTrue(pill.performClick());
            card = LiveHostCard.shownForTests();
            assertTrue(card.isShowing());
            LiveUnseenRoomBar.paused(activity);
            assertFalse("the card goes with the room", card.isShowing());
            assertNull(bar(content));
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull("the tick doesn't bring it back while paused", bar(content));
            LiveUnseenRoomBar.resumed(activity);
            LiveUnseenRoomBar.refresh(activity, page);
            assertNotNull(bar(content));

            // In the small window the line stays alone, a part to a line.
            activity.enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
            LiveUnseenRoomBar.paused(activity);
            LiveUnseenRoomBar.refresh(activity, page);
            bar = bar(content);
            assertNotNull("the room goes on in the small window", bar);
            assertEquals(View.GONE, bar.getChildAt(0).getVisibility());
            text = ((TextView) bar.getChildAt(1)).getText().toString();
            assertTrue(text, text.startsWith("LIVE for 2:0") && text.endsWith("\n1.2K watching"));

            // Once TikTok's own enter builds the room, its own host bar is back and this goes.
            Settings.GHOST_HIDE_LIVE_VIEWS.save(false);
            LiveUnseen.holdEnter(new LiveUnseenTest.Interceptor(ENTER), "chain");
            Settings.GHOST_HIDE_LIVE_VIEWS.save(true);
            assertFalse(LiveUnseen.unbuilt(ROOM));
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull(bar(content));
        } finally {
            activity.finish();
        }
    }

    /**
     * #554: with the LIVE controls patch in the build, the host's pill ends in the small window's
     * menu button, which opens Hushfeed's LIVE menu over the room in its own window and enters
     * nothing. Without that patch there's no button, and the pill still opens the host's card.
     */
    @Test public void theHostsPillOpensHushfeedsLiveMenuOnlyWithTheLiveControls() throws Exception {
        on();
        boolean controls = SettingsStatus.liveControlsEnabled;
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        LiveUnseenTest.RoomPage page = new LiveUnseenTest.RoomPage(activity, ROOM);
        User owner = new User(7_000_000_001L, "Some Host");
        owner.username = "some.host";
        page.room.owner = owner;
        page.room.userCount = 1_234;
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            SettingsStatus.liveControlsEnabled = false;
            LiveUnseenRoomBar.refresh(activity, page);
            LinearLayout pill = (LinearLayout) bar(content).getChildAt(0);
            assertEquals("Some Host", ((TextView) pill.getChildAt(1)).getText().toString());
            View menu = pill.getChildAt(2);
            assertEquals("no menu without the LIVE controls", View.GONE, menu.getVisibility());

            SettingsStatus.liveControlsEnabled = true;
            LiveUnseenRoomBar.refresh(activity, page);
            assertEquals(View.VISIBLE, menu.getVisibility());
            assertEquals("Hushfeed menu", menu.getContentDescription().toString());
            assertTrue(menu.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Dialog dialog = ShadowDialog.getLatestDialog();
            assertNotNull("the menu opened", dialog);
            assertTrue(dialog.isShowing());
            assertNull("not the profile, and no screen over the room",
                    Shadows.shadowOf(activity).getNextStartedActivity());
            assertTrue("nothing was sent", enter.sentWith.isEmpty());
            assertEquals(1, LiveUnseen.heldForTests());

            // The room leaving the screen closes the menu with the bar.
            LiveUnseenRoomBar.paused(activity);
            assertFalse(dialog.isShowing());
            assertNull(bar(content));
        } finally {
            SettingsStatus.liveControlsEnabled = controls;
            LiveMenuSheet.dismiss();
            activity.finish();
        }
    }

    /** A room page as TikTok's are in the small window: paused, with its view still showing. */
    public static final class PausedPage {
        final Room room = new Room();
        /** The dialog TikTok's LIVE window shows the room in on its phone layout, while it's up. */
        PipVideoViewContainDialog window;
        /** Whether the pager let the page go, which then has no activity. */
        boolean gone;
        private final Activity activity;
        private final View view;

        PausedPage(Activity activity, String id, View view) {
            this.activity = activity;
            this.view = view;
            room.idStr = id;
            room.createTime = System.currentTimeMillis() / 1000 - 125;
            room.userCount = 1_234;
        }

        public Activity getActivity() {
            return gone ? null : activity;
        }

        public boolean isResumed() {
            return false;
        }

        public View getView() {
            return view;
        }
    }

    /** The room's activity, which can leave the small window again. */
    public static final class RoomActivity extends Activity {
        boolean pictureInPicture;
        @Override public boolean isInPictureInPictureMode() { return pictureInPicture; }
    }

    /** Lays the window out at Robolectric's screen size, 320 by 470. */
    private static void layOut(Activity activity) {
        View decor = activity.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(470, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, 320, 470);
    }

    private static int top(View bar) {
        return ((FrameLayout.LayoutParams) bar.getLayoutParams()).topMargin;
    }

    /**
     * Full size, the bar sits under the top of the room's video, which the Discover panel pushes
     * down when it opens, and below anything of TikTok's to tap there. On the S22 the line sat on
     * the panel's Event button.
     */
    @Test public void theBarSitsUnderTheVideosTopAndClearOfTikToksButtons() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout room = new FrameLayout(activity);
        FrameLayout player = new FrameLayout(activity);
        player.addView(new TextureView(activity), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams playerAt = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        room.addView(player, playerAt);
        View event = new View(activity);
        event.setOnClickListener(v -> { });
        event.setVisibility(View.GONE);
        FrameLayout.LayoutParams eventAt = new FrameLayout.LayoutParams(60, 60);
        eventAt.topMargin = 100;
        room.addView(event, eventAt);
        // The room's right column, never in the bar's way.
        View column = new View(activity);
        column.setOnClickListener(v -> { });
        room.addView(column, new FrameLayout.LayoutParams(40, 300, Gravity.TOP | Gravity.END));
        activity.setContentView(room);
        ViewGroup content = activity.findViewById(android.R.id.content);
        LiveUnseenTest.RoomPage page = new LiveUnseenTest.RoomPage(activity, ROOM);
        User owner = new User(7_000_000_001L, "Some Host");
        owner.username = "some.host";
        page.room.owner = owner;
        page.room.createTime = System.currentTimeMillis() / 1000 - 125;
        page.room.userCount = 1_234;
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(new LiveUnseenTest.Interceptor(ENTER), "chain"));
            LiveUnseenRoomBar.refresh(activity, page);
            LinearLayout bar = bar(content);
            assertNotNull(bar);
            layOut(activity);
            LiveUnseenRoomBar.refresh(activity, page);
            int start = top(bar);
            assertTrue("at the top: " + start, start < 60);

            // The panel opens and pushes the video 100 down: the bar goes under its top.
            playerAt.topMargin = 100;
            player.setLayoutParams(playerAt);
            layOut(activity);
            LiveUnseenRoomBar.refresh(activity, page);
            assertEquals(108, top(bar));

            // Something to tap where it would sit: the bar goes under that too.
            event.setVisibility(View.VISIBLE);
            layOut(activity);
            LiveUnseenRoomBar.refresh(activity, page);
            assertEquals(168, top(bar));

            // A video that starts halfway down was put there, not pushed: the bar stays at the top.
            event.setVisibility(View.GONE);
            playerAt.topMargin = content.getHeight() / 2;
            player.setLayoutParams(playerAt);
            layOut(activity);
            LiveUnseenRoomBar.refresh(activity, page);
            assertEquals(start, top(bar));
        } finally {
            activity.finish();
        }
    }

    /**
     * The small window pauses the room's activity and its pages with it. The line looked for a
     * resumed page, found none and left the window; there the page in front is the one the window
     * shows. The held room's video kept its full screen size and the window showed only its top
     * left corner, so it's fit into the window, whole, until the window closes.
     */
    @Test public void theSmallWindowKeepsTheLineAndShowsTheWholeVideo() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout pager = new FrameLayout(activity);
        FrameLayout shownView = new FrameLayout(activity);
        TextureView video = new TextureView(activity);
        shownView.addView(video, new FrameLayout.LayoutParams(960, 940));
        pager.addView(shownView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // The next room's page waits off screen.
        FrameLayout besideView = new FrameLayout(activity);
        besideView.setTranslationY(2_000);
        pager.addView(besideView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        activity.setContentView(pager);
        ViewGroup content = activity.findViewById(android.R.id.content);
        layOut(activity);
        PausedPage shown = new PausedPage(activity, ROOM, shownView);
        PausedPage beside = new PausedPage(activity, "7571234567890123457", besideView);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(new LiveUnseenTest.Interceptor(ENTER), "chain"));
            LiveUnseenButton.noteRoomFragment(shown);
            LiveUnseenButton.noteRoomFragment(beside);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            activity.enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
            LiveUnseenRoomBar.paused(activity);

            assertSame(shown, LiveUnseenButton.pageInFront(activity));
            LiveUnseenRoomBar.refresh(activity, LiveUnseenButton.pageInFront(activity));
            LinearLayout bar = bar(content);
            assertNotNull("the line stays in the small window", bar);
            String text = ((TextView) bar.getChildAt(1)).getText().toString();
            assertTrue(text, text.startsWith("LIVE for 2:0") && text.endsWith("\n1.2K watching"));

            // 960 by 940 in a 320 by 470 window: a third the size, the window's width and centered
            // in the content it shows in, under the action bar.
            assertEquals(1 / 3f, video.getScaleX(), 0.0001f);
            assertEquals(1 / 3f, video.getScaleY(), 0.0001f);
            int[] at = new int[2];
            video.getLocationInWindow(at);
            int[] shownIn = new int[2];
            content.getLocationInWindow(shownIn);
            assertEquals(0, at[0]);
            assertEquals(Math.round(shownIn[1] + (content.getHeight() - 940 / 3f) / 2), at[1]);

            // The window closes: the video's own size again.
            PictureInPicture.onModeChanged(activity, false);
            assertEquals(1f, video.getScaleX(), 0f);
            assertEquals(1f, video.getScaleY(), 0f);
        } finally {
            PictureInPicture.unfitLiveVideos();
            activity.finish();
        }
    }

    /**
     * #554: the small window's arrows move the room pager while the room's activity is paused, so
     * a room they move to is made there and never resumes. The line knew only rooms that had
     * resumed at full size: two rooms on it showed the room before, and three on it left the
     * window. The pager says which room it moved onto, and the line follows that room.
     */
    @Test public void theSmallWindowsArrowsTakeTheLineToARoomThatNeverResumed() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout pager = new FrameLayout(activity);
        FrameLayout[] views = new FrameLayout[3];
        for (int i = 0; i < views.length; i++) {
            views[i] = new FrameLayout(activity);
            views[i].setTranslationY(i * 2_000);
            pager.addView(views[i], new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        activity.setContentView(pager);
        ViewGroup content = activity.findViewById(android.R.id.content);
        layOut(activity);
        PausedPage first = new PausedPage(activity, ROOM, views[0]);
        PausedPage second = new PausedPage(activity, "7571234567890123457", views[1]);
        PausedPage third = new PausedPage(activity, "7571234567890123458", views[2]);
        third.room.userCount = 5_678;
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(new LiveUnseenTest.Interceptor(ENTER), "chain"));
            // Full size, TikTok resumes the room in front and the one after it.
            LiveUnseenButton.noteRoomFragment(first);
            LiveUnseenButton.noteRoomFragment(second);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            activity.enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
            LiveUnseenRoomBar.paused(activity);

            // Two rooms on: the pager lets the first go and shows the third, made in the window.
            for (int i = 0; i < views.length; i++) views[i].setTranslationY((i - 2) * 2_000);
            first.gone = true;
            LiveUnseenButton.notePageShown(second, 0);
            LiveUnseenButton.notePageShown(third, 1);
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertSame(third, LiveUnseenButton.pageInFront(activity));
            LinearLayout bar = bar(content);
            assertNotNull("the line stays in the small window", bar);
            String text = ((TextView) bar.getChildAt(1)).getText().toString();
            assertTrue(text, text.endsWith("\n5.6K watching"));
        } finally {
            PictureInPicture.unfitLiveVideos();
            activity.finish();
        }
    }

    /**
     * #554: on its phone layout TikTok moves a LIVE in its small window into a dialog of its own,
     * over the room's window. The line stayed in the room, under the dialog, and the window showed
     * only the video (48.0.2 on the S22). It goes in the dialog while that's up, and back in the
     * room once Expand takes the dialog down.
     */
    @Test public void theLineGoesInTikToksLiveWindowDialogOverTheRoom() throws Exception {
        on();
        RoomActivity activity = Robolectric.buildActivity(RoomActivity.class).setup().get();
        FrameLayout roomView = new FrameLayout(activity);
        roomView.addView(new TextureView(activity), new FrameLayout.LayoutParams(960, 940));
        activity.setContentView(roomView);
        ViewGroup content = activity.findViewById(android.R.id.content);
        layOut(activity);
        PausedPage page = new PausedPage(activity, ROOM, roomView);
        Dialog dialog = new Dialog(activity);
        FrameLayout windowView = new FrameLayout(activity);
        windowView.addView(new TextureView(activity), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dialog.setContentView(windowView);
        ViewGroup window = dialog.findViewById(android.R.id.content);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(new LiveUnseenTest.Interceptor(ENTER), "chain"));
            LiveUnseenRoomBar.refresh(activity, page);
            LinearLayout bar = bar(content);
            assertNotNull("full size, in the room", bar);

            // HOME: the room goes in the small window, and TikTok builds its dialog for it.
            activity.pictureInPicture = true;
            LiveUnseenRoomBar.paused(activity);
            page.window = new PipVideoViewContainDialog();
            page.window.view = windowView;
            LiveUnseenRoomBar.refresh(activity, page);
            assertSame("the dialog isn't showing yet", bar, bar(content));

            dialog.show();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull("nothing left under the dialog", bar(content));
            assertSame("the same line, in TikTok's window", bar, bar(window));
            assertSame(dialog.getWindow().getDecorView(), bar.getRootView());
            assertEquals(View.VISIBLE, bar.getVisibility());
            assertEquals(View.GONE, bar.getChildAt(0).getVisibility());
            String text = ((TextView) bar.getChildAt(1)).getText().toString();
            assertTrue(text, text.startsWith("LIVE for 2:0") && text.endsWith("\n1.2K watching"));
            LiveUnseenRoomBar.refresh(activity, page);
            assertSame("the next tick leaves it there", bar, bar(window));

            // Expand: TikTok takes its dialog down, and the room is full size again.
            dialog.dismiss();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull(bar(window));
            assertSame("back in the room", bar, bar(content));
            activity.pictureInPicture = false;
            LiveUnseenRoomBar.resumed(activity);
            LiveUnseenRoomBar.refresh(activity, page);
            assertSame(bar, bar(content));
            text = ((TextView) bar.getChildAt(1)).getText().toString();
            assertTrue(text, text.startsWith("LIVE for 2:0") && text.endsWith(" · 1.2K watching"));
        } finally {
            if (dialog.isShowing()) dialog.dismiss();
            PictureInPicture.unfitLiveVideos();
            activity.finish();
        }
    }

    /**
     * #554: an ordinary room in TikTok's LIVE window is fit by the window's own check. The bar has
     * nothing to draw there, and it left the video at full size again, showing the frame's middle.
     */
    @Test public void theBarLeavesAnOrdinaryRoomsVideoFitInTheSmallWindow() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout pager = new FrameLayout(activity);
        TextureView video = new TextureView(activity);
        pager.addView(video, new FrameLayout.LayoutParams(960, 940));
        activity.setContentView(pager);
        layOut(activity);
        try {
            activity.enterPictureInPictureMode(new PictureInPictureParams.Builder().build());
            PictureInPicture.fitLiveVideos(activity.getWindow().getDecorView());
            assertEquals(1 / 3f, video.getScaleX(), 0.0001f);

            LiveUnseenRoomBar.refresh(activity, null);
            assertNull("nothing held, so no bar", bar((ViewGroup) activity.findViewById(android.R.id.content)));
            assertEquals("the window's fit stays", 1 / 3f, video.getScaleX(), 0.0001f);
            assertEquals(1 / 3f, video.getScaleY(), 0.0001f);
        } finally {
            PictureInPicture.unfitLiveVideos();
            activity.finish();
        }
    }

    /** The cross a room watched unseen gets, by what a screen reader hears, or null. */
    private static View close(ViewGroup content) {
        for (int i = 0; i < content.getChildCount(); i++) {
            if ("Close".contentEquals(String.valueOf(content.getChildAt(i).getContentDescription()))) return content.getChildAt(i);
        }
        return null;
    }

    /** A room's activity that says whether Back reached it. */
    public static class BackActivity extends Activity {
        int backs;
        @Override public void onBackPressed() { backs++; }
    }

    /**
     * #744: TikTok builds a room's close button from the answer to its enter, so a room watched
     * unseen had none. Hushfeed's does what Back does, sends nothing, keeps to the pill's row at
     * the other side, and leaves once TikTok's own enter went out.
     */
    @Test public void aHeldRoomGetsACloseButtonThatDoesWhatBackDoes() throws Exception {
        on();
        BackActivity activity = Robolectric.buildActivity(BackActivity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        LiveUnseenTest.RoomPage page = new LiveUnseenTest.RoomPage(activity, ROOM);
        User owner = new User(7_000_000_001L, "A host whose name is far too long for the pill");
        owner.username = "some.host";
        page.room.owner = owner;
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            LiveUnseenRoomBar.refresh(activity, page);
            for (int i = 0; i < 3; i++) {
                layOut(activity);
                LiveUnseenRoomBar.refresh(activity, page);
            }
            layOut(activity);
            View close = close(content);
            assertNotNull(close);
            LinearLayout bar = bar(content);
            assertTrue("beside the pill: " + bar.getRight() + ", " + close.getLeft(), bar.getRight() <= close.getLeft());
            assertEquals("in the pill's row", bar.getTop() + bar.getChildAt(0).getHeight() / 2,
                    close.getTop() + close.getHeight() / 2, 1);
            assertTrue(LiveUnseenRoomBar.isOwn(close));
            assertTrue(LiveUnseenRoomBar.isOwn(bar));

            assertTrue(close.performClick());
            assertEquals(1, activity.backs);
            assertTrue("nothing was sent", enter.sentWith.isEmpty());

            // The switch goes off inside the room, and the cross goes with it.
            Settings.GHOST_HIDE_LIVE_VIEWS.save(false);
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull(close(content));
        } finally {
            activity.finish();
        }
    }

    /** A room page laid out on screen, the way LiveRecordChip.heightOnScreen reads one. */
    public static final class ShownRoomPage {
        final Room room = new Room();
        private final Activity activity;
        private final View view;

        ShownRoomPage(Activity activity, String id, View view) {
            this.activity = activity;
            this.view = view;
            room.idStr = id;
        }

        public Activity getActivity() {
            return activity;
        }

        public boolean isResumed() {
            return true;
        }

        public View getView() {
            return view;
        }
    }

    private static int eyes(ViewGroup content) {
        int eyes = 0;
        for (int i = 0; i < content.getChildCount(); i++) {
            String says = String.valueOf(content.getChildAt(i).getContentDescription());
            if (says.equals("Let the host see you") || says.equals("The host can see you")) eyes++;
        }
        return eyes;
    }

    /**
     * #834: a LIVE opened from search results plays in the detail pager, a window the feed uses
     * too, and TikTok enters its room there. With the enter held it showed just the video: no
     * eye, no host and no close button, so there was no way to join the room, chat or share. A
     * LIVE that only previews in that pager sends no enter and stays the feed's.
     */
    @Test public void aHeldLiveOpenedFromSearchGetsTheEyeHostAndCloseInTheDetailPager() throws Exception {
        on();
        com.ss.android.ugc.aweme.detail.ui.DetailActivity activity =
                Robolectric.buildActivity(com.ss.android.ugc.aweme.detail.ui.DetailActivity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        View video = new View(activity);
        content.addView(video, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        ShownRoomPage page = new ShownRoomPage(activity, ROOM, video);
        page.room.owner = new User(7_000_000_001L, "Search Host");
        java.util.List<String> toasts = new java.util.ArrayList<>();
        app.morphe.extension.shared.Utils.setToastObserver(toasts::add);
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            layOut(activity);
            LiveUnseenButton.noteRoomFragment(page);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("a LIVE previewing in the pager is the feed's", 0, eyes(content));
            assertNull(close(content));
            assertNull(bar(content));

            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            LiveUnseenButton.refresh(activity);
            layOut(activity);
            assertEquals("the eye lets you join the room", 1, eyes(content));
            assertNotNull("and a way out", close(content));
            assertNotNull("and its host", bar(content));
            assertEquals(Arrays.asList("You're watching unseen", "Tap the eye to join, chat and share"), toasts);

            // Said once a start, not on every refresh.
            LiveUnseenButton.refresh(activity);
            assertEquals(2, toasts.size());
            assertTrue("nothing was sent", enter.sentWith.isEmpty());
        } finally {
            app.morphe.extension.shared.Utils.setToastObserver(null);
            activity.finish();
        }
    }

    /**
     * #834 on 48.4.2: a LIVE opened from search plays in the room window, and the held room's
     * page has none of itself mostly on screen while TikTok resumes the next room's page beside
     * it. The eye showed but read no room: no host, no close button, and its tap said it couldn't
     * tell which LIVE this was. The page in front is the one the pager moved onto, else the only
     * resumed one.
     */
    @Test public void aHeldRoomPageThatIsntOnScreenIsStillTheLiveInFront() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        View heldView = new View(activity);
        heldView.setVisibility(View.INVISIBLE);
        content.addView(heldView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        View nextView = new View(activity);
        nextView.setTranslationY(2_000);
        content.addView(nextView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        ShownRoomPage held = new ShownRoomPage(activity, ROOM, heldView);
        held.room.owner = new User(7_000_000_001L, "Search Host");
        ShownRoomPage next = new ShownRoomPage(activity, "7571234567890123457", nextView);
        try {
            layOut(activity);
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(new LiveUnseenTest.Interceptor(ENTER), "chain"));
            LiveUnseenButton.noteRoomFragment(held);
            LiveUnseenButton.noteRoomFragment(next);
            LiveUnseenButton.notePageShown(held, 1);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertSame(held, LiveUnseenButton.pageInFront(activity));
            assertEquals(ROOM, LiveUnseenButton.roomInFront(activity));
            LiveUnseenButton.refresh(activity);
            layOut(activity);
            assertNotNull("a way out", close(content));
            assertNotNull("and its host", bar(content));

            // No word from the pager, and the room before it still noted but no longer resumed.
            LiveUnseenButton.resetForTests();
            PausedPage before = new PausedPage(activity, "7571234567890123458", nextView);
            LiveUnseenButton.noteRoomFragment(before);
            LiveUnseenButton.noteRoomFragment(held);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertSame(held, LiveUnseenButton.pageInFront(activity));
        } finally {
            activity.finish();
        }
    }

    /**
     * A LIVE room page as 48.4.2's LivePlayFragment is when opened from search with its enter
     * held: no room on the page until the enter is answered, only the room ID it was opened with
     * behind its own getRoomId().
     */
    public static final class SearchRoomPage {
        Room room;
        final EnterRoomConfig config = new EnterRoomConfig();
        private final Activity activity;
        private final long roomId;

        SearchRoomPage(Activity activity, long roomId) {
            this.activity = activity;
            this.roomId = roomId;
        }

        public long getRoomId() {
            return roomId;
        }

        public Activity getActivity() {
            return activity;
        }

        public boolean isResumed() {
            return true;
        }
    }

    /**
     * #834 on 48.4.2: the held room opened from search was found in front, but its page had no
     * room yet, so the eye showed with no host and no close button, and its tap said it couldn't
     * tell which LIVE this was. The page's own room ID names the room: the host comes from the
     * room its enter config loaded, the close button shows, and the eye's tap has the page enter
     * the room again.
     */
    @Test public void aHeldRoomPageWithOnlyItsRoomIdStillGetsTheHostCloseAndEye() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        SearchRoomPage page = new SearchRoomPage(activity, Long.parseLong(ROOM));
        Room loaded = new Room();
        loaded.idStr = ROOM;
        loaded.owner = new User(7_000_000_001L, "Search Host");
        page.config.mRoomsData.enterRoomCache = loaded;
        java.util.List<String> toasts = new java.util.ArrayList<>();
        app.morphe.extension.shared.Utils.setToastObserver(toasts::add);
        java.util.List<Object> entered = new java.util.ArrayList<>();
        LiveUnseen.reentry = (onPage, room) -> {
            entered.add(onPage);
            entered.add(room);
            return true;
        };
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            assertTrue("the held enter keeps the room open", LiveUnseen.keepRoom(page, LiveUnseenTest.Leave.ENTER_FAILED));
            LiveUnseenButton.noteRoomFragment(page);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(ROOM, LiveUnseenButton.roomInFront(activity));
            LiveUnseenButton.refresh(activity);
            layOut(activity);
            assertNotNull("a way out", close(content));
            LinearLayout bar = bar(content);
            assertNotNull("and its host", bar);
            assertEquals("Search Host", ((TextView) ((LinearLayout) bar.getChildAt(0)).getChildAt(1)).getText().toString());

            View eye = null;
            for (int i = 0; i < content.getChildCount(); i++) {
                if ("Let the host see you".equals(String.valueOf(content.getChildAt(i).getContentDescription()))) {
                    eye = content.getChildAt(i);
                }
            }
            assertNotNull("the eye", eye);
            toasts.clear();
            assertTrue(eye.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Arrays.asList(page, Long.parseLong(ROOM)), entered);
            assertEquals(Arrays.asList("The host can see you now"), toasts);
            assertTrue(LiveUnseen.revealed(ROOM));
            assertTrue("nothing else was sent", enter.sentWith.isEmpty());
        } finally {
            app.morphe.extension.shared.Utils.setToastObserver(null);
            activity.finish();
        }
    }

    /** A search result's room as TikTok's feed loads it: IDs, its host and how many watch. */
    private static com.ss.android.ugc.aweme.feed.model.live.LiveRoomStruct searchResult(
            String roomId, String hostId, String nickname, String username, int viewers) {
        com.ss.android.ugc.aweme.feed.model.live.LiveRoomStruct struct = new com.ss.android.ugc.aweme.feed.model.live.LiveRoomStruct();
        struct.id = Long.parseLong(roomId);
        struct.idStr = roomId;
        struct.userId = Long.parseLong(hostId);
        struct.user_count = viewers;
        com.ss.android.ugc.aweme.profile.model.User owner = new com.ss.android.ugc.aweme.profile.model.User();
        owner.uid = hostId;
        owner.nickname = nickname;
        owner.uniqueId = username;
        owner.avatarThumb = new Picture("https://images.example/" + username + ".webp");
        struct.owner = owner;
        return struct;
    }

    /** TikTok's UrlModel as the host lookup reads it. */
    public static final class Picture {
        public final java.util.List<String> urlList;

        Picture(String url) {
            urlList = Arrays.asList("http://images.example/plain.webp", url);
        }
    }

    /**
     * #834 on 48.4.2, S22 pass w: a LIVE opened from search's LIVE tab showed the eye, the X and
     * the time, but the pill had no picture, no name and no viewer count. TikTok turns the result's
     * room into the page's enter config with only the room's and the host's IDs and a stream, so
     * the page and its config name no one. The results TikTok loaded have the host and the count:
     * the room tapped and each room the page can swipe to are read as TikTok converts them, and the
     * pill and the line take them from there, for that room only.
     */
    @Test public void aHeldLiveOpenedFromSearchNamesItsHostAndViewersFromTheResults() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        SearchRoomPage page = new SearchRoomPage(activity, Long.parseLong(ROOM));
        // All 48.4.2's conversion puts in the config: the IDs, no room, no host details.
        page.config.mRoomsData.roomId = Long.parseLong(ROOM);
        page.config.mRoomsData.userId = "7000000001";
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            assertNull("the page and its config name no one", LiveUnseenRoomBar.host(null, page));

            // The results' next room, then the one tapped, as TikTok's open converts them.
            LiveUnseenRoomBar.noteLiveRoomStruct(searchResult("7571234567890123999", "7000000002", "Next Host", "next.host", 40));
            LiveUnseenRoomBar.noteLiveRoomStruct(searchResult(ROOM, "7000000001", "EdMAi", "edmai", 5_712));
            LiveUnseenRoomBar.refresh(activity, page);
            LinearLayout bar = bar(content);
            assertNotNull(bar);
            LinearLayout pill = (LinearLayout) bar.getChildAt(0);
            assertEquals(View.VISIBLE, pill.getVisibility());
            assertEquals("EdMAi", ((TextView) pill.getChildAt(1)).getText().toString());
            assertEquals("Show EdMAi's profile card", pill.getContentDescription().toString());
            String text = ((TextView) bar.getChildAt(1)).getText().toString();
            assertTrue(text, text.endsWith("5.7K watching"));
            LiveUnseenRoomBar.Host host = LiveUnseenRoomBar.host(null, page);
            assertEquals("edmai", host.handle);
            assertEquals("only a secure address", "https://images.example/edmai.webp", host.picture);
            assertTrue("nothing was sent", enter.sentWith.isEmpty());

            // Another room of the results keeps its own host; a room nobody loaded has none.
            assertEquals("Next Host", LiveUnseenRoomBar.host(null, new SearchRoomPage(activity, 7_571_234_567_890_123_999L)).name);
            assertNull(LiveUnseenRoomBar.host(null, new SearchRoomPage(activity, 7_571_234_567_890_124_000L)));
            assertEquals(0, LiveUnseenRoomBar.listedViewers("7571234567890124000"));
        } finally {
            activity.finish();
        }
    }

    @Test public void aSearchResultIsReadOnlyWithWatchLivesUnseenOn() {
        LiveUnseenRoomBar.noteLiveRoomStruct(searchResult(ROOM, "7000000001", "EdMAi", "edmai", 5_712));
        on();
        assertNull("noted with the switch off", LiveUnseenRoomBar.host(null, new SearchRoomPage(null, Long.parseLong(ROOM))));
        assertEquals(0, LiveUnseenRoomBar.listedViewers(ROOM));
        LiveUnseenRoomBar.noteLiveRoomStruct(null);
        LiveUnseenRoomBar.noteLiveRoomStruct(new Object());
        assertNull(LiveUnseenRoomBar.host(null, new SearchRoomPage(null, Long.parseLong(ROOM))));
    }

    /** #744: TikTok's enter went out for this room, so TikTok drew its own close button. */
    @Test public void aRoomTikTokEnteredKeepsOnlyItsOwnCloseButton() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        LiveUnseenTest.RoomPage page = new LiveUnseenTest.RoomPage(activity, ROOM);
        try {
            LiveUnseenRoomBar.refresh(activity, page);
            assertNotNull(close(content));
            Settings.GHOST_HIDE_LIVE_VIEWS.save(false);
            LiveUnseen.holdEnter(new LiveUnseenTest.Interceptor(ENTER), "chain");
            Settings.GHOST_HIDE_LIVE_VIEWS.save(true);
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull(close(content));
        } finally {
            activity.finish();
        }
    }

    private static final class Creator extends com.ss.android.ugc.aweme.profile.model.User {
        long roomId = Long.parseLong(ROOM);
        long followerCount = 1_900;
        String signature = "Songs at nine";

        Creator() {
            uid = "7000000001";
            nickname = "Profile Host";
            uniqueId = "profile.host";
        }
    }

    /**
     * #744: a LIVE opened from its creator's picture. TikTok hands the room page the room's ID and
     * a stream and nothing about the creator, so the room showed no name and no picture. The one it was
     * opened from is kept for that room only, and nothing is sent.
     */
    @Test public void aRoomOpenedFromAProfilePictureNamesThatProfilesHost() throws Exception {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        ConfigPage page = new ConfigPage(activity, ROOM);
        Creator creator = new Creator();
        LiveUnseenTest.Interceptor enter = new LiveUnseenTest.Interceptor(ENTER);
        try {
            LiveUnseenRoomBar.noteProfileHost(creator, new EnterRoomConfig());
            assertThrows(IOException.class, () -> LiveUnseen.holdEnter(enter, "chain"));
            LiveUnseenRoomBar.refresh(activity, page);
            LinearLayout pill = (LinearLayout) bar(content).getChildAt(0);
            assertEquals("Profile Host", ((TextView) pill.getChildAt(1)).getText().toString());
            assertEquals(View.VISIBLE, pill.getChildAt(1).getVisibility());
            assertTrue("the pill opens the host's card", pill.isClickable());
            LiveUnseenRoomBar.Host host = LiveUnseenRoomBar.host(page.room, page);
            assertEquals(1_900, host.followers);
            assertEquals("Songs at nine", host.bio);
            assertEquals("the menu's Copy username and Share too", "profile.host",
                    LiveUnseenRoomBar.knownUsername(page.room));
            assertTrue("nothing was sent", enter.sentWith.isEmpty());
            assertEquals(1, LiveUnseen.heldForTests());

            LiveUnseen.endVisit(page);
            assertNull("the visit is over", LiveUnseenRoomBar.host(page.room, page));
        } finally {
            activity.finish();
        }
    }

    @Test public void aProfilesHostIsNeverShownForAnotherRoomOrWithTheSwitchOff() {
        ConfigPage page = new ConfigPage(null, ROOM);
        Creator creator = new Creator();
        LiveUnseenRoomBar.noteProfileHost(creator, new EnterRoomConfig());
        on();
        assertNull("noted with the switch off", LiveUnseenRoomBar.host(page.room, page));

        creator.roomId++;
        LiveUnseenRoomBar.noteProfileHost(creator, new EnterRoomConfig());
        assertNull("another room of theirs", LiveUnseenRoomBar.host(page.room, page));

        creator.roomId--;
        LiveUnseenRoomBar.noteProfileHost(creator, new EnterRoomConfig());
        page.room.ownerUserId = 412;
        assertNull("somebody else's room", LiveUnseenRoomBar.host(page.room, page));
        page.room.ownerUserId = 0;
        assertNotNull(LiveUnseenRoomBar.host(page.room, page));

        // A config already made out to someone else isn't this person's LIVE.
        EnterRoomConfig other = new EnterRoomConfig();
        other.mRoomsData.userId = "412";
        LiveUnseenRoomBar.noteProfileHost(creator, other);
        assertNull(LiveUnseenRoomBar.host(page.room, page));
        LiveUnseenRoomBar.noteProfileHost(null, null);
        LiveUnseenRoomBar.noteProfileHost(new Object(), new Object());
        assertNull(LiveUnseenRoomBar.host(page.room, page));
    }

    @Test public void aHeldRoomNamingNoOneAndNoCountsDrawsOnlyItsCloseButton() {
        on();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup content = activity.findViewById(android.R.id.content);
        try {
            int before = content.getChildCount();
            LiveUnseenRoomBar.refresh(activity, new LiveUnseenTest.RoomPage(activity, ROOM));
            assertNull(bar(content));
            assertNotNull(close(content));
            assertEquals(before + 1, content.getChildCount());
            LiveUnseenRoomBar.refresh(activity, null);
            assertEquals(before, content.getChildCount());
        } finally {
            activity.finish();
        }
    }

    /**
     * #554: the small window keeps only a LIVE's video, so with Ghost mode off the room TikTok
     * entered lost its own time and count there. With the switch on the line stands in for them
     * in the window, and full size leaves the room to TikTok's own bar.
     */
    @Test public void theSmallWindowKeepsTheLineWithGhostModeOffWhenAsked() {
        boolean pipInstalled = SettingsStatus.pictureInPictureEnabled;
        SettingsStatus.pictureInPictureEnabled = true;
        Settings.PICTURE_IN_PICTURE.save(true);
        RoomActivity activity = Robolectric.buildActivity(RoomActivity.class).setup().get();
        FrameLayout pager = new FrameLayout(activity);
        TextureView video = new TextureView(activity);
        pager.addView(video, new FrameLayout.LayoutParams(960, 940));
        activity.setContentView(pager);
        ViewGroup content = activity.findViewById(android.R.id.content);
        layOut(activity);
        PausedPage page = new PausedPage(activity, ROOM, pager);
        try {
            activity.pictureInPicture = true;
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull("switched off, the window stays as TikTok left it", bar(content));

            Settings.LIVE_WINDOW_LINE.save(true);
            LiveUnseenRoomBar.refresh(activity, page);
            LinearLayout bar = bar(content);
            assertNotNull("the line stays in the small window", bar);
            String text = ((TextView) bar.getChildAt(1)).getText().toString();
            assertTrue(text, text.startsWith("LIVE for 2:0") && text.endsWith("\n1.2K watching"));
            assertEquals("no host in the window", View.GONE, bar.getChildAt(0).getVisibility());
            assertEquals("TikTok fits an entered room's video itself", 1f, video.getScaleX(), 0f);

            activity.pictureInPicture = false;
            LiveUnseenRoomBar.refresh(activity, page);
            assertNull("full size, TikTok's own bar shows", bar(content));
        } finally {
            SettingsStatus.pictureInPictureEnabled = pipInstalled;
            Settings.PICTURE_IN_PICTURE.resetToDefault();
            Settings.LIVE_WINDOW_LINE.resetToDefault();
            PictureInPicture.unfitLiveVideos();
            activity.finish();
        }
    }
}
