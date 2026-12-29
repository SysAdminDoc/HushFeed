/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * A Live Photo story saved as a Motion Photo (#835): the file is the still's JPEG, its JFIF segment
 * still first, an XMP segment that says a clip follows and how long it is, and the clip's MP4 from
 * where that length counts back from the end. Read back the way a gallery finds the clip.
 */
public class MotionPhotoTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void theClipStartsWhereTheXmpSaysAndTheStillStaysAJpeg() throws IOException {
        byte[] still = jpeg(null);
        byte[] clip = mp4(5000);
        File out = write(still, clip);
        byte[] file = Files.readAllBytes(out.toPath());

        assertEquals("not a JPEG", 0xD8, file[1] & 0xFF);
        assertEquals("the JFIF segment isn't first", 0xE0, file[3] & 0xFF);
        String xmp = xmpOf(file);
        assertTrue(xmp, xmp.contains("GCamera:MotionPhoto=\"1\""));
        long length = number(xmp, "Item:Mime=\"video/mp4\" Item:Semantic=\"MotionPhoto\" Item:Length=\"(\\d+)\"");
        assertEquals("the directory's clip length", clip.length, length);
        assertEquals("the MicroVideo offset", clip.length, number(xmp, "GCamera:MicroVideoOffset=\"(\\d+)\""));

        int clipAt = (int) (file.length - length);
        assertArrayEquals("the clip isn't where the XMP says", clip, Arrays.copyOfRange(file, clipAt, file.length));
        assertEquals("the JPEG doesn't end right before the clip", 0xFFD9,
                ((file[clipAt - 2] & 0xFF) << 8) | (file[clipAt - 1] & 0xFF));
        // Everything of the still but the XMP is there, in its order.
        byte[] jpegPart = Arrays.copyOfRange(file, 0, clipAt);
        assertArrayEquals("the still changed", still, withoutXmp(jpegPart));
    }

    /** A still that came with an XMP block of its own keeps one, ours. */
    @Test
    public void aStillsOwnXmpIsReplaced() throws IOException {
        byte[] file = Files.readAllBytes(write(jpeg("<x:xmpmeta>old</x:xmpmeta>"), mp4(64)).toPath());
        String text = new String(file, StandardCharsets.ISO_8859_1);
        assertEquals("XMP segments", 1, count(text, MotionPhoto.XMP_NAMESPACE));
        assertTrue("the old XMP is still there", !text.contains(">old<"));
        assertEquals(64, number(xmpOf(file), "GCamera:MicroVideoOffset=\"(\\d+)\""));
    }

    private File write(byte[] still, byte[] clip) throws IOException {
        File jpeg = folder.newFile("still.jpg");
        File mp4 = folder.newFile("clip.mp4");
        File out = folder.newFile("motion.jpg");
        try (FileOutputStream output = new FileOutputStream(jpeg)) {
            output.write(still);
        }
        try (FileOutputStream output = new FileOutputStream(mp4)) {
            output.write(clip);
        }
        MotionPhoto.write(jpeg, mp4, out);
        return out;
    }

    /** A small JPEG's shape: SOI, JFIF, an optional XMP segment, a quantization table, scan data and EOI. */
    private static byte[] jpeg(String xmp) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{(byte) 0xFF, (byte) 0xD8});
        byte[] jfif = {'J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, 0, 0};
        segment(out, 0xE0, jfif);
        if (xmp != null) {
            byte[] name = (MotionPhoto.XMP_NAMESPACE + '\0').getBytes(StandardCharsets.US_ASCII);
            byte[] text = xmp.getBytes(StandardCharsets.UTF_8);
            byte[] payload = Arrays.copyOf(name, name.length + text.length);
            System.arraycopy(text, 0, payload, name.length, text.length);
            segment(out, MotionPhoto.APP1, payload);
        }
        byte[] table = new byte[65];
        for (int i = 1; i < table.length; i++) table[i] = (byte) i;
        segment(out, 0xDB, table);
        out.write(new byte[]{(byte) 0xFF, (byte) 0xDA, 0, 2, 0x12, 0x34, 0x56, (byte) 0xFF, (byte) 0xD9});
        return out.toByteArray();
    }

    private static void segment(ByteArrayOutputStream out, int marker, byte[] payload) throws IOException {
        out.write(0xFF);
        out.write(marker);
        out.write((payload.length + 2) >> 8);
        out.write((payload.length + 2) & 0xFF);
        out.write(payload);
    }

    private static byte[] mp4(int size) {
        byte[] clip = new byte[size];
        byte[] head = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'm', 'p', '4', '2'};
        System.arraycopy(head, 0, clip, 0, head.length);
        for (int i = head.length; i < size; i++) clip[i] = (byte) (i * 31);
        return clip;
    }

    /** The text of the file's XMP segment, found the way a reader walks the segments. */
    private static String xmpOf(byte[] file) {
        int at = 2;
        byte[] name = (MotionPhoto.XMP_NAMESPACE + '\0').getBytes(StandardCharsets.US_ASCII);
        while (at + 4 <= file.length && (file[at] & 0xFF) == 0xFF) {
            int marker = file[at + 1] & 0xFF;
            int size = ((file[at + 2] & 0xFF) << 8) | (file[at + 3] & 0xFF);
            if (marker == MotionPhoto.APP1
                    && Arrays.equals(name, Arrays.copyOfRange(file, at + 4, at + 4 + name.length))) {
                return new String(file, at + 4 + name.length, size - 2 - name.length, StandardCharsets.UTF_8);
            }
            if (marker == 0xDA) break;
            at += 2 + size;
        }
        throw new AssertionError("no XMP segment");
    }

    /** The JPEG with its XMP segment cut out. */
    private static byte[] withoutXmp(byte[] jpeg) {
        String xmp = xmpOf(jpeg);
        int length = 2 + (MotionPhoto.XMP_NAMESPACE + '\0').length() + xmp.getBytes(StandardCharsets.UTF_8).length;
        String text = new String(jpeg, StandardCharsets.ISO_8859_1);
        int start = text.indexOf(MotionPhoto.XMP_NAMESPACE) - 4;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, start);
        out.write(jpeg, start + 2 + length, jpeg.length - start - 2 - length);
        return out.toByteArray();
    }

    private static long number(String text, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        assertTrue("no " + pattern + " in " + text, matcher.find());
        return Long.parseLong(matcher.group(1));
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) count++;
        return count;
    }
}
