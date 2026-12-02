/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.app.PendingIntent;
import android.app.RemoteAction;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.bytedance.android.live.base.model.user.User;
import com.bytedance.android.livesdkapi.depend.model.live.Room;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * #413: the button in a LIVE's small window opens Hushfeed's menu by default, in a task of its
 * own so the window keeps playing: the room's stream qualities (a tap switches the player), Record
 * or Stop, Copy username, Share, and the recording quality (a tap saves it). It always carries
 * Record, so it takes Record's place between the arrows on every Android version.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
@LooperMode(LooperMode.Mode.PAUSED)
public class LiveWindowMenuTest {
    /** One of TikTok's quality rows: its name and its key. */
    public static final class Quality {
        public String name;
        public String sdkKey;

        Quality(String sdkKey, String name) {
            this.sdkKey = sdkKey;
            this.name = name;
        }
    }

    public static final class Options {
        public List<Object> qualityList = new ArrayList<>();
    }

    public static final class PullData {
        public String streamData;
        public Options options = new Options();
    }

    public static final class Core {
        public PullData pullData = new PullData();
    }

    public static final class StreamUrl {
        public Core liveCoreSDKData = new Core();
    }

    /** A room with TikTok's stream fields, the path its quality list and stream data sit on. */
    public static class QualityRoom extends Room {
        public StreamUrl streamUrl = new StreamUrl();
    }

    /** One room page, as TikTok's pager holds it. */
    public static final class Page {
        public Room room;
        private final Activity activity;

        Page(Activity activity, Room room) {
            this.activity = activity;
            this.room = room;
        }

        public Activity getActivity() { return activity; }
    }

    /** Stands in for TikTok's LIVE player, by the two methods the menu calls. */
    public static final class Player {
        final List<String> switched = new ArrayList<>();
        String current;

        public String getCurrentResolution() { return current; }

        public void switchResolution(String key) {
            switched.add(key);
            current = key;
        }
    }

