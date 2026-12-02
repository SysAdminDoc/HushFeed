/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.theme;

import android.content.Context;
import android.content.res.Resources;

import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * The Accent color picker in Hushfeed settings (#591).
 *
 * <p>Accent color recolors TikTok's palette at patch time. Next to every accent token a palette
 * style sets, the resource side keeps each picker color's shade of that value under a theme
 * attribute of its own ({@code hushfeed_accent_pick_<color>_value_<i>}), and it adds a style per
 * token and color ({@code hushfeed_accent_pick_<color>_token_<i>}) that points the token at it,
 * plus one style per color that does all of them. With a color picked, each theme TikTok builds
 * gets that color's styles right after TikTok builds it, through the same hooks as AMOLED dark
 * mode's switch, so whichever palette the theme took (standard, high contrast) shows in the
 * picked color. As patched changes nothing.
 *
 * <p>Only the theme's tokens follow the pick: the follow plus, the unread badges, the Lynx text
 * and the like and save colors keep what was picked while patching. The pick is read once per
 * process, so a screen never mixes two colors: it takes effect at the next start. Pausing
 * Hushfeed reads as As patched.
 */
public final class AccentPick {
    static final String HOOK_FAMILY = "accent color";
    static final String NAME_PREFIX = "hushfeed_accent_pick_";

    /** The setting's value that keeps the color picked while patching. */
    public static final String AS_PATCHED = "patched";

    /** The picker's colors, as the patch names their resources, in the order the row lists them. */
    public static final List<String> COLORS =
            Arrays.asList("tiktok", "blue", "green", "purple", "orange", "teal");

    /** Nothing picked, read and kept, so the setting isn't read again. */
    private static final String NONE = "";

    @Nullable
    private static volatile String decided;
    @Nullable
    private static volatile AmoledTheme.Ids ids;

    private AccentPick() {}

    /**
     * The picked color, or null for As patched, a build without the picker, a paused Hushfeed or
     * a value this build doesn't offer.
     */
    @Nullable
    static String picked() {
        String known = decided;
        if (known == null) {
            // Settings can't load before the app has a context; TikTok builds no screen before then.
            if (Utils.getContext() == null) return null;
            String pick = SettingsStatus.accentPickEnabled ? Settings.ACCENT_PICK.get() : AS_PATCHED;
            known = COLORS.contains(pick) ? pick : NONE;
            decided = known;
            if (!known.isEmpty()) HookStatus.bound(HOOK_FAMILY, known);
        }
        return known.isEmpty() ? null : known;
    }

    /** Points this theme's accent tokens at the picked color. Never throws. */
    public static void apply(Resources.Theme theme) {
        if (theme == null) return;
        String pick = picked();
        if (pick == null) return;
        try {
            for (int style : AmoledTheme.plan(theme, ids(theme.getResources(), pick))) {
                theme.applyStyle(style, true);
            }
        } catch (Throwable failure) {
            HookStatus.threw(HOOK_FAMILY, "applyStyle", failure);
        }
    }

    private static AmoledTheme.Ids ids(Resources resources, String pick) {
        AmoledTheme.Ids known = ids;
        if (known != null) return known;
        Context context = Utils.getContext();
        AmoledTheme.Ids found = context == null ? AmoledTheme.Ids.NONE : lookUp(resources, context.getPackageName(), pick);
        if (found.stockAttributes.length == 0) {
            HookStatus.missingMember(HOOK_FAMILY, "style", "res", NAME_PREFIX + pick);
        }
        ids = found;
        return found;
    }

    /** [pick]'s value attributes and token styles in [packageName], and its style for them all. */
    static AmoledTheme.Ids lookUp(Resources resources, String packageName, String pick) {
        String prefix = NAME_PREFIX + pick;
        return AmoledTheme.lookUpNamed(resources, packageName, prefix + "_value_", prefix + "_token_", prefix);
    }

    static void setForTests(@Nullable AmoledTheme.Ids lookedUp) {
        ids = lookedUp;
        decided = null;
    }

    static void resetForTests() {
        setForTests(null);
    }
}
