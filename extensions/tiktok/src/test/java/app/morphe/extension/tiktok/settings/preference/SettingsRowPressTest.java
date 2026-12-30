/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.Preference;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ListView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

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
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

/**
 * A tap on a settings row, and a keyboard's focus on it, show inside the row's card and its
 * corners, never as grey around it: the list's own selector drew that across the row's whole
 * width (#857, after HazyArc14's test). A greyed row a tap still reaches shows the focus too.
 * Android 9 draws a ripple off screen; later ones only on a real display.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w840dp-h900dp-night-mdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@SuppressWarnings("deprecation")
public class SettingsRowPressTest {
    private static final int HEIGHT = 900;

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();
    private ActivityController<Page> owner;
    private TikTokPreferenceFragment page;
    private int width;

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

    @Test public void aPressAndTheFocusStayInsideTheCardOnAWideWindow() {
        open(840);
        ListView categories = page.getView().findViewWithTag(TikTokPreferenceFragment.LIST_PANE_TAG);
        tap(categories, "section_feed_navigation");
        assertPressAndFocusStayInside(categories, "section_privacy");
        assertPressAndFocusStayInside(categories, "section_region");
        assertPressAndFocusStayInside(categories, "section_comments");
        // The open category's row, which wears its mark.
        assertPressAndFocusStayInside(categories, "section_feed_navigation");
        ListView rows = pageList();
        for (int at = 0, seen = 0; seen < 3 && at < rows.getCount(); at++) {
            Object item = rows.getItemAtPosition(at);
            if (!(item instanceof Preference)) continue;
            Preference row = (Preference) item;
            if (!row.isEnabled() || !row.isSelectable() || row.getKey() == null) continue;
            rows.setSelection(at);
            settle();
            assertPressAndFocusStayInside(rows, row.getKey());
            seen++;
        }
    }

    @Test @Config(qualifiers = "w411dp-h900dp-night-mdpi")
    public void aPressAndTheFocusStayInsideTheCardOnAPhone() {
        open(411);
        assertPressAndFocusStayInside(pageList(), "section_privacy");
        assertPressAndFocusStayInside(pageList(), "section_region");
    }

    @Test public void theFocusShowsOnAGreyedRow() {
        open(840);
        ListView list = pageList();
        int at = position(list, "app_lock_timeout");
        assertTrue("App lock's timeout isn't on the first page", at >= 0);
        assertFalse(((Preference) list.getItemAtPosition(at)).isEnabled());
        int[] calm = pixels(list);
        int top = row(list, "app_lock_timeout").getTop();
        list.requestFocusFromTouch();
        list.setSelectionFromTop(at, top);
        settle();
        int[] focused = changed(list, row(list, "app_lock_timeout"), calm, pixels(list));
        assertTrue("nothing shows the focus on a greyed row", focused[0] > 0);
        assertEquals("the focus spills out of the greyed row's card", 0, focused[1]);
    }

    private void assertPressAndFocusStayInside(ListView list, String key) {
        View row = row(list, key);
        int at = position(list, key), top = row.getTop();
        int[] calm = pixels(list);
        // On the name, clear of a switch and its "?".
        float x = 40, y = top + row.getHeight() / 2f;
        touch(list, MotionEvent.ACTION_DOWN, x, y);
        wait(400);
        assertTrue(key + " never took the press", row.isPressed());
        int[] pressed = changed(list, row, calm, pixels(list));
        touch(list, MotionEvent.ACTION_CANCEL, x, y);
        wait(1000);

        // Leaving touch mode selects the first row it can and lays the list out around it, which
        // moves the row; the selection puts it back where it was.
        list.requestFocusFromTouch();
        list.setSelectionFromTop(at, top);
        settle();
        row = row(list, key);
        assertTrue(key + " never took the focus", list.isFocused() && row.isSelected());
        assertEquals(key + " moved", top, row.getTop());
        int[] focused = changed(list, row, calm, pixels(list));
        list.clearFocus();
        settle();
        assertTrue(key + " shows no press", pressed[0] > 0);
        assertTrue(key + " shows no focus", focused[0] > 0);
        assertEquals(key + "'s press spills out of its card", 0, pressed[1]);
        assertEquals(key + "'s focus spills out of its card", 0, focused[1]);
    }

    private void open(int width) {
        this.width = width;
        owner = Robolectric.buildActivity(Page.class).setup().visible();
        Activity activity = owner.get();
        Utils.setContext(activity);
        page = new TikTokPreferenceFragment();
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, page).commit();
        settle();
    }

    private void settle() {
        owner.get().getFragmentManager().executePendingTransactions();
        for (int frame = 0; frame < 4; frame++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
            View root = page.getView();
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, HEIGHT);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private ListView pageList() {
        return page.getView().findViewById(android.R.id.list);
    }

    private static int position(ListView list, String key) {
        return SettingsPageList.position(list, key);
    }

    private static View row(ListView list, String key) {
        int at = position(list, key);
        assertTrue("no row for " + key, at >= 0);
        View row = list.getChildAt(at - list.getFirstVisiblePosition());
        assertNotNull(key + " is out of sight", row);
        return row;
    }

    private void tap(ListView list, String key) {
        int at = position(list, key);
        assertTrue(list.performItemClick(row(list, key), at, list.getAdapter().getItemId(at)));
        settle();
    }

    private static void wait(int millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    private static void touch(ListView list, int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        list.dispatchTouchEvent(event);
        event.recycle();
    }

    /** The list as drawn, without its scrollbar, which fades on its own. */
    private static int[] pixels(ListView list) {
        list.setVerticalScrollBarEnabled(false);
        Bitmap drawn = Bitmap.createBitmap(list.getWidth(), list.getHeight(), Bitmap.Config.ARGB_8888);
        list.draw(new Canvas(drawn));
        int[] pixels = new int[list.getWidth() * list.getHeight()];
        drawn.getPixels(pixels, 0, list.getWidth(), 0, 0, list.getWidth(), list.getHeight());
        drawn.recycle();
        return pixels;
    }

    /** The card [row] draws, inside the room its background leaves at the sides and the ends (mdpi: 1 dp = 1 px). */
    private static RectF card(View row) {
        int look = (Integer) row.getTag(ScreenColors.TAG_SURFACE);
        boolean first = (look & 4) != 0, last = (look & 8) != 0;
        return new RectF(row.getLeft() + ScreenColors.CARD_SIDE_DP,
                row.getTop() + (first ? ScreenColors.CARD_AIR_DP : 0), row.getRight() - ScreenColors.CARD_SIDE_DP,
                row.getBottom() - (last ? ScreenColors.CARD_AIR_DP : 0));
    }

    /** How many pixels changed inside [row]'s rounded card, and how many outside it. */
    private static int[] changed(ListView list, View row, int[] before, int[] after) {
        RectF card = card(row);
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
}
