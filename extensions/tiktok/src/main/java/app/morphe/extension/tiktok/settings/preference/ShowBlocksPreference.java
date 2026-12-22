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
import app.morphe.extension.tiktok.inbox.BlockNotices;
import app.morphe.extension.tiktok.settings.L10n;

/** Opens the list of people you know who blocked or unblocked you (#550). */
@SuppressWarnings("deprecation")
public final class ShowBlocksPreference extends Preference implements ImmediateAction {
    /** The row's key, so the settings search can index it; no Setting has it. */
    static final String KEY = "action_show_blocks";

    @Override public boolean actsOnTap() {
        return true;
    }

    public ShowBlocksPreference(Context context) {
        super(context);
        setKey(KEY);
        setTitle(L10n.t(context, "Show who blocked you"));
        setSummary(L10n.t(context, "Lists people you follow or chat with who blocked or unblocked you, newest first."));
        setOnPreferenceClickListener(preference -> {
            String blocks = BlockNotices.text(context);
            if (blocks.isEmpty()) {
                Utils.showToastShort(L10n.t(context, "No blocks noticed yet"));
                return true;
            }
            if (SettingsUi.dialogOpen(KEY, context)) return true;
            AlertDialog dialog = new AlertDialog.Builder(context)
                    .setTitle(L10n.t(context, "Who blocked you"))
                    .setMessage(blocks)
                    .setNegativeButton(L10n.t(context, "Close"), null)
                    .show();
            SettingsUi.dialogOpened(KEY, context, dialog);
            SettingsUi.styleStandardAlertDialog(dialog);
            TextView list = dialog.findViewById(android.R.id.message);
            if (list != null) list.setTextIsSelectable(true);
            return true;
        });
    }

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
