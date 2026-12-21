/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.inbox;

import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Two things TikTok gives no switch for, the notification saying somebody followed you and
 * message streaks, and a switch for push notifications as a whole.
 *
 * <p>A push carries the notification channel it belongs on, and TikTok's own PushService
 * keeps the list of them: {@code im_push}, {@code digg_push}, {@code comment_push},
 * {@code follow_push} and the rest. So a follower notification is the one on
 * {@code follow_push}, and dropping it at the point the app would hand it to Android leaves
 * everything else alone. The push message model kept its field names.
 *
 * <p>The third switch, Turn off push notifications, lives in {@link PushShutoff}.
 */
public final class NotificationControls {
    /** The channel a new follower notification goes out on, from PushService's own list. */
    private static final String FOLLOWER_CHANNEL = "follow_push";
    // TikTok adds the selected sound ID before handing the push to Android.
    private static final java.util.regex.Pattern FOLLOWER_SOUND =
            java.util.regex.Pattern.compile(FOLLOWER_CHANNEL + "_associated_[0-9]+");
    /** How the server's notice codes for the Inbox's streak banners begin. */
    private static final String STREAK_BANNER = "streak";

    private NotificationControls() {}

    /**
     * TikTok can intercept a message before it reaches the notification handler. The same
     * event also reports later outcomes such as no_permission, so count only known early
     * branches. Neither the message nor the reason goes into the report.
     */
    public static void nativePushIntercepted(Object message, String reason) {
        if (message == null || reason == null) return;
        switch (reason) {
            case "intercepted_by_inner_push":
            case "is_processing_one":
            case "intercept_silent_messages":
            case "filter_by_uid":
            case "live_multi_guest_push":
            case "consent_status_block":
            case "compile_error_or_freq_ctrl":
                PushDeliveryReport.record(PushDeliveryReport.Stage.NATIVE_SKIPPED,
                        PushDeliveryReport.family(channelOf(message)));
                break;
        }
    }

    /**
     * True when this push should never reach the notification drawer: every one while Turn off
     * push notifications is on, which spares the handler building it, and otherwise a follower one
     * when that switch asks.
     */
    public static boolean shouldDropPush(Object message) {
        if (message == null) {
            PushDeliveryReport.record(PushDeliveryReport.Stage.HANDLER_ALLOWED, PushDeliveryReport.Family.UNKNOWN);
            return false;
        }
        // The channel names the push's family for the report whichever switch decides (#699).
        String channel = channelOf(message);
        PushDeliveryReport.Family family = PushDeliveryReport.family(channel);
        if (PushShutoff.isOn()) {
            PushDeliveryReport.record(PushDeliveryReport.Stage.HANDLER_PUSH_OFF, family);
            return true;
        }
        if (!Settings.HIDE_FOLLOWER_NOTIFICATIONS.get()) {
            PushDeliveryReport.record(PushDeliveryReport.Stage.HANDLER_ALLOWED, family);
            return false;
        }
        boolean drop = FOLLOWER_CHANNEL.equals(channel)
                || (channel != null && FOLLOWER_SOUND.matcher(channel).matches());
        PushDeliveryReport.record(drop ? PushDeliveryReport.Stage.HANDLER_FOLLOWER
                : PushDeliveryReport.Stage.HANDLER_ALLOWED, family);
        return drop;
    }

    /** The push's channel, or null. Reading it never costs TikTok the push. */
    private static String channelOf(Object message) {
        try {
            Object extra = Reflect.property(message, "getExtra", "extra");
            return Reflect.string(extra, "getNotificationChannelId", "notificationChannelId");
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    /** True when the streak button and its reminder should not be offered. */
    public static boolean hideMessageStreaks() {
        return Settings.HIDE_MESSAGE_STREAKS.get();
    }

    /** True when streak pop-ups and the streak messages TikTok inserts into a chat should not appear. */
    public static boolean hideStreakPopups() {
        return Settings.HIDE_STREAK_POPUPS.get();
    }

    /**
     * The notice the Inbox's DM banner is handed. While Hide streak pop-ups is on, a streak one
     * (the Streak Pet invite, {@code streak_pet_invite_banner}, #539) comes back null, which the
     * banner takes as nothing to show and dismisses. Every other banner passes through.
     */
    public static Object dmBannerNotice(Object notice) {
        if (notice == null || !Settings.HIDE_STREAK_POPUPS.get()) return notice;
        Object code = Reflect.readField(notice, "noticeCode");
        return code instanceof String && ((String) code).startsWith(STREAK_BANNER) ? null : notice;
    }
}
