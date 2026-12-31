/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seekbar;

import app.morphe.extension.tiktok.settings.Settings;

/**
 * Show the progress bar on TikTok Lite (#860). Lite's video cell has a thin progress bar along the
 * bottom of each video, shown only while the video's show type is 1, which its server sends on
 * hardly any. Both of the cell's show checks ask {@link #showType} for the type, so the bar shows
 * on every video while the switch is on, and the cell's own progress callback moves it.
 *
 * <p>Type 2 is Lite's draggable bar, which its Friends feed draws instead of the cell; a video
 * given that keeps it, so no video gets both bars. With Hushfeed paused the switch answers off and
 * Lite's own type goes through.
 */
@SuppressWarnings("unused")
public final class LiteSeekbar {
    /** The cell's thin bar, the type its show checks compare against. */
    static final int THIN_BAR = 1;
    /** The draggable bar, drawn by the Friends feed rather than the cell. */
    static final int DRAGGABLE_BAR = 2;

    private LiteSeekbar() {
    }

    /** The show type Lite's cell compares with 1: any type that hides the bar is 1 while the switch is on. */
    public static int showType(int type) {
        if (type == THIN_BAR || type == DRAGGABLE_BAR || !Settings.SHOW_SEEKBAR.get()) return type;
        return THIN_BAR;
    }
}
