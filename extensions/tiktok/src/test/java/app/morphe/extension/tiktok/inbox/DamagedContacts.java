/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;

/** A contacts file SQLite calls corrupt only once a query reaches its rows. */
public final class DamagedContacts {
    private DamagedContacts() {
    }

    /**
     * Overwrites every page after the first in a closed SQLite file and returns the new bytes.
     *
     * <p>Page one keeps the schema, so a query still prepares, and the rows' pages now start with
     * a type byte no SQLite page has, so the first step reports the file corrupt. That is the path
     * where Android hands the database to its error handler; a file whose header is already wrong
     * fails while the query prepares and never gets there.
     */
    public static byte[] damagePagesAfterTheFirst(File file) throws Exception {
        File wal = new File(file.getPath() + "-wal");
        assertFalse("the fixture's rows are still in the write-ahead log", wal.length() > 0);
        byte[] bytes = Files.readAllBytes(file.toPath());
        int pageSize = ((bytes[16] & 0xFF) << 8) | (bytes[17] & 0xFF);
        if (pageSize == 1) pageSize = 65536;
        assertTrue("the fixture has no page past the schema", bytes.length > pageSize);
        // Every page starts at a multiple of 256, so each one's type byte comes out as 7.
        for (int index = pageSize; index < bytes.length; index++) bytes[index] = (byte) (index * 31 + 7);
        Files.write(file.toPath(), bytes);
        return bytes;
    }
}
