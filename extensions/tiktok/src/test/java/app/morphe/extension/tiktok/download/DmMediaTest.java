/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.Manifest;
import android.os.Environment;
import android.os.Looper;
import android.view.View;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
public class DmMediaTest {
    @Rule public final SettingsContextRule context = new SettingsContextRule();

    @After public void restore() {
        Settings.DM_MEDIA_SAVE.resetToDefault();
        StickerGallerySaver.dmMenuRows = StickerGallerySaver.NATIVE_DM_MENU_ROWS;
        SignedInUser.idForTests = null;
    }

    public static class Attachment {
        public String mediaType = "IMG", displayType = "play", msgUuid = "42";
        public String localPath = new File(RuntimeEnvironment.getApplication().getCacheDir(), "photo.jpg").getPath();
    }
    public static class Message {
        final Attachment media = new Attachment();
        boolean disappearing, unavailable, exhausted, recalled, deleted;
        public boolean isSuccessStatus() { return true; }
        public boolean isDeleted() { return deleted; }
        public boolean isRecalled() { return recalled; }
        public boolean isDisappearingMessage() { return disappearing; }
        public boolean isDisappearingMessageUnavailable() { return unavailable; }
        public boolean isDisappearingMessageViewLimitReached() { return exhausted; }
        public String getUuid() { return "42"; }
        public List<Attachment> getAttachments() { return Collections.singletonList(media); }
    }

    private static int rows(Object message) {
        SignedInUser.idForTests = "a";
        StickerGallerySaver.dmMenuRows = new StickerGallerySaver.DmMenuRows() {
            @Override public int icon() { return 1; }
            @Override public Object row(String title, int icon, View.OnClickListener action) { return action; }
            @Override public void dismiss(Object menu) { fail("opening the menu must not start a save"); }
        };
        List<Object> rows = new ArrayList<>();
        DmMedia.addRow(rows, message, new Object());
        return rows.size();
    }

    @Test public void exposesAnOptInSaveOnlyForSupportedMessageAttachments() {
        Message message = new Message();
        assertEquals(0, rows(message));
        Settings.DM_MEDIA_SAVE.save(true);
        for (String type : new String[]{"IMG", "VIDEO", "AUDIO"}) {
            message.media.mediaType = type;
            assertEquals(type, 1, rows(message));
        }
        message.media.mediaType = "FILE";
        assertEquals(0, rows(message));
        message.media.mediaType = "IMG";
        message.media.msgUuid = "other";
        assertEquals(0, rows(message));
    }

    @Test public void privacyChecksFailClosed() {
        Settings.DM_MEDIA_SAVE.save(true);
        Message message = new Message();
        message.disappearing = true;
        assertEquals(0, rows(message));
        message.disappearing = false;
        message.unavailable = true;
        assertEquals(0, rows(message));
        message.unavailable = false;
        message.exhausted = true;
        assertEquals(0, rows(message));
        message.exhausted = false;
        message.deleted = true;
        assertEquals(0, rows(message));
        message.deleted = false;
        message.recalled = true;
        assertEquals(0, rows(message));
        assertEquals(0, rows(new Object()));
    }

    @Test public void tappingTheRowWritesTheCachedPhotoAndRechecksPrivacyBeforeASecondTap() throws Exception {
        var app = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        Settings.DM_MEDIA_SAVE.save(true);
        SignedInUser.idForTests = "a";
        String oldPath = Settings.DOWNLOAD_PHOTO_PATH.get();
        String path = "DCIM/DmMediaTest";
        Settings.DOWNLOAD_PHOTO_PATH.save(path);
        File directory = new File(Environment.getExternalStorageDirectory(), path);
        File photo = File.createTempFile("dm-photo", ".jpg", app.getCacheDir());
        File other = File.createTempFile("dm-private", ".jpg", app.getFilesDir());
        byte[] bytes = Arrays.copyOf(new byte[]{-1, -40, -1, -31}, 32);
        try {
            Files.write(photo.toPath(), bytes);
            Files.write(other.toPath(), bytes);
            assertNull(DmMedia.local(app, other.getPath()));
            Message message = new Message();
            message.media.localPath = photo.getPath();
            StickerGallerySaver.dmMenuRows = new StickerGallerySaver.DmMenuRows() {
                @Override public int icon() { return 1; }
                @Override public Object row(String title, int icon, View.OnClickListener action) { return action; }
                @Override public void dismiss(Object menu) {}
            };
            List<Object> menu = new ArrayList<>();
            DmMedia.addRow(menu, message, new Object());
            View.OnClickListener click = (View.OnClickListener) menu.get(0);
            click.onClick(new View(app));
            awaitJobs();
            File[] saved = directory.listFiles();
            assertNotNull(saved);
            assertEquals(1, saved.length);
            assertTrue(saved[0].getName().endsWith(".jpg"));
            assertArrayEquals(bytes, Files.readAllBytes(saved[0].toPath()));
            assertTrue(photo.isFile());
            // At publication the original attachment no longer belongs to this message.
            // A second full photo is still eligible. It cannot authorize saving the first.
            Message rebound = new Message() {
                int reads;
                final Attachment next = new Attachment();
                @Override public List<Attachment> getAttachments() {
                    if (++reads == 4) {
                        next.localPath = media.localPath;
                        media.msgUuid = "different";
                    }
                    return Arrays.asList(media, next);
                }
            };
            rebound.media.localPath = photo.getPath();
            menu.clear();
            DmMedia.addRow(menu, rebound, new Object());
            ((View.OnClickListener) menu.get(0)).onClick(new View(app));
            awaitJobs();
            assertEquals("a different attachment authorized the old file", 1, directory.list().length);
            message.disappearing = true;
            click.onClick(new View(app));
            awaitJobs();
            assertEquals(1, directory.list().length);
        } finally {
            Settings.DOWNLOAD_PHOTO_PATH.save(oldPath);
            Files.deleteIfExists(photo.toPath());
            Files.deleteIfExists(other.toPath());
            File[] saved = directory.listFiles();
            if (saved != null) for (File file : saved) Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(directory.toPath());
        }
    }

    private static void awaitJobs() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!MediaJobScheduler.idle()) {
            assertTrue("the save did not finish", System.nanoTime() < deadline);
            Thread.sleep(10);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void encryptedOrMismatchedDataIsNeverPublished() {
        byte[] mp4 = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'};
        assertEquals("video/mp4", DmMedia.mime("VIDEO", mp4));
        assertEquals("image/jpeg", DmMedia.mime("IMG", Arrays.copyOf(new byte[]{-1, -40, -1, -31}, 16)));
        assertEquals("audio/ogg", DmMedia.mime("AUDIO", Arrays.copyOf(new byte[]{'O', 'g', 'g', 'S'}, 16)));
        assertNull(DmMedia.mime("IMG", mp4));
        assertNull(DmMedia.mime("VIDEO", new byte[16]));
        assertNull(DmMedia.mime("AUDIO", new byte[0]));
    }
}
