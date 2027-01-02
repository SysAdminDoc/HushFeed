/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.feedfilter.FeedItemsFilter;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeRawAd;
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** For You put back where it was left after the app was closed (#761). */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class KeptFeedTest {
    /** A video the way the feed hands it over, with only what the list and the filters read. */
    public static final class Video extends Aweme {
        final String id;
        final String kind;
        /** AdsFilter reads this one by its own name. */
        public String commercialVideoInfo;
        /** LiveFilter reads this one by its own name; 101 is a LIVE. */
        public int awemeType;

        Video(String id, String kind) {
            this.id = id;
            this.kind = kind;
            if (kind.equals("partnership")) commercialVideoInfo = "paid partnership";
            if (kind.equals("live")) awemeType = 101;
            if (kind.equals("card")) awemeType = 105;
        }

        @Override public String getAid() { return id; }
        @Override public int getAwemeType() { return awemeType; }
        @Override public boolean isAd() { return kind.equals("ad"); }
        @Override public boolean isSoftAd() { return false; }
        @Override public AwemeRawAd getAwemeRawAd() { return kind.equals("raw ad") ? new AwemeRawAd() : null; }
        @Override public boolean isWithPromotionalMusic() { return false; }
        @Override public long getLiveId() { return 0; }
        @Override public boolean isLiveReplay() { return false; }
        @Override public String getLiveType() { return null; }
        @Override public boolean getIsTikTokStory() { return kind.equals("story"); }
        @Override public String getShareUrl() { return null; }
        @Override public AwemeStatistics getStatistics() { return null; }
        @Override public long getCreateTime() { return 0; }
        public String getRequestId() { return "request of " + id; }
    }

    /** RecommendFeedFragmentPanel's own names for its list, its current video and its request for more. */
    public static final class Panel {
        final List<Aweme> videos;
        int current;
        final List<String> moves = new ArrayList<>();
        /** The reasons TikTok's own request for more ran with. */
        final List<String> asked = new ArrayList<>();

        Panel(List<Aweme> videos, int current) {
            this.videos = videos;
            this.current = current;
        }

        public List<Aweme> getAwemeList() { return videos; }
        public Aweme getCurrentAweme() { return videos.get(current); }
        public void moveTo(int position, boolean smooth) { moves.add(position + " " + smooth); }
        /** FullFeedFragmentPanel's request for more on 48.4.2, the one checkLoadMore ends in. */
        public void LLZZZIL(String reason) { asked.add(reason); }
    }

    /** For You takes a list, as the patch hands it over: the request for more by name, then the list. */
    private static void deliver(Panel panel, List<Aweme> videos) {
        KeptFeed.loadsMoreWith("LLZZZIL");
        KeptFeed.arrived(panel, videos, "moveTo");
    }

    private final List<String> written = new ArrayList<>();
    private String padding = "";
    /** A video whose turning into text waits for {@link #slowGo}, as a slow phone's would. */
    private volatile String slowVideo;
    private final CountDownLatch slowGo = new CountDownLatch(1);
    private ActivityController<Activity> main;
    /** The extension only holds the feed on screen weakly, and so would this test. */
    private Panel shown;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        KeptFeed.restartForTests();
        KeptFeed.versionForTests = "48.4.2";
        KeptFeed.codecForTests = new KeptFeed.Codec() {
            @Override public String write(Object video) throws Exception {
                Video item = (Video) video;
                if (item.id.equals(slowVideo)) slowGo.await(5, TimeUnit.SECONDS);
                synchronized (written) {
                    written.add(item.id);
                }
                return item.id + "|" + item.kind + "|" + padding;
            }

            @Override public Object read(String json) {
                String[] parts = json.split("\\|", 3);
                if (parts.length < 3) throw new IllegalArgumentException(json);
                return new Video(parts[0], parts[1]);
            }
        };
        SignedInUser.idForTests = "1001";
        Settings.REMOVE_ADS.save(false);
        Settings.KEEP_FOR_YOU_LIST.save(true);
        KeptFeed.file().delete();
        main = Robolectric.buildActivity(Activity.class).setup();
        Utils.setActivity(main.get());
    }

    @After
    public void tearDown() throws Exception {
        Utils.awaitBackgroundTasksForTests();
        KeptFeed.restartForTests();
        KeptFeed.codecForTests = null;
        KeptFeed.versionForTests = null;
        KeptFeed.file().delete();
        SignedInUser.idForTests = null;
        Settings.REMOVE_ADS.resetToDefault();
        Settings.HIDE_PAID_PARTNERSHIP.resetToDefault();
        Settings.KEEP_FOR_YOU_LIST.resetToDefault();
        Settings.KEEP_FOR_YOU_LIST_HOURS.resetToDefault();
    }

    private static List<Aweme> videos(int from, int to) {
        List<Aweme> videos = new ArrayList<>();
        for (int i = from; i <= to; i++) videos.add(new Video("v" + i, "video"));
        return videos;
    }

    private static List<String> ids(List<?> videos) {
        List<String> ids = new ArrayList<>();
        for (Object video : videos) ids.add(((Aweme) video).getAid());
        return ids;
    }

    private void show(List<Aweme> videos, int current) {
        shown = new Panel(videos, current);
        KeptFeed.arrived(shown, videos, "moveTo");
    }

    /** The feed on screen, then the Home button. */
    private void leaveAt(List<Aweme> videos, int current) throws Exception {
        show(videos, current);
        main.pause().stop();
        Utils.awaitBackgroundTasksForTests();
    }

    /** A new process: TikTok reads its cached list, then the feed takes one. */
    private static FeedItemList restart(FeedItemList own) {
        KeptFeed.restartForTests();
        KeptFeed.replacesColdStart();
        return (FeedItemList) KeptFeed.coldStart(own);
    }

    @Test
    public void theNextStartOpensAtTheVideoLeftWithTheOnesAroundIt() throws Exception {
        leaveAt(videos(0, 79), 40);
        KeptFeed.restartForTests();

        assertTrue("TikTok would get another list's first video ready", KeptFeed.replacesColdStart());
        FeedItemList list = (FeedItemList) KeptFeed.coldStart(null);
        // 20 above the one on screen and 30 below it.
        assertEquals(ids(videos(20, 70)), ids(list.items));
        assertEquals("the feed has to go on asking for more", 1, list.hasMore);
        assertEquals("request of v20", list.requestId);

        Panel panel = new Panel(new ArrayList<>(list.items), 0);
        KeptFeed.arrived(panel, list.items, "moveTo");
        assertEquals("v40, without scrolling there", List.of("20 false"), panel.moves);

        // A pull to refresh afterwards is TikTok's own.
        KeptFeed.arrived(panel, panel.videos, "moveTo");
        assertEquals(1, panel.moves.size());
    }

    /** A page of For You from the server, as TikTok's fetch hands it over. */
    private static FeedItemList fetched(List<Aweme> videos) {
        FeedItemList page = new FeedItemList();
        page.items = new ArrayList<>(videos);
        KeptFeed.asks(2);
        KeptFeed.withoutRepeats(page);
        return page;
    }

    /**
     * #761 on the S22, pass y: after a cold start For You opened on the kept video, its last, and
     * never asked for the page after it. For You asks for more only once a page came from the
     * server, and the list put back goes in as TikTok's feed cache list, which never counts as one.
     */
    @Test
    public void aListPutBackAtAStartLetsTikTokAskForTheNextPage() throws Exception {
        leaveAt(videos(0, 15), 15);
        FeedItemList list = restart(null);
        assertEquals(ids(videos(0, 15)), ids(list.items));
        assertEquals("TikTok's own answer, before anything is put back", 0, KeptFeed.armed(0));

        // The pager is on the kept video, while TikTok's own place for its check stays at the top.
        shown = new Panel(new ArrayList<>(list.items), 15);
        deliver(shown, list.items);
        assertEquals(List.of("15 false"), shown.moves);
        assertEquals("the list put back counts as a page from the server", 1, KeptFeed.armed(0));
        wait(KeptFeed.PROVEN_MS);
        assertEquals("on its last video, TikTok's own request for more runs", List.of("default_prefetch"), shown.asked);
    }

    /**
     * #761 on the S22, pass z: a list put back got one page from the server and none after it.
     * The page goes in below and leaves the list on screen, so the next one is asked for the same
     * way as the reader nears the end again, until the feed starts over.
     */
    @Test
    public void aListPutBackGoesOnAskingNearItsEndUntilTheFeedStartsOver() throws Exception {
        leaveAt(videos(0, 15), 15);
        FeedItemList list = restart(null);
        shown = new Panel(new ArrayList<>(list.items), 15);
        deliver(shown, list.items);
        wait(KeptFeed.PROVEN_MS);
        assertEquals(1, shown.asked.size());

        shown.videos.addAll(fetched(videos(100, 105)).items);
        assertEquals("a page added below leaves the list put back on screen", 1, KeptFeed.armed(0));
        swipeTo(16);
        assertEquals("five below, more than TikTok's usual three from the end", 1, shown.asked.size());
        swipeTo(19);
        assertEquals("within three of the end it asks again", List.of("default_prefetch", "default_prefetch"), shown.asked);

        FeedItemList fresh = new FeedItemList();
        fresh.items = videos(200, 205);
        KeptFeed.asks(1);
        KeptFeed.withoutRepeats(fresh);
        assertEquals("a pull to refresh starts the feed over, and the mark is TikTok's own again", 0, KeptFeed.armed(0));
        swipeTo(21);
        assertEquals("and so is asking for more", 2, shown.asked.size());
    }

    /**
     * #761 on the S22, pass af: after a tap on Home, For You had the new page and then the list put
     * back from its top, so the videos seen before this start came back after ten new ones. TikTok
     * keeps a cache list's rest under a page that starts the feed over, and it saw none of the
     * videos above where the list opened. Those go; the ones the reader hadn't come to stay.
     */
    @Test
    public void aRefreshLeavesTheVideosSeenBeforeOutFromUnderTheNewPage() throws Exception {
        leaveAt(videos(0, 30), 15);
        FeedItemList list = restart(null);
        shown = new Panel(new ArrayList<>(list.items), 15);
        deliver(shown, list.items);
        assertEquals(List.of("15 false"), shown.moves);

        FeedItemList fresh = new FeedItemList();
        fresh.items = videos(200, 209);
        KeptFeed.asks(3);
        KeptFeed.withoutRepeats(fresh);
        // What TikTok hands the panel: the new page, then the rest of the list it read as its cache.
        List<Aweme> refreshed = new ArrayList<>(fresh.items);
        refreshed.addAll(list.items);
        // Another feed's page comes through the same method and is left alone.
        KeptFeed.latestArrives(new Object(), refreshed);
        assertEquals(10 + list.items.size(), refreshed.size());
        KeptFeed.latestArrives(shown, refreshed);
        List<Aweme> expected = new ArrayList<>(videos(200, 209));
        expected.addAll(videos(16, 30));
        assertEquals(ids(expected), ids(refreshed));

        // Only the refresh that took the list away is changed. TikTok's next one is its own.
        List<Aweme> later = new ArrayList<>(videos(300, 309));
        later.addAll(videos(0, 5));
        KeptFeed.refreshArrives(later);
        assertEquals(16, later.size());
    }

    /** What TikTok stashes as For You closes: the videos below the one on screen, in a copy of its last page. */
    private static FeedItemList stash(List<Aweme> videos, int current) {
        FeedItemList unwatched = new FeedItemList();
        unwatched.items = new ArrayList<>(videos.subList(current + 1, videos.size()));
        unwatched.hasMore = 1;
        unwatched.cursor = 4242;
        return unwatched;
    }

    /**
     * #761 on the S22: TikTok swiped out of Recents kept its process, and the list put back as a
     * cold start list there stuck on its last video, since TikTok's first page from the server went
     * in above it. A process that lives on opens with its stash, a page of TikTok's own, so the kept
     * videos go in front of it there and the next page still comes from the same cursor.
     */
    @Test
    public void closingTikTokWithoutEndingItsProcessOpensWhereItWasAndKeepsLoading() throws Exception {
        List<Aweme> feed = videos(0, 79);
        leaveAt(feed, 40);
        FeedItemList unwatched = stash(feed, 40);
        KeptFeed.stashes(unwatched);
        assertEquals("TikTok is only in the background", ids(videos(41, 79)), ids(unwatched.items));

        main.destroy();
        KeptFeed.stashes(unwatched);
        assertEquals("20 above the one on screen, it, and all below", ids(videos(20, 79)), ids(unwatched.items));
        assertEquals("the next page comes from TikTok's own cursor", 4242, unwatched.cursor);
        assertEquals("and TikTok still asks for it", 1, unwatched.hasMore);
        KeptFeed.stashes(null);

        main = Robolectric.buildActivity(Activity.class).setup();
        Utils.setActivity(main.get());
        shown = new Panel(new ArrayList<>(unwatched.items), 20);
        deliver(shown, unwatched.items);
        assertEquals("v40, without scrolling there", List.of("20 false"), shown.moves);
        // Pass y on the S22: opened there, then stuck four videos on with no page asked for.
        assertEquals("For You may ask the server for more", 1, KeptFeed.armed(0));
        wait(KeptFeed.PROVEN_MS);
        assertEquals("39 below, nowhere near the end", List.of(), shown.asked);
        swipeTo(57);
        assertEquals("and TikTok's own request runs near the end", List.of("default_prefetch"), shown.asked);
        KeptFeed.arrived(shown, shown.videos, "moveTo");
        assertEquals("a refresh afterwards is TikTok's own", 1, shown.moves.size());
    }

    /** #761: the video swiped away on was a For You LIVE preview, which isn't kept. */
    @Test
    public void aLiveOnScreenAsTikTokClosesOpensAtTheVideoAfterIt() throws Exception {
        List<Aweme> feed = videos(0, 9);
        feed.set(5, new Video("live5", "live"));
        leaveAt(feed, 5);
        main.destroy();
        FeedItemList unwatched = stash(feed, 5);
        KeptFeed.stashes(unwatched);
        assertEquals(List.of("v0", "v1", "v2", "v3", "v4", "v6", "v7", "v8", "v9"), ids(unwatched.items));

        Panel panel = new Panel(new ArrayList<>(unwatched.items), 0);
        KeptFeed.arrived(panel, unwatched.items, "moveTo");
        assertEquals("v6", List.of("5 false"), panel.moves);
    }

    @Test
    public void onlyTikTokClosingFillsTheStash() throws Exception {
        List<Aweme> feed = videos(0, 9);
        leaveAt(feed, 4);
        ActivityController<Activity> profile = Robolectric.buildActivity(Activity.class).setup();
        profile.pause().stop().destroy();
        FeedItemList unwatched = stash(feed, 4);
        KeptFeed.stashes(unwatched);
        assertEquals("another screen closed", ids(videos(5, 9)), ids(unwatched.items));

        main.start().resume();
        main.recreate();
        KeptFeed.stashes(unwatched);
        assertEquals("the phone was turned", ids(videos(5, 9)), ids(unwatched.items));
    }

    @Test
    public void withTheOptionOffTikToksStashStaysItsOwn() throws Exception {
        List<Aweme> feed = videos(0, 9);
        leaveAt(feed, 4);
        Settings.KEEP_FOR_YOU_LIST.save(false);
        main.destroy();
        FeedItemList unwatched = stash(feed, 4);
        KeptFeed.stashes(unwatched);
        assertEquals(ids(videos(5, 9)), ids(unwatched.items));

        Panel panel = new Panel(new ArrayList<>(unwatched.items), 0);
        KeptFeed.arrived(panel, unwatched.items, "moveTo");
        assertEquals(List.of(), panel.moves);
    }

    @Test
    public void aStartThatTakesTheListUsesItUp() throws Exception {
        leaveAt(videos(0, 9), 4);
        FeedItemList own = new FeedItemList();

        assertEquals(10, restart(own).items.size());
        assertFalse("a list TikTok can't show would come back on every start", KeptFeed.file().exists());
        assertSame("the second refresh of the same start", own, KeptFeed.coldStart(own));
        assertSame("the start after a crash", own, restart(own));
    }

    @Test
    public void withTheOptionOffNothingIsWrittenOrReplaced() throws Exception {
        Settings.KEEP_FOR_YOU_LIST.save(false);
        leaveAt(videos(0, 9), 4);
        assertFalse(KeptFeed.file().exists());
        assertEquals("a video was turned into text with the option off", List.of(), written);

        KeptFeed.restartForTests();
        assertFalse(KeptFeed.replacesColdStart());
        FeedItemList own = new FeedItemList();
        own.items = new ArrayList<>(videos(0, 3));
        assertSame(own, KeptFeed.coldStart(own));
        assertNull(KeptFeed.coldStart(null));
        Panel panel = new Panel(videos(0, 3), 0);
        KeptFeed.arrived(panel, panel.videos, "moveTo");
        assertEquals(List.of(), panel.moves);
    }

    @Test
    public void turningItOffDropsTheListAlreadyKept() throws Exception {
        leaveAt(videos(0, 9), 4);
        assertTrue(KeptFeed.file().exists());
        Settings.KEEP_FOR_YOU_LIST.save(false);
        main.start().resume().pause().stop();
        Utils.awaitBackgroundTasksForTests();
        assertFalse(KeptFeed.file().exists());

        Settings.KEEP_FOR_YOU_LIST.save(true);
        main.start().resume().pause().stop();
        Utils.awaitBackgroundTasksForTests();
        assertTrue(KeptFeed.file().exists());
        Settings.KEEP_FOR_YOU_LIST.save(false);
        FeedItemList own = new FeedItemList();
        assertSame(own, restart(own));
        assertFalse(KeptFeed.file().exists());
    }

    @Test
    public void anotherAccountNeverSeesTheList() throws Exception {
        leaveAt(videos(0, 9), 4);
        SignedInUser.idForTests = "2002";
        FeedItemList own = new FeedItemList();
        assertSame(own, restart(own));
        assertFalse("the first account's list was left behind", KeptFeed.file().exists());
    }

    @Test
    public void anAccountServiceThatIsntUpYetDoesntCostTheList() throws Exception {
        leaveAt(videos(0, 9), 4);
        KeptFeed.restartForTests();
        // TikTok reads its cache early, while the account service can still say nobody's signed in.
        SignedInUser.idForTests = "";
        assertFalse(KeptFeed.replacesColdStart());
        SignedInUser.idForTests = "1001";
        assertEquals(10, ((FeedItemList) KeptFeed.coldStart(new FeedItemList())).items.size());
    }

    @Test
    public void anotherTikTokVersionStartsOver() throws Exception {
        leaveAt(videos(0, 9), 4);
        KeptFeed.versionForTests = "48.4.0";
        FeedItemList own = new FeedItemList();
        assertSame(own, restart(own));
        assertFalse(KeptFeed.file().exists());
    }

    @Test
    public void aListIsGoodForTwoDays() throws Exception {
        leaveAt(videos(0, 9), 4);
        KeptFeed.Saved saved = KeptFeed.read(KeptFeed.file());
        long hour = 60 * 60 * 1000L;
        assertNull(KeptFeed.reject(saved, "48.4.2", saved.at + 47 * hour));
        assertEquals("it's too old", KeptFeed.reject(saved, "48.4.2", saved.at + 49 * hour));
        assertEquals("a clock set back", "it's too old", KeptFeed.reject(saved, "48.4.2", saved.at - hour));
    }

    /** #790 */
    @Test
    public void howLongAListIsGoodForIsTheReadersPick() throws Exception {
        leaveAt(videos(0, 9), 4);
        KeptFeed.Saved saved = KeptFeed.read(KeptFeed.file());
        long hour = 60 * 60 * 1000L;
        for (int hours : new int[]{6, 12, 24, 72}) {
            Settings.KEEP_FOR_YOU_LIST_HOURS.save(String.valueOf(hours));
            assertNull(hours + " hours", KeptFeed.reject(saved, "48.4.2", saved.at + (hours - 1) * hour));
            assertEquals(hours + " hours", "it's too old", KeptFeed.reject(saved, "48.4.2", saved.at + (hours + 1) * hour));
        }
        Settings.KEEP_FOR_YOU_LIST_HOURS.save("a while");
        assertNull("no number is two days", KeptFeed.reject(saved, "48.4.2", saved.at + 47 * hour));
        assertEquals("it's too old", KeptFeed.reject(saved, "48.4.2", saved.at + 49 * hour));
    }

    /** #790: TikTok started on another tab, and Refresh For You came before the feed was ever up. */
    @Test
    public void aFreshForYouAskedForBeforeItOpensDropsTheList() throws Exception {
        leaveAt(videos(0, 9), 4);
        KeptFeed.restartForTests();
        assertTrue("the list is waiting", KeptFeed.replacesColdStart());
        KeptFeed.forget();
        assertFalse(KeptFeed.replacesColdStart());
        FeedItemList own = new FeedItemList();
        assertSame(own, KeptFeed.coldStart(own));
        Utils.awaitBackgroundTasksForTests();
        assertFalse("it would come back on the next start", KeptFeed.file().exists());
    }

    @Test
    public void aVideoTheFiltersHideNowStaysHidden() throws Exception {
        List<Aweme> videos = videos(0, 9);
        videos.set(4, new Video("v4", "partnership"));
        videos.set(5, new Video("v5", "partnership"));
        videos.set(7, new Video("v7", "partnership"));
        leaveAt(videos, 4);

        Settings.HIDE_PAID_PARTNERSHIP.save(true);
        FeedItemList list = restart(null);
        assertEquals(List.of("v0", "v1", "v2", "v3", "v6", "v8", "v9"), ids(list.items));
        // The one on screen is gone, so it's the next one that's left.
        Panel panel = new Panel(new ArrayList<>(list.items), 0);
        KeptFeed.arrived(panel, list.items, "moveTo");
        assertEquals(List.of("4 false"), panel.moves);
    }

    @Test
    public void aListTheFiltersHideWholeLeavesTheStartToTikTok() throws Exception {
        leaveAt(new ArrayList<>(Arrays.asList(new Video("a", "partnership"), new Video("b", "partnership"))), 1);
        Settings.HIDE_PAID_PARTNERSHIP.save(true);
        FeedItemList own = new FeedItemList();
        assertSame(own, restart(own));
    }

    @Test
    public void onlyVideosAreKept() throws Exception {
        leaveAt(new ArrayList<>(Arrays.asList(new Video("live", "live"), new Video("a", "video"),
                new Video("story", "story"), new Video("ad", "ad"), new Video("raw", "raw ad"),
                new Video("card", "card"), new Video("b", "video"))), 3);
        FeedItemList list = restart(null);
        assertEquals(List.of("a", "b"), ids(list.items));
        // An ad was on screen, so the feed opens at the next video after it.
        Panel panel = new Panel(new ArrayList<>(list.items), 0);
        KeptFeed.arrived(panel, list.items, "moveTo");
        assertEquals(List.of("1 false"), panel.moves);
    }

    @Test
    public void theFileStaysUnderItsLimitWithTheVideosNearestTheOneOnScreen() throws Exception {
        char[] megabyte = new char[1024 * 1024];
        Arrays.fill(megabyte, 'x');
        padding = new String(megabyte);
        leaveAt(videos(0, 79), 40);

        KeptFeed.Saved saved = KeptFeed.read(KeptFeed.file());
        int bytes = 0;
        for (String video : saved.videos) bytes += video.length();
        assertTrue("held " + bytes, bytes <= KeptFeed.MOST_BYTES);
        // Seven videos of a little over 1 MB each fit in 8 MB.
        assertEquals(List.of("v37", "v38", "v39", "v40", "v41", "v42", "v43"), ids(restart(null).items));
    }

    @Test
    public void aFileThatIsntAListIsDropped() throws Exception {
        for (byte[] bytes : List.of(new byte[0], "not a list".getBytes("UTF-8"), cutShort())) {
            Files.write(KeptFeed.file().toPath(), bytes);
            FeedItemList own = new FeedItemList();
            assertSame(own, restart(own));
            assertFalse(KeptFeed.file().exists());
        }
    }

    private byte[] cutShort() throws Exception {
        leaveAt(videos(0, 9), 4);
        byte[] whole = Files.readAllBytes(KeptFeed.file().toPath());
        return Arrays.copyOf(whole, whole.length / 2);
    }

    @Test
    public void openingAnotherScreenOfTikTokWritesNothing() throws Exception {
        List<Aweme> videos = videos(0, 9);
        show(videos, 4);
        ActivityController<Activity> profile = Robolectric.buildActivity(Activity.class);
        main.pause();
        profile.setup();
        main.stop();
        Utils.awaitBackgroundTasksForTests();
        assertFalse("the app never left the screen", KeptFeed.file().exists());

        profile.pause().stop();
        Utils.awaitBackgroundTasksForTests();
        assertTrue("the app left from its second screen", KeptFeed.file().exists());
    }

    @Test
    public void leavingAgainWithoutMovingWritesNothingNew() throws Exception {
        List<Aweme> videos = videos(0, 9);
        leaveAt(videos, 4);
        assertEquals(10, written.size());
        main.start().resume().pause().stop();
        Utils.awaitBackgroundTasksForTests();
        assertEquals("the same list was turned into text twice", 10, written.size());

        main.start().resume();
        show(videos, 6);
        main.pause().stop();
        Utils.awaitBackgroundTasksForTests();
        assertEquals("v6", KeptFeed.read(KeptFeed.file()).current);
    }

    /** The pager goes to another video, and the reader stays on it for a moment. */
    private void swipeTo(int current) throws Exception {
        shown.current = current;
        KeptFeed.pageSelected();
        wait(KeptFeed.SETTLE_MS);
    }

    private static void wait(int ms) throws Exception {
        shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
        Utils.awaitBackgroundTasksForTests();
    }

    /** Swiped out of Recents right away, TikTok is gone before it hears that it left the screen (#789). */
    @Test
    public void theListIsKeptWhileWatchingAndNotOnlyOnTheWayOut() throws Exception {
        show(videos(0, 14), 0);
        for (int i = 1; i <= 11; i++) swipeTo(i);

        FeedItemList list = restart(null);
        assertEquals("nothing was kept", ids(videos(0, 14)), ids(list.items));
        Panel panel = new Panel(new ArrayList<>(list.items), 0);
        KeptFeed.arrived(panel, list.items, "moveTo");
        assertEquals(List.of("11 false"), panel.moves);
    }

    /**
     * #761: the place is written before the videos on screen are turned into text again, which
     * takes a moment on a phone. TikTok swiped out of Recents in that moment opened at an older
     * video, four back on the reporter's phone.
     */
    @Test
    public void thePlaceIsWrittenBeforeTheVideosAreTurnedIntoTextAgain() throws Exception {
        show(videos(0, 14), 0);
        swipeTo(1);
        slowVideo = "v2";
        shown.current = 2;
        KeptFeed.pageSelected();
        shadowOf(Looper.getMainLooper()).idleFor(KeptFeed.SETTLE_MS, TimeUnit.MILLISECONDS);
        String current = null;
        try {
            long until = System.currentTimeMillis() + 3000;
            while (!"v2".equals(current) && System.currentTimeMillis() < until) {
                Thread.sleep(20);
                try {
                    current = KeptFeed.read(KeptFeed.file()).current;
                } catch (java.io.IOException notThereYet) {
                    // Read again.
                }
            }
        } finally {
            slowGo.countDown();
            Utils.awaitBackgroundTasksForTests();
        }
        assertEquals("the place waited for the video on screen to be turned into text", "v2", current);
        assertEquals("v2", KeptFeed.read(KeptFeed.file()).current);
    }

    @Test
    public void aVideoIsTurnedIntoTextOnceAndAgainOnlyWhenItWasOnScreen() throws Exception {
        show(videos(0, 9), 0);
        swipeTo(1);
        assertEquals("the first save takes them all", ids(videos(0, 9)).size(), written.size());
        written.clear();
        swipeTo(2);
        // A like given while a video was on screen is part of it.
        assertEquals(List.of("v1", "v2"), sorted(written));
        written.clear();
        main.pause().stop();
        Utils.awaitBackgroundTasksForTests();
        assertEquals("what was done on the last one", List.of("v2"), written);
    }

    private static List<String> sorted(List<String> ids) {
        List<String> sorted = new ArrayList<>(ids);
        Collections.sort(sorted);
        return sorted;
    }

    @Test
    public void aPageAddedBelowIsKeptAndVideosFarBehindGo() throws Exception {
        List<Aweme> videos = videos(0, 7);
        show(videos, 0);
        swipeTo(7);
        videos.addAll(videos(8, 60));
        swipeTo(30);
        KeptFeed.Saved saved = KeptFeed.read(KeptFeed.file());
        assertEquals("v30", saved.current);
        assertEquals(51, saved.videos.size());
        String[] files = KeptFeed.folder().list();
        assertEquals("the videos left behind still take room", 51, files.length);
    }

    @Test
    public void aListPutBackIsKeptAgainOnceItHeld() throws Exception {
        leaveAt(videos(0, 9), 4);
        FeedItemList list = restart(null);
        shown = new Panel(new ArrayList<>(list.items), 4);
        KeptFeed.arrived(shown, list.items, "moveTo");
        wait(KeptFeed.SETTLE_MS);
        assertFalse("one TikTok can't show would come back on every start", KeptFeed.file().exists());
        written.clear();
        wait(KeptFeed.PROVEN_MS);
        assertEquals("v4", KeptFeed.read(KeptFeed.file()).current);
        assertEquals("the others are on the phone already", List.of("v4"), written);
        assertEquals(ids(videos(0, 9)), ids(restart(null).items));
    }

    @Test
    public void videosOfTheKeptListDontComeAgainFurtherDown() throws Exception {
        show(videos(0, 59), 0);
        swipeTo(40);
        assertEquals("they're all new until the next start",
                ids(videos(3, 5)), ids(without(page(videos(3, 5))).items));

        restart(null);
        List<Aweme> next = videos(38, 41);
        next.addAll(videos(100, 102));
        next.addAll(videos(2, 4));
        assertEquals("one from above, below or before the list", ids(videos(100, 102)), ids(without(page(next)).items));
        // TikTok shows its error screen for an empty page, and a video opened by a link comes as one.
        assertEquals(ids(videos(38, 39)), ids(without(page(videos(38, 39))).items));

        // And not on the start after that one either.
        shown = new Panel(videos(100, 120), 0);
        KeptFeed.arrived(shown, shown.videos, "moveTo");
        swipeTo(5);
        restart(null);
        next = videos(200, 201);
        next.addAll(videos(30, 40));
        next.addAll(videos(104, 106));
        assertEquals(ids(videos(200, 201)), ids(without(page(next)).items));

        Settings.KEEP_FOR_YOU_LIST.save(false);
        assertEquals("the option is off", 16, without(page(next)).items.size());
    }

    private static FeedItemList page(List<Aweme> videos) {
        FeedItemList page = new FeedItemList();
        page.items = new ArrayList<>(videos);
        return page;
    }

    /** What the feed's own filter leaves of a page from the server. */
    private static FeedItemList without(FeedItemList page) {
        FeedItemsFilter.filter(page);
        return page;
    }

    @Test
    public void aVideoWhoseFileIsGoneOrCutShortIsLeftOut() throws Exception {
        leaveAt(videos(0, 9), 4);
        assertTrue(new File(KeptFeed.folder(), "v2").delete());
        Files.write(new File(KeptFeed.folder(), "v7").toPath(), new byte[] {1, 2, 3});
        assertEquals(List.of("v0", "v1", "v3", "v4", "v5", "v6", "v8", "v9"), ids(restart(null).items));
    }

    @Test
    public void aVideoOnScreenThatCantBeReadBackHandsItsPlaceToTheNext() throws Exception {
        leaveAt(videos(0, 9), 4);
        assertTrue(new File(KeptFeed.folder(), "v4").delete());
        FeedItemList list = restart(null);
        Panel panel = new Panel(new ArrayList<>(list.items), 0);
        KeptFeed.arrived(panel, list.items, "moveTo");
        assertEquals("v5 is the fifth of what's left", List.of("4 false"), panel.moves);
    }

    /** Killed between the two, a start found no list, or not the video that was on screen. */
    @Test
    public void theOldFileStaysUntilTheNewOneIsInItsPlace() throws Exception {
        File old = new File(RuntimeEnvironment.getApplication().getNoBackupFilesDir(), "old");
        Files.write(old.toPath(), new byte[] {1});
        boolean[] there = {false};
        KeptFeed.replace(new File(old.getPath() + ".part") {
            @Override public boolean renameTo(File to) {
                there[0] = to.exists();
                return true;
            }
        }, old);
        assertTrue(there[0]);
    }

    /** Turns {@code id} into text only after it failed {@code times} times. */
    private static void failing(String id, int times) {
        KeptFeed.Codec works = KeptFeed.codecForTests;
        int[] left = {times};
        KeptFeed.codecForTests = new KeptFeed.Codec() {
            @Override public String write(Object video) throws Exception {
                if (((Video) video).id.equals(id) && left[0]-- > 0) throw new java.util.ConcurrentModificationException();
                return works.write(video);
            }

            @Override public Object read(String json) throws Exception {
                return works.read(json);
            }
        };
    }

    @Test
    public void aVideoThatChangesWhileItsReadIsReadAgain() throws Exception {
        failing("v4", 1);
        leaveAt(videos(0, 9), 4);
        KeptFeed.Saved saved = KeptFeed.read(KeptFeed.file());
        assertEquals(ids(videos(0, 9)), saved.ids);
        assertEquals("v4", saved.current);
    }

    @Test
    public void aVideoThatCantBeReadAnyMoreKeepsTheCopyFromBefore() throws Exception {
        show(videos(0, 9), 0);
        swipeTo(1);
        failing("v5", Integer.MAX_VALUE);
        swipeTo(5);
        KeptFeed.Saved saved = KeptFeed.read(KeptFeed.file());
        assertEquals(ids(videos(0, 9)), saved.ids);
        assertEquals("v5", saved.current);
    }

    /** Most of a list that was dropped had never been on screen, so its videos aren't repeats. */
    @Test
    public void aDroppedListTakesNothingOutOfTheServersPages() throws Exception {
        leaveAt(videos(0, 9), 4);
        restart(null);
        List<Aweme> next = videos(5, 6);
        next.addAll(videos(100, 101));
        assertEquals("the list is up", ids(videos(100, 101)), ids(without(page(next)).items));
        KeptFeed.forget();
        assertEquals("a fresh For You", ids(next), ids(without(page(next)).items));
        Utils.awaitBackgroundTasksForTests();

        show(videos(0, 9), 4);
        wait(KeptFeed.PROVEN_MS);
        FeedItemList list = restart(null);
        show(new ArrayList<>(list.items), 4);
        wait(KeptFeed.PROVEN_MS);
        main.pause().stop().destroy();
        Utils.awaitBackgroundTasksForTests();
        SignedInUser.idForTests = "2002";
        FeedItemList own = new FeedItemList();
        assertSame("another account's list", own, KeptFeed.coldStart(own));
        assertEquals("another account", ids(next), ids(without(page(next)).items));
    }

    /** The same process can open twice, and the second time there may be no list to put back. */
    @Test
    public void anEarlierListOfTheProcessTakesNothingOutOnceTheNextOneIsGone() throws Exception {
        for (String why : List.of("hidden by the filters", "cut short", "no file")) {
            List<Aweme> kept = new ArrayList<>();
            for (int i = 0; i <= 9; i++) kept.add(new Video("v" + i, "partnership"));
            KeptFeed.restartForTests();
            leaveAt(kept, 4);
            FeedItemList list = restart(null);
            show(new ArrayList<>(list.items), 4);
            wait(KeptFeed.PROVEN_MS);
            assertEquals(why, ids(videos(100, 100)), ids(without(page(plus(videos(7, 7), videos(100, 100)))).items));
            main.pause().stop().destroy();
            Utils.awaitBackgroundTasksForTests();
            if (why.startsWith("hidden")) Settings.HIDE_PAID_PARTNERSHIP.save(true);
            if (why.startsWith("cut")) Files.write(KeptFeed.file().toPath(), new byte[] {0, 0, 0, 2, 0});
            if (why.startsWith("no")) assertTrue(KeptFeed.file().delete());
            FeedItemList own = new FeedItemList();
            assertSame(why, own, KeptFeed.coldStart(own));
            Settings.HIDE_PAID_PARTNERSHIP.save(false);
            assertEquals(why, List.of("v7", "v100"), ids(without(page(plus(videos(7, 7), videos(100, 100)))).items));
            main = Robolectric.buildActivity(Activity.class).setup();
            Utils.setActivity(main.get());
        }
    }

    /** Refreshing For You throws the rest of the kept list away, and nobody had seen that part. */
    @Test
    public void aRefreshLetsTheVideosNobodyCameToComeAgain() throws Exception {
        leaveAt(videos(0, 9), 4);
        FeedItemList list = restart(null);
        show(new ArrayList<>(list.items), 4);
        swipeTo(6);
        // TikTok's first page from the server goes below the list, which stays as it is.
        shown.videos.addAll(videos(20, 25));
        KeptFeed.arrived(shown, shown.videos, "moveTo");
        List<Aweme> next = plus(videos(3, 8), videos(100, 100));
        assertEquals("the list is up", List.of("v100"), ids(without(page(next)).items));

        show(videos(30, 39), 0);
        assertEquals("the ones above and the two swiped to were seen", List.of("v7", "v8", "v100"),
                ids(without(page(next)).items));
    }

    /** The refresh's own page gets here before the feed knows the list is gone. */
    @Test
    public void theRefreshsOwnPageCanBringThemToo() throws Exception {
        leaveAt(videos(0, 9), 4);
        FeedItemList list = restart(null);
        show(new ArrayList<>(list.items), 4);
        swipeTo(6);
        List<Aweme> next = plus(videos(3, 8), videos(100, 100));
        for (int pullType : new int[] {0, 2, 8, 15}) {
            KeptFeed.asks(pullType);
            assertEquals("more under the list, " + pullType, List.of("v100"), ids(without(page(next)).items));
        }
        for (int pullType : new int[] {1, 3}) {
            KeptFeed.asks(pullType);
            assertEquals("a refresh, " + pullType, List.of("v7", "v8", "v100"), ids(without(page(next)).items));
        }
        KeptFeed.asks(2);
        assertEquals("the list is still up", List.of("v100"), ids(without(page(next)).items));
    }

    /** What the reader was on is remembered for good. What only sat further down isn't. */
    @Test
    public void onlyTheVideosTheReaderCameToAreRemembered() throws Exception {
        show(videos(0, 59), 0);
        // Down to v40 and all the way back, so the ones past v32 aren't kept.
        swipeTo(40);
        swipeTo(2);
        main.pause().stop();
        Utils.awaitBackgroundTasksForTests();
        FeedItemList list = restart(null);
        show(new ArrayList<>(list.items), 2);
        show(videos(70, 79), 0);
        List<Aweme> next = plus(videos(38, 43), videos(100, 100));
        assertEquals(List.of("v41", "v42", "v43", "v100"), ids(without(page(next)).items));
    }

    /** A video further down that couldn't be kept was never shown either. */
    @Test
    public void aVideoLeftOutOfTheListCanComeAgain() throws Exception {
        failing("v7", Integer.MAX_VALUE);
        leaveAt(videos(0, 9), 4);
        restart(null);
        assertEquals(List.of("v7", "v100"), ids(without(page(plus(videos(6, 8), videos(100, 100)))).items));
    }

    /** Swiping back up before the next leave drops the list's end, and nobody had come to it. */
    @Test
    public void theEndOfAnEarlierListCanComeAgain() throws Exception {
        leaveAt(videos(0, 59), 20);
        FeedItemList list = restart(null);
        show(new ArrayList<>(list.items), 20);
        swipeTo(5);
        main.pause().stop();
        Utils.awaitBackgroundTasksForTests();
        restart(null);
        List<Aweme> next = plus(videos(34, 38), videos(100, 100));
        assertEquals("v35 is the last one kept", List.of("v36", "v37", "v38", "v100"), ids(without(page(next)).items));
    }

    /** A page that still holds some of them leaves those where they are, and they go with the next. */
    @Test
    public void aFeedThatStillHoldsSomeOfThemIsAskedAgain() throws Exception {
        leaveAt(videos(0, 9), 4);
        FeedItemList list = restart(null);
        show(new ArrayList<>(list.items), 4);
        List<Aweme> next = plus(videos(3, 8), videos(100, 100));
        show(videos(0, 7), 4);
        assertEquals(List.of("v8", "v100"), ids(without(page(next)).items));
        show(videos(30, 39), 0);
        assertEquals(List.of("v5", "v6", "v7", "v8", "v100"), ids(without(page(next)).items));
    }

    private static List<Aweme> plus(List<Aweme> some, List<Aweme> more) {
        List<Aweme> all = new ArrayList<>(some);
        all.addAll(more);
        return all;
    }

    @Test
    public void turnedOffTheVideosLeaveThePhone() throws Exception {
        leaveAt(videos(0, 9), 4);
        FeedItemList list = restart(null);
        Settings.KEEP_FOR_YOU_LIST.save(false);
        shown = new Panel(new ArrayList<>(list.items), 4);
        KeptFeed.arrived(shown, list.items, "moveTo");
        Utils.awaitBackgroundTasksForTests();
        assertFalse(KeptFeed.folder().exists());
        swipeTo(5);
        assertFalse(KeptFeed.file().exists());
    }
}
