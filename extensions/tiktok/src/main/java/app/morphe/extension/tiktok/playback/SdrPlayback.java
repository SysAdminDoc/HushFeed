/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.playback;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Plays the SDR rendition of a video that also comes in HDR.
 *
 * <p>An HDR stream on a phone with an HDR screen makes the panel jump to full brightness when it
 * starts. TikTok has its own switch for this, the accessibility setting {@code keva_is_hdr_off}
 * that {@code PlayerConfigImpl.isForceHdrOff} reads, and when its experiment is on the player
 * keeps only the gears whose {@code hdrType} is 0. The experiment is off for most accounts, so
 * the patch does the same filtering itself on the one door into the player's gear list,
 * {@code SimVideo.setBitRate} and {@code SimVideoUrlModel.setBitRate}, and answers TikTok's own
 * question with yes as well.
 *
 * <p>An adaptive (DASH) video doesn't play from that list. Its gears ride in a model the player
 * hands the native engine whole, {@code dynamic_video.dynamic_video_list}, and the engine's own
 * switching picks among them, HDR entries included; on 48.0.4 such a video's gear list is empty
 * (#575). So the four doors into those models, {@code SimVideoUrlModel.setDashVideoModelMap} and
 * {@code setDashVideoModelStr} and {@code SimVideo.setVideoModelMap} and {@code setVideoModelStr},
 * lose their HDR entries the same way.
 *
 * <p>HDR is any {@code hdrType} but 0. That's what TikTok's own SDR filter keeps (the processUrl
 * step that asks {@code isForceHdrOff} keeps the gears whose type is 0), and it's wider than
 * {@code SimBitRate.isHdr}'s {@code 1 || 2}, so a newer HDR kind goes too. A list with no SDR
 * gear in it goes back whole: a video only offered in HDR still plays.
 */
public final class SdrPlayback {
    static final String FAMILY = "SDR playback";

    /** The last few model strings and what they became, so a model set twice is parsed once. */
    private static final Map<String, String> MODELS = new LinkedHashMap<String, String>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 8;
        }
    };

    private static volatile boolean described;
    private static volatile boolean describedModel;

    private SdrPlayback() {}

    /** What {@code PlayerConfigImpl.isForceHdrOff} answers. */
    public static boolean forceHdrOff(boolean original) {
        return original || Settings.PLAY_SDR.get();
    }

    /** The gear list handed to {@code SimVideo.setBitRate}. */
    public static List<?> filterPlayerVideoGears(List<?> original) {
        return filter(original, "SimVideo#setBitRate");
    }

    /** The gear list handed to {@code SimVideoUrlModel.setBitRate}. */
    public static List<?> filterPlayerUrlModelGears(List<?> original) {
        return filter(original, "SimVideoUrlModel#setBitRate");
    }

    /**
     * The same list without its HDR gears, when the switch is on and at least one SDR gear is
     * left, unless no SDR gear has a playable address while an HDR one does
     * ({@link PreferredGears}). Playback quality calls this first so it picks among SDR gears
     * only, whichever of the two hooks runs first.
     */
    static List<?> dropHdr(List<?> original) {
        if (original == null || original.size() < 2 || !Settings.PLAY_SDR.get()) return original;
        List<Object> sdr = new ArrayList<>(original.size());
        for (Object gear : original) {
            if (!isHdr(gear)) sdr.add(gear);
        }
        return PreferredGears.narrow(original, sdr, "Play SDR instead of HDR");
    }

    /**
     * Hands back {@link H264Playback#preferredGears}, so this hook and Prefer H.264 video's on
     * the same setter agree whichever runs first. Only the HDR gears this step dropped count
     * toward its own report.
     */
    private static List<?> filter(List<?> original, String member) {
        List<?> codec = H264Playback.keepH264(original);
        List<?> result = dropHdr(codec);
        if (result != codec) {
            HookStatus.bound(FAMILY, member);
            if (!described) {
                described = true;
                int dropped = codec.size() - result.size();
                Logger.printInfo(() -> "SDR playback dropped " + dropped + " HDR gear(s) of "
                        + codec.size() + " from " + member);
            }
        }
        return result;
    }

    /** The adaptive model map handed to {@code setDashVideoModelMap} or {@code SimVideo.setVideoModelMap}. */
    public static Map<?, ?> filterModelMap(Map<?, ?> original) {
        if (original == null || !Settings.PLAY_SDR.get()) return original;
        Object raw = original.get("dynamic_video");
        if (!(raw instanceof Map<?, ?>)) return original;
        Object list = ((Map<?, ?>) raw).get("dynamic_video_list");
        if (!(list instanceof List<?>)) return original;
        List<Object> sdr = sdrVariants((List<?>) list);
        if (sdr == null) return original;
        Map<Object, Object> dynamic = new LinkedHashMap<>((Map<?, ?>) raw);
        dynamic.put("dynamic_video_list", sdr);
        Map<Object, Object> result = new LinkedHashMap<>(original);
        result.put("dynamic_video", dynamic);
        describeModel("model map", ((List<?>) list).size(), sdr.size());
        return result;
    }

    /** The adaptive model string handed to {@code setDashVideoModelStr} or {@code SimVideo.setVideoModelStr}. */
    public static String filterModelJson(String original) {
        if (original == null || !Settings.PLAY_SDR.get() || !original.contains("hdr_type")) return original;
        synchronized (MODELS) {
            String cached = MODELS.get(original);
            if (cached != null) return cached;
        }
        String result = original;
        try {
            JSONObject root = new JSONObject(original);
            JSONObject dynamic = root.optJSONObject("dynamic_video");
            JSONArray values = dynamic == null ? null : dynamic.optJSONArray("dynamic_video_list");
            if (values != null) {
                List<Object> variants = new ArrayList<>(values.length());
                for (int i = 0; i < values.length(); i++) variants.add(values.get(i));
                List<Object> sdr = sdrVariants(variants);
                if (sdr != null) {
                    JSONArray kept = new JSONArray();
                    for (Object variant : sdr) kept.put(variant);
                    dynamic.put("dynamic_video_list", kept);
                    result = root.toString();
                    describeModel("model string", variants.size(), sdr.size());
                }
            }
        } catch (JSONException exception) {
            // Not a model this can read, so the engine gets it as TikTok built it.
        }
        synchronized (MODELS) {
            MODELS.put(original, result);
        }
        return result;
    }

    /**
     * The adaptive model's video entries without the HDR ones, or null when the switch is off,
     * nothing is HDR, or nothing would be left. Playback quality picks out of this list too.
     */
    static List<Object> sdrVariants(List<?> variants) {
        if (variants == null || variants.size() < 2 || !Settings.PLAY_SDR.get()) return null;
        List<Object> sdr = new ArrayList<>(variants.size());
        for (Object variant : variants) {
            if (hdrType(variant) == 0) sdr.add(variant);
        }
        return sdr.isEmpty() || sdr.size() == variants.size() ? null : sdr;
    }

    /** A model entry's {@code hdr_type}, 0 when it has none or it can't be read. */
    private static long hdrType(Object variant) {
        Object value = variant instanceof JSONObject ? ((JSONObject) variant).opt("hdr_type")
                : variant instanceof Map<?, ?> ? ((Map<?, ?>) variant).get("hdr_type") : null;
        if (value instanceof Number) return ((Number) value).longValue();
        if (value == null) return 0;
        try {
            return Long.parseLong(value.toString().trim());
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private static void describeModel(String what, int before, int after) {
        HookStatus.bound(FAMILY, "adaptive " + what);
        if (describedModel) return;
        describedModel = true;
        int dropped = before - after;
        Logger.printInfo(() -> "SDR playback dropped " + dropped + " HDR entr" + (dropped == 1 ? "y" : "ies")
                + " of " + before + " from an adaptive " + what);
    }

    /**
     * Whether TikTok marks the gear HDR: any type but 0, the rule TikTok's own SDR filter keeps.
     * A gear without a readable type counts as SDR, so a renamed member leaves the list as TikTok
     * built it.
     */
    static boolean isHdr(Object gear) {
        Object type = Reflect.invoke(gear, "getHdrType");
        if (type instanceof Integer) return (Integer) type != 0;
        return Boolean.TRUE.equals(Reflect.invoke(gear, "isHdr"));
    }

    static void resetForTests() {
        described = false;
        describedModel = false;
        synchronized (MODELS) {
            MODELS.clear();
        }
        PreferredGears.resetForTests();
    }
}
