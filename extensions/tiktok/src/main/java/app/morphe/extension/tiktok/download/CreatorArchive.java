/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.comment.AccountCountry;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.json.JSONArray;
import org.json.JSONObject;

/** Local subscriptions only. TikTok's public profile list supplies each post and its permissions. */
public final class CreatorArchive {
    /**
     * Every account's watches in one file. TikTok's launch-crash cleanup keeps a file by its exact
     * name, so a file named after the account could never be on the list.
     */
    public static final String WATCHES_NAME = "hushfeed_creator_watches";
    public static final String FOLDERS_NAME = "creator_folders";
    private static final int MAX_CREATORS = 20, MAX_PAGES = 5;
    static final String KEY = "creator archive";
    private static final long FIRST_CHECK_MS = 10_000;
    private static SharedPreferences options;
    private static Handler timer;
    private static final Runnable POLL = () -> Utils.runOnMainThreadNowOrLater(CreatorArchive::tick);
    // SharedPreferences retains listeners weakly. Keep this one even when polling is off.
    private static final SharedPreferences.OnSharedPreferenceChangeListener CHANGED = (store, key) -> {
        if (options == store && (key == null || Settings.WATCH_CREATORS.key.equals(key))) schedule(FIRST_CHECK_MS);
    };
    private static final AtomicBoolean QUEUED = new AtomicBoolean();

    private CreatorArchive() {}

    interface Pages {
        String load(String uid, String secure, String cursor) throws Exception;
    }

    interface Writer {
        MediaFileWriter.Saved save(Context app, JSONObject post, String folder) throws Exception;
    }

    private static boolean enabled() {
        return SettingsStatus.advancedDownloadsEnabled && Settings.WATCH_CREATORS.get();
    }

    private static boolean current(String owner) {
        return owner != null && enabled() && owner.equals(SignedInUser.id());
    }

    /** One account's watches, by the creator's id. */
    static final class Watches {
        private final SharedPreferences store;
        private final String prefix;

        private Watches(SharedPreferences store, String owner) {
            this.store = store;
            prefix = owner + ".";
        }

        Map<String, String> all() {
            Map<String, String> mine = new HashMap<>();
            for (Map.Entry<String, ?> entry : store.getAll().entrySet()) {
                if (entry.getKey().startsWith(prefix) && entry.getValue() instanceof String) {
                    mine.put(entry.getKey().substring(prefix.length()), (String) entry.getValue());
                }
            }
            return mine;
        }

        boolean contains(String uid) { return store.contains(prefix + uid); }

        String get(String uid) { return store.getString(prefix + uid, null); }

        void put(String uid, String value) { store.edit().putString(prefix + uid, value).apply(); }

        void remove(String uid) { store.edit().remove(prefix + uid).apply(); }
    }

    static Watches watches(Context app, String owner) {
        return new Watches(app.getSharedPreferences(WATCHES_NAME, Context.MODE_PRIVATE), owner);
    }

    /** Bind a tap to the account that opened the sheet, even across an account switch. */
    public static final class Button {
        private final String owner, uid, secure;
        private boolean watching;

        private Button(String owner, String uid, String secure, boolean watching) {
            this.owner = owner;
            this.uid = uid;
            this.secure = secure;
            this.watching = watching;
        }

        public String label() { return watching ? L10n.t("Stop watching") : L10n.t("Watch creator"); }

        public void tap(View button) {
            Context app = button.getContext().getApplicationContext();
            if (!current(owner)) return;
            if (!change(app, owner, uid, secure, !watching, System.currentTimeMillis() / 1000L)) {
                Utils.showToastShort(L10n.t("Stop watching a creator first"));
                return;
            }
            watching = !watching;
            if (button instanceof TextView) ((TextView) button).setText(label());
            if (watching) start();
        }
    }

