package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Locale;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ExactCountsTest {
    private Locale locale;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        locale = Locale.getDefault();
    }

    @After public void tearDown() {
        Locale.setDefault(locale);
        Settings.SHOW_EXACT_COUNTS.save(false);
    }

    @Test public void theSwitchOffLeavesEveryCountToTikTok() {
        Settings.SHOW_EXACT_COUNTS.save(false);
        assertNull(ExactCounts.format(1_234_567L));
        assertNull(ExactCounts.format(12_345L));
    }

    @Test public void theSwitchOnGivesTheWholeNumberInThePhonesGrouping() {
        Settings.SHOW_EXACT_COUNTS.save(true);
        Locale.setDefault(Locale.US);
        assertEquals("1,234,567", ExactCounts.format(1_234_567L));
        assertEquals("2,500,000,000", ExactCounts.format(2_500_000_000L));
        assertEquals("999", ExactCounts.format(999L));
        Locale.setDefault(Locale.GERMANY);
        assertEquals("1.234.567", ExactCounts.format(1_234_567L));
    }

    /**
     * #732: Short counts from 1K writes 1,000 to 9,999 the way TikTok's formatter writes 10,000 and
     * up, thousands to one place rounded half up, and leaves every other count to TikTok. Show
     * exact counts wins, and a supporter's score never comes back short.
     */
    @Test public void shortCountsShortenOnlyTheCountsTikTokWritesWhole() {
        try {
            Settings.SHORT_COUNTS.save(true);
            assertEquals("4.3K", ExactCounts.format(4_345L));
            assertEquals("4.4K", ExactCounts.format(4_350L));
            assertEquals("1.0K", ExactCounts.format(1_000L));
            assertEquals("10.0K", ExactCounts.format(9_999L));
            assertNull(ExactCounts.format(999L));
            assertNull("TikTok's own 43.4K", ExactCounts.format(43_488L));
            assertNull(ExactCounts.format(-1L));
            assertNull(ExactCounts.supporterScore(4_345L));

            Settings.SHOW_EXACT_COUNTS.save(true);
            Locale.setDefault(Locale.US);
            assertEquals("4,345", ExactCounts.format(4_345L));
            Settings.SHORT_COUNTS.save(false);
            Settings.SHOW_EXACT_COUNTS.save(false);
            assertNull(ExactCounts.format(4_345L));
        } finally {
            Settings.SHORT_COUNTS.resetToDefault();
        }
    }

    @Test public void aNegativeCountStaysTikToksToTurnIntoZero() {
        Settings.SHOW_EXACT_COUNTS.save(true);
        assertNull(ExactCounts.format(-1L));
    }

    /** #552: a supporter's score past a million shows whole, in the phone's grouping. */
    @Test public void aSupportersScoreShowsWholeWithTheSwitchOn() {
        Settings.SHOW_EXACT_COUNTS.save(true);
        Locale.setDefault(Locale.US);
        assertEquals("1,234,567", ExactCounts.supporterScore(1_234_567L));
        assertEquals("3,000,000", ExactCounts.supporterScore(3_000_000L));
        assertEquals("12,345", ExactCounts.supporterScore(12_345L));
        assertEquals("7", ExactCounts.supporterScore(7L));
        Locale.setDefault(Locale.GERMANY);
        assertEquals("1.234.567", ExactCounts.supporterScore(1_234_567L));
    }

    @Test public void battleScoresAloneShowTheSupportersOwnScoreWithoutChangingFeedCounts() {
        boolean controls = SettingsStatus.liveControlsEnabled;
        boolean counts = SettingsStatus.exactCountsEnabled;
        boolean scores = Settings.SHOW_EXACT_BATTLE_SCORES.savedValue();
        try {
            SettingsStatus.liveControlsEnabled = true;
            Settings.SHOW_EXACT_BATTLE_SCORES.save(true);
            Settings.SHOW_EXACT_COUNTS.save(false);
            Locale.setDefault(Locale.US);
            for (boolean installed : new boolean[]{false, true}) {
                SettingsStatus.exactCountsEnabled = installed;
                assertEquals("1,234,567", ExactCounts.supporterScore(1_234_567L));
                assertEquals("1,000,000", ExactCounts.supporterScore(1_000_000L));
                assertEquals("3,000,000,000", ExactCounts.supporterScore(3_000_000_000L));
                assertNull(ExactCounts.supporterScore(0));
                assertNull(ExactCounts.supporterScore(-1));
                assertNull(ExactCounts.format(1_234_567L));
            }
            SettingsStatus.liveControlsEnabled = false;
            assertNull(ExactCounts.supporterScore(1_234_567L));
        } finally {
            SettingsStatus.liveControlsEnabled = controls;
            SettingsStatus.exactCountsEnabled = counts;
            Settings.SHOW_EXACT_BATTLE_SCORES.save(scores);
        }
    }

    @Test public void anImportedCountChoiceDoesNotEnableScoresInALiveOnlyBuild() {
        boolean controls = SettingsStatus.liveControlsEnabled;
        boolean counts = SettingsStatus.exactCountsEnabled;
        boolean scores = Settings.SHOW_EXACT_BATTLE_SCORES.savedValue();
        try {
            SettingsStatus.liveControlsEnabled = true;
            SettingsStatus.exactCountsEnabled = false;
            Settings.SHOW_EXACT_COUNTS.save(true);
            Settings.SHOW_EXACT_BATTLE_SCORES.save(false);
            assertNull(ExactCounts.supporterScore(1_234_567L));
        } finally {
            SettingsStatus.liveControlsEnabled = controls;
            SettingsStatus.exactCountsEnabled = counts;
            Settings.SHOW_EXACT_BATTLE_SCORES.save(scores);
        }
    }

    @Test public void aRowWithNoScoreOrTheSwitchOffKeepsTikToksText() {
        Settings.SHOW_EXACT_COUNTS.save(true);
        assertNull("no score of its own: TikTok's text", ExactCounts.supporterScore(0L));
        assertNull(ExactCounts.supporterScore(-5L));
        Settings.SHOW_EXACT_COUNTS.save(false);
        assertNull(ExactCounts.supporterScore(1_234_567L));
    }
}
