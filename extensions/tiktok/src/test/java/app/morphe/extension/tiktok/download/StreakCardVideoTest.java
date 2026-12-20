/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.os.Environment;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.inbox.StreakCard;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StreakCardVideoTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Test public void everyFrameUsesTheSameCanvasAndTheCounterSettlesBeforeTheEnd() throws IOException {
        StreakCard card = new StreakCard(RuntimeEnvironment.getApplication(),
                123, "", "", "", "", "", null, null);
        AtomicInteger frames = new AtomicInteger();
        Bitmap[] kept = new Bitmap[3];
        StreakCardVideo.frames(card, 180, 320, bitmap -> {
            int frame = frames.getAndIncrement();
            if (frame == 0) {
                kept[0] = bitmap;
                kept[1] = bitmap.copy(Bitmap.Config.ARGB_8888, false);
            }
            assertSame(kept[0], bitmap);
            if (frame == 60) {
                assertFalse(kept[1].sameAs(bitmap));
                kept[2] = bitmap.copy(Bitmap.Config.ARGB_8888, false);
            }
            if (frame > 60) assertTrue(kept[2].sameAs(bitmap));
        });
        assertEquals(96, frames.get());
        assertTrue(kept[0].isRecycled());
    }

    @Test public void onlyACompletedVideoReachesTheGalleryAndBothOutcomesCleanUp() throws IOException {
        var app = RuntimeEnvironment.getApplication();
        File[] staged = new File[1];
        assertThrows(IOException.class, () -> StreakCardVideo.save(app, output -> {
            staged[0] = output;
            throw new IOException("Encoder refused the surface");
        }));
        assertFalse(staged[0].exists());
        byte[] encoded = { 0, 1, 2, 3 };
        String name = StreakCardVideo.save(app, output -> {
            staged[0] = output;
            try (FileOutputStream stream = new FileOutputStream(output)) {
                stream.write(encoded);
            }
        });
        assertFalse(staged[0].exists());
        assertTrue(name.endsWith(".mp4"));
        File gallery = new File(Environment.getExternalStorageDirectory(), "Movies/Hushfeed");
        assertArrayEquals(encoded, Files.readAllBytes(new File(gallery, name).toPath()));
    }
}
