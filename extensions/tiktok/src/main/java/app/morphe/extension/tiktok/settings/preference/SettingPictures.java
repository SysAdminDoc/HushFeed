/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 *
 * Modified for HushPine (PineDrama), 2026, and for Hushfeed (TikTok).
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.pictures.PicturePair;
import app.morphe.extension.tiktok.settings.preference.pictures.Sketches;
import app.morphe.extension.shared.Logger;

/**
 * Hushfeed's side of the help sheet's pictures: which rows have one, the page's colors for it, the
 * labels and the line a screen reader reads, in the settings' language. The pictures themselves are
 * {@link Sketches} drawn by {@link PicturePair}, which know nothing of Hushfeed's settings.
 */
final class SettingPictures {
    /** The picture's tag in the help sheet, for the tests. */
    static final String TAG = "hushfeed_help_picture";
    /** The keys whose sketch has failed, each logged once. Not newKeySet, which is API 24. */
    private static final Set<String> FAILED = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private SettingPictures() {
    }

    /** Whether [key]'s row has a picture to show. */
    static boolean has(@Nullable String key) {
        return Sketches.of(key) != null;
    }

    /**
     * The picture of what [key]'s row titled [title] changes, or null when it has none or it can't
     * be built. Never throws.
     */
    @Nullable
    static View view(Context context, @Nullable String key, CharSequence title) {
        Sketches.Sketch sketch = Sketches.of(key);
        if (sketch == null) return null;
        try {
            CharSequence off = sketch.off != null ? sketch.off.get() : L10n.t(context, "Off");
            CharSequence on = sketch.on != null ? sketch.on.get() : L10n.t(context, "On");
            CharSequence said = L10n.f(context, "Picture: %1$s, %2$s, then %3$s", title, off, on);
            PicturePair pair = new PicturePair(context, sketch, palette(ScreenColors.current()),
                    off, on, said, failure -> failed(key, failure));
            pair.setTag(TAG);
            return pair;
        } catch (Throwable failure) {
            failed(key, failure);
            return null;
        }
    }

    /**
     * The page's colors as a picture's: the phone's screen is the page, its bezel the outline round
     * a card, the quiet shapes the title's color faintly over the page, and the changed part the
     * accent.
     */
    static PicturePair.Palette palette(ScreenColors colors) {
        return new PicturePair.Palette(colors.background, colors.outline,
                PicturePair.Palette.blend(colors.title, colors.background, 0.16f),
                PicturePair.Palette.blend(colors.title, colors.background, 0.09f),
                PicturePair.Palette.blend(colors.title, colors.background, 0.42f),
                colors.accent, colors.summary);
    }

    private static void failed(@Nullable String key, Throwable failure) {
        if (key == null || FAILED.add(key)) {
            Logger.printInfo(() -> "Help sheet: no picture for " + key + ", its sketch failed: " + failure);
        }
    }

    /** Lets each sketch log its failure again. For tests. */
    static void forgetFailuresForTests() {
        FAILED.clear();
    }
}
