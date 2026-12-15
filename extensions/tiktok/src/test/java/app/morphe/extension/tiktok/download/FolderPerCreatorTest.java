/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #706: Folder per creator puts each creator's saves in a folder named after them, the way a
 * filename starting with {creator}/ does, without the name losing anything or gaining a second
 * folder when the template has one already.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class FolderPerCreatorTest {
    private static final long POSTED = 1_741_964_966_000L;

    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @After public void tearDown() {
        Settings.SAVE_FOLDER_PER_CREATOR.resetToDefault();
        Settings.DOWNLOAD_VIDEO_FILENAME_TEMPLATE.resetToDefault();
        Settings.DOWNLOAD_PHOTO_FILENAME_TEMPLATE.resetToDefault();
    }

    /** A post as TikTok's Aweme names its creator and id. */
    public static final class Author {
        public String getUniqueId() { return "nightowl"; }
    }

    public static final class Post {
        public Author getAuthor() { return new Author(); }
        public String getAid() { return "7480000000000000001"; }
        public long getCreateTime() { return POSTED / 1000; }
    }

    @Test public void theSwitchStartsOffAndAddsNoFolderThen() {
        assertFalse(Settings.SAVE_FOLDER_PER_CREATOR.get());
        assertFalse(DownloadFilenameFormatter.hasCreatorFolder("{creator}_{date}_{video_id}"));
        String root = DownloadsPatch.getVideoDownloadPath();
        assertEquals(root, DownloadFilenameFormatter.destinationPath(new Post(), false));
    }

    @Test public void withTheSwitchOnEverySaveGoesInTheCreatorsFolder() {
        String videoName = DownloadFilenameFormatter.formatSelectedVideoName(new Post());
        Settings.SAVE_FOLDER_PER_CREATOR.save(true);

        assertTrue(DownloadFilenameFormatter.hasCreatorFolder("{creator}_{date}_{video_id}"));
        assertEquals(DownloadsPatch.getVideoDownloadPath() + "/nightowl",
                DownloadFilenameFormatter.destinationPath(new Post(), false));
        assertEquals(DownloadsPatch.getPhotoDownloadPath() + "/nightowl",
                DownloadFilenameFormatter.destinationPath(new Post(), true));
        assertEquals("the name changed with the folder", videoName,
                DownloadFilenameFormatter.formatSelectedVideoName(new Post()));

        // TikTok's own save is moved into the folder and keeps the name the template gives it.
        DownloadFilenameFormatter.Planned planned = DownloadFilenameFormatter.planTikTokSave(
                "{creator}_{video_id}", "abc123.mp4", "mp4", "nightowl", "7480000000000000001", POSTED, 1);
        assertEquals("nightowl", planned.folder);
        assertEquals("nightowl_7480000000000000001.mp4", planned.name);
        DownloadFilenameFormatter.Planned kept = DownloadFilenameFormatter.planTikTokSave(
                "", "abc123.mp4", "mp4", "nightowl", "7480000000000000001", POSTED, 1);
        assertEquals("nightowl", kept.folder);
        assertEquals("TikTok's own name is kept", "abc123.mp4", kept.name);
    }

    @Test public void aTemplateThatHasTheFolderAlreadyGetsOnlyOne() {
        Settings.DOWNLOAD_VIDEO_FILENAME_TEMPLATE.save("{creator}/{video_id}");
        String before = DownloadFilenameFormatter.destinationPath(new Post(), false);
        String name = DownloadFilenameFormatter.formatSelectedVideoName(new Post());
        Settings.SAVE_FOLDER_PER_CREATOR.save(true);
        assertEquals(DownloadsPatch.getVideoDownloadPath() + "/nightowl", before);
        assertEquals(before, DownloadFilenameFormatter.destinationPath(new Post(), false));
        assertEquals(name, DownloadFilenameFormatter.formatSelectedVideoName(new Post()));
        assertEquals("7480000000000000001.mp4", name);
    }
}
