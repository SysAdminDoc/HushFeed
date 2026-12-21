/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.PreferenceGroup;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.L10n;

/** Builds the expandable About menu on its first visit. */
@SuppressWarnings("deprecation")
final class AboutSettingsPage {
    private AboutSettingsPage() {}

    /** Set by tests, which see Utils' empty release version and so never a pending What's new. */
    private static volatile String releaseVersionForTests;

    static void setReleaseVersionForTests(String version) {
        releaseVersionForTests = version;
    }

    static String releaseVersion() {
        String forTests = releaseVersionForTests;
        return forTests != null ? forTests : Utils.getPatchesReleaseVersion();
    }

    static void addTo(Context context, PreferenceGroup screen, Runnable show, Runnable turnOff) {
        screen.addPreference(new BuildDetailsPreference(context));
        addReleaseNotes(context, screen);
        screen.addPreference(new MorpheTikTokAboutPreference(context));
        screen.addPreference(new LicensesPreference(context));
        screen.addPreference(RiskNoticePreference.againRow(context, show, turnOff));
    }

    private static void addReleaseNotes(Context context, PreferenceGroup screen) {
        String releaseVersion = releaseVersion();
        if (!ReleaseNotes.pending(context, releaseVersion)) return;
        SettingsMenuPreference notes = new SettingsMenuPreference(context, "What's new",
                L10n.f(context, "Changes in Hushfeed %1$s", ReleaseNotes.rowVersion(context, releaseVersion)),
                SettingsMenuPreference.Icon.NEWS, preference -> {
                    ReleaseNotes.show(context, releaseVersion, () -> screen.removePreference(preference));
                    return true;
                });
        notes.setKey(ReleaseNotes.KEY);
        // A row in About's card like the others there, not the old tile.
        notes.setCompact(true);
        screen.addPreference(notes);
    }
}
