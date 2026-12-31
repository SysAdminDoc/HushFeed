/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.util.TypedValue;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Feed text sizes on TikTok Lite (#860): the description and author sizes, on Lite's own views.
 * Lite has none of TikTok's caption builders. Its caption is a plain text view, and its author
 * row writes the creator's name and the post date into two text views of their own, so each is
 * sized right on the view while Lite binds the video.
 *
 * <p>The caption is sized where Lite picks the size of its hashtags and mentions, before it lays
 * the text out and folds it to its first lines, so the fold and the "more" mark are measured at
 * the new size. The answer is the size Lite gives those links, grown with the text.
 *
 * <p>Each view keeps the size Lite gave it, and a size of 0 gives that back, so a recycled cell
 * goes back to Lite's size when the setting does. A size Lite writes over ours is the new one to
 * give back.
 */
public final class LiteFeedTextSize {
    private static final class Sized {
        float nativePx;
        /** The size written here, or NaN while the view has Lite's own. */
        float writtenPx = Float.NaN;
        /** The name or the date by it, which can be resized on the spot. */
        boolean author;

        Sized(float nativePx) { this.nativePx = nativePx; }
    }

    private static final Map<TextView, Sized> SIZED = new WeakHashMap<>();

    private LiteFeedTextSize() {
    }

    /**
     * Lite's caption bind, where it stores the size of the caption's links. Sizes the caption
     * and answers the size for the links, grown or shrunk with the text.
     */
    public static float caption(TextView caption, float linkPx) {
        try {
            if (caption == null) return linkPx;
            float scale = apply(caption, Settings.FEED_DESCRIPTION_TEXT_SIZE.get(), false);
            return scale == 1f ? linkPx : linkPx * scale;
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not size a TikTok Lite caption", ex);
            return linkPx;
        }
    }

    /** The end of Lite's author row bind: the creator's name and the post date beside it. */
    public static void authorRow(TextView name, TextView date) {
        try {
            int size = Settings.FEED_AUTHOR_TEXT_SIZE.get();
            if (name != null) apply(name, size, true);
            if (date != null) apply(date, size, true);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not size a TikTok Lite author row", ex);
        }
    }

    /**
     * A size changed in settings: the name and date rows on screen take it now. A caption waits
     * for its next bind, since its links and its fold were laid out at the old size.
     */
    static void onSettingChanged() {
        int size = Settings.FEED_AUTHOR_TEXT_SIZE.get();
        for (TextView view : new ArrayList<>(SIZED.keySet())) {
            Sized state = SIZED.get(view);
            if (state != null && state.author && view.isAttachedToWindow()) apply(view, size, true);
        }
    }

    /**
     * Gives [view] the setting's size, or Lite's own back for 0. Answers how much bigger than
     * Lite's size the text now is (1 for Lite's own).
     */
    static float apply(TextView view, int setting, boolean author) {
        float current = view.getTextSize();
        Sized state = SIZED.get(view);
        if (state == null) {
            state = new Sized(current);
            SIZED.put(view, state);
        } else if (Float.isNaN(state.writtenPx) || Float.compare(current, state.writtenPx) != 0) {
            // Lite wrote this size after us (or the view never had ours): it's the one to give back.
            state.nativePx = current;
            state.writtenPx = Float.NaN;
        }
        state.author = author;
        int size = FeedTextSize.clampSize(setting);
        if (size == 0) {
            if (!Float.isNaN(state.writtenPx) && Float.compare(current, state.nativePx) != 0) {
                view.setTextSize(TypedValue.COMPLEX_UNIT_PX, state.nativePx);
            }
            state.writtenPx = Float.NaN;
            return 1f;
        }
        float wanted = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size,
                view.getResources().getDisplayMetrics());
        if (Float.compare(current, wanted) != 0) view.setTextSize(TypedValue.COMPLEX_UNIT_PX, wanted);
        state.writtenPx = wanted;
        return state.nativePx > 0 ? wanted / state.nativePx : 1f;
    }

    static void resetForTests() {
        SIZED.clear();
    }
}
