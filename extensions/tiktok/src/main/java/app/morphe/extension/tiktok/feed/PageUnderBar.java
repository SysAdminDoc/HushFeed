/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.graphics.Rect;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Pages under the bar (#436): with See-through bottom bar, a page that stops at the bar's top
 * (Home's Community grid, another tab's list) runs on under the bar, so the clear bar or the pill
 * shows the page through it instead of the black or white band TikTok leaves there.
 *
 * <p>TikTok's tab pages hang in the frame under the tab bar (the mask's first child, see
 * {@link VideoUnderGestureBar}) and keep the bar's height free at their bottom, with a margin or a
 * padding somewhere between the frame and the page's list. The list in front (a vertical list
 * more than half the window wide that ends in the bar's top band and holds no feed cell) is
 * followed up to the topmost view that still ends where it ends, through views that hold nothing
 * else beside it a move down could carry under the bar. That anchor takes a negative bottom margin
 * as tall as the room under it, and its parent stops clipping to its padding, so it reaches the
 * parent's bottom. A plain band that makes up that room (Community's column keeps the bar's room
 * with one) goes while the anchor is down: it would draw over the page, and a column shared by
 * weight gives the anchor its room only once it's gone. Every list in it, the pages beside the one in front included, takes the part
 * of it now under the bar and the pill's rise as bottom padding and stops clipping to it, so its
 * rows draw on under the bar and its last row still scrolls up clear of the tabs. While such a page
 * is in front, TikTok's paint under the gesture bar is hidden too, so it shows down to the bottom.
 *
 * <p>A layout that ignores the margin is put back on the next pass and left alone from then on. A
 * value TikTok sets again is taken as its own and the room is added to it; past a few of those
 * the page is left alone too, so the two never trade a value back and forth a layout at a time.
 * Everything goes back when the switch goes off, the see-through bar goes, or Hushfeed is paused.
 *
 * <p>With the bar put away by its arrow (#779, {@link CollapsibleBar}) every page gets the bar's
 * place, whatever the bar looks like and with or without a list: what stops at the bar's top is
 * looked for from the frame down, since there are no tabs left to run in under. It goes back with
 * the bar, but for a page that Pages under the bar has under it anyway.
 *
 * <p>A strip TikTok pins to such a page's bottom (Shop's "Your data and info are protected") comes
 * up to where a last row ends, above the tabs or the arrow.
 */
final class PageUnderBar {
    private static final int MAX_DEPTH = 24;
    /** How far down a list is looked into for a feed cell, which rules it out. */
    private static final int CELL_DEPTH = 4;
    /**
     * How far above the bar's top a page may stop and still count as stopping at it. Favorites on
     * the user's own profile keeps 58 dp free on 48.4.2, 9 more than the bar is tall (#788).
     */
    private static final int ABOVE_DP = 12;
    /** The same with the bar put away. Shop's own page keeps those 58 dp free too. */
    private static final int ABOVE_AWAY_DP = 16;
    /** How far short of the frame's bottom a list may end and still count as running on under the bar. */
    private static final int FLUSH_DP = 8;
    /** How many values TikTok may set back before the page is left alone. */
    private static final int MAX_RETAKES = 3;

    private PageUnderBar() {
    }

    /** A view that goes down under the bar, with what to put back. */
    private static final class Grown {
        final WeakReference<ViewGroup> parent;
        /** How far it goes down: the room that was between it and its parent's bottom. */
        final int grow;
        final boolean parentClips;
        /** Whether it's down only for as long as the bar is put away. */
        final boolean away;
        /** Its bottom margin as TikTok has it. */
        int margin;
        /** Whether a layout has shown it reaching its parent's bottom. */
        boolean checked;
        int retakes;
        /** The bands that made up the room under it, GONE while it's down. */
        final List<WeakReference<View>> bands = new ArrayList<>();
        /** What each of them was before: a space keeps its room INVISIBLE. */
        final List<Integer> bandsWere = new ArrayList<>();
        /** The pages of a list in it that were made as much higher, and the height each had. */
        final List<WeakReference<View>> pages = new ArrayList<>();
        final List<Integer> pagesWere = new ArrayList<>();
        /** The scrolling layout of TikTok's own it's a page in, or null. */
        @Nullable
        WeakReference<ViewGroup> scroller;

        Grown(View anchor, ViewGroup parent, int grow, boolean away) {
            this.parent = new WeakReference<>(parent);
            this.grow = grow;
            this.away = away;
            this.parentClips = parent.getClipToPadding();
            this.margin = ((ViewGroup.MarginLayoutParams) anchor.getLayoutParams()).bottomMargin;
        }
    }

    /** A list padded so its last row clears the bar, with what to put back. */
    private static final class Padded {
        final WeakReference<View> anchor;
        final boolean clips;
        /** Its bottom padding as TikTok has it, and what it was set to. */
        int padding;
        int paddingSet;
        int retakes;

        Padded(ViewGroup list, View anchor) {
            this.anchor = new WeakReference<>(anchor);
            this.clips = list.getClipToPadding();
            this.padding = list.getPaddingBottom();
            this.paddingSet = padding;
        }
    }

    private static final Map<View, Grown> GROWN = new WeakHashMap<>();
    private static final Map<ViewGroup, Padded> PADDED = new WeakHashMap<>();
    /** Anchors whose layout wouldn't take the room, and lists that wouldn't, left as TikTok has them. */
    private static final Map<View, Boolean> REFUSED = new WeakHashMap<>();
    /** Strips pinned to a page's bottom that were moved up: how TikTok had each moved, and how it was left. */
    private static final Map<View, float[]> LIFTED = new WeakHashMap<>();
    /** Layouts that page through LIVE rooms, known by the first room seen playing in them. */
    private static final Map<View, Boolean> ROOMS = new WeakHashMap<>();
    /** TikTok's paint under the gesture bar, hidden while a page in front runs under the bar. */
    private static WeakReference<View> shade = new WeakReference<>(null);
    private static int shadeRetakes;

