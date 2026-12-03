/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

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
 * <p>A video TikTok plays adaptively (DASH) hands both trims an empty list, since
 * {@code Video.getBitRate} hides its gears, and 0.86.0 left those alone, which on 48.0.4 is most
 * videos: the offline files stayed blurry (#563). For such a video the sharpest gear comes out of
 * the raw list, the trim keeps it alone, and the adaptive model is narrowed to its entry
 * ({@link #pinModel}), so the downloader saves it and the page plays it back.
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
            boolean adaptive = gears.isEmpty() && adaptiveGears(video) != null;
            boolean on = count == 1 && SettingsStatus.offlineBestQualityEnabled && Settings.OFFLINE_BEST_QUALITY.get();
            if (id == null || (gears.isEmpty() && !adaptive)) {
                if (on && id != null) logOffer(id, "saves TikTok's play address, with no gear to pick", gears, video);
                return tiktok;
            }
            if (!on) {
                forget(id);
                HookStatus.bound(FAMILY, "download TikTok's choice");
                return tiktok;
            }
            Object best = best(gears, video);
            String key = keyOf(best);
            if (key == null || (adaptive && !pinModel(video, best))) {
                forget(id);
                HookStatus.bound(FAMILY, key == null ? "download with no gear to pick" : "adaptive model without the best gear");
                logOffer(id, key == null ? "saves TikTok's pick, with no gear to pick"
                        : "saves TikTok's pick, since its adaptive model has no " + QualitySelector.describe(best), gears, video);
                return tiktok;
            }
            remember(id, key);
            HookStatus.bound(FAMILY, adaptive ? "download best adaptive" : "download best");
            logOffer(id, "saves " + QualitySelector.describe(best) + " instead of "
                    + (tiktok.isEmpty() ? "nothing" : QualitySelector.describe(tiktok.get(0))), gears, video);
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
            boolean adaptive = gears.isEmpty() && adaptiveGears(video) != null;
            if (count != 1 || (gears.isEmpty() && !adaptive)) return tiktok;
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
            if (gear == null || (adaptive && !pinModel(video, gear))) {
                HookStatus.bound(FAMILY, "page without the saved gear");
                return tiktok;
            }
            HookStatus.bound(FAMILY, adaptive ? "page plays the saved adaptive gear" : "page plays the saved gear");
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

    /**
     * The gears of a video TikTok plays adaptively (DASH), or null for any other video.
     *
     * <p>{@code Video.getBitRate} hands back an empty list for such a video, so TikTok's trim
     * empties it and the download saves whatever its adaptive model or plain address offers,
     * usually a light rendition. Its row still keeps every gear in the raw list, and the adaptive
     * model is built from that list unless the server sent one.
     */
    static List<?> adaptiveGears(Object video) {
        if (video == null || !Boolean.TRUE.equals(Reflect.invoke(video, "hasDashBitrate"))) return null;
        Object raw = QualitySelector.rawGears(video);
        return raw instanceof List<?> && !((List<?>) raw).isEmpty() ? (List<?>) raw : null;
    }

    /**
     * Narrows the adaptive model a video carries, string and map alike, to the entry for
     * {@code gear}, so the downloader and the player have only that one to pick. A video with no
     * model yet builds one from the trimmed raw list, which is that gear alone. False when the
     * video has a model and none of its entries is that gear, so the caller leaves it to TikTok.
     */
    static boolean pinModel(Object video, Object gear) {
        Object text = Reflect.readField(video, "dVideoModel");
        Object map = Reflect.readField(video, "dVideoModelV2");
        String pinnedText = null;
        Map<Object, Object> pinnedMap = null;
        if (text instanceof String && !((String) text).trim().isEmpty()) {
            pinnedText = pinnedJson((String) text, gear);
            if (pinnedText == null) return false;
        }
        if (map instanceof Map<?, ?> && !((Map<?, ?>) map).isEmpty()) {
            pinnedMap = pinnedMap((Map<?, ?>) map, gear);
            if (pinnedMap == null) return false;
        }
        if (pinnedText != null && !set(video, "setVideoModelStr", String.class, pinnedText)) return false;
        return pinnedMap == null || set(video, "setVideoModelMap", Map.class, pinnedMap);
    }

    private static String pinnedJson(String model, Object gear) {
        try {
            JSONObject root = new JSONObject(model);
            JSONObject dynamic = root.optJSONObject("dynamic_video");
            JSONArray entries = dynamic == null ? null : dynamic.optJSONArray("dynamic_video_list");
            if (entries == null) return null;
            JSONArray kept = new JSONArray();
            for (int i = 0; i < entries.length(); i++) {
                Object entry = entries.get(i);
                if (isEntryFor(entry, gear)) kept.put(entry);
            }
            if (kept.length() == 0) return null;
            dynamic.put("dynamic_video_list", kept);
            return root.toString();
        } catch (JSONException unreadable) {
            return null;
        }
    }

    private static Map<Object, Object> pinnedMap(Map<?, ?> model, Object gear) {
        Object dynamic = model.get("dynamic_video");
        Object entries = dynamic instanceof Map<?, ?> ? ((Map<?, ?>) dynamic).get("dynamic_video_list") : null;
        if (!(entries instanceof List<?>)) return null;
        List<Object> kept = new ArrayList<>();
        for (Object entry : (List<?>) entries) {
            if (isEntryFor(entry, gear)) kept.add(entry);
        }
        if (kept.isEmpty()) return null;
        Map<Object, Object> pinnedDynamic = new LinkedHashMap<>((Map<?, ?>) dynamic);
        pinnedDynamic.put("dynamic_video_list", kept);
        Map<Object, Object> pinned = new LinkedHashMap<>(model);
        pinned.put("dynamic_video", pinnedDynamic);
        return pinned;
    }

    /**
     * Whether a model entry is {@code gear}: the same file hash when both carry one, which is
     * what TikTok's own model builder copies from the gear's address, and the same bitrate
     * otherwise.
     */
    static boolean isEntryFor(Object entry, Object gear) {
        Object playAddr = Reflect.property(gear, "getPlayAddr", "playAddr");
        String gearHash = Reflect.string(playAddr, "getFileHash", "fileHash");
        String entryHash = entryValue(entry, "file_hash");
        if (gearHash != null && !gearHash.isEmpty() && entryHash != null && !entryHash.isEmpty()) {
            return gearHash.equals(entryHash);
        }
        long rate = QualitySelector.bitRateOf(gear);
        String entryRate = entryValue(entry, "bitrate");
        return rate > 0 && entryRate != null && entryRate.equals(Long.toString(rate));
    }

    private static String entryValue(Object entry, String name) {
        Object value = entry instanceof JSONObject ? ((JSONObject) entry).opt(name)
                : entry instanceof Map<?, ?> ? ((Map<?, ?>) entry).get(name) : null;
        if (value instanceof Number) return Long.toString(((Number) value).longValue());
        return value == null || value == JSONObject.NULL ? null : value.toString().trim();
    }

    private static boolean set(Object target, String setter, Class<?> type, Object value) {
        try {
            target.getClass().getMethod(setter, type).invoke(target, value);
            return true;
        } catch (Throwable missing) {
            Logger.printDebug(() -> "Offline video quality could not call " + setter + ": " + missing);
            return false;
        }
    }

    /**
     * One line per save under Log diagnostics (#563): the video by its short code, what was saved,
     * every gear TikTok's trim was offered, every gear the row kept when that's more, the adaptive
     * model's size and the row's play addresses. A save that stayed blurry then shows whether a
     * sharper gear was there to pick. The line is only built when it is logged.
     */
    private static void logOffer(String id, String outcome, List<?> offered, Object video) {
        Logger.printDebug(() -> offerLine(id, outcome, offered, video));
    }

    static String offerLine(String id, String outcome, List<?> offered, Object video) {
        StringBuilder line = new StringBuilder("Offline video ").append(codeOf(id)).append(' ').append(outcome)
                .append(". TikTok offered ");
        appendGears(line, offered);
        Object raw = QualitySelector.rawGears(video);
        if (raw instanceof List<?> && !sameGears((List<?>) raw, offered)) {
            line.append(". The row keeps ");
            appendGears(line, (List<?>) raw);
        }
        int entries = modelEntries(video);
        if (entries >= 0) line.append(". Its adaptive model lists ").append(entries).append(entries == 1 ? " gear" : " gears");
        appendAddress(line, "H.264", Reflect.readField(video, "playAddrValue"));
        appendAddress(line, "HEVC", Reflect.readField(video, "playAddrBytevc1Value"));
        return line.toString();
    }

    /** Gears past this many are counted, not named, so one line stays readable in an export. */
    static final int MAX_NAMED_GEARS = 10;

    private static void appendGears(StringBuilder line, List<?> gears) {
        line.append(gears.size()).append(gears.size() == 1 ? " gear" : " gears");
        for (int i = 0; i < gears.size() && i < MAX_NAMED_GEARS; i++) {
            Object gear = gears.get(i);
            line.append(i == 0 ? ": " : ", ").append(QualitySelector.describe(gear))
                    .append(" at ").append(QualitySelector.bitRateOf(gear));
            String codec = codecName(Reflect.property(gear, "isBytevc1", "isBytevc1"));
            if (codec != null) line.append(' ').append(codec);
            if (!QualitySelector.hasUsableAddress(gear)) line.append(" with no address");
        }
        if (gears.size() > MAX_NAMED_GEARS) line.append(" and ").append(gears.size() - MAX_NAMED_GEARS).append(" more");
    }

    /** TikTok's codec code for a gear, by name: 0 is H.264, 1 HEVC, 2 ByteVC2. Null when unreadable. */
    private static String codecName(Object code) {
        if (!(code instanceof Number)) return null;
        switch (((Number) code).intValue()) {
            case 0: return "H.264";
            case 1: return "HEVC";
            case 2: return "ByteVC2";
            default: return "codec " + code;
        }
    }

    private static boolean sameGears(List<?> raw, List<?> offered) {
        if (raw.size() != offered.size()) return false;
        for (int i = 0; i < raw.size(); i++) {
            if (raw.get(i) != offered.get(i)) return false;
        }
        return true;
    }

    /** How many video entries the adaptive model lists, string or map, or -1 when it has none. */
    private static int modelEntries(Object video) {
        Object text = Reflect.readField(video, "dVideoModel");
        if (text instanceof String && !((String) text).trim().isEmpty()) {
            try {
                JSONObject dynamic = new JSONObject((String) text).optJSONObject("dynamic_video");
                JSONArray entries = dynamic == null ? null : dynamic.optJSONArray("dynamic_video_list");
                if (entries != null) return entries.length();
            } catch (JSONException unreadable) {
                return -1;
            }
        }
        Object map = Reflect.readField(video, "dVideoModelV2");
        Object dynamic = map instanceof Map<?, ?> ? ((Map<?, ?>) map).get("dynamic_video") : null;
        Object entries = dynamic instanceof Map<?, ?> ? ((Map<?, ?>) dynamic).get("dynamic_video_list") : null;
        return entries instanceof List<?> ? ((List<?>) entries).size() : -1;
    }

    /** A play address the row carries beside its gears: its size on screen and on disk. */
    private static void appendAddress(StringBuilder line, String codec, Object address) {
        if (address == null) return;
        line.append(". Its ").append(codec).append(" address is ");
        Object width = Reflect.property(address, "getWidth", "width");
        Object height = Reflect.property(address, "getHeight", "height");
        if (width instanceof Number && height instanceof Number && ((Number) width).longValue() > 0) {
            line.append(width).append('x').append(height);
        } else {
            line.append("unsized");
        }
        Object size = Reflect.property(address, "getSize", "size");
        if (size instanceof Number && ((Number) size).longValue() > 0) {
            line.append(", ").append(((Number) size).longValue() / 1024).append(" KB");
        }
        Object urls = Reflect.property(address, "getUrlList", "urlList");
        if (!(urls instanceof List<?>) || ((List<?>) urls).isEmpty()) line.append(", with no URL");
    }

    /**
     * The video's short code: the same for one video while TikTok runs, so a device check can
     * follow it from line to line, and meaningless outside it. Letters only, so the export's
     * redactor, which drops long digit runs, leaves it alone.
     */
    static String codeOf(String id) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(Salt.BYTES);
            byte[] hash = digest.digest(id.getBytes(StandardCharsets.UTF_8));
            char[] code = new char[CODE_LETTERS];
            for (int i = 0; i < code.length; i++) code[i] = (char) ('a' + (hash[i] & 0xFF) % 26);
            return new String(code);
        } catch (Exception unavailable) {
            // Never the id itself.
            return "?";
        }
    }

    static final int CODE_LETTERS = 6;

    /** Made on the first code, not when TikTok loads the class. */
    private static final class Salt {
        static final byte[] BYTES = new byte[16];

        static {
            new SecureRandom().nextBytes(BYTES);
        }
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
