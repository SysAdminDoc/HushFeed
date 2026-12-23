/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.shared.Logger;

/**
 * Who TikTok has shown this account without a block (#550), so that a later answer saying they
 * block you is news. One row per person: the @handle, whether you've had anything to do with
 * them, and when. {@link BlockNotices} keeps the blocks themselves.
 *
 * <p>At most {@link #MAX_PEOPLE} rows on this phone. People who only went by in a feed or in the
 * comments go first, then the ones seen longest ago.</p>
 *
 * <p>Every call but {@link #news} opens the file, so it belongs off the main thread.</p>
 */
final class PeopleSeen {
    static final String DATABASE_NAME = "hushfeed_people_seen.db";
    private static final int DATABASE_VERSION = 1;
    /** Not final, so a test needn't write ten thousand rows. */
    static int maxPeople = 10_000;

    /** Who this process has written already, and whether as somebody you've dealt with. */
    private static final Map<String, Boolean> WRITTEN = new ConcurrentHashMap<>();
    private static final int MAX_WRITTEN = 5_000;

    @Nullable private static Database database;

    private PeopleSeen() {
    }

    /** False when this person is written already, so most answers cost no write at all. */
    static boolean news(String self, AnsweredPeople.Person person) {
        Boolean written = WRITTEN.get(self + ":" + person.uid);
        return written == null || person.dealtWith && !written;
    }

    /** Keeps {@code people}, none of whom block you. */
    static synchronized void saw(Context context, String self, List<AnsweredPeople.Person> people, long now) {
        if (people.isEmpty()) return;
        SQLiteDatabase db = open(context);
        db.beginTransaction();
        try {
            for (AnsweredPeople.Person person : people) {
                // What an earlier answer knew better stays: dealt with, and the @handle.
                Object[] values = {self, person.uid, person.handle == null ? "" : person.handle, self, person.uid,
                        person.dealtWith ? 1 : 0, self, person.uid, now};
                db.execSQL("INSERT OR REPLACE INTO seen (account, uid, handle, dealt_with, at) VALUES (?, ?, "
                        + "COALESCE(NULLIF(?, ''), (SELECT handle FROM seen WHERE account = ? AND uid = ?), ''), "
                        + "MAX(?, COALESCE((SELECT dealt_with FROM seen WHERE account = ? AND uid = ?), 0)), ?)", values);
            }
            db.execSQL("DELETE FROM seen WHERE rowid IN (SELECT rowid FROM seen ORDER BY dealt_with DESC, at DESC, rowid DESC LIMIT -1 OFFSET ?)",
                    new Object[]{maxPeople});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (WRITTEN.size() > MAX_WRITTEN) WRITTEN.clear();
        for (AnsweredPeople.Person person : people) {
            String key = self + ":" + person.uid;
            WRITTEN.put(key, person.dealtWith || Boolean.TRUE.equals(WRITTEN.get(key)));
        }
    }

    /** The @handle somebody was seen under, blank when the answer had none, or null when they never were. */
    @Nullable
    static synchronized String handle(Context context, String self, String uid) {
        try (Cursor row = open(context).rawQuery("SELECT handle FROM seen WHERE account = ? AND uid = ?", new String[]{self, uid})) {
            return row.moveToFirst() ? row.getString(0) : null;
        } catch (RuntimeException unreadable) {
            Logger.printException(() -> "Block notices: could not look up who was seen", unreadable);
            return null;
        }
    }

    /** Somebody who blocks you now, and whose note says so from here on. */
    static synchronized void forget(Context context, String self, String uid) {
        try {
            open(context).execSQL("DELETE FROM seen WHERE account = ? AND uid = ?", new Object[]{self, uid});
            WRITTEN.remove(self + ":" + uid);
        } catch (RuntimeException unwritable) {
            Logger.printException(() -> "Block notices: could not forget who was seen", unwritable);
        }
    }

    private static SQLiteDatabase open(Context context) {
        if (database == null) database = new Database(context);
        return database.getWritableDatabase();
    }

    /** Every person kept, the account's ID and theirs. */
    static synchronized List<String> allForTests(Context context) {
        List<String> all = new ArrayList<>();
        try (Cursor row = open(context).rawQuery("SELECT account, uid FROM seen ORDER BY uid", null)) {
            while (row.moveToNext()) all.add(row.getString(0) + ":" + row.getString(1));
        }
        return all;
    }

    static synchronized void clearForTests(Context context) {
        maxPeople = 10_000;
        WRITTEN.clear();
        if (database != null) database.close();
        database = null;
        context.deleteDatabase(DATABASE_NAME);
    }

    private static final class Database extends SQLiteOpenHelper {
        Database(Context context) {
            super(context, DATABASE_NAME, null, DATABASE_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS seen (account TEXT NOT NULL, uid TEXT NOT NULL, handle TEXT NOT NULL, "
                    + "dealt_with INTEGER NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (account, uid))");
            db.execSQL("CREATE INDEX IF NOT EXISTS seen_order ON seen (dealt_with, at)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            onCreate(db);
        }

        /** Going back to an older bundle is no reason to lose the list. The default here throws. */
        @Override
        public void onDowngrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            onCreate(db);
        }
    }
}
