/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.preference.Preference;
import android.view.View;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.OwnVideoStats;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Your video stats (#690): what Keep stats of your videos noted for the signed-in account. The
 * three-hour stretches of the day your videos grew fastest in their first days, then each recent
 * video with its counts, its views an hour since posting and its views over the last day. Save as
 * CSV writes every note to Download/Hushfeed, and Clear takes them off with Undo.
 */
@SuppressWarnings("deprecation")
public final class OwnVideoStatsPreference extends Preference {
    static final String KEY = "action_own_video_stats";
    static final String TITLE = "Your video stats";
    static final String SUMMARY = "How fast each of your videos grew, and which times of day your videos did best "
            + "in their first days. It can be saved as a CSV from here.";
    /** The videos the dialog names. */
    static final int SHOWN = 10;
    /** The stretches of the day it names. */
    static final int WINDOWS = 3;

    public OwnVideoStatsPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, TITLE));
        setSummary(L10n.t(context, SUMMARY));
        setOnPreferenceClickListener(preference -> {
            open(getContext());
            return true;
        });
    }

    static void open(Context window) {
        String owner = SignedInUser.id();
        if (owner == null) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "Sign in to TikTok first"));
            return;
        }
        if (SettingsUi.dialogOpen(KEY, window)) return;
        List<OwnVideoStats.Video> videos = OwnVideoStats.videos(owner);
        AlertDialog.Builder builder = new AlertDialog.Builder(window)
                .setTitle(L10n.t(window, TITLE))
                .setMessage(text(window, videos, OwnVideoStats.on(), TimeZone.getDefault()))
                .setPositiveButton(L10n.t(window, "OK"), (shown, which) -> shown.dismiss());
        if (!videos.isEmpty()) {
            builder.setNegativeButton(L10n.t(window, "Save as CSV"), (shown, which) -> save(window, owner));
            builder.setNeutralButton(L10n.t(window, "Clear"), (shown, which) -> clear(window, owner));
        }
        AlertDialog dialog = builder.create();
        dialog.show();
        SettingsUi.dialogOpened(KEY, window, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    /** The dialog's words: the best stretches of the day, then the newest videos. */
    static String text(Context context, List<OwnVideoStats.Video> videos, boolean on, TimeZone zone) {
        if (videos.isEmpty()) {
            return on ? L10n.t(context, "Nothing is noted yet. Open your profile and your videos' counts are noted as they load.")
                    : L10n.t(context, "Turn on Keep stats of your videos to start.");
        }
        Locale locale = L10n.shownLocale(context);
        NumberFormat count = NumberFormat.getIntegerInstance(locale);
        StringBuilder out = new StringBuilder(L10n.f(context, "Videos noted: %1$s", count.format(videos.size())));
        List<OwnVideoStats.Window> windows = OwnVideoStats.bestWindows(videos, zone);
        out.append("\n\n");
        if (windows.isEmpty()) {
            out.append(L10n.f(context, "Best times show up once videos are noted in their first %1$s days.",
                    count.format(OwnVideoStats.EARLY_TO_MS / 86_400_000L)));
        } else {
            out.append(L10n.f(context, "Best times to post, by views an hour in a video's first %1$s days:",
                    count.format(OwnVideoStats.EARLY_TO_MS / 86_400_000L)));
            DateFormat hour = DateFormat.getTimeInstance(DateFormat.SHORT, locale);
            hour.setTimeZone(zone);
            for (int index = 0; index < Math.min(WINDOWS, windows.size()); index++) {
                OwnVideoStats.Window window = windows.get(index);
                out.append('\n').append(L10n.f(context, "%1$s to %2$s: %3$s views an hour",
                        hour.format(atHour(window.startHour, zone)), hour.format(atHour((window.startHour + 3) % 24, zone)),
                        count.format(Math.round(window.viewsPerHour))));
            }
        }
        DateFormat day = DateFormat.getDateInstance(DateFormat.MEDIUM, locale);
        day.setTimeZone(zone);
        int shown = Math.min(SHOWN, videos.size());
        for (int index = 0; index < shown; index++) {
            OwnVideoStats.Video video = videos.get(index);
            OwnVideoStats.Sample last = video.latest();
            if (last == null) continue;
            out.append("\n\n").append(video.posted > 0 ? day.format(new Date(video.posted)) : video.id);
            String caption = video.caption.trim();
            if (!caption.isEmpty()) out.append("  ").append(caption.length() > 40 ? caption.substring(0, 40) + "…" : caption);
            out.append('\n').append(L10n.f(context, "Views: %1$s, likes: %2$s", count.format(last.views),
                    count.format(last.likes)));
            double rate = video.viewsPerHour();
            if (rate >= 0) {
                out.append('\n').append(L10n.f(context, "Views an hour since posting: %1$s", count.format(Math.round(rate))));
            }
            long lastDay = video.viewsLastDay();
            if (lastDay >= 0) out.append('\n').append(L10n.f(context, "Views in the last day: %1$s", count.format(lastDay)));
        }
        if (videos.size() > shown) {
            out.append("\n\n").append(L10n.f(context, "And %1$s more", count.format(videos.size() - shown)));
        }
        if (!on) out.append("\n\n").append(L10n.t(context, "Keep stats of your videos is off, so new counts aren't noted."));
        return out.toString();
    }

    private static Date atHour(int hourOfDay, TimeZone zone) {
        Calendar calendar = Calendar.getInstance(zone, Locale.ROOT);
        calendar.set(2026, Calendar.JANUARY, 1, hourOfDay, 0, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    /** Writes every note as a CSV in Download/Hushfeed, off the main thread. */
    static void save(Context window, String owner) {
        Context app = window.getApplicationContext() != null ? window.getApplicationContext() : window;
        WeakReference<Context> shown = new WeakReference<>(window);
        String handle = SignedInUser.handle();
        boolean started = Utils.runOnOwnThread("Hushfeed-video-stats-save", () -> {
            String message;
            try {
                String where = GateReportExport.write(app, OwnVideoStats.csv(owner, handle), fileName(handle), "text/csv");
                message = L10n.f(app, "Saved %1$s", where);
            } catch (IOException | RuntimeException failure) {
                Logger.printException(() -> "Could not save the video stats", failure);
                message = L10n.t(app, "The file couldn't be saved. Try again.");
            }
            String said = message;
            Utils.runOnMainThread(() -> {
                Context where = shown.get();
                SettingsActionBanner.showNotice(where != null ? where : app, said);
            });
        });
        if (!started) SettingsActionBanner.showNotice(window, L10n.t(window, "The file couldn't be saved. Try again."));
    }

    /** tiktok-video-stats-<handle>-<time>.csv. */
    static String fileName(@Nullable String handle) {
        String who = handle == null ? "" : handle.replaceAll("[^A-Za-z0-9._-]", "");
        return "tiktok-video-stats" + (who.isEmpty() ? "" : "-" + who.toLowerCase(Locale.ROOT))
                + "-" + LogBufferManager.fileTimestamp() + ".csv";
    }

    static void clear(Context window, String owner) {
        String taken = OwnVideoStats.clear(owner);
        if (taken == null) return;
        SettingsActionBanner.showUndo(window, L10n.t(window, "Video stats cleared"),
                () -> OwnVideoStats.restore(owner, taken));
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }
}
