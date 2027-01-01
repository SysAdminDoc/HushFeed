/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.shared.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.util.Xml;

import androidx.annotation.Nullable;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Separate Hushfeed settings for each TikTok account (#864).
 *
 * <p>Every setting still reads the one file it always has, {@link Setting#PREFERENCES_NAME}, and
 * that file holds one account's settings at a time. An account given its own settings keeps a full
 * copy in {@code hushfeed_account_<uid>}, and while an account's settings are in the live file the
 * shared ones wait in {@code hushfeed_account_global}. The index file says which accounts have their
 * own, their handles for the screens, and whose settings the live file holds.
 *
 * <p>Many settings are read once per process, so the swap happens as the process starts, before the
 * first setting is read, and the account TikTok is about to start signed in to decides. Switching
 * accounts inside TikTok doesn't restart it, so the settings screen offers that restart instead.
 *
 * <p>Everything here runs before Hushfeed has a context: it touches no setting, so no setting
 * class loads, and the names it uses are compile-time constants.
 */
public final class AccountProfiles {
    /** Which accounts have their own settings, their handles, and whose settings are live. */
    public static final String INDEX_NAME = "hushfeed_accounts";
    /** A copy's file is this followed by the account's numeric uid, or by {@link #GLOBAL}. */
    public static final String COPY_PREFIX = "hushfeed_account_";
    /** The shared settings, which every account without its own uses. */
    public static final String GLOBAL = "global";
    public static final String GLOBAL_COPY_NAME = COPY_PREFIX + GLOBAL;
    /** {@link #startUid} for a start nobody is signed in to. */
    public static final String SIGNED_OUT = "";

    /** Index: whose settings the live file holds, a uid or {@link #GLOBAL}. */
    static final String LIVE = "live";
    /** Index: the settings a swap is loading, set from just before the load until it's recorded. */
    static final String PENDING = "pending";
    /** Index: {@code own_<uid>} is there for each account with its own settings, holding its handle. */
    static final String OWN = "own_";
    /** In each copy: whose settings it holds, so a copy cut short or gone is never loaded. */
    static final String COPY_OF = "hushfeed_copy_of";

    /** TikTok's own account record, a plain preferences file (UserStore, LiteUserStore in Lite). */
    static final String TIKTOK_USER_FILE = "aweme_user";
    /** The account TikTok starts signed in to, "0" or empty when nobody is. */
    static final String TIKTOK_CURRENT_UID = "current_foreground_uid";

    /**
     * Keys in the live file that belong to the phone rather than to an account. A swap leaves them
     * where they are and no copy carries them; every other key follows the account. The index, the
     * launch-crash records, the safe-mode file, the crash and diagnostics buffers and the device
     * identity live in files of their own, which no swap touches.
     *
     * <p>The markers of one-time conversions of saved values (download paths, the ad split, the
     * AMOLED default) follow the account on purpose: a copy saved before a conversion ran still
     * holds the old values, and it needs its own marker missing so the conversion runs on it when
     * it's loaded.
     */
    static final Set<String> STAY_GLOBAL = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            // Safe mode and the Pause switch are how a phone stuck crashing gets TikTok back, and
            // HushfeedPause turns them off together. Switching account mustn't unpause a crash loop.
            EarlySwitch.SAFE_MODE_KEY,
            EarlySwitch.PAUSED_KEY,
            // A running timed diagnostics capture, and the salt that hashes ids in a report.
            "hushfeed_debug_capture",
            "diagnostic_report_salt",
            // When this install first ran, and the warning and confirmation it shows once.
            "morphe_last_time_app_was_launched",
            "morphe_check_environment_warnings_issued",
            "morphe_experimental_app_target_confirmed",
            // The page settings reopen on after a restart. The restart that swaps accounts notes it.
            "hushfeed_return_page",
            "hushfeed_return_at",
            // A search for the switch behind a problem, which ends when the account changes, and
            // what the last one found.
            SwitchSearch.STATE_KEY,
            SwitchSearch.RESULT_KEY)));

    private static final AtomicBoolean STARTED = new AtomicBoolean();
    /** The context the start was given, for the launch-crash keep-list, which has none. */
    @Nullable
    private static volatile Context startContext;

    private AccountProfiles() {
    }

    /**
     * Puts the settings of the account TikTok starts signed in to into the live file. Runs once,
     * at the process's first context or first early switch read, whichever comes first, and only
     * in the main process. When the account can't be read, nothing changes.
     */
    public static void atProcessStart(@Nullable Context context) {
        if (context == null || !STARTED.compareAndSet(false, true)) return;
        Context application = context.getApplicationContext();
        startContext = application != null ? application : context;
        try {
            if (!Utils.isMainProcess(context)) return;
            // Until an account has its own settings there is nothing to swap, or to read.
            if (!inUse(open(context, INDEX_NAME))) return;
            if (swapTo(context, startUid(context))) {
                Logger.printInfo(() -> "Account settings: the live settings are "
                        + (GLOBAL.equals(live(context)) ? "the shared ones" : "an account's own") + " now");
            }
        } catch (RuntimeException | LinkageError failure) {
            // Never what stops TikTok from starting. The live file stays as it was.
            Logger.printException(() -> "Account settings: could not switch at start", failure);
        }
    }

    /**
     * Saves the live settings into the copy of whoever they belong to and loads the copy of the
     * account [startUid] names, its own or the shared one. Null [startUid] changes nothing.
     *
     * @return whether the live file changed.
     */
    static boolean swapTo(Context context, @Nullable String startUid) {
        SharedPreferences index = open(context, INDEX_NAME);
        String pending = index.getString(PENDING, null);
        boolean changed = false;
        if (pending != null) {
            // A swap that stopped after saving what it took out. Loading again finishes it.
            if (!load(context, pending) || !settle(context, index, pending)) return false;
            changed = true;
        }
        if (startUid == null) return changed;
        String live = index.getString(LIVE, GLOBAL);
        String target = targetFor(index, startUid);
        if (target.equals(live)) return changed;
        // An account that gave its own settings up has nothing left to save.
        if (keepsOwn(index, live) && !save(context, live)) return false;
        if (!commit(index, index.edit().putString(PENDING, target))) return false;
        return load(context, target) && settle(context, index, target);
    }

    /**
     * Gives [uid] its own settings, starting from what the live file holds now. From then on what
     * changes while it's signed in is its own.
     */
    public static boolean turnOn(Context context, String uid, @Nullable String handle) {
        if (!isUid(uid)) return false;
        SharedPreferences index = open(context, INDEX_NAME);
        String live = index.getString(LIVE, GLOBAL);
        boolean sharedLive = GLOBAL.equals(live);
        if (sharedLive && !save(context, GLOBAL)) return false;
        if (!save(context, uid)) return false;
        SharedPreferences.Editor edit = index.edit().putString(OWN + uid, handle == null ? "" : handle);
        // The live file holds the shared settings, which are this account's copy now too, so it
        // becomes this account's without a restart.
        if (sharedLive) edit.putString(LIVE, uid);
        return commit(index, edit);
    }

    /**
     * Sends [uid] back to the shared settings and deletes its copy. When its settings are the live
     * ones, the next start loads the shared ones in their place.
     */
    public static boolean turnOff(Context context, String uid) {
        SharedPreferences index = open(context, INDEX_NAME);
        if (!commit(index, index.edit().remove(OWN + uid))) return false;
        delete(context, COPY_PREFIX + uid);
        return true;
    }

    /** Whether [uid] has its own settings. */
    public static boolean hasOwn(Context context, @Nullable String uid) {
        return uid != null && open(context, INDEX_NAME).contains(OWN + uid);
    }

    /** The handle saved for [uid], without the @, or null. */
    @Nullable
    public static String handle(Context context, @Nullable String uid) {
        if (uid == null) return null;
        String saved = open(context, INDEX_NAME).getString(OWN + uid, null);
        return saved == null || saved.isEmpty() ? null : saved;
    }

    /** Keeps [uid]'s handle current, for a screen that can't ask TikTok. Only for an account with its own. */
    public static void rememberHandle(Context context, @Nullable String uid, @Nullable String handle) {
        if (uid == null || handle == null || handle.isEmpty()) return;
        SharedPreferences index = open(context, INDEX_NAME);
        if (!index.contains(OWN + uid) || handle.equals(index.getString(OWN + uid, null))) return;
        index.edit().putString(OWN + uid, handle).apply();
    }

    /** Whose settings the live file holds: a uid, or {@link #GLOBAL}. */
    public static String live(Context context) {
        return open(context, INDEX_NAME).getString(LIVE, GLOBAL);
    }

    /**
     * What the next start loads with [uid] signed in, a uid or {@link #GLOBAL}, when that isn't
     * what the live file holds. Null when nothing is owed or [uid] is unknown.
     */
    @Nullable
    public static String owed(Context context, @Nullable String uid) {
        if (uid == null) return null;
        SharedPreferences index = open(context, INDEX_NAME);
        if (!inUse(index)) return null;
        String target = targetFor(index, uid);
        return target.equals(index.getString(LIVE, GLOBAL)) ? null : target;
    }

    /**
     * The account TikTok starts signed in to, from its own record: a uid, {@link #SIGNED_OUT}, or
     * null when the record can't be read. Read from the file rather than TikTok's account service,
     * which reads that same record through a class that loads once: asked before TikTok's start-up
     * has made it, the class would fail and stay broken, and TikTok couldn't sign in.
     */
    @Nullable
    public static String startUid(Context context) {
        File file = prefsFile(context, TIKTOK_USER_FILE);
        if (file == null) return null;
        // Android keeps the last whole file as .bak while it writes a new one, and reads that.
        File backup = new File(file.getPath() + ".bak");
        File source = backup.exists() ? backup : file;
        if (!source.exists()) return null;
        String uid;
        try (InputStream in = new FileInputStream(source)) {
            uid = readString(in, TIKTOK_CURRENT_UID);
        } catch (IOException | XmlPullParserException | RuntimeException unreadable) {
            Logger.printInfo(() -> "Account settings: TikTok's account record couldn't be read", unreadable);
            return null;
        }
        // TikTok reads a missing or empty uid as "0", nobody signed in.
        if (uid == null || uid.isEmpty() || "0".equals(uid)) return SIGNED_OUT;
        return isUid(uid) ? uid : null;
    }

    /**
     * The account copies on disk, by preferences name, for TikTok's launch-crash keep-list. Empty
     * when there's no context to find them through yet. Never throws: it runs inside TikTok's own
     * class initialiser, maybe in its crash handler.
     */
    public static String[] copyNamesOnDisk() {
        try {
            Context context = startContext;
            if (context == null) context = EarlySwitch.fromActivityThread();
            File index = context == null ? null : prefsFile(context, INDEX_NAME);
            File[] files = index == null ? null : index.getParentFile().listFiles();
            if (files == null) return new String[0];
            List<String> names = new ArrayList<>();
            for (File each : files) {
                String name = each.getName();
                if (!name.startsWith(COPY_PREFIX) || !name.endsWith(".xml")) continue;
                String profile = name.substring(COPY_PREFIX.length(), name.length() - ".xml".length());
                if (isUid(profile)) names.add(COPY_PREFIX + profile);
            }
            return names.toArray(new String[0]);
        } catch (Throwable unreadable) {
            return new String[0];
        }
    }

    /** A numeric TikTok uid, safe in a file name. */
    static boolean isUid(@Nullable String text) {
        if (text == null || text.isEmpty() || text.length() > 24) return false;
        for (int at = 0; at < text.length(); at++) {
            char each = text.charAt(at);
            if (each < '0' || each > '9') return false;
        }
        return !"0".equals(text);
    }

    /** Whether an account has its own settings, or the live file holds an account's. */
    public static boolean inUse(Context context) {
        return inUse(open(context, INDEX_NAME));
    }

    static boolean inUse(SharedPreferences index) {
        if (!GLOBAL.equals(index.getString(LIVE, GLOBAL)) || index.contains(PENDING)) return true;
        for (String key : index.getAll().keySet()) {
            if (key.startsWith(OWN)) return true;
        }
        return false;
    }

    private static String targetFor(SharedPreferences index, String uid) {
        return isUid(uid) && index.contains(OWN + uid) ? uid : GLOBAL;
    }

    private static boolean keepsOwn(SharedPreferences index, String profile) {
        return GLOBAL.equals(profile) || index.contains(OWN + profile);
    }

    /** Copies the live settings, without the phone's own keys, into [profile]'s copy. */
    static boolean save(Context context, String profile) {
        Map<String, ?> live = open(context, Setting.PREFERENCES_NAME).getAll();
        SharedPreferences copy = open(context, COPY_PREFIX + profile);
        SharedPreferences.Editor edit = copy.edit().clear();
        for (Map.Entry<String, ?> entry : live.entrySet()) {
            if (!STAY_GLOBAL.contains(entry.getKey())) put(edit, entry.getKey(), entry.getValue());
        }
        edit.putString(COPY_OF, profile);
        return commit(copy, edit);
    }

    /**
     * Replaces the live settings, all but the phone's own keys, with [profile]'s copy. A copy that's
     * gone or was cut short (TikTok's launch-crash cleanup deletes files it doesn't know) leaves the
     * live settings as they are, rather than putting every one back to its default.
     */
    static boolean load(Context context, String profile) {
        Map<String, ?> copy = open(context, COPY_PREFIX + profile).getAll();
        if (!profile.equals(copy.get(COPY_OF))) {
            Logger.printInfo(() -> "Account settings: no saved copy to load, the live settings stay");
            return true;
        }
        SharedPreferences live = open(context, Setting.PREFERENCES_NAME);
        SharedPreferences.Editor edit = live.edit();
        for (String key : live.getAll().keySet()) {
            if (!STAY_GLOBAL.contains(key)) edit.remove(key);
        }
        // A put after a remove of the same key wins, so a key in both ends with the copy's value.
        for (Map.Entry<String, ?> entry : copy.entrySet()) {
            String key = entry.getKey();
            if (!COPY_OF.equals(key) && !STAY_GLOBAL.contains(key)) put(edit, key, entry.getValue());
        }
        return commit(live, edit);
    }

    /** Records [profile] as the live one. The shared settings' copy goes once they're live again. */
    private static boolean settle(Context context, SharedPreferences index, String profile) {
        if (!commit(index, index.edit().putString(LIVE, profile).remove(PENDING))) return false;
        if (GLOBAL.equals(profile)) delete(context, GLOBAL_COPY_NAME);
        return true;
    }

    /**
     * Commits [edit] to [prefs]. A failed write puts back what [prefs] held, since Android keeps a
     * failed commit's change in memory and later reads would see it.
     */
    private static boolean commit(SharedPreferences prefs, SharedPreferences.Editor edit) {
        Map<String, ?> before = prefs.getAll();
        if (edit.commit()) return true;
        SharedPreferences.Editor back = prefs.edit().clear();
        for (Map.Entry<String, ?> entry : before.entrySet()) put(back, entry.getKey(), entry.getValue());
        back.commit();
        Logger.printInfo(() -> "Account settings: a settings file couldn't be written");
        return false;
    }

    private static void delete(Context context, String name) {
        open(context, name).edit().clear().commit();
        File file = prefsFile(context, name);
        if (file == null) return;
        //noinspection ResultOfMethodCallIgnored
        file.delete();
        //noinspection ResultOfMethodCallIgnored
        new File(file.getPath() + ".bak").delete();
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor edit, String key, Object value) {
        if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) edit.putInt(key, (Integer) value);
        else if (value instanceof Long) edit.putLong(key, (Long) value);
        else if (value instanceof Float) edit.putFloat(key, (Float) value);
        else if (value instanceof String) edit.putString(key, (String) value);
        else if (value instanceof Set) edit.putStringSet(key, (Set<String>) value);
    }

    private static SharedPreferences open(Context context, String name) {
        return context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    /** Where Android keeps the preferences file [name], or null when the app's folder is unknown. */
    @Nullable
    static File prefsFile(Context context, String name) {
        ApplicationInfo info = context.getApplicationInfo();
        if (info == null || info.dataDir == null) return null;
        return new File(new File(info.dataDir, "shared_prefs"), name + ".xml");
    }

    /** The text of the {@code <string>} saved under [key] in a preferences file, or null. */
    @Nullable
    static String readString(InputStream in, String key) throws IOException, XmlPullParserException {
        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(in, null);
        for (int event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            if (event == XmlPullParser.START_TAG && "string".equals(parser.getName())
                    && key.equals(parser.getAttributeValue(null, "name"))) {
                return parser.nextText();
            }
        }
        return null;
    }

    static void resetForTests() {
        STARTED.set(false);
        startContext = null;
    }
}
