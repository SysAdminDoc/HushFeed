/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.shared.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Process;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Find the switch causing this: starts TikTok with some of the reader's switches resting, asks
 * whether the problem is gone, and narrows it down until one switch is left.
 *
 * <p>A resting setting answers what it answers while Hushfeed is paused ({@link Setting#get()}),
 * and only that setting does. Pausing the process and letting the others keep their values would
 * not do: many hooks ask {@link Setting#isPaused()} themselves and would all stand down. Saved
 * values never change, so dropping the search is all it takes to put everything back.
 *
 * <p>Which settings rest is decided once per process, before the first setting is read, as the
 * pause is. A search ends by itself when it can't be trusted any more: TikTok crashed, was
 * installed or patched again, started paused, or starts signed in to another account, whose
 * settings can be different ones (#864).
 *
 * <p>Like {@link AccountProfiles}, what runs at the start touches no setting, so no setting class
 * loads before there is a context.
 */
public final class SwitchSearch {
    /** The search under way. It belongs to the phone, so an account swap leaves it alone. */
    static final String STATE_KEY = "hushfeed_switch_search";
    /** What the last finished search found, for the diagnostic report and the bug form. */
    static final String RESULT_KEY = "hushfeed_switch_search_result";

    /** Why a search ended without an answer, for the one message that says so. */
    public enum Ended { NO, CRASH, CHANGED }

    private static final AtomicBoolean STARTED = new AtomicBoolean();
    private static volatile Set<String> resting = Collections.emptySet();
    @Nullable private static volatile SwitchSearch current;
    private static volatile Ended ended = Ended.NO;

    /**
     * The arithmetic. Numbered candidates are put in a row, and each question rests what was
     * found so far and everything up to some point in that row. Resting more never brings the
     * problem back, so there is one point where it goes away, and the candidate there is needed.
     *
     * <p>The first question rests every changed switch: a problem that stays through it isn't
     * theirs, and that's worth knowing after one restart rather than eight. Then come the ones
     * that are on by default. When the candidate found doesn't do it alone, the same search runs
     * again on what stands before it, which is how a pair is found.
     */
    static final class Halving {
        /** Candidates the reader changed, which lead the row, and all of them. */
        final int first, size;
        final List<Integer> found = new ArrayList<>();
        /** Resting this many left the problem there; -1 when what was found wasn't tried alone. */
        int still;
        /** Resting this many took it away, once {@link #seen} says an answer did. */
        int gone;
        boolean seen, over;
        int answered;

        Halving(int first, int size) {
            this.first = first;
            this.size = size;
            over = size == 0;
        }

        /** How many from the front of the row rest for the question being asked. */
        int asking() {
            if (!seen) return still < first ? first : size;
            return still < 0 ? 0 : (still + gone) >>> 1;
        }

        void answer(boolean problemGone) {
            if (over) return;
            int asked = asking();
            answered++;
            if (problemGone) {
                gone = asked;
                seen = true;
            } else {
                still = asked;
                if (!seen) {
                    over = asked == size;
                    return;
                }
            }
            if (gone > 0 && gone - still == 1) {
                found.add(gone - 1);
                gone = still;
                still = -1;
            }
            over = gone == 0;
        }

        /** About how many questions are left, this one included. */
        int left() {
            if (over) return 0;
            if (seen) return still < 0 ? 1 : bits(gone - still) + 1;
            int span = asking() - still;
            return span == 1 ? 1 : bits(span) + 2;
        }

        private static int bits(int span) {
            return 32 - Integer.numberOfLeadingZeros(span - 1);
        }
    }

    /** Settings that rest together: a switch, then the changed ones that do nothing without it. */
    private final List<List<String>> units;
    /** What the settings screen calls each unit's first setting. */
    private final Map<String, String> titles;
    final Halving halving;
    /** The account TikTok started signed in to, or null when it couldn't be read. */
    @Nullable private final String uid;
    private final long installed;
    /** The process asking now, so the next one can tell whether it crashed. */
    private int pid;
    private long started;

    private SwitchSearch(List<List<String>> units, Map<String, String> titles, Halving halving,
            @Nullable String uid, long installed) {
        this.units = units;
        this.titles = titles;
        this.halving = halving;
        this.uid = uid;
        this.installed = installed;
    }

    // region The start of a process

    /**
     * Decides what rests in this process. Runs once, at the first context or the first early
     * switch read, whichever comes first, after the starting account's settings are in place.
     */
    static void atProcessStart(@Nullable Context context) {
        if (context == null || !STARTED.compareAndSet(false, true)) return;
        try {
            SharedPreferences preferences = open(context);
            String saved = preferences.getString(STATE_KEY, null);
            if (saved == null) return;
            boolean main = Utils.isMainProcess(context);
            SwitchSearch search = read(saved);
            Ended why = search == null ? Ended.CHANGED : search.whyEnded(context, preferences);
            if (why != Ended.NO) {
                // Only the main process writes settings. Another one just rests nothing.
                if (!main) return;
                preferences.edit().remove(STATE_KEY).commit();
                ended = why;
                Logger.printInfo(() -> "Switch search: ended at start, " + why);
                return;
            }
            if (main) current = search;
            if (search.halving.over) return;
            resting = search.restingKeys();
            if (!main) return;
            search.pid = Process.myPid();
            search.started = System.currentTimeMillis();
            search.write(preferences);
            Logger.printInfo(() -> "Switch search: try " + search.step() + ", resting " + resting);
        } catch (RuntimeException | LinkageError failure) {
            // Never what stops TikTok from starting.
            Logger.printException(() -> "Switch search: could not read the search", failure);
        }
    }

    private Ended whyEnded(Context context, SharedPreferences preferences) {
        if (pid != 0 && HushfeedPause.crashed(context, pid, started)) return Ended.CRASH;
        if (preferences.getBoolean(EarlySwitch.PAUSED_KEY, false)
                || preferences.getBoolean(EarlySwitch.SAFE_MODE_KEY, false)) return Ended.CHANGED;
        File marker = HushfeedPause.markerFile(context);
        if (marker != null && marker.exists()) return Ended.CHANGED;
        if (installed != installedAt(context)) return Ended.CHANGED;
        String now = AccountProfiles.startUid(context);
        return uid != null && now != null && !uid.equals(now) ? Ended.CHANGED : Ended.NO;
    }

    /** Whether the setting saved under {@code key} rests in this process. */
    static boolean rests(String key) {
        return resting.contains(key);
    }

    /** Why the last search ended by itself at this start, once: asking takes the answer away. */
    public static Ended takeEnded() {
        Ended why = ended;
        ended = Ended.NO;
        return why;
    }

    // endregion

    // region The search

    /** The search under way in the main process, or null. */
    @Nullable
    public static SwitchSearch current() {
        return current;
    }

    /**
     * Starts a search. It asks its first question on the next start.
     *
     * @param changed the reader's own choices, which are tried first
     * @param others  the rest that are in effect, tried when the problem stays through those
     * @param titles  what the settings screen calls each setting, by key
     * @return false when none of them does anything now, or the search couldn't be saved.
     */
    public static boolean begin(Context context, List<Setting<?>> changed, List<Setting<?>> others,
            Map<String, String> titles) {
        List<List<String>> units = group(changed);
        int first = units.size();
        units.addAll(group(others));
        if (units.isEmpty()) return false;
        Map<String, String> named = new LinkedHashMap<>();
        for (List<String> unit : units) {
            String title = titles.get(unit.get(0));
            if (title != null) named.put(unit.get(0), title);
        }
        SwitchSearch search = new SwitchSearch(units, named, new Halving(first, units.size()),
                AccountProfiles.startUid(context), installedAt(context));
        if (!search.write(open(context))) return false;
        current = search;
        return true;
    }

    /**
     * The settings that are in effect, a switch with its own options as one: resting the switch
     * alone would leave an option on that a hook may read by itself.
     */
    static List<List<String>> group(List<Setting<?>> settings) {
        List<Setting<?>> taking = new ArrayList<>();
        for (Setting<?> setting : settings) {
            if (setting.canRest() && setting.isAvailable()) taking.add(setting);
        }
        Map<String, List<String>> units = new LinkedHashMap<>();
        for (Setting<?> setting : taking) {
            Setting<?> root = setting;
            // Options sit two or three deep. The bound is for a pair that names each other.
            for (int depth = 0; depth < 8; depth++) {
                Setting<?> parent = null;
                for (Setting<?> each : root.getParentSettings()) {
                    if (parent == null && taking.contains(each)) parent = each;
                }
                if (parent == null) break;
                root = parent;
            }
            List<String> unit = units.get(root.key);
            if (unit == null) {
                unit = new ArrayList<>();
                unit.add(root.key);
                units.put(root.key, unit);
            }
            if (setting != root) unit.add(setting.key);
        }
        return new ArrayList<>(units.values());
    }

    Set<String> restingKeys() {
        Set<String> keys = new HashSet<>();
        for (int index : halving.found) keys.addAll(units.get(index));
        for (int index = 0; index < halving.asking(); index++) keys.addAll(units.get(index));
        return keys;
    }

    /** Which question this is, from 1. */
    public int step() {
        return halving.answered + (halving.over ? 0 : 1);
    }

    /** About how many questions the whole search takes. */
    public int steps() {
        return halving.answered + halving.left();
    }

    /** Whether the last question is answered, and only {@link #finish} is left. */
    public boolean isOver() {
        return halving.over;
    }

    /**
     * Takes the answer to the question on screen.
     *
     * @return false when it couldn't be saved, and the same question stands.
     */
    public boolean answer(Context context, boolean problemGone) {
        halving.answer(problemGone);
        SharedPreferences preferences = open(context);
        if (!write(preferences)) {
            current = read(preferences.getString(STATE_KEY, null));
            return false;
        }
        if (halving.over) {
            String result = describe(new Date());
            preferences.edit().putString(RESULT_KEY, result).apply();
            Logger.printInfo(() -> "Switch search: " + result);
        }
        return true;
    }

    /** The settings that had to be off for the problem to go, empty when that never happened. */
    public List<String> foundKeys() {
        List<String> keys = new ArrayList<>();
        for (int index : halving.found) keys.add(units.get(index).get(0));
        return keys;
    }

    /** What the settings screen calls each of {@link #foundKeys()}, or its key when it has no row. */
    public List<String> foundTitles() {
        List<String> names = new ArrayList<>();
        for (String key : foundKeys()) {
            String title = titles.get(key);
            names.add(title == null ? key : title);
        }
        return names;
    }

    /** Turns off what the search found. The only thing here that changes a saved setting. */
    public boolean turnOffFound() {
        boolean saved = true;
        for (String key : foundKeys()) {
            Setting<?> setting = Setting.getSettingFromPath(key);
            if (setting != null) saved &= setting.saveResting();
        }
        return saved;
    }

    /** Drops the search: every setting answers its saved value again, hooks set up at start included after a restart. */
    public static void finish(Context context) {
        open(context).edit().remove(STATE_KEY).commit();
        current = null;
        resting = Collections.emptySet();
        Setting.restAgain();
    }

    /** What the last finished search found, in English by setting key, or null before the first. */
    @Nullable
    public static String lastResult(@Nullable Context context) {
        return context == null ? null : open(context).getString(RESULT_KEY, null);
    }

    private String describe(Date day) {
        StringBuilder text = new StringBuilder("Find the switch causing this, ")
                .append(new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(day)).append(": ");
        List<String> keys = foundKeys();
        if (keys.isEmpty()) text.append("none of ").append(units.size());
        for (int index = 0; index < keys.size(); index++) {
            if (index > 0) text.append(" and ");
            text.append(keys.get(index));
        }
        return text.append(" (").append(halving.answered)
                .append(halving.answered == 1 ? " restart)" : " restarts)").toString();
    }

    // endregion

    // region Saved form

    private boolean write(SharedPreferences preferences) {
        try {
            JSONArray groups = new JSONArray();
            for (List<String> unit : units) groups.put(new JSONArray(unit));
            JSONObject saved = new JSONObject()
                    .put("units", groups)
                    .put("titles", new JSONObject(titles))
                    .put("first", halving.first)
                    .put("found", new JSONArray(halving.found))
                    .put("still", halving.still)
                    .put("gone", halving.gone)
                    .put("seen", halving.seen)
                    .put("over", halving.over)
                    .put("answered", halving.answered)
                    .put("installed", installed)
                    .put("pid", pid)
                    .put("started", started);
            if (uid != null) saved.put("uid", uid);
            return preferences.edit().putString(STATE_KEY, saved.toString()).commit();
        } catch (JSONException impossible) {
            Logger.printException(() -> "Switch search: could not write the search", impossible);
            return false;
        }
    }

    /** The search {@code text} holds, or null when it can't be read whole. */
    @Nullable
    static SwitchSearch read(@Nullable String text) {
        if (text == null) return null;
        try {
            JSONObject saved = new JSONObject(text);
            List<List<String>> units = new ArrayList<>();
            JSONArray groups = saved.getJSONArray("units");
            for (int index = 0; index < groups.length(); index++) {
                JSONArray group = groups.getJSONArray(index);
                List<String> unit = new ArrayList<>();
                for (int at = 0; at < group.length(); at++) unit.add(group.getString(at));
                if (unit.isEmpty()) return null;
                units.add(unit);
            }
            Map<String, String> titles = new LinkedHashMap<>();
            JSONObject named = saved.getJSONObject("titles");
            for (List<String> unit : units) {
                if (named.has(unit.get(0))) titles.put(unit.get(0), named.getString(unit.get(0)));
            }
            Halving halving = new Halving(saved.getInt("first"), units.size());
            JSONArray found = saved.getJSONArray("found");
            for (int index = 0; index < found.length(); index++) halving.found.add(found.getInt(index));
            halving.still = saved.getInt("still");
            halving.gone = saved.getInt("gone");
            halving.seen = saved.getBoolean("seen");
            halving.over = saved.getBoolean("over");
            halving.answered = saved.getInt("answered");
            SwitchSearch search = new SwitchSearch(units, titles, halving,
                    saved.has("uid") ? saved.getString("uid") : null, saved.getLong("installed"));
            search.pid = saved.getInt("pid");
            search.started = saved.getLong("started");
            return search;
        } catch (JSONException unreadable) {
            return null;
        }
    }

    private static SharedPreferences open(Context context) {
        return context.getSharedPreferences(Setting.PREFERENCES_NAME, Context.MODE_PRIVATE);
    }

    /** When this TikTok was installed or last updated, or 0 when the system won't say. */
    private static long installedAt(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException | RuntimeException failure) {
            return 0;
        }
    }

    // endregion

    static void resetForTests() {
        STARTED.set(false);
        resting = Collections.emptySet();
        current = null;
        ended = Ended.NO;
        Setting.restAgain();
    }
}
