/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;

import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.privacy.ProfileViewHistory;
import app.morphe.extension.tiktok.settings.L10n;

/** The visit cutoff belongs to the signed-in account and never changes TikTok's list. */
@SuppressWarnings("deprecation")
public final class ProfileViewHistoryPreference extends Preference implements ImmediateAction {
    public ProfileViewHistoryPreference(Context context, boolean restore) {
        super(context);
        setPersistent(false);
        if (restore) {
            setKey("action_restore_profile_views");
            setTitle(L10n.t(context, "Restore profile views"));
            setSummary(L10n.t(context, "Show past visits that TikTok still has for this account."));
        } else {
            setKey("action_clear_profile_views");
            setTitle(L10n.t(context, "Clear profile views on this phone"));
            setSummary(L10n.t(context, "Hide past visits for this account. New visits still appear."));
        }
        setOnPreferenceClickListener(row -> {
            boolean changed = restore ? ProfileViewHistory.restore() : ProfileViewHistory.clear();
            SettingsActionBanner.showNotice(context, changed
                    ? L10n.t(context, "Reopen Profile views to see the change")
                    : L10n.t(context, "Sign in to change profile views"));
            return true;
        });
    }

    @Override public boolean actsOnTap() { return true; }
}
