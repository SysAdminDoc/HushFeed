/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.playback;

import android.media.MediaFormat;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Asks Android for a video decoder without real-time priority. Qualcomm's driver on some new
 * chips holds the frames of a real-time decoder back and hands them over in groups. TikTok
 * opens its sound decoders through the same method, and those stay as they are.
 */
public final class DecoderPriority {
    /** Formats already logged, so a feed of videos costs one line per format. */
    private static final Set<String> DESCRIBED = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private DecoderPriority() {}

    /** The format TikTok's decoder wrapper is about to configure a decoder with. */
    public static void setDecoderPriority(MediaFormat format) {
        if (!SettingsStatus.decoderPriorityEnabled || !Settings.LOW_PRIORITY_DECODE.get()) return;
        String mime = format.getString(MediaFormat.KEY_MIME);
        if (mime == null || !mime.startsWith("video/")) return;
        format.setInteger(MediaFormat.KEY_PRIORITY, 1);
        if (DESCRIBED.add(mime)) {
            Logger.printInfo(() -> "Asked for a " + mime + " decoder at low priority");
        }
    }

    static void resetForTests() {
        DESCRIBED.clear();
    }
}
