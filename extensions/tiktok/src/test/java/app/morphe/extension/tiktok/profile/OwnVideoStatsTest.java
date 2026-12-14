/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;

import org.json.JSONArray;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keep stats of your videos (#690): each account's notes outlive the process, a video's speed and
 * last day come from its notes, the best times of day rank the three-hour stretches by early
 * speed, and the file stays bounded.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "en")
public class OwnVideoStatsTest {
    private static final String ME = "100";
    private static final long HOUR = 3_600_000L;
    /** 2023-11-14T22:13:20Z. */
    private static final long POSTED = 1_700_000_000_000L;
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Before public void setUp() {
        OwnVideoStats.fileForTests = new File(folder.getRoot(), OwnVideoStats.FILE_NAME);
        OwnVideoStats.resetForTests();
    }

    @After public void tearDown() {
        Settings.OWN_VIDEO_STATS.resetToDefault();
        OwnVideoStats.fileForTests = null;
        OwnVideoStats.resetForTests();
    }

    private static OwnVideoStats.Sample at(long time, long views) {
        return new OwnVideoStats.Sample(time, views, views / 10, 3, 4, 5);
    }

    private static List<String> ids(List<OwnVideoStats.Video> videos) {
        List<String> out = new ArrayList<>();
        for (OwnVideoStats.Video video : videos) out.add(video.id);
        return out;
    }

    @Test public void theSwitchStartsOff() {
        assertFalse(OwnVideoStats.on());
        Settings.OWN_VIDEO_STATS.save(true);
        assertTrue(OwnVideoStats.on());
    }

    @Test public void notesAreKeptPerAccountNewestPostFirstAndOutliveTheProcess() {
        OwnVideoStats.note(ME, "old", POSTED, "first", at(POSTED + HOUR, 10));
        OwnVideoStats.note(ME, "new", POSTED + 48 * HOUR, "second", at(POSTED + 50 * HOUR, 20));
        OwnVideoStats.note(ME, "old", POSTED, "first", at(POSTED + 30 * HOUR, 90));
        OwnVideoStats.note("200", "theirs", POSTED, "", at(POSTED + HOUR, 5));
        OwnVideoStats.flush();
        OwnVideoStats.resetForTests();

        List<OwnVideoStats.Video> mine = OwnVideoStats.videos(ME);
        assertEquals(List.of("new", "old"), ids(mine));
        OwnVideoStats.Video old = mine.get(1);
        assertEquals(POSTED, old.posted);
        assertEquals("first", old.caption);
        assertEquals(2, old.samples.size());
        assertEquals(90, old.latest().views);
        assertEquals(9, old.latest().likes);
        assertEquals(5, old.latest().saves);
        assertEquals(List.of("theirs"), ids(OwnVideoStats.videos("200")));
    }

    @Test public void aVideosSpeedAndLastDayComeFromItsNotes() {
        OwnVideoStats.Video video = new OwnVideoStats.Video("v", 0, "", List.of(at(10 * HOUR, 2_000),
                at(30 * HOUR, 5_000), at(40 * HOUR, 6_000)));
        assertEquals("no post time, no speed", -1, video.viewsPerHour(), 0);
        assertEquals(-1, video.earlyViewsPerHour(), 0);

        video = new OwnVideoStats.Video("v", HOUR, "", List.of(at(11 * HOUR, 2_000), at(31 * HOUR, 5_000),
                at(41 * HOUR, 6_000)));
        assertEquals(150, video.viewsPerHour(), 0.0001);
        assertEquals(150, video.earlyViewsPerHour(), 0.0001);
        assertEquals("from the note 30 hours earlier; the one 10 hours earlier is too recent", 4_000,
                video.viewsLastDay());

        OwnVideoStats.Video young = new OwnVideoStats.Video("v", HOUR, "", List.of(at(HOUR + HOUR / 2, 80)));
        assertEquals(-1, young.viewsLastDay());
        assertEquals("half an hour old counts as an hour", 80, young.viewsPerHour(), 0.0001);
        assertEquals("before six hours it's too early to judge", -1, young.earlyViewsPerHour(), 0);

        OwnVideoStats.Video late = new OwnVideoStats.Video("v", HOUR, "", List.of(at(100 * HOUR, 9_000)));
        assertEquals("only noted after its first three days", -1, late.earlyViewsPerHour(), 0);
    }

