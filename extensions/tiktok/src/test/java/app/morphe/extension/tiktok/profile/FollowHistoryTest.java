/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.FollowLists.Account;
import app.morphe.extension.tiktok.profile.FollowLists.End;
import app.morphe.extension.tiktok.profile.FollowLists.Kind;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keep a follow history (#689): a list's first whole read starts its history, later whole reads
 * note who came and who went, a read that stopped early never says anyone left, and the history
 * is kept per account in a file that outlives the process.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "en")
public class FollowHistoryTest {
    private static final String ME = "100";
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Before public void setUp() {
        FollowHistory.fileForTests = new File(folder.getRoot(), FollowHistory.FILE_NAME);
        FollowHistory.resetForTests();
        Settings.FOLLOW_HISTORY.save(true);
    }

    @After public void tearDown() {
        Settings.FOLLOW_HISTORY.resetToDefault();
        FollowHistory.fileForTests = null;
        FollowHistory.resetForTests();
        SignedInUser.idForTests = null;
        FollowLists.sourceForTests = null;
        FollowLists.gapForTests = -1;
    }

    private static List<Account> accounts(String... uids) {
        List<Account> list = new ArrayList<>();
        for (String uid : uids) list.add(new Account(uid, "user" + uid, "Name " + uid, "MS4w" + uid, 0, 1));
        return list;
    }

    private static List<String> uids(List<FollowHistory.Entry> entries) {
        List<String> out = new ArrayList<>();
        for (FollowHistory.Entry entry : entries) out.add(entry.uid);
        return out;
    }

    @Test public void aListsFirstWholeReadStartsItsHistoryWithNobodyNew() {
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1", "2"), End.DONE, 1_000);
        FollowHistory.Summary summary = FollowHistory.summary(ME);
        assertFalse(summary.empty());
        assertEquals(1_000, summary.followersStarted);
        assertEquals(1_000, summary.followersRead);
        assertEquals(0, summary.followingStarted);
        assertTrue("accounts already there counted as new", summary.newFollowers.isEmpty());
        assertTrue(summary.unfollowedYou.isEmpty());
        assertEquals("not following back needs both lists read whole", -1, summary.notFollowingBack);
        assertEquals(2, FollowHistory.size(ME));
    }

    @Test public void laterWholeReadsNoteWhoCameAndWhoWentAndWhoCameBack() {
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1", "2", "3"), End.DONE, 1_000);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("2", "3", "4"), End.DONE, 2_000);
        FollowHistory.Summary summary = FollowHistory.summary(ME);
        assertEquals(Arrays.asList("4"), uids(summary.newFollowers));
        assertEquals(2_000, summary.newFollowers.get(0).since);
        assertEquals(Arrays.asList("1"), uids(summary.unfollowedYou));
        assertEquals(2_000, summary.unfollowedYou.get(0).gone);
        assertEquals("@user1", summary.unfollowedYou.get(0).label());

        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1", "2", "3", "4"), End.DONE, 3_000);
        summary = FollowHistory.summary(ME);
        assertEquals("a returning follower is new again, newest first", Arrays.asList("1", "4"),
                uids(summary.newFollowers));
        assertEquals(3_000, summary.newFollowers.get(0).since);
        assertTrue(summary.unfollowedYou.isEmpty());
        assertEquals(1_000, summary.followersStarted);
        assertEquals(3_000, summary.followersRead);
    }

