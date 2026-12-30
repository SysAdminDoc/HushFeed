/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.preference.PreferenceGroup;
import android.view.View;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
import org.robolectric.annotation.LooperMode;

/**
 * On a window 600 dp wide or more (an unfolded phone, a tablet) the categories show on the left
 * and the open page beside them, with no chips; narrower windows and the list view keep one
 * column. A width change keeps the page that was open (#856).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 35}, qualifiers = "w840dp-h900dp-night-mdpi", fontScale = 1f)
@LooperMode(LooperMode.Mode.PAUSED)
@SuppressWarnings("deprecation")
public class SettingsTwoPanesTest {
    private static final int WIDE = 840, NARROW = 411, HEIGHT = 900;

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();
    private ActivityController<Page> owner;
    private TikTokPreferenceFragment page;

    public static class Page extends Activity {
        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            Utils.setIsDarkModeEnabled(true);
            super.onCreate(state);
        }
    }

    @Before public void enablePages() throws Exception {
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                statuses.put(field, field.getBoolean(null));
                field.setBoolean(null, true);
            }
        }
        Settings.SETTINGS_AS_LIST.resetToDefault();
        Settings.SETTINGS_CATEGORY_GRID.resetToDefault();
    }

    @After public void restore() throws Exception {
        if (owner != null) owner.close();
        Settings.SETTINGS_AS_LIST.resetToDefault();
        Settings.SETTINGS_CATEGORY_GRID.resetToDefault();
        for (var entry : statuses.entrySet()) entry.getKey().setBoolean(null, entry.getValue());
    }

    @Test public void aWideWindowShowsTheCategoriesBesideTheFirstPageWithNoChips() {
        open(WIDE);
        assertTrue(page.twoPanes());
        ListView categories = listPane();
        assertEquals(View.VISIBLE, ((View) categories.getParent()).getVisibility());
        assertNotNull("the categories' list has no rows", categories.getAdapter());
        int listWidth = ((View) categories.getParent()).getWidth();
        assertTrue("the list took " + listWidth + " px of " + WIDE,
                Math.abs(listWidth - WIDE * TikTokPreferenceFragment.LIST_SHARE / 100) <= 2);

        SettingsMenuPreference first = firstCategory(categories);
        assertTrue("no page opened beside the list", first.isExpanded());
        assertTrue("the open page isn't marked in the list", first.isCurrent());
        assertFalse(first.isHero());
        assertEquals("only the first category is open", 1, currentCount());

        ListView rows = pageList();
        assertTrue("the page beside the list is empty", rows.getAdapter().getCount() > 0);
        for (Object item : items(rows.getAdapter())) {
            assertTrue("the page pane shows " + item + " from outside the open page",
                    item instanceof Preference && under(first, (Preference) item));
        }
        for (Object item : items(categories.getAdapter())) {
            assertFalse("the list repeats the page's row " + item,
                    item instanceof Preference && under(first, (Preference) item));
        }
        assertTrue(shows(categories, "action_search_settings"));
        assertTrue("Ko-fi left the list", shows(categories, TikTokPreferenceFragment.SUPPORT_KEY));
        assertFalse(shows(rows, "action_search_settings"));

        assertNull("the wide layout still has chips", page.getView().findViewWithTag(CategoryStrip.TAG));
        TextView name = page.getView().findViewWithTag(TikTokPreferenceFragment.PANE_TITLE_TAG);
        assertEquals(View.VISIBLE, name.getVisibility());
        assertEquals(String.valueOf(first.getTitle()), String.valueOf(name.getText()));

        View row = rowView(categories, first);
        assertTrue("the open page's row isn't drawn as current", row.isActivated());
    }

    @Test @Config(qualifiers = "w411dp-h900dp-night-mdpi")
    public void aNarrowWindowKeepsOneColumnWithChipsOnAPage() {
        open(NARROW);
        assertFalse(page.twoPanes());
        ListView categories = listPane();
        assertEquals(View.GONE, ((View) categories.getParent()).getVisibility());
        assertNull(categories.getAdapter());
        assertEquals("a page opened on the main page", 0, currentCount());
        SettingsMenuPreference downloads = category("section_downloads");
        assertFalse(downloads.isExpanded());
        assertTrue(shows(pageList(), "section_downloads"));

        select(downloads, NARROW);
        assertTrue(downloads.isExpanded());
        assertTrue("the page lost its head", downloads.isHero());
        assertFalse(downloads.isCurrent());
        assertNotNull("the page has no chips", page.getView().findViewWithTag(CategoryStrip.TAG));
        TextView name = page.getView().findViewWithTag(TikTokPreferenceFragment.PANE_TITLE_TAG);
        assertEquals(View.GONE, name.getVisibility());
        assertTrue("Back on the page left settings", page.closeInlineSearch());
        assertFalse(downloads.isExpanded());
    }

    /** TikTok's settings screen takes a fold or unfold in place, so the fragment hears it directly. */
    @Test public void foldingAndUnfoldingKeepsTheOpenPage() {
        open(WIDE);
        SettingsMenuPreference downloads = category("section_downloads");
        select(downloads, WIDE);
        assertTrue(downloads.isCurrent());

        resize(NARROW);
        assertFalse("folding kept two panes", page.twoPanes());
        assertTrue("folding closed the page", downloads.isExpanded());
        assertTrue(downloads.isHero());
        assertFalse(downloads.isCurrent());
        assertEquals(View.GONE, ((View) listPane().getParent()).getVisibility());
        assertNull(listPane().getAdapter());
        assertTrue(shows(pageList(), "download_video_quality"));
        assertNotNull("one column lost the chips", page.getView().findViewWithTag(CategoryStrip.TAG));

        resize(WIDE);
        assertTrue("unfolding didn't bring the list back", page.twoPanes());
        assertTrue(downloads.isExpanded());
        assertTrue(downloads.isCurrent());
        assertFalse(downloads.isHero());
        assertEquals(1, currentCount());
        assertTrue(shows(pageList(), "download_video_quality"));
        assertTrue(shows(listPane(), "section_downloads"));
        assertNull(page.getView().findViewWithTag(CategoryStrip.TAG));
    }

    /** Lite's settings activity is made again on a width change; the page comes back either way. */
    @Test @Config(sdk = 28)
    public void aRecreationAtAnotherWidthKeepsTheOpenPage() {
        open(WIDE);
        select(category("section_downloads"), WIDE);

        recreate(NARROW);
        assertFalse(page.twoPanes());
        assertTrue(category("section_downloads").isExpanded());
        assertTrue(category("section_downloads").isHero());
        assertNotNull(page.getView().findViewWithTag(CategoryStrip.TAG));

        recreate(WIDE);
        assertTrue(page.twoPanes());
        assertTrue(category("section_downloads").isCurrent());
        assertEquals(1, currentCount());
    }

    @Test public void theListViewKeepsOneColumnAtAnyWidth() {
        Settings.SETTINGS_AS_LIST.save(true);
        open(WIDE);
        assertFalse("the list view split in two", page.twoPanes());
        assertEquals(View.GONE, ((View) listPane().getParent()).getVisibility());
        assertNull(listPane().getAdapter());
        // The list view holds every page open for good rather than unfolded.
        assertFalse("the list view lost a page", category("section_downloads").isExpandable());
        assertFalse(category("section_feed_filter").isExpandable());
        assertEquals(0, currentCount());

        page.toggleListView();
        settle(WIDE);
        assertTrue("leaving the list view kept one column", page.twoPanes());
        assertEquals(1, currentCount());
        select(category("section_downloads"), WIDE);

        page.toggleListView();
        settle(WIDE);
        assertFalse(page.twoPanes());
        assertTrue(Settings.SETTINGS_AS_LIST.get());
        assertFalse(category("section_feed_filter").isExpandable());
        assertEquals(0, currentCount());

        page.toggleListView();
        settle(WIDE);
        assertTrue(page.twoPanes());
        assertTrue("the page open last didn't come back", category("section_downloads").isCurrent());
        assertFalse(category("section_feed_filter").isExpanded());
    }

    /** Results show in the list and open beside it; Back ends the search, then leaves settings. */
    @Test public void searchResultsShowInTheListAndOpenBesideIt() throws Exception {
        open(WIDE);
        SettingsMenuPreference first = firstCategory(listPane());
        SettingsMenuPreference downloads = category("section_downloads");
        assertNotSame("the search would prove nothing from Downloads", first, downloads);

        page.openSearch();
        settle(WIDE);
        assertTrue(first.isExpanded());
        assertTrue("the search closed the page beside it", first.isCurrent());
        assertNotNull("the search box isn't in the list",
                listPane().findViewWithTag("settings_search_input"));

        Preference result = result("Video download quality");
        assertTrue(items(listPane().getAdapter()).contains(result));
        assertFalse(items(pageList().getAdapter()).contains(result));
        assertTrue(result.getOnPreferenceClickListener().onPreferenceClick(result));
        settle(WIDE);
        assertTrue("the result's page didn't open beside the list", downloads.isCurrent());
        assertFalse(first.isExpanded());
        assertTrue(shows(pageList(), "download_video_quality"));
        assertTrue("opening a result ended the search", items(listPane().getAdapter()).contains(result));

        assertTrue("Back didn't end the search", page.closeInlineSearch());
        settle(WIDE);
        assertFalse(items(listPane().getAdapter()).contains(result));
        assertTrue("ending the search closed the page", downloads.isCurrent());
        assertFalse("Back after the search stayed in settings", page.closeInlineSearch());
    }

    private void open(int width) {
        owner = Robolectric.buildActivity(Page.class).setup().visible();
        Activity activity = owner.get();
        Utils.setContext(activity);
        page = new TikTokPreferenceFragment();
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, page).commit();
        settle(width);
    }

    private void resize(int width) {
        Activity activity = owner.get();
        Configuration changed = new Configuration(activity.getResources().getConfiguration());
        changed.screenWidthDp = width;
        activity.onConfigurationChanged(changed);
        settle(width);
    }

    private void recreate(int width) {
        Configuration changed = new Configuration(owner.get().getResources().getConfiguration());
        changed.screenWidthDp = width;
        owner.configurationChange(changed);
        Utils.setContext(owner.get());
        assertEquals(width, owner.get().getResources().getConfiguration().screenWidthDp);
        owner.get().getFragmentManager().executePendingTransactions();
        page = (TikTokPreferenceFragment) owner.get().getFragmentManager().findFragmentById(android.R.id.content);
        assertNotNull(page);
        settle(width);
    }

    private void settle(int width) {
        owner.get().getFragmentManager().executePendingTransactions();
        for (int frame = 0; frame < 4; frame++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));
            View root = page.getView();
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, HEIGHT);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void select(SettingsMenuPreference menu, int width) {
        assertTrue(menu.getOnPreferenceClickListener().onPreferenceClick(menu));
        settle(width);
    }

    private ListView listPane() {
        ListView list = page.getView().findViewWithTag(TikTokPreferenceFragment.LIST_PANE_TAG);
        assertNotNull("the page has no categories' list", list);
        return list;
    }

    private ListView pageList() {
        return page.getView().findViewById(android.R.id.list);
    }

    private SettingsMenuPreference category(String key) {
        Preference row = page.findPreference(key);
        assertTrue("missing category " + key, row instanceof SettingsMenuPreference);
        return (SettingsMenuPreference) row;
    }

    private static SettingsMenuPreference firstCategory(ListView list) {
        for (Object item : items(list.getAdapter())) {
            if (item instanceof SettingsMenuPreference && ((SettingsMenuPreference) item).opensPage())
                return (SettingsMenuPreference) item;
        }
        throw new AssertionError("the list shows no category");
    }

    private int currentCount() {
        int current = 0;
        for (Preference row : all(page.getPreferenceScreen(), new java.util.ArrayList<>())) {
            if (row instanceof SettingsMenuPreference && ((SettingsMenuPreference) row).isCurrent()) current++;
        }
        return current;
    }

    private static List<Preference> all(PreferenceGroup group, List<Preference> into) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference row = group.getPreference(index);
            into.add(row);
            if (row instanceof PreferenceGroup) all((PreferenceGroup) row, into);
        }
        return into;
    }

    private static boolean under(PreferenceGroup group, Preference row) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference each = group.getPreference(index);
            if (each == row) return true;
            if (each instanceof PreferenceGroup && under((PreferenceGroup) each, row)) return true;
        }
        return false;
    }

    private static List<Object> items(ListAdapter adapter) {
        List<Object> items = new java.util.ArrayList<>();
        for (int position = 0; adapter != null && position < adapter.getCount(); position++) {
            items.add(adapter.getItem(position));
        }
        return items;
    }

    private static boolean shows(ListView list, String key) {
        for (Object item : items(list.getAdapter())) {
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return true;
        }
        return false;
    }

    private View rowView(ListView list, Preference row) {
        int at = items(list.getAdapter()).indexOf(row);
        assertTrue(at >= 0);
        list.setSelection(at);
        settle(WIDE);
        View view = list.getChildAt(at - list.getFirstVisiblePosition());
        assertNotNull("the row wasn't laid out", view);
        return view;
    }

    private Preference result(String title) throws Exception {
        Method update = TikTokPreferenceFragment.class.getDeclaredMethod("updateSearchResults", String.class);
        update.setAccessible(true);
        update.invoke(page, title.toLowerCase(java.util.Locale.ROOT));
        settle(WIDE);
        Field rows = TikTokPreferenceFragment.class.getDeclaredField("searchRows");
        rows.setAccessible(true);
        for (Object row : (List<?>) rows.get(page)) {
            Preference found = (Preference) row;
            if (found.isSelectable() && title.contentEquals(String.valueOf(found.getTitle()))) return found;
        }
        throw new AssertionError("the search found no " + title);
    }
}
