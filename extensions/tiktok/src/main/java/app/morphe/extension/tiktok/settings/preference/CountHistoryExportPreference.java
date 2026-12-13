/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.preference.Preference;
import android.view.View;

import java.io.IOException;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.interaction.LikeFollowCount;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Export count history (#686): the likes, follows and comments sent each day, as Count my likes
 * and follows and Count my comments kept them, saved as a CSV or JSON file in Download/Hushfeed.
 * The file type is one tap. Nothing is read from TikTok; the days come from Hushfeed's own file.
 */
@SuppressWarnings("deprecation")
public final class CountHistoryExportPreference extends Preference {
    /** The row's key, so the settings search can index it; no Setting has it. */
    public static final String KEY = "action_export_count_history";

    public CountHistoryExportPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, "Export count history"));
        setSummary(L10n.t(context, "Saves how many likes, follows and comments you sent each day as a CSV "
                + "or JSON file in Download/Hushfeed. Each day is kept on this phone for a year."));
        setOnPreferenceClickListener(preference -> {
            choose(getContext());
            return true;
        });
    }

    static void choose(Context window) {
        if (LikeFollowCount.historyDays() == 0) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "No counts kept yet"));
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(window)
                .setTitle(L10n.t(window, "Export count history"))
                .setItems(new CharSequence[]{"CSV", "JSON"}, (ignored, which) ->
                        SettingsActionBanner.showNotice(window, save(window, which == 1)))
                .setNegativeButton(L10n.t(window, "Cancel"), null)
                .show();
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    /** Writes the file and says where it went, or that it couldn't. */
    public static String save(Context context, boolean json) {
        String text = json ? LikeFollowCount.historyJson() : LikeFollowCount.historyCsv();
        try {
            String where = GateReportExport.write(context, json ? text : (char) 0xFEFF + text,
                    fileName(json), json ? "application/json" : "text/csv");
            return L10n.f(context, "Count history saved to %1$s", where);
        } catch (IOException | RuntimeException failure) {
            Logger.printException(() -> "Could not save the count history", failure);
            return L10n.t(context, "The file couldn't be saved. Try again.");
        }
    }

    /** hushfeed-counts-<time>.csv or .json. */
    static String fileName(boolean json) {
        return "hushfeed-counts-" + LogBufferManager.fileTimestamp() + (json ? ".json" : ".csv");
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
