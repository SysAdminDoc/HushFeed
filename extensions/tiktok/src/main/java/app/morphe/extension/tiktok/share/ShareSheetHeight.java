/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import android.app.Activity;
import android.content.Context;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.feed.SeeThroughStatusBar;
import app.morphe.extension.tiktok.settings.Settings;

import java.lang.reflect.Method;
import java.util.WeakHashMap;

/**
 * How tall the Share sheet and the long-press menu of a post open (#732): all the way up, with
 * the chosen number of actions in view, or for Share the part of the screen picked in Share sheet
 * height (#784).
 *
 * <p>TikTok's sheet has a type that opens at one height and can be pulled up to another. The patch
 * picks that type with the two heights from here. The full-screen type it used before is always as
 * tall as its window, so the sheet's own header ended up under the clock and the battery.
 *
 * <p>Both heights are set before anything is measured. {@link #settle} corrects them once the
 * sheet has its rows: their height depends on the text size, on how TikTok groups them and on
 * whether a Send to row sits above them.
 */
public final class ShareSheetHeight {
    /** The sheet opens as tall as it goes. Any other value is a number of actions. */
    private static final int FULL = -1;
    /** TikTok's number for the sheet type with a starting height and a tallest one. */
    static final int GROWING = 2;

    /** The action list of each sheet sized here, with what it was asked to show. */
    private static final WeakHashMap<View, Integer> WANTED = new WeakHashMap<>();
    /** The lists whose rows were measured. Rows move once the sheet is scrolled, so it's done once. */
    private static final WeakHashMap<View, Boolean> MEASURED = new WeakHashMap<>();

    private ShareSheetHeight() {}

    /**
     * Share sheet height's share of the room, in percent, is kept above this, so it never reads
     * as a number of actions.
     */
    private static final int SHARE_OF_ROOM = 1000;
    /** Share sheet height's smallest and largest choices (#784). */
    private static final int SMALLEST_SHARE = 40, LARGEST_SHARE = 90;

    /** {@link #FULL}, a number of actions, a share of the room past {@link #SHARE_OF_ROOM}, or 0 for TikTok's own size. */
    private static int wanted(Object pkg) {
        Boolean press = ShareModelFilter.longPress(pkg);
        if (press == null) return 0;
        if ((press ? Settings.LONG_PRESS_FULL_HEIGHT : Settings.SHARE_FULL_HEIGHT).get()) return FULL;
        if (press) return Math.max(0, Settings.LONG_PRESS_VISIBLE_ACTIONS.get());
        // Share's actions run sideways, so their number says nothing about its height. Share
        // sheet height picks it as a part of the screen instead, the way the comments' does.
        int share = shareOf(Settings.SHARE_SHEET_HEIGHT.get());
        return share > 0 ? SHARE_OF_ROOM + share : 0;
    }

