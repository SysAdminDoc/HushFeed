/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.playback;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewTreeObserver;

import app.morphe.extension.tiktok.settings.Settings;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

public final class VideoCovers {
    private VideoCovers() { }

    // The native cover goes away with the first frame. If playback stalls, keep its fallback.
    private static final long WAIT_MS = 1200;
    private static final WeakHashMap<View, Pending> pending = new WeakHashMap<>();

    /** Called after the full-screen player's own show and hide, never for grid thumbnails. */
    public static void onVisibility(View cover) {
        if (cover == null) return;
        // Repeated VISIBLE callbacks for one slow load share its deadline.
        if (cover.getVisibility() == View.VISIBLE && Settings.DELAY_VIDEO_COVERS.get()
                && pending.containsKey(cover)) {
            if (!pending.get(cover).shown && cover.getAlpha() != 0f) cover.setAlpha(0f);
            return;
        }
        cancel(cover);
        if (cover.getVisibility() != View.VISIBLE || !Settings.DELAY_VIDEO_COVERS.get()
                || cover.getAlpha() == 0f) return;
        Pending show = new Pending(cover);
        pending.put(cover, show);
        cover.addOnAttachStateChangeListener(show);
        cover.setAlpha(0f);
        if (cover.isAttachedToWindow()) show.start(cover);
    }

    private static void cancel(View cover) {
        Pending previous = pending.remove(cover);
        if (previous == null) return;
        cover.removeOnAttachStateChangeListener(previous);
        cover.getViewTreeObserver().removeOnScrollChangedListener(previous);
        cover.removeCallbacks(previous);
        previous.restore(cover);
    }

    private static boolean onScreen(View cover) {
        return cover.isAttachedToWindow() && cover.getGlobalVisibleRect(new Rect());
    }

    /**
     * The next video is bound while its page is still below the screen, so a wait counted from
     * there ran out before the swipe and the cover slid in with the page (#732). The wait starts
     * over when the page comes into view, and never ends out of sight. The landscape player fills
     * a page before the page is in the window at all, so its wait starts once it's attached.
     */
    private static final class Pending implements Runnable, View.OnAttachStateChangeListener,
            ViewTreeObserver.OnScrollChangedListener {
        private final WeakReference<View> reference;
        private final float alpha;
        private boolean shown;

        Pending(View cover) {
            reference = new WeakReference<>(cover);
            alpha = cover.getAlpha();
        }

        void start(View cover) {
            if (!onScreen(cover)) cover.getViewTreeObserver().addOnScrollChangedListener(this);
            if (!cover.postDelayed(this, WAIT_MS)) run();
        }

        @Override public void onViewAttachedToWindow(View view) {
            if (pending.get(view) == this && !shown) start(view);
        }
        @Override public void onViewDetachedFromWindow(View view) {
            if (pending.get(view) == this) cancel(view);
        }

        @Override public void onScrollChanged() {
            View cover = reference.get();
            if (cover == null || pending.get(cover) != this || shown || !onScreen(cover)) return;
            cover.getViewTreeObserver().removeOnScrollChangedListener(this);
            cover.removeCallbacks(this);
            if (!cover.postDelayed(this, WAIT_MS)) run();
        }

        @Override public void run() {
            View cover = reference.get();
            if (cover == null || pending.get(cover) != this || !onScreen(cover)) return;
            shown = true;
            cover.getViewTreeObserver().removeOnScrollChangedListener(this);
            restore(cover);
        }

        void restore(View cover) {
            if (cover.getAlpha() == 0f) cover.setAlpha(alpha);
        }
    }
}
