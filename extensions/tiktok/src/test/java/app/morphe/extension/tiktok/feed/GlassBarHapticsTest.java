/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.util.ReflectionHelpers;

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
        app.morphe.extension.shared.Utils.setContext(RuntimeEnvironment.getApplication());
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

    /** Five 216 px tabs on a 1080 x 150 bar, Home picked, wearing {@code lens}. */
    private static LinearLayout tabBar(Drawable lens) {
        Context context = RuntimeEnvironment.getApplication();
        LinearLayout tabs = new LinearLayout(context);
        for (int i = 0; i < 5; i++) tabs.addView(new View(context), new LinearLayout.LayoutParams(216, 150));
        tabs.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(150, View.MeasureSpec.EXACTLY));
        tabs.layout(0, 0, 1080, 150);
        tabs.getChildAt(0).setSelected(true);
        wear(tabs, lens);
        return tabs;
    }

    private static void wear(LinearLayout tabs, Drawable lens) {
        tabs.setBackground(lens);
        lens.setBounds(0, 0, 1080, 150);
    }

    private static void select(LinearLayout tabs, int tab) {
        for (int i = 0; i < tabs.getChildCount(); i++) tabs.getChildAt(i).setSelected(i == tab);
    }

    private static void animatorScale(float scale) {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    private static int lastTick(View tabs) {
        return Shadows.shadowOf(tabs).lastHapticFeedbackPerformed();
    }

    /**
     * Home to Profile with the phone's animations off (S22, 2026-12-12). TikTok's bar takes
     * another look on Profile, so the bar gets a new lens, and with no slide it lands on Profile
     * at its first draw. It never passed Home, so the tap gave no tick at all; at scale 1 the
     * same tap ticked once. It ticks once now, and a lens that comes back after a while (the bar
     * was off screen) still lands quietly.
     */
    @Test public void withAnimationsOffANewLensThatLandsOnAnotherTabTicksOnce() {
        Settings.GLASS_TAB_LENS.save(true);
        Settings.GLASS_HAPTICS.save(true);
        Settings.GLASS_HAPTIC_STYLE.save(GlassBarHaptics.SYSTEM);
        animatorScale(0f);
        try {
            assertFalse(ValueAnimator.areAnimatorsEnabled());
            Canvas canvas = new Canvas(Bitmap.createBitmap(1080, 150, Bitmap.Config.ARGB_8888));
            SeeThroughBottomBar.GlassLensBackground home = new SeeThroughBottomBar.GlassLensBackground(1f);
            LinearLayout tabs = tabBar(home);
            home.draw(canvas);
            assertEquals("the first lens ticked on its own tab", -1, lastTick(tabs));

            pass(500);
            select(tabs, 4);
            SeeThroughBottomBar.GlassLensBackground profile = new SeeThroughBottomBar.GlassLensBackground(1f);
            wear(tabs, profile);
            profile.draw(canvas);
            assertEquals("the lens moved to Profile without its tick",
                    HapticFeedbackConstants.CLOCK_TICK, lastTick(tabs));
            assertTrue("the lens isn't on Profile", profile.lensBounds().centerX() > 4 * 216);

            // Gone for a while, then the glass again on another tab: no tick for a tap nobody made.
            GlassBarHaptics.resetForTests();
            SeeThroughBottomBar.GlassLensBackground before = new SeeThroughBottomBar.GlassLensBackground(1f);
            LinearLayout later = tabBar(before);
            before.draw(canvas);
            pass(SeeThroughBottomBar.LENS_MEMORY_MS + 500);
            select(later, 2);
            SeeThroughBottomBar.GlassLensBackground back = new SeeThroughBottomBar.GlassLensBackground(1f);
            wear(later, back);
            back.draw(canvas);
            assertEquals("a lens back after a while ticked", -1, lastTick(later));
        } finally {
            animatorScale(1f);
            Settings.GLASS_HAPTIC_STYLE.resetToDefault();
            Settings.GLASS_HAPTICS.resetToDefault();
            Settings.GLASS_TAB_LENS.resetToDefault();
        }
    }

    /** With animations on, the new lens slides on from Home and ticks once on the way, not at its first draw. */
    @Test public void withAnimationsOnANewLensTicksOnItsSlideAsBefore() {
        Settings.GLASS_TAB_LENS.save(true);
        Settings.GLASS_HAPTICS.save(true);
        Settings.GLASS_HAPTIC_STYLE.save(GlassBarHaptics.SYSTEM);
        animatorScale(1f);
        try {
            Canvas canvas = new Canvas(Bitmap.createBitmap(1080, 150, Bitmap.Config.ARGB_8888));
            SeeThroughBottomBar.GlassLensBackground home = new SeeThroughBottomBar.GlassLensBackground(1f);
            LinearLayout tabs = tabBar(home);
            home.draw(canvas);
            pass(100);
            select(tabs, 4);
            SeeThroughBottomBar.GlassLensBackground profile = new SeeThroughBottomBar.GlassLensBackground(1f);
            wear(tabs, profile);
            profile.draw(canvas);
            assertEquals("the new lens ticked before it left Home", -1, lastTick(tabs));
            for (long done = 0; done <= SeeThroughBottomBar.LENS_SLIDE_MS; done += 10) {
                pass(10);
                profile.draw(canvas);
            }
            assertEquals(HapticFeedbackConstants.CLOCK_TICK, lastTick(tabs));
        } finally {
            Settings.GLASS_HAPTIC_STYLE.resetToDefault();
            Settings.GLASS_HAPTICS.resetToDefault();
            Settings.GLASS_TAB_LENS.resetToDefault();
        }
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
