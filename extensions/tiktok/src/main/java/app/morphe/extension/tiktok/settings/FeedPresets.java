/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.SettingsJson;
import app.morphe.extension.tiktok.wellbeing.BudgetChanges;
import app.morphe.extension.tiktok.wellbeing.SessionBudget;

/**
 * Feed presets (#685): named sets of settings put on top of the ones you have. Only a preset's own
 * settings change, only those a page in this build shows (a patch left out has no row, so nothing
 * changes out of sight), and the preview lists each change before it's made. Viewer, Privacy,
 * Creator and Research come built in. Save current settings as a preset keeps every setting that
 * differs from its default under a name, and a preset travels as a small JSON file.
 *
 * <p>No preset carries what {@link #leftOut} names: the SIM and region spoofs, the network proxy,
 * scheduled posts, LIVE auto tap, or anything a settings backup leaves out. Those change what
 * TikTok's servers receive or act on their own, so each stays a choice made on its own page. A
 * saved or imported preset drops them. A locked day's screen time budget holds its switches still,
 * the way a restore does.
 */
public final class FeedPresets {
    /** The phone's own presets. */
    public static final String PREFS_NAME = "hushfeed_presets";
    static final String SAVED_KEY = "saved";
    /** What a preset file says it is. */
    public static final String FORMAT = "hushfeed-preset";
    static final int SCHEMA = 1;
    public static final int MAX_SAVED = 20;
    public static final int MAX_NAME = 40;
    public static final int MAX_FILE_BYTES = 256 * 1024;

    /** One preset: a name and the value each of its settings takes. */
    public static final class Preset {
        /** A built-in preset's English name, which the screen translates, or the name it was saved under. */
        public final String name;
        public final boolean builtIn;
        /** Setting key to the value it takes, in the setting's own type. */
        final Map<String, Object> values;

        Preset(String name, boolean builtIn, Map<String, Object> values) {
            this.name = name;
            this.builtIn = builtIn;
            this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }

        public int size() {
            return values.size();
        }

        /** The keys this preset sets, in its own order. */
        public Set<String> keys() {
            return values.keySet();
        }

        @Nullable
        public Object valueOf(String key) {
            return values.get(key);
        }
    }

    /** One setting a preset would change, from what it holds now to what the preset gives it. */
    public static final class Change {
        public final Setting<?> setting;
        public final Object from;
        public final Object to;

        Change(Setting<?> setting, Object from, Object to) {
            this.setting = setting;
            this.from = from;
            this.to = to;
        }
    }

    /** What applying changed, for the restart row, the banner and Undo. */
    public static final class Result {
        /**
         * Every setting the preset changed, with the value it had before. A budget setting whose
         * change waits for the next day is in here too, still holding that value.
         */
        public final Map<Setting<?>, Object> previousValues;
        /** The settings in {@link #previousValues} whose saved value was left alone for now. */
        final Set<Setting<?>> waiting;

        Result(Map<Setting<?>, Object> previousValues, Set<Setting<?>> waiting) {
            this.previousValues = Collections.unmodifiableMap(new LinkedHashMap<>(previousValues));
            this.waiting = Collections.unmodifiableSet(new LinkedHashSet<>(waiting));
        }

        public int changedCount() {
            return previousValues.size();
        }
    }

    /** A preset read from a file, and how many of its settings were dropped. */
    public static final class Imported {
        public final Preset preset;
        public final int leftOut;

        Imported(Preset preset, int leftOut) {
            this.preset = preset;
            this.leftOut = leftOut;
        }
    }

    /** Why a preset file was refused, in words the screen shows. */
    public static final class RejectedFile extends IOException {
        public final String reason;

        public RejectedFile(String reason) {
            super(reason);
            this.reason = reason;
        }
    }

    private FeedPresets() {
    }

