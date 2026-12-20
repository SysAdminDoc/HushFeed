/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import static app.morphe.extension.tiktok.settings.preference.SettingsPageIndex.allRows;
import static app.morphe.extension.tiktok.settings.preference.SettingsPageList.mark;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.RESET_PAGE_KEY;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.onSettingsBatchChanged;

import android.app.Activity;
import android.content.Context;
import android.preference.Preference;

import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.Section;
import app.morphe.extension.tiktok.wellbeing.SessionBudget;
import app.morphe.extension.tiktok.wellbeing.SessionLockOverlay;

/** Page-level defaults and their undo action. */
@SuppressWarnings("deprecation")
final class SettingsPageReset {
    private SettingsPageReset() {}

    /** Reset to defaults at the end of a page that has switches and choices of its own. */
    static Preference create(TikTokPreferenceFragment fragment, Section section) {
        if (section == Section.DIAGNOSTICS || section == Section.BACKUP) return null;
        Context context = fragment.getActivity();
        Preference reset = new Preference(context);
        reset.setKey(RESET_PAGE_KEY);
        reset.setPersistent(false);
        reset.setTitle(L10n.t(context, "Reset to defaults"));
        mark(reset, SettingsIcons.UPDATES);
        reset.setOrder(Integer.MAX_VALUE - 1);
        reset.setOnPreferenceClickListener(preference -> {
            fragment.resetPage(section);
            return true;
        });
        return reset;
    }

    /**
     * Puts this page's switches and choices back to their defaults straight away, with Undo on the
     * bar that says so. Files, typed text, backups, Pause and diagnostics stay as they are, and so
     * does a screen time budget while today's is locked.
     */
    static void reset(Activity activity, SettingsMenuPreference menu, Section section) {
        if (menu == null || activity == null) return;
        boolean budgetHeld = section == Section.SCREEN_TIME && (SessionBudget.lockedToday()
                || Settings.SESSION_BUDGET_WAIT_TO_LOOSEN.savedValue());
        if (budgetHeld) {
            SettingsActionBanner.showNotice(activity, L10n.f(activity,
                    "Today's budget is locked. This can be changed again at %1$s.",
                    SessionLockOverlay.resetTimeLabel()));
            return;
        }
        java.util.Map<Setting<?>, Object> before = new java.util.LinkedHashMap<>();
        for (Preference row : allRows(menu)) {
            boolean choice = row instanceof android.preference.TwoStatePreference
                    || row instanceof ChoicePreference || row instanceof android.preference.ListPreference;
            String key = row.getKey();
            if (!choice || key == null || key.equals(BaseSettings.PAUSED.key)
                    || key.equals(BaseSettings.SAFE_MODE.key)) continue;
            Setting<?> setting = Setting.getSettingFromPath(key);
            if (setting == null || java.util.Objects.equals(setting.savedValue(), setting.defaultValue)) continue;
            before.put(setting, setting.savedValue());
        }
        if (before.isEmpty()) {
            SettingsActionBanner.showNotice(activity, L10n.t(activity, "This page is already at its defaults"));
            return;
        }
        for (Setting<?> setting : before.keySet()) setting.resetToDefault();
        onSettingsBatchChanged(before);
        SettingsActionBanner.showUndo(activity, L10n.t(activity, "Page reset to defaults"), () -> {
            java.util.Map<Setting<?>, Object> undone = new java.util.LinkedHashMap<>();
            for (java.util.Map.Entry<Setting<?>, Object> entry : before.entrySet()) {
                undone.put(entry.getKey(), entry.getKey().savedValue());
                put(entry.getKey(), entry.getValue());
            }
            onSettingsBatchChanged(undone);
        });
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void put(Setting setting, Object value) {
        setting.save(value);
    }
}
