/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.settings.Settings;

/**
 * Fading blur at the top and bottom (#881): the video is blurred under the status bar, the top tabs
 * and the bottom bar, and the blur melts into the clear picture instead of ending at a line.
 *
 * <p>TikTok keeps a video's caption, buttons and music line in one layer over the picture, as large
 * as the cell. The blur is that layer's background, so it lies over the picture and under every
 * word and button. It fades out as its video leaves on a swipe and comes back in with the next one
 * once that has been read. Clear display takes the bars away, so the blur goes with them. The layer
 * is lifted clear of a see-through bar and the blur would rise with it, so it reaches past the
 * layer to the cell's own end.
 *
 * <p>{@link GlassVideoBlur} reads and blurs the video, one small strip for both ends. A photo post
 * has no video to read and keeps its picture.
 */
final class FadingBlur {
    /** The most the blur takes to fade out, in dp. It takes the bar's own height up to this. */
    static final float FADE_DP = 64f;
    /** The least it takes, for a bar that's low or not there, in dp. */
    static final float LEAST_FADE_DP = 32f;
    /** How long the blur takes to come in over a video that was just read. */
    static final long COME_IN_MS = 180;
    /** The share of its height a video has moved by when its blur is gone. */
    static final float GONE_BY = 0.15f;

    /** The layers that have the blur, with it. */
    private static final Map<View, Strips> HELD = new WeakHashMap<>();
    /** The frame pass's copy of {@link #HELD}, kept so a frame allocates nothing. */
    private static final List<View> FRAME = new ArrayList<>();

    private FadingBlur() {
    }

    /** True while the switch is on, Hushfeed isn't paused and the phone can draw it. */
    static boolean wanted() {
        return GlassVideoBlur.supported() && Settings.FADING_BLUR.get();
    }

    static boolean holdsAny() {
        return !HELD.isEmpty();
    }

    /**
     * One layout pass: {@code layers} get the blur, whole down to {@code top} and from {@code bottom}
     * in the window while their video is at rest, and any other layer gives it back. A bar that
     * isn't there gives 0 for the top or a {@code bottom} at the window's end. {@code barHeight} is
     * the bottom bar's. A layer TikTok gave a background of its own keeps that.
     */
    static void apply(List<View> layers, int cellId, int top, int bottom, int barHeight) {
        for (View held : new ArrayList<>(HELD.keySet())) {
            if (held != null && !layers.contains(held)) takeOff(held);
        }
        for (View layer : layers) {
            Strips strips = HELD.get(layer);
            if (strips == null || layer.getBackground() != strips) {
                if (strips != null) takeOff(layer);
                if (layer.getBackground() != null) continue;
                strips = new Strips(layer);
                HELD.put(layer, strips);
                layer.setBackground(strips);
            }
            strips.cell = new WeakReference<>(VideoOverlayHider.cellOf(layer, cellId));
            strips.place(layer, top, bottom, barHeight);
        }
        frame();
    }

    /** Takes the blur off every layer. */
    static void clear() {
        if (!HELD.isEmpty()) apply(Collections.emptyList(), 0, 0, 0, 0);
    }

    private static void takeOff(View layer) {
        Strips strips = HELD.remove(layer);
        if (strips == null) return;
        strips.blur.release();
        strips.cutAgain();
        if (layer.getBackground() == strips) layer.setBackground(null);
    }

    /**
     * The pre-draw pass: each blur fades as its video moves off its place, and one whose video came
     * back on screen starts reading again, since nothing draws that layer anew for it.
     */
    static void frame() {
        if (HELD.isEmpty()) return;
        FRAME.addAll(HELD.keySet());
        for (View layer : FRAME) {
            Strips strips = layer == null ? null : HELD.get(layer);
            if (strips == null || !layer.isAttachedToWindow()) continue;
            strips.follow(layer);
            strips.blur.resume(layer);
        }
        FRAME.clear();
    }

