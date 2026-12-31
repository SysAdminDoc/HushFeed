/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seekbar;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ProgressBar;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;

/**
 * Show the time over the progress bar on TikTok Lite (#860): the time played and the video's
 * length, just above the right end of Lite's thin bar.
 *
 * <p>Lite's thin bar sits alone in a strip a few dp tall, so a label beside it would have no room
 * and a child added to that strip would change its layout. The time is drawn instead on the
 * overlay of the nearest view around the bar tall enough to hold it, which lays nothing out and
 * takes no touches. The bar's own progress and length give the readout, read before each frame,
 * so the time always agrees with the bar, follows a recycled cell to its next video, and is gone
 * whenever the bar isn't on screen or the switch is off.
 *
 * <p>The cell's progress callback hands the bar over each time it moves it ({@link #onProgress});
 * the first time puts the label on. The label watches frames only while its view is in a window,
 * so a closed feed takes it with it.
 */
@SuppressWarnings("unused")
public final class LiteSeekbarTime {
    static final float TEXT_SP = 12f;
    /** How far the time sits above the bar and in from its right end. */
    static final float GAP_DP = 4f;
    static final float EDGE_DP = 8f;
    private static final int TEXT_COLOR = 0xF2FFFFFF;
    private static final int SHADOW_COLOR = 0x99000000;

    /** Each bar's label. The label is held by its view's overlay, so this map holds neither. */
    private static final Map<ProgressBar, WeakReference<Label>> LABELS = new WeakHashMap<>();

    private LiteSeekbarTime() {
    }

    /** Right after Lite's cell moves its thin bar. */
    public static void onProgress(ProgressBar bar) {
        if (bar == null) return;
        try {
            if (!SeekbarTime.isEnabled() || labelOf(bar) != null) return;
            ViewGroup host = hostOf(bar);
            if (host == null) return;
            LABELS.put(bar, new WeakReference<>(new Label(bar, host)));
        } catch (Throwable ex) {
            Logger.printException(() -> "Seekbar time: could not put the time on a TikTok Lite bar", ex);
        }
    }

    /** The label on [bar], or null. */
    static Label labelOf(ProgressBar bar) {
        WeakReference<Label> held = LABELS.get(bar);
        return held == null ? null : held.get();
    }

    /** The nearest view around [bar] tall enough for the time above it, or null before layout. */
    static ViewGroup hostOf(ProgressBar bar) {
        DisplayMetrics metrics = bar.getResources().getDisplayMetrics();
        float room = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SP, metrics) * 2f
                + TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, GAP_DP, metrics);
        ViewParent parent = bar.getParent();
        while (parent instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) parent;
            if (group.getHeight() >= bar.getHeight() + room) return group;
            parent = group.getParent();
        }
        return null;
    }

    /** The time, drawn on [host]'s overlay over the right end of [bar]. */
    static final class Label extends Drawable
            implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        private final ProgressBar bar;
        private final ViewGroup host;
        private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        private final Rect spot = new Rect();
        private final Rect at = new Rect();
        private final float gap;
        private final float edge;
        private ViewTreeObserver observer;
        private String text = "";
        private int drawnProgress = -1;
        private int drawnMax = -1;
        private boolean shown;

        Label(ProgressBar bar, ViewGroup host) {
            this.bar = bar;
            this.host = host;
            DisplayMetrics metrics = bar.getResources().getDisplayMetrics();
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SP, metrics));
            paint.setColor(TEXT_COLOR);
            paint.setShadowLayer(2f * metrics.density, 0f, 0.5f * metrics.density, SHADOW_COLOR);
            // Every digit the same width, so the time doesn't shuffle sideways as it counts.
            paint.setFontFeatureSettings("tnum");
            paint.setTextAlign(Paint.Align.RIGHT);
            gap = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, GAP_DP, metrics);
            edge = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, EDGE_DP, metrics);
            host.getOverlay().add(this);
            host.addOnAttachStateChangeListener(this);
            if (host.isAttachedToWindow()) onViewAttachedToWindow(host);
            onPreDraw();
        }

        /** Whether the time is showing right now. */
        boolean isShown() {
            return shown;
        }

        String text() {
            return text;
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            if (observer != null) return;
            observer = host.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = null;
        }

        @Override
        public boolean onPreDraw() {
            try {
                if (!SeekbarTime.isEnabled()) {
                    remove();
                    return true;
                }
                int max = bar.getMax();
                boolean show = max > 0 && bar.isShown() && isInside();
                if (show) place(bar.getProgress(), max);
                if (show != shown) {
                    shown = show;
                    invalidateSelf();
                }
            } catch (RuntimeException failure) {
                shown = false;
                Logger.printException(() -> "Seekbar time: could not follow a TikTok Lite bar", failure);
            }
            return true;
        }

        private boolean isInside() {
            for (ViewParent parent = bar.getParent(); parent instanceof View; parent = parent.getParent()) {
                if (parent == host) return true;
            }
            return false;
        }

        private void place(int progress, int max) {
            if (progress != drawnProgress || max != drawnMax) {
                drawnProgress = progress;
                drawnMax = max;
                text = SeekbarTime.readout(progress * 100f / max, max);
                invalidateSelf();
            }
            at.set(0, 0, bar.getWidth(), bar.getHeight());
            host.offsetDescendantRectToMyCoords(bar, at);
            Paint.FontMetricsInt metrics = paint.getFontMetricsInt();
            int bottom = Math.round(at.top - gap);
            int top = bottom - (metrics.descent - metrics.ascent);
            int right = Math.round(at.right - edge);
            int left = Math.max(at.left, right - Math.round(paint.measureText(text)));
            if (spot.left != left || spot.top != top || spot.right != right || spot.bottom != bottom) {
                spot.set(left, top, right, bottom);
                setBounds(spot);
            }
        }

        /** Takes the time off for good; the next move of the bar with the switch on puts a new one on. */
        void remove() {
            onViewDetachedFromWindow(host);
            host.removeOnAttachStateChangeListener(this);
            host.getOverlay().remove(this);
            LABELS.remove(bar);
            shown = false;
        }

        @Override
        public void draw(Canvas canvas) {
            if (!shown || text.isEmpty()) return;
            Rect bounds = getBounds();
            canvas.drawText(text, bounds.right, bounds.bottom - paint.getFontMetricsInt().descent, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
