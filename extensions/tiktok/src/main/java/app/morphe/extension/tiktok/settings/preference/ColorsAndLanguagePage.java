/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import static app.morphe.extension.tiktok.settings.preference.SettingsPageList.mark;

import android.app.Activity;
import android.content.Context;
import android.preference.PreferenceGroup;
import android.view.View;

import app.morphe.extension.tiktok.feed.ProfileGridCount;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** Shared by the page, search results and preset previews. */
@SuppressWarnings("deprecation")
final class ColorsAndLanguagePage {
    private final TikTokPreferenceFragment fragment;

    ColorsAndLanguagePage(TikTokPreferenceFragment fragment) {
        this.fragment = fragment;
    }

    /** The rows of Colors and language: the settings' theme, animated text and Hushfeed's language. */
    void addTo(Context context, PreferenceGroup group) {
        group.addPreference(themeRow(context));
        group.addPreference(animatedTextRow(context));
        addAnimatedTikTokTextRows(group, context);
        group.addPreference(languageRow(context));
        group.addPreference(descriptionsRow(context));

        TogglePreference compact = new TogglePreference(context, "Compact settings rows",
                "Leave less space above and below each setting. The text stays the same size.",
                Settings.SETTINGS_COMPACT_ROWS);
        compact.setOnPreferenceChangeListener((row, value) -> {
            if (!Settings.SETTINGS_COMPACT_ROWS.save(Boolean.TRUE.equals(value))) return false;
            View root = fragment.getView();
            if (root != null) root.post(fragment::refreshShownRows);
            return true;
        });
        group.addPreference(mark(compact, SettingsIcons.MENU));

        TogglePreference icons = new TogglePreference(context, "Material icons for categories",
                "Use Material icons on the settings home page and in the category bar.",
                Settings.SETTINGS_MATERIAL_ICONS);
        icons.setOnPreferenceChangeListener((row, value) -> {
            if (!Settings.SETTINGS_MATERIAL_ICONS.save(Boolean.TRUE.equals(value))) return false;
            // The home tiles and category strip keep their drawables until the page is rebuilt.
            Activity activity = fragment.getActivity();
            if (activity != null) activity.getWindow().getDecorView().post(activity::recreate);
            return true;
        });
        group.addPreference(mark(icons, SettingsIcons.FEED));
    }

    /**
     * Descriptions under each setting (#676): every row prints its description under its name and
     * the "?" badges go. The rows on screen are drawn again at once with the pick.
     */
    private TogglePreference descriptionsRow(Context context) {
        TogglePreference descriptions = new TogglePreference(context, "Show descriptions under each setting",
                "Prints what each setting does right under its name, the way these settings used to look, "
                        + "instead of behind a ? button.",
                Settings.SETTINGS_DESCRIPTIONS_UNDER_TITLES);
        mark(descriptions, SettingsIcons.ABOUT);
        descriptions.setOnPreferenceChangeListener((preference, value) -> {
            Settings.SETTINGS_DESCRIPTIONS_UNDER_TITLES.save(Boolean.TRUE.equals(value));
            View root = fragment.getView();
            if (root != null) root.post(fragment::refreshShownRows);
            return true;
        });
        return descriptions;
    }

    /**
     * Settings theme (#434): these pages and Hushfeed's own pop-ups in TikTok's mode, or always
     * dark or light. Every surface reads the palette as it paints, so the page is built again to
     * repaint, and a recreated page comes back on the same rows.
     */
    private ChoicePreference themeRow(Context context) {
        ChoicePreference theme = new ChoicePreference(context, "Settings theme", Settings.SETTINGS_THEME,
                new String[]{"Match TikTok", "Always dark", "Always light"},
                new String[]{"tiktok", "dark", "light"})
                .withNote("Colors these settings and Hushfeed's own pop-ups.");
        mark(theme, SettingsIcons.MOON);
        theme.setOnPreferenceChangeListener((preference, value) -> {
            Settings.SETTINGS_THEME.save(String.valueOf(value));
            Activity activity = fragment.getActivity();
            if (activity != null) activity.getWindow().getDecorView().post(activity::recreate);
            return true;
        });
        return theme;
    }

    /**
     * Animated text (#549): colors that move along the row titles here and, where the build
     * has Show follow status, along your own name and @username at the top of your profile. The
     * page is built again so every row it already bound takes the pick.
     */
    private ChoicePreference animatedTextRow(Context context) {
        ChoicePreference animated = new ChoicePreference(context, "Animated text", Settings.ANIMATED_TEXT,
                new String[]{"Off", "Gradient", "Rainbow"},
                new String[]{AnimatedText.OFF, AnimatedText.GRADIENT, AnimatedText.RAINBOW})
                .withNote(SettingsStatus.followStatusEnabled
                        ? "Moves colors along the row titles in these settings and along your name and @username at the top of your profile. When the phone's animations are off, the colors hold still."
                        : "Moves colors along the row titles in these settings. When the phone's animations are off, the colors hold still.");
        mark(animated, SettingsIcons.APPEARANCE);
        animated.setOnPreferenceChangeListener((preference, value) -> {
            Settings.ANIMATED_TEXT.save(String.valueOf(value));
            Activity activity = fragment.getActivity();
            if (activity != null) activity.getWindow().getDecorView().post(activity::recreate);
            return true;
        });
        return animated;
    }

    /**
     * Animated text on TikTok's own text (#606), right under its row: comments where the build has
     * the comment tools, and the counts the build reaches, the ones under a video's buttons and
     * the view counts on profile grids.
     */
    private static void addAnimatedTikTokTextRows(PreferenceGroup screen, Context context) {
        if (SettingsStatus.commentToolsEnabled) {
            screen.addPreference(mark(new TogglePreference(context, "Animated comments",
                    "Moves Animated text's colors along the text of comments too.",
                    Settings.ANIMATED_TEXT_COMMENTS), SettingsIcons.APPEARANCE));
        }
        boolean feed = SettingsStatus.videoOverlaysEnabled;
        boolean grids = ProfileGridCount.hooked();
        if (!feed && !grids) return;
        String summary = feed && grids
                ? "Moves Animated text's colors along the counts under a video's buttons, and along the view counts on profile grids."
                : feed ? "Moves Animated text's colors along the counts under a video's buttons."
                : "Moves Animated text's colors along the view counts on profile grids.";
        screen.addPreference(mark(new TogglePreference(context, "Animated counts", summary,
                Settings.ANIMATED_TEXT_COUNTS), SettingsIcons.APPEARANCE));
    }

    /**
     * Hushfeed language (#431): these pages and Hushfeed's messages in TikTok's language, or in
     * one picked here whatever TikTok shows. The page is built again so every row reads the pick.
     */
    private ChoicePreference languageRow(Context context) {
        ChoicePreference language = new ChoicePreference(context, "Hushfeed language", Settings.HUSHFEED_LANGUAGE,
                L10n.PICK_LABELS, L10n.PICK_VALUES)
                .withNote("For Hushfeed's settings and messages. TikTok keeps its own language.");
        language.setIcon(SettingsMenuPreference.lineIconDrawable(context, SettingsMenuPreference.Icon.REGION));
        language.setOnPreferenceChangeListener((preference, value) -> {
            Settings.HUSHFEED_LANGUAGE.save(String.valueOf(value));
            Activity activity = fragment.getActivity();
            if (activity != null) activity.getWindow().getDecorView().post(activity::recreate);
            return true;
        });
        return language;
    }
}
