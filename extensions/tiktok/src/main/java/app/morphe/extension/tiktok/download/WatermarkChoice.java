/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.os.SystemClock;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import java.lang.ref.WeakReference;
import java.util.List;

/**
 * Which copy of one photo post the Share sheet's two Download buttons asked for (#873). TikTok's own
 * photo picker opens between the tap and the save, so the answer waits here under the post's id,
 * and every place that picks a photo's copy asks here before it reads Remove watermark. A video's
 * buttons save at once and never leave one.
 */
final class WatermarkChoice {
    /** Long enough to look through a post's photos. After that the usual setting answers again. */
    static final long KEPT_MS = 10 * 60_000L;

    private static final class Made {
        final String id;
        final WeakReference<Object> post;
        final boolean marked;
        final long at = SystemClock.elapsedRealtime();

        Made(String id, Object post, boolean marked) {
            this.id = id;
            this.post = new WeakReference<>(post);
            this.marked = marked;
        }
    }

    private static volatile Made made;

    private WatermarkChoice() {}

    static void make(Object post, boolean marked) {
        String id = Reflect.string(post, "getAid", "aid");
        made = id == null ? null : new Made(id, post, marked);
    }

    static void clear() {
        made = null;
    }

    /** True for the marked copy, false for the clean one, null when no button was tapped for it. */
    static Boolean of(Object post) {
        Made current = made;
        if (current == null || post == null || !Settings.DOWNLOAD_WATERMARK_BUTTONS.get()
                || SystemClock.elapsedRealtime() - current.at > KEPT_MS
                || !current.id.equals(Reflect.string(post, "getAid", "aid"))) return null;
        return current.marked;
    }

    /** Whether {@code post}'s photos are saved without the watermark. */
    static boolean clean(Object post) {
        Boolean chosen = of(post);
        return chosen == null ? DownloadsPatch.shouldRemoveWatermark() : !chosen;
    }

    /**
     * The clip of a live photo, whose copy is picked from the video alone. It gets the post's
     * answer when it's one of the clips the post holds.
     */
    static boolean cleanClip(Object clip) {
        Made current = made;
        Object post = current == null ? null : current.post.get();
        Object info = Reflect.property(post, "getPhotoModeImageInfo", "photoModeImageInfo");
        Object photos = Reflect.property(info, "getImageList", "imageList");
        if (clip != null && photos instanceof List<?>) {
            for (Object photo : (List<?>) photos) {
                Object live = Reflect.property(photo, "getLivePhotoStruct", "livePhotoStruct");
                if (live != null && Reflect.property(live, "getVideoModel", "videoModel") == clip) return clean(post);
            }
        }
        return DownloadsPatch.shouldRemoveWatermark();
    }
}
