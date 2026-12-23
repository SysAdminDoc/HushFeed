/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.ExtensionPreferenceCategory;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The encoder settings, quality commands and bitrate ranges of a LIVE you broadcast (issue #778). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BroadcastQualityTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class TestActivity extends PreferenceActivity {
        @Override public void onCreate(android.os.Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    /** What the server sends for a 720p LIVE, with a neighbor of the part the switch reads. */
    private static final String START = "{\"PushBase\":{\"width\":720,\"height\":1280,\"fps\":25,"
            + "\"defaultBitrate\":2500000,\"minBitrate\":800000,\"maxBitrate\":4000000,\"vCodec\":\"bytevc1\"},"
            + "\"AudioBase\":{\"sample\":44100}}";

    @Before public void setUp() {
        BroadcastQuality.resetForTests();
        Settings.KEEP_LIVE_QUALITY_UP.save(true);
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        Settings.KEEP_LIVE_QUALITY_UP.resetToDefault();
        BroadcastQuality.resetForTests();
    }

    /** A command's values, which TikTok's engine puts in the map as text or numbers. */
    private static Map<String, Object> picture(Object width, Object height, Object fps) {
        Map<String, Object> values = new HashMap<>();
        values.put("width", width);
        values.put("height", height);
        values.put("fps", fps);
        values.put("reason", "network");
        return values;
    }

    @Test public void offTikTokKeepsItsOwnValues() {
        assertEquals(Boolean.FALSE, Settings.KEEP_LIVE_QUALITY_UP.defaultValue);
        Settings.KEEP_LIVE_QUALITY_UP.save(false);
        assertStock();
    }

    @Test public void pausedTikTokKeepsItsOwnValuesWithTheSwitchOn() {
        PausedProcess.set(true);
        assertStock();
    }

    private static void assertStock() {
        assertSame(START, BroadcastQuality.settings(START));
        assertFalse(BroadcastQuality.lowers("updateFPSAndResolution", picture(360, 640, 15)));
        int[] range = {2500000, 800000, 4000000};
        BroadcastQuality.hold(range);
        assertArrayEquals(new int[] {2500000, 800000, 4000000}, range);
    }

    @Test public void theBitrateNeverGoesBelowTheOneTheLiveStartsAt() throws JSONException {
        JSONObject all = new JSONObject(BroadcastQuality.settings(START));
        JSONObject push = all.getJSONObject("PushBase");
        assertEquals(2500000, push.getInt("minBitrate"));
        assertEquals("the start stays", 2500000, push.getInt("defaultBitrate"));
        assertEquals("it can still climb", 4000000, push.getInt("maxBitrate"));
        assertEquals(720, push.getInt("width"));
        assertEquals("bytevc1", push.getString("vCodec"));
        assertEquals(44100, all.getJSONObject("AudioBase").getInt("sample"));
    }

    @Test public void aRangeTikTokMakesLaterKeepsTheStartAsItsLowest() {
        int[] range = {1800000, 500000, 3000000};
        BroadcastQuality.hold(range);
        assertArrayEquals(new int[] {1800000, 1800000, 3000000}, range);
        BroadcastQuality.hold(range);
        assertArrayEquals("a second pass changes nothing", new int[] {1800000, 1800000, 3000000}, range);
    }

    /** A guest joining gets a range of TikTok's own, which can start under what the LIVE did. */
    @Test public void aLaterRangeNeverGoesUnderWhatTheLiveStartedWith() {
        BroadcastQuality.settings(START);
        int[] range = {1800000, 500000, 3000000};
        BroadcastQuality.hold(range);
        assertArrayEquals(new int[] {2500000, 2500000, 3000000}, range);
        int[] low = {1200000, 400000, 2000000};
        BroadcastQuality.hold(low);
        assertArrayEquals("past TikTok's highest", new int[] {2000000, 2000000, 2000000}, low);
    }

    /** The newer engine hands over the numbers, with the camera's size when that changes too. */
    @Test public void theNewerEnginesPictureIsHeldToTheSameStart() {
        BroadcastQuality.settings(START);
        assertTrue("smaller", BroadcastQuality.lowers(540, 960, 25, 0, 0));
        assertTrue("fewer frames", BroadcastQuality.lowers(720, 1280, 15, 0, 0));
        assertTrue("a smaller camera picture blown up", BroadcastQuality.lowers(720, 1280, 25, 540, 960));
        assertFalse("the same", BroadcastQuality.lowers(720, 1280, 25, 0, 0));
        assertFalse("better", BroadcastQuality.lowers(1080, 1920, 30, 1080, 1920));
        Map<String, Object> camera = picture(720, 1280, 25);
        camera.put("cap_width", 540);
        camera.put("cap_height", 960);
        assertTrue("the older engine's camera size", BroadcastQuality.lowers("updateFPSAndResolution", camera));
        Settings.KEEP_LIVE_QUALITY_UP.save(false);
        assertFalse("off", BroadcastQuality.lowers(360, 640, 10, 0, 0));
        Settings.KEEP_LIVE_QUALITY_UP.save(true);
        PausedProcess.set(true);
        assertFalse("paused", BroadcastQuality.lowers(360, 640, 10, 0, 0));
    }

    @Test public void theLowestNeverPassesTheHighest() throws JSONException {
        String text = "{\"PushBase\":{\"defaultBitrate\":5000000,\"minBitrate\":800000,\"maxBitrate\":4000000}}";
        assertEquals(4000000, new JSONObject(BroadcastQuality.settings(text)).getJSONObject("PushBase").getInt("minBitrate"));
        int[] range = {5000000, 800000, 4000000};
        BroadcastQuality.hold(range);
        assertEquals(4000000, range[1]);
    }

    @Test public void aSmallerPictureOrFewerFramesIsTurnedDown() {
        BroadcastQuality.settings(START);
        for (String command : new String[] {
                "updateFPSAndResolution", "updateGameFPSAndResolution", "updateDualDeviceFPSAndResolution"}) {
            assertTrue(command, BroadcastQuality.lowers(command, picture(540, 960, 25)));
            assertTrue(command, BroadcastQuality.lowers(command, picture("540", "960", "25")));
            assertTrue(command + ", fewer frames", BroadcastQuality.lowers(command, picture(720, 1280, 15)));
            assertTrue(command + ", bigger with fewer frames", BroadcastQuality.lowers(command, picture(1080, 1920, 15)));
        }
    }

    /** Stands in for TikTok's SimulcastConfig, by the fields the layout is read from. */
    public static final class Layout {
        public int captureWidth;
        public int captureHeight;
        public int defaultIndex;
        public List<Stream> streamConfigs = new ArrayList<>();
    }

    /** Stands in for its StreamConfig. */
    public static final class Stream {
        public int encodeWidth;
        public int encodeHeight;
        public int fps;

        Stream(int width, int height, int fps) {
            encodeWidth = width;
            encodeHeight = height;
            this.fps = fps;
        }
    }

    private static Layout layout(int defaultIndex, Stream... streams) {
        Layout layout = new Layout();
        layout.defaultIndex = defaultIndex;
        layout.streamConfigs.addAll(Arrays.asList(streams));
        return layout;
    }

    private static Map<String, Object> simulcast(int width, int height, int fps, int sentWidth, int sentHeight, int sentFps) {
        // The names of the size and frame rate the encoder may send at most are the plain ones.
        Map<String, Object> values = picture(sentWidth, sentHeight, sentFps);
        values.put("res_effect_width", width);
        values.put("res_effect_height", height);
        values.put("effect_fps", fps);
        return values;
    }

    /**
     * With guests, updateSimulcast says how big the picture is and the most the encoder may send of
     * it. TikTok's RTC engine sends the biggest stream no larger than that, so the second lowers
     * the picture with the first one unchanged.
     */
    @Test public void aGuestCommandThatShrinksWhatIsSentIsTurnedDown() {
        BroadcastQuality.settings(START);
        BroadcastQuality.guestStreams(layout(0, new Stream(720, 1280, 25), new Stream(360, 640, 15)));
        assertFalse("the same", BroadcastQuality.lowers("updateSimulcast", simulcast(720, 1280, 25, 720, 1280, 25)));
        assertTrue("less sent", BroadcastQuality.lowers("updateSimulcast", simulcast(720, 1280, 25, 360, 640, 15)));
        assertTrue("fewer frames sent", BroadcastQuality.lowersSimulcast(720, 1280, 25, 720, 1280, 15));
        assertTrue("a smaller picture", BroadcastQuality.lowersSimulcast(540, 960, 25, 720, 1280, 25));
        assertTrue("fewer frames", BroadcastQuality.lowersSimulcast(720, 1280, 15, 720, 1280, 25));
        assertFalse("nothing said about sending", BroadcastQuality.lowersSimulcast(720, 1280, 25, 0, 0, 0));
        Settings.KEEP_LIVE_QUALITY_UP.save(false);
        assertFalse("off", BroadcastQuality.lowersSimulcast(720, 1280, 25, 360, 640, 15));
    }

    /** A layout with guests starts smaller than the LIVE did, and TikTok's way up from there still runs. */
    @Test public void aGuestCommandThatRaisesASmallLayoutRuns() {
        BroadcastQuality.settings(START);
        BroadcastQuality.guestStreams(layout(1, new Stream(540, 960, 25), new Stream(360, 640, 15)));
        assertFalse("up to the biggest stream", BroadcastQuality.lowersSimulcast(720, 1280, 25, 540, 960, 25));
        assertTrue("and not back down", BroadcastQuality.lowersSimulcast(720, 1280, 25, 360, 640, 15));

        // Another guest makes another layout, which counts from its own start.
        BroadcastQuality.guestStreams(layout(0, new Stream(360, 640, 15)));
        assertFalse(BroadcastQuality.lowersSimulcast(720, 1280, 25, 360, 640, 15));
    }

    @Test public void aLayoutWithASmallerCameraHoldsThePictureToThat() {
        BroadcastQuality.settings(START);
        Layout layout = layout(7, new Stream(540, 960, 25));
        layout.captureWidth = 960;
        layout.captureHeight = 540;
        BroadcastQuality.guestStreams(layout);
        assertFalse(BroadcastQuality.lowersSimulcast(540, 960, 25, 540, 960, 25));
        assertTrue(BroadcastQuality.lowersSimulcast(360, 640, 25, 540, 960, 25));
    }

    /** The other kind of LIVE with guests, where a layout and a command both set the picture in one place. */
    @Test public void theOtherGuestCommandIsHeldToWhatTheLayoutSet() {
        BroadcastQuality.settings(START);
        BroadcastQuality.guestPicture(540, 960, 25);
        String command = "updateLinkMicPerformanceParams";
        Map<String, Object> values = picture(0, 0, 25);
        values.put("effect_width", 540);
        values.put("effect_height", "960");
        values.put("encode_width", 540);
        values.put("encode_height", 960);
        assertFalse("the same", BroadcastQuality.lowers(command, values));
        values.put("encode_width", 360);
        values.put("encode_height", 640);
        assertTrue("less sent", BroadcastQuality.lowers(command, values));
        assertTrue("a smaller picture", BroadcastQuality.lowersLinkMic(360, 640, 25, 540, 960, 25));
        assertTrue("fewer frames", BroadcastQuality.lowersLinkMic(540, 960, 15, 540, 960, 15));

        assertFalse("bigger", BroadcastQuality.lowersLinkMic(720, 1280, 25, 540, 960, 25));
        BroadcastQuality.guestPicture(720, 1280, 25);
        assertFalse("the same again", BroadcastQuality.lowersLinkMic(720, 1280, 25, 540, 960, 25));
        assertTrue("and not back down", BroadcastQuality.lowersLinkMic(540, 960, 25, 540, 960, 25));

        BroadcastQuality.guestPicture(360, 640, 15);
        assertFalse("a new layout", BroadcastQuality.lowersLinkMic(360, 640, 15, 360, 640, 15));
    }

    /** Turned on in the middle of a LIVE there may be no start, and a guest command still counts from what's sent. */
    @Test public void guestCommandsThatRanWithTheSwitchOffAreWhatTheNextIsHeldTo() {
        Settings.KEEP_LIVE_QUALITY_UP.save(false);
        BroadcastQuality.settings(START);
        BroadcastQuality.guestPicture(720, 1280, 25);
        assertFalse(BroadcastQuality.lowersLinkMic(540, 960, 25, 540, 960, 25));
        BroadcastQuality.guestPicture(540, 960, 25);
        Settings.KEEP_LIVE_QUALITY_UP.save(true);
        assertFalse("the way back up", BroadcastQuality.lowersLinkMic(720, 1280, 25, 720, 1280, 25));
        assertTrue(BroadcastQuality.lowersLinkMic(540, 960, 25, 540, 960, 25));
        for (Object unreadable : new Object[] {null, "layout", new Layout()}) {
            BroadcastQuality.guestStreams(unreadable);
            assertFalse("nothing to hold it to", BroadcastQuality.lowersSimulcast(360, 640, 15, 360, 640, 15));
        }
    }

    @Test public void aPictureAsGoodOrBetterStillGoesThrough() {
        BroadcastQuality.settings(START);
        assertFalse(BroadcastQuality.lowers("updateFPSAndResolution", picture(720, 1280, 25)));
        assertFalse("turned on its side", BroadcastQuality.lowers("updateFPSAndResolution", picture("1280", "720", "25")));
        assertFalse(BroadcastQuality.lowers("updateGameFPSAndResolution", picture(1080, 1920, 30)));
    }

    @Test public void withNoStartReadThePictureStaysAsItIs() {
        assertTrue(BroadcastQuality.lowers("updateFPSAndResolution", picture(1080, 1920, 30)));
        BroadcastQuality.settings(START);
        Settings.KEEP_LIVE_QUALITY_UP.save(false);
        // The next LIVE starts with the switch off, so its start isn't the last one's.
        BroadcastQuality.settings(START);
        Settings.KEEP_LIVE_QUALITY_UP.save(true);
        assertTrue(BroadcastQuality.lowers("updateFPSAndResolution", picture(720, 1280, 25)));
    }

    @Test public void theEnginesOtherCommandsStillRun() {
        BroadcastQuality.settings(START);
        for (String command : new String[] {"updateEncParams", "updateEffectModel", "updateDenoiseParams",
                "updateStreamHDParams", "updateLinkMicVideoParams", "showToast", "updateSubscribeSimulcast", "", null}) {
            assertFalse(command, BroadcastQuality.lowers(command, picture(360, 640, 10)));
        }
    }

    @Test public void valuesItCannotReadAreLeftAlone() {
        assertNull(BroadcastQuality.settings(null));
        for (String text : new String[] {"", "not json", "{}", "{\"PushBase\":7}",
                "{\"PushBase\":{\"defaultBitrate\":2500000}}",
                "{\"PushBase\":{\"minBitrate\":800000}}",
                "{\"PushBase\":{\"defaultBitrate\":800000,\"minBitrate\":800000,\"maxBitrate\":4000000}}"}) {
            assertSame(text, text, BroadcastQuality.settings(text));
        }
        BroadcastQuality.hold(null);
        int[] short_ = {5, 1};
        BroadcastQuality.hold(short_);
        assertArrayEquals(new int[] {5, 1}, short_);
        int[] empty = {0, 0, 0};
        BroadcastQuality.hold(empty);
        assertArrayEquals(new int[] {0, 0, 0}, empty);
        BroadcastQuality.settings(START);
        assertTrue(BroadcastQuality.lowers("updateFPSAndResolution", null));
        assertTrue(BroadcastQuality.lowers("updateFPSAndResolution", picture("wide", null, "25")));
    }

    @Test public void theSwitchIsReachable() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.broadcastQualityEnabled = true;
            PreferenceScreen screen = activity.getPreferenceManager().createPreferenceScreen(activity);
            new ExtensionPreferenceCategory(activity, screen);
            assertNotNull(screen.findPreference("keep_live_quality_up"));
        } finally {
            SettingsStatus.broadcastQualityEnabled = false;
        }
    }
}
