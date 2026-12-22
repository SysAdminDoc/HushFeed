/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.notinterested;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.interaction.GestureActions;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import app.morphe.extension.tiktok.settings.L10n;

public final class NotInterested {
    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean();
    private static volatile String lastSubmittedId;
    private NotInterested() {}

    /** Replaced at patch time with TikTok's own service call. */
    public static Object createCall(String id, String requestId, Map<String, String> fields) {
        return null;
    }

    /** The button's tap, for the video playing now. */
    public static void submit() {
        submit(CurrentVideoAuthor.getAweme());
    }

    /** Sends the feedback for this video. A gesture passes the one it was made on (#452). */
    public static void submit(Object video) {
        String id = Reflect.string(video, "getAid", "aid");
        if (id == null) {
            Utils.showToastShort(L10n.t("No video selected. Open a video first."));
            return;
        }
        if (!IN_FLIGHT.compareAndSet(false, true)) return;
        // The previous worker publishes success before releasing IN_FLIGHT. Check
        // after acquiring it so a tap racing that completion cannot send twice.
        if (id.equals(lastSubmittedId)) {
            IN_FLIGHT.set(false);
            Utils.showToastShort(L10n.t("Already marked as not interested"));
            return;
        }
        Utils.showToastShort(L10n.t("Sending feedback"));
        // Read here, on the thread that binds the feed's cells.
        String enterFrom = GestureActions.enterFromOf(video);
        boolean accepted = Utils.runOnBackgroundThread(() -> {
            boolean success = false;
            try {
                String requestId = Reflect.string(video, "getRequestId", "requestId");
                Object call = createCall(id, requestId, requestFields(video, enterFrom));
                if (call == null) throw new IllegalStateException("Dislike service is unavailable");
                Method execute = call.getClass().getMethod("execute");
                execute.setAccessible(true);
                success = succeeded(execute.invoke(call));
                if (success) lastSubmittedId = id;
            } catch (Throwable e) {
                Logger.printException(() -> "Not interested request failed", e);
            } finally {
                IN_FLIGHT.set(false);
            }
            final boolean sent = success;
            Utils.runOnMainThread(() -> Utils.showToastShort(L10n.t(sent
                    ? "Marked as not interested"
                    : "TikTok didn't accept the feedback. Try again later.")));
        });

        // The worker is what releases IN_FLIGHT, and a refused task has no worker. Without this
        // the flag stayed set for the life of the process: the reader saw one "Sending feedback"
        // that never resolved, and every later tap returned at the compareAndSet above with
        // nothing on screen at all.
        if (!accepted) {
            IN_FLIGHT.set(false);
            Utils.showToastShort(L10n.t("Couldn't send the feedback. Try again in a moment."));
        }
    }

    /**
     * The fields TikTok's own Not interested sends beside the video's id (#731, 48.3.3's feed
     * menu): the creator's id, read from the post's author the way TikTok reads it (Aweme has no
     * author id of its own, so it went missing), and the feed the post was on, as TikTok numbers
     * feeds. The sound id and a reason belong to the follow-up call TikTok makes when a reason is
     * picked afterwards, not to this one.
     */
    static Map<String, String> requestFields(Object video, String enterFrom) {
        Map<String, String> fields = new HashMap<>();
        String authorId = Reflect.string(Reflect.invoke(video, "getAuthor"), "getUid", "uid");
        if (authorId == null) authorId = Reflect.string(video, "getAuthorUid", "authorUid");
        if (authorId != null) fields.put("author_id", authorId);
        fields.put("channel_id", String.valueOf(channel(enterFrom)));
        return fields;
    }

    /**
     * TikTok's number for the feed a post was opened from, read from 48.3.2's own table; -1 for
     * a feed it doesn't number, as TikTok sends it.
     */
    static int channel(String enterFrom) {
        if (enterFrom == null) return -1;
        switch (enterFrom) {
            case "homepage_hot": return 0;
            case "homepage_follow": return 1;
            case "others_homepage":
            case "personal_homepage": return 3;
            case "challenge":
            case "challenge_fresh": return 5;
            case "single_song":
            case "single_song_fresh": return 6;
            case "playlist":
            case "discovery":
            case "discovery_category":
            case "discovery_tab": return 7;
            case "other_following": return 10;
            case "homepage_fresh":
            case "homepage_fresh_feed":
            case "homepage_nearby": return 21;
            case "search_result":
            case "general_search":
            case "photos": return 23;
            case "hot_search_video_board": return 24;
            case "fans":
            case "other_fans": return 26;
            case "message": return 27;
            case "task_activity": return 28;
            case "homepage_long_video": return 80;
            case "long_video_detail_page": return 81;
            case "homepage_friends": return 199;
            case "homepage_popular": return 200;
            case "homepage_explore": return 233;
            default: return -1;
        }
    }

    static boolean succeeded(Object response) throws IllegalAccessException {
        if (response == null) return false;
        Object body = Reflect.invoke(response, "body");
        if (body == null) {
            for (Field field : response.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                Object value = field.get(response);
                if (value != null && Reflect.readField(value, "status_code") instanceof Number) {
                    body = value;
                    break;
                }
            }
        }
        Object status = Reflect.property(body, "getStatusCode", "status_code");
        return status instanceof Number && ((Number) status).intValue() == 0;
    }
}
