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

import android.content.Context;
import android.media.ExifInterface;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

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
 * PR #712 (pbzin): with Date saves by when they were posted on, a save carries the post's
 * publication time in its MP4 movie, track and media header dates, written in place without
 * moving a byte of anything else. With the switch off nothing is touched.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MediaDatesTest {
    /** 2025-03-14T15:09:26Z, a post's createTime in seconds as TikTok sends it. */
    private static final long POSTED_SECONDS = 1_741_964_966L;
    /** The same moment in MP4's clock, seconds since 1904-01-01. */
    private static final long POSTED_MP4 = POSTED_SECONDS + 2_082_844_800L;

    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    private final List<File> files = new ArrayList<>();
    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
                .grantPermissions(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
    }

    @After public void tearDown() {
        for (File file : files) file.delete();
        Settings.DATE_SAVES_BY_POST_TIME.resetToDefault();
    }

    /** A post as TikTok's Aweme carries its time. */
    public static final class Posted {
        private final Object createTime;
        Posted(Object createTime) { this.createTime = createTime; }
        public Object getCreateTime() { return createTime; }
    }

    @Test public void thePublicationTimeIsReadInMilliseconds() {
        assertEquals(POSTED_SECONDS * 1000, MediaDates.publicationTime(new Posted(POSTED_SECONDS)));
        assertEquals("milliseconds stay milliseconds", POSTED_SECONDS * 1000,
                MediaDates.publicationTime(new Posted(POSTED_SECONDS * 1000)));
        assertEquals(POSTED_SECONDS * 1000, MediaDates.publicationTime(new Posted((int) 1_741_964_966)));
        assertEquals(0, MediaDates.publicationTime(new Posted(0L)));
        assertEquals(0, MediaDates.publicationTime(new Posted(-5L)));
        assertEquals("past the year 9999", 0, MediaDates.publicationTime(new Posted(Long.MAX_VALUE)));
        assertEquals(0, MediaDates.publicationTime(new Posted("1741964966")));
        assertEquals(0, MediaDates.publicationTime(new Object()));
        assertEquals(0, MediaDates.publicationTime(null));
    }

    @Test public void nothingIsStampedWithTheSwitchOff() {
        assertFalse("the switch starts off", Settings.DATE_SAVES_BY_POST_TIME.get());
        assertEquals(0, MediaDates.timeToStamp(new Posted(POSTED_SECONDS)));
        Settings.DATE_SAVES_BY_POST_TIME.save(true);
        assertEquals(POSTED_SECONDS * 1000, MediaDates.timeToStamp(new Posted(POSTED_SECONDS)));
    }

    @Test public void everyHeaderDateIsStampedAndNothingElseMoves() throws IOException {
        Movie movie = new Movie();
        File file = write(movie.bytes);

        assertTrue(MediaDates.stampMp4(file, POSTED_SECONDS * 1000));

        byte[] after = Files.readAllBytes(file.toPath());
        assertEquals("the file changed size", movie.bytes.length, after.length);
        ByteBuffer read = ByteBuffer.wrap(after);
        assertEquals("mvhd created", POSTED_MP4, read.getInt(movie.mvhdDates) & 0xffff_ffffL);
        assertEquals("mvhd modified", POSTED_MP4, read.getInt(movie.mvhdDates + 4) & 0xffff_ffffL);
        assertEquals("tkhd created (version 1)", POSTED_MP4, read.getLong(movie.tkhdDates));
        assertEquals("tkhd modified (version 1)", POSTED_MP4, read.getLong(movie.tkhdDates + 8));
        assertEquals("mdhd created", POSTED_MP4, read.getInt(movie.mdhdDates) & 0xffff_ffffL);
        assertEquals("mdhd modified", POSTED_MP4, read.getInt(movie.mdhdDates + 4) & 0xffff_ffffL);
        // Every other byte is as it was.
        byte[] expected = movie.bytes.clone();
        ByteBuffer put = ByteBuffer.wrap(expected);
        put.putInt(movie.mvhdDates, (int) POSTED_MP4).putInt(movie.mvhdDates + 4, (int) POSTED_MP4);
        put.putLong(movie.tkhdDates, POSTED_MP4).putLong(movie.tkhdDates + 8, POSTED_MP4);
        put.putInt(movie.mdhdDates, (int) POSTED_MP4).putInt(movie.mdhdDates + 4, (int) POSTED_MP4);
        assertArrayEquals(expected, after);
    }

    @Test public void aBrokenOrMovielessFileIsLeftAlone() throws IOException {
        Movie movie = new Movie();
        byte[] cut = java.util.Arrays.copyOf(movie.bytes, movie.moovEnd - 3);
        File broken = write(cut);
        assertFalse("a moov running past the end was stamped", MediaDates.stampMp4(broken, POSTED_SECONDS * 1000));
        assertArrayEquals(cut, Files.readAllBytes(broken.toPath()));

        byte[] bare = concat(box("ftyp", "isom".getBytes(StandardCharsets.US_ASCII)), box("mdat", new byte[]{1, 2, 3}));
        File movieless = write(bare);
        assertFalse(MediaDates.stampMp4(movieless, POSTED_SECONDS * 1000));
        assertArrayEquals(bare, Files.readAllBytes(movieless.toPath()));
    }

    @Test public void aVideoPublishedWithATimeCarriesItAndWithoutOneIsUntouched() throws IOException {
        Movie movie = new Movie();
        MediaFileWriter.Saved dated = MediaDates.publish(context, write(movie.bytes), "dated.mp4", "video/mp4",
                "Movies/MediaDatesTest", true, POSTED_SECONDS * 1000);
        assertNotNull(dated.file);
        files.add(dated.file);
        assertEquals(POSTED_MP4, ByteBuffer.wrap(Files.readAllBytes(dated.file.toPath())).getInt(movie.mvhdDates) & 0xffff_ffffL);

        MediaFileWriter.Saved plain = MediaDates.publish(context, write(movie.bytes), "plain.mp4", "video/mp4",
                "Movies/MediaDatesTest", true, 0);
        files.add(plain.file);
        assertArrayEquals(movie.bytes, Files.readAllBytes(plain.file.toPath()));
    }

    /** The EXIF path, which no device check reached: the dates land in the published copy, the download is left as it was. */
    @Test public void aPhotoPublishedWithATimeCarriesItInItsExifDates() throws IOException {
        TimeZone before = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        try {
            byte[] photo = resource("download/eight-pixels.jpg");
            File source = write(photo);
            MediaFileWriter.Saved dated = MediaDates.publish(context, source, "dated.jpg", "image/jpeg",
                    "Pictures/MediaDatesTest", false, POSTED_SECONDS * 1000);
            assertNotNull(dated.file);
            files.add(dated.file);
            ExifInterface exif = new ExifInterface(dated.file.getAbsolutePath());
            // 2025-03-14T15:09:26Z is 11:09:26 in New York, four hours behind on daylight time.
            assertEquals("2025:03:14 11:09:26", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL));
            assertEquals("2025:03:14 11:09:26", exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED));
            assertArrayEquals("the downloaded copy was changed", photo, Files.readAllBytes(source.toPath()));

            MediaFileWriter.Saved plain = MediaDates.publish(context, write(photo), "plain.jpg", "image/jpeg",
                    "Pictures/MediaDatesTest", false, 0);
            files.add(plain.file);
            assertArrayEquals("a photo with no time was changed", photo, Files.readAllBytes(plain.file.toPath()));
        } finally {
            TimeZone.setDefault(before);
        }
    }

    /** From Android 11 the EXIF keeps the zone offset too, so a scanner gets the instant right anywhere. */
    @Test @Config(sdk = 30) public void theZoneOffsetGoesInWhereAndroidKnowsItsTags() throws IOException {
        TimeZone before = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        try {
            File photo = write(resource("download/eight-pixels.jpg"));
            MediaDates.stampExif(photo, POSTED_SECONDS * 1000);
            ExifInterface exif = new ExifInterface(photo.getAbsolutePath());
            assertEquals("2025:03:14 11:09:26", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL));
            assertEquals("-04:00", exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL));
            assertEquals("-04:00", exif.getAttribute(ExifInterface.TAG_OFFSET_TIME));
        } finally {
            TimeZone.setDefault(before);
        }
    }

    private static byte[] resource(String name) throws IOException {
        try (java.io.InputStream input = MediaDatesTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(name, input);
            return input.readAllBytes();
        }
    }

    private File write(byte[] bytes) throws IOException {
        File file = File.createTempFile("media-dates-", ".mp4", context.getCacheDir());
        files.add(file);
        Files.write(file.toPath(), bytes);
        return file;
    }

    /** ftyp, moov(mvhd v0, trak(tkhd v1, mdia(mdhd v0))), mdat, with every date 1 and where each date pair sits. */
    private static final class Movie {
        final byte[] bytes;
        final int mvhdDates, tkhdDates, mdhdDates, moovEnd;

        Movie() {
            byte[] ftyp = box("ftyp", "isom\0\0\0\0isom".getBytes(StandardCharsets.US_ASCII));
            byte[] mvhd = box("mvhd", fullBox(0, dates4(), filler(88)));
            byte[] tkhd = box("tkhd", fullBox(1, dates8(), filler(80)));
            byte[] mdhd = box("mdhd", fullBox(0, dates4(), filler(12)));
            byte[] trak = box("trak", concat(tkhd, box("mdia", mdhd)));
            byte[] moov = box("moov", concat(mvhd, trak));
            byte[] mdat = box("mdat", filler(32));
            bytes = concat(ftyp, moov, mdat);
            int moovAt = ftyp.length;
            mvhdDates = moovAt + 8 + 8 + 4;
            int trakAt = moovAt + 8 + mvhd.length;
            tkhdDates = trakAt + 8 + 8 + 4;
            int mdiaAt = trakAt + 8 + tkhd.length;
            mdhdDates = mdiaAt + 8 + 8 + 4;
            moovEnd = moovAt + moov.length;
        }
    }

    private static byte[] dates4() {
        return ByteBuffer.allocate(8).putInt(1).putInt(1).array();
    }

    private static byte[] dates8() {
        return ByteBuffer.allocate(16).putLong(1).putLong(1).array();
    }

    private static byte[] filler(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) bytes[i] = (byte) (0x40 + i % 23);
        return bytes;
    }

    private static byte[] fullBox(int version, byte[] dates, byte[] rest) {
        return concat(new byte[]{(byte) version, 0, 0, 0}, dates, rest);
    }

    private static byte[] box(String type, byte[] body) {
        return concat(ByteBuffer.allocate(8).putInt(8 + body.length)
                .put(type.getBytes(StandardCharsets.US_ASCII)).array(), body);
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }
}
