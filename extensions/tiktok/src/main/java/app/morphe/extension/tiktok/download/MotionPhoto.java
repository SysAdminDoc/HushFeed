/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * A Live Photo saved as one Motion Photo (#835): the still as a JPEG, an XMP block in it that says
 * a clip follows and how long it is, and the clip's MP4 right after the JPEG's end. Google Photos
 * and Samsung Gallery show it as one picture that plays its moment; anything else shows the still.
 *
 * <p>The XMP carries Google's Motion Photo version 1 (Camera:MotionPhoto and a Container:Directory
 * naming the JPEG as the primary item and the MP4, with its length in bytes, as the motion part)
 * and the older MicroVideo fields, whose offset counts back from the end of the file, for galleries
 * that only read those. It goes after the JFIF or Exif segments the JPEG starts with, and replaces
 * an XMP block of its own if the still had one.
 */
final class MotionPhoto {
    /** The APP1 marker an XMP segment starts with. */
    static final int APP1 = 0xE1;
    /** The name an XMP segment's payload starts with, its terminating zero included. */
    static final String XMP_NAMESPACE = "http://ns.adobe.com/xap/1.0/";
    // The names of the XMP vocabularies the galleries read. They're only names; nothing opens them.
    private static final String RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
    private static final String GCAMERA = "http://ns.google.com/photos/1.0/camera/";
    private static final String CONTAINER = "http://ns.google.com/photos/1.0/container/";
    private static final String ITEM = "http://ns.google.com/photos/1.0/container/item/";
    /** Room for the XMP's text in one segment, past its length and name. */
    private static final int MAX_SEGMENT = 0xFFFF;

    private MotionPhoto() {
    }

    /** Writes {@code jpeg} with {@code clip} inside to {@code out}. */
    static void write(File jpeg, File clip, File out) throws IOException {
        byte[] still = readAll(jpeg);
        byte[] marked = withXmp(still, xmp(clip.length()));
        try (OutputStream output = new BufferedOutputStream(new FileOutputStream(out));
             InputStream input = new FileInputStream(clip)) {
            output.write(marked);
            byte[] buffer = new byte[64 * 1024];
            for (int read; (read = input.read(buffer)) != -1; ) output.write(buffer, 0, read);
        }
    }

    /** The XMP that names a clip {@code clipLength} bytes long right after the JPEG. */
    static String xmp(long clipLength) {
        return "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"Hushfeed\">"
                + "<rdf:RDF xmlns:rdf=\"" + RDF + "\">"
                + "<rdf:Description rdf:about=\"\""
                + " xmlns:GCamera=\"" + GCAMERA + "\""
                + " xmlns:Container=\"" + CONTAINER + "\""
                + " xmlns:Item=\"" + ITEM + "\""
                + " GCamera:MotionPhoto=\"1\""
                + " GCamera:MotionPhotoVersion=\"1\""
                + " GCamera:MotionPhotoPresentationTimestampUs=\"-1\""
                + " GCamera:MicroVideo=\"1\""
                + " GCamera:MicroVideoVersion=\"1\""
                + " GCamera:MicroVideoOffset=\"" + clipLength + "\""
                + " GCamera:MicroVideoPresentationTimestampUs=\"-1\">"
                + "<Container:Directory><rdf:Seq>"
                + "<rdf:li rdf:parseType=\"Resource\"><Container:Item"
                + " Item:Mime=\"image/jpeg\" Item:Semantic=\"Primary\" Item:Length=\"0\" Item:Padding=\"0\"/></rdf:li>"
                + "<rdf:li rdf:parseType=\"Resource\"><Container:Item"
                + " Item:Mime=\"video/mp4\" Item:Semantic=\"MotionPhoto\" Item:Length=\"" + clipLength + "\""
                + " Item:Padding=\"0\"/></rdf:li>"
                + "</rdf:Seq></Container:Directory>"
                + "</rdf:Description></rdf:RDF></x:xmpmeta>";
    }

    /**
     * {@code jpeg} with an XMP segment holding {@code xmp} after its leading JFIF and Exif
     * segments, in place of any XMP segment among them.
     *
     * @throws IOException when it isn't a JPEG or the XMP is too long for one segment
     */
    static byte[] withXmp(byte[] jpeg, String xmp) throws IOException {
        if (jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            throw new IOException("Not a JPEG");
        }
        byte[] name = (XMP_NAMESPACE + '\0').getBytes(StandardCharsets.US_ASCII);
        byte[] text = xmp.getBytes(StandardCharsets.UTF_8);
        int length = 2 + name.length + text.length;
        if (length > MAX_SEGMENT) throw new IOException("The Motion Photo's XMP is too long");

        ByteArrayOutputStream out = new ByteArrayOutputStream(jpeg.length + length + 2);
        out.write(jpeg, 0, 2);
        int at = 2;
        // The leading APP0 (JFIF) and APP1 (Exif) segments stay first; an XMP one goes.
        while (at + 4 <= jpeg.length && (jpeg[at] & 0xFF) == 0xFF) {
            int marker = jpeg[at + 1] & 0xFF;
            if (marker != 0xE0 && marker != APP1) break;
            int size = ((jpeg[at + 2] & 0xFF) << 8) | (jpeg[at + 3] & 0xFF);
            if (size < 2 || at + 2 + size > jpeg.length) throw new IOException("A JPEG segment runs past the file");
            boolean ours = marker == APP1 && startsWith(jpeg, at + 4, name);
            if (!ours) out.write(jpeg, at, 2 + size);
            at += 2 + size;
        }
        out.write(0xFF);
        out.write(APP1);
        out.write(length >> 8);
        out.write(length & 0xFF);
        out.write(name, 0, name.length);
        out.write(text, 0, text.length);
        out.write(jpeg, at, jpeg.length - at);
        return out.toByteArray();
    }

    private static boolean startsWith(byte[] data, int at, byte[] prefix) {
        if (at + prefix.length > data.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[at + i] != prefix[i]) return false;
        }
        return true;
    }

    private static byte[] readAll(File file) throws IOException {
        try (InputStream input = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.max(0, Math.min(file.length(), 64L << 20)));
            byte[] buffer = new byte[64 * 1024];
            for (int read; (read = input.read(buffer)) != -1; ) out.write(buffer, 0, read);
            return out.toByteArray();
        }
    }
}
