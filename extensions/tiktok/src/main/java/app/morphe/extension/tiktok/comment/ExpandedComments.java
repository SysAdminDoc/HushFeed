/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Remember expanded comments (#558): the comment sheet opens the way its expand button last left
 * it.
 *
 * <p>TikTok's expand chevron ({@code comment_panel_full_page} at 1, or Always show the expand
 * button) stretches the sheet to the window's height and back, and every video's sheet starts at
 * TikTok's own height again ({@code DefaultCommentPageContainerFragment} builds the button's click
 * anew for each video and clears its expanded flag). With the switch on, the click's own write of
 * that flag is kept ({@link #leftExpanded}), and when the container hands a new click to the
 * button while the last one left the comments expanded ({@link #bindExpandButton}), the button is
 * tapped once the sheet has settled at its own height. TikTok's click measures the sheet the
 * first time it runs and goes back to that height on the next tap, so the tap waits for layouts
 * to stop changing the sheet's height rather than firing on its first one. A sheet drawn at one
 * height for {@link #STEADY_FRAMES} frames in a row counts as settled too, and that tap stretches
 * the sheet with no animation ({@link #stretchDuration}), so the comments don't show at TikTok's
 * height and then grow.
 *
 * <p>Off or paused, nothing is kept and nothing is tapped. A sheet that already fills most of the
 * window (Open the comments at full height, or one TikTok left stretched) is left alone, and so is
 * a hidden button, or a sheet the reader expanded or collapsed before the wait ran out.
 */
public final class ExpandedComments {
    static final String FAMILY = "remember expanded comments";
    /** How long the sheet's height has to stay put before the button is tapped. */
    static final long SETTLE_MS = 250;
    /**
     * Frames drawn in a row at one height that also count as settled, so a sheet the window keeps
     * drawing (TikTok slides it up) is tapped a few frames in instead of after the wait.
     */
    static final int STEADY_FRAMES = 6;
    /**
     * The share of the screen a sheet fills when it counts as stretched already. TikTok's own
     * sheet takes 68 to 73 percent, the expand button the window less 8dp.
     */
    static final float STRETCHED = 0.9f;
    private static final WeakHashMap<ViewGroup, Reopen> PENDING = new WeakHashMap<>();
    /** Moves on with every tap on the button, so a wait set up before it stands down. */
    private static int taps;
    /** True only while the button is tapped for the reader. */
    private static boolean reopening;

    private ExpandedComments() {
    }

    /** Injection point, just after the expand click writes the container's flag. Never throws. */
    @SuppressWarnings("unused")
    public static void leftExpanded(boolean expanded) {
        try {
            taps++;
            if (!Settings.REMEMBER_COMMENTS_EXPANDED.get()) return;
            if (Settings.COMMENTS_LEFT_EXPANDED.get() != expanded) Settings.COMMENTS_LEFT_EXPANDED.save(expanded);
        } catch (Throwable failure) {
            Logger.printException(() -> "leftExpanded failure", failure);
        }
    }

    /**
     * Injection point, just after the container gives the expand button its click, with the sheet
     * that click grows. Never throws.
     */
    @SuppressWarnings("unused")
    public static void bindExpandButton(View button, ViewGroup sheet) {
        try {
            if (button == null || sheet == null) return;
            Reopen previous = PENDING.remove(sheet);
            if (previous != null) previous.stop();
            if (!Settings.REMEMBER_COMMENTS_EXPANDED.get() || !Settings.COMMENTS_LEFT_EXPANDED.get()
                    || Settings.HIDE_COMMENT_EXPAND_BUTTON.get()) return;
            Reopen reopen = new Reopen(button, sheet, taps);
            PENDING.put(sheet, reopen);
            reopen.watch();
        } catch (Throwable failure) {
            Logger.printException(() -> "bindExpandButton failure", failure);
        }
    }

    /**
     * Injection point, on the length of the expand click's stretch animation (200 ms on 48.0.4).
     * A tap made for the reader takes none, so the comments open at full height in one step
     * instead of showing at TikTok's height and then growing. The reader's own taps keep
     * TikTok's animation. Never throws.
     */
    @SuppressWarnings("unused")
    public static long stretchDuration(long duration) {
        return reopening ? 0L : duration;
    }

    /** Whether a sheet this tall already fills most of a screen that tall. */
    static boolean stretched(int sheet, int screen) {
        return screen > 0 && sheet >= screen * STRETCHED;
    }

    /** One sheet waiting to settle before its button is tapped. */
    private static final class Reopen implements Runnable, ViewTreeObserver.OnGlobalLayoutListener,
            ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        final WeakReference<View> button;
        final WeakReference<ViewGroup> sheet;
        final int tapsAtStart;
        ViewTreeObserver observer;
        int height = -1;
        /** Frames drawn in a row since the sheet was last laid out at a new height. */
        int frames;
        boolean stopped;

        Reopen(View button, ViewGroup sheet, int tapsAtStart) {
            this.button = new WeakReference<>(button);
            this.sheet = new WeakReference<>(sheet);
            this.tapsAtStart = tapsAtStart;
        }

        void watch() {
            ViewGroup view = sheet.get();
            if (view == null) return;
            view.addOnAttachStateChangeListener(this);
            if (view.isAttachedToWindow()) observe(view);
        }

        private void observe(ViewGroup view) {
            if (observer != null && observer.isAlive()) return;
            observer = view.getViewTreeObserver();
            observer.addOnGlobalLayoutListener(this);
            observer.addOnPreDrawListener(this);
            onGlobalLayout();
        }

        @Override public void onGlobalLayout() {
            ViewGroup view = sheet.get();
            if (stopped || view == null || view.getHeight() <= 0 || view.getHeight() == height) return;
            // Each new height starts the wait again, so an opening animation runs out first.
            height = view.getHeight();
            frames = 0;
            view.removeCallbacks(this);
            view.postDelayed(this, SETTLE_MS);
        }

        @Override public boolean onPreDraw() {
            ViewGroup view = sheet.get();
            if (stopped || view == null || height <= 0 || view.getHeight() != height) return true;
            // Drawn at one height frame after frame, the sheet has stopped growing: the tap goes
            // out now rather than when the wait runs out (#558).
            if (++frames == STEADY_FRAMES) {
                view.removeCallbacks(this);
                view.post(this);
            }
            return true;
        }

        @Override public void run() {
            ViewGroup view = sheet.get();
            View chevron = button.get();
            try {
                if (stopped || view == null || chevron == null) return;
                if (taps != tapsAtStart) {
                    // The reader tapped the button first, and that tap stands.
                    stop();
                    return;
                }
                if (view.getHeight() != height) {
                    height = -1;
                    onGlobalLayout();
                    return;
                }
                stop();
                if (!Settings.REMEMBER_COMMENTS_EXPANDED.get() || !Settings.COMMENTS_LEFT_EXPANDED.get()
                        || Settings.HIDE_COMMENT_EXPAND_BUTTON.get()) return;
                // The display rather than the sheet's own window, which may be no taller than the sheet.
                int screen = view.getResources().getDisplayMetrics().heightPixels;
                if (!chevron.isShown() || stretched(view.getHeight(), screen)) return;
                HookStatus.bound(FAMILY, "comments opened expanded");
                reopening = true;
                try {
                    chevron.performClick();
                } finally {
                    reopening = false;
                }
            } catch (Throwable failure) {
                stop();
                Logger.printException(() -> "Could not open the comments expanded", failure);
            }
        }

        private void unobserve() {
            if (observer != null && observer.isAlive()) {
                observer.removeOnGlobalLayoutListener(this);
                observer.removeOnPreDrawListener(this);
            }
            observer = null;
        }

        void stop() {
            stopped = true;
            ViewGroup view = sheet.get();
            unobserve();
            if (view != null) {
                view.removeCallbacks(this);
                view.removeOnAttachStateChangeListener(this);
                if (PENDING.get(view) == this) PENDING.remove(view);
            }
        }

        @Override public void onViewAttachedToWindow(View view) {
            if (!stopped && view instanceof ViewGroup) observe((ViewGroup) view);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            unobserve();
            view.removeCallbacks(this);
            height = -1;
            frames = 0;
        }
    }
}
