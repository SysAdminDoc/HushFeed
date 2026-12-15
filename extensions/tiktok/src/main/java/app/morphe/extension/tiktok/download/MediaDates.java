/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Ported from pbzin's pull request #712.
 */
package app.morphe.extension.tiktok.download;

import android.content.Context;
import android.media.ExifInterface;
import android.os.Build;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * With Date saves by when they were posted on, puts the post's publication time into a photo's
 * EXIF dates and an MP4's movie, track and media header dates before the file goes to the
 * gallery, so the gallery files it by when it was posted rather than when it was saved (PR #712
 * by pbzin). With the switch off every file is published exactly as before.
 */
final class MediaDates {
    /** Seconds from 1904-01-01, where MP4 dates count from, to 1970-01-01. */
    private static final long QUICKTIME_EPOCH = 2_082_844_800L;
    /** 9999-12-31T23:59:59Z, past which no publication time is believed. */
    private static final long MAX_DATE = 253_402_300_799_000L;

    private MediaDates() {}

    /** The time to stamp on a save of {@code post}: its publication time with the switch on, else 0. */
    static long timeToStamp(Object post) {
        return Settings.DATE_SAVES_BY_POST_TIME.get() ? publicationTime(post) : 0;
    }

    /** When TikTok says the post went up, in milliseconds; 0 when it doesn't say or says nonsense. */
    static long publicationTime(Object post) {
        Object value = Reflect.property(post, "getCreateTime", "createTime");
        if (!(value instanceof Number)) return 0;
        long time = ((Number) value).longValue();
        if (time <= 0 || time > MAX_DATE) return 0;
        // TikTok's createTime is in seconds; a value this small can't be milliseconds after 1973.
        if (time < 100_000_000_000L) time *= 1000;
        return time <= MAX_DATE ? time : 0;
    }

    /**
     * Publishes {@code source} as {@link MediaFileWriter#publishForResult} does, stamped with
     * {@code time} first when it's set. The source must be a private temporary file: an MP4 is
     * stamped in place, and its owner still deletes it after publishing.
     */
    static MediaFileWriter.Saved publish(Context context, File source, String name, String mime,
            String path, boolean video, long time) throws IOException {
        if (time <= 0 || time > MAX_DATE) {
            return MediaFileWriter.publishForResult(context, source, name, mime, path, video);
        }
        if (video && "video/mp4".equals(mime)) {
            if (!stampMp4(source, time)) {
                Logger.printInfo(() -> "Could not find the MP4's date headers, so it's saved without the post's date");
            }
            return MediaFileWriter.publishForResult(context, source, name, mime, path, true);
        }
        boolean jpeg = "image/jpeg".equals(mime);
        boolean other = "image/png".equals(mime) || "image/webp".equals(mime);
        if (video || (!jpeg && !(other && Build.VERSION.SDK_INT >= 30))) {
            return MediaFileWriter.publishForResult(context, source, name, mime, path, video);
        }
        // ExifInterface may rewrite the file, so it works on a copy and the download stays intact if it refuses.
        MediaBudget.checkDiskSpace(context.getCacheDir(), source.length());
        File staged = MediaCache.createTempFile(context, "dated-photo-", ".tmp");
        try {
            try (FileInputStream input = new FileInputStream(source);
                    FileOutputStream output = new FileOutputStream(staged)) {
                MediaFileWriter.copy(input, output, source.length());
            }
            boolean stamped = false;
            try {
                stampExif(staged, time);
                stamped = true;
            } catch (IOException | RuntimeException failure) {
                Logger.printException(() -> "Could not write the photo's dates, so it's saved as downloaded", failure);
            }
            return MediaFileWriter.publishForResult(context, stamped ? staged : source, name, mime, path, false);
        } finally {
            if (!MediaCache.delete(staged)) Logger.printInfo(() -> "Could not remove a dated photo temporary file");
        }
    }

