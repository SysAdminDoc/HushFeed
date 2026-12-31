/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.feedfilter.VideoStats;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/**
 * Sorting TikTok Lite's profile grid (#860). Lite's list setter is shared by all its lists, so only
 * an adapter that handed its tab over is sorted. Its list mixes videos with Lite's drafts and story
 * tiles, which keep their places, and Lite's AwemeStatistics has its counts as fields only.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class LiteGridSortTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** Lite 47.8.2's AwemeStatistics: the counts are fields, and calling a getter there fails. */
    public static final class LiteCounts extends AwemeStatistics {
        public long playCount;
        public long diggCount;
        LiteCounts(long plays, long likes) { playCount = plays; diggCount = likes; }
        @Override public long getPlayCount() { throw new NoSuchMethodError("getPlayCount"); }
        @Override public long getDiggCount() { throw new NoSuchMethodError("getDiggCount"); }
    }

    public static final class LitePost extends Aweme {
        final String id;
        final long created;
        final LiteCounts counts;

        LitePost(String id, long created, long views) {
            this.id = id;
            this.created = created;
            this.counts = new LiteCounts(views, 0);
        }

        public int getIsTop() { return 0; }
        @Override public String getAid() { return id; }
        @Override public long getCreateTime() { return created; }
        @Override public AwemeStatistics getStatistics() { return counts; }
        @Override public String toString() { return id; }
    }

    /** One of Lite's other grid rows, its drafts tile or a story tile. */
    private static final Object DRAFTS = new Object() {
        @Override public String toString() { return "drafts"; }
    };
    private static final Object STORY = new Object() {
        @Override public String toString() { return "story"; }
    };

    private final Object adapter = new Object();

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @After public void tearDown() {
        Settings.PROFILE_GRID_SORT.resetToDefault();
        HookStatus.clear();
        GridSort.resetForTests();
        ReflectionHelpers.callStaticMethod(VideoStats.class, "resetForTests");
    }

    private static List<Object> grid() {
        return new ArrayList<>(Arrays.asList(
                DRAFTS,
                new LitePost("a", 100, 10),
                new LitePost("b", 900, 9_000),
                STORY,
                new LitePost("c", 300, 500)));
    }

    @Test public void onlyAnAdapterThatHandedItsTabOverIsSorted() {
        Settings.PROFILE_GRID_SORT.save(GridSort.NEWEST);
        List<Object> list = grid();
        assertSame("another of Lite's lists keeps its order", list, GridSort.liteData(adapter, list));

        GridSort.tab(adapter, GridSort.TAB_POSTS);
        assertEquals("[drafts, b, c, story, a]", GridSort.liteData(adapter, list).toString());
        assertEquals("Lite's own list is left as it came", "[drafts, a, b, story, c]", list.toString());
    }

    @Test public void mostViewedReadsLitesCountsFromTheirFields() {
        GridSort.tab(adapter, GridSort.TAB_POSTS);
        Settings.PROFILE_GRID_SORT.save(GridSort.MOST_VIEWED);
        assertEquals("[drafts, b, c, story, a]", GridSort.liteData(adapter, grid()).toString());
        Settings.PROFILE_GRID_SORT.save(GridSort.OLDEST);
        assertEquals("[drafts, a, c, story, b]", GridSort.liteData(adapter, grid()).toString());
    }

    @Test public void originalOrderHandsTheSameListBack() {
        GridSort.tab(adapter, GridSort.TAB_POSTS);
        Settings.PROFILE_GRID_SORT.save(GridSort.OFF);
        List<Object> list = grid();
        assertSame(list, GridSort.liteData(adapter, list));
    }
}
