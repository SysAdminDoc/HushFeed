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
import android.view.View;
import android.widget.Scroller;

import com.ss.android.ugc.aweme.feed.landscape.LandscapeFeedActivity;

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

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AutoTurnTest {
    private static final int PAGE = 2_000, LENGTH = 500;
    /** An even slide at its fastest, halfway: pi / 2 of its average speed over a 16 ms frame. */
    private static final int FASTEST = 102;

    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private View pager;
    private Scroller stock;

    @Before public void pager() {
        pager = pagerIn(Robolectric.buildActivity(Activity.class).setup().get());
        // TikTok's curve on 48.4.2.
        stock = new Scroller(pager.getContext(), t -> (float) (1 - Math.pow(1 - t, 5)));
    }

    @After public void reset() {
        Settings.AUTO_ADVANCE.resetToDefault();
        Settings.AUTO_SCROLL_IN_MENU.resetToDefault();
        Settings.AUTO_ADVANCE_HIDE_PANEL_ACTION.resetToDefault();
        Settings.FULL_SCREEN_NEXT_VIDEOS.resetToDefault();
        Settings.AUTO_ADVANCE_SLIDE_SPEED.resetToDefault();
        Settings.SLOWER_FEED_SWIPES.resetToDefault();
        Utils.setActivity(null);
    }

    /** 16 ms frames from the slide's start until it lands, on a page turned by itself. */
    private int framesToLand() {
        pager.scrollTo(0, 3 * PAGE);
        Scroller slide = AutoTurn.scroller(pager, stock, true);
        slide.startScroll(0, 3 * PAGE, 0, PAGE, LENGTH);
        frame(slide, 16);
        int frames = 0;
        int at = 3 * PAGE;
        while (!slide.isFinished()) {
            int next = frame(slide, 16);
            assertTrue("back from " + at + " to " + next, next >= at);
            at = next;
            frames++;
        }
        assertEquals(4 * PAGE, at);
        return frames;
    }

    /** #732: Auto-advance slide speed makes the slide quicker or slower than TikTok's, never a swipe. */
    @Test public void autoAdvanceSlideSpeedSetsHowLongTheSlideTakes() {
        Settings.AUTO_ADVANCE.save(true);
        int normal = framesToLand();
        assertEquals("half a second of 16 ms frames", 32, normal);
        Settings.AUTO_ADVANCE_SLIDE_SPEED.save("fast");
        assertEquals("0.6 of the time", 19, framesToLand());
        Settings.AUTO_ADVANCE_SLIDE_SPEED.save("slow");
        assertEquals("1.6 times as long", 50, framesToLand());

        // A swipe keeps its own time, whatever Auto-advance's speed.
        Settings.SLOWER_FEED_SWIPES.save("2");
        pager.scrollTo(0, 3 * PAGE + 300);
        Scroller swipe = AutoTurn.scroller(pager, stock, false);
        assertTrue("a slowed swipe's slide", swipe instanceof AutoTurn.SwipeSlide);
        swipe.startScroll(0, 3 * PAGE + 300, 0, PAGE - 300, LENGTH);
        int frames = 0;
        while (!swipe.isFinished()) {
            frame(swipe, 16);
            frames++;
        }
        assertEquals("twice TikTok's half second", 63, frames);
    }

    private static View pagerIn(Activity activity) {
        View pager = new View(activity);
        pager.layout(0, 0, 1_080, PAGE);
        return pager;
    }

    /** Where the pager is after a frame drawn this much later, the way computeScroll reads it. */
    private static int frame(Scroller scroller, long after) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(after));
        assertTrue(scroller.computeScrollOffset());
        return scroller.getCurrY();
    }

    @Test public void aPageThatTurnsByItselfSpeedsUpFromTheFirstFrameDrawn() {
        Settings.AUTO_ADVANCE.save(true);
        pager.scrollTo(0, 3 * PAGE);
        Scroller slide = AutoTurn.scroller(pager, stock, true);
        slide.startScroll(0, 3 * PAGE, 0, PAGE, LENGTH);

        // Getting the next video ready takes 100 ms before anything is drawn. TikTok's own curve
        // would already be two thirds of the way down the page.
        int at = frame(slide, 100);
        assertEquals(3 * PAGE, at);
        int frames = 0;
        while (!slide.isFinished()) {
            // One more stall halfway, while the next video starts.
            int next = frame(slide, ++frames == 15 ? 120 : 16);
            assertTrue("back from " + at + " to " + next, next >= at);
            assertTrue("jumped from " + at + " to " + next, next - at <= FASTEST);
            at = next;
        }
        assertEquals(4 * PAGE, at);
        assertEquals("16 ms frames in half a second", 32, frames);
        assertFalse(slide.computeScrollOffset());

        stock.startScroll(0, 3 * PAGE, 0, PAGE, LENGTH);
        assertTrue(frame(stock, 100) - 3 * PAGE > PAGE / 2);
    }

    @Test public void aSwipeGetsTikToksScrollerBack() {
        Settings.AUTO_ADVANCE.save(true);
        Scroller slide = AutoTurn.scroller(pager, stock, true);
        assertNotSame(stock, slide);
        assertSame("one scroller serves every turn", slide, AutoTurn.scroller(pager, slide, true));
        // Auto-advance on a profile's videos turns the page itself, with no mark from TikTok.
        assertSame(slide, AutoTurn.scroller(pager, slide, false));

        // A finger lets go with the page already moved.
        pager.scrollTo(0, 140);
        assertSame(stock, AutoTurn.scroller(pager, slide, false));
        assertSame(stock, AutoTurn.scroller(pager, stock, false));
    }

    @Test public void withNoAutoScrollOptionOnEveryTurnIsTikToks() {
        assertSame(stock, AutoTurn.scroller(pager, stock, true));
        assertSame(stock, AutoTurn.scroller(pager, stock, false));

        Settings.AUTO_SCROLL_IN_MENU.save(true);
        Scroller slide = AutoTurn.scroller(pager, stock, true);
        assertNotSame(stock, slide);
        // Switched off between two turns.
        Settings.AUTO_SCROLL_IN_MENU.save(false);
        assertSame(stock, AutoTurn.scroller(pager, slide, true));
    }

    @Test public void theLandscapePlayersNextVideoSlidesTooWithItsOptionOn() {
        Settings.FULL_SCREEN_NEXT_VIDEOS.save(true);
        assertSame("the portrait feed isn't part of that option", stock, AutoTurn.scroller(pager, stock, false));

        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().get();
        Utils.setActivity(viewer);
        View landscape = pagerIn(viewer);
        assertNotSame(stock, AutoTurn.scroller(landscape, stock, false));
        landscape.scrollTo(0, 7);
        assertSame(stock, AutoTurn.scroller(landscape, stock, false));
    }

    @Test public void aSlideNobodyDrawsStillLands() {
        Settings.AUTO_ADVANCE.save(true);
        Scroller slide = AutoTurn.scroller(pager, stock, true);
        slide.startScroll(0, 0, 0, PAGE, LENGTH);
        assertEquals(0, frame(slide, 16));
        // TikTok goes to the background and comes back.
        assertEquals(PAGE, frame(slide, 60_000));
        assertTrue(slide.isFinished());

        // The same scroller then starts the next turn from the beginning.
        slide.startScroll(0, PAGE, 0, PAGE, LENGTH);
        assertEquals(PAGE, frame(slide, 40));
        assertFalse(slide.isFinished());
        slide.abortAnimation();
        assertEquals(2 * PAGE, slide.getCurrY());
        assertFalse(slide.computeScrollOffset());
    }

    @Test public void aViewWithNoSizeYetIsLeftToTikTok() {
        Settings.AUTO_ADVANCE.save(true);
        View unmeasured = new View(pager.getContext());
        assertSame(stock, AutoTurn.scroller(unmeasured, stock, false));
    }
}
