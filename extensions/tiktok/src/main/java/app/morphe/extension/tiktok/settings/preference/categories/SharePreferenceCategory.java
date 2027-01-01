/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference.categories;

import android.content.Context;
import android.preference.PreferenceScreen;

import app.morphe.extension.tiktok.feed.GlassSheets;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.ChoicePreference;
import app.morphe.extension.tiktok.settings.preference.InputTextPreference;
import app.morphe.extension.tiktok.settings.preference.NumberInputPreference;
import app.morphe.extension.tiktok.settings.preference.ShareActionChecklistPreference;
import app.morphe.extension.tiktok.settings.preference.ShareAppPickerPreference;
import app.morphe.extension.tiktok.settings.preference.TogglePreference;
import app.morphe.extension.tiktok.share.ShareSurface;

@SuppressWarnings("deprecation")
public final class SharePreferenceCategory extends ConditionalPreferenceCategory {
    public SharePreferenceCategory(Context context, PreferenceScreen screen) {
        super(context, screen);
        setTitle("Share sheet");
    }

    /** Whether this page has anything on it. The row into it asks the same question. */
    public static boolean isAvailable() {
        return SettingsStatus.shareSheetEnabled || SettingsStatus.duetStitchEnabled;
    }

    @Override
    public boolean getSettingsStatus() {
        return isAvailable();
    }

