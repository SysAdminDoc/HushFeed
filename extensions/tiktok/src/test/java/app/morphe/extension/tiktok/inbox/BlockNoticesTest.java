/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.widget.TextView;

import com.ss.android.ugc.aweme.comment.model.Comment;
import com.ss.android.ugc.aweme.comment.model.CommentItemList;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;
import com.ss.android.ugc.aweme.following.model.FollowerItemList;
import com.ss.android.ugc.aweme.notice.repo.list.bean.BaseNotice;
import com.ss.android.ugc.aweme.notice.repo.list.bean.CommentNotice;
import com.ss.android.ugc.aweme.notice.repo.list.bean.DiggNotice;
import com.ss.android.ugc.aweme.notice.repo.list.bean.NoticeItems;
import com.ss.android.ugc.aweme.profile.model.User;

import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowToast;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.follow.FollowDiagnostics;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.TogglePreference;
import app.morphe.extension.tiktok.settings.preference.categories.InboxPreferenceCategory;

/** #550: a note when somebody you know or have come across blocks or unblocks you, from TikTok's own answers. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BlockNoticesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final String ME = "100";
    private static final long ALEX = 200;
    private static final long SAM = 300;
    /** 3:07 PM and 3:40 PM in Chicago on 2026-11-14. */
    private static final long EARLIER = Instant.parse("2026-11-14T21:07:00Z").toEpochMilli();
    private static final long LATER = Instant.parse("2026-11-14T21:40:00Z").toEpochMilli();

    private Locale locale;
    private TimeZone zone;

    public static final class Screen extends PreferenceActivity {}

    /** Who blocked whom, by the names TikTok's contact model keeps. */
    public static final class Block {
        public final boolean block;
        public final boolean blockedBy;

        Block(boolean block, boolean blockedBy) {
            this.block = block;
            this.blockedBy = blockedBy;
        }
    }

    /** A contact as TikTok's server answers it. */
    public static final class Contact {
        final long uid;
        final String handle;
        final Block block;
        int deleted;
        Integer followStatus = 0;

        Contact(long uid, String handle, Block block) {
            this.uid = uid;
            this.handle = handle;
            this.block = block;
        }

        public long getUserId() {
            return uid;
        }

        public String getUniqueId() {
            return handle;
        }

        public Block getBlockInfo() {
            return block;
        }

        public int getDeleted() {
            return deleted;
        }

        public Integer getFollowStatus() {
            return followStatus;
        }
    }

    /** The profile page's answer, by the names TikTok's models keep. */
    public static final class ProfileUser {
        public final Common common;

        ProfileUser(String uid, String handle, Boolean blocked, Integer followStatus) {
            common = new Common(new Info(uid, handle), new Relation(blocked, followStatus));
        }
    }

    public static final class Common {
        final Info info;
        final Relation relation;

        Common(Info info, Relation relation) {
            this.info = info;
            this.relation = relation;
        }

        public Info getUserProfileInfo() {
            return info;
        }

        public Relation getUserRelationInfo() {
            return relation;
        }
    }

    public static final class Info {
        final String uid;
        final String username;

        Info(String uid, String username) {
            this.uid = uid;
            this.username = username;
        }

        public String getUid() {
            return uid;
        }

        public String getUsername() {
            return username;
        }
    }

    public static final class Relation {
        final Boolean blocked;
        final Integer followStatus;

        Relation(Boolean blocked, Integer followStatus) {
            this.blocked = blocked;
            this.followStatus = followStatus;
        }

        public Boolean isBlocked() {
            return blocked;
        }

        public Integer getFollowStatus() {
            return followStatus;
        }
    }

    /** TikTok's request and answer, as its network layer hands them over. */
    public static final class Asked {
        final String path;

        Asked(String path) {
            this.path = path;
        }

        public String getPath() {
            return path;
        }
    }

    public static final class Answered {
        public final Object LIZIZ;

        Answered(Object body) {
            LIZIZ = body;
        }
    }

    /** The parts of TikTok's comment and video the walk reads. */
    public static final class Said extends Comment {
        public final User user;
        public List<Object> replyComments;
        public int userDigged;
        public String replyToUserId;

        Said(User user) {
            super("1", false);
            this.user = user;
        }
    }

    public static final class Video extends Aweme {
        public final User author;
        public int userDigg;

        Video(User author) {
            this.author = author;
        }
    }

    private static final String COMMENTS = "/aweme/v2/comment/list/";
    private static final String FEED = "/aweme/v2/feed/";
    private static final String FOLLOWERS = "/aweme/v1/user/follower/list/";
    private static final String ACTIVITY = "/aweme/janus/v1/notice/multi/";

    @Before
    public void setUp() {
        locale = Locale.getDefault();
        zone = TimeZone.getDefault();
        Locale.setDefault(Locale.US);
        TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"));
        SignedInUser.idForTests = ME;
        SettingsStatus.enableBlockNotices();
        Settings.SAY_WHEN_BLOCKED.save(true);
        BlockNotices.clearForTests(context());
        BlockNotices.nowForTests = EARLIER;
        ShadowToast.reset();
    }

    @After
    public void tearDown() {
        Locale.setDefault(locale);
        TimeZone.setDefault(zone);
        SignedInUser.idForTests = null;
        PausedProcess.set(false);
        Settings.SAY_WHEN_BLOCKED.resetToDefault();
        BlockNotices.clearForTests(context());
        SettingsStatus.blockNoticesEnabled = false;
        for (String owner : new String[]{ME, "900"}) contactsFile(owner).delete();
        HookStatus.clear();
    }

    @Test
    public void theSwitchStartsOff() {
        assertEquals("say_when_blocked", Settings.SAY_WHEN_BLOCKED.key);
        assertEquals(Boolean.FALSE, Settings.SAY_WHEN_BLOCKED.defaultValue);
    }

    @Test
    public void aBlockIsSaidOnceAndSoIsTakingItBack() {
        contact(ALEX, "alex", 1, 0, false);
        answer(ALEX, "alex", false);
        assertNull("no change", toast());

        answer(ALEX, "alex", true);
        assertEquals("@alex blocked you", toast());
        answer(ALEX, "alex", true);
        assertNull("said twice", toast());

        BlockNotices.nowForTests = LATER;
        answer(ALEX, "alex", false);
        assertEquals("@alex unblocked you", toast());
        answer(ALEX, "alex", false);
        assertNull("said twice", toast());
    }

    @Test
    public void aChatYouDontFollowCountsToo() {
        // A chat partner: neither followed nor one of TikTok's suggestions.
        contact(ALEX, "alex", 0, 0, false);
        answer(ALEX, "alex", true);
        assertEquals("@alex blocked you", toast());
    }

    @Test
    public void withTheSwitchOffNothingIsSaidOrKept() {
        contact(ALEX, "alex", 1, 0, false);
        Settings.SAY_WHEN_BLOCKED.save(false);
        answer(ALEX, "alex", true);
        profile(ALEX, "alex", true, 1);
        assertNull(toast());
        assertEquals(0, prefs().getAll().size());
        assertNull(BlockNotices.fact("200"));

        Settings.SAY_WHEN_BLOCKED.save(true);
        PausedProcess.set(true);
        answer(ALEX, "alex", true);
        assertNull("while Hushfeed is paused", toast());
        assertEquals(0, prefs().getAll().size());
    }

    @Test
    public void aBlockFromBeforeTheSwitchWentOnIsListedWithoutADate() {
        contact(ALEX, "alex", 1, 0, true);
        answer(ALEX, "alex", true);
        assertNull("an old block isn't news", toast());
        assertEquals("@alex\nBlocked you", BlockNotices.text(context()));
        assertArrayEquals(new String[]{"Blocked you", "Yes"}, BlockNotices.fact("200"));

        answer(ALEX, "alex", false);
        assertEquals("@alex unblocked you", toast());
        assertTrue(clock(EARLIER), clock(EARLIER).contains("Nov") && !clock(EARLIER).equals(clock(LATER)));
        assertArrayEquals(new String[]{"Unblocked you", "Noticed " + clock(EARLIER)}, BlockNotices.fact("200"));
    }

    @Test
    public void peopleTikTokOnlySuggestsAndStrangersAreLeftOut() {
        contact(ALEX, "alex", 0, 1, false);
        answer(ALEX, "alex", true);
        assertNull("a suggested account", toast());
        profile(SAM, "sam", true, 0);
        assertNull("a stranger's profile", toast());
        contact(SAM, "sam", 0, 1, true);
        assertEquals("", BlockNotices.text(context()));

        // Following a suggestion makes it somebody you know.
        contact(400, "kim", 1, 1, false);
        answer(400, "kim", true);
        assertEquals("@kim blocked you", toast());
    }

    @Test
    public void aDeletedAccountAndAnAnswerThatDoesntSayAreNotBlocks() {
        contact(ALEX, "alex", 1, 0, false);
        Contact deleted = new Contact(ALEX, "alex", new Block(false, true));
        deleted.deleted = 1;
        BlockNotices.contactAnswered(deleted);
        assertNull("a deleted account", toast());
        contact(SAM, "sam", 1, 0, true);
        write(ME, "UPDATE IM_USER_BASE_INFO SET DELETED = 1 WHERE UID = 300");
        BlockNotices.clearForTests(context());
        BlockNotices.nowForTests = EARLIER;
        assertEquals("a deleted account in the contacts file", "", BlockNotices.text(context()));

        answer(ALEX, "alex", true);
        assertEquals("@alex blocked you", toast());
        // The writer comes back with nothing in hand, and an answer can leave the block out.
        BlockNotices.contactAnswered(null);
        BlockNotices.contactAnswered(new Contact(ALEX, "alex", null));
        profile(ALEX, "alex", null, 1);
        BlockNotices.profileAnswered(null);
        BlockNotices.profileAnswered(new Object());
        BlockNotices.contactAnswered(new Object());
        idle();
        assertNull("an answer that doesn't say", toast());
        assertEquals("Blocked you", BlockNotices.fact("200")[0]);
    }

    @Test
    public void youBlockingThemIsNotThemBlockingYou() {
        contact(ALEX, "alex", 1, 0, false);
        BlockNotices.contactAnswered(new Contact(ALEX, "alex", new Block(true, false)));
        idle();
        assertNull(toast());
        assertNull(BlockNotices.fact("200"));
    }

    @Test
    public void aProfileYouOpenSaysItToo() {
        // Somebody you follow and never wrote to has no row, so the first look is what counts.
        profile(ALEX, "alex", false, 1);
        assertNull(toast());
        assertNull(BlockNotices.fact("200"));
        assertEquals("", BlockNotices.text(context()));

        // A block ends the follow, so the answer that tells of it says you don't follow them.
        profile(ALEX, "alex", true, 0);
        assertEquals("@alex blocked you", toast());
        answer(ALEX, "alex", true);
        assertNull("the chat's answer says the same", toast());
        profile(ALEX, "alex", false, 0);
        assertEquals("@alex unblocked you", toast());
    }

    @Test
    public void aCommenterWhoBlocksYouLaterIsSaidAndKept() {
        answered(COMMENTS, comments(new Said(user(ALEX, "alex", false)), new Said(user(SAM, "sam", false))));
        assertNull("no change", toast());
        assertEquals("nothing to list", "", BlockNotices.text(context()));
        assertNull(BlockNotices.fact("200"));

        BlockNotices.nowForTests = LATER;
        // The same kind of answer says it for one of them, and a profile for the other.
        answered(COMMENTS, comments(new Said(user(ALEX, "alex", true))));
        assertEquals("@alex blocked you", toast());
        answered(COMMENTS, comments(new Said(user(ALEX, "alex", true))));
        assertNull("said twice", toast());
        profile(SAM, null, true, 0);
        assertEquals("the name they commented under", "@sam blocked you", toast());

        assertEquals("Noticed " + clock(LATER), BlockNotices.fact("200")[1]);
        assertTrue(BlockNotices.text(context()), BlockNotices.text(context()).contains("@sam\nBlocked you, noticed " + clock(LATER)));
    }

    @Test
    public void aProfileYouOpenedBeforeCountsWithoutFollowingThem() {
        profile(ALEX, "alex", false, 0);
        assertNull(toast());
        profile(ALEX, "alex", true, 0);
        assertEquals("@alex blocked you", toast());
        profile(ALEX, "alex", false, 0);
        assertEquals("@alex unblocked you", toast());
    }

    @Test
    public void everyKindOfAnswerWithPeopleInItCounts() {
        Said said = new Said(user(200, "alex", false));
        said.replyComments = Collections.singletonList(new Said(user(201, "bo", false)));
        answered(COMMENTS, comments(said));
        FeedItemList feed = new FeedItemList();
        feed.items = Collections.singletonList(new Video(user(202, "cy", false)));
        answered(FEED, feed);
        answered(FOLLOWERS, followers(user(203, "di", false)));
        BaseNotice comment = new BaseNotice();
        comment.commentNotice = new CommentNotice();
        comment.commentNotice.comment = new Said(user(204, "ed", false));
        BaseNotice likes = new BaseNotice();
        likes.diggNotice = new DiggNotice();
        likes.diggNotice.users = Arrays.asList(user(205, "flo", false), user(206, "gus", false));
        NoticeItems activity = new NoticeItems();
        activity.items = Arrays.asList(comment, likes);
        answered(ACTIVITY, activity);
        assertNull(toast());

        String[] names = {"alex", "bo", "cy", "di", "ed", "flo", "gus"};
        for (int i = 0; i < names.length; i++) {
            profile(200 + i, names[i], true, 0);
            assertEquals("@" + names[i] + " blocked you", toast());
        }
    }

    @Test
    public void aListIsNeverTakenForAnUnblock() {
        answered(FOLLOWERS, followers(user(ALEX, "alex", false)));
        profile(ALEX, "alex", true, 0);
        assertEquals("@alex blocked you", toast());
        // A list can leave is_blocked out, which reads the same as no block.
        answered(COMMENTS, comments(new Said(user(ALEX, "alex", false))));
        assertNull(toast());
        assertEquals("Blocked you", BlockNotices.fact("200")[0]);
        answered(COMMENTS, comments(new Said(user(ALEX, "alex", true))));
        assertNull("the same block", toast());
    }

    @Test
    public void aBlockFromSomebodyNeverSeenYouAndDeletedAccountsStayQuiet() {
        answered(COMMENTS, comments(new Said(user(ALEX, "alex", true))));
        assertNull("nothing to measure it from", toast());

        answered(COMMENTS, comments(new Said(user(100, "me", false)), new Said(user(0, "nobody", false)), new Said(user(SAM, "sam", false))));
        User deleted = user(SAM, "sam", true);
        deleted.isUserCancelled = true;
        answered(COMMENTS, comments(new Said(deleted), new Said(user(100, "me", true)), new Said(user(0, "nobody", true))));
        assertNull(toast());
        assertEquals("", BlockNotices.text(context()));
        assertEquals(Collections.singletonList("100:300"), PeopleSeen.allForTests(context()));
    }

    @Test
    public void eachAccountHasItsOwnPeopleAndTheSwitchDecides() {
        answered(COMMENTS, comments(new Said(user(ALEX, "alex", false))));
        SignedInUser.idForTests = "900";
        profile(ALEX, "alex", true, 0);
        assertNull("seen by the other account", toast());
        SignedInUser.idForTests = ME;

        Settings.SAY_WHEN_BLOCKED.save(false);
        answered(COMMENTS, comments(new Said(user(SAM, "sam", false)), new Said(user(ALEX, "alex", true))));
        assertNull(toast());
        assertEquals(Collections.singletonList("100:200"), PeopleSeen.allForTests(context()));
        Settings.SAY_WHEN_BLOCKED.save(true);
        profile(SAM, "sam", true, 0);
        assertNull("only seen while it was off", toast());
    }

    @Test
    public void atTheLimitPeopleWhoOnlyWentByGoFirst() {
        PeopleSeen.maxPeople = 5;
        Said liked = new Said(user(201, "liked", false));
        liked.userDigged = 1;
        Said toYou = new Said(user(202, "answered", false));
        toYou.replyToUserId = ME;
        answered(COMMENTS, comments(liked, toYou, new Said(user(203, "passing", false))));
        Video video = new Video(user(204, "creator", false));
        video.userDigg = 1;
        FeedItemList feed = new FeedItemList();
        feed.items = Arrays.asList(video, new Video(user(205, "by", false)));
        BlockNotices.nowForTests = EARLIER + 1;
        answered(FEED, feed);
        assertEquals(Arrays.asList("100:201", "100:202", "100:203", "100:204", "100:205"), PeopleSeen.allForTests(context()));

        BlockNotices.nowForTests = LATER;
        answered(FOLLOWERS, followers(user(206, "follower", false)));
        assertEquals("the one who went by first", Arrays.asList("100:201", "100:202", "100:204", "100:205", "100:206"), PeopleSeen.allForTests(context()));
        answered(FOLLOWERS, followers(user(207, "another", false), user(208, "third", false)));
        assertEquals("then the other, then the oldest", 5, PeopleSeen.allForTests(context()).size());
        assertFalse(PeopleSeen.allForTests(context()).contains("100:205"));
        assertTrue(PeopleSeen.allForTests(context()).containsAll(Arrays.asList("100:204", "100:206", "100:207", "100:208")));
    }

    @Test
    public void theNameIsTheLastHandleKnown() {
        contact(ALEX, "alex", 1, 0, false);
        answer(ALEX, null, true);
        assertEquals("from the contacts file", "@alex blocked you", toast());
        answer(ALEX, "", false);
        assertEquals("from the note", "@alex unblocked you", toast());

        contact(SAM, null, 1, 0, false);
        answer(SAM, null, true);
        assertEquals("Someone you know blocked you", toast());
        assertTrue(BlockNotices.text(context()), BlockNotices.text(context()).contains("300\nBlocked you"));
    }

    @Test
    public void theListIsNewestFirstAndEachAccountHasItsOwn() {
        contact(ALEX, "alex", 1, 0, false);
        contact(SAM, "sam", 1, 0, false);
        contact(400, "kim", 1, 0, true);
        answer(ALEX, "alex", true);
        BlockNotices.nowForTests = LATER;
        answer(SAM, "sam", true);
        assertEquals("@sam\nBlocked you, noticed " + clock(LATER) + "\n\n"
                + "@alex\nBlocked you, noticed " + clock(EARLIER) + "\n\n"
                + "@kim\nBlocked you", BlockNotices.text(context()));
        assertArrayEquals(new String[]{"Blocked you", "Noticed " + clock(EARLIER)}, BlockNotices.fact("200"));

        SignedInUser.idForTests = "900";
        assertEquals("", BlockNotices.text(context()));
        assertNull(BlockNotices.fact("200"));
        SignedInUser.idForTests = null;
        ShadowToast.reset();
        answer(ALEX, "alex", false);
        assertNull("signed out", toast());
        SignedInUser.idForTests = ME;
        assertEquals("Blocked you", BlockNotices.fact("200")[0]);
    }

    @Test
    public void yourOwnAccountIsNeverNoted() {
        profile(Long.parseLong(ME), "me", true, 1);
        answer(Long.parseLong(ME), "me", true);
        assertNull(toast());
        assertEquals(0, prefs().getAll().size());
    }

    @Test
    public void aBlockNoticedWhileTheSwitchWasOffLosesItsOldDate() {
        contact(ALEX, "alex", 1, 0, false);
        answer(ALEX, "alex", true);
        answer(ALEX, "alex", false);
        ShadowToast.reset();
        Settings.SAY_WHEN_BLOCKED.save(false);
        answer(ALEX, "alex", true);
        write(ME, "UPDATE IM_USER_BASE_INFO SET BLOCKED_BY = 1 WHERE UID = 200");
        Settings.SAY_WHEN_BLOCKED.save(true);
        assertEquals("@alex\nBlocked you", BlockNotices.text(context()));
        assertArrayEquals(new String[]{"Blocked you", "Yes"}, BlockNotices.fact("200"));
    }

    @Test
    public void atTheLimitPeopleWithNoBlockGoFirstAndThenTheOldest() {
        SharedPreferences.Editor editor = prefs().edit();
        for (int i = 0; i < BlockNotices.MAX_PEOPLE - 1; i++) editor.putString(ME + ":" + (5000 + i), "b|" + (1000 + i) + "|p" + i);
        editor.putString(ME + ":" + ALEX, "k|" + EARLIER + "|alex").commit();
        contact(SAM, "sam", 1, 0, false);
        answer(SAM, "sam", true);
        assertEquals(BlockNotices.MAX_PEOPLE, prefs().getAll().size());
        assertFalse("the one with no block", prefs().contains(ME + ":" + ALEX));
        assertTrue(prefs().contains(ME + ":5000"));

        contact(400, "kim", 1, 0, false);
        answer(400, "kim", true);
        assertEquals(BlockNotices.MAX_PEOPLE, prefs().getAll().size());
        assertFalse("the oldest", prefs().contains(ME + ":5000"));
        assertTrue(prefs().contains(ME + ":5001"));
        assertTrue(prefs().contains(ME + ":" + SAM));
    }

    @Test
    public void aContactsFileThatCantBeReadIsLeftAlone() throws Exception {
        File file = contactsFile(ME);
        file.getParentFile().mkdirs();
        byte[] junk = "not a database, and TikTok's to deal with".getBytes("UTF-8");
        java.nio.file.Files.write(file.toPath(), junk);
        answer(ALEX, "alex", true);
        assertNull("nobody it knows", toast());
        assertArrayEquals(junk, java.nio.file.Files.readAllBytes(file.toPath()));
    }

    @Test
    public void theRowsAreInTheInboxSettings() {
        try (ActivityController<Screen> controller = Robolectric.buildActivity(Screen.class).setup()) {
            PreferenceActivity activity = controller.get();
            assertTrue(InboxPreferenceCategory.isAvailable());
            PreferenceScreen screen = build(activity);
            Preference toggle = screen.findPreference("say_when_blocked");
            assertTrue(String.valueOf(toggle), toggle instanceof TogglePreference);
            assertEquals("Say when someone blocks you", String.valueOf(toggle.getTitle()));
            Preference show = screen.findPreference("action_show_blocks");
            assertEquals("Show who blocked you", String.valueOf(show.getTitle()));

            tap(show);
            assertEquals("No blocks noticed yet", ShadowToast.getTextOfLatestToast());
            assertNull(ShadowAlertDialog.getLatestAlertDialog());

            contact(ALEX, "alex", 1, 0, false);
            BlockNotices.clearForTests(context());
            BlockNotices.nowForTests = EARLIER;
            answer(ALEX, "alex", true);
            tap(show);
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(dialog);
            TextView message = dialog.findViewById(android.R.id.message);
            assertEquals("@alex\nBlocked you, noticed " + clock(EARLIER), String.valueOf(message.getText()));
            dialog.dismiss();

            SettingsStatus.blockNoticesEnabled = false;
            assertNull("a build without the hooks", build(activity).findPreference("say_when_blocked"));
        }
    }

    private static PreferenceScreen build(PreferenceActivity activity) {
        PreferenceScreen screen = activity.getPreferenceManager().createPreferenceScreen(activity);
        new InboxPreferenceCategory(activity, screen);
        return screen;
    }

    private static void tap(Preference row) {
        assertTrue(row.getOnPreferenceClickListener().onPreferenceClick(row));
        idle();
    }

    private static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    private static SharedPreferences prefs() {
        return context().getSharedPreferences(BlockNotices.PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static void idle() {
        try {
            Utils.awaitBackgroundTasksForTests();
        } catch (Exception stuck) {
            throw new AssertionError(stuck);
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** What was just said, once. */
    private static String toast() {
        idle();
        String said = ShadowToast.getTextOfLatestToast();
        ShadowToast.reset();
        return said;
    }

    /** The date and time the activity log prints. Robolectric has no locale patterns, so its text isn't a phone's. */
    private static String clock(long millis) {
        return ActivityLog.moment(context(), millis, millis, true);
    }

    private static void answer(long uid, String handle, boolean blockedBy) {
        BlockNotices.contactAnswered(new Contact(uid, handle, new Block(false, blockedBy)));
    }

    private static void profile(long uid, String handle, Boolean blocked, int followStatus) {
        BlockNotices.profileAnswered(new ProfileUser(String.valueOf(uid), handle, blocked, followStatus));
        idle();
    }

    private static void answered(String path, Object body) {
        FollowDiagnostics.logParsedResponse(new Asked(path), new Answered(body));
        idle();
    }

    private static User user(long uid, String handle, boolean blocksYou) {
        User user = new User();
        user.uid = String.valueOf(uid);
        user.uniqueId = handle;
        user.isBlocked = blocksYou;
        return user;
    }

    private static CommentItemList comments(Said... said) {
        CommentItemList list = new CommentItemList();
        list.items = new ArrayList<>(Arrays.asList(said));
        return list;
    }

    private static FollowerItemList followers(User... people) {
        FollowerItemList list = new FollowerItemList();
        list.items = new ArrayList<>(Arrays.asList(people));
        return list;
    }

    private static File contactsFile(String owner) {
        return context().getDatabasePath("db_im_contact-" + owner);
    }

    /** A row with the columns and types TikTok's own table has for these. */
    private static void contact(long uid, String handle, int followStatus, int suggested, boolean blockedBy) {
        write(ME, "CREATE TABLE IF NOT EXISTS IM_USER_BASE_INFO (UID INTEGER NOT NULL, NICK_NAME TEXT, UNIQUE_ID TEXT, "
                + "FOLLOW_STATUS INTEGER, BLOCK INTEGER, BLOCKED_BY INTEGER, MAF_STATUS INTEGER, DELETED INTEGER, PRIMARY KEY(UID))");
        write(ME, "INSERT INTO IM_USER_BASE_INFO VALUES (?, ?, ?, ?, 0, ?, ?, 0)",
                uid, "Account not found", handle, followStatus, blockedBy ? 1 : 0, suggested);
    }

    private static void write(String owner, String sql, Object... values) {
        File file = contactsFile(owner);
        file.getParentFile().mkdirs();
        try (SQLiteDatabase database = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            database.execSQL(sql, values);
        }
    }
}
