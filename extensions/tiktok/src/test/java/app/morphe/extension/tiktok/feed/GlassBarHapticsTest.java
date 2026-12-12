/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.util.concurrent.TimeUnit;

/**
 * Glass haptics (#660): a tap sends the lens across every tab between the old one and the new,
 * and each tab it passed ticked, so a tap on the far tab buzzed two or three times. A lens that
 * slides on its own ticks once for the slide; one a finger carries still ticks on every tab.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class GlassBarHapticsTest {
    /** A bar background that wears a lens, as the glass, floating and plain bars' own do. */
    private static final class Lensed extends ColorDrawable implements SeeThroughBottomBar.LensCarrier {
        final SeeThroughBottomBar.TabLens lens = new SeeThroughBottomBar.TabLens(1f, this, null);

        @Override public SeeThroughBottomBar.TabLens lens() {
            return lens;
        }

        @Override public Rect lensArea() {
            return getBounds();
        }
    }

    private FrameLayout bar;
    private Lensed background;

    @Before public void setUp() {
        GlassBarHaptics.resetForTests();
        bar = new FrameLayout(RuntimeEnvironment.getApplication());
        background = new Lensed();
        bar.setBackground(background);
    }

    @After public void tearDown() {
        GlassBarHaptics.resetForTests();
    }

    private static void pass(long ms) {
        ShadowSystemClock.advanceBy(ms, TimeUnit.MILLISECONDS);
    }

    /** Ticks asked for {@code gap} ms apart, {@code times} over, and how many played. */
    private int ticks(int times, long gap) {
        int played = 0;
        for (int i = 0; i < times; i++) {
            if (GlassBarHaptics.tick(bar, GlassBarHaptics.SYSTEM)) played++;
            pass(gap);
        }
        return played;
    }

    @Test public void aTapThatSendsTheLensAcrossFourTabsTicksOnce() {
        // Home to Profile: the lens's middle passes Friends, Create, Inbox and Profile inside
        // its 280 ms slide, about 60 ms apart.
        assertEquals("each tab the lens passed on its own ticked", 1, ticks(4, 60));
    }

    @Test public void theNextTapTicksAgain() {
        assertEquals(1, ticks(4, 60));
        pass(400);
        assertEquals("a tap after the slide ended stayed quiet", 1, ticks(2, 60));
    }

    @Test public void aFingerSlidingTheLensTicksOnEveryTab() {
        background.lens.dragX = 300f;
        assertTrue(GlassBarHaptics.carried(bar));
        assertEquals("a slide under a finger lost its ticks", 4, ticks(4, 60));
    }

    @Test public void ticksUnderAFingerStillKeepTheirSmallGap() {
        background.lens.dragX = 300f;
        assertEquals(1, ticks(3, GlassBarHaptics.MIN_TICK_GAP_MS - 20));
    }

    @Test public void lettingGoOfTheLensCountsAsItsOwnSlide() {
        background.lens.dragX = 300f;
        assertEquals(2, ticks(2, 60));
        // The finger lifts and the lens slides back to the selected tab by itself.
        background.lens.dragX = Float.NaN;
        assertFalse(GlassBarHaptics.carried(bar));
        assertEquals("the slide back ticked on each tab", 0, ticks(3, 60));
    }

    @Test public void aBarWithoutALensIsNeverCarried() {
        bar.setBackground(new ColorDrawable(0));
        assertFalse(GlassBarHaptics.carried(bar));
        bar.setBackground(null);
        assertFalse(GlassBarHaptics.carried(bar));
        assertEquals(1, ticks(3, 60));
    }

    @Test public void theGapsAreTheSlideAndTheSmallOne() {
        assertTrue(GlassBarHaptics.OWN_SLIDE_GAP_MS > SeeThroughBottomBar.LENS_SLIDE_MS);
        long last = 10_000;
        assertFalse(GlassBarHaptics.plays(last + GlassBarHaptics.OWN_SLIDE_GAP_MS - 1, last, false));
        assertTrue(GlassBarHaptics.plays(last + GlassBarHaptics.OWN_SLIDE_GAP_MS, last, false));
        assertFalse(GlassBarHaptics.plays(last + GlassBarHaptics.MIN_TICK_GAP_MS - 1, last, true));
        assertTrue(GlassBarHaptics.plays(last + GlassBarHaptics.MIN_TICK_GAP_MS, last, true));
    }
}
