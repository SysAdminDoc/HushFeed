/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.os.Looper;
import android.text.Spanned;
import android.text.style.LineHeightSpan;
import android.widget.TextView;

import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;

/**
 * TikTok's text view fixes the height of a line when its text goes in, from the style the view was
 * made with, and lets a line grow to one and a half times that at most. A size picked well past the
 * style's own came out with its top and bottom cut off (#732). The views a size setting makes bigger
 * are kept here, and their lines grow with the text.
 */
public final class TextLineHeight {
    /** How many times TikTok's own size each text is drawn at now. */
    private static final Map<TextView, Float> BIGGER = new WeakHashMap<>();

    private TextLineHeight() { }

    /** The text is now {@code times} the size its view's style has. One or less gives the line back. */
    public static void scale(TextView text, float times) {
        boolean bigger = times > 1f;
        Float held = bigger ? BIGGER.put(text, times) : BIGGER.remove(text);
        if (bigger ? held != null && held == times : held == null) return;
        // The height went in with the text that's up, as a span, so that goes in again. A text
        // without one has its font's own height and is left as it is.
        CharSequence shown = text.getText();
        if (shown instanceof Spanned
                && ((Spanned) shown).getSpans(0, shown.length(), LineHeightSpan.class).length > 0) {
            text.setText(shown);
        }
    }

    /** From TikTok's text view as a text goes in: the height it gives a line, or 0 for the font's own. */
    public static int of(TextView text, int height) {
        // Text is also laid out off the main thread, and nothing sized here is.
        if (height <= 0 || Looper.myLooper() != Looper.getMainLooper() || BIGGER.isEmpty()) return height;
        try {
            Float times = BIGGER.get(text);
            return times == null ? height : Math.round(height * times);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not size a line of bigger text", error);
            return height;
        }
    }
}
