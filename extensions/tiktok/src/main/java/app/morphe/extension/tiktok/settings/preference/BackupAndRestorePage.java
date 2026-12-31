/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import android.preference.PreferenceGroup;

/** Search indexes the actions without adding the visible section heading. */
@SuppressWarnings("deprecation")
final class BackupAndRestorePage {
    private BackupAndRestorePage() {}

    static void addTo(TikTokPreferenceFragment fragment, PreferenceGroup group) {
        group.addPreference(new SectionHeadingPreference(fragment.getActivity(), "Your settings"));
        addActions(fragment, group);
    }

    static void addActions(TikTokPreferenceFragment fragment, PreferenceGroup group) {
        // First, since the rows after it back up, restore and reset the settings it says are in use (#864).
        AccountSettingsPreference.addTo(fragment, group);
        SettingsBackupPreference.addTo(fragment, group);
        FeedPresetsPreference.addTo(fragment, group);
    }
}
