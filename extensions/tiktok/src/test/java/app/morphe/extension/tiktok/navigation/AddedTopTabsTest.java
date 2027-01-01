/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.Settings;

/** Tabs TikTok left out of the row above the feed (#867), under the tags its own tabs carry on 48.4.2. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AddedTopTabsTest {
    /** Read after setUp has given Settings a context to load with. */
    private static BooleanSetting[] switches() {
        return new BooleanSetting[]{Settings.COMMUNITY_TOP_TAB, Settings.SHOP_TOP_TAB,
                Settings.STEM_TOP_TAB, Settings.SERIES_TOP_TAB, Settings.NEARBY_TOP_TAB,
                Settings.COMMUNITY_BOTTOM_TAB, Settings.SHOP_BOTTOM_TAB};
    }

    private static final Map<String, String> TAGS = new HashMap<>();

    static {
        TAGS.put("explore", "homepage_explore");
        TAGS.put("mall", "Shop");
        TAGS.put("stem", "Stem");
        TAGS.put("drama", "Drama");
        TAGS.put("nearby", "Nearby");
    }

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        tearDown();
        AddedTopTabs.tabsForTests = key -> new Tab(TAGS.get(key));
    }

    @After public void tearDown() {
        AddedTopTabs.tabsForTests = null;
        for (BooleanSetting each : switches()) each.resetToDefault();
        Settings.FEED_NAVIGATION.resetToDefault();
        Settings.FEED_NAVIGATION_TABS.resetToDefault();
        Settings.FEED_NAVIGATION_BLOCK_NEW_TABS.resetToDefault();
        Settings.FEED_NAVIGATION_OBSERVED_TABS.resetToDefault();
        Settings.FEED_TAB_ORDER.resetToDefault();
        NavigationTabsFilter.filterTopTabs(null);
    }

    @Test public void everyTabAskedForGoesInFrontOfTikToksOwn() {
        List<Object> row = row("Following", "For You");
        AddedTopTabs.addTo(null, row);
        assertEquals("nothing asked for", Arrays.asList("Following", "For You"), tags(row));

        for (int index = 0; index < 5; index++) switches()[index].save(true);
        AddedTopTabs.addTo(null, row);
        List<String> all = Arrays.asList("homepage_explore", "Shop", "Stem", "Drama", "Nearby", "Following", "For You");
        assertEquals(all, tags(row));
        AddedTopTabs.addTo(null, row);
        assertEquals("a second pass adds none twice", all, tags(row));
    }

    @Test public void aTabTikTokAlreadyShowsStaysWhereItIs() {
        Settings.STEM_TOP_TAB.save(true);
        List<Object> row = row("Following", "Stem", "For You");
        AddedTopTabs.addTo(null, row);
        assertEquals(Arrays.asList("Following", "Stem", "For You"), tags(row));
    }

    @Test public void aTabThatFailsOrIsMissingLeavesTheOthers() {
        for (int index = 0; index < 3; index++) switches()[index].save(true);
        AddedTopTabs.tabsForTests = key -> {
            if (key.equals("mall")) throw new IllegalStateException("no page");
            return key.equals("explore") ? null : new Tab(TAGS.get(key));
        };
        List<Object> row = row("Following", "For You");
        AddedTopTabs.addTo(null, row);
        assertEquals(Arrays.asList("Stem", "Following", "For You"), tags(row));

        AddedTopTabs.addTo(null, null);
        AddedTopTabs.addTo(null, Collections.emptyList());
        AddedTopTabs.addTo(null, Collections.unmodifiableList(row("For You")));
    }

    /** TikTok gives Community and Shop a place in one of the two rows, so the checks have to agree. */
    @Test public void communityAndShopAreInOneRowEach() {
        assertTrue("TikTok's own bottom tab stays", DiscoverTab.communityInBottomBar(true));
        Settings.COMMUNITY_TOP_TAB.save(true);
        Settings.SHOP_TOP_TAB.save(true);
        assertTrue(DiscoverTab.communityOnTop(false));
        assertFalse(DiscoverTab.communityInBottomBar(true));
        assertTrue(DiscoverTab.shopOnTop(false));
        assertFalse(DiscoverTab.shopInBottomBar(true));
        assertTrue(DiscoverTab.accountHasShop(false));
        assertFalse("TikTok's saved row has none of them", DiscoverTab.useSavedTabs(true));

        // Asked for in both rows, it stays in the bottom bar.
        Settings.COMMUNITY_BOTTOM_TAB.save(true);
        assertFalse(DiscoverTab.communityOnTop(true));
        assertTrue(DiscoverTab.communityInBottomBar(false));
        List<Object> row = row("For You");
        AddedTopTabs.addTo(null, row);
        assertEquals(Arrays.asList("Shop", "For You"), tags(row));
    }

    @Test public void theFeedTabListAndBlockNewTabsLeaveAnAddedTabAndTheOrderMovesIt() {
        Settings.FEED_NAVIGATION.save(true);
        Settings.FEED_NAVIGATION_TABS.save("HOT");
        Settings.FEED_NAVIGATION_OBSERVED_TABS.save("HOT");
        Settings.FEED_NAVIGATION_BLOCK_NEW_TABS.save(true);
        assertEquals(Arrays.asList("For You"), tags(NavigationTabsFilter.filterTopTabs(row("Stem", "Following", "For You"))));

        Settings.STEM_TOP_TAB.save(true);
        assertEquals(Arrays.asList("Stem", "For You"),
                tags(NavigationTabsFilter.filterTopTabs(row("Stem", "Following", "For You"))));
        Settings.FEED_TAB_ORDER.save("HOT,STEM");
        assertEquals(Arrays.asList("For You", "Stem"),
                tags(NavigationTabsFilter.filterTopTabs(row("Stem", "Following", "For You"))));
    }

    private static List<Object> row(String... tags) {
        List<Object> row = new ArrayList<>();
        for (String tag : tags) row.add(new Tab(tag));
        return row;
    }

    private static List<String> tags(List<?> row) {
        List<String> tags = new ArrayList<>();
        for (Object tab : row) tags.add(((Tab) tab).getTag());
        return tags;
    }

    public static final class Tab {
        private final String tag;

        Tab(String tag) {
            this.tag = tag;
        }

        public String getTag() {
            return tag;
        }
    }
}
