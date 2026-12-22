/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The upcoming videos the player buffers, independent of the saved Offline videos list. */
@SuppressWarnings("unused")
public final class FeedPrefetch {
    private static final String FAMILY = "feed prefetch";

    private FeedPrefetch() {
    }

    /** The player can start before the first feed view is ready. */
    private static int window() {
        try {
            int count = Settings.FEED_PREFETCH_COUNT.get();
            return count > 0 && !FeedStartupBuffer.savingData() ? count : 0;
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
        // 48.3.3 sends a separate preload policy for the home feed. Its scene_feed
        // sibling belongs to other panels, including their own backward preload rules.
        if ((id != 0x7919 && id != 0x7922) || json == null) return json;
        String scene = id == 0x7922 ? "scene_home_page" : "feed";
        int ahead = window();
        if (ahead <= 0) return json;
        try {
            JSONObject root = new JSONObject(json);
            JSONObject strategy = root.getJSONObject("strategy_center_v1")
                    .getJSONObject(scene).getJSONObject("preload_strategy");
            if (id == 0x7922 && !"dynamic".equals(strategy.optString("name"))) return json;
            JSONArray tasks = strategy.getJSONArray("tasks");
            if (tasks.length() == 0) return json;
            JSONObject first = tasks.getJSONObject(0);
            if (first.optInt("offset", 0) != 0 || first.getInt("count") <= 0) return json;
            first.put("count", ahead);
            if (id == 0x7922) {
                // The downloaded dynamic policy caps the task separately on fast and slow links.
                if (strategy.optInt("high_max_count", 0) > 0) strategy.put("high_max_count", ahead);
                if (strategy.optInt("low_max_count", 0) > 0) strategy.put("low_max_count", ahead);
            }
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

    // Only the opening For You video gets extra pages. All deliveries run on the UI thread.
    private static int startup = -1, previous = -1, boundRows, delivery;
    private static String openingId;

    private static WeakReference<Object> owner = new WeakReference<>(null);

    /** Only the first refresh owns the startup buffer, even if another panel opens the same post. */
    public static void refreshed(Object panel, List<?> posts, boolean more, String loader) {
        if (startup != -1) {
            owner.clear();
            startup = 0;
            return;
        }
        startup = SettingsStatus.feedPrefetchEnabled ? window() : 0;
        if (startup <= 0 || posts == null || posts.isEmpty()) {
            startup = 0;
            return;
        }
        Object first = Reflect.invoke(posts.get(0), "getAid");
        if (!(first instanceof String id) || id.isEmpty()) {
            startup = 0;
            return;
        }
        owner = new WeakReference<>(panel);
        openingId = id;
        delivered(panel, posts, more, loader);
    }

    /** Let the pager bind its rows before requesting another page. */
    public static void delivered(Object panel, List<?> posts, boolean more, String loader) {
        if (startup <= 0 || panel != owner.get()) return;
        int ticket = ++delivery;
        boolean canPage = more && posts != null && !posts.isEmpty();
        int received = posts == null ? 0 : posts.size();
        int prior = boundRows > 0 && posts != Reflect.invoke(panel, "getAwemeList") ? boundRows : 0;
        int expectedRows = prior + Math.min(received, startup + 1);
        Utils.runOnMainThread(() -> checkPage(panel, loader, ticket, expectedRows, canPage, 6));
    }

    static boolean ownsPanel(Object panel) {
        return owner.get() == panel;
    }

    private static void checkPage(Object panel, String loader, int ticket, int expected, boolean more, int retries) {
        if (ticket != delivery || startup <= 0 || !ownsPanel(panel)) return;
        if (window() != startup) {
            startup = 0;
            return;
        }
        try {
            boolean ready = Boolean.TRUE.equals(Reflect.invoke(panel, "isViewValid"))
                    && Boolean.TRUE.equals(Reflect.invoke(panel, "isResumed"));
            Object list = ready ? Reflect.invoke(panel, "getAwemeList") : null;
            Object current = ready ? Reflect.invoke(panel, "getCurrentAweme") : null;
            if (!(list instanceof List<?> rows) || rows.isEmpty()
                    || !(Reflect.invoke(current, "getAid") instanceof String id) || id.isEmpty()) {
                // Delivery can beat the first frame. A new page cancels this wait.
                if (retries > 0) {
                    Utils.runOnMainThreadDelayed(() -> checkPage(panel, loader, ticket, expected, more, retries - 1), 100);
                } else {
                    startup = 0;
                }
                return;
            }
            if (!id.equals(openingId) || !id.equals(Reflect.invoke(rows.get(0), "getAid"))) {
                startup = 0;
                return;
            }
            Set<String> seen = new HashSet<>();
            seen.add(id);
            Set<String> media = new HashSet<>();
            media.add(mediaId(current, id));
            int videos = 0;
            for (int i = 1; i < rows.size() && videos < startup; i++) {
                String key = playableId(rows.get(i));
                if (key != null && seen.add(key) && media.add(mediaId(rows.get(i), key))) videos++;
            }
            // A pager can bind an ad before the last playable post in the same page.
            if (videos < startup && (!more || videos <= previous || rows.size() < expected) && retries > 0) {
                Utils.runOnMainThreadDelayed(() -> checkPage(panel, loader, ticket, expected, more, retries - 1), 100);
                return;
            }
            if (!more || videos >= startup || videos <= previous) {
                int target = startup;
                startup = 0;
                if (videos >= target) new FeedStartupBuffer(panel, id, target).run();
                return;
            }
            previous = videos;
            boundRows = rows.size();
            // This is TikTok's normal load-more entry. It checks whether a read is in flight.
            panel.getClass().getMethod(loader, String.class).invoke(panel, "default_prefetch");
            HookStatus.bound(FAMILY, "pager check " + startup);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            startup = 0;
            HookStatus.threw(FAMILY, "pager check", failure);
        }
    }

    static String mediaId(Object row, String post) {
        Object id = Reflect.invoke(Reflect.invoke(row, "getVideo"), "getVideoId");
        return id instanceof String value && !value.isEmpty() ? value : post;
    }

    static String playableId(Object row) {
        Object aid = Reflect.invoke(row, "getAid");
        return aid instanceof String id && !id.isEmpty() && Reflect.invoke(row, "getVideo") != null
                && Boolean.FALSE.equals(Reflect.invoke(row, "isAd"))
                && Reflect.invoke(row, "getPhotoModeImageInfo") == null ? id : null;
    }

    static void resetPagingForTests() {
        startup = previous = -1;
        boundRows = 0;
        openingId = null;
        owner.clear();
        delivery++;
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