    /**
     * Where the blur is whole and where it's gone, in a layer {@code height} tall whose top is
     * {@code layerTop} down the window ({@link GlassVideoBlur#fadeAt}), or null when the two ends
     * would meet.
     */
    static int[] stops(int layerTop, int height, int top, int bottom, int barHeight, float density) {
        int most = Math.round(FADE_DP * density), least = Math.round(LEAST_FADE_DP * density);
        int topWhole = Math.max(0, top - layerTop);
        int topGone = top <= 0 ? topWhole : topWhole + Math.max(least, Math.min(most, top));
        int bottomWhole = Math.min(height, bottom - layerTop);
        int bottomGone = barHeight <= 0 ? bottomWhole
                : bottomWhole - Math.max(least, Math.min(most, barHeight));
        return topGone < bottomGone ? new int[]{topWhole, topGone, bottomGone, bottomWhole} : null;
    }

    /** The blur behind one video's caption and buttons. */
    static final class Strips extends Drawable {
        final GlassVideoBlur blur;
        private final float density;
        private final int[] spot = new int[2];
        private WeakReference<View> cell = new WeakReference<>(null);
        /** The layer's parent while it lets the blur out under the layer, or null. */
        private WeakReference<ViewGroup> opened;
        /** How far the blur goes on under the layer, in px. */
        private int past;
        /** How much of the blur the video's place leaves, from 0 to 1. */
        private float near = 1f;
        /** When the blur got its picture, or 0 while it has none. */
        private long cameAt;

        Strips(View layer) {
            density = layer.getResources().getDisplayMetrics().density;
            blur = new GlassVideoBlur(density, this, Settings.FADING_BLUR, false).fading();
        }

        /** How far the video is from where it rests, in px. */
        private float away() {
            View video = cell.get();
            if (video == null || !(video.getParent() instanceof View pager)) return 0f;
            return video.getTop() + video.getTranslationY() - pager.getScrollY() - pager.getPaddingTop();
        }

        void place(View layer, int top, int bottom, int barHeight) {
            if (layer.getHeight() == 0) return;
            reach(layer);
            layer.getLocationInWindow(spot);
            int rests = Math.round(spot[1] - away());
            if (blur.fadeAt(stops(rests, getBounds().height(), top, bottom, barHeight, density))) invalidateSelf();
        }

        /** Takes the blur down to where the layer's parent ends, however far the layer is lifted. */
        private void reach(View layer) {
            ViewGroup parent = layer.getParent() instanceof ViewGroup group ? group : null;
            past = parent == null ? 0 : Math.max(0, parent.getHeight() - Math.round(layer.getBottom() + layer.getTranslationY()));
            setBounds(0, 0, layer.getWidth(), layer.getHeight());
            if (opened != null && (past == 0 || opened.get() != parent)) cutAgain();
            if (past > 0 && parent.getClipChildren()) {
                parent.setClipChildren(false);
                opened = new WeakReference<>(parent);
            }
        }

        /** Has the layer's parent cut its children to their own size again. */
        void cutAgain() {
            ViewGroup parent = opened == null ? null : opened.get();
            if (parent != null) parent.setClipChildren(true);
            opened = null;
        }

        /** The view gives its own size here, on each change of it. */
        @Override
        public void setBounds(int left, int top, int right, int bottom) {
            super.setBounds(left, top, right, bottom + past);
        }

        void follow(View layer) {
            int height = layer.getHeight();
            float moved = height == 0 ? 0f : Math.abs(away()) / (height * GONE_BY);
            float now = Math.max(0f, 1f - moved);
            if (now == near) return;
            near = now;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            if (!(getCallback() instanceof View layer)) return;
            long now = SystemClock.uptimeMillis();
            if (!blur.hasFrame()) cameAt = 0;
            else if (cameAt == 0) cameAt = now;
            float in = cameAt == 0 ? 0f : Math.min(1f, (now - cameAt) / (float) COME_IN_MS);
            blur.strength(near * in);
            blur.drawBehind(canvas, layer, getBounds(), 0f);
            if (cameAt != 0 && in < 1f) layer.postInvalidateOnAnimation();
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
