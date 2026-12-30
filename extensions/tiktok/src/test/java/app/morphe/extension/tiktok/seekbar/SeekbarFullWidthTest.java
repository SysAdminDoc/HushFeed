/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seekbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;

import java.lang.ref.WeakReference;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class SeekbarFullWidthTest {

    @Test
    public void aWidenedRowCanBeCollectedOnceTikTokDropsIt() {
        WeakReference<LinearLayout> row = widenedRow();
        for (int i = 0; i < 50 && row.get() != null; i++) {
            System.gc();
            byte[] pressure = new byte[1 << 20];
            pressure[0] = 1;
        }
        assertNull("The saved frame kept the row alive", row.get());
    }

    @Test
    public void offStillPutsTheFramePaddingBack() {
        Context context = RuntimeEnvironment.getApplication();
        LinearLayout row = new LinearLayout(context);
        FrameLayout frame = new FrameLayout(context);
        frame.setPadding(12, 0, 14, 0);
        frame.addView(new SeekBar(context));
        row.addView(frame);
        SeekbarFullWidth.apply(row, true);
        assertTrue(SeekbarFullWidth.isWidened(row));
        assertEquals(0, frame.getPaddingLeft());
        SeekbarFullWidth.apply(row, false);
        assertEquals(12, frame.getPaddingLeft());
        assertEquals(14, frame.getPaddingRight());
    }

    private static WeakReference<LinearLayout> widenedRow() {
        Context context = RuntimeEnvironment.getApplication();
        LinearLayout row = new LinearLayout(context);
        FrameLayout frame = new FrameLayout(context);
        frame.setLayoutParams(new LinearLayout.LayoutParams(100, 10));
        SeekBar bar = new SeekBar(context);
        bar.setLayoutParams(new FrameLayout.LayoutParams(100, 10));
        frame.addView(bar);
        row.addView(frame);
        SeekbarFullWidth.apply(row, true);
        assertTrue(SeekbarFullWidth.isWidened(row));
        return new WeakReference<>(row);
    }
}