    public static Button button(Object user) {
        if (user == null || !enabled()) return null;
        String owner = SignedInUser.id();
        String uid = Reflect.string(user, "getUid", "uid");
        if (owner == null || uid == null || owner.equals(uid) || !uid.matches("[0-9]{1,30}")) return null;
        boolean watched = watches(Utils.getContext(), owner).contains(uid);
        // A watched profile that became private must still offer Stop watching.
        if (!watched && (!Boolean.FALSE.equals(Reflect.readField(user, "isSecret"))
                || Boolean.TRUE.equals(Reflect.readField(user, "isPrivateAccount")))) return null;
        return new Button(owner, uid, Reflect.string(user, "getSecUid", "secUid"), watched);
    }

    static synchronized boolean change(Context app, String owner, String uid, String secure, boolean watch, long now) {
        if (!current(owner) || uid == null || !uid.matches("[0-9]{1,30}") || uid.equals(owner)) return false;
        Watches saved = watches(app, owner);
        if (!watch) {
            saved.remove(uid);
        } else if (!saved.contains(uid)) {
            if (saved.all().size() >= MAX_CREATORS) return false;
            try {
                // Only the lookup id and the time of the tap, never the profile or its posts.
                String value = new JSONObject().put("secure", secure == null ? "" : secure)
                        .put("since", now).put("token", UUID.randomUUID().toString()).toString();
                saved.put(uid, value);
            } catch (org.json.JSONException invalid) {
                return false;
            }
        }
        return true;
    }

    /** Called on the main thread at startup, even if the user has paused an existing watch list. */
    static void start() {
        if (!SettingsStatus.advancedDownloadsEnabled) return;
        SharedPreferences store = Setting.preferences.preferences;
        if (timer == null) timer = new Handler(Looper.getMainLooper());
        if (options != store) {
            if (options != null) options.unregisterOnSharedPreferenceChangeListener(CHANGED);
            options = store;
            store.registerOnSharedPreferenceChangeListener(CHANGED);
        }
        schedule(FIRST_CHECK_MS);
    }

    /** Replace the one pending check, including a long wait left over from before a switch change. */
    private static void schedule(long delay) {
        timer.removeCallbacks(POLL);
        if (enabled()) timer.postDelayed(POLL, delay);
    }

    static boolean foreground() {
        android.app.Activity activity = Utils.getVisibleActivity();
        return activity != null && !activity.isFinishing() && !activity.isDestroyed() && activity.hasWindowFocus();
    }

    private static void tick() {
        if (!enabled()) return;
        String owner = SignedInUser.id();
        Context app = Utils.getContext();
        boolean front = owner != null && app != null && foreground();
        if (front && !watches(app, owner).all().isEmpty() && QUEUED.compareAndSet(false, true)) {
            MediaJobScheduler.submit(KEY, KEY, () -> {
                if (!foreground()) return;
                sync(app, owner, (uid, secure, cursor) -> AccountCountry.publicPosts(uid, secure, cursor, 20),
                        CreatorArchive::write);
            }, () -> QUEUED.set(false));
        }
        schedule(front ? 30 * 60_000 : 60_000);
    }

    /** A separate folder for each signed-in account without putting the uid in a public path. */
    private static synchronized String directory(Context app, String owner, String handle) {
        SharedPreferences names = app.getSharedPreferences(FOLDERS_NAME, Context.MODE_PRIVATE);
        String name = names.getString(owner, null);
        if (name == null) {
            name = "Watch-" + UUID.randomUUID().toString().substring(0, 8);
            names.edit().putString(owner, name).apply();
        }
        return WholeProfileSave.folder(DownloadsPatch.getVideoDownloadPath() + "/" + name, handle);
    }

