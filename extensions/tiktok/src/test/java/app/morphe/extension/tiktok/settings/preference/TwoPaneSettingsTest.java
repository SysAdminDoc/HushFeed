/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.*;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.preference.SwitchPreference;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.UiCapture;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.TikTokActivityHook;

import com.bytedance.ies.ugc.aweme.commercialize.compliance.personalization.AdPersonalizationActivity;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * On a window 600 dp wide or more, the categories stay on one side and
 * the open one's page shows on the other. A narrower window keeps the single list and its strip.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w800dp-h900dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class TwoPaneSettingsTest {
    private static final String STRIP = "hushfeed_category_strip";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();
    private ActivityController<Host> owner;
    private int width, height;

    /** TikTok's own settings screen, which takes a size change itself instead of starting again. */
    public static class Host extends AdPersonalizationActivity {
        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            Utils.setIsDarkModeEnabled(true);
            super.onCreate(state);
            TikTokActivityHook.initialize(this);
        }

        @Override public void onBackPressed() {
            if (!TikTokActivityHook.handleBackPressed(this)) super.onBackPressed();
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
        reset();
    }

    @After public void restore() throws Exception {
        if (owner != null) owner.close();
        reset();
        for (var entry : statuses.entrySet()) entry.getKey().setBoolean(null, entry.getValue());
    }

    private static void reset() {
        Settings.SETTINGS_AS_LIST.resetToDefault();
        Settings.SETTINGS_CATEGORY_GRID.resetToDefault();
        Settings.FOLDABLE_SPLIT_VIEW.resetToDefault();
        Settings.FOLDABLE_SPLIT_VIEW_MIN_WIDTH_DP.resetToDefault();
        Settings.SANITIZE_SHARING_LINKS.resetToDefault();
    }

    private void open(String... extras) {
        Intent intent = new Intent().setAction("morphe_settings").putExtra("morphe", true);
        for (int i = 0; i < extras.length; i += 2) intent.putExtra(extras[i], extras[i + 1]);
        owner = Robolectric.buildActivity(Host.class, intent).setup().visible();
        Configuration now = owner.get().getResources().getConfiguration();
        width = now.screenWidthDp;
        height = now.screenHeightDp;
        settle();
    }

    /** A fold or an unfold, handed to the open screen the way TikTok's manifest asks for. */
    private void resize(int toWidth, int toHeight) {
        width = toWidth;
        height = toHeight;
        RuntimeEnvironment.setQualifiers("+w" + toWidth + "dp-h" + toHeight + "dp");
        Configuration changed = new Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());
        owner.get().getResources().updateConfiguration(changed, null);
        owner.get().onConfigurationChanged(changed);
        settle();
    }

    /** The same change on a screen that starts again for it, as TikTok Lite's does. */
    private void recreateAt(int toWidth, int toHeight) {
        width = toWidth;
        height = toHeight;
        RuntimeEnvironment.setQualifiers("+w" + toWidth + "dp-h" + toHeight + "dp");
        owner.recreate();
        settle();
    }

    private void settle() {
        owner.get().getFragmentManager().executePendingTransactions();
        View decor = owner.get().getWindow().getDecorView();
        for (int frame = 0; frame < 6; frame++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
            layOut(decor);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        // The window's own pass keeps the size it opened with, so the test's size goes last.
        layOut(decor);
    }

    private void layOut(View decor) {
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, width, height);
    }

    private void capture(String name) {
        try {
            UiCapture.save(owner.get().getWindow().getDecorView(), name, width, height);
        } catch (Exception failed) {
            throw new AssertionError(name, failed);
        }
    }

    private TikTokPreferenceFragment page() {
        return (TikTokPreferenceFragment) owner.get().getFragmentManager().findFragmentByTag("hushfeed_settings_root");
    }

    private ListView pageList() {
        return page().getView().findViewById(android.R.id.list);
    }

    private ListView mainList() {
        return page().getView().findViewById(SettingsPanes.MAIN_LIST_ID);
    }

    private boolean twoPanes() {
        return mainList().getVisibility() == View.VISIBLE;
    }

    private String pageName() {
        TextView name = page().getView().findViewWithTag(SettingsPanes.PAGE_NAME_TAG);
        return name.isShown() ? name.getText().toString() : null;
    }

    private static int at(ListView list, String key) {
        return SettingsPanes.position(list, key);
    }

    private static View row(ListView list, String key) {
        int position = at(list, key);
        assertTrue("no row for " + key, position >= 0);
        View row = list.getChildAt(position - list.getFirstVisiblePosition());
        assertNotNull(key + " is out of sight", row);
        return row;
    }

    private void tap(ListView list, String key) {
        int position = at(list, key);
        assertTrue("no row for " + key, position >= 0);
        View row = list.getChildAt(position - list.getFirstVisiblePosition());
        if (row == null) {
            list.setSelection(position);
            settle();
            row = row(list, key);
        }
        assertTrue(list.performItemClick(row, position, list.getAdapter().getItemId(position)));
        settle();
    }

    private void scroll(ListView list, int position, int top) {
        list.setSelectionFromTop(position, top);
        settle();
    }

    private String topKey(ListView list) {
        return SettingsPanes.place(list).key;
    }

    private boolean current(String key) {
        return ((SettingsMenuPreference) page().findPreference(key)).isCurrent();
    }

    private void assertOnePane(String openName) {
        assertFalse("the main page still has a pane of its own", twoPanes());
        assertEquals(width, pageList().getWidth());
        assertNull(pageName());
        assertEquals("the strip and the open page disagree", openName != null,
                page().getView().findViewWithTag(STRIP) != null);
        TextView named = page().getView().findViewWithTag(SettingsHeaderPreference.PAGE_NAME_TAG);
        assertEquals(openName, named.isShown() ? named.getText().toString() : null);
    }

    private void assertTwoPanes(String openName) {
        assertTrue("the main page has no pane", twoPanes());
        assertEquals(width * 0.45, mainList().getWidth(), 1);
        assertEquals(width * 0.55, pageList().getWidth(), 1);
        assertEquals(openName, pageName());
        assertNull("the strip shows beside the categories", page().getView().findViewWithTag(STRIP));
        assertEquals("the page repeats the main page's search", -1, at(pageList(), "action_search_settings"));
    }

    @Test public void aWideWindowKeepsTheCategoriesBesideTheOpenPage() {
        open();
        assertTwoPanes("Privacy");
        assertTrue(current("section_privacy"));
        assertTrue(at(mainList(), "action_search_settings") >= 0);
        tap(mainList(), "section_downloads");
        assertTwoPanes("Downloads");
        assertTrue(current("section_downloads"));
        assertFalse(current("section_privacy"));
        assertTrue(at(pageList(), "download_video_quality") >= 0);
        assertEquals("the page's rows show among the categories", -1, at(mainList(), "download_video_quality"));
        assertTrue(at(mainList(), "section_privacy") >= 0);
        capture("two-pane/downloads.png");
    }

    /** Lays out a frame after each message, so a frame drawn part way through a tap is seen too. */
    @Test @Config(sdk = {28, 34, 36})
    public void aTapTurnsThePageInOneFrameAndLeavesTheCategoriesStill() {
        open();
        ListView main = mainList(), pages = pageList();
        View decor = owner.get().getWindow().getDecorView();
        Map<View, Object> looks = new LinkedHashMap<>();
        java.util.List<Integer> tops = new java.util.ArrayList<>();
        for (int i = 0; i < main.getChildCount(); i++) {
            looks.put(main.getChildAt(i), main.getChildAt(i).getBackground());
            tops.add(main.getChildAt(i).getTop());
        }
        int[] rebuilt = {0};
        main.getAdapter().registerDataSetObserver(new android.database.DataSetObserver() {
            @Override public void onChanged() { rebuilt[0]++; }
        });
        View from = row(main, "section_privacy"), to = row(main, "section_downloads");
        Object firstPrivacy = pages.getItemAtPosition(0);
        int at = at(main, "section_downloads");
        main.performItemClick(to, at, main.getAdapter().getItemId(at));

        var looper = Shadows.shadowOf(Looper.getMainLooper());
        int frames = 0;
        do {
            layOut(decor);
            assertEquals("the last page's Reset to defaults showed among the categories", -1,
                    at(main, TikTokPreferenceFragment.RESET_PAGE_KEY));
            boolean turned = !"Privacy".equals(pageName());
            assertEquals(turned ? "Downloads" : "Privacy", pageName());
            assertTrue("a frame with an empty page", pages.getChildCount() > 1);
            assertEquals("the name and the rows disagree", turned, at(pages, "download_video_quality") >= 0);
            if (!turned) assertSame(firstPrivacy, pages.getItemAtPosition(0));
            else assertEquals(0, pages.getFirstVisiblePosition());
            assertEquals("the mark and the page disagree", turned, to.createAccessibilityNodeInfo().isSelected());
            assertEquals(!turned, from.createAccessibilityNodeInfo().isSelected());
            assertEquals(looks.size(), main.getChildCount());
            int i = 0;
            for (var look : looks.entrySet()) {
                View row = main.getChildAt(i);
                assertSame("a category's row was swapped", look.getKey(), row);
                assertEquals((int) tops.get(i++), row.getTop());
                if (row != from && row != to) assertSame(main.getItemAtPosition(i - 1) + " in frame " + frames,
                        look.getValue(), row.getBackground());
            }
            if (looper.isIdle()) break;
            looper.runOneTask();
        } while (++frames < 200);
        settle();
        assertTwoPanes("Downloads");
        assertEquals("the categories were built again", 0, rebuilt[0]);
    }

    /** The list as drawn, without its scrollbar, which moves on its own. */
    private static int[] pixels(ListView list) {
        list.setVerticalScrollBarEnabled(false);
        var drawn = android.graphics.Bitmap.createBitmap(list.getWidth(), list.getHeight(),
                android.graphics.Bitmap.Config.ARGB_8888);
        list.draw(new android.graphics.Canvas(drawn));
        int[] pixels = new int[list.getWidth() * list.getHeight()];
        drawn.getPixels(pixels, 0, list.getWidth(), 0, 0, list.getWidth(), list.getHeight());
        drawn.recycle();
        return pixels;
    }

    private static void wait(int millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    private static void touch(ListView list, int action, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent event = android.view.MotionEvent.obtain(now, now, action, x, y, 0);
        list.dispatchTouchEvent(event);
        event.recycle();
    }

    /** The card [row] draws, inside the margins its background keeps at the sides and the ends. */
    private static android.graphics.RectF card(View row) {
        boolean first = ((Integer) row.getTag(ScreenColors.TAG_SURFACE) & 4) != 0;
        boolean last = ((Integer) row.getTag(ScreenColors.TAG_SURFACE) & 8) != 0;
        return new android.graphics.RectF(row.getLeft() + ScreenColors.CARD_SIDE_DP,
                row.getTop() + (first ? ScreenColors.CARD_AIR_DP : 0), row.getRight() - ScreenColors.CARD_SIDE_DP,
                row.getBottom() - (last ? ScreenColors.CARD_AIR_DP : 0));
    }

    /** How many pixels changed inside [row]'s rounded card and outside it. */
    private static int[] changed(ListView list, View row, int[] before, int[] after) {
        android.graphics.RectF card = card(row);
        int look = (Integer) row.getTag(ScreenColors.TAG_SURFACE);
        float radius = ScreenColors.CARD_RADIUS_DP;
        int[] count = {0, 0};
        for (int i = 0; i < before.length; i++) {
            if (before[i] == after[i]) continue;
            float x = i % list.getWidth() + 0.5f, y = i / list.getWidth() + 0.5f;
            boolean inside = card.contains(x, y);
            boolean top = (look & 4) != 0 && y < card.top + radius, bottom = (look & 8) != 0 && y > card.bottom - radius;
            if (inside && (top || bottom)) {
                float dx = Math.max(0, Math.max(card.left + radius - x, x - card.right + radius));
                float dy = top ? card.top + radius - y : y - card.bottom + radius;
                // A pixel of slack for the corner's soft edge.
                inside = Math.hypot(dx, dy) <= radius + 1;
            }
            count[inside ? 0 : 1]++;
        }
        return count;
    }

    private void assertPressAndFocusStayInside(ListView list, String key, String shot) {
        View row = row(list, key);
        int at = at(list, key);
        int[] calm = pixels(list);
        // On the name, clear of a switch and its "?".
        float x = 40, y = row.getTop() + row.getHeight() / 2f;
        touch(list, android.view.MotionEvent.ACTION_DOWN, x, y);
        wait(400);
        assertTrue(key + " never took the press", row.isPressed());
        int[] pressed = changed(list, row, calm, pixels(list));
        if (shot != null) capture("two-pane/pressed-" + shot + ".png");
        touch(list, android.view.MotionEvent.ACTION_CANCEL, x, y);
        wait(1000);

        list.requestFocusFromTouch();
        list.setSelectionFromTop(at, row.getTop());
        settle();
        row = row(list, key);
        assertTrue(key + " never took the focus", list.isFocused() && row.isSelected());
        int[] focused = changed(list, row, calm, pixels(list));
        if (shot != null) capture("two-pane/focused-" + shot + ".png");
        list.clearFocus();
        settle();
        assertTrue(key + " shows no press", pressed[0] > 0);
        assertTrue(key + " shows no focus", focused[0] > 0);
        assertEquals(key + "'s press spills out of its card", 0, pressed[1]);
        assertEquals(key + "'s focus spills out of its card", 0, focused[1]);
    }

    // Android 9 draws a ripple off screen; later ones only on a real display.
    @Test @Config(sdk = 28) public void aPressAndTheFocusStayInsideTheCard() {
        open();
        tap(mainList(), "section_feed_navigation");
        assertPressAndFocusStayInside(mainList(), "section_privacy", "first");
        assertPressAndFocusStayInside(mainList(), "section_region", "last");
        assertPressAndFocusStayInside(mainList(), "section_comments", "middle");
        assertPressAndFocusStayInside(mainList(), "section_feed_navigation", "open");
        tap(mainList(), "section_region");
        assertPressAndFocusStayInside(mainList(), "section_region", "open-last");
        for (int at = 0, seen = 0; seen < 4; at++) {
            Preference row = (Preference) pageList().getItemAtPosition(at);
            if (!row.isEnabled() || !row.isSelectable() || row.getKey() == null) continue;
            pageList().setSelection(at);
            settle();
            assertPressAndFocusStayInside(pageList(), row.getKey(), "page-" + seen++);
        }
    }

    @Test @Config(sdk = 28, qualifiers = "en-w411dp-h900dp-night-mdpi")
    public void aPressAndTheFocusStayInsideTheCardOnANarrowWindow() {
        open();
        assertPressAndFocusStayInside(pageList(), "section_privacy", "narrow");
        assertPressAndFocusStayInside(pageList(), "section_region", null);
    }

    @Test @Config(sdk = {28, 34}) public void theFocusShowsOnAGreyedRow() {
        open();
        ListView list = pageList();
        int at = at(list, "app_lock_timeout");
        assertFalse(((Preference) list.getItemAtPosition(at)).isEnabled());
        int[] calm = pixels(list);
        int top = row(list, "app_lock_timeout").getTop();
        list.requestFocusFromTouch();
        list.setSelectionFromTop(at, top);
        settle();
        int[] focused = changed(list, row(list, "app_lock_timeout"), calm, pixels(list));
        assertTrue("nothing shows the focus", focused[0] > 0);
        assertEquals(0, focused[1]);
    }

    @Test public void quickTapsEndOnTheLastPage() {
        open();
        ListView main = mainList();
        for (String key : new String[]{"section_downloads", "section_region", "section_privacy", "section_downloads"}) {
            int at = at(main, key);
            main.performItemClick(row(main, key), at, main.getAdapter().getItemId(at));
        }
        settle();
        assertTwoPanes("Downloads");
        for (String key : new String[]{"section_downloads", "section_region", "section_privacy"})
            assertEquals(key, key.equals("section_downloads"), row(main, key).createAccessibilityNodeInfo().isSelected());
        assertTrue(at(pageList(), "download_video_quality") >= 0);
    }

    @Test @Config(qualifiers = "en-w599dp-h900dp-night-mdpi")
    public void aNarrowWindowKeepsOneListAndTheStrip() {
        open();
        assertOnePane(null);
        tap(pageList(), "section_downloads");
        assertOnePane("Downloads");
        assertFalse(current("section_downloads"));
        assertTrue(at(pageList(), "action_search_settings") >= 0);
        owner.get().onBackPressed();
        settle();
        assertFalse(owner.get().isFinishing());
        assertOnePane(null);
    }

    @Test @Config(sdk = {28, 34, 36}, qualifiers = "en-w600dp-h900dp-night-mdpi")
    public void theSplitStartsAt600() {
        open();
        assertTwoPanes("Privacy");
        capture("two-pane/at-600.png");
    }

    @Test public void theCommentsSettingsNeverMoveTheWidth() {
        for (boolean comments : new boolean[]{false, true}) {
            for (int minimum : new int[]{320, 1600}) {
                Settings.FOLDABLE_SPLIT_VIEW.save(comments);
                Settings.FOLDABLE_SPLIT_VIEW_MIN_WIDTH_DP.save(minimum);
                open();
                assertTwoPanes("Privacy");
                resize(599, 900);
                assertOnePane(null);
                resize(800, 900);
                owner.close();
                owner = null;
            }
        }
    }

    @Test public void eachPaneKeepsItsOwnScroll() {
        open();
        int down = at(mainList(), "section_comments");
        scroll(mainList(), down, -10);
        assertEquals("section_comments", topKey(mainList()));
        tap(mainList(), "section_interface");
        assertEquals("a tap moved the categories", "section_comments", topKey(mainList()));
        scroll(pageList(), 12, 0);
        assertEquals(12, pageList().getFirstVisiblePosition());
        assertEquals("section_comments", topKey(mainList()));
        tap(mainList(), "section_inbox");
        assertNull("the next page opened part way down", topKey(pageList()));
        assertEquals("section_comments", topKey(mainList()));
    }

    @Test public void foldingKeepsAPickedPageAndUnfoldingPutsTheCategoriesBack() {
        open();
        tap(mainList(), "section_interface");
        scroll(pageList(), 12, 0);
        String row = topKey(pageList());
        assertNotNull(row);
        resize(411, 900);
        assertOnePane("Feed screen");
        assertEquals("the fold lost the row", row, topKey(pageList()));
        resize(800, 900);
        assertTwoPanes("Feed screen");
        assertEquals("the unfold lost the row", row, topKey(pageList()));
        assertTrue(current("section_interface"));
        int position = at(mainList(), "section_interface");
        assertTrue("the open category is out of sight", position >= mainList().getFirstVisiblePosition()
                && position <= mainList().getLastVisiblePosition());
    }

    @Test public void foldingAPageNobodyPickedShowsTheMainPage() {
        open();
        resize(411, 900);
        assertOnePane(null);
        resize(800, 900);
        assertTwoPanes("Privacy");
        // Used, it's the reader's own page.
        for (int i = 0; i < pageList().getAdapter().getCount(); i++) {
            Object item = pageList().getAdapter().getItem(i);
            if (!(item instanceof SwitchPreference) || !((Preference) item).isEnabled()) continue;
            tap(pageList(), ((Preference) item).getKey());
            break;
        }
        resize(411, 900);
        assertOnePane("Privacy");
    }

    @Test public void recreationAcrossTheWidthKeepsThePageAndItsRow() {
        open();
        tap(mainList(), "section_interface");
        scroll(pageList(), 12, 0);
        String row = topKey(pageList());
        recreateAt(411, 900);
        assertOnePane("Feed screen");
        assertEquals(row, topKey(pageList()));
        recreateAt(800, 900);
        assertTwoPanes("Feed screen");
        assertEquals(row, topKey(pageList()));
    }

    @Test public void recreationAtOneWidthKeepsBothScrolls() {
        open();
        scroll(mainList(), at(mainList(), "section_comments"), 0);
        tap(mainList(), "section_interface");
        scroll(pageList(), 12, 0);
        String row = topKey(pageList()), category = topKey(mainList());
        recreateAt(810, 900);
        assertTwoPanes("Feed screen");
        assertEquals(row, topKey(pageList()));
        assertEquals(category, topKey(mainList()));
    }

    @Test public void recreationForgetsAPageNobodyPicked() {
        open();
        recreateAt(411, 900);
        assertOnePane(null);
    }

    @Test public void backLeavesSettingsWithoutClosingThePageFirst() {
        open();
        tap(mainList(), "section_downloads");
        owner.get().onBackPressed();
        assertTrue(owner.get().isFinishing());
    }

    @Test public void theBarsBackArrowLeavesToo() {
        open();
        tap(mainList(), "section_downloads");
        ViewGroup toolbar = page().getView().findViewWithTag("hushfeed_toolbar");
        assertTrue(toolbar.getChildAt(0).performClick());
        assertTrue(owner.get().isFinishing());
    }

    private EditText search(String query) {
        page().openSearch();
        settle();
        EditText input = mainList().isShown() ? mainList().findViewWithTag("settings_search_input")
                : pageList().findViewWithTag("settings_search_input");
        assertNotNull("the search has no field", input);
        input.setText(query);
        settle();
        return input;
    }

    private Preference result(ListView list, String title) {
        for (int i = 0; i < list.getAdapter().getCount(); i++) {
            Object item = list.getAdapter().getItem(i);
            if (item instanceof Preference && title.contentEquals(String.valueOf(((Preference) item).getTitle()))
                    && ((Preference) item).getOrder() < -600) return (Preference) item;
        }
        throw new AssertionError("no result named " + title);
    }

    @Test public void searchResultsSitBesideThePageAndOpenOnItsSide() {
        open();
        tap(mainList(), "section_downloads");
        search("split comment minimum");
        assertTwoPanes("Downloads");
        assertTrue(at(pageList(), "download_video_quality") >= 0);
        Preference found = result(mainList(), "Split comment minimum width");
        capture("two-pane/search.png");
        assertTrue(found.getOnPreferenceClickListener().onPreferenceClick(found));
        settle();
        assertTwoPanes("App");
        assertTrue("the search stayed open", page().findPreference("action_search_settings")
                instanceof SettingsSearchEntryPreference);
        assertNotNull(row(pageList(), "foldable_split_view_min_width_dp"));
    }

    @Test public void backEndsASearchBeforeItLeaves() {
        open();
        tap(mainList(), "section_downloads");
        search("video");
        owner.get().onBackPressed();
        settle();
        assertFalse(owner.get().isFinishing());
        assertTwoPanes("Downloads");
        owner.get().onBackPressed();
        assertTrue(owner.get().isFinishing());
    }

    /** The result and the page's own row are two controls of one setting. */
    @Test public void aSwitchFlippedInTheSearchFlipsOnThePageToo() {
        open();
        String key = null, title = null;
        for (int i = 0; i < pageList().getAdapter().getCount(); i++) {
            Object item = pageList().getAdapter().getItem(i);
            if (item instanceof TogglePreference && ((Preference) item).isEnabled()) {
                key = ((Preference) item).getKey();
                title = ((Preference) item).getTitle().toString();
                break;
            }
        }
        assertNotNull("Privacy has no switch", key);
        search(title);
        SwitchPreference found = (SwitchPreference) result(mainList(), title);
        SwitchPreference own = (SwitchPreference) pageList().getAdapter().getItem(at(pageList(), key));
        assertNotSame(found, own);
        boolean before = own.isChecked();
        found.setChecked(!before);
        settle();
        assertEquals(!before, own.isChecked());
        own.setChecked(before);
        settle();
        assertEquals(before, found.isChecked());
    }

    @Test public void aSearchLivesThroughAFoldBothWays() {
        open();
        tap(mainList(), "section_downloads");
        search("split comment");
        resize(411, 900);
        assertFalse(twoPanes());
        EditText input = pageList().findViewWithTag("settings_search_input");
        assertEquals("split comment", input.getText().toString());
        result(pageList(), "Split comment minimum width");
        assertEquals("the page's rows show under the results", -1, at(pageList(), "download_video_quality"));
        resize(800, 900);
        assertTwoPanes("Downloads");
        result(mainList(), "Split comment minimum width");
        resize(411, 900);
        owner.get().onBackPressed();
        settle();
        assertOnePane("Downloads");
    }

    @Test public void aLinkToARowOpensItOnThePagesSide() {
        open("morphe_settings_section", "BEHAVIOR", "morphe_settings_target_key", "foldable_split_view_min_width_dp");
        assertTwoPanes("App");
        assertNotNull(row(pageList(), "foldable_split_view_min_width_dp"));
        assertTrue(current("section_behavior"));
        int position = at(mainList(), "section_behavior");
        assertTrue("the linked category is out of sight", position >= mainList().getFirstVisiblePosition()
                && position <= mainList().getLastVisiblePosition());
    }

    @Test public void aRestartComesBackToTheSamePageAndRow() {
        open();
        tap(mainList(), "section_interface");
        scroll(pageList(), 12, 0);
        String marker = page().returnMarker();
        assertTrue(marker, marker.startsWith("home:INTERFACE#"));
        owner.close();
        open("hushfeed_settings_page", marker);
        assertTwoPanes("Feed screen");
        assertNotNull(row(pageList(), marker.substring(marker.indexOf('#') + 1)));
    }

    @Test public void aPageOverSettingsComesBackToTheNewWidth() {
        open();
        tap(mainList(), "section_interface");
        scroll(pageList(), 12, 0);
        String row = topKey(pageList());
        var manager = owner.get().getFragmentManager();
        int container = page().getId();
        manager.beginTransaction().replace(container, new android.app.Fragment()).addToBackStack(null).commit();
        settle();
        resize(411, 900);
        manager.popBackStack();
        settle();
        assertOnePane("Feed screen");
        assertEquals(row, topKey(pageList()));
    }

    @Test @Config(qualifiers = "ar-ldrtl-w800dp-h900dp-night-mdpi")
    public void theCategoriesStartOnTheRightInArabic() {
        open();
        assertTrue(twoPanes());
        Rect main = new Rect(), side = new Rect();
        mainList().getGlobalVisibleRect(main);
        pageList().getGlobalVisibleRect(side);
        assertEquals(side.right, main.left);
        assertEquals(width, main.right);
        capture("two-pane/arabic.png");
    }

    @Test public void theListViewStaysOneListAndGivesThePanesBack() {
        open();
        page().toggleListView();
        settle();
        assertFalse(twoPanes());
        assertEquals(width, pageList().getWidth());
        assertTrue(at(pageList(), "download_video_quality") >= 0);
        assertFalse(current("section_privacy"));
        page().toggleListView();
        settle();
        assertTwoPanes("Privacy");
        assertEquals(-1, at(mainList(), "download_video_quality"));
    }

    @Test public void theGridTakesTwoColumnsAndMarksTheOpenTile() {
        Settings.SETTINGS_CATEGORY_GRID.save(true);
        open();
        assertTwoPanes("Privacy");
        ViewGroup grid = (ViewGroup) row(mainList(), CategoryGrid.KEY);
        ViewGroup line = (ViewGroup) grid.getChildAt(0);
        assertEquals(2, line.getChildCount());
        assertTrue(line.getChildAt(0).createAccessibilityNodeInfo().isSelected());
        assertFalse(line.getChildAt(1).createAccessibilityNodeInfo().isSelected());
        assertTrue(line.getChildAt(1).performClick());
        settle();
        assertTwoPanes("Region");
        capture("two-pane/grid.png");
        resize(411, 900);
        assertOnePane("Region");
    }

    @Test public void theOpenCategoryIsMarkedForEyesAndScreenReaders() {
        open();
        View open = row(mainList(), "section_privacy"), other = row(mainList(), "section_region");
        assertTrue(open.createAccessibilityNodeInfo().isSelected());
        assertFalse(other.createAccessibilityNodeInfo().isSelected());
        assertTrue(open.createAccessibilityNodeInfo().getActionList()
                .contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK));
        assertNotEquals(ScreenColors.DARK.card, ScreenColors.DARK.currentFill());
        assertNotEquals(ScreenColors.LIGHT.card, ScreenColors.LIGHT.currentFill());
        for (ScreenColors colors : new ScreenColors[]{ScreenColors.DARK, ScreenColors.LIGHT}) {
            assertTrue(contrast(colors.title, colors.currentFill()) >= 4.5);
            assertTrue(contrast(colors.accent, colors.currentFill()) >= 3);
        }
    }

    private static double contrast(int one, int two) {
        double a = android.graphics.Color.luminance(one), b = android.graphics.Color.luminance(two);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    @Test public void aboutStillFoldsOpenAmongTheCategories() {
        open();
        tap(mainList(), "hub_about");
        assertTwoPanes("Privacy");
        assertTrue(at(mainList(), BuildDetailsPreference.KEY) >= 0);
        assertEquals(-1, at(pageList(), BuildDetailsPreference.KEY));
    }

    /** Settings that stop building after the wide window opened its first page. */
    public static class Broken extends TikTokPreferenceFragment {
        @Override protected void initialize() {
            super.initialize();
            throw new IllegalStateException("a page failed");
        }
    }

    @Test public void aFailedStartShowsItsWayOutOnAWideWindow() {
        open();
        owner.get().getFragmentManager().beginTransaction()
                .replace(page().getId(), new Broken(), "hushfeed_settings_root").commit();
        settle();
        assertFalse(twoPanes());
        assertEquals(width, pageList().getWidth());
        assertNotNull(row(pageList(), TikTokPreferenceFragment.INITIALIZATION_ERROR_KEY));
        assertNotNull(row(pageList(), TikTokPreferenceFragment.INITIALIZATION_RETRY_KEY));
        assertNotNull(row(pageList(), TikTokPreferenceFragment.INITIALIZATION_BACK_KEY));
    }
}
