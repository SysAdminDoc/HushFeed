package app.morphe.extension.tiktok.commentsort;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Both answers the comment sort switch replaces: the rollout style TikTok reads once per run,
 * and the per-post eligibility check it asks on every comment sheet. Then the menu options it can
 * leave out and the like order for Top pages (#858).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CommentSortControlsTest {
    /** What TikTok's own eligibility check compares the style against before offering the sheet. */
    private static final int FULL_SORT_SHEET_STYLE = 2;

    private static final List<String> ALL_SORTS = Arrays.asList(
            "DEFAULT_SORT", "TIME_SORT", "MEDIA_SORT", "CREATOR_SORT");

    /** TikTok's sort enum (LX/0Kf1 on 48.4.2), with its constants' own names. */
    enum SortType { DEFAULT_SORT, TIME_SORT, MEDIA_SORT, CREATOR_SORT }

    /** The comment list loader (LX/0Mh2), which keeps its sort mode in one field. */
    static final class Loader {
        private final SortType LIZ;

        Loader(SortType sort) {
            LIZ = sort;
        }
    }

    /** The menu's change callback (LX/0MXH), a Kotlin Function1 its rows call with a sort. */
    static final class ChangeSort {
        final List<Object> picked = new ArrayList<>();

        public Object invoke(Object sort) {
            picked.add(sort);
            return null;
        }
    }

    /** com.ss.android.ugc.aweme.comment.model.Comment, by its own field names. */
    static final class Comment {
        private final String cid;
        private final int diggCount;
        private int stickPosition;
        private boolean authorPin;
        private Object awemeRawAd;
        private final List<Object> replyComments = new ArrayList<>();

        Comment(String cid, int diggCount) {
            this.cid = cid;
            this.diggCount = diggCount;
        }

        @Override
        public String toString() {
            return cid;
        }
    }

    /** com.ss.android.ugc.aweme.comment.model.CommentItemList, one loaded page. */
    static final class CommentItemList {
        private final List<Object> items;
        private final String newInsertIds;

        CommentItemList(String newInsertIds, Object... items) {
            this.items = new ArrayList<>(Arrays.asList(items));
            this.newInsertIds = newInsertIds;
        }
    }

    private static BooleanSetting[] switches() {
        return new BooleanSetting[] {
                Settings.COMMENT_SORT_CONTROLS, Settings.COMMENT_SORT_HIDE_NEWEST,
                Settings.COMMENT_SORT_HIDE_MEDIA, Settings.COMMENT_SORT_HIDE_CREATOR,
                Settings.COMMENT_SORT_BY_LIKES,
        };
    }

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        for (BooleanSetting setting : switches()) setting.resetToDefault();
    }

    @After
    public void tearDown() {
        for (BooleanSetting setting : switches()) setting.resetToDefault();
    }

    @Test
    public void withTheSwitchOffTikTokOwnAnswersComeBackUntouched() {
        Settings.COMMENT_SORT_CONTROLS.save(false);

        for (int style : new int[] {0, 1, 2, 7, -1}) {
            assertEquals(style, CommentSortControls.forceOptionStyle(style));
        }
        assertFalse(CommentSortControls.shouldForceSortEligibility());
    }

    @Test
    public void withTheSwitchOnEveryStyleBecomesTheFullSheetAndEveryPostIsEligible() {
        Settings.COMMENT_SORT_CONTROLS.save(true);

        for (int style : new int[] {0, 1, 2, 7, -1}) {
            assertEquals(FULL_SORT_SHEET_STYLE, CommentSortControls.forceOptionStyle(style));
        }
        assertTrue(CommentSortControls.shouldForceSortEligibility());
    }

    @Test
    public void hiddenOptionsDropOutAndTopNeverDoes() {
        Object row = new Object();
        Settings.COMMENT_SORT_CONTROLS.save(true);
        Settings.COMMENT_SORT_HIDE_MEDIA.save(true);
        Settings.COMMENT_SORT_HIDE_CREATOR.save(true);

        assertEquals(Arrays.asList("DEFAULT_SORT", "TIME_SORT"), CommentSortControls.shownSorts(ALL_SORTS));
        assertSame(row, CommentSortControls.keepNewestOption(row));
        assertNull(CommentSortControls.keepMediaOption(row));
        assertNull(CommentSortControls.keepCreatorOption(row));

        Settings.COMMENT_SORT_HIDE_NEWEST.save(true);
        assertEquals(Arrays.asList("DEFAULT_SORT"), CommentSortControls.shownSorts(ALL_SORTS));
        assertNull(CommentSortControls.keepNewestOption(row));

        // The hide switches sit under the main one: with it off, TikTok's menu is left alone.
        Settings.COMMENT_SORT_CONTROLS.save(false);
        assertEquals(ALL_SORTS, CommentSortControls.shownSorts(ALL_SORTS));
        assertSame(row, CommentSortControls.keepMediaOption(row));
    }

    @Test
    public void aHiddenActiveSortFallsBackToTop() {
        Settings.COMMENT_SORT_CONTROLS.save(true);
        Settings.COMMENT_SORT_HIDE_NEWEST.save(true);
        ChangeSort change = new ChangeSort();

        assertSame(SortType.DEFAULT_SORT, CommentSortControls.fallBackFromHiddenSort(SortType.TIME_SORT, change));
        assertEquals(Arrays.asList(SortType.DEFAULT_SORT), change.picked);

        // A sort that's still offered, or Top itself, opens the menu as it is.
        assertSame(SortType.MEDIA_SORT, CommentSortControls.fallBackFromHiddenSort(SortType.MEDIA_SORT, change));
        assertSame(SortType.DEFAULT_SORT, CommentSortControls.fallBackFromHiddenSort(SortType.DEFAULT_SORT, change));
        assertEquals(1, change.picked.size());

        Settings.COMMENT_SORT_CONTROLS.save(false);
        assertSame(SortType.TIME_SORT, CommentSortControls.fallBackFromHiddenSort(SortType.TIME_SORT, change));
        assertEquals(1, change.picked.size());
    }

    @Test
    public void eachTopPageGoesMostLikedFirstAroundWhatTikTokPlaced() {
        Settings.COMMENT_SORT_CONTROLS.save(true);
        Settings.COMMENT_SORT_BY_LIKES.save(true);
        Loader top = new Loader(SortType.DEFAULT_SORT);

        Comment pinned = new Comment("pinned", 5);
        pinned.stickPosition = 1;
        Comment few = new Comment("few", 10);
        Comment most = new Comment("most", 300);
        most.replyComments.add(new Comment("reply", 1));
        Comment ad = new Comment("ad", 0);
        ad.awemeRawAd = new Object();
        Comment some = new Comment("some", 50);
        Object notAComment = "load more";
        Comment inserted = new Comment("77", 1000);
        Comment tied = new Comment("tied", 300);
        CommentItemList first = new CommentItemList("77",
                pinned, few, most, ad, some, notAComment, inserted, tied);

        CommentSortControls.orderPageByLikes(top, first);

        assertEquals(Arrays.asList(pinned, most, tied, ad, some, notAComment, inserted, few), first.items);
        assertEquals("a reply left its parent", "reply", most.replyComments.get(0).toString());

        // The next page is ordered on its own; the one on screen above it doesn't move.
        List<Object> onScreen = new ArrayList<>(first.items);
        Comment creatorPin = new Comment("creator pin", 2);
        creatorPin.authorPin = true;
        Comment low = new Comment("low", 3);
        Comment high = new Comment("high", 900);
        CommentItemList second = new CommentItemList(null, creatorPin, low, high);

        CommentSortControls.orderPageByLikes(top, second);

        assertEquals(Arrays.asList(creatorPin, high, low), second.items);
        assertEquals(onScreen, first.items);
    }

    @Test
    public void newestAndTheSwitchOffKeepTikTokOrder() {
        Settings.COMMENT_SORT_CONTROLS.save(true);
        Settings.COMMENT_SORT_BY_LIKES.save(true);
        Comment low = new Comment("low", 3);
        Comment high = new Comment("high", 900);

        CommentItemList newest = new CommentItemList(null, low, high);
        CommentSortControls.orderPageByLikes(new Loader(SortType.TIME_SORT), newest);
        assertEquals(Arrays.asList(low, high), newest.items);

        Settings.COMMENT_SORT_BY_LIKES.save(false);
        CommentItemList off = new CommentItemList(null, low, high);
        CommentSortControls.orderPageByLikes(new Loader(SortType.DEFAULT_SORT), off);
        assertEquals(Arrays.asList(low, high), off.items);

        Settings.COMMENT_SORT_BY_LIKES.save(true);
        Settings.COMMENT_SORT_CONTROLS.save(false);
        CommentItemList parentOff = new CommentItemList(null, low, high);
        CommentSortControls.orderPageByLikes(new Loader(SortType.DEFAULT_SORT), parentOff);
        assertEquals(Arrays.asList(low, high), parentOff.items);
    }
}
