/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.*;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import com.ss.android.ugc.aweme.services.watermark.IWaterMarkService;
import com.ss.android.ugc.aweme.services.watermark.WaterMarkBuilder;
import com.ss.android.ugc.aweme.share.ShareDependService;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Which saves need TikTok's watermark drawn on the phone, and how its own step is asked to (#873). */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
public class TikTokStampTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private String viewer;

    public static final class Address {
        private final String url, hash;
        Address(String url) { this(url, null); }
        Address(String url, String hash) { this.url = url; this.hash = hash; }
        public List<String> getUrlList() { return url == null ? List.of() : List.of(url); }
        public String getFileHash() { return hash; }
    }

    public static final class Video {
        public Address downloadAddr, downloadNoWatermarkAddr, playAddr;
        public String miscDownloadAddrs;
        public Address getDownloadNoWatermarkAddr() { return downloadNoWatermarkAddr; }
        public Address getPlayAddr() { return playAddr; }
        public String getMiscDownloadAddrs() { return miscDownloadAddrs; }
    }

    public static final class Download {
        public int transcode;
        /** Hooked in TikTok for Remove watermark, so nothing may take its word. */
        public int getTranscode() { return 1; }
    }

    public static final class Permissions {
        public final Download downloadGeneral = new Download();
    }

    public static final class Label {
        public int getAIGCLabelType() { return 2; }
    }

    public static final class Post {
        public Object author = new ShareDependService.User("alice");
        public final Permissions awemeACLShareInfo = new Permissions();
        public Label label;
        public Label getAigcInfo() { return label; }
        Post mode(int transcode) { awemeACLShareInfo.downloadGeneral.transcode = transcode; return this; }
    }

    public static final class Uid {
        public String getUid() { return "77"; }
    }

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        viewer = SignedInUser.idForTests;
        SignedInUser.idForTests = "";
    }

    @After public void tearDown() {
        TikTokStamp.servicesForTests = null;
        SignedInUser.idForTests = viewer;
    }

    private static Video video() {
        Video video = new Video();
        video.downloadAddr = new Address("https://v16.example.com/video/tos/stamped/?a=1");
        video.downloadNoWatermarkAddr = new Address("https://v16.example.com/video/tos/clean/?a=1");
        return video;
    }

    /** 0 and 3 are the server's own marked file. 1 and 2 have none, whatever address comes with them. */
    @Test public void tikToksAnswerSaysWhoDrawsTheMark() {
        assertFalse(TikTokStamp.needed(new Post().mode(0), video(), true));
        assertFalse(TikTokStamp.needed(new Post().mode(3), video(), true));
        assertTrue(TikTokStamp.needed(new Post().mode(1), video(), true));
        assertTrue(TikTokStamp.needed(new Post().mode(2), video(), true));
        assertTrue(TikTokStamp.tikTokDraws(new Post().mode(2)));
        assertFalse("TikTok saves the clean file for 1", TikTokStamp.tikTokDraws(new Post().mode(1)));
    }

    /** With no marked file, or the clean one listed as it, the mark is drawn. With no clean one, it can't be. */
    @Test public void aServerCopyThatIsNoMarkedFileCountsAsMissing() {
        Video video = video();
        video.downloadAddr = null;
        assertTrue(TikTokStamp.needed(new Post(), video, true));
        video.downloadAddr = new Address("https://v19.example.com/video/tos/clean/?a=2");
        assertTrue("the same file on another host", TikTokStamp.needed(new Post(), video, true));
        video.downloadAddr = new Address("https://v16.example.com/video/tos/stamped/", "abc");
        video.playAddr = new Address("https://v16.example.com/video/tos/play/", "abc");
        assertTrue("the same file by its hash", TikTokStamp.needed(new Post(), video, true));
        video.playAddr = new Address("https://v16.example.com/video/tos/play/", "def");
        assertFalse(TikTokStamp.needed(new Post(), video, true));
        // The two routes of TikTok's API share a path and name the file in the query.
        video.downloadAddr = new Address("https://api.example.com/aweme/v1/play/?video_id=1&watermark=1");
        video.playAddr = new Address("https://api.example.com/aweme/v1/play/?video_id=1");
        assertFalse(TikTokStamp.needed(new Post(), video, true));

        Video bare = new Video();
        bare.downloadAddr = new Address("https://v16.example.com/video/tos/stamped/");
        assertFalse("nothing clean to draw into", TikTokStamp.needed(new Post().mode(2), bare, true));
    }

    /** TikTok lets people save their own videos clean. Only the button that asks for the mark changes that. */
    @Test public void yourOwnCleanVideosStayCleanUnlessTheMarkIsAskedFor() {
        Post own = new Post().mode(1);
        own.author = new Uid();
        SignedInUser.idForTests = "77";
        assertFalse(TikTokStamp.needed(own, video(), false));
        assertTrue(TikTokStamp.needed(own, video(), true));
        assertTrue("TikTok would draw this one itself", TikTokStamp.needed(own.mode(2), video(), false));
        SignedInUser.idForTests = "78";
        assertTrue(TikTokStamp.needed(own.mode(1), video(), false));
    }

    /** The scene TikTok's own save asks for comes before the plain download address. */
    @Test public void theMarkedCopyIsTheOneTikToksOwnSaveTakes() {
        Video video = video();
        video.miscDownloadAddrs = "{\"suffix_scene\":{\"uri\":\"u\",\"url_list\":[\"https://v16.example.com/suffix/\"]},"
                + "\"other\":{\"url_list\":[\"https://v16.example.com/other/\"]}}";
        assertEquals(List.of("https://v16.example.com/suffix/"), VideoDownloads.urls(VideoDownloads.stampedAddress(video)));
        for (String scenes : new String[]{null, "", "{}", "not json", "[]", "{\"suffix_scene\":{\"url_list\":[]}}", "{\"suffix_scene\":3}"}) {
            video.miscDownloadAddrs = scenes;
            assertSame(scenes, video.downloadAddr, VideoDownloads.stampedAddress(video));
        }
    }

    private final List<String> calls = new ArrayList<>();
    private WaterMarkBuilder built;

    private void service(java.util.function.Consumer<WaterMarkBuilder> work) {
        TikTokStamp.servicesForTests = type -> type == IWaterMarkService.class ? new IWaterMarkService() {
            @Override public void prepareDataForI18n(WaterMarkBuilder builder) { calls.add("prepare"); }
            @Override public void waterMark(WaterMarkBuilder builder) { calls.add("draw"); built = builder; work.accept(builder); }
            @Override public void cancelWaterMark() { calls.add("cancel"); }
        } : new ShareDependService() {
            @Override public Wrapped LJJIJIL(User user) { return new Wrapped(user); }
            @Override public String LJJIJI(User user) { return user.name; }
        };
    }

    private static void write(String path) {
        try { Files.write(new File(path).toPath(), new byte[]{1}); }
        catch (IOException failed) { throw new AssertionError(failed); }
    }

    /** Everything TikTok's own save fills in, on the file it was given, with the row told how far it is. */
    @Test public void itsOwnStepGetsTheFileTheCreatorAndTheAiLabel() throws Exception {
        File source = folder.newFile("in.mp4"), output = folder.newFile("out.mp4");
        Files.write(source.toPath(), new byte[]{9});
        SaveProgress progress = SaveProgress.begin(1, false);
        List<String> shown = new ArrayList<>();
        service(builder -> {
            builder.listener.onStart();
            builder.listener.onProgress(40);
            shown.add(progress.progressText());
            write(builder.outPath);
            builder.listener.onSuccess(builder.outPath);
        });
        Post post = new Post();
        post.label = new Label();
        Video video = video();
        TikTokStamp.draw(post, video, source, output, progress);
        assertEquals(List.of("prepare", "draw"), calls);
        assertSame(post.author, ((ShareDependService.Wrapped) built.creator).user);
        assertSame(video, built.video);
        assertTrue(built.interMark && built.richEnd && built.inputResolution);
        assertEquals(-1, built.saveType);
        assertEquals(2, built.aigcLabelType);
        assertEquals(source.getAbsolutePath(), built.inputPath);
        assertEquals(output.getAbsolutePath(), built.outPath);
        assertEquals(List.of("Adding TikTok's watermark: 40%"), shown);
        assertNotEquals("the row moves on after the mark", shown.get(0), progress.progressText());
    }

    @Test public void aStepThatFailsOrWritesNothingIsAFailureAndCancelStopsIt() throws Exception {
        File source = folder.newFile("in.mp4"), output = folder.newFile("out.mp4");
        service(builder -> builder.listener.onError(0));
        assertThrows(IOException.class, () -> TikTokStamp.draw(new Post(), video(), source, output, null));
        service(builder -> builder.listener.onSuccess(builder.outPath));
        assertThrows("an empty file", IOException.class, () -> TikTokStamp.draw(new Post(), video(), source, output, null));
        TikTokStamp.servicesForTests = type -> null;
        assertThrows(IOException.class, () -> TikTokStamp.draw(new Post(), video(), source, output, null));

        calls.clear();
        SaveProgress progress = SaveProgress.begin(1, false);
        service(builder -> progress.cancel());
        MediaBudget.StopException stop = assertThrows(MediaBudget.StopException.class,
                () -> TikTokStamp.draw(new Post(), video(), source, output, progress));
        assertEquals(MediaBudget.StopException.Reason.CANCELLED, stop.reason);
        assertEquals("TikTok's encoder is told to stop", List.of("prepare", "draw", "cancel"), calls);
    }
}
