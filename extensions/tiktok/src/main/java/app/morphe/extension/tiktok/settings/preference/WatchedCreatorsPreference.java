/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.preference.Preference;

import java.util.List;

import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.download.CreatorArchive;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * The creators Archive new posts watches for the signed-in account, from this phone's list alone.
 * A tap opens that creator's profile in TikTok, where the share sheet has Save new posts and Stop
 * watching.
 */
@SuppressWarnings("deprecation")
public final class WatchedCreatorsPreference extends Preference {
    static final String KEY = "action_watched_creators";

    public WatchedCreatorsPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, "Watched creators"));
        setSummary(L10n.t(context, "Tap a creator you watch to open their profile."));
        setOnPreferenceClickListener(row -> {
            show(getContext());
            return true;
        });
    }

    static void show(Context window) {
        String owner = SignedInUser.id();
        if (owner == null) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "Sign in to TikTok first"));
            return;
        }
        List<CreatorArchive.Watched> watched = CreatorArchive.watched(window.getApplicationContext(), owner);
        if (watched.isEmpty()) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "You aren't watching anyone yet"));
            return;
        }
        CharSequence[] names = new CharSequence[watched.size()];
        for (int index = 0; index < names.length; index++) names[index] = watched.get(index).name();
        AlertDialog dialog = new AlertDialog.Builder(window)
                .setTitle(L10n.t(window, "Watched creators"))
                .setItems(names, (ignored, which) -> CreatorArchive.open(window, watched.get(which)))
                .setNegativeButton(L10n.t(window, "Cancel"), null)
                .show();
        SettingsUi.styleStandardAlertDialog(dialog);
    }
}
