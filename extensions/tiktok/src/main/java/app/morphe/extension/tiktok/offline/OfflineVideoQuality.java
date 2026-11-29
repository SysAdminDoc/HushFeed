/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.QualitySelector;
import app.morphe.extension.tiktok.playback.H264Playback;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import com.ss.android.ugc.aweme.feed.model.Aweme;

/**
 * Best quality for Offline videos (#563).
 *
 * <p>TikTok's offline download keeps every gear (rendition) of a video in its saved row, then
 * trims the video to the last gear of its list with Kotlin's {@code takeLast(1)} and downloads
 * only that one, which is usually the lightest and looks blurry. The offline page trims the same
 * way when it reads the rows back, so it asks the player for the one gear that was saved. The
 * patch hands those seven trims here: the two in the download ({@link #downloadGears}) and the
 * five on the offline page ({@link #pageGears}).
 *
 * <p>With the switch on, the download keeps the sharpest gear the video has and remembers which
 * one it saved, by the video's id. The page plays a remembered gear when the video still lists it
 * and TikTok's own choice otherwise, so a video saved before the switch was flipped, either way,
 * plays the file it has. With the switch off nothing is remembered, and a pick remembered for a
 * video TikTok downloads again is forgotten, since the new file is TikTok's choice.
 *
 * <p>With nothing to say, each call is TikTok's own {@code takeLast}, exactly.
 */
@SuppressWarnings("unused")
public final class OfflineVideoQuality {
    /** Video id to the gear saved for it, as "seconds|gear key". */
    public static final String PREFS_NAME = "hushfeed_offline_gears";

    /**
     * Twice the largest offline limit, so every video still saved keeps its entry while the ones
     * TikTok deleted age out. Past it the oldest are dropped, a tenth at a time.
     */
    static final int MAX_REMEMBERED = 2 * CustomOfflineVideosLimitPatch.MAX_LIMIT;
    private static final int KEPT_AFTER_PRUNE = MAX_REMEMBERED - MAX_REMEMBERED / 10;

    static final String FAMILY = "offline video quality";

    private static final Object LOCK = new Object();
    /** Entries in the file, read once; -1 until then. Guarded by {@link #LOCK}. */
    private static int known = -1;

    private OfflineVideoQuality() {
    }

    /** TikTok's offline download, choosing the gear it saves for {@code aweme}. */
    public static List<?> downloadGears(int count, List<?> gears, Aweme aweme, Object video) {
        List<?> tiktok = takeLast(count, gears);
        try {
            String id = idOf(aweme);
            if (id == null || gears.isEmpty()) return tiktok;
            if (count != 1 || !SettingsStatus.offlineBestQualityEnabled || !Settings.OFFLINE_BEST_QUALITY.get()) {
                forget(id);
                HookStatus.bound(FAMILY, "download TikTok's choice");
                return tiktok;
            }
            Object best = best(gears, video);
            String key = keyOf(best);
            if (key == null) {
                forget(id);
                HookStatus.bound(FAMILY, "download with no gear to pick");
                return tiktok;
            }
            remember(id, key);
            HookStatus.bound(FAMILY, "download best");
            Logger.printDebug(() -> "Offline video " + id + " saves " + QualitySelector.describe(best)
                    + " instead of " + (tiktok.isEmpty() ? "nothing" : QualitySelector.describe(tiktok.get(0))));
            return tiktok.size() == 1 && tiktok.get(0) == best ? tiktok : Collections.singletonList(best);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not pick the offline video's quality", error);
            return tiktok;
        }
    }

    /** TikTok's offline page, choosing the gear it plays for {@code aweme}. */
    public static List<?> pageGears(int count, List<?> gears, Aweme aweme, Object video) {
        List<?> tiktok = takeLast(count, gears);
        try {
            if (count != 1 || gears.isEmpty()) return tiktok;
            String id = idOf(aweme);
            String key = id == null ? null : remembered(id);
            if (key == null) return tiktok;
            // Playback quality may have narrowed the list the page was handed, so the saved gear
            // is looked for among every gear the row kept as well.
            Object gear = find(gears, key);
            if (gear == null) {
                Object raw = QualitySelector.rawGears(video);
                if (raw instanceof List<?>) gear = find((List<?>) raw, key);
            }
            if (gear == null) {
                HookStatus.bound(FAMILY, "page without the saved gear");
                return tiktok;
            }
            HookStatus.bound(FAMILY, "page plays the saved gear");
            return tiktok.size() == 1 && tiktok.get(0) == gear ? tiktok : Collections.singletonList(gear);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not find the offline video's saved quality", error);
            return tiktok;
        }
    }

