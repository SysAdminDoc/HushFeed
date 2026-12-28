/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.graphics.Insets;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.HushfeedPause;

/**
 * The strip along the bottom of the screen that belongs to the system's own gestures: the
 * handle's swipe up and, held, Circle to Search. Where the video reaches under it (See-through
 * bottom bar, a hidden bar, Clear display), a hold on the handle reached TikTok as well, and the
 * video's menu or the hold speed came up before Circle to Search could (#819). A press that lands
 * in the strip is left to the system: no hold speed, no menu and no long-press action of
 * Hushfeed's own.
 *
 * <p>Each press is noted as it lands, by the feed's hold check and the pager it sits in, since the
 * long press that follows doesn't always say where it started.
 */
public final class GestureStrip {
    static final String FAMILY = "gesture strip";

    /** Uptime the last press landed in the strip, -1 when the last press landed anywhere else. */
    private static long pressedAt = -1;

    /** The strip's height in pixels for tests, which have no window to ask. -1 asks the window. */
    static int heightForTests = -1;

    private GestureStrip() {
    }

    /** A press landing on {@code view}'s screen. Every press is noted, so one elsewhere ends the last. */
    static void notePress(View view, MotionEvent press) {
        if (view == null || press == null) return;
        boolean inStrip = holds(view, press);
        pressedAt = inStrip ? SystemClock.uptimeMillis() : -1;
        if (inStrip) {
            HookStatus.bound(FAMILY, "press left to the system");
            Logger.printDebug(() -> "Gesture strip: a press at y " + press.getRawY()
                    + " is on the system's gesture strip, so it starts no hold or menu");
        }
    }

    /** Whether the press now down, or just let go, landed on the system's gesture strip. */
    static boolean pressed() {
        if (pressedAt < 0 || HushfeedPause.isPaused()) return false;
        return SystemClock.uptimeMillis() < pressedAt + ViewConfiguration.getLongPressTimeout() + RailHold.GRACE_MS;
    }

    /** Whether {@code press}, on {@code view}'s window, landed on the strip along its bottom. */
    static boolean holds(View view, MotionEvent press) {
        int strip = height(view);
        if (strip <= 0) return false;
        View root = view.getRootView();
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        return press.getRawY() >= at[1] + root.getHeight() - strip;
    }

    /**
     * The strip's height: the larger of the system's gesture area and the part of it no app can
     * take back. Before Android 10 there are no gesture insets, and nothing to leave.
     */
    @SuppressWarnings("deprecation")
    private static int height(View view) {
        if (heightForTests >= 0) return heightForTests;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0;
        WindowInsets insets = view.getRootWindowInsets();
        if (insets == null) return 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets gestures = insets.getInsets(
                    WindowInsets.Type.systemGestures() | WindowInsets.Type.mandatorySystemGestures());
            return gestures.bottom;
        }
        return Math.max(insets.getSystemGestureInsets().bottom, insets.getMandatorySystemGestureInsets().bottom);
    }

    static void resetForTests() {
        pressedAt = -1;
        heightForTests = -1;
    }
}
