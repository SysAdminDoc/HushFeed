/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.view.View;

import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.profile.LocalOtherProfileEditor;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Opens the editor for the display name and username only this phone shows on your own profile
 * (#814). TikTok keeps the real ones, so everyone else sees those.
 */
@SuppressWarnings("deprecation")
public final class MyProfileNamesPreference extends Preference implements ImmediateAction {
    public static final String KEY = "action_my_profile_names";

    @Override public boolean actsOnTap() {
        return true;
    }

    public MyProfileNamesPreference(Context context) {
        super(context);
        // A key so the settings search can index this row; no Setting has it.
        setKey(KEY);
        setTitle(L10n.t(context, "My name on this phone"));
        setSummary(L10n.t(context, "Show another display name or username on your own profile, only on this phone. Nothing is sent to TikTok, so everyone else still sees your real ones."));
        setOnPreferenceClickListener(preference -> {
            LocalOtherProfileEditor.editMine(context, getTitle(), getSummary(),
                    () -> TikTokPreferenceFragment.noteFileRestartPending(KEY));
            return true;
        });
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }
}
