// Forked from: https://github.com/MidTano/metra-tiktok-sponsorblock/blob/0830bb4f05cc2499250241fe105922007910492e/extensions/tiktok/src/main/java/app/morphe/extension/tiktok/adskip/AdSkipStats.java
/*
 * Copyright 2026 Metra contributors
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.adskip;

import android.content.SharedPreferences;

import app.morphe.extension.tiktok.settings.L10n;

import java.util.List;

/** Lifetime local skip counters. */
final class AdSkipStats {
    private static final String KEY_SKIPS = "stats_skips";
    private static final String KEY_SAVED_MS = "stats_saved_ms";
    private AdSkipStats() {}

    static synchronized void record(long savedMs) {
        SharedPreferences prefs = prefs();
        if (prefs == null) return;
        seed(prefs);
        SharedPreferences.Editor edit = prefs.edit()
                .putLong(KEY_SKIPS, prefs.getLong(KEY_SKIPS, 0) + 1)
                .putLong(KEY_SAVED_MS, prefs.getLong(KEY_SAVED_MS, 0) + Math.max(0, savedMs));
        edit.apply();
    }

    static synchronized long skips() {
        SharedPreferences prefs = prefs();
        if (prefs == null) return 0;
        seed(prefs);
        return prefs.getLong(KEY_SKIPS, 0);
    }

    static synchronized long savedMs() {
        SharedPreferences prefs = prefs();
        if (prefs == null) return 0;
        seed(prefs);
        return prefs.getLong(KEY_SAVED_MS, 0);
    }

    static String duration(long ms) {
        long seconds = Math.max(0, ms / 1000);
        long days = seconds / 86_400, hours = seconds % 86_400 / 3600, minutes = seconds % 3600 / 60;
        if (days > 0) return L10n.f("%1$s d %2$s h", String.valueOf(days), String.valueOf(hours));
        if (hours > 0) return L10n.f("%1$s h %2$s min", String.valueOf(hours), String.valueOf(minutes));
        if (minutes > 0) return L10n.f("%1$s min", String.valueOf(minutes));
        return L10n.f("%1$s s", String.valueOf(seconds));
    }

    static synchronized void seedOnce() {
        SharedPreferences prefs = prefs();
        if (prefs != null) seed(prefs);
    }

    /** Counters start from the skips the segments already carry, for phones that had them first. */
    private static void seed(SharedPreferences prefs) {
        if (prefs.contains(KEY_SKIPS)) return;
        long skips = 0, saved = 0;
        List<AdSegment> segments = AdSegmentStore.all();
        for (AdSegment segment : segments) {
            skips += segment.skips;
            saved += segment.skips * segment.durationMs;
        }
        prefs.edit().putLong(KEY_SKIPS, skips).putLong(KEY_SAVED_MS, saved).apply();
    }

    private static SharedPreferences prefs() {
        return AdSkipPrefs.get();
    }
}
