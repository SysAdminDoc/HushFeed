/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.navigation.BottomBarLayout;
import app.morphe.extension.tiktok.navigation.BottomTabIcons;
import app.morphe.extension.tiktok.navigation.NavigationTabsFilter;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** Dragging buttons on, along and off the bar in Modify bottom bar. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w400dp-h900dp")
public class BottomBarEditorPreferenceTest {
    private ActivityController<Activity> owner;
    private BottomBarEditorPreference row;
    private BottomBarEditorView editor;
    private AlertDialog dialog;

    /** The row on a page of its own, which its dialog needs. */
    @SuppressWarnings("deprecation")
    static BottomBarEditorPreference row(Activity activity) {
        android.preference.PreferenceFragment host = new Host();
        activity.getFragmentManager().beginTransaction().add(host, null).commitNow();
        android.preference.PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(activity);
        BottomBarEditorPreference row = new BottomBarEditorPreference(activity);
        screen.addPreference(row);
        return row;
    }

    @SuppressWarnings("deprecation")
    public static class Host extends android.preference.PreferenceFragment {
    }

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        reset();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", true);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "discoverTabEnabled", true);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomTabIconsEnabled", true);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomTabLabelsEnabled", true);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomBarHeightEnabled", true);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "hideReadReceiptsEnabled", true);
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        Utils.setContext(owner.get());
        row = row(owner.get());
        row.showDialog(null);
        dialog = (AlertDialog) row.getDialog();
        editor = row.editorForTests();
        layOut();
    }

    @After public void tearDown() {
        if (dialog.isShowing()) dialog.dismiss();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", false);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "discoverTabEnabled", false);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomTabIconsEnabled", false);
        reset();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomTabLabelsEnabled", false);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomBarHeightEnabled", false);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "hideReadReceiptsEnabled", false);
        owner.pause().stop().destroy();
    }

    private static void reset() {
        for (Setting<?> setting : BottomBarLayout.settings()) setting.resetToDefault();
        Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.resetToDefault();
        Settings.BOTTOM_TAB_ICON_STYLE.resetToDefault();
        Settings.BOTTOM_BAR_HEIGHT.resetToDefault();
        Settings.HIDE_TAB_BADGES.resetToDefault();
        for (Setting<?> setting : BottomBarBehavior.settings(RuntimeEnvironment.getApplication()).keySet()) setting.resetToDefault();
        NavigationTabsFilter.bottomTabsForTests(Collections.emptyList(), Collections.emptyList());
    }

    @Test public void opensOnTikToksBarWithTheRestAbove() {
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");
        for (String key : BottomBarLayout.all()) assertTrue(key, tile(key).getWidth() > 0);
        assertTrue(String.valueOf(row.getSummary()).endsWith("On the bar: Home, Friends, Create, Inbox, Profile"));
    }

    @Test public void aButtonDraggedOntoTheBarGoesWhereItsDropped() {
        drag("search", 2, 6, true);
        assertBar("HOME", "FRIENDS", "search", "PUBLISH", "INBOX", "PROFILE");
        drag("like", 6, 7, true);
        assertBar("HOME", "FRIENDS", "search", "PUBLISH", "INBOX", "PROFILE", "like");
        assertEquals("Shows on Home and Friends, where the videos are.", editor.status().toString());
    }

    @Test public void aButtonOnTheBarMovesAlongItAndComesOff() {
        drag("PROFILE", 0, 5, true);
        assertBar("PROFILE", "HOME", "FRIENDS", "PUBLISH", "INBOX");
        dragOff("FRIENDS");
        assertBar("PROFILE", "HOME", "PUBLISH", "INBOX");
        assertFalse("it isn't back among the others", onBar("FRIENDS"));
    }

    @Test public void homeMovesButStaysOnTheBar() {
        dragOff("HOME");
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");
        assertEquals("Home has to stay on the bar. You can still move it.", editor.status().toString());
        assertFalse(act("HOME", "Take off the bar"));
        drag("HOME", 4, 5, true);
        assertBar("FRIENDS", "PUBLISH", "INBOX", "PROFILE", "HOME");
    }

    @Test public void aWayBackToTheSettingsStays() {
        dragOff("PROFILE");
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");
        assertEquals("Keep Profile or Settings on the bar. They lead back to these settings.", editor.status().toString());
    }

    @Test public void shopTakesTheSpotFriendsHad() {
        drag("MALL", 4, 5, true);
        assertBar("HOME", "PUBLISH", "INBOX", "PROFILE", "MALL");
        assertTrue(editor.status().toString().endsWith("This takes the place of Friends."));
    }

    @Test public void aDragCutShortChangesNothing() {
        drag("search", 0, 6, false);
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");
        assertFalse(onBar("search"));
    }

    @Test public void aTapAddsAtTheEndAndTalkBackCanMoveAndRemove() {
        assertTrue(tile("search").performClick());
        layOut();
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE", "search");
        assertTrue(act("search", "Move left"));
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "search", "PROFILE");
        assertTrue(act("INBOX", "Take off the bar"));
        assertBar("HOME", "FRIENDS", "PUBLISH", "search", "PROFILE");
        assertFalse("the first button offers to go further left", act("HOME", "Move left"));
    }

    @Test public void saveKeepsTheBarAndCancelDoesNot() throws Exception {
        drag("search", 0, 6, true);
        assertEquals("", Settings.BOTTOM_BAR_ORDER.get());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertFalse(dialog.isShowing());
        assertEquals("search,HOME,FRIENDS,PUBLISH,INBOX,PROFILE", Settings.BOTTOM_BAR_ORDER.get());
        assertTrue(Settings.SEARCH_BOTTOM_TAB.get());
        assertTrue(String.valueOf(row.getSummary()).contains("On the bar: Search, Home"));
    }

    @Test public void everyChangeAsksForARestart() throws Exception {
        java.util.Set<String> pending = AbstractPreferenceFragment.restartPending;
        pending.clear();
        try {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            idle();
            assertFalse("nothing changed", pending.contains(Settings.BOTTOM_BAR_ORDER.key));
            row.showDialog(null);
            dialog = (AlertDialog) row.getDialog();
            editor = row.editorForTests();
            save("search");
            assertTrue(pending.contains(Settings.BOTTOM_BAR_ORDER.key));
        } finally {
            pending.clear();
        }
    }

    @Test public void aButtonIsRenamedByATapAndSavedWithTheBar() throws Exception {
        editor.setRenaming(true);
        layOut();
        assertEquals("Tap a button to change its name.", editor.status().toString());
        rename("INBOX", "Mail");
        rename("search", "Find");
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");
        assertEquals("Mail", tile("INBOX").getContentDescription());
        drag("INBOX", 0, 5, true);
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");
        tile("PUBLISH").performClick();
        assertEquals("TikTok shows no name under this button.", editor.status().toString());
        editor.setRenaming(false);
        layOut();
        assertEquals("", Settings.BOTTOM_TAB_NAME_INBOX.get());
        save("search");
        assertEquals("Mail", Settings.BOTTOM_TAB_NAME_INBOX.get());
        assertEquals("search=Find", Settings.BOTTOM_BAR_NAMES.get());
        assertTrue(String.valueOf(row.getSummary()).endsWith("Mail, Profile, Find"));
    }

    @Test public void resetInTheNameDialogTakesTheNameAwayAndCloses() {
        editor.setRenaming(true);
        layOut();
        tile("INBOX").performClick();
        AlertDialog asks = (AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertFalse("there's no name to reset", asks.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled());
        asks.dismiss();
        rename("INBOX", "Mail");
        rename("HOME", "Start");
        tile("INBOX").performClick();
        asks = (AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(asks.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled());
        asks.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        layOut();
        assertFalse(asks.isShowing());
        assertEquals(Collections.singletonMap("HOME", "Start"), editor.names());
        assertEquals("Inbox", tile("INBOX").getContentDescription());
    }

    private void rename(String key, String name) {
        assertTrue(tile(key).performClick());
        AlertDialog asks = (AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        ((android.widget.EditText) asks.findViewById(android.R.id.edit)).setText(name);
        asks.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        layOut();
    }

    @Test public void theHeightIsPickedFromItsFiveAndSavedWithTheBar() throws Exception {
        ViewGroup choice = editor.findViewWithTag(Settings.BOTTOM_BAR_HEIGHT.key);
        android.widget.TextView title = (android.widget.TextView) ((ViewGroup) choice.getChildAt(0)).getChildAt(0);
        AlertDialog help = help(title);
        assertTrue("its picture", RowMarks.picture(help) != null);
        help.dismiss();
        assertEquals("Bottom bar height, TikTok default", choice.getContentDescription());
        assertTrue(choice.performClick());
        idle();
        AlertDialog asks = (AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertEquals(5, asks.getListView().getCount());
        assertEquals(2, asks.getListView().getCheckedItemPosition());
        Shadows.shadowOf(asks.getListView()).performItemClick(4);
        idle();
        assertFalse(asks.isShowing());
        assertEquals("Bottom bar height, Taller", choice.getContentDescription());
        assertEquals("tiktok", Settings.BOTTOM_BAR_HEIGHT.savedValue());
        save("search");
        assertEquals(app.morphe.extension.tiktok.navigation.BottomBarHeight.TALLER, Settings.BOTTOM_BAR_HEIGHT.savedValue());
    }

    /** Taps the question mark after {@code title}. */
    private AlertDialog help(android.widget.TextView title) {
        assertTrue(title.getText() + " has no question mark", title.getCompoundDrawablesRelative()[2] != null);
        long now = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent tap = MotionEvent.obtain(now, now, action, title.getWidth() - 4, title.getHeight() / 2f, 0);
            title.dispatchTouchEvent(tap);
            tap.recycle();
        }
        idle();
        AlertDialog help = (AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotSame("the question mark opened nothing", dialog, help);
        return help;
    }

    @Test public void behaviorIsFoldedAndOpensInPlaceOfAppearance() {
        android.view.View home = editor.findViewWithTag(Settings.HOME_TAB_OPENS_SETTINGS.key);
        android.view.View names = editor.findViewWithTag(Settings.HIDE_BOTTOM_TAB_LABELS.key);
        assertFalse(home.isShown());
        assertTrue(names.isShown());
        section(home).headingForTests().performClick();
        layOut();
        assertTrue(home.isShown());
        assertFalse(names.isShown());
        assertTrue("the bar keeps its place", tile("HOME").getHeight() > 0);
        section(home).headingForTests().performClick();
        assertFalse(home.isShown());
    }

    private static BottomBarSection section(android.view.View row) {
        android.view.ViewParent at = row.getParent();
        while (!(at instanceof BottomBarSection)) at = at.getParent();
        return (BottomBarSection) at;
    }

    @Test public void holdingATabIsSetHereAndSavedWithTheBar() throws Exception {
        editor.showBehavior(true);
        android.widget.Switch home = editor.findViewWithTag(Settings.HOME_TAB_OPENS_SETTINGS.key);
        assertTrue("on by default", home.isChecked());
        home.performClick();
        ((android.widget.Switch) editor.findViewWithTag(Settings.HIDE_TAB_BADGES.key)).setChecked(true);
        ((android.widget.Switch) editor.findViewWithTag(Settings.INBOX_TAB_FLIPS_READ_RECEIPTS.key)).setChecked(true);
        android.view.View profile = editor.findViewWithTag("tab_hold_menu_profile");
        assertFalse("the menus wait for their switch", profile.isShown());
        ((android.widget.Switch) editor.findViewWithTag(Settings.TAB_HOLD_MENU.key)).performClick();
        layOut();
        assertTrue(profile.isShown());
        assertTrue(profile.performClick());
        idle();
        AlertDialog asks = (AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        Shadows.shadowOf(asks.getListView()).performItemClick(1);
        asks.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals("In the Profile menu, In the menu: Hushfeed settings, Activity center, Switch account",
                String.valueOf(profile.getContentDescription()));
        assertTrue("nothing is saved yet", Settings.HOLD_PROFILE_WATCH_HISTORY.savedValue());
        save("search");
        assertFalse(Settings.HOME_TAB_OPENS_SETTINGS.savedValue());
        assertFalse(Settings.HOLD_PROFILE_WATCH_HISTORY.savedValue());
        assertTrue(Settings.HOLD_PROFILE_SETTINGS.savedValue());
        assertTrue(Settings.TAB_HOLD_MENU.savedValue());
        assertTrue(Settings.HIDE_TAB_BADGES.savedValue());
        assertTrue(Settings.INBOX_TAB_FLIPS_READ_RECEIPTS.savedValue());
    }

    @Test public void resetPutsTheLongPressesBackToo() {
        ((android.widget.Switch) editor.findViewWithTag(Settings.HOME_TAB_OPENS_SETTINGS.key)).setChecked(false);
        ((android.widget.Switch) editor.findViewWithTag(Settings.TAB_HOLD_MENU.key)).setChecked(true);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        assertTrue(editor.picks().get(Settings.HOME_TAB_OPENS_SETTINGS));
        assertFalse(editor.picks().get(Settings.TAB_HOLD_MENU));
    }

    /** The sketches of the badges and the menu moved here with their rows. */
    @Test public void theBadgesAndTheMenuKeepTheirPictures() {
        for (Setting<?> setting : new Setting<?>[]{Settings.HIDE_TAB_BADGES, Settings.TAB_HOLD_MENU}) {
            editor.showBehavior(setting == Settings.TAB_HOLD_MENU);
            layOut();
            ViewGroup line = (ViewGroup) editor.findViewWithTag(setting.key).getParent();
            AlertDialog help = help((android.widget.TextView) ((ViewGroup) line.getChildAt(0)).getChildAt(0));
            assertTrue(setting.key, RowMarks.picture(help) != null);
            help.dismiss();
        }
    }

    @Test public void bothTogglesHaveTheirHelpAndAreSaved() throws Exception {
        for (Setting<Boolean> setting : Arrays.asList(Settings.HIDE_BOTTOM_TAB_LABELS, Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS)) {
            android.widget.Switch toggle = editor.findViewWithTag(setting.key);
            android.widget.TextView title = (android.widget.TextView)
                    ((ViewGroup) ((ViewGroup) toggle.getParent()).getChildAt(0)).getChildAt(0);
            AlertDialog help = help(title);
            assertEquals(setting.key + "'s picture", setting == Settings.HIDE_BOTTOM_TAB_LABELS, RowMarks.picture(help) != null);
            help.dismiss();
            assertFalse("the question mark flipped the switch", toggle.isChecked());
            ((View) toggle.getParent()).performClick();
            assertTrue(toggle.isChecked());
        }
        save("search");
        assertTrue(Settings.HIDE_BOTTOM_TAB_LABELS.get());
        assertTrue(Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.get());
    }

    @Test public void hiddenNamesLeaveTheBarButNotTheOthers() {
        editor.setHidesNames(true);
        assertEquals(View.GONE, tile("HOME").getChildAt(1).getVisibility());
        assertEquals(View.VISIBLE, tile("search").getChildAt(1).getVisibility());
        editor.setRenaming(true);
        assertEquals("a name can't be changed unseen", View.VISIBLE, tile("HOME").getChildAt(1).getVisibility());
    }

    private void save(String added) throws Exception {
        editor.putOn(added);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Utils.awaitBackgroundTasksForTests();
        idle();
    }

    @Test public void anIconSetShowsRightAwayAndIsSavedWithTheBar() throws Exception {
        View before = tile("HOME");
        BottomBarEditorView.StyleTile style = editor.findViewWithTag(BottomTabIcons.NEW_STYLE_1);
        assertTrue(style.performClick());
        layOut();
        assertTrue(style.isSelected());
        assertFalse(editor.findViewWithTag(BottomTabIcons.TIKTOK).isSelected());
        assertNotSame("Home kept its icon", before, tile("HOME"));
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");
        assertEquals(BottomTabIcons.TIKTOK, Settings.BOTTOM_TAB_ICON_STYLE.get());
        save("search");
        assertEquals(BottomTabIcons.NEW_STYLE_1, Settings.BOTTOM_TAB_ICON_STYLE.get());
        assertTrue(row.settings().contains(Settings.BOTTOM_TAB_ICON_STYLE));
    }

    @Test public void resetGoesBackToTikToksBar() {
        editor.setStyle(BottomTabIcons.NEW_STYLE_2);
        editor.setNames(Collections.singletonMap("HOME", "Start"));
        editor.setHidesNames(true);
        drag("search", 0, 6, true);
        dragOff("INBOX");
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        layOut();
        assertBar("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");
        assertEquals(BottomTabIcons.TIKTOK, editor.style());
        assertTrue(editor.names().isEmpty());
        assertFalse(editor.hidesNames());
        assertTrue(dialog.isShowing());
    }

    @Test public void aRecreatedScreenKeepsTheUnsavedBar() {
        drag("search", 0, 6, true);
        editor.setNames(Collections.singletonMap("HOME", "Start"));
        editor.setHidesNames(true);
        android.os.Parcelable state = row.onSaveInstanceState();
        dialog.dismiss();
        BottomBarEditorPreference again = row(owner.get());
        again.onRestoreInstanceState(state);
        assertEquals(Arrays.asList("search", "HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE"),
                again.editorForTests().bar());
        assertEquals("Start", again.editorForTests().names().get("HOME"));
        assertTrue(again.editorForTests().hidesNames());
        again.getDialog().dismiss();
    }

    private void assertBar(String... keys) {
        assertEquals(Arrays.asList(keys), editor.bar());
    }

    private BottomBarEditorView.Tile tile(String key) {
        return editor.findViewWithTag(key);
    }

    private boolean onBar(String key) {
        return tile(key).onBar;
    }

    private boolean act(String key, String label) {
        BottomBarEditorView.Tile tile = tile(key);
        android.view.accessibility.AccessibilityNodeInfo info = tile.createAccessibilityNodeInfo();
        for (android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction action : info.getActionList()) {
            if (label.contentEquals(action.getLabel() == null ? "" : action.getLabel())) {
                boolean done = tile.performAccessibilityAction(action.getId(), null);
                layOut();
                return done;
            }
        }
        return false;
    }

    /** Drags to the middle of slot {@code slot} of the {@code slots} the bar has with the button on it. */
    private void drag(String key, int slot, int slots, boolean drop) {
        View strip = (View) tile("INBOX").getParent();
        float x = strip.getLeft() + strip.getWidth() * (slot + 0.5f) / slots;
        dragTo(key, x, strip.getTop() + strip.getHeight() / 2f, drop);
    }

    private void dragOff(String key) {
        dragTo(key, editor.getWidth() / 2f, 20, true);
    }

    private void dragTo(String key, float x, float y, boolean drop) {
        View tile = tile(key);
        float fromX = tile.getWidth() / 2f;
        float fromY = tile.getHeight() / 2f;
        for (View at = tile; at != editor; at = (View) at.getParent()) {
            View parent = (View) at.getParent();
            fromX += at.getLeft() - parent.getScrollX();
            fromY += at.getTop() - parent.getScrollY();
        }
        long start = SystemClock.uptimeMillis();
        send(start, MotionEvent.ACTION_DOWN, fromX, fromY);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS);
        for (int step = 1; step <= 4; step++) {
            send(start, MotionEvent.ACTION_MOVE, fromX + (x - fromX) * step / 4, fromY + (y - fromY) * step / 4);
            layOut();
        }
        send(start, drop ? MotionEvent.ACTION_UP : MotionEvent.ACTION_CANCEL, x, y);
        layOut();
    }

    private void send(long start, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0);
        editor.dispatchTouchEvent(event);
        event.recycle();
    }

    private void layOut() {
        idle();
        ViewGroup decor = (ViewGroup) dialog.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.AT_MOST));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        idle();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
