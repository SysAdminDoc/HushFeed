/*
 * Copyright 2026 icysymmetra/tiktok-patches-for-morphe contributors
 * https://github.com/icysymmetra/tiktok-patches-for-morphe
 */
package app.morphe.extension.tiktok.settings.preference.categories;

import android.content.Context;
import android.preference.PreferenceScreen;

import app.morphe.extension.tiktok.navigation.StartPage;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.BottomBarEditorPreference;
import app.morphe.extension.tiktok.settings.preference.ChoicePreference;
import app.morphe.extension.tiktok.settings.preference.ColorPickPreference;
import app.morphe.extension.tiktok.settings.preference.InputTextPreference;
import app.morphe.extension.tiktok.settings.preference.TabSelectionPreference;
import app.morphe.extension.tiktok.settings.preference.TogglePreference;

@SuppressWarnings("deprecation")
public class FeedNavigationPreferenceCategory extends ConditionalPreferenceCategory {
    public FeedNavigationPreferenceCategory(Context context, PreferenceScreen screen) {
        super(context, screen);
        setTitle("Feed tabs");
    }

    /** Whether this page has anything on it. The row into it asks the same question. */
    public static boolean isAvailable() {
        return SettingsStatus.feedNavigationEnabled || SettingsStatus.bottomTabLabelsEnabled
                || SettingsStatus.discoverTabEnabled || SettingsStatus.bottomTabIconsEnabled
                || SettingsStatus.bottomBarHeightEnabled || SettingsStatus.liteFeedTabsEnabled
                || SettingsStatus.addedTopTabsEnabled;
    }

    @Override
    public boolean getSettingsStatus() {
        return isAvailable();
    }