    private static MediaFileWriter.Saved write(Context app, JSONObject row, String folder) throws Exception {
        Object post = DramaEpisodes.reader().post(row.toString());
        if (!row.getString("aweme_id").equals(Reflect.string(post, "getAid", "aid"))) return null;
        PlayableVideo.checkMarkers(post);
        MediaFileWriter.Saved[] last = new MediaFileWriter.Saved[1];
        BatchSave.saveInto(app, post, last, Settings.DOWNLOAD_VIDEO_QUALITY.get(), folder);
        return last[0];
    }

    static int sync(Context app, String owner, Pages pages, Writer writer) {
        if (!current(owner) || !SaveNetwork.allowed()) return 0;
        Watches subscriptions = watches(app, owner);
        Map<String, String> snapshot = subscriptions.all();
        if (snapshot.isEmpty()) return 0;
        int total = 0;
        try (Receipts receipts = new Receipts(app)) {
            SQLiteDatabase db = receipts.getWritableDatabase();
            Set<String> prior = SavedVideoArchive.queryIds(app);
            for (Map.Entry<String, String> entry : snapshot.entrySet()) {
                if (!current(owner) || !SaveNetwork.allowed()) break;
                String uid = entry.getKey();
                String watch = entry.getValue();
                MediaBudget.Deadline budget = MediaBudget.deadline();
                MediaBudget.Guard original = budget.guard;
                budget.guard = () -> current(owner) && watch.equals(subscriptions.get(uid));
                try {
                    total += collect(app, db, owner, uid, watch, prior, pages, writer, budget);
                } catch (MediaBudget.StopException stop) {
                    break;
                } catch (Exception unavailable) {
                    Logger.printInfo(() -> "Creator archive will retry an unfinished profile");
                } finally {
                    budget.guard = original;
                }
            }
        } catch (RuntimeException unavailable) {
            Logger.printInfo(() -> "Creator archive storage unavailable");
        }
        return total;
    }

    private static int collect(Context app, SQLiteDatabase db, String owner, String uid, String watch,
                               Set<String> prior, Pages pages, Writer writer, MediaBudget.Deadline budget) throws Exception {
        JSONObject state = new JSONObject(watch);
        long since = state.getLong("since");
        String cursor = state.optString("cursor", "0");
        long latest = state.optLong("latest", since);
        String secure = state.getString("secure");
        Set<String> visited = new HashSet<>();
        int saved = 0;
        boolean complete = false;
        // A failed save holds back the time cutoff, never the next page. One timestamp
        // per watch covers failures across as many five-page passes as the scan needs.
        long retrySince = state.optLong("retrySince", Long.MAX_VALUE);
        for (int i = 0; i < MAX_PAGES && visited.add(cursor); i++) {
            MediaBudget.check(budget);
            if (!SaveNetwork.allowed()) return saved;
            JSONObject body;
            try {
                body = new JSONObject(pages.load(uid, secure, cursor));
            } catch (Exception unavailable) {
                return saved;
            }
            MediaBudget.check(budget);
            JSONArray rows = body.optJSONArray("aweme_list");
            if (body.optInt("status_code", -1) != 0 || rows == null) return saved;
            boolean newer = false;
            for (int index = 0; index < rows.length(); index++) {
                MediaBudget.check(budget);
                JSONObject row = rows.optJSONObject(index);
                if (row == null || row.optLong("create_time", 0) <= since) continue;
                newer = true;
                if (!available(row, uid)) continue;
                long created = row.getLong("create_time");
                latest = Math.max(latest, created);
                String id = row.getString("aweme_id");
                String handle = row.getJSONObject("author").getString("unique_id");
                if (Receipts.link(db, owner, id) != null || Receipts.evicted(db, owner, id)) continue;
                String link = DownloadDetails.publicLink(handle, id, row.optJSONObject("image_post_info") != null);
                MediaFileWriter.Saved file = null;
                if (!prior.contains(id)) {
                    try {
                        file = writer.save(app, row, directory(app, owner, handle));
                    } catch (MediaBudget.StopException stopped) {
                        throw stopped;
                    } catch (Exception unavailable) {
                        // Like a null result, the post can be retried from a fresh listing.
                    }
                    if (file == null) {
                        retrySince = Math.min(retrySince, created - 1);
                        continue;
                    }
                    saved++;
                }
                // Keep this even for a missing local file. A resync never recreates a deleted save.
                record(db, owner, uid, id, link, created, file, watches(app, owner));
            }
            if (!newer || body.optInt("has_more", -1) == 0) {
                complete = true;
                break;
            }
            String next = body.optString("max_cursor", "");
            if (!next.matches("[0-9]{1,22}") || visited.contains(next)) return saved;
            cursor = next;
        }
        MediaBudget.check(budget);
        // Leave an overlap for posts that arrive late or share a timestamp.
        if (complete) {
            state.put("since", Math.max(since, Math.min(latest - 86400, retrySince)));
            state.remove("retrySince");
            state.remove("latest");
            state.remove("cursor");
        } else {
            state.put("latest", latest).put("cursor", cursor);
            if (retrySince != Long.MAX_VALUE) state.put("retrySince", retrySince);
        }
        synchronized (CreatorArchive.class) {
            if (budget.guard.active()) watches(app, owner).put(uid, state.toString());
        }
        return saved;
    }