    /**
     * The settings no preset carries, by key: they change what TikTok's servers receive or act on
     * their own (spoofs, the proxy, scheduled posts, LIVE auto tap), or send comments to another
     * company (the translation service, #852). Settings a backup leaves out
     * are refused too, by {@link #allowed}.
     */
    static Set<String> leftOut() {
        Setting<?>[] settings = {
                Settings.SIM_SPOOF, Settings.SIM_SPOOF_ISO, Settings.SIM_SPOOF_TIME_ZONE,
                Settings.SIMSPOOF_MCCMNC, Settings.SIMSPOOF_OP_NAME, Settings.SIM_SPOOF_PRESETS,
                Settings.SIM_SPOOF_FEED_REAL, Settings.SIM_SPOOF_KEEP_NETWORK,
                Settings.REGION_SPOOF, Settings.REGION_STORE_SPOOF, Settings.REGION_REQUEST_SPOOF,
                Settings.DISABLE_QUIC, Settings.NETWORK_PROXY, Settings.NETWORK_PROXY_TYPE, Settings.NETWORK_PROXY_HOST,
                Settings.NETWORK_PROXY_PORT, Settings.NETWORK_PROXY_USER, Settings.NETWORK_PROXY_PASSWORD,
                Settings.SCHEDULE_POSTS, Settings.LIVE_AUTO_TAP, Settings.LIVE_AUTO_TAP_RATE,
                Settings.COMMENT_TRANSLATION_SERVICE, Settings.COMMENT_TRANSLATION_KEY,
                Settings.COMMENT_TRANSLATION_BASE_URL, Settings.COMMENT_TRANSLATION_MODEL,
        };
        Set<String> keys = new HashSet<>();
        for (Setting<?> setting : settings) keys.add(setting.key);
        return keys;
    }

    /** Whether a preset may carry this setting. */
    static boolean allowed(@Nullable Setting<?> setting) {
        return setting != null && setting.includeWithImportExport && !leftOut().contains(setting.key)
                && kindOf(setting.defaultValue) != null;
    }

    /** The four built in, in the order the list shows them. */
    public static List<Preset> builtIns() {
        List<Preset> presets = new ArrayList<>();
        // A clean feed: no ads or paid promotion, Shop, LIVE or coins, the best picture and
        // captions kept.
        presets.add(builtIn("Viewer",
                Settings.REMOVE_ADS, true,
                Settings.HIDE_CREATOR_COMMISSION, true,
                Settings.HIDE_PAID_PARTNERSHIP, true,
                Settings.HIDE_PROMOTIONAL_MUSIC, true,
                Settings.SKIP_SPLASH_AD, true,
                Settings.HIDE_SHOP, true,
                Settings.HIDE_SEARCH_SHOP, true,
                Settings.HIDE_INBOX_SHOP, true,
                Settings.HIDE_LIVE, true,
                Settings.HIDE_HOMEPAGE_COIN, true,
                Settings.HIDE_COIN_PURCHASES, true,
                Settings.PLAYBACK_QUALITY, "highest",
                Settings.KEEP_CAPTIONS_AVAILABLE, true));
        // What you watch, read and type stays yours, and so does what's on the phone.
        presets.add(builtIn("Privacy",
                Settings.GHOST_MODE, true,
                Settings.GHOST_HIDE_ONLINE_STATUS, true,
                Settings.GHOST_HIDE_STORY_VIEWS, true,
                Settings.GHOST_HIDE_PROFILE_VISITS, true,
                Settings.GHOST_HIDE_TYPING, true,
                Settings.HIDE_READ_RECEIPTS, true,
                Settings.DISABLE_ANALYTICS, true,
                Settings.STOP_AI_PROFILING, true,
                Settings.BLOCK_CONTACT_LIST, true,
                Settings.BLOCK_INSTALLED_APPS, true,
                Settings.BLOCK_LOCATION, true,
                Settings.BLOCK_CLIPBOARD_READS, true,
                Settings.BLOCK_ADVERTISING_ID, true,
                BaseSettings.SANITIZE_SHARING_LINKS, true));
        // Pacing for your own account, and the numbers behind it.
        presets.add(builtIn("Creator",
                Settings.COUNT_LIKES_FOLLOWS, true,
                Settings.DAILY_LIKE_LIMIT, "500",
                Settings.DAILY_FOLLOW_LIMIT, "200",
                Settings.LIKE_FOLLOW_WAIT, "2",
                Settings.COUNT_COMMENTS, true,
                Settings.ASK_BEFORE_ACTIONS, true,
                Settings.SHOW_EXACT_COUNTS, true,
                Settings.ACCOUNT_FACTS, true,
                Settings.FOLLOW_LIST_EXPORT_BUTTON, true,
                Settings.DOWNLOAD_DETAILS, true,
                Settings.DOWNLOAD_DETAILS_JSON, true));
        // Where and when: countries, dates and exact numbers, and saves that keep the details.
        presets.add(builtIn("Research",
                Settings.SHOW_AUTHOR_REGION, true,
                Settings.REGION_AS_FLAG, true,
                Settings.COUNTRY_DATE_UNDER_CAPTION, true,
                Settings.SHOW_COMMENTER_REGION, true,
                Settings.COUNTRY_ON_PROFILES, true,
                Settings.ALWAYS_SHOW_PUBLISH_DATE, true,
                Settings.ACCOUNT_FACTS, true,
                Settings.SHOW_EXACT_COUNTS, true,
                Settings.DOWNLOAD_DETAILS, true,
                Settings.DOWNLOAD_DETAILS_JSON, true,
                Settings.DOWNLOAD_TAGS, true));
        return presets;
    }

