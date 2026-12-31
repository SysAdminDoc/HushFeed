/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * What a chat draws around its messages (#758): the date and time lines between them and the forward
 * button beside them. Both are asked at each row's bind, and a no takes TikTok's own way of showing
 * nothing there, so a chat opened again after a switch changes is right.
 */
@SuppressWarnings("unused")
public final class ChatRows {
    /** TikTok's name for the forward button among the small buttons beside a message. */
    static final String FORWARD_ITEM = "com.ss.android.ugc.aweme.im.sdk.chat.data.model.ForwardItem";

    private ChatRows() {
    }

    /** Whether the line with this date and time stays between two messages. */
    public static boolean showsTimeLine(@Nullable String text) {
        boolean shown = !Settings.HIDE_CHAT_TIME_LINES.get();
        HookStatus.bound("chat time lines", shown ? "line left" : "line folded");
        return shown;
    }

    /** Whether a small button stays beside a message. {@code asked} is TikTok's own answer. */
    public static boolean showsSideAction(boolean asked, @Nullable Object item) {
        if (!asked || item == null || !FORWARD_ITEM.equals(item.getClass().getName())) return asked;
        boolean shown = !Settings.HIDE_CHAT_FORWARD_BUTTON.get();
        HookStatus.bound("chat forward button", shown ? "button left" : "button hidden");
        return shown;
    }
}
