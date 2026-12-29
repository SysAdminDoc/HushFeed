/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.util.Base64;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

import javax.crypto.SecretKey;

/**
 * A saved secret sealed with the phone's Android Keystore key, the one the locked video copies
 * and the WebDAV sign-in use, for a setting kept in TikTok's preferences file.
 *
 * <p>The stored form is {@value #PREFIX} and the Base64 of {@link VideoVault#seal}'s output, with
 * the purpose as its authenticated data, so a value sealed for one setting doesn't open as
 * another. Opening never makes a key: when the key is gone the value can't be read, and it stays
 * stored as it was for the reader to type again.
 */
public final class SealedText {
    public static final String PREFIX = "sealed1:";

    /** The key, made when sealing needs one and only looked up when opening. Tests put their own in. */
    interface Keys {
        SecretKey create() throws GeneralSecurityException, IOException;

        @Nullable
        SecretKey existing() throws GeneralSecurityException, IOException;
    }

    static volatile Keys keys = new Keys() {
        @Override public SecretKey create() throws GeneralSecurityException, IOException {
            return VideoVault.deviceKey();
        }

        @Override public SecretKey existing() throws GeneralSecurityException, IOException {
            return VideoVault.existingDeviceKey();
        }
    };

    private SealedText() {
    }

    public static boolean isSealed(@Nullable String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }

    /** The stored form of {@code plain}. Empty stays empty. Throws when the keystore won't seal it. */
    public static String seal(String purpose, String plain) throws IOException {
        if (plain == null || plain.isEmpty()) return "";
        try {
            byte[] sealed = VideoVault.seal(keys.create(), purpose, plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.encodeToString(sealed, Base64.NO_WRAP);
        } catch (GeneralSecurityException | RuntimeException failure) {
            throw new IOException("Could not seal the " + purpose, failure);
        }
    }

    /** What a stored value holds. One that isn't sealed is handed back as it is. */
    public static String unseal(String purpose, @Nullable String stored) throws IOException {
        if (stored == null) return "";
        if (!isSealed(stored)) return stored;
        try {
            SecretKey key = keys.existing();
            if (key == null) throw new IOException("The key for the " + purpose + " is gone");
            byte[] plain = VideoVault.open(key, purpose,
                    Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP));
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException failure) {
            throw new IOException("Could not open the " + purpose, failure);
        }
    }
}
