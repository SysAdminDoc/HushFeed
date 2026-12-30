package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Floating bottom bar's pill stands {@link SeeThroughBottomBar#PILL_RISE_DP} above the bar (#646).
 * Every group the raised pill pokes out of has to let it show: the bar's parent, a parent no
 * taller than the bar (whose own parent then decides), and a padded parent the pill reaches into
 * the top padding of. The pill is drawn for real over a gray screen and read back where it rises.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FloatingPillRiseTest {
    private static final int GRAY = 0xFF808080;
    private static final int W = 1233, H = 900, BAR = 141;

    private Context context;
    private float density;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        density = context.getResources().getDisplayMetrics().density;
        Settings.GLASS_BAR_HEIGHT.save("standard");
    }

    @After
    public void tearDown() {
        Settings.GLASS_BAR_HEIGHT.save("standard");
        SeeThroughBottomBar.reset();
    }

    /** A bar wearing TikTok's black, to be given the pill. */
    private FrameLayout bar() {
        FrameLayout bar = new FrameLayout(context);
        bar.setBackgroundColor(Color.BLACK);
        return bar;
    }

    private static void lay(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    private static Bitmap drawn(View root) {
        Bitmap bitmap = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(GRAY);
        root.draw(new Canvas(bitmap));
        return bitmap;
    }

    private int rise() {
        return Math.round(SeeThroughBottomBar.PILL_RISE_DP * density);
    }

    /**
     * The bar in a wrapper exactly its height at the bottom of the screen: the wrapper's own
     * parent cut the wrapper, and with it the pill, at the bar's top, so only the part of the
     * pill inside the bar showed and its rounded top was shaved off.
     */
    @Test
    public void thePillsTopShowsWhenTheBarSitsInAWrapperOfItsOwnHeight() {
        FrameLayout screen = new FrameLayout(context);
        FrameLayout wrapper = new FrameLayout(context);
        FrameLayout bar = bar();
        wrapper.addView(bar, new FrameLayout.LayoutParams(W, BAR));
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, BAR);
        low.topMargin = H - BAR;
        screen.addView(wrapper, low);
        lay(screen, W, H);

        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        assertTrue(bar.getBackground() instanceof SeeThroughBottomBar.FloatingBackground);
        Bitmap shown = drawn(screen);
        int y = H - BAR - rise() / 2;
        assertNotEquals("the pill's top was cut off at the bar's top", GRAY, shown.getPixel(W / 2, y));
        assertEquals("drew above the pill", GRAY, shown.getPixel(W / 2, H - BAR - rise() - 2));
        assertFalse("the wrapper still clips the bar", wrapper.getClipChildren());
        assertFalse("the screen still cuts the wrapper at its top", screen.getClipChildren());

        SeeThroughBottomBar.setBackgroundClear(bar, false, false);
        assertTrue("the wrapper kept drawing past its children with no pill", wrapper.getClipChildren());
        assertTrue("the screen kept drawing past its children with no pill", screen.getClipChildren());
    }

    /**
     * The bar four boxes of its own height deep (#826): only three were ever opened, so the fourth
     * box's parent still cut the pill flat at the bar's top.
     */
    @Test
    public void thePillsTopShowsThroughFourBoxesOfTheBarsHeight() {
        FrameLayout screen = new FrameLayout(context);
        FrameLayout[] boxes = new FrameLayout[4];
        FrameLayout bar = bar();
        View inner = bar;
        for (int i = boxes.length - 1; i >= 0; i--) {
            boxes[i] = new FrameLayout(context);
            boxes[i].addView(inner, new FrameLayout.LayoutParams(W, BAR));
            inner = boxes[i];
        }
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, BAR);
        low.topMargin = H - BAR;
        screen.addView(boxes[0], low);
        lay(screen, W, H);

        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        assertNotEquals("the pill's top was cut off at the bar's top", GRAY,
                drawn(screen).getPixel(W / 2, H - BAR - rise() / 2));
        assertFalse("the screen still cuts the outer box at its top", screen.getClipChildren());

        SeeThroughBottomBar.setBackgroundClear(bar, false, false);
        assertTrue(screen.getClipChildren());
        for (FrameLayout box : boxes) assertTrue(box.getClipChildren());
    }

    /**
     * A box of the bar's height that clips itself to a rectangle at the bar's top cut the pill the
     * same way, whoever lets it out. The rectangle goes while the pill shows and comes back after.
     */
    @Test
    public void aClipRectangleAtTheBarsTopLetsThePillThrough() {
        FrameLayout screen = new FrameLayout(context);
        FrameLayout wrapper = new FrameLayout(context);
        wrapper.setClipBounds(new Rect(0, 0, W, BAR));
        FrameLayout bar = bar();
        wrapper.addView(bar, new FrameLayout.LayoutParams(W, BAR));
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, BAR);
        low.topMargin = H - BAR;
        screen.addView(wrapper, low);
        lay(screen, W, H);

        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        assertNotEquals("the box's clip rectangle cut the pill's top", GRAY,
                drawn(screen).getPixel(W / 2, H - BAR - rise() / 2));

        SeeThroughBottomBar.setBackgroundClear(bar, false, false);
        assertEquals(new Rect(0, 0, W, BAR), wrapper.getClipBounds());
    }

    /**
     * The report names a view drawn after the bar that covers where the pill stands, the one thing
     * no clipping switch can let through.
     */
    @Test
    public void theReportNamesAViewDrawnOverThePillsTop() {
        FrameLayout screen = new FrameLayout(context);
        FrameLayout bar = bar();
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, BAR);
        low.topMargin = H - BAR;
        screen.addView(bar, low);
        // A Space hides itself, so a plain box stands in for the view TikTok draws there.
        View over = new View(context);
        screen.addView(over, new FrameLayout.LayoutParams(W, H - BAR));
        lay(screen, W, H);

        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        String report = String.join("\n", SeeThroughBottomBar.RiseReport.INSTANCE.lines());
        assertTrue(report, report.contains("drawn over the pill's top: View " + W + "x" + (H - BAR)));
    }

    /**
     * The bar at the top of its parent's padding: the parent clips its children to its padding,
     * so the rise above the bar was cut there.
     */
    @Test
    public void thePillsTopShowsWhenTheBarSitsAtItsParentsTopPadding() {
        FrameLayout screen = new FrameLayout(context);
        int pad = 3 * rise();
        FrameLayout padded = new FrameLayout(context);
        padded.setPadding(0, pad, 0, 0);
        FrameLayout bar = bar();
        padded.addView(bar, new FrameLayout.LayoutParams(W, BAR));
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, BAR + pad);
        low.topMargin = H - BAR - pad;
        screen.addView(padded, low);
        lay(screen, W, H);
        assertTrue(padded.getClipToPadding());

        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        Bitmap shown = drawn(screen);
        assertNotEquals("the parent's padding cut the pill's top", GRAY, shown.getPixel(W / 2, H - BAR - rise() / 2));
        assertFalse(padded.getClipToPadding());
        assertTrue("the screen didn't have to stop clipping: the pill rises inside the padded parent",
                screen.getClipChildren());

        SeeThroughBottomBar.setBackgroundClear(bar, false, false);
        assertTrue("the padding kept letting children through with no pill", padded.getClipToPadding());
    }

    /**
     * TikTok's own layout on the S22: the bar's parent spans the whole feed, so it's the only
     * group that has to stop clipping, and nothing above it is touched.
     */
    @Test
    public void aParentWithRoomForThePillIsTheOnlyOneOpened() {
        FrameLayout window = new FrameLayout(context);
        FrameLayout feed = new FrameLayout(context);
        FrameLayout bar = bar();
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, BAR);
        low.topMargin = H - BAR;
        feed.addView(bar, low);
        window.addView(feed, new FrameLayout.LayoutParams(W, H));
        lay(window, W, H);

        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        assertNotEquals(GRAY, drawn(window).getPixel(W / 2, H - BAR - rise() / 2));
        assertFalse(feed.getClipChildren());
        assertTrue("a group the pill never reaches out of stopped clipping", window.getClipChildren());
    }

    /**
     * Before the bar has a place, only its parent opens, as it always did: a guess from an
     * unplaced bar could open groups that hold the feed's pager.
     */
    @Test
    public void anUnplacedBarOpensOnlyItsParent() {
        FrameLayout window = new FrameLayout(context);
        FrameLayout wrapper = new FrameLayout(context);
        FrameLayout bar = bar();
        wrapper.addView(bar);
        window.addView(wrapper);

        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        assertFalse(wrapper.getClipChildren());
        assertTrue(window.getClipChildren());
    }

    /**
     * A group TikTok had already stopped clipping keeps that when the pill goes: only what this
     * class opened is closed again.
     */
    @Test
    public void groupsTikTokOpenedItselfStayOpen() {
        FrameLayout screen = new FrameLayout(context);
        screen.setClipChildren(false);
        FrameLayout wrapper = new FrameLayout(context);
        FrameLayout bar = bar();
        wrapper.addView(bar, new FrameLayout.LayoutParams(W, BAR));
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, BAR);
        low.topMargin = H - BAR;
        screen.addView(wrapper, low);
        lay(screen, W, H);

        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        SeeThroughBottomBar.setBackgroundClear(bar, false, false);
        assertTrue(wrapper.getClipChildren());
        assertFalse("TikTok's own setting was changed", screen.getClipChildren());
    }

    /**
     * The pill's place over a phone's or a tablet's bar, at the densities phones ship with (2.0 to
     * 3.5, HyperOS's larger default display size included) and every Bottom bar height, with the
     * names shown or hidden: always the rise above the bar's top and a hairline in from its
     * bottom, so the room above the bar is all a parent has to leave it. A compact pill never
     * goes under its shortest height while the bar has room for it.
     */
    @Test
    public void thePillAlwaysStandsTheRiseAboveTheBarAndInsideItsBottom() {
        float[] densities = {2.0f, 2.25f, 2.625f, 2.75f, 3.0f, 3.5f};
        int[] widthsDp = {360, 384, 393, 411, 432, 480, 600, 800, 1280};
        int[] barsDp = {40, 44, 47, 52, 56, 64};
        Rect pill = new Rect();
        for (float d : densities) {
            for (int widthDp : widthsDp) {
                for (int barDp : barsDp) {
                    int w = Math.round(widthDp * d), h = Math.round(barDp * d);
                    String at = widthDp + "dp wide, " + barDp + "dp tall at " + d;
                    Rect bar = new Rect(0, 0, w, h);
                    SeeThroughBottomBar.pillBounds(bar, d, "standard", "standard", pill);
                    assertEquals(at, -Math.round(SeeThroughBottomBar.PILL_RISE_DP * d), pill.top);
                    assertEquals(at, h - Math.round(SeeThroughBottomBar.PILL_GAP_DP * d), pill.bottom);
                    int side = pill.left;
                    assertTrue(at + ": side " + side, side >= Math.round(SeeThroughBottomBar.PILL_MIN_SIDE_DP * d)
                            && side <= Math.round(SeeThroughBottomBar.PILL_MAX_SIDE_DP * d));
                    assertEquals(at, w - side, pill.right);

                    SeeThroughBottomBar.pillBounds(bar, d, "compact", "standard", pill);
                    int shortest = Math.round(SeeThroughBottomBar.MIN_PILL_DP * d);
                    int full = h + Math.round(SeeThroughBottomBar.PILL_RISE_DP * d)
                            - Math.round(SeeThroughBottomBar.PILL_GAP_DP * d);
                    assertTrue(at + ": compact pill " + pill.height(), pill.height() >= Math.min(shortest, full));
                    assertTrue(at, pill.top >= -Math.round(SeeThroughBottomBar.PILL_RISE_DP * d) && pill.bottom <= h);
                }
            }
        }
    }

    /**
     * riseOver, which the caption and the progress line go up by, is the pill's real reach above a
     * placed bar at this density, so what moves up matches what's drawn.
     */
    @Test
    public void theRiseThePagesMakeRoomForIsThePillsReach() {
        FrameLayout screen = new FrameLayout(context);
        FrameLayout bar = bar();
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(W, BAR);
        low.topMargin = H - BAR;
        screen.addView(bar, low);
        lay(screen, W, H);
        SeeThroughBottomBar.setBackgroundClear(bar, true, true);
        assertEquals(rise(), SeeThroughBottomBar.riseOver(bar));
        Settings.GLASS_BAR_HEIGHT.save("compact");
        Rect pill = new Rect();
        SeeThroughBottomBar.pillBounds(new Rect(0, 0, W, BAR), density, "compact", "standard", pill);
        assertEquals(-pill.top, SeeThroughBottomBar.riseOver(bar));
    }
}
