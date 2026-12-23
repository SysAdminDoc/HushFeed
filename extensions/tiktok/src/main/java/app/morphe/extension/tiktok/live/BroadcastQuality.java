/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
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
 * take the picture below its starting size or frame rate is turned down. With guests in the LIVE
 * TikTok lays the pictures out anew, often smaller than the LIVE started, so a guests' command is
 * held to what the layout set, or to the last command that ran. The bitrate can still go
 * up, a command for a bigger or smoother picture still runs, and so do the engine's other commands
 * (effects, noise removal), which cost the picture nothing. Off, paused, or a failure in here, and
 * TikTok's own values stand.
 */
public final class BroadcastQuality {
    static final String FAMILY = "LIVE broadcast quality";

    /**
     * The rule engine's commands that carry a picture size and frame rate, each with the names it
     * gives the width, the height, the frame rate, and the size of the camera's picture before it.
     */
    private static final Map<String, String[]> PICTURE_COMMANDS = new HashMap<>();
    static {
        String[] own = {"width", "height", "fps", "cap_width", "cap_height"};
        PICTURE_COMMANDS.put("updateFPSAndResolution", own);
        PICTURE_COMMANDS.put("updateGameFPSAndResolution", own);
        PICTURE_COMMANDS.put("updateDualDeviceFPSAndResolution", own);
    }

    /**
     * What a LIVE with guests sends right now: the longer side of the picture and its frame rate,
     * and the same for the biggest stream made of it. 0 while that isn't known. Each of the two
     * commands that run with guests has a layout of its own, so each is held to its own.
     */
    private static final class Guests {
        private int size;
        private int frames;
        private int stream;
        private int streamFrames;

        synchronized void set(int newSize, int newFrames, int newStream, int newStreamFrames) {
            size = newSize;
            frames = newFrames;
            stream = newStream;
            streamFrames = newStreamFrames;
        }

        /** Whether the command goes below that. One that doesn't is what the LIVE sends from then on. */
        synchronized boolean lowers(boolean held, int newSize, int newFrames, int newStream, int newStreamFrames) {
            boolean said = newStream > 0;
            if (held && (newSize < size || newFrames < frames
                    || said && (newStream < stream || newStreamFrames < streamFrames))) return true;
            set(newSize, newFrames, said ? newStream : stream, said ? newStreamFrames : streamFrames);
            return false;
        }

        synchronized boolean is(int otherSize, int otherFrames) {
            return size == otherSize && frames == otherFrames;
        }
    }

    private static final Guests SIMULCAST = new Guests();
    private static final Guests LINK_MIC = new Guests();