    @Override
    public void addPreferences(Context context) {
        if (SettingsStatus.shareSheetEnabled) {
            addPreference(new TogglePreference(context, "Hide sharing apps", "Hide the Share via row.", Settings.HIDE_SHARE_CHANNELS));
            addPreference(new TogglePreference(
                    context,
                    "Keep Repost",
                    "With Hide sharing apps on, Repost stays in the Share via row and only the apps go.",
                    Settings.KEEP_SHARE_REPOST
            ));
            addPreference(new TogglePreference(
                    context,
                    "Keep Copy link",
                    "With Hide sharing apps on, Copy link stays in the Share via row and only the apps go.",
                    Settings.KEEP_SHARE_COPY_LINK
            ));
            addPreference(new ShareAppPickerPreference(context));
            addPreference(new TogglePreference(context, "Hide video actions", "Hide the actions row of the share sheet.", Settings.HIDE_SHARE_ACTIONS));
            addPreference(new TogglePreference(
                    context,
                    "Hide Not interested",
                    "Removes Not interested from the share sheet, so a stray press can't change your For You feed.",
                    Settings.HIDE_SHARE_NOT_INTERESTED
            ));
            addPreference(new TogglePreference(context, "Block this creator", null, Settings.SHARE_BLOCK_AUTHOR));
            addPreference(new TogglePreference(context, "Open profile in the hold menu",
                    "Press and hold a video to go to the creator's profile, handy while Clear display hides the buttons.",
                    Settings.PROFILE_IN_HOLD_MENU));
            if (SettingsStatus.feedNavigationEnabled) {
                addPreference(new TogglePreference(context, "Switch feeds from the hold menu",
                        "Press and hold a video on For You to go to Following, or on Following to go back to For You, without leaving Clear display first.",
                        Settings.FEED_TAB_IN_HOLD_MENU));
            }
            addPreference(new TogglePreference(context, "Repeat a section from the hold menu",
                    "Press and hold a video to pick a start and an end. The video loops between them until you scroll away.",
                    Settings.REPEAT_IN_HOLD_MENU));
            addPreference(new TogglePreference(
                    context,
                    "Copy the link with one press on Share",
                    "A press on Share under a video copies its link instead of opening the share sheet. "
                            + "Press Share again right after to open the sheet.",
                    Settings.SHARE_TAP_COPIES_LINK
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the Send to row",
                    "Hide the row of friends at the top of the share sheet and in the menu a long press on a comment opens.",
                    Settings.HIDE_SHARE_CONTACTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide Send to new group",
                    "Hides the button that turns the people you picked into a new group chat. "
                            + "Send separately stays.",
                    Settings.HIDE_SHARE_NEW_GROUP
            ));
            addPreference(new ShareActionChecklistPreference(context, true));
            addPreference(new TogglePreference(context, "Open the long-press menu at full height", null,
                    Settings.LONG_PRESS_FULL_HEIGHT));
            addPreference(new NumberInputPreference(context, "Long-press actions in view",
                    "Choose how many actions to show at first. Zero keeps TikTok's layout. Full height takes priority.",
                    Settings.LONG_PRESS_VISIBLE_ACTIONS, "").zeroMeans("Default"));
            addPreference(new ShareActionChecklistPreference(context, false));
            addPreference(new TogglePreference(context, "Open Share at full height", null, Settings.SHARE_FULL_HEIGHT));
            // The labels are numbers with a percent sign in the shown language's own way, as on
            // Comment sheet height, so they need no table entry.
            String[] shares = {"off", "40", "50", "60", "70", "80", "90"};
            String[] labels = new String[shares.length];
            labels[0] = "TikTok's height";
            java.text.NumberFormat percent = java.text.NumberFormat.getPercentInstance(
                    app.morphe.extension.tiktok.settings.L10n.shownLocale(context));
            for (int i = 1; i < shares.length; i++) {
                labels[i] = percent.format(Integer.parseInt(shares[i]) / 100.0);
            }
            addPreference(new ChoicePreference(context, "Share sheet height", Settings.SHARE_SHEET_HEIGHT,
                    labels, shares)
                    .withNote("How much of the screen Share opens at. Open Share at full height wins while it's on."));
            addPreference(new TogglePreference(context, "Compact Share sheet",
                    "Hides the bar above the rows, with the title, the search and the close button. Use Back or swipe down to close Share.",
                    Settings.SHARE_COMPACT));
            if (GlassSheets.canAdjustShare()) {
                addPreference(new NumberInputPreference(
                        context,
                        "Share sheet opacity",
                        "Lower this to see the video behind Share and the long-press menu. At 100 they keep their usual look.",
                        Settings.SHARE_SHEET_OPACITY, "%1$s%%"
                ).withSlider());
                addPreference(new NumberInputPreference(
                        context,
                        "Share sheet blur",
                        "Blurs the screen behind Share and the long-press menu, more as you raise it. If "
                                + "Share sheet opacity is at 100, the sheet turns a little see-through while "
                                + "this is above 0. Needs Android 12 and up.",
                        Settings.SHARE_SHEET_BLUR, "%1$s%%"
                ).withSlider().zeroMeansOff());
            }
            addPreference(new NumberInputPreference(context, "Share actions in view",
                    "Choose how many actions to show at first, or as many as fit side by side. "
                            + "Zero keeps TikTok's layout. Full height takes priority.",
                    Settings.SHARE_VISIBLE_ACTIONS, "").zeroMeans("Default"));
            addPreference(new ShareActionChecklistPreference(context));
            addPreference(new ShareActionChecklistPreference(context, ShareSurface.PROFILE));
            addPreference(new ShareActionChecklistPreference(context, ShareSurface.LIVE));
            addPreference(new InputTextPreference(
                    context,
                    "Hide people and options by name",
                    "Separate names with commas, exactly as the share sheet shows them. These "
                            + "can be friends in the Send to row, apps such as Facebook, or "
                            + "actions such as Create group or Repost. The words copy, save and "
                            + "dislike also work before the sheet has opened.",
                    Settings.SHARE_HIDDEN_ITEMS
            ));
        }
        // Duet and Stitch are entries in this sheet. The switch was on App's Player card.
        if (SettingsStatus.duetStitchEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Allow Duet and Stitch anyway",
                    "Shows the Duet and Stitch options even when the creator turned them off. "
                            + "TikTok may still refuse to accept the result.",
                    Settings.ALLOW_DUET_AND_STITCH
            ));
            addPreference(new TogglePreference(
                    context,
                    "Allow Add to Story anyway",
                    "Shows Add to Story in the share sheet and on stories even when the creator "
                            + "turned off content reuse. TikTok may still refuse to post it.",
                    Settings.ALLOW_ADD_TO_STORY
            ));
        }
    }
}
