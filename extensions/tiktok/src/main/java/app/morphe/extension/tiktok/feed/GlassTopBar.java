/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where Glass feed tabs puts its glass (#866): one pane behind the tabs' names and one behind each
 * button beside them, LIVE and Search, in place of a single pane as wide as the screen.
 *
 * <p>TikTok's top bar is a frame with the tabs in a sideways scroller and the buttons in boxes of
 * their own at either end. The boxes have no steady ids, so the panes come from what the bar shows.
 */
final class GlassTopBar {
    /** How tall a pane is, and so how wide a button's round one is, in dp. */
    static final float PANE_DP = 36f;
    /** The room between the tabs' names and the ends of their pane, in dp. */
    static final float TABS_SIDE_DP = 14f;
    /** The room kept between two panes, in dp. */
    static final float GAP_DP = 6f;
    private static final int MAX_DEPTH = 8;

    private GlassTopBar() {
    }

    /**
     * The panes for {@code strip}, in its own pixels from left to right. Empty when it has no tabs
     * scroller to go by, which keeps the one pane over the whole bar.
     */
    static List<Rect> panes(View strip, float density) {
        if (!(strip instanceof ViewGroup) || strip.getWidth() <= 0 || strip.getHeight() <= 0) {
            return Collections.emptyList();
        }
        HorizontalScrollView tabs = scroller((ViewGroup) strip, 0);
        if (tabs == null) return Collections.emptyList();
        Rect names = new Rect();
        names(tabs, at(tabs, strip), strip, names);
        List<Rect> buttons = new ArrayList<>();
        buttons((ViewGroup) strip, tabs, strip, 0, buttons);
        if (names.isEmpty() && buttons.isEmpty()) return Collections.emptyList();

        int size = Math.min(Math.round(PANE_DP * density), strip.getHeight());
        int gap = Math.round(GAP_DP * density);
        List<Rect> panes = new ArrayList<>();
        for (Rect button : buttons) {
            int wide = Math.max(size, button.width() > button.height() * 3 / 2 ? button.width() : 0);
            add(panes, inside(around(button, wide, size), strip), gap);
        }
        if (!names.isEmpty()) {
            Rect pane = around(names, names.width() + 2 * Math.round(TABS_SIDE_DP * density), size);
            for (Rect button : panes) {
                // The names can scroll right up to a button: their pane stops short of it.
                if (button.centerX() < names.centerX()) pane.left = Math.max(pane.left, button.right + gap);
                else pane.right = Math.min(pane.right, button.left - gap);
            }
            pane = inside(pane, strip);
            if (pane.width() >= size) panes.add(pane);
        }
        Collections.sort(panes, (one, other) -> Integer.compare(one.left, other.left));
        return panes;
    }

    /** Adds {@code pane}, joined to one it touches: two buttons side by side share a pane. */
    private static void add(List<Rect> panes, Rect pane, int gap) {
        if (pane.isEmpty()) return;
        for (int i = 0; i < panes.size(); i++) {
            Rect other = panes.get(i);
            if (pane.left - gap < other.right && other.left - gap < pane.right) {
                panes.remove(i);
                Rect both = new Rect(pane);
                both.union(other);
                add(panes, both, gap);
                return;
            }
        }
        panes.add(pane);
    }

    private static Rect around(Rect middle, int width, int height) {
        int left = middle.centerX() - width / 2, top = middle.centerY() - height / 2;
        return new Rect(left, top, left + width, top + height);
    }

    private static Rect inside(Rect pane, View strip) {
        int down = pane.top < 0 ? -pane.top : Math.min(0, strip.getHeight() - pane.bottom);
        pane.offset(0, down);
        pane.left = Math.max(0, pane.left);
        pane.right = Math.min(strip.getWidth(), pane.right);
        return pane.left < pane.right ? pane : new Rect();
    }

    private static HorizontalScrollView scroller(ViewGroup group, int depth) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!shown(child)) continue;
            if (child instanceof HorizontalScrollView) return (HorizontalScrollView) child;
            if (child instanceof ViewGroup && depth < MAX_DEPTH) {
                HorizontalScrollView found = scroller((ViewGroup) child, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Draws the names of the tabs in {@code strip} in {@code color}; the next pass without it puts TikTok's back. */
    static void dye(View strip, int color) {
        HorizontalScrollView tabs = strip instanceof ViewGroup ? scroller((ViewGroup) strip, 0) : null;
        if (tabs != null) dyeNames(tabs, color);
    }

    private static void dyeNames(View view, int color) {
        if (view instanceof TextView) {
            FeedButtonColors.tab((TextView) view, color);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) dyeNames(group.getChildAt(i), color);
        }
    }

    /** Adds to {@code names} what the tabs' names cover, cut to {@code scroller}, all in {@code strip}'s pixels. */
    private static void names(View view, Rect scroller, View strip, Rect names) {
        if (!shown(view)) return;
        if (view instanceof TextView) {
            if (((TextView) view).getText().length() == 0) return;
            Rect name = at(view, strip);
            name.left += view.getPaddingLeft();
            name.right -= view.getPaddingRight();
            if (name.intersect(scroller)) names.union(name);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) names(group.getChildAt(i), scroller, strip, names);
        }
    }

    /** The pictures and words the bar shows outside its tabs, each with something in it. */
    private static void buttons(ViewGroup group, View tabs, View strip, int depth, List<Rect> found) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == tabs || !shown(child)) continue;
            if (child instanceof ViewGroup) {
                if (depth < MAX_DEPTH) buttons((ViewGroup) child, tabs, strip, depth + 1, found);
                continue;
            }
            boolean picture = child instanceof ImageView && ((ImageView) child).getDrawable() != null;
            boolean words = child instanceof TextView && ((TextView) child).getText().length() > 0;
            // The dot over a button is its own small view, inside the button's pane already.
            if ((picture || words) && child.getWidth() * 3 >= strip.getHeight()) found.add(at(child, strip));
        }
    }

    private static boolean shown(View view) {
        return view.getVisibility() == View.VISIBLE && view.getAlpha() > 0f && view.getWidth() > 0 && view.getHeight() > 0;
    }

    /** Where {@code view} is in {@code strip}'s own pixels, after scrolling. */
    private static Rect at(View view, View strip) {
        Rect box = new Rect(0, 0, view.getWidth(), view.getHeight());
        for (View at = view; at != strip && at.getParent() instanceof View; at = (View) at.getParent()) {
            View parent = (View) at.getParent();
            box.offset(at.getLeft() + Math.round(at.getTranslationX()) - parent.getScrollX(),
                    at.getTop() + Math.round(at.getTranslationY()) - parent.getScrollY());
        }
        return box;
    }
}
