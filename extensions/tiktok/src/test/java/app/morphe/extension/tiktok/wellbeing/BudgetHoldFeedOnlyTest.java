package app.morphe.extension.tiktok.wellbeing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.wellbeing.SessionPlaybackHoldTest.NativeController;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;
import com.ss.android.ugc.aweme.detail.ui.DetailActivity;
import com.ss.android.ugc.aweme.main.MainActivity;

import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/**
 * With today's budget spent and locked, the hold covers the feed and only the feed (#692). The
 * panel says messages, profiles and search still work, and a video opened from a profile, a
 * search, a message or a link used to stop under a panel nobody could see, for the rest of the
 * day. Each entry point here plays its video through the player's own progress report, the way
 * TikTok does, and the feed itself stays held throughout.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class BudgetHoldFeedOnlyTest {
    private final AtomicLong now = new AtomicLong(1_788_800_400_000L);
    private final AtomicLong linkClock = new AtomicLong(1_000L);
    private final Object detailPage = new Object();

    /** TikTok's main activity laid out the way the checks read it. */
    private static final class Feed {
        final FrameLayout pager;
        final FrameLayout feedPage;
        final View homeTab;

        Feed(FrameLayout pager, FrameLayout feedPage, View homeTab) {
            this.pager = pager;
            this.feedPage = feedPage;
            this.homeTab = homeTab;
        }
    }

    @Before public void setUp() throws Exception {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SessionLockOverlay.resetForTests();
        SessionPlaybackHoldTest.installNativeControls();
        SessionBudget.awaitWritesForTests();
        resetSettings();
        SessionBudget.setClockForTests(now::get);
        SessionBudget.resetForTests();
        FeedLock.resetForTests();
        FeedLock.setClockForTests(linkClock::get);
        ReflectionHelpers.setStaticField(SessionPlaybackHold.class, "current", null);
        ReflectionHelpers.callStaticMethod(CurrentVideoAuthor.class, "resetForTests");
        SessionLockOverlay.sync();
        idleFor(1_000);

        // The reporter's settings: a one-video budget, a hold, and the day locked.
        Settings.SESSION_BUDGET_VIDEOS.save(1);
        Settings.SESSION_BUDGET_LOCK_MINUTES.save(5);
        Settings.SESSION_BUDGET_LOCK.save(true);
        SessionBudget.noteVideo("spent");
        assertTrue(SessionBudget.claimNotice());
        assertTrue("no hold started", SessionBudget.isLocked());
    }

    @After public void tearDown() throws Exception {
        FeedVisibility.onDetailDestroyed(detailPage);
        ReflectionHelpers.setStaticField(FeedVisibility.class, "homeTabReference",
                new WeakReference<View>(null));
        Utils.setActivity(null);
        SessionBudget.awaitWritesForTests();
        resetSettings();
        SessionBudget.resetForTests();
        SessionLockOverlay.sync();
        idleFor(1_000);
        SessionBudget.awaitWritesForTests();
        SessionBudget.resetForTests();
        Settings.SESSION_BUDGET_STATE.resetToDefault();
        SessionBudget.setClockForTests(null);
        FeedLock.resetForTests();
        ReflectionHelpers.setStaticField(SessionPlaybackHold.class, "current", null);
        ReflectionHelpers.callStaticMethod(CurrentVideoAuthor.class, "resetForTests");
        SessionPlaybackHold.nativeForTests = null;
    }

    private static void resetSettings() {
        Settings.SESSION_BUDGET_VIDEOS.resetToDefault();
        Settings.SESSION_BUDGET_MINUTES.resetToDefault();
        Settings.SESSION_BUDGET_LOCK_MINUTES.resetToDefault();
        Settings.SESSION_BUDGET_LOCK.resetToDefault();
        Settings.SESSION_BUDGET_PASSES_PER_DAY.resetToDefault();
        Settings.SESSION_BUDGET_NOTICE_MINUTES.resetToDefault();
        Settings.SESSION_BUDGET_STATE.resetToDefault();
    }

    @Test public void theFeedItselfStaysHeld() {
        try (var main = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
            layOutFeed(main.get());
            NativeController feed = play("feed-1");
            assertHeld(feed, "the feed");
        }
    }

    @Test public void aVideoFromAProfilesGridPlays() {
        try (var main = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
            Feed layout = layOutFeed(main.get());
            NativeController feed = play("feed-1");
            assertHeld(feed, "the feed");

            // The avatar tap scrolls the feed's page sideways to the profile, and a video in its
            // grid opens a detail page in the same activity.
            layout.pager.scrollTo(layout.pager.getWidth(), 0);
            openDetailPage(main.get());
            NativeController opened = play("from-a-profile");
            assertPlays(opened, "a video opened from a profile's grid");

            // Back to the feed: TikTok starts the feed's video again, and the hold stops it.
            FeedVisibility.onDetailDestroyed(detailPage);
            layout.pager.scrollTo(0, 0);
            feed.getPlayerManager().nativeResume();
            feed.reportProgress();
            idle();
            assertEquals("the feed played on after the profile", 2, feed.getPlayerManager().pauses);
            assertEquals(View.VISIBLE, overlay().getVisibility());
        }
    }

    @Test public void aVideoFromSearchPlays() {
        try (var main = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
            Feed layout = layOutFeed(main.get());
            assertHeld(play("feed-1"), "the feed");

            // Search hides the whole page above the tab bar, the Home tab still selected under
            // it, and a result opens as a detail page of the main activity.
            layout.feedPage.setVisibility(View.GONE);
            openDetailPage(main.get());
            assertTrue("the Home tab was not left selected", layout.homeTab.isSelected());
            assertPlays(play("from-search"), "a video opened from search");
        }
    }

    @Test public void aVideoFromAMessagePlays() {
        try (var main = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
            Feed layout = layOutFeed(main.get());
            assertHeld(play("feed-1"), "the feed");

            // A message opened from the feed, its video in an activity of its own in front, with
            // the main activity behind still showing the feed's Home tab selected.
            try (var detail = Robolectric.buildActivity(DetailActivity.class).setup().visible()) {
                assertTrue("the Home tab was not left selected", layout.homeTab.isSelected());
                assertTrue("the message's activity is not the one in front",
                        Utils.getVisibleActivity() == detail.get());
                assertPlays(play("from-a-message"), "a video opened from a message");
            }
        }
    }

    @Test public void aVideoFromALinkPlaysAndTheNextOneIsHeld() {
        try (var main = Robolectric.buildActivity(MainActivity.class).setup().visible()) {
            layOutFeed(main.get());
            assertHeld(play("feed-1"), "the feed");

            // A link reaches the running app, and TikTok plays its video at the top of the feed.
            FeedLock.onNewIntent(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.tiktok.com/@someone/video/7400000000000000001")));
            assertPlays(play("from-a-link"), "a video opened from a link");

            // The next video by any route is the feed again.
            assertHeld(play("feed-2"), "the video after the link's");
        }
    }

    private Feed layOutFeed(Activity activity) {
        Utils.setActivity(activity);
        FrameLayout pager = new FrameLayout(activity);
        FrameLayout feedPage = new FrameLayout(activity);
        feedPage.addView(new VerticalViewPager(activity), matchParent());
        FrameLayout bar = new FrameLayout(activity);
        View homeTab = new View(activity);
        homeTab.setSelected(true);
        bar.addView(homeTab, new FrameLayout.LayoutParams(60, 40));
        feedPage.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 40, Gravity.BOTTOM));
        pager.addView(feedPage, matchParent());
        ((ViewGroup) activity.findViewById(android.R.id.content)).addView(pager, matchParent());
        ReflectionHelpers.setStaticField(FeedVisibility.class, "homeTabReference",
                new WeakReference<>(homeTab));
        idle();
        assertTrue("the window never laid out", homeTab.getWidth() > 0 && pager.getWidth() > 0);
        assertTrue(FeedVisibility.isOnFeed(activity));
        return new Feed(pager, feedPage, homeTab);
    }

    private void openDetailPage(Activity activity) {
        FrameLayout video = new FrameLayout(activity);
        ((ViewGroup) activity.findViewById(android.R.id.content)).addView(video, matchParent());
        FeedVisibility.onDetailView(detailPage, video);
        FeedVisibility.onDetailResume(detailPage);
        idle();
    }

    /** A player that binds its video and reports it playing, the way the hooks hand it over. */
    private static NativeController play(String aid) {
        NativeController player = new NativeController();
        player.bind(aid);
        player.reportProgress();
        idle();
        return player;
    }

    private static void assertHeld(NativeController player, String what) {
        assertTrue("the day's lock went away", SessionBudget.isLocked());
        View panel = overlay();
        assertNotNull(what + " was not covered", panel);
        assertEquals(what + " was not covered", View.VISIBLE, panel.getVisibility());
        // At least once: after a link's video, the end of its pass and the next progress report
        // each run a sync before TikTok's queued pause lands, and a second pause is harmless.
        assertTrue(what + " was not stopped", player.getPlayerManager().pauses >= 1);
        assertFalse(what + " still plays", player.getPlayerManager().isPlaying());
    }

    private static void assertPlays(NativeController player, String what) {
        assertTrue("the day's lock went away", SessionBudget.isLocked());
        View panel = overlay();
        assertTrue(what + " was covered", panel == null || panel.getVisibility() != View.VISIBLE);
        assertEquals(what + " was stopped", 0, player.getPlayerManager().pauses);
        assertTrue(what + " was stopped", player.getPlayerManager().isPlaying());
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static View overlay() {
        WeakReference<View> reference =
                ReflectionHelpers.getStaticField(SessionLockOverlay.class, "overlayReference");
        return reference.get();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void idleFor(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }
}
