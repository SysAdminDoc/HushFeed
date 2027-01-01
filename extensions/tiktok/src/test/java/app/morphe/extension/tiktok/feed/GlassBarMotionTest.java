package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * Glass bar motion (#573): the switch, how far the glass squishes for a feed's speed and how it
 * settles, the swell and the light under a held finger, and the glass following a real pager's
 * scroll frame by frame and coming back to rest after it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GlassBarMotionTest {
    private static final float DELTA = 0.0001f;
    private static final int W = 400, H = 100;
    private static final Rect PILL = new Rect(20, 10, 380, 90);

    private ActivityController<Activity> owner;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @After
    public void tearDown() {
        PausedProcess.set(false);
        Settings.GLASS_BAR_MOTION.save(false);
        Settings.GLASS_BAR_SHRINK.save(false);
        Settings.GLASS_TAB_SLIDE.save(false);
        if (owner != null) owner.pause().stop().destroy();
    }

    @Test
    public void theSwitchStartsOffAndTakesNoRestart() {
        assertEquals("glass_bar_motion", Settings.GLASS_BAR_MOTION.key);
        assertFalse(Settings.GLASS_BAR_MOTION.defaultValue);
        assertFalse("read on each frame, so no restart", Settings.GLASS_BAR_MOTION.rebootApp);
        assertFalse("off to begin with", GlassBarMotion.wanted());
        Settings.GLASS_BAR_MOTION.save(true);
        assertTrue(GlassBarMotion.wanted());
        PausedProcess.set(true);
        assertFalse("Pause Hushfeed turns it off", GlassBarMotion.wanted());
    }

    @Test
    @Config(sdk = 32)
    public void belowAndroid13TheGlassStaysStill() {
        Settings.GLASS_BAR_MOTION.save(true);
        assertFalse(GlassBarMotion.supported());
        assertFalse(GlassBarMotion.wanted());
        View bar = new View(RuntimeEnvironment.getApplication());
        GlassBarMotion.press(bar, true, 100f);
        assertEquals(-1, GlassBarMotion.transform(new Canvas(blank()), bar, PILL, SystemClock.uptimeMillis() + 500));
    }

    @Test
    public void aFasterFeedSquishesTheGlassMoreUpToItsLimit() {
        assertEquals("a feed creeping under a finger", 0f, GlassBarMotion.squishFor(0.9f, 3f), DELTA);
        assertEquals("a still feed", 0f, GlassBarMotion.squishFor(0f, 3f), DELTA);
        assertEquals("no number", 0f, GlassBarMotion.squishFor(Float.NaN, 3f), DELTA);
        float half = (GlassBarMotion.SQUISH_FROM + GlassBarMotion.SQUISH_FULL) / 2f;
        assertEquals("halfway", GlassBarMotion.SQUISH_MAX / 2f, GlassBarMotion.squishFor(half * 3f, 3f), DELTA);
        assertEquals("either way", GlassBarMotion.squishFor(half * 3f, 3f), GlassBarMotion.squishFor(-half * 3f, 3f), DELTA);
        assertEquals("full", GlassBarMotion.SQUISH_MAX, GlassBarMotion.squishFor(GlassBarMotion.SQUISH_FULL * 3f, 3f), DELTA);
        assertEquals("never past full", GlassBarMotion.SQUISH_MAX, GlassBarMotion.squishFor(100f, 3f), DELTA);
        assertTrue("the same pixels are slower on a denser screen",
                GlassBarMotion.squishFor(6f, 3f) < GlassBarMotion.squishFor(6f, 2f));
    }

    @Test
    public void theSquishComesOnQuicklyAndSettlesToRest() {
        float max = GlassBarMotion.SQUISH_MAX;
        assertEquals("no time, no change", 0.05f, GlassBarMotion.follow(0.05f, max, 0), DELTA);
        float rise = GlassBarMotion.follow(0f, max, 16);
        float fall = max - GlassBarMotion.follow(max, 0f, 16);
        assertTrue("one frame in, rising " + rise + " not quicker than settling " + fall, rise > fall);
        assertTrue("overshot", GlassBarMotion.follow(0f, max, 10_000) <= max);
        float level = max;
        int frames = 0;
        while (level > 0f && frames < 200) {
            level = GlassBarMotion.follow(level, 0f, 16);
            frames++;
        }
        assertEquals("never came to rest", 0f, level, 0f);
        assertTrue("settled in " + frames + " frames", frames < 60);
    }

    @Test
    public void aSquishIsFlatterAndWiderAndAHeldPillIsLarger() {
        assertEquals(1f, GlassBarMotion.scaleX(0f, 0f), DELTA);
        assertEquals(1f, GlassBarMotion.scaleY(0f, 0f), DELTA);
        float max = GlassBarMotion.SQUISH_MAX;
        assertEquals(1f - max, GlassBarMotion.scaleY(max, 0f), DELTA);
        assertEquals(1f + GlassBarMotion.SQUISH_WIDEN * max, GlassBarMotion.scaleX(max, 0f), DELTA);
        assertEquals(1f + GlassBarMotion.PRESS_SWELL, GlassBarMotion.scaleX(0f, 1f), DELTA);
        assertEquals(1f + GlassBarMotion.PRESS_SWELL, GlassBarMotion.scaleY(0f, 1f), DELTA);
        assertTrue("a wobble back dips below its size", GlassBarMotion.scaleY(0f, -0.2f) < 1f);
    }

    @Test
    public void theLightUnderAFingerFollowsThePress() {
        assertEquals(0, GlassBarMotion.glowAlpha(GlassBarMotion.PRESS_GLOW, 0f, 255));
        assertEquals(Color.alpha(GlassBarMotion.PRESS_GLOW), GlassBarMotion.glowAlpha(GlassBarMotion.PRESS_GLOW, 1f, 255));
        assertEquals(Color.alpha(GlassBarMotion.PRESS_GLOW) / 2, GlassBarMotion.glowAlpha(GlassBarMotion.PRESS_GLOW, 0.5f, 255));
        assertEquals("a wobble back lights nothing", 0, GlassBarMotion.glowAlpha(GlassBarMotion.PRESS_GLOW, -0.2f, 255));
        assertEquals("a faded bar lights nothing", 0, GlassBarMotion.glowAlpha(GlassBarMotion.PRESS_GLOW, 1f, 0));
    }

    @Test
    public void aHeldFingerSwellsTheGlassAndLightsItWhereItIs() {
        View bar = new View(RuntimeEnvironment.getApplication());
        long later = SystemClock.uptimeMillis() + SeeThroughBottomBar.LIQUID_PRESS_MS + 10;
        GlassBarMotion.press(bar, true, 60f);
        assertEquals("the switch is off", -1, GlassBarMotion.transform(new Canvas(blank()), bar, PILL, later));

        Settings.GLASS_BAR_MOTION.save(true);
        GlassBarMotion.press(bar, true, 60f);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SeeThroughBottomBar.LIQUID_PRESS_MS + 10));
        long held = SystemClock.uptimeMillis();
        float[] scale = scale(bar, held);
        assertEquals(1f + GlassBarMotion.PRESS_SWELL, scale[0], DELTA);
        assertEquals(1f + GlassBarMotion.PRESS_SWELL, scale[1], DELTA);

        Bitmap lit = blank();
        GlassBarMotion.glow(new Canvas(lit), bar, PILL, 40f, false, 255, held);
        int under = Color.red(lit.getPixel(60, PILL.centerY())), far = Color.red(lit.getPixel(370, PILL.centerY()));
        assertTrue("no light under the finger: " + under, under > 40);
        assertTrue("the light under the finger " + under + " no brighter than across the bar " + far, under > far + 20);
        assertEquals("lit outside the pill", Color.BLACK, lit.getPixel(60, 2));

        GlassBarMotion.press(bar, false, Float.NaN);
        float springing = scale(bar, held + 100)[1];
        assertTrue("let go, it snapped back: " + springing, springing != 1f && springing < 1f + GlassBarMotion.PRESS_SWELL);
        long rest = held + SeeThroughBottomBar.LIQUID_RELEASE_MS + 10;
        assertEquals("let go, it never came back", -1, GlassBarMotion.transform(new Canvas(blank()), bar, PILL, rest));
        Bitmap after = blank();
        GlassBarMotion.glow(new Canvas(after), bar, PILL, 40f, false, 255, rest);
        assertTrue("let go, it stayed lit", after.sameAs(blank()));
    }

    /**
     * A real pager scrolled a step each frame: the glass squishes while it moves, asks for each
     * next frame while it does, and comes back flat once the feed stops. A jump of a whole page
     * in one frame is the pager being rebuilt, not a scroll.
     */
    @Test
    public void theGlassFollowsTheFeedsScrollAndComesBackToRest() {
        Settings.GLASS_BAR_MOTION.save(true);
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        Activity activity = owner.get();
        FrameLayout root = new FrameLayout(activity);
        View pager = new View(activity);
        root.addView(pager, new FrameLayout.LayoutParams(W, 2000));
        LinearLayout bar = new LinearLayout(activity);
        root.addView(bar, new FrameLayout.LayoutParams(W, H));
        activity.setContentView(root);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        pager.layout(0, 0, W, 2000);
        assertTrue(pager.isAttachedToWindow());

        float density = 3f;
        long now = 1_000;
        GlassBarMotion.followFeed(bar, pager);
        assertFalse("still before the first scroll", GlassBarMotion.frame(bar, now, density));
        // 3 dp a ms, a quick swipe.
        for (int i = 1; i <= 6; i++) {
            pager.scrollTo(0, i * 144);
            now += 16;
            assertTrue("frame " + i + " of the scroll didn't ask for the next", GlassBarMotion.frame(bar, now, density));
        }
        float[] squished = scale(bar, now);
        assertTrue("the glass isn't flatter mid-scroll: " + squished[1], squished[1] < 0.95f);
        assertTrue("the glass isn't wider mid-scroll: " + squished[0], squished[0] > 1f);

        int frames = 0;
        while (GlassBarMotion.frame(bar, now += 16, density) && frames < 200) frames++;
        assertTrue("took " + frames + " frames to settle", frames < 60);
        float[] settled = scale(bar, now);
        assertEquals("not back to rest", 1f, settled[1], DELTA);

        pager.scrollTo(0, pager.getScrollY() + 2000);
        GlassBarMotion.frame(bar, now += 16, density);
        assertEquals("a page's jump squished the glass", 1f, scale(bar, now)[1], DELTA);

        GlassBarMotion.followFeed(bar, null);
        pager.scrollTo(0, pager.getScrollY() + 144);
        assertFalse("off the feed, the pager still moved the glass", GlassBarMotion.frame(bar, now += 16, density));
    }

    /**
     * A slide that ends on another tab opens its page, and TikTok gives the bar that page's
     * background inside the tab's click. The slide lets go right after, found no glass on the bar
     * and dropped it, so the pill came back swollen and lit until the next touch (#787).
     */
    @Test
    public void aSlideThatOpensAnotherPageStillLetsTheGlassGo() {
        Settings.GLASS_BAR_MOTION.save(true);
        Settings.GLASS_TAB_SLIDE.save(true);
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        Activity activity = owner.get();
        Utils.setContext(activity);
        SeeThroughBottomBar.GlassLensBackground glass = new SeeThroughBottomBar.GlassLensBackground(
                activity.getResources().getDisplayMetrics().density);
        LinearLayout bar = new LinearLayout(activity);
        for (int i = 0; i < 5; i++) bar.addView(new View(activity), new LinearLayout.LayoutParams(216, 150));
        bar.getChildAt(1).setSelected(true);
        bar.getChildAt(3).setOnClickListener(tab -> bar.setBackground(new ColorDrawable(Color.BLACK)));
        bar.setBackground(glass);
        FrameLayout root = new FrameLayout(activity);
        root.addView(bar, new FrameLayout.LayoutParams(1080, 150));
        activity.setContentView(root);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        glass.setBounds(0, 0, 1080, 150);
        glass.draw(new Canvas(Bitmap.createBitmap(1080, 150, Bitmap.Config.ARGB_8888)));
        GlassTabSlide slide = GlassTabSlide.installedIn(activity.getWindow());
        assertTrue("no slide watches the window", slide != null && slide.bar() == bar);

        int[] at = new int[2];
        bar.getLocationOnScreen(at);
        float y = at[1] + glass.pillRect.centerY();
        float from = at[0] + 324, to = at[0] + 756;
        float slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        slide.onTouch(touch(MotionEvent.ACTION_DOWN, from, y), activity);
        slide.onTouch(touch(MotionEvent.ACTION_MOVE, from + slop + 5, y), activity);
        assertEquals(GlassTabSlide.SLIDING, slide.state());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SeeThroughBottomBar.LIQUID_PRESS_MS + 10));
        assertEquals("the finger didn't press the glass", 1f + GlassBarMotion.PRESS_SWELL,
                scale(bar, SystemClock.uptimeMillis())[1], DELTA);

        slide.onTouch(touch(MotionEvent.ACTION_UP, to, y), activity);
        assertTrue("the tab under the finger didn't open", bar.getBackground() instanceof ColorDrawable);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SeeThroughBottomBar.LIQUID_RELEASE_MS + 10));
        assertEquals("the glass stayed pressed after the finger let go", 1f,
                scale(bar, SystemClock.uptimeMillis())[1], DELTA);
    }

    /** #874: the whole bar, tabs included, gets smaller while a swipe moves the page and springs back after it. */
    @Test
    public void aSwipedPageShrinksTheWholeBarAndLetsItSpringBack() {
        Page page = new Page();
        frames(page, 3, true);
        assertEquals("a page that scrolls by itself, a LIVE's chat, leaves the bar alone", 1f, size(page), DELTA);
        page.touch(MotionEvent.ACTION_DOWN, 200, 600);
        page.touch(MotionEvent.ACTION_MOVE, 330, 560);
        frames(page, 3, true);
        assertEquals("a sideways swipe", 1f, size(page), DELTA);
        page.touch(MotionEvent.ACTION_UP, 330, 560);

        page.touch(MotionEvent.ACTION_DOWN, 200, 600);
        page.touch(MotionEvent.ACTION_MOVE, 210, 400);
        frames(page, 2, false);
        assertEquals("the page hasn't moved yet", 1f, size(page), DELTA);
        frames(page, 40, true);
        assertEquals("the glass", 1f - GlassBarMotion.SHRINK, size(page), 0.01f);
        assertEquals("the tabs with it", size(page), tabSize(page), DELTA);
        frames(page, 40, false);
        assertEquals("a finger resting on the page keeps it small", 1f - GlassBarMotion.SHRINK, size(page), 0.01f);

        page.touch(MotionEvent.ACTION_UP, 210, 400);
        frames(page, 10, true);
        assertEquals("still gliding", 1f - GlassBarMotion.SHRINK, size(page), 0.01f);
        float largest = 0f;
        for (int i = 0; i < 80; i++) {
            frames(page, 1, false);
            largest = Math.max(largest, size(page));
        }
        assertTrue("no bounce: " + largest, largest > 1.002f && largest < 1.03f);
        assertEquals("back at full size", 1f, size(page), DELTA);
        assertEquals(null, page.bar.getChildAt(0).getAnimationMatrix());
    }

    /** A page that never stops, or a switch turned off in between, doesn't leave the bar small. */
    @Test
    public void theBarNeverStaysSmall() {
        Page page = new Page();
        page.touch(MotionEvent.ACTION_DOWN, 200, 400);
        page.touch(MotionEvent.ACTION_MOVE, 200, 600);
        frames(page, 30, true);
        page.touch(MotionEvent.ACTION_UP, 200, 600);
        frames(page, 20, true);
        assertTrue(size(page) < 0.9f);
        frames(page, (int) (GlassBarMotion.GLIDE_MAX_MS / 16) + 60, true);
        assertEquals("a chat that goes on scrolling", 1f, size(page), DELTA);

        page.touch(MotionEvent.ACTION_DOWN, 200, 400);
        page.touch(MotionEvent.ACTION_MOVE, 200, 600);
        frames(page, 30, true);
        assertTrue(tabSize(page) < 0.9f);
        Settings.GLASS_BAR_SHRINK.save(false);
        frames(page, 1, true);
        assertEquals("the switch", 1f, size(page), DELTA);
        assertEquals(null, page.bar.getChildAt(0).getAnimationMatrix());

        Settings.GLASS_BAR_SHRINK.save(true);
        page.touch(MotionEvent.ACTION_DOWN, 200, 400);
        page.touch(MotionEvent.ACTION_MOVE, 200, 600);
        frames(page, 30, true);
        assertTrue(tabSize(page) < 0.9f);
        page.bar.setBackground(new ColorDrawable(Color.BLACK));
        Settings.GLASS_BAR_MOTION.save(false);
        frames(page, 1, true);
        assertEquals("another look", null, page.bar.getChildAt(0).getAnimationMatrix());
    }

    /** A page with the glass bar at its lower edge, its window watched the way the app's is. */
    private final class Page {
        final Activity activity;
        final LinearLayout bar;

        Page() {
            Settings.GLASS_BAR_MOTION.save(true);
            Settings.GLASS_BAR_SHRINK.save(true);
            owner = Robolectric.buildActivity(Activity.class).setup().visible();
            activity = owner.get();
            Utils.setContext(activity);
            SeeThroughBottomBar.GlassBackground glass = new SeeThroughBottomBar.GlassBackground(1f);
            bar = new LinearLayout(activity);
            for (int i = 0; i < 5; i++) bar.addView(new View(activity), new LinearLayout.LayoutParams(W / 5, H));
            bar.setBackground(glass);
            FrameLayout root = new FrameLayout(activity);
            FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, H);
            low.topMargin = 1000;
            root.addView(bar, low);
            activity.setContentView(root);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            glass.setBounds(0, 0, W, H);
            glass.draw(new Canvas(blank()));
            frames(this, 1, false);
        }

        void touch(int action, float x, float y) {
            activity.getWindow().getCallback().dispatchTouchEvent(GlassBarMotionTest.touch(action, x, y));
        }
    }

    /** {@code count} frames of {@code page}'s window, something in it scrolling or not. */
    private static void frames(Page page, int count, boolean scrolls) {
        for (int i = 0; i < count; i++) {
            SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 16);
            if (scrolls) ReflectionHelpers.callInstanceMethod(page.bar.getViewTreeObserver(), "dispatchOnScrollChanged");
            page.bar.getViewTreeObserver().dispatchOnPreDraw();
        }
    }

    private static float size(Page page) {
        return scale(page.bar, SystemClock.uptimeMillis())[1];
    }

    private static float tabSize(Page page) {
        Matrix matrix = page.bar.getChildAt(0).getAnimationMatrix();
        float[] values = new float[9];
        (matrix == null ? new Matrix() : matrix).getValues(values);
        return values[Matrix.MSCALE_X];
    }

    private static MotionEvent touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        return MotionEvent.obtain(now, now, action, x, y, 0);
    }

    /** The scale {@link GlassBarMotion#transform} gives the canvas for {@code bar} at {@code now}, width then height. */
    private static float[] scale(View bar, long now) {
        Canvas canvas = new Canvas(blank());
        int saved = GlassBarMotion.transform(canvas, bar, PILL, now);
        if (saved < 0) return new float[]{1f, 1f};
        float[] values = new float[9];
        Matrix matrix = canvas.getMatrix();
        matrix.getValues(values);
        canvas.restoreToCount(saved);
        return new float[]{values[Matrix.MSCALE_X], values[Matrix.MSCALE_Y]};
    }

    private static Bitmap blank() {
        Bitmap bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.BLACK);
        return bitmap;
    }
}
