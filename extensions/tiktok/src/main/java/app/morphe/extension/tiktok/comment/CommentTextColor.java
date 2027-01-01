/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.content.res.ColorStateList;
import android.view.View;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.AnimatedText;
import app.morphe.extension.tiktok.theme.OwnColor;

/**
 * Comment text color (#732): the words of comments and replies in a color of the reader's own.
 * Links and @names carry colors of their own in TikTok's text, so they stay as they are.
 */
final class CommentTextColor {
    /** The view that showed a cell's words last, so a cell bound again is colored before it's drawn. */
    private static final Map<View, WeakReference<TextView>> WORDS = new WeakHashMap<>();
    /** TikTok's colors under ours, and ours, by view. */
    private static final Map<TextView, ColorStateList[]> COLORED = new WeakHashMap<>();

    private CommentTextColor() {
    }

    /** True while a color is picked, or a view still has one to give back. */
    static boolean watches() {
        return OwnColor.of(Settings.COLOR_COMMENT_TEXT) != 0 || !COLORED.isEmpty();
    }

    /** {@code said} is the bound comment's own text. */
    static void onCellBound(View cell, String said) {
        WeakReference<TextView> last = WORDS.get(cell);
        TextView known = last == null ? null : last.get();
        if (known != null) dye(known);
        cell.post(() -> {
            try {
                TextView words = CommentFold.commentText(cell, said);
                if (words == null) return;
                if (words != known) WORDS.put(cell, new WeakReference<>(words));
                dye(words);
            } catch (Throwable ex) {
                Logger.printException(() -> "Could not color a comment's text", ex);
            }
        });
    }

    static void dye(TextView words) {
        int ink = OwnColor.of(Settings.COLOR_COMMENT_TEXT);
        ColorStateList now = words.getTextColors();
        ColorStateList[] held = COLORED.get(words);
        // A color TikTok wrote since ours is the newer one to go back to.
        ColorStateList native_ = held != null && held[1] == now ? held[0] : now;
        if (ink == 0) {
            if (COLORED.remove(words) != null && native_ != now) words.setTextColor(native_);
            return;
        }
        if (held != null && held[1] == now && now.getDefaultColor() == ink) return;
        // A gradient on the paint would cover the chosen text color.
        AnimatedText.takeOff(words);
        ColorStateList ours = new ColorStateList(new int[][]{new int[0]}, new int[]{ink});
        COLORED.put(words, new ColorStateList[]{native_, ours});
        words.setTextColor(ours);
    }
}
