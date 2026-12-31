/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seekbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The time over TikTok Lite's thin progress bar (#860), drawn on the overlay of the first view
 * around the bar's few-dp strip that has room for it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "mdpi")
public class LiteSeekbarTimeTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private boolean previousTime;

    @Before public void setUp() {
        PausedProcess.set(false);
        previousTime = Settings.SEEKBAR_TIME.savedValue();
    }

    @After public void reset() {
        PausedProcess.set(false);
        Settings.SEEKBAR_TIME.save(previousTime);
    }

    /** A cell 640 px tall with Lite's 2 px strip at the bottom and the bar in it, laid out. */
    private static ProgressBar barInCell(Activity activity) {
        FrameLayout cell = new FrameLayout(activity);
        FrameLayout strip = new FrameLayout(activity);
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        strip.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2));
        FrameLayout.LayoutParams stripParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2);
        stripParams.gravity = android.view.Gravity.BOTTOM;
        cell.addView(strip, stripParams);
        activity.setContentView(cell);
        View root = cell.getRootView();
        root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 360, 640);
        bar.setMax(30_000);
        bar.setProgress(12_000);
        return bar;
    }

    @Test public void theTimeSitsAboveTheBarsRightEndAndFollowsTheBar() {
        Settings.SEEKBAR_TIME.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        ProgressBar bar = barInCell(activity);

        LiteSeekbarTime.onProgress(bar);
        LiteSeekbarTime.Label label = LiteSeekbarTime.labelOf(bar);
        assertNotNull(label);
        assertTrue(label.isShown());
        assertEquals("0:12 / 0:30", label.text());
        Rect barInCell = new Rect(0, 0, bar.getWidth(), bar.getHeight());
        ((ViewGroup) bar.getParent().getParent()).offsetDescendantRectToMyCoords(bar, barInCell);
        assertTrue(label.getBounds().bottom <= barInCell.top);
        assertTrue(label.getBounds().right < barInCell.right);
        assertTrue(label.getBounds().top >= 0);

        // A recycled cell's next video: the bar's own state is the time.
        bar.setMax(90_000);
        bar.setProgress(0);
        label.onPreDraw();
        assertEquals("0:00 / 1:30", label.text());

        // The bar put away takes the time with it.
        bar.setVisibility(View.GONE);
        label.onPreDraw();
        assertFalse(label.isShown());
    }

    @Test public void offTheBarGetsNoTimeAndTurnedOffTheTimeComesOff() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        ProgressBar bar = barInCell(activity);
        Settings.SEEKBAR_TIME.save(false);
        LiteSeekbarTime.onProgress(bar);
        assertNull(LiteSeekbarTime.labelOf(bar));

        Settings.SEEKBAR_TIME.save(true);
        LiteSeekbarTime.onProgress(bar);
        LiteSeekbarTime.Label label = LiteSeekbarTime.labelOf(bar);
        assertNotNull(label);
        Settings.SEEKBAR_TIME.save(false);
        label.onPreDraw();
        assertNull(LiteSeekbarTime.labelOf(bar));
        assertFalse(label.isShown());
    }
}
