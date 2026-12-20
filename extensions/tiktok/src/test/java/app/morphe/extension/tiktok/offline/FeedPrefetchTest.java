/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FeedPrefetchTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int PLAYER = 0x7919;
    private static final String STRATEGY = "{\"preload_strategy\":{\"name\":\"adaptive\",\"low_buf\":5,"
            + "\"high_buf\":20,\"tasks\":[{\"count\":5,\"size\":800,\"offset\":0}]}}";
    private static final String CONFIG = "{\"strategy_center_v1\":{\"feed\":" + STRATEGY
            + ",\"story\":" + STRATEGY + ",\"fullscreen_immersive\":" + STRATEGY + "}}";

    @After
    public void reset() {
        PausedProcess.set(false);
        Settings.FEED_PREFETCH_COUNT.resetToDefault();
    }

    @Test
    public void zeroAndPausedLeaveBothPlayersAlone() {
        assertEquals(Integer.valueOf(0), Settings.FEED_PREFETCH_COUNT.defaultValue);
        assertTrue(Settings.FEED_PREFETCH_COUNT.rebootApp);
        assertNative();
        Settings.FEED_PREFETCH_COUNT.save(10);
        PausedProcess.set(true);
        assertNative();
    }

    @Test
    public void initialRequestHasSpaceForTheCurrentVideoAndTheNextTen() {
        Settings.FEED_PREFETCH_COUNT.save(10);
        assertEquals(Integer.valueOf(11), FeedPrefetch.request(6));
        assertEquals(Integer.valueOf(20), FeedPrefetch.request(20));
        assertEquals(Integer.valueOf(0), FeedPrefetch.request(0));
        assertSame(null, FeedPrefetch.request(null));
    }

    private static void assertNative() {
        assertSame(CONFIG, FeedPrefetch.strategy(PLAYER, CONFIG));
        assertEquals(Integer.valueOf(6), FeedPrefetch.request(6));
        assertEquals(5, FeedPrefetch.count(5, 0));
        assertEquals(100, FeedPrefetch.progress(100));
    }

    @Test
    public void tenAppliesToTheFeedWithoutChangingTheByteBudgetOrOtherScenes() throws Exception {
        Settings.FEED_PREFETCH_COUNT.save(10);
        JSONObject center = new JSONObject(FeedPrefetch.strategy(PLAYER, CONFIG)).getJSONObject("strategy_center_v1");
        JSONObject feed = center.getJSONObject("feed").getJSONObject("preload_strategy");
        JSONObject task = feed.getJSONArray("tasks").getJSONObject(0);
        assertEquals(10, task.getInt("count"));
        assertEquals(800, task.getInt("size"));
        assertEquals(0, task.getInt("offset"));
        assertEquals(5, feed.getInt("low_buf"));
        assertEquals(20, feed.getInt("high_buf"));
        assertEquals(STRATEGY, center.getJSONObject("story").toString());
        assertEquals(STRATEGY, center.getJSONObject("fullscreen_immersive").toString());
    }

    @Test
    public void aShorterWindowClipsLaterTasksAndNeverExtendsPastIt() throws Exception {
        Settings.FEED_PREFETCH_COUNT.save(3);
        String config = CONFIG.replace("\"offset\":0}", "\"offset\":0},{\"offset\":2,\"count\":5},"
                + "{\"offset\":6,\"count\":2}");
        JSONArray tasks = new JSONObject(FeedPrefetch.strategy(PLAYER, config)).getJSONObject("strategy_center_v1")
                .getJSONObject("feed").getJSONObject("preload_strategy").getJSONArray("tasks");
        assertEquals(3, tasks.getJSONObject(0).getInt("count"));
        assertEquals(1, tasks.getJSONObject(1).getInt("count"));
        assertEquals(2, tasks.length());
    }

    @Test
    public void legacyPlayerStartsOnTheFirstProgressTickAndSkipsAlreadyCachedItems() {
        Settings.FEED_PREFETCH_COUNT.save(10);
        assertEquals(0, FeedPrefetch.progress(100));
        assertEquals(10, FeedPrefetch.count(5, 0));
        assertEquals(9, FeedPrefetch.count(5, 1));
        assertEquals(0, FeedPrefetch.count(5, 10));
        assertEquals(0, FeedPrefetch.count(0, 0));
        assertEquals(1, FeedPrefetch.count(1, -1));
    }

    @Test
    public void unknownOrDisabledStrategiesArePreservedVerbatim() {
        Settings.FEED_PREFETCH_COUNT.save(10);
        assertSame(CONFIG, FeedPrefetch.strategy(1, CONFIG));
        for (String json : new String[]{null, "", "{bad", "{}", STRATEGY,
                CONFIG.replace("\"feed\"", "\"engine_default\""),
                CONFIG.replace("\"count\":5", "\"count\":0"),
                CONFIG.replace("\"count\":5", "\"bad\":5")}) {
            assertSame(json, FeedPrefetch.strategy(PLAYER, json));
        }
    }
}
