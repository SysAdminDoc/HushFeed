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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.cleardisplay.RememberClearDisplayPatch;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;
import com.ss.android.ugc.aweme.detail.ui.DetailActivity;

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
 * Move video buttons to the bottom (#781), over the main feed as 48.4.2 lays it out: the feed's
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
                "48.4.2:f3x", "48.4.2:qn7", "48.4.2:f43", "48.4.2:e86", "48.4.2:nlb", "48.4.2:h9n", "48.4.2:ki6",
                "48.4.2:ik_", "48.4.2:h38", "48.4.2:kgo", "48.4.2:y_m", "48.4.2:nl0", "48.4.2:rn7",
                "48.4.2:sn9"};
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
        final View search = view("48.4.2:nl0");
        final LinearLayout rail = new LinearLayout(activity);
        final View like;
        final View comments;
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
            caption.setId(id("48.4.2:e86"));
            add(caption, 700, 161, Gravity.START, 90);
            add(search, WIDTH, 90, Gravity.START, 0);
            rail.setId(id("48.4.2:nlb"));
            rail.setOrientation(LinearLayout.VERTICAL);
            // On 48.4.2 the heart's content keeps to the end of its slot and the others' to the
            // start, and in each the icon keeps to the content's end, 6dp in.
            slot("48.4.2:ki6", Gravity.NO_GRAVITY, 160);
            like = slot("48.4.2:ik_", Gravity.END, 160);
            comments = slot("48.4.2:h38", Gravity.NO_GRAVITY, 160);
            save = slot("48.4.2:kgo", Gravity.NO_GRAVITY, 160);
            share = slot("48.4.2:y_m", Gravity.NO_GRAVITY, 130);
            add(rail, 160, 700, Gravity.END, 260);
        }

        /** One button in its slot; the icon it draws is what's returned. */
        private View slot(String name, int side, int width) {
            FrameLayout slot = new FrameLayout(activity);
            slot.setId(id("48.4.2:h9n"));
            LinearLayout content = new LinearLayout(activity);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPaddingRelative(0, 0, 12, 0);
            FrameLayout button = new FrameLayout(activity);
            button.setId(id(name));
            View icon = new ImageView(activity);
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
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", HOME_ID);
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
        strip = view("48.4.2:f3x");
        column.addView(strip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, BAR));
        mask.addView(column);
        LinearLayout tabs = new LinearLayout(activity);
        bar = tabs;
        bar.setId(id("48.4.2:qn7"));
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
        Settings.VIDEO_BUTTONS_PLACE.save("below");
    }

    @After
    public void tearDown() {
        Settings.VIDEO_BUTTONS_PLACE.resetToDefault();
        Settings.HIDE_RAIL_FOLLOW.resetToDefault();
        Settings.HIDE_RAIL_COMMENTS.resetToDefault();
        Settings.SEE_THROUGH_BOTTOM_BAR.resetToDefault();
        Settings.FLOATING_BOTTOM_BAR.resetToDefault();
        pass();
        CollapsibleBar.resetForTests();
        SeeThroughBottomBar.reset();
        SettingsStatus.videoOverlaysEnabled = overlays;
        for (String name : IDS.keySet()) VideoOverlayHider.resolveForTests(name, 0);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", 0);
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
        assertEquals(id("48.4.2:h9n"), slot.getId());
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

    private View slotOf(View icon) {
        return (View) icon.getParent().getParent().getParent();
    }

    /** On a phone the column is as wide as the screen, so its own width can't place it. */
    private void widen(Cell cell) {
        cell.rail.setGravity(Gravity.END);
        for (int i = 0; i < cell.rail.getChildCount(); i++) {
            cell.rail.getChildAt(i).setLayoutParams(new LinearLayout.LayoutParams(160, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        FrameLayout music = new FrameLayout(activity);
        music.setId(id("48.4.2:rn7"));
        music.addView(new View(activity), new FrameLayout.LayoutParams(190, 60, Gravity.END));
        cell.rail.addView(music, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 60));
        FrameLayout.LayoutParams at = (FrameLayout.LayoutParams) cell.rail.getLayoutParams();
        at.width = ViewGroup.LayoutParams.MATCH_PARENT;
        cell.rail.setLayoutParams(at);
        idle();
    }

    /** Where {@code icon} is drawn across its page, left end and right end. */
    private float[] across(View icon) {
        float[] ends = {0, 0, icon.getWidth(), 0};
        for (View v = icon; v != now.root; v = (View) v.getParent()) {
            v.getMatrix().mapPoints(ends);
            ends[0] += v.getLeft();
            ends[2] += v.getLeft();
        }
        return new float[] {ends[0], ends[2]};
    }

    @Test
    public void aColumnAsWideAsTheScreenStillGoesAcross() {
        widen(now);
        widen(next);
        Settings.VIDEO_BUTTONS_PLACE.save("right");
        settle();
        assertEquals("the column isn't the width it has on a phone", WIDTH, now.rail.getWidth());
        float[] own = across(now.save);
        View caption = now.layer.findViewById(id("48.4.2:e86"));
        Settings.VIDEO_BUTTONS_PLACE.save("right");
        settle();
        assertTrue("the buttons left the right edge", across(now.save)[0] >= WIDTH - (WIDTH - own[0]) - 1);
        assertEquals(ICON, across(now.save)[1] - across(now.save)[0], 0.5f);
        assertEquals(0f, caption.getTranslationX(), 0f);
        Settings.VIDEO_BUTTONS_PLACE.save("left");
        settle();
        float[] at = across(now.save);
        assertTrue("the buttons are at " + at[0], at[0] >= 0 && at[1] <= 160);
        assertTrue("the caption is under the buttons", caption.getTranslationX() >= at[1] - 1);
        assertTrue("the caption went " + caption.getTranslationX(), caption.getTranslationX() <= 180);
    }

    /**
     * Right column position (#784) moves the buttons on the right. Set before the buttons go
     * left, its offset on the column kept the side move from writing its own, so they stayed put.
     */
    @Test
    public void theLeftOfTheVideoTakesOverFromRightColumnPosition() {
        try {
            Settings.VIDEO_BUTTONS_PLACE.save("right");
            Settings.FEED_BUTTON_SHIFT.save("-24");
            settle();
            assertEquals(dp(-24), now.rail.getTranslationX(), 0f);
            Settings.VIDEO_BUTTONS_PLACE.save("left");
            settle();
            float[] at = across(now.save);
            assertTrue("the buttons are at " + at[0], at[0] >= 0 && at[1] <= 160);
            Settings.VIDEO_BUTTONS_PLACE.save("right");
            settle();
            assertEquals("back on the right, the position applies again", dp(-24), now.rail.getTranslationX(), 0f);
        } finally {
            Settings.FEED_BUTTON_SHIFT.resetToDefault();
        }
    }

    /** A strip as wide as the video, an ad's or a long music line, isn't pushed off the screen. */
    @Test
    public void theLeftOfTheVideoKeepsAWideStripOnTheScreen() {
        Settings.VIDEO_BUTTONS_PLACE.save("left");
        FrameLayout wide = new FrameLayout(activity);
        wide.addView(new View(activity), new FrameLayout.LayoutParams(WIDTH - 40, 60, Gravity.START));
        now.layer.addView(wide, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 60, Gravity.BOTTOM));
        idle();
        settle();
        assertEquals(40f, wide.getTranslationX(), 0.5f);
        assertEquals(160f, now.layer.findViewById(id("48.4.2:e86")).getTranslationX(), 0.5f);
    }

    /** The row isn't in TikTok's column, so the fade and the invisible controls missed it. */
    @Test
    public void theRowFadesWithTheControls() {
        settle();
        try {
            Settings.FADE_CONTROLS_OPACITY.save(40);
            settle();
            assertEquals(0.4f, now.row().getAlpha(), 0.01f);
            Settings.FADE_CONTROLS_OPACITY.save(0);
            settle();
            assertEquals(View.INVISIBLE, now.row().getVisibility());
        } finally {
            Settings.FADE_CONTROLS_OPACITY.save(100);
        }
        settle();
        assertEquals(1f, now.row().getAlpha(), 0f);
        assertEquals(View.VISIBLE, now.row().getVisibility());
    }

    /** Clear display and Fade the controls out both reach the row, which isn't in TikTok's column. */
    @Test
    public void clearDisplayTakesTheRowAwayAndGivesItBack() {
        settle();
        View row = now.row();
        assertTrue("the fade before the clear leaves the row", VideoOverlayHider.clearFadeTargets(activity).contains(row));
        assertFalse("the fade takes the page below's row", VideoOverlayHider.clearFadeTargets(activity).contains(next.root.getChildAt(1)));
        try {
            clear(true);
            settle();
            assertEquals("the row stayed in Clear display", View.INVISIBLE, row.getVisibility());
            assertEquals("the row moved", row, now.row());
            clear(false);
            settle();
            assertEquals("the row didn't come back", View.VISIBLE, row.getVisibility());

            // A fade of 0 has the row away already, and Clear display ending doesn't bring it back.
            Settings.FADE_CONTROLS_OPACITY.save(0);
            settle();
            clear(true);
            settle();
            clear(false);
            settle();
            assertEquals(View.INVISIBLE, row.getVisibility());
            Settings.FADE_CONTROLS_OPACITY.save(100);
            settle();
            assertEquals(View.VISIBLE, row.getVisibility());
        } finally {
            Settings.FADE_CONTROLS_OPACITY.save(100);
            clear(false);
        }
    }

    private static void clear(boolean on) {
        RememberClearDisplayPatch.rememberClearDisplayEvent(new VideoOverlayHiderTest.ClearEvent(on, on ? 0 : 2));
        assertEquals("the fixture's Clear display", on, RememberClearDisplayPatch.isClearDisplayNow());
    }

    /** Adds TikTok's count: 16dp of padding below, and a margin that takes it up into the icon's box. */
    private TextView count(View icon, int iconDp, float marginDp) {
        LinearLayout content = (LinearLayout) icon.getParent().getParent();
        View box = (View) icon.getParent();
        icon.setLayoutParams(new FrameLayout.LayoutParams(dp(iconDp), dp(iconDp)));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(dp(50), dp(iconDp));
        at.gravity = Gravity.END;
        box.setLayoutParams(at);
        content.removeViewAt(1);
        RelativeLayout under = new RelativeLayout(activity);
        TextView text = new TextView(activity);
        text.setText("1234");
        text.setTextSize(13);
        text.setMaxLines(1);
        text.setPadding(0, 0, 0, dp(16));
        RelativeLayout.LayoutParams place = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        place.topMargin = Math.round(marginDp * activity.getResources().getDisplayMetrics().density);
        under.addView(text, place);
        content.addView(under, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return text;
    }

    private int dp(int dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }

    /** TikTok's counts have 16dp of padding under them, which a slot of the row's height would clip. */
    @Test
    public void everyCountIsWholeInTheRow() {
        TextView[] counts = {count(now.like, 50, -6.4f), count(now.save, 50, -3.4f), count(now.share, 40, -1.4f)};
        settle();
        for (int i = 0; i < counts.length; i++) {
            TextView text = counts[i];
            String which = "count " + (i + 1);
            int room = text.getHeight() - text.getPaddingBottom();
            assertTrue(which + " has " + room + " px for " + text.getLayout().getHeight(),
                    room >= text.getLayout().getHeight());
            float foot = drawnDown(text, room);
            assertTrue(which + " ends at " + foot + " in a row of " + now.row().getHeight(),
                    foot <= now.row().getHeight() + 0.5f);
        }
        float line = drawnDown(now.like, now.like.getHeight() / 2f);
        assertEquals(line, drawnDown(now.save, now.save.getHeight() / 2f), 1.5f);
        assertEquals("Share stands higher", line, drawnDown(now.share, now.share.getHeight() / 2f), 1.5f);
    }

    /** Like and Favorites laid out at a larger screen scale than the one in use still line up with the other two. */
    @Test
    public void iconsOverTheUsualSizeStayInLine() {
        Settings.HIDE_RAIL_COMMENTS.save(false);
        count(now.like, 53, -6.4f);
        count(now.comments, 42, -0.9f);
        count(now.save, 53, -3.4f);
        count(now.share, 42, -1.4f);
        View[] icons = {now.like, now.comments, now.save, now.share};
        settle();
        float line = drawnDown(now.like, now.like.getHeight() / 2f);
        for (int i = 0; i < icons.length; i++) {
            assertEquals("button " + (i + 1), line,
                    drawnDown(icons[i], icons[i].getHeight() / 2f), 1.5f);
        }
    }

    /** Where {@code y} in {@code view} is drawn in the row. */
    private float drawnDown(View view, float y) {
        float[] at = {0f, y};
        for (View v = view; v != now.row(); v = (View) v.getParent()) {
            v.getMatrix().mapPoints(at);
            at[1] += v.getTop();
        }
        return at[1];
    }

    /** Every count stays in the row at a larger font size too. */
    @Test
    public void aLargerFontMakesRoomForTheCounts() {
        settle();
        int before = now.row().getHeight();
        activity.getResources().getConfiguration().fontScale = 1.5f;
        try {
            Settings.VIDEO_BUTTONS_PLACE.save("right");
            settle();
            Settings.VIDEO_BUTTONS_PLACE.save("below");
            settle();
            assertEquals(before + 18, now.row().getHeight());
        } finally {
            activity.getResources().getConfiguration().fontScale = 1f;
        }
    }

    /** TikTok clears its column under the comments, and a glass sheet showed the row through it (#784). */
    @Test
    public void theRowGoesWhileTheCommentsAreOpen() {
        settle();
        assertEquals(View.VISIBLE, now.row().getVisibility());
        View sheet = new View(activity), title = new View(activity);
        sheet.setId(0x7f0a1001);
        title.setId(0x7f0a1002);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:rvm", sheet.getId());
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:yl4", title.getId());
        mask.addView(sheet, new FrameLayout.LayoutParams(WIDTH, HEIGHT / 2));
        mask.addView(title, new FrameLayout.LayoutParams(WIDTH, 40));
        settle();
        assertEquals("the row showed through the comments", View.INVISIBLE, now.row().getVisibility());
        sheet.setVisibility(View.GONE);
        settle();
        assertEquals("the row didn't come back", View.VISIBLE, now.row().getVisibility());
    }

    /** The whole column goes across, and the caption into the room it had. */
    @Test
    public void theLeftOfTheVideoSwapsTheColumnAndTheCaption() {
        settle();
        Settings.VIDEO_BUTTONS_PLACE.save("left");
        View caption = now.layer.findViewById(id("48.4.2:e86"));
        settle();
        assertEquals("the buttons left TikTok's column", now.rail, slotOf(now.like).getParent());
        float[] box = {0, 0, now.rail.getWidth(), now.rail.getHeight()};
        now.rail.getMatrix().mapPoints(box);
        // The buttons keep the 6dp TikTok leaves between them and the edge, on this side now.
        assertEquals("not at the left edge", 12, box[0] + now.rail.getLeft(), 0.5f);
        assertEquals(160, across(now.like)[1], 0.5f);
        assertEquals("the caption is under the buttons", 160, caption.getTranslationX(), 0.5f);
        assertTrue("the caption runs off the screen", caption.getRight() + caption.getTranslationX() <= WIDTH);
        pass();
        assertFalse("a settled pass asked for a layout", mask.isLayoutRequested());
        Settings.VIDEO_BUTTONS_PLACE.save("right");
        settle();
        box = new float[] {0, 0, now.rail.getWidth(), now.rail.getHeight()};
        now.rail.getMatrix().mapPoints(box);
        assertEquals("the column left the right edge", WIDTH, box[2] + now.rail.getLeft(), 0.5f);
        assertEquals(0f, caption.getTranslationX(), 0f);
        assertTrue("the column isn't as TikTok drew it", now.rail.getMatrix().isIdentity());
        assertFalse(VideoButtonSide.holdsAny());
    }

    /**
     * Hidden (#851) takes TikTok's whole column off the main feed and puts no row in its place. A
     * video opened from search plays in a page over the main feed, and one opened from a profile in
     * the detail pager: both keep their buttons, which is how Hidden differs from Hide the right
     * column.
     */
    @Test
    public void hiddenTakesTheButtonsOffTheMainFeedOnly() {
        settle();
        Settings.VIDEO_BUTTONS_PLACE.save("hidden");
        settle();
        assertFalse("a row stayed", BottomVideoActions.active());
        assertEquals("this video kept its column", View.GONE, now.rail.getVisibility());
        assertEquals("the next video kept its column", View.GONE, next.rail.getVisibility());
        assertEquals("a button left TikTok's column", now.rail, slotOf(now.like).getParent());

        Cell opened = new Cell();
        mask.addView(opened.root, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        Object page = new Object();
        FeedVisibility.onDetailView(page, opened.root);
        FeedVisibility.onDetailResume(page);
        try {
            settle();
            assertEquals("the video opened from search lost its buttons", View.VISIBLE, opened.rail.getVisibility());
            assertEquals("a button left the opened video's column", opened.rail, slotOf(opened.like).getParent());
            assertFalse("the opened video got a row", BottomVideoActions.active());
        } finally {
            FeedVisibility.onDetailDestroyed(page);
            mask.removeView(opened.root);
        }
        settle();
        assertEquals("back on the feed its column came back", View.GONE, now.rail.getVisibility());

        Activity feed = activity;
        try (ActivityController<DetailActivity> detail = Robolectric.buildActivity(DetailActivity.class).setup().visible()) {
            activity = detail.get();
            Cell fromProfile = new Cell();
            activity.setContentView(fromProfile.root, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
            idle();
            for (int i = 0; i < 4; i++) {
                VideoOverlayHider.applyTo(activity);
                idle();
            }
            assertEquals("the video opened from a profile lost its buttons", View.VISIBLE, fromProfile.rail.getVisibility());
        } finally {
            activity = feed;
        }

        Settings.VIDEO_BUTTONS_PLACE.save("right");
        settle();
        assertEquals(View.VISIBLE, now.rail.getVisibility());
    }

    /** #784: Left and Below stopped at the main feed, so an opened video had its buttons somewhere else. */
    @Test
    public void anOpenedVideoMovesItsButtonsWithTheirSwitch() {
        Activity feed = activity;
        Settings.VIDEO_BUTTONS_PLACE.save("below");
        try (ActivityController<DetailActivity> detail = Robolectric.buildActivity(DetailActivity.class).setup().visible()) {
            activity = detail.get();
            Cell opened = new Cell();
            FrameLayout page = new FrameLayout(activity);
            FrameLayout pages = new FrameLayout(activity);
            pages.addView(opened.root, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
            page.addView(pages, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
            // The comment bar lies over the end of a video that goes on under it.
            View comments = view("48.4.2:sn9");
            FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(WIDTH, 120);
            place.topMargin = HEIGHT - 120;
            page.addView(comments, place);
            activity.setContentView(page, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
            idle();
            settle();
            assertEquals("the buttons moved with the switch off", opened.rail, slotOf(opened.like).getParent());

            Settings.VIDEO_BUTTONS_ON_OPENED.save(true);
            settle();
            assertTrue("the buttons stayed in the column", BottomVideoActions.holds(opened.like));
            float end = topInPage(opened.row(), opened) + opened.row().getHeight();
            assertTrue("the buttons end at " + end + ", under the comment bar", end <= HEIGHT - 120);

            Settings.VIDEO_BUTTONS_ON_OPENED.save(false);
            settle();
            assertEquals("the buttons didn't go back", opened.rail, slotOf(opened.like).getParent());
        } finally {
            Settings.VIDEO_BUTTONS_ON_OPENED.resetToDefault();
            activity = feed;
        }
    }

    private void assertSpread(String when, View... icons) {
        for (int i = 0; i < icons.length; i++) {
            assertEquals(when + ": button " + (i + 1) + " of " + icons.length,
                    WIDTH * (2 * i + 1) / (2f * icons.length), center(icons[i], now), 1f);
        }
    }
}
