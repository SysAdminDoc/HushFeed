/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;

import app.morphe.extension.tiktok.live.LiveControls;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Show exact counts. TikTok's count formatters cut anything from 10,000 up to 12.3K, 1.2M or
 * 1.2B. Each one asks here first, and with the switch on gets the whole number back with the
 * phone's digit grouping, so 1,234,567 rather than 1.2M. Counts under 10,000 already come back
 * whole, and a negative count stays TikTok's to turn into 0. Short counts from 1K does the
 * opposite for those under 10,000 (#732); Show exact counts wins when both are on.
 */
public final class ExactCounts {
    private ExactCounts() {
    }

    /** Called first in each count formatter. Null leaves the count to TikTok. */
    public static String format(long count) {
        if (count < 0) return null;
        String exact = exact(count);
        if (exact != null) return exact;
        return Settings.SHORT_COUNTS.get() ? shortened(count) : null;
    }

    /** The whole count in the phone's grouping with Show exact counts on, or null. */
    private static String exact(long count) {
        if (!Settings.SHOW_EXACT_COUNTS.get()) return null;
        // A new instance per call: NumberFormat isn't thread safe, and the view models format
        // counts off the main thread.
        return NumberFormat.getIntegerInstance().format(count);
    }

    /**
     * Short counts from 1K (#732): a count from 1,000 to 9,999, which TikTok writes whole, the
     * way it writes 10,000 and up, in thousands to one place rounded half up with a K, so 4345
     * is 4.3K. Null for any other count, which TikTok's own text already covers.
     */
    static String shortened(long count) {
        if (count < 1_000L || count >= 10_000L) return null;
        return new BigDecimal(count).divide(BigDecimal.valueOf(1_000L), 1, RoundingMode.HALF_UP) + "K";
    }

    /**
     * Called first in the score text of a LIVE supporters list row (#552), with the row's own
     * score. TikTok shows the first few rows rounded (1.2M) and the rest as a floor taken from
     * another score (1M+) or a text the server sent. With either switch on each row shows its own
     * whole score. A row with no score keeps TikTok's text. Null leaves the text to TikTok.
     */
    public static String supporterScore(long score) {
        if (score <= 0) return null;
        if (LiveControls.exactBattleScores()) return NumberFormat.getIntegerInstance().format(score);
        // With LIVE controls alone, an imported feed setting has no switch to turn it off.
        if (SettingsStatus.liveControlsEnabled && !SettingsStatus.exactCountsEnabled) return null;
        // Only whole: a short score would stand where TikTok puts its own rounded text.
        return exact(score);
    }
}
