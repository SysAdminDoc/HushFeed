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
import app.morphe.extension.tiktok.inbox.VideoLikes;
import app.morphe.extension.tiktok.settings.L10n;

/** Forgets who liked your videos (#879) at once, with a toast and no question first. */
@SuppressWarnings("deprecation")
public final class ClearVideoLikesPreference extends Preference implements ImmediateAction {
    /** The row's key, so the settings search can index it; no Setting has it. */
    static final String KEY = "action_clear_video_likes";

    @Override public boolean actsOnTap() {
        return true;
    }

    public ClearVideoLikesPreference(Context context) {
        super(context);
        setKey(KEY);
        setTitle(L10n.t(context, "Clear the kept likes"));
        setSummary(L10n.t(context, "Forgets everyone kept so far, on every video."));
        setOnPreferenceClickListener(preference -> {
            if (VideoLikes.isEmpty(context)) {
                Utils.showToastShort(L10n.t(context, "No likes are kept"));
                return true;
            }
            VideoLikes.clear(context);
            Utils.showToastShort(L10n.t(context, "Kept likes cleared"));
            return true;
        });
    }

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
