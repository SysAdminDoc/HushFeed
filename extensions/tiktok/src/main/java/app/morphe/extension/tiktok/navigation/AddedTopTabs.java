/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Tabs TikTok didn't put above the feed, added to that row (#867). TikTok has a tab for each of
 * them and shows it by country and account. It makes the row from a finished list in one method,
 * whichever of its layouts the list came from, and {@link #addTo} puts the tabs asked for in front
 * there. Feed tabs to keep can move them once TikTok has shown them.
 *
 * <p>Community and Shop can also be in the bottom bar, and TikTok gives each a place in one of the two
 * rows. A bottom tab asked for wins, and a tab asked for here leaves the bottom bar otherwise;
 * {@link DiscoverTab} gives TikTok those answers.
 */
public final class AddedTopTabs {
    private enum Tab {
        COMMUNITY(DiscoverTab.EXPLORE, NavigationTabOptions.EXPLORE, Settings.COMMUNITY_TOP_TAB),
        SHOP(DiscoverTab.MALL, NavigationTabOptions.MALL, Settings.SHOP_TOP_TAB),
        STEM("stem", NavigationTabOptions.STEM, Settings.STEM_TOP_TAB),
        SERIES("drama", NavigationTabOptions.SERIES, Settings.SERIES_TOP_TAB),
        NEARBY("nearby", NavigationTabOptions.NEARBY, Settings.NEARBY_TOP_TAB);

        /** What TikTok's layout calls the tab, and what the feed tab filter does. */
        final String layoutKey;
        final String filterKey;
        final BooleanSetting wanted;

        Tab(String layoutKey, String filterKey, BooleanSetting wanted) {
            this.layoutKey = layoutKey;
            this.filterKey = filterKey;
            this.wanted = wanted;
        }

        boolean asked() {
            return wanted.get() && !DiscoverTab.asksFor(layoutKey);
        }
    }

    private AddedTopTabs() {
    }

    /** Whether the switches ask for the tab with this layout key above the feed. */
    static boolean asksFor(String layoutKey) {
        for (Tab tab : Tab.values()) if (tab.layoutKey.equals(layoutKey)) return tab.asked();
        return false;
    }

    static boolean asksForAny() {
        for (Tab tab : Tab.values()) if (tab.asked()) return true;
        return false;
    }

    /** Whether the feed tab filter keeps this tab whatever its list says, since a switch asked for it. */
    static boolean keeps(String filterKey) {
        for (Tab tab : Tab.values()) if (tab.filterKey.equals(filterKey)) return tab.asked();
        return false;
    }

    /** TikTok's own list of top tabs, right before it makes the row from it. */
    @SuppressWarnings({"unused", "unchecked"})
    public static void addTo(Object maker, List<?> made) {
        try {
            if (made == null || made.isEmpty() || !asksForAny()) return;
            List<Object> tabs = (List<Object>) made;
            StringBuilder report = new StringBuilder("Top tabs asked for:");
            Tab[] all = Tab.values();
            // Each goes in front, so the last comes first and the row reads in the order above.
            for (int index = all.length - 1; index >= 0; index--) {
                Tab tab = all[index];
                if (!tab.asked()) continue;
                String said;
                // One tab that fails doesn't take the others with it.
                try {
                    said = add(maker, tab, tabs);
                } catch (Throwable problem) {
                    Logger.printException(() -> "Top tabs: could not add " + tab.layoutKey, problem);
                    said = "failed with " + problem;
                }
                report.append(' ').append(tab.layoutKey).append(' ').append(said).append(',');
            }
            report.append(" row now");
            for (Object tab : tabs) report.append(' ').append(keyOf(tab));
            Logger.printInfo(report::toString);
        } catch (Throwable problem) {
            Logger.printException(() -> "Top tabs: left TikTok's own row, without the extra ones", problem);
        }
    }

    private static String add(Object maker, Tab wanted, List<Object> tabs) {
        for (Object tab : tabs) if (wanted.filterKey.equals(keyOf(tab))) return "is TikTok's own";
        Object tab = topTab(maker, wanted.layoutKey);
        if (tab == null) return "isn't in TikTok's list";
        tabs.add(0, tab);
        return "added";
    }

    private static String keyOf(Object tab) {
        return NavigationTabOptions.normalizeRuntimeTag(NavigationTabsFilter.getTag(tab));
    }

    /** TikTok's top tab with this layout key, or null. The patch writes the body. */
    private static Object topTab(Object maker, String key) {
        return tabsForTests == null ? null : tabsForTests.tab(key);
    }

    /** Stands in for the patched body in a test. */
    static DiscoverTab.TabFinder tabsForTests;
}
