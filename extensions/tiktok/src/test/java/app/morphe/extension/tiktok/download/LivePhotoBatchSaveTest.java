/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * PR #701 (pbzin): a Live Photo in a photo post picked on a grid, or in a whole profile save,
 * saves its moving part as its own MP4 under the photo's numbered name, the way TikTok's own save
 * of that photo takes the video over the still. One whose moving part has no address stops the
 * post instead of quietly saving the still alone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LivePhotoBatchSaveTest {
    /** A playable MP4 in the shape TikTok serves one, which stands in for the Live Photo's clip. */
    private static final String CLIP = "download/dash-video-only-90.mp4";
    private static final String CLIP_URL = "https://v16.tiktokcdn.com/live-photo/clip";
    private static final String STILL_URL = "https://p16.tiktokcdn.com/live-photo/still";

    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final List<File> published = new ArrayList<>();
    private byte[] clip;

    @Before public void setUp() throws Exception {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
                .grantPermissions(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        Settings.CHECK_SAVED_VIDEOS.save(false);
        clip = resource(CLIP);
        RemoteMedia.transportForTests = MediaTransportFixtures.publicClient(url -> {
            asked.add(url.toString());
            boolean known = url.toString().equals(CLIP_URL);
            return MediaTransportFixtures.response(url, known ? 200 : 404, known ? clip : new byte[0]);
        });
    }

    @After public void tearDown() {
        RemoteMedia.transportForTests = null;
        for (File file : published) file.delete();
        Settings.CHECK_SAVED_VIDEOS.resetToDefault();
    }

    private static AdvancedDownloadsTest.Photo liveWithClip() {
        AdvancedDownloadsTest.VideoData video = new AdvancedDownloadsTest.VideoData(List.of());
        video.downloadNoWatermarkAddr = new AdvancedDownloadsTest.Address(CLIP_URL, 900);
        return new AdvancedDownloadsTest.Photo(STILL_URL).clip(video);
    }

    @Test public void aLivePhotoInAPickedPostSavesAsItsOwnVideo() throws Exception {
        AdvancedDownloadsTest.PhotoPost post = new AdvancedDownloadsTest.PhotoPost("live-batch-1", List.of(liveWithClip()));
        MediaFileWriter.Saved[] last = {null};

        assertEquals(BatchSave.Result.SAVED, BatchSave.saveOne(RuntimeEnvironment.getApplication(), post, last));

        assertEquals("the clip is fetched and the still isn't", List.of(CLIP_URL), asked);
        assertNotNull(last[0]);
        assertNotNull("no file was written", last[0].file);
        published.add(last[0].file);
        assertEquals(DownloadFilenameFormatter.formatOriginalPhotoName(post, 1, "mp4"), last[0].name);
        assertTrue(last[0].file.getName().endsWith(".mp4"));
        assertArrayEquals("the saved video is the clip TikTok served", clip, Files.readAllBytes(last[0].file.toPath()));
    }

    @Test public void aWholeProfileSaveTakesTheClipToo() throws Exception {
        AdvancedDownloadsTest.PhotoPost post = new AdvancedDownloadsTest.PhotoPost("live-batch-2", List.of(liveWithClip()));
        MediaFileWriter.Saved[] last = {null};
        String folder = DownloadFilenameFormatter.destinationPath(post, true);

        BatchSave.saveInto(RuntimeEnvironment.getApplication(), post, last, "highest", folder);

        assertEquals(List.of(CLIP_URL), asked);
        assertNotNull(last[0]);
        published.add(last[0].file);
        assertTrue("the Live Photo didn't land as a video: " + last[0].name, last[0].name.endsWith(".mp4"));
    }

    @Test public void aLivePhotoWithNoVideoAddressStopsThePostInsteadOfSavingItsStill() {
        // live() gives the struct a video model with no address in it.
        AdvancedDownloadsTest.PhotoPost post = new AdvancedDownloadsTest.PhotoPost("live-batch-3", List.of(
                new AdvancedDownloadsTest.Photo(STILL_URL).live(), new AdvancedDownloadsTest.Photo(STILL_URL + "/2")));

        IOException stopped = assertThrows(IOException.class,
                () -> BatchSave.saveOne(RuntimeEnvironment.getApplication(), post, new MediaFileWriter.Saved[]{null}));

        assertEquals("Live Photo 1 has no downloadable video address", stopped.getMessage());
        assertTrue("something was fetched: " + asked, asked.isEmpty());
    }

    @Test public void eachItemSaysWhetherItMoves() {
        AdvancedDownloadsTest.PhotoPost post = new AdvancedDownloadsTest.PhotoPost("live-batch-4", List.of(
                new AdvancedDownloadsTest.Photo(STILL_URL), new AdvancedDownloadsTest.Photo(STILL_URL + "/2").live()));
        assertFalse(OriginalPhotos.hasLivePhotoVideo(post, 0));
        assertTrue(OriginalPhotos.hasLivePhotoVideo(post, 1));
        assertFalse("past the end", OriginalPhotos.hasLivePhotoVideo(post, 2));
        assertFalse("before the start", OriginalPhotos.hasLivePhotoVideo(post, -1));
        assertFalse("not a photo post", OriginalPhotos.hasLivePhotoVideo(new Object(), 0));
        assertTrue("anyChosenIsLive still reads the same items", OriginalPhotos.anyChosenIsLive(post, null));
        assertFalse(OriginalPhotos.anyChosenIsLive(post, java.util.Set.of(0)));
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream input = LivePhotoBatchSaveTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(name, input);
            return input.readAllBytes();
        }
    }
}
