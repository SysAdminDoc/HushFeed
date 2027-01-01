/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.SeekBar;

import java.util.List;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/** Glass progress bar (#866): the tube of glass TikTok's progress line runs through. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "w360dp-h780dp-xxhdpi")
public class GlassSeekbarTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int WIDTH = 1080, HEIGHT = 120;

    @After public void tearDown() {
        Settings.GLASS_SEEKBAR.resetToDefault();
        Settings.SEEKBAR_BIG_HANDLE.resetToDefault();
    }

    private static float density() {
        return RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density;
    }

    /** TikTok's frame: taller than the line, with the seek bar low in it and its own side padding. */
    private static FrameLayout frame() {
        FrameLayout frame = new FrameLayout(RuntimeEnvironment.getApplication());
        SeekBar bar = new SeekBar(frame.getContext());
        bar.setPadding(48, 0, 48, 0);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(WIDTH, 60);
        at.topMargin = 50;
        frame.addView(bar, at);
        frame.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        frame.layout(0, 0, WIDTH, HEIGHT);
        return frame;
    }

    @Test public void offByDefaultAndNothingIsTouched() {
        assertFalse(Settings.GLASS_SEEKBAR.defaultValue);
        FrameLayout frame = frame();
        GlassSeekbar.apply(frame);
        assertNull(frame.getBackground());
        GlassSeekbar.apply(null);
    }

    @Test public void theTubeRunsAlongTheLine() {
        FrameLayout frame = frame();
        List<Rect> panes = GlassSeekbar.panes(frame, density());
        assertEquals(1, panes.size());
        Rect tube = panes.get(0);
        assertEquals("12dp thick", Math.round(12 * density()), tube.height());
        assertEquals("centered on the line, not in the frame", 80, tube.centerY());
        assertEquals("round ends reach past the line", 48 - tube.height() / 2, tube.left);
        assertEquals(WIDTH - 48 + tube.height() / 2, tube.right);

        Settings.SEEKBAR_BIG_HANDLE.save(true);
        assertEquals("room for the bigger handle", Math.round(16 * density()),
                GlassSeekbar.panes(frame, density()).get(0).height());

        frame.getChildAt(0).setVisibility(View.GONE);
        assertTrue("a hidden bar has no tube", GlassSeekbar.panes(frame, density()).isEmpty());
        frame.removeAllViews();
        assertTrue(GlassSeekbar.panes(frame, density()).isEmpty());
    }

    @Test public void theGlassIsDrawnOnlyInTheTubeAndGoesWithTheSwitch() {
        FrameLayout frame = frame();
        ColorDrawable own = new ColorDrawable(Color.TRANSPARENT);
        frame.setBackground(own);
        Settings.GLASS_SEEKBAR.save(true);
        GlassSeekbar.apply(frame);
        Drawable glass = frame.getBackground();
        assertTrue(glass instanceof StoriesPillGlass.Glass);
        GlassSeekbar.apply(frame);
        assertSame("a later progress report keeps the same glass", glass, frame.getBackground());

        glass.setBounds(0, 0, WIDTH, HEIGHT);
        Bitmap drawn = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        glass.draw(new Canvas(drawn));
        assertTrue("no glass on the line", Color.alpha(drawn.getPixel(WIDTH / 2, 80)) > 0);
        assertEquals("glass above the line", 0, Color.alpha(drawn.getPixel(WIDTH / 2, 20)));
        assertEquals("glass left of the line", 0, Color.alpha(drawn.getPixel(4, 80)));

        frame.getChildAt(0).setVisibility(View.INVISIBLE);
        drawn.eraseColor(0);
        glass.draw(new Canvas(drawn));
        assertEquals("a hidden bar left its glass behind", 0, Color.alpha(drawn.getPixel(WIDTH / 2, 80)));

        Settings.GLASS_SEEKBAR.save(false);
        GlassSeekbar.apply(frame);
        assertSame(own, frame.getBackground());
    }
}
