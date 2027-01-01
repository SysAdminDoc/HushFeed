/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.os.SystemClock;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Preview gifts in LIVE rooms (#868). Every gift TikTok sends, from the panel, a quick gift button or
 * a page in the room, goes through one class. While the switch is on, {@link #instead} takes the gift
 * before that class looks at your coins, and puts the message TikTok shows for a sent gift in the room
 * on this phone. Nothing goes to TikTok, so no coins are spent and nobody else sees it.
 *
 * <p>This never falls back to sending. A gift that can't be shown isn't sent either.
 */
public final class GiftPreview {
    static final String FAMILY = "gift preview";
    /** TikTok's answer to a sent gift, which its message for the room is made from. Its fields kept their names. */
    static final String RESULT = "com.bytedance.android.livesdk.gift.model.SendGiftResult";
    /** How long after a gift the same one still counts on with it, the way TikTok's own row waits. */
    static final long STREAK_MILLIS = 5_000;

    /** What the patch fills in, so a test can stand in for it. */
    interface Room {
        Object message(Object request, Object result);

        boolean show(Object sender, Object message);
    }

    static volatile Room roomForTests;
    static volatile Class<?> resultForTests;

    private static long lastGift;
    private static long lastAt;
    private static boolean lastCounts;
    private static long streak;
    private static int streakCount;
    private static long lastMessage;

    private GiftPreview() {
    }

    /** Whether this gift must not be sent. True for every gift while the switch is on. */
    @SuppressWarnings("unused")
    public static boolean instead(Object sender, Object request) {
        if (!Settings.PREVIEW_GIFTS.get()) return false;
        boolean shown = false;
        try {
            shown = show(sender, request);
        } catch (Throwable problem) {
            Logger.printException(() -> "Preview gifts: could not show the gift", problem);
        }
        if (!shown) Utils.showToastShort(L10n.t("This gift can't be previewed. Nothing was sent."));
        return true;
    }

    private static synchronized boolean show(Object sender, Object request) throws Exception {
        long gift = ((Number) Reflect.required(request, "getGiftId", FAMILY)).longValue();
        int count = Math.max(1, ((Number) Reflect.required(request, "getCount", FAMILY)).intValue());
        long now = SystemClock.elapsedRealtime();
        boolean goesOn = lastCounts && gift == lastGift && now - lastAt < STREAK_MILLIS;
        long group = goesOn ? streak : System.currentTimeMillis();
        int total = goesOn ? streakCount + count : count;

        Object result = result(gift, count, total, group);
        Room fake = roomForTests;
        Object message = fake != null ? fake.message(request, result) : roomMessage(request, result);
        if (message == null) return false;
        if (!(fake != null ? fake.show(sender, message) : putInRoom(sender, message))) return false;

        lastGift = gift;
        lastAt = now;
        lastCounts = Boolean.TRUE.equals(Reflect.readField(Reflect.readField(message, "mGift"), "combo"));
        streak = group;
        streakCount = total;
        if (!goesOn) Utils.showToastShort(L10n.t("Preview only. Nothing was sent."));
        return true;
    }

    private static Object result(long gift, int count, int total, long group) throws Exception {
        Class<?> type = resultForTests;
        if (type == null) type = Class.forName(RESULT);
        Object result = type.getDeclaredConstructor().newInstance();
        // TikTok drops a message with an id it has already shown.
        lastMessage = Math.max(lastMessage + 1, System.currentTimeMillis() << 20);
        set(result, "msgId", lastMessage);
        set(result, "mGiftId", gift);
        set(result, "groupId", group);
        set(result, "repeatCount", total);
        set(result, "comboCount", total);
        set(result, "groupCount", count);
        return result;
    }

    private static void set(Object result, String name, Object value) throws Exception {
        Field field = result.getClass().getField(name);
        if (Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException(name + " is static");
        field.set(result, value);
    }

    /**
     * TikTok's own message for a gift you sent, made from {@code result} for the room and the person in
     * {@code request}, or null outside a room. The patch replaces this body.
     */
    @SuppressWarnings("unused")
    private static Object roomMessage(Object request, Object result) {
        return null;
    }

    /** Hands {@code message} to the message list of the room {@code sender} is in. The patch replaces this body. */
    @SuppressWarnings("unused")
    private static boolean putInRoom(Object sender, Object message) {
        return false;
    }

    static synchronized void resetForTests() {
        roomForTests = null;
        resultForTests = null;
        lastGift = lastAt = streak = lastMessage = 0;
        streakCount = 0;
        lastCounts = false;
    }
}
