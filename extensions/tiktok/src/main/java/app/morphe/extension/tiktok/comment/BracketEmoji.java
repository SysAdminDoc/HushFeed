/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.app.AlertDialog;
import android.content.Context;
import android.text.Editable;
import android.text.InputFilter;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.comment.BracketFaces.Face;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;
import java.util.WeakHashMap;

/** The comment keyboard's smiley still opens TikTok's panel on a tap. Holding it offers the old codes. */
public final class BracketEmoji {
    private static final WeakHashMap<EditText, Boolean> EDITORS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> CELLS = new WeakHashMap<>();

    private BracketEmoji() {}

    static boolean watches(View cell) {
        return Settings.COMMENT_BRACKET_EMOJI.get() || CELLS.containsKey(cell);
    }

    static void apply(View cell, Object comment) {
        try {
            CELLS.remove(cell);
            String raw = Reflect.string(comment, "getText", "text");
            if (raw == null || raw.indexOf('[') < 0) return;
            TextView body = CommentFold.commentText(cell, raw);
            if (body == null || body instanceof EditText) return;
            SpannableString text = new SpannableString(body.getText());
            if (decorate(body, text)) {
                body.setText(text);
                if (text.getSpans(0, text.length(), Face.class).length > 0) CELLS.put(cell, true);
            }
        } catch (RuntimeException error) {
            Logger.printException(() -> "Couldn't display a comment emoji", error);
        }
    }

    /** Reconcile only our own spans. TikTok may already have rendered a code itself. */
    private static boolean decorate(TextView view, Spannable text) {
        Face[] old = text.getSpans(0, text.length(), Face.class);
        for (Face face : old) text.removeSpan(face);
        boolean added = false;
        if (Settings.COMMENT_BRACKET_EMOJI.get()) {
            String raw = text.toString();
            int open = -1;
            for (int i = 0; i < raw.length(); i++) {
                if (raw.charAt(i) == '[') open = i;
                if (raw.charAt(i) != ']' || open < 0) continue;
                String token = raw.substring(open, i + 1);
                if (BracketFaces.GLYPHS.containsKey(token)
                        && text.getSpans(open, i + 1, ReplacementSpan.class).length == 0) {
                    text.setSpan(new Face(token), open, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    added = true;
                }
                open = -1;
            }
        }
        if (added) BracketFaces.request(view);
        return added || old.length > 0;
    }

    /** The actual comment EditText from BaseInputAssem. Multiple setups may hand us the same view. */
    public static void editor(View view) {
        if (!(view instanceof EditText)) return;
        EditText input = (EditText) view;
        if (EDITORS.put(input, true) == null) {
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable text) { decorate(input, text); }
            });
        }
        decorate(input, input.getText());
        // The same editor takes the comment font (#832).
        CommentFonts.watch(input);
    }

    public static void button(View icon) {
        if (icon == null || icon.isLongClickable()) return;
        icon.setOnLongClickListener(view -> {
            if (!Settings.COMMENT_BRACKET_EMOJI.get()) return false;
            View focused = view.getRootView().findFocus();
            if (!(focused instanceof EditText) || !EDITORS.containsKey(focused)) return false;
            try {
                show((EditText) focused);
                return true;
            } catch (WindowManager.BadTokenException error) {
                Logger.printException(() -> "Comment keyboard closed before the emoji picker opened", error);
                return false;
            }
        });
    }

    private static void show(EditText input) {
        Context context = input.getContext();
        ScrollView scroll = new ScrollView(context);
        int pad = SettingsUi.dp(context, 10);
        scroll.setPadding(pad, 0, pad, 0);
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setCustomTitle(SettingsUi.dialogTitle(context, L10n.t(context, "Classic comment emoji")))
                .setView(scroll)
                .setNegativeButton(L10n.t(context, "Cancel"), null)
                .create();

        LinearLayout row = null;
        int index = 0;
        for (String token : BracketFaces.GLYPHS.keySet()) {
            if (index++ % 5 == 0) {
                row = new LinearLayout(context);
                row.setWeightSum(5);
                rows.addView(row);
            }
            TextView tile = new TextView(context);
            tile.setTag(token);
            tile.setContentDescription(token);
            tile.setTextSize(26);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(SettingsUi.groupedRow(context, true, true));
            SpannableString label = new SpannableString(token);
            label.setSpan(new Face(token), 0, token.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tile.setText(label);
            BracketFaces.request(tile);
            tile.setOnClickListener(v -> {
                dialog.dismiss();
                if (input.isAttachedToWindow() && Settings.COMMENT_BRACKET_EMOJI.get()) insert(input, token);
            });
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, SettingsUi.dp(context, 54), 1);
            int gap = SettingsUi.dp(context, 2);
            cell.setMargins(gap, gap, gap, gap);
            row.addView(tile, cell);
        }
        dialog.show();
        SettingsUi.styleFramedDialog(dialog);
    }

    private static void insert(EditText input, String token) {
        Editable text = input.getText();
        int start = Math.min(input.getSelectionStart(), input.getSelectionEnd());
        int end = Math.max(input.getSelectionStart(), input.getSelectionEnd());
        if (start < 0) start = end = text.length();
        // Let the native filters run exactly once. If one shortens a token, keep the
        // selection instead. Work on the Editable so the IME's filters run first too.
        InputFilter[] original = text.getFilters();
        InputFilter[] guarded = java.util.Arrays.copyOf(original, original.length + 1);
        boolean[] rejected = {false};
        boolean[] checked = {false};
        guarded[original.length] = (source, from, to, dest, dstart, dend) -> {
            // A watcher can make its own edit before replace() returns.
            if (checked[0]) return null;
            checked[0] = true;
            if (token.contentEquals(source.subSequence(from, to))) return null;
            rejected[0] = true;
            return dest.subSequence(dstart, dend);
        };
        text.setFilters(guarded);
        try {
            text.replace(start, end, token);
        } finally {
            if (java.util.Arrays.equals(text.getFilters(), guarded)) text.setFilters(original);
        }
        if (rejected[0]) {
            Utils.showToastShort(L10n.t("That emoji won't fit in this comment"));
            return;
        }
        input.setSelection(Math.min(text.length(), start + token.length()));
    }
}
