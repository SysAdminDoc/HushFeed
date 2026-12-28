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
import app.morphe.extension.tiktok.inbox.NotificationLog;
import app.morphe.extension.tiktok.settings.L10n;

/** Opens the notification log (#814), newest first, with Clear to delete it. */
@SuppressWarnings("deprecation")
public final class ShowNotificationLogPreference extends Preference implements ImmediateAction {
    /** The row's key, so the settings search can index it; no Setting has it. */
    public static final String KEY = "action_show_notification_log";

    @Override public boolean actsOnTap() {
        return true;
    }

    public ShowNotificationLogPreference(Context context) {
        super(context);
        setKey(KEY);
        setTitle(L10n.t(context, "Show the notification log"));
        setSummary(L10n.t(context, "Lists the notifications kept, newest first."));
        setOnPreferenceClickListener(preference -> {
            if (NotificationLog.isEmpty(context)) {
                Utils.showToastShort(L10n.t(context, "The notification log is empty"));
                return true;
            }
            if (SettingsUi.dialogOpen(KEY, context)) return true;
            AlertDialog dialog = new AlertDialog.Builder(context)
                    .setTitle(L10n.t(context, "Notification log"))
                    .setMessage(NotificationLog.text(context))
                    .setNegativeButton(L10n.t(context, "Close"), null)
                    .setNeutralButton(L10n.t(context, "Clear"), (shown, which) -> {
                        NotificationLog.clear(context);
                        Utils.showToastShort(L10n.t(context, "Notification log cleared"));
                    })
                    .show();
            SettingsUi.dialogOpened(KEY, context, dialog);
            SettingsUi.styleStandardAlertDialog(dialog);
            TextView log = dialog.findViewById(android.R.id.message);
            if (log != null) log.setTextIsSelectable(true);
            return true;
        });
    }

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
