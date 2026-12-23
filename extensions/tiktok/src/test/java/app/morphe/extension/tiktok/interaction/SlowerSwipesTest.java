/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.widget.Scroller;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/** Slower swipes in the feed: the slide after a swipe, and a finger that catches it (#799). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SlowerSwipesTest {
    /** The time is TikTok's faster paging on 48.3.3, and the finger let go 140 pixels into the page. */
    private static final int PAGE = 2_000, LENGTH = 300, MOVED = 140;
    /** A flick on 48.3.3, past TikTok's 400 dp a second and 25 dp. */
    private static final int FLICK = 2_500, FAR = 300;

    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private VerticalViewPager pager;
    private Scroller stock;

    @Before public void pager() {
        pager = pagerOnPage4();
        // TikTok's curve on 48.3.3.
        stock = new Scroller(pager.getContext(), t -> (float) (1 - Math.pow(1 - t, 5)));
    }

    @After public void reset() {
        Settings.SLOWER_FEED_SWIPES.resetToDefault();
        Settings.AUTO_ADVANCE.resetToDefault();
    }

    /** A swipe up from page 3 has just let go: TikTok already calls page 4 the current one. */
    private static VerticalViewPager pagerOnPage4() {
        VerticalViewPager pager = new VerticalViewPager(Robolectric.buildActivity(Activity.class).setup().get());
        pager.layout(0, 0, 1_080, PAGE);
        pager.scrollTo(0, 3 * PAGE + MOVED);
        pager.current = 4;
        return pager;
    }

    private Scroller swipe(Scroller current) {
        Scroller slide = AutoTurn.scroller(pager, current, false);
        slide.startScroll(0, 3 * PAGE + MOVED, 0, PAGE - MOVED, LENGTH);
        return slide;
    }

    private static int frame(Scroller scroller) {
        return frame(scroller, 16);
    }

    private static int frame(Scroller scroller, int afterMs) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(afterMs));
        assertTrue(scroller.computeScrollOffset());
        return scroller.getCurrY();
    }

    /** The slide a finger comes down on after this many frames. */
    private Scroller caughtAfter(int frames) {
        Scroller slide = swipe(stock);
        for (int i = 0; i < frames; i++) frame(slide);
        assertFalse(slide.isFinished());
        slide.abortAnimation();
        return slide;
    }

    private float letGo(int page, float offset, int velocity, int moved) {
        return AutoTurn.letGoAt(pager, page, offset, velocity, moved);
    }

    private static int framesFor(int length) {
        return (length + 15) / 16;
    }

    @Test public void aSwipesSlideTakesThatMuchLongerAndLandsOnThePage() {
        Settings.SLOWER_FEED_SWIPES.save("2.5");
        Scroller slide = swipe(stock);
        assertNotSame(stock, slide);
        int at = 3 * PAGE + MOVED, before = PAGE, frames = 0;
        while (!slide.isFinished()) {
            int next = frame(slide);
            if (frames++ == 0) assertTrue("a frame that stands still", next > at);
            // One pixel of rounding.
            assertTrue("sped up from " + before + " to " + (next - at), next - at <= before + 1);
            before = next - at;
            at = next;
        }
        assertEquals(4 * PAGE, at);
        assertEquals(framesFor(LENGTH * 5 / 2), frames);
        assertFalse(slide.computeScrollOffset());

        // The next swipe reads the option again, on the same scroller.
        Settings.SLOWER_FEED_SWIPES.save("1.25");
        assertSame(slide, swipe(slide));
        for (frames = 0; !slide.isFinished(); frames++) frame(slide);
        assertEquals(framesFor(LENGTH * 5 / 4), frames);
        assertEquals(4 * PAGE, slide.getCurrY());
    }

    /** On the S22 the second frame came 45 ms after the first, and 540 of 2,136 px went by in it. */
    @Test public void aLateFrameDoesNotMakeThePageJump() {
        Settings.SLOWER_FEED_SWIPES.save("3");
        Scroller slide = swipe(stock);
        int at = frame(slide), first = at - (3 * PAGE + MOVED);
        int late = frame(slide, 45);
        assertTrue("jumped " + (late - at) + " after " + first, late > at && late - at <= first + 1);
        // At 120 Hz too, once it's going.
        slide = swipe(slide);
        for (int i = 0; i < 5; i++) frame(slide, 8);
        at = slide.getCurrY();
        int two = frame(slide, 16) - at;
        at = slide.getCurrY();
        assertTrue("jumped", frame(slide, 45) - at <= two + 1);
    }

    /** A phone that draws every frame late still gets there in the time the slider says. */
    @Test public void aSlowPhoneTakesNoLonger() {
        Settings.SLOWER_FEED_SWIPES.save("3");
        Scroller slide = swipe(stock);
        int frames = 0;
        for (; !slide.isFinished(); frames++) frame(slide, 33);
        assertTrue(frames + " frames", frames <= LENGTH * 3 / 33 + 2);
        assertEquals(4 * PAGE, slide.getCurrY());
    }

    @Test public void everyStepOnTheSliderIsSlowerThanTheOneBefore() {
        int before = 0;
        for (String step : new String[]{"1.25", "1.5", "1.75", "2", "2.5", "3"}) {
            Settings.SLOWER_FEED_SWIPES.save(step);
            Scroller slide = swipe(stock);
            int frames = 0;
            for (; !slide.isFinished(); frames++) frame(slide);
            assertTrue(step + ": " + frames, frames > before);
            before = frames;
        }
    }

    @Test public void onlySwipesAreSlowed() {
        assertSame("off is TikTok's", stock, swipe(stock));
        Settings.SLOWER_FEED_SWIPES.save("3");
        Scroller slow = swipe(stock);
        assertNotSame(stock, slow);

        // A turn from a page at rest is one nobody swiped, and so is auto scroll's.
        assertSame(stock, AutoTurn.scroller(pager, slow, true));
        pager.scrollTo(0, 4 * PAGE);
        assertSame(stock, AutoTurn.scroller(pager, slow, false));

        // Auto-advance keeps its own slide with both on, and a swipe after it is still slowed.
        Settings.AUTO_ADVANCE.save(true);
        Scroller even = AutoTurn.scroller(pager, slow, false);
        assertNotSame(stock, even);
        assertNotSame(slow, even);
        even.startScroll(0, 4 * PAGE, 0, PAGE, LENGTH);
        assertEquals("starts from a standstill", 4 * PAGE, frame(even));
        pager.scrollTo(0, 4 * PAGE + MOVED);
        Scroller next = AutoTurn.scroller(pager, even, false);
        assertNotSame(even, next);
        assertNotSame(stock, next);

        // Back to TikTok's own, not to one of ours.
        Settings.AUTO_ADVANCE.save(false);
        Settings.SLOWER_FEED_SWIPES.save("off");
        assertSame(stock, AutoTurn.scroller(pager, next, false));
        // An imported file can hold anything.
        Settings.SLOWER_FEED_SWIPES.save("fast");
        assertSame(stock, AutoTurn.scroller(pager, stock, false));
    }

    @Test public void aSecondSwipeGoesOnFromTheVideoTheFirstOneWasGoingTo() {
        Settings.SLOWER_FEED_SWIPES.save("3");
        // Page 3 still shows, so TikTok on its own would only finish the turn to page 4.
        caughtAfter(6);
        assertEquals(4, letGo(3, 0.5f, -FLICK, -FAR), 0);
        assertTrue("the next release is TikTok's", letGo(4, 0.1f, -FLICK, -FAR) < 0);

        // The same going back: from page 5 to page 4, and on to page 3. TikTok turns to the page
        // on screen for a flick down, and rounds up from 0.6 without one.
        caughtAfter(6);
        float at = letGo(4, 0.5f, FLICK, FAR);
        assertEquals(3, (int) at);
        assertEquals("a slow drag still rounds to page 4", 4, (int) (at + 0.4f));
    }

    @Test public void aTouchThatDoesNotMoveLetsTheSlideFinish() {
        Settings.SLOWER_FEED_SWIPES.save("3");
        // A third of the way, where TikTok would go back to page 3.
        caughtAfter(3);
        assertEquals(4, letGo(3, 0.3f, 0, 0), 0);
        caughtAfter(3);
        assertEquals(4, letGo(4, 0.7f, 60, 4), 0);
    }

    @Test public void aSwipeTheOtherWayTurnsBackAsTikTokDoes() {
        Settings.SLOWER_FEED_SWIPES.save("3");
        caughtAfter(6);
        assertTrue("page 3 is on screen and it's the one to go back to", letGo(3, 0.5f, FLICK, FAR) < 0);
        caughtAfter(6);
        assertTrue("on the way back to page 4, and up again to page 5", letGo(4, 0.5f, -FLICK, -FAR) < 0);
    }

    @Test public void onlyASlowedSlideAFingerStoppedCounts() {
        assertTrue(letGo(3, 0.5f, -FLICK, -FAR) < 0);
        swipe(stock);
        frame(stock);
        stock.abortAnimation();
        assertTrue("TikTok's own slide", letGo(3, 0.5f, -FLICK, -FAR) < 0);

        Settings.SLOWER_FEED_SWIPES.save("3");
        Scroller slide = swipe(stock);
        while (!slide.isFinished()) frame(slide);
        slide.abortAnimation();
        assertTrue("one that already landed", letGo(3, 0.5f, -FLICK, -FAR) < 0);

        caughtAfter(6);
        VerticalViewPager other = pagerOnPage4();
        assertTrue("another pager's", AutoTurn.letGoAt(other, 3, 0.5f, -FLICK, -FAR) < 0);

        // The pager stops its own slide to start another one, with no finger on it.
        Scroller stopped = caughtAfter(6);
        swipe(stopped);
        assertTrue("one the pager stopped", letGo(3, 0.5f, -FLICK, -FAR) < 0);
    }
}
