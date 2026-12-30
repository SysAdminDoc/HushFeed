package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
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
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DiscoverTabTest {
    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.DISCOVER_BOTTOM_TAB.save(true);
        Settings.FRIENDS_TOP_TAB.save(true);
    }

    @After public void tearDown() {
        Settings.DISCOVER_BOTTOM_TAB.save(false);
        Settings.FRIENDS_TOP_TAB.save(false);
        Settings.COMMUNITY_BOTTOM_TAB.save(false);
        Settings.SHOP_BOTTOM_TAB.save(false);
    }

    /** The US bottom bar with the row of tabs along the top that the test account gets. */
    private static TabConfig usLayoutUnder(String... topKeys) {
        return new TabConfig(usLayout().bottomTab, topRow(topKeys).topTab);
    }

    /** The names hookdetails prints for the Community family on a phone. */
    private static java.util.Collection<?> communityBound() {
        return bound(DiscoverTab.COMMUNITY_FAMILY);
    }

    private static java.util.Collection<?> bound(String name) {
        Map<?, ?> families = ReflectionHelpers.getStaticField(HookStatus.class, "FAMILIES");
        Object family = families.get(name);
        return family == null ? Collections.emptyList() : ReflectionHelpers.getField(family, "bound");
    }

    /** TikTok's Community tab turns its bottom button on when a spot lists "explore" (#558). */
    @Test public void communityAloneTakesTheSecondSpotAndLeavesTheTopRow() {
        Settings.DISCOVER_BOTTOM_TAB.save(false);
        Settings.FRIENDS_TOP_TAB.save(false);
        Settings.COMMUNITY_BOTTOM_TAB.save(true);

        for (String key : Arrays.asList(
                DiscoverTab.GATE_KEY, DiscoverTab.OLDER_GATE_KEY, DiscoverTab.FRAME_GATE_KEY)) {
            TabConfig config = usLayoutUnder("live", "explore", "following", "hot");
            ArrayList<BottomTab> home = config.bottomTab.get("0");

            assertSame(key, config, DiscoverTab.apply(key, config));

            assertEquals(key, Arrays.asList("0", "1", "2", "3", "4"), new ArrayList<>(config.bottomTab.keySet()));
            List<BottomTab> second = config.bottomTab.get("1");
            assertEquals(key, 1, second.size());
            assertEquals(key, "explore", second.get(0).bottomTabKey);
            assertNull(key, second.get(0).filterRules);
            assertSame(key, home, config.bottomTab.get("0"));
            assertEquals(key, Arrays.asList("live", "following", "hot"), keys(config));
        }
        assertTrue(communityBound().contains("bottom bar"));
        assertTrue(communityBound().contains("top row"));
    }

    @Test public void aSecondCommunityPassLeavesTheSameTabInPlace() {
        Settings.COMMUNITY_BOTTOM_TAB.save(true);
        TabConfig config = usLayoutUnder("explore", "hot");
        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);
        BottomTab first = config.bottomTab.get("1").get(0);

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertSame(first, config.bottomTab.get("1").get(0));
        assertEquals(Arrays.asList("friends", "hot"), keys(config));
    }

    /** Only one tab fits the spot, and Community is the one asked for by name. Friends still goes on top. */
    @Test public void communityWinsTheSpotOverDiscover() {
        Settings.COMMUNITY_BOTTOM_TAB.save(true);
        TabConfig config = usLayoutUnder("explore", "following", "hot");

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertEquals(1, config.bottomTab.get("1").size());
        assertEquals("explore", config.bottomTab.get("1").get(0).bottomTabKey);
        assertEquals(Arrays.asList("friends", "following", "hot"), keys(config));
    }

    @Test public void theCommunitySwitchOffLeavesItOnTop() {
        TabConfig config = usLayoutUnder("explore", "following", "hot");

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertEquals("discover", config.bottomTab.get("1").get(0).bottomTabKey);
        assertEquals(Arrays.asList("explore", "friends", "following", "hot"), keys(config));
    }

    @Test public void aReadOnlyMapGetsCommunityInACopy() {
        Settings.COMMUNITY_BOTTOM_TAB.save(true);
        Map<String, ArrayList<BottomTab>> sent = usLayout().bottomTab;
        TabConfig locked = new TabConfig(Collections.unmodifiableMap(sent));

        DiscoverTab.apply(DiscoverTab.GATE_KEY, locked);

        assertNotSame(sent, locked.bottomTab);
        assertEquals(5, locked.bottomTab.size());
        assertEquals("explore", locked.bottomTab.get("1").get(0).bottomTabKey);
    }

    @Test public void communityTakesFriendsOutOfTheBottomBarAndSkipsTheSavedTabs() {
        Settings.DISCOVER_BOTTOM_TAB.save(false);
        Settings.FRIENDS_TOP_TAB.save(false);
        Settings.COMMUNITY_BOTTOM_TAB.save(true);

        assertFalse(DiscoverTab.friendsInBottomBar(true));
        assertFalse("the fast start would bring back last run's bar", DiscoverTab.useSavedTabs(true));

        Settings.COMMUNITY_BOTTOM_TAB.save(false);
        assertTrue(DiscoverTab.friendsInBottomBar(true));
        assertTrue(DiscoverTab.useSavedTabs(true));
    }

    @Test public void theBottomFilterKeepsCommunityWhileTheSwitchIsOn() {
        Settings.DISCOVER_BOTTOM_TAB.save(false);
        Settings.FRIENDS_TOP_TAB.save(false);
        Settings.COMMUNITY_BOTTOM_TAB.save(true);
        Settings.BOTTOM_NAVIGATION.save(true);
        Settings.BOTTOM_NAVIGATION_TABS.save("HOME,PROFILE");
        Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.save("HOME,PROFILE," + DiscoverTab.COMMUNITY_FILTER_KEY);
        Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.save(true);
        try {
            NavigationTabsFilterTest.BottomTab home = new NavigationTabsFilterTest.BottomTab("home");
            NavigationTabsFilterTest.BottomTab community = new NavigationTabsFilterTest.BottomTab("homepage_explore");
            NavigationTabsFilterTest.BottomTab profile = new NavigationTabsFilterTest.BottomTab("me");
            List<?> tabs = Arrays.asList(home, community, profile);

            assertEquals(Arrays.asList(home, community, profile), NavigationTabsFilter.filterBottomTabs(tabs));

            Settings.COMMUNITY_BOTTOM_TAB.save(false);
            assertEquals(Arrays.asList(home, profile), NavigationTabsFilter.filterBottomTabs(tabs));
        } finally {
            Settings.BOTTOM_NAVIGATION.save(false);
            Settings.BOTTOM_NAVIGATION_TABS.save(BottomNavigationTabOptions.defaultEnabledKeys());
            Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.save("HOME,PROFILE");
            Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.save(false);
        }
    }

    /** Off the top even with Filter feed tabs off, so a layout TikTok built itself can't show it twice. */
    @Test public void theTopFilterDropsCommunityWhileTheSwitchIsOn() {
        Settings.FRIENDS_TOP_TAB.save(false);
        Settings.COMMUNITY_BOTTOM_TAB.save(true);
        try {
            NavigationTabsFilterTest.GetterTab community = new NavigationTabsFilterTest.GetterTab("homepage_explore");
            NavigationTabsFilterTest.GetterTab hot = new NavigationTabsFilterTest.GetterTab("homepage_hot");
            List<?> tabs = Arrays.asList(community, hot);

            assertEquals(Arrays.asList(hot), NavigationTabsFilter.filterTopTabs(tabs, false));

            Settings.FEED_NAVIGATION.save(true);
            Settings.FEED_NAVIGATION_TABS.save("HOT," + NavigationTabOptions.EXPLORE);
            assertEquals("its place in the list doesn't bring it back", Arrays.asList(hot),
                    NavigationTabsFilter.filterTopTabs(tabs, false));

            Settings.COMMUNITY_BOTTOM_TAB.save(false);
            assertEquals(Arrays.asList(community, hot), NavigationTabsFilter.filterTopTabs(tabs, false));
        } finally {
            Settings.FEED_NAVIGATION.save(false);
            Settings.FEED_NAVIGATION_TABS.save(NavigationTabOptions.defaultEnabledKeys());
            Settings.FEED_NAVIGATION_OBSERVED_TABS.save(NavigationTabOptions.HOT);
        }
    }

    private static void shopOnly() {
        Settings.DISCOVER_BOTTOM_TAB.save(false);
        Settings.FRIENDS_TOP_TAB.save(false);
        Settings.SHOP_BOTTOM_TAB.save(true);
    }

    /** TikTok can hand Shop's spot to Friends for an account, and "mall" is its key for the tab (#772). */
    @Test public void shopAloneTakesTheSecondSpotAndLeavesTheTopRow() {
        shopOnly();
        for (String key : Arrays.asList(
                DiscoverTab.GATE_KEY, DiscoverTab.OLDER_GATE_KEY, DiscoverTab.FRAME_GATE_KEY)) {
            TabConfig config = usLayoutUnder("live", "mall", "following", "hot");
            ArrayList<BottomTab> home = config.bottomTab.get("0");

            assertSame(key, config, DiscoverTab.apply(key, config));

            assertEquals(key, Arrays.asList("0", "1", "2", "3", "4"), new ArrayList<>(config.bottomTab.keySet()));
            List<BottomTab> second = config.bottomTab.get("1");
            assertEquals(key, 1, second.size());
            assertEquals(key, "mall", second.get(0).bottomTabKey);
            assertNull(key, second.get(0).filterRules);
            assertSame(key, home, config.bottomTab.get("0"));
            assertEquals(key, Arrays.asList("live", "following", "hot"), keys(config));
        }
        assertTrue(bound(DiscoverTab.SHOP_FAMILY).contains("bottom bar"));
        assertTrue(bound(DiscoverTab.SHOP_FAMILY).contains("top row"));
    }

    /** One tab fits. Community keeps its place on top, so turning both on loses neither. */
    @Test public void shopWinsTheSpotAndCommunityStaysOnTop() {
        shopOnly();
        Settings.COMMUNITY_BOTTOM_TAB.save(true);
        Settings.DISCOVER_BOTTOM_TAB.save(true);
        TabConfig config = usLayoutUnder("explore", "following", "hot");

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertEquals(1, config.bottomTab.get("1").size());
        assertEquals("mall", config.bottomTab.get("1").get(0).bottomTabKey);
        assertEquals(Arrays.asList("explore", "following", "hot"), keys(config));
    }

    /** A tab TikTok fails to make is left out alone. */
    @Test public void oneTabThatFailsLeavesTheOthersOnTheBar() {
        ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", true);
        try {
            shopOnly();
            Settings.COMMUNITY_BOTTOM_TAB.save(true);
            Settings.DISCOVER_BOTTOM_TAB.save(true);
            Settings.BOTTOM_BAR_ORDER.save("HOME,PROFILE");
            DiscoverTab.tabsForTests = key -> {
                if (key.equals("explore")) throw new IllegalStateException("no page");
                return new BarTab(key.equals("mall") ? BottomBarLayout.SHOP : BottomBarLayout.DISCOVER, true);
            };
            List<Object> made = Arrays.asList(new BarTab("HOME", true), new BarTab("PROFILE", true));
            Pair bar = (Pair) DiscoverTab.addTabs(null, null, new Pair(made, made));
            for (Object list : new Object[]{bar.getFirst(), bar.getSecond()}) {
                List<String> tags = new ArrayList<>();
                for (Object tab : (List<?>) list) tags.add(((BarTab) tab).getTag());
                assertEquals(Arrays.asList("HOME", BottomBarLayout.SHOP, BottomBarLayout.DISCOVER, "PROFILE"), tags);
            }
        } finally {
            DiscoverTab.tabsForTests = null;
            Settings.BOTTOM_BAR_ORDER.resetToDefault();
            ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", false);
        }
    }

    /** An account off this layout has Community's bottom tab off, so it was left out beside Discover and Shop. */
    @Test public void communityIsOnWhereverItWasAskedFor() {
        assertFalse(DiscoverTab.communityInBottomBar(false));
        assertTrue(DiscoverTab.communityOnTop(true));
        Settings.COMMUNITY_BOTTOM_TAB.save(true);
        assertTrue(DiscoverTab.communityInBottomBar(false));
        assertFalse(DiscoverTab.communityOnTop(true));
    }

    /** TikTok shows the first of a spot, and the others go on its finished bar behind it. */
    @Test public void severalTabsOfTheSpotGoOnTheBarTogether() {
        ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", true);
        try {
            shopOnly();
            Settings.COMMUNITY_BOTTOM_TAB.save(true);
            Settings.DISCOVER_BOTTOM_TAB.save(true);
            Settings.BOTTOM_BAR_ORDER.save("HOME,FRIENDS,PROFILE");
            TabConfig config = usLayoutUnder("explore", "mall", "hot");
            DiscoverTab.apply(DiscoverTab.GATE_KEY, config);
            List<String> spot = new ArrayList<>();
            for (BottomTab tab : config.bottomTab.get("1")) spot.add(tab.bottomTabKey);
            assertEquals(Arrays.asList("friends", "mall", "explore", "discover"), spot);
            assertEquals(Arrays.asList("hot"), keys(config));
            assertTrue(DiscoverTab.friendsInBottomBar(true));

            Map<String, BarTab> tabs = new HashMap<>();
            tabs.put("friends", new BarTab("FRIENDS", true));
            tabs.put("mall", new BarTab(BottomBarLayout.SHOP, true));
            tabs.put("explore", new BarTab(BottomBarLayout.COMMUNITY, false));
            tabs.put("discover", new BarTab(BottomBarLayout.DISCOVER, true));
            DiscoverTab.tabsForTests = tabs::get;
            List<Object> made = Arrays.asList(new BarTab("HOME", true), new BarTab("FRIENDS", true), new BarTab("PROFILE", true));
            Pair bar = (Pair) DiscoverTab.addTabs(null, null, new Pair(made, made));
            for (Object list : new Object[]{bar.getFirst(), bar.getSecond()}) {
                List<String> tags = new ArrayList<>();
                for (Object tab : (List<?>) list) tags.add(((BarTab) tab).getTag());
                assertEquals("Community is off for this account",
                        Arrays.asList("HOME", "FRIENDS", BottomBarLayout.SHOP, BottomBarLayout.DISCOVER, "PROFILE"), tags);
            }
            assertSame(bar, DiscoverTab.addTabs(null, null, bar));
            assertNull(DiscoverTab.addTabs(null, null, null));
            assertEquals("not a pair", DiscoverTab.addTabs(null, null, "not a pair"));
        } finally {
            DiscoverTab.tabsForTests = null;
            Settings.BOTTOM_BAR_ORDER.resetToDefault();
            ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", false);
        }
    }

    /** Some accounts keep Friends in the spot whatever is asked, which left an old switch with no tab. */
    @Test public void oneTabAskedForTakesFriendsPlaceOnTheFinishedBar() {
        ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", true);
        try {
            Map<String, BooleanSetting> asked = new HashMap<>();
            asked.put("mall", Settings.SHOP_BOTTOM_TAB);
            asked.put("explore", Settings.COMMUNITY_BOTTOM_TAB);
            asked.put("discover", Settings.DISCOVER_BOTTOM_TAB);
            Map<String, String> tags = new HashMap<>();
            tags.put("mall", "SHOP_MALL");
            tags.put("explore", "homepage_explore");
            tags.put("discover", "DISCOVER");
            for (Map.Entry<String, BooleanSetting> tab : asked.entrySet()) {
                tearDown();
                tab.getValue().save(true);
                String key = BottomBarLayout.keyOf(tab.getKey());
                DiscoverTab.tabsForTests = name -> new BarTab(tags.get(name), true);
                assertTags(friendsBar(), "HOME", key, "PROFILE");
                DiscoverTab.tabsForTests = name -> new BarTab(tags.get(name), false);
                assertTags(friendsBar(), "HOME", "FRIENDS", "PROFILE");
            }
            tearDown();
            Object own = friendsBar();
            assertSame("nothing asked for", own, DiscoverTab.addTabs(null, null, own));
        } finally {
            DiscoverTab.tabsForTests = null;
            ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", false);
        }
    }

    private static Pair friendsBar() {
        List<Object> made = Arrays.asList(new BarTab("HOME", true), new BarTab("FRIENDS", true), new BarTab("PROFILE", true));
        return new Pair(made, made);
    }

    private static void assertTags(Pair made, String... expected) {
        Pair bar = (Pair) DiscoverTab.addTabs(null, null, made);
        for (Object list : new Object[]{bar.getFirst(), bar.getSecond()}) {
            List<String> tags = new ArrayList<>();
            for (Object tab : (List<?>) list) {
                tags.add(BottomNavigationTabOptions.normalizeRuntimeTag(((BarTab) tab).getTag()));
            }
            assertEquals(Arrays.asList(expected), tags);
        }
    }

    public static final class BarTab {
        private final String tag;
        private final boolean on;

        BarTab(String tag, boolean on) {
            this.tag = tag;
            this.on = on;
        }

        public String getTag() {
            return tag;
        }

        public boolean enable() {
            return on;
        }
    }

    public static final class Pair {
        private final Object first;
        private final Object second;

        public Pair(Object first, Object second) {
            this.first = first;
            this.second = second;
        }

        public Object getFirst() {
            return first;
        }

        public Object getSecond() {
            return second;
        }
    }

    /** The layout only offers the tab. TikTok asks an older experiment and the account too, and those said no. */
    @Test public void shopAnswersTikToksOwnChecks() {
        shopOnly();
        assertTrue("the bottom bar", DiscoverTab.shopInBottomBar(false));
        assertTrue("the account", DiscoverTab.accountHasShop(false));
        assertFalse("a second Shop along the top", DiscoverTab.shopOnTop(true));
        assertFalse("Friends holds the spot", DiscoverTab.friendsInBottomBar(true));
        assertFalse("the fast start would bring back last run's bar", DiscoverTab.useSavedTabs(true));

        Settings.SHOP_BOTTOM_TAB.save(false);
        for (boolean sent : new boolean[] {false, true}) {
            assertEquals(sent, DiscoverTab.shopInBottomBar(sent));
            assertEquals(sent, DiscoverTab.accountHasShop(sent));
            assertEquals(sent, DiscoverTab.shopOnTop(sent));
        }
        assertTrue(DiscoverTab.friendsInBottomBar(true));
        assertTrue(DiscoverTab.useSavedTabs(true));
    }

    /** With the switch off a Shop tab TikTok sent stays where TikTok put it, top or bottom. */
    @Test public void theShopSwitchOffLeavesTikToksOwnShop() {
        Settings.DISCOVER_BOTTOM_TAB.save(false);
        Settings.FRIENDS_TOP_TAB.save(false);
        TabConfig config = usLayoutUnder("mall", "following", "hot");
        List<BottomTab> second = config.bottomTab.get("1");

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertSame(second, config.bottomTab.get("1"));
        assertEquals(Arrays.asList("mall", "following", "hot"), keys(config));
    }

    @Test public void theBottomFilterKeepsShopWhileTheSwitchIsOn() {
        shopOnly();
        Settings.BOTTOM_NAVIGATION.save(true);
        Settings.BOTTOM_NAVIGATION_TABS.save("HOME,PROFILE");
        Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.save("HOME,PROFILE," + BottomNavigationTabOptions.MALL);
        Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.save(true);
        try {
            NavigationTabsFilterTest.BottomTab home = new NavigationTabsFilterTest.BottomTab("home");
            NavigationTabsFilterTest.BottomTab shop = new NavigationTabsFilterTest.BottomTab("SHOP_MALL");
            NavigationTabsFilterTest.BottomTab profile = new NavigationTabsFilterTest.BottomTab("me");
            List<?> tabs = Arrays.asList(home, shop, profile);

            assertEquals(Arrays.asList(home, shop, profile), NavigationTabsFilter.filterBottomTabs(tabs));

            Settings.SHOP_BOTTOM_TAB.save(false);
            assertEquals(Arrays.asList(home, profile), NavigationTabsFilter.filterBottomTabs(tabs));
        } finally {
            Settings.BOTTOM_NAVIGATION.save(false);
            Settings.BOTTOM_NAVIGATION_TABS.save(BottomNavigationTabOptions.defaultEnabledKeys());
            Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.save("HOME,PROFILE");
            Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.save(false);
        }
    }

    @Test public void theTopFilterDropsShopWhileTheSwitchIsOn() {
        shopOnly();
        NavigationTabsFilterTest.GetterTab shop = new NavigationTabsFilterTest.GetterTab("Shop");
        NavigationTabsFilterTest.GetterTab hot = new NavigationTabsFilterTest.GetterTab("homepage_hot");
        List<?> tabs = Arrays.asList(shop, hot);
        try {
            assertEquals(Arrays.asList(hot), NavigationTabsFilter.filterTopTabs(tabs, false));

            Settings.SHOP_BOTTOM_TAB.save(false);
            assertEquals(Arrays.asList(shop, hot), NavigationTabsFilter.filterTopTabs(tabs, false));
        } finally {
            Settings.FEED_NAVIGATION_OBSERVED_TABS.save(NavigationTabOptions.HOT);
        }
    }

    private static TabConfig topRow(String... keys) {
        ArrayList<TopTabItem> items = new ArrayList<>();
        for (String key : keys) {
            items.add(new TopTabItem(key));
        }
        return new TabConfig(new LinkedHashMap<>(), new TopTab(items));
    }

    private static List<String> keys(TabConfig config) {
        List<String> found = new ArrayList<>();
        for (TopTabItem item : config.topTab.topTabList) {
            found.add(item.topTabKey);
        }
        return found;
    }

    /** The row the test account gets on 47.9.3, with Friends going just left of Following. */
    @Test public void friendsGoesJustLeftOfFollowing() {
        TabConfig config = topRow("live", "stem", "following", "mall", "hot");

        assertSame(config, DiscoverTab.apply(DiscoverTab.GATE_KEY, config));

        assertEquals(Arrays.asList("live", "stem", "friends", "following", "mall", "hot"), keys(config));
        TopTabItem friends = config.topTab.topTabList.get(2);
        assertSame(TopTabItem.class, friends.getClass());
        assertNull(friends.leftEntrance);
        assertNull(friends.filterRules);
    }

    /** An installed app reads the older gates; only the newest one's edit never reached the screen. */
    @Test public void everyGateTheLayoutComesFromGetsBothEdits() {
        for (String key : Arrays.asList(
                DiscoverTab.GATE_KEY, DiscoverTab.OLDER_GATE_KEY, DiscoverTab.FRAME_GATE_KEY)) {
            TabConfig row = topRow("following", "hot");
            DiscoverTab.apply(key, row);
            assertEquals(key, Arrays.asList("friends", "following", "hot"), keys(row));

            TabConfig bar = usLayout();
            DiscoverTab.apply(key, bar);
            assertEquals(key, "discover", bar.bottomTab.get("1").get(0).bottomTabKey);
        }
    }

    @Test public void theFriendsSwitchAnswersTikToksOwnChecks() {
        assertTrue(DiscoverTab.friendsOnTop(false));
        assertEquals(1, DiscoverTab.friendsTopIndex(-1));
        assertEquals("TikTok's own place stays", 3, DiscoverTab.friendsTopIndex(3));

        Settings.FRIENDS_TOP_TAB.save(false);
        assertFalse(DiscoverTab.friendsOnTop(false));
        assertTrue("TikTok's own yes stays", DiscoverTab.friendsOnTop(true));
        assertEquals(-1, DiscoverTab.friendsTopIndex(-1));
    }

    @Test public void theDiscoverSwitchTakesFriendsOutOfTheBottomBar() {
        assertFalse(DiscoverTab.friendsInBottomBar(true));

        Settings.DISCOVER_BOTTOM_TAB.save(false);
        assertFalse("Friends on top leaves the bar too", DiscoverTab.friendsInBottomBar(true));

        Settings.FRIENDS_TOP_TAB.save(false);
        assertTrue(DiscoverTab.friendsInBottomBar(true));
        assertFalse("TikTok's own no stays", DiscoverTab.friendsInBottomBar(false));
    }

    /** With Friends still a candidate of the spot it stayed in the bottom bar and never reached the top row. */
    @Test public void theFriendsSwitchAloneGivesDiscoverTheSpot() {
        Settings.DISCOVER_BOTTOM_TAB.save(false);

        for (String key : Arrays.asList(
                DiscoverTab.GATE_KEY, DiscoverTab.OLDER_GATE_KEY, DiscoverTab.FRAME_GATE_KEY)) {
            TabConfig bar = usLayout();
            DiscoverTab.apply(key, bar);
            assertEquals(key, 1, bar.bottomTab.get("1").size());
            assertEquals(key, "discover", bar.bottomTab.get("1").get(0).bottomTabKey);
        }
    }

    @Test public void eitherSwitchMakesTikTokBuildTheTabsFresh() {
        assertFalse(DiscoverTab.useSavedTabs(true));

        Settings.FRIENDS_TOP_TAB.save(false);
        assertFalse("Discover alone", DiscoverTab.useSavedTabs(true));

        Settings.DISCOVER_BOTTOM_TAB.save(false);
        assertTrue("both off keeps TikTok's fast start", DiscoverTab.useSavedTabs(true));
        assertFalse("TikTok's own no stays", DiscoverTab.useSavedTabs(false));

        Settings.FRIENDS_TOP_TAB.save(true);
        assertFalse("Friends alone", DiscoverTab.useSavedTabs(true));
    }

    @Test public void aGateThatIsntTheLayoutIsLeftAlone() {
        TabConfig row = topRow("following", "hot");

        assertSame(row, DiscoverTab.apply("tab_fcp_config_nuj_opt", row));

        assertEquals(Arrays.asList("following", "hot"), keys(row));
    }

    @Test public void aRowWithoutFollowingGetsFriendsLeftOfTheLastTab() {
        TabConfig config = topRow("live", "hot");

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertEquals(Arrays.asList("live", "friends", "hot"), keys(config));
    }

    @Test public void aRowThatHasFriendsIsLeftAloneAndASecondPassAddsNothing() {
        TabConfig sent = topRow("friends", "following", "hot");
        TopTabItem theirs = sent.topTab.topTabList.get(0);
        DiscoverTab.apply(DiscoverTab.GATE_KEY, sent);
        assertSame(theirs, sent.topTab.topTabList.get(0));
        assertEquals(3, sent.topTab.topTabList.size());

        TabConfig added = topRow("following", "hot");
        DiscoverTab.apply(DiscoverTab.GATE_KEY, added);
        DiscoverTab.apply(DiscoverTab.GATE_KEY, added);
        assertEquals(Arrays.asList("friends", "following", "hot"), keys(added));
    }

    @Test public void theFriendsSwitchOffOrAnEmptyRowLeavesTheRowAlone() {
        TabConfig empty = topRow();
        DiscoverTab.apply(DiscoverTab.GATE_KEY, empty);
        assertTrue(empty.topTab.topTabList.isEmpty());

        Settings.FRIENDS_TOP_TAB.save(false);
        TabConfig off = topRow("following", "hot");
        DiscoverTab.apply(DiscoverTab.GATE_KEY, off);
        assertEquals(Arrays.asList("following", "hot"), keys(off));
    }

    @Test public void discoverStillAppliesWhenTheTopRowCantTakeFriends() {
        TabConfig config = usLayout();
        ArrayList<Object> row = new ArrayList<>();
        row.add(new NoKeyConstructorItem());
        NoKeyRowConfig broken = new NoKeyRowConfig(config.bottomTab, new NoKeyRow(row));

        assertSame(broken, DiscoverTab.apply(DiscoverTab.GATE_KEY, broken));

        assertEquals(1, row.size());
        assertEquals("discover", config.bottomTab.get("1").get(0).bottomTabKey);
    }

    @Test public void theFeedFilterKeepsFriendsWhileTheSwitchIsOn() {
        Settings.FEED_NAVIGATION.save(true);
        Settings.FEED_NAVIGATION_TABS.save("HOT");
        Settings.FEED_NAVIGATION_OBSERVED_TABS.save("HOT," + NavigationTabOptions.FRIENDS);
        Settings.FEED_NAVIGATION_BLOCK_NEW_TABS.save(true);
        try {
            NavigationTabsFilterTest.GetterTab hot = new NavigationTabsFilterTest.GetterTab("homepage_hot");
            NavigationTabsFilterTest.GetterTab friends = new NavigationTabsFilterTest.GetterTab("friends");
            List<?> tabs = Arrays.asList(friends, hot);

            assertEquals(Arrays.asList(friends, hot), NavigationTabsFilter.filterTopTabs(tabs, false));

            Settings.FRIENDS_TOP_TAB.save(false);
            assertEquals(Arrays.asList(hot), NavigationTabsFilter.filterTopTabs(tabs, false));
        } finally {
            Settings.FEED_NAVIGATION.save(false);
            Settings.FEED_NAVIGATION_TABS.save(NavigationTabOptions.defaultEnabledKeys());
            Settings.FEED_NAVIGATION_OBSERVED_TABS.save(NavigationTabOptions.HOT);
            Settings.FEED_NAVIGATION_BLOCK_NEW_TABS.save(false);
        }
    }

    /** The US layout TikTok sent on 47.7.2: Friends, then Discover, in the second spot. */
    private static TabConfig usLayout() {
        Map<String, ArrayList<BottomTab>> slots = new LinkedHashMap<>();
        slots.put("0", list(new BottomTab("home", null)));
        slots.put("1", list(new BottomTab("friends", null), new BottomTab("discover", rules("can_show_x"))));
        slots.put("2", list(new BottomTab("shoot", null)));
        slots.put("3", list(new BottomTab("inbox", null)));
        slots.put("4", list(new BottomTab("my_profile", null)));
        return new TabConfig(slots);
    }

    @Test public void discoverAloneTakesTheSecondSpotAndTheOtherFourStayAsSent() {
        TabConfig config = usLayout();
        ArrayList<BottomTab> home = config.bottomTab.get("0");

        Object result = DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertSame(config, result);
        assertEquals(Arrays.asList("0", "1", "2", "3", "4"), new ArrayList<>(config.bottomTab.keySet()));
        List<BottomTab> second = config.bottomTab.get("1");
        assertEquals(1, second.size());
        assertEquals("discover", second.get(0).bottomTabKey);
        // A fresh candidate: TikTok's own Discover carried rules that may be what holds it back.
        assertNull(second.get(0).filterRules);
        assertSame(home, config.bottomTab.get("0"));
        assertEquals("inbox", config.bottomTab.get("3").get(0).bottomTabKey);
    }

    @Test public void aLayoutWithoutDiscoverGetsOneOfTikToksOwnTabClass() {
        TabConfig config = usLayout();
        config.bottomTab.put("1", list(new BottomTab("friends", null)));

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        Object discover = config.bottomTab.get("1").get(0);
        assertSame(BottomTab.class, discover.getClass());
        assertEquals("discover", ((BottomTab) discover).bottomTabKey);
    }

    @Test public void aSecondPassLeavesTheSameDiscoverInPlace() {
        TabConfig config = usLayout();
        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);
        BottomTab first = config.bottomTab.get("1").get(0);

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertSame(first, config.bottomTab.get("1").get(0));
    }

    @Test public void aReadOnlyMapIsCopiedWithTheSpotReplaced() {
        TabConfig config = usLayout();
        Map<String, ArrayList<BottomTab>> sent = config.bottomTab;
        TabConfig locked = new TabConfig(Collections.unmodifiableMap(sent));

        DiscoverTab.apply(DiscoverTab.GATE_KEY, locked);

        assertNotSame(sent, locked.bottomTab);
        assertEquals(5, locked.bottomTab.size());
        assertEquals("discover", locked.bottomTab.get("1").get(0).bottomTabKey);
        assertEquals(2, sent.get("1").size());
    }

    @Test public void theSwitchOffOrAnotherGateLeavesTheValueAlone() {
        TabConfig other = usLayout();
        DiscoverTab.apply("some_other_gate", other);
        assertEquals(2, other.bottomTab.get("1").size());

        Settings.DISCOVER_BOTTOM_TAB.save(false);
        Settings.FRIENDS_TOP_TAB.save(false);
        TabConfig off = usLayout();
        DiscoverTab.apply(DiscoverTab.GATE_KEY, off);
        assertEquals("friends", off.bottomTab.get("1").get(0).bottomTabKey);

        assertNull(DiscoverTab.apply(DiscoverTab.GATE_KEY, null));
    }

    @Test public void aLayoutWithNoSecondSpotIsLeftForTikTokToJudge() {
        TabConfig config = usLayout();
        config.bottomTab.remove("1");

        DiscoverTab.apply(DiscoverTab.GATE_KEY, config);

        assertEquals(4, config.bottomTab.size());
        assertTrue(!config.bottomTab.containsKey("1"));
    }

    @Test public void theBottomFilterKeepsDiscoverWhileTheSwitchIsOn() {
        Settings.BOTTOM_NAVIGATION.save(true);
        Settings.BOTTOM_NAVIGATION_TABS.save("HOME,PROFILE");
        Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.save("HOME,PROFILE," + DiscoverTab.FILTER_KEY);
        Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.save(true);
        try {
            NavigationTabsFilterTest.BottomTab home = new NavigationTabsFilterTest.BottomTab("home");
            NavigationTabsFilterTest.BottomTab discover = new NavigationTabsFilterTest.BottomTab("discover");
            NavigationTabsFilterTest.BottomTab profile = new NavigationTabsFilterTest.BottomTab("me");
            List<?> tabs = Arrays.asList(home, discover, profile);

            assertEquals(Arrays.asList(home, discover, profile), NavigationTabsFilter.filterBottomTabs(tabs));

            Settings.DISCOVER_BOTTOM_TAB.save(false);
            assertEquals("Friends on top hands its spot to Discover", Arrays.asList(home, discover, profile),
                    NavigationTabsFilter.filterBottomTabs(tabs));

            Settings.FRIENDS_TOP_TAB.save(false);
            assertEquals(Arrays.asList(home, profile), NavigationTabsFilter.filterBottomTabs(tabs));
        } finally {
            Settings.BOTTOM_NAVIGATION.save(false);
            Settings.BOTTOM_NAVIGATION_TABS.save(BottomNavigationTabOptions.defaultEnabledKeys());
            Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.save("HOME,PROFILE");
            Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.save(false);
        }
    }

    @SafeVarargs
    private static <T> ArrayList<T> list(T... items) {
        return new ArrayList<>(Arrays.asList(items));
    }

    private static Map<String, Boolean> rules(String name) {
        Map<String, Boolean> rules = new LinkedHashMap<>();
        rules.put(name, true);
        return rules;
    }

    /** Shaped like TikTok's com.ss.android.ugc.aweme.experiment.TabConfig. */
    static final class TabConfig {
        public final Map<String, ArrayList<BottomTab>> bottomTab;
        public final TopTab topTab;

        TabConfig(Map<String, ArrayList<BottomTab>> bottomTab) {
            this(bottomTab, null);
        }

        TabConfig(Map<String, ArrayList<BottomTab>> bottomTab, TopTab topTab) {
            this.bottomTab = bottomTab;
            this.topTab = topTab;
        }
    }

    /** Shaped like TikTok's TopTab. */
    static final class TopTab {
        public final ArrayList<TopTabItem> topTabList;

        TopTab(ArrayList<TopTabItem> topTabList) {
            this.topTabList = topTabList;
        }
    }

    /** Shaped like TikTok's TopTabItem: the key first, then what it can go without. */
    static final class TopTabItem {
        public final String topTabKey;
        public final Object leftEntrance;
        public final Map<String, Boolean> filterRules;

        TopTabItem(String topTabKey) {
            this(topTabKey, null, null);
        }

        TopTabItem(String topTabKey, Object leftEntrance, Map<String, Boolean> filterRules) {
            this.topTabKey = topTabKey;
            this.leftEntrance = leftEntrance;
            this.filterRules = filterRules;
        }
    }

    static final class NoKeyRowConfig {
        public final Map<String, ArrayList<BottomTab>> bottomTab;
        public final NoKeyRow topTab;

        NoKeyRowConfig(Map<String, ArrayList<BottomTab>> bottomTab, NoKeyRow topTab) {
            this.bottomTab = bottomTab;
            this.topTab = topTab;
        }
    }

    static final class NoKeyRow {
        public final ArrayList<Object> topTabList;

        NoKeyRow(ArrayList<Object> topTabList) {
            this.topTabList = topTabList;
        }
    }

    static final class NoKeyConstructorItem {
    }

    /** Shaped like TikTok's BottomTab, which has no constructor without arguments. */
    static final class BottomTab {
        public final String bottomTabKey;
        public final Map<String, Boolean> filterRules;

        BottomTab(String bottomTabKey, Map<String, Boolean> filterRules) {
            this.bottomTabKey = bottomTabKey;
            this.filterRules = filterRules;
        }
    }
}
