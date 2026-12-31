/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.InterfacePreferenceCategory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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

/** Find song and Translate beside the play icon of a paused video (#765). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h780dp-xxhdpi")
public class PausedVideoButtonsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout cell;
    private View icon;

    /** A feed cell with TikTok's 60dp play icon in the middle of it, as a pause leaves it. */
    @Before public void setUp() {
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = controller.get();
        cell = new FrameLayout(activity);
        icon = new View(activity);
        cell.addView(icon, new FrameLayout.LayoutParams(180, 180, Gravity.CENTER));
        activity.setContentView(cell);
        Settings.PAUSED_FIND_SONG.save(true);
        Settings.PAUSED_TRANSLATE.save(true);
        idle();
    }

    @After public void tearDown() {
        controller.close();
        Settings.PAUSED_FIND_SONG.save(false);
        Settings.PAUSED_TRANSLATE.save(false);
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private ViewGroup content() {
        return activity.findViewById(android.R.id.content);
    }

    private PausedVideoButtons.Row row() {
        PausedVideoButtons.Row found = null;
        for (int i = 0; i < content().getChildCount(); i++) {
            if (content().getChildAt(i) instanceof PausedVideoButtons.Row row) {
                assertNull("two rows at once", found);
                found = row;
            }
        }
        return found;
    }

    private PausedVideoButtons.Row pause() {
        PausedVideoButtons.shown(icon);
        idle();
        PausedVideoButtons.Row row = row();
        if (row != null) row.onPreDraw();
        return row;
    }

    private static int middle(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return at[0] + view.getWidth() / 2;
    }

    @Test public void theButtonsStandEitherSideOfThePlayIcon() {
        PausedVideoButtons.Row row = pause();
        assertNotNull(row);
        View song = row.getChildAt(0);
        View translate = row.getChildAt(2);
        assertEquals("Find song", song.getContentDescription().toString());
        assertEquals("Translate", translate.getContentDescription().toString());
        assertEquals("the pair is centered on the icon", middle(icon), middle(row), 1);
        int[] iconAt = new int[2];
        int[] at = new int[2];
        icon.getLocationInWindow(iconAt);
        song.getLocationInWindow(at);
        assertTrue("Find song is left of the icon", at[0] + song.getWidth() <= iconAt[0]);
        translate.getLocationInWindow(at);
        assertTrue("Translate is right of it", at[0] >= iconAt[0] + icon.getWidth());
        // The round part is level with the icon, with the name under it.
        View chip = ((ViewGroup) translate).getChildAt(0);
        chip.getLocationInWindow(at);
        assertEquals(iconAt[1] + icon.getHeight() / 2, at[1] + chip.getHeight() / 2, 1);
        assertEquals("Translate", ((TextView) ((ViewGroup) translate).getChildAt(1)).getText().toString());
    }

    /** White names with a shadow were next to unreadable over a white picture. */
    @Test public void theNamesReadOverAWhitePicture() {
        PausedVideoButtons.Row row = pause();
        for (int side : new int[]{0, 2}) {
            TextView name = (TextView) ((ViewGroup) row.getChildAt(side)).getChildAt(1);
            assertTrue(name.getText() + " has nothing behind it", name.getBackground() instanceof GradientDrawable);
            int band = ((GradientDrawable) name.getBackground()).getColor().getDefaultColor();
            assertEquals("the band is black", 0, band & 0xffffff);
            assertEquals("the name is white", Color.WHITE, name.getCurrentTextColor());
            // Black at that alpha over white leaves a grey, and the name is white on it.
            double grey = 1 - Color.alpha(band) / 255.0;
            double contrast = 1.05 / (Math.pow((grey + 0.055) / 1.055, 2.4) + 0.05);
            assertTrue(name.getText() + " over white is " + contrast + ":1", contrast >= 4.5);
        }
    }

    @Test public void theyKeepClearOfTheRightColumn() {
        PausedVideoButtons.Row row = pause();
        int[] at = new int[2];
        row.getLocationInWindow(at);
        // TikTok's column takes the last 60dp or so of a 360dp screen.
        assertTrue("right edge " + (at[0] + row.getWidth()), at[0] + row.getWidth() <= (360 - 60) * 3);
        assertTrue(at[0] >= 0);
    }

    @Test public void oneSwitchLeavesTheOtherButtonWhereItWas() {
        int both = middle(pause().getChildAt(2));
        Settings.PAUSED_FIND_SONG.save(false);
        PausedVideoButtons.Row row = pause();
        assertEquals(View.INVISIBLE, row.getChildAt(0).getVisibility());
        assertEquals(View.VISIBLE, row.getChildAt(2).getVisibility());
        assertEquals(both, middle(row.getChildAt(2)));
    }

    @Test public void bothSwitchesOffAddNothing() {
        Settings.PAUSED_FIND_SONG.save(false);
        Settings.PAUSED_TRANSLATE.save(false);
        assertNull(pause());
        assertFalse("both start off", Settings.PAUSED_FIND_SONG.defaultValue || Settings.PAUSED_TRANSLATE.defaultValue);
    }

    @Test public void aTapOnThePlayIconGoesThroughToTikTok() {
        boolean[] played = {false};
        cell.setOnClickListener(view -> played[0] = true);
        PausedVideoButtons.Row row = pause();
        long now = SystemClock.uptimeMillis();
        int[] at = new int[2];
        icon.getLocationInWindow(at);
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent touch = MotionEvent.obtain(now, now, action, at[0] + 90, at[1] + 90, 0);
            activity.getWindow().getDecorView().dispatchTouchEvent(touch);
            touch.recycle();
        }
        idle();
        assertTrue("the gap took the tap", played[0]);
        assertNotNull(row.getParent());
    }

    @Test public void theyFollowTheIconAndLeaveWithIt() {
        PausedVideoButtons.Row row = pause();
        // A swipe drags the cell, and the icon with it.
        cell.setTranslationY(-300);
        row.onPreDraw();
        int[] iconAt = new int[2];
        int[] chipAt = new int[2];
        icon.getLocationInWindow(iconAt);
        View chip = ((ViewGroup) row.getChildAt(0)).getChildAt(0);
        chip.getLocationInWindow(chipAt);
        assertEquals(iconAt[1] + icon.getHeight() / 2, chipAt[1] + chip.getHeight() / 2, 1);

        icon.setVisibility(View.GONE);
        row.onPreDraw();
        assertEquals("out of sight at once", View.INVISIBLE, row.getVisibility());
        idle();
        assertNull("and out of the tree", row());
    }

    @Test public void theyLeaveOnceTheVideoIsSwipedAway() {
        PausedVideoButtons.Row row = pause();
        cell.setTranslationY(-content().getHeight());
        row.onPreDraw();
        idle();
        assertNull(row());
    }

    /** Hide the pause icon keeps the icon VISIBLE at no alpha, and the buttons still belong there. */
    @Test public void aHiddenPauseIconStillGetsThem() {
        icon.setAlpha(0f);
        PausedVideoButtons.Row row = pause();
        row.onPreDraw();
        idle();
        assertNotNull(row());
        assertEquals(View.VISIBLE, row().getVisibility());
    }

    @Test public void aSecondPauseReplacesTheFirstRow() {
        PausedVideoButtons.Row first = pause();
        PausedVideoButtons.Row second = pause();
        assertNotNull(second);
        assertNull("the first row stayed", first.getParent());
    }

    /** A video with what TikTok suggests searching for on it, by its own getters. */
    public static final class Suggesting {
        private final List<Object> places;

        Suggesting(Object... places) { this.places = Arrays.asList(places); }
        public String getAid() { return "suggesting"; }
        /** The item TikTok hands the video tracker holds the video. */
        public Object getAweme() { return this; }
        public Object getCommentSuggestWordList() { return this; }
        public List<Object> getSuggestWords() { return places; }
    }

    public static final class Place {
        private final String scene;
        private final List<Object> words = new ArrayList<>();

        Place(String scene, String... words) {
            this.scene = scene;
            for (String word : words) this.words.add(new Word(word));
        }

        public String getScene() { return scene; }
        public List<Object> getWords() { return words; }
    }

    public static final class Word {
        private final String word;

        Word(String word) { this.word = word; }
        public String getWord() { return word; }
    }

    @Test public void theWordsAreTheStripsOwnBeforeAnyOther() {
        assertEquals("cat videos", PausedVideoButtons.suggested(new Suggesting(
                new Place("comment_top", "funny cats"), new Place("feed_bar", " cat videos ", "dog videos"))));
        assertEquals("funny cats", PausedVideoButtons.suggested(new Suggesting(
                new Place("feed_bar"), new Place("comment_top", "funny cats"))));
        assertNull(PausedVideoButtons.suggested(new Suggesting()));
        assertNull(PausedVideoButtons.suggested(null));
    }

    private TextView words() {
        for (int i = 0; i < content().getChildCount(); i++) {
            if (content().getChildAt(i) instanceof TextView words) return words;
        }
        return null;
    }

    private static void tracker(String name, Object argument, Class<?>... types) throws Exception {
        Method method = CurrentVideoAuthor.class.getDeclaredMethod(name, types);
        method.setAccessible(true);
        if (types.length == 0) method.invoke(null);
        else method.invoke(null, argument);
    }

    @Test public void theSuggestedSearchStandsUnderTheIconAndOpensTikToksSearch() throws Exception {
        Settings.PAUSED_FIND_SONG.save(false);
        Settings.PAUSED_TRANSLATE.save(false);
        Settings.PAUSED_SEARCH_WORDS.save(true);
        PausedVideoButtons.Row row = pause();
        assertNull("nothing suggested on this one, so nothing shows", row);

        tracker("update", new Suggesting(new Place("feed_bar", "cats & dogs")), Object.class);
        tracker("onPlaying", "suggesting", String.class);
        try {
            row = pause();
            assertNotNull(row);
            TextView words = words();
            assertEquals("Search · cats & dogs", words.getText().toString());
            assertEquals("centered on the icon", middle(icon), middle(words), 1);
            int[] iconAt = new int[2], at = new int[2];
            icon.getLocationInWindow(iconAt);
            words.getLocationInWindow(at);
            assertTrue("below the icon", at[1] >= iconAt[1] + icon.getHeight());

            words.performClick();
            Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals("cats & dogs", opened.getData().getQueryParameter("keyword"));
            assertEquals("only this app", activity.getPackageName(), opened.getPackage());

            icon.setVisibility(View.GONE);
            row.onPreDraw();
            idle();
            assertNull("they leave with the icon", words());
        } finally {
            tracker("resetForTests", null);
            Settings.PAUSED_SEARCH_WORDS.save(false);
        }
    }

    @Test public void onlyThePatchOffersTheSwitches() {
        try (var screen = Robolectric.buildActivity(SettingsScreen.class).setup()) {
            SettingsScreen page = screen.get();
            for (boolean on : new boolean[]{false, true}) {
                SettingsStatus.pausedVideoButtonsEnabled = on;
                PreferenceScreen rows = page.getPreferenceManager().createPreferenceScreen(page);
                new InterfacePreferenceCategory(page, rows);
                assertEquals(on, rows.findPreference(Settings.PAUSED_FIND_SONG.key) != null);
                assertEquals(on, rows.findPreference(Settings.PAUSED_TRANSLATE.key) != null);
                assertEquals(on, rows.findPreference(Settings.PAUSED_SEARCH_WORDS.key) != null);
            }
        } finally {
            SettingsStatus.pausedVideoButtonsEnabled = false;
        }
    }

    public static class SettingsScreen extends PreferenceActivity {
        @Override protected void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }
}