    /** Whether a page runs under the bar and a pass has to come by to put it back. */
    static boolean holds() {
        return !GROWN.isEmpty() || !PADDED.isEmpty() || !LIFTED.isEmpty() || shade.get() != null;
    }

    /**
     * Runs the page in front on under {@code bar} while {@code under}, or while the bar is
     * {@code away}, looking for a new one only with {@code look} (the feed's video isn't in
     * front), and puts back whatever this window had moved otherwise. Another window's views are
     * left as they are. {@code rise} is how far the pill stands above the bar, and {@code cellId}
     * the feed cell's id: with none resolved nothing new is taken, since the feed's own pager
     * couldn't be told from a page. Returns whether a page is on screen now that has the tabs over
     * it, or would with the bar back.
     */
    static boolean apply(Activity activity, @Nullable View bar, int rise, int cellId, boolean under, boolean away,
                         boolean look) {
        boolean on = under || away;
        if (!on && !holds()) return false;
        ViewGroup mask = on && bar != null && bar.isShown() && bar.getHeight() > 0
                ? VideoUnderGestureBar.maskOf(bar) : null;
        View first = mask != null ? mask.getChildAt(0) : null;
        ViewGroup frame = first instanceof ViewGroup && first.isShown() ? (ViewGroup) first : null;
        View decor = activity.getWindow().getDecorView();
        for (Map.Entry<ViewGroup, Padded> entry : new ArrayList<>(PADDED.entrySet())) {
            if (!wanted(entry.getKey(), frame, decor)) unpad(entry.getKey(), entry.getValue());
        }
        for (Map.Entry<View, Grown> entry : new ArrayList<>(GROWN.entrySet())) {
            View anchor = entry.getKey();
            Grown grown = entry.getValue();
            boolean stays = wanted(anchor, frame, decor)
                    && (away || !grown.away || anchor.getRootView() != decor);
            if (!stays) ungrow(anchor, grown);
        }
        if (frame == null) {
            keepShade(decor, null, 0, false);
            return false;
        }

        int[] at = new int[2];
        bar.getLocationInWindow(at);
        // Where it's laid out: put away, it's moved down from there.
        int barTop = at[1] - Math.round(CollapsibleBar.slideOf(bar));
        int barBottom = barTop + bar.getHeight();
        int floor = bottomInWindow(frame);
        int clear = clearLine(barTop, rise, away);
        float density = bar.getResources().getDisplayMetrics().density;
        if (look && cellId != 0) {
            List<ViewGroup> lists = new ArrayList<>();
            collectLists(frame, frame, cellId, 0, 0, lists);
            List<View> before = new ArrayList<>(GROWN.keySet());
            if (under) {
                int above = Math.round(ABOVE_DP * density);
                for (ViewGroup list : lists) {
                    if (PADDED.containsKey(list) || grownAround(list, frame) != null || !onScreen(list, mask)) continue;
                    grow(list, frame, barTop, barBottom, above, cellId);
                }
            }
            if (away) {
                growShort(frame, frame, mask, barBottom, bar.getHeight(),
                        Math.round(ABOVE_AWAY_DP * density), cellId, null, 0);
            }
            for (Map.Entry<View, Grown> entry : GROWN.entrySet()) {
                if (!before.contains(entry.getKey())) stretchPages(entry.getKey(), entry.getValue(), lists);
            }
            for (ViewGroup list : lists) {
                if (handsOn(list, lists, null)) {
                    // Its page's list came in after it was given the room.
                    Padded held = PADDED.get(list);
                    if (held != null) unpad(list, held);
                    continue;
                }
                if (PADDED.containsKey(list) || REFUSED.containsKey(list)) continue;
                View anchor = grownAround(list, frame);
                if (anchor != null) pad(list, anchor, clear, floor);
            }
        }

        for (Map.Entry<View, Grown> entry : new ArrayList<>(GROWN.entrySet())) {
            View anchor = entry.getKey();
            if (anchor.getRootView() != decor || !anchor.isShown()) continue;
            if (!keepGrown(anchor, entry.getValue(), cellId)) ungrow(anchor, entry.getValue());
        }
        boolean inFront = false;
        for (Map.Entry<ViewGroup, Padded> entry : new ArrayList<>(PADDED.entrySet())) {
            ViewGroup list = entry.getKey();
            if (list.getRootView() != decor || !list.isShown()) continue;
            if (!keepPadded(list, entry.getValue(), clear, floor)) {
                if (PADDED.containsKey(list)) unpad(list, entry.getValue());
                continue;
            }
            if (under && shownIn(list, entry.getValue().anchor.get(), mask)) inFront = true;
        }
        keepShade(decor, mask, barBottom, inFront);
        return inFront;
    }

    /** The line a last row has to get above: the tabs, or the arrow left once they're gone. */
    private static int clearLine(int barTop, int rise, boolean away) {
        Float arrow = away && CollapsibleBar.share() >= 1f ? CollapsibleBar.arrowTop() : null;
        return arrow != null ? Math.round(arrow) : barTop - rise;
    }

