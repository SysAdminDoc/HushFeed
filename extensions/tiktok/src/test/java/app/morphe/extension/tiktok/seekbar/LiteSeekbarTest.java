/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seekbar;

import static org.junit.Assert.assertEquals;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Show the progress bar on TikTok Lite (#860): the show type Lite's video cell checks. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiteSeekbarTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private boolean previous;

    @Before public void setUp() {
        PausedProcess.set(false);
        previous = Settings.SHOW_SEEKBAR.savedValue();
    }

    @After public void reset() {
        PausedProcess.set(false);
        Settings.SHOW_SEEKBAR.save(previous);
    }

    @Test public void everyHiddenTypeShowsTheThinBarAndTheDraggableOneIsKept() {
        Settings.SHOW_SEEKBAR.save(true);
        assertEquals(1, LiteSeekbar.showType(0));
        assertEquals(1, LiteSeekbar.showType(3));
        assertEquals(1, LiteSeekbar.showType(1));
        assertEquals(2, LiteSeekbar.showType(2));
    }

    @Test public void offOrPausedLitesOwnTypeGoesThrough() {
        Settings.SHOW_SEEKBAR.save(false);
        assertEquals(0, LiteSeekbar.showType(0));
        assertEquals(3, LiteSeekbar.showType(3));
        Settings.SHOW_SEEKBAR.save(true);
        PausedProcess.set(true);
        assertEquals(0, LiteSeekbar.showType(0));
    }
}
