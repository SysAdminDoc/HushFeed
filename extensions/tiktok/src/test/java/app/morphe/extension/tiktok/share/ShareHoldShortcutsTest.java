/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.interaction.RepeatSection;
import app.morphe.extension.tiktok.navigation.FeedTabSwitch;
import app.morphe.extension.tiktok.navigation.NavigationTabOptions;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.main.MainActivity;
import com.ss.android.ugc.aweme.profile.model.User;
import com.ss.android.ugc.aweme.share.improve.pkg.AwemeSharePackage;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.robolectric.Shadows.shadowOf;

/** Open profile and Go to Following or For You at the front of the video hold menu (#732). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en", shadows = {ShareHoldShortcutsTest.Carrier.class, ShareHoldShortcutsTest.Feeds.class})
public class ShareHoldShortcutsTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    private Activity activity;
    private static String shownFeed;
    private static final List<String> switched = new ArrayList<>();
    private static boolean switches;

    public static class Clip extends Aweme {
        String id = "123";
        final User author = new User();
        Clip(String handle) { author.uniqueId = handle; }
        @Override public String getAid() { return id; }
        public User getAuthor() { return author; }
    }

    public static class Action {
        final String name;
        Action(String name) { this.name = name; }
        public String key() { return OwnedShareActions.owns(this) ? OwnedShareActions.key(this) : name; }
    }

    @Implements(value = OwnedShareActions.class, isInAndroidSdk = false)
    public static class Carrier {
        @Implementation protected static Object newAction(Activity from, Object clip) {
            assertSame(Utils.getVisibleActivity(), from);
            return new Action("report");
        }
    }

    /** TikTok's tab host, which says For You is showing until a test says otherwise. */
    @Implements(value = FeedTabSwitch.class, isInAndroidSdk = false)
    public static class Feeds {
        @Implementation protected static String otherFeed(Activity activity, String heldFrom) {
            return shownFeed;
        }

        @Implementation protected static boolean open(Activity activity, String key) {
            switched.add(key);
            return switches;
        }
    }

    @Before public void start() {
        activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        Utils.setActivity(activity);
        SettingsStatus.shareSheetEnabled = true;
        SettingsStatus.feedNavigationEnabled = true;
        Settings.PROFILE_IN_HOLD_MENU.save(true);
        Settings.FEED_TAB_IN_HOLD_MENU.save(true);
        shownFeed = NavigationTabOptions.FOLLOWING;
        switches = true;
    }

    @After public void reset() {
        Settings.PROFILE_IN_HOLD_MENU.resetToDefault();
        Settings.FEED_TAB_IN_HOLD_MENU.resetToDefault();
        Settings.REPEAT_IN_HOLD_MENU.resetToDefault();
        SettingsStatus.shareSheetEnabled = false;
        SettingsStatus.feedNavigationEnabled = false;
        switched.clear();
        Utils.setActivity(null);
        activity.finish();
    }

    private static AwemeSharePackage hold(Aweme clip) {
        AwemeSharePackage pkg = new AwemeSharePackage(clip);
        pkg.extras = new Bundle();
        pkg.extras.putString("panel_source", "long_press");
        return pkg;
    }

    private final Object report = new Action("report");
    private final Object download = new Action("save");
    private final List<?> stock = List.of(report, download);

    @Test public void bothRowsLeadTheMenuAndTheirTapsGoToTheCreatorAndTheOtherFeed() {
        AwemeSharePackage pkg = hold(new Clip("maker"));
        List<?> menu = ShareModelFilter.menuActions(pkg, stock);
        assertEquals(4, menu.size());
        assertEquals(stock, menu.subList(2, 4));
        Object profile = menu.get(0);
        Object feed = menu.get(1);
        assertEquals("Open profile", OwnedShareActions.label(profile));
        assertEquals("Go to Following", OwnedShareActions.label(feed));
        assertEquals(ShareHoldShortcuts.PROFILE_KEY, ((Action) profile).key());
        assertEquals(ShareHoldShortcuts.FEED_KEY, ((Action) feed).key());
        // Built again for the same hold, the same two rows come back, once each.
        assertEquals(menu, ShareModelFilter.menuActions(pkg, menu));
        for (Object row : List.of(profile, feed)) {
            ImageView icon = new ImageView(activity);
            ColorDrawable flag = new ColorDrawable();
            icon.setImageDrawable(flag);
            OwnedShareActions.bindIcon(row, icon);
            assertNotNull(icon.getDrawable());
            assertNotSame(flag, icon.getDrawable());
        }
        assertFalse(OwnedShareActions.click(report, activity, pkg));

        assertTrue(OwnedShareActions.click(profile, activity, pkg));
        Intent opened = shadowOf(activity).getNextStartedActivity();
        assertEquals(Intent.ACTION_VIEW, opened.getAction());
        assertEquals("https://www.tiktok.com/@maker", opened.getDataString());
        assertEquals(activity.getPackageName(), opened.getPackage());

        assertTrue(OwnedShareActions.click(feed, activity, pkg));
        assertEquals(List.of(NavigationTabOptions.FOLLOWING), switched);
        // A spent row still takes its tap, so a late one never opens Report.
        assertTrue(OwnedShareActions.click(feed, activity, pkg));
        assertEquals(1, switched.size());

        shownFeed = NavigationTabOptions.HOT;
        assertEquals("Go to For You", OwnedShareActions.label(ShareModelFilter.menuActions(hold(new Clip("maker")), stock).get(1)));
    }

    @Test public void eachSwitchAndEveryOtherSheetLeavesTheMenuAsItIs() {
        Settings.PROFILE_IN_HOLD_MENU.save(false);
        Settings.FEED_TAB_IN_HOLD_MENU.save(false);
        assertSame(stock, ShareModelFilter.menuActions(hold(new Clip("maker")), stock));

        Settings.PROFILE_IN_HOLD_MENU.save(true);
        List<?> profileOnly = ShareModelFilter.menuActions(hold(new Clip("maker")), stock);
        assertEquals(3, profileOnly.size());
        assertEquals("Open profile", OwnedShareActions.label(profileOnly.get(0)));

        // A creator with no handle has no profile link, and a feed tab with no other feed has no switch.
        Settings.FEED_TAB_IN_HOLD_MENU.save(true);
        shownFeed = null;
        assertEquals(stock, ShareModelFilter.menuActions(hold(new Clip(null)), stock));

        AwemeSharePackage share = hold(new Clip("maker"));
        share.extras.putString("panel_source", "click_share_button");
        assertEquals(stock, ShareModelFilter.menuActions(share, stock));
        share.itemType = "live";
        assertEquals(stock, ShareModelFilter.menuActions(share, stock));

        // The feed switch needs the feed tab patch in the build.
        SettingsStatus.feedNavigationEnabled = false;
        shownFeed = NavigationTabOptions.FOLLOWING;
        List<?> withoutTabs = ShareModelFilter.menuActions(hold(new Clip("maker")), stock);
        assertEquals(3, withoutTabs.size());
        assertEquals("Open profile", OwnedShareActions.label(withoutTabs.get(0)));
    }

    /** #732: on a creator's profile or your own, Open profile would only reopen the page you're on. */
    @Test public void aHoldOnAProfileLeavesOutOpenProfile() {
        Settings.FEED_TAB_IN_HOLD_MENU.save(false);
        for (String page : new String[] {"others_homepage", "personal_homepage"}) {
            AwemeSharePackage pkg = hold(new Clip("maker"));
            pkg.extras.putString("enter_from", page);
            assertEquals(page, stock, ShareModelFilter.menuActions(pkg, stock));
        }
        AwemeSharePackage search = hold(new Clip("maker"));
        search.extras.putString("enter_from", "search_result");
        assertEquals("Open profile", OwnedShareActions.label(ShareModelFilter.menuActions(search, stock).get(0)));
    }

    /** Repeat a section shows only for the video the player is on, and its tap opens the start and end choice. */
    @Test public void theRepeatRowOpensTheStartAndEndOfThePlayingVideo() {
        Settings.PROFILE_IN_HOLD_MENU.save(false);
        Settings.FEED_TAB_IN_HOLD_MENU.save(false);
        Settings.REPEAT_IN_HOLD_MENU.save(true);
        assertEquals(stock, ShareModelFilter.menuActions(hold(new Clip("maker")), stock));

        RepeatSection.onProgress(new Object(), "123", 4_200, 20_000);
        AwemeSharePackage pkg = hold(new Clip("maker"));
        List<?> menu = ShareModelFilter.menuActions(pkg, stock);
        assertEquals(3, menu.size());
        Object repeat = menu.get(0);
        assertEquals("Repeat a section", OwnedShareActions.label(repeat));
        assertEquals(ShareHoldShortcuts.REPEAT_KEY, ((Action) repeat).key());
        ImageView icon = new ImageView(activity);
        OwnedShareActions.bindIcon(repeat, icon);
        assertNotNull(icon.getDrawable());

        assertTrue(OwnedShareActions.click(repeat, activity, pkg));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        AlertDialog choice = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(choice);
        assertTrue(choice.isShowing());
        choice.dismiss();

        // The feed moved on, so the held video isn't the one playing.
        RepeatSection.onProgress(new Object(), "456", 100, 20_000);
        assertEquals(stock, ShareModelFilter.menuActions(hold(new Clip("maker")), stock));
    }

    @Test public void aFailedSwitchSaysSoAndNeverOpensReport() {
        switches = false;
        AwemeSharePackage pkg = hold(new Clip("maker"));
        Object feed = ShareModelFilter.menuActions(pkg, stock).get(1);
        assertTrue(OwnedShareActions.click(feed, activity, pkg));
        assertEquals("Couldn't switch feeds. Try again.", ShadowToast.getTextOfLatestToast());
    }
}
