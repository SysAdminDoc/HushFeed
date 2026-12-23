/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Move video buttons to the bottom (#781), over the main feed as 48.3.3 lays it out: the feed's
 * column with a page per video and, under them, the strip kept for the tab bar, then the bar over
 * all of it. The avatar and the comments button are hidden, as they were for the reporter.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w560dp-h1200dp-xhdpi")
public class BottomVideoActionsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int WIDTH = 1080, HEIGHT = 2181, BAR = 138;
    private static final int ICON = 100;
    private static final Map<String, Integer> IDS = new LinkedHashMap<>();
    static {
        String[] names = {"view_rootview", "widget_container", "viewpager_container", "video_seek_bar",
                "48.3.3:ee8", "48.3.3:q7i", "48.3.3:eed", "48.3.3:dis", "48.3.3:n1g", "48.3.3:gl_", "48.3.3:jwh",
                "48.3.3:hxa", "48.3.3:gev", "48.3.3:jv0", "48.3.3:xxq", "48.3.3:n15"};
        for (int i = 0; i < names.length; i++) IDS.put(names[i], 0x7f0a7760 + i);
    }
    private static final int HOME_ID = 0x7f0a7790;

    private boolean overlays;
    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout mask;
    private Pager pager;
    private View strip;
    private View bar;
    private Cell now;
    private Cell next;

    /** TikTok's pager in short: its pages stacked, each its own height, and scrolled to one. */
    private static final class Pager extends VerticalViewPager {
        Pager(Context context) {
            super(context);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int page = bottom - top;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).layout(0, i * page, right - left, (i + 1) * page);
            }
        }
    }

    /** One video's page: the caption over the Search row, and the button column. */
    private final class Cell {
        final FrameLayout root = new FrameLayout(activity);
        final FrameLayout layer = new FrameLayout(activity);
        final View search = view("48.3.3:n15");
        final LinearLayout rail = new LinearLayout(activity);
        final View like;
        final View save;
        final View share;
        int captionLayouts;

        Cell() {
            root.setId(id("view_rootview"));
            layer.setId(id("widget_container"));
            root.addView(layer);
            View caption = new View(activity) {
                @Override
                protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                    captionLayouts++;
                }
            };
            caption.setId(id("48.3.3:dis"));
            add(caption, 700, 161, Gravity.START, 90);
            add(search, WIDTH, 90, Gravity.START, 0);
            rail.setId(id("48.3.3:n1g"));
            rail.setOrientation(LinearLayout.VERTICAL);
            // On 48.3.3 the heart's content keeps to the end of its slot and the others' to the
            // start, and in each the icon keeps to the content's end, 6dp in.
            slot("48.3.3:jwh", Gravity.NO_GRAVITY, 160);
            like = slot("48.3.3:hxa", Gravity.END, 160);
            slot("48.3.3:gev", Gravity.NO_GRAVITY, 160);
            save = slot("48.3.3:jv0", Gravity.NO_GRAVITY, 160);
            share = slot("48.3.3:xxq", Gravity.NO_GRAVITY, 130);
            add(rail, 160, 700, Gravity.END, 260);
        }

        /** One button in its slot; the icon it draws is what's returned. */
        private View slot(String name, int side, int width) {
            FrameLayout slot = new FrameLayout(activity);
            slot.setId(id("48.3.3:gl_"));
            LinearLayout content = new LinearLayout(activity);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPaddingRelative(0, 0, 12, 0);
            FrameLayout button = new FrameLayout(activity);
            button.setId(id(name));
            View icon = new View(activity);
            button.addView(icon, new FrameLayout.LayoutParams(ICON, ICON));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ICON, ICON);
            at.gravity = Gravity.END;
            content.addView(button, at);
            content.addView(new View(activity), new LinearLayout.LayoutParams(ICON, 32));
            slot.addView(content, new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, side));
            rail.addView(slot, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return icon;
        }

        private void add(View view, int width, int height, int side, int up) {
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(width, height, Gravity.BOTTOM | side);
            at.bottomMargin = up;
            layer.addView(view, at);
        }

        View row() {
            for (View at = like; at != root; at = (View) at.getParent()) {
                if (at instanceof BottomVideoActions) return at;
            }
            throw new AssertionError("the buttons never moved");
        }
    }

    @Before
    public void setUp() {
        overlays = SettingsStatus.videoOverlaysEnabled;
        SettingsStatus.videoOverlaysEnabled = true;
        for (Map.Entry<String, Integer> id : IDS.entrySet()) {
            VideoOverlayHider.resolveForTests(id.getKey(), id.getValue());
        }
        CollapsibleBar.resetForTests();
        SeeThroughBottomBar.reset();
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = controller.get();
        Utils.setContext(activity);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.3.3:q7a", HOME_ID);
        mask = new FrameLayout(activity);
        LinearLayout column = new LinearLayout(activity);
        column.setId(id("viewpager_container"));
        column.setOrientation(LinearLayout.VERTICAL);
        pager = new Pager(activity);
        now = new Cell();
        next = new Cell();
        pager.addView(now.root);
        pager.addView(next.root);
        column.addView(pager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        strip = view("48.3.3:ee8");
        column.addView(strip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, BAR));
        mask.addView(column);
        LinearLayout tabs = new LinearLayout(activity);
        bar = tabs;
        bar.setId(id("48.3.3:q7i"));
        bar.setBackgroundColor(Color.BLACK);
        for (int i = 0; i < 5; i++) {
            View tab = new View(activity);
            if (i == 0) {
                tab.setId(HOME_ID);
                tab.setSelected(true);
            }
            tabs.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        mask.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, BAR, Gravity.BOTTOM));
        activity.setContentView(mask, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        idle();
        assertEquals("the window never laid out", HEIGHT, mask.getHeight());
        Settings.HIDE_RAIL_FOLLOW.save(true);
        Settings.HIDE_RAIL_COMMENTS.save(true);
        Settings.BOTTOM_VIDEO_ACTIONS.save(true);
    }

    @After
    public void tearDown() {
        Settings.BOTTOM_VIDEO_ACTIONS.resetToDefault();
        Settings.HIDE_RAIL_FOLLOW.resetToDefault();
        Settings.HIDE_RAIL_COMMENTS.resetToDefault();
        Settings.SEE_THROUGH_BOTTOM_BAR.resetToDefault();
        Settings.FLOATING_BOTTOM_BAR.resetToDefault();
        pass();
        CollapsibleBar.resetForTests();
        SeeThroughBottomBar.reset();
        SettingsStatus.videoOverlaysEnabled = overlays;
        for (String name : IDS.keySet()) VideoOverlayHider.resolveForTests(name, 0);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.3.3:q7a", 0);
        controller.pause().stop().destroy();
    }

    private static int id(String name) {
        return IDS.get(name);
    }

    private View view(String name) {
        View view = new View(activity);
        view.setId(id(name));
        return view;
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** One pass, as it runs after a layout and before the frame is drawn. */
    private void pass() {
        VideoOverlayHider.applyTo(activity);
    }

    private void settle() {
        for (int i = 0; i < 4; i++) {
            pass();
            idle();
        }
    }

    /** TikTok shows the strip again as each new video settles, and lays the pages out short beside it. */
    private void stripComesBack() {
        strip.setVisibility(View.VISIBLE);
        idle();
        assertEquals("the pages weren't laid out beside the strip", HEIGHT - BAR, now.root.getHeight());
    }

    /** Where {@code view} is drawn in its own page, which is where it's drawn on the screen once that page is the one shown. */
    private static float topInPage(View view, Cell cell) {
        float top = 0f;
        for (View at = view; at != cell.root; at = (View) at.getParent()) top += at.getTop() + at.getTranslationY();
        return top;
    }

    private static float center(View view, Cell cell) {
        float left = view.getWidth() / 2f;
        for (View at = view; at != cell.root; at = (View) at.getParent()) left += at.getLeft() + at.getTranslationX();
        return left;
    }

    private void assertBetweenSearchAndBar(String when, float barTop) {
        for (Cell cell : new Cell[] {now, next}) {
            String which = when + (cell == now ? ", this video" : ", the next video");
            float top = topInPage(cell.row(), cell);
            float end = top + cell.row().getHeight();
            assertTrue(which + ": the buttons end at " + end + ", past the bar's top at " + barTop, end <= barTop);
            assertTrue(which + ": the buttons float " + (barTop - end) + " px over the bar",
                    barTop - end <= 40f);
            float search = topInPage(cell.search, cell) + cell.search.getHeight();
            assertTrue(which + ": the Search row ends at " + search + ", over the buttons at " + top, search <= top);
        }
    }

    /**
     * The room under the pages goes and comes back with TikTok's strip, and the row was placed
     * before the pages got it back, so on every video after the first it sat a bar's height low,
     * on the bar's own icons.
     */
    @Test
    public void theRowHoldsItsPlaceOnEveryVideoUnderASeeThroughBar() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        settle();
        assertEquals("the pages never ran on under the bar", HEIGHT, now.root.getHeight());
        float place = topInPage(now.row(), now);
        for (int video = 1; video <= 3; video++) {
            stripComesBack();
            assertEquals("the row moved with the page on swipe " + video, place, topInPage(now.row(), now), 0f);
            pass();
            assertEquals("the pages didn't get the strip's room back", HEIGHT, now.root.getHeight());
            assertEquals("the row moved on swipe " + video, place, topInPage(now.row(), now), 0f);
            settle();
            assertEquals("the row moved after swipe " + video, place, topInPage(now.row(), now), 0f);
            assertEquals(place, topInPage(next.row(), next), 0f);
        }
        assertBetweenSearchAndBar("see-through bar", HEIGHT - BAR);
    }

    @Test
    public void theRowSitsBetweenTheSearchRowAndASolidBar() {
        settle();
        assertEquals("a solid bar's strip went", HEIGHT - BAR, now.root.getHeight());
        assertBetweenSearchAndBar("solid bar", HEIGHT - BAR);
    }

    @Test
    public void theRowStaysOverTheFloatingPill() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.FLOATING_BOTTOM_BAR.save(true);
        settle();
        int rise = SeeThroughBottomBar.riseOver(bar);
        assertTrue("no pill", rise > 0);
        assertBetweenSearchAndBar("floating pill", HEIGHT - BAR - rise);
        stripComesBack();
        pass();
        assertBetweenSearchAndBar("floating pill, next video", HEIGHT - BAR - rise);
    }

    /** TikTok shows the strip from its own layout of the column, ours included, with the pages still tall. */
    @Test
    public void aStripShownAgainByEveryLayoutLeavesTheRowWhereItWas() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        settle();
        float place = topInPage(now.row(), now);
        ((View) strip.getParent()).addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) ->
                strip.setVisibility(View.VISIBLE));
        for (int video = 1; video <= 3; video++) {
            strip.setVisibility(View.VISIBLE);
            idle();
            pass();
            assertEquals("the row moved on swipe " + video, place, topInPage(now.row(), now), 0f);
            assertEquals("the row moved on swipe " + video, place, topInPage(next.row(), next), 0f);
        }
    }

    /** The time asks for its room from the page's edge, so the bar's room is already in it. */
    @Test
    public void theTimeOverTheBarCountsTheBarOnce() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        settle();
        float bottom = topInPage(now.row(), now) + now.row().getHeight();
        BottomVideoActions.place(mask, bar, 0, BAR + 60);
        assertEquals(bottom - 60, topInPage(now.row(), now) + now.row().getHeight(), 0f);
        BottomVideoActions.place(mask, bar, 0, 0);
        assertEquals(bottom, topInPage(now.row(), now) + now.row().getHeight(), 0f);
    }

    /** A bar faded out keeps its place, so its row does too; one TikTok takes away gives it up. */
    @Test
    public void aBarOutOfSightForNowKeepsTheRowUp() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        settle();
        float place = topInPage(now.row(), now);
        bar.setVisibility(View.INVISIBLE);
        settle();
        assertEquals(place, topInPage(now.row(), now), 0f);
    }

    /** A page being swiped keeps its row where it was: what the bar covers is the page's place, not the finger's. */
    @Test
    public void aPageHalfwayThroughASwipeKeepsItsRow() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        settle();
        float place = topInPage(now.row(), now);
        for (int scroll : new int[] {-60, 300, 1100, HEIGHT}) {
            pager.scrollTo(0, scroll);
            pass();
            idle();
            assertEquals("scrolled " + scroll, place, topInPage(now.row(), now), 0f);
            assertEquals("scrolled " + scroll, place, topInPage(next.row(), next), 0f);
        }
    }

    /**
     * The row's margin changed on each pass between the page with the strip and the page without,
     * and each change asked for a layout of the whole page, the caption and the "reposted" pill in
     * it. Once settled, a pass asks for nothing.
     */
    @Test
    public void aSettledPassAsksForNoLayout() {
        for (boolean seeThrough : new boolean[] {false, true}) {
            Settings.SEE_THROUGH_BOTTOM_BAR.save(seeThrough);
            settle();
            assertFalse("still laying out, see-through " + seeThrough, mask.isLayoutRequested());
            pass();
            assertFalse("a second pass asked for a layout, see-through " + seeThrough, mask.isLayoutRequested());
        }
        for (int video = 1; video <= 3; video++) {
            stripComesBack();
            pass();
            idle();
            int before = now.captionLayouts;
            pass();
            assertFalse("the pass after video " + video + " settled asked for a layout", mask.isLayoutRequested());
            idle();
            assertEquals("the caption was laid out again", before, now.captionLayouts);
        }
    }

    /** Three buttons on a sixth, a half and five sixths of the width, whatever TikTok writes to their slots. */
    @Test
    public void theButtonsLeftSpreadEvenly() {
        settle();
        assertSpread("at first", now.like, now.save, now.share);

        // TikTok sizes the heart's slot to its content again when it binds the like count.
        View slot = (View) now.like.getParent().getParent().getParent();
        assertEquals(id("48.3.3:gl_"), slot.getId());
        slot.getLayoutParams().width = ViewGroup.LayoutParams.WRAP_CONTENT;
        slot.requestLayout();
        idle();
        assertSpread("after TikTok sized the heart's slot", now.like, now.save, now.share);
        settle();
        assertSpread("after the next pass", now.like, now.save, now.share);

        // A video that can't be shared has that slot empty.
        View last = (View) now.share.getParent().getParent().getParent();
        last.setVisibility(View.GONE);
        idle();
        assertSpread("without Share", now.like, now.save);
        last.setVisibility(View.VISIBLE);
        idle();
        assertSpread("with Share back", now.like, now.save, now.share);

        // Or only what's inside its content is gone, with the content itself still there.
        ViewGroup content = (ViewGroup) now.share.getParent().getParent();
        for (int i = 0; i < content.getChildCount(); i++) content.getChildAt(i).setVisibility(View.GONE);
        idle();
        assertSpread("with Share's button gone from its content", now.like, now.save);
    }

    private void assertSpread(String when, View... icons) {
        for (int i = 0; i < icons.length; i++) {
            assertEquals(when + ": button " + (i + 1) + " of " + icons.length,
                    WIDTH * (2 * i + 1) / (2f * icons.length), center(icons[i], now), 1f);
        }
    }
}
