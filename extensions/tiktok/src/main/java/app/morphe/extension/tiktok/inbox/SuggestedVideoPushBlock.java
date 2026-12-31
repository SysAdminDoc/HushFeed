/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.RequiresApi;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Stands in for every NotificationManager.notify call in TikTok, and drops the ones on its
 * "Videos you might like" channel: pushes such as "25M+ people viewed" about videos TikTok
 * picked, from no one you follow. The channel's id is {@code recommend_video_push} plus a
 * version suffix TikTok bumps now and then ({@code recommend_video_push_associated_4} on
 * 47.1.x), so only the start is compared. Everything else is posted exactly as TikTok asked.
 *
 * <p>Notification controls routes TikTok's notify calls through here too, for Turn off push
 * notifications ({@link PushShutoff}). Either patch can bring the routing in without the other,
 * so each check only counts in a build that carries its own patch. Notification controls' log
 * ({@link NotificationLog}) sees each one here too, before anything is dropped, apart from the
 * suggested videos this drops.
 *
 * <p>A dropped push still posts something (#699): a blank stand-in on a silent channel of its own,
 * taken down again {@link #STAND_IN_MS} later. These pushes come as high priority messages, and
 * Firebase moves an app whose high priority messages don't end in a notification down to normal
 * priority, which Doze holds back until the phone wakes. LIVE alerts ride the same delivery, so
 * skipping the post outright could cost the alerts the reader does want while the phone is locked.
 * The stand-in has no title, text, sound, vibration or badge, and at the lowest importance it puts
 * no icon in the status bar either.
 */
@SuppressWarnings("unused")
public final class SuggestedVideoPushBlock {
    /** The channel's base id, from the list PushService keeps. */
    static final String SUGGESTED_VIDEO_CHANNEL = "recommend_video_push";
    /** The silent channel the stand-ins go on. */
    static final String STAND_IN_CHANNEL = "hushfeed_suggested_silent";
    /** The tag the stand-ins carry, so taking one down never touches a notification of TikTok's. */
    static final String STAND_IN_TAG = "hushfeed_suggested_stand_in";
    /** How long a stand-in stays posted before it's taken down. */
    static final long STAND_IN_MS = 1500L;

    private SuggestedVideoPushBlock() {
    }

    public static void notify(NotificationManager manager, String tag, int id, Notification notification) {
        PushDeliveryReport.Stage blocked = blockReason(notification);
        if (blocked != PushDeliveryReport.Stage.NOTIFY_SUGGESTED) NotificationLog.posted(notification);
        if (blocked != null) { dropped(manager, id, blocked, notification); return; }
        PushDeliveryReport.beforeNotify(manager, notification);
        boolean returned = false;
        try { manager.notify(tag, id, notification); returned = true; }
        finally { PushDeliveryReport.notification(returned ? PushDeliveryReport.Stage.NOTIFY_RETURNED
                : PushDeliveryReport.Stage.NOTIFY_DID_NOT_RETURN, notification); }
    }

    public static void notify(NotificationManager manager, int id, Notification notification) {
        PushDeliveryReport.Stage blocked = blockReason(notification);
        if (blocked != PushDeliveryReport.Stage.NOTIFY_SUGGESTED) NotificationLog.posted(notification);
        if (blocked != null) { dropped(manager, id, blocked, notification); return; }
        PushDeliveryReport.beforeNotify(manager, notification);
        boolean returned = false;
        try { manager.notify(id, notification); returned = true; }
        finally { PushDeliveryReport.notification(returned ? PushDeliveryReport.Stage.NOTIFY_RETURNED
                : PushDeliveryReport.Stage.NOTIFY_DID_NOT_RETURN, notification); }
    }

    private static void dropped(NotificationManager manager, int id, PushDeliveryReport.Stage blocked,
                                Notification notification) {
        PushDeliveryReport.notification(blocked, notification);
        if (blocked == PushDeliveryReport.Stage.NOTIFY_SUGGESTED) standIn(manager, id, notification);
    }

    /**
     * Posts the blank stand-in for a dropped suggested video and takes it down {@link #STAND_IN_MS}
     * later. Android times it out by itself too, so a process that dies in between leaves nothing.
     */
    static void standIn(NotificationManager manager, int id, Notification dropped) {
        try {
            Context context = Utils.getContext();
            if (manager == null || context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
            makeChannel(context, manager);
            Notification.Builder builder = new Notification.Builder(context, STAND_IN_CHANNEL)
                    .setTimeoutAfter(STAND_IN_MS)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setLocalOnly(true)
                    .setGroup(STAND_IN_TAG);
            if (dropped != null && dropped.getSmallIcon() != null) builder.setSmallIcon(dropped.getSmallIcon());
            else builder.setSmallIcon(context.getApplicationInfo().icon);
            manager.notify(STAND_IN_TAG, id, builder.build());
            new Handler(Looper.getMainLooper()).postDelayed(() -> cancel(manager, id), STAND_IN_MS);
        } catch (RuntimeException ex) {
            // A refused post (notifications off, a channel the reader deleted) leaves the drop as it was.
            Logger.printDebug(() -> "[SuggestedVideoPushBlock] stand-in not posted", ex);
        }
    }

    private static void cancel(NotificationManager manager, int id) {
        try {
            manager.cancel(STAND_IN_TAG, id);
        } catch (RuntimeException ex) {
            Logger.printDebug(() -> "[SuggestedVideoPushBlock] stand-in not taken down", ex);
        }
    }

    /**
     * No sound, vibration, light or badge, and the lowest importance, so it never shows in the status
     * bar. Asked each time: suggested pushes are few, and a channel TikTok's data wipe took is made again.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    private static void makeChannel(Context context, NotificationManager manager) {
        if (manager.getNotificationChannel(STAND_IN_CHANNEL) != null) return;
        NotificationChannel channel = new NotificationChannel(STAND_IN_CHANNEL,
                L10n.t(context, "Block suggested video notifications"), NotificationManager.IMPORTANCE_MIN);
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.enableLights(false);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
        manager.createNotificationChannel(channel);
    }

    /** The switch is on by default, so a build with only Notification controls must not read it. */
    static boolean isOn() {
        return SettingsStatus.suggestedVideoPushBlockEnabled && Settings.BLOCK_SUGGESTED_VIDEO_NOTIFICATIONS.get();
    }

    static boolean shouldBlock(Notification notification) {
        return blockReason(notification) != null;
    }

    private static PushDeliveryReport.Stage blockReason(Notification notification) {
        if (PushShutoff.dropsFromDrawer(notification)) return PushDeliveryReport.Stage.NOTIFY_PUSH_OFF;
        // Android only has channels from 8.0, and TikTok posts none of these without one.
        if (notification == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;
        if (!isOn()) return null;
        String channel = notification.getChannelId();
        return channel != null && channel.startsWith(SUGGESTED_VIDEO_CHANNEL)
                ? PushDeliveryReport.Stage.NOTIFY_SUGGESTED : null;
    }
}