    private LivePipShareTest.ShareRoom activity;
    private QualityRoom room;
    private Player player;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SettingsStatus.liveControlsEnabled = true;
        SettingsStatus.pictureInPictureEnabled = true;
        Settings.RECORD_LIVE.save(true);
        Settings.PICTURE_IN_PICTURE.save(true);
        Settings.LIVE_WINDOW_SHARE.save(true);
        activity = Robolectric.buildActivity(LivePipShareTest.ShareRoom.class).setup().get();
        room = new QualityRoom();
        room.idStr = "7400000000000000001";
        User owner = new User(7_000_000_001L, "Some Host");
        owner.username = "some.host";
        room.owner = owner;
        PullData pull = room.streamUrl.liveCoreSDKData.pullData;
        pull.streamData = "{\"data\":{\"origin\":{},\"hd\":{},\"ld\":{},\"ao\":{}}}";
        pull.options.qualityList.add(new Quality("origin", "Original"));
        pull.options.qualityList.add(new Quality("hd", "720p"));
        // TikTok lists it, but this stream doesn't carry it.
        pull.options.qualityList.add(new Quality("sd", "540p"));
        pull.options.qualityList.add(new Quality("ld", "360p"));
        activity.current = new Page(activity, room);
        ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(activity));
        player = new Player();
        player.current = "hd";
        LiveWindowMenu.playerForTests = player;
        ShadowToast.reset();
    }

    @After public void tearDown() {
        LiveWindowMenu.playerForTests = null;
        LiveRecordChip.holdForTests(null, false);
        ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(null));
        ReflectionHelpers.setStaticField(LivePipRecord.class, "theirs", Collections.emptyList());
        ReflectionHelpers.setStaticField(LivePipRecord.class, "theirsOn", new WeakReference<>(null));
        ReflectionHelpers.setStaticField(LivePipRecord.class, "shown", LivePipRecord.HIDDEN);
        ReflectionHelpers.setStaticField(LivePipRecord.class, "shownRooms", LivePipRecord.NO_ARROWS);
        ReflectionHelpers.setStaticField(LivePipRecord.class, "shownShare", false);
        ReflectionHelpers.setStaticField(LivePipRecord.class, "shownMenu", false);
        ReflectionHelpers.setStaticField(LivePipRecord.class, "receiver", null);
        ReflectionHelpers.setStaticField(LiveControls.class, "lastQualityPick", null);
        ReflectionHelpers.setStaticField(LiveControls.class, "pickThisRun", null);
        ReflectionHelpers.setStaticField(LiveAudioOnly.class, "pickerRoom", new WeakReference<>(null));
        ReflectionHelpers.setStaticField(LiveAudioOnly.class, "audioOnlyRoom", new WeakReference<>(null));
        SettingsStatus.liveControlsEnabled = false;
        SettingsStatus.pictureInPictureEnabled = false;
        Settings.RECORD_LIVE.save(Settings.RECORD_LIVE.defaultValue);
        Settings.PICTURE_IN_PICTURE.save(Settings.PICTURE_IN_PICTURE.defaultValue);
        Settings.LIVE_WINDOW_SHARE.save(Settings.LIVE_WINDOW_SHARE.defaultValue);
        Settings.LIVE_WINDOW_SHARE_OPENS.save(Settings.LIVE_WINDOW_SHARE_OPENS.defaultValue);
        Settings.LIVE_RECORD_QUALITY.save(Settings.LIVE_RECORD_QUALITY.defaultValue);
        Settings.LIVE_AUDIO_ONLY.save(Settings.LIVE_AUDIO_ONLY.defaultValue);
    }

    @Test public void theMenuIsTheDefaultAndTakesRecordsPlaceBetweenTheArrowsBelowAndroid14() {
        assertEquals("menu", Settings.LIVE_WINDOW_SHARE_OPENS.defaultValue);
        List<Object> actions = tiktoks();
        LivePipRecord.addTo(actions);
        assertEquals(List.of("Previous LIVE", "Hushfeed menu", "Next LIVE"), titles(actions));
        assertTrue(((RemoteAction) actions.get(1)).isEnabled());

        // A recording's Stop keeps its place, as it does with the share sheet.
        assertEquals(List.of(LivePipRecord.SLOT_PREVIOUS, LivePipRecord.SLOT_RECORD, LivePipRecord.SLOT_NEXT),
                LivePipRecord.layout(1, LivePipRecord.STOP, 3, new LivePipRecord.Rooms(true, true, true), true,
                        LivePipRecord.sheetRecords(LivePipRecord.STOP)));
    }

    @Test public void pressingTheButtonOpensTheMenuInATaskOfItsOwnAndTheRoomStays() throws Exception {
        List<Object> actions = tiktoks();
        LivePipRecord.addTo(actions);
        PendingIntent button = ((RemoteAction) actions.get(1)).getActionIntent();
        assertTrue(LivePipRecord.fromTheButton(Shadows.shadowOf(button).getSavedIntent()));

        button.send();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        Intent opened = Shadows.shadowOf((Application) RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull("the button opened nothing", opened);
        assertEquals(LiveWindowMenuActivity.class.getName(), opened.getComponent().getClassName());
        assertTrue("its own task, so the window stays", (opened.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertEquals(List.of(), activity.pager.asked);
    }

    @Test public void theShareSheetChoiceStillOpensTheSheet() {
        Settings.LIVE_WINDOW_SHARE_OPENS.save(LivePipRecord.OPENS_SHEET);
        Settings.RECORD_LIVE.save(false);
        List<Object> actions = tiktoks();
        LivePipRecord.addTo(actions);
        assertEquals(List.of("Previous LIVE", "Share", "Next LIVE"), titles(actions));
        LivePipRecord.onShare();
        Intent opened = Shadows.shadowOf((Application) RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertEquals(Intent.ACTION_CHOOSER, opened.getAction());
    }

    @Test public void switchingTheChoiceReachesAnOpenWindow() {
        Settings.LIVE_WINDOW_SHARE_OPENS.save(LivePipRecord.OPENS_SHEET);
        Settings.RECORD_LIVE.save(false);
        LivePipRecord.addTo(tiktoks());
        Settings.LIVE_WINDOW_SHARE_OPENS.save("menu");
        LivePipRecord.update(activity);
        assertEquals(1, activity.sent);
        List<RemoteAction> sent = ReflectionHelpers.callInstanceMethod(activity.last, "getActions");
        assertEquals(List.of("Previous LIVE", "Hushfeed menu", "Next LIVE"), titles(new ArrayList<>(sent)));
    }

    @Test public void theButtonWithNoRoomInTheWindowSaysToReopenTheLive() {
        activity.current = null;
        LivePipRecord.addTo(tiktoks());
        LivePipRecord.onShare();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNull(Shadows.shadowOf((Application) RuntimeEnvironment.getApplication()).getNextStartedActivity());
        assertEquals("No LIVE found. Reopen the LIVE.", ShadowToast.getTextOfLatestToast());
    }

    @Test public void theRowsAreTheStreamQualitiesThenRecordCopyShareAndTheRecordingQualities() {
        assertEquals(List.of("# Stream quality", "Original", "720p *", "360p", "Record",
                        "Copy username @some.host", "Share", "# Recording quality", "Same as the room *", "Highest",
                        "Lowest", "Original", "1080p", "720p", "540p", "360p"),
                names(LiveWindowMenu.rows(room, LivePipRecord.RECORD, true, "hd")));

        // Audio only comes last while its switch is on and the stream has it.
        Settings.LIVE_AUDIO_ONLY.save(true);
        Settings.LIVE_RECORD_QUALITY.save("sd");
        List<String> rows = names(LiveWindowMenu.rows(room, LivePipRecord.STOP, true, "ao"));
        assertEquals(List.of("# Stream quality", "Original", "720p", "360p", "Audio only *", "Stop"),
                rows.subList(0, 6));
        assertTrue(rows.contains("540p *"));
    }

    @Test public void withoutAPlayerOrAStreamRecordingTheMenuKeepsWhatStillWorks() {
        assertEquals(List.of("Copy username @some.host", "Share"),
                names(LiveWindowMenu.rows(room, LivePipRecord.HIDDEN, false, null)));
        List<LiveWindowMenu.Row> saving = LiveWindowMenu.rows(room, LivePipRecord.SAVING, false, null);
        assertEquals("Saving the recording", saving.get(0).label);
        assertFalse("a recording being saved can't be pressed", saving.get(0).enabled);
        assertEquals(List.of(), LiveWindowMenu.rows(null, LivePipRecord.RECORD, true, "hd"));
    }

    @Test public void aRoomWhoseListCantBeReadOffersItsStreamsKeys() {
        room.streamUrl.liveCoreSDKData.pullData.options = null;
        assertEquals(List.of("# Stream quality", "Original", "720p *", "360p"),
                names(LiveWindowMenu.rows(room, LivePipRecord.HIDDEN, true, "hd")).subList(0, 4));
    }

    @Test public void aQualityTapSwitchesThePlayersStreamAndCountsAsAPick() {
        Context app = RuntimeEnvironment.getApplication();
        LiveWindowMenu.act(app, room, row(LiveWindowMenu.QUALITY, "ld"));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of("ld"), player.switched);
        assertEquals("ld", LiveControls.lastQualityPick());
        assertEquals("Switched to 360p", ShadowToast.getTextOfLatestToast());
        assertEquals("ld", LiveWindowMenu.playing(player));
    }

    @Test public void anAudioOnlyTapIsTheWindowsRoomsOwn() {
        Settings.LIVE_AUDIO_ONLY.save(true);
        LiveWindowMenu.act(RuntimeEnvironment.getApplication(), room, row(LiveWindowMenu.QUALITY, "ao"));
        assertEquals(List.of("ao"), player.switched);
        assertTrue("a screen recording of the room should know its picture stopped", LiveAudioOnly.playing(room));
    }

    @Test public void aQualityTapWithNoPlayerSaysToReopenTheLive() {
        LiveWindowMenu.playerForTests = null;
        LiveWindowMenu.act(RuntimeEnvironment.getApplication(), room, row(LiveWindowMenu.QUALITY, "ld"));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Couldn't change the quality. Reopen the LIVE.", ShadowToast.getTextOfLatestToast());
        assertNull(LiveControls.lastQualityPick());
    }

    @Test public void aRecordingQualityTapSavesTheSetting() {
        LiveWindowMenu.act(RuntimeEnvironment.getApplication(), room, row(LiveWindowMenu.RECORD_QUALITY, "hd"));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("hd", Settings.LIVE_RECORD_QUALITY.get());
        assertEquals("Recording quality: 720p", ShadowToast.getTextOfLatestToast());
        assertEquals(List.of(), player.switched);
    }

    @Test public void copyPutsTheHostsUsernameOnTheClipboard() {
        Context app = RuntimeEnvironment.getApplication();
        LiveWindowMenu.act(app, room, row(LiveWindowMenu.COPY, "some.host"));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        ClipboardManager clipboard = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
        assertEquals("some.host", clipboard.getPrimaryClip().getItemAt(0).getText().toString());
        assertEquals("Username copied", ShadowToast.getTextOfLatestToast());
    }

    @Test public void shareOpensThePhonesSheetWithTheLiveLinkAndNoRecord() {
        LiveWindowMenu.act(RuntimeEnvironment.getApplication(), room,
                row(LiveWindowMenu.SHARE, "https://www.tiktok.com/@some.host/live"));
        Intent sheet = Shadows.shadowOf((Application) RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertEquals(Intent.ACTION_CHOOSER, sheet.getAction());
        assertTrue((sheet.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        Intent send = sheet.getParcelableExtra(Intent.EXTRA_INTENT);
        assertEquals("https://www.tiktok.com/@some.host/live", send.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test public void theMenuShowsTheWindowsRoomAndATapActsAndCloses() {
        LivePipRecord.addTo(tiktoks());
        LiveWindowMenuActivity menu = Robolectric.buildActivity(LiveWindowMenuActivity.class).setup().get();
        assertFalse(menu.isFinishing());
        assertEquals("720p *", menu.rows().get(2).toString());

        View copy = tagged(menu.getWindow().getDecorView(), LiveWindowMenu.COPY);
        assertNotNull("no Copy username row", copy);
        copy.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue("the menu stays open after a tap", menu.isFinishing());
        ClipboardManager clipboard = (ClipboardManager) RuntimeEnvironment.getApplication()
                .getSystemService(Context.CLIPBOARD_SERVICE);
        assertEquals("some.host", clipboard.getPrimaryClip().getItemAt(0).getText().toString());

        LiveWindowMenuActivity quality = Robolectric.buildActivity(LiveWindowMenuActivity.class).setup().get();
        tagged(quality.getWindow().getDecorView(), LiveWindowMenu.QUALITY).performClick();
        assertEquals("the first quality row switches the player to it", List.of("origin"), player.switched);
    }

    @Test public void theMenuWithNoLiveInTheWindowClosesAtOnce() {
        activity.current = null;
        LivePipRecord.addTo(tiktoks());
        LiveWindowMenuActivity menu = Robolectric.buildActivity(LiveWindowMenuActivity.class).setup().get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(menu.isFinishing());
        assertEquals("No LIVE found. Reopen the LIVE.", ShadowToast.getTextOfLatestToast());
    }

    private static LiveWindowMenu.Row row(int kind, String value) {
        String label = kind == LiveWindowMenu.QUALITY ? LiveWindowMenu.label(value, null) : value;
        if (kind == LiveWindowMenu.QUALITY && "ld".equals(value)) label = "360p";
        if (kind == LiveWindowMenu.RECORD_QUALITY && "hd".equals(value)) label = "720p";
        return new LiveWindowMenu.Row(kind, label, null, value, false, true);
    }

    private static View tagged(View view, int kind) {
        Object tag = view.getTag();
        if (tag instanceof LiveWindowMenu.Row && ((LiveWindowMenu.Row) tag).kind == kind) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = tagged(group.getChildAt(i), kind);
            if (found != null) return found;
        }
        return null;
    }

    private static List<String> names(List<LiveWindowMenu.Row> rows) {
        List<String> names = new ArrayList<>();
        for (LiveWindowMenu.Row row : rows) names.add(row.toString());
        return names;
    }

    /** TikTok's own button for the window, the one it hands over before setting them. */
    private List<Object> tiktoks() {
        return new ArrayList<>(Collections.singletonList(LivePipRecord.button(activity, LivePipRecord.STOP)));
    }

    private static List<String> titles(List<Object> actions) {
        List<String> titles = new ArrayList<>();
        for (Object action : actions) titles.add(((RemoteAction) action).getTitle().toString());
        return titles;
    }
}