    /** What the LIVE started at, in pixels a frame and frames a second. 0 while that isn't known. */
    private static volatile long startPixels;
    private static volatile int startSize;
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
        startSize = 0;
        startFrames = 0;
        startBitrate = 0;
        try {
            if (!Settings.KEEP_LIVE_QUALITY_UP.get()) return text;
            JSONObject all = new JSONObject(text);
            JSONObject push = all.optJSONObject("PushBase");
            if (push == null) return text;
            startPixels = (long) push.optInt("width") * push.optInt("height");
            startSize = Math.max(push.optInt("width"), push.optInt("height"));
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
     * Whether a command of the rule engine would take the picture below what the LIVE started at,
     * or with guests in it, below what it sends now. True leaves the command undone.
     */
    @SuppressWarnings("rawtypes")
    public static boolean lowers(@Nullable String command, @Nullable Map values) {
        try {
            if ("updateSimulcast".equals(command)) {
                return lowersSimulcast(number(values, "res_effect_width"), number(values, "res_effect_height"),
                        number(values, "effect_fps"), number(values, "width"), number(values, "height"),
                        number(values, "fps"));
            }
            if ("updateLinkMicPerformanceParams".equals(command)) {
                int frames = number(values, "fps");
                return lowersLinkMic(number(values, "effect_width"), number(values, "effect_height"), frames,
                        number(values, "encode_width"), number(values, "encode_height"), frames);
            }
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
     * themselves. The camera's size comes along when that changes too, and is 0 when it doesn't.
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
     * The same for the command that runs with guests in a LIVE sent in several sizes: the picture
     * with its frame rate, and the most the encoder may send of it.
     */
    public static boolean lowersSimulcast(int width, int height, int frames, int sentWidth, int sentHeight,
                                          int sentFrames) {
        return lowers(SIMULCAST, width, height, frames, sentWidth, sentHeight, sentFrames);
    }

    /** The same for the other command that runs with guests. Its one frame rate is for both sizes. */
    public static boolean lowersLinkMic(int width, int height, int frames, int sentWidth, int sentHeight,
                                        int sentFrames) {
        return lowers(LINK_MIC, width, height, frames, sentWidth, sentHeight, sentFrames);
    }

    private static boolean lowers(Guests now, int width, int height, int frames, int sentWidth, int sentHeight,
                                  int sentFrames) {
        try {
            if (!now.lowers(Settings.KEEP_LIVE_QUALITY_UP.get(), Math.max(width, height), frames,
                    Math.max(sentWidth, sentHeight), sentFrames)) return false;
            HookStatus.bound(FAMILY, "lower picture turned down");
            Logger.printDebug(() -> "LIVE broadcast with guests: " + width + "x" + height + ", " + frames
                    + " fps, sent at " + sentWidth + "x" + sentHeight + ", " + sentFrames + " fps, turned down");
            return true;
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not check a LIVE's new picture with guests", failure);
            return false;
        }
    }

    /**
     * The layout TikTok sets as guests come and go in a LIVE sent in several sizes, before it's
     * used: the camera's size, and the streams with the one it starts at. The picture is as big as
     * the LIVE's start, or as the camera's where that's smaller.
     */
    public static void guestStreams(@Nullable Object layout) {
        try {
            Object streams = Reflect.readField(layout, "streamConfigs");
            Object at = Reflect.readField(layout, "defaultIndex");
            int index = at instanceof Integer ? (Integer) at : 0;
            Object first = null;
            if (streams instanceof List && !((List<?>) streams).isEmpty()) {
                List<?> all = (List<?>) streams;
                first = all.get(index >= 0 && index < all.size() ? index : 0);
            }
            int camera = Math.max(whole(layout, "captureWidth"), whole(layout, "captureHeight"));
            int sent = Math.max(whole(first, "encodeWidth"), whole(first, "encodeHeight"));
            int sentFrames = whole(first, "fps");
            SIMULCAST.set(smaller(startSize, camera), smaller(startFrames, sentFrames), sent, sentFrames);
            Logger.printDebug(() -> "LIVE broadcast with guests: laid out with a camera picture of " + camera
                    + ", sent at " + sent + ", " + sentFrames + " fps");
        } catch (Throwable failure) {
            SIMULCAST.set(0, 0, 0, 0);
            Logger.printException(() -> "Could not read a LIVE's layout with guests", failure);
        }
    }

    /** The smaller of two sizes, or the one that's known. */
    private static int smaller(int one, int other) {
        return one <= 0 ? other : other <= 0 ? one : Math.min(one, other);
    }

    private static int whole(@Nullable Object from, String field) {
        Object value = from == null ? null : Reflect.readField(from, field);
        return value instanceof Integer ? (Integer) value : 0;
    }

    /**
     * The picture TikTok sets in the other kind of LIVE with guests, by a layout or by a command
     * that ran. A layout's comes with no limit on the encoder, which then sends it whole.
     */
    public static void guestPicture(int width, int height, int frames) {
        int size = Math.max(width, height);
        if (!LINK_MIC.is(size, frames)) LINK_MIC.set(size, frames, size, frames);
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
        startSize = 0;
        startFrames = 0;
        startBitrate = 0;
        SIMULCAST.set(0, 0, 0, 0);
        LINK_MIC.set(0, 0, 0, 0);
    }
}
