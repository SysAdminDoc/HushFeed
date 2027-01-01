/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.AbsListView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;

/**
 * The chat message a hold menu is for, drawn sharp over the blurred chat (#866). Glass sheets blurs
 * everything under the menu, and TikTok keeps the held message in its list there, so the message
 * went soft with the rest. This draws that row again on top of the blur, where it is on each frame:
 * TikTok slides it to make room for the menu.
 *
 * <p>Under a menu in a window of its own it goes over the blurred view, in the overlay of that
 * view's parent. A menu that sits in the chat's own window would end up under it there, so it's
 * that menu's background instead, which its panels draw over.
 */
final class GlassHeldRow extends Drawable implements ViewTreeObserver.OnPreDrawListener {
    private final WeakReference<View> row;
    private final WeakReference<View> host;
    /** True as the background of the menu itself, false in the overlay over the blurred view. */
    private final boolean background;
    private final Matrix toHost = new Matrix();
    private final Rect hostInWindow = new Rect();
    private final RectF list = new RectF();
    private Rect at = new Rect();
    private float alpha = -1f;
    @Nullable private ViewTreeObserver watched;

    private GlassHeldRow(View row, View host, boolean background) {
        this.row = new WeakReference<>(row);
        this.host = new WeakReference<>(host);
        this.background = background;
    }

    /** {@code held}'s row over {@code blurred}, or null when it isn't in there or there's nowhere to draw it. */
    @Nullable
    static GlassHeldRow over(@Nullable View held, View blurred) {
        View row = rowOf(held);
        if (row == null || !inside(row, blurred) || !(blurred.getParent() instanceof ViewGroup)) return null;
        ViewGroup host = (ViewGroup) blurred.getParent();
        GlassHeldRow drawn = new GlassHeldRow(row, host, false);
        drawn.setBounds(0, 0, host.getWidth(), host.getHeight());
        host.getOverlay().add(drawn);
        drawn.watch(host);
        return drawn;
    }

    /** {@code held}'s row under {@code menu}'s own panels, or null while the menu has a background of its own. */
    @Nullable
    static GlassHeldRow behind(@Nullable View held, View menu) {
        View row = rowOf(held);
        if (row == null || menu.getBackground() != null || inside(row, menu)) return null;
        GlassHeldRow drawn = new GlassHeldRow(row, menu, true);
        menu.setBackground(drawn);
        drawn.watch(menu);
        return drawn;
    }

    /** The row of the chat's list {@code held} is in, or {@code held} itself outside a list. */
    @Nullable
    static View rowOf(@Nullable View held) {
        View at = held;
        while (at != null && at.getParent() instanceof View) {
            View parent = (View) at.getParent();
            if (isList(parent)) return at;
            at = parent;
        }
        return held;
    }

    private static boolean isList(View view) {
        if (view instanceof AbsListView) return true;
        for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
            if ("androidx.recyclerview.widget.RecyclerView".equals(type.getName())) return true;
        }
        return false;
    }

    static boolean inside(View view, View group) {
        for (Object at = view; at instanceof View; at = ((View) at).getParent()) {
            if (at == group) return true;
        }
        return false;
    }

    /** Takes the row off again, and stops following it. */
    void remove() {
        if (watched != null && watched.isAlive()) watched.removeOnPreDrawListener(this);
        watched = null;
        View host = this.host.get();
        if (host == null) return;
        if (!background) ((ViewGroup) host).getOverlay().remove(this);
        else if (host.getBackground() == this) host.setBackground(null);
    }

    private void watch(View host) {
        watched = host.getViewTreeObserver();
        watched.addOnPreDrawListener(this);
    }

    /** Before each frame: asks for a new drawing only when the row moved, faded or changed. */
    @Override
    public boolean onPreDraw() {
        View row = this.row.get(), host = this.host.get();
        if (row == null || host == null) return true;
        if (!background && (getBounds().width() != host.getWidth() || getBounds().height() != host.getHeight())) {
            setBounds(0, 0, host.getWidth(), host.getHeight());
        }
        Rect now = GlassVideoBlur.boundsInWindow(row);
        float shown = row.isShown() ? row.getAlpha() : 0f;
        if (now.equals(at) && shown == alpha && !row.isDirty()) return true;
        at = now;
        alpha = shown;
        invalidateSelf();
        return true;
    }

    @Override
    public void draw(Canvas canvas) {
        View row = this.row.get(), host = this.host.get();
        if (row == null || host == null || !row.isShown() || row.getAlpha() <= 0f || getBounds().isEmpty()) return;
        if (!GlassVideoBlur.windowToPill(host, getBounds(), toHost, hostInWindow)) return;
        int saved = canvas.save();
        try {
            // The list cuts its rows off under the chat's bars, so the row over it is cut there too.
            if (row.getParent() instanceof View && isList((View) row.getParent())) {
                list.set(GlassVideoBlur.boundsInWindow((View) row.getParent()));
                toHost.mapRect(list);
                canvas.clipRect(list);
            }
            GlassVideoBlur.drawViewsOnce(canvas, Collections.singletonList(row), toHost);
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