    @Override
    public void addPreferences(Context context) {
        // TikTok Lite (#629) gets the two tab filters and its own Search tab (#860): its tab
        // lists are the only hooks it has here, and it never hides a lone For You's name.
        if (SettingsStatus.liteFeedTabsEnabled && !SettingsStatus.feedNavigationEnabled) {
            addLiteTabFilters(context);
            return;
        }
        addPreference(new TogglePreference(
                context,
                "Filter feed tabs",
                "Choose which feed tabs stay visible. If only For You is left, its tab name is "
                        + "hidden.",
                Settings.FEED_NAVIGATION
        ));
        addPreference(new TabSelectionPreference(
                context,
                Settings.FEED_NAVIGATION_TABS
        ));
        addPreference(new TogglePreference(
                context,
                "Block new feed tabs",
                "Hide tabs TikTok adds later unless you allow them.",
                Settings.FEED_NAVIGATION_BLOCK_NEW_TABS
        ));
        addPreference(new TogglePreference(
                context,
                "Hide the tab names above the feed",
                "The Following and For You names above the feed go away. Swiping between the feeds and the search button stay as they are.",
                Settings.HIDE_FEED_TAB_STRIP
        ));
        if (SettingsStatus.feedNavigationEnabled) {
            addPreference(new InputTextPreference(context, "For You tab name",
                    "Leave this blank to keep TikTok's name.", Settings.FOR_YOU_TAB_NAME));
            addPreference(new InputTextPreference(context, "Following tab name",
                    "Leave this blank to keep TikTok's name.", Settings.FOLLOWING_TAB_NAME));
            addPreference(new TogglePreference(context, "Black feed tab names",
                    "Show For You and Following in black.", Settings.BLACK_FEED_NAMES));
            addPreference(new TogglePreference(context, "Hide the line under the selected feed tab",
                    "The tab names stay visible.", Settings.HIDE_FEED_TAB_UNDERLINE));
        }
        // The video overlay pass draws it. That patch alone gives this page nothing else to show.
        if (SettingsStatus.videoOverlaysEnabled && isAvailable()) {
            addPreference(ColorPickPreference.own(context, "Feed tab name color",
                    "Colors Following, For You and the other names above the feed. The open tab stays brighter.",
                    Settings.COLOR_FEED_TABS));
        }
        addPreference(new BottomBarEditorPreference(context));
        if (SettingsStatus.bottomTabLabelsEnabled) {
            addPreference(ColorPickPreference.own(context, "Bottom bar color",
                    "Colors the icons and names in the bottom bar. The create button keeps its look.",
                    Settings.COLOR_BOTTOM_BAR));
        }
        // Left out on a build where the getter the bar's layout comes through wasn't found.
        if (SettingsStatus.discoverTabEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Friends in the top tabs",
                    "Friends moves up to the tabs at the top of the feed, next to Following, and Discover "
                            + "takes its spot in the bottom bar, the way TikTok lays it out in some countries. "
                            + "Your region and your feed stay as they are.",
                    Settings.FRIENDS_TOP_TAB
            ));
        }
        // Left out on a build where the method that makes the row from TikTok's list wasn't found.
        if (SettingsStatus.addedTopTabsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Community in the top tabs",
                    "Adds this tab above the feed. If it's in your bottom bar, it stays there.",
                    Settings.COMMUNITY_TOP_TAB
            ));
            addPreference(new TogglePreference(
                    context,
                    "Shop in the top tabs",
                    "Adds this tab above the feed. If it's in your bottom bar, it stays there.",
                    Settings.SHOP_TOP_TAB
            ));
            addPreference(new TogglePreference(
                    context,
                    "STEM in the top tabs",
                    "Adds this tab above the feed. What it shows depends on your region.",
                    Settings.STEM_TOP_TAB
            ));
            addPreference(new TogglePreference(
                    context,
                    "Drama and Series in the top tabs",
                    "Adds this tab above the feed. What it shows depends on your region.",
                    Settings.SERIES_TOP_TAB
            ));
            addPreference(new TogglePreference(
                    context,
                    "Nearby in the top tabs",
                    "Adds this tab above the feed. What it shows depends on your region.",
                    Settings.NEARBY_TOP_TAB
            ));
        }
        addPreference(new ChoicePreference(context, "Open TikTok on", Settings.START_PAGE,
                new String[]{"TikTok default", "For You", "Following", "Friends", "Discover", "Inbox", "Profile"},
                new String[]{StartPage.TIKTOK, StartPage.FOR_YOU, StartPage.FOLLOWING, StartPage.FRIENDS, StartPage.DISCOVER, StartPage.INBOX, StartPage.PROFILE}));
        // The start page's Back hook leaves from Home, so the row needs both of the patch's hooks.
        if (SettingsStatus.feedNavigationEnabled && SettingsStatus.exitWithOneBackEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Exit with one Back",
                    "Back on Home leaves TikTok right away, with no \"Tap again to exit\" message. From "
                            + "another tab, Back still takes you to Home first, or to the tab Open TikTok on picks.",
                    Settings.EXIT_WITH_ONE_BACK
            ));
        }
        addPreference(new TogglePreference(
                context,
                "Show TikTok's feed buttons",
                "Shows TikTok's play, pause, previous and next buttons on the feed. TikTok "
                        + "normally shows them only to people who use a screen reader. TikTok "
                        + "can see when you use them.",
                Settings.SHOW_FEED_BUTTONS
        ));
        addPreference(new TogglePreference(
                context,
                "Keep For You on a Home tap",
                "A tap on Home or on the For You tab while For You is showing no longer reloads it. "
                        + "The video you're on stays.",
                Settings.KEEP_FOR_YOU_ON_TAB_TAP
        ));
        addPreference(new TogglePreference(
                context,
                "Keep For You on a pull down",
                "Pulling down at the top of For You no longer reloads it.",
                Settings.KEEP_FOR_YOU_ON_PULL_DOWN
        ));
        addPreference(new TogglePreference(context, "Hide the floating Inbox count",
                "Hide the bubble above Inbox and keep the count on the tab.",
                Settings.HIDE_INBOX_BUBBLE));
        addPreference(new TogglePreference(
                context,
                "Hide the Tako bubble",
                "Hide the Tako AI bubble above the profile button or in the bottom corner of videos, "
                        + "the Ask bar under videos, "
                        + "the Ask Tako button on the search page, the Ask Tako tab on search results "
                        + "and the Tako bar above comments.",
                Settings.HIDE_TAKO_AI
        ));
    }

    private void addLiteTabFilters(Context context) {
        addPreference(new TogglePreference(
                context,
                "Filter feed tabs",
                "Choose which feed tabs stay visible. For You always stays.",
                Settings.FEED_NAVIGATION
        ));
        addPreference(new TabSelectionPreference(
                context,
                Settings.FEED_NAVIGATION_TABS
        ));
        addPreference(new TogglePreference(
                context,
                "Block new feed tabs",
                "Hide tabs TikTok adds later unless you allow them.",
                Settings.FEED_NAVIGATION_BLOCK_NEW_TABS
        ));
        addPreference(new TogglePreference(
                context,
                "Filter bottom tabs",
                "Choose which bottom tabs stay visible.",
                Settings.BOTTOM_NAVIGATION
        ));
        addPreference(new TabSelectionPreference(
                context,
                Settings.BOTTOM_NAVIGATION_TABS,
                true
        ));
        addPreference(new TogglePreference(
                context,
                "Block new bottom tabs",
                "Hide bottom tabs TikTok adds later unless you allow them.",
                Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS
        ));
        addPreference(new TogglePreference(
                context,
                "Search in place of Explore",
                "The Explore tab in the bottom bar turns into Search, and a tap opens the same page as the "
                        + "magnifier at the top.",
                Settings.LITE_SEARCH_TAB
        ));
    }
}
