/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seekbar;

import static org.junit.Assert.assertEquals;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Smooth progress bar (#777): TikTok's own glide, asked for through its App AB float. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class SeekbarSmoothTest {
    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.SEEKBAR_SMOOTH.save(false);
        PausedProcess.set(false);
    }

    @After
    public void tearDown() {
        Settings.SEEKBAR_SMOOTH.save(false);
        PausedProcess.set(false);
    }

    @Test
    public void tikToksDefaultTurnsIntoAGlideOnlyWhileTheSwitchIsOn() {
        // TikTok's default for accounts outside the experiment is -1: every report jumps.
        assertEquals(-1f, SeekbarSmooth.progressAnimation("opt_progress_animation", -1f), 0f);
        Settings.SEEKBAR_SMOOTH.save(true);
        assertEquals(1f, SeekbarSmooth.progressAnimation("opt_progress_animation", -1f), 0f);
        assertEquals(1f, SeekbarSmooth.progressAnimation("opt_progress_animation", 0f), 0f);
        PausedProcess.set(true);
        assertEquals(-1f, SeekbarSmooth.progressAnimation("opt_progress_animation", -1f), 0f);
    }

    @Test
    public void aServerValueAndEveryOtherFloatAreLeftAlone() {
        Settings.SEEKBAR_SMOOTH.save(true);
        assertEquals(4f, SeekbarSmooth.progressAnimation("opt_progress_animation", 4f), 0f);
        assertEquals(-1f, SeekbarSmooth.progressAnimation("some_other_float", -1f), 0f);
        assertEquals(0f, SeekbarSmooth.progressAnimation(null, 0f), 0f);
    }
}
