package app.morphe.extension.tiktok.playback;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import java.time.Duration;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class VideoCoversTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void reset() {
        Settings.DELAY_VIDEO_COVERS.resetToDefault();
    }

    @Test public void fastScrollNeverDrawsTheStillAndAReusedCoverHasItsOwnDelay() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            ImageView cover = new ImageView(activity);
            activity.setContentView(cover);
            cover.setAlpha(.75f);
            VideoCovers.onVisibility(cover);
            assertEquals(.75f, cover.getAlpha(), .001f);
            Settings.DELAY_VIDEO_COVERS.save(true);
            VideoCovers.onVisibility(cover);
            assertEquals(0f, cover.getAlpha(), .001f);
            waitFor(900);
            cover.setVisibility(View.GONE);
            VideoCovers.onVisibility(cover);
            assertEquals(.75f, cover.getAlpha(), .001f);
            cover.setVisibility(View.VISIBLE);
            VideoCovers.onVisibility(cover);
            waitFor(600);
            assertEquals("the first video showed the next cover", 0f, cover.getAlpha(), .001f);
            waitFor(900);
            assertEquals("a slow load lost its fallback", .75f, cover.getAlpha(), .001f);
            VideoCovers.onVisibility(cover);
            cover.setVisibility(View.GONE);
            VideoCovers.onVisibility(cover);
            waitFor(1500);
            assertEquals(View.GONE, cover.getVisibility());
        }
    }

    @Test public void repeatedShowEventsDoNotKeepAStalledVideoBlank() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            ImageView cover = new ImageView(activity);
            activity.setContentView(cover);
            Settings.DELAY_VIDEO_COVERS.save(true);
            VideoCovers.onVisibility(cover);
            waitFor(750);
            VideoCovers.onVisibility(cover);
            waitFor(500);
            assertEquals(1f, cover.getAlpha(), 0f);
            VideoCovers.onVisibility(cover);
            assertEquals("a stalled video lost its visible fallback", 1f, cover.getAlpha(), 0f);
        }
    }

    @Test public void detachRestoresTheFallbackAndForgetsThePreviousDeadline() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            ImageView cover = new ImageView(activity);
            cover.setAlpha(.6f);
            Settings.DELAY_VIDEO_COVERS.save(true);
            activity.setContentView(cover);
            VideoCovers.onVisibility(cover);
            assertEquals(0f, cover.getAlpha(), .001f);
            waitFor(700);
            activity.setContentView(new View(activity));
            assertEquals(.6f, cover.getAlpha(), .001f);
            activity.setContentView(cover);
            VideoCovers.onVisibility(cover);
            waitFor(700);
            assertEquals(0f, cover.getAlpha(), .001f);
            waitFor(600);
            assertEquals(.6f, cover.getAlpha(), .001f);
            activity.setContentView(new View(activity));
            activity.setContentView(cover);
            VideoCovers.onVisibility(cover);
            assertEquals(0f, cover.getAlpha(), .001f);
        }
    }

    /** #732: the next video's wait ran out below the screen, so its cover slid in with the swipe. */
    @Test public void aPageLoadedBelowTheScreenStartsItsWaitWhenItComesIntoView() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            FrameLayout pager = new FrameLayout(activity);
            ImageView cover = new ImageView(activity);
            pager.addView(cover);
            activity.setContentView(pager);
            waitFor(50);
            cover.setTranslationY(5000f);
            Settings.DELAY_VIDEO_COVERS.save(true);
            VideoCovers.onVisibility(cover);
            waitFor(5000);
            assertEquals("the cover was ready to slide in", 0f, cover.getAlpha(), 0f);
            cover.setTranslationY(0f);
            ReflectionHelpers.callInstanceMethod(cover.getViewTreeObserver(), "dispatchOnScrollChanged");
            waitFor(1000);
            assertEquals("the swipe drew the cover", 0f, cover.getAlpha(), 0f);
            waitFor(300);
            assertEquals("a slow load lost its fallback", 1f, cover.getAlpha(), 0f);
        }
    }

    /** #732: the landscape player shows the next page's cover before the page is in the window. */
    @Test public void aPageFilledBeforeItsInTheWindowStartsItsWaitOnceItIs() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            ImageView cover = new ImageView(activity);
            Settings.DELAY_VIDEO_COVERS.save(true);
            VideoCovers.onVisibility(cover);
            waitFor(5000);
            activity.setContentView(cover);
            waitFor(1000);
            assertEquals("the page came in with its cover", 0f, cover.getAlpha(), 0f);
            waitFor(300);
            assertEquals("a slow load lost its fallback", 1f, cover.getAlpha(), 0f);
        }
    }

    private static void waitFor(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }
}
