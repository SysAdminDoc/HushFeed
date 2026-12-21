/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.ghostmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.bytedance.android.livesdkapi.depend.model.live.Room;
import com.bytedance.android.livesdkapi.session.EnterRoomConfig;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A LIVE opened from the Inbox's LIVE row while Watch LIVEs unseen is on (#620). TikTok's player
 * handover from the Inbox is turned down for a room Ghost mode hides, so the Inbox opens it the
 * way a profile does, and the diagnostics say what the room came with, without its id.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class LiveUnseenInboxTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private static final long ROOM = 7571234567890123456L;
    private static final String STREAM = "{\"data\":{\"origin\":{\"main\":{\"flv\":\"https://pull.example/stage/stream.flv\"}}}}";

    private boolean installed;
    private boolean previousDebug;
    private String previousFilters;

    @Before public void setUp() {
        installed = SettingsStatus.ghostModeEnabled;
        previousDebug = BaseSettings.DEBUG.get();
        previousFilters = BaseSettings.DEBUG_LOG_FILTERS.get();
        BaseSettings.DEBUG.save(true);
        BaseSettings.DEBUG_LOG_FILTERS.save("all");
        SettingsStatus.ghostModeEnabled = true;
        Settings.GHOST_MODE.save(false);
        Settings.GHOST_HIDE_LIVE_VIEWS.save(false);
        LiveUnseen.resetForTests();
        HookStatus.clear();
        LogBufferManager.clearLogBuffer();
    }

    @After public void tearDown() {
        SettingsStatus.ghostModeEnabled = installed;
        Settings.GHOST_MODE.save(false);
        Settings.GHOST_HIDE_LIVE_VIEWS.save(false);
        LiveUnseen.resetForTests();
        HookStatus.clear();
        LogBufferManager.clearLogBuffer();
        BaseSettings.DEBUG_LOG_FILTERS.save(previousFilters);
        BaseSettings.DEBUG.save(previousDebug);
    }

    private static void on() {
        Settings.GHOST_MODE.save(true);
        Settings.GHOST_HIDE_LIVE_VIEWS.save(true);
    }

    /** What the Inbox builds from its row: the room, and the row's stream when it had one. */
    private static EnterRoomConfig inboxConfig(String stream, long streamRoom, String source) {
        EnterRoomConfig config = new EnterRoomConfig();
        config.mRoomsData.roomId = ROOM;
        config.mStreamData.pullStreamData = stream;
        config.mStreamData.streamRoomId = streamRoom;
        if (source != null) {
            config.mLogData.logMap = new HashMap<>();
            config.mLogData.logMap.put(LiveUnseenInbox.ROW_SOURCE, source);
        }
        return config;
    }

    private static final class Profile extends com.ss.android.ugc.aweme.profile.model.User {
        long roomId = ROOM;
        Number followerCount = 235;
        String signature = "On stage";
    }

    private static final class Notice {
        final Profile user = new Profile();
        final Room roomInfo = new Room();

        Notice() {
            user.uid = "412";
            user.nickname = "Inbox Host";
            user.uniqueId = "inbox.host";
            user.avatarThumb = new Object() {
                final List<String> urlList = Arrays.asList("http://images.example/no", "https://images.example/host");
            };
            roomInfo.idStr = String.valueOf(ROOM);
            roomInfo.ownerUserId = 412;
        }
    }

    @Test public void theTappedInboxHostIsAvailableWithoutEnteringAndIsForgottenOnExit() {
        on();
        EnterRoomConfig config = inboxConfig(STREAM, ROOM, "request");
        config.mRoomsData.userId = "412";
        Notice notice = new Notice();
        LiveUnseenTest.RoomPage page = new LiveUnseenTest.RoomPage(null, String.valueOf(ROOM));
        assertEquals(0, LiveUnseenInbox.handover(config, 0, notice));
        notice.user.nickname = "Recycled";
        LiveUnseenRoomBar.Host host = LiveUnseenRoomBar.host(page.room, page);
        assertNotNull(host);
        assertEquals("Inbox Host", host.name);
        assertEquals(235, host.followers);
        assertEquals("On stage", host.bio);
        assertEquals("inbox.host", LiveUnseenRoomBar.knownUsername(page.room));
        assertEquals("https://images.example/host", host.picture);
        assertFalse(LogBufferManager.buildExportText().contains("Inbox Host"));

        LiveUnseen.endVisit(page);
        assertNull(LiveUnseenRoomBar.host(page.room, page));
        assertNull(LiveUnseenRoomBar.knownUsername(page.room));
    }

    @Test public void unreadableOptionalProfileDoesNotAllowPlayerHandover() {
        on();
        EnterRoomConfig config = inboxConfig(STREAM, ROOM, "request");
        config.mRoomsData.userId = "412";
        Notice notice = new Notice();
        notice.user.followerCount = new Number() {
            @Override public double doubleValue() { return 0; }
            @Override public float floatValue() { return 0; }
            @Override public int intValue() { return 0; }
            @Override public long longValue() { throw new IllegalStateException(); }
        };
        assertEquals(0, LiveUnseenInbox.handover(config, 1, notice));
        assertNull(LiveUnseenRoomBar.knownUsername(notice.roomInfo));
    }

    @Test public void aLiveOwnerReplacesTheEarlierNoticeInTheMenuToo() {
        on();
        EnterRoomConfig config = inboxConfig(STREAM, ROOM, "request");
        config.mRoomsData.userId = "412";
        Notice notice = new Notice();
        assertEquals(0, LiveUnseenInbox.handover(config, 1, notice));
        Room room = notice.roomInfo;
        com.bytedance.android.live.base.model.user.User owner =
                new com.bytedance.android.live.base.model.user.User(412, "Updated host");
        owner.username = "updated.host";
        room.owner = owner;
        assertEquals("updated.host", LiveUnseenRoomBar.host(room, null).handle);
        assertEquals("updated.host", LiveUnseenRoomBar.knownUsername(room));
    }

    @Test public void aPageThatLostItsRoomOnExitDropsTheInboxFallback() {
        on();
        EnterRoomConfig config = inboxConfig(STREAM, ROOM, "request");
        config.mRoomsData.userId = "412";
        Notice notice = new Notice();
        assertEquals(0, LiveUnseenInbox.handover(config, 1, notice));
        assertEquals("inbox.host", LiveUnseenRoomBar.knownUsername(notice.roomInfo));
        LiveUnseen.endVisit(new LiveUnseenTest.RoomPage(null, null));
        assertNull(LiveUnseenRoomBar.knownUsername(notice.roomInfo));
    }

    @Test public void aDifferentRoomOrOwnerNeverInheritsAnInboxHost() {
        on();
        EnterRoomConfig config = inboxConfig(STREAM, ROOM, "request");
        config.mRoomsData.userId = "412";
        Notice notice = new Notice();
        Room room = new Room();
        room.idStr = String.valueOf(ROOM);

        assertEquals(0, LiveUnseenInbox.handover(config, 1, notice));
        room.ownerUserId = 413;
        assertNull(LiveUnseenRoomBar.host(room, null));
        room.ownerUserId = 412;
        room.idStr = String.valueOf(ROOM + 1);
        assertNull(LiveUnseenRoomBar.host(room, null));
        room.idStr = String.valueOf(ROOM);

        notice.user.roomId++;
        LiveUnseenInbox.handover(config, 1, notice);
        assertNull(LiveUnseenRoomBar.host(room, null));
        notice.user.roomId = ROOM;
        notice.roomInfo.ownerUserId++;
        LiveUnseenInbox.handover(config, 1, notice);
        assertNull(LiveUnseenRoomBar.host(room, null));
        notice.roomInfo.ownerUserId = 412;
        notice.roomInfo.idStr = String.valueOf(ROOM - 1);
        LiveUnseenInbox.handover(config, 1, notice);
        assertNull(LiveUnseenRoomBar.host(room, null));
        notice.roomInfo.idStr = String.valueOf(ROOM);
        config.mRoomsData.userId = "413";
        LiveUnseenInbox.handover(config, 1, notice);
        assertNull(LiveUnseenRoomBar.host(room, null));
    }

    @Test public void aHiddenRoomOpensFromTheInboxWithoutTikToksPlayerHandover() {
        on();
        assertEquals(0, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, "request"), 1, null));
        assertTrue(HookStatus.missing().isEmpty());
    }

    @Test public void theInboxKeepsItsHandoverWithTheSwitchOffOrGhostModeOff() {
        Settings.GHOST_MODE.save(true);
        assertEquals("Watch LIVEs unseen off", 1, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, null), 1, null));
        on();
        SettingsStatus.ghostModeEnabled = false;
        assertEquals("Ghost mode not in this build", 1, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, null), 1, null));
        assertEquals("nothing asked, nothing changed", 0, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, null), 0, null));
    }

    @Test public void aRoomTheEyeWasTappedInKeepsTheHandover() {
        on();
        LiveUnseen.reveal(null, String.valueOf(ROOM), outcome -> { });
        assertTrue(LiveUnseen.revealed(String.valueOf(ROOM)));
        assertEquals(1, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, null), 1, null));
    }

    @Test public void aRoomWithNoReadableIdIsHiddenAndOpensWithoutTheHandover() {
        on();
        assertEquals(0, LiveUnseenInbox.handover(new EnterRoomConfig(), 1, null));
        assertEquals(0, LiveUnseenInbox.handover(null, 1, null));
    }

    @Test public void theDiagnosticsSayWhatTheRoomCameWithAndNeverItsId() {
        on();
        LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, "disk_cache"), 1, null);
        String report = LogBufferManager.buildExportText();
        assertTrue(report, report.contains("Ghost mode opened a LIVE from the Inbox the way a profile opens it"
                + " (TikTok's player handover was asked for). The room came with its own stream,"
                + " and the Inbox had its row from the phone's cache."));
        assertFalse("the room id left the phone: " + report, report.contains(String.valueOf(ROOM)));
        assertFalse("the stream address left the phone: " + report, report.contains("pull.example"));
    }

    @Test public void theStreamLineTellsANoStreamRowFromAnotherRoomsStream() {
        EnterRoomConfig none = inboxConfig(null, 0, null);
        assertEquals("no stream", LiveUnseenInbox.streamOf(none, String.valueOf(ROOM)));
        none.mStreamData.pullStreamData = "";
        assertEquals("no stream", LiveUnseenInbox.streamOf(none, String.valueOf(ROOM)));

        EnterRoomConfig byUrl = inboxConfig(null, ROOM, null);
        byUrl.mStreamData.pullStreamUrl = "https://pull.example/stage/stream.flv";
        assertEquals("its own stream", LiveUnseenInbox.streamOf(byUrl, String.valueOf(ROOM)));

        assertEquals("another room's stream",
                LiveUnseenInbox.streamOf(inboxConfig(STREAM, ROOM - 1, null), String.valueOf(ROOM)));
        assertEquals("a stream for no named room",
                LiveUnseenInbox.streamOf(inboxConfig(STREAM, 0, null), String.valueOf(ROOM)));
    }

    @Test public void theRowSourceIsPutInOurOwnWords() {
        assertEquals("a preload", LiveUnseenInbox.sourceOf(inboxConfig(STREAM, ROOM, "preload")));
        assertEquals("the phone's cache", LiveUnseenInbox.sourceOf(inboxConfig(STREAM, ROOM, "disk_cache")));
        assertEquals("a fresh request", LiveUnseenInbox.sourceOf(inboxConfig(STREAM, ROOM, "request")));
        assertEquals("an unknown source", LiveUnseenInbox.sourceOf(inboxConfig(STREAM, ROOM, "something new")));
        assertEquals("an unknown source", LiveUnseenInbox.sourceOf(inboxConfig(STREAM, ROOM, null)));
    }
}
