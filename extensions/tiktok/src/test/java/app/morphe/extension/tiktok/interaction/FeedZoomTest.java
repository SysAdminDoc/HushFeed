/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FeedZoomTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void tearDown() {
        Settings.KEEP_VIDEO_ZOOM.resetToDefault();
    }

    /** #732: the zoom springs back as TikTok has it until the switch is on. */
    @Test public void aZoomStaysOnlyWithTheSwitchOn() {
        assertFalse(FeedZoom.stays());
        assertEquals(0.5f, FeedZoom.smallest(0.5f), 0);
        Settings.KEEP_VIDEO_ZOOM.save(true);
        assertTrue(FeedZoom.stays());
    }

    /** TikTok's edge keeping throws on a video smaller than its own size. */
    @Test public void aZoomThatStaysStopsAtTheVideosOwnSize() {
        Settings.KEEP_VIDEO_ZOOM.save(true);
        assertEquals(1f, FeedZoom.smallest(0.5f), 0);
        assertEquals(1.2f, FeedZoom.smallest(1.2f), 0);
    }
}
