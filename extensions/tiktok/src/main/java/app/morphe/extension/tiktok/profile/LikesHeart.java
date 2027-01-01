/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.settings.Settings;

/**
 * A heart where a profile says Likes beside its likes count (#732). The word stays in the view
 * under the heart, so a screen reader still says what the number is.
 */
final class LikesHeart {
    /** The words under a likes count, which TikTok also writes on its own when a profile refreshes. */
    private static final Set<TextView> LIKES_WORDS = Collections.newSetFromMap(new WeakHashMap<>());

    private LikesHeart() { }

    /** [word] was bound under a count that is, or isn't, the likes count. */
    static void bound(@Nullable TextView word, boolean likes) {
        if (word == null) return;
        if (!likes) {
            LIKES_WORDS.remove(word);
            return;
        }
        LIKES_WORDS.add(word);
        dress(word);
    }

    /** TikTok wrote the word of a count by itself, so a heart it wore is gone. */
    static void rewritten(TextView word) {
        if (LIKES_WORDS.contains(word)) dress(word);
    }

    private static void dress(TextView word) {
        if (word.length() == 0) return;
        CharSequence text = word.getText();
        boolean worn = text instanceof Spanned && ((Spanned) text).getSpans(0, text.length(), Heart.class).length > 0;
        boolean wanted = Settings.PROFILE_LIKES_HEART.get();
        if (worn == wanted) return;
        if (!wanted) {
            word.setText(text.toString());
            return;
        }
        SpannableString heart = new SpannableString(text.toString());
        heart.setSpan(new Heart(), 0, heart.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        word.setText(heart);
    }

    /** Drawn over the word in the word's own color, a little taller than a capital letter. */
    static final class Heart extends ReplacementSpan {
        private final Path path = new Path();

        private static float side(Paint paint) {
            return paint.getTextSize();
        }

        @Override public int getSize(@NonNull Paint paint, CharSequence text, int start, int end,
                                     @Nullable Paint.FontMetricsInt metrics) {
            if (metrics != null) paint.getFontMetricsInt(metrics);
            return Math.round(side(paint));
        }

        @Override public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x,
                                   int top, int y, int bottom, @NonNull Paint paint) {
            float side = side(paint), head = y - side * 0.84f;
            path.rewind();
            path.moveTo(x + side * 0.5f, head + side * 0.92f);
            path.cubicTo(x + side * 0.28f, head + side * 0.75f, x + side * 0.05f, head + side * 0.56f,
                    x + side * 0.05f, head + side * 0.34f);
            path.cubicTo(x + side * 0.05f, head + side * 0.05f, x + side * 0.38f, head - side * 0.02f,
                    x + side * 0.5f, head + side * 0.22f);
            path.cubicTo(x + side * 0.62f, head - side * 0.02f, x + side * 0.95f, head + side * 0.05f,
                    x + side * 0.95f, head + side * 0.34f);
            path.cubicTo(x + side * 0.95f, head + side * 0.56f, x + side * 0.72f, head + side * 0.75f,
                    x + side * 0.5f, head + side * 0.92f);
            path.close();
            Paint.Style style = paint.getStyle();
            paint.setStyle(Paint.Style.FILL);
            canvas.drawPath(path, paint);
            paint.setStyle(style);
        }
    }
}
