package app.morphe.extension.tiktok.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.media.MediaFormat;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.download.AdvancedDownloadsTest;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.PlaybackPreferenceCategory;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

/** Decode videos at low priority: which decoders it reaches, and where the switch lives. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DecoderPriorityTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void patched() {
        SettingsStatus.decoderPriorityEnabled = true;
        DecoderPriority.resetForTests();
    }

    @After public void tearDown() {
        SettingsStatus.decoderPriorityEnabled = false;
        Settings.LOW_PRIORITY_DECODE.resetToDefault();
        DecoderPriority.resetForTests();
    }

    private static MediaFormat realTimeVideo() {
        MediaFormat video = MediaFormat.createVideoFormat("video/hevc", 1080, 1920);
        video.setInteger(MediaFormat.KEY_PRIORITY, 0);
        return video;
    }

    @Test public void onlyVideoDecodersLoseRealTimePriorityAndOnlyWhileEnabled() {
        assertFalse(Settings.LOW_PRIORITY_DECODE.get());
        assertTrue("a decoder kept from before keeps its priority", Settings.LOW_PRIORITY_DECODE.rebootApp);
        MediaFormat video = realTimeVideo();
        DecoderPriority.setDecoderPriority(video);
        assertEquals(0, video.getInteger(MediaFormat.KEY_PRIORITY));

        Settings.LOW_PRIORITY_DECODE.save(true);
        ShadowLog.clear();
        DecoderPriority.setDecoderPriority(video);
        DecoderPriority.setDecoderPriority(video);
        assertEquals(1, video.getInteger(MediaFormat.KEY_PRIORITY));
        assertEquals("one line per format, not per video", 1, ShadowLog.getLogs().stream()
                .filter(line -> "Asked for a video/hevc decoder at low priority".equals(line.msg)).count());

        MediaFormat unset = MediaFormat.createVideoFormat("video/avc", 1080, 1920);
        DecoderPriority.setDecoderPriority(unset);
        assertEquals("TikTok can leave the key out", 1, unset.getInteger(MediaFormat.KEY_PRIORITY));

        MediaFormat sound = MediaFormat.createAudioFormat("audio/mp4a-latm", 44100, 2);
        DecoderPriority.setDecoderPriority(sound);
        assertFalse(sound.containsKey(MediaFormat.KEY_PRIORITY));
    }

    @Test public void aSavedSwitchDoesNothingWithoutItsPatch() {
        Settings.LOW_PRIORITY_DECODE.save(true);
        SettingsStatus.decoderPriorityEnabled = false;
        MediaFormat video = realTimeVideo();
        DecoderPriority.setDecoderPriority(video);
        assertEquals(0, video.getInteger(MediaFormat.KEY_PRIORITY));
    }

    @Test public void theSwitchIsOnThePlaybackPageOnlyWhenPatched() {
        try (var controller = Robolectric.buildActivity(AdvancedDownloadsTest.TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);

            SettingsStatus.decoderPriorityEnabled = false;
            var without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new PlaybackPreferenceCategory(activity, without);
            assertNull(without.findPreference("low_priority_decode"));

            SettingsStatus.decoderPriorityEnabled = true;
            assertTrue(PlaybackPreferenceCategory.isAvailable());
            var with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new PlaybackPreferenceCategory(activity, with);
            assertNotNull(with.findPreference("low_priority_decode"));
        }
    }
}
