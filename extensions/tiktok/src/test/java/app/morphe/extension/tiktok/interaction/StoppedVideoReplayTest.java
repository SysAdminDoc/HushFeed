package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StoppedVideoReplayTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    // The two states read by the native play-or-pause toggle on a video tap.
    private static final int PLAYING = 2;
    private static final int PAUSED = 3;
    private final Object player = new Object();
    private final Aweme clip = new Aweme() {
        @Override public String getAid() { return "42"; }
    };

    @After public void reset() {
        pause(false);
        Settings.STOP_VIDEO_LOOPING.resetToDefault();
        StoppedVideoScreen.resetForTests();
    }

    @Test public void firstTapAfterCompletionResumesInsteadOfPausingAtTheEnd() {
        Settings.STOP_VIDEO_LOOPING.save(true);
        assertEquals(PLAYING, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
        StoppedVideoScreen.onPlayCompleted(player, "42");
        StoppedVideoScreen.onPlayProgress("42", 14_999, 15_000);
        assertEquals("one tap should reach video_play", PAUSED, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
        assertEquals("the next tap pauses the replay", PLAYING, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
    }

    @Test public void aNativePauseAlreadyOffersReplaySoItOnlyUsesOneTap() {
        Settings.STOP_VIDEO_LOOPING.save(true);
        StoppedVideoScreen.onPlayCompleted(player, "42");
        assertEquals(PAUSED, StoppedVideoScreen.stateForTap(player, clip, PAUSED));
        assertEquals(PLAYING, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
    }

    @Test public void theCompletionBelongsToOneControllerAndOneVideo() {
        Settings.STOP_VIDEO_LOOPING.save(true);
        StoppedVideoScreen.onPlayCompleted(player, "42");
        assertEquals(PLAYING, StoppedVideoScreen.stateForTap(new Object(), clip, PLAYING));
        assertEquals(PAUSED, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
        StoppedVideoScreen.onPlayCompleted(player, "41");
        assertEquals(PLAYING, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
    }

    @Test public void advanceAndRestartDiscardTheOldCompletion() {
        Settings.STOP_VIDEO_LOOPING.save(true);
        StoppedVideoScreen.onPlayCompleted(player, "42");
        StoppedVideoScreen.onPlayProgress("43", 0, 15_000);
        assertEquals(PLAYING, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
        StoppedVideoScreen.onPlayCompleted(player, "42");
        StoppedVideoScreen.onPlayProgress("42", 250, 15_000);
        assertEquals(PLAYING, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
    }

    @Test public void preserveTheNativeToggleWithLoopingOnAndWithHushfeedPaused() {
        Settings.STOP_VIDEO_LOOPING.save(false);
        StoppedVideoScreen.onPlayCompleted(player, "42");
        assertEquals(PLAYING, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
        Settings.STOP_VIDEO_LOOPING.save(true);
        StoppedVideoScreen.onPlayCompleted(player, "42");
        pause(true);
        assertEquals(PLAYING, StoppedVideoScreen.stateForTap(player, clip, PLAYING));
    }

    private static void pause(boolean paused) {
        ReflectionHelpers.callStaticMethod(Setting.class, "setPausedForProcess",
                ReflectionHelpers.ClassParameter.from(boolean.class, paused));
    }
}
