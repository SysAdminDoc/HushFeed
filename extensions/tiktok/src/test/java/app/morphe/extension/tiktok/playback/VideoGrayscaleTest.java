/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.playback;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.TextureView;
import android.widget.FrameLayout;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VideoGrayscaleTest {
    @Rule public final SettingsContextRule context = new SettingsContextRule();

    static final class Player extends TextureView {
        Paint paint;
        int changes;
        Player(Context context) { super(context); }
        @Override public void setLayerPaint(Paint paint) {
            this.paint = paint;
            changes++;
            super.setLayerPaint(paint);
        }
    }

    @After public void reset() {
        PausedProcess.set(false);
        Settings.GRAYSCALE_VIDEOS.resetToDefault();
        Settings.PLAY_SDR.resetToDefault();
        SettingsStatus.sdrPlaybackEnabled = false;
        SettingsStatus.videoGrayscaleEnabled = false;
        SdrPlayback.resetForTests();
    }

    @Test public void onlyThePlayerKeysRequestTexturesAndNoHdrOrQualityChoicesChange() {
        SdrPlayback.resetForTests();
        assertFalse(Settings.GRAYSCALE_VIDEOS.get());
        String feed = SdrPlayback.SURFACE_VIEW_GATE;
        String search = SdrPlayback.SEARCH_SURFACE_VIEW_GATE;
        assertEquals(1, SdrPlayback.videoSurfaceGate(feed, 1));
        Settings.GRAYSCALE_VIDEOS.save(true);
        assertEquals(1, SdrPlayback.videoSurfaceGate(feed, 1));
        SettingsStatus.videoGrayscaleEnabled = true;
        assertEquals(0, SdrPlayback.videoSurfaceGate(feed, 1));
        assertEquals(2, SdrPlayback.videoSurfaceGate(search, 3));
        assertEquals(2, SdrPlayback.videoSurfaceGate(search, 2));
        assertEquals(1, SdrPlayback.videoSurfaceGate("other", 1));
        // The slide from a search result would carry the opened video on a layer the paint misses.
        assertEquals(0, SdrPlayback.videoSurfaceGate(SdrPlayback.SEAMLESS_OPEN_GATE, 1));
        assertTrue(SdrPlayback.inWindow());
        assertFalse(SdrPlayback.forceHdrOff(false));
        PausedProcess.set(true);
        assertFalse(SdrPlayback.inWindow());
        assertEquals(1, SdrPlayback.videoSurfaceGate(feed, 1));
        assertEquals(3, SdrPlayback.videoSurfaceGate(search, 3));
        assertEquals(1, SdrPlayback.videoSurfaceGate(SdrPlayback.SEAMLESS_OPEN_GATE, 1));
    }

    @Test public void onlyTheVideoPaintRemovesChromaAndKeepsTheOriginalAlpha() {
        Player player = new Player(RuntimeEnvironment.getApplication());
        SettingsStatus.videoGrayscaleEnabled = true;
        int originalChanges = player.changes;
        VideoGrayscale.bind(player);
        assertEquals(originalChanges, player.changes);
        Settings.GRAYSCALE_VIDEOS.save(true);
        VideoGrayscale.bind(player);
        assertNotNull(player.paint);
        // Exercise the exact Paint handed to the video layer on synthetic colored pixels.
        Bitmap frames = Bitmap.createBitmap(4, 1, Bitmap.Config.ARGB_8888);
        int[] sample = {Color.RED, Color.GREEN, Color.BLUE, Color.argb(128, 9, 44, 222)};
        frames.setPixels(sample, 0, 4, 0, 0, 4, 1);
        Bitmap result = Bitmap.createBitmap(4, 1, Bitmap.Config.ARGB_8888);
        new Canvas(result).drawBitmap(frames, 0, 0, player.paint);
        for (int i = 0; i < sample.length; i++) {
            int pixel = result.getPixel(i, 0);
            assertEquals(Color.alpha(sample[i]), Color.alpha(pixel));
            assertEquals(Color.red(pixel), Color.green(pixel));
            assertEquals(Color.green(pixel), Color.blue(pixel));
            assertTrue(Color.green(pixel) > 0 && Color.green(pixel) < 255);
        }
        assertTrue(Color.green(result.getPixel(1, 0)) > Color.green(result.getPixel(2, 0)));
        Settings.GRAYSCALE_VIDEOS.save(false);
        VideoGrayscale.bind(player);
        assertNull(player.paint);
    }

    @Test public void reparentingRestoresTheOldLayerAndDoesNoPaintWorkPerFrame() {
        SettingsStatus.videoGrayscaleEnabled = true;
        Settings.GRAYSCALE_VIDEOS.save(true);
        try (var screen = Robolectric.buildActivity(Activity.class).setup()) {
            FrameLayout root = new FrameLayout(screen.get());
            screen.get().setContentView(root);
            Player video = new Player(screen.get());
            Player unrelated = new Player(screen.get());
            root.addView(video);
            root.addView(unrelated);
            int originalChanges = video.changes;
            VideoGrayscale.bind(video);
            assertNotNull(video.paint);
            for (int frame = 0; frame < 300; frame++) {
                VideoGrayscale.bind(video);
                video.getViewTreeObserver().dispatchOnPreDraw();
            }
            assertEquals(originalChanges + 1, video.changes);
            assertNull(unrelated.paint);
            root.removeView(video);
            assertNull(video.paint);
            root.addView(video);
            assertNotNull(video.paint);
            PausedProcess.set(true);
            video.getViewTreeObserver().dispatchOnPreDraw();
            assertNull(video.paint);
            assertEquals(originalChanges + 4, video.changes);
        }
    }
}
