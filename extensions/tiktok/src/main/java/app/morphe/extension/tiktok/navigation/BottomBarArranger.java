/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Puts TikTok's bottom bar in the order Modify bottom bar saved. The views keep their places as
 * children, since TikTok finds its tabs by them, and are only shifted once they're laid out.
 */
final class BottomBarArranger {
    /** What a tab had before it was taken off the bar. */
    private static final class Was {
        final int width;
        final float weight;
        final int accessibility;
        final Rect clip;

        Was(View tab, LinearLayout.LayoutParams params) {
            width = params.width;
            weight = params.weight;
            accessibility = tab.getImportantForAccessibility();
            clip = tab.getClipBounds();
        }
    }

    private static final Map<View, Was> OFF = new WeakHashMap<>();
    private static WeakReference<LinearLayout> bar = new WeakReference<>(null);
    /** Whether the bar was ever changed, so one nobody modified costs nothing. */
    private static boolean changed;
    // Runs inside the layout, so everything that reads the bar afterwards sees the tabs in place.
    private static final View.OnLayoutChangeListener PLACE =
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> place();

    private BottomBarArranger() {
    }

    /** Called on each layout pass of the main activity in front, once every button is in the bar. */
    static void apply(Activity activity) {
        try {
            LinearLayout now = SearchBottomTab.bar(FeedVisibility.homeTabView(activity));
            if (now != bar.get()) {
                release();
                bar = new WeakReference<>(now);
                if (now != null) now.addOnLayoutChangeListener(PLACE);
            }
            if (now == null) return;
            changed |= !Settings.BOTTOM_BAR_ORDER.get().isEmpty() || !Settings.BOTTOM_BAR_REMOVED.get().isEmpty();
            if (!changed) return;
            for (Map.Entry<View, String> tab : keys(now).entrySet()) {
                setOff(tab.getKey(), BottomBarLayout.isRemoved(tab.getValue()));
            }
            place();
        } catch (Throwable error) {
            Logger.printException(() -> "Could not arrange the bottom bar", error);
        }
    }

    /** TikTok keeps its Profile tab in its list, so one taken off has no width instead of being hidden. */
    private static void setOff(View tab, boolean off) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) tab.getLayoutParams();
        Was was = OFF.get(tab);
        if (off) {
            if (was == null) OFF.put(tab, new Was(tab, params));
            else if (params.width == 0 && params.weight == 0f) return;
            params.width = 0;
            params.weight = 0f;
            tab.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            // Its icon is drawn past the edges of a tab with no width.
            tab.setClipBounds(new Rect());
        } else {
            if (was == null) return;
            OFF.remove(tab);
            params.width = was.width;
            params.weight = was.weight;
            tab.setImportantForAccessibility(was.accessibility);
            tab.setClipBounds(was.clip);
        }
        tab.setLayoutParams(params);
    }

    private static void place() {
        LinearLayout now = bar.get();
        if (now == null || !changed) return;
        try {
            Map<String, View> shown = new LinkedHashMap<>();
            int left = Integer.MAX_VALUE;
            for (Map.Entry<View, String> tab : keys(now).entrySet()) {
                View view = tab.getKey();
                if (view.getVisibility() == View.GONE || view.getWidth() == 0 || OFF.containsKey(view)) continue;
                shown.put(tab.getValue(), view);
                left = Math.min(left, view.getLeft());
            }
            List<String> order = BottomBarLayout.sort(new ArrayList<>(shown.keySet()),
                    BottomBarLayout.split(Settings.BOTTOM_BAR_ORDER.get()));
            if (now.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) Collections.reverse(order);
            for (String key : order) {
                View view = shown.get(key);
                if (view.getLeft() != left) view.offsetLeftAndRight(left - view.getLeft());
                left += view.getWidth();
            }
        } catch (Throwable error) {
            Logger.printException(() -> "Could not put the bottom bar in order", error);
        }
    }

    /** Each view in the bar with its button's key, in the order TikTok added them. */
    private static Map<View, String> keys(LinearLayout in) {
        List<String> unmatched = new ArrayList<>(NavigationTabsFilter.keptBottomTabs());
        Map<View, String> keys = new LinkedHashMap<>();
        List<View> unnamed = new ArrayList<>();
        for (int i = 0; i < in.getChildCount(); i++) {
            View view = in.getChildAt(i);
            String key = view instanceof SearchBottomTab.Cell ? ((SearchBottomTab.Cell) view).key
                    : BottomTabLabels.keyOf(view);
            // Two views for one tab would leave one of them out of place.
            if (key == null || keys.containsValue(key)) {
                unnamed.add(view);
                key = "?" + i;
            } else unmatched.remove(key);
            keys.put(view, key);
        }
        // Create isn't built like the other tabs. It's known by its place among them.
        if (unnamed.size() == unmatched.size()) {
            for (int i = 0; i < unnamed.size(); i++) keys.put(unnamed.get(i), unmatched.get(i));
        }
        if (SearchInsteadOfHome.isOn()) {
            for (Map.Entry<View, String> tab : keys.entrySet()) {
                if (BottomBarLayout.HOME.equals(tab.getValue())) tab.setValue(BottomBarLayout.SEARCH);
            }
        }
        return keys;
    }

    /** A copy of the icon the bar shows for {@code key} in one color, or null when there's none to copy. */
    @Nullable
    static Drawable copyIcon(Context context, String key, int color) {
        LinearLayout now = bar.get();
        // Create's icon is a filled shape, a plain block in one color.
        if (now == null || BottomNavigationTabOptions.PUBLISH.equals(key)) return null;
        try {
            for (Map.Entry<View, String> tab : keys(now).entrySet()) {
                if (!key.equals(tab.getValue())) continue;
                Object icon = Reflect.invoke(tab.getKey(), "getTabIcon");
                if (!(icon instanceof View)) return null;
                View view = (View) icon;
                if (view.getWidth() <= 0 || view.getHeight() <= 0) return null;
                Bitmap image = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                view.draw(new Canvas(image));
                if (!looksLikeAnIcon(image)) return null;
                return BottomTabPictures.trimmed(context, image, color);
            }
        } catch (Throwable error) {
            Logger.printException(() -> "Could not copy a bottom tab's icon", error);
        }
        return null;
    }

    /** Neither empty nor a filled box, going by every fourth pixel. */
    private static boolean looksLikeAnIcon(Bitmap image) {
        int drawn = 0;
        int looked = 0;
        for (int y = 0; y < image.getHeight(); y += 4) {
            for (int x = 0; x < image.getWidth(); x += 4) {
                looked++;
                if (image.getPixel(x, y) >>> 24 > 127) drawn++;
            }
        }
        return drawn > looked / 50 && drawn < looked * 4 / 5;
    }

    /** The main activity followed was destroyed, or its bar was made again. */
    static void release() {
        LinearLayout old = bar.get();
        if (old != null) old.removeOnLayoutChangeListener(PLACE);
        bar = new WeakReference<>(null);
        OFF.clear();
        changed = false;
    }
}