    /**
     * Kotlin's {@code List.takeLast(n)} as TikTok's build has it: a count under zero throws, zero
     * is an empty list, a count past the size copies the list, and one is the last element alone.
     */
    static List<?> takeLast(int count, List<?> list) {
        if (count < 0) {
            throw new IllegalArgumentException("Requested element count " + count + " is less than zero.");
        }
        if (count == 0) return Collections.emptyList();
        int size = list.size();
        if (count >= size) {
            if (size == 0) return Collections.emptyList();
            if (size == 1) return Collections.singletonList(list.get(0));
            return new ArrayList<>(list);
        }
        if (count == 1) return Collections.singletonList(list.get(size - 1));
        List<Object> last = new ArrayList<>(count);
        for (int i = size - count; i < size; i++) last.add(list.get(i));
        return last;
    }

    /**
     * The sharpest gear the video has, out of every gear its row kept, so a narrower list from
     * Playback quality doesn't hold it back. Prefer H.264 video and Play SDR instead of HDR still
     * apply. Null when no gear has a playable address.
     */
    static Object best(List<?> offered, Object video) {
        Object raw = QualitySelector.rawGears(video);
        List<?> all = raw instanceof List<?> && !((List<?>) raw).isEmpty() ? (List<?>) raw : offered;
        return QualitySelector.choose(H264Playback.preferredGears(all), "highest");
    }

    /**
     * What a gear is known by between the download and the page: its address's url key, which is
     * also the name TikTok's video cache files it under, or its name and bitrate when it has none.
     */
    static String keyOf(Object gear) {
        if (gear == null) return null;
        Object url = Reflect.invoke(gear, "getUrlKey");
        if (!(url instanceof String) || ((String) url).isEmpty()) {
            url = Reflect.property(Reflect.property(gear, "getPlayAddr", "playAddr"), "getUrlKey", "urlKey");
        }
        if (url instanceof String && !((String) url).isEmpty()) return (String) url;
        String name = Reflect.string(gear, "getGearName", "gearName");
        Object rate = Reflect.readField(gear, "bitRate");
        if (name == null && !(rate instanceof Number)) return null;
        return "gear:" + (name == null ? "" : name) + '|' + (rate instanceof Number ? rate : "");
    }

    private static Object find(List<?> gears, String key) {
        for (Object gear : gears) {
            if (key.equals(keyOf(gear))) return gear;
        }
        return null;
    }

    private static String idOf(Aweme aweme) {
        String id = aweme == null ? null : aweme.getAid();
        return id == null || id.isEmpty() ? null : id;
    }

    /** The gear key remembered for this video, or null. */
    static String remembered(String id) {
        SharedPreferences preferences = preferences();
        String value = preferences == null ? null : preferences.getString(id, null);
        int bar = value == null ? -1 : value.indexOf('|');
        return bar < 0 || bar == value.length() - 1 ? null : value.substring(bar + 1);
    }

    static void remember(String id, String key) {
        SharedPreferences preferences = preferences();
        if (preferences == null) return;
        synchronized (LOCK) {
            if (known < 0) known = preferences.getAll().size();
            if (key.equals(remembered(id))) return;
            boolean fresh = !preferences.contains(id);
            SharedPreferences.Editor edit = preferences.edit()
                    .putString(id, (System.currentTimeMillis() / 1000) + "|" + key);
            if (fresh) known++;
            if (known > MAX_REMEMBERED) known -= dropOldest(preferences, edit, known - KEPT_AFTER_PRUNE, id);
            edit.apply();
        }
    }

    /** Takes back what was remembered for a video TikTok saves its own choice of. */
    static void forget(String id) {
        SharedPreferences preferences = preferences();
        if (preferences == null) return;
        synchronized (LOCK) {
            if (!preferences.contains(id)) return;
            preferences.edit().remove(id).apply();
            if (known > 0) known--;
        }
    }

    /**
     * Removes the {@code count} oldest entries in {@code edit}, never {@code saving}, the one the
     * same edit writes (a remove in an editor beats its put), and says how many it removed.
     */
    private static int dropOldest(SharedPreferences preferences, SharedPreferences.Editor edit, int count,
                                  String saving) {
        List<Map.Entry<String, ?>> entries = new ArrayList<>(preferences.getAll().entrySet());
        Collections.sort(entries, (a, b) -> Long.compare(stampOf(a.getValue()), stampOf(b.getValue())));
        int dropped = 0;
        for (Map.Entry<String, ?> entry : entries) {
            if (dropped >= count) break;
            if (saving.equals(entry.getKey())) continue;
            edit.remove(entry.getKey());
            dropped++;
        }
        int removed = dropped;
        Logger.printDebug(() -> "Forgot the saved quality of the " + removed + " oldest offline videos");
        return dropped;
    }

    private static long stampOf(Object value) {
        if (!(value instanceof String)) return 0;
        String text = (String) value;
        int bar = text.indexOf('|');
        try {
            return bar <= 0 ? 0 : Long.parseLong(text.substring(0, bar));
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }

    private static SharedPreferences preferences() {
        Context context = Utils.getContext();
        return context == null ? null : context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static void resetForTests() {
        synchronized (LOCK) {
            known = -1;
        }
    }
}
