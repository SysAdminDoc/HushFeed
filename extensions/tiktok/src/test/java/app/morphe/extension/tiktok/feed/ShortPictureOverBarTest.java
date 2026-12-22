/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.SurfaceTexture;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceControl;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.download.PlayerLayers;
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
 * See-through bottom bar and a picture too short to be grown under it (#771): square, 4:3 and 4:5
 * videos sat lower by half the bar's height, since the bar's strip under the feed went to a page
 * whose layout centers the picture. Laid out as TikTok does it on the S22, a 2181 px frame whose
 * last 150 px are the strip, so the place a picture has to keep is read off the page with the
 * switch off.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "xxhdpi")
public class ShortPictureOverBarTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int CELL_ID = 0x7f0a0311, PLAYER_ID = 0x7f0a6f5e, COVER_ID = 0x7f0a606c;
    private static final int BAR_ID = 0x7f0a0c32, STRIP_ID = 0x7f0a0c33, PAGER_ID = 0x7f0a0c34;
    private static final int WIDTH = 1080, HEIGHT = 2181, BAR = 150;
    /** 1:1, 4:3 on its side, 4:5 and 16:9 on its side, at the width of the screen. */
    private static final int[] SHORT = {1080, 810, 1350, 608};

    private boolean fits;
    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout root;
    private FrameLayout cell;
    private FrameLayout player;
    private SurfaceView surface;
    private View cover;
    private View bar;

    @Before
    public void setUp() {
        fits = SettingsStatus.videoFitEnabled;
        VideoOverlayHider.resolveForTests("view_rootview", CELL_ID);
        VideoOverlayHider.resolveForTests("player_view", PLAYER_ID);
        VideoOverlayHider.resolveForTests("cover", COVER_ID);
        VideoOverlayHider.resolveForTests("viewpager_container", PAGER_ID);
        VideoOverlayHider.resolveForTests("48.3.3:q7i", BAR_ID);
        VideoOverlayHider.resolveForTests("48.3.3:ee8", STRIP_ID);
        SeeThroughBottomBar.reset();
        controller = Robolectric.buildActivity(Activity.class);
        activity = controller.get();
        // From the very top of the window, as the feed is.
        activity.setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen);
        controller.setup().visible();
        Utils.setContext(activity);
        root = new FrameLayout(activity);
        LinearLayout column = new LinearLayout(activity);
        column.setId(PAGER_ID);
        column.setOrientation(LinearLayout.VERTICAL);
        cell = new FrameLayout(activity);
        cell.setId(CELL_ID);
        player = new FrameLayout(activity);
        player.setId(PLAYER_ID);
        cell.addView(player);
        cover = new View(activity);
        cover.setId(COVER_ID);
        cell.addView(cover);
        column.addView(cell, new LinearLayout.LayoutParams(WIDTH, 0, 1f));
        View strip = new View(activity);
        strip.setId(STRIP_ID);
        column.addView(strip, new LinearLayout.LayoutParams(WIDTH, BAR));
        root.addView(column, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        bar = new FrameLayout(activity);
        bar.setId(BAR_ID);
        root.addView(bar, new FrameLayout.LayoutParams(WIDTH, BAR, Gravity.BOTTOM));
        activity.setContentView(root, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        play(new SurfaceView(activity), WIDTH, 1080);
        assertEquals(0f, SeeThroughBottomBar.topInWindow(root), 0f);
    }

    @After
    public void tearDown() {
        PausedProcess.set(false);
        for (var setting : new app.morphe.extension.shared.settings.Setting<?>[] {Settings.SEE_THROUGH_BOTTOM_BAR,
                Settings.SEE_THROUGH_STATUS_BAR, Settings.FIT_VIDEO_TO_SCREEN, Settings.FIT_BELOW_TOP_TABS,
                Settings.ONLY_FULL_VIDEOS_UNDER_BARS, Settings.FLOATING_BOTTOM_BAR}) setting.resetToDefault();
        settle();
        // Only this test's own views: the list of grown views is shared by every test in the process.
        boolean left = false;
        for (View view : new View[] {surface, cover, player}) {
            left |= view.getScaleX() != 1f || view.getScaleY() != 1f
                    || SeeThroughStatusBar.ownTranslation(view) != view.getTranslationY();
        }
        SettingsStatus.videoFitEnabled = fits;
        SeeThroughBottomBar.reset();
        for (String name : new String[] {"view_rootview", "player_view", "cover", "viewpager_container",
                "48.3.3:q7i", "48.3.3:ee8"}) VideoOverlayHider.resolveForTests(name, 0);
        controller.pause().stop().destroy();
        assertFalse("a view was left grown or moved", left);
    }

    /** TikTok sizes the video's view to the picture and centers it in the player. */
    private void play(SurfaceView video, int width, int height) {
        if (surface != null) player.removeView(surface);
        surface = video;
        player.addView(surface, new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
        layOut();
    }

    private void size(int width, int height) {
        surface.setLayoutParams(new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
        layOut();
    }

    private void layOut() {
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, HEIGHT);
    }

    /** The pass runs on each layout in the app; here by hand, until what it asked for is laid out. */
    private void settle() {
        for (int i = 0; i < 3; i++) {
            VideoOverlayHider.applyTo(activity);
            layOut();
        }
    }

    /** Where the picture's middle is drawn in the frame. */
    private float middle() {
        assertEquals(1f, surface.getScaleY(), 0f);
        return SeeThroughBottomBar.topInWindow(surface) - SeeThroughBottomBar.topInWindow(root) + surface.getHeight() / 2f;
    }

    @Test
    public void aShortPictureKeepsThePlaceItHasOverASolidBar() {
        for (int height : SHORT) {
            size(WIDTH, height);
            settle();
            float solid = middle();
            assertEquals("the page isn't laid out as TikTok's", (HEIGHT - BAR) / 2f, solid, 1f);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            settle();
            assertEquals("the video doesn't run on under the bar", HEIGHT, player.getHeight());
            assertEquals(height + " px tall, lower than over a solid bar", solid, middle(), 1f);
            assertEquals("its cover stayed behind", surface.getTranslationY(), cover.getTranslationY(), 0f);
            assertEquals(1f, cover.getScaleY(), 0f);

            // Neither another pass nor the check before each frame moves it on.
            float at = surface.getTranslationY();
            settle();
            surface.getViewTreeObserver().dispatchOnPreDraw();
            assertEquals(at, surface.getTranslationY(), 0f);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            settle();
            assertEquals("off left it moved", 0f, surface.getTranslationY(), 0f);
            assertEquals(0f, cover.getTranslationY(), 0f);
            assertEquals(solid, middle(), 1f);
        }
    }

    @Test
    public void aFullPictureStillCoversTheSpaceUnderTheBar() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        size(WIDTH, 810);
        settle();
        assertTrue(surface.getTranslationY() < 0f);
        // The next video in the same cell is 9:16.
        size(WIDTH, 1920);
        settle();
        assertEquals("it kept the short one's place", 0f, surface.getTranslationY(), 0f);
        assertEquals(0f, cover.getTranslationY(), 0f);
        assertTrue("it isn't grown to the bottom", surface.getHeight() * surface.getScaleY() >= HEIGHT);
        size(WIDTH, 810);
        settle();
        assertEquals((HEIGHT - BAR) / 2f, middle(), 1f);
    }

    /** TikTok's own offset, for a picture it keeps clear of the caption, stays under ours. */
    @Test
    public void tikToksOwnOffsetIsKept() {
        surface.setTranslationY(-60f);
        settle();
        float solid = middle();
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        settle();
        assertEquals(solid, middle(), 1f);
        // TikTok writes a new one as the next video's first frame is drawn.
        surface.setTranslationY(20f);
        surface.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(solid + 80f, middle(), 1f);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
        settle();
        assertEquals("off took TikTok's own offset away", 20f, surface.getTranslationY(), 0f);
    }

    /** Clear display hides the tabs, and TikTok leaves the picture where it was. */
    @Test
    public void aHiddenBarLeavesThePictureAlone() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        settle();
        float at = middle();
        assertEquals((HEIGHT - BAR) / 2f, at, 1f);
        bar.setVisibility(View.INVISIBLE);
        settle();
        assertEquals("the picture dropped as the bar went", at, middle(), 0f);
        bar.setVisibility(View.VISIBLE);
        settle();
        assertEquals(at, middle(), 0f);
    }

    /** The pill floats over the video. Only its place on the screen is new, so the picture stays. */
    @Test
    public void aFloatingBarLeavesThePictureAlone() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.FLOATING_BOTTOM_BAR.save(true);
        settle();
        assertEquals((HEIGHT - BAR) / 2f, middle(), 1f);
    }

    @Test
    public void pauseGivesThePictureBack() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        settle();
        assertTrue(surface.getTranslationY() < 0f);
        PausedProcess.set(true);
        settle();
        assertEquals(0f, surface.getTranslationY(), 0f);
        assertEquals(0f, cover.getTranslationY(), 0f);
    }

    /**
     * Fit the video to the screen shows every picture whole. A short one goes back up as well, and
     * a tall one no further than the tabs at the top, 82 dp down: under them already, it stays.
     */
    @Test
    public void fitTheVideoGoesUpOnlyAsFarAsTheTopTabs() {
        SettingsStatus.videoFitEnabled = true;
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.FIT_VIDEO_TO_SCREEN.save(true);
        settle();
        assertEquals((HEIGHT - BAR) / 2f, middle(), 1f);

        size(WIDTH, 1920);
        settle();
        assertEquals("a tall picture went up under the tabs", 0f, surface.getTranslationY(), 0f);

        int tabs = 82 * 3;
        int tall = HEIGHT - 2 * tabs - 40;
        size(WIDTH, tall);
        settle();
        assertEquals("not right under the tabs", tabs, middle() - tall / 2f, 1f);
    }

    /** A landscape video in a view as tall as the screen, with TikTok's player leaving the bars inside it. */
    @Test
    @Config(sdk = 33)
    public void aWidePictureInAFullViewIsMeasuredByItsLayer() {
        SurfaceControl parent = new SurfaceControl.Builder().setName("feed").build();
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface layer = new Surface(texture);
        try {
            play(new SurfaceView(activity) {
                @Override public SurfaceControl getSurfaceControl() { return parent; }
            }, WIDTH, ViewGroup.LayoutParams.MATCH_PARENT);
            PlayerLayers.shown(layer, parent, 1920, 1080);
            settle();
            float solid = middle();
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            settle();
            assertEquals(HEIGHT, surface.getHeight());
            assertEquals("its picture sits lower than over a solid bar", solid, middle(), 1f);
        } finally {
            PlayerLayers.detached(layer);
            layer.release();
            texture.release();
            parent.release();
        }
    }
}
