/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Paint;
import android.text.Layout;
import android.view.View;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;

/**
 * The full screen player writes the description and the creator's name into views of its own, so the
 * video text color and backdrop never reached them there (#732). Their text size stays TikTok's: the
 * player folds the description at a height measured for that size, and the name sits in a small pill.
 */
public final class LandscapeDescription {
    private static final Map<View, LandscapeDescription> SHOWN = new WeakHashMap<>();
    /** Each paint we colored: TikTok's color, then ours. The folded and full text come and go. */
    private static final Map<Paint, int[]> COLORED = new WeakHashMap<>();

    private static final Map<TextView, Name> NAMES = new WeakHashMap<>();

    private static final class Name {
        final FeedTextStyle.Tint tint = new FeedTextStyle.Tint();
        final FeedTextStyle.Band band = new FeedTextStyle.Band();

        void style(TextView view) {
            tint.apply(view);
            band.apply(view);
        }
    }

    private final FeedTextStyle.Band band = new FeedTextStyle.Band();
    private WeakReference<Layout> lines = new WeakReference<>(null);

    private LandscapeDescription() { }

    /** The player put these lines in its description, for a new video or as the text folds. */
    public static void lines(View view, Layout lines) {
        if (view == null) return;
        try {
            LandscapeDescription shown = SHOWN.get(view);
            if (shown == null) {
                shown = new LandscapeDescription();
                SHOWN.put(view, shown);
            }
            shown.lines = new WeakReference<>(lines);
            shown.style(view);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not style the full screen player's description", error);
        }
    }

    /** The player is about to write the creator's name here, for a new video too. */
    public static void name(TextView view) {
        if (view == null) return;
        try {
            Name shown = NAMES.get(view);
            if (shown == null) {
                shown = new Name();
                NAMES.put(view, shown);
            }
            shown.style(view);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not style the full screen player's creator name", error);
        }
    }

    /** A setting or Pause changed behind the player. */
    static void refresh() {
        for (View view : new ArrayList<>(SHOWN.keySet())) {
            LandscapeDescription shown = SHOWN.get(view);
            if (shown != null) shown.style(view);
        }
        for (TextView view : new ArrayList<>(NAMES.keySet())) {
            Name shown = NAMES.get(view);
            if (shown != null) shown.style(view);
        }
    }

    private void style(View view) {
        Layout shown = lines.get();
        band.apply(view, shown);
        if (shown == null) return;
        Paint paint = shown.getPaint();
        int color = FeedTextStyle.color();
        int[] held = COLORED.get(paint);
        // A color TikTok wrote since ours is the one to go back to.
        int stock = held != null && paint.getColor() == held[1] ? held[0] : paint.getColor();
        if (color == 0) COLORED.remove(paint);
        else COLORED.put(paint, new int[]{stock, color});
        int wanted = color == 0 ? stock : color;
        if (paint.getColor() == wanted) return;
        paint.setColor(wanted);
        view.invalidate();
    }

    static void resetForTests() {
        SHOWN.clear();
        NAMES.clear();
        COLORED.clear();
    }
}
