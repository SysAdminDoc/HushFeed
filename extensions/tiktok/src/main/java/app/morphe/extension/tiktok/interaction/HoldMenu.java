/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.shared.settings.preference.LogBufferManager;

/**
 * Keeps a held video's menu to one (#782, #330). TikTok sends a hold out as an event, and every
 * listener that hears it opens the menu. The home page's listener is made again each time the
 * page's view is, and only the newest is taken off when the page goes, so one hold could open two
 * menus on top of each other. The mask over a video's caption also times a long press of its own
 * beside the video's, and can send a second event for the same press.
 *
 * <p>Asked as a menu is about to show, so a press never ends with none: the second is turned down
 * only while the first is up on the same screen.
 *
 * <p>Two menus were still seen now and then after that (#782). A moment after each menu shows,
 * the dialogs up over its screen are noted for the diagnostic report, so the next report names
 * whatever opened the other one.
 */
public final class HoldMenu {
    static final String FAMILY = "hold menu";
    /** How long after a menu shows the screen is looked at: past the sheet's slide-in. */
    static final int LOOK_MS = 400;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<Dialog> open = new WeakReference<>(null);
    private static long lastShownAt = -1;
    /** Stands in for the process's window roots in tests. */
    static List<View> windowRootsForTests;

    private HoldMenu() {
    }

    /**
     * The start of the menu's own show(). True leaves this one closed. A hold on the system's
     * gesture strip opens none, whichever of TikTok's long presses sent it (#819).
     */
    public static boolean alreadyOpen(Dialog menu) {
        HookStatus.bound(FAMILY, "show");
        if (GestureStrip.pressed()) {
            HookStatus.bound(FAMILY, "menu left closed for the system's gesture");
            return true;
        }
        Dialog first = open.get();
        if (first != null && first != menu && first.isShowing() && !HushfeedPause.isPaused()
                && activityOf(first.getContext()) == activityOf(menu.getContext())) {
            HookStatus.bound(FAMILY, "second menu skipped");
            Logger.printInfo(() -> "Hold menu: a second menu for the same hold is left closed");
            Report.INSTANCE.add("a second " + menu.getClass().getName() + " left closed");
            return true;
        }
        open = new WeakReference<>(menu);
        noteShown(menu);
        return false;
    }

    /** Notes the menu, and a moment later which dialogs are up over its screen. */
    private static void noteShown(Dialog menu) {
        long now = SystemClock.uptimeMillis();
        String gap = lastShownAt < 0 ? "first" : (now - lastShownAt) + " ms after the last";
        lastShownAt = now;
        String name = menu.getClass().getName();
        WeakReference<Dialog> shown = new WeakReference<>(menu);
        MAIN.postDelayed(() -> {
            try {
                Dialog held = shown.get();
                List<String> up = held == null ? new ArrayList<>() : dialogsOver(activityOf(held.getContext()));
                Report.INSTANCE.add(name + " shown (" + gap + "), dialogs up " + LOOK_MS + " ms later: " + up);
                if (up.size() > 1) {
                    HookStatus.bound(FAMILY, "more than one dialog up after a hold");
                    Logger.printInfo(() -> "Hold menu: " + up.size() + " dialogs up after one hold: " + up);
                }
            } catch (Throwable failure) {
                HookStatus.threw(FAMILY, "dialog check", failure);
            }
        }, LOOK_MS);
    }

    /** The class of every showing dialog over {@code screen}, its window's owner. */
    static List<String> dialogsOver(Activity screen) {
        List<String> up = new ArrayList<>();
        if (screen == null) return up;
        List<View> roots = windowRootsForTests != null ? windowRootsForTests : Haptics.windowRoots();
        for (View root : roots) {
            Window window = Haptics.windowOf(root);
            Window.Callback owner = window == null ? null : window.getCallback();
            if (owner instanceof Dialog && ((Dialog) owner).isShowing()
                    && activityOf(((Dialog) owner).getContext()) == screen) {
                up.add(owner.getClass().getName());
            }
        }
        return up;
    }

    private static Activity activityOf(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    /** The last menus shown and what was up over them, newest last. */
    static final class Report implements LogBufferManager.ReportSection {
        static final Report INSTANCE = new Report();
        private static final int MOST = 6;
        private final ArrayDeque<String> lines = new ArrayDeque<>();
        private boolean registered;

        synchronized void add(String line) {
            if (lines.size() == MOST) lines.removeFirst();
            lines.addLast(line);
            if (registered) return;
            registered = true;
            LogBufferManager.registerReportSection(this);
        }

        @Override public String title() {
            return "HOLD MENU";
        }

        @Override public synchronized List<String> lines() {
            return new ArrayList<>(lines);
        }

        synchronized void clear() {
            lines.clear();
        }
    }

    static void resetForTests() {
        open = new WeakReference<>(null);
        lastShownAt = -1;
        windowRootsForTests = null;
        MAIN.removeCallbacksAndMessages(null);
        Report.INSTANCE.clear();
    }
}
