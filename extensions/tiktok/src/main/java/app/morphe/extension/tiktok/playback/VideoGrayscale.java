/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.playback;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.view.TextureView;
import android.view.View;
import android.view.ViewTreeObserver;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * The texture chosen by TikTok's own player factory draws the decoded frames with this paint.
 * Captions, controls and the rest of the window are separate. No frame reads or copies.
 */
public final class VideoGrayscale {
    private static final String FAMILY = "Grayscale videos";
    private static final WeakHashMap<TextureView, Hold> HELD = new WeakHashMap<>();
    private static Paint paint;
    private static boolean described;

    private VideoGrayscale() {}

    static boolean enabled() {
        return SettingsStatus.videoGrayscaleEnabled && Settings.GRAYSCALE_VIDEOS.get();
    }

    /** Called just after the player installs its own SurfaceTextureListener. Never replace that listener. */
    public static void bind(TextureView view) {
        if (view == null) return;
        try {
            if (!Utils.isCurrentlyOnMainThread()) {
                if (enabled()) Utils.runOnMainThread(() -> bind(view));
                return;
            }
            Hold hold = HELD.get(view);
            if (!enabled()) {
                if (hold != null) hold.release(view);
                return;
            }
            if (hold != null) return;
            if (paint == null) {
                ColorMatrix mono = new ColorMatrix();
                mono.setSaturation(0);
                paint = new Paint();
                paint.setColorFilter(new ColorMatrixColorFilter(mono));
            }
            hold = new Hold(view);
            HELD.put(view, hold);
            view.addOnAttachStateChangeListener(hold);
            if (view.isAttachedToWindow()) hold.onViewAttachedToWindow(view);
            else hold.apply(view);
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "player texture", failure);
        }
    }

    private static final class Hold implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        final WeakReference<TextureView> target;
        boolean applied;

        Hold(TextureView view) {
            target = new WeakReference<>(view);
        }

        void apply(TextureView view) {
            if (applied) return;
            view.setLayerPaint(paint);
            applied = true;
        }

        @Override public void onViewAttachedToWindow(View view) {
            if (!enabled()) {
                release(view);
                return;
            }
            apply((TextureView) view);
            view.getViewTreeObserver().addOnPreDrawListener(this);
            if (!described) {
                described = true;
                String layer = view.getClass().getName();
                HookStatus.bound(FAMILY, layer);
                Logger.printInfo(() -> "Grayscale video on player texture " + layer);
            }
        }

        @Override public void onViewDetachedFromWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
            if (applied) {
                view.setLayerPaint(null);
                applied = false;
            }
        }

        void release(View view) {
            onViewDetachedFromWindow(view);
            view.removeOnAttachStateChangeListener(this);
            HELD.remove(view);
        }

        @Override public boolean onPreDraw() {
            // No layer work while playing. Restore immediately on Pause, even before a restart.
            if (!enabled()) {
                TextureView view = target.get();
                if (view != null) release(view);
            }
            return true;
        }
    }
}
