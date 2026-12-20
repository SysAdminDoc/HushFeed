/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.ghostmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Bundle;
import android.preference.Preference;
import android.widget.CheckBox;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.inbox.DamagedContacts;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsPagesTest.PageActivity;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.CreatorListPreference;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
@SuppressWarnings("deprecation")
public class GhostModeExclusionsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private boolean ghostModeInstalled;
    private boolean privateLinksInstalled;
    private boolean exclusionsInstalled;

    @Before
    public void setUp() {
        ghostModeInstalled = SettingsStatus.ghostModeEnabled;
        privateLinksInstalled = SettingsStatus.ghostModePrivateLinksEnabled;
        exclusionsInstalled = SettingsStatus.ghostModeExclusionsEnabled;
        SettingsStatus.ghostModeEnabled = true;
        SettingsStatus.ghostModePrivateLinksEnabled = true;
        SettingsStatus.ghostModeExclusionsEnabled = true;
        SignedInUser.idForTests = "100001";
        SignedInUser.secIdForTests = "MS4w_self";
        Settings.GHOST_MODE.save(true);
        Settings.GHOST_HIDE_STORY_VIEWS.save(true);
        Settings.GHOST_HIDE_PROFILE_VISITS.save(true);
        Settings.GHOST_HIDE_TYPING.save(true);
        Settings.GHOST_HIDE_LIVE_VIEWS.save(true);
        Settings.GHOST_LOCAL_LIKES.save(true);
        Settings.GHOST_PRIVATE_LINKS.save(true);
        Settings.GHOST_MODE_EXCLUSIONS.save("");
        GhostModeExclusions.resetForTests();
        LiveUnseen.resetForTests();
        LocalLikes.clearForTests();
        StoryReads.clearForTests();
        PrivateLinks.resetForTests();
        HookStatus.clear();
    }

    @After
    public void tearDown() {
        SignedInUser.idForTests = null;
        SignedInUser.secIdForTests = null;
        SettingsStatus.ghostModeEnabled = ghostModeInstalled;
        SettingsStatus.ghostModePrivateLinksEnabled = privateLinksInstalled;
        SettingsStatus.ghostModeExclusionsEnabled = exclusionsInstalled;
        Settings.GHOST_MODE.resetToDefault();
        Settings.GHOST_HIDE_STORY_VIEWS.resetToDefault();
        Settings.GHOST_HIDE_PROFILE_VISITS.resetToDefault();
        Settings.GHOST_HIDE_TYPING.resetToDefault();
        Settings.GHOST_HIDE_LIVE_VIEWS.resetToDefault();
        Settings.GHOST_LOCAL_LIKES.resetToDefault();
        Settings.GHOST_PRIVATE_LINKS.resetToDefault();
        Settings.GHOST_MODE_EXCLUSIONS.resetToDefault();
        GhostModeExclusions.resetForTests();
        LiveUnseen.resetForTests();
        LocalLikes.clearForTests();
        StoryReads.clearForTests();
        PrivateLinks.resetForTests();
        HookStatus.clear();
        Utils.setActivity(null);
    }

    @Test
    public void validationAllowsHandlesAndIdsButRejectsPatternsAndSpaces() {
        assertNull(GhostModeExclusions.entryProblem("@alice, bob_1, 7123456789012345678, MS4wLjABAAAAxyz"));
        assertNotNull(GhostModeExclusions.entryProblem("/^alice_/"));
        assertNotNull(GhostModeExclusions.entryProblem("Alice Smith"));
    }

    @Test
    public void storyStatsAndStoryViewAllowExcludedAuthorByHandleOrId() {
        Settings.GHOST_MODE_EXCLUSIONS.save("@Alice, 999888");
        Aweme excludedStory = story("story-1", "200001", "sec-alice", "alice");
        Aweme otherStory = story("story-2", "200002", "sec-bob", "bob");
        Aweme excludedById = story("story-3", "999888", "sec-id", "someone");

        assertFalse(GhostMode.shouldBlockStoryStats(excludedStory));
        assertTrue(GhostMode.shouldBlockStoryStats(otherStory));
        assertFalse(GhostMode.shouldBlockStoryStats(excludedById));

        // StoryApi.reportStoryViewed(storyAid) uses the remembered story->author mapping.
        assertFalse(GhostMode.shouldBlockStoryView("story-1"));
        assertTrue(GhostMode.shouldBlockStoryView("story-2"));
        assertFalse(GhostMode.shouldBlockStoryView("story-3"));
        // Unknown story fails private (stays blocked).
        assertTrue(GhostMode.shouldBlockStoryView("story-unknown"));
    }

    @Test
    public void storyRingPrePopulatesStoryAidBeforeReportStoryViewed() {
        Settings.GHOST_MODE_EXCLUSIONS.save("alice");
        StoryRingUser user = new StoryRingUser("200001", "sec-alice", "alice", 777001L);

        StoryReads.markWatched(user, null);

        assertFalse(GhostMode.shouldBlockStoryView("777001"));
        assertTrue(GhostMode.shouldBlockStoryView("777999"));
    }

    @Test
    public void profileVisitsAllowExcludedTargetAndNeverMatchSignedInUser() {
        Settings.GHOST_MODE_EXCLUSIONS.save("@Alice, 100001, MS4w_self");

        FakeProfileUser profile = new FakeProfileUser("200001", "sec-alice", "alice");
        GhostModeExclusions.rememberProfile(null, profile);

        // Excluded profile matches via remembered handle -> uid/secUid.
        assertFalse(GhostMode.shouldBlockProfileView("homepage_hot", "200001", "100001"));
        assertFalse(GhostMode.shouldBlockProfileView("homepage_hot", "sec-alice", "100001"));
        // Non-excluded profile stays blocked even when the viewer's own uid/secUid is in the args.
        assertTrue(GhostMode.shouldBlockProfileView("homepage_hot", "200099", "100001"));
        assertTrue(GhostMode.shouldBlockProfileView("homepage_hot", "200099", "MS4w_self"));
    }

    @Test
    public void typingStatusAllowsExcludedOneToOneChatViaUidCacheOrContactsDb() {
        Settings.GHOST_MODE_EXCLUSIONS.save("@alice, 300003");
        writeContactDb(Utils.getContext(), "100001", "200001", "Alice", "alice");

        // 1:1 chat with excluded handle resolved through TikTok's IM contacts SQLite DB.
        assertFalse(GhostMode.shouldBlockTypingStatus("0:1:100001:200001"));
        // 1:1 chat with excluded numeric UID directly.
        assertFalse(GhostMode.shouldBlockTypingStatus("0:1:100001:300003"));
        // 1:1 chat with non-excluded peer stays blocked.
        assertTrue(GhostMode.shouldBlockTypingStatus("0:1:100001:400004"));
        // Group chat fails private (stays blocked).
        assertTrue(GhostMode.shouldBlockTypingStatus("0:2:987654321"));
    }

    @Test
    public void liveUnseenLetsExcludedHostEnterNormally() throws Exception {
        Settings.GHOST_MODE_EXCLUSIONS.save("@host_friend");
        GhostModeExclusions.rememberLiveRoom("9001", "500001", null, "host_friend");

        FakeInterceptor allowed = new FakeInterceptor("/webcast/room/enter/", "https://webcast.tiktokv.com/webcast/room/enter/?room_id=9001");
        LiveUnseen.holdEnter(allowed, new Object());
        assertFalse("Excluded LIVE room should be marked built, not unbuilt", LiveUnseen.unbuilt("9001"));

        FakeInterceptor blocked = new FakeInterceptor("/webcast/room/enter/", "https://webcast.tiktokv.com/webcast/room/enter/?room_id=9002");
        boolean threw = false;
        try {
            LiveUnseen.holdEnter(blocked, new Object());
        } catch (IOException expected) {
            threw = true;
        }
        assertTrue("Non-excluded LIVE room enter should still be held", threw);
    }

    @Test
    public void localLikesSendsLikeForExcludedCreatorAndKeepsOthersLocally() {
        Settings.GHOST_MODE_EXCLUSIONS.save("@friend_creator");
        Aweme excluded = video("vid-1", "600001", "sec-friend", "friend_creator");
        Aweme hidden = video("vid-2", "600002", "sec-other", "other_creator");

        LocalLikes.setUserDigg(excluded, 1);
        LocalLikes.setUserDigg(hidden, 1);

        assertTrue(GhostModeExclusions.isPostExcluded("vid-1"));
        assertFalse(GhostModeExclusions.isPostExcluded("vid-2"));

        FakeInterceptor excludedLike = new FakeInterceptor(
                LocalLikes.LIKE_PATH,
                "https://api.tiktokv.com" + LocalLikes.LIKE_PATH + "?aweme_id=vid-1&type=1");
        // Returning null lets TikTok send the real like request to the server.
        assertNull(LocalLikes.answer(excludedLike, new Object()));
    }

    @Test
    public void privateLinksLeavesExcludedSharerLinkUntouched() {
        Settings.GHOST_MODE_EXCLUSIONS.save("700001");
        String excludedUrl = "https://www.tiktok.com/@someone/video/123456?user_id=700001&u_code=abc";
        Intent excludedIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(excludedUrl));
        PrivateLinks.take(excludedIntent);
        assertEquals(excludedUrl, excludedIntent.getDataString());

        String otherUrl = "https://www.tiktok.com/@someone/video/123456?user_id=700002&u_code=abc";
        Intent otherIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(otherUrl));
        PrivateLinks.take(otherIntent);
        assertEquals("https://www.tiktok.com/@someone/video/123456", otherIntent.getDataString());
    }

    @Test
    public void privacyPageShowsExcludedAccountsAsCreatorListUnderGhostMode() {
        assertEquals("", Settings.GHOST_MODE_EXCLUSIONS.defaultValue);
        assertEquals(List.of(Settings.GHOST_MODE), Settings.GHOST_MODE_EXCLUSIONS.getParentSettings());

        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Utils.setActivity(activity);
            TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
            Bundle args = new Bundle();
            args.putString("morphe_settings_section", "PRIVACY");
            fragment.setArguments(args);
            activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

            Preference ghostMode = fragment.findPreference(Settings.GHOST_MODE.key);
            Preference row = fragment.findPreference(Settings.GHOST_MODE_EXCLUSIONS.key);
            Preference storyViews = fragment.findPreference(Settings.GHOST_HIDE_STORY_VIEWS.key);
            assertTrue("Expected CreatorListPreference for excluded accounts", row instanceof CreatorListPreference);
            assertTrue("Row should be enabled when Ghost mode is on", row.isEnabled());
            assertTrue("Excluded accounts must sit directly under Ghost mode",
                    row.getOrder() > ghostMode.getOrder() && row.getOrder() < storyViews.getOrder());
        }
    }

    @Test
    @Config(sdk = {23, 30})
    public void loadFriendsPrefersMutualFriendsFromLocalContactsDb() {
        File file = Utils.getContext().getDatabasePath("db_im_contact-100001");
        file.getParentFile().mkdirs();
        if (file.exists()) file.delete();
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            db.execSQL("CREATE TABLE IM_USER_BASE_INFO (UID TEXT, NICK_NAME TEXT, UNIQUE_ID TEXT, FOLLOW_STATUS INTEGER)");
            db.execSQL("INSERT INTO IM_USER_BASE_INFO VALUES ('100001', 'Me', 'self_acc', 2)");
            db.execSQL("INSERT INTO IM_USER_BASE_INFO VALUES ('200002', 'Marco', 'marco_r', 2)");
            db.execSQL("INSERT INTO IM_USER_BASE_INFO VALUES ('200001', 'Alice', 'alice_g', 2)");
            db.execSQL("INSERT INTO IM_USER_BASE_INFO VALUES ('200003', 'Stranger', 'stranger', 1)");
        }

        List<GhostModeExclusions.Friend> friends = GhostModeExclusions.loadFriends(Utils.getContext());
        assertEquals(2, friends.size());
        assertEquals("alice_g", friends.get(0).handle);
        assertEquals("Alice (@alice_g)", friends.get(0).displayLabel());
        assertEquals("marco_r", friends.get(1).handle);
        assertEquals("Marco (@marco_r)", friends.get(1).displayLabel());
    }

    @Test
    public void friendsChecklistDialogChecksAndSavesPickedFriends() throws Exception {
        File file = Utils.getContext().getDatabasePath("db_im_contact-100001");
        file.getParentFile().mkdirs();
        if (file.exists()) file.delete();
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            db.execSQL("CREATE TABLE IM_USER_BASE_INFO (UID TEXT, NICK_NAME TEXT, UNIQUE_ID TEXT, FOLLOW_STATUS INTEGER)");
            db.execSQL("INSERT INTO IM_USER_BASE_INFO VALUES ('200001', 'Alice', 'alice_g', 2)");
            db.execSQL("INSERT INTO IM_USER_BASE_INFO VALUES ('200002', 'Marco', 'marco_r', 2)");
        }

        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Utils.setActivity(activity);
            TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
            Bundle args = new Bundle();
            args.putString("morphe_settings_section", "PRIVACY");
            fragment.setArguments(args);
            activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

            CreatorListPreference pref = (CreatorListPreference) fragment.findPreference(Settings.GHOST_MODE_EXCLUSIONS.key);
            java.lang.reflect.Method performClick = android.preference.Preference.class
                    .getDeclaredMethod("performClick", android.preference.PreferenceScreen.class);
            performClick.setAccessible(true);
            performClick.invoke(pref, fragment.getPreferenceScreen());
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) pref.getDialog();
            assertNotNull("Dialog should open", dialog);

            CheckBox aliceBox = dialog.findViewById(android.R.id.custom).findViewWithTag("friend_pick_alice_g");
            assertNotNull("Mutual friend Alice checkbox should appear", aliceBox);
            assertFalse(aliceBox.isChecked());
            aliceBox.performClick();
            assertTrue(aliceBox.isChecked());

            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals("alice_g", Settings.GHOST_MODE_EXCLUSIONS.get());
        }
    }

    @Test
    public void liveFriendsStreamUpdatesOpenDialogAndPersistsPick() throws Exception {
        // Start with no local DB contacts; deliver mutual friends via the live loader.
        File file = Utils.getContext().getDatabasePath("db_im_contact-100001");
        if (file.exists()) file.delete();
        GhostModeExclusions.liveFriendsLoader = (ctx, selfUid, stopped, listener) -> {
            List<GhostModeExclusions.Friend> streamed = List.of(
                    new GhostModeExclusions.Friend("300001", "elena_m", "Elena", true),
                    new GhostModeExclusions.Friend("300002", "luca_b", "Luca", true)
            );
            listener.onFriendsUpdated(streamed, false);
        };

        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Utils.setActivity(activity);
            TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
            Bundle args = new Bundle();
            args.putString("morphe_settings_section", "PRIVACY");
            fragment.setArguments(args);
            activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

            CreatorListPreference pref = (CreatorListPreference) fragment.findPreference(Settings.GHOST_MODE_EXCLUSIONS.key);
            java.lang.reflect.Method performClick = android.preference.Preference.class
                    .getDeclaredMethod("performClick", android.preference.PreferenceScreen.class);
            performClick.setAccessible(true);
            performClick.invoke(pref, fragment.getPreferenceScreen());
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            AlertDialog dialog = (AlertDialog) pref.getDialog();
            assertNotNull(dialog);

            CheckBox elenaBox = dialog.findViewById(android.R.id.custom).findViewWithTag("friend_pick_elena_m");
            CheckBox lucaBox = dialog.findViewById(android.R.id.custom).findViewWithTag("friend_pick_luca_b");
            assertNotNull("Streamed friend Elena should appear", elenaBox);
            assertNotNull("Streamed friend Luca should appear", lucaBox);
            lucaBox.performClick();

            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals("luca_b", Settings.GHOST_MODE_EXCLUSIONS.get());
        }
    }

    /**
     * 48.3.2's reportStoryViewed is (story_id, author_id), so the author is known even for a story
     * whose ring was never worked out. reportUserInteraction's second id is the viewer's own,
     * which never counts, even when it's on the list.
     */
    @Test
    public void storyViewWithAnAuthorIdLetsAnExcludedAuthorThroughWithoutTheRing() {
        Settings.GHOST_MODE_EXCLUSIONS.save("200001, 100001");

        assertFalse(GhostMode.shouldBlockStoryView("story-never-seen", "200001"));
        assertTrue(GhostMode.shouldBlockStoryView("story-never-seen", "200002"));
        assertTrue("the viewer's own id is never an excluded author",
                GhostMode.shouldBlockStoryView("story-never-seen", "100001"));
        assertTrue(GhostMode.shouldBlockStoryView("story-never-seen", null));
    }

    /** The eye says the host can see you in an excluded host's LIVE, since the enter went out. */
    @Test
    public void anExcludedHostsLiveShowsTheEyeOpen() throws Exception {
        Settings.GHOST_MODE_EXCLUSIONS.save("@host_friend");
        GhostModeExclusions.rememberLiveRoom("9001", "500001", null, "host_friend");

        LiveUnseen.holdEnter(new FakeInterceptor("/webcast/room/enter/",
                "https://webcast.tiktokv.com/webcast/room/enter/?room_id=9001"), new Object());
        assertTrue(LiveUnseen.revealed("9001"));

        try {
            LiveUnseen.holdEnter(new FakeInterceptor("/webcast/room/enter/",
                    "https://webcast.tiktokv.com/webcast/room/enter/?room_id=9002"), new Object());
        } catch (IOException held) {
            // The other host's enter is held back, as the next assertion shows.
        }
        assertFalse(LiveUnseen.revealed("9002"));
    }

    /**
     * An excluded host sees every visit, so the eye in their LIVE has no next time to hide from:
     * its menu row says the host can see you and a tap leaves it open.
     */
    @Test
    public void theEyeInAnExcludedHostsLiveStaysOpen() throws Exception {
        Settings.GHOST_MODE_EXCLUSIONS.save("@host_friend");
        GhostModeExclusions.rememberLiveRoom("9001", "500001", null, "host_friend");
        LiveUnseen.holdEnter(new FakeInterceptor("/webcast/room/enter/",
                "https://webcast.tiktokv.com/webcast/room/enter/?room_id=9001"), new Object());

        assertEquals("The host can see you now", LiveUnseenButton.menuLabel("9001"));
        LiveUnseen.hideAgain("9001");
        assertTrue("the next visit to an excluded host goes out anyway", LiveUnseen.revealed("9001"));
    }

    /** TikTok Lite's reports don't say whose story or profile they're about, so no list there. */
    @Test
    public void thePrivacyPageLeavesTheListOutWhereItIsNotHooked() {
        SettingsStatus.ghostModeExclusionsEnabled = false;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Utils.setActivity(activity);
            TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
            Bundle args = new Bundle();
            args.putString("morphe_settings_section", "PRIVACY");
            fragment.setArguments(args);
            activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

            assertNotNull(fragment.findPreference(Settings.GHOST_MODE.key));
            assertNull(fragment.findPreference(Settings.GHOST_MODE_EXCLUSIONS.key));
        }
    }

    /**
     * Android's default handler deletes a database SQLite calls corrupt, and the contacts file is
     * TikTok's own. A read that can't make sense of it leaves it exactly as it was.
     */
    @Test
    public void anUnreadableContactsFileIsLeftAlone() throws Exception {
        Settings.GHOST_MODE_EXCLUSIONS.save("@alice");
        writeContactDb(Utils.getContext(), "100001", "200001", "Alice", "alice");
        File file = Utils.getContext().getDatabasePath("db_im_contact-100001");
        byte[] damaged = DamagedContacts.damagePagesAfterTheFirst(file);

        assertTrue(GhostModeExclusions.loadFriends(Utils.getContext()).isEmpty());
        assertTrue("the friends list deleted the contacts file", file.isFile());
        assertTrue(GhostMode.shouldBlockTypingStatus("0:1:100001:200001"));
        assertTrue("the typing check deleted the contacts file", file.isFile());

        assertTrue(java.util.Arrays.equals(damaged, java.nio.file.Files.readAllBytes(file.toPath())));
    }

    // -------------------------------------------------------------------------
    // Test fixtures
    // -------------------------------------------------------------------------

    private static void writeContactDb(Context context, String selfUid, String uid, String name, String handle) {
        File file = context.getDatabasePath("db_im_contact-" + selfUid);
        file.getParentFile().mkdirs();
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            db.execSQL("CREATE TABLE IF NOT EXISTS IM_USER_BASE_INFO (UID TEXT, NICK_NAME TEXT, UNIQUE_ID TEXT)");
            db.execSQL("DELETE FROM IM_USER_BASE_INFO WHERE UID = ?", new Object[]{uid});
            db.execSQL("INSERT INTO IM_USER_BASE_INFO VALUES (?, ?, ?)", new Object[]{uid, name, handle});
        }
    }

    private static Aweme story(String aid, String uid, String secUid, String handle) {
        return new StubAweme(aid, uid, secUid, handle, true);
    }

    private static Aweme video(String aid, String uid, String secUid, String handle) {
        return new StubAweme(aid, uid, secUid, handle, false);
    }

    @SuppressWarnings("unused")
    private static final class StubAuthor {
        private final String uid;
        private final String secUid;
        private final String uniqueId;

        StubAuthor(String uid, String secUid, String uniqueId) {
            this.uid = uid;
            this.secUid = secUid;
            this.uniqueId = uniqueId;
        }

        public String getUid() { return uid; }
        public String getSecUid() { return secUid; }
        public String getUniqueId() { return uniqueId; }
        public String getNickname() { return uniqueId; }
    }

    @SuppressWarnings("unused")
    private static final class StubAweme extends Aweme {
        private final String aid;
        private final StubAuthor author;
        private final boolean story;

        StubAweme(String aid, String uid, String secUid, String handle, boolean story) {
            this.aid = aid;
            this.author = new StubAuthor(uid, secUid, handle);
            this.story = story;
        }

        @Override public String getAid() { return aid; }
        @Override public boolean getIsTikTokStory() { return story; }
        @Override public int getAwemeType() { return story ? 40 : 0; }
        public StubAuthor getAuthor() { return author; }
        public String getAuthorUid() { return author.uid; }
        public String getDesc() { return "caption"; }
    }

    @SuppressWarnings("unused")
    private static final class StoryRingEntry {
        final Long itemID;
        boolean viewed;

        StoryRingEntry(Long itemID) {
            this.itemID = itemID;
        }

        public void setViewed(boolean value) {
            this.viewed = value;
        }
    }

    @SuppressWarnings("unused")
    private static final class StoryRingMeta {
        final List<StoryRingEntry> storyLiteMetadata;

        StoryRingMeta(Long id) {
            this.storyLiteMetadata = Collections.singletonList(new StoryRingEntry(id));
        }
    }

    @SuppressWarnings("unused")
    private static final class StoryRingUser {
        final String uid;
        final String secUid;
        final String uniqueId;
        final StoryRingMeta meta;

        StoryRingUser(String uid, String secUid, String uniqueId, Long storyId) {
            this.uid = uid;
            this.secUid = secUid;
            this.uniqueId = uniqueId;
            this.meta = new StoryRingMeta(storyId);
        }

        public String getUid() { return uid; }
        public String getSecUid() { return secUid; }
        public String getUniqueId() { return uniqueId; }
        public StoryRingMeta getAllStoryMetadata() { return meta; }
    }

    @SuppressWarnings("unused")
    private static final class FakeProfileInfo {
        final String uid;
        final String secUid;
        final String username;

        FakeProfileInfo(String uid, String secUid, String username) {
            this.uid = uid;
            this.secUid = secUid;
            this.username = username;
        }

        public String getUid() { return uid; }
        public String getSecUid() { return secUid; }
        public String getUsername() { return username; }
    }

    @SuppressWarnings("unused")
    private static final class FakeProfileCommon {
        final FakeProfileInfo userProfileInfo;

        FakeProfileCommon(FakeProfileInfo info) {
            this.userProfileInfo = info;
        }

        public FakeProfileInfo getUserProfileInfo() { return userProfileInfo; }
    }

    @SuppressWarnings("unused")
    private static final class FakeProfileUser {
        final FakeProfileCommon common;

        FakeProfileUser(String uid, String secUid, String username) {
            this.common = new FakeProfileCommon(new FakeProfileInfo(uid, secUid, username));
        }

        public FakeProfileCommon getCommon() { return common; }
    }

    @SuppressWarnings("unused")
    private static final class FakeRequest {
        private final String path;
        private final String url;

        FakeRequest(String path, String url) {
            this.path = path;
            this.url = url;
        }

        public String getPath() { return path; }
        public String getUrl() { return url; }
    }

    @SuppressWarnings("unused")
    private static final class FakeInterceptor {
        final FakeRequest mOriginalRequest;

        FakeInterceptor(String path, String url) {
            this.mOriginalRequest = new FakeRequest(path, url);
        }
    }
}
