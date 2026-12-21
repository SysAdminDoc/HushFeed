package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.TextView;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StartCoverTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private ActivityController<Activity> controller;
    private Activity activity;
    /** Bottom tab icon views, as TikTok's bar builds them, by tag. */
    private View home;
    private View profile;
    private boolean labelsWere;

    @Before public void setUp() {
        labelsWere = SettingsStatus.bottomTabLabelsEnabled;
        SettingsStatus.bottomTabLabelsEnabled = true;
        Settings.START_PAGE.resetToDefault();
        HookStatus.clear();
        StartPage.resetForTests();
        controller = Robolectric.buildActivity(Activity.class,
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)).setup();
        activity = controller.get();
        FrameLayout bar = new FrameLayout(activity);
        activity.setContentView(bar);
        home = tab(bar, "HOME");
        profile = tab(bar, "USER");
        home.setSelected(true);
    }

    @After public void tearDown() {
        // A bar left on screen would answer the next test's cover.
        controller.pause().stop().destroy();
        SettingsStatus.bottomTabLabelsEnabled = labelsWere;
        Settings.START_PAGE.resetToDefault();
        HookStatus.clear();
        StartPage.resetForTests();
    }

    private static View tab(ViewGroup bar, String tag) {
        View icon = new View(bar.getContext());
        bar.addView(icon);
        BottomTabLabels.tabCreated(icon, tag);
        return icon;
    }

    private StartCover.Cover cover() {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        for (int i = 0; i < decor.getChildCount(); i++) {
            if (decor.getChildAt(i) instanceof StartCover.Cover) return (StartCover.Cover) decor.getChildAt(i);
        }
        return null;
    }

    private void frame() {
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void inboxStartsOnItsTabRatherThanTheNeighboringAddPeopleAction() {
        checkInbox(true, false, 1);
    }

    @Test public void noScreenReaderLeavesInputFocusAlone() {
        checkInbox(false, false, 0);
    }

    @Test public void anIndependentCurtainKeepsInboxOutOfReach() {
        checkInbox(true, true, 0);
    }

    @Test public void aHiddenTabIconCannotTakeTheFirstFocus() {
        checkInbox(true, false, 0, true, false);
    }

    @Test public void aTransparentLabelCannotTakeTheFirstFocus() {
        checkInbox(true, false, 0, false, true);
    }

    private void checkInbox(boolean exploring, boolean hidden, int expected) {
        checkInbox(exploring, hidden, expected, false, false);
    }

    private void checkInbox(boolean exploring, boolean hidden, int expected, boolean invisible, boolean transparent) {
        checkInbox(exploring, hidden, expected, invisible, transparent, 0);
    }

    @Test public void aTabLabelClippedByItsParentDoesNotTakeFocus() {
        checkInbox(true, false, 0, false, false, 1);
    }

    @Test public void aTabLabelWithAnEmptyClipDoesNotTakeFocus() {
        checkInbox(true, false, 0, false, false, 2);
    }

    @Test public void aTabLabelWithNoWidthDoesNotTakeFocus() {
        checkInbox(true, false, 0, false, false, 3);
    }

    private void checkInbox(boolean exploring, boolean hidden, int expected, boolean invisible, boolean transparent,
                            int clip) {
        AccessibilityManager manager = activity.getSystemService(AccessibilityManager.class);
        shadowOf(manager).setEnabled(exploring);
        shadowOf(manager).setTouchExplorationEnabled(exploring);
        try {
            FrameLayout bar = (FrameLayout) home.getParent();
            View inbox = tab(bar, "NOTIFICATION");
            FrameLayout header = new FrameLayout(activity);
            bar.addView(header);
            View add = new View(activity);
            add.setContentDescription("Add people");
            add.setClickable(true);
            header.addView(add);
            int[] requested = {0};
            TextView title = new TextView(activity) {
                @Override public boolean performAccessibilityAction(int action, Bundle args) {
                    if (action != AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) {
                        return super.performAccessibilityAction(action, args);
                    }
                    requested[0]++;
                    assertTrue(isImportantForAccessibility());
                    assertNull(cover());
                    return true;
                }
            };
            // The visible heading can have the account handle as its spoken description.
            TextView account = new TextView(activity);
            account.setAccessibilityHeading(true);
            account.setId(android.R.id.title);
            account.setText("Boîte de réception");
            account.setContentDescription("@test");
            header.addView(account);
            title.setText("Boîte de réception");
            FrameLayout tabs = new FrameLayout(activity);
            if (hidden) tabs.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            bar.addView(tabs);
            tabs.addView(title);
            BottomTabLabels.labelCreated(inbox, title);
            Settings.START_PAGE.save(StartPage.INBOX);
            assertEquals("NOTIFICATION", StartPage.coldStartTag(activity, "HOME", null));
            layOut((ViewGroup) activity.getWindow().getDecorView());
            frame();
            assertEquals(0, requested[0]);
            home.setSelected(false);
            inbox.setSelected(true);
            if (invisible) inbox.setVisibility(View.INVISIBLE);
            if (transparent) tabs.setAlpha(0f);
            if (clip == 2) title.setClipBounds(new android.graphics.Rect(1, 1, 1, 2));
            if (clip == 3) title.setRight(title.getLeft());
            if (clip == 1) {
                title.setTranslationY(tabs.getHeight() + 1);
                assertFalse(title.getGlobalVisibleRect(new android.graphics.Rect()));
            }
            frame();
            frame();
            assertNull(cover());
            assertEquals(expected, requested[0]);
            assertFalse(title.isFocused());
            assertFalse(add.isAccessibilityFocused());
        } finally {
            shadowOf(manager).setTouchExplorationEnabled(false);
            shadowOf(manager).setEnabled(false);
        }
    }

    @Test public void aStartOnProfileCoversHomeUntilProfileIsTheSelectedTab() {
        Settings.START_PAGE.save(StartPage.PROFILE);
        assertEquals("USER", StartPage.coldStartTag(activity, "HOME", null));
        assertNotNull("Home is covered from the start", cover());

        frame();
        assertNotNull("Home is still the selected tab", cover());

        home.setSelected(false);
        profile.setSelected(true);
        frame();
        assertNull("Profile is up", cover());
    }

    /** TalkBack goes by the view tree, not by what's drawn on top, so the covered Home is out of its reach. */
    @Test public void aScreenReaderCannotReachHomeWhileItsCovered() {
        home.setClickable(true);
        assertTrue(home.isImportantForAccessibility());
        Settings.START_PAGE.save(StartPage.PROFILE);
        assertEquals("USER", StartPage.coldStartTag(activity, "HOME", null));
        assertNotNull(cover());
        assertFalse("Home is covered", home.isImportantForAccessibility());

        home.setSelected(false);
        profile.setSelected(true);
        frame();
        assertNull(cover());
        assertTrue("Profile is up", home.isImportantForAccessibility());
    }

    /** A view TikTok hides from screen readers itself while the cover is up stays hidden after it. */
    @Test public void theCoverPutsBackOnlyWhatItHid() {
        View content = ((ViewGroup) activity.getWindow().getDecorView()).getChildAt(0);
        content.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        StartCover.show(activity, "USER");
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, content.getImportantForAccessibility());
        cover().lift("test");
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_YES, content.getImportantForAccessibility());

        StartCover.show(activity, "USER");
        content.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cover().lift("test");
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, content.getImportantForAccessibility());
    }

    /** A wheel goes to whatever is under the pointer, so the cover takes it as it takes a touch. */
    @Test public void aWheelOverTheCoverNeverReachesHome() {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        int[] turns = app.morphe.extension.tiktok.Wheel.count(decor.getChildAt(0));
        layOut(decor);
        assertTrue(app.morphe.extension.tiktok.Wheel.turn(decor));
        assertEquals("the fixture's wheel never reaches Home", 1, turns[0]);

        StartCover.show(activity, "USER");
        layOut(decor);
        assertTrue("nothing took the wheel", app.morphe.extension.tiktok.Wheel.turn(decor));
        assertEquals("a wheel over the cover reached Home", 1, turns[0]);

        cover().lift("test");
        assertTrue(app.morphe.extension.tiktok.Wheel.turn(decor));
        assertEquals("the wheel is Home's again once the cover is off", 2, turns[0]);
    }

    private void layOut(ViewGroup decor) {
        int width = activity.getResources().getDisplayMetrics().widthPixels;
        int height = activity.getResources().getDisplayMetrics().heightPixels;
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, width, height);
    }

    @Test public void theCoverComesOffBySelfWhenTheTabNeverShows() {
        StartCover.show(activity, "NOTIFICATION");
        assertNotNull(cover());
        shadowOf(Looper.getMainLooper()).idleFor(StartCover.LONGEST_MS - 1, TimeUnit.MILLISECONDS);
        assertNotNull(cover());
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.MILLISECONDS);
        assertNull(cover());
    }

    @Test public void aStartOnHomesOwnFeedsHasNoCover() {
        Settings.START_PAGE.save(StartPage.FOR_YOU);
        assertEquals("HOME", StartPage.coldStartTag(activity, "HOME", null));
        assertNull(cover());
        Settings.START_PAGE.save(StartPage.TIKTOK);
        assertEquals("HOME", StartPage.coldStartTag(activity, "HOME", null));
        assertNull(cover());
    }

    /** A build whose tab buttons the patch couldn't find would only ever lift the cover late. */
    @Test public void withoutTheTabButtonsThereIsNoCover() {
        SettingsStatus.bottomTabLabelsEnabled = false;
        Settings.START_PAGE.save(StartPage.PROFILE);
        assertEquals("USER", StartPage.coldStartTag(activity, "HOME", null));
        assertNull(cover());
    }
}
