/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;

/** Reading which buttons are on the bar, for the settings' picture of it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BottomBarTabsTest {
    private ActivityController<Activity> owner;
    private Activity activity;
    private LinearLayout bar;

    @Before public void setUp() {
        BottomBarTabs.resetForTests();
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = owner.get();
        Utils.setContext(activity);
        bar = new LinearLayout(activity);
        activity.setContentView(bar);
    }

    @After public void tearDown() {
        BottomBarTabs.resetForTests();
        Settings.BOTTOM_NAVIGATION.resetToDefault();
        Settings.BOTTOM_NAVIGATION_TABS.resetToDefault();
        Settings.SHOP_BOTTOM_TAB.resetToDefault();
        Settings.SEARCH_INSTEAD_OF_HOME.resetToDefault();
        owner.pause().stop().destroy();
    }

    private View add(String tag, View tab) {
        if (tag != null) BottomTabLabels.tabCreated(tab, tag);
        bar.addView(tab);
        return tab;
    }

    /** Puts the tabs side by side in the order given, whatever their order in the bar. */
    private void place(View... order) {
        for (int i = 0; i < order.length; i++) order[i].layout(i * 100, 0, i * 100 + 100, 100);
        BottomBarTabs.follow(bar.getChildAt(0));
    }

    private List<String> names() {
        List<String> names = new ArrayList<>();
        for (BottomBarTabs.Tab tab : BottomBarTabs.now(activity)) names.add(tab.name);
        return names;
    }

    @Test public void theBarOnScreenIsReadInTheOrderItShows() {
        View home = add("HOME", new View(activity));
        View create = add(null, new View(activity));
        View inbox = add("NOTIFICATION", new View(activity));
        View search = add(null, new SearchBottomTab.Cell(activity));
        View gone = add("USER", new View(activity));
        gone.setVisibility(View.GONE);
        place(search, home, create, inbox);
        assertEquals(Arrays.asList("Search", "Home", "Create", "Inbox"), names());
        List<BottomBarTabs.Tab> tabs = BottomBarTabs.now(activity);
        assertTrue(tabs.get(1).isHome());
        assertFalse("Search only opens a page", tabs.get(0).staysPicked);
        assertFalse("Create only opens the camera", tabs.get(2).staysPicked);
        assertTrue(tabs.get(3).staysPicked);
    }

    @Test public void aTabNoOptionKnowsKeepsTikToksName() {
        View home = add("HOME", new View(activity));
        SearchInsteadOfHomeTest.FakeTab strange = new SearchInsteadOfHomeTest.FakeTab(activity);
        strange.title.setText("Nearby");
        add("NEARBY_LIVE", strange);
        place(home, strange);
        assertEquals(Arrays.asList("Home", "Nearby"), names());
    }

    @Test public void beforeTheBarWasSeenItsTikToksWithTheReadersFilter() {
        assertEquals(Arrays.asList("Home", "Friends", "Create", "Inbox", "Profile"), names());
        Settings.SHOP_BOTTOM_TAB.save(true);
        assertEquals(Arrays.asList("Home", "Shop", "Create", "Inbox", "Profile"), names());
        Settings.BOTTOM_NAVIGATION_TABS.save("HOME,INBOX,PROFILE");
        Settings.BOTTOM_NAVIGATION.save(true);
        assertEquals(Arrays.asList("Home", "Inbox", "Profile"), names());
    }

    @Test public void everyButtonHasAnIconInEverySet() {
        View home = add("HOME", new View(activity));
        View search = add(null, new SearchBottomTab.Cell(activity));
        View create = add(null, new View(activity));
        place(home, search, create);
        for (String set : new String[]{BottomTabIcons.TIKTOK, BottomTabIcons.ORIGINAL, BottomTabIcons.NEW_STYLE_1,
                BottomTabIcons.NEW_STYLE_2}) {
            for (BottomBarTabs.Tab tab : BottomBarTabs.now(activity)) {
                assertTrue(tab.name, tab.icon(activity, set, true, true, Color.WHITE).getIntrinsicWidth() > 0);
            }
            assertTrue(BottomBarTabs.homeIcon(activity, set, true, Color.WHITE).getIntrinsicWidth() > 0);
        }
    }
}