    /**
     * Brings a strip TikTok pins to the bottom of the page in front up to where a last row ends,
     * while {@code wanted}, and puts it back otherwise. Shop has one over its products ("Your data
     * and info are protected"). Home's frame reaches under the gesture bar with a see-through bar,
     * and the whole page does with the bar put away, so its text was half behind the pill or the
     * gesture bar (48.4.2, 2027-01-02).
     */
    static void liftStrips(Activity activity, @Nullable View bar, int rise, int cellId, boolean away, boolean wanted) {
        if (!wanted && LIFTED.isEmpty()) return;
        ViewGroup mask = wanted && cellId != 0 && bar != null && bar.isShown() && bar.getHeight() > 0
                ? VideoUnderGestureBar.maskOf(bar) : null;
        View frame = mask != null ? mask.getChildAt(0) : null;
        List<View> strips = new ArrayList<>();
        int clear = 0;
        if (frame instanceof ViewGroup && frame.isShown()) {
            int[] at = new int[2];
            bar.getLocationInWindow(at);
            clear = clearLine(at[1] - Math.round(CollapsibleBar.slideOf(bar)), rise, away);
            collectStrips((ViewGroup) frame, frame, mask, cellId, 0, strips);
        }
        View decor = activity.getWindow().getDecorView();
        for (Map.Entry<View, float[]> entry : new ArrayList<>(LIFTED.entrySet())) {
            View strip = entry.getKey();
            if (strips.contains(strip) || strip.isAttachedToWindow() && strip.getRootView() != decor) continue;
            LIFTED.remove(strip);
            if (strip.getTranslationY() == entry.getValue()[1]) strip.setTranslationY(entry.getValue()[0]);
        }
        for (View strip : strips) {
            float[] held = LIFTED.get(strip);
            float now = strip.getTranslationY();
            // Anything else there now is where TikTok has moved it since.
            float own = held != null && now == held[1] ? held[0] : now;
            float up = Math.max(0f, bottomInWindow(strip) - now + own - clear);
            if (up > 0f) LIFTED.put(strip, new float[] {own, own - up});
            else LIFTED.remove(strip);
            if (now != own - up) strip.setTranslationY(own - up);
        }
    }

