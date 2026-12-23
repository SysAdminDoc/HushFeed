/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keeps a LIVE you broadcast from the phone at the quality it started with (issue #778).
 *
 * <p>TikTok's server sends the encoder's settings when a LIVE starts: the picture's size and frame
 * rate, and a bitrate with the lowest and highest it may move between. Two things then lower the
 * quality on the phone. The bitrate follows the upload down to its lowest value, and a rule engine
 * sends commands that shrink the picture or drop its frame rate when the network or the phone
 * falls behind. TikTok has two such engines, and which of them a LIVE gets is up to its servers.
 *
 * <p>With the switch on, the lowest bitrate is the one the LIVE starts at, and a command that would
 * take the picture below its starting size or frame rate is turned down. The bitrate can still go
 * up, a command for a bigger or smoother picture still runs, and so do the engine's other commands
 * (effects, noise removal), which cost the picture nothing. Off, paused, or a failure in here, and
 * TikTok's own values stand.
 */
public final class BroadcastQuality {
    static final String FAMILY = "LIVE broadcast quality";

    /**
     * The rule engine's commands that carry a picture size and frame rate, each with the names it
     * gives the width, the height, the frame rate, and the size of the step before or after it (the
     * camera's, or the encoder's). The last two only run with guests in the LIVE.
     */
    private static final Map<String, String[]> PICTURE_COMMANDS = new HashMap<>();
    static {
        String[] own = {"width", "height", "fps", "cap_width", "cap_height"};
        PICTURE_COMMANDS.put("updateFPSAndResolution", own);
        PICTURE_COMMANDS.put("updateGameFPSAndResolution", own);
        PICTURE_COMMANDS.put("updateDualDeviceFPSAndResolution", own);
        PICTURE_COMMANDS.put("updateSimulcast", new String[] {
                "res_effect_width", "res_effect_height", "effect_fps", "res_cap_width", "res_cap_height"});
        PICTURE_COMMANDS.put("updateLinkMicPerformanceParams", new String[] {
                "effect_width", "effect_height", "fps", "encode_width", "encode_height"});
    }

    /** What the LIVE started at, in pixels a frame and frames a second. 0 while that isn't known. */
    private static volatile long startPixels;
    private static volatile int startFrames;
    /** The bitrate the LIVE started with, or 0 while that isn't known. */
    private static volatile int startBitrate;

    private BroadcastQuality() {
    }

    /**
     * The encoder settings a LIVE starts with, before TikTok reads them. Comes back with the lowest
     * bitrate raised to the starting one, or as it was when there's nothing to raise.
     */
    @Nullable
    public static String settings(@Nullable String text) {
        if (text == null || text.isEmpty()) return text;
        startPixels = 0;
        startFrames = 0;
        startBitrate = 0;
        try {
            if (!Settings.KEEP_LIVE_QUALITY_UP.get()) return text;
            JSONObject all = new JSONObject(text);
            JSONObject push = all.optJSONObject("PushBase");
            if (push == null) return text;
            startPixels = (long) push.optInt("width") * push.optInt("height");
            startFrames = push.optInt("fps");
            HookStatus.bound(FAMILY, "start settings");
            int lowest = push.optInt("minBitrate");
            int start = startRate(push.optInt("defaultBitrate"), push.optInt("maxBitrate"));
            startBitrate = start;
            Logger.printInfo(() -> "LIVE broadcast: starts at " + push.optInt("width") + "x" + push.optInt("height")
                    + ", " + push.optInt("fps") + " fps, bitrate " + lowest + " to " + push.optInt("maxBitrate")
                    + " from " + start);
            if (lowest <= 0 || lowest >= start) return text;
            push.put("minBitrate", start);
            return all.toString();
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not read a LIVE's start settings", failure);
            return text;
        }
    }

    /**
     * Whether a command of the rule engine would take the picture below what the LIVE started at.
     * True leaves the command undone.
     */
    @SuppressWarnings("rawtypes")
    public static boolean lowers(@Nullable String command, @Nullable Map values) {
        try {
            String[] names = PICTURE_COMMANDS.get(command);
            return names != null && lowers(number(values, names[0]), number(values, names[1]),
                    number(values, names[2]), number(values, names[3]), number(values, names[4]));
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not read a LIVE quality command", failure);
            return false;
        }
    }

    /**
     * The same for a picture command of TikTok's newer engine, which hands over the numbers
     * themselves. The size of the step next to it, the camera's or the encoder's, comes along when
     * that changes too, and is 0 when it doesn't.
     */
    public static boolean lowers(int width, int height, int frames, int otherWidth, int otherHeight) {
        try {
            if (!Settings.KEEP_LIVE_QUALITY_UP.get()) return false;
            long pixels = (long) width * height;
            long other = (long) otherWidth * otherHeight;
            // A start that wasn't read leaves nothing to compare with, so the picture stays as it is.
            if (startPixels > 0 && pixels >= startPixels && frames >= startFrames
                    && (other <= 0 || other >= startPixels)) return false;
            HookStatus.bound(FAMILY, "lower picture turned down");
            Logger.printDebug(() -> "LIVE broadcast: a picture of " + pixels + " pixels, " + frames
                    + " fps turned down");
            return true;
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not check a LIVE's new picture", failure);
            return false;
        }
    }

    /**
     * A new bitrate range on its way to the encoder, as starting, lowest and highest. TikTok makes
     * one when a guest joins or the picture changes, with its own lowest value again. It goes no
     * lower than the LIVE's start, unless TikTok's highest is under that.
     */
    public static void hold(@Nullable int[] range) {
        try {
            if (range == null || range.length < 3 || !Settings.KEEP_LIVE_QUALITY_UP.get()) return;
            int start = startRate(Math.max(range[0], startBitrate), range[2]);
            if (range[1] <= 0 || range[1] >= start) return;
            HookStatus.bound(FAMILY, "bitrate held");
            range[1] = start;
            range[0] = Math.max(range[0], start);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not hold a LIVE's bitrate", failure);
        }
    }

    /** The starting bitrate, never past the highest one TikTok allows. */
    private static int startRate(int start, int highest) {
        return highest > 0 ? Math.min(start, highest) : start;
    }

    @SuppressWarnings("rawtypes")
    private static int number(@Nullable Map values, String key) {
        Object value = values == null ? null : values.get(key);
        if (value instanceof Number) return ((Number) value).intValue();
        try {
            return value == null ? 0 : Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }

    static void resetForTests() {
        startPixels = 0;
        startFrames = 0;
        startBitrate = 0;
    }
}
