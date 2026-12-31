/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.PreferenceGroup;
import android.preference.SwitchPreference;
import android.view.View;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.settings.AccountProfiles;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.Utils;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Separate settings for the signed-in account (#864). On, the account keeps its own copy of
 * Hushfeed's settings, starting from what's set now, and what changes while it's signed in stays
 * with it. Off, it goes back to the shared settings and its copy is deleted. Signed out, the row is
 * greyed with the reason.
 *
 * <p>The settings are swapped as TikTok starts ({@link AccountProfiles}). Switching accounts inside
 * TikTok doesn't restart it, so while the live settings belong to someone other than the account
 * signed in now, the green restart button says whose settings the restart loads.
 */
@SuppressWarnings("deprecation")
public final class AccountSettingsPreference extends SwitchPreference {
    public static final String KEY = "hushfeed_account_settings";
    /** The restart owed while the live settings aren't the signed-in account's. */
    public static final String RESTART_KEY = "hushfeed_account_restart";

    static final String TITLE = "Separate settings for @%1$s";
    static final String TITLE_UNNAMED = "Separate settings for this account";
    static final String SUMMARY = "Keeps a copy of Hushfeed's settings just for this account, starting "
            + "from what's set now. Other accounts keep the shared settings.";
    static final String SIGNED_OUT = "Sign in to TikTok to give an account its own settings.";
    static final String FAILED = "Couldn't save this account's settings. Try again.";
    static final String RESTART_TO_ACCOUNT = "Restart to use @%1$s's settings";
    static final String RESTART_TO_UNNAMED = "Restart to use this account's settings";
    static final String RESTART_TO_SHARED = "Restart to use the shared settings";

    AccountSettingsPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setOnPreferenceChangeListener((preference, value) -> toggle(Boolean.TRUE.equals(value)));
        applyState();
    }

    /** The row, at the top of the Backup and restore page. */
    static void addTo(TikTokPreferenceFragment fragment, PreferenceGroup group) {
        group.addPreference(new AccountSettingsPreference(fragment.getActivity()));
    }

    private boolean toggle(boolean on) {
        Context context = getContext();
        String uid = signedInUid(context);
        if (uid == null || uid.isEmpty()) {
            applyState();
            return false;
        }
        boolean saved = on
                ? AccountProfiles.turnOn(context, uid, handleOf(context, uid))
                : AccountProfiles.turnOff(context, uid);
        if (!saved) {
            SettingsActionBanner.showNotice(context, L10n.t(context, FAILED));
            return false;
        }
        // Off while this account's settings are live owes the restart that loads the shared ones.
        if (owes(context)) {
            TikTokPreferenceFragment.noteFileRestartPending(RESTART_KEY);
        } else {
            TikTokPreferenceFragment.noteFileRestartSettled(RESTART_KEY);
        }
        return true;
    }

    private void applyState() {
        Context context = getContext();
        String uid = signedInUid(context);
        boolean signedIn = uid != null && !uid.isEmpty();
        String handle = signedIn ? handleOf(context, uid) : null;
        super.setTitle(handle != null ? L10n.f(context, TITLE, handle) : L10n.t(context, TITLE_UNNAMED));
        super.setSummary(L10n.t(context, signedIn ? SUMMARY : SIGNED_OUT));
        setChecked(signedIn && AccountProfiles.hasOwn(context, uid));
        setEnabled(signedIn);
        if (signedIn) AccountProfiles.rememberHandle(context, uid, handle);
    }

    @Override
    protected void onBindView(View view) {
        applyState();
        super.onBindView(view);
        Utils.setTitleAndSummaryColor(view);
    }

    /**
     * Owes the restart while the live settings belong to someone other than the account signed in
     * now, after TikTok's own Switch account, and takes it back once they match. Called as a
     * settings page comes back to the front.
     */
    public static void refreshOwed(Context context) {
        if (context == null) return;
        if (owes(context)) AbstractPreferenceFragment.restartPending.add(RESTART_KEY);
        else AbstractPreferenceFragment.restartPending.remove(RESTART_KEY);
    }

    private static boolean owes(Context context) {
        return AccountProfiles.inUse(context) && AccountProfiles.owed(context, signedInUid(context)) != null;
    }

    /**
     * What the restart button says while the restart loads another account's settings, or null
     * when the restart owes nothing to an account.
     */
    @Nullable
    static String restartText(Context context) {
        if (context == null || !AbstractPreferenceFragment.restartPending.contains(RESTART_KEY)) return null;
        String target = AccountProfiles.owed(context, signedInUid(context));
        if (target == null) return null;
        if (AccountProfiles.GLOBAL.equals(target)) return L10n.t(context, RESTART_TO_SHARED);
        String handle = handleOf(context, target);
        return handle != null ? L10n.f(context, RESTART_TO_ACCOUNT, handle) : L10n.t(context, RESTART_TO_UNNAMED);
    }

    /**
     * The signed-in account's uid, {@link AccountProfiles#SIGNED_OUT}, or null when it can't be
     * told. TikTok Lite has no account service under the name TikTok's has, so TikTok's own record
     * of the account answers there.
     */
    @Nullable
    static String signedInUid(Context context) {
        String id = SignedInUser.id();
        if (id != null) return id;
        if (SignedInUser.confirmedGuest()) return AccountProfiles.SIGNED_OUT;
        return AccountProfiles.startUid(context);
    }

    /** [uid]'s handle: TikTok's own while it's the signed-in account, else the one saved for it. */
    @Nullable
    private static String handleOf(Context context, String uid) {
        if (uid.equals(SignedInUser.id())) {
            String handle = SignedInUser.handle();
            if (handle != null) return handle;
        }
        return AccountProfiles.handle(context, uid);
    }
}
