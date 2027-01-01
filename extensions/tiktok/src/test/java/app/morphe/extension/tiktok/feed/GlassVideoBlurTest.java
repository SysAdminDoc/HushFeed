package app.morphe.extension.tiktok.feed;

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
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/**
 * Blur the video behind the bar (#231): the switch and where it sits, the crop and scale of the
 * strip read back from the video, the fallback to the plain glass when there is nothing to read,
 * and the sampling loop starting and stopping. The blur itself is drawn by the GPU and read by
 * PixelCopy, which Robolectric has neither of, so those are checked on the phone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class GlassVideoBlurTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 150;

    @Test public void aSquarePictureCarriesItsEdgeRowOnToTheRestOfTheSheet() {
        // A square video centred on a 1080 by 2400 phone, 660 to 1740, under a sheet from 800
        // (#866): the picture covers the sheet's first 940 px, and its last row fills the rest.
        Rect sheet = new Rect(0, 800, 1080, 2400);
        Rect at = new Rect();
        GlassVideoBlur.exactSource(sheet, new Rect(0, 0, 1080, 2400), 1080, 1080, at);
        assertEquals(new Rect(0, 0, 1080, 940), at);
        Rect row = new Rect();
        android.graphics.RectF into = new android.graphics.RectF();
        assertFalse("nothing above to fill", GlassVideoBlur.edgeFill(at, 1080, 1600, 8, true, 135, 118, row, into));
        assertTrue(GlassVideoBlur.edgeFill(at, 1080, 1600, 8, false, 135, 118, row, into));
        assertEquals(new Rect(0, 117, 135, 118), row);
        assertEquals(new android.graphics.RectF(0f, 117.5f, 135f, 200f), into);

        // A panel the picture covers only the first 196 px of, on a wide screen, gets none (#854).
        assertFalse(GlassVideoBlur.edgeFill(new Rect(0, 0, 196, 900), 1180, 1623, 8, false, 25, 113, row, into));
    }

    /** #866 for photo posts: a square photo sits in the middle of a page that's empty around it. */
    @Test public void aSquarePhotoCarriesItsLastRowsOnToTheRestOfTheSheet() {
        android.graphics.RectF from = new android.graphics.RectF(), into = new android.graphics.RectF();
        android.graphics.RectF photo = new android.graphics.RectF(0, -140, 1080, 940);
        assertFalse("nothing above to fill", GlassVideoBlur.photoFill(photo, 1080, 1600, true, from, into));
        assertTrue(GlassVideoBlur.photoFill(photo, 1080, 1600, false, from, into));
        assertEquals(new android.graphics.RectF(0, 940, 1080, 1600), into);
        assertEquals(new android.graphics.RectF(0, 940 - GlassVideoBlur.PHOTO_ROWS, 1080, 940), from);
        photo.offset(0, 300);
        assertTrue("a sheet taller than where the photo starts", GlassVideoBlur.photoFill(photo, 1080, 1600, true, from, into));
        assertEquals(new android.graphics.RectF(0, 0, 1080, 160), into);
        photo.set(0, -200, 1080, 1700);
        assertFalse("a tall photo fills the sheet", GlassVideoBlur.photoFill(photo, 1080, 1600, false, from, into));
        assertFalse("no picture yet", GlassVideoBlur.photoFill(new android.graphics.RectF(), 1080, 1600, false, from, into));
    }

    @Test public void commentsReadOnlyThePictureUnderTheSheetAndDrawItOnlyThere() {
        // A 2880 by 1623 screen with the comments beside a 9:16 picture 913 wide (#854): the panel
        // showed a copy of the video stretched over all of it, where the video doesn't reach.
        Rect video = new Rect(983, 0, 1896, 1623);
        Rect at = new Rect(1, 1, 2, 2);
        Rect beside = new Rect(1960, 0, 2880, 1623);
        assertNull("nothing of the picture beside it", GlassVideoBlur.exactSource(beside, video, 1080, 1920, at));
        assertTrue(at.isEmpty());
        assertNull(GlassVideoBlur.sourceRect(beside, video, 1080, 1920, true));

        // A panel over the picture's last 196 px reads those columns only, drawn at its start.
        Rect panel = new Rect(1700, 0, 2880, 1623);
        Rect from = GlassVideoBlur.exactSource(panel, video, 1080, 1920, at);
        assertEquals(new Rect(0, 0, 196, 1623), at);
        assertEquals(new Rect(Math.round((1700 - 983) * 1080f / 913), 0, 1080, 1920), from);

        // A sheet wider than the picture, over its lower part: the picture's own columns and rows.
        Rect wide = new Rect(0, 900, 2880, 1623);
        from = GlassVideoBlur.exactSource(wide, video, 1080, 1920, at);
        assertEquals(new Rect(983, 0, 1896, 723), at);
        assertEquals(new Rect(0, Math.round(900 * 1920f / 1623), 1080, 1920), from);

        // On a phone, a sheet over a full picture reads what the bar's rule reads, over all of it.
        Rect sheet = new Rect(0, 800, 1080, 2400);
        Rect player = new Rect(0, 0, 1080, 2400);
        assertEquals(GlassVideoBlur.sourceRect(sheet, player, 1080, 2400), GlassVideoBlur.exactSource(sheet, player, 1080, 2400, at));
        assertEquals(new Rect(0, 0, 1080, 1600), at);
        for (int height : new int[]{1080, 1440, 608}) {
            assertNull("the bar must still skip the black band",
                    GlassVideoBlur.sourceRect(sheet, player, 1080, height));
            // A shorter picture: only the part of it under the sheet, at its place there.
            from = GlassVideoBlur.exactSource(sheet, player, 1080, height, at);
            assertNotNull("height " + height, from);
            int top = 1200 - height / 2;
            int overTop = Math.max(800, top), overBottom = Math.min(2400, top + height);
            assertEquals(new Rect(0, overTop - 800, 1080, overBottom - 800), at);
            assertEquals(new Rect(0, overTop - top, 1080, overBottom - top), from);
        }
        assertNull("a landscape picture wholly above the sheet leaves it to what's behind",
                GlassVideoBlur.sourceRect(new Rect(0, 1600, 1080, 2400), player, 1080, 608, true));
        assertNull(GlassVideoBlur.sourceRect(sheet, player, 0, 1080, true));
    }

    /** A video that records what it is asked to read. */
    private static final class Video implements GlassVideoBlur.Source {
        final Rect bounds;
        final List<Rect> reads = new ArrayList<>();
        boolean answer = true;
        /** False once a swipe has put another video on screen. */
        boolean current = true;
        /** The view that draws it in the window, null for a video on a layer of its own. */
        View drawnBy;

        @Override public View drawnBy() {
            return drawnBy;
        }

        @Override public boolean current() {
            return current;
        }

        Video(Rect bounds) {
            this.bounds = bounds;
        }

        @Override public Rect bounds() {
            return bounds;
        }

        @Override public int bufferWidth() {
            return 576;
        }

        @Override public int bufferHeight() {
            return 1280;
        }

        @Override public void read(Rect from, Bitmap into, GlassVideoBlur.Done done) {
            reads.add(new Rect(from));
            done.done(answer);
        }
    }

    private GlassVideoBlur.Finder realFinder;
    private int finds;
    private Video video;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        realFinder = GlassVideoBlur.finder;
        finds = 0;
        video = new Video(new Rect(0, 0, WIDTH, 2400));
        GlassVideoBlur.finder = bar -> {
            finds++;
            return video;
        };
    }

    @After
    public void tearDown() {
        GlassVideoBlur.finder = realFinder;
        PausedProcess.set(false);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
        Settings.FLOATING_BOTTOM_BAR.save(false);
        Settings.LIQUID_GLASS_BOTTOM_BAR.save(false);
        Settings.GLASS_VIDEO_BLUR.save(false);
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void inboxContentUnderTheBarCanBlurWithoutAPlayerSurface() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            FrameLayout root = (FrameLayout) bar.getParent();
            View page = new View(controller.get());
            page.setBackgroundColor(Color.BLUE);
            root.addView(page, 0);
            page.layout(0, 0, WIDTH, 2400);
            Settings.GLASS_VIDEO_BLUR.save(true);
            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            GlassVideoBlur.finder = view -> null;
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            Canvas canvas = new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)) {
                @Override public boolean isHardwareAccelerated() { return true; }
                @Override public void drawRenderNode(android.graphics.RenderNode node) {}
            };
            Rect pill = new Rect(0, 0, WIDTH, HEIGHT);
            glass.blur.drawBehind(canvas, bar, pill, 60f);
            assertFalse(glass.blur.hasFrame());
            assertNotNull("ordinary Android page views can supply the backdrop", glass.blur.drawnBackdrop());
            Settings.GLASS_VIDEO_BLUR.save(false);
            glass.blur.drawBehind(canvas, bar, pill, 60f);
            assertNull(glass.blur.drawnBackdrop());
        } finally {
            Settings.PAGES_UNDER_BOTTOM_BAR.resetToDefault();
        }
    }

    /**
     * See-through video in window (#232) has TikTok draw the video among the views the strip draws
     * anyway. A picture read from it 20 times a second is never seen and slows the swipe (#797).
     */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aVideoTheStripDrawsAnywayIsNeverRead() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            FrameLayout page = new FrameLayout(controller.get());
            View player = new View(controller.get());
            page.addView(player);
            ((FrameLayout) bar.getParent()).addView(page, 0);
            page.layout(0, 0, WIDTH, 2400);
            player.layout(0, 0, WIDTH, 2400);
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            Canvas canvas = new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)) {
                @Override public boolean isHardwareAccelerated() { return true; }
                @Override public void drawRenderNode(android.graphics.RenderNode node) {}
            };
            Rect pill = new Rect(0, 0, WIDTH, HEIGHT);
            video.drawnBy = player;
            glass.blur.drawBehind(canvas, bar, pill, 60f);
            glass.blur.step(1000);
            assertEquals("no picture asked for", 0, video.reads.size());
            glass.blur.drawBehind(canvas, bar, pill, 60f);
            assertNotNull("the strip is drawn all the same", glass.blur.drawnBackdrop());

            // Outside the views the strip draws, it still has to be read.
            page.setVisibility(View.GONE);
            glass.blur.step(2000);
            assertEquals(1, video.reads.size());
        }
    }

    /**
     * The strip is one layer (#797): the feed's SurfaceView clears its own area when it's drawn into
     * it, and the video still has to show there, with TikTok's caption over it.
     */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theVideoShowsWhereTheFeedsSurfaceClearsItselfAndUnderTheCaption() {
        View surface = new View(RuntimeEnvironment.getApplication()) {
            @Override protected void onDraw(Canvas canvas) {
                canvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
            }
        };
        View caption = new View(RuntimeEnvironment.getApplication());
        caption.setBackgroundColor(Color.RED);
        surface.layout(0, 0, 400, 80);
        caption.layout(0, 40, 200, 80);
        Bitmap video = Bitmap.createBitmap(50, 10, Bitmap.Config.ARGB_8888);
        video.eraseColor(Color.BLUE);
        Bitmap strip = Bitmap.createBitmap(100, 20, Bitmap.Config.ARGB_8888);
        GlassVideoBlur.drawStrip(new Canvas(strip), video, new android.graphics.RectF(0, 0, 100, 20),
                GlassVideoBlur.underPaint(), java.util.List.of(surface, caption), new android.graphics.Matrix(), 4);
        assertEquals("the video, where the surface cleared itself", Color.BLUE, strip.getPixel(80, 5));
        assertEquals("the caption, over the video", Color.RED, strip.getPixel(20, 15));
        assertEquals("the video, above the caption", Color.BLUE, strip.getPixel(20, 5));
    }

    /** An opened photo post paints no black of its own, and the page showed through the copy there (#866). */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aCopyOfTheScreenHasTheWindowsOwnColorUnderIt() {
        View root = new View(RuntimeEnvironment.getApplication());
        root.layout(0, 0, 40, 40);
        Bitmap screen = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
        screen.eraseColor(Color.RED);
        GlassVideoBlur.drawWindowGround(new Canvas(screen), root, new Rect(0, 0, 40, 20));
        assertEquals("a window without a color is black", Color.BLACK, screen.getPixel(5, 5));
        assertEquals("only under the copy", Color.RED, screen.getPixel(5, 30));
        root.setBackgroundColor(Color.WHITE);
        root.draw(new Canvas(Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)));
        GlassVideoBlur.drawWindowGround(new Canvas(screen), root, new Rect(0, 0, 40, 40));
        assertEquals("the light theme's window", Color.WHITE, screen.getPixel(5, 30));
    }

    @Test
    public void theSwitchSitsUnderLiquidGlassAndStartsOff() {
        assertEquals("glass_video_blur", Settings.GLASS_VIDEO_BLUR.key);
        assertFalse(Settings.GLASS_VIDEO_BLUR.defaultValue);
        assertFalse("it is read on each layout, so no restart", Settings.GLASS_VIDEO_BLUR.rebootApp);
        assertFalse("off to begin with", GlassVideoBlur.wanted());
        Settings.GLASS_VIDEO_BLUR.save(true);
        assertTrue(GlassVideoBlur.wanted());
        PausedProcess.set(true);
        assertFalse("Pause Hushfeed turns it off", GlassVideoBlur.wanted());
    }

    @Test
    @Config(sdk = 28)
    public void belowAndroid12TheSwitchDoesNothing() {
        Settings.GLASS_VIDEO_BLUR.save(true);
        assertFalse(GlassVideoBlur.supported());
        assertFalse(GlassVideoBlur.wanted());
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            assertNull("the plain glass, with the switch on", glass.blur);
        }
    }

    /** A landscape video shows fitted across with black under it, and a pill over that black reads nothing. */
    @Test
    public void aPillUnderALandscapeVideoReadsNothing() {
        Rect screen = new Rect(0, 0, 1080, 2400);
        assertEquals(new Rect(0, 896, 1080, 1504), GlassVideoBlur.picture(screen, 1920, 1080));
        assertEquals("a portrait video fills the view", screen, GlassVideoBlur.picture(screen, 576, 1280));
        assertNull(GlassVideoBlur.sourceRect(new Rect(54, 2250, 1026, 2380), screen, 1920, 1080));
        assertNotNull("the same pill over a portrait video",
                GlassVideoBlur.sourceRect(new Rect(54, 2250, 1026, 2380), screen, 576, 1280));
    }

    /**
     * A swipe puts another video on screen, often under the same SurfaceView, while the last
     * one keeps its final frame. The blur drops the old picture at the next read and reads the
     * new video, rather than blurring the video before into the pill until the next search.
     */
    @Test
    public void afterASwipeTheBlurLetsGoOfTheVideoBefore() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            glass.blur.step(1000);
            assertTrue(glass.blur.hasFrame());
            Video before = video;
            int[] attempts = {0};
            View recycled = new View(controller.get()) {
                @Override public void draw(Canvas canvas) {
                    if (++attempts[0] == 1) throw new IllegalStateException("previous post was detached");
                }
            };
            Canvas strip = new Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888));
            GlassVideoBlur.drawViewsOnce(strip, List.of(recycled), new android.graphics.Matrix());

            Video next = new Video(new Rect(0, 0, WIDTH, 2400));
            next.answer = false;
            video = next;
            before.current = false;
            glass.blur.step(1000 + GlassVideoBlur.SAMPLE_MS);
            assertFalse("the video before stayed in the pill", glass.blur.hasFrame());
            assertEquals("the video before was read again", 1, before.reads.size());
            assertEquals("the new video wasn't read", 1, next.reads.size());
            GlassVideoBlur.drawViewsOnce(strip, List.of(recycled), new android.graphics.Matrix());
            assertEquals("the old post blocked the new caption", 2, attempts[0]);
        }
    }

    /**
     * A drag up the feed slides the next video, still black, under the pill. The bar stays put
     * while the feed moves, so nothing else redraws it: the blur has to, or the pill keeps the
     * last blurred frame over the black (#408).
     */
    @Test
    public void aPillDraggedOffTheVideoIsRedrawnAsPlainGlass() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Bar bar = (Bar) bar(controller.get());
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            glass.blur.step(1000);
            assertTrue(glass.blur.hasFrame());

            video.current = false;
            video = new Video(new Rect(0, 1000, WIDTH, 2400));
            bar.invalidations = 0;
            glass.blur.step(1000 + GlassVideoBlur.SAMPLE_MS);
            assertFalse(glass.blur.hasFrame());
            assertEquals("the bar was asked to draw the plain glass", 1, bar.invalidations);

            glass.blur.step(1000 + 2 * GlassVideoBlur.SAMPLE_MS);
            assertEquals("and not again while the pill stays off the video", 1, bar.invalidations);
        }
    }

    @Test
    public void theBlurSwapsInAndOutWithTheSwitchAndGivesTheOriginalBack() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            Drawable original = bar.getBackground();

            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, false);
            SeeThroughBottomBar.GlassBackground plain = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            assertNull("switch off is today's glass exactly", plain.blur);
            assertFalse(plain instanceof SeeThroughBottomBar.GlassLensBackground);

            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground blurred = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            assertNotNull(blurred.blur);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            assertSame("a pass swapped the blurred glass for a new one", blurred, bar.getBackground());

            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, true, true);
            SeeThroughBottomBar.GlassBackground lens = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            assertTrue(lens instanceof SeeThroughBottomBar.GlassLensBackground);
            assertNotNull("the lens glass blurs too", lens.blur);

            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, false);
            assertNull(((SeeThroughBottomBar.GlassBackground) bar.getBackground()).blur);

            SeeThroughBottomBar.setBackgroundClear(bar, true, true, false, false, true);
            assertFalse("no glass, no blur", bar.getBackground() instanceof SeeThroughBottomBar.GlassBackground);

            SeeThroughBottomBar.setBackgroundClear(bar, false, false, false, false, false);
            assertSame(original, bar.getBackground());
        }
    }

    @Test
    public void theStripIsCroppedAndScaledIntoTheVideosBuffer() {
        Rect video = new Rect(0, 0, 1080, 2400);
        Rect pill = new Rect(12, 2250, 1068, 2394);
        // The 576 by 1280 buffer is a bit more than half the video each way.
        assertEquals(new Rect(6, 1200, 570, 1277), GlassVideoBlur.sourceRect(pill, video, 576, 1280));

        Rect moved = new Rect(100, 100, 1180, 2500);
        assertEquals("measured from the video's own corner",
                new Rect(6, 1200, 570, 1277), GlassVideoBlur.sourceRect(new Rect(112, 2350, 1168, 2494), moved, 576, 1280));

        assertNull("a pill hanging half off the video",
                GlassVideoBlur.sourceRect(new Rect(12, 2300, 1068, 2500), video, 576, 1280));
        assertEquals("a pill a few pixels past the edge reads the part over the video",
                new Rect(6, 1200, 570, 1280), GlassVideoBlur.sourceRect(new Rect(12, 2250, 1068, 2404), video, 576, 1280));
        assertNull("beside the video", GlassVideoBlur.sourceRect(new Rect(12, 2500, 1068, 2600), video, 576, 1280));
        assertNull(GlassVideoBlur.sourceRect(new Rect(), video, 576, 1280));
        assertNull(GlassVideoBlur.sourceRect(pill, new Rect(), 576, 1280));
        assertNull("no buffer yet", GlassVideoBlur.sourceRect(pill, video, 0, 1280));
        assertNull(GlassVideoBlur.sourceRect(null, video, 576, 1280));
    }

    /**
     * The S22 on 47.5.3: TikTok's player view is 1107 by 1968 at y 74, scaled about 1.07 from its
     * middle, so it draws down to y 2179 behind the bar at 2043. Its corner plus its unscaled size
     * stopped at 2042 and the blur never read a frame.
     */
    @Test
    public void theVideoIsMeasuredAsDrawnWithTikToksScale() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout cell = new FrameLayout(activity);
            View player = new View(activity);
            cell.addView(player, new FrameLayout.LayoutParams(1107, 1968));
            activity.setContentView(cell, new FrameLayout.LayoutParams(1080, 2181));
            cell.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2181, View.MeasureSpec.EXACTLY));
            cell.layout(0, 0, 1080, 2181);
            player.layout(-13, 144, 1094, 2112);
            player.setPivotX(553.5f);
            player.setPivotY(984f);
            player.setScaleX(1.07f);
            player.setScaleY(1.07f);

            Rect drawn = GlassVideoBlur.boundsInWindow(player);
            Rect root = GlassVideoBlur.boundsInWindow(cell.getRootView());
            Rect cellInWindow = GlassVideoBlur.boundsInWindow(cell);
            assertEquals("the root is the window", 0, root.left);
            drawn.offset(-cellInWindow.left, -cellInWindow.top);
            assertEquals(new Rect(-52, 75, 1133, 2181), drawn);
            assertTrue("the bar's pill sits over it",
                    GlassVideoBlur.sourceRect(new Rect(40, 2050, 1040, 2165), drawn, 1080, 1920) != null);
            assertNull("unscaled it looked off the video",
                    GlassVideoBlur.sourceRect(new Rect(40, 2050, 1040, 2165), new Rect(-13, 144, 1094, 2112), 1080, 1920));

            cell.scrollTo(0, 100);
            Rect scrolled = GlassVideoBlur.boundsInWindow(player);
            scrolled.offset(-cellInWindow.left, -cellInWindow.top);
            assertEquals("a parent's scroll moves it", new Rect(-52, -25, 1133, 2081), scrolled);
        }
    }

    @Test
    public void theSampleIsAnEighthOfThePillAndNeverEmpty() {
        assertEquals(132, GlassVideoBlur.sampleSize(1056, 144)[0]);
        assertEquals(18, GlassVideoBlur.sampleSize(1056, 144)[1]);
        assertEquals(1, GlassVideoBlur.sampleSize(5, 3)[0]);
        assertEquals(1, GlassVideoBlur.sampleSize(5, 3)[1]);
    }

    @Test
    public void nothingIsSampledWhileTheSwitchIsOff() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.blur.start(bar);
            assertFalse(glass.blur.sampling());
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            assertFalse("drawing started the loop with the switch off", glass.blur.sampling());
            glass.blur.step(1000);
            assertEquals(0, finds);
            assertEquals(0, glass.blur.reads);
            assertFalse(glass.blur.hasFrame());
        }
    }

    @Test
    public void aDrawStartsTheLoopAndItReadsTheStripBehindThePill() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            assertTrue(glass.blur.sampling());

            glass.blur.step(1000);
            assertEquals(1, finds);
            assertEquals(1, glass.blur.reads);
            assertEquals(1, video.reads.size());
            assertTrue(glass.blur.hasFrame());
            Rect pill = new Rect(glass.getDrawable().getBounds());
            int[] at = new int[2];
            bar.getLocationInWindow(at);
            pill.offset(at[0], at[1]);
            Rect expected = GlassVideoBlur.sourceRect(pill, video.bounds, 576, 1280);
            assertNotNull(expected);
            assertEquals(expected, video.reads.get(0));

            glass.blur.step(1020);
            assertEquals("a read every 50 milliseconds, not every pass", 1, video.reads.size());
            glass.blur.step(1060);
            assertEquals(2, video.reads.size());
            assertEquals("the video was found once", 1, finds);
        }
    }

    @Test
    public void aStillPictureIsReadFarLessOften() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            long now = 1000;
            for (int i = 0; i < GlassVideoBlur.STILL_SAMPLES + 1; i++) {
                glass.blur.step(now);
                now += GlassVideoBlur.SAMPLE_MS;
            }
            int reads = video.reads.size();
            glass.blur.step(now);
            assertEquals("the picture has stopped, so the next read waits", reads, video.reads.size());
            glass.blur.step(now + GlassVideoBlur.STILL_MS);
            assertEquals(reads + 1, video.reads.size());
        }
    }

    @Test
    public void withNothingToReadTheGlassStaysPlainAndTheLoopKeepsLooking() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            Settings.GLASS_VIDEO_BLUR.save(true);
            GlassVideoBlur.finder = view -> {
                finds++;
                return null;
            };
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            glass.blur.step(1000);
            assertEquals(1, finds);
            assertFalse("no surface found, no picture", glass.blur.hasFrame());
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));

            // A video the pill is not over reads as nothing too.
            GlassVideoBlur.finder = view -> new Video(new Rect(0, 1000, WIDTH, 2400));
            glass.blur.step(3000);
            assertFalse(glass.blur.hasFrame());
        }
    }

    @Test
    public void readsThatKeepFailingGiveThePillBackToThePlainGlassForAWhile() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            Settings.GLASS_VIDEO_BLUR.save(true);
            video.answer = false;
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            long now = 1000;
            for (int i = 0; i < GlassVideoBlur.MAX_FAILURES; i++) {
                glass.blur.step(now);
                now += GlassVideoBlur.SAMPLE_MS;
            }
            int reads = video.reads.size();
            assertEquals(GlassVideoBlur.MAX_FAILURES, reads);
            assertFalse(glass.blur.hasFrame());
            glass.blur.step(now);
            assertEquals("waiting before the next try", reads, video.reads.size());
            video.answer = true;
            glass.blur.step(now + GlassVideoBlur.RETRY_MS);
            assertEquals(reads + 1, video.reads.size());
            assertTrue(glass.blur.hasFrame());
        }
    }

    @Test
    public void theLoopStopsWhenTheBarIsHiddenTheSwitchGoesOffOrAnotherBackgroundTakesOver() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View bar = bar(controller.get());
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);

            glass.blur.start(bar);
            bar.setVisibility(View.GONE);
            glass.blur.step(1000);
            assertFalse("a hidden bar is not sampled", glass.blur.sampling());
            assertEquals(0, video.reads.size());

            bar.setVisibility(View.VISIBLE);
            glass.blur.start(bar);
            assertTrue(glass.blur.sampling());
            Settings.GLASS_VIDEO_BLUR.save(false);
            glass.blur.step(2000);
            assertFalse("switch off", glass.blur.sampling());
            assertEquals(0, video.reads.size());

            Settings.GLASS_VIDEO_BLUR.save(true);
            glass.blur.start(bar);
            PausedProcess.set(true);
            glass.blur.step(3000);
            assertFalse("Hushfeed paused", glass.blur.sampling());
            PausedProcess.set(false);

            glass.blur.start(bar);
            ((Bar) bar).focused = false;
            glass.blur.step(3500);
            assertFalse("the window lost focus", glass.blur.sampling());
            ((Bar) bar).focused = true;

            glass.blur.start(bar);
            bar.setBackground(new ColorDrawable(Color.BLACK));
            glass.blur.step(4000);
            assertFalse("TikTok's own background came back", glass.blur.sampling());
            assertEquals(0, video.reads.size());
        }
    }

    /**
     * A LIVE preview in For You plays in a TextureView, which PixelCopy can't read (PR #259). With
     * no SurfaceView on screen the blur reads it through its own copy, an eighth of its size, and
     * cuts the pill's strip from that, the sample's own size so nothing is stretched.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aTextureViewPlayerIsReadWhenNoSurfaceViewIsThere() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            Player player = new Player(activity);
            root.addView(player, new FrameLayout.LayoutParams(WIDTH, 2400));
            FrameLayout bar = new Bar(activity);
            root.addView(bar, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
            activity.setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, WIDTH, 2400);

            GlassVideoBlur.Source source = GlassVideoBlur.findSource(bar);
            assertNotNull(source);
            Rect video = source.bounds();
            assertEquals(GlassVideoBlur.boundsInWindow(player), video);
            assertEquals(WIDTH / GlassVideoBlur.SAMPLE_DIVISOR, source.bufferWidth());
            assertEquals(2400 / GlassVideoBlur.SAMPLE_DIVISOR, source.bufferHeight());

            Rect pill = new Rect(54, video.top + 2250, 1026, video.top + 2380);
            Rect from = GlassVideoBlur.sourceRect(pill, video, source.bufferWidth(), source.bufferHeight());
            int[] size = GlassVideoBlur.sampleSize(pill.width(), pill.height());
            assertEquals(size[0], from.width(), 1);
            assertEquals(size[1], from.height(), 1);
            Bitmap sample = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
            boolean[] copied = {false};
            source.read(from, sample, done -> copied[0] = done);
            assertTrue(copied[0]);
            assertEquals("the bottom of the picture, where the pill sits",
                    Color.BLUE, sample.getPixel(size[0] / 2, size[1] / 2));
            assertTrue(source.current());

            player.available = false;
            assertFalse("the player let its picture go", source.current());
            source.read(from, sample, done -> copied[0] = done);
            assertFalse(copied[0]);
            assertNull("nothing to read, so the plain glass stays", GlassVideoBlur.findSource(bar));
        }
    }

    /**
     * With Play SDR instead of HDR every feed video plays in a TextureView. Reading it with
     * getBitmap made the main thread wait for the render thread 20 times a second, which doubled
     * the slow frames with the blur on (#698). The frame is copied off the main thread now and
     * answered later; a copy that's refused is read by getBitmap after all, and once refused that
     * many times in a row the copy isn't asked again.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aTextureViewIsCopiedWithoutHoldingTheMainThread() {
        List<GlassVideoBlur.Copied> asked = new ArrayList<>();
        GlassVideoBlur.textureCopy = (view, frame, copied) -> {
            frame.eraseColor(Color.GREEN);
            asked.add(copied);
            return true;
        };
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            Player player = new Player(activity);
            root.addView(player, new FrameLayout.LayoutParams(WIDTH, 2400));
            FrameLayout bar = new Bar(activity);
            root.addView(bar, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
            activity.setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, WIDTH, 2400);

            GlassVideoBlur.Source source = GlassVideoBlur.findSource(bar);
            assertNotNull(source);
            Rect video = source.bounds();
            Rect pill = new Rect(54, video.top + 2250, 1026, video.top + 2380);
            Rect from = GlassVideoBlur.sourceRect(pill, video, source.bufferWidth(), source.bufferHeight());
            int[] size = GlassVideoBlur.sampleSize(pill.width(), pill.height());
            Bitmap sample = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
            Boolean[] copied = {null};

            source.read(from, sample, done -> copied[0] = done);
            assertEquals("the copy was asked for", 1, asked.size());
            assertNull("the read answered before the copy did", copied[0]);
            asked.get(0).copied(android.view.PixelCopy.SUCCESS);
            assertEquals(Boolean.TRUE, copied[0]);
            assertEquals("the strip came from the copy", Color.GREEN, sample.getPixel(size[0] / 2, size[1] / 2));
            assertEquals("the main thread waited on getBitmap", 0, player.bitmapReads);

            for (int i = 1; i <= GlassVideoBlur.MAX_REFUSALS; i++) {
                copied[0] = null;
                source.read(from, sample, done -> copied[0] = done);
                asked.get(asked.size() - 1).copied(android.view.PixelCopy.ERROR_SOURCE_NO_DATA);
                assertEquals("a refused copy is read another way", Boolean.TRUE, copied[0]);
                assertEquals(Color.BLUE, sample.getPixel(size[0] / 2, size[1] / 2));
                assertEquals(i, player.bitmapReads);
            }
            int asks = asked.size();
            source.read(from, sample, done -> copied[0] = done);
            assertEquals("the copy was asked again after refusing every time", asks, asked.size());
            assertEquals(GlassVideoBlur.MAX_REFUSALS + 1, player.bitmapReads);
        } finally {
            GlassVideoBlur.resetTextureCopy();
        }
    }

    /**
     * The caption, sound line and shade TikTok lays over the video's bottom are views drawn
     * before the bar. The pill drew the blurred video over them, so text running under the bar
     * vanished at the pill's edge instead of blurring with the video (#573). The views under the
     * pill are drawn into its strip now, each where it shows in the window, in the order the
     * window draws them; the bar's own tabs, anything drawn over the bar, anything away from the
     * pill and the video's own surface stay out.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theViewsUnderThePillAreDrawnIntoItsStripWhereTheyShow() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            View banner = new View(activity);
            banner.setBackgroundColor(Color.GREEN);
            root.addView(banner, new FrameLayout.LayoutParams(WIDTH, 100));
            FrameLayout feed = new FrameLayout(activity);
            feed.addView(new android.view.SurfaceView(activity), new FrameLayout.LayoutParams(WIDTH, 2400));
            View caption = new View(activity);
            caption.setBackgroundColor(Color.RED);
            FrameLayout.LayoutParams under = new FrameLayout.LayoutParams(400, 60);
            under.leftMargin = 100;
            under.topMargin = 2300;
            feed.addView(caption, under);
            root.addView(feed, new FrameLayout.LayoutParams(WIDTH, 2400));
            View gone = new View(activity);
            gone.setVisibility(View.GONE);
            root.addView(gone, new FrameLayout.LayoutParams(WIDTH, 2400));
            View raised = new View(activity);
            raised.setElevation(10f);
            root.addView(raised, new FrameLayout.LayoutParams(WIDTH, 2400));

            FrameLayout tabs = new FrameLayout(activity);
            FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(WIDTH, HEIGHT);
            bottom.topMargin = 2400 - HEIGHT;
            View shade = new View(activity);
            shade.setBackgroundColor(Color.BLACK);
            FrameLayout.LayoutParams right = new FrameLayout.LayoutParams(WIDTH - 600, HEIGHT);
            right.leftMargin = 600;
            tabs.addView(shade, right);
            FrameLayout bar = new Bar(activity);
            View homeTab = new View(activity);
            homeTab.setBackgroundColor(Color.BLUE);
            bar.addView(homeTab, new FrameLayout.LayoutParams(216, HEIGHT));
            tabs.addView(bar, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
            root.addView(tabs, bottom);
            View popup = new View(activity);
            popup.setBackgroundColor(Color.YELLOW);
            root.addView(popup, new FrameLayout.LayoutParams(WIDTH, 2400));
            activity.setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, WIDTH, 2400);

            // The window's decor puts the content a title bar's height down, so the window
            // positions below are the root's plus its own offset.
            int[] origin = new int[2];
            root.getLocationInWindow(origin);
            Rect pill = new Rect(54, 10, 1026, 140);
            android.graphics.Matrix toPill = new android.graphics.Matrix();
            Rect pillInWindow = new Rect();
            assertTrue(GlassVideoBlur.windowToPill(bar, pill, toPill, pillInWindow));
            assertEquals(new Rect(54 + origin[0], 2260 + origin[1], 1026 + origin[0], 2390 + origin[1]), pillInWindow);
            List<View> behind = GlassVideoBlur.viewsBehind(bar, pillInWindow);
            assertEquals("the feed, then the shade beside the bar", java.util.Arrays.asList(feed, shade), behind);

            Bitmap strip = Bitmap.createBitmap(pill.width(), pill.height(), Bitmap.Config.ARGB_8888);
            GlassVideoBlur.drawViews(new Canvas(strip), behind, toPill);
            // The caption sits at 100 to 500 across and 2300 to 2360 down the root: 46 to 446
            // and 40 to 100 in the strip. The Home tab over its left end is the bar's own.
            assertEquals("the caption isn't in the strip", Color.RED, strip.getPixel(250, 70));
            assertEquals("the bar's own tab went into the strip", Color.RED, strip.getPixel(100, 70));
            assertEquals("the shade isn't in the strip", Color.BLACK, strip.getPixel(800, 70));
            assertEquals("past the caption, the video shows", 0, Color.alpha(strip.getPixel(500, 20)));

            // Mid-swipe the feed is lifted, and the caption with it, out from under the pill.
            feed.setTranslationY(-200f);
            strip.eraseColor(0);
            GlassVideoBlur.drawViews(new Canvas(strip), GlassVideoBlur.viewsBehind(bar, pillInWindow), toPill);
            assertEquals("the caption stayed where it was before the swipe", 0, Color.alpha(strip.getPixel(250, 70)));
        }
    }

    /**
     * The loop reads about 20 times a second, and twice once the picture has stopped, but it woke
     * on every frame the screen could draw to see whether it was time yet (#759).
     */
    @Test
    public void theLoopWakesOnlyWhenTheNextReadIsDue() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Bar bar = (Bar) bar(controller.get());
            // Frames 8 ms apart, as on a fast screen. Left alone, one asked for from a frame comes at
            // once, and a loop that asks on every frame would never let the looper go idle.
            org.robolectric.shadows.ShadowChoreographer.setPaused(true);
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(FRAME_MS));
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            bar.focusAsks = 0;
            frames(400);
            assertTrue("reads in 400 ms: " + video.reads.size(), video.reads.size() >= 7);
            assertTrue(bar.focusAsks + " wakes for " + video.reads.size() + " reads",
                    bar.focusAsks <= video.reads.size() + 1);

            // The stub's strip never changes, so by now the picture counts as stopped.
            frames(1000);
            int reads = video.reads.size();
            bar.focusAsks = 0;
            frames(5000);
            assertEquals("a stopped picture's reads in 5 seconds", 10, video.reads.size() - reads, 1);
            assertEquals("a stopped picture's wakes in 5 seconds", 10, bar.focusAsks, 1);

            bar.focused = false;
            frames(1000);
            assertFalse("the loop outlived the window's focus", glass.blur.sampling());
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(1));
        }
    }

    /** A 120 Hz screen's time between two frames. */
    private static final int FRAME_MS = 8;

    /**
     * Runs the main looper frame by frame. Paused, Robolectric's choreographer gives the one frame
     * that was asked for as the clock passes it, so a single long idle is a single frame.
     */
    private static void frames(int millis) {
        for (int at = 0; at < millis; at += FRAME_MS) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(
                    FRAME_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    /**
     * The video is looked for again every second, and each find made another bitmap to copy the
     * whole picture into, the same size as the one it dropped (#759). A player that moved or
     * changed its size still gets a new one.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theSameVideoFoundAgainKeepsItsBitmap() {
        GlassVideoBlur.finder = realFinder;
        GlassVideoBlur.textureCopy = (view, frame, copied) -> {
            copied.copied(android.view.PixelCopy.SUCCESS);
            return true;
        };
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            Player player = new Player(activity);
            root.addView(player, new FrameLayout.LayoutParams(WIDTH, 2400));
            FrameLayout bar = new Bar(activity);
            bar.setBackground(new ColorDrawable(Color.BLACK));
            FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(WIDTH, HEIGHT);
            low.topMargin = 2000;
            root.addView(bar, low);
            activity.setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, WIDTH, 2400);
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));

            int made = GlassVideoBlur.framesMade;
            long now = 1000;
            for (int i = 0; i < 5; i++) {
                glass.blur.step(now);
                now += GlassVideoBlur.FIND_MS;
            }
            assertEquals("the video was read each time", 5, glass.blur.reads);
            assertEquals("bitmaps for one video found five times", 1, GlassVideoBlur.framesMade - made);

            player.layout(0, 0, WIDTH, 2300);
            glass.blur.step(now);
            assertEquals("a player of another size needs its own", 2, GlassVideoBlur.framesMade - made);
        } finally {
            GlassVideoBlur.resetTextureCopy();
        }
    }

    /**
     * A swipe carries the video past the bar. Every read on its way searched the window again and
     * copied the picture on the thread that draws the swipe (#797), and the pill went back to plain
     * glass until each copy came in. The strip is cut from the picture already read while the video
     * moves, at the place it has moved to, and the video is read again once it rests.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aVideoOnTheMoveIsCutFromThePictureAlreadyRead() {
        int[] searches = {0};
        GlassVideoBlur.finder = bar -> {
            searches[0]++;
            return realFinder.find(bar);
        };
        GlassVideoBlur.textureCopy = (view, frame, copied) -> {
            // Red, with its bottom half blue.
            frame.eraseColor(Color.RED);
            Paint blue = new Paint();
            blue.setColor(Color.BLUE);
            new Canvas(frame).drawRect(0, frame.getHeight() / 2f, frame.getWidth(), frame.getHeight(), blue);
            copied.copied(android.view.PixelCopy.SUCCESS);
            return true;
        };
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            Player player = new Player(activity);
            root.addView(player, new FrameLayout.LayoutParams(WIDTH, 2400));
            Bar bar = new Bar(activity);
            bar.setBackground(new ColorDrawable(Color.BLACK));
            FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(WIDTH, HEIGHT);
            low.topMargin = 1000;
            root.addView(bar, low);
            activity.setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, WIDTH, 2400);
            Settings.GLASS_VIDEO_BLUR.save(true);
            SeeThroughBottomBar.setBackgroundClear(bar, true, true, true, false, true);
            SeeThroughBottomBar.GlassBackground glass = (SeeThroughBottomBar.GlassBackground) bar.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            long now = 1000;
            glass.blur.step(now);
            assertTrue(glass.blur.hasFrame());
            assertEquals(1, glass.blur.reads);
            assertEquals("the pill starts over the top half", Color.RED, glass.blur.samplePixel());

            for (int up : new int[]{300, 600, 900}) {
                player.setTranslationY(-up);
                bar.invalidations = 0;
                glass.blur.step(now += GlassVideoBlur.SAMPLE_MS);
                assertTrue("the pill went back to plain glass " + up + " px in", glass.blur.hasFrame());
                assertEquals("the strip wasn't drawn again", 1, bar.invalidations);
            }
            assertEquals("the video was read on its way", 1, glass.blur.reads);
            assertEquals("the window was searched on its way", 1, searches[0]);
            assertEquals("the strip stayed where the video was", Color.BLUE, glass.blur.samplePixel());

            glass.blur.step(now += GlassVideoBlur.SAMPLE_MS);
            assertEquals("a video at rest is read", 2, glass.blur.reads);

            // Off the pill altogether: the window is searched, and nothing stays in the glass.
            player.setTranslationY(-2300);
            glass.blur.step(now + GlassVideoBlur.SAMPLE_MS);
            assertEquals(2, searches[0]);
            assertFalse("the video that left stayed in the pill", glass.blur.hasFrame());
        } finally {
            GlassVideoBlur.resetTextureCopy();
        }
    }

    /**
     * The strip is blurred small enough for one pass each way, whatever the phone's density and
     * the strength picked. A power of two each time: any other size leaves a rounding difference
     * in the place Android works out for the SurfaceView drawn into the strip, and moves the video.
     */
    @Test
    public void theStripIsBlurredSmallAndByAPowerOfTwo() {
        for (float density : new float[]{1f, 1.5f, 2f, 2.8125f, 3f, 3.5f, 4f}) {
            for (String strength : new String[]{"light", "standard", "strong"}) {
                float blur = GlassVideoBlur.blurDp(strength) * density;
                int by = GlassVideoBlur.shrink(blur);
                assertTrue(strength + " at " + density + " is blurred by " + blur / by,
                        blur / by <= GlassVideoBlur.ONE_PASS_BLUR);
                assertEquals(by + " isn't a power of two", 0, by & by - 1);
                assertTrue("blurred smaller than it has to be", by == 1 || blur / by * 2 > GlassVideoBlur.ONE_PASS_BLUR);
            }
        }
        assertEquals("a blur that small keeps its own size", 1, GlassVideoBlur.shrink(3f));
        assertEquals("the widest one stops at a sixteenth", 16, GlassVideoBlur.shrink(1000f));
    }

    /**
     * Share sheet blur 100 on a screen copy: its strip is stretched sixteen times, so it gets a
     * blur of 1.75 stretches over it (#784's grid of squares over a plain wall, then the blobs
     * left under the bright header text). The bar's strip keeps no layer of its own (#797).
     */
    @Test
    public void aScreenCopyIsSoftenedWiderThanItsStretch() {
        int by = GlassVideoBlur.shrink(GlassSheets.windowBlurPx(100, 2.8125f));
        assertEquals(16, by);
        assertEquals(28f, GlassVideoBlur.softenPx(by, true), 0f);
        assertEquals(14f, GlassVideoBlur.softenPx(8, true), 0f);
        assertEquals("the glass bar keeps its strip without a layer", 0f,
                GlassVideoBlur.softenPx(GlassVideoBlur.shrink(GlassVideoBlur.BLUR_DP * 2.8125f), false), 0f);
        assertEquals("a strip stretched twice shows no grid", 0f, GlassVideoBlur.softenPx(2, true), 0f);
    }

    /** A TextureView player whose picture the test paints: red, with a blue band along its bottom tenth. */
    private static final class Player extends TextureView {
        boolean available = true;
        /** getBitmap calls, each one a wait on the main thread for the render thread's copy. */
        int bitmapReads;

        Player(Activity activity) {
            super(activity);
        }

        @Override public boolean isAvailable() {
            return available;
        }

        @Override public Bitmap getBitmap(Bitmap bitmap) {
            bitmapReads++;
            bitmap.eraseColor(Color.RED);
            Paint blue = new Paint();
            blue.setColor(Color.BLUE);
            new Canvas(bitmap).drawRect(0, bitmap.getHeight() * 0.9f, bitmap.getWidth(), bitmap.getHeight(), blue);
            return bitmap;
        }
    }

    /** A bar whose window focus the test sets, since Robolectric never gives a window focus. */
    private static final class Bar extends FrameLayout {
        boolean focused = true;
        int invalidations;
        /** Asked once a pass of the loop. */
        int focusAsks;

        Bar(Activity activity) {
            super(activity);
        }

        @Override public boolean hasWindowFocus() {
            focusAsks++;
            return focused;
        }

        @Override public void invalidate() {
            invalidations++;
            super.invalidate();
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aFailedLayerCannotDisableTheOtherCaptionsOrTheNextPost() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        int[] calls = {0};
        View broken = new View(activity) {
            @Override public void draw(Canvas canvas) {
                calls[0]++;
                canvas.translate(350, 0);
                throw new IllegalStateException("detached while being drawn");
            }
        };
        android.widget.TextView caption = new android.widget.TextView(activity);
        caption.setText("Caption");
        caption.setTextSize(24);
        caption.setTextColor(Color.WHITE);
        caption.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(96, View.MeasureSpec.EXACTLY));
        caption.layout(0, 0, 320, 96);
        Bitmap pixels = Bitmap.createBitmap(320, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(pixels);
        Bitmap empty = pixels.copy(Bitmap.Config.ARGB_8888, false);
        try {
            int saved = canvas.getSaveCount();
            GlassVideoBlur.drawViewsOnce(canvas, List.of(broken, caption), new android.graphics.Matrix());
            assertEquals(saved, canvas.getSaveCount());
            assertFalse("another layer hid the caption", pixels.sameAs(empty));
            GlassVideoBlur.drawViewsOnce(canvas, List.of(broken), new android.graphics.Matrix());
            assertEquals("do not retry every frame", 1, calls[0]);
            pixels.eraseColor(0);
            GlassVideoBlur.drawViewsOnce(canvas, List.of(caption), new android.graphics.Matrix());
            assertFalse("the next post was still missing", pixels.sameAs(empty));
            org.robolectric.shadows.ShadowSystemClock.advanceBy(
                    java.time.Duration.ofMillis(GlassVideoBlur.RETRY_MS));
            GlassVideoBlur.drawViewsOnce(canvas, List.of(broken), new android.graphics.Matrix());
            assertEquals("a recycled layer can draw again", 2, calls[0]);
        } finally {
            GlassVideoBlur.resetCaptureForTests();
        }
    }

    /** A bar with a dark background of TikTok's, laid out along the bottom of a window. */
    private static View bar(Activity activity) {
        FrameLayout root = new FrameLayout(activity);
        FrameLayout bar = new Bar(activity);
        bar.setBackground(new ColorDrawable(Color.BLACK));
        root.addView(bar, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, 2400);
        return bar;
    }
}
