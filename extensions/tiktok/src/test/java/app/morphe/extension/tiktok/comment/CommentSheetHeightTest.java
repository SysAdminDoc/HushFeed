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
        Settings.COMMENT_SHEET_HEIGHT.resetToDefault();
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

    /** #791: over a shorter sheet TikTok grew a wide video past both sides of the screen. */
    @Test public void aSheetSizedHereAsksForAWholePictureAboveIt() {
        for (int asked : new int[] {-1, 0, 24}) assertEquals("TikTok's height", asked, CommentSheetHeight.sideSpace(asked));
        Settings.COMMENT_SHEET_HEIGHT.save("60");
        assertEquals(1, CommentSheetHeight.sideSpace(-1));
        assertEquals(1, CommentSheetHeight.sideSpace(0));
        assertEquals("a sheet that asks for its own room keeps it", 24, CommentSheetHeight.sideSpace(24));
        PausedProcess.set(true);
        try {
            assertEquals("paused", -1, CommentSheetHeight.sideSpace(-1));
        } finally {
            PausedProcess.set(false);
        }
    }

    /** #791: a landscape video has its own code for going up, with a flag in place of the room beside it. */
    @Test public void aSheetSizedHereKeepsALandscapeVideoItsOwnSize() {
        assertTrue("TikTok's height", CommentSheetHeight.growsPastTheSides(true));
        assertFalse(CommentSheetHeight.growsPastTheSides(false));
        Settings.COMMENT_SHEET_HEIGHT.save("60");
        assertFalse(CommentSheetHeight.growsPastTheSides(true));
        PausedProcess.set(true);
        try {
            assertTrue("paused", CommentSheetHeight.growsPastTheSides(true));
        } finally {
            PausedProcess.set(false);
        }
    }

    @Test public void switchedOnEveryModeBecomesTheTallOne() {
        Settings.COMMENTS_FULL_HEIGHT.save(true);
        assertEquals("a mode of 0 never asks for the height, so it becomes one that does",
                1, CommentSheetHeight.heightMode(0));
        assertEquals(1, CommentSheetHeight.heightMode(-3));
        // 48.4.2 opens the tall sheet only at exactly 1.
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
     * The S22 on 48.2.1: with the switch on, the sheet's top went up to the status bar while the
     * list kept a fixed 430 dp and the comment box sat over a blank strip, since the panel fills
     * with the list only under its header anchor flag. Sized here, the flag reads set.
     */
    @Test public void aSheetSizedHereFillsItsPanelWithTheList() throws Exception {
        java.lang.reflect.Method fills = CommentSheetHeight.class.getMethod("fillsPanel", int.class);
        assertEquals("off, TikTok's flag stands", 0, fills.invoke(null, 0));
        assertEquals(1, fills.invoke(null, 1));
        Settings.COMMENTS_FULL_HEIGHT.save(true);
        assertEquals(1, fills.invoke(null, 0));
        assertEquals(1, fills.invoke(null, 1));
        Settings.COMMENTS_FULL_HEIGHT.save(false);
        Settings.COMMENT_SHEET_HEIGHT.save("50");
        assertEquals("a picked height fills the panel too", 1, fills.invoke(null, 0));
        PausedProcess.set(true);
        assertEquals("paused, TikTok's flag stands", 0, fills.invoke(null, 0));
    }

    /**
     * The S22 on 48.2.1: a height switched on in settings only showed after a restart, since
     * TikTok sizes the panel again on a new video only under its expand button experiment. The
     * bind sizes it again while the sheet is sized here, and once more after, so TikTok's own
     * height comes back on the next open too.
     */
    @Test public void aHeightSwitchedInSettingsShowsOnTheNextOpen() throws Exception {
        java.lang.reflect.Method again = CommentSheetHeight.class.getMethod("resizeOnBind");
        try {
            again.invoke(null);
            assertEquals("off, the bind leaves TikTok's sizing alone", false, again.invoke(null));
            Settings.COMMENTS_FULL_HEIGHT.save(true);
            assertEquals(true, again.invoke(null));
            assertEquals("every bind while it's on", true, again.invoke(null));
            Settings.COMMENTS_FULL_HEIGHT.save(false);
            assertEquals("the first bind after it goes off gives TikTok's height back", true, again.invoke(null));
            assertEquals(false, again.invoke(null));
            Settings.COMMENT_SHEET_HEIGHT.save("70");
            assertEquals("a picked height", true, again.invoke(null));
            PausedProcess.set(true);
            assertEquals("paused, one more for TikTok's height", true, again.invoke(null));
            assertEquals(false, again.invoke(null));
        } finally {
            PausedProcess.set(false);
            Settings.COMMENTS_FULL_HEIGHT.resetToDefault();
            Settings.COMMENT_SHEET_HEIGHT.resetToDefault();
            again.invoke(null);
            again.invoke(null);
        }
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

    /** #666: the height choice starts on TikTok's own height and changes nothing until one is picked. */
    @Test public void theHeightChoiceStartsOnTikToksHeight() {
        assertEquals("off", Settings.COMMENT_SHEET_HEIGHT.defaultValue);
        assertEquals(0, CommentSheetHeight.share());
        assertFalse(CommentSheetHeight.openAtFullHeight());
        assertEquals(0, CommentSheetHeight.heightMode(0));
        assertEquals(1, CommentSheetHeight.searchIconShown(1));
    }

    /**
     * #666: a height picked in Comment sheet height opens the sheet at that share of the room
     * under the status bar, through every place the full height goes through: the pixels method,
     * the mode that reaches it, the second sizing pass and the input check's write.
     */
    @Test public void aPickedHeightOpensTheSheetAtThatShareOfTheRoom() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup().visible()) {
            var activity = controller.get();
            var decor = activity.getWindow().getDecorView();
            decor.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(1600, android.view.View.MeasureSpec.EXACTLY));
            decor.layout(0, 0, 720, 1600);
            int room = roomUnderStatusBar(activity);
            var panel = new android.widget.LinearLayout(activity);
            int tikTok = (int) (1600 * 0.68f);

            Settings.COMMENT_SHEET_HEIGHT.save("50");
            assertEquals(50, CommentSheetHeight.share());
            assertTrue("the pixels method hands the sizing over", CommentSheetHeight.openAtFullHeight());
            assertEquals("a mode of 0 never reaches the pixels method", 1, CommentSheetHeight.heightMode(0));
            assertEquals("half the room, not half the display", room / 2,
                    CommentSheetHeight.belowStatusBar(activity, 1600 + 80));
            assertEquals("the second pass and the input check write the same height", room / 2,
                    CommentSheetHeight.panelHeight(panel, tikTok));
            assertEquals("video still shows above half a screen of comments, so its search icon stays",
                    1, CommentSheetHeight.searchIconShown(1));

            Settings.COMMENT_SHEET_HEIGHT.save("40");
            assertEquals("shorter than TikTok's own two thirds", room * 40 / 100,
                    CommentSheetHeight.panelHeight(panel, tikTok));
            assertTrue(room * 40 / 100 < tikTok);

            Settings.COMMENT_SHEET_HEIGHT.save("90");
            assertEquals(room * 90 / 100, CommentSheetHeight.belowStatusBar(activity, 5000));
            assertEquals("only a strip of video is left for the icon to sit on",
                    0, CommentSheetHeight.searchIconShown(1));

            Settings.COMMENTS_FULL_HEIGHT.save(true);
            assertEquals("the full height switch wins while it is on", room,
                    CommentSheetHeight.belowStatusBar(activity, 5000));
            assertEquals(room, CommentSheetHeight.panelHeight(panel, tikTok));
            Settings.COMMENTS_FULL_HEIGHT.save(false);

            PausedProcess.set(true);
            assertFalse("paused, TikTok picks the height", CommentSheetHeight.openAtFullHeight());
            assertEquals(0, CommentSheetHeight.heightMode(0));
            assertEquals(tikTok, CommentSheetHeight.panelHeight(panel, tikTok));
            assertEquals(1, CommentSheetHeight.searchIconShown(1));
        }
    }

    /** #666: a saved value that is no height on the list leaves the sheet to TikTok. */
    @Test public void aSavedHeightThatCantBeRightLeavesTikToksHeight() {
        assertEquals(0, CommentSheetHeight.shareOf(null));
        assertEquals(0, CommentSheetHeight.shareOf(""));
        assertEquals(0, CommentSheetHeight.shareOf("off"));
        assertEquals(0, CommentSheetHeight.shareOf("tall"));
        assertEquals("too short to hold the comment box", 0, CommentSheetHeight.shareOf("5"));
        assertEquals(0, CommentSheetHeight.shareOf("-50"));
        assertEquals(0, CommentSheetHeight.shareOf("150"));
        assertEquals(40, CommentSheetHeight.shareOf("40"));
        assertEquals(90, CommentSheetHeight.shareOf(" 90 "));

        assertEquals(1000, CommentSheetHeight.sized(2000, 50));
        assertEquals("all of it at 100", 2000, CommentSheetHeight.sized(2000, 100));
        assertEquals("no share, no change", 2000, CommentSheetHeight.sized(2000, 0));
        assertEquals("no room to share out", 0, CommentSheetHeight.sized(0, 50));
        assertEquals("a tall tablet doesn't overflow an int", Integer.MAX_VALUE / 100 * 90,
                CommentSheetHeight.sized(Integer.MAX_VALUE / 100 * 100, 90));

        Settings.COMMENT_SHEET_HEIGHT.save("sideways");
        assertFalse(CommentSheetHeight.openAtFullHeight());
        assertEquals(2, CommentSheetHeight.heightMode(2));
    }

    /** #666: the choice sits right under the switch, lists its heights, and says which one wins. */
    @Test public void theHeightChoiceSitsRightUnderTheSwitch() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.commentsFullHeightEnabled = true;
            PreferenceScreen screen = activity.getPreferenceManager().createPreferenceScreen(activity);
            CommentsPreferenceCategory category = new CommentsPreferenceCategory(activity, screen);
            int toggle = -1;
            int choice = -1;
            for (int index = 0; index < category.getPreferenceCount(); index++) {
                String key = category.getPreference(index).getKey();
                if ("comments_full_height".equals(key)) toggle = index;
                if ("comment_sheet_height".equals(key)) choice = index;
            }
            assertTrue("no Comment sheet height row on the Comments page", choice >= 0);
            assertEquals("the choice is not the row under the switch", toggle + 1, choice);

            var row = (android.preference.ListPreference) category.getPreference(choice);
            assertEquals("Comment sheet height", String.valueOf(row.getTitle()));
            assertEquals(java.util.Arrays.asList("off", "40", "50", "60", "70", "80", "90"),
                    java.util.Arrays.asList(row.getEntryValues()));
            assertEquals("TikTok's height", String.valueOf(row.getEntries()[0]));
            assertEquals("it starts on TikTok's height", "off", row.getValue());
            String summary = String.valueOf(row.getSummary());
            assertTrue(summary, summary.startsWith("TikTok's height"));
            assertTrue(summary, summary.contains("Open the comments at full height wins while it's on."));

            // A label with a percent sign goes into the summary as it is, with the note under it.
            row.setValue("70");
            assertTrue(String.valueOf(row.getSummary()), String.valueOf(row.getSummary()).startsWith("70%"));
            // Every share on the list is one the sizing takes.
            for (CharSequence value : row.getEntryValues()) {
                if ("off".contentEquals(value)) continue;
                assertEquals(value.toString(), Integer.parseInt(value.toString()),
                        CommentSheetHeight.shareOf(value.toString()));
            }
        } finally {
            SettingsStatus.commentsFullHeightEnabled = false;
            Settings.COMMENT_SHEET_HEIGHT.resetToDefault();
        }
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
