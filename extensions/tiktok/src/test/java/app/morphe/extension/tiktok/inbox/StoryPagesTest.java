/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;
import kotlin.Pair;

/** #738: the pages of a stories tray, asked for one after another once it has refreshed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class StoryPagesTest {
    private static final int FOLLOWING = 2;
    private static final int INBOX = -1;

    @Rule public final SettingsContextRule context = new SettingsContextRule();

    /** TikTok's state of a refresh, which prints itself like this once its page is in. */
    private static final class Success {
        @Override public String toString() {
            return "Success(value=LoadingState(prevHasMore=false, nextHasMore=true))";
        }
    }

    private static final class Loading {
        @Override public String toString() {
            return "X.0Cnp@1";
        }
    }

    /** PowerPageLoader: it keeps the cursors of the page before and the page after as a pair. */
    public static final class Loader {
        public Object busy;
        private Pair<Object, Object> cursors = new Pair<>(null, null);
    }

    public static final class Source {
        private final Loader loader = new Loader();
        public Loader getOperator() { return loader; }
    }

    /** A tray's model, which publishes its state again with every page. */
    public static class Model {
        final Source source = new Source();
        final int scene;
        final int pages;
        final List<Object> asked = new ArrayList<>();
        Object refresh;

        Model(int scene, int pages) {
            this.scene = scene;
            this.pages = pages;
        }

        public Source getConfig() { return source; }

        void cursor(Object next) { source.loader.cursors = new Pair<>("before", next); }

        void refreshed() {
            asked.clear();
            refresh = new Success();
            cursor(pages > 1 ? "page2" : null);
            StoryPages.published(this, refresh, scene);
        }

        public void manualListLoadMore(Object cursor) {
            asked.add(cursor);
            // The state says it's loading first, then has the page.
            StoryPages.published(this, refresh, scene);
            int page = Integer.parseInt(((String) cursor).substring(4));
            cursor(page < pages ? "page" + (page + 1) : null);
            StoryPages.published(this, refresh, scene);
        }
    }

    /** Its next page never comes, so the loader keeps the cursor it had. */
    public static final class Stuck extends Model {
        Stuck() { super(INBOX, 5); }

        @Override public void manualListLoadMore(Object cursor) {
            asked.add(cursor);
            StoryPages.published(this, refresh, scene);
        }
    }

    @Before public void setUp() {
        Settings.SHOW_NEWEST_FOLLOWING_STORIES.save(true);
    }

    @After public void tearDown() {
        StoryPages.resetForTests();
        Settings.SHOW_NEWEST_FOLLOWING_STORIES.resetToDefault();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.SECONDS);
    }

    @Test public void bothTraysLoadEveryPageOneAtATime() {
        for (int scene : new int[]{INBOX, FOLLOWING}) {
            Model model = new Model(scene, 4);
            model.refreshed();
            assertEquals("nothing is asked while TikTok is still publishing", 0, model.asked.size());
            settle();
            assertEquals(Arrays.asList("page2", "page3", "page4"), model.asked);
        }
    }

    @Test public void aTrayWithOnePageAsksForNothing() {
        Model model = new Model(INBOX, 1);
        model.refreshed();
        settle();
        assertEquals(0, model.asked.size());
    }

    @Test public void aLongListStopsAfterTenPagesAndANewRefreshStartsOver() {
        Model model = new Model(INBOX, 40);
        model.refreshed();
        settle();
        assertEquals(StoryPages.MAX_PAGES, model.asked.size());
        assertEquals("page11", model.asked.get(9));
        model.refreshed();
        settle();
        assertEquals(StoryPages.MAX_PAGES, model.asked.size());
        assertEquals("page2", model.asked.get(0));
    }

    @Test public void aPageThatNeverComesIsAskedForOnce() {
        Model model = new Stuck();
        model.refreshed();
        settle();
        StoryPages.published(model, model.refresh, INBOX);
        settle();
        assertEquals(Arrays.asList((Object) "page2"), model.asked);
    }

    @Test public void nothingIsAskedOffPausedInAnotherSceneOrBeforeTheFirstPage() {
        Model off = new Model(INBOX, 3);
        Settings.SHOW_NEWEST_FOLLOWING_STORIES.save(false);
        off.refreshed();
        settle();
        Settings.SHOW_NEWEST_FOLLOWING_STORIES.save(true);
        Model paused = new Model(INBOX, 3);
        PausedProcess.set(true);
        try {
            paused.refreshed();
            settle();
        } finally {
            PausedProcess.set(false);
        }
        Model elsewhere = new Model(1, 3);
        elsewhere.refreshed();
        Model loading = new Model(INBOX, 3);
        loading.cursor("page2");
        StoryPages.published(loading, new Loading(), INBOX);
        settle();
        for (Model model : new Model[]{off, paused, elsewhere, loading}) assertEquals(0, model.asked.size());
    }

    @Test public void turningTheSwitchOffStopsBetweenPages() {
        Model model = new Model(INBOX, 9) {
            @Override public void manualListLoadMore(Object cursor) {
                super.manualListLoadMore(cursor);
                if (asked.size() == 2) Settings.SHOW_NEWEST_FOLLOWING_STORIES.save(false);
            }
        };
        model.refreshed();
        settle();
        assertEquals(2, model.asked.size());
    }

    @Test public void theReportSaysHowManyPagesAndHowOldEachStoryIsWithNoNames() {
        long now = System.currentTimeMillis();
        long minute = 60_000L;
        StoryPages.ordered(INBOX, 5, new long[]{now - 3 * minute, now - 65 * minute},
                new long[]{now - 123 * minute, now - 65 * minute}, true);
        Model model = new Model(INBOX, 3);
        model.refreshed();
        settle();
        StoryPages.ordered(FOLLOWING, 2, new long[]{now - 120 * minute, now - 121 * minute},
                new long[]{now - 120 * minute, now - 121 * minute}, false);
        assertEquals(Arrays.asList(
                "Inbox: 5 circles, 2 in order of time, 2 more pages asked for, no more to come",
                "Newest story of each when shown: 3m (first 2h3m), 1h5m",
                "Following: 2 circles, 2 in order of time as TikTok sent them, 0 more pages asked for, no more to come",
                "Newest story of each when shown: 2h, 2h1m"), StoryPages.sectionForTests().lines());
        long[] many = new long[30];
        Arrays.fill(many, now);
        StoryPages.ordered(INBOX, 30, many, many, false);
        assertTrue(StoryPages.sectionForTests().lines().get(1).endsWith("0m and 6 more"));
    }
}