    @Test public void aReadThatStoppedEarlyAddsButNeverSaysAnyoneLeft() {
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1"), End.STOPPED, 500);
        assertTrue("a partial read started a history", FollowHistory.summary(ME).empty());

        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1", "2", "3"), End.DONE, 1_000);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1", "5"), End.STOPPED, 2_000);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts(), End.FAILED, 2_500);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1"), End.SIGNED_OUT, 2_600);
        FollowHistory.Summary summary = FollowHistory.summary(ME);
        assertEquals(Arrays.asList("5"), uids(summary.newFollowers));
        assertTrue("a partial read marked someone gone", summary.unfollowedYou.isEmpty());
        assertEquals("only whole reads move the last read", 1_000, summary.followersRead);
    }

    @Test public void aWholeReadMissingMostOfTheListMarksNobodyGone() {
        String[] forty = new String[40];
        for (int index = 0; index < forty.length; index++) forty[index] = String.valueOf(index + 1);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts(forty), End.DONE, 1_000);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts(Arrays.copyOf(forty, 10)), End.DONE, 2_000);
        assertTrue("30 of 40 at once reads as a short reply", FollowHistory.summary(ME).unfollowedYou.isEmpty());

        FollowHistory.record(ME, Kind.FOLLOWERS, accounts(Arrays.copyOf(forty, 39)), End.DONE, 3_000);
        assertEquals(Arrays.asList("40"), uids(FollowHistory.summary(ME).unfollowedYou));
    }

    @Test public void aNewFollowerYouFollowFollowedYouBack() {
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1"), End.DONE, 1_000);
        FollowHistory.record(ME, Kind.FOLLOWING, accounts("2", "3"), End.DONE, 1_000);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1", "2"), End.DONE, 2_000);
        FollowHistory.Summary summary = FollowHistory.summary(ME);
        assertEquals(Arrays.asList("2"), uids(summary.followedBack));
        assertEquals(Arrays.asList("2"), uids(summary.newFollowers));
        assertEquals("3 is followed and doesn't follow back", 1, summary.notFollowingBack);
    }

    @Test public void eachAccountKeepsItsOwnHistoryAndClearHasUndo() {
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1"), End.DONE, 1_000);
        FollowHistory.record("200", Kind.FOLLOWERS, accounts("7", "8"), End.DONE, 1_500);
        FollowHistory.record("200", Kind.FOLLOWERS, accounts("8"), End.DONE, 1_600);
        assertTrue(FollowHistory.summary(ME).unfollowedYou.isEmpty());
        assertEquals(Arrays.asList("7"), uids(FollowHistory.summary("200").unfollowedYou));

        String taken = FollowHistory.clear(ME);
        assertNotNull(taken);
        assertTrue(FollowHistory.summary(ME).empty());
        assertFalse("clearing one account cleared another", FollowHistory.summary("200").empty());
        assertNull("nothing left to clear", FollowHistory.clear(ME));

        FollowHistory.restore(ME, taken);
        assertEquals(1_000, FollowHistory.summary(ME).followersStarted);
        assertEquals(1, FollowHistory.size(ME));
    }

    @Test public void theHistoryIsReadBackFromItsFile() {
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("1", "2"), End.DONE, 1_000);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("2"), End.DONE, 2_000);
        assertTrue(FollowHistory.fileForTests.isFile());
        FollowHistory.resetForTests();
        FollowHistory.Summary summary = FollowHistory.summary(ME);
        assertEquals(Arrays.asList("1"), uids(summary.unfollowedYou));
        assertEquals(2_000, summary.followersRead);
    }

    @Test public void theCsvHasEveryAccountWithItsDatesInUtc() {
        List<Account> first = new ArrayList<>();
        first.add(new Account("1", "alice", "Alice, \"A\"", "MS4w1", 0, 1));
        first.add(new Account("2", "bob", "Bob", "MS4w2", 0, 1));
        FollowHistory.record(ME, Kind.FOLLOWERS, first, End.DONE, 1_700_000_000_000L);
        FollowHistory.record(ME, Kind.FOLLOWERS, accounts("2", "3"), End.DONE, 1_700_000_060_000L);
        String csv = FollowHistory.csv(ME);
        assertTrue("Excel needs the byte order mark", csv.startsWith(String.valueOf((char) 0xFEFF)));
        String[] lines = csv.substring(1).split("\r\n");
        assertEquals("list,username,nickname,profile_url,user_id,on_list_since,last_seen,gone_since,"
                + "there_when_history_started", lines[0]);
        assertEquals("followers,alice,\"Alice, \"\"A\"\"\",https://www.tiktok.com/@alice,1,,"
                + "2023-11-14T22:13:20Z,2023-11-14T22:14:20Z,true", lines[1]);
        assertEquals("followers,user3,Name 3,https://www.tiktok.com/@user3,3,2023-11-14T22:14:20Z,"
                + "2023-11-14T22:14:20Z,,false", lines[3]);
        assertEquals(4, lines.length);
    }

    @Test public void aReadOfYourOwnListIsNotedOnlyWithTheSwitchOn() throws JSONException {
        SignedInUser.idForTests = ME;
        FollowLists.gapForTests = 0;
        FollowLists.sourceForTests = (path, query) -> new JSONObject().put("status_code", 0).put("has_more", false)
                .put("followers", new JSONArray().put(user("1")).put(user("2"))).toString();

        Settings.FOLLOW_HISTORY.save(false);
        assertEquals(End.DONE, FollowLists.read(Kind.FOLLOWERS, new AtomicBoolean(), null).end);
        assertTrue("noted with the switch off", FollowHistory.summary(ME).empty());

        Settings.FOLLOW_HISTORY.save(true);
        assertEquals(End.DONE, FollowLists.read(Kind.FOLLOWERS, new AtomicBoolean(), null).end);
        assertTrue(FollowHistory.summary(ME).followersStarted > 0);
        assertEquals(2, FollowHistory.size(ME));
    }

    private static JSONObject user(String uid) throws JSONException {
        return new JSONObject().put("uid", uid).put("unique_id", "user" + uid).put("nickname", "Name " + uid)
                .put("sec_uid", "MS4w" + uid).put("follow_status", 0).put("follower_status", 1);
    }
}
