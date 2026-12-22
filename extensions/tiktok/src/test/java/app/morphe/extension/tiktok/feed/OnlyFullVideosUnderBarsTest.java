package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Only videos that fill the screen go under the bars (#582), the way TikTok lays the feed out on
 * an iPhone: with See-through bottom bar on, a picture shorter than its cell isn't grown under the
 * clear tabs, it sits centered between the bars, its cover with it. A picture as tall as the cell
 * runs on under the bar as before, a move TikTok makes itself is kept under the lift, a cell still
 * sliding in is placed where it will settle, and off, Pause and Fit the video to the screen give
 * TikTok's place back.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OnlyFullVideosUnderBarsTest {
    private static final int CELL_ID = 0x7f0a0311;
    private static final int PLAYER_ID = 0x7f0a6f5e;
    private static final int COVER_ID = 0x7f0a606c;
    private static final int BAR_ID = 0x7f0a0c32;
    /** The S22's player and tab bar: a 2181 px cell with the 150 px bar over its bottom. */
    private static final int CELL_HEIGHT = 2181;
    private static final int BAR_HEIGHT = 150;
    private static final int BAR_TOP = CELL_HEIGHT - BAR_HEIGHT;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        VideoOverlayHider.resolveForTests("view_rootview", CELL_ID);
        VideoOverlayHider.resolveForTests("player_view", PLAYER_ID);
        VideoOverlayHider.resolveForTests("cover", COVER_ID);
        VideoOverlayHider.resolveForTests("48.3.3:q7i", BAR_ID);
        SeeThroughBottomBar.reset();
    }

    @After
    public void tearDown() {
        Settings.SEE_THROUGH_BOTTOM_BAR.resetToDefault();
        Settings.ONLY_FULL_VIDEOS_UNDER_BARS.resetToDefault();
        Settings.SEE_THROUGH_STATUS_BAR.resetToDefault();
        Settings.FIT_VIDEO_TO_SCREEN.resetToDefault();
        SettingsStatus.videoFitEnabled = false;
        PausedProcess.set(false);
        SeeThroughBottomBar.reset();
        VideoOverlayHider.resolveForTests("view_rootview", 0);
        VideoOverlayHider.resolveForTests("player_view", 0);
        VideoOverlayHider.resolveForTests("cover", 0);
        VideoOverlayHider.resolveForTests("48.3.3:q7i", 0);
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    /** The main feed: the pager, one cell with the player and the cover beside it, and the tabs over the cell's bottom. */
    private static final class Feed {
        final FrameLayout root;
        final FrameLayout pager;
        final FrameLayout cell;
        final FrameLayout player;
        final SurfaceView surface;
        final View cover;
        final View bar;

        Feed(Activity activity) {
            root = new FrameLayout(activity);
            pager = new FrameLayout(activity);
            cell = new FrameLayout(activity);
            cell.setId(CELL_ID);
            player = new FrameLayout(activity);
            player.setId(PLAYER_ID);
            surface = new SurfaceView(activity);
            player.addView(surface, new FrameLayout.LayoutParams(1107, 1968, Gravity.CENTER));
            cell.addView(player, new FrameLayout.LayoutParams(1080, CELL_HEIGHT));
            cover = new View(activity);
            cover.setId(COVER_ID);
            cell.addView(cover, new FrameLayout.LayoutParams(1080, CELL_HEIGHT));
            pager.addView(cell, new FrameLayout.LayoutParams(1080, CELL_HEIGHT));
            root.addView(pager, new FrameLayout.LayoutParams(1080, CELL_HEIGHT));
            bar = new FrameLayout(activity);
            bar.setId(BAR_ID);
            root.addView(bar, new FrameLayout.LayoutParams(1080, BAR_HEIGHT, Gravity.BOTTOM));
            activity.setContentView(root);
            layOut();
        }

        /** TikTok sizes the surface to the picture and centers it in the player. */
        void showPicture(int width, int height) {
            surface.setLayoutParams(new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
            layOut();
        }

        void layOut() {
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(CELL_HEIGHT, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, CELL_HEIGHT);
        }

        /** Where the picture's top is drawn in the cell. */
        float pictureTop() {
            return surface.getTop() + surface.getTranslationY();
        }

        float pictureBottom() {
            return pictureTop() + surface.getHeight();
        }
    }

    private static Activity started(org.robolectric.android.controller.ActivityController<Activity> controller) {
        Activity activity = controller.get();
        Utils.setContext(activity);
        return activity;
    }

    /**
     * Both switches off and one more pass, which hands every view back to TikTok. The fill's
     * bookkeeping is process-wide, so a test that ended with a view still lifted would show up as
     * a leftover in the next one.
     */
    private static void allOff(Activity activity) {
        Settings.ONLY_FULL_VIDEOS_UNDER_BARS.save(false);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
        VideoOverlayHider.applyTo(activity);
        assertFalse("a view was left grown or lifted", SeeThroughStatusBar.anyFilled());
    }

    @Test
    public void aShortPictureSitsBetweenTheBarsAndATallOneStillRunsUnder() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = started(controller);
            Feed feed = new Feed(activity);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            assertEquals("the bar isn't over the cell's bottom", BAR_TOP, feed.bar.getTop());

            // Off: the 9:16 picture grows to cover the cell, under the bar, as it always has.
            VideoOverlayHider.applyTo(activity);
            assertTrue("the fill without the switch changed", feed.surface.getScaleY() > 1f);
            assertEquals(0f, feed.surface.getTranslationY(), 0f);

            Settings.ONLY_FULL_VIDEOS_UNDER_BARS.save(true);
            VideoOverlayHider.applyTo(activity);
            assertEquals("a short picture was grown under the bar", 1f, feed.surface.getScaleY(), 0f);
            assertTrue("the picture still reaches under the bar: bottom " + feed.pictureBottom(),
                    feed.pictureBottom() <= BAR_TOP);
            float above = feed.pictureTop();
            float below = BAR_TOP - feed.pictureBottom();
            assertEquals("the picture isn't centered between the bars", above, below, 1f);
            assertEquals("the cover stayed behind", feed.surface.getTranslationY(), feed.cover.getTranslationY(), 0f);
            assertEquals("the cover was grown", 1f, feed.cover.getScaleY(), 0f);
            float lifted = feed.surface.getTranslationY();

            VideoOverlayHider.applyTo(activity);
            assertEquals("a second pass moved it again", lifted, feed.surface.getTranslationY(), 0f);

            // The next video in the same cell fills the screen: it runs on under the bar.
            feed.showPicture(1240, 2205);
            VideoOverlayHider.applyTo(activity);
            assertEquals("a tall picture kept the short one's lift", 0f, feed.surface.getTranslationY(), 0f);
            assertEquals(0f, feed.cover.getTranslationY(), 0f);
            assertTrue("a tall picture stopped at the bar", feed.pictureBottom() >= CELL_HEIGHT);

            // And a short one again.
            feed.showPicture(1107, 1968);
            VideoOverlayHider.applyTo(activity);
            assertEquals(lifted, feed.surface.getTranslationY(), 0f);

            Settings.ONLY_FULL_VIDEOS_UNDER_BARS.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals("off didn't put the picture back", 0f, feed.surface.getTranslationY(), 0f);
            assertEquals("off didn't put the cover back", 0f, feed.cover.getTranslationY(), 0f);
            assertTrue("off didn't fill again", feed.surface.getScaleY() > 1f);
            allOff(activity);
        }
    }

    /**
     * TikTok places a surface with its own translation too (47.6.3 lifts it 70.5 px). The lift
     * goes on top of TikTok's, a new one TikTok writes is kept, and off leaves TikTok's own.
     */
    @Test
    public void tikToksOwnMoveIsKeptUnderTheLift() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = started(controller);
            Feed feed = new Feed(activity);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            Settings.ONLY_FULL_VIDEOS_UNDER_BARS.save(true);
            feed.surface.setTranslationY(-70.5f);

            VideoOverlayHider.applyTo(activity);
            assertTrue("the picture still reaches under the bar", feed.pictureBottom() <= BAR_TOP);
            assertEquals(feed.pictureTop(), BAR_TOP - feed.pictureBottom(), 1f);

            // TikTok puts the surface back in the middle as the next video starts.
            feed.surface.setTranslationY(0f);
            VideoOverlayHider.applyTo(activity);
            assertTrue("TikTok's new place lost the lift", feed.pictureBottom() <= BAR_TOP);
            assertEquals(feed.pictureTop(), BAR_TOP - feed.pictureBottom(), 1f);

            feed.surface.setTranslationY(-70.5f);
            VideoOverlayHider.applyTo(activity);
            Settings.ONLY_FULL_VIDEOS_UNDER_BARS.save(false);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals("off took TikTok's own move away", -70.5f, feed.surface.getTranslationY(), 0f);
            assertFalse(SeeThroughStatusBar.anyFilled());
        }
    }

    /** A cell sliding in from below is placed where it will settle, so its picture doesn't drift up as it comes. */
    @Test
    public void aCellStillSlidingInGetsTheLiftItSettlesWith() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = started(controller);
            Feed feed = new Feed(activity);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            Settings.ONLY_FULL_VIDEOS_UNDER_BARS.save(true);
            VideoOverlayHider.applyTo(activity);
            float settled = feed.surface.getTranslationY();
            assertTrue(settled < 0f);

            feed.cell.setTranslationY(900f);
            VideoOverlayHider.applyTo(activity);
            assertEquals("a sliding cell got another lift", settled, feed.surface.getTranslationY(), 0f);

            // A pager that scrolls its cells rather than moving them.
            feed.cell.setTranslationY(0f);
            feed.pager.scrollTo(0, -600);
            VideoOverlayHider.applyTo(activity);
            assertEquals("a scrolled pager's cell got another lift", settled, feed.surface.getTranslationY(), 0f);
            allOff(activity);
            assertEquals(0f, feed.surface.getTranslationY(), 0f);
        }
    }

    @Test
    @Config(sdk = 28, qualifiers = "xxhdpi")
    public void pauseAndFitTheVideoGiveTikToksPlaceBack() {
        try (var controller = Robolectric.buildActivity(Activity.class)) {
            // From the top of the window at the S22's density, so its tabs end 246 px down.
            controller.get().setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen);
            Activity activity = started(controller.setup().visible());
            Feed feed = new Feed(activity);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            Settings.ONLY_FULL_VIDEOS_UNDER_BARS.save(true);
            VideoOverlayHider.applyTo(activity);
            assertTrue(feed.surface.getTranslationY() < 0f);

            PausedProcess.set(true);
            VideoOverlayHider.applyTo(activity);
            assertEquals("Pause kept the lift", 0f, feed.surface.getTranslationY(), 0f);
            assertEquals(0f, feed.cover.getTranslationY(), 0f);
            PausedProcess.set(false);
            VideoOverlayHider.applyTo(activity);
            assertTrue(feed.surface.getTranslationY() < 0f);

            // Fit the video to the screen shows the picture whole where TikTok put it. This one
            // starts 106 px down, so the tabs are over it already and it goes no further up (#771).
            SettingsStatus.videoFitEnabled = true;
            Settings.FIT_VIDEO_TO_SCREEN.save(true);
            VideoOverlayHider.applyTo(activity);
            assertEquals("Fit the video kept the lift", 0f, feed.surface.getTranslationY(), 0f);
            allOff(activity);
        }
    }

    /**
     * With See-through status bar on too, the picture keeps clear of the clock as well: it's
     * centered in the rows between the status bar's bottom and the tabs' top.
     */
    @Test
    public void aClearStatusBarIsKeptClearToo() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = started(controller);
            Feed feed = new Feed(activity);
            float cellTop = SeeThroughBottomBar.topInWindow(feed.cell);
            float barTop = SeeThroughBottomBar.topInWindow(feed.bar);
            float statusBottom = cellTop + 160f;
            // 1871 rows between the bars, so a 1700 px picture fits with room on both sides.
            feed.showPicture(1107, 1700);

            SeeThroughStatusBar.barsOver(feed.root, barTop, 0f, CELL_ID);
            SeeThroughStatusBar.keepClearOfBars(feed.root, statusBottom, barTop);
            SeeThroughStatusBar.fill(feed.player, true, COVER_ID);
            assertEquals(1f, feed.surface.getScaleY(), 0f);
            float above = feed.pictureTop() - 160f;
            float below = BAR_TOP - feed.pictureBottom();
            assertTrue("the picture went under the status bar", above >= 0f);
            assertTrue("the picture went under the tabs", below >= 0f);
            assertEquals("the picture isn't centered between the bars", above, below, 1f);

            // Too tall for the rows between the bars: as near as fits, inside its cell.
            feed.showPicture(1107, 2100);
            SeeThroughStatusBar.fill(feed.player, true, COVER_ID);
            assertTrue("the picture left its cell", feed.pictureTop() >= 0f && feed.pictureBottom() <= CELL_HEIGHT);
            assertEquals("not centered on the rows between the bars",
                    (160f + BAR_TOP) / 2f, (feed.pictureTop() + feed.pictureBottom()) / 2f, 1f);

            SeeThroughStatusBar.noBarsOver(feed.root);
            SeeThroughStatusBar.fill(feed.player, false, COVER_ID);
            assertEquals(0f, feed.surface.getTranslationY(), 0f);
            assertFalse(SeeThroughStatusBar.anyFilled());
        }
    }
}