    private static Preset builtIn(String name, Object... pairs) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int index = 0; index + 1 < pairs.length; index += 2) {
            values.put(((Setting<?>) pairs[index]).key, pairs[index + 1]);
        }
        return new Preset(name, true, values);
    }

    // ---- Saved presets ----------------------------------------------------------------------

    /** The presets saved on this phone, oldest first. A damaged entry is skipped. */
    public static List<Preset> saved() {
        List<Preset> presets = new ArrayList<>();
        SharedPreferences prefs = prefs();
        if (prefs == null) return presets;
        String text = prefs.getString(SAVED_KEY, "");
        if (text == null || text.isEmpty()) return presets;
        try {
            JSONArray array = new JSONArray(text);
            for (int index = 0; index < array.length() && presets.size() < MAX_SAVED; index++) {
                JSONObject entry = array.optJSONObject(index);
                if (entry == null) continue;
                String name = cleanName(entry.optString("name", ""));
                JSONObject settings = entry.optJSONObject("settings");
                if (name.isEmpty() || settings == null) continue;
                Map<String, Object> values = new LinkedHashMap<>();
                readValues(settings, values);
                if (!values.isEmpty()) presets.add(new Preset(name, false, values));
            }
        } catch (JSONException damaged) {
            Logger.printException(() -> "Saved presets are unreadable", damaged);
        }
        return presets;
    }

    /** The saved preset with this name, case aside, or null. */
    @Nullable
    public static Preset savedNamed(String name) {
        String wanted = cleanName(name).toLowerCase(Locale.ROOT);
        for (Preset preset : saved()) {
            if (preset.name.toLowerCase(Locale.ROOT).equals(wanted)) return preset;
        }
        return null;
    }

    /**
     * Keeps a preset on this phone, in place of one with the same name. False when the phone
     * already keeps {@link #MAX_SAVED} others or the write failed.
     */
    public static synchronized boolean save(Preset preset) {
        SharedPreferences prefs = prefs();
        if (prefs == null || preset.values.isEmpty()) return false;
        List<Preset> presets = new ArrayList<>();
        boolean replaced = false;
        for (Preset kept : saved()) {
            if (kept.name.equalsIgnoreCase(preset.name)) {
                presets.add(new Preset(preset.name, false, preset.values));
                replaced = true;
            } else {
                presets.add(kept);
            }
        }
        if (!replaced) {
            if (presets.size() >= MAX_SAVED) return false;
            presets.add(new Preset(preset.name, false, preset.values));
        }
        return write(prefs, presets);
    }

    /** Removes the saved preset with this name. False when there's none or the write failed. */
    public static synchronized boolean delete(String name) {
        SharedPreferences prefs = prefs();
        if (prefs == null) return false;
        List<Preset> presets = saved();
        boolean removed = false;
        for (Iterator<Preset> each = presets.iterator(); each.hasNext(); ) {
            if (each.next().name.equalsIgnoreCase(name)) {
                each.remove();
                removed = true;
            }
        }
        return removed && write(prefs, presets);
    }

    private static boolean write(SharedPreferences prefs, List<Preset> presets) {
        try {
            JSONArray array = new JSONArray();
            for (Preset preset : presets) {
                array.put(new JSONObject().put("name", preset.name).put("settings", valuesJson(preset)));
            }
            return prefs.edit().putString(SAVED_KEY, array.toString()).commit();
        } catch (JSONException failure) {
            Logger.printException(() -> "Could not write the saved presets", failure);
            return false;
        }
    }

    /**
     * The settings that differ from their defaults now, under a name: what Save current settings
     * as a preset keeps. Typed lists come along, since a preset is yours until you share it.
     */
    public static Preset fromCurrent(String name) {
        Settings.REGION_SPOOF.get(); // Loads every setting.
        Map<String, Object> values = new LinkedHashMap<>();
        for (Setting<?> setting : Setting.allLoadedSettings()) {
            if (!allowed(setting)) continue;
            Object value = setting.savedValue();
            if (Objects.equals(value, setting.defaultValue)) continue;
            Object kept = value instanceof Enum<?> ? ((Enum<?>) value).name() : value;
            values.put(setting.key, kept);
        }
        return new Preset(cleanName(name), false, values);
    }

    /** The same settings under another name, as a preset of the phone's own. */
    public static Preset renamed(Preset preset, String name) {
        return new Preset(cleanName(name), false, preset.values);
    }

    /** A typed name as a preset keeps it: one line, trimmed, at most {@link #MAX_NAME} characters. */
    public static String cleanName(@Nullable String name) {
        if (name == null) return "";
        String line = name.replaceAll("[\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
        return line.length() > MAX_NAME ? line.substring(0, MAX_NAME).trim() : line;
    }

    // ---- Files ------------------------------------------------------------------------------

    /** The preset as a file anyone can import. */
    public static String toFile(Preset preset) throws JSONException {
        return new JSONObject()
                .put("format", FORMAT)
                .put("schema", SCHEMA)
                .put("name", preset.name)
                .put("settings", valuesJson(preset))
                .toString(2) + "\n";
    }

    /**
     * A preset from a file. Settings this build doesn't have, that a preset may not carry, or whose
     * value is the wrong kind are dropped and counted. Refused when it isn't a preset file at all or
     * nothing in it is left.
     */
    public static Imported fromFile(@Nullable String text) throws RejectedFile {
        if (text == null || text.getBytes(StandardCharsets.UTF_8).length > MAX_FILE_BYTES) {
            throw new RejectedFile("That file is too large to be a preset");
        }
        JSONObject root;
        try {
            root = SettingsJson.parseObject(text);
        } catch (JSONException | IOException unreadable) {
            throw new RejectedFile("That file isn't a Hushfeed preset");
        }
        if (!FORMAT.equals(root.optString("format"))) {
            throw new RejectedFile("That file isn't a Hushfeed preset");
        }
        Object schema = root.opt("schema");
        if (schema != null && (!(schema instanceof Number) || ((Number) schema).intValue() > SCHEMA)) {
            throw new RejectedFile("That preset is from a newer Hushfeed. Update Hushfeed, then import it again.");
        }
        JSONObject settings = root.optJSONObject("settings");
        if (settings == null) throw new RejectedFile("That file isn't a Hushfeed preset");
        Map<String, Object> values = new LinkedHashMap<>();
        int dropped = readValues(settings, values);
        if (values.isEmpty()) throw new RejectedFile("Nothing in that preset can be changed here");
        String name = cleanName(root.optString("name", ""));
        if (name.isEmpty()) name = "Imported";
        return new Imported(new Preset(name, false, values), dropped);
    }

    private static JSONObject valuesJson(Preset preset) throws JSONException {
        JSONObject settings = new JSONObject();
        for (Map.Entry<String, Object> entry : preset.values.entrySet()) {
            settings.put(entry.getKey(), entry.getValue());
        }
        return settings;
    }

    /** Copies the settings a preset may carry into {@code values}, and answers how many it dropped. */
    private static int readValues(JSONObject settings, Map<String, Object> values) {
        Settings.REGION_SPOOF.get(); // Loads every setting.
        int dropped = 0;
        for (Iterator<String> keys = settings.keys(); keys.hasNext(); ) {
            String key = keys.next();
            Setting<?> setting = Setting.getSettingFromPath(key);
            Object value = allowed(setting) ? typed(setting, settings.opt(key)) : null;
            if (value == null) dropped++;
            else values.put(key, value);
        }
        return dropped;
    }

    /** The kinds of value a preset can hold, by a setting's default; null for any other kind. */
    @Nullable
    private static Class<?> kindOf(Object defaultValue) {
        if (defaultValue instanceof Boolean || defaultValue instanceof String || defaultValue instanceof Integer
                || defaultValue instanceof Long || defaultValue instanceof Float || defaultValue instanceof Enum<?>) {
            return defaultValue.getClass();
        }
        return null;
    }

    /** {@code raw} as the setting's own type, or null when it can't be. */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    static Object typed(Setting<?> setting, @Nullable Object raw) {
        Object fallback = setting.defaultValue;
        if (raw == null || raw == JSONObject.NULL) return null;
        if (fallback instanceof Boolean) return raw instanceof Boolean ? raw : null;
        if (fallback instanceof String) return raw instanceof String ? raw : null;
        if (fallback instanceof Enum<?>) {
            if (!(raw instanceof String)) return null;
            try {
                return Enum.valueOf(((Enum) fallback).getDeclaringClass(), (String) raw);
            } catch (IllegalArgumentException unknown) {
                return null;
            }
        }
        if (!(raw instanceof Number)) return null;
        Number number = (Number) raw;
        if (fallback instanceof Float) {
            float value = number.floatValue();
            return Float.isNaN(value) || Float.isInfinite(value) ? null : value;
        }
        double exact = number.doubleValue();
        if (exact != Math.rint(exact)) return null;
        if (fallback instanceof Integer) {
            return exact < Integer.MIN_VALUE || exact > Integer.MAX_VALUE ? null : number.intValue();
        }
        if (fallback instanceof Long) return number.longValue();
        return null;
    }

    // ---- Applying ---------------------------------------------------------------------------

    /**
     * What applying would change: each setting of the preset a page shows ({@code onPages}, by
     * key) whose value differs from the preset's, and isn't already waiting for the next day to
     * take it.
     */
    public static List<Change> changes(Preset preset, Collection<String> onPages) {
        Settings.REGION_SPOOF.get(); // Loads every setting.
        List<Change> changes = new ArrayList<>();
        for (Map.Entry<String, Object> entry : preset.values.entrySet()) {
            if (!onPages.contains(entry.getKey())) continue;
            Setting<?> setting = Setting.getSettingFromPath(entry.getKey());
            if (!allowed(setting)) continue;
            Object to = typed(setting, entry.getValue());
            if (to == null) continue;
            Object from = setting.savedValue();
            if (Objects.equals(from, to) || Objects.equals(BudgetChanges.waiting(setting), to)) continue;
            changes.add(new Change(setting, from, to));
        }
        return changes;
    }

    /** Applies a preset over the current settings. Runs off the main thread: it writes to disk. */
    public static synchronized Result apply(Preset preset, Collection<String> onPages) throws IOException {
        Map<Setting<?>, Object> targets = new LinkedHashMap<>();
        for (Change change : changes(preset, onPages)) targets.put(change.setting, change.to);
        return save(targets, false);
    }

    /** Puts back what {@code result} changed. */
    public static synchronized Result undo(Result result) throws IOException {
        Map<Setting<?>, Object> changes = differing(result.previousValues);
        // A change still waiting for the next day is taken back by writing the value the setting
        // holds anyway: the budget reads that as a fresh choice and drops what was waiting.
        for (Setting<?> setting : result.waiting) changes.put(setting, result.previousValues.get(setting));
        Result undone = save(changes, true);
        if (result.waiting.isEmpty()) return undone;
        Map<Setting<?>, Object> touched = new LinkedHashMap<>(undone.previousValues);
        for (Setting<?> setting : result.waiting) {
            if (!touched.containsKey(setting)) touched.put(setting, result.previousValues.get(setting));
        }
        return new Result(touched, result.waiting);
    }

    /**
     * Saves {@code changes} in one transaction, less what the budget keeps: a locked day holds its
     * switches, and with Wait a day to loosen a looser one waits for the next day. Answers what
     * changed with the values it had before, the waiting changes included.
     */
    private static Result save(Map<Setting<?>, Object> changes, boolean deviceState) throws IOException {
        if (changes.isEmpty()) return new Result(Collections.emptyMap(), Collections.emptySet());
        try {
            BudgetChanges.Split split = BudgetChanges.forRestore(changes, SessionBudget.now());
            Map<Setting<?>, Object> before = new LinkedHashMap<>();
            for (Setting<?> setting : split.apply.keySet()) before.put(setting, setting.savedValue());
            Map<Setting<?>, Object> waiting = new LinkedHashMap<>();
            for (Setting<?> setting : changes.keySet()) {
                if (split.waits(setting)) waiting.put(setting, setting.savedValue());
            }
            Setting.saveAll(split.withWaiting(), deviceState);
            Map<Setting<?>, Object> changed = new LinkedHashMap<>();
            for (Map.Entry<Setting<?>, Object> entry : before.entrySet()) {
                if (!Objects.equals(entry.getKey().savedValue(), entry.getValue())) {
                    changed.put(entry.getKey(), entry.getValue());
                }
            }
            changed.putAll(waiting);
            return new Result(changed, waiting.keySet());
        } catch (IOException error) {
            throw error;
        } catch (Exception error) {
            throw new IOException("Could not apply the preset", error);
        }
    }

    private static Map<Setting<?>, Object> differing(Map<Setting<?>, Object> targets) {
        Map<Setting<?>, Object> changes = new LinkedHashMap<>();
        for (Map.Entry<Setting<?>, Object> target : targets.entrySet()) {
            if (!Objects.equals(target.getKey().savedValue(), target.getValue())
                    && !Objects.equals(BudgetChanges.waiting(target.getKey()), target.getValue())) {
                changes.put(target.getKey(), target.getValue());
            }
        }
        return changes;
    }

    @Nullable
    private static SharedPreferences prefs() {
        Context context = Utils.getContext();
        return context == null ? null : context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Every key the built-in presets name, for the test that holds them to real settings. */
    static List<String> builtInKeys() {
        List<String> keys = new ArrayList<>();
        for (Preset preset : builtIns()) keys.addAll(preset.values.keySet());
        return keys;
    }
}
