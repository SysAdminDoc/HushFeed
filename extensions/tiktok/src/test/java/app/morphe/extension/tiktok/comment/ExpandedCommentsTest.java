package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 35})
@LooperMode(LooperMode.Mode.PAUSED)
public class ExpandedCommentsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private boolean remember, leftExpanded, hideExpand;
    private Activity activity;
    private FrameLayout root;
    private int screen;

    @Before public void remember() {
        remember = Settings.REMEMBER_COMMENTS_EXPANDED.get();
        leftExpanded = Settings.COMMENTS_LEFT_EXPANDED.get();
        hideExpand = Settings.HIDE_COMMENT_EXPAND_BUTTON.get();
        Settings.REMEMBER_COMMENTS_EXPANDED.save(true);
        Settings.COMMENTS_LEFT_EXPANDED.save(false);
        Settings.HIDE_COMMENT_EXPAND_BUTTON.save(false);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        screen = activity.getResources().getDisplayMetrics().heightPixels;
    }

    @After public void restore() {
        PausedProcess.set(false);
        Settings.REMEMBER_COMMENTS_EXPANDED.save(remember);
        Settings.COMMENTS_LEFT_EXPANDED.save(leftExpanded);
        Settings.HIDE_COMMENT_EXPAND_BUTTON.save(hideExpand);
    }

    /**
     * A sheet as tall as [height] with an expand button in it. Its click does what TikTok's does
     * once hooked: it writes the flag the other way and the write goes to leftExpanded.
     */
    private static final class Sheet {
        final FrameLayout view;
        final View button;
        boolean expanded;
        int clicks;
        /** How long the last click's animation ran, through the hook TikTok's 200 ms goes to. */
        long duration = -1;

        Sheet(Activity activity, int height) {
            view = new FrameLayout(activity);
            view.setLayoutParams(new FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM));
            button = new View(activity);
            view.addView(button, new FrameLayout.LayoutParams(44, 44));
            button.setOnClickListener(v -> {
                clicks++;
                expanded = !expanded;
                ExpandedComments.leftExpanded(expanded);
                duration = ExpandedComments.stretchDuration(200);
            });
        }

        /** What the container does on a new video: a fresh click, the flag back to collapsed. */
        void bind() {
            expanded = false;
            ExpandedComments.bindExpandButton(button, view);
        }
    }

    private Sheet shown(int height) {
        Sheet sheet = new Sheet(activity, height);
        root.addView(sheet.view);
        // Long enough for the frame that lays the sheet out.
        settle(20);
        return sheet;
    }

    private void settle(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void waitOut() {
        settle(ExpandedComments.SETTLE_MS + 1);
    }

    @Test public void comments_left_expanded_open_expanded_on_the_next_video() {
        Sheet sheet = shown(screen / 2);
        sheet.button.performClick();
        assertTrue("the tap on the button is remembered", Settings.COMMENTS_LEFT_EXPANDED.get());

        sheet.bind();
        settle(ExpandedComments.SETTLE_MS / 2);
        assertEquals("the button waits for the sheet to settle", 1, sheet.clicks);
        settle(ExpandedComments.SETTLE_MS);
        assertEquals("the button is tapped once the sheet has settled", 2, sheet.clicks);
        assertTrue(sheet.expanded);
        waitOut();
        assertEquals("one tap per new video", 2, sheet.clicks);

        // Let back down, the next video opens the way TikTok opens it.
        sheet.button.performClick();
        assertFalse(Settings.COMMENTS_LEFT_EXPANDED.get());
        sheet.bind();
        waitOut();
        assertEquals(3, sheet.clicks);
        assertFalse(sheet.expanded);
    }

    @Test public void switched_off_nothing_is_remembered_or_tapped() {
        Settings.REMEMBER_COMMENTS_EXPANDED.save(false);
        Sheet sheet = shown(screen / 2);
        sheet.button.performClick();
        assertFalse("a tap with the switch off is not kept", Settings.COMMENTS_LEFT_EXPANDED.get());

        // A state kept before the switch went off is not acted on either.
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        sheet.bind();
        waitOut();
        assertEquals(1, sheet.clicks);
    }

    @Test public void a_paused_hushfeed_neither_remembers_nor_taps() {
        Sheet sheet = shown(screen / 2);
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        PausedProcess.set(true);
        sheet.bind();
        waitOut();
        assertEquals(0, sheet.clicks);
        // A tap that lets the comments down, which would otherwise be kept.
        sheet.expanded = true;
        sheet.button.performClick();
        PausedProcess.set(false);
        assertTrue("the paused tap did not overwrite the kept state", Settings.COMMENTS_LEFT_EXPANDED.get());
    }

    @Test public void a_tap_during_the_wait_wins() {
        Sheet sheet = shown(screen / 2);
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        sheet.bind();
        settle(ExpandedComments.SETTLE_MS / 2);
        sheet.button.performClick();
        waitOut();
        assertEquals("the reader's own tap stands, with no second one on top", 1, sheet.clicks);
    }

    @Test public void a_hidden_button_and_a_stretched_sheet_are_left_alone() {
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        Settings.HIDE_COMMENT_EXPAND_BUTTON.save(true);
        Sheet hidden = shown(screen / 2);
        hidden.bind();
        waitOut();
        assertEquals("Hide the expand button in comments wins", 0, hidden.clicks);
        Settings.HIDE_COMMENT_EXPAND_BUTTON.save(false);

        Sheet gone = shown(screen / 2);
        gone.button.setVisibility(View.GONE);
        gone.bind();
        waitOut();
        assertEquals("a button TikTok did not show is not tapped", 0, gone.clicks);

        Sheet full = shown(screen);
        full.bind();
        waitOut();
        assertEquals("a sheet that already fills the screen is not stretched again", 0, full.clicks);
    }

    @Test public void the_wait_starts_again_while_the_sheet_is_still_growing() {
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        Sheet sheet = shown(screen / 3);
        sheet.bind();
        settle(ExpandedComments.SETTLE_MS - 50);
        sheet.view.getLayoutParams().height = screen / 2;
        sheet.view.requestLayout();
        settle(100);
        assertEquals("the first wait was called off by the new height", 0, sheet.clicks);
        settle(ExpandedComments.SETTLE_MS);
        assertEquals(1, sheet.clicks);
    }

    @Test public void a_new_click_replaces_the_wait_for_the_old_one() {
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        Sheet sheet = shown(screen / 2);
        sheet.bind();
        settle(ExpandedComments.SETTLE_MS / 2);
        sheet.bind();
        // Past the first wait's end, short of the second's.
        settle(ExpandedComments.SETTLE_MS - 50);
        assertEquals("the first wait still ran", 0, sheet.clicks);
        settle(100);
        assertEquals(1, sheet.clicks);
        waitOut();
        assertEquals(1, sheet.clicks);
    }

    @Test public void a_sheet_bound_before_it_is_attached_waits_for_its_window() {
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        Sheet sheet = new Sheet(activity, screen / 2);
        sheet.bind();
        waitOut();
        assertEquals(0, sheet.clicks);
        root.addView(sheet.view);
        settle(ExpandedComments.SETTLE_MS * 2);
        assertEquals(1, sheet.clicks);
    }

    /**
     * #558 follow-up: the comments showed at TikTok's height for about a second, then grew. The
     * tap made for the reader stretches the sheet with no animation, and the reader's own taps
     * keep TikTok's.
     */
    @Test public void the_tap_for_the_reader_stretches_the_sheet_in_one_step() {
        Sheet sheet = shown(screen / 2);
        sheet.button.performClick();
        assertEquals("the reader's tap keeps TikTok's animation", 200, sheet.duration);

        sheet.bind();
        waitOut();
        assertEquals(2, sheet.clicks);
        assertEquals("the tap for the reader has none", 0, sheet.duration);
        assertEquals("only that tap", 200, ExpandedComments.stretchDuration(200));
    }

    @Test public void a_sheet_drawn_at_one_height_is_tapped_a_few_frames_in() {
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        Sheet sheet = shown(screen / 2);
        sheet.bind();
        drawFrames(sheet, ExpandedComments.STEADY_FRAMES - 1);
        assertEquals("one frame short", 0, sheet.clicks);
        drawFrames(sheet, 1);
        assertEquals("tapped long before the wait runs out", 1, sheet.clicks);
        assertEquals(0, sheet.duration);
        waitOut();
        assertEquals("and only once", 1, sheet.clicks);
    }

    @Test public void frames_drawn_while_the_sheet_still_grows_start_the_count_again() {
        Settings.COMMENTS_LEFT_EXPANDED.save(true);
        Sheet sheet = shown(screen / 3);
        sheet.bind();
        drawFrames(sheet, ExpandedComments.STEADY_FRAMES - 1);
        sheet.view.getLayoutParams().height = screen / 2;
        sheet.view.requestLayout();
        settle(20);
        // The frame that laid out the new height may have counted as one.
        drawFrames(sheet, ExpandedComments.STEADY_FRAMES - 2);
        assertEquals("the frames at the old height don't count", 0, sheet.clicks);
        drawFrames(sheet, 2);
        assertEquals(1, sheet.clicks);
    }

    /** What the window does each frame it draws: pre-draw, then whatever that posted. */
    private void drawFrames(Sheet sheet, int count) {
        for (int i = 0; i < count; i++) sheet.view.getViewTreeObserver().dispatchOnPreDraw();
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void stretched_means_nine_tenths_of_the_screen_or_more() {
        assertTrue(ExpandedComments.stretched(900, 1000));
        assertTrue(ExpandedComments.stretched(1000, 1000));
        assertFalse(ExpandedComments.stretched(899, 1000));
        assertFalse(ExpandedComments.stretched(730, 1000));
        assertFalse("no screen height, no answer", ExpandedComments.stretched(500, 0));
    }
}
