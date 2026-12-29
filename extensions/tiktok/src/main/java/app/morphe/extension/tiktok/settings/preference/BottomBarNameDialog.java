/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;

import app.morphe.extension.tiktok.settings.L10n;

final class BottomBarNameDialog {
    /** Takes the new name; java.util.function needs API 24. */
    interface Named {
        void name(String name);
    }

    private BottomBarNameDialog() {
    }

    /** {@code usual} is the name it has without one of the reader's own, which an empty field goes back to. */
    static AlertDialog show(Context context, String usual, String own, Named picked) {
        EditText field = new EditText(context);
        field.setId(android.R.id.edit);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(BottomBarEditorView.LONGEST_NAME)});
        field.setHint(usual);
        field.setText(own == null ? "" : own);
        field.setSelection(field.length());
        SettingsUi.styleEditText(field);
        SettingsUi.labelEditor(field, usual);

        FrameLayout frame = new FrameLayout(context);
        int side = SettingsUi.dp(context, 22);
        frame.setPadding(side, SettingsUi.dp(context, 8), side, SettingsUi.dp(context, 8));
        frame.addView(field, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(L10n.f(context, "Rename %1$s", usual))
                .setView(frame)
                .setPositiveButton(L10n.t(context, "OK"), (ignored, which) -> picked.name(field.getText().toString().trim()))
                .setNegativeButton(L10n.t(context, "Cancel"), null)
                .setNeutralButton(L10n.t(context, "Reset"), (ignored, which) -> picked.name(""))
                .create();
        field.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
        SettingsUi.styleStandardAlertDialog(dialog);
        Button reset = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        reset.setEnabled(field.length() > 0);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override public void afterTextChanged(Editable text) {
                reset.setEnabled(text.length() > 0);
            }
        });
        field.requestFocus();
        return dialog;
    }
}
