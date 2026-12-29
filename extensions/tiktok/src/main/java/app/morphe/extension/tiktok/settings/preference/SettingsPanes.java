/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.os.Build;
import android.preference.Preference;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

/**
 * The room between the settings' bar and its restart button. On a narrow window one list fills it.
 * On a wide one the main page keeps the start side, and the open category's page takes the end
 * side under its name. Both lists stay in the layout, so a fold only shows or hides the first.
 */
@SuppressWarnings("deprecation")
final class SettingsPanes {
    /** The window width, in dp, that the two panes start at. */
    static final int MIN_WIDTH_DP = 600;
    /** How a wide window is shared between the categories and the open page. */
    static final int MAIN_SHARE = 45, PAGE_SHARE = 55;
    /** Fixed, so Android puts the main list's scroll back after the screen is built again. */
    static final int MAIN_LIST_ID = 0x7f7f4009;
    static final String PAGE_PANE_TAG = "hushfeed_page_pane";
    static final String PAGE_NAME_TAG = "hushfeed_page_pane_name";

    /** The row at the top of a list and how far it's scrolled, or no key at the very top. */
    static final class Place {
        final String key;
        final int top;

        Place(String key, int top) {
            this.key = key;
            this.top = top;
        }
    }

    final LinearLayout view;
    final ListView main;
    private final LinearLayout pagePane;
    private final TextView pageName;

    SettingsPanes(Context context, View page) {
        view = new LinearLayout(context);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setBaselineAligned(false);
        main = new ListView(context);
        main.setId(MAIN_LIST_ID);
        view.addView(main, new LinearLayout.LayoutParams(0, -1, MAIN_SHARE));

        pagePane = new LinearLayout(context);
        pagePane.setOrientation(LinearLayout.VERTICAL);
        pagePane.setTag(PAGE_PANE_TAG);
        pageName = SettingsHeaderPreference.barText(context, PAGE_NAME_TAG);
        pageName.setMinHeight(SettingsUi.dp(context, 48));
        // In line with the section labels under it.
        int side = SettingsUi.dp(context, ScreenColors.LABEL_SIDE_DP);
        pageName.setPaddingRelative(side, 0, side, 0);
        pageName.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        pagePane.addView(pageName, new LinearLayout.LayoutParams(-1, -2));
        pagePane.addView(page, new LinearLayout.LayoutParams(-1, 0, 1f));
        view.addView(pagePane, new LinearLayout.LayoutParams(0, -1, PAGE_SHARE));
        show(false, null);
    }

    /** Both panes with [name] over the page, or the page's list alone. */
    void show(boolean two, CharSequence name) {
        main.setVisibility(two ? View.VISIBLE : View.GONE);
        boolean named = two && name != null;
        if (named) pageName.setText(name);
        pageName.setVisibility(named ? View.VISIBLE : View.GONE);
        // TalkBack reads the pane's title when a tap on the other side changes the page.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pagePane.setAccessibilityPaneTitle(named ? name : null);
    }

    static int position(ListView list, String key) {
        ListAdapter rows = list == null ? null : list.getAdapter();
        if (rows == null || key == null) return -1;
        for (int position = 0; position < rows.getCount(); position++) {
            Object item = rows.getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return position;
        }
        return -1;
    }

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

    /** Puts [list] back at [place], once the rows it shows now have reached it. */
    static void restore(ListView list, Place place) {
        if (list == null || place == null) return;
        list.post(() -> {
            if (position(list, place.key) < 0) list.setSelection(0);
            else SettingsPageList.scrollToPreference(list, place.key, place.top, false);
        });
    }

    /** Scrolls [list] to [key]'s row only if it's out of sight, once the list has been laid out. */
    static void reveal(ListView list, String key) {
        list.post(() -> {
            if (list.getChildCount() > 0 && !list.isLayoutRequested()) {
                revealNow(list, key);
                return;
            }
            list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                                     int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    if (list.getChildCount() == 0) return;
                    list.removeOnLayoutChangeListener(this);
                    list.post(() -> revealNow(list, key));
                }
            });
        });
    }

    private static void revealNow(ListView list, String key) {
        int at = position(list, key);
        if (at < 0 || at >= list.getFirstVisiblePosition() && at <= list.getLastVisiblePosition()) return;
        SettingsPageList.scrollToPreference(list, key, false);
    }
}
