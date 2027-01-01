/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;

import java.lang.ref.WeakReference;
import java.util.List;

/** Observes one View replies tap. TikTok owns sign-in, cached rows and every page it displays. */
public final class GuestReplies {
    private static WeakReference<Object> pending = new WeakReference<>(null);
    private static String outcome = "idle";

    private GuestReplies() {}

    public static synchronized void onTap(Object model, boolean intercepted) {
        if (intercepted) AllReplies.onIntercepted(model);
        pending.clear();
        outcome = "idle";
        if (model == null || HushfeedPause.isPaused() || !SignedInUser.confirmedGuest()) return;
        // The login sheet can consume the tap before a request. An accepted tap can use
        // cached replies without a request too. Neither case means the server refused.
        outcome = intercepted ? "intercepted" : "no-page";
        if (!intercepted) pending = new WeakReference<>(model);
    }

    /** Success and failure share the same button model, even after the coroutine resumes. */
    public static synchronized void onResult(Object model, Object result, boolean preload) {
        AllReplies.onResult(model, result);
        if (preload || model == null || model != pending.get()) return;
        pending.clear();
        if (HushfeedPause.isPaused() || !SignedInUser.confirmedGuest()) {
            outcome = "idle";
            return;
        }
        if (result instanceof Throwable) {
            outcome = "failed";
        } else {
            Object code = Reflect.readField(result, "status_code");
            if (!(code instanceof Integer)) {
                outcome = "unknown";
                return;
            } else if ((int) code != 0) {
                outcome = "refused";
            } else {
                Object items = Reflect.readField(result, "items");
                if (!(items instanceof List)) {
                    outcome = "unknown";
                    return;
                }
                if (!((List<?>) items).isEmpty()) {
                    outcome = "rows=" + ((List<?>) items).size();
                    return;
                }
                outcome = "empty";
            }
        }
        Utils.showToastShort(L10n.t("No more replies loaded"));
    }

    /** The verification probe reads only the last disposition, never comment text or IDs. */
    public static synchronized String outcome() {
        return outcome;
    }
}
