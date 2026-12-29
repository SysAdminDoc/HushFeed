/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/**
 * A list whose items a long press picks up and a drag moves (#732). Each item is a run of
 * {@code span} child views. While the finger rests near the top or bottom of the scroll view
 * around the list, the list scrolls on its own and the item keeps moving with it. The arrows
 * beside each row stay, for TalkBack and for search results.
 */
final class DragReorderRows extends LinearLayout {
    interface Listener {
        /** The item at {@code from} now sits at {@code to}. */
        void moved(int from, int to);

        /** The finger let go. */
        void dropped();
    }

    private final int span;
    private Listener listener;
    /** The item being moved, or -1. */
    private int dragging = -1;
    /** The finger's last height in this list's own coordinates. */
    private float lastY;
    /** -1 while the finger rests near the top edge, 1 near the bottom, 0 elsewhere. */
    private int edge;
    private boolean scrolling;
    private final Runnable autoScroll = this::autoScroll;

    DragReorderRows(Context context, int span) {
        super(context);
        this.span = span;
        setOrientation(VERTICAL);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    boolean isDragging() {
        return dragging >= 0;
    }

    /** Picks up the item whose first view is {@code first}, as its long press fires. */
    boolean pickUp(View first) {
        int at = indexOfChild(first);
        if (listener == null || dragging >= 0 || at < 0 || at % span != 0) return false;
        dragging = at / span;
        lastY = first.getTop() + first.getHeight() / 2f;
        lift(true);
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        // From the pick-up on, the rest of the touch moves the row instead of reaching its views.
        return dragging >= 0 || super.onInterceptTouchEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (dragging < 0) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                lastY = event.getY();
                follow();
                watchEdges();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                drop();
                return true;
            default:
                return true;
        }
    }

    private int items() {
        return getChildCount() / span;
    }

    /**
     * The item under the finger, read from the children's heights in their current order rather
     * than their last layout, so several moves inside one frame don't read stale places.
     */
    private int itemAt(float y) {
        int count = items();
        float bottom = 0;
        for (int item = 0; item < count; item++) {
            for (int part = 0; part < span; part++) bottom += getChildAt(item * span + part).getHeight();
            if (y < bottom) return item;
        }
        return count - 1;
    }

    private void follow() {
        int target = Math.max(0, itemAt(lastY));
        if (target == dragging || items() == 0) return;
        View[] parts = new View[span];
        for (int part = 0; part < span; part++) parts[part] = getChildAt(dragging * span + part);
        for (View part : parts) removeViewInLayout(part);
        for (int part = 0; part < span; part++) addViewInLayout(parts[part], target * span + part, parts[part].getLayoutParams());
        requestLayout();
        invalidate();
        int from = dragging;
        dragging = target;
        listener.moved(from, target);
    }

    private ScrollView scroller() {
        return getParent() instanceof ScrollView ? (ScrollView) getParent() : null;
    }

    private void watchEdges() {
        ScrollView scroll = scroller();
        if (scroll == null) return;
        float zone = 48 * getResources().getDisplayMetrics().density;
        float inView = lastY - scroll.getScrollY();
        edge = inView < zone ? -1 : inView > scroll.getHeight() - zone ? 1 : 0;
        if (edge != 0 && !scrolling) {
            scrolling = true;
            postOnAnimation(autoScroll);
        }
    }

    private void autoScroll() {
        ScrollView scroll = scroller();
        if (dragging < 0 || edge == 0 || scroll == null) {
            scrolling = false;
            return;
        }
        int before = scroll.getScrollY();
        scroll.scrollBy(0, edge * Math.round(8 * getResources().getDisplayMetrics().density));
        int moved = scroll.getScrollY() - before;
        if (moved == 0) {
            scrolling = false;
            return;
        }
        lastY += moved;
        follow();
        postOnAnimation(autoScroll);
    }

    private void lift(boolean up) {
        if (dragging < 0) return;
        for (int part = 0; part < span; part++) {
            View view = getChildAt(dragging * span + part);
            if (view != null) view.setAlpha(up ? 0.6f : 1f);
        }
    }

    private void drop() {
        lift(false);
        dragging = -1;
        edge = 0;
        scrolling = false;
        removeCallbacks(autoScroll);
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
        if (listener != null) listener.dropped();
    }
}
