/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Leaves a feed video at the size you pinched it to (#732).
 *
 * <p>TikTok's own pinch zooms a feed video and lets it spring back as the fingers lift. The helper
 * behind it can also leave the video where it is and keep its edges on the screen's, two answers it
 * takes as it's made, and the feed always says no to both. With the switch on it says yes. TikTok
 * puts the size back for a video the finger pinched to nothing, so the patch puts it back for one you
 * move away from too, or the next video to use the same view would start zoomed.
 */
public final class FeedZoom {
    static final String FAMILY = "feed zoom";

    private FeedZoom() {
    }

    /** Whether a zoomed video stays zoomed, asked as TikTok makes each video's pinch. */
    public static boolean stays() {
        HookStatus.bound(FAMILY, "pinch");
        return !Setting.isPaused() && Settings.KEEP_VIDEO_ZOOM.get();
    }

    /**
     * The smallest size a pinch may reach. Some accounts may shrink a video below its own size, and
     * TikTok's edge keeping throws on that, so a video that stays zoomed stops at its own size. That is
     * also where TikTok's pinch leaves Clear display.
     */
    public static float smallest(float served) {
        return stays() ? Math.max(1f, served) : served;
    }
}
