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
import org.robolectric.annotation.GraphicsMode;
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

    /**
     * TikTok keeps a density of its own on its activities, and keeps it across a live display size
     * change: the S22 at `wm density 270` is 640 dp wide by the system's count and 384 dp in the
     * views' own. The panes split there and squeezed every row (#856). The width is read in the
     * views' dp, so that window keeps one column, from the start and after a change.
     */
    @Test @Config(qualifiers = "w640dp-h900dp-night-xhdpi")
    public void aWindowWideOnlyByTheSystemsDensityKeepsOneColumn() {
        int pixels = 640 * 2;
        owner = Robolectric.buildActivity(Page.class).setup().visible();
        Activity activity = owner.get();
        Utils.setContext(activity);
        android.util.DisplayMetrics own = activity.getResources().getDisplayMetrics();
        float density = own.density;
        try {
            own.density = 2f * 640 / 384;
            page = new TikTokPreferenceFragment();
            activity.getFragmentManager().beginTransaction().replace(android.R.id.content, page).commit();
            settle(pixels);
            assertFalse("a window 384 dp wide in its views split in two", page.twoPanes());

            Configuration changed = new Configuration(activity.getResources().getConfiguration());
            changed.screenWidthDp = 640;
            activity.onConfigurationChanged(changed);
            settle(pixels);
            assertFalse("a change at the same width split it", page.twoPanes());

            changed = new Configuration(changed);
            changed.screenWidthDp = 1280;
            activity.onConfigurationChanged(changed);
            settle(pixels * 2);
            assertTrue("768 dp in the views' own didn't split", page.twoPanes());
        } finally {
            own.density = density;
        }
    }

    /**
     * At the narrowest window that splits, at a phone's density and a large text size, no title
     * on either side breaks inside a word: a value row's title keeps its longest word or the
     * value goes under it, the categories' names stay whole, and the search box keeps a usable
     * width (#856).
     */
    @Test @Config(qualifiers = "w600dp-h1000dp-night-xxhdpi", fontScale = 1.3f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theNarrowestPanesKeepEveryTitleWhole() throws Exception {
        int width = 600 * 3, height = 1000 * 3;
        open(width);
        assertTrue(page.twoPanes());
        settle(width, height);
        assertTitlesWhole(listPane(), width, height);

        select(category("section_downloads"), width);
        settle(width, height);
        for (String key : new String[]{"download_video_quality", "download_video_codec", "download_saves_at_once"}) {
            assertValueRowReadable(pageList(), key, width, height);
        }

        page.openSearch();
        settle(width, height);
        View field = listPane().findViewWithTag("settings_search_input");
        assertNotNull("the search box isn't in the list", field);
        int least = SettingsUi.dp(field.getContext(), 120);
        assertTrue("the search box is " + field.getWidth() + " px wide", field.getWidth() >= least);
    }

    /** At 640 dp a value row keeps its title readable, and a name longer than its line keeps to one. */
    @Test @Config(qualifiers = "w640dp-h1000dp-night-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aLongCategoryNameStaysOnOneLineAndValueRowsStayReadable() throws Exception {
        int width = 640 * 3, height = 1000 * 3;
        open(width);
        SettingsMenuPreference privacy = category("section_privacy");
        privacy.setTitle("Datenschutzeinstellungen");
        settle(width, height);
        TextView name = shownRow(listPane(), "section_privacy", width, height).findViewById(android.R.id.title);
        assertEquals("the long name took " + name.getLineCount() + " lines", 1, name.getLineCount());
        assertFalse(SettingsUi.breaksAWord(name));
        assertTitlesWhole(listPane(), width, height);

        select(category("section_downloads"), width);
        settle(width, height);
        for (String key : new String[]{"download_video_quality", "download_video_codec", "download_saves_at_once"}) {
            assertValueRowReadable(pageList(), key, width, height);
        }
    }

    /** Every category's name in [list] keeps its words whole. */
    private void assertTitlesWhole(ListView list, int width, int height) {
        int seen = 0;
        for (Object item : items(list.getAdapter())) {
            if (!(item instanceof SettingsMenuPreference) || !((SettingsMenuPreference) item).opensPage()) continue;
            TextView title = shownRow(list, ((Preference) item).getKey(), width, height).findViewById(android.R.id.title);
            assertFalse("\"" + title.getText() + "\" breaks inside a word", SettingsUi.breaksAWord(title));
            seen++;
        }
        assertTrue("no category was checked", seen > 3);
    }

    /** [key]'s title is whole beside its value, or the value went under it. */
    private void assertValueRowReadable(ListView list, String key, int width, int height) {
        View row = shownRow(list, key, width, height);
        TextView title = row.findViewById(android.R.id.title);
        TextView summary = row.findViewById(android.R.id.summary);
        assertFalse("\"" + title.getText() + "\" breaks inside a word", SettingsUi.breaksAWord(title));
        if (ScreenColors.atEnd(summary)) {
            assertTrue("\"" + title.getText() + "\" is " + title.getWidth() + " px beside \"" + summary.getText() + "\"",
                    title.getWidth() >= ScreenColors.titleMinimum(title) || title.getLineCount() == 1);
        } else {
            assertTrue("the value went under nothing", summary.getTop() >= title.getBottom());
        }
    }

    /** [key]'s row in [list], scrolled into sight and laid out at [width] by [height] pixels. */
    private View shownRow(ListView list, String key, int width, int height) {
        int at = position(list, key);
        assertTrue("no row for " + key, at >= 0);
        list.setSelection(at);
        settle(width, height);
        View row = list.getChildAt(at - list.getFirstVisiblePosition());
        assertNotNull(key + " is out of sight", row);
        return row;
    }

    /**
     * A tap on another category changes the page, its name and both marks in one frame, with no
     * frame of an empty page or of the last page's rows among the categories, and the categories'
     * rows keep their views and places (#857, after HazyArc14's test).
     */
    @Test public void aTapTurnsThePageInOneFrameAndLeavesTheCategoriesStill() {
        open(WIDE);
        ListView categories = listPane(), pages = pageList();
        SettingsMenuPreference first = firstCategory(categories);
        String firstName = String.valueOf(first.getTitle());
        View from = visibleRow(categories, first.getKey()), to = visibleRow(categories, "section_downloads");
        Map<View, Object> looks = new LinkedHashMap<>();
        List<Integer> tops = new java.util.ArrayList<>();
        for (View row : sized(categories)) {
            looks.put(row, row.getBackground());
            tops.add(row.getTop());
        }
        int[] rebuilt = {0};
        categories.getAdapter().registerDataSetObserver(new android.database.DataSetObserver() {
            @Override public void onChanged() { rebuilt[0]++; }
        });
        Object firstRow = pages.getItemAtPosition(0);
        int at = position(categories, "section_downloads");
        assertTrue(categories.performItemClick(to, at, categories.getAdapter().getItemId(at)));

        org.robolectric.shadows.ShadowLooper looper = Shadows.shadowOf(Looper.getMainLooper());
        int frames = 0;
        do {
            layOut(WIDE);
            assertFalse("the last page's Reset to defaults showed among the categories",
                    shows(categories, TikTokPreferenceFragment.RESET_PAGE_KEY));
            boolean turned = !firstName.equals(paneName());
            assertEquals(turned ? "Downloads" : firstName, paneName());
            assertTrue("a frame with an empty page", pages.getChildCount() > 1);
            assertEquals("the name and the rows disagree", turned, shows(pages, "download_video_quality"));
            if (!turned) assertSame(firstRow, pages.getItemAtPosition(0));
            assertEquals("the mark and the page disagree", turned, to.createAccessibilityNodeInfo().isSelected());
            assertEquals(!turned, from.createAccessibilityNodeInfo().isSelected());
            List<View> now = sized(categories);
            assertEquals("frame " + frames, looks.size(), now.size());
            int i = 0;
            for (Map.Entry<View, Object> look : looks.entrySet()) {
                View row = now.get(i);
                assertSame("a category's row was swapped", look.getKey(), row);
                assertEquals((int) tops.get(i++), row.getTop());
                if (row != from && row != to) assertSame("frame " + frames, look.getValue(), row.getBackground());
            }
            if (looper.isIdle()) break;
            looper.runOneTask();
        } while (++frames < 200);
        settle(WIDE);
        assertTrue(category("section_downloads").isCurrent());
        assertEquals(1, currentCount());
        assertEquals("the categories were built again", 0, rebuilt[0]);
    }

    @Test public void quickTapsEndOnTheLastPage() {
        open(WIDE);
        ListView categories = listPane();
        String first = firstCategory(categories).getKey();
        for (String key : new String[]{"section_downloads", "section_region", first, "section_downloads"}) {
            int at = position(categories, key);
            categories.performItemClick(visibleRow(categories, key), at, categories.getAdapter().getItemId(at));
        }
        settle(WIDE);
        assertTrue(category("section_downloads").isCurrent());
        assertEquals(1, currentCount());
        assertEquals("Downloads", paneName());
        assertTrue(shows(pageList(), "download_video_quality"));
    }

    /** A page the wide screen opened by itself gives way to the main page when it folds (#857). */
    @Test public void foldingAPageNobodyPickedShowsTheMainPage() {
        open(WIDE);
        SettingsMenuPreference first = firstCategory(listPane());
        resize(NARROW);
        assertFalse(page.twoPanes());
        assertFalse("the fold kept a page nobody picked", first.isExpanded());
        assertEquals(0, currentCount());
        assertTrue(shows(pageList(), "section_downloads"));

        resize(WIDE);
        assertTrue(page.twoPanes());
        assertTrue(first.isCurrent());
        // Used, it's the reader's own page. Two taps put the switch back.
        String key = null;
        for (Object item : items(pageList().getAdapter())) {
            if (item instanceof android.preference.SwitchPreference && ((Preference) item).isEnabled()) {
                key = ((Preference) item).getKey();
                break;
            }
        }
        assertNotNull("the first page has no switch", key);
        tap(pageList(), key);
        tap(pageList(), key);
        resize(NARROW);
        assertTrue("the fold lost a page the reader used", first.isExpanded());
        assertTrue(first.isHero());
    }

    @Test @Config(sdk = 28)
    public void aRecreationForgetsAPageNobodyPicked() {
        open(WIDE);
        SettingsMenuPreference first = firstCategory(listPane());
        recreate(NARROW);
        assertFalse(page.twoPanes());
        assertFalse(category(first.getKey()).isExpanded());
        assertEquals(0, currentCount());
    }

    /** A fold keeps the page's row in sight, and an unfold shows the open category beside it (#857). */
    @Test public void foldingAndUnfoldingKeepTheRowThePageWasOn() {
        open(WIDE);
        select(category("section_interface"), WIDE);
        pageList().setSelectionFromTop(12, 0);
        settle(WIDE);
        String row = topKey(pageList());
        assertNotNull(row);
        resize(NARROW);
        assertTrue(category("section_interface").isHero());
        assertEquals("the fold lost the row", row, topKey(pageList()));
        resize(WIDE);
        assertTrue(category("section_interface").isCurrent());
        assertEquals("the unfold lost the row", row, topKey(pageList()));
        assertInSight(listPane(), "section_interface");
    }

    @Test @Config(sdk = 28)
    public void aRecreationAtTheSameWidthKeepsBothListsWhereTheyWere() {
        open(WIDE);
        select(category("section_interface"), WIDE);
        listPane().setSelectionFromTop(position(listPane(), "section_comments"), 0);
        pageList().setSelectionFromTop(12, 0);
        settle(WIDE);
        String row = topKey(pageList()), categoryRow = topKey(listPane());
        assertNotNull(categoryRow);
        recreate(WIDE);
        assertTrue(page.twoPanes());
        assertEquals(row, topKey(pageList()));
        assertEquals(categoryRow, topKey(listPane()));
    }

    /** The result and the page's own row are two controls of one setting, both on screen (#857). */
    @Test public void aSwitchFlippedInTheSearchFlipsOnThePageToo() throws Exception {
        open(WIDE);
        String key = null, title = null;
        for (Object item : items(pageList().getAdapter())) {
            if (item instanceof TogglePreference && ((Preference) item).isEnabled()) {
                key = ((Preference) item).getKey();
                title = String.valueOf(((Preference) item).getTitle());
                break;
            }
        }
        assertNotNull("the first page has no switch", key);
        page.openSearch();
        settle(WIDE);
        android.preference.SwitchPreference found = (android.preference.SwitchPreference) result(title);
        android.preference.SwitchPreference own = null;
        for (Object item : items(pageList().getAdapter())) {
            if (item instanceof Preference && key.equals(((Preference) item).getKey()))
                own = (android.preference.SwitchPreference) item;
        }
        assertNotNull(own);
        assertNotSame(found, own);
        boolean before = own.isChecked();
        found.setChecked(!before);
        settle(WIDE);
        assertEquals("the page's row kept the old value", !before, own.isChecked());
        own.setChecked(before);
        settle(WIDE);
        assertEquals(before, found.isChecked());
    }

    /** A link to a row opens its page beside the list, with its category in sight there (#857). */
    @Test public void aLinkToARowOpensItBesideTheListWithItsCategoryInSight() {
        Bundle link = new Bundle();
        link.putString("morphe_settings_section", "BEHAVIOR");
        link.putString("morphe_settings_target_key", "foldable_split_view_min_width_dp");
        open(WIDE, link, new TikTokPreferenceFragment());
        assertTrue(page.twoPanes());
        assertTrue(category("section_behavior").isCurrent());
        assertInSight(pageList(), "foldable_split_view_min_width_dp");
        assertInSight(listPane(), "section_behavior");
    }

    @Test @Config(qualifiers = "ar-ldrtl-w840dp-h900dp-night-mdpi")
    public void theCategoriesStartOnTheRightInArabic() {
        open(WIDE);
        assertTrue(page.twoPanes());
        int[] categories = new int[2], rows = new int[2];
        listPane().getLocationInWindow(categories);
        pageList().getLocationInWindow(rows);
        assertTrue("the categories aren't on the right", categories[0] > rows[0]);
        assertEquals(WIDE, categories[0] + listPane().getWidth(), 2);
    }

    /** Settings that fail after the wide screen opened its first page. */
    public static class Broken extends TikTokPreferenceFragment {
        @Override protected void initialize() {
            super.initialize();
            throw new IllegalStateException("a page failed");
        }
    }

    /** The recovery page shows its rows in one column, whatever the wide screen opened first (#857). */
    @Test public void aFailedStartShowsItsWayOutOnAWideWindow() {
        open(WIDE, null, new Broken());
        assertFalse(page.twoPanes());
        assertEquals(View.GONE, ((View) listPane().getParent()).getVisibility());
        ListView rows = pageList();
        assertTrue(shows(rows, TikTokPreferenceFragment.INITIALIZATION_ERROR_KEY));
        assertTrue(shows(rows, TikTokPreferenceFragment.INITIALIZATION_RETRY_KEY));
        assertTrue(shows(rows, TikTokPreferenceFragment.INITIALIZATION_BACK_KEY));
    }

    private void open(int width) {
        open(width, null, new TikTokPreferenceFragment());
    }

    private void open(int width, Bundle arguments, TikTokPreferenceFragment fragment) {
        owner = Robolectric.buildActivity(Page.class).setup().visible();
        Activity activity = owner.get();
        Utils.setContext(activity);
        page = fragment;
        if (arguments != null) page.setArguments(arguments);
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, page).commit();
        settle(width);
    }

    private void layOut(int width) {
        View root = page.getView();
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, HEIGHT);
    }

    private String paneName() {
        TextView name = page.getView().findViewWithTag(TikTokPreferenceFragment.PANE_TITLE_TAG);
        return name.getVisibility() == View.VISIBLE ? String.valueOf(name.getText()) : null;
    }

    private static int position(ListView list, String key) {
        return SettingsPageList.position(list, key);
    }

    private static String topKey(ListView list) {
        return SettingsPageList.place(list).key;
    }

    private static View visibleRow(ListView list, String key) {
        int at = position(list, key);
        assertTrue("no row for " + key, at >= 0);
        View row = list.getChildAt(at - list.getFirstVisiblePosition());
        assertNotNull(key + " is out of sight", row);
        return row;
    }

    /** [list]'s rows that take room. One with no height can drop out of a layout and nobody sees it. */
    private static List<View> sized(ListView list) {
        List<View> rows = new java.util.ArrayList<>();
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i).getHeight() > 0) rows.add(list.getChildAt(i));
        }
        return rows;
    }

    private static void assertInSight(ListView list, String key) {
        int at = position(list, key);
        assertTrue("no row for " + key, at >= 0);
        assertTrue(key + " is out of sight", at >= list.getFirstVisiblePosition()
                && at <= list.getLastVisiblePosition());
    }

    private void tap(ListView list, String key) {
        int at = position(list, key);
        assertTrue("no row for " + key, at >= 0);
        if (list.getChildAt(at - list.getFirstVisiblePosition()) == null) {
            list.setSelection(at);
            settle(WIDE);
        }
        assertTrue(list.performItemClick(visibleRow(list, key), at, list.getAdapter().getItemId(at)));
        settle(WIDE);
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
        settle(width, HEIGHT);
    }

    private void settle(int width, int height) {
        owner.get().getFragmentManager().executePendingTransactions();
        for (int frame = 0; frame < 4; frame++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));
            View root = page.getView();
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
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
