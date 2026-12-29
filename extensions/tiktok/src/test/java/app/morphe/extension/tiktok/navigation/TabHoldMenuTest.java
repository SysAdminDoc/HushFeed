package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.feed.SeeThroughBottomBar;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The menu a held Home, Inbox or Profile tab opens, and the holds it stands in for (#762). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h891dp-420dpi")
public class TabHoldMenuTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int HOME_ID = 0x7f0a4b89;
    private static final int INBOX_ID = 0x7f0a4b8d;
    private static final int PROFILE_ID = 0x7f0a4b8c;
    private static final int TAB_WIDTH = 200;

    /** In a method: a static field would load the settings before setUp gives them a context. */
    private static BooleanSetting[] picked() {
        return new BooleanSetting[] {
                Settings.HOLD_HOME_SEARCH, Settings.HOLD_HOME_FOLLOWING, Settings.HOLD_HOME_FRIENDS,
                Settings.HOLD_HOME_OTHER_TABS, Settings.HOLD_HOME_REFRESH, Settings.HOLD_HOME_CREATE,
                Settings.HOLD_HOME_IMAGE_SEARCH, Settings.HOLD_HOME_SETTINGS,
                Settings.HOLD_INBOX_READ_RECEIPTS,
                Settings.HOLD_PROFILE_SETTINGS, Settings.HOLD_PROFILE_WATCH_HISTORY,
                Settings.HOLD_PROFILE_ACTIVITY_CENTER, Settings.HOLD_PROFILE_SWITCH_ACCOUNT};
    }

    /** TikTok's main screen as far as the account sheet asks: a fragment manager by its kept name. */
    public static class Main extends Activity {
        final Object fragments = new Object();

        public Object getSupportFragmentManager() {
            return fragments;
        }
    }

    /** TikTok's tab host by its shape: one getter by activity, one switch by bundle, tag and flag. */
    public static class Host {
        static final List<String> opened = new ArrayList<>();

        static Host of(Activity activity) {
            return new Host();
        }

        void change(Bundle extras, String tag, boolean animated) {
            opened.add(tag);
        }

        void other(Bundle extras, String tag) {
            throw new AssertionError("not the switch");
        }
    }

    /** The account sheet's service, its opener's name kept and its origin class not. */
    public interface Profiles {
        void showInChooseAccountBottomSheet(Object fragments, Origin from, String reason, Bundle extras,
                DialogInterface.OnDismissListener gone, DialogInterface.OnCancelListener left);
    }

    public static final class Origin {
        final String method;
        final int leftOut;

        public Origin(String from, String method, String a, String b, String c, String d, int leftOut) {
            this.method = method;
            this.leftOut = leftOut;
        }
    }

    public static final class Managers {
        static Profiles profiles;

        public static Managers get() {
            return new Managers();
        }

        public Object getService(Class<?> type) {
            return type == Profiles.class ? profiles : null;
        }
    }

    public static final class Tab {
        private final String tag;

        Tab(String tag) {
            this.tag = tag;
        }

        public String tag() {
            return tag;
        }
    }

    private ActivityController<Main> owner;
    private Main activity;
    private LinearLayout bar;
    private View home;
    private View inbox;
    private View profile;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        HomeTabSettingsShortcut.resetForTests();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", true);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "hideReadReceiptsEnabled", true);
        PausedProcess.set(false);
        Host.opened.clear();
        owner = Robolectric.buildActivity(Main.class).setup().visible();
        activity = owner.get();
        Utils.setContext(activity);
        FrameLayout content = new FrameLayout(activity);
        bar = new LinearLayout(activity);
        home = addTab(HOME_ID);
        addTab(1);
        addTab(2);
        inbox = addTab(INBOX_ID);
        profile = addTab(PROFILE_ID);
        content.addView(bar, new FrameLayout.LayoutParams(-1, 138, Gravity.BOTTOM));
        activity.setContentView(content);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", HOME_ID);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qn0", INBOX_ID);
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qn1", PROFILE_ID);
        FeedTabs.classes = name -> {
            if (name.equals(FeedTabs.HOST_CLASS)) return Host.class;
            if (name.endsWith(".ServiceManager")) return Managers.class;
            if (name.endsWith(".IProfileService")) return Profiles.class;
            throw new ClassNotFoundException(name);
        };
        StartPage.signedInForTests = true;
        ShadowLooper.idleMainLooper();
    }

    private View addTab(int id) {
        View tab = new View(activity);
        tab.setId(id);
        tab.setOnClickListener(view -> { });
        bar.addView(tab, new LinearLayout.LayoutParams(0, -1, 1f));
        return tab;
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        HomeTabSettingsShortcut.resetForTests();
        NavigationTabsFilter.filterTopTabs(null);
        StartPage.signedInForTests = null;
        for (String name : new String[]{"48.4.2:qmz", "48.4.2:qn0", "48.4.2:qn1"}) {
            FeedVisibility.resolveForTests(activity.getPackageName(), name, 0);
        }
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", false);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "hideReadReceiptsEnabled", false);
        for (BooleanSetting setting : picked()) setting.resetToDefault();
        Settings.TAB_HOLD_MENU.resetToDefault();
        Settings.HOLD_HOME_HIDDEN_TABS.resetToDefault();
        Settings.HOME_TAB_OPENS_SETTINGS.resetToDefault();
        Settings.INBOX_TAB_FLIPS_READ_RECEIPTS.resetToDefault();
        Settings.HIDE_READ_RECEIPTS.resetToDefault();
        Settings.HIDE_FEED_TAB_STRIP.resetToDefault();
        Settings.FEED_NAVIGATION.resetToDefault();
        Settings.FEED_NAVIGATION_TABS.resetToDefault();
        Settings.FEED_NAVIGATION_OBSERVED_TABS.resetToDefault();
        Settings.FEED_NAVIGATION_BLOCK_NEW_TABS.resetToDefault();
        owner.pause().stop().destroy();
    }

    @Test public void offByDefaultEveryHoldIsWhatItWas() {
        installAndResume();

        assertTrue(home.performLongClick());
        assertNull("a menu opened with the switch off", TabHoldMenu.openForTests());
        assertEquals("morphe_settings", nextStarted().getAction());
        assertFalse(inbox.isLongClickable());
        assertFalse(profile.isLongClickable());
        assertFalse("TikTok's account sheet was taken over",
                ProfileTabWatchHistory.takesSwitcherPress(ProfileTabWatchHistory.PROFILE_TAG));
    }

    @Test public void aHeldHomeListsTheFeedTabsTikTokHasAndATapSwitchesToOne() {
        turnOn();
        NavigationTabsFilter.filterTopTabs(tabs("STEM", "Following", "FRIENDS_FEED", "For You"));

        assertTrue(home.performLongClick());
        assertNull("the settings opened as well", nextStarted());
        assertEquals(Arrays.asList("Search", "Following", "Friends", "STEM", "Hushfeed settings"), rows());

        tap("Following");
        assertEquals(Collections.singletonList("Following"), Host.opened);
        assertFalse("the menu stayed open after a tap", isShowing());

        home.performLongClick();
        tap("STEM");
        assertEquals(Arrays.asList("Following", "STEM"), Host.opened);
        home.performLongClick();
        tap("Search");
        assertTrue(String.valueOf(nextStarted().getData()).contains("search"));
        home.performLongClick();
        tap("Hushfeed settings");
        assertEquals("morphe_settings", nextStarted().getAction());
    }

    /** #784: with Create off the bottom bar, the menu is the way to the camera. */
    @Test public void createIsARowOnceItIsPickedAndOpensTikToksCamera() {
        turnOn();
        home.performLongClick();
        assertFalse("Create was in the menu before it was picked", rows().contains("Create"));

        Settings.HOLD_HOME_CREATE.save(true);
        home.performLongClick();
        assertEquals(Arrays.asList("Create", "Hushfeed settings"), rows().subList(rows().size() - 2, rows().size()));
        tap("Create");
        Intent camera = nextStarted();
        assertEquals(Intent.ACTION_VIEW, camera.getAction());
        assertEquals(activity.getPackageName(), camera.getPackage());
        assertEquals("openRecord", camera.getData().getHost());

        for (BooleanSetting setting : picked()) setting.save(setting == Settings.HOLD_HOME_CREATE);
        home.performLongClick();
        assertEquals("Create alone still makes a menu", Arrays.asList("Create"), rows());
    }

    /** #784: with no post in front there's no picture to search with, so the row stays out. */
    @Test public void searchThisImageStaysOutWithNoPostInFront() {
        turnOn();
        Settings.HOLD_HOME_IMAGE_SEARCH.save(true);
        home.performLongClick();
        assertTrue(rows().contains("Hushfeed settings"));
        assertFalse(rows().contains("Search this image"));
    }

    /** #790: with a Home tap and a pull down both keeping the feed, the menu still gets a fresh one. */
    @Test public void refreshForYouIsARowOnceItIsPickedAndLoadsTheFeedOverWhateverIsKept() {
        turnOn();
        NavigationTabsFilter.filterTopTabs(tabs("Following", "For You"));
        home.performLongClick();
        assertFalse("it was in the menu before it was picked", rows().contains("Refresh For You"));

        Settings.HOLD_HOME_REFRESH.save(true);
        Settings.KEEP_FOR_YOU_ON_TAB_TAP.save(true);
        Settings.KEEP_FOR_YOU_ON_PULL_DOWN.save(true);
        List<Object> asked = new ArrayList<>();
        FeedRefresh.refreshForTests = page -> asked.add(page);
        ForYouPage page = new ForYouPage();
        FeedRefresh.forYouIs(page);
        try {
            home.performLongClick();
            tap("Refresh For You");
            assertEquals("the page TikTok has up", Collections.singletonList((Object) page), asked);
            assertEquals("Home goes to For You first", 1, Host.opened.size());

            // TikTok closed that page and hasn't made another. It loads as it's made.
            page.up = false;
            home.performLongClick();
            tap("Refresh For You");
            assertEquals("a page that's gone was asked", 1, asked.size());
            assertEquals(2, Host.opened.size());
        } finally {
            Settings.KEEP_FOR_YOU_ON_TAB_TAP.resetToDefault();
            Settings.KEEP_FOR_YOU_ON_PULL_DOWN.resetToDefault();
            FeedRefresh.resetForTests();
        }

        for (BooleanSetting setting : picked()) setting.save(setting == Settings.HOLD_HOME_REFRESH);
        home.performLongClick();
        assertEquals("alone it still makes a menu", Arrays.asList("Refresh For You"), rows());
    }

    /** TikTok's For You page as far as the refresh asks. */
    public static final class ForYouPage {
        boolean up = true;

        public boolean isViewValid() {
            return up;
        }
    }

    @Test public void forYouIsARowOnlyWhileTheTabNamesAreHidden() {
        turnOn();
        NavigationTabsFilter.filterTopTabs(tabs("Following", "For You"));
        home.performLongClick();
        assertFalse(rows().contains("For You"));

        Settings.HIDE_FEED_TAB_STRIP.save(true);
        home.performLongClick();
        assertTrue(rows().contains("For You"));
    }

    @Test public void onlyTheActionsPickedShowAndATabWithNoneKeepsItsOldHold() {
        turnOn();
        for (BooleanSetting setting : picked()) setting.save(false);
        Settings.HOLD_PROFILE_ACTIVITY_CENTER.save(true);
        layoutPass();

        assertTrue(home.performLongClick());
        assertNull(TabHoldMenu.openForTests());
        assertEquals("Home lost its old hold", "morphe_settings", nextStarted().getAction());
        assertFalse(inbox.isLongClickable());
        assertTrue(profile.performLongClick());
        assertEquals(Collections.singletonList("Activity center"), rows());
    }

    @Test public void aHeldInboxTurnsReadReceiptsOnAndOffFromItsMenu() {
        turnOn();

        assertTrue(inbox.performLongClick());
        assertFalse("the hold itself flipped the receipts", Settings.HIDE_READ_RECEIPTS.get());
        tap("Hide read receipts");
        assertTrue(Settings.HIDE_READ_RECEIPTS.get());
        inbox.performLongClick();
        tap("Show read receipts");
        assertFalse(Settings.HIDE_READ_RECEIPTS.get());
    }

    @Test public void onAnAccountWithTikToksOwnProfileHoldTheMenuOpensTikToksSheetFromItsRow() {
        List<Object[]> shown = new ArrayList<>();
        Managers.profiles = (fragments, from, reason, extras, gone, left) ->
                shown.add(new Object[]{fragments, from, reason});
        turnOn();

        assertTrue(ProfileTabWatchHistory.takesSwitcherPress(ProfileTabWatchHistory.PROFILE_TAG));
        assertEquals(Arrays.asList("Hushfeed settings", "Watch history", "Activity center", "Switch account"), rows());
        assertEquals("the sheet opened with the menu", 0, shown.size());

        tap("Switch account");
        assertEquals(1, shown.size());
        assertSame(activity.fragments, shown.get(0)[0]);
        assertEquals("long_press", ((Origin) shown.get(0)[1]).method);
        assertEquals("switch_account_long_press", shown.get(0)[2]);
    }

    @Test public void signedOutThereIsNoSwitchAccountRow() {
        StartPage.signedInForTests = false;
        turnOn();
        profile.performLongClick();
        assertFalse(rows().contains("Switch account"));
    }

    @Test public void whenTheMenuCannotShowTikToksProfileHoldIsLeftAlone() {
        turnOn();
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qn1", 0);
        bar.removeView(profile);
        assertFalse(ProfileTabWatchHistory.takesSwitcherPress(ProfileTabWatchHistory.PROFILE_TAG));
        assertNull(TabHoldMenu.openForTests());
    }

    @Test public void pausedTheHoldsGoBackToWhatTheyWere() {
        turnOn();
        assertTrue(inbox.isLongClickable());

        PausedProcess.set(true);
        layoutPass();
        assertFalse(inbox.isLongClickable());
        assertFalse(profile.isLongClickable());
        assertTrue(home.performLongClick());
        assertNull(TabHoldMenu.openForTests());
        assertEquals("a paused Home hold still leads back to the settings", "morphe_settings", nextStarted().getAction());
    }

    @Test public void aTapOutsideClosesTheMenuAndTheScreenBehindIsNotDimmed() {
        turnOn();
        home.performLongClick();
        Dialog menu = TabHoldMenu.openForTests();
        assertTrue(menu.isShowing());
        assertEquals(0, menu.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND);

        long now = SystemClock.uptimeMillis();
        MotionEvent outside = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, -400, -400, 0);
        menu.dispatchTouchEvent(outside);
        outside.recycle();
        ShadowLooper.idleMainLooper();
        assertFalse("a tap outside left the menu open", menu.isShowing());
    }

    @Test public void theMenuGoesWithTheMainScreen() {
        turnOn();
        home.performLongClick();
        Dialog menu = TabHoldMenu.openForTests();
        TabHoldMenu.dismiss();
        assertFalse(menu.isShowing());
    }

    @Test public void theMenuSitsOnTheTabsOuterEdgeOrOverItsMiddle() {
        int margin = 20;
        // Home at the left edge, Profile at the right, Inbox fourth of five on a 1080 wide screen.
        assertEquals(40, TabHoldMenu.left(40, TAB_WIDTH, 500, 0, 1080, margin));
        assertEquals(1040 - 500, TabHoldMenu.left(840, TAB_WIDTH, 500, 0, 1080, margin));
        assertEquals(640 + 100 - 250, TabHoldMenu.left(640, TAB_WIDTH, 500, 0, 1080, margin));
        // A wide menu over a middle tab stops at the margin, and so does one on a bar with no inset.
        assertEquals(1080 - margin - 700, TabHoldMenu.left(640, TAB_WIDTH, 700, 0, 1080, margin));
        assertEquals(margin, TabHoldMenu.left(0, TAB_WIDTH, 500, 0, 1080, margin));
    }

    @Test public void theMenuEndsAboveTheBarAndAboveAFloatingOne() throws Exception {
        turnOn();
        home.performLongClick();
        WindowManager.LayoutParams plain = TabHoldMenu.openForTests().getWindow().getAttributes();
        int[] at = new int[2];
        bar.getLocationOnScreen(at);
        assertEquals(at[1], TabHoldMenu.barTop(home));
        assertTrue("the menu covers the bar", plain.y + plain.height < at[1]);
        assertTrue("the menu is off the top", plain.y > 0);

        Class<?> pill = Class.forName("app.morphe.extension.tiktok.feed.SeeThroughBottomBar$FloatingBackground");
        Constructor<?> maker = pill.getDeclaredConstructor(float.class);
        maker.setAccessible(true);
        bar.setBackground((Drawable) maker.newInstance(activity.getResources().getDisplayMetrics().density));
        int rise = SeeThroughBottomBar.riseOver(bar);
        assertTrue("the pill doesn't stand over the bar here, so this proves nothing", rise > 0);
        home.performLongClick();
        WindowManager.LayoutParams floating = TabHoldMenu.openForTests().getWindow().getAttributes();
        assertEquals(plain.y - rise, floating.y);
    }

    @Test public void tabsTurnedOffStayInHomeOnlyWhileTheMenuKeepsThem() {
        Settings.FEED_NAVIGATION.save(true);
        Settings.FEED_NAVIGATION_TABS.save("HOT");
        Settings.FEED_NAVIGATION_OBSERVED_TABS.save("HOT,FOLLOWING,STEM");
        Settings.FEED_NAVIGATION_BLOCK_NEW_TABS.save(true);
        List<Tab> all = tabs("STEM", "Following", "For You");
        turnOn();
        assertEquals(1, NavigationTabsFilter.filterTopTabs(all).size());
        home.performLongClick();
        assertEquals("a tab with no page got a row", Arrays.asList("Search", "Hushfeed settings"), rows());

        Settings.HOLD_HOME_HIDDEN_TABS.save(true);
        assertEquals(all, new ArrayList<>(NavigationTabsFilter.filterTopTabs(all)));
        assertTrue("the kept tabs brought the lone For You's name back", NavigationTabsFilter.shouldHideLoneForYouHeader());
        View stem = new View(activity);
        ForYouTabSettingsShortcut.onTopTab(stem, "STEM");
        assertEquals("a kept tab's name shows over the feed", View.GONE, stem.getVisibility());
        ForYouTabSettingsShortcut.onTopTab(stem, "For You");
        assertEquals("a reused name stayed hidden", View.VISIBLE, stem.getVisibility());
        home.performLongClick();
        assertEquals("For You has no name over the feed and no row either",
                Arrays.asList("Search", "Following", "STEM", "For You", "Hushfeed settings"), rows());
        tap("For You");
        assertEquals(Collections.singletonList("For You"), Host.opened);

        Settings.TAB_HOLD_MENU.save(false);
        assertEquals("the menu is off and the tabs stayed", 1, NavigationTabsFilter.filterTopTabs(all).size());
    }

    @Test public void aTabTurnedOffStaysInHomeOnlyWithItsOwnRowPicked() {
        onlyForYouOnTheStrip();
        List<Tab> all = tabs("STEM", "Following", "FRIENDS_FEED", "For You");
        turnOn();
        Settings.HOLD_HOME_HIDDEN_TABS.save(true);
        Settings.HOLD_HOME_OTHER_TABS.save(false);
        assertEquals(Arrays.asList("Following", "FRIENDS_FEED", "For You"), kept(all));
        home.performLongClick();
        assertEquals(Arrays.asList("Search", "Following", "Friends", "Hushfeed settings"), rows());

        Settings.HOLD_HOME_FOLLOWING.save(false);
        assertEquals(Arrays.asList("FRIENDS_FEED", "For You"), kept(all));

        Settings.HOLD_HOME_FRIENDS.save(false);
        Settings.HOLD_HOME_OTHER_TABS.save(true);
        assertEquals("a tab stayed in Home with no row to reach it", Arrays.asList("STEM", "For You"), kept(all));

        Settings.HOLD_HOME_OTHER_TABS.save(false);
        assertEquals("the menu has rows, none of them a feed", Collections.singletonList("For You"), kept(all));
    }

    /** For You can't be turned off, so nothing is left to name only when TikTok hands over a list without it. */
    @Test public void withNoTabLeftToNameTheStripKeepsTikToksNames() {
        onlyForYouOnTheStrip();
        List<Tab> all = tabs("STEM", "Following");
        turnOn();
        assertEquals("with no hidden tab kept", Arrays.asList("STEM", "Following"), kept(all));

        Settings.HOLD_HOME_HIDDEN_TABS.save(true);
        assertEquals(Arrays.asList("STEM", "Following"), kept(all));
        View stem = new View(activity);
        ForYouTabSettingsShortcut.onTopTab(stem, "STEM");
        assertEquals("every name went off the strip", View.VISIBLE, stem.getVisibility());
    }

    private static void onlyForYouOnTheStrip() {
        Settings.FEED_NAVIGATION.save(true);
        Settings.FEED_NAVIGATION_TABS.save("HOT");
        Settings.FEED_NAVIGATION_OBSERVED_TABS.save("HOT,FOLLOWING,STEM," + NavigationTabOptions.FRIENDS);
        Settings.FEED_NAVIGATION_BLOCK_NEW_TABS.save(true);
    }

    private static List<String> kept(List<Tab> all) {
        List<String> tags = new ArrayList<>();
        for (Object tab : NavigationTabsFilter.filterTopTabs(all)) tags.add(((Tab) tab).tag());
        return tags;
    }

    private void turnOn() {
        Settings.TAB_HOLD_MENU.save(true);
        installAndResume();
    }

    private void installAndResume() {
        HomeTabSettingsShortcut.install(activity);
        owner.pause().resume();
        ShadowLooper.idleMainLooper();
    }

    private void layoutPass() {
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();
    }

    private static List<Tab> tabs(String... tags) {
        List<Tab> tabs = new ArrayList<>();
        for (String tag : tags) tabs.add(new Tab(tag));
        return tabs;
    }

    private static boolean isShowing() {
        Dialog menu = TabHoldMenu.openForTests();
        return menu != null && menu.isShowing();
    }

    private static List<String> rows() {
        Dialog menu = TabHoldMenu.openForTests();
        assertNotNull("no menu opened", menu);
        List<String> names = new ArrayList<>();
        collect(menu.getWindow().getDecorView(), names, null);
        return names;
    }

    /** Taps the row with the name. */
    private static void tap(String name) {
        Dialog menu = TabHoldMenu.openForTests();
        assertNotNull("no menu opened", menu);
        List<String> names = new ArrayList<>();
        View[] row = new View[1];
        collect(menu.getWindow().getDecorView(), names, (text, view) -> {
            if (text.equals(name)) row[0] = view;
        });
        assertNotNull(name + " isn't in " + names, row[0]);
        assertTrue(row[0].performClick());
        ShadowLooper.idleMainLooper();
    }

    private interface Found {
        void row(String name, View row);
    }

    private static void collect(View view, List<String> names, Found found) {
        if (view instanceof TextView && ((View) view.getParent()).isClickable()) {
            String name = ((TextView) view).getText().toString();
            names.add(name);
            if (found != null) found.row(name, (View) view.getParent());
        }
        if (!(view instanceof ViewGroup)) return;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) collect(((ViewGroup) view).getChildAt(i), names, found);
    }

    private Intent nextStarted() {
        ShadowLooper.idleMainLooper();
        return Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
    }
}
