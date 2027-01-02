/*
 * Copyright 2027 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.*;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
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
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Picking episodes in TikTok's own episode list (#463), with squares bound the way the list binds them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "en")
public class EpisodeSquaresTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    /** TikTok's record of an episode. */
    public static final class Episode {
        public final String vid;
        public final int num;
        public final boolean isIntro;
        Episode(String vid, int num, boolean isIntro) { this.vid = vid; this.num = num; this.isIntro = isIntro; }
    }

    /** The data a cell keeps about its drama, and the cell with its getter. */
    public static final class Drama {
        final String title = "Night Shift";
        final long id;
        Drama(long id) { this.id = id; }
    }

    public static final class Cell {
        final Drama drama;
        Cell(Drama drama) { this.drama = drama; }
        public Drama y6() { return drama; }
    }

    private final List<List<Object>> runs = new ArrayList<>();
    private final List<Long> asked = new ArrayList<>();
    private final List<Object> cells = new ArrayList<>();
    private final List<Integer> played = new ArrayList<>();
    private final List<Runnable> waiting = new ArrayList<>();
    private List<DramaEpisodes.Episode> drama = new ArrayList<>();
    private boolean slow;
    private Activity activity;
    private LinearLayout list;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        Utils.setActivity(activity);
        Utils.setContext(activity.getApplicationContext());
        SettingsStatus.advancedDownloadsEnabled = true;
        Settings.SAVE_EPISODES_BUTTON.save(true);
        list = new LinearLayout(activity);
        activity.setContentView(list);
        for (int i = 1; i <= 60; i++) {
            drama.add(new DramaEpisodes.Episode("post " + i, "v" + i, i, false, i > 58));
        }
        EpisodePicker.loader = id -> {
            asked.add(id);
            return drama;
        };
        EpisodePicker.starter = (context, posts) -> runs.add(new ArrayList<>(posts));
        EpisodePicker.worker = task -> {
            if (slow) waiting.add(task);
            else task.run();
            return true;
        };
    }

    @After public void tearDown() {
        EpisodeSquares.resetForTests();
        EpisodePicker.resetForTests();
        Settings.SAVE_EPISODES_BUTTON.resetToDefault();
        SettingsStatus.advancedDownloadsEnabled = false;
        activity.finish();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** A new square, with TikTok's own tap on it, which plays the episode. */
    private FrameLayout square(int number, boolean locked) {
        FrameLayout square = new FrameLayout(activity);
        View lock = new View(activity);
        square.addView(lock);
        square.setOnClickListener(view -> played.add(number));
        list.addView(square, new LinearLayout.LayoutParams(40, 40));
        bind(square, number, locked);
        return square;
    }

    private void bind(FrameLayout square, int number, boolean locked) {
        View lock = square.getChildAt(0);
        lock.setVisibility(locked ? View.VISIBLE : View.GONE);
        Cell cell = new Cell(new Drama(7431100L));
        cells.add(cell);
        EpisodeSquares.bound(square, lock, new Episode("v" + number, number, false), cell, "y6");
    }

    private static TextView cover(View square) {
        return square.findViewWithTag(EpisodeSquares.COVER_TAG);
    }

    private static void button(String text) {
        ViewGroup bar = (ViewGroup) EpisodeSquares.barForTests();
        for (int i = 0; i < bar.getChildCount(); i++) {
            if (text.contentEquals(((TextView) bar.getChildAt(i)).getText())) {
                bar.getChildAt(i).performClick();
                idle();
                return;
            }
        }
        fail("no " + text + " on the bar");
    }

    @Test public void holdingASquareStartsPickingAndTapsThenPickUntilSaveSendsThemInEpisodeOrder() {
        FrameLayout first = square(1, false);
        FrameLayout third = square(3, false);
        FrameLayout sold = square(4, true);
        first.performClick();
        assertEquals("a tap still plays before picking", Collections.singletonList(1), played);
        assertNull(cover(first));

        assertTrue(third.performLongClick());
        assertEquals("✓", cover(third).getText().toString());
        assertEquals("", cover(first).getText().toString());
        cover(first).performClick();
        cover(sold).performClick();
        assertEquals("a locked episode is never picked", 2, EpisodeSquares.pickedCount());

        button("Save");
        assertEquals(Collections.singletonList(7431100L), asked);
        assertEquals(Collections.singletonList(Arrays.<Object>asList("post 1", "post 3")), runs);
        assertNull("the squares are TikTok's again", cover(first));
        assertNull(EpisodeSquares.barForTests());
        assertEquals("no pick played anything", Collections.singletonList(1), played);
    }

    @Test public void aLockedSquareKeepsTikToksOwnAnswerAndStartsNothing() {
        FrameLayout sold = square(4, true);
        assertFalse(sold.performLongClick());
        assertEquals(0, EpisodeSquares.pickedCount());
        assertNull(EpisodeSquares.barForTests());
    }

    @Test public void aRecycledSquareShowsTheTickOfTheEpisodeItStandsForNow() {
        FrameLayout one = square(1, false);
        assertTrue(one.performLongClick());
        bind(one, 30, false);
        assertEquals("", cover(one).getText().toString());
        bind(one, 1, false);
        assertEquals("✓", cover(one).getText().toString());
    }

    @Test public void pickAllTakesEveryUnlockedEpisodeAndSavesThemInRuns() {
        assertTrue(square(2, false).performLongClick());
        button("Pick all");
        assertEquals(58, EpisodeSquares.pickedCount());
        button("Save");
        assertEquals(GridPicker.MAX_PICKED, runs.get(0).size());
        assertEquals("the rest stay picked", 8, EpisodeSquares.pickedCount());
        button("Save");
        assertEquals(8, runs.get(1).size());
        assertEquals("the list was asked for once", 1, asked.size());
        assertEquals(0, EpisodeSquares.pickedCount());
    }

    @Test public void cancelCallsOffASaveStillLoadingAndClosingTheListDoesNot() {
        slow = true;
        FrameLayout one = square(1, false);
        assertTrue(one.performLongClick());
        button("Save");
        button("Cancel");
        waiting.remove(0).run();
        idle();
        assertTrue(runs.isEmpty());

        assertTrue(one.performLongClick());
        button("Save");
        list.setVisibility(View.GONE);
        View bar = EpisodeSquares.barForTests();
        bar.getViewTreeObserver().dispatchOnGlobalLayout();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(EpisodeSquares.CLOSED_AFTER_MS + 50, TimeUnit.MILLISECONDS);
        assertNull("the bar goes with the list", EpisodeSquares.barForTests());
        assertEquals(0, EpisodeSquares.pickedCount());
        waiting.remove(0).run();
        idle();
        assertEquals(Collections.singletonList(Collections.<Object>singletonList("post 1")), runs);
    }

    @Test public void whatIsTappedWhileTheEpisodesLoadWaitsItsTurnAndACancelledPickAllStaysCancelled() {
        slow = true;
        FrameLayout one = square(1, false);
        assertTrue(one.performLongClick());
        button("Pick all");
        button("Cancel");
        assertTrue(one.performLongClick());
        waiting.remove(0).run();
        idle();
        assertEquals("only the new pick", 1, EpisodeSquares.pickedCount());
        button("Cancel");

        assertTrue(one.performLongClick());
        button("Pick all");
        button("Save");
        button("Save");
        assertTrue(runs.isEmpty());
        waiting.remove(0).run();
        idle();
        assertTrue("one load for all of it", waiting.isEmpty());
        assertEquals("the second tap on Save isn't a second run", 1, runs.size());
        assertEquals(GridPicker.MAX_PICKED, runs.get(0).size());
        assertEquals(8, EpisodeSquares.pickedCount());
    }

    @Test public void withTheSwitchOffASquareIsTikToksAlone() {
        FrameLayout one = square(1, false);
        Settings.SAVE_EPISODES_BUTTON.save(false);
        assertFalse(one.performLongClick());
        bind(one, 1, false);
        assertFalse(one.isLongClickable());
        assertNull(cover(one));
        assertEquals(0, EpisodeSquares.pickedCount());
    }
}
