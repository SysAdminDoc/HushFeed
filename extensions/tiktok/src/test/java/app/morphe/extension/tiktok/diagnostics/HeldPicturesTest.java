/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import java.time.Duration;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;

/** Pictures a list held back come back when the list never lets them go itself (#784). */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 34)
public class HeldPicturesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private final Object pipeline = new Object();
    private boolean stopped;
    private int started;

    @Before public void standIn() {
        HeldPictures.resetForTests();
        HeldPictures.loader = new HeldPictures.Loader() {
            @Override public boolean held(Object asked) { return asked == pipeline && stopped; }
            @Override public void letGo(Object asked) {
                stopped = false;
                started++;
            }
        };
    }

    @After public void clean() {
        HeldPictures.resetForTests();
    }

    /** One frame of a fling, the way TikTok's listener stops the loader on it. */
    private void frame() {
        HeldPictures.holding(pipeline);
        stopped = true;
    }

    private static void pass(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    @Test public void aListThatNeverReportsRestDoesntKeepThePicturesAway() {
        frame();
        pass(HeldPictures.QUIET_MS + 1);
        assertEquals("the pictures stayed on hold", 1, started);
        assertTrue(HeldPictures.linesForTests().get(0).endsWith("started again by Hushfeed 1 time"));

        // And the next list that gets stuck, too.
        frame();
        pass(HeldPictures.QUIET_MS + 1);
        assertEquals(2, started);
    }

    @Test public void aFlingStillMovingKeepsItsHold() {
        for (int i = 0; i < 60; i++) {
            frame();
            pass(HeldPictures.QUIET_MS / 10);
        }
        assertEquals("a moving list lost its hold", 0, started);
        pass(HeldPictures.QUIET_MS);
        assertEquals(1, started);
    }

    @Test public void aListThatLetsGoItselfIsLeftAlone() {
        frame();
        pass(300);
        stopped = false;
        pass(2 * HeldPictures.QUIET_MS);
        assertEquals(0, started);
        List<String> lines = HeldPictures.linesForTests();
        assertEquals("TikTok's picture loader: running, started again by Hushfeed 0 times", lines.get(0));
    }

    @Test public void nothingIsSaidBeforeAListEverHeldThem() {
        assertTrue(HeldPictures.linesForTests().isEmpty());
    }
}
