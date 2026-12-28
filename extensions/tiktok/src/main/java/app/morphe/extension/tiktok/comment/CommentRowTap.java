/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.content.Context;
import android.view.accessibility.AccessibilityManager;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Lets only a comment's Reply button open the reply box (#827).
 *
 * <p>A tap anywhere on a comment's row that isn't one of its buttons opens the reply box with the
 * keyboard: on the text, beside the name, and just past the heart. For a shaky hand that means a
 * missed like opens a reply. The row's tap goes through one method of TikTok's comment cell, which
 * a reply's cell overrides; Reply itself calls the composer directly, so it never comes here.
 * The patch asks here right before that method opens the composer, and the tap ends there while
 * the switch is on, so a video reply's row still opens its video. The heart, the name, Reply and
 * a long press keep their own listeners, and with Easier comment likes on, a tap in the heart's
 * halo is the heart's, so it still likes.
 *
 * <p>A screen reader's double tap on a row comes this way too, and its Reply action has no other
 * route, so the row keeps TikTok's tap while one is exploring by touch.
 */
public final class CommentRowTap {
    static final String FAMILY = "comment row tap";

    private CommentRowTap() {
    }

    /** Whether a tap on a comment's row leaves the reply box closed. */
    public static boolean leaveClosed() {
        HookStatus.bound(FAMILY, "row tap");
        if (!Settings.REPLY_ONLY_FROM_REPLY_BUTTON.get()) return false;
        if (screenReaderOn()) {
            HookStatus.bound(FAMILY, "left to the screen reader");
            return false;
        }
        HookStatus.bound(FAMILY, "reply box left closed");
        return true;
    }

    private static boolean screenReaderOn() {
        if (!Utils.hasContext()) return false;
        Context context = Utils.getContext();
        AccessibilityManager manager = context.getSystemService(AccessibilityManager.class);
        return manager != null && manager.isTouchExplorationEnabled();
    }
}
