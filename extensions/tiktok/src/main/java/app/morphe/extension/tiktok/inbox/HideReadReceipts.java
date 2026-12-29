/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.inbox;

import android.os.SystemClock;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Stops TikTok telling people you have read their messages.
 *
 * <p>When a chat is opened, TikTok's IM SDK marks it read on the phone, which clears your unread
 * badge, and then sends a "mark conversation read" request. The server passes that on to the
 * other person's app, which is what shows them "Seen". With the switch on, the patch asks this
 * class before a request is sent, and a request that marks a chat as read is answered as if it
 * had gone out. The phone has already updated itself, so nothing looks different to you.
 *
 * <p>TikTok sends those requests three ways: through the IM SDK's two request senders, through
 * the newer chat layer's "mark conversation read" use case, which builds its own request and
 * sends it past both senders (#595), and as one batch request for several chats. Opening a
 * greeting card someone sent tells them too, through the card API rather than a chat request
 * (#644). Each asks here, and each one held back is counted under "read receipts" in the
 * diagnostic report.
 *
 * <p>With Send them once I reply on as well, a chat you send a message in lets its own read
 * receipts through for {@link #RELEASE_MS} after each message, so the other person sees you read
 * the chat once you've answered. TikTok builds every chat request in one place, including the
 * newer chat layer's sends, which pass neither sender, so the patch hands each request body to
 * {@link #noteSend} as it's built. A batch read mark covers several chats at once and stays held.
 *
 * <p>Anything unexpected, such as a request body shaped differently from the one this was written
 * for, is sent as TikTok always did. Missing a receipt to hide is better than a message that
 * never goes out.
 */
public final class HideReadReceipts {
    static final String HOOK_FAMILY = "read receipts";
    static final String SENDER = "request sender";
    static final String USE_CASE = "read use case";
    static final String BATCH = "batch read";
    static final String GREETING_CARD = "greeting card opened";
    static final String REPLY = "your reply seen";
    static final String RELEASED = "sent after your reply";

    /** How long after a message you send in a chat that chat's read receipts go through. */
    static final long RELEASE_MS = 5 * 60_000L;

    /** When you last sent a message in each chat, by conversation id, on the elapsed-time clock. */
    private static final Map<String, Long> REPLIED = new ConcurrentHashMap<>();

    private static volatile Class<?> knownType;
    private static volatile Field markRead;
    private static volatile Field batchMarkRead;
    private static volatile Field requestBody;
    private static volatile Class<?> knownSendType;
    private static volatile Field sendMessage;
    private static volatile Field sendDirect;

    private HideReadReceipts() {}

    /**
     * True when this request should not be sent because it only tells someone you read their messages.
     *
     * @param requestBody the request about to be sent, whatever it is
     */
    public static boolean shouldSkip(Object requestBody) {
        try {
            if (requestBody == null || !Settings.HIDE_READ_RECEIPTS.get()) return false;
            return receipt(requestBody, SENDER);
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * The same question for a whole request, which the newer chat layer's read use case sends on
     * its own (#595). Null is that send carrying on after it went out, which stays TikTok's.
     *
     * @param request the request about to be sent, whatever it is
     */
    public static boolean shouldSkipRequest(Object request) {
        try {
            if (request == null || !Settings.HIDE_READ_RECEIPTS.get()) return false;
            Field body = requestBody;
            if (body == null || !body.getDeclaringClass().isInstance(request)) {
                body = request.getClass().getField("body");
                requestBody = body;
            }
            Object value = body.get(request);
            return value != null && receipt(value, USE_CASE);
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * True when TikTok is about to tell the server a batch of chats were read, which holds nothing
     * else. Null is that send carrying on after it went out, which stays TikTok's.
     *
     * @param chats the chats about to be marked read on the server
     */
    public static boolean shouldSkipBatch(Object chats) {
        try {
            if (chats == null || !Settings.HIDE_READ_RECEIPTS.get()) return false;
            held(BATCH);
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * True when TikTok is about to tell someone you opened the greeting card they sent (#644). By
     * then the card has opened and marked itself opened on your phone, so holding back only keeps
     * the sender from seeing "Opened".
     */
    public static boolean shouldSkipCardOpened() {
        try {
            if (!Settings.HIDE_READ_RECEIPTS.get()) return false;
            held(GREETING_CARD);
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * Notes the chat a message you're sending goes to, for Send them once I reply. Every chat
     * request body passes here as TikTok builds its request, so anything that isn't a message is
     * let go at once.
     *
     * @param requestBody the request body TikTok is building a request around, whatever it is
     */
    public static void noteSend(Object requestBody) {
        try {
            if (requestBody == null || !Settings.HIDE_READ_RECEIPTS.get()
                    || !Settings.READ_RECEIPTS_AFTER_REPLY.get()) return;
            String chat = sentTo(requestBody);
            if (chat == null) return;
            long now = SystemClock.elapsedRealtime();
            for (Iterator<Long> sent = REPLIED.values().iterator(); sent.hasNext(); ) {
                if (now - sent.next() > RELEASE_MS) sent.remove();
            }
            REPLIED.put(chat, now);
            HookStatus.bound(HOOK_FAMILY, REPLY);
        } catch (Throwable error) {
            // The chat stays unread for the other person, as it would with the switch off.
            Logger.printDebug(() -> "Couldn't read the chat a message went to: " + error);
        }
    }

    private static boolean receipt(Object requestBody, String path) throws ReflectiveOperationException {
        Class<?> type = requestBody.getClass();
        if (type != knownType) {
            markRead = type.getField("mark_conversation_read_body");
            batchMarkRead = type.getField("batch_mark_read_body");
            knownType = type;
        }
        Object read = markRead.get(requestBody);
        if (read == null && batchMarkRead.get(requestBody) == null) return false;
        if (read != null && answered(read)) {
            HookStatus.bound(HOOK_FAMILY, RELEASED);
            Logger.printDebug(() -> "Let a read receipt through after your reply (" + path + ")");
            return false;
        }
        held(path);
        return true;
    }

    /** True when Send them once I reply is on and you sent a message in this receipt's chat lately. */
    private static boolean answered(Object read) {
        try {
            if (!Settings.READ_RECEIPTS_AFTER_REPLY.get()) return false;
            String chat = chatOf(read);
            Long sent = chat == null ? null : REPLIED.get(chat);
            return sent != null && SystemClock.elapsedRealtime() - sent <= RELEASE_MS;
        } catch (Throwable error) {
            return false;
        }
    }

    /** The chat a message body goes to, or null when the body isn't a message you're sending. */
    private static String sentTo(Object requestBody) throws ReflectiveOperationException {
        Class<?> type = requestBody.getClass();
        if (type != knownSendType) {
            sendMessage = type.getField("send_message_body");
            Field direct;
            try {
                direct = type.getField("send_message_p2p_body");
            } catch (NoSuchFieldException absent) {
                direct = null;
            }
            sendDirect = direct;
            knownSendType = type;
        }
        Object message = sendMessage.get(requestBody);
        Field direct = sendDirect;
        if (message == null && direct != null) message = direct.get(requestBody);
        return message == null ? null : chatOf(message);
    }

    private static String chatOf(Object body) throws ReflectiveOperationException {
        Object id = body.getClass().getField("conversation_id").get(body);
        return id instanceof String && !((String) id).isEmpty() ? (String) id : null;
    }

    /** Forgets every reply, for tests. */
    static void forgetReplies() {
        REPLIED.clear();
    }

    private static void held(String path) {
        HookStatus.bound(HOOK_FAMILY, path);
        Logger.printDebug(() -> "Held back a read receipt (" + path + ")");
    }
}
