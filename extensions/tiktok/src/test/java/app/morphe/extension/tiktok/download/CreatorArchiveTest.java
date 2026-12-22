/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.NativeSqlite;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CreatorArchiveTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private static final String OWNER = "101", CREATOR = "202";
    private static final long START = 1_700_000_000L;
    private final List<String> written = new ArrayList<>();
    private Context app;
    private boolean previous;

    @Before public void setUp() {
        NativeSqlite.load();
        app = RuntimeEnvironment.getApplication();
        previous = SettingsStatus.advancedDownloadsEnabled;
        SettingsStatus.advancedDownloadsEnabled = true;
        SignedInUser.idForTests = OWNER;
        Settings.WATCH_CREATORS.save(true);
    }

    @After public void restore() {
        SignedInUser.idForTests = null;
        SettingsStatus.advancedDownloadsEnabled = previous;
        Settings.WATCH_CREATORS.resetToDefault();
    }

    @Test public void aStoppedMainActivityCannotStartAnArchivePoll() {
        try (var screen = org.robolectric.Robolectric.buildActivity(android.app.Activity.class)
                .setup().visible().windowFocusChanged(true)) {
            Utils.setActivity(screen.get());
            assertTrue(CreatorArchive.foreground());
            screen.windowFocusChanged(false);
            assertSame(screen.get(), Utils.getVisibleActivity());
            assertFalse(CreatorArchive.foreground());
        } finally {
            Utils.setActivity(null);
        }
    }

    private void watch() {
        assertTrue(CreatorArchive.change(app, OWNER, CREATOR, "sec", true, START));
    }

    private JSONObject post(String id, long date) throws Exception {
        return new JSONObject().put("aweme_id", id).put("create_time", date)
                .put("author", new JSONObject().put("uid", CREATOR).put("unique_id", "otter").put("secret", false))
                .put("status", new JSONObject().put("private_status", 0).put("is_delete", false).put("allow_share", true))
                .put("video_control", new JSONObject().put("allow_download", true)).put("video", new JSONObject());
    }

    private static String page(int more, int cursor, JSONObject... posts) throws Exception {
        JSONArray list = new JSONArray();
        for (JSONObject post : posts) list.put(post);
        return new JSONObject().put("status_code", 0).put("aweme_list", list)
                .put("has_more", more).put("max_cursor", cursor).toString();
    }

    private MediaFileWriter.Saved save(Context context, JSONObject post, String folder) throws Exception {
        String id = post.getString("aweme_id");
        File file = new File(context.getCacheDir(), id + ".mp4");
        Files.write(file.toPath(), new byte[]{1});
        written.add(id);
        return new MediaFileWriter.Saved(file.getName(), null, file);
    }

    @Test public void pagesOnlyNewPublicPostsAndKeepsBothRemoteAndLocalDeletionDecisions() throws Exception {
        watch();
        CreatorArchive.Pages pages = (uid, secure, cursor) -> {
            assertEquals(CREATOR, uid);
            assertEquals("sec", secure);
            return "0".equals(cursor)
                    ? page(1, 81, post("11", START - 20), post("12", START + 20))
                    : page(0, 0, post("12", START + 20), post("13", START + 10));
        };
        assertEquals(2, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertTrue(written.containsAll(List.of("12", "13")));
        assertEquals("https://www.tiktok.com/@otter/video/12", CreatorArchive.receipt(app, OWNER, "12"));
        assertNotNull(SavedVideoArchive.find(app, "12"));
        SignedInUser.idForTests = "303";
        assertNull(CreatorArchive.receipt(app, OWNER, "12"));
        assertNull(SavedVideoArchive.find(app, "12"));
        SignedInUser.idForTests = OWNER;
        assertTrue(new File(app.getCacheDir(), "12.mp4").delete());
        assertEquals(0, CreatorArchive.sync(app, OWNER, (u, s, c) -> page(0, 0), this::save));
        assertTrue(new File(app.getCacheDir(), "13.mp4").isFile());
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertFalse(new File(app.getCacheDir(), "12.mp4").exists());
    }

    @Test public void anotherCreatorsFullHistoryCannotHideUnseenContinuationPosts() throws Exception {
        watch();
        assertEquals(0, CreatorArchive.sync(app, OWNER, (u, s, c) -> page(0, 0), this::save));
        try (var db = app.openOrCreateDatabase("hushfeed_creator_archive.db", Context.MODE_PRIVATE, null)) {
            db.execSQL("INSERT INTO posts(owner,aid,creator,created) "
                    + "WITH RECURSIVE ids(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM ids WHERE n<?) "
                    + "SELECT ?, 'media-' || n, '90577', ? + n FROM ids",
                    new Object[]{SavedVideoArchive.LIMIT, OWNER, START + 20});
        }
        CreatorArchive.Pages pages = (uid, sec, cursor) -> page(0, 0,
                post("85", START + 8), post("84", START + 6));
        assertEquals(2, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertNotNull(CreatorArchive.receipt(app, OWNER, "84"));
        assertTrue(new File(app.getCacheDir(), "85.mp4").delete());
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertFalse(new File(app.getCacheDir(), "85.mp4").exists());
    }

    @Test public void anEvictionDuringPaginationDoesNotSkipAnUnseenOlderPost() throws Exception {
        watch();
        CreatorArchive.Pages pages = (u, s, c) -> {
            int page = Integer.parseInt(c);
            return page(page < 6 ? 1 : 0, page + 1, post(String.valueOf(91 + page), START + 20 - page));
        };
        assertEquals(5, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertTrue(new File(app.getCacheDir(), "91.mp4").delete());
        try (var db = app.openOrCreateDatabase("hushfeed_creator_archive.db", Context.MODE_PRIVATE, null)) {
            db.execSQL("INSERT INTO posts(owner,aid,creator,created) "
                    + "WITH RECURSIVE ids(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM ids WHERE n<?) "
                    + "SELECT ?, 'media-' || n, '90577', ? + n FROM ids",
                    new Object[]{SavedVideoArchive.LIMIT - 5, OWNER, START + 20});
        }
        assertEquals(2, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertNull(CreatorArchive.receipt(app, OWNER, "91"));
        assertNotNull(CreatorArchive.receipt(app, OWNER, "97"));
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertFalse(new File(app.getCacheDir(), "91.mp4").exists());
    }

    @Test public void anOlderIndexWithPerCreatorEvictionsKeepsRecordedDeletions() throws Exception {
        watch();
        try (var db = app.openOrCreateDatabase("hushfeed_creator_archive.db", Context.MODE_PRIVATE, null)) {
            db.execSQL("CREATE TABLE posts(owner TEXT,aid TEXT,creator TEXT,link TEXT,created INTEGER,"
                    + "name TEXT,uri TEXT,path TEXT,PRIMARY KEY(owner,aid))");
            db.execSQL("CREATE TABLE evictions(owner TEXT,creator TEXT,created INTEGER,aid TEXT,"
                    + "PRIMARY KEY(owner,creator))");
            db.execSQL("INSERT INTO evictions VALUES(?,?,?,?)", new Object[]{OWNER, CREATOR, START + 1, "61"});
            db.execSQL("INSERT INTO posts(owner,aid,creator,created) "
                    + "WITH RECURSIVE ids(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM ids WHERE n<?) "
                    + "SELECT ?, 'media-' || n, ?, ? + n FROM ids",
                    new Object[]{SavedVideoArchive.LIMIT, OWNER, CREATOR, START + 20});
            db.setVersion(1);
        }
        CreatorArchive.Pages replay = (u, s, c) -> page(0, 0, post("61", START + 1), post("62", START + 2));
        assertEquals(1, CreatorArchive.sync(app, OWNER, replay, this::save));
        assertEquals(0, CreatorArchive.sync(app, OWNER, replay, this::save));
        assertNotNull(CreatorArchive.receipt(app, OWNER, "62"));
        assertFalse(new File(app.getCacheDir(), "61.mp4").exists());
    }

    @Test public void anExistingReceiptIndexKeepsItsPostsOnUpgrade() throws Exception {
        watch();
        try (var db = app.openOrCreateDatabase("hushfeed_creator_archive.db", Context.MODE_PRIVATE, null)) {
            db.execSQL("CREATE TABLE posts(owner TEXT,aid TEXT,creator TEXT,link TEXT,created INTEGER,"
                    + "name TEXT,uri TEXT,path TEXT,PRIMARY KEY(owner,aid))");
            db.execSQL("INSERT INTO posts(owner,creator,aid,link,created) VALUES(?,?,?,?,?)",
                    new Object[]{OWNER, CREATOR, "61", "kept", START + 1});
            db.setVersion(1);
        }
        assertEquals(1, CreatorArchive.sync(app, OWNER, (u, s, c) ->
                page(0, 0, post("61", START + 1), post("62", START + 2)), this::save));
        assertEquals("kept", CreatorArchive.receipt(app, OWNER, "61"));
    }

    @Test public void anEvictedReceiptCannotRestoreAnOldDeletedFile() throws Exception {
        watch();
        CreatorArchive.Pages old = (uid, sec, cursor) -> page(0, 0, post("81", START + 1));
        assertEquals(1, CreatorArchive.sync(app, OWNER, old, this::save));
        assertTrue(new File(app.getCacheDir(), "81.mp4").delete());
        try (var db = app.openOrCreateDatabase("hushfeed_creator_archive.db", Context.MODE_PRIVATE, null)) {
            db.execSQL("INSERT INTO posts(owner,aid,creator,created) "
                    + "WITH RECURSIVE ids(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM ids WHERE n<?) "
                    + "SELECT ?, 'media-' || n, ?, ? + n FROM ids",
                    new Object[]{SavedVideoArchive.LIMIT - 1, OWNER, CREATOR, START + 1});
        }
        assertEquals(1, CreatorArchive.sync(app, OWNER,
                (uid, sec, cursor) -> page(0, 0, post("82", START + 20_000)), this::save));
        assertNull(CreatorArchive.receipt(app, OWNER, "81"));
        assertEquals(0, CreatorArchive.sync(app, OWNER, old, this::save));
        assertFalse(new File(app.getCacheDir(), "81.mp4").exists());
    }

    @Test public void skipsRestrictedUnavailableForeignAndMalformedPostsBeforeTheWriter() throws Exception {
        watch();
        JSONObject forbidden = post("22", START + 1);
        forbidden.getJSONObject("video_control").put("allow_download", false);
        JSONObject other = post("23", START + 2);
        other.getJSONObject("author").put("uid", "999");
        JSONObject limited = post("24", START + 3);
        limited.getJSONObject("status").put("private_status", 2);
        JSONObject hidden = post("25", START + 4);
        hidden.getJSONObject("author").put("secret", true);
        JSONObject unknown = post("26", START + 5);
        unknown.remove("video_control");
        JSONObject deleted = post("27", START + 6);
        deleted.getJSONObject("status").put("is_delete", true);
        JSONObject photo = post("31", START + 10);
        photo.remove("video");
        photo.put("image_post_info", new JSONObject().put("images", new JSONArray().put(new JSONObject())));
        String body = page(0, 0, forbidden, other, limited, hidden, unknown, deleted,
                post("28", START + 7).put("is_sub_only_video", true),
                post("29", START + 8).put("is_paid_content", true),
                post("30", START + 9).put("story_metadata", new JSONObject()), photo);
        assertEquals(1, CreatorArchive.sync(app, OWNER, (u, s, c) -> body, this::save));
        assertEquals(List.of("31"), written);
        assertEquals("https://www.tiktok.com/@otter/photo/31", CreatorArchive.receipt(app, OWNER, "31"));
    }

    @Test public void aSwitchOrUnwatchCancelsTheOldSelectionAndNoOtherAccountPollsIt() throws Exception {
        Settings.WATCH_CREATORS.save(false);
        assertFalse(CreatorArchive.change(app, OWNER, CREATOR, "sec", true, START));
        Settings.WATCH_CREATORS.save(true);
        watch();
        AtomicInteger requests = new AtomicInteger();
        CreatorArchive.Pages switchAccount = (uid, secure, cursor) -> {
            requests.incrementAndGet();
            SignedInUser.idForTests = "303";
            return page(0, 0, post("41", START + 2));
        };
        assertEquals(0, CreatorArchive.sync(app, OWNER, switchAccount, this::save));
        assertEquals(0, CreatorArchive.sync(app, "303", switchAccount, this::save));
        assertFalse(CreatorArchive.change(app, OWNER, CREATOR, "sec", false, START));
        SignedInUser.idForTests = OWNER;
        assertTrue(CreatorArchive.change(app, OWNER, CREATOR, "sec", false, START));
        assertEquals(0, CreatorArchive.sync(app, OWNER, switchAccount, this::save));
        assertEquals(1, requests.get());
        assertTrue(written.isEmpty());
    }

    @Test public void aTransferStopsBeforePublicationOnAccountSwitchAndLeavesOtherJobsAlone() throws Exception {
        watch();
        AtomicInteger entered = new AtomicInteger();
        MediaBudget.runWithJobDeadline(() -> {
            int saved = CreatorArchive.sync(app, OWNER, (u, s, c) -> page(0, 0, post("61", START + 1)),
                    (context, row, folder) -> {
                        entered.incrementAndGet();
                        SignedInUser.idForTests = "303";
                        MediaBudget.check(null);
                        return save(context, row, folder);
                    });
            assertEquals(0, saved);
            try {
                MediaBudget.check(null);
            } catch (java.io.IOException failure) {
                fail("archive guard left on the worker");
            }
        });
        assertEquals(1, entered.get());
        assertTrue(written.isEmpty());
    }

    @Test public void reEnablingAfterTheDisabledTickRestartsOneTimerForTheExistingWatch() {
        watch();
        Utils.setActivity(null);
        var main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        CreatorArchive.start();
        Settings.WATCH_CREATORS.save(false);
        main.idleFor(java.time.Duration.ofSeconds(11));
        Settings.WATCH_CREATORS.save(true);
        main.idle();
        assertEquals(10_000L, main.getNextScheduledTaskTime().toMillis() - android.os.SystemClock.uptimeMillis());
        // Without focus it must schedule a foreground check instead of a transfer.
        main.idleFor(java.time.Duration.ofSeconds(10));
        assertEquals(60_000L, main.getNextScheduledTaskTime().toMillis() - android.os.SystemClock.uptimeMillis());
        assertTrue(CreatorArchive.watches(app, OWNER).contains(CREATOR));
    }

    /** Both accounts' watches share the one file TikTok's launch-crash cleanup keeps, and stay apart in it. */
    @Test public void eachAccountSeesOnlyItsOwnWatches() {
        watch();
        String other = OWNER + "1";
        assertTrue(CreatorArchive.watches(app, other).all().isEmpty());
        assertFalse(CreatorArchive.watches(app, other).contains(CREATOR));
        assertEquals(java.util.Set.of(CREATOR), CreatorArchive.watches(app, OWNER).all().keySet());
        assertTrue(app.getSharedPreferences(CreatorArchive.WATCHES_NAME, Context.MODE_PRIVATE)
                .contains(OWNER + "." + CREATOR));

        assertTrue(CreatorArchive.change(app, OWNER, CREATOR, "sec", false, START));
        assertTrue(CreatorArchive.watches(app, OWNER).all().isEmpty());
    }

    @Test public void anInitiallyOffArchiveRestartsWithoutAnotherWatchTapAndCancelsTheOldWait() {
        watch();
        Utils.setActivity(null);
        Settings.WATCH_CREATORS.save(false);
        CreatorArchive.start();
        Settings.WATCH_CREATORS.save(true);
        var main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
        main.idleFor(java.time.Duration.ofSeconds(15));
        Settings.WATCH_CREATORS.save(false);
        Settings.WATCH_CREATORS.save(true);
        main.idle();
        assertEquals(10_000L, main.getNextScheduledTaskTime().toMillis() - android.os.SystemClock.uptimeMillis());
        main.idleFor(java.time.Duration.ofSeconds(10));
        assertEquals(60_000L, main.getNextScheduledTaskTime().toMillis() - android.os.SystemClock.uptimeMillis());
    }

    @Test public void failedWritesKeepTheirRetryWindowWhileTheNextPassReachesOlderPages() throws Exception {
        watch();
        List<Integer> requested = new ArrayList<>();
        CreatorArchive.Pages pages = (u, s, c) -> {
            int index = Integer.parseInt(c);
            requested.add(index);
            if (index == 0) {
                // Two failures older than the one-day overlap, followed by a newer post.
                return page(1, 1, post("301", START + 2), post("302", START + 5), post("303", START + 400_000));
            }
            return page(index < 6 ? 1 : 0, index + 1, post("4" + index, START + 50_000 - index));
        };
        CreatorArchive.Writer failing = (context, row, folder) -> {
            if ("301".equals(row.getString("aweme_id"))) throw new java.io.IOException("expired");
            if ("302".equals(row.getString("aweme_id"))) return null;
            return save(context, row, folder);
        };
        assertEquals(5, CreatorArchive.sync(app, OWNER, pages, failing));
        assertEquals(List.of(0, 1, 2, 3, 4), requested);
        assertTrue(new File(app.getCacheDir(), "303.mp4").delete());
        requested.clear();
        assertEquals(2, CreatorArchive.sync(app, OWNER, pages, failing));
        assertEquals(List.of(5, 6), requested);
        requested.clear();
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, failing));
        assertEquals(List.of(0, 1, 2, 3, 4), requested);
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, failing));
        assertEquals(2, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertEquals(List.of("303", "41", "42", "43", "44", "45", "46", "301", "302"), written);
        assertFalse(new File(app.getCacheDir(), "303.mp4").exists());
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, this::save));
    }

    @Test public void stoppingAWatchOnTheContinuationPageDoesNotResurrectItsCursor() {
        watch();
        CreatorArchive.Pages pages = (u, s, c) -> {
            int index = Integer.parseInt(c);
            if (index == 5) assertTrue(CreatorArchive.change(app, OWNER, CREATOR, "sec", false, START));
            return page(1, index + 1, post("5" + index, START + 10 - index));
        };
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, (context, row, folder) -> null));
        assertEquals(0, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertEquals(0, CreatorArchive.sync(app, OWNER, (u, s, c) -> {
            throw new AssertionError("stopped watch was added back");
        }, this::save));
        assertTrue(written.isEmpty());
    }

    @Test public void anUnavailablePostDoesNotBlockOthersAndFailedSavesCanRetry() throws Exception {
        watch();
        CreatorArchive.Pages pages = (u, s, c) -> page(0, 0, post("71", START + 1), post("72", START + 2));
        assertEquals(1, CreatorArchive.sync(app, OWNER, pages, (context, row, folder) -> {
            if ("71".equals(row.getString("aweme_id"))) throw new java.io.IOException("expired");
            return save(context, row, folder);
        }));
        assertEquals(1, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertEquals(List.of("72", "71"), written);
    }

    @Test public void theSwitchAndWifiControlAreCheckedAgainBeforeAnyPageRequest() {
        watch();
        CreatorArchive.Pages forbidden = (uid, secure, cursor) -> { throw new AssertionError("should not fetch"); };
        Settings.WATCH_CREATORS.save(false);
        assertEquals(0, CreatorArchive.sync(app, OWNER, forbidden, this::save));
        Settings.WATCH_CREATORS.save(true);
        Settings.DOWNLOAD_UNMETERED_ONLY.save(true);
        SaveNetwork.unmeteredForTests = false;
        try {
            assertEquals(0, CreatorArchive.sync(app, OWNER, forbidden, this::save));
        } finally {
            SaveNetwork.unmeteredForTests = null;
            Settings.DOWNLOAD_UNMETERED_ONLY.resetToDefault();
        }
    }

    @Test public void aFailedPageCanRetryWithoutRestoringADeletedSaveOrDuplicatingAPreviousPage() throws Exception {
        watch();
        File prior = new File(app.getCacheDir(), "previous.mp4");
        Files.write(prior.toPath(), new byte[]{2});
        SavedVideoArchive.remember(app, "51", new MediaFileWriter.Saved(prior.getName(), null, prior),
                SavedVideoArchive.generation());
        assertTrue(prior.delete());
        AtomicInteger tries = new AtomicInteger();
        CreatorArchive.Pages pages = (uid, secure, cursor) -> {
            if ("0".equals(cursor)) return page(1, 4, post("51", START + 4), post("52", START + 3));
            if (tries.getAndIncrement() == 0) throw new java.io.IOException("offline");
            return page(0, 0, post("53", START + 2));
        };
        assertEquals(1, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertEquals(1, CreatorArchive.sync(app, OWNER, pages, this::save));
        assertEquals(List.of("52", "53"), written);
    }
}
