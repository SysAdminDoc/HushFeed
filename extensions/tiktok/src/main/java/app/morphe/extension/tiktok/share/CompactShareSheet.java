/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import android.view.View;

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

    private CompactShareSheet() { }

    /** Injection point. The bar of a share sheet that's being built. */
    public static void bar(View bar) {
        if (bar == null) return;
        HookStatus.bound(ShareModelFilter.FAMILY, "top bar");
        BARS.put(bar, Boolean.FALSE);
        fold(bar);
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
        }
    }

    static void resetForTests() {
        BARS.clear();
    }
}
