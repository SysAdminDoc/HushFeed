/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.content.Context;
import android.os.Environment;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/** The standard message menu, using the same native row as the sticker menu. */
public final class DmMedia {
    private DmMedia() {}

    public static void addRow(List<Object> rows, Object message, Object menu) {
        if (rows == null || message == null || menu == null || !Settings.DM_MEDIA_SAVE.get()) return;
        try {
            String id = (String) Reflect.invoke(message, "getUuid");
            if (id == null || id.isEmpty()) return;
            Source selected = attachment(message, id);
            if (selected == null) return;
            String account = SignedInUser.id();
            if (account == null) return;
            StickerGallerySaver.DmMenuRows pieces = StickerGallerySaver.dmMenuRows;
            int icon = pieces.icon();
            if (icon == 0) return;
            Object row = pieces.row(L10n.t("Save media"), icon, clicked -> {
                try {
                    pieces.dismiss(menu);
                } catch (RuntimeException unavailable) {
                    Logger.printInfo(() -> "Chat menu already closed");
                }
                Context app = clicked.getContext().getApplicationContext();
                Source media = current(message, id, account);
                if (!selected.matches(media)) {
                    failed();
                    return;
                }
                MediaJobScheduler.Job job = MediaJobScheduler.submit("chat media", null, 1, !media.urls.isEmpty(),
                        () -> save(app, message, id, account, selected), null);
                String saving = L10n.t("Saving");
                MediaJobScheduler.acknowledge(job, saving, saving);
            });
            if (row != null) rows.add(row);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            Logger.printInfo(() -> "Chat media menu unavailable");
        }
    }

    private static Source current(Object message, String id, String account) {
        if (!Settings.DM_MEDIA_SAVE.get() || !account.equals(SignedInUser.id())) return null;
        return attachment(message, id);
    }

    private static Source attachment(Object message, String id) {
        // Require explicit answers, including for a model whose privacy methods changed.
        if (!id.equals(Reflect.invoke(message, "getUuid"))
                || !Boolean.TRUE.equals(Reflect.invoke(message, "isSuccessStatus"))
                || !Boolean.FALSE.equals(Reflect.invoke(message, "isDeleted"))
                || !Boolean.FALSE.equals(Reflect.invoke(message, "isRecalled"))
                || !Boolean.FALSE.equals(Reflect.invoke(message, "isDisappearingMessage"))
                || !Boolean.FALSE.equals(Reflect.invoke(message, "isDisappearingMessageUnavailable"))
                || !Boolean.FALSE.equals(Reflect.invoke(message, "isDisappearingMessageViewLimitReached"))) return null;
        Object attachments = Reflect.invoke(message, "getAttachments");
        if (!(attachments instanceof List)) return null;
        for (Object media : (List<?>) attachments) {
            Object owner = Reflect.readField(media, "msgUuid");
            if (owner != null && !"".equals(owner) && !id.equals(owner)) continue;
            Object role = Reflect.readField(media, "displayType");
            if (role != null && !"".equals(role) && !"play".equals(role) && !"full".equals(role)) continue;
            Object type = Reflect.readField(media, "mediaType");
            String kind = type instanceof Enum ? ((Enum<?>) type).name() : String.valueOf(type);
            if (!"IMG".equals(kind) && !"VIDEO".equals(kind) && !"AUDIO".equals(kind)) continue;
            Object local = Reflect.readField(media, "localPath");
            if ("AUDIO".equals(kind) && (local == null || "".equals(local))) {
                Object ext = Reflect.invoke(message, "getLocalExt");
                if (ext instanceof Map) local = ((Map<?, ?>) ext).get("im_voice_message_local_file_path");
            }
            Object model = Reflect.readField(media, "mediaUrlStruct");
            List<String> urls = StickerGallerySaver.usableUrlList(Reflect.readField(model, "url_list"));
            if (urls.isEmpty()) {
                Object remote = Reflect.readField(media, "remoteUrl");
                if (remote instanceof String && MediaTransport.hasAllowedShape((String) remote)) {
                    urls = Collections.singletonList((String) remote);
                }
            }
            String path = local instanceof String ? (String) local : "";
            if (!path.isEmpty() || !urls.isEmpty()) return new Source(media, kind, path, urls);
        }
        return null;
    }

    private static final class Source {
        final Object attachment;
        final String kind, path;
        final List<String> urls;

        Source(Object attachment, String kind, String path, List<String> urls) {
            this.attachment = attachment;
            this.kind = kind;
            this.path = path;
            this.urls = new ArrayList<>(urls);
        }

        boolean matches(Source current) {
            return current != null && attachment == current.attachment && kind.equals(current.kind)
                    && path.equals(current.path) && urls.equals(current.urls);
        }
    }

    /** Never read a path outside the host's cache and app-specific media directories. */
    static File local(Context app, String path) throws IOException {
        if (path.isEmpty()) return null;
        File source = new File(path).getCanonicalFile();
        if (!source.isFile() || source.length() < 16) return null;
        for (File root : new File[]{app.getCacheDir(), app.getExternalCacheDir(),
                app.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                app.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                app.getExternalFilesDir(Environment.DIRECTORY_MUSIC)}) {
            if (root != null && source.getPath().startsWith(root.getCanonicalPath() + File.separator)) return source;
        }
        return null;
    }

    private static RemoteMedia.Kind type(String kind) {
        return "IMG".equals(kind) ? RemoteMedia.Kind.IMAGE : RemoteMedia.Kind.valueOf(kind);
    }

    static String mime(String kind, byte[] bytes) {
        if (bytes.length < 12) return null;
        String extension = RemoteMedia.extensionFor(type(kind), bytes);
        if (extension == null) return null;
        switch (kind) {
            case "IMG": return "jpg".equals(extension) ? "image/jpeg" : "image/" + extension;
            case "AUDIO": return OriginalSoundDownloads.mimeFor(extension);
            default: return "video/mp4";
        }
    }

    private static void failed() {
        Utils.showToastShort(L10n.t("Couldn't save this one. Try again."));
    }

    private static void save(Context app, Object message, String id, String account, Source media) {
        File temp = null;
        try {
            if (!media.matches(current(message, id, account))) {
                failed();
                return;
            }
            File file = local(app, media.path);
            if (file == null) {
                if (media.urls.isEmpty()) {
                    failed();
                    return;
                }
                temp = MediaCache.createTempFile(app, "chat-media-", ".tmp");
                RemoteMedia.fetch(media.urls, temp, type(media.kind));
                file = temp;
            }
            MediaBudget.checkTransferLength(file.length());
            byte[] header = new byte[16];
            try (DataInputStream stream = new DataInputStream(new FileInputStream(file))) {
                stream.readFully(header);
            }
            String mime = mime(media.kind, header);
            if (mime == null || !media.matches(current(message, id, account))) {
                failed();
                return;
            }
            String name = "Chat_" + System.currentTimeMillis() + "." + RemoteMedia.extensionFor(type(media.kind), header);
            boolean image = "IMG".equals(media.kind);
            String path = DownloadsPatch.getMediaDownloadPath(!image);
            if ("AUDIO".equals(media.kind)) path = AudioDownloads.audioPath(path);
            MediaFileWriter.Saved saved = MediaFileWriter.publishForResult(app, file, name, mime, path, !image);
            SaveNotice.saved(L10n.t("Saved"), saved);
        } catch (IOException | RuntimeException unavailable) {
            // No private media URL or message identifiers in the log.
            failed();
        } finally {
            if (temp != null && !MediaCache.delete(temp)) Logger.printInfo(() -> "Could not remove chat media temporary file");
        }
    }
}
