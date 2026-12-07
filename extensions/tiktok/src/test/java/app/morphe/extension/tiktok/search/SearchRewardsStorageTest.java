package app.morphe.extension.tiktok.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.LinkedHashSet;

/**
 * Issue #522: the search page's template reads the coin's state from TikTok's hybrid pages'
 * storage, so the points card under the search box could show with every rewards service withheld.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SearchRewardsStorageTest {
    /** What 48.1.3's startup task stores for the search pages when the coin's module isn't downloaded. */
    private static final String[] TOUCH_POINTS = {
            "search_task_touch_point",
            "search_task_multi_touch_point",
            "search_periodic_task_touch_point",
    };

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        BaseSettings.DEBUG.save(false);
        SettingsStatus.hideSearchSuggestionsEnabled = true;
        SearchSuggestions.resetForTests();
    }

    @After
    public void tearDown() {
        Settings.HIDE_SEARCH_REWARDS.resetToDefault();
        SettingsStatus.hideSearchSuggestionsEnabled = false;
        SearchSuggestions.resetForTests();
    }

    @Test
    public void withTheSwitchOnTheCoinReadsAsNotDownloaded() {
        Settings.HIDE_SEARCH_REWARDS.save(true);
        assertEquals(Boolean.FALSE, SearchSuggestions.rewardsStorageAnswer("search_coin_plugin_installed"));
        for (String key : TOUCH_POINTS) {
            assertEquals(key, "", SearchSuggestions.rewardsStorageAnswer(key));
        }
        assertEquals("each key is logged once",
                new LinkedHashSet<>(Arrays.asList("search_coin_plugin_installed", "search_task_touch_point",
                        "search_task_multi_touch_point", "search_periodic_task_touch_point")),
                new LinkedHashSet<>(SearchSuggestions.rewardsNotedForTests()));
    }

    /** Every other page keeps its own storage, search keys and near misses included. */
    @Test
    public void otherKeysAreReadFromTheFile() {
        Settings.HIDE_SEARCH_REWARDS.save(true);
        for (String key : new String[]{"search_history", "search_coin_plugin_installed_v2", "task_touch_point",
                "live_coin_plugin_installed", "SEARCH_TASK_TOUCH_POINT", ""}) {
            assertNull(key, SearchSuggestions.rewardsStorageAnswer(key));
        }
        assertNull(SearchSuggestions.rewardsStorageAnswer(null));
        assertEquals(0, SearchSuggestions.rewardsNotedForTests().size());
    }

    @Test
    public void withTheSwitchOffTikToksStoredAnswerIsRead() {
        assertNull(SearchSuggestions.rewardsStorageAnswer("search_coin_plugin_installed"));
        for (String key : TOUCH_POINTS) assertNull(key, SearchSuggestions.rewardsStorageAnswer(key));
    }

    /** A saved switch from a build where the patch was left out changes nothing. */
    @Test
    public void unpatchedTheSwitchChangesNothing() {
        Settings.HIDE_SEARCH_REWARDS.save(true);
        SettingsStatus.hideSearchSuggestionsEnabled = false;
        assertNull(SearchSuggestions.rewardsStorageAnswer("search_coin_plugin_installed"));
        assertNull(SearchSuggestions.rewardsStorageAnswer("search_task_touch_point"));
    }

    /** The startup task stores the module's state through the same answer the rewards getters get. */
    @Test
    public void theStoredModuleStateFollowsTheSwitch() {
        assertEquals(true, SearchSuggestions.filterRewardsLoaded(true));
        Settings.HIDE_SEARCH_REWARDS.save(true);
        assertEquals(false, SearchSuggestions.filterRewardsLoaded(true));
        assertEquals(false, SearchSuggestions.filterRewardsLoaded(false));
    }
}
