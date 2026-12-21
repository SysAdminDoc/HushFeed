/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
        // Append optional rows after the ordinary ones so revealing them never moves a pick.
        List<String> ids = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (String id : found.accounts.keySet()) {
            if (found.restricted.contains(id)) {
                hidden.add(id);
            } else {
                ids.add(id);
                labels.add(label(found, id));
            }
        }
        int visible = ids.size();
        ids.addAll(hidden);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_list_item_multiple_choice, labels);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.addView(SettingsUi.dialogTitle(context, L10n.t(context, "Pick who to unfollow")));
        int side = SettingsUi.dp(context, 22);
        List<String> summary = AccountCleanup.checkSummary(context, found, false);
        if (!summary.isEmpty()) {
            String counts = TextUtils.join("\n", summary);
            TextView totals = SettingsUi.text(context, counts, SettingsUi.TEXT_BODY_SMALL,
                    SettingsUi.textSecondary(), Typeface.NORMAL);
            totals.setTag("hushfeed_unfollow_summary");
            totals.setPadding(side, 0, side, SettingsUi.dp(context, 8));
            header.addView(totals);
        }
        CheckBox include = new CheckBox(context);
        if (!hidden.isEmpty()) {
            include.setTag("hushfeed_unfollow_restricted");
            include.setText(L10n.f(context, "Show inactive or restricted accounts (%1$d)", hidden.size()));
            include.setPadding(side, 0, side, 0);
            header.addView(include);
        }

        Map<String, String> picked = new LinkedHashMap<>();
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setCustomTitle(header)
                .setAdapter(adapter, null)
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
        Runnable refresh = () -> {
            int count = list.getCheckedItemCount();
            unfollow.setEnabled(count > 0);
            unfollow.setText(L10n.f(context, "Unfollow (%1$d)", count));
            all.setEnabled(!labels.isEmpty());
            all.setText(count > 0 && count == labels.size() ? L10n.t(context, "Clear all") : L10n.t(context, "Pick all"));
        };
        refresh.run();
        include.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                for (String id : hidden) {
                    labels.add(L10n.f(context, "Inactive or restricted (%1$s)", label(found, id)));
                }
            } else {
                for (int i = visible; i < labels.size(); i++) list.setItemChecked(i, false);
                labels.subList(visible, labels.size()).clear();
            }
            adapter.notifyDataSetChanged();
            refresh.run();
        });
        list.setOnItemClickListener((parent, row, position, id) -> refresh.run());
        all.setOnClickListener(view -> {
            boolean check = list.getCheckedItemCount() != labels.size();
            for (int i = 0; i < labels.size(); i++) list.setItemChecked(i, check);
            refresh.run();
        });
        unfollow.setOnClickListener(view -> {
            if (list.getCheckedItemCount() == 0) return;
            for (int i = 0; i < labels.size(); i++) {
                if (list.isItemChecked(i)) picked.put(ids.get(i), found.accounts.get(ids.get(i)));
            }
            dialog.dismiss();
        });
    }

    private static String label(FollowLists.NotFollowingBack found, String id) {
        String handle = found.handles.get(id);
        return handle == null || handle.isEmpty() ? id : "@" + handle;
    }
}
