/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Looks at the main feed's bottom bar before each frame and gives it the floating or glass look if
 * it's on screen without it. The layout pass does that too, but only when TikTok lays something out.
 */
final class BarLookGuard {
    /** How long after a window comes to the front its bar is noted for the diagnostic report. */
    private static final long NOTE_AFTER_MS = 2_000;
    private static final long SEARCH_EVERY_MS = 200;

    private static final ViewTreeObserver.OnPreDrawListener FRAME = () -> {
        check();
        return true;
    };
    private static WeakReference<Activity> window = new WeakReference<>(null);
    private static WeakReference<ViewTreeObserver> watched = new WeakReference<>(null);
    private static WeakReference<View> bar = new WeakReference<>(null);
    private static String noted = "";
    private static long searched;

    private BarLookGuard() {
    }

    /** Follows {@code activity}'s window, letting go of the one before. */
    static void follow(Activity activity) {
        View root = activity.findViewById(android.R.id.content);
        if (root == null) return;
        ViewTreeObserver observer = root.getViewTreeObserver();
        if (window.get() == activity && watched.get() == observer) return;
        ViewTreeObserver before = watched.get();
        if (before != null && before.isAlive()) before.removeOnPreDrawListener(FRAME);
        // An observer from before the window was attached hands its listeners to the window's.
        observer.removeOnPreDrawListener(FRAME);
        observer.addOnPreDrawListener(FRAME);
        window = new WeakReference<>(activity);
        watched = new WeakReference<>(observer);
        bar = new WeakReference<>(null);
        searched = -SEARCH_EVERY_MS;
    }

    /** Notes the bar once {@code activity} has had time to draw it. */
    static void noteSoon(Activity activity) {
        View root = activity.findViewById(android.R.id.content);
        if (root == null) return;
        root.postDelayed(() -> {
            View now = window.get() == activity ? find(activity) : null;
            if (now != null) note("settled", now, now.getBackground());
        }, NOTE_AFTER_MS);
    }

    private static void check() {
        Activity activity = window.get();
        if (activity == null) return;
        boolean clear = Settings.SEE_THROUGH_BOTTOM_BAR.get();
        boolean floating = clear && Settings.FLOATING_BOTTOM_BAR.get();
        boolean glass = floating && Settings.LIQUID_GLASS_BOTTOM_BAR.get();
        View now = find(activity);
        if (now == null) return;
        // Another look was picked and nothing has laid the bar out since.
        boolean old = now.getBackground() instanceof SeeThroughBottomBar.FloatingBackground
                && (!floating || glass != now.getBackground() instanceof SeeThroughBottomBar.GlassBackground);
        if (!floating && !old) {
            if (now.getBackground() instanceof SeeThroughBottomBar.LensCarrier && SeeThroughBottomBar.lensSwells(true)) {
                SeeThroughBottomBar.letPillRise(now, true);
            }
            return;
        }
        if (!old && now.getBackground() instanceof SeeThroughBottomBar.FloatingBackground) {
            // TikTok can turn a box's clipping back on with nothing laid out, which cuts the pill's top.
            SeeThroughBottomBar.letPillRise(now, true);
            return;
        }
        // Clear display puts the bar away and gives it TikTok's background back.
        if (!now.isShown() || VideoOverlayHider.hidesHere(now)) return;
        Drawable was = now.getBackground();
        try {
            if (!old && SeeThroughBottomBar.putPillBack(now)) return;
            SeeThroughBottomBar.setBackgroundClear(now, clear, floating, glass, Settings.GLASS_TAB_LENS.get(),
                    glass && Settings.GLASS_VIDEO_BLUR.get());
            note(old ? "had an old look" : "was missing its look", now, was);
        } catch (Throwable problem) {
            Logger.printException(() -> "Could not dress the bottom bar", problem);
        }
    }

    private static View find(Activity activity) {
        View held = bar.get();
        if (held != null && held.isAttachedToWindow()) return held;
        // A window without the bar isn't searched again on every frame.
        long time = SystemClock.uptimeMillis();
        if (held == null && time - searched < SEARCH_EVERY_MS) return null;
        View root = activity.findViewById(android.R.id.content);
        View found = root == null ? null : VideoOverlayHider.bottomBar(activity, root);
        if (found == null) searched = time;
        bar = new WeakReference<>(found);
        return found;
    }

    /** Logged only when it differs from the last one, with nothing in it but the bar's own state. */
    private static void note(String when, View now, Drawable background) {
        StringBuilder text = new StringBuilder("Bottom bar ").append(when).append(": see-through ")
                .append(Settings.SEE_THROUGH_BOTTOM_BAR.get()).append(", floating ").append(Settings.FLOATING_BOTTOM_BAR.get())
                .append(", glass ").append(Settings.LIQUID_GLASS_BOTTOM_BAR.get())
                .append(", height ").append(Settings.BOTTOM_BAR_HEIGHT.get())
                .append(", background ").append(name(background))
                .append(", ").append(now.getWidth()).append('x').append(now.getHeight())
                .append(" at ").append(now.getTop()).append(", shown ").append(now.isShown())
                .append(", alpha ").append(now.getAlpha()).append(", in");
        ViewParent parent = now.getParent();
        for (int i = 0; i < 4 && parent instanceof View; i++, parent = parent.getParent()) {
            text.append(' ').append(name(parent)).append(' ').append(((View) parent).getHeight());
        }
        if (background instanceof SeeThroughBottomBar.FloatingBackground) {
            text.append(", pill ").append(((SeeThroughBottomBar.FloatingBackground) background).pillRect.toShortString());
        }
        String line = text.toString();
        if (line.equals(noted)) return;
        noted = line;
        Logger.printInfo(() -> line);
    }

    private static String name(Object thing) {
        return thing == null ? "none" : thing.getClass().getSimpleName();
    }
}
