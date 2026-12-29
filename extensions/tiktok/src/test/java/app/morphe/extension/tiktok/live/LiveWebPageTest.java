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
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;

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
import org.robolectric.shadows.ShadowPackageManager;

/**
 * Watch LIVEs signed out (#823). The fakes carry the member names TikTok 48.4.2's own classes
 * have: EnterRoomConfig.mRoomsData, RoomsData.enterRoomCache / configRoomExtraInfo /
 * preLoadRoomInfo, the LIVE Room's owner (a LIVE User whose username field is the server's
 * display_id), ConfigRoomExtraInfo.username, Aweme.getAuthor() and LiveRoomStruct.owner (profile
 * Users with getUniqueId()).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiveWebPageTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private static final String BROWSER = "org.example.browser";

    public static final class EnterRoomConfig { Object mRoomsData; }
    public static final class RoomsData { Object enterRoomCache; Object configRoomExtraInfo; String preLoadRoomInfo; }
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
        String nickname = "Shown Name";
        ProfileUser(String uniqueId) { this.uniqueId = uniqueId; }
        public String getUniqueId() { return uniqueId; }
        public String getNickname() { return nickname; }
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
    public void aSignedOutTapOpensTheRoomsPageInTheBrowser() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            installBrowser(activity);

            LiveWebPage.enterRoomWith(activity, config(liveUser("alice", null), null, null), "share");
            assertTrue(LiveWebPage.signedOutTap());
            Intent sent = Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull(sent);
            assertEquals(Intent.ACTION_VIEW, sent.getAction());
            assertEquals("sent to the browser by name, never back into TikTok", BROWSER, sent.getPackage());
            assertEquals("https://www.tiktok.com/@alice/live", sent.getDataString());
            assertTrue(sent.hasCategory(Intent.CATEGORY_BROWSABLE));

            LiveWebPage.enterLiveFeed(activity);
            assertTrue(LiveWebPage.signedOutTap());
            assertEquals("https://www.tiktok.com/live", Shadows.shadowOf(activity).getNextStartedActivity().getDataString());

            // A tap that named no host leaves TikTok's sign-in screen to show.
            LiveWebPage.enterRoom(activity, new EnterRoomConfig());
            assertFalse(LiveWebPage.signedOutTap());
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        }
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
