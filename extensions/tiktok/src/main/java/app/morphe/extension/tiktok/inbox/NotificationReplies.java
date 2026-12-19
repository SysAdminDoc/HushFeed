/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import androidx.annotation.RequiresApi;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.Setting;

/**
 * Finishes a reply sent from a message notification (#684).
 *
 * <p>A reply typed into a TikTok notification goes to TikTok's direct reply receiver, which sends
 * it and then clears the notification through PushService.clearNotificationId, a plain cancel.
 * Since Android 15 the system keeps a notification someone just replied to (it marks it lifetime
 * extended) and refuses the app's cancel, and the reply row keeps its spinner until the app posts
 * an update, which TikTok never does. Android's own guide asks for that update.
 *
 * <p>So, just before TikTok's cancel, a notification that still carries the mark is posted once
 * more, silently, with a short timeout. Android drops the mark from any post an app makes, so
 * TikTok's cancel that follows goes through, and the timeout clears it even if that cancel gets
 * to the system first. A notification without the mark, every one on Android 14 and older
 * included, is left to TikTok's cancel alone.
 */
@SuppressWarnings("unused")
public final class NotificationReplies {
    /** Notification.FLAG_LIFETIME_EXTENDED_BY_DIRECT_REPLY, public from Android 15. */
    static final int LIFETIME_EXTENDED_BY_DIRECT_REPLY = 0x00010000;

    /** How long the finished notification may stay if TikTok's cancel reached the system first. */
    static final long REMOVE_AFTER_MS = 1000L;

    private NotificationReplies() {
    }

    /** Called at the top of PushService.clearNotificationId with its tag, context and id. */
    public static void beforeClear(Context context, String tag, int id) {
        if (context == null || Build.VERSION.SDK_INT < 35 || Setting.isPaused()) return;
        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            Notification replied = repliedTo(manager, tag, id);
            if (replied == null) return;
            manager.notify(tag, id, finished(context, replied));
        } catch (Throwable failure) {
            Logger.printException(() -> "Notification reply: couldn't finish the reply", failure);
        }
    }

    /** The posted notification with this tag and id, if Android is holding it after a reply. */
    static Notification repliedTo(NotificationManager manager, String tag, int id) {
        StatusBarNotification[] active = manager.getActiveNotifications();
        if (active == null) return null;
        for (StatusBarNotification posted : active) {
            if (posted == null || posted.getId() != id || !TextUtils.equals(posted.getTag(), tag)) continue;
            Notification notification = posted.getNotification();
            if (notification == null || (notification.flags & LIFETIME_EXTENDED_BY_DIRECT_REPLY) == 0) return null;
            return notification;
        }
        return null;
    }

    /**
     * The same notification without the reply mark: no sound or pop up, gone after a moment.
     * Only {@link #beforeClear} calls it, on Android 15 and up.
     */
    @RequiresApi(26)
    static Notification finished(Context context, Notification replied) {
        Notification update = Notification.Builder.recoverBuilder(context, replied.clone())
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(REMOVE_AFTER_MS)
                .build();
        update.flags &= ~LIFETIME_EXTENDED_BY_DIRECT_REPLY;
        return update;
    }
}
