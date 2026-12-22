package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.cleardisplay.RememberClearDisplayPatch;
import com.ss.android.ugc.aweme.detail.ui.DetailActivity;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Locale;

/**
 * Swipe-left controls. TikTok's feed-to-profile pager slides a left swipe on a video to the
 * creator's profile; the setting holds that pager on its feed page while a gesture heads for the
 * profile and, set to comments, opens the video's comments instead, once a swipe. On 47.0.3 the
 * home pager holds three pages, a side panel, the feed and the profile, and the feed is the one
 * before the last (the probe's pagerstate on the S22). Each event here goes the way the pager
 * handles it: its dispatch first, then TikTok's own check answering, then its intercept or its
 * own touch handling.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class SwipeLeftTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /**
     * TikTok's pager, by the two methods the extension reads. A real View, so its configuration
     * decides which way the profile is, as TikTok's does.
     */
    public static final class Pager extends FrameLayout {
        int page = FEED;
        int pages = 3;

        public Pager() {
            this(RuntimeEnvironment.getApplication());
        }

        public Pager(Context context) {
            super(context);
        }

        public int getCurrentItem() {
            return page;
        }

        public Adapter getAdapter() {
            return new Adapter(pages);
        }
    }

    /** Its adapter, by its page count. */
    public static final class Adapter {
        private final int count;

        Adapter(int count) {
            this.count = count;
        }

        public int getCount() {
            return count;
        }
    }

    /** The feed page of a three-page pager: a side panel at 0, the feed at 1, the profile at 2. */
    private static final int FEED = 1;
    private static final int PROFILE = 2;

    private Runnable original;
    private Runnable originalCollection;
    private int opened;
    /** Collections popups opened, for Swipe left set to a collection (#445). */
    private int collected;
    private Pager pager;
    /** TikTok's own answer during a gesture: yes on the feed, no where TikTok turns paging off. */
    private boolean tiktokPages = true;

    @Before public void setUp() {
        pager = new Pager();
        original = GestureActions.swipeCommentsOpener;
        originalCollection = GestureActions.swipeCollectionOpener;
        GestureActions.swipeCommentsOpener = () -> opened++;
        GestureActions.swipeCollectionOpener = () -> collected++;
    }

    @After public void tearDown() {
        GestureActions.swipeCommentsOpener = original;
        GestureActions.swipeCollectionOpener = originalCollection;
        GestureActions.ANCHOR_IDS.clear();
        GestureActions.forgetFavoritesPlaceForTests();
        Settings.SWIPE_LEFT_ACTION.resetToDefault();
        Settings.SWIPE_LEFT_PROFILE.resetToDefault();
        Settings.SWIPE_LEFT_WHEN.resetToDefault();
        Settings.DOUBLE_TAP_PROFILE.resetToDefault();
        Settings.DOUBLE_TAP_WHEN.resetToDefault();
        Settings.COLLECTION_POPUP_CORNER.resetToDefault();
    }

    @Test public void draggingTheProgressBarIsNeverAPageSwipe() {
        Settings.SWIPE_LEFT_ACTION.save("collection");
        android.widget.SeekBar seek = new android.widget.SeekBar(pager.getContext());
        pager.addView(seek);
        pager.layout(0, 0, 1080, 2200);
        seek.layout(0, 2020, 1080, 2110);
        swipe(900, 2060, 400, 2050, 100, 2030);
        assertEquals(0, collected);
        seek.setScaleY(2f);
        swipe(900, 1990, 200, 1995);
        assertEquals(0, collected);
        seek.setScaleY(1f);
        seek.setTranslationY(-200f);
        swipe(900, 1850, 200, 1855);
        assertEquals(0, collected);
        swipe(900, 1300, 200, 1310);
        assertEquals(1, collected);
        Settings.SWIPE_LEFT_ACTION.save("comments");
        swipe(900, 1850, 200, 1855);
        assertEquals(0, opened);
    }

    @Test public void thePlayerCanAcceptADragAboveTheBarWithoutTriggeringASwipe() {
        Settings.SWIPE_LEFT_ACTION.save("collection");
        android.widget.SeekBar seek = new android.widget.SeekBar(pager.getContext());
        pager.addView(seek);
        pager.layout(0, 0, 1080, 2200);
        seek.layout(0, 2020, 1080, 2110);
        long start = SystemClock.uptimeMillis();
        MotionEvent down = handle(MotionEvent.ACTION_DOWN, start, 900, 2000, false);
        GestureActions.onSeekBarDown(down);
        down.recycle();
        handle(MotionEvent.ACTION_MOVE, start, 210, 2000, false).recycle();
        handle(MotionEvent.ACTION_UP, start, 150, 2000, true).recycle();
        assertEquals(0, collected);
        swipe(900, 2000, 200, 2000);
        assertEquals(1, collected);

        Settings.SWIPE_LEFT_ACTION.save("comments");
        down = handle(MotionEvent.ACTION_DOWN, start, 900, 1995, false);
        GestureActions.onSeekBarDown(down);
        down.recycle();
        handle(MotionEvent.ACTION_MOVE, start, 190, 1995, false).recycle();
        handle(MotionEvent.ACTION_UP, start, 120, 1995, true).recycle();
        assertEquals(0, opened);
        swipe(900, 1250, 200, 1250);
        assertEquals(1, opened);
    }

    static final class Clear {
        public final boolean LIZ;
        public final int LIZIZ = 0;
        Clear(boolean value) { LIZ = value; }
    }

    @Test public void aProfileVideoCanUseDifferentGesturesAndRespectClearDisplay() {
        boolean previous = SettingsStatus.automaticClearDisplayEnabled;
        SettingsStatus.automaticClearDisplayEnabled = true;
        Settings.SWIPE_LEFT_ACTION.save("comments");
        Settings.SWIPE_LEFT_PROFILE.save("collection");
        Settings.DOUBLE_TAP_PROFILE.save("nothing");
        Settings.SWIPE_LEFT_WHEN.save("clear");
        Settings.DOUBLE_TAP_WHEN.save("normal");
        try (var controller = Robolectric.buildActivity(DetailActivity.class,
                new android.content.Intent().putExtra("video_from", "from_profile_other")).setup().visible()) {
            Utils.setActivity(controller.get());
            pager = new Pager(controller.get());
            pager.page = 0;
            pager.pages = 2;
            RememberClearDisplayPatch.rememberClearDisplayEvent(new Clear(false));
            swipe(900, 1100, 300, 1100);
            assertEquals(0, opened + collected);
            assertTrue(GestureActions.pagingEnabled(pager, true));
            assertEquals("nothing", GestureActions.doubleTapAction(null));
            assertEquals(0, GestureActions.feedDoubleTapTimeout(300));
            RememberClearDisplayPatch.rememberClearDisplayEvent(new Clear(true));
            swipe(900, 1100, 300, 1100);
            assertEquals(1, collected);
            assertEquals("default", GestureActions.doubleTapAction(null));
            assertEquals(300, GestureActions.feedDoubleTapTimeout(300));
            controller.get().getIntent().putExtra("video_from", "from_search_mix");
            swipe(900, 1100, 300, 1100);
            assertEquals(1, opened);
            assertEquals(1, collected);
            Settings.SWIPE_LEFT_WHEN.save("normal");
            swipe(900, 1100, 300, 1100);
            assertEquals(1, opened);
            SettingsStatus.automaticClearDisplayEnabled = false;
            swipe(900, 1100, 300, 1100);
            assertEquals(2, opened);
        } finally {
            RememberClearDisplayPatch.rememberClearDisplayEvent(new Clear(false));
            Utils.setActivity(null);
            SettingsStatus.automaticClearDisplayEnabled = previous;
        }
    }

    @Test public void clearOnFirstLaunchUsesTheRailEvenWithoutAMeasurement() {
        try {
            RememberClearDisplayPatch.rememberClearDisplayEvent(new Clear(true));
            int[] anchor = GestureActions.anchorOf(null, 1080, 2340);
            assertTrue(anchor[1] > 1170 && anchor[3] < 2000);
            assertEquals(1080, anchor[2]);
        } finally {
            RememberClearDisplayPatch.rememberClearDisplayEvent(new Clear(false));
        }
    }

    @Test public void tiktoksDefaultPagesAsItAlwaysDid() {
        assertEquals("default", Settings.SWIPE_LEFT_ACTION.get());
        pager.page = FEED;
        heading(900, 600);
        assertTrue(GestureActions.pagingEnabled(pager, true));
        pager.page = PROFILE;
        assertTrue(GestureActions.pagingEnabled(pager, true));
    }

    @Test public void doNothingAndCommentsHoldOnlyTheFeedPage() {
        for (String action : new String[]{"nothing", "comments", "collection"}) {
            Settings.SWIPE_LEFT_ACTION.save(action);
            pager.pages = 3;
            pager.page = FEED;
            // Every question below comes during a swipe heading left, for the profile.
            heading(900, 600);
            assertFalse(action + ": the feed page stays put", GestureActions.pagingEnabled(pager, true));
            pager.page = PROFILE;
            assertTrue(action + ": the swipe back from the profile stays TikTok's", GestureActions.pagingEnabled(pager, true));
            pager.page = 0;
            assertTrue(action + ": the side panel pages as usual", GestureActions.pagingEnabled(pager, true));
            assertTrue(action + ": a pager whose page can't be read pages as usual",
                    GestureActions.pagingEnabled(new Object(), true));
            pager.pages = 2;
            pager.page = 0;
            assertFalse(action + ": in a pager of two (a video opened from a profile, search or a link) the video is page 0",
                    GestureActions.pagingEnabled(pager, true));
            pager.page = 1;
            assertTrue(action + ": and the profile page 1", GestureActions.pagingEnabled(pager, true));
            pager.pages = 3;
            pager.page = FEED;
        }
    }

    /**
     * TikTok turns paging off itself where the feed isn't what's showing (the Inbox, your own
     * profile). Its no stays no, and a swipe there opens nothing.
     */
    @Test public void tiktoksOwnNoStaysNo() {
        for (String action : new String[]{"default", "nothing", "comments"}) {
            Settings.SWIPE_LEFT_ACTION.save(action);
            heading(900, 600);
            assertFalse(action, GestureActions.pagingEnabled(pager, false));
        }
        Settings.SWIPE_LEFT_ACTION.save("comments");
        opened = 0;
        tiktokPages = false;
        swipe(900, 1000, 200, 1000);
        assertEquals("comments open only where TikTok itself would page", 0, opened);
    }

    /**
     * TikTok keeps the pager off for a video opened from its author's profile, so its no can't
     * decide there: Swipe left on profile videos did nothing at all (#445). The swipe opens what
     * it's set to, on your own video too, which has no profile page behind it. The pager still
     * doesn't page, a video opened from anywhere else keeps TikTok's no, and so does a swipe
     * over the open comments.
     */
    @Test public void onAProfileVideoTheSwipeWorksThoughTikTokNeverPagesThere() {
        Settings.SWIPE_LEFT_PROFILE.save("comments");
        tiktokPages = false;
        try (var controller = Robolectric.buildActivity(DetailActivity.class,
                new android.content.Intent().putExtra("video_from", "from_profile_other")).setup().visible()) {
            Activity activity = controller.get();
            Utils.setActivity(activity);
            pager = new Pager(activity);
            pager.page = 0;
            pager.pages = 2;
            swipe(900, 1100, 300, 1100);
            assertEquals("someone else's video", 1, opened);
            assertFalse("the pager still doesn't page", GestureActions.pagingEnabled(pager, false));
            swipe(300, 1100, 900, 1100);
            swipe(900, 600, 880, 1100);
            assertEquals("the other way, or up", 1, opened);

            activity.getIntent().putExtra("video_from", "from_profile_self");
            pager.pages = 1;
            swipe(900, 1100, 300, 1100);
            assertEquals("your own video, with no profile page behind it", 2, opened);

            Settings.SWIPE_LEFT_PROFILE.save("inherit");
            swipe(900, 1100, 300, 1100);
            assertEquals("same as the feed, which opens the profile", 2, opened);
            Settings.SWIPE_LEFT_ACTION.save("collection");
            swipe(900, 1100, 300, 1100);
            assertEquals("same as the feed, set to a collection", 1, collected);
            Settings.SWIPE_LEFT_PROFILE.save("comments");

            FrameLayout sheet = new FrameLayout(activity);
            sheet.setId(0x7f0a1001);
            View title = new View(activity);
            title.setId(0x7f0a1002);
            sheet.addView(title);
            FeedVisibility.resolveForTests(activity.getPackageName(), "48.3.3:rf9", sheet.getId());
            FeedVisibility.resolveForTests(activity.getPackageName(), "48.3.3:y9_", title.getId());
            activity.setContentView(sheet);
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            assertTrue(FeedVisibility.isCommentSheetVisible(activity));
            swipe(900, 1100, 300, 1100);
            assertEquals("over the open comments", 2, opened);
            sheet.setVisibility(View.GONE);
            swipe(900, 1100, 300, 1100);
            assertEquals("once they're closed", 3, opened);

            pager.pages = 2;
            activity.getIntent().putExtra("video_from", "from_search_mix");
            swipe(900, 1100, 300, 1100);
            assertEquals("a video from a search keeps TikTok's no", 1, collected);
            assertEquals(3, opened);
        } finally {
            Utils.setActivity(null);
        }
    }

    /**
     * TikTok's pager asks after every event, so the hold follows the gesture: the touch down pages
     * as usual (TikTok records where the gesture starts), a swipe to the right still opens the side
     * panel, and one that turns back past where it started is let go.
     */
    @Test public void onlyAGestureHeadingForTheProfileIsHeld() {
        for (String action : new String[]{"nothing", "comments"}) {
            Settings.SWIPE_LEFT_ACTION.save(action);
            pager.page = FEED;
            long start = SystemClock.uptimeMillis();
            MotionEvent down = obtain(MotionEvent.ACTION_DOWN, start, 500, 1000);
            GestureActions.onMainPagerDispatch(pager, down);
            assertTrue(action + ": at the touch down", GestureActions.pagingEnabled(pager, true));
            down.recycle();
            heading(200, 700);
            assertTrue(action + ": a swipe to the right, for the side panel", GestureActions.pagingEnabled(pager, true));
            heading(900, 600);
            assertFalse(action + ": a swipe to the left, for the profile", GestureActions.pagingEnabled(pager, true));
            MotionEvent back = obtain(MotionEvent.ACTION_MOVE, start, 950, 1000);
            GestureActions.onMainPagerDispatch(pager, back);
            assertTrue(action + ": turned back past where it started", GestureActions.pagingEnabled(pager, true));
            back.recycle();
        }
    }

    /**
     * In a right-to-left layout TikTok's pager runs the other way: the profile is to the right.
     * The pager's own configuration says so, the way TikTok reads it; the default locale stays
     * left-to-right, so a check that read the locale instead would fail here.
     */
    @Test public void inARightToLeftLayoutTheProfileIsToTheRight() {
        Configuration rtl = new Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());
        rtl.setLayoutDirection(new Locale("ar"));
        pager = new Pager(RuntimeEnvironment.getApplication().createConfigurationContext(rtl));
        assertEquals(View.LAYOUT_DIRECTION_RTL, pager.getContext().getResources().getConfiguration().getLayoutDirection());
        // The hold under "do nothing", so the gestures that ask it open nothing themselves.
        Settings.SWIPE_LEFT_ACTION.save("nothing");
        pager.page = FEED;
        heading(200, 700);
        assertFalse("a swipe to the right is held", GestureActions.pagingEnabled(pager, true));
        heading(900, 600);
        assertTrue("a swipe to the left pages as usual", GestureActions.pagingEnabled(pager, true));
        Settings.SWIPE_LEFT_ACTION.save("comments");
        swipe(900, 1000, 200, 1000);
        assertEquals("a swipe to the left opens nothing", 0, opened);
        swipe(200, 1000, 900, 1000);
        assertEquals("a swipe to the right opens the comments", 1, opened);
    }

    /**
     * TikTok hands the pager the up of every gesture whatever its check says, and the pager picks
     * its page there. A held gesture's up reaches the pager as a cancel, which settles it on the
     * page it is on; any other gesture's up is left alone.
     */
    @Test public void aHeldGestureEndsInACancel() {
        Settings.SWIPE_LEFT_ACTION.save("nothing");
        assertEquals("held", MotionEvent.ACTION_CANCEL, upAfter(900, 600));
        assertEquals("a swipe to the right", MotionEvent.ACTION_UP, upAfter(200, 700));
        Settings.SWIPE_LEFT_ACTION.save("default");
        assertEquals("TikTok's default", MotionEvent.ACTION_UP, upAfter(900, 600));
    }

    @Test public void aLeftSwipeFromTheFeedOpensCommentsOnce() {
        Settings.SWIPE_LEFT_ACTION.save("comments");
        swipe(900, 1000, 890, 1002, 600, 1010, 200, 1020);
        assertEquals("one swipe, one press, however far it goes", 1, opened);
    }

    @Test public void onlyAClearlySidewaysLeftSwipeCounts() {
        Settings.SWIPE_LEFT_ACTION.save("comments");
        swipe(200, 1000, 800, 1000);
        assertEquals("a right swipe", 0, opened);
        swipe(900, 1000, 500, 1400);
        assertEquals("more down than sideways", 0, opened);
        swipe(900, 1000, 890, 1000);
        assertEquals("a nudge", 0, opened);
        pager.page = PROFILE;
        swipe(900, 1000, 200, 1000);
        assertEquals("from the profile page", 0, opened);
        pager.page = 0;
        swipe(900, 1000, 200, 1000);
        assertEquals("from the side panel", 0, opened);
        pager.page = FEED;
    }

    @Test public void theOtherChoicesOpenNothing() {
        for (String action : new String[]{"default", "nothing"}) {
            Settings.SWIPE_LEFT_ACTION.save(action);
            swipe(900, 1000, 200, 1000);
            assertEquals(action, 0, opened);
            assertEquals(action, 0, collected);
        }
    }

    /**
     * Set to a collection, a left swipe from the feed opens TikTok's save to a collection popup
     * (#445), once a swipe, and the comments stay shut. The same swipe set to comments opens only
     * the comments. A swipe from the profile page, or one more down than sideways, opens nothing.
     */
    @Test public void aLeftSwipeSetToACollectionOpensThePopupOnce() {
        Settings.SWIPE_LEFT_ACTION.save("collection");
        swipe(900, 1000, 890, 1002, 600, 1010, 200, 1020);
        assertEquals("one swipe, one popup", 1, collected);
        assertEquals("the comments stay shut", 0, opened);
        swipe(900, 1000, 500, 1400);
        pager.page = PROFILE;
        swipe(900, 1000, 200, 1000);
        pager.page = FEED;
        assertEquals("more down than sideways, or from the profile", 1, collected);
        Settings.SWIPE_LEFT_ACTION.save("comments");
        swipe(900, 1000, 200, 1000);
        assertEquals("set to comments", 1, opened);
        assertEquals("set to comments", 1, collected);
    }

    /** The post type the quick favorite popup takes, standing in for TikTok's Aweme. */
    public static class Post {}

    /** A post subclass, as TikTok hands a feed cell's post. */
    public static final class FeedPost extends Post {}

    /** IFavoriteService by the shapes that matter on 47.9.3: the popup and its near misses. */
    public interface FavoriteService {
        void LJIILJJIL(Context context, Post post, String enterFrom, int[] place);
        void LJIIJ(Context context, Post post, String enterFrom);
        boolean LJIIJJI(Context context, Post post, String enterFrom, int[] place);
        void LJIIL(Context context, Object anything, String enterFrom, int[] place);
    }

    /** A service that grew a second popup of the same shape, which can't be told apart. */
    public interface TwoPopups {
        void LIZ(Context context, Post post, String enterFrom, int[] place);
        void LIZIZ(Context context, Post post, String enterFrom, int[] place);
    }

    @Test public void theQuickFavoritePopupIsFoundByItsShape() throws Exception {
        assertEquals("LJIILJJIL", GestureActions.quickFavorite(FavoriteService.class, FeedPost.class).getName());
        assertEquals(null, GestureActions.quickFavorite(TwoPopups.class, FeedPost.class));
        assertEquals("a post of another type", null, GestureActions.quickFavorite(FavoriteService.class, String.class));
        assertEquals(null, GestureActions.quickFavorite(null, FeedPost.class));
    }

    /**
     * The popup sits beside the Favorites button of the cell on screen, measured by its place in
     * the window as left, top, right and bottom, the way TikTok's own long press measures it. The
     * comment button stands in for a cell without one, and the right edge halfway down the screen
     * for no button at all.
     */
    @Test public void thePopupSitsBesideTheFavoritesButton() {
        // Attached to a window, since a detached view has no place in one.
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Context context = activity;
        com.ss.android.ugc.aweme.common.widget.VerticalViewPager feed =
                new com.ss.android.ugc.aweme.common.widget.VerticalViewPager(context);
        activity.setContentView(feed);
        FrameLayout cell = new FrameLayout(context);
        FrameLayout rail = new FrameLayout(context);
        View comments = new View(context);
        View favorites = new View(context);
        favorites.setId(0x7f0a2c7c);
        rail.addView(comments);
        rail.addView(favorites);
        cell.addView(rail);
        feed.addView(cell);
        feed.layout(0, 0, 1080, 2340);
        cell.layout(0, 0, 1080, 2340);
        rail.layout(950, 1200, 1080, 1800);
        comments.layout(0, 100, 130, 230);
        favorites.layout(0, 260, 130, 390);
        int[] origin = new int[2];
        feed.getLocationInWindow(origin);
        int x = origin[0];
        int y = origin[1];
        GestureActions.ANCHOR_IDS.putForTests(context.getPackageName(), "48.3.3:jtw", 0x7f0a2c7c);
        assertArrayEquals(new int[]{x + 950, y + 1460, x + 1080, y + 1590},
                GestureActions.anchorOf(comments, 1080, 2340));
        GestureActions.ANCHOR_IDS.clear();
        GestureActions.ANCHOR_IDS.putForTests(context.getPackageName(), "48.3.3:jtw", 0);
        GestureActions.ANCHOR_IDS.putForTests(context.getPackageName(), "48.3.3:jv0", 0x7f0a2c7c);
        assertArrayEquals("the Favorites button when its popup anchor is missing",
                new int[]{x + 950, y + 1460, x + 1080, y + 1590},
                GestureActions.anchorOf(comments, 1080, 2340));
        GestureActions.ANCHOR_IDS.clear();
        GestureActions.ANCHOR_IDS.putForTests(context.getPackageName(), "48.3.3:jtw", 0);
        GestureActions.ANCHOR_IDS.putForTests(context.getPackageName(), "48.3.3:jv0", 0);
        assertArrayEquals("the comment button", new int[]{x + 950, y + 1300, x + 1080, y + 1430},
                GestureActions.anchorOf(comments, 1080, 2340));
        assertArrayEquals("the right edge halfway down", new int[]{945, 1103, 1080, 1237},
                GestureActions.anchorOf(null, 1080, 2340));
    }

    /**
     * Clear display fades the rail out and hides it, and its place goes stale: the popup sat
     * lower than without Clear display (#445). With the rail hidden, the popup goes where
     * Favorites last showed in its cell, for that cell and for one laid out with the rail already
     * hidden, and a screen of another size goes back to measuring.
     */
    @Test public void inClearDisplayThePopupSitsWhereFavoritesShowed() {
        checkRail(false, false);
    }

    @Test public void inClearDisplayAnotherLayoutHasItsOwnPosition() {
        checkRail(true, false);
    }

    @Test public void inClearDisplayLeavingCornerModeUsesTheLatestRail() {
        checkRail(false, true);
    }

    private void checkRail(boolean rotate, boolean cornerMode) {
        GestureActions.forgetFavoritesPlaceForTests();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Context context = activity;
        com.ss.android.ugc.aweme.common.widget.VerticalViewPager feed =
                new com.ss.android.ugc.aweme.common.widget.VerticalViewPager(context);
        activity.setContentView(feed);
        FrameLayout cell = new FrameLayout(context);
        FrameLayout rail = new FrameLayout(context);
        View comments = new View(context);
        View favorites = new View(context);
        favorites.setId(0x7f0a2c7c);
        rail.addView(comments);
        rail.addView(favorites);
        cell.addView(rail);
        // The next video's cell, laid out while Clear display already hid its rail.
        FrameLayout next = new FrameLayout(context);
        FrameLayout nextRail = new FrameLayout(context);
        View nextComments = new View(context);
        View nextFavorites = new View(context);
        nextFavorites.setId(0x7f0a2c7c);
        nextRail.addView(nextComments);
        nextRail.addView(nextFavorites);
        nextRail.setVisibility(View.GONE);
        next.addView(nextRail);
        feed.addView(cell);
        feed.addView(next);
        feed.layout(0, 0, 1080, 2340);
        cell.layout(0, 0, 1080, 2340);
        next.layout(0, 2340, 1080, 4680);
        rail.layout(950, 1200, 1080, 1800);
        comments.layout(0, 100, 130, 230);
        favorites.layout(0, 260, 130, 390);
        int[] origin = new int[2];
        feed.getLocationInWindow(origin);
        int x = origin[0];
        int y = origin[1];
        GestureActions.ANCHOR_IDS.putForTests(context.getPackageName(), "48.3.3:jtw", 0x7f0a2c7c);
        int[] shown = {x + 950, y + 1460, x + 1080, y + 1590};
        assertArrayEquals("with the rail showing", shown, GestureActions.anchorOf(comments, 1080, 2340));
        if (rotate) {
            rail.layout(2210, 400, 2340, 1000);
            favorites.layout(0, 260, 130, 390);
            assertArrayEquals(new int[]{x + 2210, y + 660, x + 2340, y + 790},
                    GestureActions.anchorOf(comments, 2340, 1080));
        }
        if (cornerMode) {
            Settings.COLLECTION_POPUP_CORNER.save(true);
            rail.layout(950, 1300, 1080, 1900);
            favorites.layout(0, 260, 130, 390);
            int[] lower = GestureActions.anchorOf(comments, 1080, 2340);
            assertEquals(2340, lower[3]);
            Settings.COLLECTION_POPUP_CORNER.save(false);
            shown[1] += 100;
            shown[3] += 100;
        }
        // A process restart loses the last frame's in-memory position.
        GestureActions.forgetFavoritesPlaceForTests();

        // Clear display: faded out, then hidden, and what holds it moves while it's hidden.
        rail.setAlpha(0f);
        rail.setVisibility(View.GONE);
        rail.layout(950, 1500, 1080, 2100);
        assertArrayEquals("with the rail hidden", shown, GestureActions.anchorOf(comments, 1080, 2340));
        rail.setVisibility(View.VISIBLE);
        assertArrayEquals("faded all the way out", shown, GestureActions.anchorOf(comments, 1080, 2340));

        feed.scrollTo(0, 2340);
        assertArrayEquals("the next cell, laid out with the rail hidden", shown,
                GestureActions.anchorOf(nextComments, 1080, 2340));
        Settings.COLLECTION_POPUP_CORNER.save(true);
        int[] corner = GestureActions.anchorOf(nextComments, 1080, 2340);
        assertTrue("the corner is below the normal rail", corner[1] > shown[3]);
        assertEquals(1080, corner[2]);
        Settings.COLLECTION_POPUP_CORNER.save(false);
        assertArrayEquals("a screen of another size measures again",
                new int[]{945, 1103, 1080, 1237}, GestureActions.anchorOf(nextComments, 1080, 2340 + 1));
        GestureActions.forgetFavoritesPlaceForTests();
    }

    /** Home's top tabs, which can still slide toward For You from Following. */
    public static final class Tabs extends FrameLayout {
        public Tabs(Context context) {
            super(context);
        }

        @Override public boolean canScrollHorizontally(int direction) {
            return direction > 0;
        }
    }

    /** A photo carousel in a video, which scrolls until its last photo. */
    public static final class Carousel extends View {
        boolean more = true;

        public Carousel(Context context) {
            super(context);
        }

        @Override public boolean canScrollHorizontally(int direction) {
            return more;
        }
    }

    /**
     * On Following, Home's top tabs can still slide toward For You, and TikTok's check of the
     * children under the finger said so, so the pager left a held swipe to them and a swipe set
     * to save to a collection switched to For You (#445). A view that only holds the feed doesn't
     * count now: the swipe is the pager's, as on For You. A photo carousel in the video still
     * takes its swipe, a swipe the other way and a place without the feed get TikTok's answer,
     * and TikTok's own swipe and Do nothing keep the tabs sliding.
     */
    @Test public void onFollowingTheTopTabsDontTakeAHeldSwipe() {
        Context context = RuntimeEnvironment.getApplication();
        Tabs tabs = new Tabs(context);
        com.ss.android.ugc.aweme.common.widget.VerticalViewPager feed =
                new com.ss.android.ugc.aweme.common.widget.VerticalViewPager(context);
        FrameLayout cell = new FrameLayout(context);
        Carousel carousel = new Carousel(context);
        carousel.setVisibility(View.GONE);
        cell.addView(carousel);
        feed.addView(cell);
        tabs.addView(feed);
        pager.addView(tabs);
        pager.layout(0, 0, 1080, 2340);
        tabs.layout(0, 0, 1080, 2340);
        feed.layout(0, 0, 1080, 2340);
        cell.layout(0, 0, 1080, 2340);
        carousel.layout(0, 600, 1080, 1600);

        Settings.SWIPE_LEFT_ACTION.save("collection");
        assertFalse("the tabs don't take it", childScrolls(1, -20));
        assertFalse("TikTok's no stays no", childScrolls(0, -20));
        assertTrue("a swipe away from the profile", childScrolls(1, 20));
        carousel.setVisibility(View.VISIBLE);
        assertTrue("a photo carousel still swipes", childScrolls(1, -20));
        carousel.more = false;
        assertFalse("on its last photo the swipe is the pager's", childScrolls(1, -20));

        tabs.removeView(feed);
        tabs.addView(new FrameLayout(context));
        tabs.getChildAt(0).layout(0, 0, 1080, 2340);
        assertTrue("a tab without the feed keeps sliding", childScrolls(1, -20));
        tabs.removeAllViews();
        tabs.addView(feed);

        Settings.SWIPE_LEFT_ACTION.save("comments");
        assertFalse("set to comments", childScrolls(1, -20));
        for (String action : new String[]{"default", "nothing"}) {
            Settings.SWIPE_LEFT_ACTION.save(action);
            assertTrue(action + " keeps the tabs sliding", childScrolls(1, -20));
        }
    }

    /**
     * A swipe from 900 moved by {@code dx} as the pager's intercept sees it, short of what opens
     * anything on the test's screen, and the answer the intercept gets to TikTok's own answer,
     * {@code original}, about the children under it.
     */
    private boolean childScrolls(int original, int dx) {
        long start = SystemClock.uptimeMillis();
        handle(MotionEvent.ACTION_DOWN, start, 900, 1000, false).recycle();
        MotionEvent move = handle(MotionEvent.ACTION_MOVE, start, 900 + dx, 1000, false);
        try {
            return GestureActions.mainPagerChildScrolls(pager, original, dx, move);
        } finally {
            move.recycle();
        }
    }

    /** The stories tray on Following, a RecyclerView by the things read of it. */
    public static final class RecyclerView extends FrameLayout {
        /** Whether it can scroll on toward its end, and back toward its start. */
        boolean more = true;
        boolean back = true;
        boolean sideways = true;

        public RecyclerView(Context context) {
            super(context);
        }

        public LayoutManager getLayoutManager() {
            return new LayoutManager(sideways);
        }

        @Override public boolean canScrollHorizontally(int direction) {
            return direction > 0 ? more : back;
        }
    }

    /** Its layout manager, which says whether it lays the list out sideways. */
    public static final class LayoutManager {
        private final boolean sideways;

        LayoutManager(boolean sideways) {
            this.sideways = sideways;
        }

        public boolean canScrollHorizontally() {
            return sideways;
        }
    }

    /**
     * On Following the stories tray sits over the top of the feed and scrolls sideways itself. A
     * drag that starts on it is the tray's: it opens nothing once the tray reaches its end and the
     * finger keeps going, nor from a tray already at its end or one too short to scroll, and the
     * intercept gets the tray's own answer, so Home's top tabs don't take it to For You either
     * (#445). A photo carousel keeps a drag that started short of its last photo the same way. A
     * swipe on the video below the tray, or on a carousel already on its last photo, still opens
     * the popup.
     */
    @Test public void aDragOnTheStoriesTrayStaysTheTrays() {
        Context context = RuntimeEnvironment.getApplication();
        Tabs tabs = new Tabs(context);
        FrameLayout following = new FrameLayout(context);
        com.ss.android.ugc.aweme.common.widget.VerticalViewPager feed =
                new com.ss.android.ugc.aweme.common.widget.VerticalViewPager(context);
        FrameLayout cell = new FrameLayout(context);
        Carousel carousel = new Carousel(context);
        RecyclerView tray = new RecyclerView(context);
        cell.addView(carousel);
        feed.addView(cell);
        following.addView(feed);
        following.addView(tray);
        tabs.addView(following);
        pager.addView(tabs);
        for (View view : new View[]{pager, tabs, following, feed, cell}) view.layout(0, 0, 1080, 2340);
        carousel.layout(0, 600, 1080, 1600);
        tray.layout(0, 200, 1080, 400);
        assertTrue(GestureActions.sidewaysList(tray));
        assertFalse(GestureActions.sidewaysList(cell));
        Settings.SWIPE_LEFT_ACTION.save("collection");

        long start = SystemClock.uptimeMillis();
        handle(MotionEvent.ACTION_DOWN, start, 900, 300, false).recycle();
        MotionEvent move = handle(MotionEvent.ACTION_MOVE, start, 880, 300, false);
        assertTrue("the tray keeps the drag while it scrolls", GestureActions.mainPagerChildScrolls(pager, 1, -20, move));
        move.recycle();
        tray.more = false;
        move = handle(MotionEvent.ACTION_MOVE, start, 600, 305, false);
        assertFalse("at its end the tabs don't take it", GestureActions.mainPagerChildScrolls(pager, 1, -300, move));
        move.recycle();
        handle(MotionEvent.ACTION_MOVE, start, 200, 310, false).recycle();
        handle(MotionEvent.ACTION_UP, start, 200, 310, true).recycle();
        assertEquals("dragged on past the tray's end", 0, collected);

        swipe(900, 300, 600, 305, 200, 310);
        assertEquals("from a tray already at its end", 0, collected);
        tray.back = false;
        swipe(900, 300, 600, 305, 200, 310);
        assertEquals("from a tray too short to scroll", 0, collected);
        tray.sideways = false;
        swipe(900, 300, 600, 305, 200, 310);
        assertEquals("a list that doesn't lie sideways isn't a tray", 1, collected);

        swipe(900, 1800, 600, 1805, 200, 1810);
        assertEquals("on the video below the tray", 2, collected);

        start = SystemClock.uptimeMillis();
        handle(MotionEvent.ACTION_DOWN, start, 900, 1000, false).recycle();
        carousel.more = false;
        handle(MotionEvent.ACTION_MOVE, start, 600, 1005, false).recycle();
        handle(MotionEvent.ACTION_MOVE, start, 200, 1010, false).recycle();
        handle(MotionEvent.ACTION_UP, start, 200, 1010, true).recycle();
        assertEquals("a carousel that reached its last photo during the drag", 2, collected);
        swipe(900, 1000, 600, 1005, 200, 1010);
        assertEquals("from a carousel already on its last photo", 3, collected);
    }

    /**
     * #445's later report: scrolling the Following stories tray back to its start opened the
     * collections popup. A drag that starts on the tray stays the tray's whichever way it goes:
     * back toward its start and on past it, out one way and back the other past where it began,
     * or in a right-to-left layout, where heading for the tray's end is heading for the profile.
     */
    @Test public void aDragBackToTheTraysStartOpensNothing() {
        Settings.SWIPE_LEFT_ACTION.save("collection");
        RecyclerView tray = followingTray(pager);
        tray.more = true;
        tray.back = true;
        long start = SystemClock.uptimeMillis();
        handle(MotionEvent.ACTION_DOWN, start, 200, 300, false).recycle();
        handle(MotionEvent.ACTION_MOVE, start, 500, 302, false).recycle();
        tray.back = false;
        handle(MotionEvent.ACTION_MOVE, start, 900, 305, false).recycle();
        handle(MotionEvent.ACTION_UP, start, 1000, 305, true).recycle();
        assertEquals("back to the start and on past it", 0, collected);

        swipe(200, 300, 900, 305);
        assertEquals("from a tray already at its start", 0, collected);
        tray.back = true;
        swipe(500, 300, 900, 302, 100, 305);
        assertEquals("back toward the start, then out past where it began", 0, collected);
        swipe(500, 300, 300, 302, 1000, 305);
        assertEquals("out toward the end, then back past where it began", 0, collected);

        Configuration rtl = new Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());
        rtl.setLayoutDirection(new Locale("ar"));
        pager = new Pager(RuntimeEnvironment.getApplication().createConfigurationContext(rtl));
        RecyclerView rtlTray = followingTray(pager);
        rtlTray.more = false;
        swipe(200, 300, 600, 302, 1000, 305);
        assertEquals("right to left: on past the tray's end, toward the profile", 0, collected);
        rtlTray.back = false;
        swipe(900, 300, 500, 302, 100, 305);
        assertEquals("right to left: back past the tray's start", 0, collected);
        swipe(200, 1800, 600, 1805, 1000, 1810);
        assertEquals("right to left: the video below the tray still opens it", 1, collected);
    }

    /** The Following tab inside {@code host}: the feed and the stories tray over its top, at y 200 to 400. */
    private static RecyclerView followingTray(Pager host) {
        Context context = host.getContext();
        Tabs tabs = new Tabs(context);
        FrameLayout following = new FrameLayout(context);
        com.ss.android.ugc.aweme.common.widget.VerticalViewPager feed =
                new com.ss.android.ugc.aweme.common.widget.VerticalViewPager(context);
        RecyclerView tray = new RecyclerView(context);
        following.addView(feed);
        following.addView(tray);
        tabs.addView(following);
        host.addView(tabs);
        for (View view : new View[]{host, tabs, following, feed}) view.layout(0, 0, 1080, 2340);
        tray.layout(0, 200, 1080, 400);
        return tray;
    }

    @Test public void eachNewSwipeCountsAgain() {
        Settings.SWIPE_LEFT_ACTION.save("comments");
        swipe(900, 1000, 200, 1000);
        swipe(900, 1000, 200, 1000);
        assertEquals(2, opened);
    }

    /** A swipe in progress: DOWN at one x, a MOVE to the other, no UP yet. */
    private void heading(float fromX, float toX) {
        long start = SystemClock.uptimeMillis();
        handle(MotionEvent.ACTION_DOWN, start, fromX, 1000, false).recycle();
        handle(MotionEvent.ACTION_MOVE, start, toX, 1000, false).recycle();
    }

    /** DOWN at the first point, a MOVE at each point after it, then UP at the last. */
    private void swipe(float... points) {
        long start = SystemClock.uptimeMillis();
        handle(MotionEvent.ACTION_DOWN, start, points[0], points[1], false).recycle();
        for (int i = 2; i < points.length; i += 2) {
            handle(MotionEvent.ACTION_MOVE, start, points[i], points[i + 1], false).recycle();
        }
        handle(MotionEvent.ACTION_UP, start, points[points.length - 2], points[points.length - 1], true).recycle();
    }

    /** The action the pager's own touch handling is left with for the up of a horizontal swipe. */
    private int upAfter(float fromX, float toX) {
        long start = SystemClock.uptimeMillis();
        handle(MotionEvent.ACTION_DOWN, start, fromX, 1000, false).recycle();
        handle(MotionEvent.ACTION_MOVE, start, toX, 1000, true).recycle();
        MotionEvent up = handle(MotionEvent.ACTION_UP, start, toX, 1000, true);
        try {
            return up.getActionMasked();
        } finally {
            up.recycle();
        }
    }

    /**
     * One event as the pager handles it: its dispatch, TikTok's check answering {@link #tiktokPages},
     * then its intercept, or its own touch handling once it has the gesture.
     */
    private MotionEvent handle(int action, long start, float x, float y, boolean own) {
        MotionEvent event = obtain(action, start, x, y);
        GestureActions.onMainPagerDispatch(pager, event);
        GestureActions.pagingEnabled(pager, tiktokPages);
        if (own) GestureActions.onMainPagerOwnTouch(pager, event);
        else GestureActions.onMainPagerTouch(pager, event);
        return event;
    }

    private static MotionEvent obtain(int action, long start, float x, float y) {
        return MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0);
    }
}
