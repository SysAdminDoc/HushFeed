/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.offline;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.SystemClock;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.PlayerCache;
import app.morphe.extension.tiktok.download.QualitySelector;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Fill gaps in the first For You window after the adaptive player has had a head start. */
class FeedStartupBuffer implements Runnable {
    private static final String FAMILY = "feed prefetch";
    private final WeakReference<Object> panel;
    private final String opening;
    private final int target;
    private final long start = SystemClock.elapsedRealtime();
    private final Set<String> posts = new HashSet<>();
    private final Set<String> videos = new HashSet<>();
    private final Set<String> media = new HashSet<>();
    private int distinct;

    FeedStartupBuffer(Object panel, String opening, int target) {
        this.panel = new WeakReference<>(panel);
        this.opening = opening;
        this.target = target;
        posts.add(opening);
    }

    // Both bodies are bound to public static methods in the target dex by the patch.
    static boolean loadSegment(int bytes, Object post, String tag) {
        return false;
    }

    static int saverMode() {
        return 0;
    }

    static boolean savingData() {
        try {
            return saverMode() != 0;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "data saver", failure);
            return true;
        }
    }

    boolean allowed() {
        Context context = Utils.getContext();
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        NetworkCapabilities caps = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
        return cm != null && permits(caps, cm.isActiveNetworkMetered(), saverMode());
    }

    static boolean permits(NetworkCapabilities caps, boolean metered, int saver) {
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                && !metered && saver == 0;
    }

    void background(Runnable read) {
        Utils.runOnBackgroundThread(read);
    }

    boolean preload(int bytes, Object post) {
        return loadSegment(bytes, post, "");
    }

    boolean owns(Object owner) {
        return FeedPrefetch.ownsPanel(owner);
    }

    private List<?> active() {
        Object owner = panel.get();
        if (owner == null || !owns(owner) || target <= 0 || target > 20 || SystemClock.elapsedRealtime() - start > 35000
                || !SettingsStatus.feedPrefetchEnabled || Settings.FEED_PREFETCH_COUNT.get() != target
                || !Boolean.TRUE.equals(Reflect.invoke(owner, "isViewValid"))
                || !Boolean.TRUE.equals(Reflect.invoke(owner, "isResumed"))
                || !opening.equals(Reflect.invoke(Reflect.invoke(owner, "getCurrentAweme"), "getAid"))
                || !(Reflect.invoke(owner, "getAwemeList") instanceof List<?> rows) || rows.isEmpty()
                || !opening.equals(Reflect.invoke(rows.get(0), "getAid"))) return null;
        return rows;
    }

    @Override public void run() {
        try {
            List<?> rows = active();
            if (rows == null || distinct >= target) return;
            // Check the panel during the wait, so leaving it cancels the work.
            if (SystemClock.elapsedRealtime() - start < 9000) {
                Utils.runOnMainThreadDelayed(this, 850);
                return;
            }
            if (!allowed()) return;
            if (videos.isEmpty()) videos.add(FeedPrefetch.mediaId(rows.get(0), opening));
            for (int i = 1; i < rows.size(); i++) {
                Object post = rows.get(i);
                String id = FeedPrefetch.playableId(post);
                if (id == null || !posts.add(id) || !videos.add(FeedPrefetch.mediaId(post, id))) continue;
                Object current = rows.get(0);
                background(() -> inspect(post, current));
                return;
            }
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "startup queue", failure);
        }
    }

    private void inspect(Object post, Object current) {
        try {
            if (media.isEmpty()) media.addAll(keys(current));
            Set<String> keys = keys(post);
            boolean unique = !keys.isEmpty() && Collections.disjoint(media, keys);
            media.addAll(keys);
            boolean missing = unique;
            if (missing) for (String key : keys) {
                if (PlayerCache.hasBufferedBytes(key)) {
                    missing = false;
                    break;
                }
            }
            boolean send = missing;
            Utils.runOnMainThread(() -> finish(post, unique, send));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "startup cache", failure);
        }
    }

    private void finish(Object post, boolean unique, boolean missing) {
        try {
            List<?> rows = active();
            if (rows == null || !rows.contains(post) || !allowed()) return;
            if (unique) distinct++;
            if (missing && preload(512 * 1024, post)) HookStatus.bound(FAMILY, "startup segment");
            Utils.runOnMainThreadDelayed(this, 850);
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "startup segment", failure);
        }
    }

    private static Set<String> keys(Object post) {
        Object video = Reflect.invoke(post, "getVideo");
        Set<String> keys = new HashSet<>();
        for (String getter : new String[]{"getPlayAddr", "getPlayAddrH264", "getH264PlayAddr", "getPlayAddrBytevc1"}) {
            add(keys, Reflect.invoke(video, getter));
        }
        if (QualitySelector.rawGears(video) instanceof List<?> gears) {
            for (Object gear : gears) add(keys, Reflect.invoke(gear, "getPlayAddr"));
        }
        return keys;
    }

    private static void add(Set<String> keys, Object address) {
        if (address == null) return;
        for (String getter : new String[]{"getUrlKey", "getFileHash", "getUri"}) {
            Object value = Reflect.invoke(address, getter);
            if (value instanceof String key && !key.isEmpty()) keys.add(key);
        }
    }
}
