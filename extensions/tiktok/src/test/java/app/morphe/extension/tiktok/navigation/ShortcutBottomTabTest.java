package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.FeedNavigationPreferenceCategory;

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

/**
 * The extra bottom button (#659): the page picked gets one more cell after TikTok's last tab,
 * after Search in the bottom bar when that's on too, and a tap opens that page of TikTok's.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ShortcutBottomTabTest {
    private static final int HOME_ID = 0x7f0a4b89;

    /** A settings page to build Feed tabs' rows on. */
    @SuppressWarnings("deprecation")
    public static class Host extends android.preference.PreferenceFragment {
    }

    private ActivityController<Activity> owner;
    private Activity activity;
    private LinearLayout bar;
    private SearchInsteadOfHomeTest.FakeTab home;
    private SearchInsteadOfHomeTest.FakeTab inbox;
    private SearchInsteadOfHomeTest.FakeTab profile;

    @Before public void setUp() {
        HomeTabSettingsShortcut.resetForTests();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", true);
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = owner.get();
        Utils.setContext(activity);
        PausedProcess.set(false);
        FrameLayout content = new FrameLayout(activity);
        bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        content.addView(bar, new FrameLayout.LayoutParams(-1, 138, Gravity.BOTTOM));
        activity.setContentView(content);
        fillBar();
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.2.1:q41", HOME_ID);
    }

    private void fillBar() {
        bar.removeAllViews();
        home = tab("Home");
        home.setId(HOME_ID);
        inbox = tab("Inbox");
        profile = tab("Profile");
        idle();
    }

    private SearchInsteadOfHomeTest.FakeTab tab(String name) {
        SearchInsteadOfHomeTest.FakeTab tab = new SearchInsteadOfHomeTest.FakeTab(activity);
        tab.title.setText(name);
        bar.addView(tab, new LinearLayout.LayoutParams(0, -1, 1f));
        return tab;
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        HomeTabSettingsShortcut.resetForTests();
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.2.1:q41", 0);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", false);
        Settings.BOTTOM_SHORTCUT_TAB.resetToDefault();
        Settings.SEARCH_BOTTOM_TAB.resetToDefault();
        owner.pause().stop().destroy();
    }

    @Test public void startsWithNoButton() {
        assertEquals(ShortcutBottomTab.OFF, Settings.BOTTOM_SHORTCUT_TAB.defaultValue);
        installAndResume();
        assertEquals("a button showed with nothing picked", 3, bar.getChildCount());
    }

    @Test public void watchHistoryOpensTikToksWatchHistoryPage() {
        Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.WATCH_HISTORY);
        installAndResume();
        SearchBottomTab.Cell button = lastCell();
        assertEquals("History", button.name.getText().toString());
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) button.getLayoutParams();
        assertEquals("the button doesn't take an even share of the bar", 1f, params.weight, 0f);

        assertTrue(button.performClick());
        Intent opened = Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull("a tap opened nothing", opened);
        assertEquals(Intent.ACTION_VIEW, opened.getAction());
        Uri page = opened.getData();
        assertEquals(ProfileTabWatchHistory.WATCH_HISTORY_URI, String.valueOf(page));
        assertEquals("Watch history opened outside TikTok", activity.getPackageName(), opened.getPackage());
    }

    @Test public void eachPageHasItsOwnNameAndMark() {
        String[] pages = {ShortcutBottomTab.WATCH_HISTORY, ShortcutBottomTab.ACTIVITY_CENTER,
                ShortcutBottomTab.FAVORITES, ShortcutBottomTab.TIKTOK_SETTINGS};
        String[] names = {"History", "Activity", "Favorites", "Settings"};
        ShortcutGlyph.Kind[] marks = {ShortcutGlyph.Kind.CLOCK, ShortcutGlyph.Kind.BELL,
                ShortcutGlyph.Kind.BOOKMARK, ShortcutGlyph.Kind.GEAR};
        installAndResume();
        SearchBottomTab.Cell before = null;
        for (int i = 0; i < pages.length; i++) {
            Settings.BOTTOM_SHORTCUT_TAB.save(pages[i]);
            layoutPass();
            SearchBottomTab.Cell button = lastCell();
            if (before != null) assertNotSame("a new pick kept the old button", before, button);
            assertEquals(names[i], button.name.getText().toString());
            assertEquals(names[i], String.valueOf(button.getContentDescription()));
            assertTrue(button.shortcut != null && button.shortcut.kind() == marks[i]);
            assertEquals("one button, not one per pick", 4, bar.getChildCount());
            before = button;
        }
    }

    @SuppressWarnings("deprecation")
    @Test public void itsChoiceSitsUnderSearchInTheBottomBar() {
        android.preference.PreferenceFragment host = new Host();
        activity.getFragmentManager().beginTransaction().add(host, "host").commitNow();
        android.preference.PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(activity);
        FeedNavigationPreferenceCategory page = new FeedNavigationPreferenceCategory(activity, screen);
        int search = -1;
        int button = -1;
        for (int i = 0; i < page.getPreferenceCount(); i++) {
            String key = page.getPreference(i).getKey();
            if (Settings.SEARCH_BOTTOM_TAB.key.equals(key)) search = i;
            if (Settings.BOTTOM_SHORTCUT_TAB.key.equals(key)) button = i;
        }
        assertTrue("Feed tabs has no row for the extra button", button >= 0);
        assertEquals("the row isn't right under Search in the bottom bar", search + 1, button);
        android.preference.ListPreference row = (android.preference.ListPreference) page.getPreference(button);
        assertArrayEquals(new CharSequence[]{ShortcutBottomTab.OFF, ShortcutBottomTab.WATCH_HISTORY,
                ShortcutBottomTab.ACTIVITY_CENTER, ShortcutBottomTab.FAVORITES, ShortcutBottomTab.TIKTOK_SETTINGS},
                row.getEntryValues());
        assertEquals("None", String.valueOf(row.getEntries()[0]));
    }

    @Test public void favoritesAndSettingsOpenThroughTikToksOwnRouter() {
        com.bytedance.router.SmartRouter.OPENED.clear();
        try {
            Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.FAVORITES);
            installAndResume();
            assertTrue(lastCell().performClick());
            Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.TIKTOK_SETTINGS);
            layoutPass();
            assertTrue(lastCell().performClick());
            assertEquals(java.util.List.of("aweme://favorite", "aweme://setting"),
                    com.bytedance.router.SmartRouter.OPENED);
        } finally {
            com.bytedance.router.SmartRouter.OPENED.clear();
        }
    }

    @Test public void itComesAfterTheSearchTabAndBothStayPut() {
        Settings.SEARCH_BOTTOM_TAB.save(true);
        Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.FAVORITES);
        installAndResume();
        assertEquals(5, bar.getChildCount());
        View search = bar.getChildAt(3);
        View button = bar.getChildAt(4);
        assertSame(SearchBottomTab.cellForTests(), search);
        assertSame(ShortcutBottomTab.cellForTests(), button);
        layoutPass();
        layoutPass();
        assertSame("the Search tab and the button swapped places", search, bar.getChildAt(3));
        assertSame(button, bar.getChildAt(4));

        fillBar();
        layoutPass();
        assertEquals(5, bar.getChildCount());
        assertSame("the rebuilt bar lost the order", search, bar.getChildAt(3));
        assertSame(button, bar.getChildAt(4));
    }

    @Test public void noneOrPausedLeavesTheBarTikToks() {
        Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.ACTIVITY_CENTER);
        installAndResume();
        assertEquals(4, bar.getChildCount());

        PausedProcess.set(true);
        layoutPass();
        assertEquals("a paused Hushfeed kept the button", 3, bar.getChildCount());
        PausedProcess.set(false);
        layoutPass();
        assertEquals(4, bar.getChildCount());

        Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.OFF);
        layoutPass();
        assertEquals(3, bar.getChildCount());

        Settings.BOTTOM_SHORTCUT_TAB.save("liked_videos");
        layoutPass();
        assertEquals("a page with no way in got a button", 3, bar.getChildCount());
    }

    @Test public void theButtonLooksLikeTikToksUnselectedTabs() {
        home.setSelected(true);
        home.title.setTextColor(0xFFFFFFFF);
        inbox.title.setTextColor(0xFF8A8A8A);
        profile.title.setTextColor(0xFF8A8A8A);
        Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.WATCH_HISTORY);
        installAndResume();
        SearchBottomTab.Cell button = lastCell();
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(0xFF8A8A8A, button.name.getCurrentTextColor());
        assertEquals("the mark isn't the name's colour", 0xFF8A8A8A, button.shortcut.getColor());
    }

    private SearchBottomTab.Cell lastCell() {
        View last = bar.getChildAt(bar.getChildCount() - 1);
        assertSame("the button isn't last in the bar", ShortcutBottomTab.cellForTests(), last);
        return (SearchBottomTab.Cell) last;
    }

    private void installAndResume() {
        HomeTabSettingsShortcut.install(activity);
        owner.pause().resume();
        idle();
    }

    private void layoutPass() {
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();
        idle();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
