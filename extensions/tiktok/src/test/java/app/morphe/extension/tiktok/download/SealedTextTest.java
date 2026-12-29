/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** A saved secret sealed with the device key: never the typed text, opened only for its purpose. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class SealedTextTest {
    private SealedText.Keys original;
    private SecretKey key;
    private boolean keyGone;
    private int made;

    @Before public void setUp() throws Exception {
        original = SealedText.keys;
        // Robolectric has no Android Keystore, so a software AES key stands in for the device one.
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        key = generator.generateKey();
        SealedText.keys = new SealedText.Keys() {
            @Override public SecretKey create() {
                made++;
                return key;
            }

            @Override public SecretKey existing() {
                return keyGone ? null : key;
            }
        };
    }

    @After public void tearDown() {
        SealedText.keys = original;
    }

    @Test public void aSealedValueHoldsNoneOfTheTextAndOpensForItsOwnPurposeOnly() throws Exception {
        String sealed = SealedText.seal("network proxy password", "s3cret-pass");
        assertTrue(sealed, SealedText.isSealed(sealed));
        assertFalse(sealed, sealed.contains("s3cret"));
        assertNotEquals("two seals of one text look alike", sealed, SealedText.seal("network proxy password", "s3cret-pass"));
        assertEquals("s3cret-pass", SealedText.unseal("network proxy password", sealed));
        try {
            SealedText.unseal("webdav", sealed);
            fail("a value sealed for the proxy opened as another setting");
        } catch (IOException expected) {
            // The purpose is the authenticated data.
        }
    }

    @Test public void emptyAndPlainValuesPassThroughAndOpeningNeverMakesAKey() throws Exception {
        assertEquals("", SealedText.seal("network proxy password", ""));
        assertEquals("an older version's plain value reads as it is",
                "old-plain", SealedText.unseal("network proxy password", "old-plain"));
        String sealed = SealedText.seal("network proxy password", "pw");
        assertEquals(1, made);
        keyGone = true;
        try {
            SealedText.unseal("network proxy password", sealed);
            fail("a value opened with its key gone");
        } catch (IOException expected) {
            assertEquals("opening made a key", 1, made);
        }
    }
}
