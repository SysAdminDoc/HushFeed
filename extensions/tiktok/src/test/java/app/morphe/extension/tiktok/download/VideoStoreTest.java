/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.view.WindowManager;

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
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.net.ssl.HttpsURLConnection;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "en")
public class VideoStoreTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    @Rule public final TemporaryFolder files = new TemporaryFolder();
    private Context app;
    private SecretKey key;
    private VideoStore store;
    private File video;
    private byte[] bytes;
    private static final String FOLDER = "https://example.invalid/dav/video/";
    private static final String NAME = "A private title.mp4";

    @Before public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        SignedInUser.idForTests = "81";
        key = KeyGenerator.getInstance("AES").generateKey();
        store = new VideoStore(app, () -> key);
        video = files.newFile("download.tmp");
        bytes = new byte[1024 * 1024 + 37];
        new Random(22).nextBytes(bytes);
        Files.write(video.toPath(), bytes);
    }

    @After public void clean() {
        SignedInUser.idForTests = null;
    }

    @Test public void anotherAccountDoesNotInheritOrReplaceTheDestination() throws Exception {
        store.configure(SignedInUser.id(), FOLDER, "example", "local-only");
        String first = store.destination();
        SignedInUser.idForTests = "82";
        assertTrue(store.destination().isEmpty());
        store.configure(SignedInUser.id(), FOLDER + "second/", "second", "local-only");
        String second = store.destination();
        store.disconnect("81");
        SignedInUser.idForTests = "81";
        assertEquals(first, store.destination());
        store.disconnect(SignedInUser.id());
        SignedInUser.idForTests = "82";
        assertEquals(second, store.destination());
    }

    @Test public void aFormLeftOpenAcrossAccountsDoesNotStartTheSave() throws Exception {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            var row = new VideoStoragePreference(controller.get(), false);
            assertFalse(row.isPersistent());
            assertTrue(row.getOnPreferenceClickListener().onPreferenceClick(row));
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());
            assertTrue((dialog.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
            SignedInUser.idForTests = "82";
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertTrue("a different account started a settings change", row.isEnabled());
            assertTrue(store.destination().isEmpty());
        }
    }

    @Test public void theDestinationFormCannotConfigureTheNextAccount() throws Exception {
        String owner = SignedInUser.id();
        SignedInUser.idForTests = "82";
        try {
            store.configure(owner, FOLDER, "example", "local-only");
            org.junit.Assert.fail("the new account received the previous account's destination");
        } catch (IOException expected) {
            assertTrue(store.destination().isEmpty());
        }
    }

    @Test public void aNormalSaveHasNoCopiesAndOnlyASuccessfulPublicationStartsAnUpload() throws Exception {
        assertFalse(store.locked());
        assertTrue(store.destination().isEmpty());
        List<String> events = new ArrayList<>();
        VideoStore.Gallery gallery = (source, name) -> {
            assertEquals(video, source);
            assertEquals(NAME, name);
            events.add("gallery");
            return new MediaFileWriter.Saved(name, null);
        };
        VideoStore.Upload upload = (source, token) -> events.add("upload");
        store.save(video, NAME, gallery, upload);
        assertEquals(List.of("gallery"), events);
        store.configure(SignedInUser.id(), FOLDER, "example", "local-only");
        store.save(video, NAME, gallery, upload);
        assertEquals(List.of("gallery", "gallery", "upload"), events);
        try {
            store.save(video, NAME, (file, name) -> { throw new IOException(); }, upload);
            fail("failed gallery save accepted");
        } catch (IOException expected) {
            assertEquals(3, events.size());
        }
    }

    @Test public void theCredentialDialogIsPrivateAndCancellingDoesNotOptIn() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            var row = new VideoStoragePreference(controller.get(), false);
            assertFalse(row.isPersistent());
            assertTrue(row.getOnPreferenceClickListener().onPreferenceClick(row));
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());
            assertTrue((dialog.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            assertTrue(store.destination().isEmpty());
        }
    }

    @Test public void aVaultSaveNeverReachesTheGalleryOrWebDavAndRequiresUnlockForEachCopy() throws Exception {
        store.configure(SignedInUser.id(), FOLDER, "example", "local-only");
        store.lock(true);
        MediaFileWriter.Saved saved = store.save(video, NAME,
                (file, name) -> { throw new AssertionError("published"); },
                (file, token) -> fail("sent"));
        assertTrue(saved.uri == null && saved.file == null);
        assertEquals(1, store.entries().length);
        File entry = store.entries()[0];
        assertTrue(entry.getCanonicalPath().startsWith(app.getNoBackupFilesDir().getCanonicalPath() + File.separator));
        byte[] encrypted = Files.readAllBytes(entry.toPath());
        assertFalse(new String(encrypted, StandardCharsets.ISO_8859_1).contains(NAME));
        assertFalse(java.util.Arrays.equals(bytes, java.util.Arrays.copyOf(encrypted, bytes.length)));
        store.lock(false);
        VideoStore reopened = new VideoStore(app, () -> key);
        List<String> exports = new ArrayList<>();
        VideoStore.Gallery gallery = (file, name) -> {
            assertArrayEquals(bytes, Files.readAllBytes(file.toPath()));
            exports.add(name);
            return new MediaFileWriter.Saved(name, null);
        };
        assertFalse(reopened.export(entry, Activity.RESULT_CANCELED, gallery));
        assertTrue(exports.isEmpty());
        assertTrue(reopened.export(entry, Activity.RESULT_OK, gallery));
        assertFalse(reopened.export(entry, Activity.RESULT_CANCELED, gallery));
        assertEquals(List.of(NAME), exports);
        assertArrayEquals(encrypted, Files.readAllBytes(entry.toPath()));
    }

    @Test public void tamperingOrLosingTheKeyNeverPublishesOrDeletesTheLockedFile() throws Exception {
        store.lock(true);
        VideoStore.Gallery refused = (file, name) -> { throw new AssertionError("published"); };
        store.save(video, NAME, refused, (file, token) -> fail("sent"));
        File entry = store.entries()[0];
        byte[] encrypted = Files.readAllBytes(entry.toPath());
        encrypted[encrypted.length - 1] ^= 1;
        Files.write(entry.toPath(), encrypted);
        try {
            store.export(entry, Activity.RESULT_OK, refused);
            fail("accepted changed ciphertext");
        } catch (IOException expected) {
            assertTrue(entry.isFile());
        }
        VideoStore unavailable = new VideoStore(app, () -> { throw new GeneralSecurityException(); });
        try {
            unavailable.save(video, NAME, refused, (file, token) -> fail("sent"));
            fail("fell through");
        } catch (IOException expected) {
            assertEquals(1, store.entries().length);
            assertArrayEquals(encrypted, Files.readAllBytes(entry.toPath()));
        }
    }

    @Test public void invalidTargetsAreRejectedWithoutChangingTheStoredDestination() throws Exception {
        store.configure(SignedInUser.id(), FOLDER, "example", "local-only");
        String token = store.destination();
        assertFalse(token.isEmpty());
        assertFalse(token.contains("local-only"));
        assertFalse(token.contains("example"));
        for (String bad : List.of("http://example.invalid", "https://u:p@example.invalid/x",
                "https://example.invalid/a?token=x", "https://example.invalid/#x", "https:///nohost", "file:///a")) {
            try {
                store.configure(SignedInUser.id(), bad, "example", "local-only");
                fail(bad);
            } catch (IOException expected) {
                assertEquals(token, store.destination());
            }
        }
    }

    @Test public void transientFailureRetriesTheSamePutFromByteZeroOnlyForTheOriginalUserAndTarget() throws Exception {
        store.configure(SignedInUser.id(), FOLDER, "example", "local-only");
        String token = store.destination();
        List<Request> requests = new ArrayList<>();
        try (FileInputStream input = new FileInputStream(video)) {
            assertTrue(store.transfer(token, input, url -> {
                Request request = new Request(url, requests.isEmpty() ? 503 : 201);
                requests.add(request);
                return request;
            }));
            assertEquals(2, requests.size());
            assertEquals(requests.get(0).getURL().toString(), requests.get(1).getURL().toString());
            for (Request request : requests) {
                assertTrue(request.getURL().toString().startsWith(FOLDER));
                assertFalse(request.getInstanceFollowRedirects());
                assertEquals("PUT", request.getRequestMethod());
                assertEquals("*", request.getRequestProperty("If-None-Match"));
                assertNotNull(request.getRequestProperty("Authorization"));
                assertArrayEquals(bytes, request.sent.toByteArray());
                assertTrue(request.closed);
            }
            WebDav.Connection never = url -> { throw new AssertionError("wrong destination"); };
            SignedInUser.idForTests = "82";
            assertFalse(store.transfer(token, input, never));
            SignedInUser.idForTests = "81";
            store.configure(SignedInUser.id(), FOLDER + "new/", "other", "different");
            assertFalse(store.transfer(token, input, never));
            store.disconnect(SignedInUser.id());
            assertTrue(store.destination().isEmpty());
        }
    }

    @Test public void redirectsAndAuthenticationFailuresStayAtTheOriginalServerAndRetriesAreBounded() throws Exception {
        store.configure(SignedInUser.id(), FOLDER, "example", "local-only");
        for (int status : new int[]{307, 401, 403, 412, 503}) {
            int[] calls = {0};
            try (FileInputStream input = new FileInputStream(video)) {
                assertFalse(store.transfer(store.destination(), input, url -> {
                    assertTrue(++calls[0] <= 3);
                    return new Request(url, status);
                }));
            }
            assertEquals(status == 503 ? 3 : 1, calls[0]);
        }
        assertArrayEquals(bytes, Files.readAllBytes(video.toPath()));
    }

    @Test public void switchingAccountsDuringTheFirstResponseCancelsTheRetry() throws Exception {
        store.configure(SignedInUser.id(), FOLDER, "example", "local-only");
        List<Request> requests = new ArrayList<>();
        try (FileInputStream input = new FileInputStream(video)) {
            assertFalse(store.transfer(store.destination(), input, url -> {
                Request request = new Request(url, 503) {
                    @Override public int getResponseCode() {
                        SignedInUser.idForTests = "82";
                        return super.getResponseCode();
                    }
                };
                requests.add(request);
                return request;
            }));
        }
        assertEquals(1, requests.size());
        assertTrue(requests.get(0).closed);
    }

    private static class Request extends HttpsURLConnection {
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        final int status;
        boolean closed;

        Request(URL url, int status) {
            super(url);
            this.status = status;
        }

        @Override public int getResponseCode() { return status; }
        @Override public String getHeaderField(String field) { return "0"; }
        @Override public OutputStream getOutputStream() { return sent; }
        @Override public void disconnect() { closed = true; }
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() { }
        @Override public String getCipherSuite() { return ""; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
    }
}
