/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowPackageManager;

/**
 * Watch LIVEs signed out (#823). The fakes carry the member names TikTok 48.4.2's own classes
 * have: EnterRoomConfig.mRoomsData, RoomsData.enterRoomCache / configRoomExtraInfo /
 * preLoadRoomInfo, the LIVE Room's owner (a LIVE User whose username field is the server's
 * display_id), ConfigRoomExtraInfo.username, Aweme.getAuthor() and LiveRoomStruct.owner (profile
 * Users with getUniqueId()), RoomsData.userId, EnterRoomConfig.mSearchData with its uid, the
 * profile User's getUid() and SearchUser.getUser().
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiveWebPageTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private static final String BROWSER = "org.example.browser";

    public static final class EnterRoomConfig { Object mRoomsData; Object mSearchData; }
    public static final class RoomsData { Object enterRoomCache; Object configRoomExtraInfo; String preLoadRoomInfo; String userId; }
    public static final class SearchWrapData { String uid; }
    public static final class Room { Object owner; }
    public static final class ConfigRoomExtraInfo { String username; String nickName; }

    public static final class LiveUser {
        String username;
        String displayId;
        String nickName = "Shown Name";
        public String getUsername() { return username; }
        public String getDisplayId() { return displayId; }
        public String getNickName() { return nickName; }
    }

    public static final class ProfileUser {
        String uniqueId;
        String uid;
        String nickname = "Shown Name";
        ProfileUser(String uniqueId) { this.uniqueId = uniqueId; }
        ProfileUser(String uniqueId, String uid) { this.uniqueId = uniqueId; this.uid = uid; }
        public String getUniqueId() { return uniqueId; }
        public String getUid() { return uid; }
        public String getNickname() { return nickname; }
    }

    public static final class SearchUser {
        final ProfileUser user;
        SearchUser(ProfileUser user) { this.user = user; }
        public ProfileUser getUser() { return user; }
    }

    public static final class Aweme {
        final ProfileUser author;
        Aweme(ProfileUser author) { this.author = author; }
        public ProfileUser getAuthor() { return author; }
    }

    public static final class LiveRoomStruct {
        final ProfileUser owner;
        LiveRoomStruct(ProfileUser owner) { this.owner = owner; }
    }

    private boolean statusBefore;

    @Before public void switchOnSignedOut() {
        statusBefore = SettingsStatus.liveSignedOutEnabled;
        SettingsStatus.liveSignedOutEnabled = true;
        Settings.LIVE_SIGNED_OUT.save(true);
        SignedInUser.idForTests = "";
    }

    @After public void restore() {
        LiveWebView.refuseForTests = false;
        SettingsStatus.liveSignedOutEnabled = statusBefore;
        Settings.LIVE_SIGNED_OUT.resetToDefault();
        SignedInUser.idForTests = null;
        LiveWebPage.signedOutTap();
    }

    private static EnterRoomConfig config(Object cachedOwner, ConfigRoomExtraInfo extra, String json) {
        RoomsData rooms = new RoomsData();
        if (cachedOwner != null) {
            Room room = new Room();
            room.owner = cachedOwner;
            rooms.enterRoomCache = room;
        }
        rooms.configRoomExtraInfo = extra;
        rooms.preLoadRoomInfo = json;
        EnterRoomConfig config = new EnterRoomConfig();
        config.mRoomsData = rooms;
        return config;
    }

    private static LiveUser liveUser(String username, String displayId) {
        LiveUser user = new LiveUser();
        user.username = username;
        user.displayId = displayId;
        return user;
    }

    private static ConfigRoomExtraInfo extra(String username) {
        ConfigRoomExtraInfo info = new ConfigRoomExtraInfo();
        info.username = username;
        return info;
    }

    private static EnterRoomConfig byUserId(String userId) {
        EnterRoomConfig config = config(null, null, null);
        ((RoomsData) config.mRoomsData).userId = userId;
        return config;
    }

    /** The WebView the page of its own shows, from the dialog it sits in. */
    private static WebView webIn(Dialog dialog) {
        ViewGroup content = dialog.getWindow().findViewById(android.R.id.content);
        return (WebView) content.getChildAt(0);
    }

    /** A browser as a phone carries one: an activity that takes https web links. */
    private static void installBrowser(Activity activity) {
        ComponentName main = new ComponentName(BROWSER, BROWSER + ".Main");
        ShadowPackageManager packages = Shadows.shadowOf(activity.getPackageManager());
        packages.addActivityIfNotPresent(main);
        IntentFilter filter = new IntentFilter(Intent.ACTION_VIEW);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        filter.addCategory(Intent.CATEGORY_BROWSABLE);
        filter.addDataScheme("https");
        packages.addIntentFilterForActivity(main, filter);
    }

    @Test
    public void theHostComesFromWhatTheTapCarried() {
        assertEquals("alice", LiveWebPage.hostOf(config(liveUser("alice", "other"), extra("bob"), null), null));
        assertEquals("from_display", LiveWebPage.hostOf(config(liveUser(null, "from_display"), null, null), null));
        assertEquals("bob.b", LiveWebPage.hostOf(config(null, extra("@bob.b"), null), null));
        assertEquals("carol", LiveWebPage.hostOf(config(null, extra(null),
                "{\"id\":1,\"owner\":{\"nickname\":\"Carol C\",\"display_id\":\"carol\"}}"), null));
        assertEquals("dave", LiveWebPage.hostOf(new EnterRoomConfig(), new Aweme(new ProfileUser("dave"))));
        assertEquals("erin_1", LiveWebPage.hostOf(config(null, null, ""), new LiveRoomStruct(new ProfileUser("erin_1"))));
        assertEquals("frank", LiveWebPage.hostOf(null, "https://www.tiktok.com/@frank/live?enter_from=share"));

        // A display name, another site or nothing names no host.
        assertNull(LiveWebPage.hostOf(config(null, extra("Bob B"), "{\"owner\":{}}"), null));
        assertNull(LiveWebPage.hostOf(null, "https://example.com/@frank/live"));
        assertNull(LiveWebPage.hostOf(null, "https://www.tiktok.com/live"));
        assertNull(LiveWebPage.hostOf(new EnterRoomConfig(), new Object()));
        assertNull(LiveWebPage.handle("a/b"));
        assertNull(LiveWebPage.handle("@"));

        assertEquals("https://www.tiktok.com/@alice/live", LiveWebPage.pageFor("@alice").toString());
    }

    @Test
    public void theHostIsNamedBeforeTheWayInWhenTheEnterConfigDoesNotCarryIt() {
        // A link: LiveHostWatch is handed the handle beside a config that never carries it.
        EnterRoomConfig linked = new EnterRoomConfig();
        LiveWebPage.nameHost(linked, "@grace");
        assertEquals("grace", LiveWebPage.hostOf(linked, "grace"));
        assertNull("only that config is named", LiveWebPage.hostOf(new EnterRoomConfig(), null));
        assertNull("a bare string beside a config isn't read as a handle", LiveWebPage.hostOf(new EnterRoomConfig(), "others_homepage"));

        // A profile's LIVE ring: the person it opens from.
        EnterRoomConfig profile = byUserId("4242");
        LiveWebPage.nameHostFrom(new ProfileUser("henry", "4242"), profile);
        assertEquals("henry", LiveWebPage.hostOf(profile, null));

        // A search Users row: shown first, then its LIVE ring opens with only the person's id.
        LiveWebPage.noteSearchUser(new SearchUser(new ProfileUser("ivy.v", "7777")));
        assertEquals("ivy.v", LiveWebPage.hostOf(byUserId("7777"), "general_search"));
        EnterRoomConfig searched = new EnterRoomConfig();
        SearchWrapData search = new SearchWrapData();
        search.uid = "7777";
        searched.mSearchData = search;
        assertEquals("ivy.v", LiveWebPage.hostOf(searched, null));
        assertNull("nobody shown with that id", LiveWebPage.hostOf(byUserId("9999"), null));
        assertEquals("userId; item String", LiveWebPage.carried(byUserId("9999"), "general_search"));

        // Signed in, nothing is noted.
        SignedInUser.idForTests = "123";
        EnterRoomConfig signedIn = new EnterRoomConfig();
        LiveWebPage.nameHost(signedIn, "jack");
        LiveWebPage.noteSearchUser(new SearchUser(new ProfileUser("kate", "8888")));
        SignedInUser.idForTests = "";
        assertNull(LiveWebPage.hostOf(signedIn, null));
        assertNull(LiveWebPage.hostOf(byUserId("8888"), null));
    }

    @Test
    public void aSignedOutTapOpensTheRoomsPageInAPageOfItsOwn() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            installBrowser(activity);

            LiveWebPage.enterRoomWith(activity, config(liveUser("alice", null), null, null), "share");
            assertTrue(LiveWebPage.signedOutTap());
            Dialog page = ShadowDialog.getLatestDialog();
            assertTrue(page.isShowing());
            WebView web = webIn(page);
            assertEquals("https://www.tiktok.com/@alice/live", Shadows.shadowOf(web).getLastLoadedUrl());
            WebSettings settings = web.getSettings();
            assertTrue(settings.getUserAgentString().startsWith("Mozilla/5.0 (Windows NT 10.0; Win64; x64)"));
            assertTrue(settings.getUseWideViewPort());
            assertTrue(settings.getLoadWithOverviewMode());
            assertTrue(settings.getJavaScriptEnabled());
            assertTrue(settings.getDomStorageEnabled());
            assertFalse(settings.getMediaPlaybackRequiresUserGesture());
            assertNull("nothing goes to the browser", Shadows.shadowOf(activity).getNextStartedActivity());
            assertEquals("the chat box's keyboard resizes the page", WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                    page.getWindow().getAttributes().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);

            // Once it loads, the desktop page is laid out at its narrowest width and zoomed to fit.
            Shadows.shadowOf(web).getWebViewClient().onPageFinished(web, "https://www.tiktok.com/@alice/live");
            assertEquals(LiveWebView.FIT_PAGE, Shadows.shadowOf(web).getLastEvaluatedJavascript());
            assertTrue(LiveWebView.FIT_PAGE.contains("var w=960;"));

            // The page stays on tiktok.com: another site or an app address never replaces it.
            WebViewClient client = Shadows.shadowOf(web).getWebViewClient();
            assertFalse(client.shouldOverrideUrlLoading(web, "https://www.tiktok.com/login?redirect_url=x"));
            assertTrue(client.shouldOverrideUrlLoading(web, "https://example.com/"));
            assertTrue(client.shouldOverrideUrlLoading(web, "snssdk1233://live?room_id=1"));

            // Back closes it.
            page.onBackPressed();
            ShadowLooper.idleMainLooper();
            assertFalse(page.isShowing());

            LiveWebPage.enterLiveFeed(activity);
            assertTrue(LiveWebPage.signedOutTap());
            Dialog feed = ShadowDialog.getLatestDialog();
            assertEquals("https://www.tiktok.com/live", Shadows.shadowOf(webIn(feed)).getLastLoadedUrl());
            feed.dismiss();
            ShadowLooper.idleMainLooper();

            // A tap that named no host leaves TikTok's sign-in screen to show.
            LiveWebPage.enterRoom(activity, new EnterRoomConfig());
            assertFalse(LiveWebPage.signedOutTap());
            assertEquals(feed, ShadowDialog.getLatestDialog());
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        }
    }

    @Test
    public void theBrowserTakesTheLiveWithoutAWebViewOrWhenThePageFails() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            installBrowser(activity);

            LiveWebView.refuseForTests = true;
            LiveWebPage.enterRoomWith(activity, config(liveUser("alice", null), null, null), "share");
            assertTrue(LiveWebPage.signedOutTap());
            Intent sent = Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull(sent);
            assertEquals(Intent.ACTION_VIEW, sent.getAction());
            assertEquals("sent to the browser by name, never back into TikTok", BROWSER, sent.getPackage());
            assertEquals("https://www.tiktok.com/@alice/live", sent.getDataString());
            assertTrue(sent.hasCategory(Intent.CATEGORY_BROWSABLE));

            LiveWebView.refuseForTests = false;
            LiveWebPage.enterRoomWith(activity, config(liveUser("bob", null), null, null), "share");
            assertTrue(LiveWebPage.signedOutTap());
            Dialog page = ShadowDialog.getLatestDialog();
            WebView web = webIn(page);
            Shadows.shadowOf(web).getWebViewClient().onReceivedError(web, WebViewClient.ERROR_HOST_LOOKUP,
                    "net::ERR_NAME_NOT_RESOLVED", "https://www.tiktok.com/@bob/live");
            ShadowLooper.idleMainLooper();
            assertFalse(page.isShowing());
            Intent fallback = Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull(fallback);
            assertEquals(BROWSER, fallback.getPackage());
            assertEquals("https://www.tiktok.com/@bob/live", fallback.getDataString());
        }
    }

    @Test
    public void theDesktopUserAgentKeepsTheWebViewsChromeVersion() {
        String mobile = "Mozilla/5.0 (Linux; Android 16; sdk_gphone64_x86_64 Build/BP2A; wv) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Version/4.0 Chrome/138.0.7204.179 Mobile Safari/537.36";
        assertEquals("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/138.0.0.0 Safari/537.36", LiveWebView.desktopUserAgent(mobile));
        assertTrue(LiveWebView.desktopUserAgent(null).contains("Chrome/" + LiveWebView.FALLBACK_CHROME + ".0.0.0"));
        assertTrue(LiveWebView.desktopUserAgent("Dalvik/2.1.0").contains("Chrome/" + LiveWebView.FALLBACK_CHROME + ".0.0.0"));
    }

    @Test
    public void signedInOrSwitchedOffTikTokKeepsItsOwnScreen() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            installBrowser(activity);
            EnterRoomConfig room = config(liveUser("alice", null), null, null);

            SignedInUser.idForTests = "123";
            LiveWebPage.enterRoom(activity, room);
            assertFalse(LiveWebPage.signedOutTap());
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());

            SignedInUser.idForTests = "";
            Settings.LIVE_SIGNED_OUT.save(false);
            LiveWebPage.enterRoom(activity, room);
            assertFalse(LiveWebPage.signedOutTap());

            // On but without the patch's hook in, it answers off too.
            Settings.LIVE_SIGNED_OUT.save(true);
            SettingsStatus.liveSignedOutEnabled = false;
            LiveWebPage.enterRoom(activity, room);
            assertFalse(LiveWebPage.signedOutTap());

            // The sign-in branch with no tap noted, on another thread's way in, says no.
            SettingsStatus.liveSignedOutEnabled = true;
            assertFalse(LiveWebPage.signedOutTap());
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        }
    }
}
