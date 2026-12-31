/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.diagnostics;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.Collections;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.preference.LogBufferManager;

/**
 * Lets TikTok's pictures go again when a list held them back and never said it was done (#784).
 *
 * <p>TikTok stops its whole picture loader while a profile grid, a search page or an activity list
 * is flung, and starts it again once that list reports it's at rest. The loader is one for the
 * app: until that report comes, every picture that isn't already in memory stays empty, profile
 * photos, photo posts and photos in comments alike, and only a restart brings them back. A list
 * whose finger-up or last frame never reaches it doesn't report.
 *
 * <p>The lists say they hold the loader on every frame they move, so {@link #QUIET_MS} without
 * one, and the loader still stopped, means nobody is about to start it. A finger resting on a
 * dragged list looks the same, and its pictures loading early does no harm.
 */
public final class HeldPictures implements LogBufferManager.ReportSection {
    static final String TITLE = "HELD PICTURES";
    /** Longer than any fling goes without a frame. */
    static final long QUIET_MS = 4_000L;

    /** TikTok's picture loader. The patch writes the two calls in {@link #TIKTOK}. */
    interface Loader {
        boolean held(Object pipeline);

        void letGo(Object pipeline);
    }

    private static final Loader TIKTOK = new Loader() {
        @Override public boolean held(Object pipeline) { return isHeld(pipeline); }
        @Override public void letGo(Object pipeline) { start(pipeline); }
    };
    static volatile Loader loader = TIKTOK;

    private static final HeldPictures INSTANCE = new HeldPictures();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable CHECK = HeldPictures::check;

    /** Guarded by the class. */
    private static Object pipeline;
    private static boolean checking;
    private static long lastHold;
    private static int letGoTimes;

    private HeldPictures() {
    }

    /** From TikTok's scroll listeners, right before each stops the loader. It runs on every frame of a fling. */
    public static void holding(Object pipeline) {
        try {
            if (pipeline == null) return;
            synchronized (HeldPictures.class) {
                lastHold = SystemClock.uptimeMillis();
                if (checking) return;
                if (HeldPictures.pipeline == null) LogBufferManager.registerReportSection(INSTANCE);
                HeldPictures.pipeline = pipeline;
                checking = true;
            }
            MAIN.postDelayed(CHECK, QUIET_MS);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not watch TikTok's picture loader", error);
        }
    }

    private static void check() {
        try {
            Object held;
            long left;
            synchronized (HeldPictures.class) {
                held = pipeline;
                left = lastHold + QUIET_MS - SystemClock.uptimeMillis();
                checking = left > 0;
            }
            if (left > 0) {
                MAIN.postDelayed(CHECK, left);
                return;
            }
            if (Setting.isPaused() || !loader.held(held)) return;
            loader.letGo(held);
            int times;
            synchronized (HeldPictures.class) {
                times = ++letGoTimes;
            }
            Logger.printInfo(() -> "A list left TikTok's pictures on hold. Loading them again (" + times + " this run)");
        } catch (Throwable error) {
            Logger.printException(() -> "Could not start TikTok's picture loader again", error);
        }
    }

    /** Rewritten by the patch: whether TikTok's loader is stopped. */
    private static boolean isHeld(Object pipeline) {
        return false;
    }

    /** Rewritten by the patch: starts TikTok's loader again. */
    private static void start(Object pipeline) {
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    public List<String> lines() {
        Object held;
        int times;
        synchronized (HeldPictures.class) {
            held = pipeline;
            times = letGoTimes;
        }
        if (held == null) return Collections.emptyList();
        return Collections.singletonList("TikTok's picture loader: " + (loader.held(held) ? "stopped by a list" : "running")
            + ", started again by Hushfeed " + times + (times == 1 ? " time" : " times"));
    }

    static List<String> linesForTests() {
        return INSTANCE.lines();
    }

    static void resetForTests() {
        MAIN.removeCallbacks(CHECK);
        synchronized (HeldPictures.class) {
            pipeline = null;
            checking = false;
            lastHold = 0;
            letGoTimes = 0;
        }
        loader = TIKTOK;
    }
}