    @Test public void theBestTimesRankEachThreeHourStretchByEarlySpeed() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        long evening = 1_700_074_800_000L; // 2023-11-15T19:00:00Z
        long morning = 1_700_035_200_000L; // 2023-11-15T08:00:00Z
        List<OwnVideoStats.Video> videos = List.of(
                new OwnVideoStats.Video("a", evening, "", List.of(at(evening + 12 * HOUR, 1_200))),
                new OwnVideoStats.Video("b", evening + HOUR, "", List.of(at(evening + 11 * HOUR, 3_000))),
                new OwnVideoStats.Video("c", morning, "", List.of(at(morning + 6 * HOUR, 600))),
                new OwnVideoStats.Video("d", morning, "", List.of(at(morning + 2 * HOUR, 99_000))),
                new OwnVideoStats.Video("e", 0, "", List.of(at(morning, 99_000))));

        List<OwnVideoStats.Window> windows = OwnVideoStats.bestWindows(videos, utc);
        assertEquals(2, windows.size());
        assertEquals(18, windows.get(0).startHour);
        assertEquals("(100 + 300) / 2", 200, windows.get(0).viewsPerHour, 0.0001);
        assertEquals(2, windows.get(0).videos);
        assertEquals(6, windows.get(1).startHour);
        assertEquals(100, windows.get(1).viewsPerHour, 0.0001);