    /**
     * The strips pinned over the page in front: as wide as the page, a small part of its height, at
     * its parent's bottom and over something there that's most of the page. A LIVE room keeps its
     * controls where they are, and what's in a list scrolls with it.
     */
    private static void collectStrips(ViewGroup group, View frame, View mask, int cellId, int depth, List<View> out) {
        boolean overPage = false;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!(child instanceof ViewGroup) || child.getVisibility() != View.VISIBLE || child.getId() == cellId
                    || child.getHeight() <= 0 || !onScreen(child, mask)) {
                continue;
            }
            ViewGroup inner = (ViewGroup) child;
            if (inner.getHeight() * 2 >= frame.getHeight()) {
                overPage = true;
                if (depth >= MAX_DEPTH || FeedVisibility.isFeedPager(inner) || isListType(inner)
                        || isList(inner) && (holdsFeed(inner, cellId, 0) || playsRooms(inner))) {
                    continue;
                }
                collectStrips(inner, frame, mask, cellId, depth + 1, out);
            } else if (overPage && inner.getHeight() * 8 <= frame.getHeight()
                    && inner.getWidth() * 10 >= frame.getWidth() * 9
                    && Math.abs(group.getHeight() - inner.getBottom()) <= 1) {
                out.add(inner);
            }
        }
    }

    /**
     * Whether the page in front already runs on under {@code bar} by TikTok's own layout: a list
     * shown over most of the frame's width that keeps no room for the bar at the frame's bottom,
     * its rows reaching below the bar's top. The user's own profile does on 48.2.3, and the strip
     * the pill stands in drew a band across its grid (#582). A page that stops at the bar keeps
     * about the bar's height free, Community's grid included once the frame reaches under the
     * gesture bar. A list holding feed cells never counts, and with no cell id resolved nothing does.
     */
    static boolean runsUnder(@Nullable View bar, int cellId) {
        return rowsBelowTop(bar, cellId, true);
    }

    /**
     * Whether the page in front shows rows below {@code bar}'s top at all. One that keeps the bar's
     * height free does too once Home's frame reaches under the gesture bar: it then ends that much
     * lower, so Shop's products showed behind the pill's upper half with the strip over it as a
     * white line across them (Login2, 2027-01-02).
     */
    static boolean reachesUnder(@Nullable View bar, int cellId) {
        return rowsBelowTop(bar, cellId, false);
    }

    private static boolean rowsBelowTop(@Nullable View bar, int cellId, boolean toTheBottom) {
        if (cellId == 0 || bar == null || !bar.isShown() || bar.getHeight() <= 0) return false;
        ViewGroup mask = VideoUnderGestureBar.maskOf(bar);
        View first = mask != null ? mask.getChildAt(0) : null;
        if (!(first instanceof ViewGroup) || !first.isShown()) return false;
        int[] at = new int[2];
        bar.getLocationInWindow(at);
        int barTop = at[1];
        int frameBottom = bottomInWindow(first);
        int slack = Math.round(FLUSH_DP * bar.getResources().getDisplayMetrics().density);
        List<ViewGroup> lists = new ArrayList<>();
        collectLists((ViewGroup) first, first, cellId, 0, 0, lists);
        for (ViewGroup list : lists) {
            if (!onScreen(list, mask) || handsOn(list, lists, mask)) continue;
            int bottom = rowsBottom(list, first);
            if (bottom > barTop + 1 && (!toTheBottom || bottom >= frameBottom - slack)) return true;
        }
        return false;
    }

    /**
     * Whether a page is in front over {@code bar}, laid out. With Home picked ({@code home}) it has
     * to show a list of its own, Community's or Shop's: with none it's the feed still loading,
     * whose bar stays clear.
     */
    static boolean pageShown(@Nullable View bar, int cellId, boolean home) {
        if (bar == null || !bar.isShown() || bar.getHeight() <= 0) return false;
        ViewGroup mask = VideoUnderGestureBar.maskOf(bar);
        View first = mask != null ? mask.getChildAt(0) : null;
        if (!(first instanceof ViewGroup) || !first.isShown() || first.getHeight() <= 0) return false;
        if (!home) return true;
        List<ViewGroup> lists = new ArrayList<>();
        collectLists((ViewGroup) first, first, cellId, 0, 0, lists);
        for (ViewGroup list : lists) {
            if (onScreen(list, mask)) return true;
        }
        return false;
    }

    /**
     * Whether a video plays on under {@code bar} in the page in front: a picture over more than
     * half the frame's width whose shown part reaches below the bar's top. Home's LIVE tab sits in
     * the feed's column, so it runs under the see-through bar along with the feed, but it holds no
     * feed cell. With Pages under the bar off it was taken for a page that stops at the bar, and
     * the bar was filled, or the pill's strip painted, over the bottom of its picture (#656).
     */
    static boolean videoRunsUnder(@Nullable View bar) {
        if (bar == null || !bar.isShown() || bar.getHeight() <= 0) return false;
        ViewGroup mask = VideoUnderGestureBar.maskOf(bar);
        View first = mask != null ? mask.getChildAt(0) : null;
        if (!(first instanceof ViewGroup) || !first.isShown()) return false;
        int[] at = new int[2];
        bar.getLocationInWindow(at);
        return pictureBelow((ViewGroup) first, first, at[1], mask, 0);
    }

    private static boolean pictureBelow(ViewGroup group, View frame, int barTop, View mask, int depth) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child instanceof TextureView || child instanceof SurfaceView) {
                if (onScreen(child, mask) && clippedBottom(child, bottomInWindow(child), frame) > barTop + 1) {
                    return true;
                }
            } else if (child instanceof ViewGroup && depth < MAX_DEPTH
                    && pictureBelow((ViewGroup) child, frame, barTop, mask, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Where {@code list}'s rows end in the window: at its padding while it clips to it, and no
     * lower than a parent up to {@code frame} that clips its children lets them show.
     */
    private static int rowsBottom(ViewGroup list, View frame) {
        return clippedBottom(list, bottomInWindow(list) - (list.getClipToPadding() ? list.getPaddingBottom() : 0), frame);
    }

    /** {@code bottom}, no lower than a parent of {@code view} up to {@code frame} that clips its children lets it show. */
    private static int clippedBottom(View view, int bottom, View frame) {
        for (ViewParent parent = view.getParent(); parent instanceof ViewGroup; parent = parent.getParent()) {
            ViewGroup group = (ViewGroup) parent;
            if (group.getClipChildren()) {
                bottom = Math.min(bottom,
                        bottomInWindow(group) - (group.getClipToPadding() ? group.getPaddingBottom() : 0));
            }
            if (group == frame) break;
        }
        return bottom;
    }

    /**
     * Hides TikTok's paint under the gesture bar while {@code hide}, and puts it back otherwise.
     * On 48.0.2 it's a plain view ({@code h0r}) at the bottom of the main window's root, drawn over
     * the pages, clear on the feed and white on a light page like Community's, so a page that ran
     * on under the bar still ended in a white strip (Login2, 2026-11-26). Another window's is left
     * as it is.
     */
    private static void keepShade(View decor, @Nullable ViewGroup mask, int barBottom, boolean hide) {
        View held = shade.get();
        if (held != null && held.isAttachedToWindow() && held.getRootView() != decor) return;
        if (held != null && (!hide || !held.isAttachedToWindow())) {
            if (held.getVisibility() == View.INVISIBLE) held.setVisibility(View.VISIBLE);
            shade = new WeakReference<>(null);
            held = null;
        }
        if (!hide || mask == null) return;
        if (held == null) {
            held = shadeUnder(mask, barBottom);
            if (held == null) return;
            shade = new WeakReference<>(held);
            shadeRetakes = 0;
            held.setVisibility(View.INVISIBLE);
            Logger.printDebug(() -> "Pages under the bar: hid the paint under the gesture bar");
            return;
        }
        if (held.getVisibility() != View.VISIBLE) return;
        if (++shadeRetakes > MAX_RETAKES) {
            REFUSED.put(held, true);
            shade = new WeakReference<>(null);
            Logger.printDebug(() -> "Pages under the bar: left the paint under the gesture bar, TikTok keeps showing it");
            return;
        }
        held.setVisibility(View.INVISIBLE);
    }

    /**
     * A plain view drawn after the branch holding {@code mask}, up to the activity's content, that
     * spans its parent's width, ends at its parent's bottom and starts at or below the bar's bottom:
     * the paint under the gesture bar, and nothing a page holds.
     */
    @Nullable
    private static View shadeUnder(ViewGroup mask, int barBottom) {
        View branch = mask;
        int[] at = new int[2];
        for (ViewParent parent = mask.getParent(); parent instanceof ViewGroup; parent = parent.getParent()) {
            ViewGroup group = (ViewGroup) parent;
            for (int i = group.indexOfChild(branch) + 1; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.getClass() != View.class || child.getVisibility() != View.VISIBLE
                        || child.getHeight() == 0 || REFUSED.containsKey(child)) {
                    continue;
                }
                child.getLocationInWindow(at);
                if (child.getLeft() <= 0 && child.getRight() >= group.getWidth()
                        && child.getBottom() >= group.getHeight() - 1 && at[1] >= barBottom - 1) {
                    return child;
                }
            }
            if (group.getId() == android.R.id.content) return null;
            branch = group;
        }
        return null;
    }

    /** Whether a view this class changed stays changed: it's another window's, or in {@code frame}. */
    private static boolean wanted(View view, @Nullable ViewGroup frame, View decor) {
        if (view.isAttachedToWindow() && view.getRootView() != decor) return true;
        return frame != null && view.isAttachedToWindow() && inside(view, frame);
    }

    /**
     * Sends {@code list}'s page down under the bar when the list ends at the bar, and returns the
     * view that went down, or null where it doesn't or its room can't be taken. The list may end
     * anywhere from just above the bar's top to its bottom: once the feed's frame reaches under the
     * gesture bar, a page that kept the bar's height free ends that bar lower, which on three-button
     * navigation is about the tab bar's own height.
     */
    @Nullable
    private static View grow(ViewGroup list, ViewGroup frame, int barTop, int barBottom, int above, int cellId) {
        int bottom = bottomInWindow(list);
        if (bottom < barTop - above || bottom > barBottom + above) return null;
        ViewGroup anchor = list;
        while (anchor != frame) {
            ViewGroup parent = (ViewGroup) anchor.getParent();
            if (parent.getHeight() - anchor.getBottom() > 1) break;
            // The parent would go down too, and whatever it holds over the list with it.
            if (!alone(parent, anchor)) return null;
            anchor = parent;
        }
        if (anchor == frame || REFUSED.containsKey(anchor)
                || !(anchor.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return null;
        }
        // A pager holding the feed beside the page would take the feed's video down with it.
        if (holdsCell(anchor, cellId, 0, MAX_DEPTH)) {
            refuse(anchor, "it holds the feed");
            return null;
        }
        ViewGroup parent = (ViewGroup) anchor.getParent();
        int grow = parent.getHeight() - anchor.getBottom();
        if (grow <= 0 || bottomInWindow(parent) < barBottom - 1) return null;
        for (Grown other : GROWN.values()) {
            if (other.parent.get() == parent) return null;
        }
        sendDown(anchor, parent, grow, false);
        return anchor;
    }

    /**
     * Sends every page under {@code group} that stops at the bar's top down into the place of the
     * bar that's put away: whatever ends about the bar's height above the bottom of a parent that
     * reaches there, is most of the screen, and holds no feed. The feed's own column gives up its
     * strip instead. Pages beside the one in front wait until they're on screen. A layout of
     * TikTok's own that scrolls is looked into, unless it plays a picture: Home's LIVE tab pages
     * through rooms, and a room keeps its controls where they are. {@code scroller} is the last of
     * those on the way down.
     */
    private static void growShort(ViewGroup group, ViewGroup frame, View mask, int barBottom, int barHeight,
                                  int above, int cellId, @Nullable ViewGroup scroller, int depth) {
        if (bottomInWindow(group) < barBottom - 1) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getId() == cellId || GROWN.containsKey(child)
                    || REFUSED.containsKey(child) || child.getHeight() * 3 < frame.getHeight()
                    || !onScreen(child, mask)) {
                continue;
            }
            int room = group.getHeight() - child.getBottom();
            if (room <= 1) {
                if (!(child instanceof ViewGroup) || depth >= MAX_DEPTH) continue;
                ViewGroup inner = (ViewGroup) child;
                boolean scrolls = isList(inner);
                if (!scrolls || !isListType(inner) && !holdsFeed(inner, cellId, 0) && !playsRooms(inner)) {
                    growShort(inner, frame, mask, barBottom, barHeight, above, cellId, scrolls ? inner : scroller,
                            depth + 1);
                }
                continue;
            }
            // Just asked for a layout, by the feed's strip going or by TikTok: judged once it's in.
            if (room * 2 < barHeight || room > barHeight + above || group.isLayoutRequested()
                    || !(child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
                continue;
            }
            if (child instanceof ViewGroup && holdsFeed((ViewGroup) child, cellId, 0)) {
                refuse(child, "it holds the feed");
                continue;
            }
            sendDown(child, group, room, true);
            if (scroller != null) GROWN.get(child).scroller = new WeakReference<>(scroller);
        }
    }

    /**
     * Whether {@code scroller} pages through LIVE rooms: a picture plays in it that's at least half as
     * high as it is, or, in a page about as high as it is, at least half as wide. A LIVE streamed
     * sideways plays in a band across its room. Shop scrolls the same way, so its banner, which is
     * shorter, and the videos in its lists don't count. A room's picture goes before the next one's
     * is in, so a layout that has shown one is known from then on.
     */
    private static boolean playsRooms(ViewGroup scroller) {
        if (ROOMS.containsKey(scroller)) return true;
        for (int i = 0; i < scroller.getChildCount(); i++) {
            View page = scroller.getChildAt(i);
            if (!(page instanceof ViewGroup) || page.getVisibility() != View.VISIBLE || page.getWidth() <= 0
                    || page.getHeight() * 10 < scroller.getHeight() * 9) {
                continue;
            }
            if (holdsWidePicture((ViewGroup) page, page.getWidth() / 2, 0)) {
                ROOMS.put(scroller, true);
                return true;
            }
        }
        return holdsPicture(scroller, scroller.getHeight() / 2, 0);
    }

    /** Whether a picture at least {@code least} wide plays in {@code group}, outside its lists. */
    private static boolean holdsWidePicture(ViewGroup group, int least, int depth) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getWidth() < least || child.getHeight() <= 0) continue;
            if (child instanceof TextureView || child instanceof SurfaceView) return true;
            if (child instanceof ViewGroup && depth < MAX_DEPTH && !isListType((ViewGroup) child)
                    && holdsWidePicture((ViewGroup) child, least, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a feed is in {@code group}, or is it, its first video there or not. */
    private static boolean holdsFeed(ViewGroup group, int cellId, int depth) {
        if (FeedVisibility.isFeedPager(group)) return true;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getId() == cellId) return true;
            if (child instanceof ViewGroup && depth < MAX_DEPTH && holdsFeed((ViewGroup) child, cellId, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a picture at least {@code least} high plays in {@code group}. */
    private static boolean holdsPicture(ViewGroup group, int least, int depth) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getHeight() < least) continue;
            if (child instanceof TextureView || child instanceof SurfaceView) return true;
            if (child instanceof ViewGroup && depth < MAX_DEPTH
                    && holdsPicture((ViewGroup) child, least, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static void sendDown(View anchor, ViewGroup parent, int grow, boolean away) {
        Grown grown = new Grown(anchor, parent, grow, away);
        GROWN.put(anchor, grown);
        setBottomMargin(anchor, grown.margin - grow);
        if (parent.getClipToPadding()) parent.setClipToPadding(false);
        for (View band : bandsUnder(parent, anchor)) {
            grown.bands.add(new WeakReference<>(band));
            grown.bandsWere.add(band.getVisibility());
            band.setVisibility(View.GONE);
        }
        String name = anchor.getClass().getSimpleName();
        int bands = grown.bands.size();
        Logger.printDebug(() -> "Pages under the bar: " + name + " goes " + grow + " px down "
                + (away ? "with the bar away" : "under the bar")
                + (bands > 0 ? ", " + bands + " band(s) under it hidden" : ""));
    }

    /**
     * Makes the pages of the lists in {@code anchor} as much higher as it was just made, where
     * TikTok gives them a height in pixels. Shop does that a layout after its list's own, and the
     * list filled the gap at its end from above: the whole page came down by the bar's height with
     * the products scrolled, and stayed there (#779, S22 2026-12-23).
     */
    private static void stretchPages(View anchor, Grown grown, List<ViewGroup> lists) {
        for (ViewGroup list : lists) {
            if (list != anchor && !inside(list, anchor)) continue;
            for (int i = 0; i < list.getChildCount(); i++) {
                View page = list.getChildAt(i);
                ViewGroup.LayoutParams params = page.getLayoutParams();
                if (params == null || params.height <= 0 || params.height != page.getHeight()
                        || !holdsOne(page, lists)) {
                    continue;
                }
                grown.pages.add(new WeakReference<>(page));
                grown.pagesWere.add(params.height);
                params.height += grown.grow;
                page.setLayoutParams(params);
            }
        }
    }

    /** Whether {@code page} is one of {@code lists}, or has one in it. */
    private static boolean holdsOne(View page, List<ViewGroup> lists) {
        for (ViewGroup list : lists) {
            if (list == page || inside(list, page)) return true;
        }
        return false;
    }

    /**
     * Whether {@code group} holds nothing but {@code branch} where the branch is: a header above
     * it stays where it is when the group goes down, an overlay on it (a button, a pill, an empty
     * page's note) would go down under the bar. A backdrop drawn behind the branch that fills the
     * group (Community's white sheet behind its grid) goes down with the group and covers nothing.
     */
    private static boolean alone(ViewGroup group, View branch) {
        int branchIndex = group.indexOfChild(branch);
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == branch || child.getVisibility() != View.VISIBLE
                    || child.getWidth() == 0 || child.getHeight() == 0) {
                continue;
            }
            if (i < branchIndex && child.getZ() <= branch.getZ() && fills(group, child)) continue;
            boolean across = child.getLeft() < branch.getRight() && child.getRight() > branch.getLeft();
            if (across && child.getBottom() > branch.getTop()) return false;
        }
        return true;
    }

    private static boolean fills(ViewGroup group, View child) {
        return child.getLeft() <= 0 && child.getTop() <= 0
                && child.getRight() >= group.getWidth() && child.getBottom() >= group.getHeight();
    }

    /**
     * The plain views that make up {@code parent}'s room under {@code anchor}: a band TikTok keeps
     * the bar's room with (Community's column ends in one), which would draw over the page and,
     * in a column shared by weight, keep its room from it. Only bare {@link View}s and spaces,
     * which hold nothing a hidden band could take away, and none at all when anything else is in
     * the room.
     */
    private static List<View> bandsUnder(ViewGroup parent, View anchor) {
        List<View> bands = new ArrayList<>();
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            boolean space = isSpace(child);
            if (child == anchor || !(child.getVisibility() == View.VISIBLE
                    || space && child.getVisibility() == View.INVISIBLE)
                    || child.getWidth() == 0 || child.getHeight() == 0) {
                continue;
            }
            boolean across = child.getLeft() < anchor.getRight() && child.getRight() > anchor.getLeft();
            if (!across || child.getBottom() <= anchor.getBottom()) continue;
            if (child.getClass() != View.class && !space || child.getTop() < anchor.getBottom() - 1) {
                return new ArrayList<>();
            }
            bands.add(child);
        }
        return bands;
    }

    /**
     * Whether {@code view} is a space, a view that only keeps room: Android's own, or the support
     * library's, which TikTok's build renames (Inbox's column ends in one on 48.3.3). That one
     * hides itself as it's made, which still keeps its room, and is told by what it is: made
     * straight from {@link View}, with a {@code draw} of its own that skips the background and no
     * {@code onDraw}.
     */
    private static boolean isSpace(View view) {
        if (view instanceof android.widget.Space) return true;
        Class<?> type = view.getClass();
        if (type.getSuperclass() != View.class || view.getBackground() != null || view.isClickable()) return false;
        try {
            type.getDeclaredMethod("draw", android.graphics.Canvas.class);
        } catch (NoSuchMethodException e) {
            return false;
        }
        try {
            type.getDeclaredMethod("onDraw", android.graphics.Canvas.class);
            return false;
        } catch (NoSuchMethodException e) {
            return true;
        }
    }

    /** The view this class sent down that {@code list} is in, or is. */
    @Nullable
    private static View grownAround(View list, ViewGroup frame) {
        for (View at = list; at != frame && at != null;
             at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            if (GROWN.containsKey(at)) return at;
        }
        return null;
    }

    private static void pad(ViewGroup list, View anchor, int clear, int floor) {
        Padded padded = new Padded(list, anchor);
        PADDED.put(list, padded);
        Grown grown = GROWN.get(anchor);
        // Just sent down, it's laid out where it was until the next layout.
        int bottom = bottomInWindow(list) + (anchor.isLayoutRequested() && grown != null ? grown.grow : 0);
        fit(list, padded, room(bottom, clear, floor));
    }

    /**
     * The room a list ending at {@code bottom} needs to clear the pill, or the bar without one. The
     * part of it below {@code floor}, the frame's bottom, counts for nothing: a profile's pages hang
     * that far down while its header shows, and come up as it scrolls away, before the list scrolls.
     */
    private static int room(int bottom, int clear, int floor) {
        return Math.max(0, Math.min(bottom, floor) - clear);
    }

    /**
     * Gives {@code list} {@code extra} more bottom padding than TikTok's, drawn into while it has
     * any, so rows show under the bar and the last one still scrolls up clear of it.
     */
    private static void fit(ViewGroup list, Padded padded, int extra) {
        padded.paddingSet = padded.padding + extra;
        setBottomPadding(list, padded.paddingSet);
        boolean clips = extra > 0 ? false : padded.clips;
        if (list.getClipToPadding() != clips) list.setClipToPadding(clips);
    }

    /**
     * Keeps {@code anchor} down: takes a margin TikTok set again as its own, and checks after a
     * layout that the room was taken. False when it has to go back.
     */
    private static boolean keepGrown(View anchor, Grown grown, int cellId) {
        ViewGroup parent = grown.parent.get();
        if (parent == null || anchor.getParent() != parent
                || !(anchor.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return false;
        }
        // The feed came in beside the page (a pager built its page late): the feed keeps its place.
        if (anchor instanceof ViewGroup && holdsCell((ViewGroup) anchor, cellId, 0, MAX_DEPTH)) {
            refuse(anchor, "the feed came into it");
            return false;
        }
        // A LIVE room's picture came in after its controls had gone down.
        ViewGroup scroller = grown.scroller != null ? grown.scroller.get() : null;
        if (scroller != null && playsRooms(scroller)) return false;
        int margin = ((ViewGroup.MarginLayoutParams) anchor.getLayoutParams()).bottomMargin;
        if (margin != grown.margin - grown.grow) {
            if (++grown.retakes > MAX_RETAKES) {
                refuse(anchor, "TikTok keeps setting it back");
                return false;
            }
            grown.margin = margin;
            grown.checked = false;
            setBottomMargin(anchor, margin - grown.grow);
        }
        for (WeakReference<View> reference : grown.bands) {
            View band = reference.get();
            if (band == null || band.getVisibility() == View.GONE) continue;
            if (++grown.retakes > MAX_RETAKES) {
                refuse(anchor, "TikTok keeps showing the band under it");
                return false;
            }
            grown.checked = false;
            band.setVisibility(View.GONE);
        }
        if (parent.getClipToPadding()) parent.setClipToPadding(false);
        if (anchor.isLayoutRequested()) return true;
        // Laid out as before, the layout ignores margins (ConstraintLayout's older releases do).
        if (parent.getHeight() - anchor.getBottom() > 1) {
            if (!grown.checked) refuse(anchor, "its layout didn't take the room");
            return false;
        }
        grown.checked = true;
        return true;
    }

    /**
     * Keeps {@code list}'s padding: takes a padding TikTok set again as its own, and fits the room
     * to where the list ends now, its last row above {@code clear}. False when it has to go back.
     */
    private static boolean keepPadded(ViewGroup list, Padded padded, int clear, int floor) {
        View anchor = padded.anchor.get();
        Grown grown = anchor != null ? GROWN.get(anchor) : null;
        if (grown == null) return false;
        if (list.getPaddingBottom() != padded.paddingSet) {
            if (++padded.retakes > MAX_RETAKES) {
                // With the bar away only the arrow lies over the last row, so the page keeps its place.
                refuse(grown.away ? list : anchor, "TikTok keeps setting a list's padding back");
                if (!grown.away) ungrow(anchor, grown);
                return false;
            }
            int extra = padded.paddingSet - padded.padding;
            padded.padding = list.getPaddingBottom();
            fit(list, padded, extra);
        }
        int extra = padded.paddingSet - padded.padding;
        if (!anchor.isLayoutRequested() && !list.isLayoutRequested()) {
            extra = room(bottomInWindow(list), clear, floor);
        }
        fit(list, padded, extra);
        return true;
    }

    private static void refuse(View anchor, String why) {
        REFUSED.put(anchor, true);
        Logger.printDebug(() -> "Pages under the bar: left " + anchor.getClass().getSimpleName()
                + " as it was, " + why);
    }

    /** Puts {@code anchor}'s margin back, and the padding of every list in it. */
    private static void ungrow(View anchor, Grown grown) {
        GROWN.remove(anchor);
        for (Map.Entry<ViewGroup, Padded> entry : new ArrayList<>(PADDED.entrySet())) {
            if (entry.getValue().anchor.get() == anchor || entry.getValue().anchor.get() == null) {
                unpad(entry.getKey(), entry.getValue());
            }
        }
        if (anchor.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                && ((ViewGroup.MarginLayoutParams) anchor.getLayoutParams()).bottomMargin == grown.margin - grown.grow) {
            setBottomMargin(anchor, grown.margin);
        }
        ViewGroup parent = grown.parent.get();
        if (parent != null && grown.parentClips && !parent.getClipToPadding()) parent.setClipToPadding(true);
        for (int i = 0; i < grown.bands.size(); i++) {
            View band = grown.bands.get(i).get();
            if (band != null && band.getVisibility() == View.GONE) band.setVisibility(grown.bandsWere.get(i));
        }
        for (int i = 0; i < grown.pages.size(); i++) {
            View page = grown.pages.get(i).get();
            ViewGroup.LayoutParams params = page != null ? page.getLayoutParams() : null;
            if (params == null || params.height != grown.pagesWere.get(i) + grown.grow) continue;
            params.height = grown.pagesWere.get(i);
            page.setLayoutParams(params);
        }
    }

    private static void unpad(ViewGroup list, Padded padded) {
        PADDED.remove(list);
        if (list.getPaddingBottom() == padded.paddingSet) setBottomPadding(list, padded.padding);
        if (padded.clips && !list.getClipToPadding()) list.setClipToPadding(true);
    }

    /**
     * The first vertical list down each shown branch of {@code group}, past feed cells, each with
     * the lists in it that are its pages after it. The profile's pages hang in a column that scrolls
     * the header away, and Favorites' grid in it was never looked at (#788). Views less than
     * {@code least} high are passed by with whatever they hold.
     */
    private static void collectLists(ViewGroup group, View frame, int cellId, int depth, int least,
                                     List<ViewGroup> out) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!(child instanceof ViewGroup) || child.getVisibility() != View.VISIBLE || child.getId() == cellId
                    || child.getHeight() < least) {
                continue;
            }
            ViewGroup inner = (ViewGroup) child;
            if (isList(inner)) {
                if (holdsCell(inner, cellId, 0, CELL_DEPTH)) continue;
                out.add(inner);
                if (depth >= MAX_DEPTH) continue;
                List<ViewGroup> within = new ArrayList<>();
                collectLists(inner, frame, cellId, depth + 1, Math.max(least, heightIn(frame, inner) / 2), within);
                for (ViewGroup list : within) {
                    if (isPageOf(list, inner, frame)) out.add(list);
                }
                continue;
            }
            if (depth < MAX_DEPTH) collectLists(inner, frame, cellId, depth + 1, least, out);
        }
    }

    /**
     * Whether {@code list}, somewhere in {@code outer}, is a page of it: most of its height and down
     * to about its bottom, or on below it while a header shows. A shorter one, or one further up, is
     * one of its rows. In one of Android's own lists it has to scroll too, since a grid laid out
     * whole among other rows is as tall by chance. The profile's column is laid out as high as its
     * header and its pages together, on below the screen, so what's past {@code frame} doesn't count.
     */
    private static boolean isPageOf(ViewGroup list, ViewGroup outer, View frame) {
        int height = heightIn(frame, outer);
        return list.getHeight() * 2 >= height && list.getHeight() <= height
                && bottomInWindow(list) >= Math.min(bottomInWindow(outer), bottomInWindow(frame)) - height / 4
                && (!isListType(outer) || list.canScrollVertically(1) || list.canScrollVertically(-1));
    }

    /** {@code view}'s height, or {@code frame}'s for one that's laid out higher than it. */
    private static int heightIn(View frame, View view) {
        return Math.min(view.getHeight(), frame.getHeight());
    }

    /**
     * Whether the last row of {@code list} is a page of {@code lists} in it, on screen in
     * {@code mask} when that's given, and not on the page beside the one in front otherwise. The
     * products are below the screen until Shop is scrolled, and still count. Shop's outer list ends
     * in a pager with the products' lists.
     * The room for their last row went on the outer list, which then scrolled that much further than
     * TikTok lets it and showed an empty strip under the products (#779, S22 2026-12-23).
     */
    private static boolean handsOn(ViewGroup list, List<ViewGroup> lists, @Nullable View mask) {
        for (ViewGroup other : lists) {
            if (other != list && inside(other, list) && (mask == null ? !beside(other, list) : onScreen(other, mask))) {
                return true;
            }
        }
        return false;
    }

    /** Whether the middle of {@code view} is to one side of {@code list}, as on a page next to the one in front. */
    private static boolean beside(View view, View list) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        int middle = at[0] + view.getWidth() / 2;
        list.getLocationInWindow(at);
        return middle < at[0] || middle > at[0] + list.getWidth();
    }

    /** Whether {@code list} is on screen, or a list up to {@code anchor} that has yet to scroll it in. */
    private static boolean shownIn(ViewGroup list, @Nullable View anchor, View mask) {
        if (onScreen(list, mask)) return true;
        View at = list;
        while (at != anchor && at.getParent() instanceof ViewGroup) {
            at = (View) at.getParent();
            if (isList((ViewGroup) at) && onScreen(at, mask)) return true;
        }
        return false;
    }

    /**
     * A list that scrolls up and down, or one of Android's lists that doesn't scroll sideways: a
     * short one still has to keep its last row clear of the bar. A web page scrolls inside
     * itself, so padding gives its last line no room.
     */
    private static boolean isList(ViewGroup view) {
        for (Class<?> type = view.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
            if (type.getSimpleName().contains("WebView")) return false;
        }
        if (view.canScrollVertically(1) || view.canScrollVertically(-1)) return true;
        return isListType(view) && !view.canScrollHorizontally(1) && !view.canScrollHorizontally(-1);
    }

    /** One of Android's own lists, whether it scrolls now or not. */
    private static boolean isListType(ViewGroup view) {
        for (Class<?> type = view.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
            String name = type.getSimpleName();
            if (name.equals("RecyclerView") || name.equals("AbsListView") || name.equals("ScrollView")
                    || name.equals("NestedScrollView")) {
                return true;
            }
        }
        return false;
    }

    /** Whether a feed cell is in {@code group} within {@code limit} levels down. */
    private static boolean holdsCell(ViewGroup group, int cellId, int depth, int limit) {
        if (cellId == 0) return false;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getId() == cellId) return true;
            if (child instanceof ViewGroup && depth < limit
                    && holdsCell((ViewGroup) child, cellId, depth + 1, limit)) {
                return true;
            }
        }
        return false;
    }

    /** Shown over more than half of {@code mask}'s shown width: the page in front, not one beside it. */
    private static boolean onScreen(View list, View mask) {
        Rect shown = new Rect();
        Rect room = new Rect();
        return list.isShown() && list.getGlobalVisibleRect(shown) && shown.height() > 0
                && mask.getGlobalVisibleRect(room) && shown.width() * 2 > room.width();
    }

    private static boolean inside(View view, View ancestor) {
        for (ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) {
            if (parent == ancestor) return true;
        }
        return false;
    }

    private static int bottomInWindow(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return at[1] + view.getHeight();
    }

    private static void setBottomMargin(View view, int margin) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (params.bottomMargin == margin) return;
        params.bottomMargin = margin;
        view.setLayoutParams(params);
    }

    private static void setBottomPadding(View view, int padding) {
        if (view.getPaddingBottom() == padding) return;
        view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), padding);
    }
}