    /** A saved Share sheet height as a share in percent, or 0 for "off" and anything unreadable. */
    static int shareOf(String saved) {
        if (saved == null) return 0;
        try {
            int share = Integer.parseInt(saved.trim());
            return share >= SMALLEST_SHARE && share <= LARGEST_SHARE ? share : 0;
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }

    /** Injection point. The height the sheet opens at in pixels, or 0 to leave TikTok's size alone. */
    public static int start(Object pkg, Context context) {
        try {
            int wanted = wanted(pkg);
            if (wanted == 0 || context == null) return 0;
            int tallest = tallest(context);
            if (wanted == FULL || tallest <= 0) return Math.max(0, tallest);
            if (wanted > SHARE_OF_ROOM) return (int) ((long) tallest * (wanted - SHARE_OF_ROOM) / 100);
            // The handle, the rows and the gaps between their groups.
            float density = context.getResources().getDisplayMetrics().density;
            return Math.min(tallest, Math.round((43 + 54 * wanted) * density));
        } catch (RuntimeException | LinkageError error) {
            Logger.printException(() -> "Could not size the post menu", error);
            return 0;
        }
    }

    /**
     * Injection point. The height that ends right below the status bar. The display's own height
     * leaves the bar out on some phones and counts it on others, so this one comes from the window.
     */
    public static int tallest(Context context) {
        try {
            if (context instanceof Activity activity && activity.getWindow() != null) {
                View decor = activity.getWindow().getDecorView();
                if (decor.getHeight() > 0) return decor.getHeight() - SeeThroughStatusBar.statusBarHeight(decor);
            }
            DisplayMetrics screen = context.getResources().getDisplayMetrics();
            return screen.heightPixels;
        } catch (RuntimeException | LinkageError error) {
            Logger.printException(() -> "Could not measure the window for the post menu", error);
            return 0;
        }
    }

    /** Remembers what the sheet around {@code bar} was asked to show. */
    static void bound(Object pkg, View bar) {
        int wanted = wanted(pkg);
        MEASURED.remove(bar);
        if (wanted == 0) WANTED.remove(bar);
        else WANTED.put(bar, wanted);
    }

    /** Runs with every layout of an open sheet, before it's drawn. */
    static void settle(View list) {
        if (WANTED.isEmpty() || !(list instanceof ViewGroup rows)) return;
        View bar = null, sheet = null;
        for (View at = list; at != null && sheet == null; ) {
            if (bar == null && WANTED.containsKey(at)) bar = at;
            if (method(at, "setDynamicPeekHeightPx", int.class) != null) sheet = at;
            at = at.getParent() instanceof View parent ? parent : null;
        }
        if (bar == null || sheet == null || !(sheet.getParent() instanceof View room)) return;
        try {
            if (number(sheet, "getVariant") != GROWING || room.getHeight() <= 0) return;
            int[] at = new int[2];
            room.getLocationOnScreen(at);
            int tallest = room.getHeight() - Math.max(0, SeeThroughStatusBar.statusBarHeight(room) - Math.max(0, at[1]));
            int start = number(sheet, "getDynamicPeekHeightPx");
            Integer wanted = WANTED.get(bar);
            if (wanted == FULL) {
                start = tallest;
            } else if (wanted > SHARE_OF_ROOM) {
                start = (int) ((long) tallest * (wanted - SHARE_OF_ROOM) / 100);
            } else if (!MEASURED.containsKey(bar)) {
                int end = endOf(rows, wanted, sheet);
                if (end > 0) {
                    start = end + bottomInset(sheet);
                    MEASURED.put(bar, Boolean.TRUE);
                }
            }
            start = Math.min(start, tallest);
            if (tallest == number(sheet, "getDynamicMaxHeightPx") && start == number(sheet, "getDynamicPeekHeightPx")) {
                return;
            }
            method(sheet, "setDynamicMaxHeightPx", int.class).invoke(sheet, tallest);
            method(sheet, "setDynamicPeekHeightPx", int.class).invoke(sheet, start);
            // TikTok hands both to the sheet's behavior while it measures.
            sheet.requestLayout();
        } catch (ReflectiveOperationException | RuntimeException error) {
            WANTED.remove(bar);
            Logger.printException(() -> "Could not settle the post menu's height", error);
        }
    }

    /** Where the row of the chosen action ends inside the sheet, or 0 while there are no rows. */
    private static int endOf(ViewGroup rows, int count, View sheet) {
        View last = null;
        for (int i = 0, seen = 0; i < rows.getChildCount() && seen < count; i++) {
            View row = rows.getChildAt(i);
            if (row.getVisibility() != View.VISIBLE || row.getHeight() <= 0) continue;
            last = row;
            seen++;
        }
        if (last == null) return 0;
        int[] row = new int[2], top = new int[2];
        last.getLocationInWindow(row);
        sheet.getLocationInWindow(top);
        return row[1] + last.getHeight() - top[1];
    }

    @SuppressWarnings("deprecation")
    private static int bottomInset(View sheet) {
        WindowInsets insets = sheet.getRootWindowInsets();
        return insets == null ? 0 : insets.getSystemWindowInsetBottom();
    }

    private static int number(View sheet, String name) throws ReflectiveOperationException {
        return (Integer) method(sheet, name).invoke(sheet);
    }

    private static Method method(View view, String name, Class<?>... parameters) {
        try {
            return view.getClass().getMethod(name, parameters);
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }
}
