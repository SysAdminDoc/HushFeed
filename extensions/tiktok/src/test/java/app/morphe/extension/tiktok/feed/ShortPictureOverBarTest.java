/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import static app.morphe.extension.tiktok.feed.FeedCellTree.BAR_TOP;
import static app.morphe.extension.tiktok.feed.FeedCellTree.BLANK;
import static app.morphe.extension.tiktok.feed.FeedCellTree.HEIGHT;
import static app.morphe.extension.tiktok.feed.FeedCellTree.STATUS;
import static app.morphe.extension.tiktok.feed.FeedCellTree.WIDTH;

import android.app.Activity;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceControl;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.download.PlayerLayers;
import app.morphe.extension.tiktok.interaction.VideoFit;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.util.ArrayList;
import java.util.List;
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
 * See-through bottom bar and a picture too short to be grown under it (#771): square, 4:5 and wide
 * videos sat lower than over a solid bar, by half of the bar's rows and half of the blank TikTok
 * keeps under such a picture. Laid out on TikTok's own cell ({@link FeedCellTree}), so the place a
 * picture has to keep is read off the page with the switch off.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "xxhdpi")
public class ShortPictureOverBarTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** 1:1, 4:3 on its side, 4:5 and 16:9 on its side, at the width of the screen. */
    private static final int[] SHORT = {1080, 810, 1350, 608};
    /** The middle of the rows between the tabs at the top and the bar, less the blanks around them. */
    private static final float SOLID = BAR_TOP / 2f;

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
        // From the very top of the window, as the feed is.
        activity.setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen);
        controller.setup().visible();
        Utils.setContext(activity);
        feed = new FeedCellTree(activity);
        feed.playShort(WIDTH, 1080);
        assertEquals(0f, SeeThroughBottomBar.topInWindow(feed.root), 0f);
    }

    @After
    public void tearDown() {
        PausedProcess.set(false);
        for (Setting<?> setting : new Setting<?>[] {Settings.SEE_THROUGH_BOTTOM_BAR,
                Settings.SEE_THROUGH_STATUS_BAR, Settings.HIDE_STATUS_BAR, Settings.KEEP_WHOLE_PICTURE,
                Settings.FIT_VIDEO_TO_SCREEN,
                Settings.FIT_BELOW_TOP_TABS, Settings.FEED_VIDEOS_UNDER_BAR, Settings.FLOATING_BOTTOM_BAR}) setting.resetToDefault();
        feed.settle();
        boolean back = feed.asTikTokHasIt();
        SettingsStatus.videoFitEnabled = fits;
        SeeThroughBottomBar.reset();
        FeedCellTree.forget();
        controller.pause().stop().destroy();
        assertTrue("something was left grown, padded or hidden", back);
    }

    /** The picture, its still and its stickers all have their middle at {@code at}, in place and not moved there. */
    private void assertPlace(String what, float at) {
        assertEquals(what + ": the picture", at, feed.middle(feed.surface), 1f);
        assertEquals(what + ": its still", at, feed.middle(feed.cover), 1f);
        assertEquals(what + ": its stickers", at, feed.middle(feed.sticker), 1f);
        for (View view : new View[] {feed.surface, feed.cover, feed.player, feed.sticker}) {
            assertEquals(what + ": grown", 1f, view.getScaleY(), 0f);
            assertEquals(what + ": moved by a translation", 0f, view.getTranslationY(), 0f);
        }
    }

    @Test
    public void aShortPictureKeepsThePlaceItHasOverASolidBar() {
        for (int height : SHORT) {
            feed.playShort(WIDTH, height);
            feed.settle();
            assertPlace(height + " over a solid bar", SOLID);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            feed.settle();
            assertEquals("the cell doesn't run on under the bar", HEIGHT, feed.cell.getHeight());
            assertPlace(height + " over a clear bar", SOLID);

            // Neither another pass nor the check before each frame moves it on.
            feed.settle();
            feed.surface.getViewTreeObserver().dispatchOnPreDraw();
            assertPlace(height + " a pass later", SOLID);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            feed.settle();
            assertPlace(height + " with the switch off again", SOLID);
            assertTrue(height + " px: off left the cell changed", feed.asTikTokHasIt());
        }
    }

    /** The next video slides in placed by the pass itself, before any layout TikTok runs after it. */
    @Test
    public void onePassPutsItInPlaceWithNoLayoutAfterIt() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        feed.playFull(WIDTH, 1920);
        feed.settle();
        feed.playShort(WIDTH, 1080);
        VideoOverlayHider.applyTo(feed.activity);
        assertPlace("right after the pass", SOLID);
    }

    @Test
    public void theStatusBarSwitchesLeaveItInPlaceToo() {
        Setting<?>[][] ways = {{Settings.SEE_THROUGH_STATUS_BAR}, {Settings.HIDE_STATUS_BAR},
                {Settings.SEE_THROUGH_STATUS_BAR, Settings.SEE_THROUGH_BOTTOM_BAR},
                {Settings.HIDE_STATUS_BAR, Settings.SEE_THROUGH_BOTTOM_BAR}};
        for (Setting<?>[] way : ways) {
            for (Setting<?> setting : way) ((app.morphe.extension.shared.settings.BooleanSetting) setting).save(true);
            for (int height : SHORT) {
                feed.playShort(WIDTH, height);
                feed.settle();
                assertPlace(height + " with " + way[0].key + " and " + (way.length - 1) + " more", SOLID);
            }
            for (Setting<?> setting : way) setting.resetToDefault();
            feed.settle();
        }
    }

    @Test
    public void aFullPictureStillCoversTheSpaceUnderTheBar() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        feed.settle();
        assertPlace("the short one first", SOLID);
        // The next video in the same cell is 9:16.
        feed.playFull(WIDTH, 1920);
        feed.settle();
        assertTrue("it stops short of the bottom: " + feed.drawnBottom(), feed.drawnBottom() >= HEIGHT);
        assertTrue("it went up under the clock: " + feed.drawnTop(), feed.drawnTop() >= STATUS - 2);
        assertEquals("its still kept the short one's size", feed.surface.getScaleY(), feed.cover.getScaleY(), 0f);
        feed.playShort(WIDTH, 810);
        feed.settle();
        assertPlace("a short one again", SOLID);
    }

    /**
     * Keep the whole picture (#876): a 9:16 video starts at the top edge at its own size, its still
     * and stickers with it, wherever TikTok moved it, and the comments change nothing around it.
     */
    @Test
    public void aTallPictureGoesUpWholeInsteadOfGrowing() {
        Settings.KEEP_WHOLE_PICTURE.save(true);
        int tall = 1920;
        float edge = (BAR_TOP - STATUS - tall) / 2f;
        BooleanSetting[][] ways = {{Settings.SEE_THROUGH_STATUS_BAR}, {Settings.HIDE_STATUS_BAR},
                {Settings.SEE_THROUGH_STATUS_BAR, Settings.SEE_THROUGH_BOTTOM_BAR}};
        for (BooleanSetting[] way : ways) {
            for (BooleanSetting setting : way) setting.save(true);
            for (float moved : new float[] {-edge, 0f}) {
                String what = way[way.length - 1].key + ", moved " + moved;
                feed.playFull(WIDTH, tall);
                for (View view : new View[] {feed.surface, feed.cover, feed.sticker}) view.setTranslationY(moved);
                feed.settle();
                assertEquals(what + ": the top edge", 0f, feed.drawnTop(), 1f);
                assertEquals(what + ": grown", 1f, feed.surface.getScaleY(), 0f);
                assertEquals(what + ": its still", tall / 2f, feed.middle(feed.cover), 1f);
                assertEquals(what + ": its stickers", tall / 2f, feed.middle(feed.sticker), 1f);

                int space = feed.space.getHeight();
                shrink(feed.surface, 0.5f, 600f);
                feed.settle();
                assertEquals(what + ": the space under the comments", space, feed.space.getHeight());
                shrink(feed.surface, 1f, -moved);
                feed.settle();
                assertEquals(what + ": the top edge after the comments", 0f, feed.drawnTop(), 1f);
            }
            for (View view : new View[] {feed.surface, feed.cover, feed.sticker}) view.setTranslationY(0f);
            feed.playShort(WIDTH, 1080);
            feed.settle();
            assertPlace("a square one with " + way[0].key, SOLID);
            for (BooleanSetting setting : way) setting.resetToDefault();
            feed.settle();
        }
    }

    /** TikTok's own offset, for a picture it keeps clear of the caption, is TikTok's alone. */
    @Test
    public void tikToksOwnOffsetIsKept() {
        feed.surface.setTranslationY(-60f);
        feed.settle();
        float solid = feed.middle(feed.surface);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        feed.settle();
        assertEquals(solid, feed.middle(feed.surface), 1f);
        // After the comments TikTok writes back the offset it read off the view before them.
        float read = feed.surface.getTranslationY();
        feed.surface.setTranslationY(0f);
        feed.settle();
        feed.surface.setTranslationY(read);
        feed.surface.getViewTreeObserver().dispatchOnPreDraw();
        feed.settle();
        assertEquals("the move counted twice", solid, feed.middle(feed.surface), 1f);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
        feed.settle();
        assertEquals("off took TikTok's own offset away", -60f, feed.surface.getTranslationY(), 0f);
        feed.surface.setTranslationY(0f);
    }

    /**
     * A 9:16 video TikTok moved to the edge of its space, shown whole under a clear status bar. Its
     * upper blank was taken and given back on every pass, and the picture shook by half of it (#794).
     */
    @Test
    public void aFittedPictureAtTheEdgeOfItsSpaceStandsStill() {
        SettingsStatus.videoFitEnabled = true;
        Settings.FIT_VIDEO_TO_SCREEN.save(true);
        feed.playFull(WIDTH, 1920);
        float edge = (HEIGHT - FeedCellTree.BAR - STATUS - 1920) / 2f;
        Setting<?>[][] ways = {{Settings.SEE_THROUGH_STATUS_BAR}, {Settings.SEE_THROUGH_BOTTOM_BAR},
                {Settings.SEE_THROUGH_STATUS_BAR, Settings.SEE_THROUGH_BOTTOM_BAR}};
        for (Setting<?>[] way : ways) {
            for (float moved : new float[] {-edge, 0f, edge}) {
                feed.surface.setTranslationY(moved);
                feed.settle();
                float solid = feed.middle(feed.surface);
                for (Setting<?> setting : way) ((app.morphe.extension.shared.settings.BooleanSetting) setting).save(true);
                feed.settle();
                float at = feed.middle(feed.surface);
                if (way.length == 1 && way[0] == Settings.SEE_THROUGH_STATUS_BAR) {
                    assertEquals("it left the place TikTok gives it, moved " + moved, solid, at, 1f);
                }
                for (int pass = 0; pass < 5; pass++) {
                    VideoOverlayHider.applyTo(feed.activity);
                    feed.layOut();
                    assertEquals(way[0].key + ", moved " + moved + ", pass " + pass, at, feed.middle(feed.surface), 0f);
                }
                for (Setting<?> setting : way) setting.resetToDefault();
                feed.settle();
                assertEquals("off left it somewhere else", solid, feed.middle(feed.surface), 0f);
            }
        }
        feed.surface.setTranslationY(0f);
    }

    /** TikTok's step of the comments opening: the picture smaller, and moved up over the sheet. */
    private static void shrink(View picture, float scale, float up) {
        picture.setScaleX(scale);
        picture.setScaleY(scale);
        picture.setTranslationY(-up);
    }

    /** A new height for the space makes TikTok size the picture again, small and behind the comments (#791). */
    @Test
    public void theCommentsOpeningChangesNothingAroundAShortPicture() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        for (int height : SHORT) {
            feed.playShort(WIDTH, height);
            feed.settle();
            int space = feed.space.getHeight();
            for (float step : new float[] {0.98f, 0.75f, 0.5f, 0.75f, 0.98f}) {
                shrink(feed.surface, step, 1200f * (1f - step));
                feed.settle();
                assertEquals(height + " at " + step + ": the space's height", space, feed.space.getHeight());
                assertEquals(height + " at " + step + ": the scale", step, feed.surface.getScaleY(), 0f);
            }
            shrink(feed.surface, 1f, 0f);
            feed.settle();
            assertPlace(height + " with the comments closed", SOLID);
        }
    }

    /**
     * A picture that fits in the room over the sheet as it is only moves up, with no step down to
     * tell it by. The room it keeps under it held it there, so without that it dropped back down.
     */
    @Test
    public void theCommentsMovingAShortPictureUpChangesNothingAroundIt() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        GlassSheets.resetForTests();
        View sheet = new View(controller.get());
        ((ViewGroup) feed.root.getParent()).addView(sheet, 1, 1);
        GlassSheets.commentSheetCreated(sheet);
        try {
            for (int height : new int[] {608, 540}) {
                feed.playShort(WIDTH, height);
                feed.settle();
                int space = feed.space.getHeight();
                for (float up : new float[] {4f, 300f, 640f, 300f, 4f}) {
                    GlassSheets.commentShown(up * 4f);
                    shrink(feed.surface, 1f, up);
                    feed.settle();
                    assertEquals(height + " up by " + up + ": the space's height", space, feed.space.getHeight());
                    assertEquals(height + " up by " + up + ": the move", -up, feed.surface.getTranslationY(), 0f);
                }
                GlassSheets.commentShown(0f);
                shrink(feed.surface, 1f, 0f);
                feed.settle();
                assertPlace(height + " with the comments closed", SOLID);
            }
        } finally {
            ((ViewGroup) sheet.getParent()).removeView(sheet);
            GlassSheets.resetForTests();
        }
    }

    /**
     * Dragged slowly, the sheet moves the picture less than a pixel between two passes, and one
     * opened from a notification is up before the cell was ever placed.
     */
    @Test
    public void aSlowDragOrASheetThatWasThereFirstChangesNothingAroundItEither() {
        GlassSheets.resetForTests();
        View sheet = new View(controller.get());
        ((ViewGroup) feed.root.getParent()).addView(sheet, 1, 1);
        GlassSheets.commentSheetCreated(sheet);
        try {
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            feed.playShort(WIDTH, 1080);
            feed.settle();
            int space = feed.space.getHeight();
            for (int step = 1; step <= 520; step++) {
                GlassSheets.commentShown(step * 2f);
                shrink(feed.surface, 1f, step * 0.9f);
                feed.settle();
                assertEquals("up by " + step * 0.9f + ": the space's height", space, feed.space.getHeight());
            }
            GlassSheets.commentShown(0f);
            shrink(feed.surface, 1f, 0f);
            feed.settle();
            assertPlace("with the comments closed", SOLID);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            feed.settle();
            SeeThroughBottomBar.reset();
            PicturePlace.resetForTests();
            GlassSheets.commentShown(1200f);
            shrink(feed.surface, 1f, 468f);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            feed.settle();
            int first = feed.space.getHeight();
            for (float up : new float[] {400f, 300f, 200f, 100f, 300f}) {
                GlassSheets.commentShown(up * 2.5f);
                shrink(feed.surface, 1f, up);
                feed.settle();
                assertEquals("a cell the sheet was over first, up by " + up, first, feed.space.getHeight());
            }
            GlassSheets.commentShown(0f);
            shrink(feed.surface, 1f, 0f);
            feed.settle();
            assertPlace("with that sheet closed", SOLID);
        } finally {
            ((ViewGroup) sheet.getParent()).removeView(sheet);
            GlassSheets.resetForTests();
        }
    }

    /** The same for a picture grown to its cell, whose first step down is from more than 1. */
    @Test
    public void theCommentsOpeningChangesNothingAroundAGrownPicture() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        feed.playFull(WIDTH, 1920);
        feed.settle();
        float grown = feed.surface.getScaleY();
        assertTrue("it wasn't grown: " + grown, grown > 1.04f);
        int space = feed.space.getHeight();
        for (float step : new float[] {(1f + grown) / 2f, 0.9f, 0.5f, 0.9f}) {
            shrink(feed.surface, step, 1200f * (grown - step));
            feed.settle();
            assertEquals("at " + step + ": the space's height", space, feed.space.getHeight());
            assertEquals("at " + step + ": the scale", step, feed.surface.getScaleY(), 0f);
        }
        shrink(feed.surface, grown, 0f);
        feed.settle();
        assertEquals("the space with the comments closed", space, feed.space.getHeight());
        assertTrue("it stops short of the bottom: " + feed.drawnBottom(), feed.drawnBottom() >= HEIGHT);
    }

    /** Clear display hides the tabs, and TikTok leaves the picture where it was. */
    @Test
    public void aHiddenBarLeavesThePictureAlone() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        feed.settle();
        assertPlace("before", SOLID);
        feed.bar.setVisibility(View.INVISIBLE);
        feed.settle();
        assertPlace("with the tabs hidden", SOLID);
        feed.bar.setVisibility(View.VISIBLE);
        feed.settle();
        assertPlace("with the tabs back", SOLID);
    }

    /** The pill floats over the video. Only its place on the screen is new, so the picture stays. */
    @Test
    public void aFloatingBarLeavesThePictureAlone() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.FLOATING_BOTTOM_BAR.save(true);
        feed.settle();
        assertPlace("under a floating bar", SOLID);
    }

    @Test
    public void pauseGivesTheCellBack() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        feed.settle();
        PausedProcess.set(true);
        feed.settle();
        assertPlace("paused", SOLID);
        assertTrue("Pause left the cell changed", feed.asTikTokHasIt());
    }

    /** A cell sliding in from below is laid out for where it will settle, so its picture doesn't drift as it comes. */
    @Test
    public void aCellStillSlidingInIsPlacedForWhereItSettles() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        feed.settle();
        int settled = feed.column.getPaddingBottom();
        assertEquals(HEIGHT - BAR_TOP, settled);
        feed.cell.setTranslationY(900f);
        feed.settle();
        assertEquals("a sliding cell got another place", settled, feed.column.getPaddingBottom());
        feed.cell.setTranslationY(0f);
    }

    /**
     * Fit the video to the screen shows every picture whole. A short one keeps its place, and a
     * tall one goes up no further than the tabs at the top, 82 dp down.
     */
    @Test
    public void fitTheVideoGoesUpOnlyAsFarAsTheTopTabs() {
        SettingsStatus.videoFitEnabled = true;
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.FIT_VIDEO_TO_SCREEN.save(true);
        feed.settle();
        assertPlace("a square one", SOLID);

        // As tall as the rows under the status bar leave: the tabs are over it already.
        int whole = 1920;
        feed.playFull(WIDTH, whole);
        feed.settle();
        float lowest = (STATUS + HEIGHT) / 2f;
        assertEquals("a tall picture went up under the tabs", lowest, feed.middle(feed.surface), 1f);

        int tabs = 82 * 3;
        int tall = 1750;
        feed.playFull(WIDTH, tall);
        feed.settle();
        assertEquals("not right under the tabs", tabs, feed.middle(feed.surface) - tall / 2f, 1f);
        assertEquals("its stickers stayed behind", feed.middle(feed.surface), feed.middle(feed.sticker), 1f);
    }

    /**
     * Blend, Stretch and Keep the middle grow a video only into a space near its own shape. A
     * nearly square one under both see-through bars is too far from the whole cell's shape and
     * near enough to the space between its blanks: the blanks were taken and given back on every
     * pass, and the video changed size each time (#821).
     */
    @Test
    public void aVideoGrownOnlyBetweenItsBlanksKeepsOneSize() {
        SettingsStatus.videoFitEnabled = true;
        Settings.SEE_THROUGH_STATUS_BAR.save(true);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.BLEND_VIDEO_TO_SCREEN.save(true);
        int tall = 1120;
        try {
            feed.playShort(WIDTH, tall);
            feed.settle();
            bind(WIDTH, tall);
            settleFitted();
            int height = feed.surface.getHeight();
            int space = feed.space.getHeight();
            assertTrue("it wasn't grown between its blanks: " + height, height > tall);
            for (int pass = 0; pass < 4; pass++) {
                settleFitted();
                assertEquals("pass " + pass + ": its blank", View.INVISIBLE, feed.top.getVisibility());
                assertEquals("pass " + pass + ": the space", space, feed.space.getHeight());
                assertEquals("pass " + pass + ": the video", height, feed.surface.getHeight());
            }
        } finally {
            Settings.BLEND_VIDEO_TO_SCREEN.resetToDefault();
            bind(WIDTH, tall);
        }
    }

    private static void forgetKeepMiddle() throws Exception {
        java.lang.reflect.Method reset = Class.forName("app.morphe.extension.tiktok.interaction.KeepMiddle")
                .getDeclaredMethod("resetForTests");
        reset.setAccessible(true);
        reset.invoke(null);
    }

    /**
     * A 3:4 video on a 720 by 1608 phone with both see-through bars, Only shorter ones stay, a 44 dp
     * bar and Keep the middle unstretched: its space went 1608, 1254, 1168 and back, 37,436 times in
     * one run (#808), and the video changed size with it. Every way to cover the screen is checked
     * against every choice for the videos under the bar, and shapes on both sides of what each takes.
     */
    @Test
    @Config(sdk = 33, qualifiers = "w360dp-h804dp-xhdpi")
    public void aVideoGrownOnASmallPhoneKeepsOneSizeWhateverGrowsIt() throws Exception {
        int width = 720, blank = 177;
        feed.settle();
        feed = new FeedCellTree(feed.activity, width, 1608, 88);
        SettingsStatus.videoFitEnabled = true;
        BooleanSetting[] ways = {Settings.KEEP_MIDDLE_VIDEO_TO_SCREEN, Settings.BLEND_VIDEO_TO_SCREEN,
                Settings.STRETCH_VIDEO_TO_SCREEN, Settings.FILL_VIDEO_TO_SCREEN};
        Settings.SEE_THROUGH_STATUS_BAR.save(true);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        List<String> moved = new ArrayList<>();
        try {
            for (BooleanSetting way : ways) {
                way.save(true);
                for (boolean window : new boolean[] {true, false}) {
                    forgetKeepMiddle();
                    // Keep the middle's shader needs the picture in the window, as TikTok plays it from a restart on.
                    if (window) VideoFit.videoSurfaceGate("player_enable_surface_surfaceview", 1);
                    for (String under : new String[] {"shorter_stay", "all", "none"}) {
                        Settings.FEED_VIDEOS_UNDER_BAR.save(under);
                        for (int tall : new int[] {960, 800, 900, 1024, 1080, 1152, 1200, 1254, 1280, 1400}) {
                            feed.play(window ? new TextureView(feed.activity) : new SurfaceView(feed.activity),
                                    width, tall, blank, blank);
                            bind(width, tall);
                            settleFitted();
                            String first = sizes();
                            for (int pass = 0; pass < 4; pass++) {
                                settleFitted();
                                if (first.equals(sizes())) continue;
                                moved.add(way.key + (window ? "" : " on its own layer") + ", " + under + ", "
                                        + tall + ": " + first + " became " + sizes());
                                break;
                            }
                        }
                    }
                }
                way.resetToDefault();
            }
            assertEquals("videos that changed size with nothing changed around them", "", String.join("\n", moved));

            // The case the report was about grows its video, in a space that leaves the bar its rows.
            Settings.KEEP_MIDDLE_VIDEO_TO_SCREEN.save(true);
            Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
            forgetKeepMiddle();
            VideoFit.videoSurfaceGate("player_enable_surface_surfaceview", 1);
            feed.play(new TextureView(feed.activity), width, 960, blank, blank);
            bind(width, 960);
            settleFitted();
            assertTrue("not grown: " + sizes(), feed.surface.getHeight() > 960);
            assertEquals("its blank", View.INVISIBLE, feed.top.getVisibility());
        } finally {
            for (BooleanSetting way : ways) way.resetToDefault();
            forgetKeepMiddle();
            bind(width, 960);
        }
    }

    /** How big the space and the video in it are, and whether its blanks are there. */
    private String sizes() {
        return "space " + feed.space.getHeight() + " video " + feed.surface.getWidth() + "x" + feed.surface.getHeight()
                + " blanks " + (feed.top.getVisibility() == View.GONE ? "gone" : "there");
    }

    /** TikTok binding the video: the size it works out, through the fit, written into the video's view. */
    private void bind(int width, int height) {
        Sizing sized = (Sizing) VideoFit.fitted(feed.surface, new Sizing(width, height));
        ViewGroup.LayoutParams params = feed.surface.getLayoutParams();
        params.width = sized.getWidth();
        params.height = sized.getHeight();
        feed.surface.setLayoutParams(params);
        feed.layOut();
    }

    /** A pass, then the fit worked out again for the space it left, as the app runs them. */
    private void settleFitted() {
        for (int i = 0; i < 3; i++) {
            VideoOverlayHider.applyTo(feed.activity);
            feed.layOut();
            shadowOf(Looper.getMainLooper()).idle();
            feed.layOut();
        }
    }

    /** TikTok's sizing for the video's view, with the copy its data class has. */
    public static final class Sizing {
        private final int width;
        private final int height;
        private final Float translateX;
        private final Float translateY;

        Sizing(int width, int height) { this(width, height, 0f, 0f); }

        Sizing(int width, int height, Float translateX, Float translateY) {
            this.width = width;
            this.height = height;
            this.translateX = translateX;
            this.translateY = translateY;
        }

        public int getWidth() { return width; }
        public int getHeight() { return height; }
        public Float getTranslateX() { return translateX; }
        public Float getTranslateY() { return translateY; }
        public Object getResultOperator() { return null; }

        public Sizing copy(int width, int height, Float translateX, Float translateY, Object operator) {
            return new Sizing(width, height, translateX, translateY);
        }
    }

    /** A landscape video in a view as tall as the space, with TikTok's player leaving the bars inside it. */
    @Test
    @Config(sdk = 33)
    public void aWidePictureInAFullViewIsMeasuredByItsLayer() {
        SurfaceControl parent = new SurfaceControl.Builder().setName("feed").build();
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface layer = new Surface(texture);
        try {
            feed.play(new SurfaceView(feed.activity) {
                @Override public SurfaceControl getSurfaceControl() { return parent; }
            }, WIDTH, ViewGroup.LayoutParams.MATCH_PARENT, BLANK, BLANK);
            PlayerLayers.shown(layer, parent, 1920, 1080);
            feed.settle();
            assertPlace("over a solid bar", SOLID);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            feed.settle();
            assertEquals(HEIGHT, feed.cell.getHeight());
            assertPlace("over a clear bar", SOLID);
        } finally {
            PlayerLayers.detached(layer);
            layer.release();
            texture.release();
            parent.release();
        }
    }

    /** Before the video's view is there, and for a photo post, TikTok's blanks say which kind it is. */
    @Test
    public void withNoVideoYetTheBlanksTell() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        feed.settle();
        feed.player.removeView(feed.surface);
        feed.settle();
        assertEquals("the still of a short one moved", SOLID, feed.middle(feed.cover), 1f);
        feed.blanks(STATUS, 0);
        feed.settle();
        assertEquals("a full one stops at the bar", HEIGHT, feed.space.getBottom());
        feed.player.addView(feed.surface);
    }

    /** 3:4, the shape TikTok shows whole most, and square. */
    private static final int[] SHORT_PHOTOS = {1440, 1080};

    /**
     * A photo shorter than its page dropped by the bar's rows and more: TikTok's frame for it
     * ends the caption's height over the end of the page, and the page ran on under the bar.
     */
    @Test
    public void aShortPhotoKeepsThePlaceItHasOverASolidBar() {
        for (int height : SHORT_PHOTOS) {
            FeedPhotoPost solid = new FeedPhotoPost(feed, 2);
            feed.settle();
            View photo = solid.load(0, height);
            feed.settle();
            float place = feed.middle(photo);

            // Turned on with the post on screen, whose share TikTok doesn't work out again.
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            feed.settle();
            assertEquals("the cell doesn't run on under the bar", HEIGHT, feed.cell.getHeight());
            assertEquals(height + " as the switch goes on", place, feed.middle(photo), 1f);

            // And for a post that comes up with it on, whose share comes from the page it gets.
            FeedPhotoPost clear = new FeedPhotoPost(feed, 2);
            feed.settle();
            photo = clear.load(0, height);
            feed.settle();
            assertEquals(height + " over a clear bar", place, feed.middle(photo), 1f);
            clear.load(1, height);
            feed.settle();
            assertEquals(height + " once the next photo is in", place, feed.middle(photo), 1f);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            feed.settle();
            assertEquals(height + " with the switch off again", place, feed.middle(photo), 1f);
            assertTrue(height + " px: off left the cell changed", feed.asTikTokHasIt());
        }
    }

    @Test
    public void aPhotoThatFillsItsPageStillGoesUnderTheBar() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        FeedPhotoPost post = new FeedPhotoPost(feed, 2);
        feed.settle();
        View photo = post.load(0, 2400);
        feed.settle();
        assertEquals("it stops at the bar", HEIGHT, feed.space.getBottom());
        assertEquals("the photo stops at the bar", post.pageHeight(), photo.getHeight());

        // One shown whole beside it: every page has the same height, so the post keeps TikTok's.
        post.load(1, 1440);
        feed.settle();
        assertEquals("a post with a short photo runs on under the bar", BAR_TOP, feed.space.getBottom());
    }
}