    private static boolean available(JSONObject row, String uid) {
        JSONObject author = row.optJSONObject("author");
        JSONObject status = row.optJSONObject("status");
        JSONObject control = row.optJSONObject("video_control");
        JSONObject video = row.optJSONObject("video");
        JSONObject photo = row.optJSONObject("image_post_info");
        return author != null && uid.equals(author.optString("uid"))
                && author.optString("unique_id", "").matches("[a-zA-Z0-9._]{1,64}")
                && (Boolean.FALSE.equals(author.opt("secret")) || "0".equals(author.optString("secret")))
                && !author.optBoolean("is_private_account") && !author.optBoolean("is_geo_blocked_profile")
                && !author.optBoolean("is_block") && !author.optBoolean("is_blocked")
                && !author.optBoolean("prevent_download") && !author.optBoolean("force_private_account")
                && row.optString("aweme_id", "").matches("[0-9]{1,30}")
                && row.optLong("create_time", 0) <= System.currentTimeMillis() / 1000L
                && status != null && status.optInt("private_status", -1) == 0
                && !status.optBoolean("is_delete", true) && status.optBoolean("allow_share")
                && !status.optBoolean("is_prohibited") && !status.optBoolean("in_reviewing")
                && control != null && control.optBoolean("allow_download")
                && control.optInt("prevent_download_type", 0) == 0 && !row.optBoolean("prevent_download")
                && !row.optBoolean("is_ads") && !row.optBoolean("is_sub_only_video")
                && !row.optBoolean("is_paid_content") && row.isNull("paid_content_info")
                && row.isNull("story_metadata") && row.optInt("story_type", 0) == 0
                && (video == null || !video.optBoolean("is_drm_source"))
                && (video != null || (photo != null && photo.optJSONArray("images") != null
                && photo.optJSONArray("images").length() > 0));
    }

    /** The private index stores canonical source links, never signed media URLs. */
    private static final class Receipts extends SQLiteOpenHelper {
        Receipts(Context app) {
            super(app, "hushfeed_creator_archive.db", null, 2);
        }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE posts(owner TEXT,aid TEXT,creator TEXT,link TEXT,created INTEGER,"
                    + "name TEXT,uri TEXT,path TEXT,PRIMARY KEY(owner,aid))");
            addHistory(db);
        }

        private static void addHistory(SQLiteDatabase db) {
            db.execSQL("CREATE INDEX IF NOT EXISTS received ON posts(owner)");
            db.execSQL("CREATE TABLE IF NOT EXISTS evictions(owner TEXT,aid TEXT,PRIMARY KEY(owner,aid))");
            db.execSQL("CREATE INDEX IF NOT EXISTS retired ON evictions(owner)");
        }

