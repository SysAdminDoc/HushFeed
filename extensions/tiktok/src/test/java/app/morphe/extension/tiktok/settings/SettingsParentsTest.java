/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;

/** Rows whose setting only acts under another one wait on it, so the page greys them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SettingsParentsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void tearDown() {
        Settings.ANIMATED_TEXT.resetToDefault();
        Settings.SKIP_PROMO_LINES.resetToDefault();
        Settings.SHARE_FULL_HEIGHT.resetToDefault();
        Settings.LONG_PRESS_FULL_HEIGHT.resetToDefault();
    }

    @Test public void animatedTextRowsWaitOnALookBeingPicked() {
        Settings.ANIMATED_TEXT.save("off");
        assertFalse(Settings.ANIMATED_TEXT_COMMENTS.isAvailable());
        assertFalse(Settings.ANIMATED_TEXT_COUNTS.isAvailable());
        assertEquals(Collections.singletonList(Settings.ANIMATED_TEXT), Settings.ANIMATED_TEXT_COUNTS.getParentSettings());
        Settings.ANIMATED_TEXT.save("rainbow");
        assertTrue(Settings.ANIMATED_TEXT_COMMENTS.isAvailable());
        assertTrue(Settings.ANIMATED_TEXT_COUNTS.isAvailable());
    }

    @Test public void promoWordsWaitOnSkipPromoLines() {
        Settings.SKIP_PROMO_LINES.save(false);
        assertFalse(Settings.SKIP_PROMO_WORDS.isAvailable());
        Settings.SKIP_PROMO_LINES.save(true);
        assertTrue(Settings.SKIP_PROMO_WORDS.isAvailable());
    }

    @Test public void fullHeightGreysTheSizeRowsItOverrides() {
        Settings.SHARE_FULL_HEIGHT.save(true);
        Settings.LONG_PRESS_FULL_HEIGHT.save(false);
        assertFalse(Settings.SHARE_SHEET_HEIGHT.isAvailable());
        assertFalse(Settings.SHARE_VISIBLE_ACTIONS.isAvailable());
        assertTrue(Settings.LONG_PRESS_VISIBLE_ACTIONS.isAvailable());
        Settings.SHARE_FULL_HEIGHT.save(false);
        Settings.LONG_PRESS_FULL_HEIGHT.save(true);
        assertTrue(Settings.SHARE_SHEET_HEIGHT.isAvailable());
        assertTrue(Settings.SHARE_VISIBLE_ACTIONS.isAvailable());
        assertFalse(Settings.LONG_PRESS_VISIBLE_ACTIONS.isAvailable());
    }
}
