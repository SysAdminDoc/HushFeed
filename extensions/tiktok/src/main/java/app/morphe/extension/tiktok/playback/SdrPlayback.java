/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.playback;

import android.os.Build;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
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
 * switching picks among them, HDR entries included; on 48.2.3 such a video's gear list is empty
 * (#575). So the four doors into those models, {@code SimVideoUrlModel.setDashVideoModelMap} and
 * {@code setDashVideoModelStr} and {@code SimVideo.setVideoModelMap} and {@code setVideoModelStr},
 * lose their HDR entries the same way.
 *
 * <p>HDR is any {@code hdrType} but 0. That's what TikTok's own SDR filter keeps (the processUrl
 * step that asks {@code isForceHdrOff} keeps the gears whose type is 0), and it's wider than
 * {@code SimBitRate.isHdr}'s {@code 1 || 2}, so a newer HDR kind goes too. A list with no SDR
 * gear in it goes back whole: a video only offered in HDR still plays.
 *
 * <p>Some HDR streams carry no mark at all. A Dolby Vision / HDR10+ post on 48.0.4 came with five
 * gears of type 0 and an empty adaptive model, and the S22's panel still went to HDR for it
 * (#575). So on Android 15 and later the layer the player draws into gets a desired HDR headroom
 * of 1. That turned out not to be enough: TTPlayerSurface makes its Surface from its own
 * SurfaceControl, and from Android 12 such a Surface queues its frames on a child layer the
 * system makes for it (bbq-wrapper), which the app has no handle on and which doesn't take its
 * parent's headroom. SurfaceFlinger on the S22 kept reporting the HDR layer at the full ratio
 * (49.26 for PQ) with the hold logged.
 *
 * <p>What does reach every stream is where the video is drawn. TikTok picks the player's view by
 * an App AB int: a SurfaceView, a layer of its own the compositor shows as HDR, or a TextureView,
 * drawn into the app's window. From Android 13 the window's renderer tone maps an HDR texture
 * down to the window's own SDR, so no HDR layer reaches the screen at all, whatever the stream
 * and whoever made the phone. So with the switch on, {@link #videoSurfaceGate} answers both of
 * TikTok's keys for a TextureView. TikTok reads them as its players start, so the answer is
 * settled once for the process and the switch asks for a restart. Every video frame then goes
 * through TikTok's own renderer, which a phone feels as lag and heat (#698, #859), so that's Draw
 * videos inside TikTok, off by default: the video keeps its own layer and only the gear filter.
 *
 * <p>That own layer can't be held at SDR on a Galaxy. Told not to make a SurfaceControl of its own
 * (48.4.2's {@code surfaceview_use_surface_control} answered no), TikTok draws into its
 * SurfaceView, and a headroom of 1 on that view does reach the layer: SurfaceFlinger then asks for
 * a ratio of 1.00 in place of 49.26. The S22 on Android 16 still drove its panel 2.4 times
 * brighter for as long as an HDR layer was on screen (2027-01-01).
 *
 * <p>The decoder itself is left as TikTok sets it up: asking it for SDR output
 * ({@code color-transfer-request}) turned the picture green and pink on a Galaxy S23 Ultra and
 * blocky on a vivo (#624, #633).
 */
public final class SdrPlayback {
    static final String FAMILY = "SDR playback";

    /** The headroom a held layer asks for: SDR white and nothing past it. 0 is the platform's "no limit". */
    static final float SDR_HEADROOM = 1f;

    /** TikTok's App AB key for the feed player's view: 1 a SurfaceView, 0 a TextureView. */
    static final String SURFACE_VIEW_GATE = "player_enable_surface_surfaceview";
    /**
     * Search's own key for its player's view: an odd answer is a SurfaceView, an even one a
     * TextureView. 48.4.2's search player always makes a TextureView and never asks it.
     */
    static final String SEARCH_SURFACE_VIEW_GATE = "search_player_surface_view";
    /**
     * Opening a search result that's playing can move its video onto a SurfaceView TikTok lays
     * over the whole screen for the slide into the opened video, and only an opened video on a
     * SurfaceView of its own takes that layer over. The layer is outside the window, so HDR
     * reaches the screen and the grayscale paint never touches it. 1 turns the slide on; 0,
     * TikTok's own default, opens the video the usual way.
     */
    static final String SEAMLESS_OPEN_GATE = "search_detail_seamless_transition_v1";
    /** Android 13, the first whose window renderer tone maps an HDR texture to SDR by itself. */
    static final int WINDOW_TONE_MAPS_FROM = 33;

    /** Sets a layer's desired HDR headroom; {@code SurfaceControl.Transaction} on a phone. */
    interface Headroom {
        void set(Object layer, float ratio) throws Exception;
    }

    static Headroom headroomForTests;
    /** Stands in for {@code Build.VERSION.SDK_INT} when not 0. */
    static int sdkForTests;

    /** Layers whose headroom this set, so each is set once and given back when the switch goes off. */
    private static final Map<Object, Boolean> HELD = new WeakHashMap<>();
    /** The SurfaceControl field of each player class, null when it has none. */
    private static final Map<Class<?>, Field> LAYER_FIELDS = new HashMap<>();
    private static volatile boolean describedLayer;

    /** The last few model strings and what they became, so a model set twice is parsed once. */
    private static final Map<String, String> MODELS = new LinkedHashMap<String, String>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 8;
        }
    };

    private static volatile boolean described;
    private static volatile boolean describedModel;
    private static volatile boolean describedWindow;
    /** Whether this process draws its videos in the window, settled at the first ask and null before it. */
    private static volatile Boolean windowed;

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
     * Every App AB int TikTok reads passes here. Only the ones that pick where a video is drawn
     * are answered, and only while {@link #inWindow} holds: the feed's with 0 and search's without
     * its low bit, so both play into a TextureView the window draws and tone maps (#575), and the
     * slide from a search result into the opened video with 0, so that video never leaves the
     * window on TikTok's overlay layer either.
     */
    public static int videoSurfaceGate(String key, int value) {
        if (SEAMLESS_OPEN_GATE.equals(key)) {
            if (value == 0 || !inWindow()) return value;
            HookStatus.bound(FAMILY, "search result opened in the window");
            Logger.printInfo(() -> "SDR playback opens search results without TikTok's overlay layer: "
                    + key + " came back " + value);
            return 0;
        }
        boolean feed = SURFACE_VIEW_GATE.equals(key);
        if (!feed && !SEARCH_SURFACE_VIEW_GATE.equals(key)) return value;
        int answer = feed ? 0 : value & ~1;
        // Grayscale uses the same chooser without changing HDR gears or the decoder.
        if (VideoGrayscale.enabled()) return answer;
        if (answer == value || !inWindow()) return value;
        HookStatus.bound(FAMILY, "video drawn in the window");
        if (!describedWindow) {
            describedWindow = true;
            Logger.printInfo(() -> "SDR playback has TikTok draw videos in its window, where Android "
                    + "tone maps HDR to SDR: " + key + " came back " + value);
        }
        return answer;
    }

    /** Whether this Android tone maps an HDR video drawn in the window, so Draw videos inside TikTok has a row. */
    public static boolean windowToneMaps() {
        return sdk() >= WINDOW_TONE_MAPS_FROM;
    }

    /**
     * Whether TikTok is told to draw its videos in the window in this process: the patch is in,
     * the switch and Draw videos inside TikTok were on at the first ask and this is Android 13 or
     * later. With the second off the video keeps its own layer, which costs TikTok far less work
     * per frame (#698) but lets an unmarked HDR stream through. Kept for the life of
     * the process, because TikTok asks again for every later player and a feed with half its
     * videos on layers of their own is the mix Keep the middle unstretched had to work around
     * (#468). Fit the video to the screen asks too, so its own drawing knows where the video is.
     */
    public static boolean inWindow() {
        if (VideoGrayscale.enabled()) return true;
        Boolean settled = windowed;
        if (settled == null) {
            settled = sdk() >= WINDOW_TONE_MAPS_FROM && SettingsStatus.sdrPlaybackEnabled
                    && Settings.PLAY_SDR.get() && Settings.PLAY_SDR_IN_WINDOW.get();
            windowed = settled;
        }
        return settled;
    }

    /**
     * Called each time TikTok's player hangs its layer ({@code PlayerLayers}): on Android 15 and
     * later the layer's desired HDR headroom goes to 1, so the panel stays at SDR brightness
     * whatever the stream is. With the switch off, a layer this held goes back to no limit.
     */
    public static void holdLayer(Object layer) {
        if (layer == null || sdk() < 35) return;
        boolean on;
        try {
            on = SettingsStatus.sdrPlaybackEnabled && Settings.PLAY_SDR.get();
            synchronized (HELD) {
                if (on == HELD.containsKey(layer)) return;
                if (on) {
                    HELD.put(layer, Boolean.TRUE);
                } else {
                    HELD.remove(layer);
                }
            }
            Headroom headroom = headroomForTests;
            if (headroom != null) {
                headroom.set(layer, on ? SDR_HEADROOM : 0f);
            } else {
                setHeadroom(layer, on ? SDR_HEADROOM : 0f);
            }
        } catch (Throwable failure) {
            // Marked all the same, so a layer that can't take it isn't tried on every reparent.
            HookStatus.threw(FAMILY, "player layer headroom", failure);
            return;
        }
        if (!on) return;
        HookStatus.bound(FAMILY, "player layer headroom");
        if (describedLayer) return;
        describedLayer = true;
        Logger.printInfo(() -> "SDR playback held the player's layer at SDR brightness (HDR headroom "
                + SDR_HEADROOM + ", Android 15+)");
    }

    /**
     * The layer a player draws into: TTPlayerSurface keeps its SurfaceControl in a field of that
     * type (ProGuard named it), the only one it has. Null for anything else.
     */
    public static Object layerOf(Object player) {
        if (player == null) return null;
        try {
            Class<?> type = player.getClass();
            Field field;
            synchronized (LAYER_FIELDS) {
                if (LAYER_FIELDS.containsKey(type)) {
                    field = LAYER_FIELDS.get(type);
                } else {
                    field = layerField(type);
                    LAYER_FIELDS.put(type, field);
                }
            }
            return field == null ? null : field.get(player);
        } catch (Throwable unreadable) {
            return null;
        }
    }

    private static Field layerField(Class<?> type) {
        for (Class<?> at = type; at != null && at != Object.class; at = at.getSuperclass()) {
            for (Field field : at.getDeclaredFields()) {
                if (!"android.view.SurfaceControl".equals(field.getType().getName())) continue;
                field.setAccessible(true);
                return field;
            }
        }
        return null;
    }

    /** {@code SurfaceControl.Transaction.setDesiredHdrHeadroom}, Android 15's, read by name. */
    private static void setHeadroom(Object layer, float ratio) throws Exception {
        Class<?> control = Class.forName("android.view.SurfaceControl");
        Class<?> type = Class.forName("android.view.SurfaceControl$Transaction");
        Object transaction = type.getConstructor().newInstance();
        try {
            type.getMethod("setDesiredHdrHeadroom", control, float.class).invoke(transaction, layer, ratio);
            type.getMethod("apply").invoke(transaction);
        } finally {
            type.getMethod("close").invoke(transaction);
        }
    }

    private static int sdk() {
        return sdkForTests != 0 ? sdkForTests : Build.VERSION.SDK_INT;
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
        describedLayer = false;
        describedWindow = false;
        windowed = null;
        headroomForTests = null;
        sdkForTests = 0;
        synchronized (HELD) {
            HELD.clear();
        }
        synchronized (LAYER_FIELDS) {
            LAYER_FIELDS.clear();
        }
        synchronized (MODELS) {
            MODELS.clear();
        }
        PreferredGears.resetForTests();
    }
}
