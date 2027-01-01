/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import java.util.Collections;
import java.util.List;

/**
 * Glass behind the video buttons (#732): one pane behind the buttons beside a video that are on
 * show. TikTok's column is a frame that can be taller and wider than what's in it, so the pane
 * goes round the buttons themselves and stays inside the column.
 */
final class GlassButtonColumn {
    /** The room between the buttons and the ends of their pane, in dp. */
    static final float ENDS_DP = 10f;
    static final float SIDES_DP = 4f;
    private static final int MAX_DEPTH = 6;

    private GlassButtonColumn() {
    }

    /** The pane in {@code column}'s own pixels, or nothing while it shows no button. */
    static List<Rect> panes(View column, float density) {
        if (!(column instanceof ViewGroup) || column.getWidth() <= 0 || column.getHeight() <= 0) {
            return Collections.emptyList();
        }
        Rect buttons = new Rect();
        cover((ViewGroup) column, column, 0, buttons);
        if (buttons.isEmpty()) return Collections.emptyList();
        int ends = Math.round(ENDS_DP * density), sides = Math.round(SIDES_DP * density);
        Rect pane = new Rect(buttons.left - sides, buttons.top - ends, buttons.right + sides, buttons.bottom + ends);
        return pane.intersect(0, 0, column.getWidth(), column.getHeight())
                ? Collections.singletonList(pane) : Collections.emptyList();
    }

    /** Joins to {@code all} what every picture and word on show covers. */
    private static void cover(ViewGroup group, View column, int depth, Rect all) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getWidth() == 0 || child.getHeight() == 0) continue;
            if (child instanceof ViewGroup && depth < MAX_DEPTH) {
                cover((ViewGroup) child, column, depth + 1, all);
                continue;
            }
            Rect at = new Rect(0, 0, child.getWidth(), child.getHeight());
            ((ViewGroup) column).offsetDescendantRectToMyCoords(child, at);
            all.union(at);
        }
    }
}
