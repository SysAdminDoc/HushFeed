/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** #756: a landscape or square video's place on an OLED screen, and the still behind it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WideVideoTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** A 16:9 video at the width of a 1080 px screen, in the space 48.4.2 gives it there. */
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 608;
    private static final int SPACE = 2219;

    /** TikTok's Aweme, by the getters the cell's hook reads. */
    public static final class Post {
        final String aid;
        final int type;
        Post(String aid) { this(aid, 0); }
        Post(String aid, int type) {
            this.aid = aid;
            this.type = type;
        }
        public String getAid() { return aid; }
        public int getAwemeType() { return type; }
        public Object getPhotoModeImageInfo() { return null; }
        public Object getPhotoModeTextInfo() { return null; }
    }

    private ActivityController<Activity> owner;
    private Activity activity;
    private FrameLayout space;
    private TextureView video;
    private WideVideo.Stills oldStills;
    private final List<View> read = new ArrayList<>();

    @Before public void setUp() {
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = owner.get();
        Utils.setContext(activity);
        space = new FrameLayout(activity);
        video = new TextureView(activity);
        space.addView(video, new FrameLayout.LayoutParams(WIDTH, HEIGHT, Gravity.CENTER));
        space.layout(0, 0, WIDTH, SPACE);
        oldStills = WideVideo.stills;
        WideVideo.stills = (view, width, height, reader) -> {
            read.add(view);
            reader.read(still(width, height, Color.WHITE));
        };
        VideoFit.resetReportForTests();
    }

    @After public void tearDown() {
        Settings.SHIFT_WIDE_VIDEOS.save(false);
        Settings.WIDE_VIDEO_BACKDROP.save(false);
        Settings.AMBIENT_LIGHT.save(false);
        Settings.FIT_VIDEO_TO_SCREEN.save(false);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
        Settings.SEE_THROUGH_STATUS_BAR.save(false);
        Settings.HIDE_STATUS_BAR.save(false);
        Settings.COLLAPSE_BOTTOM_BAR.save(false);
        VideoFit.resetReportForTests();
        WideVideo.stills = oldStills;
        owner.pause().stop().destroy();
    }

    private static Bitmap still(int width, int height, int color) {
        Bitmap still = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        still.eraseColor(color);
        return still;
    }

    private static VideoFitTest.Result wide() {
        return new VideoFitTest.Result(WIDTH, HEIGHT, 0f, 0f, null);
    }

    private VideoFitTest.Result sized(String aid, View view, VideoFitTest.Result result) {
        VideoFit.cellPost(new Post(aid));
        return (VideoFitTest.Result) VideoFit.fitted(view, result);
    }

    @Test public void eachWideVideoGetsAPlaceOfItsOwnAndKeepsIt() {
        VideoFitTest.Result stock = wide();
        assertSame("off, TikTok's result is left alone", stock, sized("1", video, stock));

        Settings.SHIFT_WIDE_VIDEOS.save(true);
        Set<Float> places = new HashSet<>();
        float highest = 0;
        float lowest = 0;
        for (int post = 0; post < 40; post++) {
            VideoFitTest.Result placed = sized("73500000000000000" + post, video, wide());
            float shift = placed.getTranslateY();
            assertTrue("moved " + shift, Math.abs(shift) <= WideVideo.SHIFT_DP);
            assertEquals("only the place changes", WIDTH, placed.getWidth());
            assertEquals(HEIGHT, placed.getHeight());
            assertEquals(Float.valueOf(0f), placed.getTranslateX());
            // TikTok sizes the cell, then checks it at the first frame, and either may run again.
            assertEquals(shift, sized("73500000000000000" + post, video, wide()).getTranslateY(), 0f);
            places.add(shift);
            highest = Math.min(highest, shift);
            lowest = Math.max(lowest, shift);
        }
        assertTrue("only " + places.size() + " places for 40 videos", places.size() >= 20);
        assertTrue("never went up", highest < 0);
        assertTrue("never went down", lowest > 0);
    }

    @Test public void aVideoStaysClearOfTheEdgesOfItsSpace() {
        // The full 32 dp only with a bar twice that; less room moves it less, and a sliver not at all.
        assertEquals(32f, WideVideo.shift(1f, WIDTH, HEIGHT, 805.5f, SPACE, 1f), 0f);
        assertEquals(-96f, WideVideo.shift(-1f, WIDTH, HEIGHT, 805.5f, SPACE, 3f), 0f);
        assertEquals(20f, WideVideo.shift(1f, WIDTH, 1000, 40f, 1080, 1f), 0f);
        assertEquals(0f, WideVideo.shift(1f, WIDTH, 1000, 20f, 1040, 1f), 0f);
        // The thinner bar decides when TikTok's own offset already moved the video.
        assertEquals(20f, WideVideo.shift(1f, WIDTH, 800, 240f, 1080, 1f), 0f);
        // A portrait video, and one as tall as its space, stay where they are.
        assertEquals(0f, WideVideo.shift(1f, WIDTH, 1920, 150f, SPACE, 1f), 0f);
        assertEquals(0f, WideVideo.shift(1f, 3945, SPACE, 0f, SPACE, 1f), 0f);
        // Square counts as wide: it leaves bars above and below too.
        assertEquals(32f, WideVideo.shift(1f, WIDTH, WIDTH, 569.5f, SPACE, 1f), 0f);
    }

    @Test public void portraitVideosPhotosAndResultsWithNoOffsetAreLeftAlone() {
        Settings.SHIFT_WIDE_VIDEOS.save(true);
        VideoFitTest.Result portrait = new VideoFitTest.Result(WIDTH, 1920, 0f, 0f, null);
        assertSame(portrait, sized("7350000000000000001", video, portrait));
        // TikTok leaves the view's offset alone when the result has none, so there's nothing to add to.
        VideoFitTest.Result none = new VideoFitTest.Result(WIDTH, HEIGHT, null, null, null);
        assertSame(none, sized("7350000000000000001", video, none));
        VideoFitTest.Result picture = wide();
        VideoFit.cellPost(new Post("7350000000000000001", VideoFit.PHOTO_POST));
        assertSame("a photo post was moved", picture, VideoFit.fitted(video, picture));
        VideoFit.cellPost(null);
        assertSame(picture, VideoFit.fitted(video, picture));
    }

    /** The cell sizes the cover's frame and then the cover inside it, which would move it twice. */
    @Test public void aCoverInsideAFrameThatMovedIsNotMovedAgain() {
        Settings.SHIFT_WIDE_VIDEOS.save(true);
        String aid = movedPost();
        FrameLayout wrapper = new FrameLayout(activity);
        View cover = new View(activity);
        wrapper.addView(cover, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        space.addView(wrapper, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        space.layout(0, 0, WIDTH, SPACE);
        wrapper.layout(0, 0, WIDTH, SPACE);
        float moved = sized(aid, wrapper, wide()).getTranslateY();
        assertTrue(moved != 0f);
        VideoFitTest.Result inside = wide();
        assertSame("the cover moved inside a frame that had moved", inside, sized(aid, cover, inside));
        assertEquals("the video moves with the cover's frame", moved, sized(aid, video, wide()).getTranslateY(), 0f);
        // The next post's cover in the same views, with the frame not moved: nothing carried over.
        Settings.SHIFT_WIDE_VIDEOS.save(false);
        sized("7350000000000000099", wrapper, wide());
        Settings.SHIFT_WIDE_VIDEOS.save(true);
        assertTrue(sized(aid, cover, wide()).getTranslateY() != 0f);
    }

    /** A post whose place is away from the middle whatever this run's salt is. */
    private static String movedPost() {
        for (int post = 0; ; post++) {
            String aid = "73500000000000001" + post;
            if (Math.abs(WideVideo.placeOf(aid)) > 0.5f) return aid;
        }
    }

    /** TikTok's own names on the operator of a result that hands the video its whole space. */
    public enum Align { WIDTH, MATCH_PARENT }

    public static final class Shape {
        public float getVideoRatio() { return (float) HEIGHT / WIDTH; }
    }

    public static final class Operator {
        final Align align;
        Operator(Align align) { this.align = align; }
        public Align getAlignType() { return align; }
        public Shape getVideoAdaptionParams() { return new Shape(); }
    }

    /**
     * The cover is as tall as the picture and the video as tall as the space, with the player
     * leaving the bars inside it. Measured by its view the video would have no bars and stay put
     * while its cover moved, a jump at the first frame.
     */
    @Test public void aVideoGivenItsWholeSpaceMovesWithItsCover() {
        Settings.SHIFT_WIDE_VIDEOS.save(true);
        Settings.WIDE_VIDEO_BACKDROP.save(true);
        String aid = movedPost();
        View cover = new View(activity);
        space.addView(cover, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        space.layout(0, 0, WIDTH, SPACE);
        float moved = sized(aid, cover, wide()).getTranslateY();
        assertTrue(moved != 0f);
        VideoFitTest.Result whole = sized(aid, video,
                new VideoFitTest.Result(WIDTH, SPACE, 0f, 0f, new Operator(Align.MATCH_PARENT)));
        assertEquals(moved, whole.getTranslateY(), 0f);
        assertEquals("the view keeps its size", SPACE, whole.getHeight());
        VideoFit.firstFrame(new Post(aid));
        assertTrue("nothing behind it would show", read.isEmpty());
        // The same size under another align type really is a picture that tall.
        VideoFitTest.Result tall = new VideoFitTest.Result(WIDTH, SPACE, 0f, 0f, new Operator(Align.WIDTH));
        assertSame(tall, sized(aid, video, tall));
    }

    /** See-through bottom bar asks how tall the picture is, and a view that fills its space doesn't say (#771). */
    @Test public void aVideoGivenItsWholeSpaceIsAsTallAsItsPicture() {
        space.layout(0, 0, WIDTH, SPACE);
        video.layout(0, 0, WIDTH, SPACE);
        VideoFitTest.Result whole = new VideoFitTest.Result(WIDTH, SPACE, 0f, 0f, new Operator(Align.MATCH_PARENT));
        VideoFit.fitted(video, whole);
        assertEquals("noted with the bar solid", SPACE, VideoFit.pictureHeight(video));
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        VideoFit.fitted(video, whole);
        assertEquals(HEIGHT, VideoFit.pictureHeight(video));
        // The view laid out at another size, for a video that hasn't been handed over yet.
        video.layout(0, 0, WIDTH, 1920);
        assertEquals(1920, VideoFit.pictureHeight(video));
        video.layout(0, 0, WIDTH, SPACE);
        VideoFit.fitted(video, new VideoFitTest.Result(WIDTH, SPACE, 0f, 0f, new Operator(Align.WIDTH)));
        assertEquals("the last video's height stayed", SPACE, VideoFit.pictureHeight(video));
    }

    /**
     * A see-through status bar, a hidden one and a bar put away with the arrow place the picture as
     * well, and each needs its height with the bottom bar still solid (#793, #795).
     */
    @Test public void everySwitchThatPlacesThePictureNotesItsHeight() {
        space.layout(0, 0, WIDTH, SPACE);
        video.layout(0, 0, WIDTH, SPACE);
        VideoFitTest.Result whole = new VideoFitTest.Result(WIDTH, SPACE, 0f, 0f, new Operator(Align.MATCH_PARENT));
        BooleanSetting[] switches = {Settings.SEE_THROUGH_STATUS_BAR, Settings.HIDE_STATUS_BAR,
                Settings.COLLAPSE_BOTTOM_BAR};
        for (BooleanSetting each : switches) {
            VideoFit.fitted(video, whole);
            assertEquals("noted with " + each.key + " off", SPACE, VideoFit.pictureHeight(video));
            each.save(true);
            VideoFit.fitted(video, whole);
            assertEquals(each.key, HEIGHT, VideoFit.pictureHeight(video));
            each.save(false);
            // A height noted for another view size is not this one's.
            video = new TextureView(activity);
            space.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            space.layout(0, 0, WIDTH, SPACE);
            video.layout(0, 0, WIDTH, SPACE);
        }
    }

    /** Fit sized the video for a space that then changed: the shift follows it into the new one. */
    @Test public void aFittedWideVideoKeepsItsShiftWhenItsSpaceChanges() {
        Settings.SHIFT_WIDE_VIDEOS.save(true);
        Settings.FIT_VIDEO_TO_SCREEN.save(true);
        String aid = movedPost();
        // 1440 wide on a 1080 screen, so Fit shrinks it to 1080x608 and watches the space.
        VideoFitTest.Result fitted = sized(aid, video, new VideoFitTest.Result(1440, 810, 0f, 0f, null));
        assertEquals(WIDTH, fitted.getWidth());
        float shift = fitted.getTranslateY();
        assertEquals(Math.round(WideVideo.placeOf(aid) * 32f), shift, 0f);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) video.getLayoutParams();
        params.width = fitted.getWidth();
        params.height = fitted.getHeight();
        video.setLayoutParams(params);
        video.setTranslationY(shift);

        // 680 tall leaves bars of 36, so half of that is the most it moves.
        space.layout(0, 0, WIDTH, 680);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Math.round(WideVideo.placeOf(aid) * 18f), video.getTranslationY(), 0.51f);
        space.layout(0, 0, WIDTH, SPACE);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(shift, video.getTranslationY(), 0f);
    }

    @Test public void aWideVideosFirstFrameIsPutBehindItAndTakenOffForTheNextVideo() {
        Drawable own = new ColorDrawable(Color.BLACK);
        space.setBackground(own);
        VideoFitTest.Result result = wide();
        sized("1", video, result);
        VideoFit.firstFrame(new Post("1"));
        assertTrue("off, nothing is read", read.isEmpty());
        assertSame(own, space.getBackground());

        Settings.WIDE_VIDEO_BACKDROP.save(true);
        assertSame("the video itself isn't touched", result, sized("1", video, result));
        VideoFit.firstFrame(new Post("2"));
        assertTrue("another cell's video started", read.isEmpty());
        VideoFit.firstFrame(new Post("1"));
        assertEquals(1, read.size());
        assertSame(video, read.get(0));
        Drawable backdrop = space.getBackground();
        assertTrue(backdrop instanceof WideVideo.Still);

        // The video looping, and the cell checking its size again, read nothing more.
        VideoFit.firstFrame(new Post("1"));
        sized("1", video, wide());
        assertEquals(1, read.size());
        assertSame(backdrop, space.getBackground());

        // The recycled cell's next video is upright, so its own background comes back.
        sized("3", video, new VideoFitTest.Result(WIDTH, 1920, 0f, 0f, null));
        assertSame(own, space.getBackground());

        // A photo post in the same cell doesn't keep it either.
        sized("4", video, wide());
        VideoFit.firstFrame(new Post("4"));
        assertTrue(space.getBackground() instanceof WideVideo.Still);
        VideoFit.cellPost(new Post("5", VideoFit.PHOTO_POST));
        VideoFit.fitted(video, wide());
        assertSame(own, space.getBackground());
    }

    @Test public void aBlackOrMissingFirstFrameIsReadAgain() {
        Settings.WIDE_VIDEO_BACKDROP.save(true);
        List<Bitmap> frames = new ArrayList<>();
        frames.add(null);
        frames.add(still(WideVideo.STILL_WIDTH, WideVideo.STILL_HEIGHT, Color.rgb(8, 8, 8)));
        frames.add(still(WideVideo.STILL_WIDTH, WideVideo.STILL_HEIGHT, Color.RED));
        WideVideo.stills = (view, width, height, reader) -> {
            read.add(view);
            reader.read(frames.remove(0));
        };
        sized("1", video, wide());
        VideoFit.firstFrame(new Post("1"));
        assertNull(space.getBackground());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(WideVideo.READ_AGAIN_MS));
        assertNull("a fade from black isn't a backdrop", space.getBackground());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(WideVideo.READ_AGAIN_MS));
        assertTrue(space.getBackground() instanceof WideVideo.Still);
        assertEquals(3, read.size());

        // Swiped away before the second read: the next video's cell isn't given this one's still.
        read.clear();
        frames.add(null);
        sized("2", video, wide());
        VideoFit.firstFrame(new Post("2"));
        sized("3", video, wide());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3 * WideVideo.READ_AGAIN_MS));
        assertEquals(1, read.size());
        assertNull(space.getBackground());
    }

    @Test public void theBackdropCoversTheSpaceDimmedAndBlurred() {
        Bitmap still = still(WideVideo.STILL_WIDTH, WideVideo.STILL_HEIGHT, Color.BLACK);
        for (int x = WideVideo.STILL_WIDTH / 2; x < WideVideo.STILL_WIDTH; x++) {
            for (int y = 0; y < WideVideo.STILL_HEIGHT; y++) still.setPixel(x, y, Color.WHITE);
        }
        WideVideo.blur(still);
        int edge = Color.red(still.getPixel(WideVideo.STILL_WIDTH / 2, 18));
        assertTrue("the edge is still sharp: " + edge, edge > 60 && edge < 200);
        assertEquals("far from the edge nothing changes", 0, Color.red(still.getPixel(0, 18)));
        assertEquals(255, Color.red(still.getPixel(WideVideo.STILL_WIDTH - 1, 18)));

        WideVideo.Still backdrop = new WideVideo.Still(
                still(WideVideo.STILL_WIDTH, WideVideo.STILL_HEIGHT, Color.WHITE), null);
        backdrop.setBounds(0, 0, 54, 111);
        Bitmap screen = Bitmap.createBitmap(54, 111, Bitmap.Config.ARGB_8888);
        backdrop.draw(new Canvas(screen));
        int dimmed = 255 * (255 - Color.alpha(WideVideo.DIM)) / 255;
        for (int[] at : new int[][]{{0, 0}, {53, 0}, {27, 55}, {0, 110}, {53, 110}}) {
            assertEquals("at " + at[0] + "," + at[1], dimmed, Color.red(screen.getPixel(at[0], at[1])), 2);
        }
        assertTrue(WideVideo.dark(still(4, 4, Color.rgb(20, 20, 20))));
        assertFalse(WideVideo.dark(still(4, 4, Color.rgb(20, 40, 20))));
    }

    /** #883: the bars take the color of the edge beside them, follow the video and fade further out. */
    @Test public void ambientLightFollowsTheVideoAndFadesOut() {
        Settings.AMBIENT_LIGHT.save(true);
        Drawable own = new ColorDrawable(Color.BLACK);
        space.setBackground(own);
        activity.setContentView(space, new FrameLayout.LayoutParams(WIDTH, SPACE));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        int[] playing = {Color.RED, Color.GREEN};
        WideVideo.stills = (view, width, height, reader) -> {
            read.add(view);
            Bitmap still = still(width, height, playing[0]);
            for (int y = height / 2; y < height; y++) {
                for (int x = 0; x < width; x++) still.setPixel(x, y, playing[1]);
            }
            reader.read(still);
        };
        sized("1", video, wide());
        VideoFit.firstFrame(new Post("1"));
        assertTrue(space.getBackground() instanceof WideVideo.Light);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        int top = (SPACE - HEIGHT) / 2, bottom = top + HEIGHT;
        Bitmap screen = lit();
        int near = Color.red(screen.getPixel(WIDTH / 2, top - 20));
        assertTrue("red beside the red edge: " + near, near > 120);
        assertTrue("weaker at the far end", Color.red(screen.getPixel(WIDTH / 2, 5)) < near / 2);
        assertTrue("green under the green edge", Color.green(screen.getPixel(WIDTH / 2, bottom + 20)) > 120);
        assertEquals("the video's own place is left alone", Color.BLACK, screen.getPixel(WIDTH / 2, SPACE / 2));

        playing[0] = Color.BLUE;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        int after = lit().getPixel(WIDTH / 2, top - 20);
        assertTrue("the light went with the picture", Color.blue(after) > 120 && Color.red(after) < 20);

        // Switched off while it plays, the space has its own background again and nothing is read.
        Settings.AMBIENT_LIGHT.save(false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertSame(own, space.getBackground());
        int reads = read.size();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertEquals(reads, read.size());
    }

    private Bitmap lit() {
        Bitmap screen = Bitmap.createBitmap(WIDTH, SPACE, Bitmap.Config.ARGB_8888);
        space.getBackground().setBounds(0, 0, WIDTH, SPACE);
        space.getBackground().draw(new Canvas(screen));
        return screen;
    }

    @Test public void ambientLightGoesAroundTallVideosAndNarrowOnesToo() {
        assertEquals("a tall one with a strip under it", 219f, WideVideo.widestBar(1080, 2000, 0f, 1080, 2219), 0f);
        assertEquals("a narrow one on a wide screen", 400f, WideVideo.widestBar(1000, 1800, 0f, 1800, 1800), 0f);
        assertEquals("one that fills its space", 0f, WideVideo.widestBar(1080, 2219, 0f, 1080, 2219), 0f);
        assertEquals("the still keeps to wide ones", 0f, WideVideo.bar(1080, 2000, 0f, 2219), 0f);
    }

    @Test public void theSurfaceIsFoundInsideThePlayersOwnFrame() {
        FrameLayout player = new FrameLayout(activity);
        FrameLayout inner = new FrameLayout(activity);
        TextureView surface = new TextureView(activity);
        player.addView(new View(activity));
        player.addView(inner);
        inner.addView(surface);
        assertSame(surface, WideVideo.surfaceIn(player));
        assertNull("the cover holds no video", WideVideo.surfaceIn(new View(activity)));
        assertNotNull(WideVideo.surfaceIn(surface));
    }
}
