/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import javax.crypto.SecretKey;
import javax.net.ssl.HttpsURLConnection;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** Opt-in destinations for finished MP4s. The vault and an ordinary gallery publication are exclusive. */
public final class VideoStore {
    public static final String PREFS_NAME = "hushfeed_video_storage";
    interface Keys { SecretKey get() throws GeneralSecurityException, IOException; }
    interface Gallery { MediaFileWriter.Saved publish(File file, String name) throws IOException; }
    interface Upload { void send(File source, String token); }

    private static final String DAV = "webdav";
    private static final String VAULT = "vault";
    private final Context app;
    private final SharedPreferences preferences;
    private final Keys keys;

    VideoStore(Context context, Keys keys) {
        app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        // Separate from settings imports, exports and presets. Only ciphertext and the vault switch.
        preferences = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.keys = keys;
    }

    static VideoStore on(Context context) {
        return new VideoStore(context, VideoVault::deviceKey);
    }

    static boolean privateSave(Context context) {
        return context != null && SettingsStatus.advancedDownloadsEnabled && on(context).locked();
    }

    static boolean handlesVideo(Context context) {
        if (context == null || !SettingsStatus.advancedDownloadsEnabled) return false;
        Selection pending = MediaJobScheduler.videoDestination();
        if (pending != null && pending.vault) return true;
        VideoStore store = on(context);
        return store.locked() || !store.destination().isEmpty();
    }

    static final class Selection {
        final boolean vault;
        final String token;
        final String owner;

        Selection(boolean vault, String token, String owner) {
            this.vault = vault;
            this.token = token;
            this.owner = owner;
        }
    }

    static Selection capture(Context context) {
        if (context == null || !SettingsStatus.advancedDownloadsEnabled) return new Selection(false, "", null);
        VideoStore store = on(context);
        String owner = SignedInUser.id();
        return new Selection(store.locked(), store.destination(owner), owner);
    }

    boolean locked() {
        return preferences.getBoolean(VAULT, false);
    }

    void lock(boolean enabled) throws IOException {
        if (enabled) {
            try {
                keys.get();
            } catch (GeneralSecurityException failure) {
                throw new IOException("Vault unavailable");
            }
        }
        if (!preferences.edit().putBoolean(VAULT, enabled).commit()) throw new IOException("Could not set vault");
    }

    String destination() {
        return destination(SignedInUser.id());
    }

    String destination(String owner) {
        return owner == null ? "" : preferences.getString(DAV + ":" + owner, "");
    }

    void configure(String owner, String folder, String username, String password) throws IOException {
        if (owner == null || !owner.equals(SignedInUser.id())) throw new IOException("Account changed");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(bytes)) {
            data.writeUTF(owner);
            data.writeUTF(WebDav.folder(folder));
            data.writeUTF(WebDav.authorization(username, password));
        }
        try {
            String token = Base64.encodeToString(VideoVault.seal(keys.get(), DAV, bytes.toByteArray()), Base64.NO_WRAP);
            if (!owner.equals(SignedInUser.id()) || !preferences.edit().putString(DAV + ":" + owner, token).commit()) {
                throw new IOException("Could not set WebDAV");
            }
        } catch (GeneralSecurityException failure) {
            throw new IOException("WebDAV credentials unavailable");
        }
    }

    void disconnect(String owner) {
        if (owner != null && owner.equals(SignedInUser.id())) preferences.edit().remove(DAV + ":" + owner).apply();
    }

    private File vault() {
        return new File(app.getNoBackupFilesDir(), "video-vault");
    }

    File[] entries() {
        File[] entries = vault().listFiles(file -> file.isFile() && file.getName().endsWith(".hfv"));
        if (entries == null) return new File[0];
        Arrays.sort(entries, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return entries;
    }

    MediaFileWriter.Saved save(File file, String name, Gallery gallery, Upload upload) throws IOException {
        Selection selection = MediaJobScheduler.videoDestination();
        // A change while waiting may tighten privacy. It must never expose an earlier private
        // save or send an earlier gallery save to a newly configured destination.
        if (locked() || selection != null && selection.vault) {
            try {
                VideoVault.store(vault(), keys.get(), file, name);
            } catch (GeneralSecurityException failure) {
                throw new IOException("Could not encrypt the video");
            }
            SaveRecords.countedWithoutFile();
            return new MediaFileWriter.Saved(name, null, null, true);
        }
        String owner = selection == null ? SignedInUser.id() : selection.owner;
        String token = selection == null ? destination(owner) : selection.token;
        MediaFileWriter.Saved saved = gallery.publish(file, name);
        if (!token.isEmpty() && token.equals(destination()) && !locked()
                && owner != null && owner.equals(SignedInUser.id())) upload.send(file, token);
        return saved;
    }

    /** Called only with the entry held by the fragment that launched Android's credential screen. */
    boolean export(File file, int result, Gallery gallery) throws IOException {
        if (result != Activity.RESULT_OK || file == null || !file.isFile() || !file.getName().endsWith(".hfv")
                || !file.getCanonicalFile().getParentFile().equals(vault().getCanonicalFile())) return false;
        File temp = MediaCache.createTempFile(app, "vault-export-", ".mp4");
        try {
            String name = VideoVault.restore(file, keys.get(), temp);
            gallery.publish(temp, name);
            return true;
        } catch (GeneralSecurityException failure) {
            throw new IOException("Could not open the locked copy");
        } finally {
            if (!MediaCache.delete(temp)) Logger.printInfo(() -> "Could not clear the temporary gallery copy");
        }
    }

    boolean transfer(String token, FileInputStream source, WebDav.Connection connection) throws IOException {
        if (token.isEmpty() || !token.equals(destination()) || locked()) return false;
        try {
            byte[] plain = VideoVault.open(keys.get(), DAV, Base64.decode(token, Base64.NO_WRAP));
            DataInputStream data = new DataInputStream(new ByteArrayInputStream(plain));
            String owner = data.readUTF();
            String folder = data.readUTF();
            String authorization = data.readUTF();
            return WebDav.put(folder, authorization, source, connection, () -> !locked()
                    && !HushfeedPause.isPaused() && token.equals(destination()) && owner.equals(SignedInUser.id()));
        } catch (GeneralSecurityException | IllegalArgumentException failure) {
            throw new IOException("WebDAV credentials unavailable");
        }
    }

    // Keep the already-open private source, never reopen a gallery path that may now hold another
    // file. If a long batch fills the line, its existing background worker takes the next upload.
    private static final ThreadPoolExecutor UPLOADS = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(3), work -> {
                Thread thread = new Thread(work, "Hushfeed-WebDAV");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.CallerRunsPolicy());

    void queue(File file, String token) {
        try {
            FileInputStream source = new FileInputStream(file);
            try {
                UPLOADS.execute(() -> {
                    try (FileInputStream input = source) {
                        if (!transfer(token, input, url -> (HttpsURLConnection) url.openConnection())) failedUpload();
                    } catch (IOException | RuntimeException failure) {
                        failedUpload();
                    }
                });
            } catch (RuntimeException failure) {
                source.close();
                failedUpload();
            }
        } catch (IOException | RuntimeException failure) {
            failedUpload();
        }
    }

    private static void failedUpload() {
        // Neither the server's address nor exception messages containing it belong in diagnostics.
        Logger.printInfo(() -> "WebDAV upload stopped. The gallery copy was kept.");
        Utils.showToastLong(L10n.t("Saved locally. WebDAV failed."));
    }
}
