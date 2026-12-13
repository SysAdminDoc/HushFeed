/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;

/**
 * TikTok's message contacts file, {@code db_im_contact-<uid>}: one plain SQLite file per account,
 * holding everyone the account has a chat with. Hushfeed only ever reads it.
 */
public final class ImContacts {
    /**
     * Leaves the file alone when SQLite calls it corrupt. Android's default handler deletes a
     * database it can't read, and this one is TikTok's: a read that ran into a half-written page
     * or a file TikTok changed the format of would have wiped the account's contacts.
     */
    private static final DatabaseErrorHandler KEEP_FILE = database -> { };

    private ImContacts() {
    }

    /** Opens {@code file} read only. Throws a RuntimeException when it can't be read. */
    public static SQLiteDatabase openReadOnly(File file) {
        return SQLiteDatabase.openDatabase(file.getPath(), null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS, KEEP_FILE);
    }
}
