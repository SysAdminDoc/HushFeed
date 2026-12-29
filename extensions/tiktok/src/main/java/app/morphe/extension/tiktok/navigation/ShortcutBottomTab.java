/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Extra buttons in the bottom bar (#659): one more cell for each page of TikTok's put on it, after
 * TikTok's last tab and after Search when that's there too.
 *
 * <p>Each page opens the way TikTok's own menus open it, so only pages with a way in that TikTok
 * itself uses are offered. Watch history is the webview address its Watch history chip opens,
 * Activity center the address its Settings and privacy row reads from TikTok's servers, Settings
 * and privacy its {@code aweme://setting} route, and Favorites its {@code aweme://favorite} route,
 * found in 48.2.1's code and still there in 48.2.3's. Liked videos, Downloads and Subscriptions have no such way in: Liked
 * videos is a tab of the profile page, which opens on Videos.
 *
 * <p>The cell is {@link SearchBottomTab}'s, drawn like the unselected TikTok tab beside it, and
 * rides on the same layout passes: each pass puts them back last in a bar TikTok rebuilt, and takes
 * them out while no page is picked or Hushfeed is paused.
 */
public final class ShortcutBottomTab {
    public static final String OFF = "off";
    public static final String WATCH_HISTORY = "watch_history";
    public static final String ACTIVITY_CENTER = "activity_center";
    public static final String FAVORITES = "favorites";
    public static final String TIKTOK_SETTINGS = "tiktok_settings";

    /** TikTok's own route to the Favorites page (48.2.1 and 48.2.3, their "aweme://favorite?tab_name=" links). */
    static final String FAVORITES_ROUTE = "aweme://favorite";

    /** The cells in the bar, in the order the pages were picked. Main thread only. */
    private static final List<SearchBottomTab.Cell> CELLS = new ArrayList<>();

    private ShortcutBottomTab() {
    }

    /** The pages picked. They need the feed tab navigation hooks' layout passes. */
    static List<String> picked() {
        List<String> pages = new ArrayList<>();
        if (!SettingsStatus.feedNavigationEnabled) return pages;
        for (String page : BottomBarLayout.split(Settings.BOTTOM_SHORTCUT_TAB.get())) if (known(page)) pages.add(page);
        return pages;
    }

    static boolean known(@Nullable String page) {
        return WATCH_HISTORY.equals(page) || ACTIVITY_CENTER.equals(page) || FAVORITES.equals(page)
                || TIKTOK_SETTINGS.equals(page);
    }

    /** Called on each layout pass of the main activity in front, after Search in the bottom bar. */
    static void apply(Activity activity) {
        try {
            List<String> pages = picked();
            LinearLayout bar = pages.isEmpty() ? null : SearchBottomTab.bar(FeedVisibility.homeTabView(activity));
            if (bar == null) {
                release();
                return;
            }
            if (!built(activity, pages)) {
                release();
                for (String page : pages) CELLS.add(cell(activity, page));
            }
            int first = bar.indexOfChild(CELLS.get(0));
            boolean together = first >= 0;
            for (int i = 0; together && i < CELLS.size(); i++) together = bar.getChildAt(first + i) == CELLS.get(i);
            if (together && VideoBottomButtons.onlyThemAfter(bar, first + CELLS.size() - 1)) return;
            // A rebuilt bar, or a tab added after these: they go back at the end.
            for (SearchBottomTab.Cell cell : CELLS) {
                detach(cell);
                bar.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
        } catch (Throwable error) {
            Logger.printException(() -> "Could not add the extra buttons to the bottom bar", error);
        }
    }

    private static boolean built(Activity activity, List<String> pages) {
        if (CELLS.size() != pages.size()) return false;
        for (int i = 0; i < CELLS.size(); i++) {
            if (!pages.get(i).equals(CELLS.get(i).key) || CELLS.get(i).getContext() != activity) return false;
        }
        return true;
    }

    static SearchBottomTab.Cell cell(Activity activity, String page) {
        ShortcutGlyph glyph = new ShortcutGlyph(activity, glyph(page), Color.WHITE);
        return new SearchBottomTab.Cell(activity, page, glyph, BottomTabLabels.nameOr(page, buttonName(page)),
                view -> open(view.getContext(), page));
    }

    static ShortcutGlyph.Kind glyph(String page) {
        switch (page) {
            case WATCH_HISTORY: return ShortcutGlyph.Kind.CLOCK;
            case ACTIVITY_CENTER: return ShortcutGlyph.Kind.BELL;
            case FAVORITES: return ShortcutGlyph.Kind.BOOKMARK;
            default: return ShortcutGlyph.Kind.GEAR;
        }
    }

    /** The name under the button: short, like TikTok's tab names. */
    static String buttonName(String page) {
        switch (page) {
            case WATCH_HISTORY: return L10n.t("History");
            case ACTIVITY_CENTER: return L10n.t("Activity");
            case FAVORITES: return L10n.t("Favorites");
            default: return L10n.t("Settings");
        }
    }

    /** Opens [page] the way TikTok's own menu opens it. */
    static void open(Context context, String page) {
        try {
            Logger.printInfo(() -> "Extra bottom button: opening " + page);
            switch (page) {
                case WATCH_HISTORY:
                    ProfileTabWatchHistory.openTikTokWatchHistory(context);
                    break;
                case ACTIVITY_CENTER:
                    ProfileTabWatchHistory.openActivityCenter(context);
                    break;
                case FAVORITES:
                    ProfileTabWatchHistory.openRoute(context, FAVORITES_ROUTE);
                    break;
                default:
                    ProfileTabWatchHistory.openRoute(context, ProfileTabWatchHistory.SETTINGS_ROUTE);
                    break;
            }
        } catch (Throwable error) {
            Logger.printException(() -> "Could not open " + page + " from the extra bottom button", error);
            Utils.showToastShort(L10n.t("TikTok didn't open that page"));
        }
    }

    /** Takes every cell out: no page is picked, or the main activity they were for was destroyed. */
    static void release() {
        for (SearchBottomTab.Cell cell : CELLS) detach(cell);
        CELLS.clear();
    }

    private static void detach(View cell) {
        ViewParent parent = cell.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(cell);
    }

    @Nullable
    static SearchBottomTab.Cell cellForTests() {
        return CELLS.isEmpty() ? null : CELLS.get(0);
    }

    static void resetForTests() {
        release();
    }
}
