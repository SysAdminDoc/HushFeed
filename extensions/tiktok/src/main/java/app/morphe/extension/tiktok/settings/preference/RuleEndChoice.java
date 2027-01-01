/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.widget.TextView;

import app.morphe.extension.tiktok.feedfilter.RuleEnds;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * The line that says how long a rule being added stays, and opens the four choices. It starts on
 * Always, so adding a rule takes no more taps than it did.
 */
public final class RuleEndChoice {
    public interface Picked {
        void pick(int days);
    }

    private int days;

    /** The line, back on Always. An editor adds several at once, so its line says new entries. */
    public TextView view(Context context, boolean editor) {
        days = 0;
        TextView row = new TextView(context);
        row.setTextSize(SettingsUi.TEXT_BODY);
        SettingsUi.styleTextAction(row, false);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setTag("rule_end_choice");
        row.setText(line(context, editor));
        row.setOnClickListener(view -> pick(context, days, picked -> {
            days = picked;
            row.setText(line(context, editor));
        }));
        return row;
    }

    private String line(Context context, boolean editor) {
        return editor ? L10n.f(context, "New entries stay: %1$s", label(context, days))
                : L10n.f(context, "How long it stays: %1$s", label(context, days));
    }

    /** The days picked, zero for good. */
    public int days() {
        return days;
    }

    static String label(Context context, int days) {
        switch (days) {
            case 1: return L10n.t(context, "1 day");
            case 7: return L10n.t(context, "1 week");
            case 30: return L10n.t(context, "1 month");
            default: return L10n.t(context, "Always");
        }
    }

    /** The four choices with {@code current} marked, or none marked for a negative one. */
    static void pick(Context context, int current, Picked picked) {
        String[] labels = new String[RuleEnds.DAYS.length];
        int checked = -1;
        for (int index = 0; index < labels.length; index++) {
            labels[index] = label(context, RuleEnds.DAYS[index]);
            if (RuleEnds.DAYS[index] == current) checked = index;
        }
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(L10n.t(context, "How long it stays"))
                .setSingleChoiceItems(labels, checked, (shown, which) -> {
                    shown.dismiss();
                    picked.pick(RuleEnds.DAYS[which]);
                })
                .setNegativeButton(L10n.t(context, "Cancel"), null)
                .create();
        dialog.show();
        SettingsUi.styleStandardAlertDialog(dialog);
    }
}
