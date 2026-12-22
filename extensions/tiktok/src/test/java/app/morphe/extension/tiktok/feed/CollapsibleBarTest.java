/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Color;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.cleardisplay.RememberClearDisplayPatch;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;
import app.morphe.extension.tiktok.wellbeing.SessionLockOverlay;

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
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Collapse the bottom bar (#766), over the main feed as the S22 lays it out on 48.3.3: a frame
 * 2181 px tall holding the feed's column, whose last 138 px are the strip kept for the bar, then
 * the bar and the progress line over it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w560dp-h1200dp-xhdpi")
public class CollapsibleBarTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int WIDTH = 1080, HEIGHT = 2181, BAR = 138;
    private static final Map<String, Integer> IDS = new LinkedHashMap<>();
    static {
        String[] names = {"view_rootview", "widget_container", "viewpager_container", "video_seek_bar",
                "48.3.3:ee8", "48.3.3:q7i", "48.3.3:eed", "48.3.3:dis", "48.3.3:n1g", "48.3.3:gl_", "48.3.3:hxa",
                "48.3.3:gev", "48.3.3:xxq", "videomusiccoverblock", "48.3.3:n15"};
        for (int i = 0; i < names.length; i++) IDS.put(names[i], 0x7f0a7660 + i);
    }
    private static final int HOME_ID = 0x7f0a7680;

    private boolean overlays;
    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout mask;
    private VerticalViewPager pager;
    private View strip;
    private Cell cell;
    private LinearLayout bar;
    private View home;
    private View seekRow;

    /** One video's page: its widget layer with the caption, the rail and the music disc. */
    private final class Cell {
        final FrameLayout root = new FrameLayout(activity);
        final FrameLayout layer = new FrameLayout(activity);
        final View caption = view("48.3.3:dis");
        final LinearLayout rail = new LinearLayout(activity);
        final View share;
        final View disc = view("videomusiccoverblock");

        /** {@code keptUp} is how far TikTok itself holds everything up from the cell's bottom. */
        Cell(int keptUp) {
            root.setId(id("view_rootview"));
            layer.setId(id("widget_container"));
            root.addView(layer);
            add(caption, 700, 161, Gravity.START, keptUp);
            rail.setId(id("48.3.3:n1g"));
            rail.setOrientation(LinearLayout.VERTICAL);
            button("48.3.3:hxa");
            button("48.3.3:gev");
            share = button("48.3.3:xxq");
            add(rail, 160, 480, Gravity.END, keptUp + 150);
            add(disc, 160, 130, Gravity.END, keptUp + 20);
        }

        private View button(String name) {
            FrameLayout slot = new FrameLayout(activity);
            slot.setId(id("48.3.3:gl_"));
            View button = view(name);
            slot.addView(button);
            rail.addView(slot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 160));
            return button;
        }

        void add(View view, int width, int height, int side, int up) {
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(width, height, Gravity.BOTTOM | side);
            at.bottomMargin = up;
            layer.addView(view, at);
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
        open(BAR, 0);
    }

    @After
    public void tearDown() {
        CollapsibleBar.resetForTests();
        ShadowChoreographer.setPaused(false);
        animations(1f);
        PausedProcess.set(false);
        RememberClearDisplayPatch.rememberClearDisplayEvent(new VideoOverlayHiderTest.ClearEvent(false, 2));
        Settings.COLLAPSE_BOTTOM_BAR.resetToDefault();
        Settings.BOTTOM_BAR_COLLAPSED.resetToDefault();
        Settings.SEE_THROUGH_BOTTOM_BAR.resetToDefault();
        Settings.FLOATING_BOTTOM_BAR.resetToDefault();
        Settings.BOTTOM_VIDEO_ACTIONS.resetToDefault();
        Settings.FEED_LOCK.resetToDefault();
        SettingsStatus.videoOverlaysEnabled = overlays;
        for (String name : IDS.keySet()) VideoOverlayHider.resolveForTests(name, 0);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.3.3:q7a", 0);
        SeeThroughBottomBar.reset();
        controller.pause().stop().destroy();
    }

    /** For You with {@code stripHeight} px kept for the bar, or Following, which keeps none and has its cells do it. */
    private void open(int stripHeight, int keptUp) {
        if (controller != null) controller.pause().stop().destroy();
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = controller.get();
        Utils.setContext(activity);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.3.3:q7a", HOME_ID);
        mask = new FrameLayout(activity);
        FrameLayout content = new FrameLayout(activity);
        LinearLayout column = new LinearLayout(activity);
        column.setId(id("viewpager_container"));
        column.setOrientation(LinearLayout.VERTICAL);
        pager = new VerticalViewPager(activity);
        cell = new Cell(keptUp);
        pager.addView(cell.root);
        column.addView(pager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        strip = view("48.3.3:ee8");
        column.addView(strip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, stripHeight));
        content.addView(column);
        mask.addView(content);
        mask.addView(view("48.3.3:eed"), bottom(1, BAR));
        bar = new LinearLayout(activity);
        bar.setId(id("48.3.3:q7i"));
        bar.setBackgroundColor(Color.BLACK);
        for (int i = 0; i < 5; i++) {
            View tab = new View(activity);
            tab.setClickable(true);
            if (i == 0) {
                home = tab;
                home.setId(HOME_ID);
                home.setSelected(true);
            }
            bar.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        mask.addView(bar, bottom(BAR, 0));
        seekRow = view("video_seek_bar");
        mask.addView(seekRow, bottom(79, 101));
        activity.setContentView(mask, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        idle();
        assertEquals("the window never laid out", HEIGHT, mask.getHeight());
        assertEquals(WIDTH, bar.getWidth());
    }

    private static FrameLayout.LayoutParams bottom(int height, int up) {
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM);
        at.bottomMargin = up;
        return at;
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

    private static void idleFor(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    /** The next {@code ms} of a slide, a frame at a time. */
    private static void frames(int ms) {
        ShadowChoreographer.setPaused(true);
        for (int at = 0; at < ms; at += 5) idleFor(5);
    }

    private static void animations(float scale) {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    /** The pass runs on each layout in the app; here by hand, until what it asked for is laid out. */
    private void settle() {
        for (int i = 0; i < 3; i++) {
            VideoOverlayHider.applyTo(activity);
            idle();
        }
    }

    private void turnOn() {
        Settings.COLLAPSE_BOTTOM_BAR.save(true);
        settle();
    }

    private View arrow() {
        View arrow = CollapsibleBar.arrowForTests();
        assertNotNull("no arrow", arrow);
        return arrow;
    }

    /** A tap the way the system delivers it, and the slide it starts. */
    private void tapArrow() {
        press(arrow());
        idleFor(400);
        settle();
    }

    private void press(View target) {
        float x = left(target) + target.getWidth() / 2f;
        float y = top(target) + target.getHeight() / 2f;
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(now, now + action * 40L, action, x, y, 0);
            mask.dispatchTouchEvent(event);
            event.recycle();
        }
        idle();
    }

    /** Where {@code view} is drawn in the feed's frame. */
    private float top(View view) {
        float top = 0f;
        for (View at = view; at != mask; at = (View) at.getParent()) top += at.getTop() + at.getTranslationY();
        return top;
    }

    private float left(View view) {
        float left = 0f;
        for (View at = view; at != mask; at = (View) at.getParent()) left += at.getLeft() + at.getTranslationX();
        return left;
    }

    private float end(View view) {
        return top(view) + view.getHeight();
    }

    private int px(int dp) {
        return SettingsUi.dp(activity, dp);
    }

    /** Everything about the page the bar's slide could leave changed, the arrow itself apart. */
    private String page() {
        StringBuilder out = new StringBuilder();
        describe(mask, out);
        return out.toString();
    }

    private void describe(View view, StringBuilder out) {
        if (view == CollapsibleBar.arrowForTests()) return;
        out.append(view.getClass().getSimpleName()).append(' ').append(Integer.toHexString(view.getId()))
                .append(" at ").append(view.getLeft()).append(',').append(view.getTop())
                .append(" size ").append(view.getWidth()).append('x').append(view.getHeight())
                .append(" moved ").append(view.getTranslationX()).append(',').append(view.getTranslationY())
                .append(" alpha ").append(view.getAlpha()).append(" shown ").append(view.getVisibility())
                .append(" padded ").append(view.getPaddingStart()).append(',').append(view.getPaddingEnd()).append('\n');
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) describe(group.getChildAt(i), out);
        }
    }

    private void assertAway() {
        assertTrue("the bar is still on screen", top(bar) >= HEIGHT);
        assertEquals("the bar still shows", 0f, bar.getAlpha(), 0f);
        assertEquals("TikTok was told the bar is hidden", View.VISIBLE, bar.getVisibility());
    }

    private void assertUp() {
        assertEquals("the bar isn't in its place", HEIGHT - BAR, top(bar), 0f);
        assertEquals("the bar is faded", 1f, bar.getAlpha(), 0f);
    }

    /**
     * A square video's place over the bar is the middle of the room above it, and with the bar away
     * the middle of the whole page. It gets from one to the other with the bar, whether the page
     * already ran on under a see-through bar or grew as the bar went (#771).
     */
    /** TikTok hangs the button again on each layout. */
    private void hang(FullScreenPill pill, View video) {
        for (int i = 0; i < 2; i++) {
            pill.place(video, FeedCellTree.BLANK);
            settle();
        }
    }

    @Test
    public void aShortPictureComesDownWithTheBar() {
        VideoOverlayHider.resolveForTests("player_view", 0x7f0a7690);
        VideoOverlayHider.resolveForTests("48.3.3:fkz", FeedCellTree.TOP_ID);
        VideoOverlayHider.resolveForTests("48.3.3:fkj", FeedCellTree.BOTTOM_ID);
        try {
            for (boolean seeThrough : new boolean[] {true, false}) {
                CollapsibleBar.resetForTests();
                Settings.BOTTOM_BAR_COLLAPSED.save(false);
                open(BAR, 0);
                FrameLayout player = new FrameLayout(activity);
                player.setId(0x7f0a7690);
                android.view.SurfaceView video = new android.view.SurfaceView(activity);
                player.addView(video, new FrameLayout.LayoutParams(WIDTH, WIDTH, Gravity.CENTER));
                LinearLayout column = FeedCellTree.videoColumn(activity, player);
                cell.root.addView(column, 0);
                FullScreenPill pill = new FullScreenPill(activity, cell.layer, id("48.3.3:dis"), 161, 0);
                Settings.SEE_THROUGH_BOTTOM_BAR.save(seeThrough);
                turnOn();
                float up = (HEIGHT - BAR - WIDTH) / 2f;
                hang(pill, video);
                assertEquals("the full screen button isn't under it", up + WIDTH + pill.gap, top(pill.pill), 1f);
                assertEquals("see-through " + seeThrough, up, top(video), 1f);

                ShadowChoreographer.setPaused(true);
                press(arrow());
                float last = top(video);
                assertEquals("it jumped as the bar set off", up, last, 6f);
                int moves = 0;
                for (int at = 0; at < 400; at += 20) {
                    frames(20);
                    VideoOverlayHider.applyTo(activity);
                    idle();
                    float now = top(video);
                    assertTrue("it went back up", now >= last - 1f);
                    assertTrue("it jumped from " + last + " to " + now, now - last <= 30f);
                    if (now > last) moves++;
                    last = now;
                }
                ShadowChoreographer.setPaused(false);
                idleFor(400);
                settle();
                assertTrue("it didn't move with the bar", moves > 2);
                assertAway();
                assertEquals("not in the middle of the page", (HEIGHT - WIDTH) / 2f, top(video), 1f);
                hang(pill, video);
                assertEquals("the full screen button didn't come along", top(video) + WIDTH + pill.gap, top(pill.pill), 1f);

                tapArrow();
                assertUp();
                assertEquals("not back over the bar", up, top(video), 1f);
                Settings.COLLAPSE_BOTTOM_BAR.save(false);
                Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
                settle();
                assertEquals("the video's column was left padded", 0, column.getPaddingBottom());
                assertEquals("a blank was left hidden", View.INVISIBLE, column.getChildAt(2).getVisibility());
            }
        } finally {
            for (String name : new String[] {"player_view", "48.3.3:fkz", "48.3.3:fkj"}) {
                VideoOverlayHider.resolveForTests(name, 0);
            }
        }
    }

    @Test
    public void offLeavesEverythingAlone() {
        String before = page();
        Settings.BOTTOM_BAR_COLLAPSED.save(true);
        settle();
        assertNull("an arrow with the switch off", CollapsibleBar.arrowForTests());
        assertEquals(before, page());

        turnOn();
        assertAway();
        Settings.COLLAPSE_BOTTOM_BAR.save(false);
        settle();
        assertNull("the arrow outlived the switch", CollapsibleBar.arrowForTests());
        assertEquals("the switch going off didn't put the page back", before, page());
        assertFalse("a pass still comes by for nothing", CollapsibleBar.holdsAny());
    }

    @Test
    public void aTapPutsTheBarAwayAndTheNextOneBringsEverythingBack() {
        turnOn();
        assertUp();
        String before = page();
        float captionGap = HEIGHT - BAR - end(cell.caption);

        tapArrow();
        assertAway();
        assertTrue("the choice wasn't kept", Settings.BOTTOM_BAR_COLLAPSED.get());
        assertEquals("the video didn't get the bar's height", HEIGHT, cell.root.getHeight());
        float line = top(seekRow) + seekRow.getHeight() / 2f;
        assertTrue("the progress line isn't at the lower edge: " + line, line < HEIGHT && line > HEIGHT - px(12));
        assertEquals("the caption doesn't end on the line as it did over the bar",
                HEIGHT - px(CollapsibleBar.CLEAR_DP) - captionGap, end(cell.caption), 1f);
        View arrow = arrow();
        assertEquals("the arrow isn't in the corner", HEIGHT, end(arrow), 0f);
        assertEquals(WIDTH, left(arrow) + arrow.getWidth(), 0f);
        assertTrue("the disc is under the arrow", end(cell.disc) <= top(arrow));
        assertTrue("the disc didn't come down", end(cell.disc) > HEIGHT - BAR);
        assertTrue("Share ran into the disc", end(cell.share) <= top(cell.disc));

        tapArrow();
        assertFalse(Settings.BOTTOM_BAR_COLLAPSED.get());
        assertEquals("the page isn't as it was", before, page());
    }

    @Test
    public void theBarSlidesUnlessThePhoneHasAnimationsOff() {
        turnOn();
        ShadowChoreographer.setPaused(true);
        press(arrow());
        frames(60);
        float moved = bar.getTranslationY();
        assertTrue("no slide: " + moved, moved > 0f && moved < BAR);
        assertTrue("the video waited for the slide to end", strip.getVisibility() == View.GONE);
        frames(400);
        ShadowChoreographer.setPaused(false);
        settle();
        assertAway();
        tapArrow();
        assertUp();

        animations(0f);
        press(arrow());
        assertAway();
    }

    @Test
    public void aSecondTapHalfWayTurnsTheSlideAround() {
        turnOn();
        String before = page();
        ShadowChoreographer.setPaused(true);
        press(arrow());
        frames(60);
        float moved = bar.getTranslationY();
        assertTrue("no slide: " + moved, moved > 0f && moved < BAR);
        press(arrow());
        frames(40);
        assertTrue("the bar jumped", bar.getTranslationY() > 0f && bar.getTranslationY() < moved);
        frames(400);
        ShadowChoreographer.setPaused(false);
        settle();
        assertEquals(before, page());
    }

    @Test
    public void theArrowTellsWhatATapDoesAndStaysOffProfile() {
        turnOn();
        View arrow = arrow();
        assertEquals("Hide the bottom bar", arrow.getContentDescription().toString());
        assertTrue(arrow.isClickable());
        assertFalse("a hold does something", arrow.isLongClickable());
        assertTrue("too small to tap", arrow.getWidth() >= px(40) && arrow.getHeight() >= px(40));
        View profile = bar.getChildAt(4);
        assertTrue("the arrow lies over Profile", left(profile) + profile.getWidth() <= left(arrow));
        assertEquals("the arrow isn't level with the tabs", top(bar) + BAR / 2f,
                top(arrow) + arrow.getHeight() / 2f, 1f);

        tapArrow();
        assertEquals("Show the bottom bar", arrow.getContentDescription().toString());
    }

    @Test
    public void theBarStaysAwayInANewWindow() {
        turnOn();
        tapArrow();
        open(BAR, 0);
        VideoOverlayHider.applyTo(activity);
        assertAway();
        settle();
        assertEquals(HEIGHT, end(arrow()), 0f);
        tapArrow();
        assertUp();
    }

    @Test
    public void otherPagesHaveTheBarAndTheFeedRemembers() {
        turnOn();
        tapArrow();
        // Inbox, Profile or Shop: another tab is picked.
        home.setSelected(false);
        VideoOverlayHider.applyTo(activity);
        assertUp();
        assertEquals("an arrow on a page it does nothing for", View.GONE, arrow().getVisibility());
        assertTrue("the page forgot the choice", Settings.BOTTOM_BAR_COLLAPSED.get());
        home.setSelected(true);
        settle();
        assertAway();
        assertEquals(View.VISIBLE, arrow().getVisibility());

        // A page of Home's with no videos, such as Community's grid.
        pager.setVisibility(View.GONE);
        VideoOverlayHider.applyTo(activity);
        assertUp();
        pager.setVisibility(View.VISIBLE);
        settle();
        assertAway();
    }

    @Test
    public void theFeedStillCountsAsTheFeed() {
        turnOn();
        ViewGroup content = activity.findViewById(android.R.id.content);
        int kept = SessionLockOverlay.navigationHeight(activity, content);
        assertTrue(FeedVisibility.isOnFeed(activity));
        tapArrow();
        assertTrue("with the bar away the feed read as covered", FeedVisibility.isOnFeed(activity));
        assertEquals("a panel over the feed would cover the arrow", kept,
                SessionLockOverlay.navigationHeight(activity, content));
    }

    @Test
    public void aLockedFeedHasTheBar() {
        boolean blocking = SettingsStatus.blockAuthorEnabled;
        SettingsStatus.blockAuthorEnabled = true;
        try {
            turnOn();
            tapArrow();
            Settings.FEED_LOCK.save(true);
            VideoOverlayHider.applyTo(activity);
            assertUp();
            Settings.FEED_LOCK.save(false);
            settle();
            assertAway();
        } finally {
            SettingsStatus.blockAuthorEnabled = blocking;
        }
    }

    @Test
    public void theNextVideoArrivesLowered() {
        turnOn();
        tapArrow();
        Cell next = new Cell(0);
        pager.addView(next.root);
        settle();
        assertEquals("the next video's caption isn't where this one's is",
                end(cell.caption), end(next.caption), 0f);
        assertEquals("the next video's caption stayed up",
                HEIGHT - px(CollapsibleBar.CLEAR_DP), end(next.caption), 1f);
        assertEquals(end(cell.disc), end(next.disc), 0f);

        tapArrow();
        assertEquals(0f, next.layer.getTranslationY(), 0f);
        assertEquals("the next video's caption is under the bar", HEIGHT - BAR, end(next.caption), 0f);
        Cell bound = new Cell(0);
        pager.addView(bound.root);
        settle();
        assertEquals(HEIGHT - BAR, end(bound.caption), 0f);
    }

    /** Following's pager runs the frame's whole height and its cells keep the bar's room themselves. */
    @Test
    public void aFollowingVideoComesDownByTheRoomItsCellKept() {
        open(0, BAR);
        turnOn();
        String before = page();
        assertEquals(HEIGHT - BAR, end(cell.caption), 0f);
        tapArrow();
        assertEquals(HEIGHT - px(CollapsibleBar.CLEAR_DP), end(cell.caption), 1f);
        assertTrue("the disc is under the arrow", end(cell.disc) <= top(arrow()));
        tapArrow();
        assertEquals(before, page());
    }

    @Test
    public void aSearchStripEndsShortOfTheArrow() {
        View search = view("48.3.3:n15");
        cell.add(search, ViewGroup.LayoutParams.MATCH_PARENT, 90, Gravity.START, 0);
        search.setPaddingRelative(8, 0, 12, 0);
        turnOn();
        tapArrow();
        assertEquals(12 + px(CollapsibleBar.SIZE_DP), search.getPaddingEnd());
        tapArrow();
        assertEquals("TikTok's own padding is gone", 12, search.getPaddingEnd());
        assertEquals(8, search.getPaddingStart());
    }

    @Test
    public void aRowOfButtonsGoesToTheBottomClearOfTheArrow() {
        Settings.BOTTOM_VIDEO_ACTIONS.save(true);
        turnOn();
        View row = (View) cell.share.getParent().getParent();
        assertTrue("the buttons never moved", row instanceof BottomVideoActions);
        assertTrue("the buttons are under the bar", end(row) <= HEIGHT - BAR);
        String before = page();

        tapArrow();
        assertTrue("the buttons stayed where the bar was", end(row) > HEIGHT - BAR);
        assertTrue("the buttons ran off the screen", end(row) <= HEIGHT);
        assertTrue("the last button lies under the arrow", left(row) + row.getWidth() <= left(arrow()));
        assertTrue("the caption is behind the buttons", end(cell.caption) <= top(row) + px(14));
        assertTrue("the caption stayed up", end(cell.caption) > HEIGHT - BAR - row.getHeight());
        tapArrow();
        assertEquals(before, page());
    }

    @Test
    public void theFloatingPillGoesAndComesBackWithItsGapToTheProgressLine() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.FLOATING_BOTTOM_BAR.save(true);
        turnOn();
        int rise = SeeThroughBottomBar.riseOver(bar);
        assertTrue("no pill", rise > 0);
        int pillEnd = bar.getWidth() - bar.getPaddingEnd() - SeeThroughBottomBar.sidePx(
                bar.getWidth() - bar.getPaddingEnd(), activity.getResources().getDisplayMetrics().density);
        assertTrue("the arrow lies over the pill", pillEnd <= left(arrow()));
        assertTrue(seekRow.getTranslationY() < 0f);
        String before = page();

        tapArrow();
        assertAway();
        assertTrue("the pill's top still shows", top(bar) - rise >= HEIGHT);
        assertEquals(HEIGHT - px(CollapsibleBar.CLEAR_DP), end(cell.caption), 1f);
        assertEquals("the caption and the line came apart", end(cell.caption),
                top(seekRow) + seekRow.getHeight() / 2f, 1f);
        tapArrow();
        assertEquals(before, page());
    }

    @Test
    public void clearDisplayTakesTheArrowWithTheBar() {
        turnOn();
        tapArrow();
        RememberClearDisplayPatch.rememberClearDisplayEvent(new VideoOverlayHiderTest.ClearEvent(true, 2));
        settle();
        assertFalse("the arrow stayed over a cleared screen", arrow().isShown());
        RememberClearDisplayPatch.rememberClearDisplayEvent(new VideoOverlayHiderTest.ClearEvent(false, 2));
        settle();
        assertTrue(arrow().isShown());
        assertAway();
    }

    @Test
    public void pauseGivesTheBarBack() {
        String stock = page();
        turnOn();
        tapArrow();
        PausedProcess.set(true);
        settle();
        assertNull(CollapsibleBar.arrowForTests());
        assertEquals(stock, page());
    }
}
