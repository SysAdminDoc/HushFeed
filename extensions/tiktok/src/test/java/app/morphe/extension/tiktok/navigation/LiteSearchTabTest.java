/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.widget.FrameLayout;
import android.widget.TextView;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/** Search in place of Explore (#860): the name, icon and tap of TikTok Lite's bottom tabs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiteSearchTabTest {
    private static final int OWN = 11;
    private static final int MAGNIFIER = 22;

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private Activity activity;
    private FrameLayout tab;
    private TextView label;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        tab = new FrameLayout(activity);
        label = new TextView(activity);
        tab.addView(label);
        LiteSearchTab.searchOffForTests = false;
        Settings.LITE_SEARCH_TAB.save(true);
    }

    @After
    public void tearDown() {
        // The tab that says Search is kept between calls: another name on it lets it go.
        LiteSearchTab.name(label, "HOME");
        LiteSearchTab.searchOffForTests = false;
        Settings.LITE_SEARCH_TAB.save(false);
    }

    /** What Lite does to a tab: writes its name, then draws its icon. */
    private int bind(String name, String tag) {
        label.setText(name);
        LiteSearchTab.name(label, tag);
        return LiteSearchTab.icon(OWN, MAGNIFIER, tag);
    }

    private Intent opened() {
        return Shadows.shadowOf(activity).getNextStartedActivity();
    }

    @Test
    public void exploreTurnsIntoSearchAndATapOpensLitesSearchPage() {
        assertEquals(MAGNIFIER, bind("Explore", "EXPLORE"));
        assertEquals("Search", label.getText().toString());
        assertTrue(LiteSearchTab.opens(tab));
        Intent search = opened();
        assertNotNull("no page opened", search);
        assertEquals(LiteSearchTab.SEARCH_PAGE, search.getComponent().getClassName());
        assertEquals(activity.getPackageName(), search.getComponent().getPackageName());
        assertEquals("searchTransfer", search.getStringExtra("destination"));
        assertEquals("homepage_hot", search.getStringExtra("enter_from"));
    }

    @Test
    public void everyOtherTabStaysLites() {
        for (String tag : new String[]{"HOME", "DISCOVER", "NOTIFICATION", "USER", "", null}) {
            assertEquals(tag, OWN, bind("Lite's name", tag));
            assertEquals("Lite's name", label.getText().toString());
            assertFalse(tag, LiteSearchTab.opens(tab));
        }
        assertNull(opened());
    }

    @Test
    public void onlyTheTabThatSaysSearchOpensIt() {
        bind("Explore", "EXPLORE");
        FrameLayout other = new FrameLayout(activity);
        other.addView(new TextView(activity));
        assertFalse(LiteSearchTab.opens(other));
        assertFalse(LiteSearchTab.opens(null));
        // Lite reuses the view for another tab.
        bind("Friends", "DISCOVER");
        assertFalse(LiteSearchTab.opens(tab));
        assertNull(opened());
    }

    @Test
    public void exploreStaysWithTheSwitchOff() {
        Settings.LITE_SEARCH_TAB.save(false);
        assertEquals(OWN, bind("Explore", "EXPLORE"));
        assertEquals("Explore", label.getText().toString());
        assertFalse(LiteSearchTab.opens(tab));
        assertNull(opened());
    }

    @Test
    public void exploreStaysWhenFamilyPairingTurnedSearchOff() {
        LiteSearchTab.searchOffForTests = true;
        assertEquals(OWN, bind("Explore", "EXPLORE"));
        assertEquals("Explore", label.getText().toString());
        assertFalse(LiteSearchTab.opens(tab));
        // Turned off while the tab still says Search: the tap goes to Explore, as Lite has it.
        LiteSearchTab.searchOffForTests = false;
        bind("Explore", "EXPLORE");
        LiteSearchTab.searchOffForTests = true;
        assertFalse(LiteSearchTab.opens(tab));
        assertNull(opened());
    }
}