    /**
     * The EXIF dates, in the phone's time zone. Android 9 and earlier don't know the OffsetTime
     * tags and leave them out, so a scanner there reads the date as local time, which it is.
     */
    static void stampExif(File file, long time) throws IOException {
        ExifInterface exif = new ExifInterface(file.getAbsolutePath());
        TimeZone zone = TimeZone.getDefault();
        SimpleDateFormat date = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US);
        date.setTimeZone(zone);
        String formatted = date.format(new Date(time));
        int offsetMinutes = zone.getOffset(time) / 60_000;
        int absolute = Math.abs(offsetMinutes);
        String offset = String.format(Locale.US, "%s%02d:%02d",
                offsetMinutes < 0 ? "-" : "+", absolute / 60, absolute % 60);
        exif.setAttribute("DateTimeOriginal", formatted);
        exif.setAttribute("DateTimeDigitized", formatted);
        exif.setAttribute("DateTime", formatted);
        exif.setAttribute("OffsetTimeOriginal", offset);
        exif.setAttribute("OffsetTimeDigitized", offset);
        exif.setAttribute("OffsetTime", offset);
        // TikTok's publication time has second precision.
        exif.setAttribute("SubSecTimeOriginal", null);
        exif.setAttribute("SubSecTimeDigitized", null);
        exif.setAttribute("SubSecTime", null);
        exif.saveAttributes();
    }

    private static final class DateField {
        final long offset;
        final int width;

        DateField(long offset, int width) {
            this.offset = offset;
            this.width = width;
        }
    }

    /**
     * Writes {@code time} into the creation and modification dates of the movie header and of
     * every track and media header, in place, without moving media data or any offset. Nothing
     * is written unless every box on the way checks out.
     */
    static boolean stampMp4(File file, long time) throws IOException {
        long seconds = time / 1000 + QUICKTIME_EPOCH;
        try (RandomAccessFile input = new RandomAccessFile(file, "rw")) {
            List<DateField> fields = new ArrayList<>();
            if (!findDates(input, 0, input.length(), 0, fields) || fields.isEmpty()) return false;
            for (DateField field : fields) {
                if (field.width == 4 && seconds > 0xffff_ffffL) return false;
            }
            for (DateField field : fields) {
                input.seek(field.offset);
                if (field.width == 4) {
                    input.writeInt((int) seconds);
                    input.writeInt((int) seconds);
                } else {
                    input.writeLong(seconds);
                    input.writeLong(seconds);
                }
            }
            return true;
        }
    }

    /** Goes down only through moov, trak and mdia, and checks every box's size before anything is written. */
    private static boolean findDates(RandomAccessFile in, long start, long end, int level,
            List<DateField> fields) throws IOException {
        long pos = start;
        boolean movieHeader = false;
        while (pos < end) {
            if (end - pos < 8) return false;
            in.seek(pos);
            long size = in.readInt() & 0xffff_ffffL;
            int type = in.readInt();
            int header = 8;
            if (size == 1) {
                if (end - pos < 16) return false;
                size = in.readLong();
                header = 16;
            } else if (size == 0) {
                size = end - pos;
            }
            if (size < header || size > end - pos) return false;
            long body = pos + header;
            if (level == 0 && type == 0x6d6f6f76) { // moov
                List<DateField> movie = new ArrayList<>();
                if (!findDates(in, body, pos + size, 1, movie)) return false;
                fields.addAll(movie);
                movieHeader = true;
            } else if (level == 1 && type == 0x7472616b) { // trak
                if (!findDates(in, body, pos + size, 2, fields)) return false;
            } else if (level == 2 && type == 0x6d646961) { // mdia
                if (!findDates(in, body, pos + size, 3, fields)) return false;
            } else if ((level == 1 && type == 0x6d766864) // mvhd
                    || (level == 2 && type == 0x746b6864) // tkhd
                    || (level == 3 && type == 0x6d646864)) { // mdhd
                if (pos + size - body < 4) return false;
                in.seek(body);
                int version = in.readUnsignedByte();
                int width = version == 0 ? 4 : version == 1 ? 8 : 0;
                if (width == 0 || pos + size - body < 4 + 2 * width) return false;
                fields.add(new DateField(body + 4, width));
                if (level == 1) movieHeader = true;
            }
            pos += size;
        }
        return level > 1 || movieHeader;
    }
}
