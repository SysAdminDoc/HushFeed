/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.diagnostics.FeedFilterCounters;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** #777: a video whose list holds no search banner still showed the bar, from its suggested words. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SearchBarBelowVideosTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void start() {
        FeedFilterCounters.clear();
    }

    @After public void restore() {
        Settings.HIDE_BOTTOM_SEARCH_BAR.resetToDefault();
        FeedFilterCounters.clear();
    }

    private static String exportLine() {
        for (String line : FeedFilterCounters.report()) {
            if (line.startsWith(CardFilters.SEARCH_BAR_SOURCE + ":")) return line;
        }
        return null;
    }

    @Test public void theSwitchTakesTheBarAndTheExportCountsIt() {
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(true);

        assertFalse("a video with the bar loses it", CardFilters.keepSearchBar(1));
        assertFalse("a video without the bar stays without it", CardFilters.keepSearchBar(0));

        String line = exportLine();
        assertTrue(line, line != null && line.contains("2 lists") && line.contains("1 items")
                && line.contains("1 removed") && line.contains(TakoAiFilter.SEARCH_BANNER_REASON));
    }

    @Test public void withTheSwitchOffTikTokDecides() {
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(false);
        assertTrue(CardFilters.keepSearchBar(1));
        assertFalse(CardFilters.keepSearchBar(0));
    }
}
