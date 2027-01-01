/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.speed;

import app.morphe.extension.tiktok.feedfilter.CreatorIdentity;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The playback speed kept for each creator, by account id, so a changed @name keeps its speed.
 * Saved as "id:speed" pairs with the last one picked at the end, which is the order they go in
 * once there are {@link #LIMIT} of them.
 */
public final class CreatorSpeeds {
    static final int LIMIT = 500;

    private CreatorSpeeds() {
    }

    static boolean enabled() {
        return Settings.SPEED_PER_CREATOR.get();
    }

    /** Who posted the video, or "" when the switch is off or the video doesn't say. */
    static String creatorOf(Aweme aweme) {
        if (aweme == null || !enabled()) return "";
        String uid = CreatorIdentity.uidOf(aweme);
        return uid == null || uid.indexOf(',') >= 0 || uid.indexOf(':') >= 0 ? "" : uid;
    }

    /** The speed kept for {@code uid}, or NaN. */
    static float speedFor(String uid) {
        if (uid.isEmpty() || !enabled()) return Float.NaN;
        Float speed = read().get(uid);
        return speed == null ? Float.NaN : speed;
    }

    /** Keeps {@code speed} for {@code uid}, or forgets them when it's what everyone starts at. */
    static void keep(String uid, float speed, float usual) {
        Map<String, Float> speeds = read();
        boolean had = speeds.remove(uid) != null;
        if (Float.compare(speed, usual) != 0) {
            speeds.put(uid, speed);
        } else if (!had) {
            return;
        }
        Iterator<String> oldest = speeds.keySet().iterator();
        while (speeds.size() > LIMIT) {
            oldest.next();
            oldest.remove();
        }
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, Float> each : speeds.entrySet()) {
            if (text.length() > 0) text.append(',');
            text.append(each.getKey()).append(':').append(PlaybackSpeedPatch.speedLabel(each.getValue()));
        }
        Settings.CREATOR_SPEEDS.save(text.toString());
    }

    public static int count() {
        return read().size();
    }

    /** What's readable of the saved list. A backup can be edited by hand, so a bad pair is left out. */
    private static Map<String, Float> read() {
        Map<String, Float> speeds = new LinkedHashMap<>();
        for (String pair : Settings.CREATOR_SPEEDS.get().split(",")) {
            int colon = pair.indexOf(':');
            if (colon <= 0) continue;
            float speed = PlaybackSpeedPatch.parseHoldSpeed(pair.substring(colon + 1));
            if (!Float.isNaN(speed)) speeds.put(pair.substring(0, colon).trim(), speed);
        }
        return speeds;
    }
}
