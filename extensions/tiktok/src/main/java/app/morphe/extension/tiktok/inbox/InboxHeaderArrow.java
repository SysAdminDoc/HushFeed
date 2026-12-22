/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;

/**
 * Keeps the Inbox header's icons clear of its back arrow (#758).
 *
 * <p>TikTok gives some accounts (the ones with a Shop tab) the Inbox as a page swiped to from the
 * feed, and shows the header's back arrow there: at the start when the Inbox sits right of the
 * feed, at the end when it sits left of it. Its add icon is pinned to the start and its search and
 * menu icons to the end, and nothing moves them, so the arrow is drawn on top of one of them.
 * The patch calls {@link #arrange} each time TikTok has placed those icons. An icon on the arrow's
 * edge goes beside it, and goes back to the edge once the arrow is gone.
 */
public final class InboxHeaderArrow {
    static final String HOOK_FAMILY = "inbox header";

    private InboxHeaderArrow() {
    }

    public static void arrange(@Nullable View add, int arrowId, int endIconsId) {
        try {
            if (add == null || !(add.getParent() instanceof RelativeLayout)) return;
            RelativeLayout header = (RelativeLayout) add.getParent();
            View arrow = child(header, arrowId);
            if (arrow == null) return;
            View endIcons = child(header, endIconsId);
            boolean start = clear(header, arrow, add, Edge.START);
            boolean end = clear(header, arrow, endIcons, Edge.END);
            if (start || end) {
                HookStatus.bound(HOOK_FAMILY, "back arrow");
                Logger.printDebug(() -> "Inbox header: moved the icons beside the back arrow, start " + start + ", end " + end);
            }
        } catch (Throwable ex) {
            HookStatus.threw(HOOK_FAMILY, "back arrow", ex);
            Logger.printException(() -> "Inbox header arrangement failed", ex);
        }
    }

    private enum Edge {
        START(RelativeLayout.ALIGN_PARENT_START, RelativeLayout.END_OF),
        END(RelativeLayout.ALIGN_PARENT_END, RelativeLayout.START_OF);

        final int pinned;
        final int beside;

        Edge(int pinned, int beside) {
            this.pinned = pinned;
            this.beside = beside;
        }
    }

    /** Moves {@code icon} beside the arrow or back to its edge. True when it was just moved beside it. */
    private static boolean clear(RelativeLayout header, View arrow, @Nullable View icon, Edge edge) {
        if (icon == null) return false;
        boolean taken = arrow.getVisibility() == View.VISIBLE && rule(header, arrow, edge.pinned) != 0;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) icon.getLayoutParams();
        if (taken) {
            if (rule(header, icon, edge.pinned) == 0) return false;
            params.removeRule(edge.pinned);
            params.addRule(edge.beside, arrow.getId());
        } else {
            if (rule(header, icon, edge.beside) != arrow.getId()) return false;
            params.removeRule(edge.beside);
            params.addRule(edge.pinned);
        }
        icon.setLayoutParams(params);
        return taken;
    }

    /** A start or end rule, which Android keeps as its left or right one once the layout's direction is known. */
    private static int rule(RelativeLayout header, View view, int relative) {
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) view.getLayoutParams();
        int own = params.getRule(relative);
        if (own != 0) return own;
        boolean rtl = header.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        switch (relative) {
            case RelativeLayout.ALIGN_PARENT_START:
                return params.getRule(rtl ? RelativeLayout.ALIGN_PARENT_RIGHT : RelativeLayout.ALIGN_PARENT_LEFT);
            case RelativeLayout.ALIGN_PARENT_END:
                return params.getRule(rtl ? RelativeLayout.ALIGN_PARENT_LEFT : RelativeLayout.ALIGN_PARENT_RIGHT);
            case RelativeLayout.END_OF:
                return params.getRule(rtl ? RelativeLayout.LEFT_OF : RelativeLayout.RIGHT_OF);
            default:
                return params.getRule(rtl ? RelativeLayout.RIGHT_OF : RelativeLayout.LEFT_OF);
        }
    }

    @Nullable
    private static View child(ViewGroup header, int id) {
        for (int i = 0; i < header.getChildCount(); i++) {
            View child = header.getChildAt(i);
            if (child.getId() == id) return child;
        }
        return null;
    }
}
