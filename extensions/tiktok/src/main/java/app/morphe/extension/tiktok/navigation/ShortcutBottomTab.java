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

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * An extra button in the bottom bar (#659): one more cell after TikTok's last tab, and after
 * Search in the bottom bar when that's on as well, that opens a page of TikTok's the reader picks.
 *
 * <p>Each page opens the way TikTok's own menus open it, so only pages with a way in that TikTok
 * itself uses are offered. Watch history is the webview address its Watch history chip opens,
 * Activity center the address its Settings and privacy row reads from TikTok's servers, Settings
 * and privacy its {@code aweme://setting} route, and Favorites its {@code aweme://favorite} route,
 * found in 48.2.1's code and still there in 48.2.3's. Liked videos, Downloads and Subscriptions have no such way in: Liked
 * videos is a tab of the profile page, which opens on Videos.
 *
 * <p>The cell is {@link SearchBottomTab}'s, drawn like the unselected TikTok tab beside it, and
 * rides on the same layout passes: each pass puts it back last in a bar TikTok rebuilt, and takes
 * it out while the choice is None or Hushfeed is paused.
 */
public final class ShortcutBottomTab {
    public static final String OFF = "off";
    public static final String WATCH_HISTORY = "watch_history";
    public static final String ACTIVITY_CENTER = "activity_center";
    public static final String FAVORITES = "favorites";
    public static final String TIKTOK_SETTINGS = "tiktok_settings";

    /** TikTok's own route to the Favorites page (48.2.1 and 48.2.3, their "aweme://favorite?tab_name=" links). */
    static final String FAVORITES_ROUTE = "aweme://favorite";

    private static WeakReference<SearchBottomTab.Cell> added = new WeakReference<>(null);
    /** The page the cell in the bar was built for, so a new pick builds it again. */
    @Nullable
    private static String addedFor;

    private ShortcutBottomTab() {
    }

    /** The page picked, or {@link #OFF}. It needs the feed tab navigation hooks' layout passes. */
    public static String picked() {
        if (!SettingsStatus.feedNavigationEnabled) return OFF;
        String page = Settings.BOTTOM_SHORTCUT_TAB.get();
        return known(page) ? page : OFF;
    }

    static boolean known(@Nullable String page) {
        return WATCH_HISTORY.equals(page) || ACTIVITY_CENTER.equals(page) || FAVORITES.equals(page)
                || TIKTOK_SETTINGS.equals(page);
    }

    /** Called on each layout pass of the main activity in front, after Search in the bottom bar. */
    static void apply(Activity activity) {
        try {
            String page = picked();
            SearchBottomTab.Cell cell = added.get();
            LinearLayout bar = OFF.equals(page) ? null : SearchBottomTab.bar(FeedVisibility.homeTabView(activity));
            if (bar == null) {
                if (cell != null) detach(cell);
                return;
            }
            if (cell == null || cell.getContext() != activity || !page.equals(addedFor)) {
                if (cell != null) detach(cell);
                cell = cell(activity, page);
                added = new WeakReference<>(cell);
                addedFor = page;
            }
            int at = bar.indexOfChild(cell);
            if (at >= 0 && at == bar.getChildCount() - 1) return;
            // A rebuilt bar, or a tab added after this one: the cell goes back at the end.
            detach(cell);
            bar.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } catch (Throwable error) {
            Logger.printException(() -> "Could not add the extra button to the bottom bar", error);
        }
    }

    static SearchBottomTab.Cell cell(Activity activity, String page) {
        ShortcutGlyph glyph = new ShortcutGlyph(activity, glyph(page), Color.WHITE);
        return new SearchBottomTab.Cell(activity, glyph, label(page), view -> open(view.getContext(), page));
    }

    private static ShortcutGlyph.Kind glyph(String page) {
        switch (page) {
            case WATCH_HISTORY: return ShortcutGlyph.Kind.CLOCK;
            case ACTIVITY_CENTER: return ShortcutGlyph.Kind.BELL;
            case FAVORITES: return ShortcutGlyph.Kind.BOOKMARK;
            default: return ShortcutGlyph.Kind.GEAR;
        }
    }

    /** The name under the button: short, like TikTok's tab names. */
    static String label(String page) {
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

    /** The main activity followed was destroyed: its bar goes with it, and so does the cell. */
    static void release() {
        SearchBottomTab.Cell cell = added.get();
        if (cell != null) detach(cell);
        added = new WeakReference<>(null);
        addedFor = null;
    }

    private static void detach(View cell) {
        ViewParent parent = cell.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(cell);
    }

    @Nullable
    static SearchBottomTab.Cell cellForTests() {
        return added.get();
    }

    static void resetForTests() {
        release();
    }
}
