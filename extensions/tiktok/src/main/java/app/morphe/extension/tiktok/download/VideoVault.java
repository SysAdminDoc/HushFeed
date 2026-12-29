/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import app.morphe.extension.shared.Logger;

/** A private, authenticated video file. Its title and length live in the encrypted header. */
final class VideoVault {
    private static final String KEY = "hushfeed.video.storage.v1";
    private static final int CHUNK = 256 * 1024;
    private static final int IV = 12;
    private static final int TAG = 16;

    private VideoVault() { }

    static synchronized SecretKey deviceKey() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY)) {
            SecretKey key = (SecretKey) store.getKey(KEY, null);
            if (key == null) throw new GeneralSecurityException("Video storage unavailable");
            return key;
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }

    /**
     * The device key when it's there, or null. Never makes one: a read that made a fresh key
     * would only fail to open what the old one sealed, and could hide that it went.
     */
    static synchronized SecretKey existingDeviceKey() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store.containsAlias(KEY) ? (SecretKey) store.getKey(KEY, null) : null;
    }

    static byte[] seal(SecretKey key, String purpose, byte[] input) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
        byte[] nonce = cipher.getIV();
        if (nonce.length != IV) throw new GeneralSecurityException("Invalid IV");
        byte[] body = cipher.doFinal(input);
        byte[] output = Arrays.copyOf(nonce, IV + body.length);
        System.arraycopy(body, 0, output, IV, body.length);
        return output;
    }

    static byte[] open(SecretKey key, String purpose, byte[] input) throws GeneralSecurityException {
        if (input.length < IV + TAG) throw new GeneralSecurityException("Missing header");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG * 8, input, 0, IV));
        cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
        return cipher.doFinal(input, IV, input.length - IV);
    }

    /** A fresh key per video keeps the keystore operation small. Authenticate each bounded chunk
     * separately, including its position. The header fixes the exact number and size of chunks. */
    static void store(File directory, SecretKey master, File source, String name)
            throws IOException, GeneralSecurityException {
        long length = source.length();
        if (length <= 0 || !MediaFileWriter.isPlainName(name)) throw new IOException("Invalid video");
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) throw new IOException("No vault");
        MediaBudget.checkDiskSpace(directory, length);
        File entry = new File(directory, UUID.randomUUID() + ".hfv");
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        SecretKey key = new SecretKeySpec(secret, "AES");
        ByteArrayOutputStream identity = new ByteArrayOutputStream();
        try (DataOutputStream header = new DataOutputStream(identity)) {
            header.write(secret);
            header.writeLong(length);
            header.writeUTF(MediaFileWriter.fitName(name));
        }
        byte[] sealed = seal(master, entry.getName(), identity.toByteArray());
        File part = File.createTempFile("vault-", ".part", directory);
        try {
            try (DataInputStream in = new DataInputStream(new FileInputStream(source));
                    FileOutputStream file = new FileOutputStream(part);
                    DataOutputStream out = new DataOutputStream(file)) {
                out.writeInt(sealed.length);
                out.write(sealed);
                for (long offset = 0; offset < length; offset += CHUNK) {
                    MediaBudget.checkStreamingDiskSpace(directory, null);
                    byte[] chunk = new byte[(int) Math.min(CHUNK, length - offset)];
                    in.readFully(chunk);
                    out.write(seal(key, Long.toString(offset), chunk));
                    MediaBudget.moved(null);
                }
                if (in.read() != -1) throw new IOException("Changed video");
                file.getFD().sync();
            }
            MediaBudget.check(null);
            if (entry.exists() || !part.renameTo(entry)) throw new IOException("Could not finish vault save");
        } finally {
            if (part.exists() && !part.delete()) Logger.printInfo(() -> "Could not clear an unfinished vault entry");
        }
    }

    /** Only an authenticated, complete export ever reaches the gallery publisher. */
    static String restore(File entry, SecretKey master, File temporary) throws IOException, GeneralSecurityException {
        try (DataInputStream in = new DataInputStream(new FileInputStream(entry))) {
            int size = in.readInt();
            if (size <= 0 || size > 2048) throw new IOException("Invalid vault header");
            byte[] sealed = new byte[size];
            in.readFully(sealed);
            DataInputStream header = new DataInputStream(new ByteArrayInputStream(open(master, entry.getName(), sealed)));
            byte[] secret = new byte[32];
            header.readFully(secret);
            SecretKey key = new SecretKeySpec(secret, "AES");
            long length = header.readLong();
            String name = header.readUTF();
            if (length <= 0 || !MediaFileWriter.isPlainName(name)) throw new IOException("Invalid video");
            File directory = temporary.getParentFile();
            MediaBudget.checkDiskSpace(directory, length);
            try (FileOutputStream out = new FileOutputStream(temporary)) {
                for (long offset = 0; offset < length; offset += CHUNK) {
                    MediaBudget.checkStreamingDiskSpace(directory, null);
                    byte[] chunk = new byte[IV + TAG + (int) Math.min(CHUNK, length - offset)];
                    in.readFully(chunk);
                    out.write(open(key, Long.toString(offset), chunk));
                }
                if (in.read() != -1) throw new IOException("Trailing video data");
            }
            return name;
        }
    }
}
