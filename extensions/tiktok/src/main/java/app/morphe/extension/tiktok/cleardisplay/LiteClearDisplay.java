/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.cleardisplay;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keep Clear display across videos on TikTok Lite (#630). Lite's home feed ends its clear mode
 * each time it moves to a new video. The patch asks here first, while clear mode is on: true
 * keeps it on and hands the new video Lite's own clear mode event, as a press and hold would.
 */
@SuppressWarnings("unused")
public final class LiteClearDisplay {
    private LiteClearDisplay() {
    }

    /** Whether the clear mode on screen carries to the video the feed just moved to. */
    public static boolean keepAcrossVideos() {
        return !Setting.isPaused() && Settings.REMEMBER_CLEAR_DISPLAY_ON_SCROLL.get();
    }
}
