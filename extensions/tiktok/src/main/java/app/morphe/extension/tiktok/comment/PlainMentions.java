/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.text.TextPaint;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Plain names in comments (#777): an @name keeps the comment's own text color.
 *
 * <p>The comment text view hands each @name a span carrying the cell's mention color, TikTok's
 * blue (the text view's {@code setMentionSpanColor}), and the span paints it in
 * {@code updateDrawState}. By then the paint already holds the color the text view draws the
 * rest of the comment in, so with the switch on the span's color is swapped for that one, in
 * dark and light alike. The span's tap and the name's weight stay TikTok's.
 */
@SuppressWarnings("unused")
public final class PlainMentions {
    static final String FAMILY = "Plain names in comments";

    private PlainMentions() {
    }

    /** The color an @name's span is about to paint with; the comment's own color while the switch is on. */
    public static int color(TextPaint paint, int color) {
        if (paint == null || !Settings.COMMENT_PLAIN_MENTIONS.get()) return color;
        HookStatus.bound(FAMILY, "mention span");
        return paint.getColor();
    }
}
