/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.ghostmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.bytedance.android.livesdkapi.session.EnterRoomConfig;

import java.util.HashMap;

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

    @Test public void aHiddenRoomOpensFromTheInboxWithoutTikToksPlayerHandover() {
        on();
        assertEquals(0, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, "request"), 1));
        assertTrue(HookStatus.missing().isEmpty());
    }

    @Test public void theInboxKeepsItsHandoverWithTheSwitchOffOrGhostModeOff() {
        Settings.GHOST_MODE.save(true);
        assertEquals("Watch LIVEs unseen off", 1, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, null), 1));
        on();
        SettingsStatus.ghostModeEnabled = false;
        assertEquals("Ghost mode not in this build", 1, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, null), 1));
        assertEquals("nothing asked, nothing changed", 0, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, null), 0));
    }

    @Test public void aRoomTheEyeWasTappedInKeepsTheHandover() {
        on();
        LiveUnseen.reveal(null, String.valueOf(ROOM), outcome -> { });
        assertTrue(LiveUnseen.revealed(String.valueOf(ROOM)));
        assertEquals(1, LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, null), 1));
    }

    @Test public void aRoomWithNoReadableIdIsHiddenAndOpensWithoutTheHandover() {
        on();
        assertEquals(0, LiveUnseenInbox.handover(new EnterRoomConfig(), 1));
        assertEquals(0, LiveUnseenInbox.handover(null, 1));
    }

    @Test public void theDiagnosticsSayWhatTheRoomCameWithAndNeverItsId() {
        on();
        LiveUnseenInbox.handover(inboxConfig(STREAM, ROOM, "disk_cache"), 1);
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
