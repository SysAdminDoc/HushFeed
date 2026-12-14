/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;

/**
 * Show them and Turn them all off on the About your TikTok account card (#622): the list holds
 * exactly the switches RowMarks marks that the build carries, a tap opens a row's page at the row,
 * and Turn them all off turns off only marked switches that were on, which Undo puts back.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w480dp-h960dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class TikTokSeesListTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();

    public static class Window extends Activity {
        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
            // Where the settings screen's Undo bar goes, as TikTokActivityHook marks it.
            findViewById(android.R.id.content).setTag(SettingsActionBanner.CONTENT_ROOT_TAG);
        }
    }

    @Before public void installEveryPatchWithEveryMarkedSwitchOff() throws Exception {
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                statuses.put(field, field.getBoolean(null));
                field.setBoolean(null, true);
            }
        }
        // Settings are process-wide: whatever an earlier class left on would read as this one's.
        for (BooleanSetting setting : markedSwitches()) setting.save(false);
        Settings.HIDE_VPN.save(false);
        Settings.RISK_NOTICE_DISMISSED.save(false);
    }

    @After public void putEverythingBack() throws Exception {
        SettingsActionBanner.dismissForTests();
        for (BooleanSetting setting : markedSwitches()) setting.resetToDefault();
        Settings.HIDE_VPN.resetToDefault();
        Settings.RISK_NOTICE_DISMISSED.resetToDefault();
        for (Map.Entry<Field, Boolean> entry : statuses.entrySet()) entry.getKey().setBoolean(null, entry.getValue());
    }

    @Test public void showThemListsEveryMarkedSwitchWithItsPageAndATapOpensItThere() throws Exception {
        try (var owner = Robolectric.buildActivity(Window.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attach(activity);
            View card = rendered(list(home), positionOf(list(home), RiskNoticePreference.KEY));
            Button show = card.findViewWithTag(RiskNoticePreference.SHOW_TAG);
            assertNotNull("the card has no Show them", show);
            assertEquals("Show them", String.valueOf(show.getText()));
            assertTrue("Show them is smaller than a touch target", show.getMinHeight() >= 48);
            assertTrue(show.performClick());
            idle();

            AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull("Show them opened nothing", dialog);
            assertTrue(dialog.isShowing());
            assertEquals("Switches TikTok can see", String.valueOf(Shadows.shadowOf(dialog).getTitle()));
            List<TikTokSeesList.Row> rows = rows(dialog);
            Set<String> keys = new HashSet<>();
            for (TikTokSeesList.Row row : rows) assertTrue(row.key + " is listed twice", keys.add(row.key));
            // Every patch is in, so the list is the marked set exactly, read from RowMarks.
            assertEquals(RowMarks.TIKTOK_SEES, keys);
            assertEquals("Privacy", row(rows, Settings.STOP_WATCH_HISTORY.key).page);
            assertEquals("Region", row(rows, Settings.SIM_SPOOF.key).page);
            assertEquals("Inbox", row(rows, Settings.HIDE_READ_RECEIPTS.key).page);
            assertEquals("Privacy", row(rows, DeviceIdentityPreference.KEY).page);

            int receipts = rows.indexOf(row(rows, Settings.HIDE_READ_RECEIPTS.key));
            ListView choices = dialog.getListView();
            View drawn = choices.getAdapter().getView(receipts, null, choices);
            String text = String.valueOf(((TextView) drawn).getText());
            assertEquals("Hide read receipts\nInbox · Off", text);

            assertTrue(choices.performItemClick(drawn, receipts, receipts));
            // The page opens, then the scroll waits for its rows to be laid out.
            for (int frame = 0; frame < 3; frame++) idle();
            assertFalse("the list stayed up over the page", dialog.isShowing());
            ListView page = list(home);
            int at = positionOf(page, Settings.HIDE_READ_RECEIPTS.key);
            assertTrue("Inbox didn't open", at >= 0);
            assertEquals("the main page's rows stayed under Inbox", -1, positionOf(page, "section_downloads"));
            assertTrue("the page didn't open at Hide read receipts: " + page.getFirstVisiblePosition() + ".."
                            + page.getLastVisiblePosition() + ", row " + at,
                    at >= page.getFirstVisiblePosition() && at <= page.getLastVisiblePosition());
        }
    }

    /**
     * The list reads RowMarks' set, never a list of its own: a mark planted on Hide a VPN
     * connection shows up, and a marked switch whose patch is left out of the build doesn't.
     */
    @Test public void theListFollowsTheMarksAndTheBuild() throws Exception {
        try (var owner = Robolectric.buildActivity(Window.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attach(activity);
            Set<String> planted = new HashSet<>(RowMarks.TIKTOK_SEES);
            planted.add(Settings.HIDE_VPN.key);
            List<TikTokSeesList.Row> rows = home.tiktokSees(planted);
            assertEquals(RowMarks.TIKTOK_SEES.size() + 1, rows.size());
            assertEquals("Privacy", row(rows, Settings.HIDE_VPN.key).page);
            AlertDialog dialog = TikTokSeesList.show(activity, rows);
            assertNotNull(dialog);
            assertEquals(rows.size(), dialog.getListView().getAdapter().getCount());
            dialog.dismiss();
            idle();

            SettingsStatus.schedulePostsEnabled = false;
            TikTokPreferenceFragment without = attach(activity);
            Set<String> listed = new HashSet<>();
            for (TikTokSeesList.Row row : without.tiktokSees(RowMarks.TIKTOK_SEES)) listed.add(row.key);
            Set<String> carried = new HashSet<>(RowMarks.TIKTOK_SEES);
            carried.remove(Settings.SCHEDULE_POSTS.key);
            assertEquals("a switch the build doesn't carry was listed, or one it carries wasn't", carried, listed);

            assertNull("an empty list opened", TikTokSeesList.show(activity, new ArrayList<>()));
            idle();
            assertEquals("None of them are in this build", banner(activity, "hushfeed_settings_action_message"));
        }
    }

    @Test public void turnThemAllOffTurnsOffOnlyMarkedSwitchesThatWereOnAndUndoPutsEachBack() throws Exception {
        try (var owner = Robolectric.buildActivity(Window.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.GHOST_MODE.save(true);
            Settings.STOP_WATCH_HISTORY.save(true);
            Settings.HIDE_READ_RECEIPTS.save(false);
            Settings.HIDE_VPN.save(true);
            TikTokPreferenceFragment home = attach(activity);
            View card = rendered(list(home), positionOf(list(home), RiskNoticePreference.KEY));
            Button turnOff = card.findViewWithTag(RiskNoticePreference.TURN_OFF_TAG);
            assertNotNull("the card has no Turn them all off", turnOff);
            assertEquals("Turn them all off", String.valueOf(turnOff.getText()));
            assertTrue(turnOff.getMinHeight() >= 48);
            assertTrue(turnOff.performClick());
            idle();

            assertNull("Turn them all off asked first", ShadowAlertDialog.getLatestAlertDialog());
            for (BooleanSetting setting : markedSwitches()) assertFalse(setting.key + " is still on", setting.get());
            assertTrue("a switch TikTok can't see was turned off", Settings.HIDE_VPN.get());
            assertEquals("Switches TikTok can see are off", banner(activity, "hushfeed_settings_action_message"));
            assertEquals("Undo", banner(activity, "hushfeed_settings_action_button"));

            TextView undo = activity.getWindow().getDecorView().findViewWithTag("hushfeed_settings_action_button");
            assertTrue(undo.performClick());
            idle();
            assertTrue("Undo didn't turn Ghost mode back on", Settings.GHOST_MODE.get());
            assertTrue("Undo didn't put Watch history back", Settings.STOP_WATCH_HISTORY.get());
            assertFalse("Undo turned on a switch that was off", Settings.HIDE_READ_RECEIPTS.get());
            assertTrue(Settings.HIDE_VPN.get());

            for (BooleanSetting setting : markedSwitches()) setting.save(false);
            assertTrue(turnOff.performClick());
            idle();
            assertEquals("None of them are on", banner(activity, "hushfeed_settings_action_message"));
            assertNull("a notice with nothing to undo offered Undo",
                    activity.getWindow().getDecorView().findViewWithTag("hushfeed_settings_action_button"));
        }
    }

    /** Got it takes the card away for good, so its copy under About carries both too. */
    @Test public void theNoticeUnderAboutCarriesShowThemAndTurnThemAllOff() throws Exception {
        try (var owner = Robolectric.buildActivity(Window.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.RISK_NOTICE_DISMISSED.save(true);
            Settings.STOP_WATCH_HISTORY.save(true);
            TikTokPreferenceFragment home = attach(activity);
            assertNull("the card came back after Got it", home.findPreference(RiskNoticePreference.KEY));
            Preference about = home.findPreference("hub_about");
            assertTrue(about.getOnPreferenceClickListener().onPreferenceClick(about));
            idle();
            Preference again = home.findPreference(RiskNoticePreference.AGAIN_KEY);
            assertNotNull(again);

            assertTrue(again.getOnPreferenceClickListener().onPreferenceClick(again));
            idle();
            AlertDialog notice = (AlertDialog) ShadowAlertDialog.getLatestAlertDialog();
            Button show = notice.getButton(DialogInterface.BUTTON_NEUTRAL);
            assertEquals("Show them", String.valueOf(show.getText()));
            assertTrue(show.performClick());
            idle();
            AlertDialog list = (AlertDialog) ShadowAlertDialog.getLatestAlertDialog();
            assertNotSame(notice, list);
            assertEquals("Switches TikTok can see", String.valueOf(Shadows.shadowOf(list).getTitle()));
            assertEquals(RowMarks.TIKTOK_SEES.size(), list.getListView().getAdapter().getCount());
            list.dismiss();
            idle();

            assertTrue(again.getOnPreferenceClickListener().onPreferenceClick(again));
            idle();
            notice = (AlertDialog) ShadowAlertDialog.getLatestAlertDialog();
            Button turnOff = notice.getButton(DialogInterface.BUTTON_NEGATIVE);
            assertEquals("Turn them all off", String.valueOf(turnOff.getText()));
            assertTrue(turnOff.performClick());
            idle();
            assertFalse(Settings.STOP_WATCH_HISTORY.get());
            assertEquals("Switches TikTok can see are off", banner(activity, "hushfeed_settings_action_message"));
            assertTrue("reading the notice again turned the card back on", Settings.RISK_NOTICE_DISMISSED.get());
        }
    }

    /**
     * Got it shares the line with Show them and Turn them all off, at its end, so the card stays
     * short enough for the home's first screen. Too narrow a line moves Got it down whole, and a
     * right-to-left language mirrors the row.
     */
    @Test public void theCardsButtonsShareOneLineWithGotItAtTheEnd() throws Exception {
        try (var owner = Robolectric.buildActivity(Window.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attach(activity);
            View card = rendered(list(home), positionOf(list(home), RiskNoticePreference.KEY));
            Button show = card.findViewWithTag(RiskNoticePreference.SHOW_TAG);
            Button turnOff = card.findViewWithTag(RiskNoticePreference.TURN_OFF_TAG);
            Button gotIt = card.findViewWithTag(RiskNoticePreference.BUTTON_TAG);
            assertNotNull(show);
            assertNotNull(turnOff);
            assertNotNull("the card has no Got it", gotIt);
            assertTrue(gotIt.getMinHeight() >= 48);
            ViewGroup row = (ViewGroup) show.getParent();
            assertSame("the buttons sit in different rows", row, gotIt.getParent());
            assertSame(row, turnOff.getParent());
            assertEquals("Got it isn't on the line with the other two", show.getTop(), gotIt.getTop());
            assertEquals(show.getTop(), turnOff.getTop());
            assertEquals("Show them doesn't start the line", 0, show.getLeft());
            assertEquals("Turn them all off doesn't follow Show them", show.getRight(), turnOff.getLeft());
            assertEquals("Got it isn't at the line's end", row.getWidth(), gotIt.getRight());
            assertEquals("the row is taller than one line", gotIt.getHeight(), row.getHeight());

            int full = row.getWidth();
            int narrow = show.getWidth() + turnOff.getWidth() + gotIt.getWidth() - 1;
            lay(row, narrow);
            assertEquals(show.getTop(), turnOff.getTop());
            assertEquals("Got it didn't move down when it didn't fit", show.getBottom(), gotIt.getTop());
            assertEquals("Got it isn't at its line's end", narrow, gotIt.getRight());
            assertEquals(show.getHeight() + gotIt.getHeight(), row.getMeasuredHeight());

            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            lay(row, full);
            assertEquals("Show them doesn't start a right-to-left line", full, show.getRight());
            assertEquals(show.getLeft(), turnOff.getRight());
            assertEquals("Got it isn't at a right-to-left line's end", 0, gotIt.getLeft());
            assertEquals(show.getTop(), gotIt.getTop());
        }
    }

    private static void lay(ViewGroup row, int width) {
        row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, width, row.getMeasuredHeight());
    }

    /** Every switch RowMarks marks, as the settings registry has it. */
    private static List<BooleanSetting> markedSwitches() {
        List<BooleanSetting> switches = new ArrayList<>();
        for (String key : RowMarks.TIKTOK_SEES) {
            Setting<?> setting = Setting.getSettingFromPath(key);
            if (setting instanceof BooleanSetting) switches.add((BooleanSetting) setting);
        }
        return switches;
    }

    private static List<TikTokSeesList.Row> rows(AlertDialog dialog) {
        ListAdapter adapter = dialog.getListView().getAdapter();
        List<TikTokSeesList.Row> rows = new ArrayList<>();
        for (int position = 0; position < adapter.getCount(); position++) {
            rows.add((TikTokSeesList.Row) adapter.getItem(position));
        }
        return rows;
    }

    private static TikTokSeesList.Row row(List<TikTokSeesList.Row> rows, String key) {
        for (TikTokSeesList.Row row : rows) if (row.key.equals(key)) return row;
        throw new AssertionError(key + " isn't in the list");
    }

    private static String banner(Activity activity, String tag) {
        View found = activity.getWindow().getDecorView().findViewWithTag(tag);
        assertNotNull("no " + tag + " on the screen", found);
        return String.valueOf(((TextView) found).getText());
    }

    private static TikTokPreferenceFragment attach(Activity activity) {
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        idle();
        return fragment;
    }

    private static ListView list(TikTokPreferenceFragment fragment) {
        return fragment.getView().findViewById(android.R.id.list);
    }

    private static int positionOf(ListView list, String key) {
        for (int position = 0; position < list.getAdapter().getCount(); position++) {
            Object item = list.getAdapter().getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return position;
        }
        return -1;
    }

    private static View rendered(ListView list, int position) {
        assertTrue("the row isn't in the list", position >= 0);
        list.setSelectionFromTop(position, 0);
        idle();
        View row = list.getChildAt(position - list.getFirstVisiblePosition());
        assertNotNull("the row didn't render", row);
        return row;
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
