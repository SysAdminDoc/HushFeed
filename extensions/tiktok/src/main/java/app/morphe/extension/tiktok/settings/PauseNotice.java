/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;

/**
 * Says on TikTok's first screen of a start that Hushfeed is paused, when the pause wasn't the
 * reader's own doing.
 *
 * <p>Safe mode after three young crashes and the {@value HushfeedPause#MARKER_FILE_NAME} file both
 * turn every switch off for the start, Ghost mode and the proxy included, and until now only
 * Hushfeed settings and the exported report said so. A start paused by the Pause switch shows
 * nothing: the reader turned it on and knows. One notice per process, as two toasts (the reason,
 * then the way back) so each fits the two lines Android leaves a toast. Never a dialog, since a
 * crash loop is exactly the start where another window is the wrong thing to add.
 */
public final class PauseNotice {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** One notice per process: a start is a process, and reopening TikTok in it is the same start. */
    private static final AtomicBoolean SHOWN = new AtomicBoolean();

    private PauseNotice() {
    }

    /**
     * Called when TikTok opens, from {@link StartupMessage#onMainActivityCreate}, before the host's
     * onCreate. Returns whether a notice was posted.
     */
    static boolean onOpening(Context context) {
        try {
            HushfeedPause.Reason reason = HushfeedPause.reason();
            if (!says(reason) || !SHOWN.compareAndSet(false, true)) return false;
            Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
            // After the host's onCreate, as the startup message waits, so the toasts land on a
            // screen that is there.
            MAIN.post(() -> show(app, reason));
            return true;
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not say Hushfeed is paused", failure);
            return false;
        }
    }

    /** Whether a start paused for this reason gets the notice. */
    static boolean says(HushfeedPause.Reason reason) {
        return reason == HushfeedPause.Reason.CRASH_LOOP || reason == HushfeedPause.Reason.MARKER_FILE;
    }

    static void show(Context context, HushfeedPause.Reason reason) {
        if (reason == HushfeedPause.Reason.CRASH_LOOP) {
            Utils.showToastLong(L10n.t(context, "Hushfeed is paused: TikTok kept closing at start"));
        } else if (reason == HushfeedPause.Reason.MARKER_FILE) {
            Utils.showToastLong(L10n.t(context, "Hushfeed is paused by the hushfeed-safe-mode file"));
        } else {
            return;
        }
        Utils.showToastLong(L10n.t(context, "Turn it back on in Hushfeed settings"));
    }

    static void resetForTests() {
        SHOWN.set(false);
    }
}
