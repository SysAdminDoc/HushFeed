/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.os.Looper;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FeedPrefetchTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int PLAYER = 0x7919;
    private static final String STRATEGY = "{\"preload_strategy\":{\"name\":\"adaptive\",\"low_buf\":5,"
            + "\"high_buf\":20,\"tasks\":[{\"count\":5,\"size\":800,\"offset\":0}]}}";
    private static final String CONFIG = "{\"strategy_center_v1\":{\"feed\":" + STRATEGY
            + ",\"story\":" + STRATEGY + ",\"fullscreen_immersive\":" + STRATEGY + "}}";

    private final boolean installed = SettingsStatus.feedPrefetchEnabled;

    @After
    public void reset() {
        PausedProcess.set(false);
        SettingsStatus.feedPrefetchEnabled = installed;
        FeedPrefetch.resetPagingForTests();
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

    public static final class Post {
        final int id;
        final int media;
        Post(int id) { this(id, id); }
        Post(int id, int media) { this.id = id; this.media = media; }
        public String getVideoId() { return "media-" + media; }
        public String getAid() { return id == -4 ? "" : id == -2 ? "10" : String.valueOf(id); }
        public Object getVideo() { return id == -1 ? null : this; }
        public boolean isAd() { return id == -2; }
        public Object getPhotoModeImageInfo() { return id == -3 ? this : null; }
    }

    public static final class Panel {
        final List<Post> posts = new ArrayList<>();
        int current, calls, readyChecks;
        boolean valid = true, resumed = true, bound = true;
        public List<Post> getAwemeList() { return posts; }
        public Post getCurrentAweme() { return bound ? posts.get(current) : null; }
        public boolean isResumed() { readyChecks++; return resumed; }
        public boolean isViewValid() { return valid; }
        public void next(String reason) {
            assertEquals("default_prefetch", reason);
            calls++;
        }
        boolean first = true;
        void deliver(boolean more) {
            if (first) FeedPrefetch.refreshed(this, posts, more, "next");
            else FeedPrefetch.delivered(this, posts, more, "next");
            first = false;
        }
        void advance(int ms) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        void drain() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    }

    private Panel launch(int ahead) {
        FeedPrefetch.resetPagingForTests();
        SettingsStatus.feedPrefetchEnabled = true;
        Settings.FEED_PREFETCH_COUNT.save(ahead);
        Panel panel = new Panel();
        for (int i = 0; i < 10; i++) panel.posts.add(new Post(i));
        return panel;
    }

    @Test
    public void shortFirstPageUsesGuardedPagingUntilTenDistinctVideosFollowTheCurrentOne() {
        Panel panel = launch(10);
        for (int id : new int[]{1, -1, -2, -3}) panel.posts.add(new Post(id));
        panel.deliver(true);
        assertEquals(0, panel.calls);
        panel.drain();
        assertEquals(1, panel.calls);
        panel.posts.add(new Post(10));
        panel.deliver(true);
        panel.drain();
        assertEquals(1, panel.calls);
    }

    @Test
    public void onlyPlayableRowsCanClaimAnId() {
        Panel panel = launch(10);
        panel.posts.add(new Post(-2));
        panel.posts.add(new Post(10));
        panel.deliver(true);
        panel.drain();
        assertEquals(0, panel.calls);
    }

    @Test
    public void missingIdsDoNotCountAsUpcomingVideos() {
        Panel panel = launch(10);
        panel.posts.add(new Post(-4));
        panel.deliver(true);
        panel.drain();
        assertEquals(1, panel.calls);
    }

    @Test
    public void aColdStartMayDeliverBeforeThePanelResumesAndTheFirstVideoBinds() {
        Panel panel = launch(10);
        panel.bound = panel.resumed = false;
        panel.deliver(true);
        panel.advance(170);
        panel.resumed = true;
        panel.advance(170);
        assertEquals(0, panel.calls);
        panel.bound = true;
        panel.advance(400);
        assertEquals(1, panel.calls);
    }

    @Test
    public void delayedChecksExpireAndNeverRunAfterAnExhaustedPage() {
        Panel panel = launch(10);
        panel.bound = false;
        panel.deliver(true);
        panel.advance(2000);
        panel.bound = true;
        panel.advance(500);
        assertEquals(0, panel.calls);

        panel = launch(10);
        panel.resumed = false;
        panel.deliver(true);
        panel.advance(100);
        panel.deliver(false);
        panel.resumed = true;
        panel.advance(500);
        assertEquals(0, panel.calls);
    }

    @Test
    public void pausingDuringBindingEndsTheStartupWindow() {
        Panel panel = launch(10);
        panel.deliver(true);
        PausedProcess.set(true);
        panel.drain();
        PausedProcess.set(false);
        panel.deliver(true);
        panel.drain();
        assertEquals(0, panel.calls);
    }

    @Test
    public void replacingTheOpeningVideoBeforeBindCancelsTheRequest() {
        Panel panel = launch(10);
        panel.deliver(true);
        panel.posts.set(0, new Post(75));
        panel.drain();
        assertEquals(0, panel.calls);
    }

    @Test
    public void unknownHomePoliciesKeepTheirOwnTaskRules() {
        Settings.FEED_PREFETCH_COUNT.save(10);
        String other = DOWNLOADED.replace("dynamic", "other");
        assertSame(other, FeedPrefetch.strategy(PRELOAD, other));
    }

    @Test
    public void twentyCanNeedAnotherPageButNoProgressStopsTheChain() {
        Panel panel = launch(20);
        panel.deliver(true);
        panel.drain();
        assertEquals(1, panel.calls);
        panel.posts.add(new Post(10));
        panel.deliver(true);
        panel.drain();
        assertEquals(2, panel.calls);
        panel.posts.add(new Post(10));
        panel.deliver(true);
        panel.drain();
        assertEquals(2, panel.calls);
    }

    @Test
    public void zeroPauseEndOfFeedAndLeavingTheFirstVideoCancelPendingPages() {
        Panel panel = launch(0);
        panel.deliver(true);
        Settings.FEED_PREFETCH_COUNT.save(10);
        panel.deliver(true);
        panel.drain();
        assertEquals(0, panel.calls);
        panel = launch(10);
        panel.deliver(true);
        PausedProcess.set(true);
        panel.drain();
        assertEquals(0, panel.calls);
        PausedProcess.set(false);
        panel = launch(10);
        panel.deliver(true);
        panel.deliver(false);
        panel.drain();
        assertEquals(0, panel.calls);
        panel = launch(10);
        panel.deliver(true);
        panel.current++;
        panel.drain();
        assertEquals(0, panel.calls);
        panel = launch(10);
        panel.deliver(true);
        panel.valid = false;
        panel.drain();
        assertEquals(0, panel.calls);
    }

    @Test
    public void switchingPanelsDoesNotContinueThePreviousRequest() {
        Panel a = launch(20);
        a.deliver(true);
        a.drain();
        Panel b = new Panel();
        b.posts.addAll(a.posts);
        b.posts.add(new Post(10));
        FeedPrefetch.delivered(b, b.posts, true, "next");
        b.drain();
        assertEquals(0, b.calls);
    }

    @Test
    public void aRefreshWithTheSameOpeningPostIsNotAnotherPage() {
        Panel panel = launch(20);
        panel.deliver(true);
        panel.drain();
        panel.posts.add(new Post(10));
        FeedPrefetch.refreshed(panel, panel.posts, true, "next");
        panel.drain();
        assertEquals(1, panel.calls);
    }

    @Test
    public void theResponseCanHaveEnoughVideosBeforeItsTailBinds() {
        Panel panel = launch(10);
        List<Post> page = new ArrayList<>(panel.posts);
        page.add(new Post(10));
        FeedPrefetch.refreshed(panel, page, true, "next");
        panel.drain();
        assertEquals(0, panel.calls);
        panel.posts.add(new Post(10));
        panel.advance(350);
        assertEquals(0, panel.calls);
    }

    @Test
    public void anAppendCanReachThePanelAfterTheCallback() {
        Panel panel = launch(20);
        panel.deliver(true);
        panel.drain();
        Post next = new Post(10);
        FeedPrefetch.delivered(panel, List.of(next), true, "next");
        panel.drain();
        assertEquals(1, panel.calls);
        panel.posts.add(next);
        panel.advance(200);
        assertEquals(2, panel.calls);
    }

    @Test
    public void separatePostsWithTheSameVideoDoNotFillTwoSlots() {
        Panel panel = launch(10);
        panel.posts.add(new Post(10, 9));
        panel.deliver(true);
        panel.drain();
        assertEquals(1, panel.calls);
    }

    @Test
    public void aLastPageStillStartsTheBufferWithoutRequestingAnotherPage() {
        Panel panel = launch(10);
        panel.posts.add(new Post(10));
        panel.deliver(false);
        panel.drain();
        assertEquals(0, panel.calls);
        int checks = panel.readyChecks;
        panel.advance(900);
        assertTrue(panel.readyChecks > checks);
    }

    @org.robolectric.annotation.Implements(value = FeedStartupBuffer.class, isInAndroidSdk = false)
    public static class DataSaver {
        @org.robolectric.annotation.Implementation
        protected static int saverMode() { return 2; }
    }

    @Test
    @Config(shadows = DataSaver.class)
    public void saverModePreservesNativeRequestsAndThePlayerPolicy() {
        Panel panel = launch(10);
        assertTrue(FeedStartupBuffer.savingData());
        assertNative();
        panel.deliver(true);
        panel.drain();
        assertEquals(0, panel.calls);
    }

    @Test
    public void finalAppendWaitsForTheVideoAfterAnAd() {
        Panel panel = launch(10);
        panel.deliver(true);
        panel.drain();
        Post ad = new Post(-2);
        Post video = new Post(10);
        panel.posts.add(ad);
        FeedPrefetch.delivered(panel, List.of(ad, video), false, "next");
        panel.drain();
        panel.posts.add(video);
        panel.advance(700);
        int checks = panel.readyChecks;
        panel.advance(800);
        assertEquals(1, panel.calls);
        assertTrue(panel.readyChecks > checks);
    }

    @Test
    public void anEmptyLastCallbackStillUsesAlreadyBoundVideos() {
        Panel panel = launch(10);
        panel.deliver(true);
        panel.drain();
        panel.posts.add(new Post(10));
        FeedPrefetch.delivered(panel, List.of(), false, "next");
        panel.drain();
        int checks = panel.readyChecks;
        panel.advance(1200);
        assertEquals(1, panel.calls);
        assertTrue(panel.readyChecks > checks);
    }

    @Test
    public void aPageWithMoreResultsCanStillFillTheWindowAsItBinds() {
        Panel panel = launch(10);
        panel.posts.remove(9);
        panel.deliver(true);
        panel.drain();
        List<Post> additions = List.of(new Post(9), new Post(-2), new Post(10));
        panel.posts.addAll(additions.subList(0, 2));
        FeedPrefetch.delivered(panel, additions, true, "next");
        panel.drain();
        panel.posts.add(additions.get(2));
        panel.advance(1500);
        assertEquals(1, panel.calls);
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

    private static final int PRELOAD = 31010;
    private static final String DOWNLOADED = """
            {"strategy_center_v1":{
              "scene_home_page":{"preload_strategy":{"name":"dynamic",
                "high_max_count":6,"low_max_count":5,
                "backward_tasks":[
                  {"count":5,"offset":-2,"size":800,"download_progress":100},
                  {"count":3,"offset":-1,"size":1200,"download_progress":100}],
                "tasks":[
                  {"count":6,"offset":0,"size":550},
                  {"count":5,"offset":0,"size":1000},
                  {"count":5,"offset":0,"size":1500}]}},
              "scene_feed":{"preload_strategy":{"tasks":[{"count":6,"offset":0,"size":550}]}},
              "landscape_feed":{"preload_strategy":{"tasks":[{"count":7,"offset":0,"size":550}]}},
              "scene_search":{"preload_strategy":{"tasks":[{"count":5,"offset":0,"size":800}]}}
            }}
            """;

    @Test
    public void downloadedHomeStrategyExpandsOnlyTheFirstForwardPass() throws Exception {
        Settings.FEED_PREFETCH_COUNT.save(10);
        JSONObject before = new JSONObject(DOWNLOADED).getJSONObject("strategy_center_v1");
        JSONObject after = new JSONObject(FeedPrefetch.strategy(PRELOAD, DOWNLOADED)).getJSONObject("strategy_center_v1");
        JSONObject policy = after.getJSONObject("scene_home_page").getJSONObject("preload_strategy");
        JSONArray tasks = policy.getJSONArray("tasks");
        assertEquals(10, policy.getInt("high_max_count"));
        assertEquals(10, policy.getInt("low_max_count"));
        policy.put("high_max_count", 6).put("low_max_count", 5);
        assertEquals(10, tasks.getJSONObject(0).getInt("count"));
        assertEquals(550, tasks.getJSONObject(0).getInt("size"));
        tasks.getJSONObject(0).put("count", 6);
        assertEquals(before.toString(), after.toString());
    }

    @Test
    public void smallDownloadedWindowClipsAllForwardPassesAndLeavesBackwardTasksAlone() throws Exception {
        Settings.FEED_PREFETCH_COUNT.save(2);
        JSONObject center = new JSONObject(FeedPrefetch.strategy(PRELOAD, DOWNLOADED)).getJSONObject("strategy_center_v1");
        JSONObject policy = center.getJSONObject("scene_home_page").getJSONObject("preload_strategy");
        JSONArray tasks = policy.getJSONArray("tasks");
        assertEquals(3, tasks.length());
        assertEquals(2, policy.getInt("high_max_count"));
        assertEquals(2, policy.getInt("low_max_count"));
        for (int i = 0; i < tasks.length(); i++) assertEquals(2, tasks.getJSONObject(i).getInt("count"));
        assertEquals(5, policy.getJSONArray("backward_tasks").getJSONObject(0).getInt("count"));
        assertEquals(3, policy.getJSONArray("backward_tasks").getJSONObject(1).getInt("count"));
    }

    @Test
    public void downloadedStrategyRequiresAnEnabledWindowAndTheMatchingSceneAndSelector() {
        Settings.FEED_PREFETCH_COUNT.save(0);
        assertSame(DOWNLOADED, FeedPrefetch.strategy(PRELOAD, DOWNLOADED));
        Settings.FEED_PREFETCH_COUNT.save(10);
        assertSame(DOWNLOADED, FeedPrefetch.strategy(PLAYER, DOWNLOADED));
        assertSame(CONFIG, FeedPrefetch.strategy(PRELOAD, CONFIG));
        String offline = DOWNLOADED.replace("scene_home_page", "scene_home_page_offline_mode");
        assertSame(offline, FeedPrefetch.strategy(PRELOAD, offline));
        PausedProcess.set(true);
        assertSame(DOWNLOADED, FeedPrefetch.strategy(PRELOAD, DOWNLOADED));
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
