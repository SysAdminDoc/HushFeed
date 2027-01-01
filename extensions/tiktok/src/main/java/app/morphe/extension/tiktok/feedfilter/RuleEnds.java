/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * When a blocked word, creator or sound stops being blocked.
 *
 * <p>The lists stay the plain text they always were. Only an entry with an end is written here,
 * as {@code {list key: {entry: time}}}, so a backup read by an older Hushfeed still holds every
 * rule and keeps it for good. The feed asks {@link #active} for a list, which is the saved text
 * without the entries whose time has come, so a rule stops on its own between two videos.
 */
public final class RuleEnds {
    /** The days a new rule can last. Zero is for good. */
    public static final int[] DAYS = {0, 1, 7, 30};
    static final long DAY_MS = 86_400_000L;

    /** One entry that has an end, as its list shows it. */
    public static final class Ending {
        public final StringSetting list;
        public final String entry;
        public final long end;

        Ending(StringSetting list, String entry, long end) {
            this.list = list;
            this.entry = entry;
            this.end = end;
        }

        public boolean ended() {
            return end <= now();
        }
    }

    /** What one list comes down to, good from when it was worked out until the next end. */
    private static final class Active {
        final String stored;
        final String ends;
        final long from;
        final long until;
        final String value;

        Active(String stored, String ends, long from, long until, String value) {
            this.stored = stored;
            this.ends = ends;
            this.from = from;
            this.until = until;
            this.value = value;
        }
    }

    private static final Map<String, Active> ACTIVE = new ConcurrentHashMap<>();

    /** A test's clock, or zero for the phone's. */
    static volatile long testNow;

    private RuleEnds() {
    }

    private static long now() {
        long test = testNow;
        return test != 0 ? test : System.currentTimeMillis();
    }

    /** The lists whose entries can have an end. */
    private static StringSetting[] lists() {
        return new StringSetting[]{Settings.BLOCKED_CAPTION_WORDS, Settings.BLOCKED_CREATORS,
                Settings.LOCAL_HIDDEN_CREATORS, Settings.BLOCKED_SOUND_NAMES, Settings.BLOCKED_SOUND_IDS};
    }

    private static boolean creators(StringSetting list) {
        return list == Settings.BLOCKED_CREATORS || list == Settings.LOCAL_HIDDEN_CREATORS;
    }

    /** The list the feed goes by: the saved text, without the entries that have ended. */
    public static String active(StringSetting list) {
        String stored = list.get();
        String ends = Settings.RULE_ENDS.get();
        if (ends.isEmpty() || stored.isEmpty()) return stored;
        long now = now();
        Active found = ACTIVE.get(list.key);
        // A clock set back brings a rule back, the way it would any other timer.
        if (found == null || now < found.from || now >= found.until
                || !found.stored.equals(stored) || !found.ends.equals(ends)) {
            found = workOut(list, stored, ends, now);
            ACTIVE.put(list.key, found);
        }
        return found.value;
    }

    private static Active workOut(StringSetting list, String stored, String ends, long now) {
        Map<String, Long> times = read(ends).get(list.key);
        long until = Long.MAX_VALUE;
        String value = stored;
        if (times != null) {
            List<String> kept = new ArrayList<>();
            boolean dropped = false;
            for (String entry : entries(list, stored)) {
                Long end = times.get(key(list, entry));
                if (end != null && end <= now) {
                    dropped = true;
                    continue;
                }
                if (end != null) until = Math.min(until, end);
                kept.add(entry);
            }
            if (dropped) value = join(list, kept);
        }
        return new Active(stored, ends, now, until, value);
    }

    /** Every entry that has an end, the ones that ended first, then the next to end. */
    public static List<Ending> all() {
        List<Ending> endings = new ArrayList<>();
        Map<String, Map<String, Long>> ends = read(Settings.RULE_ENDS.savedValue());
        if (ends.isEmpty()) return endings;
        for (StringSetting list : lists()) {
            Map<String, Long> times = ends.get(list.key);
            if (times == null) continue;
            for (String entry : entries(list, list.savedValue())) {
                Long end = times.get(key(list, entry));
                if (end != null) endings.add(new Ending(list, entry, end));
            }
        }
        Collections.sort(endings, (first, second) -> Long.compare(first.end, second.end));
        return endings;
    }

    /** When an entry ends, or zero when it's there for good. */
    public static long endOf(StringSetting list, String entry) {
        Map<String, Long> times = read(Settings.RULE_ENDS.savedValue()).get(list.key);
        Long end = times == null ? null : times.get(key(list, entry));
        return end == null ? 0 : end;
    }

    public static boolean ended(StringSetting list, String entry) {
        long end = endOf(list, entry);
        return end != 0 && end <= now();
    }

    /** How many of a list's entries have ended. */
    public static int endedIn(StringSetting list) {
        int ended = 0;
        for (Ending ending : all()) {
            if (ending.list == list && ending.ended()) ended++;
        }
        return ended;
    }

    /** Gives one entry an end {@code days} from now, or none for zero. */
    public static boolean set(StringSetting list, String entry, int days) {
        Map<String, Map<String, Long>> ends = read(Settings.RULE_ENDS.savedValue());
        put(ends, list, key(list, entry), days);
        return write(ends);
    }

    /**
     * Follows a saved list. What left it loses its end, and what joined it gets {@code days}, or
     * no end for zero, so an entry added again never finds the end it had last time.
     */
    public static void saved(StringSetting list, String before, String after, int days) {
        boolean ours = false;
        for (StringSetting each : lists()) ours |= each == list;
        if (!ours || (days == 0 && Settings.RULE_ENDS.savedValue().isEmpty())) return;
        Set<String> had = keys(list, before);
        Set<String> have = keys(list, after);
        Map<String, Map<String, Long>> ends = read(Settings.RULE_ENDS.savedValue());
        Map<String, Long> times = ends.get(list.key);
        if (times != null) times.keySet().retainAll(have);
        for (String entry : have) {
            if (!had.contains(entry)) put(ends, list, entry, days);
        }
        write(ends);
    }

    /** A list without one entry, in the format its editor writes. */
    public static String without(StringSetting list, String entry) {
        List<String> kept = new ArrayList<>();
        String gone = key(list, entry);
        for (String each : entries(list, list.savedValue())) {
            if (!key(list, each).equals(gone)) kept.add(each);
        }
        return join(list, kept);
    }

    private static void put(Map<String, Map<String, Long>> ends, StringSetting list, String key, int days) {
        Map<String, Long> times = ends.get(list.key);
        if (days <= 0) {
            if (times != null) times.remove(key);
            return;
        }
        if (times == null) ends.put(list.key, times = new HashMap<>());
        times.put(key, now() + days * DAY_MS);
    }

    private static Set<String> keys(StringSetting list, String stored) {
        Set<String> keys = new HashSet<>();
        for (String entry : entries(list, stored)) keys.add(key(list, entry));
        return keys;
    }

    private static List<String> entries(StringSetting list, String stored) {
        if (creators(list)) return AdvancedFeedRules.creatorEntries(stored);
        return list == Settings.BLOCKED_CAPTION_WORDS ? KeywordRules.split(stored) : SoundIdentity.entries(stored);
    }

    private static String join(StringSetting list, List<String> entries) {
        if (creators(list)) return AdvancedFeedRules.joinCreatorEntries(entries);
        StringBuilder joined = new StringBuilder();
        for (String entry : entries) {
            if (joined.length() > 0) joined.append(',');
            joined.append(entry);
        }
        return joined.toString();
    }

    /** The one spelling of an entry its list goes by, so "Cat" and "cat" share an end. */
    private static String key(StringSetting list, String entry) {
        String trimmed = entry.trim();
        // A pattern between slashes means what it says, capitals included.
        if (creators(list)) return trimmed.startsWith("/") ? trimmed : AdvancedFeedRules.normalizedCreator(trimmed);
        return list == Settings.BLOCKED_CAPTION_WORDS ? KeywordRules.fold(trimmed) : trimmed.toLowerCase(Locale.ROOT);
    }

    /** What's readable of the saved ends. A backup can be edited by hand, so a bad part is left out. */
    private static Map<String, Map<String, Long>> read(String saved) {
        Map<String, Map<String, Long>> ends = new HashMap<>();
        if (saved.isEmpty()) return ends;
        try {
            JSONObject lists = new JSONObject(saved);
            for (Iterator<String> names = lists.keys(); names.hasNext(); ) {
                String name = names.next();
                JSONObject entries = lists.optJSONObject(name);
                if (entries == null) continue;
                Map<String, Long> times = new HashMap<>();
                for (Iterator<String> keys = entries.keys(); keys.hasNext(); ) {
                    String key = keys.next();
                    long end = entries.optLong(key);
                    if (end > 0) times.put(key, end);
                }
                ends.put(name, times);
            }
        } catch (JSONException unreadable) {
            Logger.printInfo(() -> "The saved rule ends can't be read, so every rule stays on", unreadable);
        }
        return ends;
    }

    private static boolean write(Map<String, Map<String, Long>> ends) {
        JSONObject lists = new JSONObject();
        try {
            for (Map.Entry<String, Map<String, Long>> list : ends.entrySet()) {
                if (list.getValue().isEmpty()) continue;
                JSONObject entries = new JSONObject();
                for (Map.Entry<String, Long> each : list.getValue().entrySet()) {
                    entries.put(each.getKey(), (long) each.getValue());
                }
                lists.put(list.getKey(), entries);
            }
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return Settings.RULE_ENDS.save(lists.length() == 0 ? "" : lists.toString());
    }
}
