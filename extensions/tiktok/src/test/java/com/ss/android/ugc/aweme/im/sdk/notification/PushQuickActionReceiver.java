package com.ss.android.ugc.aweme.im.sdk.notification;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import app.morphe.extension.tiktok.inbox.AutoStreak;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Stands in for TikTok's notification quick reply, keeping what it was handed, and hands back
 * what TikTok's send returned the way the patched quick reply does.
 */
public class PushQuickActionReceiver extends BroadcastReceiver {
    public static final List<Intent> RECEIVED = new CopyOnWriteArrayList<>();
    public static volatile PushQuickActionReceiver last;
    public static volatile Consumer<Intent> AFTER_RECEIVE;
    /** What the send returns for the next replies, in turn. Once they run out, {@link #ANSWER}. */
    public static final Queue<Object> ANSWERS = new ConcurrentLinkedQueue<>();
    /** What the send returns. Null hands nothing back, like a send that never ends. */
    public static volatile Object ANSWER = sent();

    @Override
    public void onReceive(Context context, Intent intent) {
        last = this;
        RECEIVED.add(intent);
        Consumer<Intent> callback = AFTER_RECEIVE;
        if (callback != null) callback.accept(intent);
        Object answer = ANSWERS.isEmpty() ? ANSWER : ANSWERS.poll();
        if (answer == null) return;
        if (answer == OLDER_SENDER) {
            // TikTok's older sender: the patched reply says it handed the message over, and the
            // send itself returns nothing.
            AutoStreak.quickReplyHandedOver(this);
            return;
        }
        AutoStreak.quickReplyAnswered(this, answer);
    }

    /** As {@link #ANSWER}: the reply goes through TikTok's older sender, which never answers. */
    public static final Object OLDER_SENDER = new Object();

    public static void reset() {
        last = null;
        RECEIVED.clear();
        AFTER_RECEIVE = null;
        ANSWERS.clear();
        ANSWER = sent();
    }

    /** The send went: TikTok 48.4.2's result holding its send result, not retrying. */
    public static Object sent() {
        return new SendResult(new SendMessageResult(new Message(true), false), null);
    }

    /** The send failed once and TikTok took it over to retry on its own. */
    public static Object retrying() {
        return new SendResult(new SendMessageResult(new Message(false), true), null);
    }

    /** The send was refused: the result holds an error and no outcome. */
    public static Object refused() {
        return new SendResult(null, new ImError(-1051, "sendMessage: invalid send target"));
    }

    /** A send that threw comes back as Kotlin's failure, holding the exception. */
    public static Object threw() {
        return new Failure(new IllegalStateException("IMSDK proxy unavailable"));
    }

    /** Shaped like TikTok 48.4.2's IM result: the outcome, an error, and extras. */
    public static final class SendResult {
        private final Object outcome;
        private final ImError error;
        private final Extras extras = null;

        SendResult(Object outcome, ImError error) {
            this.outcome = outcome;
            this.error = error;
        }

        @Override
        public String toString() {
            return "SendResult(" + outcome + ", " + error + ", " + extras + ")";
        }
    }

    public static final class Extras {}

    /** Shaped like the send's outcome: the chat, the message, metrics, and whether it's retrying. */
    public static final class SendMessageResult {
        private final Chat conversation = new Chat();
        private final Message message;
        private final Extras metrics = null;
        private final boolean retrying;

        SendMessageResult(Message message, boolean retrying) {
            this.message = message;
            this.retrying = retrying;
        }

        @Override
        public String toString() {
            return "SendMessageResult(message=" + message + ", retrying=" + retrying + ")";
        }
    }

    /** A chat, which keeps an earlier message that went and flags of its own. */
    public static final class Chat {
        private final String conversationId = "0:1:100:200";
        private final Message lastMessage = new Message(true);
        private final boolean muted = true;
        private final boolean stranger = false;
    }

    /** A message, which says whether it went by the name TikTok's kept. */
    public static final class Message {
        private final boolean went;
        private final boolean read = false;

        public Message(boolean went) {
            this.went = went;
        }

        public boolean isSuccessStatus() {
            return went;
        }

        @Override
        public String toString() {
            return "Message(went=" + went + ")";
        }
    }

    /** The send's own error, whose getters are obfuscated. */
    public static final class ImError {
        private final int code;
        private final String text;

        ImError(int code, String text) {
            this.code = code;
            this.text = text;
        }

        @Override
        public String toString() {
            return code + " " + text;
        }
    }

    /** The send listener's error, which kept its getter names. */
    public static final class StatusError {
        private final int code;
        private final String statusMsg;

        public StatusError(int code, String statusMsg) {
            this.code = code;
            this.statusMsg = statusMsg;
        }

        public int getCode() {
            return code;
        }

        public String getStatusMsg() {
            return statusMsg;
        }
    }

    /** Shaped like Kotlin's Result.Failure. */
    public static final class Failure {
        private final Throwable exception;

        Failure(Throwable exception) {
            this.exception = exception;
        }
    }
}
