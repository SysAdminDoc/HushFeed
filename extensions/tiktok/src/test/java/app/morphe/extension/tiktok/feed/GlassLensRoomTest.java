/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.media.Image;
import android.media.ImageReader;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/** A lens swollen past the bar's top keeps its whole shape. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GlassLensRoomTest {
    private static final int WIDTH = 200, BAR = 60, ABOVE = 40;

    @Rule public final SettingsContextRule context = new SettingsContextRule();

    @Test public void theMagnifiedVideoReachesPastTheBar() {
        RenderNode video = new RenderNode("video");
        video.setPosition(0, 0, WIDTH, BAR + 8);
        video.beginRecording().drawColor(Color.RED);
        video.endRecording();
        RenderNode root = new RenderNode("root");
        root.setPosition(0, 0, WIDTH, BAR + 2 * ABOVE);
        Canvas canvas = root.beginRecording();
        canvas.translate(0, ABOVE);
        assertTrue(new GlassLens().paint(canvas, video, 0, -8, WIDTH, BAR, new RectF(60, -16, 140, BAR + 8), 10f, 1f));
        root.endRecording();
        Bitmap drawn = render(root);
        assertEquals("cut off at the bar's top", Color.RED, drawn.getPixel(100, ABOVE - 12));
        assertEquals("cut off at the bar's bottom", Color.RED, drawn.getPixel(100, ABOVE + BAR + 5));
        assertEquals("it isn't in the middle", Color.RED, drawn.getPixel(100, ABOVE + BAR / 2));
        assertFalse("it's drawn past its own shape", drawn.getPixel(100, ABOVE - 20) == Color.RED);
    }

    private static Bitmap render(RenderNode root) {
        int width = root.getWidth(), height = root.getHeight();
        try (ImageReader reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1)) {
            HardwareRenderer renderer = new HardwareRenderer();
            renderer.setSurface(reader.getSurface());
            renderer.setContentRoot(root);
            renderer.createRenderRequest().syncAndDraw();
            try (Image image = reader.acquireNextImage()) {
                Image.Plane plane = image.getPlanes()[0];
                Bitmap bitmap = Bitmap.createBitmap(plane.getRowStride() / 4, height, Bitmap.Config.ARGB_8888);
                bitmap.copyPixelsFromBuffer(plane.getBuffer());
                return bitmap;
            } finally {
                renderer.destroy();
            }
        }
    }

    @Test public void aBoxWithRoomForThePillAloneLetsTheSwellOut() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        float density = activity.getResources().getDisplayMetrics().density;
        FrameLayout screen = new FrameLayout(activity);
        FrameLayout box = new FrameLayout(activity);
        FrameLayout bar = new FrameLayout(activity);
        box.addView(bar);
        screen.addView(box);
        screen.layout(0, 0, 400, 900);
        box.layout(0, 800, 400, 900);
        bar.layout(0, Math.round(6 * density), 400, 100);
        bar.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        try {
            SeeThroughBottomBar.letPillRise(bar, true);
            assertTrue("the plain pill fits in the box", screen.getClipChildren());
            assertEquals("the bar's own layer cuts the pill", View.LAYER_TYPE_NONE, bar.getLayerType());
            Settings.GLASS_TAB_LENS.save(true);
            SeeThroughBottomBar.letPillRise(bar, true);
            assertFalse("the box cuts a swelling lens", screen.getClipChildren());
            SeeThroughBottomBar.letPillRise(bar, false);
            assertTrue(screen.getClipChildren());
            assertTrue(box.getClipChildren());
        } finally {
            Settings.GLASS_TAB_LENS.resetToDefault();
        }
    }

    /** Android draws a faded view in a layer its own size, unless its content is said not to overlap. */
    @Test public void aFadedBarKeepsWhatStandsAboveIt() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout screen = new FrameLayout(activity);
        FrameLayout bar = new FrameLayout(activity) {
            @Override protected void onDraw(Canvas canvas) {
                android.graphics.Paint red = new android.graphics.Paint();
                red.setColor(Color.RED);
                canvas.drawRect(0, -10, getWidth(), getHeight(), red);
            }
        };
        bar.setWillNotDraw(false);
        screen.addView(bar);
        activity.setContentView(screen);
        Object window = ReflectionHelpers.getField(screen, "mAttachInfo");
        ReflectionHelpers.setField(window, "mHardwareAccelerated", true);
        screen.layout(0, 0, WIDTH, BAR + 2 * ABOVE);
        bar.layout(0, ABOVE, WIDTH, ABOVE + BAR);
        bar.setAlpha(0.75f);
        SeeThroughBottomBar.letPillRise(bar, true);
        Bitmap drawn = render(screen);
        assertTrue("the bar isn't drawn", Color.alpha(drawn.getPixel(100, ABOVE + BAR / 2)) > 0);
        assertEquals("the fade cut it off at the bar's top",
                drawn.getPixel(100, ABOVE + BAR / 2), drawn.getPixel(100, ABOVE - 5));
        SeeThroughBottomBar.letPillRise(bar, false);
        assertTrue("the bar never got its layer back", bar.getHasOverlappingRendering());
    }

    private static Bitmap render(View view) {
        RenderNode root = new RenderNode("root");
        root.setPosition(0, 0, view.getWidth(), view.getHeight());
        view.draw(root.beginRecording());
        root.endRecording();
        return render(root);
    }
}
