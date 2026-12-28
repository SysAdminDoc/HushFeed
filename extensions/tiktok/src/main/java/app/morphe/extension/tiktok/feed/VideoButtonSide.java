/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Moves TikTok's whole button column to the left of the video by offset, with no layout.
 * Its view is as wide as the screen, so its place comes from the buttons in it.
 */
final class VideoButtonSide {
    /** Every view moved, with the offset written to it. */
    private static final Map<View, Float> MOVED = new WeakHashMap<>();

    private VideoButtonSide() {
    }

    static boolean holdsAny() {
        return !MOVED.isEmpty();
    }

    /** Moves every column in {@code rails}, and puts back what no longer is. */
    static void apply(View root, List<View> rails, List<View> discs, List<View> music, boolean across) {
        Map<View, Float> wanted = new WeakHashMap<>();
        if (across) {
            for (View rail : rails) {
                if (!(rail.getParent() instanceof ViewGroup box) || rail.getVisibility() == View.GONE
                        || rail.getWidth() == 0 || box.getWidth() == 0) continue;
                int[] ends = {Integer.MAX_VALUE, Integer.MIN_VALUE};
                buttonEnds(rail, rail.getLeft(), box.getWidth() / 3, music, ends);
                if (ends[0] >= ends[1]) continue;
                boolean onRight = ends[0] + ends[1] > box.getWidth();
                wanted.put(rail, (float) (box.getWidth() - ends[0] - ends[1]));
                int room = onRight ? box.getWidth() - ends[0] : ends[1];
                int top = rail.getTop();
                for (int i = 0; i < box.getChildCount(); i++) {
                    View view = box.getChildAt(i);
                    if (view == rail || view.getVisibility() == View.GONE) continue;
                    if (discs.contains(view)) {
                        wanted.put(view, (float) (box.getWidth() - view.getLeft() - view.getRight()));
                    } else if (view.getBottom() > top
                            && (view.getWidth() < box.getWidth() || view.getHeight() < box.getHeight())) {
                        wanted.put(view, aside(view, box, onRight, room));
                    }
                }
            }
        }
        for (View view : new ArrayList<>(MOVED.keySet())) {
            if (view != null && !wanted.containsKey(view) && view.getRootView() == root.getRootView()) {
                write(view, 0f);
                MOVED.remove(view);
            }
        }
        for (Map.Entry<View, Float> entry : wanted.entrySet()) {
            write(entry.getKey(), entry.getValue());
            MOVED.put(entry.getKey(), entry.getValue());
        }
    }

    /** The left and right ends of what {@code view} draws, without the music row or anything wide. */
    private static void buttonEnds(View view, int left, int widest, List<View> music, int[] ends) {
        if (view.getVisibility() != View.VISIBLE || music.contains(view)) return;
        if (view instanceof ViewGroup group && group.getChildCount() > 0) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                buttonEnds(child, left + child.getLeft(), widest, music, ends);
            }
        } else if (view.getWidth() > 0 && view.getWidth() <= widest) {
            ends[0] = Math.min(ends[0], left);
            ends[1] = Math.max(ends[1], left + view.getWidth());
        }
    }

    /**
     * How far {@code view} makes way: {@code room}, or less where that would push what it draws
     * out of {@code box}, as with an ad's strip as wide as the video.
     */
    private static float aside(View view, View box, boolean toRight, int room) {
        int[] ends = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        buttonEnds(view, view.getLeft(), box.getWidth() - 1, List.of(), ends);
        if (ends[0] >= ends[1]) return toRight ? room : -room;
        return toRight ? Math.max(0, Math.min(room, box.getWidth() - ends[1])) : -Math.max(0, Math.min(room, ends[0]));
    }

    /** Leaves a view alone where TikTok wrote an offset of its own since. */
    private static void write(View view, float offset) {
        Float ours = MOVED.get(view);
        float at = view.getTranslationX();
        if (at != offset && (at == 0f || ours != null && at == ours)) view.setTranslationX(offset);
    }
}
