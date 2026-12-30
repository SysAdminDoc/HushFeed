/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** What Modify bottom bar saves, how older settings open in it, and the real bar following it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BottomBarLayoutTest {
    private static final int HOME_ID = 0x7f0a4b89;
    private static final List<String> TIKTOKS = Arrays.asList("HOME", "FRIENDS", "PUBLISH", "INBOX", "PROFILE");

    private ActivityController<Activity> owner;
    private Activity activity;
    private LinearLayout bar;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        HomeTabSettingsShortcut.resetForTests();
        reset();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", true);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "discoverTabEnabled", true);
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = owner.get();
        Utils.setContext(activity);
        PausedProcess.set(false);
        FrameLayout content = new FrameLayout(activity);
        bar = new LinearLayout(activity);
        content.addView(bar, new FrameLayout.LayoutParams(500, 138, Gravity.BOTTOM));
        activity.setContentView(content);
        for (String key : TIKTOKS) {
            View tab;
            if (key.equals("PUBLISH")) tab = new View(activity);
            else {
                tab = new SearchInsteadOfHomeTest.FakeTab(activity);
                BottomTabLabels.tabCreated(tab, key);
            }
            if (key.equals("HOME")) tab.setId(HOME_ID);
            bar.addView(tab, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", HOME_ID);
        made(TIKTOKS, TIKTOKS);
        idle();
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        HomeTabSettingsShortcut.resetForTests();
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", 0);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", false);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "discoverTabEnabled", false);
        reset();
        owner.pause().stop().destroy();
    }

    private static void reset() {
        for (Setting<?> setting : BottomBarLayout.settings()) setting.resetToDefault();
        for (Setting<?> setting : BottomBarLayout.nameChanges(Collections.singletonMap("HOME", "x")).keySet()) setting.resetToDefault();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", false);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomTabLabelsEnabled", false);
        Settings.FRIENDS_TOP_TAB.resetToDefault();
        Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.resetToDefault();
        made(Collections.emptyList(), Collections.emptyList());
    }

    private static void made(List<String> made, List<String> kept) {
        NavigationTabsFilter.bottomTabsForTests(made, kept);
    }

    private static void save(String... keys) throws Exception {
        List<String> next = Arrays.asList(keys);
        Setting.saveAll(BottomBarLayout.changes(next, BottomBarLayout.blocksNewTabs()));
        BottomBarLayout.saved(next);
    }

    @Test public void aBarNobodyChangedOpensAsTikToks() {
        assertEquals(TIKTOKS, BottomBarLayout.onBar());
        assertTrue("saving it as it is changed something beyond the order",
                BottomBarLayout.changes(BottomBarLayout.onBar(), false).keySet().stream()
                        .allMatch(s -> s == Settings.BOTTOM_BAR_ORDER || s == Settings.BOTTOM_BAR_REMOVED));
    }

    @Test public void theOldSwitchesOpenAsTheButtonsTheyAdded() {
        Settings.SEARCH_BOTTOM_TAB.save(true);
        Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.FAVORITES);
        Settings.BOTTOM_NAVIGATION.save(true);
        Settings.BOTTOM_NAVIGATION_TABS.save("HOME,FRIENDS,INBOX,PROFILE");
        assertEquals(Arrays.asList("HOME", "FRIENDS", "INBOX", "PROFILE", "search", "favorites"), BottomBarLayout.onBar());
    }

    @Test public void theOldSecondSpotSwitchesOpenAsTheirTab() {
        Settings.DISCOVER_BOTTOM_TAB.save(true);
        assertEquals("before TikTok made a bar", BottomBarLayout.DISCOVER, onBarWithNone().get(1));
        made(Arrays.asList("HOME", BottomBarLayout.DISCOVER, "INBOX", "PROFILE"), TIKTOKS);
        assertEquals(BottomBarLayout.DISCOVER, BottomBarLayout.onBar().get(1));
    }

    /** Friends on its own, or the one tab the old switches gave its spot. */
    @Test public void theSecondSpotKeepsTheTabItHad() throws Exception {
        ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", true);
        String discover = BottomBarLayout.DISCOVER, community = BottomBarLayout.COMMUNITY, shop = BottomBarLayout.SHOP;
        keepsItsTab("FRIENDS");
        keepsItsTab(discover, Settings.DISCOVER_BOTTOM_TAB);
        keepsItsTab(community, Settings.COMMUNITY_BOTTOM_TAB);
        keepsItsTab(shop, Settings.SHOP_BOTTOM_TAB);
        keepsItsTab(discover, Settings.FRIENDS_TOP_TAB);
        keepsItsTab(discover, Settings.DISCOVER_BOTTOM_TAB, Settings.FRIENDS_TOP_TAB);
        keepsItsTab(community, Settings.COMMUNITY_BOTTOM_TAB, Settings.DISCOVER_BOTTOM_TAB);
        keepsItsTab(shop, Settings.SHOP_BOTTOM_TAB, Settings.COMMUNITY_BOTTOM_TAB, Settings.DISCOVER_BOTTOM_TAB);
    }

    private static void keepsItsTab(String tab, BooleanSetting... on) throws Exception {
        for (boolean filtered : new boolean[]{false, true}) {
            reset();
            ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", true);
            for (BooleanSetting setting : on) setting.save(true);
            // The old list left out every tab a switch asked for, and the switch won.
            Settings.BOTTOM_NAVIGATION.save(filtered);
            Settings.BOTTOM_NAVIGATION_TABS.save("HOME,FRIENDS,PUBLISH,INBOX,PROFILE");
            List<String> bar = Arrays.asList("HOME", tab, "PUBLISH", "INBOX", "PROFILE");
            assertEquals("before TikTok made a bar", bar, BottomBarLayout.onBar());
            made(bar, bar);
            assertEquals(bar, BottomBarLayout.onBar());

            save(bar.toArray(new String[0]));
            assertEquals("saved as it was", bar, BottomBarLayout.onBar());
            made(Collections.emptyList(), Collections.emptyList());
            assertEquals("and after a restart", bar, BottomBarLayout.onBar());
        }
    }

    @Test public void theOldNamesShowInTheEditor() {
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomTabLabelsEnabled", true);
        Settings.BOTTOM_TAB_NAME_HOME.save("Start");
        Settings.BOTTOM_TAB_NAME_SHOP.save("Store");
        assertEquals("Start", BottomBarLayout.buttonName(activity, "HOME"));
        assertEquals("Store", BottomBarLayout.buttonName(activity, BottomBarLayout.SHOP));
    }

    @Test public void theOldExtraButtonNamesAndBlockSurviveASave() throws Exception {
        for (String page : Arrays.asList(ShortcutBottomTab.WATCH_HISTORY, ShortcutBottomTab.ACTIVITY_CENTER,
                ShortcutBottomTab.FAVORITES, ShortcutBottomTab.TIKTOK_SETTINGS)) {
            reset();
            Settings.BOTTOM_SHORTCUT_TAB.save(page);
            List<String> bar = BottomBarLayout.onBar();
            assertTrue(page, bar.contains(page));
            save(bar.toArray(new String[0]));
            assertEquals(page, Settings.BOTTOM_SHORTCUT_TAB.savedValue());
        }
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomTabLabelsEnabled", true);
        Settings.BOTTOM_TAB_NAME_HOME.save("a");
        Settings.BOTTOM_TAB_NAME_FRIENDS.save("b");
        Settings.BOTTOM_TAB_NAME_INBOX.save("c");
        Settings.BOTTOM_TAB_NAME_PROFILE.save("d");
        Settings.BOTTOM_TAB_NAME_SHOP.save("e");
        assertTrue("the old names were changed", BottomBarLayout.nameChanges(BottomTabLabels.savedNames()).isEmpty());
        List<String> named = Arrays.asList("HOME", "FRIENDS", "INBOX", "PROFILE", BottomBarLayout.SHOP);
        for (int i = 0; i < 5; i++) assertEquals("abcde".substring(i, i + 1),
                BottomBarLayout.buttonName(activity, named.get(i)));

        Settings.BOTTOM_NAVIGATION.save(true);
        Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.save(true);
        assertTrue(BottomBarLayout.blocksNewTabs());
        save(BottomBarLayout.onBar().toArray(new String[0]));
        assertTrue("still blocked after a save", BottomBarLayout.blocksNewTabs());
    }

    /** TikTok makes the tab at its next start, and a save before that turned its switch off. */
    @Test public void aTabFromARestoredBackupSurvivesASaveBeforeTheRestart() throws Exception {
        List<Object> tabs = new ArrayList<>();
        for (String key : TIKTOKS) tabs.add(new DiscoverTabTest.BarTab(key, true));
        for (boolean arranged : new boolean[]{false, true}) {
            reset();
            NavigationTabsFilter.filterBottomTabs(tabs);
            assertEquals(TIKTOKS, BottomBarLayout.onBar());
            Settings.COMMUNITY_BOTTOM_TAB.save(true);
            List<String> bar = Arrays.asList("HOME", BottomBarLayout.COMMUNITY, "PUBLISH", "INBOX", "PROFILE");
            if (arranged) {
                Settings.BOTTOM_BAR_ORDER.save(String.join(",", bar));
                Settings.BOTTOM_BAR_REMOVED.save("FRIENDS");
            }
            assertEquals(bar, BottomBarLayout.onBar());
            save(bar.toArray(new String[0]));
            assertTrue("arranged " + arranged, Settings.COMMUNITY_BOTTOM_TAB.savedValue());
            assertEquals(bar, BottomBarLayout.onBar());
        }
    }

    private static List<String> onBarWithNone() {
        made(Collections.emptyList(), Collections.emptyList());
        return BottomBarLayout.onBar();
    }

    @Test public void searchInsteadOfHomeOpensAsSearchInHomesPlaceAndStaysWhenSaved() throws Exception {
        Settings.SEARCH_INSTEAD_OF_HOME.save(true);
        assertEquals(Arrays.asList("search", "FRIENDS", "PUBLISH", "INBOX", "PROFILE"), BottomBarLayout.onBar());
        save("FRIENDS", "search", "PUBLISH", "INBOX", "PROFILE");
        assertTrue(Settings.SEARCH_INSTEAD_OF_HOME.get());
        assertFalse(Settings.SEARCH_BOTTOM_TAB.get());
        arrange();
        assertEquals("FRIENDS,search,PUBLISH,INBOX,PROFILE", shown());

        save("HOME", "search", "PROFILE");
        assertFalse("Home came back as the search button", Settings.SEARCH_INSTEAD_OF_HOME.get());
        assertTrue(Settings.SEARCH_BOTTOM_TAB.get());
    }

    @Test public void everyButtonComesBackAsItWasSaved() throws Exception {
        String[] keys = {"share", "PROFILE", "tiktok_settings", "HOME", "search", "like", "watch_history", "save",
                "INBOX", "comments", "activity_center", "favorites", "PUBLISH", "FRIENDS"};
        save(keys);
        assertEquals(Arrays.asList(keys), BottomBarLayout.onBar());
        save("PROFILE", "HOME");
        assertEquals(Arrays.asList("PROFILE", "HOME"), BottomBarLayout.onBar());
        assertEquals(ShortcutBottomTab.OFF, Settings.BOTTOM_SHORTCUT_TAB.get());
        assertFalse(Settings.BOTTOM_BAR_LIKE.get());
    }

    @Test public void aTabTikTokHasNotMadeWaitsForARestart() throws Exception {
        save("HOME", BottomBarLayout.COMMUNITY, "PROFILE");
        assertTrue(Settings.COMMUNITY_BOTTOM_TAB.get());
        assertEquals(Arrays.asList("HOME", BottomBarLayout.COMMUNITY, "PROFILE"), BottomBarLayout.onBar());

        save("HOME", "FRIENDS", "PROFILE");
        assertFalse(Settings.COMMUNITY_BOTTOM_TAB.get());
    }

    @Test public void aTabTheOldListHidGetsBackOn() throws Exception {
        Settings.BOTTOM_NAVIGATION.save(true);
        Settings.BOTTOM_NAVIGATION_TABS.save("HOME,PROFILE");
        made(TIKTOKS, Arrays.asList("HOME", "PROFILE"));
        assertEquals(Arrays.asList("HOME", "PROFILE"), BottomBarLayout.onBar());
        save("HOME", "INBOX", "PROFILE");
        assertEquals(Arrays.asList("HOME", "INBOX", "PROFILE"), BottomBarLayout.onBar());
    }

    @Test public void theTabsWithOneSpotPushEachOtherOff() {
        assertEquals("FRIENDS", BottomBarLayout.pushedOffBy(BottomBarLayout.SHOP, TIKTOKS));
        assertNull(BottomBarLayout.pushedOffBy("INBOX", TIKTOKS));
        assertNull(BottomBarLayout.pushedOffBy("FRIENDS", TIKTOKS));
    }

    @Test public void theTabsThatSharedASpotCanAllBeOn() throws Exception {
        ReflectionHelpers.setStaticField(SettingsStatus.class, "severalBottomTabsEnabled", true);
        String[] keys = {"HOME", "FRIENDS", BottomBarLayout.SHOP, BottomBarLayout.DISCOVER, BottomBarLayout.COMMUNITY, "PROFILE"};
        assertNull(BottomBarLayout.pushedOffBy(BottomBarLayout.SHOP, TIKTOKS));
        save(keys);
        assertTrue(Settings.SHOP_BOTTOM_TAB.get() && Settings.COMMUNITY_BOTTOM_TAB.get() && Settings.DISCOVER_BOTTOM_TAB.get());
        assertEquals(Arrays.asList(keys), BottomBarLayout.onBar());
        assertEquals(Arrays.asList(DiscoverTab.FRIENDS, DiscoverTab.MALL, DiscoverTab.EXPLORE, DiscoverTab.DISCOVER),
                DiscoverTab.spotTabs());
        save("HOME", "FRIENDS", "PROFILE");
        assertEquals("only Friends is TikTok's own bar", Collections.emptyList(), DiscoverTab.spotTabs());
    }

    @Test public void theBarHasToLeadBackToTheSettings() throws Exception {
        assertTrue(BottomBarLayout.leadsToSettings(Collections.singletonList("PROFILE")));
        assertTrue(BottomBarLayout.leadsToSettings(Collections.singletonList(ShortcutBottomTab.TIKTOK_SETTINGS)));
        assertFalse(BottomBarLayout.leadsToSettings(Arrays.asList("INBOX", "search", "favorites")));
        assertTrue(Settings.HOME_TAB_OPENS_SETTINGS.get());
        assertFalse("a held Home can be turned off", BottomBarLayout.leadsToSettings(Arrays.asList("HOME", "INBOX")));
    }

    @Test public void profileIsOnlyOffWhileSettingsIsOn() throws Exception {
        save("HOME", "INBOX", ShortcutBottomTab.TIKTOK_SETTINGS);
        assertTrue(BottomBarLayout.isRemoved("PROFILE"));
        assertFalse(BottomBarLayout.onBar().contains("PROFILE"));
        Settings.BOTTOM_SHORTCUT_TAB.resetToDefault();
        assertFalse(BottomBarLayout.isRemoved("PROFILE"));
        assertTrue(BottomBarLayout.onBar().contains("PROFILE"));
    }

    @Test public void namesGoToTheirOldSettingsAndTheRestTogether() throws Exception {
        ReflectionHelpers.setStaticField(SettingsStatus.class, "bottomTabLabelsEnabled", true);
        Map<String, String> names = new HashMap<>();
        names.put("HOME", "Start");
        names.put("search", "Find, or = not");
        names.put(BottomBarLayout.COMMUNITY, "Us");
        Setting.saveAll(BottomBarLayout.nameChanges(names));
        assertEquals("Start", Settings.BOTTOM_TAB_NAME_HOME.get());
        assertEquals(names, BottomTabLabels.savedNames());
        assertEquals("Find, or = not", BottomTabLabels.nameFor("search"));
        assertEquals("Us", BottomBarLayout.buttonName(activity, BottomBarLayout.COMMUNITY));
        Setting.saveAll(BottomBarLayout.nameChanges(Collections.emptyMap()));
        assertEquals("", Settings.BOTTOM_BAR_NAMES.get());
        assertEquals("", Settings.BOTTOM_TAB_NAME_HOME.get());
    }

    @Test public void aNewButtonGoesBehindItsNeighbour() {
        assertEquals(Arrays.asList("c", "a", "b"),
                BottomBarLayout.sort(Arrays.asList("a", "b", "c"), Arrays.asList("c", "a", "gone")));
        assertEquals(Arrays.asList("a", "c", "b"),
                BottomBarLayout.sort(Arrays.asList("a", "b", "c"), Arrays.asList("c", "b")));
    }

    @Test public void theBarIsLeftAloneUntilItsModified() {
        arrange();
        assertEquals(String.join(",", TIKTOKS), shown());
        assertEquals(1f, params("HOME").weight, 0f);
    }

    @Test public void theBarTakesTheSavedOrderAndItsViewsKeepTheirPlaces() throws Exception {
        List<View> children = children();
        save("PROFILE", "search", "HOME", "PUBLISH", "INBOX", "FRIENDS");
        arrange();
        assertEquals("PROFILE,search,HOME,PUBLISH,INBOX,FRIENDS", shown());
        assertEquals("TikTok's tabs moved as children", children, children().subList(0, 5));

        // TikTok lays its bar out again, for a badge or a turn of the phone.
        bar.requestLayout();
        idle();
        assertEquals("PROFILE,search,HOME,PUBLISH,INBOX,FRIENDS", shown());
    }

    @Test public void profileTakenOffLeavesNoGapAndComesBack() throws Exception {
        String settings = ShortcutBottomTab.TIKTOK_SETTINGS;
        save("HOME", "FRIENDS", "PUBLISH", "INBOX", settings);
        arrange();
        assertEquals("HOME,FRIENDS,PUBLISH,INBOX," + settings, shown());
        View profile = bar.getChildAt(4);
        assertEquals(0, profile.getWidth());
        assertEquals(100, bar.getChildAt(0).getWidth());
        assertEquals("TikTok no longer finds its tab", View.VISIBLE, profile.getVisibility());
        assertTrue(profile.getClipBounds().isEmpty());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, profile.getImportantForAccessibility());

        save("HOME", "PROFILE", "FRIENDS", "PUBLISH", "INBOX");
        arrange();
        assertEquals("HOME,PROFILE,FRIENDS,PUBLISH,INBOX", shown());
        assertNull(profile.getClipBounds());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, profile.getImportantForAccessibility());
    }

    @Test public void homeIsNeverOff() throws Exception {
        assertFalse(BottomBarLayout.keepsHome(Arrays.asList("search", "PROFILE")));
        Settings.BOTTOM_BAR_REMOVED.save("HOME,INBOX");
        assertFalse(BottomBarLayout.isRemoved("HOME"));
        assertEquals(Arrays.asList("HOME", "FRIENDS", "PUBLISH", "PROFILE"), BottomBarLayout.onBar());
        Settings.SEARCH_INSTEAD_OF_HOME.save(true);
        assertTrue("the bar an older switch made", BottomBarLayout.keepsHome(Arrays.asList("search", "PROFILE")));
        assertFalse(BottomBarLayout.keepsHome(Collections.singletonList("PROFILE")));
    }

    @Test public void pausedPutsTikToksBarBack() throws Exception {
        save("PROFILE", "HOME", "INBOX", "search");
        arrange();
        assertEquals("PROFILE,HOME,INBOX,search", shown());
        PausedProcess.set(true);
        arrange();
        assertEquals(String.join(",", TIKTOKS), shown());
    }

    @Test @Config(qualifiers = "ar-ldrtl") public void aRightToLeftBarStartsAtTheRight() throws Exception {
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        save("PROFILE", "HOME", "INBOX");
        arrange();
        assertEquals("INBOX,HOME,PROFILE", shown());
    }

    @Test public void theFilterLeavesOutWhatWasTakenOff() throws Exception {
        save("PUBLISH", "PROFILE");
        List<Object> tabs = new ArrayList<>();
        for (String key : TIKTOKS) tabs.add(new Tab(key));
        List<String> kept = new ArrayList<>();
        for (Object tab : NavigationTabsFilter.filterBottomTabs(tabs)) kept.add(((Tab) tab).tag);
        assertEquals("Home stays for the feed", Arrays.asList("HOME", "PUBLISH", "PROFILE"), kept);
        assertEquals(TIKTOKS, NavigationTabsFilter.madeBottomTabs());
        assertEquals(kept, NavigationTabsFilter.keptBottomTabs());
    }

    public static final class Tab {
        final String tag;

        Tab(String tag) {
            this.tag = tag;
        }

        public String getTag() {
            return tag;
        }
    }

    private void arrange() {
        SearchInsteadOfHome.apply(activity);
        SearchBottomTab.apply(activity);
        ShortcutBottomTab.apply(activity);
        BottomBarArranger.apply(activity);
        idle();
        BottomBarArranger.apply(activity);
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private List<View> children() {
        List<View> children = new ArrayList<>();
        for (int i = 0; i < bar.getChildCount(); i++) children.add(bar.getChildAt(i));
        return children;
    }

    private LinearLayout.LayoutParams params(String key) {
        return (LinearLayout.LayoutParams) bar.getChildAt(TIKTOKS.indexOf(key)).getLayoutParams();
    }

    /** The buttons with a place on the bar, from left to right, which also have to touch. */
    private String shown() {
        List<View> children = children();
        List<View> wide = new ArrayList<>(children);
        wide.removeIf(view -> view.getWidth() == 0);
        wide.sort(Comparator.comparingInt(View::getLeft));
        List<String> keys = new ArrayList<>();
        int at = wide.get(0).getLeft();
        for (View view : wide) {
            assertEquals("a gap or an overlap in the bar", at, view.getLeft());
            at = view.getRight();
            int child = children.indexOf(view);
            String key = child < TIKTOKS.size() ? TIKTOKS.get(child) : ((SearchBottomTab.Cell) view).key;
            keys.add(key.equals("HOME") && SearchInsteadOfHome.isOn() ? "search" : key);
        }
        return String.join(",", keys);
    }
}
