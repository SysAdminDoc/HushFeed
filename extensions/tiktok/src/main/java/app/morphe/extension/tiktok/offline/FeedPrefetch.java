/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The upcoming videos the player buffers, independent of the saved Offline videos list. */
@SuppressWarnings("unused")
public final class FeedPrefetch {
    private static final String FAMILY = "feed prefetch";

    private FeedPrefetch() {
    }

    /** The player can start before the first feed view is ready. */
    private static int window() {
        try {
            return Settings.FEED_PREFETCH_COUNT.get();
        } catch (RuntimeException | LinkageError error) {
            Logger.printException(() -> "Could not read the feed preload count", error);
            return 0;
        }
    }

    /**
     * The native player's feed strategy. Both TikTok's built-in and downloaded settings go
     * through this setter. Leave the other scenes and each task's byte budget alone.
     */
    public static String strategy(int id, String json) {
        if (id != 0x7919 || json == null) return json;
        int ahead = window();
        if (ahead <= 0) return json;
        try {
            JSONObject root = new JSONObject(json);
            JSONObject strategy = root.getJSONObject("strategy_center_v1")
                    .getJSONObject("feed").getJSONObject("preload_strategy");
            JSONArray tasks = strategy.getJSONArray("tasks");
            if (tasks.length() == 0) return json;
            JSONObject first = tasks.getJSONObject(0);
            if (first.optInt("offset", 0) != 0 || first.getInt("count") <= 0) return json;
            first.put("count", ahead);
            // Later passes may fetch more bytes per video. Keep them within the same window.
            for (int i = tasks.length() - 1; i > 0; --i) {
                JSONObject task = tasks.getJSONObject(i);
                int offset = task.optInt("offset", 0);
                if (offset >= ahead) tasks.remove(i);
                else if (offset >= 0 && task.getInt("count") > ahead - offset) {
                    task.put("count", ahead - offset);
                }
            }
            HookStatus.bound(FAMILY, "native player " + ahead);
            return root.toString();
        } catch (JSONException ignored) {
            // Other strategies, including engine_default, can share this algorithm id.
            return json;
        }
    }

    /** For You often requests only six posts. Leave room for the one on screen as well. */
    public static Integer request(Integer original) {
        int ahead = window();
        if (ahead <= 0 || original == null || original <= 0 || original > ahead) return original;
        HookStatus.bound(FAMILY, "feed request " + (ahead + 1));
        return ahead + 1;
    }

    /** Older player, forward only. A cached next post can move the task's starting offset. */
    public static int count(int nativeCount, int offset) {
        int ahead = window();
        if (ahead <= 0 || nativeCount <= 0 || offset < 0) return nativeCount;
        HookStatus.bound(FAMILY, "legacy player " + ahead);
        return Math.max(0, ahead - offset);
    }

    /** Schedule the forward task on the first playback tick instead of waiting for completion. */
    public static int progress(int nativeProgress) {
        return window() > 0 ? 0 : nativeProgress;
    }
}
