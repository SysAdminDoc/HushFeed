/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.preference.Preference;
import android.view.View;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.inbox.AutoStreak;
import app.morphe.extension.tiktok.settings.L10n;

/** Opens the streak's missed tries (#637): when, which chat and why, newest first. */
@SuppressWarnings("deprecation")
public final class MissedStreakPreference extends Preference implements ImmediateAction {
    /** The row's key, so the settings search can index it; no Setting has it. */
    static final String KEY = "action_show_missed_streak";

    @Override public boolean actsOnTap() {
        return true;
    }

    public MissedStreakPreference(Context context) {
        super(context);
        setKey(KEY);
        setTitle(L10n.t(context, "Missed messages"));
        setSummary(L10n.t(context, "Each try that didn't go through, newest first, with the chat and why."));
        setOnPreferenceClickListener(preference -> {
            String missed = AutoStreak.missedText(context);
            if (missed == null) {
                Utils.showToastShort(L10n.t(context, "Nothing was missed"));
                return true;
            }
            if (SettingsUi.dialogOpen(KEY, context)) return true;
            AlertDialog dialog = new AlertDialog.Builder(context)
                    .setTitle(L10n.t(context, "Missed messages"))
                    .setMessage(missed)
                    .setNegativeButton(L10n.t(context, "Close"), null)
                    .show();
            SettingsUi.dialogOpened(KEY, context, dialog);
            SettingsUi.styleStandardAlertDialog(dialog);
            TextView text = dialog.findViewById(android.R.id.message);
            if (text != null) text.setTextIsSelectable(true);
            return true;
        });
    }

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
