/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Compact Share sheet (#784): Share without the bar above its rows, where the title, the search
 * and the close button sit, the way Compact comment header does it for comments.
 *
 * <p>TikTok builds that bar as a part of its own and shows it again each time the sheet's state
 * changes, someone being picked for one. So the bar is remembered as it's made and folded with
 * the sheet's own layouts, before they're drawn.
 */
public final class CompactShareSheet {
    /** The bars of the sheets that are up, and whether each was folded here. */
    private static final Map<View, Boolean> BARS = new WeakHashMap<>();
    /** The columns whose rows would touch the sheet's rounded edge without their bar, and their own top padding. */
    private static final Map<ViewGroup, Integer> COLUMNS = new WeakHashMap<>();
    /** The space left where the bar was. */
    private static final int GAP_DP = 12;

    private CompactShareSheet() { }

    /** Injection point. The bar of a share sheet that's being built. */
    public static void bar(View bar) {
        if (bar == null) return;
        HookStatus.bound(ShareModelFilter.FAMILY, "top bar");
        BARS.put(bar, Boolean.FALSE);
        fold(bar);
    }

    /** Injection point. The layout of a share sheet that's being built. The usual sheet has its bar in there. */
    public static void panel(View panel) {
        if (panel == null) return;
        panel(panel, panel.getResources().getIdentifier("tv_title", "id", panel.getContext().getPackageName()),
                panel.getResources().getIdentifier("tnb_skeleton_share_normal", "id", panel.getContext().getPackageName()));
    }

    /** The bar is the row {@code title} is in. {@code other} is the one TikTok shows in its place at times. */
    static void panel(View panel, int title, int other) {
        View text = title > 0 ? panel.findViewById(title) : null;
        if (text != null && text.getParent() instanceof View row && row != panel) {
            if (row.getParent() instanceof ViewGroup column) COLUMNS.put(column, column.getPaddingTop());
            bar(row);
        }
        if (other > 0) bar(panel.findViewById(other));
    }

    /** With every layout and draw of an open sheet. */
    static void settle() {
        if (BARS.isEmpty()) return;
        List<View> bars = new ArrayList<>(BARS.keySet());
        for (View bar : bars) fold(bar);
    }

    private static void fold(View bar) {
        boolean folded = Boolean.TRUE.equals(BARS.get(bar));
        if (Settings.SHARE_COMPACT.get()) {
            if (bar.getVisibility() != View.VISIBLE) return;
            bar.setVisibility(View.GONE);
            BARS.put(bar, Boolean.TRUE);
        } else if (folded) {
            bar.setVisibility(View.VISIBLE);
            BARS.put(bar, Boolean.FALSE);
        } else {
            return;
        }
        if (bar.getParent() instanceof ViewGroup column && COLUMNS.containsKey(column)) space(column);
    }

    private static void space(ViewGroup column) {
        int top = COLUMNS.get(column);
        for (int i = 0; i < column.getChildCount(); i++) {
            if (!Boolean.TRUE.equals(BARS.get(column.getChildAt(i)))) continue;
            top += Math.round(GAP_DP * column.getResources().getDisplayMetrics().density);
            break;
        }
        column.setPadding(column.getPaddingLeft(), top, column.getPaddingRight(), column.getPaddingBottom());
    }

    static void resetForTests() {
        BARS.clear();
        COLUMNS.clear();
    }
}
