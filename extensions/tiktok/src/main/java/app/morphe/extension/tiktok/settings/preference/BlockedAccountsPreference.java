/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.navigation.ProfileTabWatchHistory;
import app.morphe.extension.tiktok.settings.L10n;

/** TikTok owns the list, its row actions and the account checks for each unblock. */
@SuppressWarnings("deprecation")
public final class BlockedAccountsPreference extends Preference {
    public BlockedAccountsPreference(Context context) {
        super(context);
        setKey("action_blocked_accounts");
        setPersistent(false);
        setTitle(L10n.t(context, "Blocked accounts"));
        setSummary(L10n.t(context, "Open TikTok's list to unblock one account at a time."));
        setOnPreferenceClickListener(row -> {
            if (SignedInUser.id() == null) {
                SettingsActionBanner.showNotice(context, L10n.t(context, "Sign in to TikTok first"));
                return true;
            }
            try {
                ProfileTabWatchHistory.openRoute(context, "aweme://blocklist");
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Logger.printException(() -> "Couldn't open TikTok's blocked accounts", error);
                SettingsActionBanner.showNotice(context, L10n.t(context, "Settings couldn't open"));
            }
            return true;
        });
    }
}
