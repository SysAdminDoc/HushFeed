/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.text.Editable;
import android.text.InputFilter;
import android.text.Selection;
import android.text.TextWatcher;
import android.text.style.ReplacementSpan;
import android.view.inputmethod.BaseInputConnection;
import android.widget.EditText;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Comment fonts (#832): the letters and numbers of a comment you write turn into one of
 * Unicode's styled alphabets (the Mathematical Alphanumeric Symbols block), so everyone who
 * reads it sees the style. It's plain text, nothing TikTok has to support.
 *
 * <p>The comment box's editor comes from BaseInputAssem through {@link BracketEmoji#editor}.
 * Letters change once the keyboard lets go of them: the word it's still composing is left alone,
 * so suggestions and autocorrect keep working on it, and it changes when you type a space or pick
 * a suggestion. @mentions, #hashtags, [codes], web addresses and anything another span draws
 * stay as typed, so they keep working. Each styled letter is two characters long, so a change
 * that would pass the box's length limit is skipped, with one toast.</p>
 */
public final class CommentFonts {
    /** A style: its setting value and the first code point of its capitals, small letters and digits. */
    public enum Style {
        OFF("off", 0, 0, 0),
        BOLD("bold", 0x1D400, 0x1D41A, 0x1D7CE),
        ITALIC("italic", 0x1D434, 0x1D44E, 0),
        BOLD_ITALIC("bold_italic", 0x1D468, 0x1D482, 0),
        SANS_BOLD("sans_bold", 0x1D5D4, 0x1D5EE, 0x1D7EC),
        MONOSPACE("monospace", 0x1D670, 0x1D68A, 0x1D7F6),
        DOUBLE_STRUCK("double_struck", 0x1D538, 0x1D552, 0x1D7D8);

        public final String value;
        final int upper, lower, digit;

        Style(String value, int upper, int lower, int digit) {
            this.value = value;
            this.upper = upper;
            this.lower = lower;
            this.digit = digit;
        }

        static Style of(@Nullable String value) {
            for (Style style : values()) if (style.value.equals(value)) return style;
            return OFF;
        }
    }

    private static final WeakHashMap<EditText, Boolean> WATCHED = new WeakHashMap<>();
    private static final WeakHashMap<EditText, Boolean> TOLD_FULL = new WeakHashMap<>();

    private CommentFonts() {
    }

    /** The style picked in settings, or OFF when the patch isn't in. */
    static Style chosen() {
        return SettingsStatus.commentToolsEnabled ? Style.of(Settings.COMMENT_FONT.get()) : Style.OFF;
    }

    /** One letter or digit in the style; anything else as it is. */
    static int map(Style style, int c) {
        if (style == Style.OFF) return c;
        if (c >= 'A' && c <= 'Z') {
            // Letters Unicode had already encoded elsewhere, so the block leaves holes for them.
            if (style == Style.DOUBLE_STRUCK) {
                switch (c) {
                    case 'C': return 0x2102;
                    case 'H': return 0x210D;
                    case 'N': return 0x2115;
                    case 'P': return 0x2119;
                    case 'Q': return 0x211A;
                    case 'R': return 0x211D;
                    case 'Z': return 0x2124;
                    default: break;
                }
            }
            return style.upper + (c - 'A');
        }
        if (c >= 'a' && c <= 'z') {
            if (style == Style.ITALIC && c == 'h') return 0x210E;
            return style.lower + (c - 'a');
        }
        if (c >= '0' && c <= '9' && style.digit != 0) return style.digit + (c - '0');
        return c;
    }

    /** The whole text in the style, with mentions, hashtags, codes and addresses left as typed. */
    public static String convert(Style style, CharSequence text) {
        StringBuilder out = new StringBuilder(text.length() * 2);
        boolean[] keep = kept(text, -1, -1);
        for (int index = 0; index < text.length(); ) {
            int c = Character.codePointAt(text, index);
            out.appendCodePoint(keep[index] ? c : map(style, c));
            index += Character.charCount(c);
        }
        return out.toString();
    }

    /**
     * Which characters stay as typed: a word starting with @ or #, a web address, a [code], any
     * stretch another span draws in place of its text, and the keyboard's composing word.
     */
    static boolean[] kept(CharSequence text, int composingStart, int composingEnd) {
        int length = text.length();
        boolean[] keep = new boolean[length];
        for (int start = 0; start < length; ) {
            if (Character.isWhitespace(text.charAt(start))) {
                start++;
                continue;
            }
            int end = start;
            while (end < length && !Character.isWhitespace(text.charAt(end))) end++;
            String word = text.subSequence(start, end).toString();
            char first = word.charAt(0);
            String lower = word.toLowerCase(java.util.Locale.ROOT);
            if (first == '@' || first == '#' || lower.contains("://") || lower.startsWith("www.")) {
                for (int index = start; index < end; index++) keep[index] = true;
            }
            start = end;
        }
        int open = -1;
        for (int index = 0; index < length; index++) {
            char c = text.charAt(index);
            if (c == '[') open = index;
            else if (c == ']' && open >= 0) {
                for (int inside = open; inside <= index; inside++) keep[inside] = true;
                open = -1;
            } else if (Character.isWhitespace(c)) open = -1;
        }
        if (text instanceof android.text.Spanned) {
            android.text.Spanned spanned = (android.text.Spanned) text;
            for (ReplacementSpan span : spanned.getSpans(0, length, ReplacementSpan.class)) {
                for (int index = Math.max(0, spanned.getSpanStart(span)); index < Math.min(length, spanned.getSpanEnd(span)); index++) keep[index] = true;
            }
        }
        if (composingStart >= 0 && composingEnd > composingStart) {
            for (int index = composingStart; index < Math.min(length, composingEnd); index++) keep[index] = true;
        }
        return keep;
    }

    /** From the comment box's editor, once per editor. */
    static void watch(EditText input) {
        if (WATCHED.put(input, true) != null) return;
        input.addTextChangedListener(new TextWatcher() {
            private boolean busy;

            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}

            @Override public void afterTextChanged(Editable text) {
                if (busy) return;
                busy = true;
                try {
                    restyle(input, text);
                } catch (RuntimeException error) {
                    Logger.printException(() -> "Comment fonts: could not restyle the comment", error);
                } finally {
                    busy = false;
                }
            }
        });
    }

    /** Puts the letters the keyboard has let go of into the chosen style. */
    static void restyle(EditText input, Editable text) {
        Style style = chosen();
        if (style == Style.OFF || text.length() == 0) return;
        int composingStart = BaseInputConnection.getComposingSpanStart(text);
        int composingEnd = BaseInputConnection.getComposingSpanEnd(text);
        boolean[] keep = kept(text, Math.min(composingStart, composingEnd), Math.max(composingStart, composingEnd));
        List<int[]> changes = new ArrayList<>();
        int grows = 0;
        for (int index = 0; index < text.length(); ) {
            int c = Character.codePointAt(text, index);
            int width = Character.charCount(c);
            if (!keep[index]) {
                int styled = map(style, c);
                if (styled != c) {
                    changes.add(new int[]{index, width, styled});
                    grows += Character.charCount(styled) - width;
                }
            }
            index += width;
        }
        if (changes.isEmpty()) return;
        for (InputFilter filter : text.getFilters()) {
            if (filter instanceof InputFilter.LengthFilter
                    && text.length() + grows > ((InputFilter.LengthFilter) filter).getMax()) {
                if (TOLD_FULL.put(input, true) == null) {
                    Utils.showToastShort(L10n.t(input.getContext(), "No room left in this comment for the font"));
                }
                return;
            }
        }
        int selectionStart = Selection.getSelectionStart(text);
        int selectionEnd = Selection.getSelectionEnd(text);
        int newStart = moved(changes, selectionStart), newEnd = moved(changes, selectionEnd);
        // From the end, so each earlier index still holds.
        for (int position = changes.size() - 1; position >= 0; position--) {
            int[] change = changes.get(position);
            text.replace(change[0], change[0] + change[1], new String(Character.toChars(change[2])));
        }
        if (selectionStart >= 0 && selectionEnd >= 0 && newStart <= text.length() && newEnd <= text.length()) {
            Selection.setSelection(text, newStart, newEnd);
        }
    }

    /** Where a cursor at {@code position} lands once the changes before it have grown. */
    private static int moved(List<int[]> changes, int position) {
        if (position < 0) return position;
        int moved = position;
        for (int[] change : changes) {
            if (change[0] >= position) break;
            moved += Character.charCount(change[2]) - change[1];
        }
        return moved;
    }
}
