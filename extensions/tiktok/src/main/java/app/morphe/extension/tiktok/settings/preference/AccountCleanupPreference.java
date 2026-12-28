/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.view.View;

import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.privacy.AccountCleanup;
import app.morphe.extension.tiktok.privacy.AccountCleanupSources.Kind;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * One of the Privacy page's removals (#332). A tap starts a short countdown with Cancel rather
 * than asking first; the removal then runs in the background with a count and Stop.
 */
@SuppressWarnings("deprecation")
public final class AccountCleanupPreference extends Preference implements ImmediateAction {
    static final String REPOSTS_KEY = "action_remove_reposts";
    static final String LIKES_KEY = "action_remove_likes";
    static final String FAVORITES_KEY = "action_clear_favorites";
    static final String COMMENTS_KEY = "action_remove_comments";
    static final String UNFOLLOW_KEY = "action_unfollow_not_following_back";
    static final String UNFOLLOW_ALL_EXCEPT_KEY = "action_unfollow_all_except";
    static final String NOTIFICATIONS_KEY = "action_remove_notifications";

    @Override public boolean actsOnTap() {
        return true;
    }

    /** Unfollow everyone except the accounts picked to keep (#839). */
    public static AccountCleanupPreference unfollowAllExcept(Context context) {
        return new AccountCleanupPreference(context);
    }

    private AccountCleanupPreference(Context context) {
        super(context);
        setKey(UNFOLLOW_ALL_EXCEPT_KEY);
        setTitle(L10n.t(context, "Unfollow everyone except the ones you keep"));
        setSummary(L10n.t(context, "Lists everyone you follow so you can pick who to keep, then "
                + "unfollows the rest one at a time."));
        setOnPreferenceClickListener(preference -> {
            AccountCleanup.startUnfollowAllExcept(context);
            return true;
        });
    }

    public AccountCleanupPreference(Context context, Kind kind) {
        super(context);
        // A key so the settings search can index this row; no Setting has it.
        switch (kind) {
            case REPOSTS:
                setKey(REPOSTS_KEY);
                setTitle(L10n.t(context, "Remove all reposts"));
                setSummary(L10n.t(context, "Removes every repost from your account one after another."));
                break;
            case LIKES:
                setKey(LIKES_KEY);
                setTitle(L10n.t(context, "Remove all likes"));
                setSummary(L10n.t(context, "Unlikes every video one after another. A date range goes by the "
                        + "video's post date."));
                break;
            case COMMENTS:
                setKey(COMMENTS_KEY);
                setTitle(L10n.t(context, "Remove all comments"));
                setSummary(L10n.t(context, "Deletes every comment you've posted one after another."));
                break;
            case NOTIFICATIONS_AND_SYSTEM:
                setKey("action_remove_activity_and_system_notifications");
                setTitle(L10n.t(context, "Remove Activity and system notifications"));
                setSummary(L10n.t(context, "Delete notifications from both lists in this account. "
                        + "This also removes them on your other devices."));
                break;
            case NOTIFICATIONS:
                setKey(NOTIFICATIONS_KEY);
                setTitle(L10n.t(context, "Remove all notifications"));
                setSummary(L10n.t(context, "Deletes every notification on your Activity page one after another."));
                break;
            case NOT_FOLLOWING_BACK:
                setKey(UNFOLLOW_KEY);
                setTitle(L10n.t(context, "Unfollow accounts that don't follow you back"));
                setSummary(L10n.t(context, "Check who doesn't follow you back, then pick who to unfollow."));
                break;
            default:
                setKey(FAVORITES_KEY);
                setTitle(L10n.t(context, "Clear Favorites"));
                setSummary(L10n.t(context, "Removes every video from Favorites one after another. A date "
                        + "range goes by the video's post date."));
                break;
        }
        setOnPreferenceClickListener(preference -> {
            if (kind == Kind.NOT_FOLLOWING_BACK) {
                AccountCleanup.startUnfollow(context);
            } else {
                AccountCleanup.start(context, kind);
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
