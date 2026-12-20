/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.feed;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import app.morphe.extension.tiktok.settings.Settings;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Let the music line use the free width (#682). VideoMusicTitleAssem gives the slot its line sits
 * in a fixed width for each video it binds, 180 to 275 dp by its flags (195 dp, 548 px, on the
 * S22), and the track name stops there with an ellipsis however much of the column is free
 * beside it. With the switch on, that slot wraps its line instead, the way TikTok's own branches
 * for a line with a tag in front leave it, so the name runs on until it ends or the column does.
 *
 * <p>The line is the slot's content view (48.3.2's {@code pq2}, the root of the assem's layout),
 * so the slot is the line's parent; the line itself is looked at too, for a build that sizes the
 * content view instead. TikTok writes the width again on every bind, so every overlay pass looks
 * again. With the switch off, each slot gets back the width TikTok last gave it.
 */
final class MusicLineWidth {
    /** How far up from the line TikTok's sized slot may be, the line itself counting as 0. */
    static final int SLOT_DEPTH = 1;

    /** Slots widened here, with the width TikTok last gave each one. */
    private static final Map<View, Integer> WIDENED = new WeakHashMap<>();

    private MusicLineWidth() {
    }

    static boolean wanted() {
        return Settings.WIDE_FEED_MUSIC.get();
    }

    /** Whether a slot still waits for its width back, so the pass keeps visiting the lines. */
    static boolean holdsAny() {
        return !WIDENED.isEmpty();
    }

    /** Widens the slot holding {@code line}, or gives it back TikTok's width when not {@code wide}. */
    static void apply(View line, boolean wide) {
        View view = line;
        for (int depth = 0; depth <= SLOT_DEPTH && view != null; depth++) {
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params != null && (params.width > 0 || WIDENED.containsKey(view))) {
                write(view, params, wide);
                return;
            }
            ViewParent parent = view.getParent();
            view = parent instanceof View ? (View) parent : null;
        }
    }

    private static void write(View slot, ViewGroup.LayoutParams params, boolean wide) {
        if (wide) {
            // A width here is TikTok's, written since the last pass: the one to give back.
            if (params.width > 0) WIDENED.put(slot, params.width);
            if (params.width != ViewGroup.LayoutParams.WRAP_CONTENT) {
                params.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                slot.setLayoutParams(params);
            }
            return;
        }
        Integer before = WIDENED.remove(slot);
        if (before != null && params.width == ViewGroup.LayoutParams.WRAP_CONTENT) {
            params.width = before;
            slot.setLayoutParams(params);
        }
    }
}
