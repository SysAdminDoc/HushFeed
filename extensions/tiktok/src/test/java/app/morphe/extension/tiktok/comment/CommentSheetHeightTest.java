/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SectionHeadingPreference;
import app.morphe.extension.tiktok.settings.preference.categories.CommentsPreferenceCategory;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What TikTok's comment sheet sizing asks before it picks a height (issue #191). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CommentSheetHeightTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class TestActivity extends PreferenceActivity {
        @Override public void onCreate(android.os.Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        Settings.COMMENTS_FULL_HEIGHT.resetToDefault();
    }

    @Test public void theSwitchStartsOffAndTikTokPicksTheHeight() {
        assertEquals("the patch is in the default selection, so its switch starts off",
                Boolean.FALSE, Settings.COMMENTS_FULL_HEIGHT.defaultValue);
        assertFalse(CommentSheetHeight.openAtFullHeight());
        assertEquals(0, CommentSheetHeight.heightMode(0));
        assertEquals(-1, CommentSheetHeight.heightMode(-1));
        assertEquals(2, CommentSheetHeight.heightMode(2));
    }

    @Test public void switchedOnTheSheetTakesTheFullHeight() {
        Settings.COMMENTS_FULL_HEIGHT.save(true);
        assertTrue(CommentSheetHeight.openAtFullHeight());
        Settings.COMMENTS_FULL_HEIGHT.save(false);
        assertFalse(CommentSheetHeight.openAtFullHeight());
    }

    /** #435: the search icon over the shrunken video sat on the full height sheet's close button. */
    @Test public void atFullHeightTikToksSearchIconOverTheVideoStaysHidden() throws Exception {
        java.lang.reflect.Method shown = CommentSheetHeight.class.getMethod("searchIconShown", int.class);
        assertEquals("off, TikTok's answer stands", 1, shown.invoke(null, 1));
        assertEquals(0, shown.invoke(null, 0));
        Settings.COMMENTS_FULL_HEIGHT.save(true);
        assertEquals("at full height there is no video above the sheet for the icon", 0, shown.invoke(null, 1));
        assertEquals(0, shown.invoke(null, 0));
        PausedProcess.set(true);
        assertEquals("paused, TikTok's answer stands", 1, shown.invoke(null, 1));
    }

    @Test public void switchedOnEveryModeBecomesTheTallOne() {
        Settings.COMMENTS_FULL_HEIGHT.save(true);
        assertEquals("a mode of 0 never asks for the height, so it becomes one that does",
                1, CommentSheetHeight.heightMode(0));
        assertEquals(1, CommentSheetHeight.heightMode(-3));
        // 48.2.1 opens the tall sheet only at exactly 1.
        for (int mode = 1; mode <= 5; mode++) {
            assertEquals(1, CommentSheetHeight.heightMode(mode));
        }
    }

    @Test public void pausedTikTokPicksTheHeightWithTheSwitchOn() {
        Settings.COMMENTS_FULL_HEIGHT.save(true);
        PausedProcess.set(true);
        assertFalse(CommentSheetHeight.openAtFullHeight());
        assertEquals(0, CommentSheetHeight.heightMode(0));
    }

    /**
     * The room from the bottom of the activity's content view up to the status bar, measured
     * here from where the content sits in the window.
     */
    private static int roomUnderStatusBar(android.app.Activity activity) {
        android.view.View content = activity.findViewById(android.R.id.content);
        int[] at = new int[2];
        content.getLocationInWindow(at);
        int bar = app.morphe.extension.tiktok.settings.SystemBarInsets.current(
                activity.getWindow().getDecorView()).top;
        return at[1] + content.getHeight() - Math.max(at[1], bar);
    }

    /** A window root whose bars the test sets, with a content view laid out where the test says. */
    private static final class BarredWindow extends android.widget.FrameLayout {
        final android.widget.FrameLayout content;
        final android.view.WindowInsets insets;

        BarredWindow(int width, int height, int top, int bottom, boolean edgeToEdge) {
            super(org.robolectric.RuntimeEnvironment.getApplication());
            insets = new android.view.WindowInsets.Builder()
                    .setInsets(android.view.WindowInsets.Type.systemBars(),
                            android.graphics.Insets.of(0, top, 0, bottom))
                    .build();
            content = new android.widget.FrameLayout(getContext());
            content.setId(android.R.id.content);
            var params = new android.widget.FrameLayout.LayoutParams(-1, -1);
            if (!edgeToEdge) {
                params.topMargin = top;
                params.bottomMargin = bottom;
            }
            addView(content, params);
            measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY));
            layout(0, 0, width, height);
        }

        @Override public android.view.WindowInsets getRootWindowInsets() {
            return insets;
        }
    }

    /**
     * #556 and #645: with the switch on the sheet stopped short of the status bar by the height of
     * the navigation bar. On an edge-to-edge window the content view, and the sheet with it, runs
     * down behind the navigation bar, so the room is the content less the status bar alone. The
     * numbers are a Pixel 9 Pro XL's and an S25 Ultra's at their default resolution.
     */
    @Test public void fullHeightPutsTheTopAtTheStatusBarsBottomEdge() {
        // Pixel 9 Pro XL: 1344 by 2992, a 150 px status bar, a 72 px gesture bar.
        assertEquals("edge to edge", 2992 - 150, CommentSheetHeight.fullHeight(0, 2992, 150));
        assertEquals("content kept off the bars", 2920 - 150, CommentSheetHeight.fullHeight(150, 2920, 150));
        // S25 Ultra at 1080 by 2340: a 110 px status bar over a 48 px gesture bar or 132 px of buttons.
        assertEquals("edge to edge, behind either bar", 2340 - 110, CommentSheetHeight.fullHeight(0, 2340, 110));
        assertEquals("buttons, content kept off the bars", 2208 - 110, CommentSheetHeight.fullHeight(110, 2208, 110));
        assertEquals("gesture bar, content kept off the bars", 2292 - 110, CommentSheetHeight.fullHeight(110, 2292, 110));
        // The top never goes above the content, and no status bar leaves the content's own top.
        assertEquals(2340 - 200, CommentSheetHeight.fullHeight(200, 2340, 110));
        assertEquals(2340, CommentSheetHeight.fullHeight(0, 2340, 0));
        assertEquals(2340, CommentSheetHeight.fullHeight(0, 2340, -4));
    }

    @Test @Config(sdk = 35) public void theRoomRunsFromTheContentsBottomToTheStatusBar() {
        assertEquals("Pixel 9 Pro XL edge to edge: the gesture bar stays under the sheet",
                2992 - 150, CommentSheetHeight.roomIn(new BarredWindow(1344, 2992, 150, 72, true)));
        assertEquals("Pixel 9 Pro XL with the content kept off the bars",
                2992 - 72 - 150, CommentSheetHeight.roomIn(new BarredWindow(1344, 2992, 150, 72, false)));
        assertEquals("S25 Ultra edge to edge with three buttons",
                2340 - 110, CommentSheetHeight.roomIn(new BarredWindow(1080, 2340, 110, 132, true)));
        assertEquals("S25 Ultra edge to edge with the gesture bar",
                2340 - 110, CommentSheetHeight.roomIn(new BarredWindow(1080, 2340, 110, 48, true)));
        assertEquals("S25 Ultra with the content kept off the bars",
                2340 - 132 - 110, CommentSheetHeight.roomIn(new BarredWindow(1080, 2340, 110, 132, false)));
        assertEquals("not laid out", 0, CommentSheetHeight.roomIn(
                new android.widget.FrameLayout(org.robolectric.RuntimeEnvironment.getApplication())));
        assertEquals(0, CommentSheetHeight.roomIn(null));
    }

    @Test public void theFullHeightStopsAtTheSystemBars() {
        // #261: TikTok's full height can be the display's whole height, status bar and all.
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup().visible()) {
            var activity = controller.get();
            var decor = activity.getWindow().getDecorView();
            decor.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(1600, android.view.View.MeasureSpec.EXACTLY));
            decor.layout(0, 0, 720, 1600);
            int room = roomUnderStatusBar(activity);

            assertEquals("a height past the bars is trimmed to the room between them",
                    room, CommentSheetHeight.belowStatusBar(activity, 1600 + 80));
            assertEquals("a height that fits is left alone",
                    room - 1, CommentSheetHeight.belowStatusBar(activity, room - 1));
            // A wrapped context is the activity's all the same.
            assertEquals(room, CommentSheetHeight.belowStatusBar(
                    new android.content.ContextWrapper(activity), 5000));
        }
    }

    @Test public void theSecondPassGivesThePanelTheRoomOnlyWithTheSwitchOn() {
        // #261: the second sizing pass wrote 68 percent over the full height on a cold start.
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup().visible()) {
            var activity = controller.get();
            var decor = activity.getWindow().getDecorView();
            decor.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(1600, android.view.View.MeasureSpec.EXACTLY));
            decor.layout(0, 0, 720, 1600);
            int room = roomUnderStatusBar(activity);
            var panel = new android.widget.LinearLayout(activity);
            int share = (int) (1600 * 0.68f);

            assertEquals("off, TikTok's share stands", share, CommentSheetHeight.panelHeight(panel, share));
            Settings.COMMENTS_FULL_HEIGHT.save(true);
            assertEquals("on, the panel gets the room between the bars", room, CommentSheetHeight.panelHeight(panel, share));
            assertEquals("no panel, TikTok's share stands", share, CommentSheetHeight.panelHeight(null, share));
            assertEquals("no window to measure, TikTok's share stands", share, CommentSheetHeight.panelHeight(
                    new android.widget.LinearLayout(org.robolectric.RuntimeEnvironment.getApplication()), share));
            PausedProcess.set(true);
            assertEquals("paused, TikTok's share stands", share, CommentSheetHeight.panelHeight(panel, share));
        }
    }

    @Test public void aPanelBuiltOnTheApplicationStillFindsTheWindow() {
        // #261 on the S22: the panel's context led to no activity, so the share stood on a cold start.
        Utils.setActivity(null);
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup().visible()) {
            var activity = controller.get();
            var decor = activity.getWindow().getDecorView();
            decor.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(1600, android.view.View.MeasureSpec.EXACTLY));
            decor.layout(0, 0, 720, 1600);
            int room = roomUnderStatusBar(activity);
            int share = (int) (1600 * 0.68f);
            var application = org.robolectric.RuntimeEnvironment.getApplication();
            Settings.COMMENTS_FULL_HEIGHT.save(true);

            var attached = new android.widget.LinearLayout(application);
            activity.<android.view.ViewGroup>findViewById(android.R.id.content).addView(attached);
            assertEquals("in the window, through its root", room, CommentSheetHeight.panelHeight(attached, share));

            var loose = new android.widget.LinearLayout(application);
            assertEquals("no window and no activity, TikTok's share stands", share, CommentSheetHeight.panelHeight(loose, share));
            Utils.setActivity(activity);
            assertEquals("not in a window yet, through the activity in front", room, CommentSheetHeight.panelHeight(loose, share));
        } finally {
            Utils.setActivity(null);
        }
    }

    @Test public void withNoWindowTheSiblingsHeightStands() {
        assertEquals(2000, CommentSheetHeight.belowStatusBar(null, 2000));
        assertEquals(2000, CommentSheetHeight.belowStatusBar(
                org.robolectric.RuntimeEnvironment.getApplication(), 2000));
    }

    @Test public void theSwitchIsReachable() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.commentsFullHeightEnabled = true;
            assertTrue(CommentsPreferenceCategory.isAvailable());
            PreferenceScreen screen = activity.getPreferenceManager().createPreferenceScreen(activity);
            CommentsPreferenceCategory category = new CommentsPreferenceCategory(activity, screen);
            assertNotNull(screen.findPreference("comments_full_height"));
            // With only this patch in the APK, the row still opens under its own heading.
            String heading = null;
            boolean found = false;
            for (int index = 0; index < category.getPreferenceCount() && !found; index++) {
                Preference row = category.getPreference(index);
                if (row instanceof SectionHeadingPreference) heading = String.valueOf(row.getTitle());
                found = "comments_full_height".equals(row.getKey());
            }
            assertTrue("the row is not a direct child of the Comments page", found);
            assertEquals("the row sits under the wrong heading", "Reading", heading);
        } finally {
            SettingsStatus.commentsFullHeightEnabled = false;
        }
    }
}
