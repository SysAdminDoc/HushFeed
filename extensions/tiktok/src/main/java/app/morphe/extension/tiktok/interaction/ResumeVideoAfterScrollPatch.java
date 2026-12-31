/*
 * Copyright 2026 icysymmetra/tiktok-patches-for-morphe contributors
 * https://github.com/icysymmetra/tiktok-patches-for-morphe
 */
package app.morphe.extension.tiktok.interaction;

import java.util.LinkedHashMap;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;

public final class ResumeVideoAfterScrollPatch {
    /** How many TikTok Lite videos keep a position, the least recently touched going first. */
    static final int LITE_POSITIONS = 50;

    /** A TikTok Lite position earlier than this is as good as the start, and isn't kept. */
    static final long LITE_EARLIEST_MS = 1_000;

    /** TikTok Lite's kept positions in ms by video id, for this run of the app only. */
    private static final Map<String, Long> litePositions = new LinkedHashMap<String, Long>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > LITE_POSITIONS;
        }
    };

    private ResumeVideoAfterScrollPatch() {
    }

    public static boolean shouldResumeVideoAfterScroll() {
        return Settings.RESUME_VIDEO_AFTER_SCROLL.get();
    }

    /**
     * TikTok stores a position for every feed it plays and then refuses to hand one back unless
     * the feed's event type is in its own allow list, which on 46.2.3 covers For You and the
     * profile and history pages but not Following or Friends. With the setting on, every feed
     * that has a stored position gets it.
     *
     * @param appAllowsThisFeed what TikTok's own event type check answered.
     */
    public static boolean allowResumeInThisFeed(boolean appAllowsThisFeed) {
        return appAllowsThisFeed || Settings.RESUME_VIDEO_AFTER_SCROLL.get();
    }

    public static boolean shouldClearCompletedProgress(long position, long duration) {
        return Settings.RESUME_VIDEO_AFTER_SCROLL.get() && duration > 0 && position >= duration;
    }

    /**
     * TikTok Lite (#860): a player session is about to pause, which it also does on its way to a
     * stop, a release or sleep, so this is where a scrolled-away video was. A video that played to
     * the end loses its position and starts over. A position under a second, or the -1 a session
     * whose engine is already gone answers, leaves what was kept alone.
     *
     * @param video       the session's video id.
     * @param position    where the video is, in ms.
     * @param duration    how long it is, in ms, or -1.
     * @param completions how many times it played to the end since the session prepared it.
     */
    public static void recordLitePosition(String video, long position, long duration, int completions) {
        if (video == null || video.isEmpty()) return;
        try {
            if (!Settings.RESUME_VIDEO_AFTER_SCROLL.get()) return;
            synchronized (litePositions) {
                if (completions > 0 || (duration > 0 && position >= duration)) {
                    litePositions.remove(video);
                } else if (position >= LITE_EARLIEST_MS) {
                    litePositions.put(video, position);
                }
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not keep where a TikTok Lite video was", ex);
        }
    }

    /**
     * TikTok Lite (#860): a player session is about to prepare a video. Lite starts it at the
     * position its own start map holds for the id, a map it fills when it puts a session to sleep
     * and empties on every prepare. A kept position goes in there unless Lite put one in already.
     *
     * @param starts Lite's start map, ms by video id.
     * @param video  the id the session is preparing.
     */
    public static void queueLiteStart(Map<Object, Object> starts, String video) {
        if (starts == null || video == null || video.isEmpty()) return;
        try {
            if (!Settings.RESUME_VIDEO_AFTER_SCROLL.get()) return;
            Long position;
            synchronized (litePositions) {
                position = litePositions.get(video);
            }
            if (position == null || starts.containsKey(video)) return;
            starts.put(video, position);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not hand TikTok Lite a video's position", ex);
        }
    }

    static void resetForTests() {
        synchronized (litePositions) {
            litePositions.clear();
        }
    }
}
