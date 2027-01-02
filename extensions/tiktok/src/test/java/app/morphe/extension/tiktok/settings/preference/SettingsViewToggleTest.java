/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.preference.PreferenceGroup;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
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

/**
 * The row after Report a problem switches the home page between pages folded under their rows and every
 * page open in one list, and the choice comes back on the next open, paused or not. The restart
 * bar and the search sit on the cards' 18 dp side line.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h640dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class SettingsViewToggleTest {
    private static final int WIDTH = 360;
    private static final int HEIGHT = 640;

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();
    private final List<String> owedBefore = new ArrayList<>();
    private ActivityController<Page> owner;
    private TikTokPreferenceFragment page;

    public static class Page extends Activity {
        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            Utils.setIsDarkModeEnabled(true);
            super.onCreate(state);
        }
    }

    @Before public void installControls() throws Exception {
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                statuses.put(field, field.getBoolean(null));
                field.setBoolean(null, true);
            }
        }
        owedBefore.addAll(AbstractPreferenceFragment.restartPending);
        Settings.SETTINGS_AS_LIST.resetToDefault();
        Settings.SETTINGS_CATEGORY_GRID.resetToDefault();
    }

    @After public void restore() throws Exception {
        if (owner != null) owner.close();
        Method reset = HushfeedPause.class.getDeclaredMethod("resetForTests");
        reset.setAccessible(true);
        reset.invoke(null);
        Settings.SETTINGS_AS_LIST.resetToDefault();
        Settings.SETTINGS_CATEGORY_GRID.resetToDefault();
        AbstractPreferenceFragment.restartPending.clear();
        AbstractPreferenceFragment.restartPending.addAll(owedBefore);
        for (var entry : statuses.entrySet()) entry.getKey().setBoolean(null, entry.getValue());
        Utils.setIsDarkModeEnabled(true);
    }

    private void openHome() {
        owner = Robolectric.buildActivity(Page.class).setup().visible();
        Activity activity = owner.get();
        Utils.setContext(activity);
        page = new TikTokPreferenceFragment();
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, page).commit();
        activity.getFragmentManager().executePendingTransactions();
        layoutPage();
    }

    private void layoutPage() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        View root = page.getView();
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, HEIGHT);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private ListView list() {
        return page.getView().findViewById(android.R.id.list);
    }

    private ListAdapter adapter() {
        return list().getAdapter();
    }

    private int position(Object wanted) {
        ListAdapter adapter = adapter();
        for (int position = 0; position < adapter.getCount(); position++) {
            if (adapter.getItem(position) == wanted) return position;
        }
        return -1;
    }

    private Preference keyed(String key) {
        Preference found = page.getPreferenceScreen().findPreference(key);
        assertNotNull("nothing keyed " + key, found);
        return found;
    }

    private void tap(Preference row) {
        assertTrue(row.getOnPreferenceClickListener().onPreferenceClick(row));
        layoutPage();
    }

    private View render(Preference row) {
        int position = position(row);
        assertTrue("not on the page: " + row.getKey(), position >= 0);
        View view = adapter().getView(position, null, list());
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, WIDTH, view.getMeasuredHeight());
        return view;
    }

    private int dp(int value) {
        return SettingsUi.dp(owner.get(), value);
    }

    /** The row's chevron when it shows, else null. A detached row is never isShown(). */
    private static View chevron(View row) {
        View chevron = row.findViewWithTag(ScreenColors.CHEVRON);
        if (chevron == null || chevron.getVisibility() != View.VISIBLE
                || ((View) chevron.getParent()).getVisibility() != View.VISIBLE) return null;
        return chevron;
    }

    /** The home page's rows for the pages that open in place, About left out. */
    private List<SettingsMenuPreference> pages() {
        List<SettingsMenuPreference> pages = new ArrayList<>();
        ListAdapter adapter = adapter();
        for (int position = 0; position < adapter.getCount(); position++) {
            Object item = adapter.getItem(position);
            if (item instanceof SettingsMenuPreference
                    && ((SettingsMenuPreference) item).getKey().startsWith("section_")) {
                pages.add((SettingsMenuPreference) item);
            }
        }
        assertTrue("too few pages to mean anything: " + pages.size(), pages.size() >= 10);
        return pages;
    }

    /** How many of [group]'s rows the list draws. */
    private int shownRows(PreferenceGroup group) {
        int shown = 0;
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference child = group.getPreference(index);
            if (position(child) >= 0) shown++;
            if (child instanceof PreferenceGroup) shown += shownRows((PreferenceGroup) child);
        }
        return shown;
    }

    private void assertEveryPageOpenInPlace() {
        for (SettingsMenuPreference menu : pages()) {
            assertFalse(menu.getTitle() + " still folds", menu.isExpandable());
            assertFalse(menu.getTitle() + " can still be tapped", menu.isSelectable());
            assertTrue(menu.getTitle() + " shows none of its rows", shownRows(menu) > 0);
            View row = render(menu);
            assertNull(menu.getTitle() + " promises a tap with a chevron", chevron(row));
            assertTrue(menu.getTitle() + " isn't read as the heading of its rows", row.isAccessibilityHeading());
        }
    }

    private void assertEveryPageFolded() {
        for (SettingsMenuPreference menu : pages()) {
            assertTrue(menu.getTitle() + " doesn't fold", menu.isExpandable());
            assertFalse(menu.getTitle() + " is open", menu.isExpanded());
            assertTrue(menu.getTitle() + " can't be tapped", menu.isSelectable());
            assertEquals(menu.getTitle() + " shows its rows folded", 0, shownRows(menu));
        }
    }

    @Test public void theToggleFollowsReportAProblemAndNamesTheViewATapGives() {
        openHome();
        Preference toggle = keyed(SettingsViewTogglePreference.KEY);
        assertEquals("the toggle isn't right under Report a problem",
                position(keyed(TikTokPreferenceFragment.REPORT_PROBLEM_KEY)) + 1, position(toggle));
        List<SettingsMenuPreference> pages = pages();
        assertTrue("the toggle isn't under the categories",
                position(toggle) > position(pages.get(pages.size() - 1)));
        assertEquals("Show all settings as a list", String.valueOf(toggle.getTitle()));
        assertNotNull("the toggle has no icon", toggle.getIcon());
        assertTrue("a tap switches in place", ((SettingsViewTogglePreference) toggle).actsOnTap());

        View row = render(toggle);
        // 48 dp, and the 6 dp of air over the card it opens (HushGram's 2026-12-28 cards).
        assertEquals("the toggle isn't a 48 dp row", dp(48 + 6), row.getMinimumHeight());
        assertNull("the toggle promises a page with a chevron", chevron(row));
        Drawable background = row.getBackground();
        if (background instanceof RippleDrawable) background = ((RippleDrawable) background).getDrawable(0);
        assertTrue("the toggle isn't drawn as a page row", background instanceof InsetDrawable);
        InsetDrawable inset = (InsetDrawable) background;
        inset.setBounds(0, 0, row.getWidth(), row.getHeight());
        assertEquals("the toggle isn't a card on the cards' side margin", dp(ScreenColors.CARD_SIDE_DP),
                inset.getDrawable().getBounds().left);

        // The grid switch shares its card, right under it (S22, 12-12: only one switch showed).
        Preference grid = keyed(SettingsViewTogglePreference.GRID_KEY);
        assertEquals("the grid switch isn't right under the list switch", position(toggle) + 1, position(grid));
        assertEquals("Show categories as a grid", String.valueOf(grid.getTitle()));
        assertNotNull("the grid switch has no icon", grid.getIcon());
        assertNull("the grid switch promises a page with a chevron", chevron(render(grid)));
    }

    @Test public void aCategorysGlyphIsNotCutOffByItsFrame() {
        openHome();
        for (SettingsMenuPreference menu : pages()) {
            View icon = render(menu).findViewById(android.R.id.icon);
            View frame = (View) icon.getParent();
            assertEquals(menu.getTitle() + "'s glyph", dp(22), icon.getHeight());
            assertTrue(menu.getTitle() + "'s glyph starts above its frame", icon.getTop() >= 0);
            assertTrue(menu.getTitle() + "'s glyph runs out of its frame", icon.getBottom() <= frame.getHeight());
        }
    }

    /**
     * The grid shows a tile per category in place of their rows and group names, a tile opens its
     * page, and the choice is saved. The list view has no grid switch, since it has no categories.
     */
    @Test public void theGridShowsATilePerCategoryAndATileOpensItsPage() {
        openHome();
        int categories = pages().size();
        tap(keyed(SettingsViewTogglePreference.GRID_KEY));
        assertTrue("the grid wasn't saved", Settings.SETTINGS_CATEGORY_GRID.get());
        assertEquals("Show categories as rows", String.valueOf(keyed(SettingsViewTogglePreference.GRID_KEY).getTitle()));
        assertEquals("the categories' rows stayed beside the grid", -1, position(keyed("section_playback")));
        View grid = render(keyed(CategoryGrid.KEY));
        List<View> tiles = new ArrayList<>();
        collectTiles(grid, tiles);
        assertEquals("not a tile per category", categories, tiles.size());
        View playback = null;
        for (View tile : tiles) {
            TextView name = tile.findViewById(android.R.id.title);
            if ("Playback".equals(String.valueOf(name.getText()))) playback = tile;
            assertTrue(name.getText() + "'s tile is under 48 dp", tile.getHeight() >= dp(48));
        }
        assertNotNull("there's no Playback tile", playback);
        assertTrue(playback.performClick());
        layoutPage();
        assertTrue("the tile didn't open Playback", position(keyed(Settings.AUTO_ADVANCE.key)) >= 0);
        assertEquals("the grid stayed on the page", -1, position(keyed(CategoryGrid.KEY)));

        owner.close();
        openHome();
        assertTrue("the grid didn't come back on the next open", position(keyed(CategoryGrid.KEY)) >= 0);
        tap(keyed(SettingsViewTogglePreference.KEY));
        assertTrue(Settings.SETTINGS_AS_LIST.get());
        assertNull("the list view kept the grid switch",
                page.getPreferenceScreen().findPreference(SettingsViewTogglePreference.GRID_KEY));
        assertEquals("the list view shows the grid", -1, position(keyed(CategoryGrid.KEY)));
    }

    private static void collectTiles(View view, List<View> tiles) {
        if (CategoryGrid.TILE_TAG.equals(view.getTag())) tiles.add(view);
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) collectTiles(((ViewGroup) view).getChildAt(i), tiles);
        }
    }

    /** The status card sits on the cards' 18 dp side line, as wide as the cards around it. */
    @Test public void theStatusCardIsAsWideAsTheOtherCards() {
        openHome();
        View holder = render(keyed(SettingsStatusPreference.KEY));
        assertEquals("the status card is wider than the cards", dp(ScreenColors.CARD_SIDE_DP), holder.getPaddingStart());
        assertEquals(dp(ScreenColors.CARD_SIDE_DP), holder.getPaddingEnd());
    }

    @Test public void aTapShowsEveryPageOpenAndATapBackFoldsThem() {
        openHome();
        assertEveryPageFolded();

        tap(keyed(SettingsViewTogglePreference.KEY));
        assertTrue("the list view wasn't saved", Settings.SETTINGS_AS_LIST.get());
        assertEquals("Show settings by category",
                String.valueOf(keyed(SettingsViewTogglePreference.KEY).getTitle()));
        assertEquals("the way back to the categories isn't right under the search",
                position(keyed("action_search_settings")) + 1,
                position(keyed(SettingsViewTogglePreference.KEY)));
        assertEveryPageOpenInPlace();

        tap(keyed(SettingsViewTogglePreference.KEY));
        assertFalse("the category view wasn't saved", Settings.SETTINGS_AS_LIST.get());
        assertEquals("Show all settings as a list",
                String.valueOf(keyed(SettingsViewTogglePreference.KEY).getTitle()));
        assertEveryPageFolded();
    }

    @Test public void theListViewComesBackOnTheNextOpenEvenWhilePaused() throws Exception {
        Settings.SETTINGS_AS_LIST.save(true);
        Method pause = HushfeedPause.class.getDeclaredMethod("pauseForTests", HushfeedPause.Reason.class);
        pause.setAccessible(true);
        pause.invoke(null, HushfeedPause.Reason.SWITCH);
        openHome();
        assertEquals("Show settings by category",
                String.valueOf(keyed(SettingsViewTogglePreference.KEY).getTitle()));
        assertEveryPageOpenInPlace();
    }

    @Test public void aSearchFoldsTheListAndEndingItOpensItAgain() throws Exception {
        Settings.SETTINGS_AS_LIST.save(true);
        openHome();
        tap(keyed("action_search_settings"));
        assertNull("the toggle sits between the search and its results",
                page.getPreferenceScreen().findPreference(SettingsViewTogglePreference.KEY));
        for (SettingsMenuPreference menu : pages()) {
            assertEquals(menu.getTitle() + " stayed open under the search", 0, shownRows(menu));
        }

        Method close = TikTokPreferenceFragment.class.getDeclaredMethod("closeSearch");
        close.setAccessible(true);
        assertTrue((Boolean) close.invoke(page));
        layoutPage();
        assertNotNull("the toggle didn't come back", page.getPreferenceScreen()
                .findPreference(SettingsViewTogglePreference.KEY));
        assertEveryPageOpenInPlace();
        assertTrue("ending the search changed the view", Settings.SETTINGS_AS_LIST.get());
    }

    @Test public void theRestartBarIsAGreenButtonOnTheCardsLine() throws Exception {
        openHome();
        AbstractPreferenceFragment.restartPending.add(Settings.REGION_SPOOF.key);
        Method refresh = TikTokPreferenceFragment.class.getDeclaredMethod("refreshRestartPending");
        refresh.setAccessible(true);
        refresh.invoke(page);
        layoutPage();

        // Pinned under the list, not a row of it (S22, 12-07: it sat between the chips and Search).
        assertEquals("the restart button is a row of the list", -1, position(keyed(RestartPendingPreference.KEY)));
        ViewGroup slot = page.getView().findViewWithTag(TikTokPreferenceFragment.RESTART_SLOT_TAG);
        assertNotNull("no slot under the list for the restart button", slot);
        assertEquals(View.VISIBLE, slot.getVisibility());
        int[] listAt = new int[2];
        int[] slotAt = new int[2];
        list().getLocationInWindow(listAt);
        slot.getLocationInWindow(slotAt);
        assertTrue("the button isn't under the list", slotAt[1] >= listAt[1] + list().getHeight());
        assertSame(page.getView(), slot.getParent());
        assertEquals("the button isn't at the bottom of the page", page.getView().getHeight(), slot.getBottom());
        View holder = slot.getChildAt(0);
        assertNotNull(holder);
        assertTrue("the restart bar was painted over as a page row",
                holder.getBackground() instanceof ColorDrawable);
        assertEquals(dp(16), holder.getPaddingStart());
        assertEquals(dp(16), holder.getPaddingEnd());

        TextView bar = holder.findViewWithTag(RestartPendingPreference.ROW_TAG);
        assertNotNull("no restart bar", bar);
        assertEquals("Tap to apply changes", bar.getText().toString());
        assertTrue("a screen reader isn't told what's owed",
                String.valueOf(bar.getContentDescription()).endsWith("Restart TikTok to apply this change"));
        assertTrue("the bar is shorter than 56 dp", bar.getHeight() >= dp(56));
        assertEquals(dp(16), bar.getLeft());
        assertEquals(WIDTH - dp(16), bar.getRight());
        assertEquals(Color.WHITE, bar.getCurrentTextColor());
        assertEquals(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15,
                owner.get().getResources().getDisplayMetrics()), bar.getTextSize(), 0.01f);
        Drawable arrow = bar.getCompoundDrawablesRelative()[0];
        assertNotNull("the bar has no restart glyph", arrow);
        assertEquals(new Rect(0, 0, dp(30), dp(30)), arrow.getBounds());
        assertNotNull("the bar has no chevron at its end", bar.getCompoundDrawablesRelative()[2]);

        assertTrue("the bar shows no press", bar.getBackground() instanceof RippleDrawable);
        Drawable surface = ((RippleDrawable) bar.getBackground()).getDrawable(0);
        assertTrue(surface instanceof GradientDrawable);
        assertEquals(dp(14), ((GradientDrawable) surface).getCornerRadius(), 0.01f);
        Bitmap bitmap = Bitmap.createBitmap(200, 60, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.BLACK);
        surface.setBounds(0, 0, 200, 60);
        surface.draw(canvas);
        assertNear("the bar isn't green", 0xFF2E7D32, bitmap.getPixel(100, 30));
        bitmap.recycle();
    }

    /** The search waits behind the bar's button (HushGram's 2026-12-28 bar); its field sits on the cards' line. */
    @Test public void theSearchFoldsIntoTheBarAndItsFieldSitsOnTheCardsLine() {
        openHome();
        View entry = render(keyed("action_search_settings"));
        assertEquals("the folded search still takes room on the page", 0, entry.getHeight());
        assertFalse("the folded search takes a tap", keyed("action_search_settings").isSelectable());

        View button = page.getView().findViewWithTag(SettingsHeaderPreference.SEARCH_BUTTON_TAG);
        assertTrue(button.performClick());
        layoutPage();
        View input = render(keyed("action_search_settings"));
        EditText text = input.findViewWithTag("settings_search_input");
        assertNotNull(text);
        View frame = (View) text.getParent();
        assertEquals("the search field's start edge is off the line", dp(16), frame.getLeft());
        assertEquals("the search field's end edge is off the line", WIDTH - dp(16), frame.getRight());
        assertTrue(frame.getLayoutParams() instanceof ViewGroup.MarginLayoutParams);
    }

    /**
     * A page another one opened over (a section, the Lab) waits on the back stack with no view.
     * It held its old view tree there through the bar, chip and restart slots and the bar's title,
     * and builds all of them again when it comes back.
     */
    @Test public void aPageUnderAnotherLetsGoOfItsOldViewsAndBuildsThemAgain() throws Exception {
        openHome();
        View before = page.getView();
        Object header = read(page, "masterHeader");
        assertNotNull("the bar has no title to begin with", read(header, "brandView"));
        Activity activity = owner.get();
        activity.getFragmentManager().beginTransaction()
                .replace(android.R.id.content, new android.app.Fragment())
                .addToBackStack(null)
                .commit();
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNull(page.getView());
        for (String slot : new String[] {"barSlot", "chipSlot", "restartSlot"}) {
            assertNull(slot + " still holds the page's old views", read(page, slot));
        }
        assertNull("the bar's title still holds the page's old views", read(header, "brandView"));

        assertTrue(activity.getFragmentManager().popBackStackImmediate());
        layoutPage();
        assertNotSame(before, page.getView());
        assertNotNull("no restart slot after coming back",
                page.getView().findViewWithTag(TikTokPreferenceFragment.RESTART_SLOT_TAG));
        assertNotNull("no pinned chips slot after coming back",
                page.getView().findViewWithTag(TikTokPreferenceFragment.PINNED_CHIPS_TAG));
        assertNotNull("the bar came back without its title", read(header, "brandView"));
    }

    /**
     * The green button's restart opens the page already scrolled down to the row it was tapped
     * from. The chips scrolled away with the page's top, so their pinned copy has to be there
     * from the start, with the open page's own chip in view.
     */
    @Test public void aPageThatOpensScrolledDownAfterARestartHasItsPinnedChips() {
        owner = Robolectric.buildActivity(Page.class).setup().visible();
        Activity activity = owner.get();
        Utils.setContext(activity);
        page = TikTokPreferenceFragment.home("home:INTERFACE#" + Settings.TOUCH_TARGET_SCALE.key);
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, page).commit();
        activity.getFragmentManager().executePendingTransactions();
        // The window lays the page out itself here, the way the phone does.
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue("the page opened at its top", list().getFirstVisiblePosition() > 0);
        View slot = page.getView().findViewWithTag(TikTokPreferenceFragment.PINNED_CHIPS_TAG);
        View strip = slot.findViewWithTag(CategoryStrip.TAG);
        assertNotNull("no pinned chips on a page that opened scrolled down", strip);
        assertTrue("the pinned chips have no height", slot.getHeight() >= dp(48));
        View current = null;
        android.view.ViewGroup chips = (android.view.ViewGroup)
                ((android.view.ViewGroup) ((android.view.ViewGroup) strip).getChildAt(0)).getChildAt(0);
        for (int index = 0; index < chips.getChildCount(); index++) {
            if (chips.getChildAt(index).isSelected()) current = chips.getChildAt(index);
        }
        assertNotNull("no chip is outlined", current);
        android.graphics.Rect seen = new android.graphics.Rect();
        assertTrue("the open page's chip is out of view", current.getGlobalVisibleRect(seen));
        assertEquals("the open page's chip is cut off", current.getWidth(), seen.width());
    }

    /** Back used to scroll the main page until the category that was open sat at its very top. */
    @Test public void backFindsTheMainPageWhereItWasLeft() {
        openHome();
        for (int scrolled : new int[] {0, 5}) {
            list().setSelectionFromTop(scrolled, 0);
            layoutPage();
            int first = list().getFirstVisiblePosition();
            SettingsMenuPreference lowest = null;
            for (SettingsMenuPreference row : pages()) {
                int at = position(row);
                if (at > first && at < list().getLastVisiblePosition()) lowest = row;
            }
            assertNotNull("no category in view under the first row", lowest);
            int top = list().getChildAt(position(lowest) - first).getTop();
            assertTrue("the category is at the very top already", top > dp(48));
            tap(lowest);
            assertTrue("no page opened", page.closePage());
            layoutPage();
            View back = list().getChildAt(position(lowest) - list().getFirstVisiblePosition());
            assertNotNull("the category is out of view", back);
            assertEquals("the main page moved", top, back.getTop());
        }
    }

    @Test public void backFromAPageAChipLedToShowsThatPagesCategory() {
        openHome();
        tap(pages().get(0));
        page.selectSection(TikTokPreferenceFragment.Section.PLAYBACK);
        layoutPage();
        assertTrue("no page is open", page.closePage());
        layoutPage();
        int at = position(keyed("section_playback"));
        assertTrue("its category is out of view", at >= list().getFirstVisiblePosition() && at <= list().getLastVisiblePosition());
    }

    private static Object read(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void assertNear(String message, int expected, int actual) {
        int distance = Math.abs(Color.red(expected) - Color.red(actual))
                + Math.abs(Color.green(expected) - Color.green(actual))
                + Math.abs(Color.blue(expected) - Color.blue(actual));
        assertTrue(message + String.format(": expected %08X, was %08X", expected, actual), distance <= 24);
    }
}
