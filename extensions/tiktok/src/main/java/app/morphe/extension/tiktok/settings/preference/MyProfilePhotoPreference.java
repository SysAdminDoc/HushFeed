/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.view.View;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.profile.LocalOtherProfileEditor;
import app.morphe.extension.tiktok.profile.LocalOtherProfiles;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Picks, or removes, a picture that only this phone shows as your own profile photo (#814). It's
 * kept in TikTok's private files and never uploaded, so everyone else still sees your real one.
 */
@SuppressWarnings("deprecation")
public final class MyProfilePhotoPreference extends Preference implements ImmediateAction {
    public static final String PICK_KEY = "action_pick_my_profile_photo";
    public static final String REMOVE_KEY = "action_remove_my_profile_photo";

    @Override public boolean actsOnTap() {
        return true;
    }

    public MyProfilePhotoPreference(Context context, boolean remove) {
        super(context);
        // A key so the settings search can index this row; no Setting has it.
        setKey(remove ? REMOVE_KEY : PICK_KEY);
        if (remove) {
            setTitle(L10n.t(context, "Remove my photo on this phone"));
            setSummary(L10n.t(context, "Your real profile photo shows again on this phone."));
        } else {
            setTitle(L10n.t(context, "My profile photo on this phone"));
            setSummary(L10n.t(context, "Pick a picture to show as your profile photo, only on this phone. It's never uploaded, so everyone else still sees your real one."));
        }
        setOnPreferenceClickListener(preference -> {
            if (!remove) {
                LocalOtherProfileEditor.pickMine(context);
            } else if (LocalOtherProfiles.removeMine(context)) {
                Utils.showToastShort(L10n.t(context, "Your real photo is back"));
            } else {
                Utils.showToastShort(L10n.t(context, "Nothing to remove"));
            }
            return true;
        });
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }
}
