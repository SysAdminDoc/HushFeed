/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.HushfeedPause;

/**
 * Keeps a held video's menu to one (#782, #330). TikTok sends a hold out as an event, and every
 * listener that hears it opens the menu. The home page's listener is made again each time the
 * page's view is, and only the newest is taken off when the page goes, so one hold could open two
 * menus on top of each other. The mask over a video's caption also times a long press of its own
 * beside the video's, and can send a second event for the same press.
 *
 * <p>Asked as a menu is about to show, so a press never ends with none: the second is turned down
 * only while the first is up on the same screen.
 */
public final class HoldMenu {
    static final String FAMILY = "hold menu";

    private static WeakReference<Dialog> open = new WeakReference<>(null);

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
            return true;
        }
        open = new WeakReference<>(menu);
        return false;
    }

    private static Activity activityOf(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    static void resetForTests() {
        open = new WeakReference<>(null);
    }
}
