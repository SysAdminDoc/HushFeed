/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.os.Build;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceGroup;
import android.view.View;
import android.view.Window;
import android.widget.ListView;

import app.morphe.extension.tiktok.settings.SystemBarInsets;

/** List styling, transitions and row focus after the visible set of preferences changes. */
@SuppressWarnings("deprecation")
final class SettingsPageList {
    private static final int HIGHLIGHT_OWNER = 0x7f7f4005;

    private SettingsPageList() {}

    static void styleList(Activity activity, ListView list) {
        SettingsUi.styleScrollableList(list);
        // Keep the inline editor focused when the list rebuilds its search results.
        list.setItemsCanFocus(true);
        // The list itself never takes focus in touch mode (#696). AbsListView turns that on, and
        // ListView's layout then pulls focus onto itself and hands it back to the search field,
        // so the keyboard restarts its input on every layout. Gboard and SwiftKey change height
        // when they do, the window resizes, the list lays out again, and the keyboard flickers.
        list.setFocusableInTouchMode(false);
        list.setBackgroundColor(SettingsUi.background());
        list.setCacheColorHint(SettingsUi.background());
        // Each row draws its own press and focus inside its card. The list's grey selector filled
        // the row's whole width, so a tap showed grey around the card (#857).
        list.setSelector(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        list.setDivider(null);
        list.setDividerHeight(0);
        int side = 0;
        list.setPadding(SettingsUi.dp(activity, side), 0,
                SettingsUi.dp(activity, side), SettingsUi.dp(activity, 24));
        // The rows run on under the gesture bar, and the last one scrolls clear of it.
        SystemBarInsets.padUnderBottomBar(list, SettingsUi.dp(activity, 24));
        list.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
    }

    static void styleWindow(Activity activity, View view) {
        Window window = activity.getWindow();
        // setStatusBarColor and setNavigationBarColor were here. Both do nothing from target 35,
        // which TikTok is well past, so the bars are painted by the root view's own background
        // reaching behind them instead. The icon flags below still work.
        view.setBackgroundColor(SettingsUi.background());

        View decor = window.getDecorView();
        int visibility = decor.getSystemUiVisibility();
        if (SettingsUi.isDarkMode()) {
            visibility &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                visibility &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        } else {
            visibility |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                visibility |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        decor.setSystemUiVisibility(visibility);
    }

    static AnimatorSet transition(Activity activity, int transit, boolean enter) {
        float dp24 = SettingsUi.dp(activity, 24);
        boolean isRtl = activity.getResources().getConfiguration().getLayoutDirection()
                == View.LAYOUT_DIRECTION_RTL;
        float endEdge = isRtl ? -dp24 : dp24;
        boolean opening = transit == android.app.FragmentTransaction.TRANSIT_FRAGMENT_OPEN;
        float fromX, toX;
        float fromAlpha, toAlpha;
        if (opening && enter) {
            fromX = endEdge; toX = 0f; fromAlpha = 0f; toAlpha = 1f;
        } else if (opening) {
            fromX = 0f; toX = -endEdge * 0.3f; fromAlpha = 1f; toAlpha = 0f;
        } else if (enter) {
            fromX = -endEdge * 0.3f; toX = 0f; fromAlpha = 0f; toAlpha = 1f;
        } else {
            fromX = 0f; toX = endEdge; fromAlpha = 1f; toAlpha = 0f;
        }
        ObjectAnimator slide = ObjectAnimator.ofFloat(null, "translationX", fromX, toX);
        ObjectAnimator fade = ObjectAnimator.ofFloat(null, "alpha", fromAlpha, toAlpha);
        AnimatorSet set = new AnimatorSet();
        set.playTogether(slide, fade);
        set.setDuration(220);
        set.setInterpolator(new android.view.animation.DecelerateInterpolator());
        return set;
    }

    /** The keyed row at the top of a list and how far it sits under the top, or no key at the very top. */
    static final class Place {
        final String key;
        final int top;

        Place(String key, int top) {
            this.key = key;
            this.top = top;
        }
    }

    /** [key]'s row's place in [list], or -1 when the list doesn't show it. */
    static int position(ListView list, String key) {
        android.widget.ListAdapter rows = list == null ? null : list.getAdapter();
        if (rows == null || key == null) return -1;
        for (int position = 0; position < rows.getCount(); position++) {
            Object item = rows.getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return position;
        }
        return -1;
    }

    /** Where [list] stands: its first keyed row on screen, by key, so another set of rows can find it. */
    static Place place(ListView list) {
        if (list == null || list.getAdapter() == null || list.getChildCount() == 0) return new Place(null, 0);
        int first = list.getFirstVisiblePosition();
        if (first == 0 && list.getChildAt(0).getTop() >= list.getPaddingTop()) return new Place(null, 0);
        for (int index = 0; index < list.getChildCount(); index++) {
            Object item = first + index < list.getAdapter().getCount() ? list.getAdapter().getItem(first + index) : null;
            String key = item instanceof Preference ? ((Preference) item).getKey() : null;
            if (key != null && !key.isEmpty()) return new Place(key, list.getChildAt(index).getTop() - list.getPaddingTop());
        }
        return new Place(null, 0);
    }

    /** Puts [list] back at [place] once the rows it shows now have reached it, or at its top. */
    static void restore(ListView list, Place place) {
        if (list == null || place == null) return;
        // The main thread's queue, not the list's: a list whose screen is still being built isn't
        // in a window yet, and a post of its own would wait for one.
        onMainThread(() -> {
            if (list.getAdapter() == null) return;
            if (position(list, place.key) < 0) list.setSelection(0);
            else scrollToPreference(list, place.key, place.top, false);
        });
    }

    /** Scrolls [list] to [key]'s row only when it's out of sight, once the list has been laid out. */
    static void reveal(ListView list, String key) {
        onMainThread(() -> {
            if (list.getAdapter() == null) return;
            if (list.getChildCount() > 0 && !list.isLayoutRequested()) {
                revealNow(list, key);
                return;
            }
            list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                                     int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    if (list.getChildCount() == 0) return;
                    list.removeOnLayoutChangeListener(this);
                    onMainThread(() -> revealNow(list, key));
                }
            });
        });
    }

    private static void revealNow(ListView list, String key) {
        int at = position(list, key);
        if (at < 0 || at >= list.getFirstVisiblePosition() && at <= list.getLastVisiblePosition()) return;
        scrollToPreference(list, key, false);
    }

    private static void onMainThread(Runnable work) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(work);
    }

    static void scrollToPreference(ListView list, String key) {
        scrollToPreference(list, key, true);
    }

    /** A search result's row is flashed; a restart's return row comes back as it was left. */
    static void scrollToPreference(ListView list, String key, boolean highlight) {
        if (list == null) return;
        scrollToPreference(list, key, highlight ? SettingsUi.dp(list.getContext(), 24) : 0, highlight);
    }

    /** Puts [key]'s row [top] pixels under the list's top edge. */
    static void scrollToPreference(ListView list, String key, int top, boolean highlight) {
        if (list == null || list.getAdapter() == null) {
            return;
        }
        for (int position = 0; position < list.getAdapter().getCount(); position++) {
            Object item = list.getAdapter().getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) {
                // Selection skips nonselectable rows outside touch mode, including search
                // and headings. Scrolling still reveals those rows for accessibility callers.
                list.setSelectionFromTop(position, top);
                if (!list.isInTouchMode() && !list.getAdapter().isEnabled(position)) {
                    int target = position;
                    list.post(() -> list.smoothScrollToPositionFromTop(target, top, 0));
                }
                if (highlight) highlightRow(list, position);
                return;
            }
        }
    }

    static void highlightRow(ListView list, int position) {
        if (list.getAdapter() == null || position < 0 || position >= list.getCount()) return;
        Object expected = list.getItemAtPosition(position), token = new Object();
        list.setTag(HIGHLIGHT_OWNER, token);
        long deadline = android.os.SystemClock.uptimeMillis() + 1000;
        android.view.ViewTreeObserver observer = list.getViewTreeObserver();
        observer.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                android.view.ViewTreeObserver current = list.getViewTreeObserver();
                boolean ownsTarget = list.getTag(HIGHLIGHT_OWNER) == token
                        && list.isAttachedToWindow() && list.getAdapter() != null
                        && position < list.getCount() && list.getItemAtPosition(position) == expected;
                int index = position - list.getFirstVisiblePosition();
                // A nonselectable destination can still be scrolling into view on this frame.
                if (ownsTarget && (index < 0 || index >= list.getChildCount())
                        && android.os.SystemClock.uptimeMillis() < deadline) return true;
                if (current.isAlive()) current.removeOnPreDrawListener(this);
                if (list.getTag(HIGHLIGHT_OWNER) != token) return true;
                list.setTag(HIGHLIGHT_OWNER, null);
                if (!ownsTarget) return true;
                if (index < 0 || index >= list.getChildCount()) return true;
                View row = list.getChildAt(index);
                if (row == null) return true;
                clearRowHighlight(row);
                float scale = android.provider.Settings.Global.getFloat(
                        list.getContext().getContentResolver(),
                        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
                if (scale > 0f) {
                    RowHighlight owned = new RowHighlight(row, expected);
                    row.setTag(HIGHLIGHT_OWNER, owned);
                    owned.flash.setBounds(0, 0, row.getWidth(), row.getHeight());
                    row.getOverlay().add(owned.flash);
                    row.postDelayed(() -> {
                        if (row.getTag(HIGHLIGHT_OWNER) != owned) return;
                        android.animation.ObjectAnimator fade = android.animation.ObjectAnimator
                                .ofInt(owned.flash, "alpha", 0x26, 0);
                        fade.setDuration(600);
                        fade.addListener(new android.animation.AnimatorListenerAdapter() {
                            @Override public void onAnimationEnd(android.animation.Animator a) {
                                owned.clear();
                            }
                        });
                        fade.start();
                    }, 100);
                }
                row.performAccessibilityAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                return true;
            }
        });
        list.invalidate();
    }

    static void clearRowHighlight(View row) {
        if (row != null && row.getTag(HIGHLIGHT_OWNER) instanceof RowHighlight)
            ((RowHighlight) row.getTag(HIGHLIGHT_OWNER)).clear();
    }

    static void clearRecycledHighlight(View row, Object preference) {
        if (row != null && row.getTag(HIGHLIGHT_OWNER) instanceof RowHighlight
                && ((RowHighlight) row.getTag(HIGHLIGHT_OWNER)).preference != preference)
            clearRowHighlight(row);
    }

    private static final class RowHighlight {
        final View row;
        final Object preference;
        final android.graphics.drawable.ColorDrawable flash =
                new android.graphics.drawable.ColorDrawable(SettingsUi.accent());
        RowHighlight(View row, Object preference) {
            this.row = row;
            this.preference = preference;
            flash.setAlpha(0x26);
        }
        void clear() {
            if (row.getTag(HIGHLIGHT_OWNER) != this) return;
            row.setTag(HIGHLIGHT_OWNER, null);
            row.getOverlay().remove(flash);
        }
    }

    /**
     * A ListView scroll waits for the next layout, and a data change or a resize before then
     * (the rows of the opened page arriving, the keyboard closing) makes the list keep the rows
     * it was showing instead. A row deep in Feed screen opened at the page's top that way. Scroll
     * again after each layout until the row has been laid out on screen; later changes keep it.
     */
    static void scrollUntilLaidOut(ListView list, String key) {
        long deadline = android.os.SystemClock.uptimeMillis() + 1000;
        android.view.ViewTreeObserver.OnGlobalLayoutListener listener =
                new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                int position = -1;
                if (list.isAttachedToWindow() && list.getAdapter() != null)
                    for (int i = 0; i < list.getCount(); i++) {
                        Object item = list.getItemAtPosition(i);
                        if (item instanceof Preference && key.equals(((Preference) item).getKey())) {
                            position = i;
                            break;
                        }
                    }
                boolean shown = position >= list.getFirstVisiblePosition()
                        && position <= list.getLastVisiblePosition();
                if (shown || !list.isAttachedToWindow()
                        || android.os.SystemClock.uptimeMillis() > deadline) {
                    android.view.ViewTreeObserver observer = list.getViewTreeObserver();
                    if (observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
                    return;
                }
                // Before the page's rows reach the adapter there is nothing to scroll to yet. The
                // row keeps the room above it the first scroll gave it, without a second flash.
                if (position >= 0) scrollToPreference(list, key, SettingsUi.dp(list.getContext(), 24), false);
            }
        };
        list.getViewTreeObserver().addOnGlobalLayoutListener(listener);
    }

    /** Gives [row] the [icon] it leads with, which the list paints in the heading colour. */
    static Preference mark(Preference row, String icon) {
        row.setIcon(SettingsIcons.icon(row.getContext(), icon, ScreenColors.current().heading));
        return row;
    }

    /**
     * Gives every row under [group] without an icon of its own one picked by the words of its
     * key, or [fallback], its section's. Headings and categories only hold rows.
     */
    static void markRows(PreferenceGroup group, String fallback) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference row = group.getPreference(i);
            boolean holder = row instanceof SectionHeadingPreference || row instanceof PreferenceCategory;
            if (!holder && row.getIcon() == null) mark(row, SettingsIcons.forKey(row.getKey(), fallback));
            if (row instanceof PreferenceGroup) markRows((PreferenceGroup) row, fallback);
        }
    }

    static void enableSearchLongClick(ListView list) {
        list.setOnItemLongClickListener((parent, row, position, id) -> {
            if (row == null || row.getParent() != parent
                    || parent.getPositionForView(row) != position) return false;
            Object item = parent.getItemAtPosition(position);
            return item instanceof SearchTogglePreference
                    && ((SearchTogglePreference) item).openLocation();
        });
        list.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setLongClickable(false);
                info.removeAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK);
            }
        });
    }
}
