package app.morphe.extension.tiktok;

import android.database.sqlite.SQLiteDatabase;

/**
 * Loads Robolectric's native SQLite on the calling thread. The first database open in a test JVM
 * unpacks the native runtime (about 200 MB, into a robolectric-nativeruntime folder in the temp
 * folder) before it opens anything, which took 12 seconds on Windows. A test that waits on database
 * work with a deadline calls this in {@code @Before}, so the deadline times the work and not the
 * unpacking.
 */
public final class NativeSqlite {
    private NativeSqlite() {
    }

    public static void load() {
        SQLiteDatabase.create(null).close();
    }
}
