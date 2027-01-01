/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.os.SystemClock;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Repeat a section: the playing video loops between a start and an end picked from its hold menu.
 *
 * <p>TikTok's progress callback runs several times a second with the video's id, where it is and
 * how long it is. A tick at the section's end moves the player back to its start, and so does one
 * that jumps from inside the section to before it, which is TikTok replaying the whole video or a
 * drag on the progress bar. A tick for another video ends the repeat: this one was scrolled away.
 */
@SuppressWarnings("unused")
public final class RepeatSection {
    /** The shortest section. A shorter one would be mostly the player seeking. */
    static final long SHORTEST_MS = 1000;
    /** A section never reaches the video's last moment, where Auto scroll would move on. */
    static final long END_ROOM_MS = 300;
    /** How long a jump back waits for its own seek to land before it asks again. */
    static final long SETTLE_MS = 2000;

    /** The player's last report. */
    static final class Tick {
        final WeakReference<Object> controller;
        final String id;
        final long positionMs;
        final long durationMs;

        Tick(Object controller, String id, long positionMs, long durationMs) {
            this.controller = new WeakReference<>(controller);
            this.id = id;
            this.positionMs = positionMs;
            this.durationMs = durationMs;
        }
    }

    /** The stretch of one video that repeats. */
    static final class Section {
        final String id;
        final long startMs;
        final long endMs;

        Section(String id, long startMs, long endMs) {
            this.id = id;
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }

    interface Seeker {
        boolean seek(Object controller, long targetMs, long lengthMs);
    }

    static volatile Seeker seeker = FeedSeek::seekTo;
    private static volatile Tick last;
    private static volatile Section section;
    /** When the player was last sent back to the start, or 0 once a tick shows it landed. */
    private static volatile long sentBackAt;
    /** The start and end are being picked, and the video plays wherever the sliders send it. */
    private static volatile boolean picking;

    private RepeatSection() {
    }

    public static boolean wanted() {
        return SettingsStatus.shareSheetEnabled && Settings.REPEAT_IN_HOLD_MENU.get();
    }

    /**
     * {@code PlayerController.onPlayProgressChange(sourceId, position, duration)}, before TikTok's
     * own handling. Never throws into TikTok's player.
     */
    public static void onProgress(Object controller, String sourceId, long position, long duration) {
        try {
            if (controller == null || sourceId == null || sourceId.isEmpty() || duration <= 0) return;
            Tick before = last;
            last = new Tick(controller, sourceId, position, duration);
            Section now = section;
            if (now == null || picking) return;
            if (!now.id.equals(sourceId) || !wanted()) {
                stop();
                return;
            }
            long time = SystemClock.uptimeMillis();
            boolean sent = sentBackAt != 0 && time - sentBackAt < SETTLE_MS;
            if (position < now.endMs) {
                sentBackAt = 0;
                // A seek may land a little before the start, on the nearest whole frame, and then
                // plays into the section. Only a jump out of it goes back.
                boolean jumpedOut = position < now.startMs && !sent && before != null
                        && before.id.equals(sourceId) && before.positionMs >= now.startMs;
                if (!jumpedOut) return;
            } else if (sent) {
                return;
            }
            sentBackAt = time;
            Utils.runOnMainThreadNowOrLater(() -> {
                if (section == now && !picking) seeker.seek(controller, now.startMs, duration);
            });
        } catch (Exception ex) {
            Logger.printException(() -> "[RepeatSection] progress tick", ex);
        }
    }

    /** Whether the player is on {@code videoId} and it's long enough to hold a section. */
    public static boolean offeredFor(String videoId) {
        Tick tick = playing(videoId);
        return wanted() && tick != null && tick.durationMs >= 2 * SHORTEST_MS;
    }

    /** Opens the start and end choice for the playing video. False when it isn't playing anymore. */
    public static boolean choose(Activity activity, String videoId) {
        if (!offeredFor(videoId) || activity == null || activity.isFinishing() || activity.isDestroyed()) return false;
        RepeatSectionDialog.show(activity, playing(videoId));
        return true;
    }

    /** The last report, when it's about {@code videoId}. */
    static Tick playing(String videoId) {
        Tick tick = last;
        return tick != null && tick.id.equals(videoId) ? tick : null;
    }

    /** The section repeating in {@code videoId}, or null. */
    static Section repeating(String videoId) {
        Section now = section;
        return now != null && now.id.equals(videoId) ? now : null;
    }

    static void picking(boolean now) {
        picking = now;
    }

    /** Repeats {@code videoId} from start to end, from its start on. False when it isn't playing anymore. */
    static boolean start(String videoId, long startMs, long endMs) {
        Tick tick = playing(videoId);
        Object controller = tick == null ? null : tick.controller.get();
        if (controller == null) return false;
        long end = Math.min(endMs, tick.durationMs - END_ROOM_MS);
        sentBackAt = SystemClock.uptimeMillis();
        section = new Section(videoId, startMs, end);
        return seeker.seek(controller, startMs, tick.durationMs);
    }

    static void stop() {
        section = null;
        sentBackAt = 0;
    }

    /** Shows the video at {@code positionMs} while its start and end are being picked. */
    static void show(String videoId, long positionMs) {
        Tick tick = playing(videoId);
        Object controller = tick == null ? null : tick.controller.get();
        if (controller != null) seeker.seek(controller, positionMs, tick.durationMs);
    }

    static void resetForTests() {
        last = null;
        picking = false;
        stop();
        seeker = FeedSeek::seekTo;
    }
}
