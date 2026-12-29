/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.View;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.tiktok.SettingsContextRule;

/**
 * TikTok's default profile picture back as your photo (#815): the Change photo sheet's row hands
 * the picture to TikTok's own crop for the sheet it was built in, and the settings button saves
 * it to Pictures/Hushfeed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 29)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DefaultProfilePhotoTest {
    /** Read off TikTok's raw/icon_color_default_avatar_square: the gray behind, the silhouette. */
    private static final int TIKTOK_GRAY = 0xFFD0D1D3;
    private static final int TIKTOK_SILHOUETTE = 0xFFF3F3F4;

    @Rule public final TemporaryFolder files = new TemporaryFolder();
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private Context app;
    private File cache;

    @Before public void setUp() throws Exception {
        cache = files.newFolder("cache");
        app = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public File getCacheDir() {
                return cache;
            }

            @Override public Context getApplicationContext() {
                return this;
            }
        };
        RecordingRetentionTest.Provider.reset(files.newFolder("provider"), app.getPackageName());
        Robolectric.setupContentProvider(RecordingRetentionTest.Provider.class, "media");
    }

    @After public void tearDown() {
        DefaultProfilePhoto.rememberHelper(null);
        RecordingRetentionTest.Provider.reset(null, null);
    }

    @Test public void theRowHandsTikToksCropTheDefaultPictureForItsOwnSheet() {
        Object helper = new Object();
        Object laterSheet = new Object();
        List<Object[]> opened = new ArrayList<>();
        DefaultProfilePhoto.Crop stock = DefaultProfilePhoto.crop;
        DefaultProfilePhoto.crop = (sheetHelper, picture, code) -> opened.add(new Object[]{sheetHelper, picture, code});
        try {
            DefaultProfilePhoto.rememberHelper(helper);
            View.OnClickListener tap = DefaultProfilePhoto.rowTap();
            DefaultProfilePhoto.rememberHelper(laterSheet);
            tap.onClick(new View(app));
        } finally {
            DefaultProfilePhoto.crop = stock;
        }

        assertEquals("one crop opened", 1, opened.size());
        assertSame("the helper of the sheet the row was built in", helper, opened.get(0)[0]);
        assertEquals("the gallery pick's request code, as the patch fills it in",
                DefaultProfilePhoto.pickRequestCode(), opened.get(0)[2]);
        Uri picture = (Uri) opened.get(0)[1];
        assertEquals("a file TikTok's crop opens the way it opens a camera shot", "file", picture.getScheme());
        File file = new File(picture.getPath());
        assertTrue("written to TikTok's own cache: " + file, file.getPath().startsWith(cache.getPath()));
        assertDefaultPicture(BitmapFactory.decodeFile(file.getPath()));
    }

    @Test public void theSettingsButtonSavesTheDefaultPictureToPicturesHushfeed() throws Exception {
        String name = DefaultProfilePhoto.saveToGalleryNow(app);

        assertEquals("one picture saved", 1, RecordingRetentionTest.Provider.rows.size());
        RecordingRetentionTest.Provider.Row row = RecordingRetentionTest.Provider.rows.values().iterator().next();
        assertEquals("tiktok-default-profile-photo.png", row.name);
        assertEquals(row.name, name);
        assertEquals("image/png", row.mime);
        assertTrue(row.folder, row.folder.startsWith("Pictures/Hushfeed"));
        assertEquals("published, not left pending", 0, row.pending);
        assertDefaultPicture(BitmapFactory.decodeFile(row.file.getPath()));
        File[] left = cache.listFiles((folder, file) -> file.startsWith("default-photo"));
        assertNotNull(left);
        assertEquals("the copy it saved from is gone", 0, left.length);
    }

    private static void assertDefaultPicture(Bitmap picture) {
        assertNotNull("a PNG Android can open", picture);
        assertEquals(720, picture.getWidth());
        assertEquals(720, picture.getHeight());
        assertEquals("gray in the corner", TIKTOK_GRAY, picture.getPixel(20, 20));
        assertEquals("the head", TIKTOK_SILHOUETTE, picture.getPixel(360, 325));
        assertEquals("the shoulders", TIKTOK_SILHOUETTE, picture.getPixel(360, 700));
        assertEquals("gray between the head and a shoulder", TIKTOK_GRAY, picture.getPixel(150, 400));
    }
}