        @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion >= 2) return;
            boolean hadEvictions;
            try (Cursor row = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='evictions'", null)) {
                hadEvictions = row.moveToFirst();
            }
            if (hadEvictions) db.execSQL("ALTER TABLE evictions RENAME TO old_evictions");
            addHistory(db);
            if (hadEvictions) {
                db.execSQL("INSERT OR IGNORE INTO evictions(owner,aid) SELECT owner,aid FROM old_evictions");
                db.execSQL("DROP TABLE old_evictions");
            }
        }

        // An older page may still be in flight for this very creator. Only a matching
        // post id proves that an item was saved before, never its publication time.
        static boolean evicted(SQLiteDatabase db, String owner, String id) {
            try (Cursor row = db.rawQuery("SELECT 1 FROM evictions WHERE owner=? AND aid=?",
                    new String[]{owner, id})) {
                return row.moveToFirst();
            }
        }

        static String link(SQLiteDatabase db, String owner, String id) {
            try (Cursor row = db.rawQuery("SELECT link FROM posts WHERE owner=? AND aid=?", new String[]{owner, id})) {
                return row.moveToFirst() ? row.getString(0) : null;
            }
        }
    }

    private static void record(SQLiteDatabase db, String owner, String creator, String id, String link,
                               long created, MediaFileWriter.Saved file, Watches watched) {
        db.beginTransaction();
        try {
            db.execSQL("INSERT OR IGNORE INTO posts VALUES (?,?,?,?,?,?,?,?)", new Object[]{owner, id, creator, link,
                    created, file == null ? null : file.name, file == null || file.uri == null ? null : file.uri.toString(),
                    file == null || file.file == null ? null : file.file.getAbsolutePath()});
            // Bound by arrival order. A late continuation must retain its own receipt,
            // even if every other watch has newer posts.
            try (Cursor oldest = db.rawQuery("SELECT aid,creator FROM posts WHERE owner=? "
                    + "ORDER BY rowid DESC LIMIT 1 OFFSET ?", new String[]{owner, String.valueOf(SavedVideoArchive.LIMIT)})) {
                if (oldest.moveToFirst()) {
                    String aid = oldest.getString(0), uid = oldest.getString(1);
                    if (watched.contains(uid)) {
                        // Keep one more window of exact ids, without any names or file paths.
                        db.execSQL("INSERT OR IGNORE INTO evictions VALUES (?,?)", new Object[]{owner, aid});
                        db.execSQL("DELETE FROM evictions WHERE rowid IN (SELECT rowid FROM evictions "
                                + "WHERE owner=? ORDER BY rowid DESC LIMIT -1 OFFSET ?)",
                                new Object[]{owner, SavedVideoArchive.LIMIT});
                    }
                    db.delete("posts", "owner=? AND aid=?", new String[]{owner, aid});
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** The shared already-saved check can see this account's files, with no global archive rows. */
    static MediaFileWriter.Saved saved(Context app, String id) {
        if (!enabled()) return null;
        String owner = SignedInUser.id();
        if (owner == null || !app.getDatabasePath("hushfeed_creator_archive.db").exists()) return null;
        try (Receipts cache = new Receipts(app);
             Cursor row = cache.getReadableDatabase().rawQuery(
                     "SELECT name,uri,path FROM posts WHERE owner=? AND aid=?", new String[]{owner, id})) {
            if (!row.moveToFirst() || row.isNull(0) || !current(owner)) return null;
            return new MediaFileWriter.Saved(row.getString(0), row.isNull(1) ? null : Uri.parse(row.getString(1)),
                    row.isNull(2) ? null : new File(row.getString(2)));
        }
    }

    static String receipt(Context app, String owner, String id) {
        if (!current(owner)) return null;
        try (Receipts cache = new Receipts(app)) {
            return Receipts.link(cache.getReadableDatabase(), owner, id);
        }
    }
}
