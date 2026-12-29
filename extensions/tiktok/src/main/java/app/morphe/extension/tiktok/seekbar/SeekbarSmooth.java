/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seekbar;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Smooth progress bar (#777): the bar slides along between the player's reports instead of
 * stepping once per report.
 *
 * <p>TikTok already has this. Its seek bar glides from the last percent to the new one over the
 * time since the last report ({@code setProgressWithAnim}), and the feed asks for that glide only
 * while the App AB float {@code opt_progress_animation} is above 0. The float is also the
 * smallest step, in dp, worth a glide; a smaller one is drawn straight away and a step under half
 * of it waits for the next report. Most accounts get TikTok's default of -1, so every report jumps.
 *
 * <p>With the switch on, a key at or under 0 is answered with {@link #STEP_DP}. A value TikTok's
 * server sent above 0 is kept. TikTok reads the key once per process, so the switch asks for a
 * restart, and off or Pause leaves TikTok's own answer.
 */
@SuppressWarnings("unused")
public final class SeekbarSmooth {
    static final String FAMILY = "Smooth progress bar";
    /** TikTok's App AB float that turns its glide on and sets the smallest step it glides. */
    static final String KEY = "opt_progress_animation";
    /** One dp: a step that small is under a pixel's worth on most phones, so nearly every report glides. */
    static final float STEP_DP = 1f;

    private static volatile boolean described;

    private SeekbarSmooth() {
    }

    /** Every App AB float TikTok reads passes here; only {@link #KEY} is answered. */
    public static float progressAnimation(String key, float value) {
        if (!KEY.equals(key) || value > 0f || !Settings.SEEKBAR_SMOOTH.get()) return value;
        HookStatus.bound(FAMILY, KEY);
        if (!described) {
            described = true;
            Logger.printInfo(() -> "Smooth progress bar: " + KEY + " came back " + value + ", answered " + STEP_DP);
        }
        return STEP_DP;
    }
}
