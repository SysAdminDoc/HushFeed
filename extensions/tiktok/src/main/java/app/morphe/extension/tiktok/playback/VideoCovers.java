/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.playback;

import android.view.View;

import app.morphe.extension.tiktok.settings.Settings;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

public final class VideoCovers {
    private VideoCovers() { }

    // The native cover goes away with the first frame. If playback stalls, keep its fallback.
    private static final long WAIT_MS = 1200;
    private static final WeakHashMap<View, Pending> pending = new WeakHashMap<>();

    /** Called after the full-screen player's own show and hide, never for grid thumbnails. */
    public static void onVisibility(View cover) {
        if (cover == null) return;
        // Repeated VISIBLE callbacks for one slow load share its deadline.
        if (cover.getVisibility() == View.VISIBLE && Settings.DELAY_VIDEO_COVERS.get()
                && pending.containsKey(cover)) {
            if (!pending.get(cover).shown && cover.getAlpha() != 0f) cover.setAlpha(0f);
            return;
        }
        Pending previous = pending.remove(cover);
        if (previous != null) {
            cover.removeCallbacks(previous);
            previous.restore(cover);
        }
        if (cover.getVisibility() != View.VISIBLE || !Settings.DELAY_VIDEO_COVERS.get()
                || cover.getAlpha() == 0f) return;
        Pending show = new Pending(cover);
        pending.put(cover, show);
        cover.setAlpha(0f);
        if (!cover.postDelayed(show, WAIT_MS)) show.run();
    }

    private static final class Pending implements Runnable {
        private final WeakReference<View> reference;
        private final float alpha;
        private boolean shown;

        Pending(View cover) {
            reference = new WeakReference<>(cover);
            alpha = cover.getAlpha();
        }

        @Override public void run() {
            View cover = reference.get();
            if (cover != null && pending.get(cover) == this) {
                shown = true;
                restore(cover);
            }
        }

        void restore(View cover) {
            if (cover.getAlpha() == 0f) cover.setAlpha(alpha);
        }
    }
}
