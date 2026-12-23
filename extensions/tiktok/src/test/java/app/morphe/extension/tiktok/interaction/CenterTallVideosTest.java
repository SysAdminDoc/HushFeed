/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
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
 * Center tall videos (#796). The numbers are the S22's with TikTok 48.3.3: a 1080 by 1920 video in
 * 2061 pixels between the status bar and the tabs, moved up by half of what's left.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class CenterTallVideosTest {
    private static final int WIDTH = 1080, SPACE = 2061;
    private static final float UP = (1920 - SPACE) / 2f;

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private ActivityController<Activity> owner;
    private FrameLayout space;
    private View video;

    @Before public void setUp() {
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        Utils.setContext(owner.get());
        space = new FrameLayout(owner.get());
        video = new View(owner.get());
        space.addView(video, new FrameLayout.LayoutParams(WIDTH, 1920));
        space.layout(0, 0, WIDTH, SPACE);
        VideoFit.resetReportForTests();
    }

    @After public void tearDown() {
        Settings.CENTER_TALL_VIDEOS.resetToDefault();
        Settings.FIT_VIDEO_TO_SCREEN.resetToDefault();
        VideoFit.resetReportForTests();
        owner.pause().stop().destroy();
    }

    private static VideoFitTest.Result result(int width, int height, Float across, Float down) {
        return new VideoFitTest.Result(width, height, across, down, null);
    }

    private VideoFitTest.Result sized(int type, VideoFitTest.Result result) {
        VideoFit.cellPost(new WideVideoTest.Post("7350000000000000001", type));
        return (VideoFitTest.Result) VideoFit.fitted(video, result);
    }

    @Test public void aTallVideoWithAGapSitsInTheMiddle() {
        assertFalse(Settings.CENTER_TALL_VIDEOS.defaultValue);
        VideoFitTest.Result stock = result(WIDTH, 1920, 3f, UP);
        assertSame("off, TikTok's result is left alone", stock, sized(0, stock));

        Settings.CENTER_TALL_VIDEOS.save(true);
        // Up to the top on the S22, down to the bottom on the reporter's phone.
        for (float down : new float[]{UP, 37f}) {
            VideoFitTest.Result middle = sized(0, result(WIDTH, 1920, 3f, down));
            assertEquals("moved " + down, 0f, middle.getTranslateY(), 0f);
            assertEquals("only the place changes", Float.valueOf(3f), middle.getTranslateX());
            assertEquals(WIDTH, middle.getWidth());
            assertEquals(1920, middle.getHeight());
        }
        assertTrue(VideoFit.Report.INSTANCE.lines().contains("Center tall videos: on, 2 checks moved one to the middle"));
    }

    /** What a result carries: the height TikTok reckoned the space at. */
    public static final class Operator {
        private final float space;
        Operator(float space) { this.space = space; }
        public float getAdjustContainerHeight() { return space; }
    }

    /**
     * On the phone a page used for a short video before still has that one's height, 1660, when the
     * tall one is placed in it, and the switch did nothing on those.
     */
    @Test public void aPageLeftShortByTheLastVideoCountsAtTikToksHeight() {
        Settings.CENTER_TALL_VIDEOS.save(true);
        space.layout(0, 0, WIDTH, 1660);
        VideoFitTest.Result placed = new VideoFitTest.Result(WIDTH, 1920, 0f, UP, new Operator(SPACE));
        assertEquals(0f, sized(0, placed).getTranslateY(), 0f);
        // The cover's frames get a result of their own, without the number.
        assertEquals(0f, sized(0, result(WIDTH, 1920, 0f, UP)).getTranslateY(), 0f);

        // A page left taller than the space this one gets: the video is cropped, and stays put.
        space.layout(0, 0, WIDTH, 2274);
        VideoFitTest.Result cropped = new VideoFitTest.Result(1200, 2133, 0f, 36f, new Operator(SPACE));
        assertSame(cropped, sized(0, cropped));
    }

    @Test public void everythingElseStaysWhereTikTokHasIt() {
        Settings.CENTER_TALL_VIDEOS.save(true);
        VideoFitTest.Result already = result(WIDTH, 1920, 0f, 0f);
        assertSame("in the middle already", already, sized(0, already));
        VideoFitTest.Result none = result(WIDTH, 1920, null, null);
        assertSame("no offset to take off", none, sized(0, none));
        assertNull(none.getTranslateY());
        VideoFitTest.Result cropped = result(1200, 2133, 0f, 36f);
        assertSame("taller than its space, where the offset picks what shows", cropped, sized(0, cropped));
        VideoFitTest.Result wide = result(WIDTH, 608, 0f, -120f);
        assertSame("a landscape video", wide, sized(0, wide));
        VideoFitTest.Result photo = result(WIDTH, 1440, 0f, -30f);
        assertSame("a photo post", photo, sized(VideoFit.PHOTO_POST, photo));
    }

    /** Fit leaves a video that's whole already to TikTok, offset and all. */
    @Test public void aVideoFitHasNothingToDoWithIsCenteredToo() {
        Settings.CENTER_TALL_VIDEOS.save(true);
        Settings.FIT_VIDEO_TO_SCREEN.save(true);
        assertEquals(0f, sized(0, result(WIDTH, 1920, 0f, UP)).getTranslateY(), 0f);
    }
}