        List<OwnVideoStats.Window> eastern = OwnVideoStats.bestWindows(videos,
                TimeZone.getTimeZone("America/New_York"));
        assertEquals("19:00 and 20:00 UTC are 2 and 3 PM in New York in November, 8:00 is 3 AM", 3, eastern.size());
        assertEquals(15, eastern.get(0).startHour);
        assertEquals(300, eastern.get(0).viewsPerHour, 0.0001);
        assertEquals(Set.of(3, 12), Set.of(eastern.get(1).startHour, eastern.get(2).startHour));
        assertTrue(OwnVideoStats.bestWindows(List.of(), utc).isEmpty());
    }

    @Test public void thinningKeepsTheFirstNoteAndTheNewestHalf() throws Exception {
        JSONArray few = new JSONArray();
        for (int index = 0; index < OwnVideoStats.SAMPLE_LIMIT; index++) few.put(index);
        assertSame(few, OwnVideoStats.thin(few));

        JSONArray many = new JSONArray();
        int length = OwnVideoStats.SAMPLE_LIMIT + 1;
        for (int index = 0; index < length; index++) many.put(index);
        JSONArray kept = OwnVideoStats.thin(many);
        assertTrue("kept " + kept.length(), kept.length() <= OwnVideoStats.SAMPLE_LIMIT);
        Set<Integer> left = new HashSet<>();
        for (int index = 0; index < kept.length(); index++) left.add(kept.getInt(index));
        assertTrue(left.contains(0));
        for (int index = length - length / 2; index < length; index++) {
            assertTrue("note " + index + " is in the newest half", left.contains(index));
        }
        for (int index = 1; index < kept.length(); index++) {
            assertTrue("still oldest first", kept.getInt(index) > kept.getInt(index - 1));
        }
    }

    @Test public void theNewestPostsStayWhenThereAreTooMany() {
        for (int index = 0; index <= OwnVideoStats.VIDEO_LIMIT; index++) {
            OwnVideoStats.note(ME, "v" + index, POSTED + index * HOUR, "", at(POSTED + (index + 1) * HOUR, index));
        }
        OwnVideoStats.flush();
        List<String> kept = ids(OwnVideoStats.videos(ME));
        assertEquals(OwnVideoStats.VIDEO_LIMIT, kept.size());
        assertEquals("v" + OwnVideoStats.VIDEO_LIMIT, kept.get(0));
        assertTrue("the oldest post went", !kept.contains("v0"));
    }

    @Test public void aPostIsNotedOnceInTwentyMinutesAndABrokenOneIsSkipped() {
        Post post = new Post("7", 1_700_000_000L, 1_234);
        OwnVideoStats.seen(ME, post);
        post.stats.views = 2_000;
        OwnVideoStats.seen(ME, post);
        List<OwnVideoStats.Video> videos = OwnVideoStats.videos(ME);
        assertEquals(1, videos.size());
        assertEquals("TikTok's create time is in seconds", POSTED, videos.get(0).posted);
        assertEquals(1, videos.get(0).samples.size());
        assertEquals(1_234, videos.get(0).latest().views);
        assertEquals("a caption", videos.get(0).caption);

        Post broken = new Post("8", 1_700_000_000L, 1) {
            @Override public AwemeStatistics getStatistics() {
                throw new IllegalStateException("not loaded");
            }
        };
        OwnVideoStats.seen(ME, broken);
        Post bare = new Post("9", 1_700_000_000L, 1);
        bare.stats = null;
        OwnVideoStats.seen(ME, bare);
        assertEquals(List.of("7"), ids(OwnVideoStats.videos(ME)));
    }

    @Test public void theCsvHasOneRowPerNoteInUtcWithTheVideosLink() {
        OwnVideoStats.note(ME, "7", POSTED, "Hi, \"there\"", new OwnVideoStats.Sample(POSTED + HOUR, 10, 2, 3, 4, 5));
        OwnVideoStats.note(ME, "7", POSTED, "Hi, \"there\"",
                new OwnVideoStats.Sample(POSTED + 30 * HOUR + 360_000, 50, 6, 7, 8, 9));
        OwnVideoStats.note(ME, "8", 0, "=sum(1)", new OwnVideoStats.Sample(POSTED, 1, 0, 0, 0, 0));
        String bom = String.valueOf((char) 0xFEFF);
        String header = "video_id,video_url,posted,caption,noted,hours_since_posted,views,likes,comments,shares,saves\r\n";

        assertEquals(bom + header
                        + "7,https://www.tiktok.com/@me/video/7,2023-11-14T22:13:20Z,\"Hi, \"\"there\"\"\",2023-11-14T23:13:20Z,1.0,10,2,3,4,5\r\n"
                        + "7,https://www.tiktok.com/@me/video/7,2023-11-14T22:13:20Z,\"Hi, \"\"there\"\"\",2023-11-16T04:19:20Z,30.1,50,6,7,8,9\r\n"
                        + "8,https://www.tiktok.com/@me/video/8,,'=sum(1),2023-11-14T22:13:20Z,,1,0,0,0,0\r\n",
                OwnVideoStats.csv(ME, "me"));
        assertTrue(OwnVideoStats.csv(ME, null).contains("\r\n7,,2023-11-14T22:13:20Z,"));
    }

    @Test public void clearTakesOneAccountsNotesAndUndoPutsThemBack() {
        OwnVideoStats.note(ME, "7", POSTED, "", at(POSTED + HOUR, 10));
        OwnVideoStats.note("200", "8", POSTED, "", at(POSTED + HOUR, 10));
        String taken = OwnVideoStats.clear(ME);
        assertNotNull(taken);
        assertTrue(OwnVideoStats.videos(ME).isEmpty());
        OwnVideoStats.resetForTests();
        assertTrue("the clear was saved", OwnVideoStats.videos(ME).isEmpty());
        assertEquals(List.of("8"), ids(OwnVideoStats.videos("200")));
        assertNull("nothing left to clear", OwnVideoStats.clear(ME));

        OwnVideoStats.restore(ME, taken);
        OwnVideoStats.resetForTests();
        assertEquals(List.of("7"), ids(OwnVideoStats.videos(ME)));

        Post post = new Post("7", 1_700_000_000L, 1);
        OwnVideoStats.seen(ME, post);
        OwnVideoStats.clear(ME);
        OwnVideoStats.seen(ME, post);
        assertEquals("a clear lets the next load note the video again", 1, OwnVideoStats.videos(ME).size());
    }

    @Test public void anUnreadableFileStartsOver() throws Exception {
        Files.write(OwnVideoStats.fileForTests.toPath(), "{not json".getBytes(StandardCharsets.UTF_8));
        assertTrue(OwnVideoStats.videos(ME).isEmpty());
        OwnVideoStats.note(ME, "7", POSTED, "", at(POSTED + HOUR, 10));
        OwnVideoStats.flush();
        OwnVideoStats.resetForTests();
        assertEquals(List.of("7"), ids(OwnVideoStats.videos(ME)));
    }

    /** One of your posts as TikTok's model hands it over. */
    static class Post extends Aweme {
        final String aid;
        final long createTime;
        Stats stats = new Stats();

        Post(String aid, long createTime, long views) {
            this.aid = aid;
            this.createTime = createTime;
            stats.views = views;
        }

        @Override public String getAid() { return aid; }
        @Override public AwemeStatistics getStatistics() { return stats; }
        @Override public long getCreateTime() { return createTime; }
        @Override public String getDesc() { return "a caption"; }
    }

    static final class Stats extends AwemeStatistics {
        long views;

        @Override public long getPlayCount() { return views; }
        @Override public long getDiggCount() { return 1; }
        @Override public long getCommentCount() { return 2; }
        @Override public long getCollectCount() { return 3; }
        @Override public long getShareCount() { return 4; }
    }
}
