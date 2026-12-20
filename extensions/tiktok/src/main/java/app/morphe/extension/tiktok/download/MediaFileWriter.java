/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.download;

import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import app.morphe.extension.shared.Logger;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class MediaFileWriter {
    private MediaFileWriter() {}

    /** What a publish left in the gallery: the name MediaStore kept, and its row when there is one. */
    // java.util.function requires API 24; the injected payload also runs on API 23.
    interface CopyProgress {
        void copied(long bytes);
    }

    interface CopyGuard { void before(long copied,int count)throws IOException; }

    interface Publication {
        void intent(String key, String collection, String temporaryName, String folder) throws IOException;
        void located(Uri uri) throws IOException;
        String legacyName(String name);
        void legacyIntent(File file) throws IOException;
        void legacyLocated(File file) throws IOException;
        default void beforeCopy(long copied,int count,File destination)throws IOException { }
        void verify(Saved saved) throws IOException;
        void acknowledged(Saved saved) throws IOException;
    }

    static final class Saved {
        final String name;
        /** Null below API 29, where the file goes straight to disk and only the scanner sees it. */
        final Uri uri;
        /** The legacy path, retained so a later already-saved choice can open the file. */
        final File file;
        final boolean inVault;

        Saved(String name, Uri uri) {
            this(name, uri, null);
        }

        Saved(String name, Uri uri, File file) {
            this(name, uri, file, false);
        }

        Saved(String name, Uri uri, File file, boolean inVault) {
            this.name = name;
            this.uri = uri;
            this.file = file;
            this.inVault = inVault;
        }
    }

    static String publish(Context context, File source, String name, String mime, String path, boolean video) throws IOException {
        return publishForResult(context, source, name, mime, path, video).name;
    }

    static Saved publishForResult(Context context, File source, String name, String mime, String path, boolean video) throws IOException {
        if (video && "video/mp4".equals(mime) && VideoStore.handlesVideo(context)) {
            VideoStore store = VideoStore.on(context);
            return store.save(source, name, (file, title) -> publishForResult(context, file, title, mime, path,
                    true, MediaBudget.MAX_TRANSFER_BYTES), store::queue);
        }
        return publishForResult(context, source, name, mime, path, video, MediaBudget.MAX_TRANSFER_BYTES);
    }

    /** As above, for a file that may be larger than a post's download is allowed to be. */
    static Saved publishForResult(Context context, File source, String name, String mime, String path, boolean video,
            long maxBytes) throws IOException {
        return publishForResult(context, source, name, mime, path, video, maxBytes, null);
    }

    static Saved publishForResult(Context context, File source, String name, String mime, String path, boolean video,
            long maxBytes, Publication owner) throws IOException {
        MediaBudget.check(null);
        if (!isPlainName(name)) throw new IOException("That file name can't be saved");
        name = fitName(name);
        if (!isPlainName(name)) throw new IOException("That file name is too long");
        boolean sidecar = "application/x-subrip".equals(mime) || "text/plain".equals(mime) || "application/json".equals(mime);
        if (sidecar && path != null) path = DownloadDestination.sidecarPath(path);
        File destinationDirectory = path == null
                ? Environment.getExternalStorageDirectory()
                : new File(Environment.getExternalStorageDirectory(), path);
        MediaBudget.checkDiskSpace(destinationDirectory, source == null ? -1L : source.length(), null, maxBytes);
        if (Build.VERSION.SDK_INT >= 29) {
            var resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, path);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri collection;
            if (sidecar) {
                collection = DownloadDestination.sidecarCollectionUri(path);
            } else if (mime.startsWith("audio/")) {
                // Sound goes in the audio collection whatever folder the video chose; the
                // video collection rejects it.
                collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            } else {
                collection = DownloadDestination.collectionUri(path, video);
            }
            Uri uri = MediaCache.insertPending(context, resolver, collection, values, owner);
            // On disk before the copy, so the next start can look the row up should the process
            // die anywhere between here and the save hearing that it landed.
            SaveRecords.Slot slot = SaveRecords.located(uri);
            boolean committing = false;
            try {
                try (InputStream input = new FileInputStream(source); OutputStream output = resolver.openOutputStream(uri, "w")) {
                    if (output == null) throw new IOException("Could not open gallery entry");
                    copy(input, output, maxBytes, null,destinationDirectory,null,owner==null?null:(copied,count)->owner.beforeCopy(copied,count,destinationDirectory));
                    output.flush();
                    if (owner != null && output instanceof FileOutputStream) ((FileOutputStream) output).getFD().sync();
                }
                MediaBudget.check(null);
                // The row went in under a name MediaStore could not collide with, so this is
                // where it takes the one the reader asked for. A rename here is safe: the
                // journal is holding the row's URI, so an interruption is recoverable whatever
                // the row ends up called. A row Android 10 can't rename went in under that name.
                values.clear();
                if (MediaCache.renamesAtPublish(collection)) values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                committing = true;
                if (resolver.update(uri, values, null, null) != 1) throw new IOException("Could not publish gallery entry");
                // Read after the rename, not before it: MediaStore may still have had to make
                // the reader's name unique, and what is reported has to be what landed.
                String savedName;
                try (var cursor = resolver.query(uri, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
                    if (cursor == null || !cursor.moveToFirst()) throw new IOException("Could not read saved filename");
                    savedName = cursor.getString(0);
                    if (savedName == null || savedName.isEmpty()) throw new IOException("Saved filename is empty");
                }
                if (savedName.startsWith(MediaCache.TEMPORARY_NAME_PREFIX)) {
                    throw new IOException("Gallery entry kept its placeholder name");
                }
                Saved saved = new Saved(savedName, uri);
                if (owner != null) owner.verify(saved);
                boolean acknowledged = true;
                if (owner != null) {
                    try { owner.acknowledged(saved); }
                    catch (IOException failure) {
                        acknowledged = false;
                        Logger.printException(() -> "The recording was published but its recovery acknowledgement is pending", failure);
                    }
                }
                try {
                    if (acknowledged) MediaCache.clearPending(context, uri);
                } catch (IOException journalError) {
                    // Reconciliation checks IS_PENDING before deleting a journaled URI, so a
                    // completed row remains safe if this final cleanup write is interrupted.
                    Logger.printException(() -> "Could not clear media publication journal", journalError);
                }
                SaveRecords.published(slot);
                return saved;
            } catch (IOException | RuntimeException exception) {
                // A commit may have landed even if the provider threw. Its recording owner
                // keeps the exact URI and source until a later read can settle that fact.
                if (owner != null && committing) { SaveRecords.abandoned(slot); throw exception; }
                boolean deleted = false;
                try {
                    deleted = resolver.delete(uri, null, null) > 0;
                } catch (RuntimeException cleanup) {
                    exception.addSuppressed(cleanup);
                }
                if (deleted) {
                    try {
                        MediaCache.clearPending(context, uri);
                    } catch (IOException journalError) {
                        exception.addSuppressed(journalError);
                    }
                }
                // The save reports this failure itself; the record only drops the file.
                SaveRecords.abandoned(slot);
                throw exception;
            }
        } else {
            // The folder the space check read: storage's own when no path came, not a crash.
            File directory = destinationDirectory;
            if (!directory.mkdirs() && !directory.isDirectory()) throw new IOException("Could not create download folder");
            File target = claim(directory, owner == null ? name : owner.legacyName(name), owner);
            // With the size a complete copy has, so the next start can tell it from a cut-off one.
            SaveRecords.Slot slot = SaveRecords.located(target, source.length());
            boolean landed = false;
            try {
                if (owner != null) owner.legacyLocated(target);
                try (InputStream input = new FileInputStream(source); OutputStream output = new FileOutputStream(target)) {
                    copy(input, output, maxBytes, null,directory,null,owner==null?null:(copied,count)->owner.beforeCopy(copied,count,directory));
                    output.flush();
                    if (owner != null && output instanceof FileOutputStream) ((FileOutputStream) output).getFD().sync();
                } catch (IOException exception) {
                    if (!target.delete()) exception.addSuppressed(new IOException("Could not remove incomplete download"));
                    throw exception;
                }
                Saved verified = new Saved(target.getName(), null, target);
                if (owner != null) owner.verify(verified);
                MediaScannerConnection.scanFile(context, new String[]{target.getAbsolutePath()}, new String[]{mime}, null);
                landed = true;
                if (owner != null) {
                    try { owner.acknowledged(new Saved(target.getName(), null, target)); }
                    catch (IOException failure) { Logger.printException(() -> "The recording file is saved but its recovery acknowledgement is pending", failure); }
                }
            } finally {
                if (landed) SaveRecords.published(slot);
                else SaveRecords.abandoned(slot);
            }
            return new Saved(target.getName(), null, target);
        }
    }

    /**
     * An empty file in {@code directory} that nothing else is using, created here so two
     * saves cannot pick the same name. A second copy of the same sticker becomes name_2,
     * then name_3, rather than replacing the one already there.
     */
    static File claim(File directory, String name) throws IOException {
        return claim(directory, name, null);
    }

    private static File claim(File directory, String name, Publication owner) throws IOException {
        // The name is one file in this folder: a slash or a dot segment would put it somewhere
        // else, which below Android 10 nothing else stops, since the file goes straight to disk.
        if (!isPlainName(name) || utf8Length(name) > MAX_NAME_BYTES) {
            throw new IOException("That file name can't be saved");
        }
        int dot = name.lastIndexOf('.');
        String stem = dot < 0 ? name : name.substring(0, dot);
        String extension = dot < 0 ? "" : name.substring(dot);
        File folder = directory.getCanonicalFile();
        File target = new File(directory, name);
        int suffix = 1;
        while (true) {
            if (!folder.equals(target.getCanonicalFile().getParentFile())) {
                throw new IOException("That file name leads out of the download folder");
            }
            if (owner != null) owner.legacyIntent(target);
            if (target.createNewFile()) break;
            if (++suffix > 1000) throw new IOException("Too many files with that name");
            String ending = "_" + suffix + extension;
            if (utf8Length(ending) >= MAX_NAME_BYTES) throw new IOException("That extension is too long");
            target = new File(directory, fitName(stem, ending));
        }
        return target;
    }

    /** One name with no folder in it, and no character a filesystem treats as an end or a break. */
    static boolean isPlainName(String name) {
        if (name == null || name.isEmpty() || ".".equals(name) || "..".equals(name)) return false;
        for (int index = 0; index < name.length(); index++) {
            char c = name.charAt(index);
            if (c == '/' || c == '\\' || DownloadDestination.isUnsafe(c)) return false;
        }
        return true;
    }

    /**
     * The longest name a save makes, in UTF-8 bytes. ext4 and f2fs allow 255, and this leaves
     * room for the number the media store or {@link #claim} adds to a name already taken.
     */
    static final int MAX_NAME_BYTES = 240;

    /** {@code name} within {@link #MAX_NAME_BYTES}, cut in its stem so its extension stays. */
    static String fitName(String name) {
        if (name == null) return null;
        int dot = name.lastIndexOf('.');
        if (dot > 0 && utf8Length(name.substring(dot)) >= MAX_NAME_BYTES) return null;
        return dot > 0 ? fitName(name.substring(0, dot), name.substring(dot)) : fitName(name, "");
    }

    /**
     * {@code stem + suffix} within {@link #MAX_NAME_BYTES}. The stem is cut on a code point, so
     * a character is never split, and the suffix is kept whole: it's the extension, or a
     * subtitle's language and extension.
     */
    static String fitName(String stem, String suffix) {
        return fitStem(stem, utf8Length(suffix)) + suffix;
    }

    static String fitStem(String stem, int suffixBytes) {
        int budget = MAX_NAME_BYTES - suffixBytes;
        // Each photo in an album has the same stem apart from the final number.
        int marker = Math.max(stem.lastIndexOf('_'), stem.lastIndexOf('-'));
        String number = "";
        if (marker > 0 && marker + 1 < stem.length() && stem.length() - marker < budget
                && stem.substring(marker + 1).matches("[0-9]+")) {
            number = stem.substring(marker);
            stem = stem.substring(0, marker);
            budget -= number.length();
        }
        int end = 0;
        int used = 0;
        while (end < stem.length()) {
            int codePoint = stem.codePointAt(end);
            int bytes = utf8Bytes(codePoint);
            if (used + bytes > budget) break;
            used += bytes;
            end += Character.charCount(codePoint);
        }
        return (end == stem.length() ? stem : stem.substring(0, end)) + number;
    }

    static int utf8Length(String text) {
        int bytes = 0;
        for (int index = 0; index < text.length(); ) {
            int codePoint = text.codePointAt(index);
            bytes += utf8Bytes(codePoint);
            index += Character.charCount(codePoint);
        }
        return bytes;
    }

    private static int utf8Bytes(int codePoint) {
        if (codePoint < 0x80) return 1;
        if (codePoint < 0x800) return 2;
        // A lone surrogate counts as the three bytes a character there would take.
        if (codePoint < 0x10000) return 3;
        return 4;
    }

    static long copy(InputStream input, OutputStream output) throws IOException {
        return copy(input, output, Long.MAX_VALUE, null);
    }

    /** Gives encoders the same bounded disk grants used by file copies. */
    static OutputStream withDiskBudget(OutputStream output, File directory) {
        return new FilterOutputStream(output) {
            private long allowance;

            private void reserve() throws IOException {
                MediaBudget.check(null);
                if (allowance == 0) {
                    MediaBudget.checkStreamingDiskSpace(directory, null);
                    allowance = MediaBudget.STREAM_SPACE_CHECK_BYTES;
                }
            }

            @Override public void write(int value) throws IOException {
                reserve();
                out.write(value);
                allowance--;
            }

            @Override public void write(byte[] bytes, int offset, int length) throws IOException {
                if (offset < 0 || length < 0 || offset > bytes.length - length) {
                    throw new IndexOutOfBoundsException();
                }
                while (length > 0) {
                    reserve();
                    int count = (int) Math.min(length, allowance);
                    out.write(bytes, offset, count);
                    allowance -= count;
                    offset += count;
                    length -= count;
                }
            }
        };
    }

    /**
     * Copies until the input runs out, or until {@code limit} bytes have gone past. An empty
     * result is an error: a zero byte file in the gallery looks like a save that worked.
     */
    static long copy(InputStream input, OutputStream output, long limit) throws IOException {
        return copy(input, output, limit, null);
    }

    static long copy(InputStream input, OutputStream output, long limit,
            MediaBudget.Deadline deadline) throws IOException {
        return copy(input, output, limit, deadline, null);
    }

    static long copy(InputStream input, OutputStream output, long limit,
            MediaBudget.Deadline deadline, File targetDirectory) throws IOException {
        return copy(input, output, limit, deadline, targetDirectory, null);
    }

    static long copy(InputStream input, OutputStream output, long limit,
            MediaBudget.Deadline deadline, File targetDirectory,
            CopyProgress copied) throws IOException {
        return copy(input,output,limit,deadline,targetDirectory,copied,null);
    }

    static long copy(InputStream input,OutputStream output,long limit,
            MediaBudget.Deadline deadline,File targetDirectory,CopyProgress copied,CopyGuard guard)throws IOException {
        byte[] buffer = new byte[65536];
        long total = 0;
        long spaceAllowance = 0;
        int count;
        while (true) {
            MediaBudget.check(deadline);
            count = input.read(buffer);
            if (count == -1) break;
            if (count > 0) MediaBudget.moved(deadline);
            total += count;
            if (total > limit) {
                throw new IOException("That file is larger than " + (limit >> 20) + " MB");
            }
            if (targetDirectory != null && spaceAllowance < count) {
                MediaBudget.checkStreamingDiskSpace(targetDirectory, deadline);
                spaceAllowance = MediaBudget.STREAM_SPACE_CHECK_BYTES;
            }
            if(guard!=null)guard.before(total-count,count);
            output.write(buffer, 0, count);
            if (copied != null) copied.copied(total);
            if (targetDirectory != null) spaceAllowance -= count;
        }
        if (total == 0) throw new IOException("Download is empty");
        output.flush();
        return total;
    }
}
