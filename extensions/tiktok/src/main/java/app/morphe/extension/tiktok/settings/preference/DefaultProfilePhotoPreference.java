/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.view.View;

import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.download.DefaultProfilePhoto;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Saves TikTok's default profile picture to Pictures/Hushfeed, to pick with Change photo, then
 * Upload photo (#815). It's the way back for a Change photo screen the sheet row doesn't reach.
 */
@SuppressWarnings("deprecation")
public final class DefaultProfilePhotoPreference extends Preference implements ImmediateAction {
    public static final String KEY = "action_save_default_profile_photo";

    @Override public boolean actsOnTap() {
        return true;
    }

    public DefaultProfilePhotoPreference(Context context) {
        super(context);
        // A key so the settings search can index this row; no Setting has it.
        setKey(KEY);
        setTitle(L10n.t(context, "Save the default photo"));
        setSummary(L10n.t(context, "Save TikTok's plain gray profile picture to Pictures/Hushfeed. Pick it with Change photo, then Upload photo, to put it back as your photo."));
        setOnPreferenceClickListener(preference -> {
            DefaultProfilePhoto.saveToGallery(context);
            return true;
        });
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }
}
