/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import static app.morphe.extension.tiktok.feed.FeedCellTree.BAR_TOP;
import static app.morphe.extension.tiktok.feed.FeedCellTree.HEIGHT;
import static app.morphe.extension.tiktok.feed.FeedCellTree.STATUS;
import static app.morphe.extension.tiktok.feed.FeedCellTree.WIDTH;

import android.app.Activity;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/**
 * Videos under the bar's Only ones that fill the screen (#582), the way TikTok lays the feed out on
 * an iPhone: with See-through bottom bar on, a picture shorter than its cell isn't grown under the
 * clear tabs, it sits centered between the bars, its cover and its stickers with it. A picture as
 * tall as the cell runs on under the bar as before, TikTok's own move of it changes nothing, a cell
 * still sliding in is placed where it will settle, and off, Pause and Fit the video to the screen
 * give the picture's place back. On TikTok's own cell ({@link FeedCellTree}).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "xxhdpi")
public class OnlyFullVideosUnderBarsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** The middle of the rows between the status bar and the tab bar. */
    private static final float CLEAR = (STATUS + BAR_TOP) / 2f;

    private boolean fits;
    private ActivityController<Activity> controller;
    private FeedCellTree feed;

    @Before
    public void setUp() {
        fits = SettingsStatus.videoFitEnabled;
        FeedCellTree.resolve();
        SeeThroughBottomBar.reset();
        controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        activity.setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen);
        controller.setup().visible();
        Utils.setContext(activity);
        feed = new FeedCellTree(activity);
        feed.playFull(WIDTH, 1920);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
    }

    @After
    public void tearDown() {
        PausedProcess.set(false);
        for (Setting<?> setting : new Setting<?>[] {Settings.SEE_THROUGH_BOTTOM_BAR,
                Settings.FEED_VIDEOS_UNDER_BAR, Settings.SEE_THROUGH_STATUS_BAR, Settings.FLOATING_BOTTOM_BAR,
                Settings.FIT_VIDEO_TO_SCREEN}) setting.resetToDefault();
        feed.settle();
        boolean back = feed.asTikTokHasIt();
        SettingsStatus.videoFitEnabled = fits;
        SeeThroughBottomBar.reset();
        FeedCellTree.forget();
        controller.pause().stop().destroy();
        assertTrue("something was left grown, padded or hidden", back);
    }

    private void assertBetweenTheBars(String what) {
        assertEquals(what + ": grown under the bar", 1f, feed.surface.getScaleY(), 0f);
        assertEquals(what + ": the cover was grown", 1f, feed.cover.getScaleY(), 0f);
        assertEquals(what + ": not centered between the bars", CLEAR, feed.middle(feed.surface), 1f);
        assertEquals(what + ": the cover stayed behind", CLEAR, feed.middle(feed.cover), 1f);
        assertEquals(what + ": the stickers stayed behind", CLEAR, feed.middle(feed.sticker), 1f);
    }

    @Test
    public void aShortPictureSitsBetweenTheBarsAndATallOneStillRunsUnder() {
        // Off: the 9:16 picture grows to cover the cell, under the bar, as it always has.
        feed.settle();
        assertTrue("the fill without the switch changed", feed.drawnBottom() >= HEIGHT);

        Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
        feed.settle();
        assertBetweenTheBars("9:16");
        feed.settle();
        assertBetweenTheBars("a second time");

        // The next video in the same cell fills the screen: it runs on under the bar.
        feed.playFull(1240, 2205);
        feed.settle();
        assertTrue("a tall picture stopped at the bar", feed.drawnBottom() >= HEIGHT);
        assertEquals("a tall picture kept the short one's room", HEIGHT, feed.space.getBottom());

        // And a short one again.
        feed.playFull(WIDTH, 1920);
        feed.settle();
        assertBetweenTheBars("9:16 again");

        Settings.FEED_VIDEOS_UNDER_BAR.save("all");
        feed.settle();
        assertTrue("off didn't fill again", feed.drawnBottom() >= HEIGHT);
    }

    /**
     * TikTok moves most 9:16 pictures to the top of their space, by half the rows left over, and
     * does that over a solid bar too (S22, 48.3.3: 70.5 px, at 75 to 1995). With the switch on such
     * a picture was 69 px lower than over the solid bar, where nothing should change (#793).
     */
    @Test
    public void aPictureTikTokMovedKeepsThePlaceItHasOverASolidBar() {
        float edge = (BAR_TOP - STATUS - 1920) / 2f;
        for (float moved : new float[] {-edge, -20f, 0f, 30f, edge}) {
            Settings.FEED_VIDEOS_UNDER_BAR.save("all");
            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            feed.surface.setTranslationY(moved);
            feed.settle();
            float solid = feed.middle(feed.surface);
            assertEquals("not where TikTok has it", CLEAR + moved, solid, 1f);

            Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            feed.settle();
            assertEquals("moved " + moved, solid, feed.middle(feed.surface), 1f);
            assertEquals("grown", 1f, feed.surface.getScaleY(), 0f);
            assertEquals("TikTok's own move is gone", moved, feed.surface.getTranslationY(), 0f);
        }
        feed.surface.setTranslationY(0f);
    }

    /**
     * Under the gesture bar as well TikTok reckons with a taller space and moves the picture
     * further, 91.5 px for 70.5 on the S22, and it still sits at the top of what's left.
     */
    @Test
    public void aPictureMovedForATallerPageKeepsItsPlaceToo() {
        Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
        feed.surface.setTranslationY(-(BAR_TOP - STATUS - 1920) / 2f - 21f);
        feed.settle();
        assertEquals("not at the top of its space", STATUS, feed.drawnTop(), 1.5f);
        feed.surface.setTranslationY(0f);
    }

    /** A cell sliding in from below is placed where it will settle, so its picture doesn't drift up as it comes. */
    @Test
    public void aCellStillSlidingInGetsThePlaceItSettlesWith() {
        Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
        feed.settle();
        assertBetweenTheBars("settled");
        feed.cell.setTranslationY(900f);
        feed.settle();
        assertEquals("a sliding cell got another place", CLEAR + 900f, feed.middle(feed.surface), 1f);
        feed.cell.setTranslationY(0f);
        // A pager that scrolls its cells rather than moving them.
        feed.pager.scrollTo(0, -600);
        feed.settle();
        assertEquals("a scrolled pager's cell got another place", CLEAR + 600f, feed.middle(feed.surface), 1f);
        feed.pager.scrollTo(0, 0);
    }

    @Test
    public void pauseAndFitTheVideoGiveThePlaceBack() {
        Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
        feed.settle();
        assertBetweenTheBars("on");
        PausedProcess.set(true);
        feed.settle();
        assertTrue("Pause left the cell changed", feed.asTikTokHasIt());
        PausedProcess.set(false);
        feed.settle();
        assertBetweenTheBars("back on");

        // Fit the video to the screen shows the picture whole. This one's top is over the tabs at
        // the top already, so it goes no further up (#771).
        SettingsStatus.videoFitEnabled = true;
        Settings.FIT_VIDEO_TO_SCREEN.save(true);
        feed.settle();
        assertEquals("it went up under the tabs", (STATUS + HEIGHT) / 2f, feed.middle(feed.surface), 1f);
    }

    /** With See-through status bar on too, the picture keeps clear of the clock as well. */
    @Test
    public void aClearStatusBarIsKeptClearToo() {
        Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
        Settings.SEE_THROUGH_STATUS_BAR.save(true);
        feed.settle();
        assertBetweenTheBars("both clear");
        // Too tall for the rows between the bars: as near as fits, inside its cell.
        feed.playFull(WIDTH, 2100);
        feed.settle();
        float middle = feed.middle(feed.surface);
        assertTrue("it left the rows under the clock: " + feed.drawnTop(), feed.drawnTop() >= STATUS);
        assertTrue("it's no nearer than its cell's middle: " + middle, middle < (STATUS + HEIGHT) / 2f - 40f);
        assertEquals("its stickers stayed behind", middle, feed.middle(feed.sticker), 1f);
    }

    /**
     * None go under (#793): the bar's background still goes clear, but the strip under the pager
     * stays and no picture is grown, so a video that fills the screen stops at the bar's top like
     * a short one, where a solid bar has it. All goes back to running it on under the bar.
     */
    @Test
    public void noneGoUnderClearsOnlyTheBarAndMovesNoVideo() {
        Settings.FEED_VIDEOS_UNDER_BAR.save("none");
        feed.playFull(1240, 2205);
        feed.settle();
        assertTrue("the bar's background wasn't cleared: " + feed.bar.getBackground(),
                feed.bar.getBackground() instanceof android.graphics.drawable.ColorDrawable
                        && ((android.graphics.drawable.ColorDrawable) feed.bar.getBackground()).getColor()
                        == android.graphics.Color.TRANSPARENT);
        assertEquals("the strip under the pager went", android.view.View.VISIBLE, feed.strip.getVisibility());
        assertEquals("the cell ran on under the bar", BAR_TOP, feed.space.getBottom());
        assertEquals("the tall picture was grown", 1f, feed.surface.getScaleY(), 0f);
        assertEquals("the tall picture moved", CLEAR, feed.middle(feed.surface), 1f);

        feed.playFull(WIDTH, 1920);
        feed.settle();
        assertBetweenTheBars("a short one");

        Settings.FEED_VIDEOS_UNDER_BAR.save("all");
        feed.settle();
        assertTrue("all didn't fill again", feed.drawnBottom() >= HEIGHT);
    }

    /** Floating bottom bar's pill stands above the bar, and a picture that fits over it does. */
    @Test
    public void aFloatingPillIsKeptClear() {
        Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
        Settings.FLOATING_BOTTOM_BAR.save(true);
        feed.playFull(WIDTH, 1800);
        feed.settle();
        int rise = SeeThroughBottomBar.riseOver(feed.bar);
        assertTrue("no pill over the bar", rise > 0);
        assertTrue("under the pill: " + feed.drawnBottom(), feed.drawnBottom() <= BAR_TOP - rise + 1f);
        assertEquals("not centered over it", (STATUS + BAR_TOP - rise) / 2f, feed.middle(feed.surface), 1f);
    }
}
