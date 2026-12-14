/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import java.util.Collections;
import java.util.List;

/**
 * Keep offline videos coming in For You (#627).
 *
 * <p>When For You comes back short, TikTok fills it from the videos it saved for offline viewing,
 * but its query takes only saved videos not watched yet, and it hands none over while fewer than
 * a server-set count ({@code offline_cache_self_keep_count}) are left unwatched. Before 0.88.0 the
 * saved videos For You showed never played, so none of them ever counted as watched and they kept
 * coming. Once they played, the few past the held-back count were watched and For You ran out.
 *
 * <p>With the switch on, the held-back count is none, and when For You's query finds no unwatched
 * saved video left, TikTok's own reset marks them all unwatched and the query runs again, so the
 * saved videos come round once more. Delete watched offline videos wants the opposite, so it
 * turns this off while it's on.
 */
@SuppressWarnings("unused")
public final class OfflineFeedReplay {
    static final String FAMILY = "offline feed replay";

    private OfflineFeedReplay() {
    }

    private static boolean on() {
        return Settings.OFFLINE_FEED_REPLAY.get() && !Settings.DELETE_WATCHED_OFFLINE_VIDEOS.get();
    }

    /**
     * How many unwatched saved videos For You leaves alone: TikTok's server count, or none with the
     * switch on. TikTok reads it once per run.
     */
    public static int selfKeepCount(int tiktok) {
        try {
            if (!on()) return tiktok;
            HookStatus.bound(FAMILY, "keeps none back");
            return 0;
        } catch (Throwable error) {
            Logger.printException(() -> "Could not read the offline feed switch", error);
            return tiktok;
        }
    }

    /**
     * The unwatched saved videos For You's query found, or null when there are none and the switch
     * is on, which has the patch mark every saved video unwatched and ask again. Never null otherwise.
     */
    public static List<?> unwatchedOrStartOver(List<?> unwatched) {
        try {
            if (unwatched != null && !unwatched.isEmpty()) return unwatched;
            if (!on()) return unwatched == null ? Collections.emptyList() : unwatched;
            HookStatus.bound(FAMILY, "started over");
            return null;
        } catch (Throwable error) {
            Logger.printException(() -> "Could not start the offline videos over", error);
            return unwatched == null ? Collections.emptyList() : unwatched;
        }
    }
}
