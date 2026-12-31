/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The PineDrama "Trending free dramas" card is never asked for once a drama or card switch is on (#286). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PineDramaPromoCardTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void tearDown() {
        PausedProcess.set(false);
        Settings.HIDE_MINI_DRAMAS.resetToDefault();
        Settings.HIDE_SERIES.resetToDefault();
        Settings.HIDE_INSERTED_CARDS.resetToDefault();
        Settings.HIDE_PINEDRAMA_BUTTON.resetToDefault();
    }

    /** #463: 0 is the episode list's layout with Add to Favorites and no PineDrama button. */
    @Test public void theEpisodeListKeepsTheServersButtonsUntilTheSwitchIsOn() {
        for (int served = 0; served < 3; served++) assertEquals(served, CardFilters.episodeListButtons(served));
        Settings.HIDE_PINEDRAMA_BUTTON.save(true);
        for (int served = 0; served < 3; served++) assertEquals(0, CardFilters.episodeListButtons(served));
        PausedProcess.set(true);
        assertEquals(1, CardFilters.episodeListButtons(1));
    }

    @Test public void offByDefaultKeepsTheCard() {
        assertFalse(CardFilters.shouldSkipPineDramaMidInsert());
    }

    @Test public void eachOfTheThreeSwitchesSkipsTheRequest() {
        Settings.HIDE_MINI_DRAMAS.save(true);
        assertTrue(CardFilters.shouldSkipPineDramaMidInsert());
        Settings.HIDE_MINI_DRAMAS.save(false);

        Settings.HIDE_SERIES.save(true);
        assertTrue(CardFilters.shouldSkipPineDramaMidInsert());
        Settings.HIDE_SERIES.save(false);

        Settings.HIDE_INSERTED_CARDS.save(true);
        assertTrue(CardFilters.shouldSkipPineDramaMidInsert());
    }

    @Test public void pausedHushfeedKeepsTheCard() {
        Settings.HIDE_MINI_DRAMAS.save(true);
        PausedProcess.set(true);
        assertFalse(CardFilters.shouldSkipPineDramaMidInsert());
    }
}
