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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;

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
import org.robolectric.annotation.GraphicsMode;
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
                "48.4.2:f3x", "48.4.2:qn7", "48.4.2:f43", "48.4.2:e86", "48.4.2:nlb", "48.4.2:h9n", "48.4.2:ik_",
                "48.4.2:h38", "48.4.2:y_m", "videomusiccoverblock", "48.4.2:nl0"};
        for (int i = 0; i < names.length; i++) IDS.put(names[i], 0x7f0a7660 + i);
    }
    private static final int HOME_ID = 0x7f0a7680;
    private static final int LIVE_CAPTION_ID = 0x7f0a7682;

    private boolean overlays;
    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout mask;
    /** What the bar lies over: each tab's page in one frame. */
    private FrameLayout content;
    private View feed;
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
        final View caption = view("48.4.2:e86");
        final LinearLayout rail = new LinearLayout(activity);
        final View share;
        final View disc = view("videomusiccoverblock");

        /** {@code keptUp} is how far TikTok itself holds everything up from the cell's bottom. */
        Cell(int keptUp) {
            root.setId(id("view_rootview"));
            layer.setId(id("widget_container"));
            root.addView(layer);
            add(caption, 700, 161, Gravity.START, keptUp);
            rail.setId(id("48.4.2:nlb"));
            rail.setOrientation(LinearLayout.VERTICAL);
            button("48.4.2:ik_");
            button("48.4.2:h38");
            share = button("48.4.2:y_m");
            add(rail, 160, 480, Gravity.END, keptUp + 150);
            add(disc, 160, 130, Gravity.END, keptUp + 20);
        }

        private View button(String name) {
            FrameLayout slot = new FrameLayout(activity);
            slot.setId(id("48.4.2:h9n"));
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
        Settings.PAGES_UNDER_BOTTOM_BAR.resetToDefault();
        Settings.VIDEO_BUTTONS_PLACE.resetToDefault();
        Settings.FEED_LOCK.resetToDefault();
        SettingsStatus.videoOverlaysEnabled = overlays;
        for (String name : IDS.keySet()) VideoOverlayHider.resolveForTests(name, 0);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", 0);
        SeeThroughBottomBar.reset();
        controller.pause().stop().destroy();
    }

    /** For You with {@code stripHeight} px kept for the bar, or Following, which keeps none and has its cells do it. */
    private void open(int stripHeight, int keptUp) {
        if (controller != null) controller.pause().stop().destroy();
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = controller.get();
        Utils.setContext(activity);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", HOME_ID);
        mask = new FrameLayout(activity);
        content = new FrameLayout(activity);
        LinearLayout column = new LinearLayout(activity);
        feed = column;
        column.setId(id("viewpager_container"));
        column.setOrientation(LinearLayout.VERTICAL);
        pager = new VerticalViewPager(activity);
        cell = new Cell(keptUp);
        pager.addView(cell.root);
        column.addView(pager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        strip = view("48.4.2:f3x");
        column.addView(strip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, stripHeight));
        content.addView(column);
        mask.addView(content);
        mask.addView(view("48.4.2:f43"), bottom(1, BAR));
        bar = new LinearLayout(activity);
        bar.setId(id("48.4.2:qn7"));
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
        return look(mask);
    }

    /** The same of {@code view} alone. A tab that's hidden is laid out again only once it's picked. */
    private String look(View view) {
        StringBuilder out = new StringBuilder();
        describe(view, out);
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
        VideoOverlayHider.resolveForTests("48.4.2:g9i", FeedCellTree.TOP_ID);
        VideoOverlayHider.resolveForTests("48.4.2:g93", FeedCellTree.BOTTOM_ID);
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
                FullScreenPill pill = new FullScreenPill(activity, cell.layer, id("48.4.2:e86"), 161, 0);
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
            for (String name : new String[] {"player_view", "48.4.2:g9i", "48.4.2:g93"}) {
                VideoOverlayHider.resolveForTests(name, 0);
            }
        }
    }

    /**
     * A 9:16 video over a solid bar isn't touched but for its place: one tap on the arrow made it a
     * seventh larger in a single frame and cut its sides off (#795). TikTok has most of them at the
     * top of their space, moved there by half the rows left over (S22, 48.3.3: 70.5 px of 141).
     */
    @Test
    public void aTallPictureComesDownWithASolidBarAndIsNeverGrown() {
        int status = SeeThroughStatusBar.statusBarHeight(activity.getWindow().getDecorView());
        assertTrue("no status bar to keep clear of", status > 0);
        int spare = 141;
        boolean fits = SettingsStatus.videoFitEnabled;
        SettingsStatus.videoFitEnabled = true;
        try {
            for (boolean fit : new boolean[] {false, true}) {
                Settings.FIT_VIDEO_TO_SCREEN.save(fit);
                for (float moved : new float[] {-spare / 2f, 0f, spare / 2f}) {
                    for (boolean hidden : new boolean[] {false, true}) {
                        Settings.HIDE_STATUS_BAR.save(hidden);
                        tallPictureComesDown("fit " + fit + ", moved " + moved + ", status bar hidden " + hidden,
                                status, HEIGHT - BAR - status - spare, moved);
                    }
                }
            }
        } finally {
            SettingsStatus.videoFitEnabled = fits;
            Settings.FIT_VIDEO_TO_SCREEN.resetToDefault();
            Settings.HIDE_STATUS_BAR.resetToDefault();
        }
    }

    private void tallPictureComesDown(String what, int status, int height, float moved) {
        VideoOverlayHider.resolveForTests("player_view", 0x7f0a7690);
        VideoOverlayHider.resolveForTests("48.4.2:g9i", FeedCellTree.TOP_ID);
        VideoOverlayHider.resolveForTests("48.4.2:g93", FeedCellTree.BOTTOM_ID);
        try {
            CollapsibleBar.resetForTests();
            Settings.BOTTOM_BAR_COLLAPSED.save(false);
            Settings.COLLAPSE_BOTTOM_BAR.save(false);
            open(BAR, 0);
            FrameLayout player = new FrameLayout(activity);
            player.setId(0x7f0a7690);
            android.view.SurfaceView video = new android.view.SurfaceView(activity);
            player.addView(video, new FrameLayout.LayoutParams(WIDTH, height, Gravity.CENTER));
            video.setTranslationY(moved);
            LinearLayout column = FeedCellTree.videoColumn(activity, player, status, 0);
            cell.root.addView(column, 0);
            settle();
            float up = top(video);
            turnOn();
            assertEquals(what + ": the arrow alone moved it", up, top(video), 1f);

            ShadowChoreographer.setPaused(true);
            press(arrow());
            float last = top(video);
            assertEquals(what + ": it jumped as the bar set off", up, last, 6f);
            for (int at = 0; at < 400; at += 20) {
                frames(20);
                VideoOverlayHider.applyTo(activity);
                idle();
                float now = top(video);
                assertEquals(what + ": it was grown", 1f, video.getScaleY(), 0f);
                assertTrue(what + ": it went back up", now >= last - 1f);
                assertTrue(what + ": it jumped from " + last + " to " + now, now - last <= 30f);
                last = now;
            }
            ShadowChoreographer.setPaused(false);
            idleFor(400);
            settle();
            assertAway();
            assertEquals(what + ": it was grown", 1f, video.getScaleY(), 0f);
            assertEquals(what + ": not in the middle of the room it has", up + BAR / 2f, top(video), 1.5f);

            tapArrow();
            assertUp();
            assertEquals(what + ": not back over the bar", up, top(video), 1f);
            Settings.COLLAPSE_BOTTOM_BAR.save(false);
            settle();
            assertEquals(what + ": the video's column was left padded", 0, column.getPaddingBottom());
        } finally {
            for (String name : new String[] {"player_view", "48.4.2:g9i", "48.4.2:g93"}) {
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

    /** #784: the buttons come down with the bar as it slides away, not all at once on the first frame. */
    @Test
    public void theButtonsComeDownWithTheBarRatherThanAheadOfIt() {
        // The disc at the cell's foot, as on the S22, where the column only had 24 px to go
        // before the arrow and got there in the slide's first frames.
        ((FrameLayout.LayoutParams) cell.disc.getLayoutParams()).bottomMargin = 0;
        cell.disc.requestLayout();
        idle();
        turnOn();
        float up = top(cell.share);
        float discUp = top(cell.disc);
        ShadowChoreographer.setPaused(true);
        press(arrow());
        StringBuilder path = new StringBuilder();
        float early = Float.NaN;
        float earlyDisc = Float.NaN;
        for (int at = 5; at <= 400; at += 5) {
            frames(5);
            float now = top(cell.share) - up;
            if (at <= 60) path.append(at).append("ms bar ").append(bar.getTranslationY()).append(" share ").append(now).append("; ");
            if (at == 40) {
                early = now;
                earlyDisc = top(cell.disc) - discUp;
            }
        }
        ShadowChoreographer.setPaused(false);
        settle();
        assertAway();
        float last = top(cell.share) - up;
        float lastDisc = top(cell.disc) - discUp;
        assertTrue("the buttons didn't come down at all: " + last, last > 0f);
        assertTrue("the disc is under the arrow", end(cell.disc) <= top(arrow()));
        // 40 ms into a 200 ms slide that slows as it goes, the bar has made about a third of its way.
        assertTrue("the buttons landed ahead of the bar (" + early + " of " + last + " after 40 ms): " + path,
                early > 0f && early < last * 0.55f);
        assertTrue("the disc landed ahead of the bar (" + earlyDisc + " of " + lastDisc + ")",
                earlyDisc > 0f && earlyDisc < lastDisc * 0.55f);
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

    /** Picks another tab, whose {@code page} takes the feed's place under the bar. */
    private void pick(View page) {
        home.setSelected(false);
        feed.setVisibility(View.GONE);
        content.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        settle();
    }

    private void pickHome(View page) {
        home.setSelected(true);
        feed.setVisibility(View.VISIBLE);
        page.setVisibility(View.GONE);
        settle();
    }

    /** A list of rows taller than the screen, the last one returned through {@code last}. */
    private ScrollView list(View[] last) {
        ScrollView list = new ScrollView(activity);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.addView(new View(activity), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 3000));
        last[0] = new View(activity);
        rows.addView(last[0], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120));
        list.addView(rows);
        return list;
    }

    /** Where {@code last} ends with {@code list} scrolled all the way down. */
    private float lastRow(ScrollView list, View last) {
        list.scrollTo(0, 1_000_000);
        float end = end(last) - list.getScrollY();
        list.scrollTo(0, 0);
        return end;
    }

    /** Shop's outer list on 48.4.2: a header, a row of tabs, and a page as high as the list less that row. */
    private static final class Mall extends ScrollView {
        static final int HEADER = 928, TABS = 113;
        private final View page;

        Mall(Activity activity, View page) {
            super(activity);
            this.page = page;
            LinearLayout rows = new LinearLayout(activity);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.addView(new View(activity), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, HEADER));
            rows.addView(new View(activity), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, TABS));
            rows.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
            addView(rows);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            page.getLayoutParams().height = MeasureSpec.getSize(heightSpec) - TABS;
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    /** Inbox on 48.4.2: a header, the list, and a space the bar's height under them. */
    private LinearLayout inbox(View list) {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(new View(activity), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 250));
        FrameLayout body = new FrameLayout(activity);
        body.addView(list);
        page.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        page.addView(new Space(activity), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, BAR));
        return page;
    }

    /**
     * Only Home had the arrow. Shop, Inbox and Profile kept the room for it, an empty spot beside
     * Profile, and always the bar (#779).
     */
    @Test
    public void everyTabHasTheArrowAndTheyShareTheChoice() {
        turnOn();
        View page = new FrameLayout(activity);
        pick(page);
        assertEquals("no arrow on another tab", View.VISIBLE, arrow().getVisibility());
        assertUp();
        tapArrow();
        assertAway();
        assertEquals("no way to bring the bar back", View.VISIBLE, arrow().getVisibility());
        assertEquals("Show the bottom bar", arrow().getContentDescription().toString());

        pickHome(page);
        assertAway();
        tapArrow();
        assertUp();

        home.setSelected(false);
        VideoOverlayHider.applyTo(activity);
        assertUp();
        assertEquals(View.VISIBLE, arrow().getVisibility());
        home.setSelected(true);
        // A page of Home's with no videos, such as Community's grid.
        pager.setVisibility(View.GONE);
        settle();
        assertEquals("no arrow on Community", View.VISIBLE, arrow().getVisibility());
        tapArrow();
        assertAway();
    }

    @Test
    public void inboxHasTheBarsPlaceWhileItsAway() {
        View[] last = new View[1];
        ScrollView list = list(last);
        turnOn();
        View page = inbox(list);
        pick(page);
        String before = look(page);
        assertEquals(HEIGHT - BAR, end(list), 0f);

        tapArrow();
        assertAway();
        assertEquals("an empty strip where the bar was", HEIGHT, end(list), 0f);
        assertEquals("the last row can't get clear of the arrow", top(arrow()), lastRow(list, last[0]), 0f);
        // The feed and back: the page is still as it was left.
        pickHome(page);
        assertAway();
        home.setSelected(false);
        feed.setVisibility(View.GONE);
        page.setVisibility(View.VISIBLE);
        settle();
        assertEquals(HEIGHT, end(list), 0f);

        tapArrow();
        assertUp();
        assertEquals("the page isn't as it was", before, look(page));
        assertEquals(HEIGHT - BAR, lastRow(list, last[0]), 0f);
        pickHome(page);
        assertEquals("the feed isn't back over the bar", HEIGHT - BAR, end(cell.root), 0f);
    }

    /**
     * Shop's outer list as RecyclerView lays it out: from the row at its top on down, and a gap at
     * its end is filled from above. TikTok gives the page its height (the list less the tabs) in a
     * layout listener ({@code X.1Eys.onGlobalLayout}), so it comes a layout after the list's own.
     */
    private static final class Shelf extends FrameLayout {
        private final View page;
        private int from;

        Shelf(Activity activity, View page) {
            super(activity);
            this.page = page;
            addView(new View(activity), new LayoutParams(LayoutParams.MATCH_PARENT, Mall.HEADER));
            addView(new View(activity), new LayoutParams(LayoutParams.MATCH_PARENT, Mall.TABS));
            addView(page, new LayoutParams(LayoutParams.MATCH_PARENT, 1));
            getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                int wanted = getHeight() - Mall.TABS;
                if (wanted == page.getHeight()) return;
                page.getLayoutParams().height = wanted;
                page.requestLayout();
            });
        }

        private int rows() {
            return Mall.HEADER + Mall.TABS + page.getMeasuredHeight();
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            from = Math.min(0, Math.max(from, getHeight() - rows()));
            int top = from;
            for (int i = 0; i < getChildCount(); i++) {
                View row = getChildAt(i);
                row.layout(0, top, getWidth(), top + row.getMeasuredHeight());
                top += row.getMeasuredHeight();
            }
        }

        @Override
        public void scrollBy(int x, int y) {
            from -= y;
            requestLayout();
        }

        @Override
        public boolean canScrollVertically(int direction) {
            return direction < 0 ? from < 0 : from + rows() > getHeight();
        }
    }

    /** The profile's pages hang in a column that scrolls, and get the bar's place there too (#788). */
    @Test
    public void aPageInAScrollingColumnHasTheBarsPlaceWhileItsAway() {
        View[] last = new View[1];
        ScrollView list = list(last);
        turnOn();
        View page = inbox(list);
        FrameLayout column = new FrameLayout(activity) {
            @Override
            public boolean canScrollVertically(int direction) {
                return true;
            }
        };
        column.addView(page);
        pick(column);
        String before = look(page);

        tapArrow();
        assertAway();
        assertEquals("an empty strip where the bar was", HEIGHT, end(list), 0f);
        assertEquals("the last row can't get clear of the arrow", top(arrow()), lastRow(list, last[0]), 0f);

        tapArrow();
        assertEquals("the page isn't as it was", before, look(page));
        assertFalse("a page is still held", PageUnderBar.holds());
    }

    /**
     * The profile's column is as high as its header and its pages together, laid out on below the
     * screen. With the header scrolled away its page got the bar's place, but the grid in it was
     * taken for a row, and its last one stayed behind the arrow (#779).
     */
    @Test
    public void aGridInAColumnLaidOutBelowTheScreenClearsTheArrow() {
        for (int header : new int[] {818, 1700}) {
            View[] last = new View[1];
            ScrollView grid = list(last);
            turnOn();
            LinearLayout column = new LinearLayout(activity) {
                @Override
                public boolean canScrollVertically(int direction) {
                    return direction < 0 ? getScrollY() > 0 : getScrollY() < header;
                }
            };
            column.setOrientation(LinearLayout.VERTICAL);
            column.addView(new View(activity),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, header));
            FrameLayout tab = new FrameLayout(activity);
            tab.addView(grid, bottom(ViewGroup.LayoutParams.MATCH_PARENT, BAR));
            column.addView(tab, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, HEIGHT));
            FrameLayout page = new FrameLayout(activity);
            page.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, header + HEIGHT));
            column.scrollTo(0, header);
            pick(page);
            String before = look(page);

            tapArrow();
            assertAway();
            String over = "over a header of " + header;
            assertEquals("an empty strip where the bar was, " + over, HEIGHT, end(grid) - header, 0f);
            assertEquals("the last row can't get clear of the arrow, " + over, top(arrow()),
                    lastRow(grid, last[0]) - header, 0f);
            assertEquals("the column was taken for the list", 0, column.getPaddingBottom());

            tapArrow();
            assertEquals("the page isn't as it was, " + over, before, look(page));
            assertFalse("a page is still held", PageUnderBar.holds());
        }
    }

    /**
     * Shop's products (S22, 2026-12-23): an outer list with a header and a row of tabs, then a pager
     * as high as the list less that row, with the products' own list in it. The arrow's room went on
     * the outer list, which scrolled the tabs away and left an empty strip under the products.
     */
    @Test
    public void shopsProductsReachTheBottomAndClearTheArrow() {
        turnOn();
        View[] last = new View[1];
        ScrollView products = list(last);
        // Its pages are as high as it is, so not a ScrollView, which lets its child grow.
        FrameLayout pager = new FrameLayout(activity) {
            @Override
            public boolean canScrollVertically(int direction) {
                return direction > 0;
            }
        };
        pager.addView(products);
        Mall mall = new Mall(activity, pager);
        FrameLayout page = new FrameLayout(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        at.bottomMargin = BAR;
        page.addView(mall, at);
        pick(page);
        assertEquals(HEIGHT - BAR - Mall.TABS, products.getHeight());
        String before = look(page);

        tapArrow();
        assertEquals(HEIGHT, end(mall), 0f);
        assertEquals(HEIGHT - Mall.TABS, products.getHeight());
        mall.scrollTo(0, 1_000_000);
        assertEquals("the outer list scrolls the tabs away", Mall.HEADER, mall.getScrollY());
        assertEquals("an empty strip under the products", HEIGHT, end(products) - mall.getScrollY(), 0f);
        assertEquals("the last row can't get clear of the arrow", top(arrow()),
                lastRow(products, last[0]) - mall.getScrollY(), 0f);
        assertEquals("the pager was taken for the products' list", 0, pager.getPaddingBottom());
        settle();
        assertEquals(Mall.HEADER, mall.getScrollY());

        tapArrow();
        assertEquals("the page isn't as it was", before, look(page));
        assertEquals(0, products.getPaddingBottom());
        assertFalse("a page is still held", PageUnderBar.holds());
    }

    /**
     * With the products scrolled, Shop's list stands a pixel from its end. It got the bar's place a
     * layout before its page did, filled the gap from above, and the whole page stood 137 px lower
     * with a strip of the banner over the tabs until the next swipe (#779, S22 2026-12-23).
     */
    @Test
    public void shopStaysWhereItIsAsTheBarGoesAndComesBack() {
        turnOn();
        View[] last = new View[1];
        ScrollView products = list(last);
        FrameLayout pager = new FrameLayout(activity);
        pager.addView(products);
        Shelf shelf = new Shelf(activity, pager);
        FrameLayout page = new FrameLayout(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        at.bottomMargin = BAR;
        page.addView(shelf, at);
        pick(page);
        settle();
        assertEquals(HEIGHT - BAR - Mall.TABS, pager.getHeight());
        shelf.scrollBy(0, Mall.HEADER - 1);
        products.scrollTo(0, 700);
        settle();
        View tabs = shelf.getChildAt(1);
        assertEquals(1, tabs.getTop());
        String before = look(page);

        tapArrow();
        settle();
        assertAway();
        assertEquals(HEIGHT, shelf.getHeight());
        assertEquals("the page moved as the bar went", 1, tabs.getTop());
        assertEquals("the products don't reach the bottom", HEIGHT - Mall.TABS, pager.getHeight());
        assertEquals(700, products.getScrollY());
        assertEquals("the last row can't get clear of the arrow", top(arrow()), lastRow(products, last[0]), 1f);
        products.scrollTo(0, 700);

        tapArrow();
        settle();
        assertUp();
        assertEquals("the page moved as the bar came back", 1, tabs.getTop());
        assertEquals("the page isn't as it was", before, look(page));
        assertFalse("a page is still held", PageUnderBar.holds());
    }

    /**
     * Shop's strip over the bottom of its products ("Your data and info are protected"). Half its
     * text was behind the bar once the frame reached under the gesture bar, and behind the gesture
     * bar with the bar away (48.4.2, 2027-01-02).
     */
    @Test
    public void shopsStripStaysInSightOverTheBarAndTheArrow() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        turnOn();
        ScrollView products = list(new View[1]);
        FrameLayout shop = new FrameLayout(activity);
        shop.addView(products);
        FrameLayout strip = new FrameLayout(activity);
        shop.addView(strip, bottom(135, 0));
        FrameLayout page = new FrameLayout(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        // As tall as the bar less the gesture bar's 68 px, which the frame reaches under.
        at.bottomMargin = BAR - 68;
        page.addView(shop, at);
        pick(page);
        assertEquals("the strip is behind the bar", HEIGHT - BAR, end(strip), 0f);

        tapArrow();
        assertEquals("the products don't reach the bottom", HEIGHT, end(products), 0f);
        assertEquals("the strip is behind the arrow or the gesture bar", top(arrow()), end(strip), 0f);

        tapArrow();
        assertEquals("the strip went under the bar coming back", HEIGHT - BAR, end(strip), 0f);
        Settings.COLLAPSE_BOTTOM_BAR.save(false);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
        settle();
        assertEquals("the strip isn't where TikTok has it", 0f, strip.getTranslationY(), 0f);
        assertFalse("a page is still held", PageUnderBar.holds());
    }

    /** With products too few to scroll, or none yet, the outer list's own last row is what has to clear the arrow. */
    @Test
    public void theOuterListGivesItsRoomUpOnceTheProductsAreIn() {
        turnOn();
        ScrollView products = new ScrollView(activity);
        Mall mall = new Mall(activity, products);
        pick(inbox(mall));
        tapArrow();
        int room = Math.round(HEIGHT - top(arrow()));
        assertEquals(room, mall.getPaddingBottom());

        products.addView(new View(activity), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100));
        products.getChildAt(0).setMinimumHeight(5000);
        settle();
        assertTrue(products.canScrollVertically(1));
        settle();
        assertEquals("both lists hold the arrow's room", 0, mall.getPaddingBottom());
        assertEquals(room, products.getPaddingBottom());
    }

    /** The page in front has no list, one beside it does: the outer list's last row still has to clear the arrow. */
    @Test
    public void aListOnThePageBesideTakesNoRoomFromTheOuterList() {
        turnOn();
        FrameLayout pager = new FrameLayout(activity);
        View[] last = new View[1];
        ScrollView beside = list(last);
        pager.addView(new View(activity));
        pager.addView(beside);
        beside.setTranslationX(WIDTH);
        Mall mall = new Mall(activity, pager);
        pick(inbox(mall));
        tapArrow();
        int room = Math.round(HEIGHT - top(arrow()));
        assertEquals("the outer list's last row is under the arrow", room, mall.getPaddingBottom());

        beside.setTranslationX(0f);
        settle();
        settle();
        assertEquals("both lists hold the arrow's room", 0, mall.getPaddingBottom());
        assertEquals(room, beside.getPaddingBottom());
    }

    /** A short list among a column's rows isn't its page: the column's own last row has to clear the arrow. */
    @Test
    public void aColumnWithAShortListInItKeepsTheRoomItself() {
        turnOn();
        View[] last = new View[1];
        ScrollView few = list(last);
        FrameLayout column = new FrameLayout(activity) {
            @Override
            public boolean canScrollVertically(int direction) {
                return true;
            }
        };
        column.addView(few, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 600));
        pick(inbox(column));
        tapArrow();
        assertEquals("the last row can't get clear of the arrow", Math.round(HEIGHT - top(arrow())),
                column.getPaddingBottom());
        assertEquals("a row got the page's room", 0, few.getPaddingBottom());
    }

    /**
     * Home's LIVE tab pages through rooms in a layout of TikTok's own that scrolls (LX/1Q3e on
     * 48.4.2). A room's picture fills it, and its controls stay where TikTok has them.
     */
    @Test
    public void aLiveRoomsControlsStayWhereTheyAreWhileTheBarIsAway() {
        turnOn();
        FrameLayout rooms = new FrameLayout(activity) {
            @Override
            public boolean canScrollVertically(int direction) {
                return true;
            }
        };
        FrameLayout room = new FrameLayout(activity);
        room.addView(new SurfaceView(activity));
        FrameLayout controls = new FrameLayout(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        at.bottomMargin = BAR;
        room.addView(controls, at);
        rooms.addView(room);
        pick(rooms);
        assertEquals(HEIGHT - BAR, end(controls), 0f);

        tapArrow();
        assertAway();
        assertEquals("the room's controls moved", HEIGHT - BAR, end(controls), 0f);
    }

    /** A layout of TikTok's own that scrolls, as Home's LIVE tab and Shop have. */
    private FrameLayout scroller() {
        return new FrameLayout(activity) {
            @Override
            public boolean canScrollVertically(int direction) {
                return true;
            }
        };
    }

    /** What stops at the bar in {@code room}: a LIVE's controls. */
    private FrameLayout controlsIn(FrameLayout room) {
        FrameLayout controls = new FrameLayout(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        at.bottomMargin = BAR;
        room.addView(controls, at);
        return controls;
    }

    /** A LIVE streamed sideways plays in a band across its room, a third of the screen high. */
    @Test
    public void aWideLivesControlsStayWhereTheyAreToo() {
        turnOn();
        FrameLayout rooms = scroller();
        FrameLayout room = new FrameLayout(activity);
        FrameLayout.LayoutParams band = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 608);
        band.topMargin = 400;
        room.addView(new TextureView(activity), band);
        FrameLayout controls = controlsIn(room);
        rooms.addView(room);
        pick(rooms);

        tapArrow();
        assertAway();
        assertEquals("the room's controls moved", HEIGHT - BAR, end(controls), 0f);
    }

    /** A room's picture comes in after its controls, and goes between one room and the next. */
    @Test
    public void aLivesControlsGoBackOnceItsPictureIsIn() {
        turnOn();
        FrameLayout rooms = scroller();
        FrameLayout room = new FrameLayout(activity);
        FrameLayout controls = controlsIn(room);
        rooms.addView(room);
        pick(rooms);
        String before = look(rooms);
        tapArrow();
        assertAway();
        assertEquals("with no picture it's a page like any other", HEIGHT, end(controls), 0f);

        View picture = new TextureView(activity);
        room.addView(picture, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 608));
        settle();
        settle();
        assertEquals("the controls stayed down", HEIGHT - BAR, end(controls), 0f);
        room.removeView(picture);
        settle();
        settle();
        assertEquals("the controls went down between two rooms", HEIGHT - BAR, end(controls), 0f);

        tapArrow();
        assertEquals("the room isn't as it was", before, look(rooms));
        assertFalse("a room is still held", PageUnderBar.holds());
    }

    /** Shop scrolls the same way: a video in its banner, or on a product, makes no room of it. */
    @Test
    public void aVideoInShopsBannerOrOnAProductHoldsNothingBack() {
        turnOn();
        FrameLayout shop = scroller();
        FrameLayout banner = new FrameLayout(activity);
        banner.addView(new TextureView(activity));
        shop.addView(banner, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Mall.HEADER));
        FrameLayout page = new FrameLayout(activity);
        ScrollView products = new ScrollView(activity);
        products.addView(new TextureView(activity), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 600));
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        at.bottomMargin = BAR;
        page.addView(products, at);
        shop.addView(page);
        pick(shop);

        tapArrow();
        assertAway();
        assertEquals("an empty strip where the bar was", HEIGHT, end(products), 0f);
    }

    /** Shop on 48.4.2 stops 9dp over the bar, by a margin, and shows no list until it has loaded. */
    @Test
    public void shopHasTheBarsPlaceWhileItsAway() {
        turnOn();
        FrameLayout page = new FrameLayout(activity);
        FrameLayout mall = new FrameLayout(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        at.bottomMargin = BAR + px(9);
        page.addView(mall, at);
        pick(page);
        String before = look(page);

        tapArrow();
        assertEquals("an empty strip where the bar was", HEIGHT, end(mall), 0f);
        View[] last = new View[1];
        ScrollView list = list(last);
        mall.addView(list);
        settle();
        assertEquals("the last row can't get clear of the arrow", top(arrow()), lastRow(list, last[0]), 0f);
        mall.removeView(list);

        tapArrow();
        assertEquals("the page isn't as it was", before, look(page));
        assertFalse("a page is still held", PageUnderBar.holds());
    }

    /** A page with the bar's place gives it back in step with the bar, not before the bar is there. */
    @Test
    public void aPageKeepsTheBarsPlaceUntilTheBarIsBack() {
        View[] last = new View[1];
        ScrollView list = list(last);
        turnOn();
        pick(inbox(list));
        ShadowChoreographer.setPaused(true);
        press(arrow());
        frames(60);
        settle();
        assertTrue("no slide", bar.getTranslationY() > 0f && bar.getTranslationY() < BAR);
        assertEquals("the page waited for the slide to end", HEIGHT, end(list), 0f);
        assertEquals("the last row went under the bar while it still shows", HEIGHT - BAR, lastRow(list, last[0]), 0f);
        frames(400);
        settle();
        assertAway();
        press(arrow());
        frames(60);
        settle();
        assertTrue("no slide", bar.getTranslationY() > 0f && bar.getTranslationY() < BAR);
        assertEquals("the page left a gap over the bar coming back", HEIGHT, end(list), 0f);
        frames(400);
        ShadowChoreographer.setPaused(false);
        settle();
        assertUp();
        assertEquals(HEIGHT - BAR, end(list), 0f);
    }

    /** With Pages under the bar the page is under it either way, and only its last row moves. */
    @Test
    public void aPageUnderTheBarStaysUnderIt() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        Settings.PAGES_UNDER_BOTTOM_BAR.save(true);
        View[] last = new View[1];
        ScrollView list = list(last);
        turnOn();
        pick(inbox(list));
        String before = page();
        assertEquals(HEIGHT, end(list), 0f);
        assertEquals(HEIGHT - BAR, lastRow(list, last[0]), 0f);
        tapArrow();
        assertEquals(HEIGHT, end(list), 0f);
        assertEquals(top(arrow()), lastRow(list, last[0]), 0f);
        tapArrow();
        assertEquals("the page isn't as it was", before, page());
        assertEquals(HEIGHT - BAR, lastRow(list, last[0]), 0f);
    }

    /** A feed that's still loading in a short page is a feed, which has its own way under the bar. */
    @Test
    public void aFeedWithNoVideoYetIsntTakenForAPage() {
        turnOn();
        FrameLayout page = new FrameLayout(activity);
        VerticalViewPager loading = new VerticalViewPager(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        at.bottomMargin = BAR;
        page.addView(loading, at);
        pick(page);
        tapArrow();
        assertEquals(BAR, at.bottomMargin);
        assertFalse(PageUnderBar.holds());
    }

    /** White tabs' pages have a white bar, where a white arrow was only its own grey edge. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theArrowIsDarkOnALightBar() {
        turnOn();
        assertTrue("not white on the feed", inkOf(arrow()) > 200);
        bar.setBackgroundColor(Color.WHITE);
        pick(new FrameLayout(activity));
        assertTrue("not dark on a white bar", inkOf(arrow()) < 60);
        tapArrow();
        assertTrue("not dark on the white page", inkOf(arrow()) < 60);
        bar.setBackgroundColor(Color.BLACK);
        settle();
        assertTrue("the feed's arrow stayed dark", inkOf(arrow()) > 200);
    }

    /** The brightness of what {@code view} draws solid. */
    private static int inkOf(View view) {
        Bitmap drawn = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(drawn));
        long sum = 0;
        int count = 0;
        for (int y = 0; y < drawn.getHeight(); y++) {
            for (int x = 0; x < drawn.getWidth(); x++) {
                int color = drawn.getPixel(x, y);
                if (Color.alpha(color) < 0xF0) continue;
                sum += Color.green(color);
                count++;
            }
        }
        assertTrue("nothing drawn", count > 0);
        return (int) (sum / count);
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
            int room = bar.getPaddingEnd();
            assertTrue("no room for the arrow", room > 0);
            Settings.FEED_LOCK.save(true);
            VideoOverlayHider.applyTo(activity);
            assertUp();
            assertEquals("an arrow that does nothing", View.GONE, arrow().getVisibility());
            assertEquals("an empty spot beside Profile", 0, bar.getPaddingEnd());
            // The lock covers the feed alone.
            View page = new FrameLayout(activity);
            pick(page);
            assertAway();
            assertEquals(View.VISIBLE, arrow().getVisibility());
            pickHome(page);
            assertUp();
            Settings.FEED_LOCK.save(false);
            settle();
            assertAway();
            assertEquals(View.VISIBLE, arrow().getVisibility());
            assertEquals(room, bar.getPaddingEnd());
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

    /**
     * A LIVE preview's picture ends 79 px short of its cell (S22), a black band under it at the very
     * edge of the screen once the bar is away. It comes down with the bar and goes back with it.
     */
    @Test
    public void aLivePreviewReachesTheEdgeOnceTheBarIsAway() {
        VideoOverlayHider.resolveForTests("48.4.2:q45", LIVE_CAPTION_ID);
        try {
            for (boolean seeThrough : new boolean[] {false, true}) {
                CollapsibleBar.resetForTests();
                Settings.BOTTOM_BAR_COLLAPSED.save(false);
                open(BAR, 0);
                Settings.SEE_THROUGH_BOTTOM_BAR.save(seeThrough);
                cell.root.removeView(cell.layer);
                android.view.TextureView stream = new android.view.TextureView(activity);
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(WIDTH, 1920, Gravity.BOTTOM);
                at.bottomMargin = 79;
                cell.root.addView(stream, at);
                View caption = new View(activity);
                caption.setId(LIVE_CAPTION_ID);
                FrameLayout.LayoutParams under = new FrameLayout.LayoutParams(700, 161, Gravity.BOTTOM);
                under.bottomMargin = 200;
                cell.root.addView(caption, under);
                turnOn();
                float up = end(stream);
                assertEquals("see-through " + seeThrough, seeThrough ? HEIGHT : HEIGHT - BAR - 79, up, 0f);

                ShadowChoreographer.setPaused(true);
                press(arrow());
                float last = end(stream);
                for (int ms = 0; ms < 400; ms += 20) {
                    frames(20);
                    VideoOverlayHider.applyTo(activity);
                    idle();
                    float now = end(stream);
                    assertTrue("see-through " + seeThrough + ": it went back up from " + last + " to " + now,
                            now >= last - 1f);
                    last = now;
                }
                ShadowChoreographer.setPaused(false);
                idleFor(400);
                settle();
                assertAway();
                assertEquals("a black band is left under the LIVE, see-through " + seeThrough,
                        HEIGHT, end(stream), 0f);
                assertEquals("its caption moved along", 0f, caption.getTranslationY(), 0f);

                tapArrow();
                assertUp();
                assertEquals("not back over the bar", up, end(stream), 0f);
                Settings.COLLAPSE_BOTTOM_BAR.save(false);
                Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
                settle();
                assertEquals("the switch going off left it moved", 0f, stream.getTranslationY(), 0f);
            }
        } finally {
            VideoOverlayHider.resolveForTests("48.4.2:q45", 0);
        }
    }

    /**
     * Only videos that fill the screen go under the bars belongs to the see-through bar. Left on
     * from before, with that bar off, it kept a LIVE's black band at the edge under the arrow.
     */
    @Test
    public void withASolidBarTheFullVideosSwitchHoldsNoLiveBack() {
        VideoOverlayHider.resolveForTests("48.4.2:q45", LIVE_CAPTION_ID);
        Settings.FEED_VIDEOS_UNDER_BAR.save("shorter_stay");
        try {
            open(BAR, 0);
            cell.root.removeView(cell.layer);
            android.view.TextureView stream = new android.view.TextureView(activity);
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(WIDTH, 1920, Gravity.BOTTOM);
            at.bottomMargin = 79;
            cell.root.addView(stream, at);
            View caption = new View(activity);
            caption.setId(LIVE_CAPTION_ID);
            FrameLayout.LayoutParams under = new FrameLayout.LayoutParams(700, 161, Gravity.BOTTOM);
            under.bottomMargin = 200;
            cell.root.addView(caption, under);
            turnOn();
            tapArrow();
            assertAway();
            assertEquals(HEIGHT, end(stream), 0f);
        } finally {
            Settings.FEED_VIDEOS_UNDER_BAR.resetToDefault();
            VideoOverlayHider.resolveForTests("48.4.2:q45", 0);
        }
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
        View search = view("48.4.2:nl0");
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
        Settings.VIDEO_BUTTONS_PLACE.save("below");
        turnOn();
        View row = (View) cell.share.getParent().getParent();
        assertTrue("the buttons never moved", row instanceof BottomVideoActions);
        assertTrue("the buttons are under the bar", end(row) <= HEIGHT - BAR);
        String before = page();

        tapArrow();
        assertTrue("the buttons stayed where the bar was", end(row) > HEIGHT - BAR);
        assertTrue("the buttons ran off the screen", end(row) <= HEIGHT);
        assertTrue("the last button lies under the arrow", left(row) + row.getWidth() <= left(arrow()));
        assertTrue("the caption is behind the buttons", end(cell.caption) <= top(row));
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
                bar.getWidth() - bar.getPaddingEnd(), activity.getResources().getDisplayMetrics().density, "standard");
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
