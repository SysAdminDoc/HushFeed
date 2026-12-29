/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.*;

import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Environment;
import android.os.Looper;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import com.ss.android.ugc.aweme.base.model.UrlModel;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.PhotoModeImageInfo;
import com.ss.mediakit.medialoader.AVMDLDataLoader;
import java.io.File;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

/**
 * Saving a video the phone already holds (#647). TikTok's player keeps each video it plays, and
 * Offline videos keeps the ones it downloads, whole, under the url key of the file they came from.
 * A save copies the file it chose from there instead of fetching it, and with no connection it
 * saves the largest whole copy of any of the video's files. A part copy is never saved. TikTok's
 * own Download asks for a connection first, so with none the save takes the tap over when the
 * phone has the video, and the menus' connection question is answered no for exactly that case.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SaveFromPhoneTest {
    private static final String TALL_URL = "https://v16.tiktokcdn.com/video/tall";
    private static final String SHORT_URL = "https://v16.tiktokcdn.com/video/short";
    private static final String TALL_KEY = "v0f044gc0000tall_h264_1080p_2400000";
    private static final String SHORT_KEY = "v0f044gc0000short_h264_540p_800000";
    private static final String PLAY_KEY = "v0f044gc0000play_h264_720p_1200000";
    private static final String FAILED = "Couldn't save. Try again, or choose Automatic.";

    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    private final Set<String> ownIds = new HashSet<>();
    private final List<File> published = new ArrayList<>();
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, byte[]> served = Collections.synchronizedMap(new LinkedHashMap<>());
    private File storage;
    private Set<String> before;
    private String previousQuality;
    private boolean previousMute, previousDetails, previousTags, previousBurn, previousCheck,
            previousProgress, previousFallback, previousAdvanced;

    @Before public void setUp() throws Exception {
        drainPool();
        AVMDLDataLoader.reset();
        previousQuality = Settings.DOWNLOAD_VIDEO_QUALITY.savedValue();
        previousMute = Settings.DOWNLOAD_WITHOUT_SOUND.savedValue();
        previousDetails = Settings.DOWNLOAD_DETAILS.savedValue();
        previousTags = Settings.DOWNLOAD_TAGS.savedValue();
        previousBurn = Settings.DOWNLOAD_BURN_CAPTION.savedValue();
        previousCheck = Settings.CHECK_SAVED_VIDEOS.savedValue();
        previousProgress = Settings.DOWNLOAD_PROGRESS.savedValue();
        previousFallback = Settings.DOWNLOAD_WATERMARK_FALLBACK.savedValue();
        previousAdvanced = SettingsStatus.advancedDownloadsEnabled;
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
                .grantPermissions(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        Settings.DOWNLOAD_VIDEO_QUALITY.save("highest");
        Settings.DOWNLOAD_WITHOUT_SOUND.save(false);
        Settings.DOWNLOAD_DETAILS.save(false);
        Settings.DOWNLOAD_TAGS.save(false);
        Settings.DOWNLOAD_BURN_CAPTION.save(false);
        Settings.CHECK_SAVED_VIDEOS.save(false);
        Settings.DOWNLOAD_PROGRESS.save(false);
        Settings.DOWNLOAD_WATERMARK_FALLBACK.save(false);
        SettingsStatus.advancedDownloadsEnabled = false;
        online();
        storage = Environment.getExternalStorageDirectory();
        before = listed(storage);
        ShadowToast.reset();
    }

    @After public void tearDown() throws Exception {
        try {
            drainPool();
        } finally {
            RemoteMedia.transportForTests = null;
            AVMDLDataLoader.reset();
            for (File file : published) file.delete();
            videoIds().removeAll(ownIds);
            Settings.DOWNLOAD_VIDEO_QUALITY.save(previousQuality);
            Settings.DOWNLOAD_WITHOUT_SOUND.save(previousMute);
            Settings.DOWNLOAD_DETAILS.save(previousDetails);
            Settings.DOWNLOAD_TAGS.save(previousTags);
            Settings.DOWNLOAD_BURN_CAPTION.save(previousBurn);
            Settings.CHECK_SAVED_VIDEOS.save(previousCheck);
            Settings.DOWNLOAD_PROGRESS.save(previousProgress);
            Settings.DOWNLOAD_WATERMARK_FALLBACK.save(previousFallback);
            SettingsStatus.advancedDownloadsEnabled = previousAdvanced;
        }
    }

    @Test public void aFileThePlayerHoldsWholeIsCopiedNotFetched() throws Exception {
        byte[] held = Mp4Fixture.playable();
        served.put(TALL_URL, Mp4Fixture.playable());
        AVMDLDataLoader.HELD.put(TALL_KEY, held);
        Post post = post("held-1");

        assertTrue(VideoDownloads.start(post, RuntimeEnvironment.getApplication()));
        settle();

        assertEquals("nothing was fetched", List.of(), asked);
        assertEquals(List.of(TALL_KEY), AVMDLDataLoader.COPIED);
        List<File> added = added();
        assertEquals("one file reaches the gallery: " + added, 1, added.size());
        assertArrayEquals(held, Files.readAllBytes(added.get(0).toPath()));
        assertFalse(VideoDownloads.saving(post.getAid()));
    }

    @Test public void aPartCopyIsFetchedInstead() throws Exception {
        byte[] movie = Mp4Fixture.playable();
        served.put(TALL_URL, movie);
        AVMDLDataLoader.HELD.put(TALL_KEY, Arrays.copyOf(movie, movie.length / 2));
        AVMDLDataLoader.LENGTHS.put(TALL_KEY, (long) movie.length);
        Post post = post("part-1");

        assertTrue(VideoDownloads.start(post, RuntimeEnvironment.getApplication()));
        settle();

        assertEquals("the part copy is never copied out", List.of(), AVMDLDataLoader.COPIED);
        assertEquals(List.of(TALL_URL), asked);
        List<File> added = added();
        assertEquals(1, added.size());
        assertArrayEquals(movie, Files.readAllBytes(added.get(0).toPath()));
    }

    @Test public void aHeldFileThatWontPlayIsFetchedInstead() throws Exception {
        byte[] movie = Mp4Fixture.playable();
        served.put(TALL_URL, movie);
        AVMDLDataLoader.HELD.put(TALL_KEY, Mp4Fixture.movie(Mp4Fixture.track("vide", "encv", 3)));
        Post post = post("locked-1");

        assertTrue(VideoDownloads.start(post, RuntimeEnvironment.getApplication()));
        settle();

        assertEquals(List.of(TALL_URL), asked);
        List<File> added = added();
        assertEquals(1, added.size());
        assertArrayEquals(movie, Files.readAllBytes(added.get(0).toPath()));
    }

    /**
     * A copy from the player is saved at once, so it says so once, with the saved notice, and not
     * "Saving video to" as well (#732). One that turns out not to play is fetched, and says where
     * it's going before the fetch.
     */
    @Test public void aCopyFromThePlayerSaysItOnce() throws Exception {
        AVMDLDataLoader.HELD.put(TALL_KEY, Mp4Fixture.playable());
        assertTrue(VideoDownloads.start(post("told-1"), RuntimeEnvironment.getApplication()));
        settle();
        assertEquals(List.of(TALL_KEY), AVMDLDataLoader.COPIED);
        assertTrue(ShadowToast.showedToast("Video saved"));
        assertEquals("one popup for one save", 1, ShadowToast.shownToastCount());

        ShadowToast.reset();
        served.put(TALL_URL, Mp4Fixture.playable());
        AVMDLDataLoader.HELD.put(TALL_KEY, Mp4Fixture.movie(Mp4Fixture.track("vide", "encv", 3)));
        assertTrue(VideoDownloads.start(post("told-2"), RuntimeEnvironment.getApplication()));
        settle();
        assertEquals(List.of(TALL_URL), asked);
        assertTrue(ShadowToast.showedToast("Video saved"));
        assertEquals("a fetched save says where it's going, then that it's saved",
                2, ShadowToast.shownToastCount());
        assertEquals("Video saved", ShadowToast.getTextOfLatestToast());
        added();
    }

    @Test public void withNoConnectionTheLargestWholeCopyOnThePhoneIsSaved() throws Exception {
        offline();
        byte[] small = Mp4Fixture.playable();
        byte[] larger = Mp4Fixture.movie(Mp4Fixture.track("vide", "avc1", 9), Mp4Fixture.track("soun", "mp4a", 9));
        assertTrue(larger.length > small.length);
        AVMDLDataLoader.HELD.put(SHORT_KEY, small);
        AVMDLDataLoader.HELD.put(PLAY_KEY, larger);
        // The chosen file is held only in part, so it can't be the one saved.
        AVMDLDataLoader.HELD.put(TALL_KEY, Arrays.copyOf(larger, 40));
        AVMDLDataLoader.LENGTHS.put(TALL_KEY, 4000L);
        Post post = post("offline-1");

        assertTrue(VideoDownloads.start(post, RuntimeEnvironment.getApplication()));
        settle();

        assertEquals("the chosen file was tried first", List.of(TALL_URL), asked);
        assertEquals(List.of(PLAY_KEY), AVMDLDataLoader.COPIED);
        List<File> added = added();
        assertEquals(1, added.size());
        assertArrayEquals(larger, Files.readAllBytes(added.get(0).toPath()));
    }

    @Test public void withNoConnectionAndNothingWholeOnThePhoneTheSaveFails() throws Exception {
        offline();
        AVMDLDataLoader.HELD.put(TALL_KEY, new byte[40]);
        AVMDLDataLoader.LENGTHS.put(TALL_KEY, 4000L);
        Post post = post("offline-2");

        assertTrue(VideoDownloads.start(post, RuntimeEnvironment.getApplication()));
        settle();

        assertEquals(List.of(), AVMDLDataLoader.COPIED);
        assertEquals(List.of(), added());
        assertEquals(FAILED, ShadowToast.getTextOfLatestToast());
        assertNoTemporaryLeft("selected-video-");
        assertFalse(VideoDownloads.saving(post.getAid()));
    }

    @Test public void tikToksOwnSaveIsTakenOverOnlyWithNoConnectionAndTheVideoOnThePhone() throws Exception {
        // Automatic with nothing else asked for and nothing taller than TikTok's own file listed:
        // TikTok's own Download, while it can run.
        Settings.DOWNLOAD_VIDEO_QUALITY.save("auto");
        AVMDLDataLoader.HELD.put(PLAY_KEY, Mp4Fixture.playable());
        Post post = shortPost("own-1");
        assertFalse("online, TikTok saves it", VideoDownloads.start(post, RuntimeEnvironment.getApplication()));

        offline();
        AVMDLDataLoader.HELD.clear();
        Post bare = shortPost("own-2");
        assertFalse("offline with nothing held, TikTok's save says so itself",
                VideoDownloads.start(bare, RuntimeEnvironment.getApplication()));

        byte[] held = Mp4Fixture.playable();
        AVMDLDataLoader.HELD.put(PLAY_KEY, held);
        Post kept = shortPost("own-3");
        assertTrue("offline with the video held, the save is this one",
                VideoDownloads.start(kept, RuntimeEnvironment.getApplication()));
        settle();
        List<File> added = added();
        assertEquals(1, added.size());
        assertArrayEquals(held, Files.readAllBytes(added.get(0).toPath()));
    }

    @Test public void theMenusAskForAConnectionExceptForADownloadThePhoneCanMake() {
        AVMDLDataLoader.HELD.put(PLAY_KEY, Mp4Fixture.playable());
        Action save = new Action("save", menuPost(false));
        assertFalse("TikTok's no stays no", PlayerCache.needsNetwork(0, save));
        assertTrue("with a connection nothing changes", PlayerCache.needsNetwork(1, save));

        offline();
        assertFalse("Download of a held video goes ahead", PlayerCache.needsNetwork(1, save));
        assertTrue("other actions still need the connection",
                PlayerCache.needsNetwork(1, new Action("copy_link", menuPost(false))));
        assertTrue("a photo post's photos aren't held", PlayerCache.needsNetwork(1, new Action("save", menuPost(true))));
        assertTrue("an action holding no video", PlayerCache.needsNetwork(1, new Action("save", null)));
        AVMDLDataLoader.HELD.clear();
        assertTrue("nothing held, TikTok says so", PlayerCache.needsNetwork(1, save));
    }

    @Test public void theDownloadCheckCountsAHeldVideoAsOnline() {
        AVMDLDataLoader.HELD.put(PLAY_KEY, Mp4Fixture.playable());
        Aweme held = menuPost(false);
        assertTrue("online stays online", PlayerCache.connectedOrOnPhone(1, held));

        offline();
        assertTrue("offline, a held video goes ahead", PlayerCache.connectedOrOnPhone(0, held));
        assertFalse("a photo post's photos aren't held", PlayerCache.connectedOrOnPhone(0, menuPost(true)));
        assertFalse("no video", PlayerCache.connectedOrOnPhone(0, null));
        AVMDLDataLoader.HELD.clear();
        assertFalse("nothing held, TikTok says so", PlayerCache.connectedOrOnPhone(0, held));
    }

    /** A video post with a tall and a short file listed, the tall one chosen, and a play address. */
    private Post post(String id) {
        Video video = video();
        video.bitRate.add(0, new Gear("normal_1080_0", 2400, new Keyed(TALL_URL, TALL_KEY)));
        return own(new Post(id, video));
    }

    /** A video post whose tallest file isn't past TikTok's own, so Automatic leaves it to TikTok. */
    private Post shortPost(String id) {
        return own(new Post(id, video()));
    }

    private Post own(Post post) {
        ownIds.add(post.getAid());
        return post;
    }

    private static Video video() {
        Video video = new Video();
        video.bitRate.add(new Gear("normal_540_0", 800, new Keyed(SHORT_URL, SHORT_KEY)));
        video.playAddr = new Keyed("https://v16.tiktokcdn.com/video/play", PLAY_KEY);
        return video;
    }

    /** The video a menu was opened on, as TikTok's own type. */
    private static MenuPost menuPost(boolean photos) {
        MenuPost post = new MenuPost(video());
        if (photos) post.photoModeImageInfo = new PhotoModeImageInfo();
        return post;
    }

    public static final class Keyed extends UrlModel {
        private final String url, key;
        Keyed(String url, String key) { this.url = url; this.key = key; }
        @Override public List<String> getUrlList() { return List.of(url); }
        @Override public String getUrlKey() { return key; }
        @Override public long getSize() { return 0; }
        @Override public String getUri() { return key; }
    }

    public static final class Gear {
        public final String gearName;
        public final int bitRate;
        public final UrlModel playAddr;
        public int isBytevc1;
        Gear(String name, int rate, UrlModel address) { gearName = name; bitRate = rate; playAddr = address; }
    }

    public static final class Video {
        public final List<Gear> bitRate = new ArrayList<>();
        public UrlModel playAddr, downloadNoWatermarkAddr, downloadAddr;
        public List<Gear> getBitRate() { throw new AssertionError("Must not recurse into playback getter"); }
        public boolean hasDashBitrate() { return false; }
    }

    public static final class Post {
        public final Object photoModeImageInfo = null;
        public final Video video;
        private final String aid;
        Post(String aid, Video video) { this.aid = aid; this.video = video; }
        public String getAid() { return aid; }
    }

    public static final class MenuPost extends Aweme {
        public final Video video;
        public PhotoModeImageInfo photoModeImageInfo;
        MenuPost(Video video) { this.video = video; }
        @Override public PhotoModeImageInfo getPhotoModeImageInfo() { return photoModeImageInfo; }
        public Video getVideo() { return video; }
    }

    /** One of TikTok's menu actions: its key and the video it was opened on. */
    public static final class Action {
        private final String key;
        private final Aweme aweme;
        Action(String key, Aweme aweme) { this.key = key; this.aweme = aweme; }
        public String key() { return key; }
    }

    private void online() {
        RemoteMedia.transportForTests = MediaTransportFixtures.publicClient(url -> {
            asked.add(url.toString());
            byte[] body = served.get(url.toString());
            return MediaTransportFixtures.response(url, body != null ? 200 : 404, body != null ? body : new byte[0]);
        });
    }

    /** Airplane mode: no active network, and every fetch fails the way a name lookup does with none. */
    private void offline() {
        connectivity().setActiveNetworkInfo(null);
        RemoteMedia.transportForTests = MediaTransportFixtures.publicClient(url -> {
            asked.add(url.toString());
            throw new UnknownHostException(url.getHost());
        });
    }

    private static org.robolectric.shadows.ShadowConnectivityManager connectivity() {
        ConnectivityManager manager = (ConnectivityManager) RuntimeEnvironment.getApplication()
                .getSystemService(Context.CONNECTIVITY_SERVICE);
        return Shadows.shadowOf(manager);
    }

    private void settle() throws Exception {
        drainPool();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private List<File> added() {
        Set<String> now = listed(storage);
        now.removeAll(before);
        List<File> files = new ArrayList<>();
        for (String path : now) files.add(new File(path));
        published.addAll(files);
        before.addAll(now);
        return files;
    }

    private static void assertNoTemporaryLeft(String prefix) throws Exception {
        File[] left = MediaCache.cacheDirectory(RuntimeEnvironment.getApplication())
                .listFiles((dir, name) -> name.startsWith(prefix));
        assertEquals("the download is not left in the cache", 0, left == null ? 0 : left.length);
    }

    private static Set<String> listed(File root) {
        Set<String> paths = new HashSet<>();
        File[] children = root.listFiles();
        if (children == null) return paths;
        for (File child : children) {
            if (child.isDirectory()) paths.addAll(listed(child));
            else paths.add(child.getAbsolutePath());
        }
        return paths;
    }

    private static void drainPool() throws Exception {
        for (int wait = 0; wait < 500; wait++) {
            if (MediaJobScheduler.idle()) return;
            Thread.sleep(10);
        }
        throw new IllegalStateException("The media pool never emptied");
    }

    private static Set<String> videoIds() { return ReflectionHelpers.getStaticField(VideoDownloads.class, "ACTIVE"); }
}
