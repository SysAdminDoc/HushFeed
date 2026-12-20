/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import android.app.AlertDialog;
import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;

import java.util.LinkedHashMap;
import java.util.Map;

import app.morphe.extension.tiktok.profile.FollowLists;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/** Reviews the follow check before the countdown. Picks last for this run and its retries only. */
final class UnfollowPicker {
    private UnfollowPicker() {
    }

    interface Result {
        void picked(Map<String, String> accounts);
    }

    static void show(Context context, FollowLists.NotFollowingBack found, Result result) {
        String[] ids = found.accounts.keySet().toArray(new String[0]);
        String[] labels = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            String handle = found.handles.get(ids[i]);
            labels[i] = handle == null || handle.isEmpty() ? ids[i] : "@" + handle;
        }

        Map<String, String> picked = new LinkedHashMap<>();
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(L10n.t(context, "Pick who to unfollow"))
                .setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_list_item_multiple_choice, labels), null)
                .setNegativeButton(L10n.t(context, "Cancel"), null)
                .setNeutralButton(L10n.t(context, "Pick all"), null)
                .setPositiveButton(L10n.f(context, "Unfollow (%1$d)", 0), null)
                .create();
        // Back, Cancel and the settings window closing all return an empty selection.
        dialog.setOnDismissListener(ignored -> result.picked(picked));
        dialog.show();
        SettingsUi.dialogOpened("hushfeed_unfollow_picker", context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);

        ListView list = dialog.getListView();
        // No initial checks to copy. Enabling them after styling avoids inflating up to 10,000
        // rows in DialogChoices.swap before the first one appears.
        list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        Button all = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        Button unfollow = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        unfollow.setEnabled(false);
        Runnable refresh = () -> {
            int count = list.getCheckedItemCount();
            unfollow.setEnabled(count > 0);
            unfollow.setText(L10n.f(context, "Unfollow (%1$d)", count));
            all.setText(count == ids.length ? L10n.t(context, "Clear all") : L10n.t(context, "Pick all"));
        };
        list.setOnItemClickListener((parent, row, position, id) -> refresh.run());
        all.setOnClickListener(view -> {
            boolean check = list.getCheckedItemCount() != ids.length;
            for (int i = 0; i < ids.length; i++) list.setItemChecked(i, check);
            refresh.run();
        });
        unfollow.setOnClickListener(view -> {
            if (list.getCheckedItemCount() == 0) return;
            for (int i = 0; i < ids.length; i++) {
                if (list.isItemChecked(i)) picked.put(ids[i], found.accounts.get(ids[i]));
            }
            dialog.dismiss();
        });
    }
}
