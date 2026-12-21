/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.seen;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.HashMap;
import java.util.Map;

/** Per-account reservations. All calls run on the same worker as writes to seen_videos. */
final class SeenCapacity {
    static final int TOTAL = 200_000;
    private static final int DEFAULT = SeenVideoHistory.MAX_RECORDS;
    private static final String OLDEST =
            " FROM seen_videos WHERE account=? ORDER BY last_seen_ms DESC, aid ASC LIMIT -1 OFFSET ?";

    private SeenCapacity() {}

    static void prepare(SQLiteDatabase db) {
        // Additive, so upgrading or going back doesn't move the history or change its format.
        db.execSQL("CREATE TABLE IF NOT EXISTS seen_capacity(account TEXT PRIMARY KEY, keep_rows INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS seen_newest ON seen_videos(account, last_seen_ms DESC, aid ASC)");
    }

    private static int assigned(SQLiteDatabase db, String account) {
        try (Cursor cursor = db.rawQuery("SELECT keep_rows FROM seen_capacity WHERE account=?", new String[]{account})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    static int selected(SQLiteDatabase db, String account) {
        return Math.max(DEFAULT, assigned(db, account));
    }

    /** Don't reserve space just for looking at an empty account. Claim it at the first write. */
    static int reserve(SQLiteDatabase db, String account) {
        int held = assigned(db, account);
        if (held > 0) return held;
        boolean own = !db.inTransaction();
        if (own) db.beginTransaction();
        try {
            boolean granted = assign(db, account, DEFAULT);
            if (own) db.setTransactionSuccessful();
            return granted ? DEFAULT : 0;
        } finally {
            if (own) db.endTransaction();
        }
    }

    /** No other account loses any rows. Existing records without a reservation count too. */
    static boolean assign(SQLiteDatabase db, String account, int limit) {
        db.execSQL("DELETE FROM seen_capacity WHERE keep_rows=? AND NOT EXISTS "
                        + "(SELECT 1 FROM seen_videos WHERE account=seen_capacity.account)",
                new Object[]{DEFAULT});
        try (Cursor cursor = db.rawQuery("SELECT SUM(held) FROM (SELECT account, MAX(n) AS held FROM ("
                + "SELECT account, keep_rows AS n FROM seen_capacity UNION ALL "
                + "SELECT account, COUNT(*) AS n FROM seen_videos GROUP BY account"
                + ") WHERE account<>? GROUP BY account)", new String[]{account})) {
            if (cursor.moveToFirst() && cursor.getLong(0) + limit > TOTAL && limit >= selected(db, account)) {
                return false;
            }
        }
        db.execSQL("INSERT OR REPLACE INTO seen_capacity(account, keep_rows) VALUES(?,?)",
                new Object[]{account, limit});
        return true;
    }

    static Map<String, Long> beyond(SQLiteDatabase db, String account, int limit) {
        Map<String, Long> rows = new HashMap<>();
        try (Cursor cursor = db.rawQuery("SELECT aid,last_seen_ms" + OLDEST,
                new String[]{account, String.valueOf(limit)})) {
            while (cursor.moveToNext()) rows.put(cursor.getString(0), cursor.getLong(1));
        }
        return rows;
    }

    /** The covering index delivers the same order as SeenEviction, including timestamp ties. */
    static void trim(SQLiteDatabase db, String account, int limit) {
        db.execSQL("DELETE FROM seen_videos WHERE rowid IN (SELECT rowid" + OLDEST + ")",
                new Object[]{account, limit});
    }
}
