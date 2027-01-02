package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Pages under the bar (#436): with See-through bottom bar, Home's Community grid and other pages
 * that stop at the bar's top ran on over a black band behind the clear bar or the pill. With the
 * switch, the page runs on to the bottom of the screen and its list takes the room back as
 * padding, so its last row still scrolls up clear of the tabs and the pill.
 *
 * <p>The scene is the main window on 47.9.3: a host padded by the gesture bar, the mask under it
 * holding the frame the tab pages live in and the tab bar, and a page that keeps the bar's height
 * free at its bottom as padding.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PageUnderBarTest {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int CELL_ID = 0x7f0a0201;
    private static final int BAR_ID = 0x7f0a0c22;
    private static final int GESTURE_BAR = 48;
    private static final int BAR = 138;
    /** The status bar and the top tabs over a Home page. */
    private static final int TOP_TABS = 360;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        VideoOverlayHider.resolveForTests("view_rootview", CELL_ID);
        VideoOverlayHider.resolveForTests("48.4.2:qn7", BAR_ID);
        SeeThroughBottomBar.reset();
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.FLOATING_BOTTOM_BAR.save(true);
    }

    @After
    public void tearDown() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
        Settings.FLOATING_BOTTOM_BAR.save(false);
        SeeThroughBottomBar.reset();
        VideoOverlayHider.resolveForTests("view_rootview", 0);
        VideoOverlayHider.resolveForTests("48.4.2:qn7", 0);
    }

    /** The main window: host, mask, the frame the pages hang in, and the tab bar over it. */
    private static final class Window {
        final FrameLayout host;
        final FrameLayout frame;
        final View bar;

        Window(Activity activity) {
            this(activity, GESTURE_BAR);
        }

        /** With {@code gestureBar} as the system's bar under the tabs: three buttons are taller. */
        Window(Activity activity, int gestureBar) {
            host = new FrameLayout(activity);
            host.setPadding(0, 0, 0, gestureBar);
            FrameLayout mask = new FrameLayout(activity);
            host.addView(mask, new FrameLayout.LayoutParams(MATCH, MATCH));
            frame = new FrameLayout(activity);
            mask.addView(frame, new FrameLayout.LayoutParams(MATCH, MATCH));
            bar = new FrameLayout(activity);
            bar.setId(BAR_ID);
            bar.setBackgroundColor(Color.BLACK);
            mask.addView(bar, new FrameLayout.LayoutParams(MATCH, BAR, Gravity.BOTTOM));
        }

        /** A page in the frame that keeps {@code room} free at its bottom, as TikTok's do. */
        FrameLayout page(Activity activity, int room) {
            FrameLayout page = new FrameLayout(activity);
            page.setPadding(0, 0, 0, room);
            frame.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));
            return page;
        }

        /** What the window draws: the host, or the root holding it and the paint over it. */
        View drawn;

        void show(Activity activity) {
            drawn = host;
            activity.setContentView(host);
            layOut(host);
        }

        /**
         * With TikTok's paint under the gesture bar (h0r on 48.0.2) over the host, in the root the
         * host hangs in.
         */
        void show(Activity activity, View paint) {
            FrameLayout root = new FrameLayout(activity);
            root.addView(host, new FrameLayout.LayoutParams(MATCH, MATCH));
            root.addView(paint, new FrameLayout.LayoutParams(MATCH, GESTURE_BAR, Gravity.BOTTOM));
            drawn = root;
            activity.setContentView(root);
            layOut(root);
        }

        /**
         * In a screen that keeps the test's size through the activity's own layouts, for a test
         * that lets the main looper run them.
         */
        void showOnScreen(Activity activity) {
            FixedScreen screen = new FixedScreen(activity);
            screen.addView(host);
            drawn = screen;
            activity.setContentView(screen);
            layOut(screen);
        }

        /** A few passes with a layout after each, as TikTok's layouts would bring them. */
        void settle(Activity activity) {
            for (int i = 0; i < 4; i++) {
                VideoOverlayHider.applyTo(activity);
                layOut(drawn);
            }
        }

        int strip() {
            return ((SeeThroughBottomBar.FloatingBackground) bar.getBackground()).strip();
        }

        int rise() {
            return SeeThroughBottomBar.riseOver(bar);
        }
    }

    /** A list of rows taller than the screen, the last one returned through {@code last}. */
    private static ScrollView list(Context context, View[] last) {
        ScrollView list = new ScrollView(context);
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.addView(new View(context), new LinearLayout.LayoutParams(MATCH, 3000));
        last[0] = new View(context);
        rows.addView(last[0], new LinearLayout.LayoutParams(MATCH, 120));
        list.addView(rows, new FrameLayout.LayoutParams(MATCH, WRAP));
        return list;
    }

    /** Where the last row ends on screen with the list scrolled all the way down. */
    private static int lastRowBottomScrolledDown(ScrollView list, View last) {
        list.scrollTo(0, 1_000_000);
        int bottom = last.getBottom() + ((View) last.getParent()).getTop() - list.getScrollY();
        for (View at = list; at.getParent() instanceof View && at.getId() != android.R.id.content;
             at = (View) at.getParent()) {
            bottom += at.getTop();
        }
        return bottom;
    }

    @Test
    public void communitysGridRunsOnUnderTheBarAndItsLastRowStillClearsThePill() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, BAR);
            View[] last = new View[1];
            ScrollView grid = list(activity, last);
            page.addView(grid, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            // The switch off: the page stops at the bar's top over the band, and the pill's
            // strip is painted so the pill stays inside it, as before.
            window.settle(activity);
            int rise = window.rise();
            assertTrue(rise > 0);
            int barTop = window.bar.getTop();
            assertEquals("the page didn't stop over the bar", 2181 - BAR, grid.getBottom());
            assertEquals(Color.BLACK, window.strip());

            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals("the grid didn't reach the bottom of the screen", 2181, grid.getBottom());
            assertEquals("the bar moved", barTop, window.bar.getTop());
            assertEquals("the grid's room isn't the part under the bar and the pill",
                    2181 - (barTop - rise), grid.getPaddingBottom());
            assertFalse("rows stop at the grid's padding", grid.getClipToPadding());
            assertFalse("the grid is cut at the page's padding", page.getClipToPadding());
            assertEquals("TikTok's padding was changed", BAR, page.getPaddingBottom());
            assertEquals("the strip still covers the grid", 0, window.strip());
            assertEquals("the last row can't scroll up clear of the pill", barTop - rise,
                    lastRowBottomScrolledDown(grid, last[0]));

            // TikTok sets the grid's padding again: its value, with the room added to it.
            grid.setPadding(0, 0, 0, 20);
            window.settle(activity);
            assertEquals(20 + 2181 - (barTop - rise), grid.getPaddingBottom());
            assertEquals(barTop - rise - 20, lastRowBottomScrolledDown(grid, last[0]));

            // Off again: TikTok's page, with TikTok's own padding.
            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals(2181 - BAR, grid.getBottom());
            assertEquals(20, grid.getPaddingBottom());
            assertTrue(grid.getClipToPadding());
            assertTrue(page.getClipToPadding());
            assertEquals(0, ((ViewGroup.MarginLayoutParams) grid.getLayoutParams()).bottomMargin);
            assertEquals(Color.BLACK, window.strip());

            // The see-through bar going takes it back too.
            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals(2181, grid.getBottom());
            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals(0, ((ViewGroup.MarginLayoutParams) grid.getLayoutParams()).bottomMargin);
            assertEquals(20, grid.getPaddingBottom());
            assertTrue(grid.getClipToPadding());
            assertTrue(page.getClipToPadding());
        }
    }

    /**
     * With the switch off, a Home page that keeps the bar's height free still ends below the bar's
     * top, because the frame reaches under the gesture bar. Shop's products showed behind the
     * pill's upper half with a white line across them where the pill's strip is painted.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aHomePageStopsAtThePillWithNoRowsBehindItWithTheSwitchOff() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, BAR);
            ScrollView products = list(activity, new View[1]);
            products.getChildAt(0).setBackgroundColor(Color.RED);
            page.addView(products, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            int rise = window.rise();
            int barTop = window.bar.getTop();
            assertTrue(rise > 0);
            assertTrue("the page doesn't end below the bar's top", products.getBottom() > barTop + 20);
            assertEquals("products show behind the pill", Color.BLACK, pixel(window, 4, barTop + 10));
            assertEquals(Color.BLACK, pixel(window, 4, barTop - rise / 2));
            assertEquals("products above the pill are covered", Color.RED, pixel(window, 4, barTop - rise - 4));

            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals("products don't run on under the pill with the switch on", Color.RED,
                    pixel(window, 4, barTop + 10));
        }
    }

    /**
     * On three-button navigation the system's bar is about as tall as the tabs: once the frame
     * reaches under it, the grid TikTok stopped at the bar's top ends near the bar's bottom, and it
     * still goes down under the bar.
     */
    @Test
    public void threeButtonNavigationsTallBarStillLetsTheGridRunOnUnderTheTabs() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity, 126);
            FrameLayout page = window.page(activity, BAR);
            View[] last = new View[1];
            ScrollView grid = list(activity, last);
            page.addView(grid, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            // Coming from the feed: the frame already reaches the bottom of the screen.
            window.settle(activity);
            int rise = window.rise();
            int barTop = window.bar.getTop();
            assertEquals(2181 - 126 - BAR, barTop);
            assertEquals(2181 - BAR, grid.getBottom());

            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals("the grid didn't reach the bottom of the screen", 2181, grid.getBottom());
            assertEquals(2181 - (barTop - rise), grid.getPaddingBottom());
            assertEquals(barTop - rise, lastRowBottomScrolledDown(grid, last[0]));
            assertEquals(0, window.strip());
        }
    }

    /**
     * Home's top pager could hold the feed beside the Community grid: that pager never goes down,
     * or the feed's video would go down with it.
     */
    @Test
    public void aPagerHoldingTheFeedBesideThePageKeepsItsPlace() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, BAR);
            SidePager pager = new SidePager(activity);
            ScrollView grid = list(activity, new View[1]);
            pager.addView(grid, new ViewGroup.LayoutParams(MATCH, MATCH));
            FrameLayout feedPage = new FrameLayout(activity);
            FrameLayout cell = new FrameLayout(activity);
            cell.setId(CELL_ID);
            feedPage.addView(cell, new FrameLayout.LayoutParams(MATCH, MATCH));
            pager.addView(feedPage, new ViewGroup.LayoutParams(MATCH, MATCH));
            page.addView(pager, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            assertEquals("the feed's pager went down under the bar", 2181 - BAR, pager.getBottom());
            assertEquals(0, ((ViewGroup.MarginLayoutParams) pager.getLayoutParams()).bottomMargin);
            assertEquals(0, grid.getPaddingBottom());
            assertTrue(page.getClipToPadding());
            assertEquals(Color.BLACK, window.strip());
        }
    }

    /**
     * Profile's grids sit side by side in a pager: the one in front takes the pager down under the
     * bar, and the one beside it gets the same room, so its last row clears the bar once it's
     * swiped in.
     */
    @Test
    public void theListBesideThePageInFrontGetsTheRoomToo() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, BAR);
            SidePager pager = new SidePager(activity);
            View[] lastShown = new View[1];
            View[] lastBeside = new View[1];
            ScrollView shown = list(activity, lastShown);
            ScrollView beside = list(activity, lastBeside);
            pager.addView(shown, new ViewGroup.LayoutParams(MATCH, MATCH));
            pager.addView(beside, new ViewGroup.LayoutParams(MATCH, MATCH));
            page.addView(pager, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            int rise = window.rise();
            int barTop = window.bar.getTop();
            assertEquals(2181, pager.getBottom());
            assertEquals(2181 - (barTop - rise), shown.getPaddingBottom());
            assertEquals("the list beside it got no room", 2181 - (barTop - rise), beside.getPaddingBottom());
            assertEquals(barTop - rise, lastRowBottomScrolledDown(beside, lastBeside[0]));

            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals(2181 - BAR, pager.getBottom());
            assertEquals(0, shown.getPaddingBottom());
            assertEquals(0, beside.getPaddingBottom());
            assertTrue(beside.getClipToPadding());
        }
    }

    /**
     * Home's Community grid on 48.0.2 (Login2, 2026-11-26): the page is a column of the top tabs'
     * room, the body, and a plain band as tall as the bar, so the room under the body is that band
     * and not a margin or a padding. In the body a white backdrop fills the holder behind the
     * refresh layout, and the grid hangs under the refresh header's room, scrolled up over it.
     * The switch changed nothing there: the backdrop read as something over the grid that would
     * go down with it, the band stayed white under the bar, and the pill's strip was painted over
     * the grid's last row. With those fixed, the window's own paint under the gesture bar, white
     * on this page, still covered the grid's bottom 48 px.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void communitysColumnRunsOnUnderTheBarPastTheBandUnderIt() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            LinearLayout page = new LinearLayout(activity);
            page.setOrientation(LinearLayout.VERTICAL);
            page.addView(new View(activity), new LinearLayout.LayoutParams(MATCH, TOP_TABS));
            FrameLayout body = new FrameLayout(activity);
            page.addView(body, new LinearLayout.LayoutParams(MATCH, 0, 1f));
            View band = new View(activity);
            band.setBackgroundColor(Color.WHITE);
            page.addView(band, new LinearLayout.LayoutParams(MATCH, BAR));
            window.frame.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));

            FrameLayout holder = new FrameLayout(activity);
            FrameLayout.LayoutParams under = new FrameLayout.LayoutParams(MATCH, MATCH);
            under.topMargin = 8;
            body.addView(holder, under);
            View backdrop = new View(activity);
            backdrop.setBackgroundColor(Color.WHITE);
            holder.addView(backdrop, new FrameLayout.LayoutParams(MATCH, MATCH));
            Refresh refresh = new Refresh(activity);
            holder.addView(refresh, new FrameLayout.LayoutParams(MATCH, MATCH));
            View header = new View(activity);
            header.setVisibility(View.INVISIBLE);
            refresh.addView(header);
            View[] last = new View[1];
            ScrollView grid = list(activity, last);
            grid.getChildAt(0).setBackgroundColor(Color.RED);
            refresh.addView(grid);
            View paint = new View(activity);
            paint.setBackgroundColor(Color.WHITE);
            window.show(activity, paint);

            // The switch off: TikTok's page, the band white under the bar and the strip painted.
            window.settle(activity);
            int rise = window.rise();
            int barTop = window.bar.getTop();
            assertEquals(2181 - BAR, body.getBottom());
            assertEquals(Color.WHITE, pixel(window, 20, 2181 - 10));
            assertEquals(Color.BLACK, window.strip());

            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals("the grid's page didn't go down under the bar", 2181, body.getBottom());
            assertEquals("the gesture bar's paint still covers the grid", View.INVISIBLE, paint.getVisibility());
            assertEquals("the band under the page still covers the grid", Color.RED,
                    pixel(window, 20, 2181 - 10));
            assertEquals("the strip still covers the grid", 0, window.strip());
            assertEquals("the last row can't scroll up clear of the pill", barTop - rise,
                    bottomOnScreen(window, grid, last[0]));

            // Off again: TikTok's page as it was.
            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals(2181 - BAR, body.getBottom());
            assertEquals(0, ((ViewGroup.MarginLayoutParams) body.getLayoutParams()).bottomMargin);
            assertEquals(View.VISIBLE, band.getVisibility());
            assertEquals(View.VISIBLE, paint.getVisibility());
            assertEquals(0, grid.getPaddingBottom());
            assertTrue(grid.getClipToPadding());
            assertEquals(Color.WHITE, pixel(window, 20, 2181 - 10));
            assertEquals(Color.BLACK, window.strip());
        }
    }

    /**
     * Favorites on the user's own profile keeps 58 dp free at its bottom, where the bar is 49 dp
     * tall. Ending 9 dp over the bar, it was taken for a page that has nothing to do with it, and
     * its grid stopped at a band behind the tabs while the profile's other grids ran on (#788).
     * The profile's header scrolls away before the grid does. With it back, the page hangs below
     * the screen, and the grid keeps the room it had instead of that much more.
     */
    @Test
    public void favoritesOnTheProfileRunsOnUnderTheBarWithTheHeaderAwayOrBack() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            // The frame ends with the bar, as on the phone: the page's bottom is 9 dp above the bar's top.
            int kept = BAR + Math.round(9 * activity.getResources().getDisplayMetrics().density);
            Window window = new Window(activity, 0);
            FrameLayout profile = window.page(activity, 0);
            FrameLayout tab = new FrameLayout(activity);
            profile.addView(tab, new FrameLayout.LayoutParams(MATCH, MATCH));
            LinearLayout favorites = new LinearLayout(activity);
            favorites.setOrientation(LinearLayout.VERTICAL);
            FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(MATCH, MATCH);
            place.bottomMargin = kept;
            tab.addView(favorites, place);
            favorites.addView(new View(activity), new LinearLayout.LayoutParams(MATCH, 113));
            View[] last = new View[1];
            ScrollView grid = list(activity, last);
            favorites.addView(grid, new LinearLayout.LayoutParams(MATCH, 0, 1f));
            window.show(activity);

            window.settle(activity);
            assertEquals("Favorites still stops over the bar", tab.getHeight(), favorites.getBottom());
            int pillTop = window.bar.getTop() - window.rise();
            int room = window.frame.getHeight() - pillTop;
            assertEquals(room, grid.getPaddingBottom());
            assertFalse(grid.getClipToPadding());
            assertEquals("the last row can't scroll up clear of the pill", pillTop,
                    lastRowBottomScrolledDown(grid, last[0]));
            assertEquals("the strip still covers the grid", 0, window.strip());

            profile.scrollTo(0, -800);
            window.settle(activity);
            assertEquals("the header coming back gave the grid more room", room, grid.getPaddingBottom());
            assertEquals(tab.getHeight(), favorites.getBottom());
            profile.scrollTo(0, 0);
            window.settle(activity);
            assertEquals(room, grid.getPaddingBottom());

            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals("TikTok's own room didn't come back", tab.getHeight() - kept, favorites.getBottom());
            assertEquals(0, grid.getPaddingBottom());
            assertTrue(grid.getClipToPadding());
        }
    }

    /**
     * The profile's pages hang in a column of TikTok's own that scrolls the header away, and it says
     * it can scroll while the header is gone or the grid has more. It was taken for the page's list,
     * so Favorites' grid was never found and still stopped at a white band (#788, S22 2026-12-23).
     */
    @Test
    public void favoritesInTheProfilesScrollingColumnRunsOnUnderTheBar() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            int kept = BAR + Math.round(9 * activity.getResources().getDisplayMetrics().density);
            Window window = new Window(activity, 0);
            FrameLayout profile = window.page(activity, 0);
            View[] last = new View[1];
            ScrollView grid = list(activity, last);
            HeaderColumn column = new HeaderColumn(activity, grid);
            profile.addView(column, new FrameLayout.LayoutParams(MATCH, MATCH));
            FrameLayout tab = new FrameLayout(activity);
            column.addView(tab, new LinearLayout.LayoutParams(MATCH, 2181));
            LinearLayout favorites = new LinearLayout(activity);
            favorites.setOrientation(LinearLayout.VERTICAL);
            FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(MATCH, MATCH);
            place.bottomMargin = kept;
            tab.addView(favorites, place);
            favorites.addView(new View(activity), new LinearLayout.LayoutParams(MATCH, 113));
            favorites.addView(grid, new LinearLayout.LayoutParams(MATCH, 0, 1f));
            window.show(activity);
            window.settle(activity);
            assertEquals("a page that hangs below the screen moved", tab.getHeight() - kept, favorites.getBottom());

            column.scrollTo(0, HeaderColumn.HEADER);
            assertTrue(column.canScrollVertically(-1));
            window.settle(activity);
            assertEquals("Favorites still stops over the bar", tab.getHeight(), favorites.getBottom());
            int pillTop = window.bar.getTop() - window.rise();
            assertEquals(window.frame.getHeight() - pillTop, grid.getPaddingBottom());
            assertEquals("the last row can't scroll up clear of the pill", pillTop + HeaderColumn.HEADER,
                    lastRowBottomScrolledDown(grid, last[0]));
            assertEquals("the column was taken for the list", 0, column.getPaddingBottom());

            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals("TikTok's own room didn't come back", tab.getHeight() - kept, favorites.getBottom());
            assertEquals(0, grid.getPaddingBottom());
        }
    }

    /**
     * The profile's column is as high as its header and its pages together, laid out on below the
     * screen, and scrolls by itself. Its bottom was 800 px under the screen on the S22 (2026-12-23),
     * so with the header away Favorites' grid counted as a row of it and stopped at the white band
     * (#788). A long bio makes the column higher still, the page no smaller.
     */
    @Test
    public void favoritesRunsOnWithTheColumnLaidOutBelowTheScreen() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        for (int header : new int[] {818, 1700}) {
            try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
                Activity activity = controller.get();
                Utils.setContext(activity);
                int kept = BAR + Math.round(9 * activity.getResources().getDisplayMetrics().density);
                Window window = new Window(activity, 0);
                FrameLayout profile = window.page(activity, 0);
                View[] last = new View[1];
                ScrollView grid = list(activity, last);
                // 18 px of the header stay, as on the phone.
                int pages = 2181 - 124 - 18;
                HeaderColumn column = new HeaderColumn(activity, grid, header, header - 18);
                FrameLayout.LayoutParams below = new FrameLayout.LayoutParams(MATCH, header + pages);
                below.topMargin = 124;
                profile.addView(column, below);
                FrameLayout tab = new FrameLayout(activity);
                column.addView(tab, new LinearLayout.LayoutParams(MATCH, pages));
                LinearLayout favorites = new LinearLayout(activity);
                favorites.setOrientation(LinearLayout.VERTICAL);
                FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(MATCH, MATCH);
                place.bottomMargin = kept;
                tab.addView(favorites, place);
                favorites.addView(new View(activity), new LinearLayout.LayoutParams(MATCH, 113));
                favorites.addView(grid, new LinearLayout.LayoutParams(MATCH, 0, 1f));
                window.show(activity);
                window.settle(activity);
                assertEquals(header + pages, column.getHeight());
                assertEquals("a page that hangs below the screen moved", pages - kept, favorites.getBottom());

                column.scrollTo(0, header - 18);
                window.settle(activity);
                String over = "over a header of " + header;
                assertEquals("Favorites still stops over the bar, " + over, pages, favorites.getBottom());
                int pillTop = window.bar.getTop() - window.rise();
                int room = window.frame.getHeight() - pillTop;
                assertEquals(over, room, grid.getPaddingBottom());
                assertEquals("the last row can't scroll up clear of the pill, " + over, pillTop + header - 18,
                        lastRowBottomScrolledDown(grid, last[0]));
                assertEquals("the column was taken for the list", 0, column.getPaddingBottom());
                assertEquals("the strip still covers the grid", 0, window.strip());

                column.scrollTo(0, 0);
                window.settle(activity);
                assertEquals(over, room, grid.getPaddingBottom());
                column.scrollTo(0, header - 18);
                window.settle(activity);
                assertEquals(over, pages, favorites.getBottom());
                assertEquals(over, room, grid.getPaddingBottom());
            }
        }
    }

    /** A list that ends well above the bar has nothing under it, and stays as it is. */
    @Test
    public void aListThatStopsAboveTheBarIsLeftAlone() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, BAR + 300);
            ScrollView list = list(activity, new View[1]);
            page.addView(list, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            assertEquals(2181 - BAR - 300, list.getBottom());
            assertEquals(0, list.getPaddingBottom());
            assertTrue(list.getClipToPadding());
            assertTrue(page.getClipToPadding());
            assertEquals(Color.BLACK, window.strip());
        }
    }

    /**
     * The user's own profile runs on under the bar by TikTok's own layout on 48.4.2, its grid
     * reaching the frame's bottom with no room kept for the tabs. The strip the pill stands in
     * drew a band across the grid there (#582), with Pages under the bar off or on.
     */
    @Test
    public void aPageThatAlreadyRunsUnderTheBarGetsNoBandAcrossThePill() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, 0);
            ScrollView grid = list(activity, new View[1]);
            page.addView(grid, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            assertTrue(window.rise() > 0);
            assertTrue("the grid doesn't run under the bar", grid.getBottom() > window.bar.getBottom());
            assertEquals("a band runs across the grid under the pill", 0, window.strip());
            assertEquals(0, grid.getPaddingBottom());

            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals("a band runs across the grid under the pill", 0, window.strip());
            assertEquals("TikTok's own page was moved", 0, grid.getPaddingBottom());
            assertEquals(0, ((ViewGroup.MarginLayoutParams) grid.getLayoutParams()).bottomMargin);
        }
    }

    /**
     * The same profile with the bar see-through: its grid showed under the tabs and around the
     * pill as though Pages under the bar were on, with the switch off (#582). Off, the bar is
     * filled the color around it, pill or clear bar, so the grid stops at the bar the way other
     * pages do. On, the grid runs on under the tabs.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aPageThatRunsUnderTheBarByItselfStaysBehindTheBarWithTheSwitchOff() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, 0);
            ScrollView grid = list(activity, new View[1]);
            grid.getChildAt(0).setBackgroundColor(Color.RED);
            page.addView(grid, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            int rise = window.rise();
            assertTrue(rise > 0);
            int barTop = window.bar.getTop();
            int middle = barTop + BAR / 2;
            assertEquals("the grid shows beside the pill with Pages under the bar off", Color.BLACK,
                    pixel(window, 4, middle));
            assertEquals("the grid shows in the strip the pill stands in", Color.BLACK,
                    pixel(window, 4, barTop - rise / 2));
            assertEquals("the grid above the pill is covered", Color.RED, pixel(window, 4, barTop - rise - 4));

            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals("the grid doesn't run on under the tabs with the switch on", Color.RED,
                    pixel(window, 4, middle));
            assertEquals(Color.RED, pixel(window, 4, barTop - rise / 2));

            // The clear bar with no pill does the same.
            Settings.FLOATING_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals(Color.RED, pixel(window, 4, middle));
            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals("the grid shows through the clear bar with Pages under the bar off", Color.BLACK,
                    pixel(window, 4, middle));
        }
    }

    /**
     * TikTok paints its bar for the page it moves to, white on a light Profile and black on
     * Friends, and Android repaints a background that is a ColorDrawable in place. The clear one
     * was one, so with Pages under the bar on, every page but the feed ended in a solid band
     * behind the tabs (#776). The color is kept as TikTok's own, for the fill and for the way back.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void tiktokPaintingItsBarForAPageLeavesTheClearBarClear() {
        paintsItsBarOver(false);
    }

    /** The clear bar with the lens on the selected tab is painted over the same way (#776). */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void tiktokPaintingItsBarForAPageLeavesTheClearBarWithTheLensClear() {
        paintsItsBarOver(true);
    }

    private static void paintsItsBarOver(boolean lens) {
        Settings.FLOATING_BOTTOM_BAR.save(false);
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        Settings.GLASS_TAB_LENS.save(lens);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, 0);
            ScrollView grid = list(activity, new View[1]);
            grid.getChildAt(0).setBackgroundColor(Color.RED);
            page.addView(grid, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);
            window.settle(activity);
            int middle = window.bar.getTop() + BAR / 2;
            assertEquals(Color.RED, pixel(window, 4, middle));

            window.bar.setBackgroundColor(Color.WHITE);
            assertEquals("the bar was painted over the page before the next pass", Color.RED,
                    pixel(window, 4, middle));
            window.settle(activity);
            assertEquals("TikTok's bar color covers the page", Color.RED, pixel(window, 4, middle));

            // The page stops at the bar again: the band under the tabs is the color TikTok asked for.
            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals("the bar isn't filled TikTok's own color", Color.WHITE, pixel(window, 4, middle));
            window.bar.setBackgroundColor(Color.BLUE);
            window.settle(activity);
            assertEquals("the fill kept the color of the page before", Color.BLUE, pixel(window, 4, middle));

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            Settings.GLASS_TAB_LENS.save(false);
            window.settle(activity);
            assertEquals("TikTok's bar didn't come back in its color", Color.BLUE, pixel(window, 4, middle));
        } finally {
            Settings.GLASS_TAB_LENS.save(false);
        }
    }

    /**
     * A page that can't go down under the bar keeps TikTok's look behind the tabs: the bar is
     * filled its color, not left clear over whatever the window has there (#776).
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aPageThatStaysAboveTheBarKeepsTikToksColorBehindTheTabs() {
        Settings.FLOATING_BOTTOM_BAR.save(false);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            window.host.setBackgroundColor(Color.GREEN);
            FrameLayout page = window.page(activity, BAR);
            FrameLayout content = new FrameLayout(activity);
            page.addView(content, new FrameLayout.LayoutParams(MATCH, MATCH));
            ScrollView rows = list(activity, new View[1]);
            content.addView(rows, new FrameLayout.LayoutParams(MATCH, MATCH));
            View button = new View(activity);
            content.addView(button, new FrameLayout.LayoutParams(120, 120, Gravity.BOTTOM | Gravity.END));
            window.show(activity);
            window.settle(activity);
            window.bar.setBackgroundColor(Color.WHITE);
            window.settle(activity);
            int middle = window.bar.getTop() + BAR / 2;
            assertEquals("the window shows through the bar", Color.WHITE, pixel(window, 4, middle));

            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals("the page went down with its button", 0, rows.getPaddingBottom());
            assertEquals("the window shows through the bar", Color.WHITE, pixel(window, 4, middle));
        }
    }

    /**
     * Inbox on 48.4.2: a column shared by weight whose room for the bar is a Space, a view that
     * draws nothing and hides itself as it's made. It kept the bar's height from the page, so the
     * layout never took the room and Inbox was left as it was (#776).
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void inboxsColumnRunsOnUnderTheBarPastTheSpaceUnderIt() {
        Settings.FLOATING_BOTTOM_BAR.save(false);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            LinearLayout page = new LinearLayout(activity);
            page.setOrientation(LinearLayout.VERTICAL);
            page.addView(new View(activity), new LinearLayout.LayoutParams(MATCH, TOP_TABS));
            FrameLayout body = new FrameLayout(activity);
            page.addView(body, new LinearLayout.LayoutParams(MATCH, 0, 1f));
            View space = new Space(activity);
            page.addView(space, new LinearLayout.LayoutParams(MATCH, BAR));
            window.frame.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));
            View[] last = new View[1];
            ScrollView rows = list(activity, last);
            rows.getChildAt(0).setBackgroundColor(Color.RED);
            body.addView(rows, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);
            window.settle(activity);
            assertEquals(2181 - BAR, body.getBottom());
            assertEquals(View.INVISIBLE, space.getVisibility());

            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            assertEquals("Inbox didn't go down under the bar", 2181, body.getBottom());
            assertEquals("Inbox doesn't show behind the tabs", Color.RED,
                    pixel(window, 4, window.bar.getTop() + BAR / 2));
            assertEquals("the last row can't scroll up clear of the tabs", window.bar.getTop(),
                    bottomOnScreen(window, rows, last[0]));

            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals(2181 - BAR, body.getBottom());
            assertEquals("the space came back as something that shows", View.INVISIBLE, space.getVisibility());
            assertEquals(0, rows.getPaddingBottom());
        }
    }

    /** TikTok's copy of the support library's Space: it draws nothing and hides itself as it's made. */
    private static final class Space extends View {
        Space(Context context) {
            super(context);
            if (getVisibility() == VISIBLE) setVisibility(INVISIBLE);
        }

        @Override
        @SuppressWarnings("MissingSuperCall")
        public void draw(Canvas canvas) {
        }
    }

    /**
     * A video playing on under the bar off the feed, a LIVE on Home's LIVE tab, isn't a page that
     * stops at the bar. With Pages under the bar off, the bar was filled and the pill's strip
     * painted over the bottom of the picture (#656). The bar stays clear over it, as over the feed.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aVideoUnderTheBarOffTheFeedIsntCoveredWithPagesUnderTheBarOff() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, 0);
            // A pager of LIVE rooms, each a page tall with its picture filling it.
            ScrollView rooms = new ScrollView(activity);
            LinearLayout rows = new LinearLayout(activity);
            rows.setOrientation(LinearLayout.VERTICAL);
            FrameLayout room = new FrameLayout(activity);
            room.setBackgroundColor(Color.RED);
            room.addView(new TextureView(activity), new FrameLayout.LayoutParams(MATCH, MATCH));
            rows.addView(room, new LinearLayout.LayoutParams(MATCH, 2181));
            rooms.addView(rows, new FrameLayout.LayoutParams(MATCH, WRAP));
            page.addView(rooms, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            int rise = window.rise();
            assertTrue(rise > 0);
            int barTop = window.bar.getTop();
            int middle = barTop + BAR / 2;
            assertEquals("the bar is filled over the video", Color.RED, pixel(window, 4, middle));
            assertEquals("the strip the pill stands in covers the video", Color.RED,
                    pixel(window, 4, barTop - rise / 2));

            Settings.FLOATING_BOTTOM_BAR.save(false);
            window.settle(activity);
            assertEquals("the clear bar is filled over the video", Color.RED, pixel(window, 4, middle));
        }
    }

    /**
     * Turning Pages under the bar off in Hushfeed's settings and coming back lays nothing out, so
     * the page stayed under the bar until something moved (#582). Coming back is a pass of its own.
     */
    @Test
    public void turningTheSwitchOffInSettingsPutsThePageBackAsTheFeedComesBack() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, BAR);
            ScrollView grid = list(activity, new View[1]);
            page.addView(grid, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.showOnScreen(activity);
            VideoOverlayHider.install(activity);
            Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
            window.settle(activity);
            idle();
            assertEquals("the grid didn't reach the bottom of the screen", 2181, grid.getBottom());
            assertTrue(grid.getPaddingBottom() > 0);

            controller.pause();
            Settings.PAGES_UNDER_BOTTOM_BAR.save(false);
            controller.resume();
            idle();
            assertEquals("the page stayed under the bar", 0, grid.getPaddingBottom());
            assertEquals(0, ((ViewGroup.MarginLayoutParams) grid.getLayoutParams()).bottomMargin);
            assertTrue(grid.getClipToPadding());
            assertTrue(page.getClipToPadding());
        }
    }

    private static void idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
    }

    /** The feed's own pager holds its cells: it keeps its place and the pill stays clear over it. */
    @Test
    public void theFeedsPagerIsNeverTakenForAPage() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, BAR);
            ScrollView feed = new ScrollView(activity);
            LinearLayout cells = new LinearLayout(activity);
            cells.setOrientation(LinearLayout.VERTICAL);
            FrameLayout cell = new FrameLayout(activity);
            cell.setId(CELL_ID);
            cells.addView(cell, new LinearLayout.LayoutParams(MATCH, 4000));
            feed.addView(cells, new FrameLayout.LayoutParams(MATCH, WRAP));
            page.addView(feed, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            assertEquals(2181 - BAR, feed.getBottom());
            assertEquals(0, feed.getPaddingBottom());
            assertTrue(feed.getClipToPadding());
            assertEquals("the strip covers the video", 0, window.strip());
        }
    }

    /**
     * A button over the list's bottom would go down under the bar with the view holding both, so
     * that page is left as TikTok has it.
     */
    @Test
    public void aButtonOverTheListKeepsItsPageWhereItIs() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            FrameLayout page = window.page(activity, BAR);
            FrameLayout holder = new FrameLayout(activity);
            ScrollView list = list(activity, new View[1]);
            holder.addView(list, new FrameLayout.LayoutParams(MATCH, MATCH));
            View button = new View(activity);
            holder.addView(button, new FrameLayout.LayoutParams(100, 100, Gravity.BOTTOM | Gravity.END));
            page.addView(holder, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            assertEquals(2181 - BAR, holder.getBottom());
            assertEquals(2181 - BAR, button.getBottom() + holder.getTop());
            assertEquals(0, list.getPaddingBottom());
            assertTrue(page.getClipToPadding());
            assertEquals(Color.BLACK, window.strip());
        }
    }

    /**
     * A page whose layout ignores margins keeps its list where it was, so the room is put back on
     * the next pass and the page is left alone from then on: no padding under a list that never
     * went down.
     */
    @Test
    public void aLayoutThatIgnoresTheMarginIsPutBackForGood() {
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Window window = new Window(activity);
            IgnoresMargins page = new IgnoresMargins(activity);
            page.setPadding(0, 0, 0, BAR);
            window.frame.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));
            ScrollView list = list(activity, new View[1]);
            page.addView(list, new FrameLayout.LayoutParams(MATCH, MATCH));
            window.show(activity);

            window.settle(activity);
            window.settle(activity);
            assertEquals(2181 - BAR, list.getBottom());
            assertEquals(0, ((ViewGroup.MarginLayoutParams) list.getLayoutParams()).bottomMargin);
            assertEquals(0, list.getPaddingBottom());
            assertTrue(list.getClipToPadding());
            assertTrue(page.getClipToPadding());
            assertEquals(Color.BLACK, window.strip());
        }
    }

    /** Where {@code last} ends on screen with {@code list} scrolled all the way down, scrolls above it included. */
    private static int bottomOnScreen(Window window, ScrollView list, View last) {
        list.scrollTo(0, 1_000_000);
        int[] at = new int[2];
        int[] host = new int[2];
        last.getLocationInWindow(at);
        window.host.getLocationInWindow(host);
        return at[1] - host[1] + last.getHeight();
    }

    /** The color the window draws at {@code x}, {@code y}. */
    private static int pixel(Window window, int x, int y) {
        Bitmap bitmap = Bitmap.createBitmap(1080, 2181, Bitmap.Config.ARGB_8888);
        window.drawn.draw(new Canvas(bitmap));
        int color = bitmap.getPixel(x, y);
        bitmap.recycle();
        return color;
    }

    private static void layOut(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2181, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2181);
    }

    /** Lays its pages side by side over its whole height, the first one in front. */
    private static final class SidePager extends ViewGroup {
        SidePager(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = MeasureSpec.getSize(heightMeasureSpec);
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).layout(i * (r - l), 0, (i + 1) * (r - l), b - t);
            }
        }
    }

    /**
     * TikTok's pull to refresh on Community's grid: the header's room on top, the list under it as
     * tall as the layout itself, scrolled up over the header.
     */
    private static final class Refresh extends ViewGroup {
        static final int HEADER = 88;

        Refresh(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = MeasureSpec.getSize(heightMeasureSpec);
            getChildAt(0).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(HEADER, MeasureSpec.EXACTLY));
            getChildAt(1).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            getChildAt(0).layout(0, 0, r - l, HEADER);
            getChildAt(1).layout(0, HEADER, r - l, HEADER + b - t);
            scrollTo(0, HEADER);
        }
    }

    /**
     * The column the profile's header and pages hang in (LX/0B8S on 48.4.2): it scrolls the header
     * away before its page's list moves, and answers for that list on the way down.
     */
    private static final class HeaderColumn extends LinearLayout {
        static final int HEADER = 900;
        private final View list;
        private final int scrolls;

        HeaderColumn(Context context, View list) {
            this(context, list, HEADER, HEADER);
        }

        /** Its header is {@code header} high, and {@code scrolls} of it scroll away. */
        HeaderColumn(Context context, View list, int header, int scrolls) {
            super(context);
            this.list = list;
            this.scrolls = scrolls;
            setOrientation(VERTICAL);
            addView(new View(context), new LayoutParams(MATCH, header));
        }

        @Override
        public boolean canScrollVertically(int direction) {
            return direction < 0 ? getScrollY() > 0 : list.canScrollVertically(direction) || getScrollY() < scrolls;
        }
    }

    /** The phone's screen, 1080 by 2181, whatever size the activity's window hands it. */
    private static final class FixedScreen extends FrameLayout {
        FixedScreen(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(2181, MeasureSpec.EXACTLY));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, 0, 0, 1080, 2181);
        }
    }

    /** Lays its child out above its padding whatever the child's margins say. */
    private static final class IgnoresMargins extends FrameLayout {
        IgnoresMargins(Context context) {
            super(context);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).layout(0, 0, r - l, b - t - getPaddingBottom());
            }
        }
    }
}
