/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hide stories tray on TikTok Lite's Inbox (#860). Lite draws the row with a Lynx element that
 * has its own hidden flag: the Inbox page sets it, and the row folds its height away when it's
 * on. The patch runs the flag through here each time it's set and before each time it's applied,
 * so the switch keeps the row folded and turning it off hands the choice back to Lite.
 */
public final class LiteInboxStories {
    private LiteInboxStories() {
    }

    /** The row's hidden flag: Lite's own answer, or hidden while the switch is on. */
    public static boolean hidden(boolean lite) {
        try {
            return lite || Settings.HIDE_INBOX_STORIES.get();
        } catch (Throwable throwable) {
            Logger.printException(() -> "Could not read Hide stories tray for TikTok Lite", throwable);
            return lite;
        }
    }
}
