/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Keep comments moderators delete in LIVE (#798). TikTok's server tells every viewer's phone to
 * drop a comment with one message that lists comment ids, sender ids or both, and the room's chat
 * takes those rows out of the list and out of the queue behind it. With the switch on the ids are
 * read here and the lists handed on empty, so the chat finds nothing to take out, and the rows
 * they named are dimmed with "Deleted" in front as they draw.
 *
 * <p>Only what already reached this phone can stay. Nothing is asked of or told to the server.
 */
final class LiveDeletedComments {
    private LiveDeletedComments() {
    }

    static final String DELETE_MESSAGE = "com.bytedance.android.livesdk.model.message.ImDeleteMessage";
    static final String HOOK_FAMILY = "deleted LIVE comments";
    static final float DIM = 0.55f;
    private static final int COMMENT_LIMIT = 2000;
    private static final int SENDER_LIMIT = 500;
    private static final int DEEPEST_ROW = 12;

    private static final Object LOCK = new Object();
    // Guarded by LOCK. A comment id is unique across rooms, so these outlive a room.
    private static final Map<Long, Boolean> COMMENTS = bounded(COMMENT_LIMIT);
    /** Room and sender, to the id of the message that dropped everything they'd said before it. */
    private static final Map<String, Long> SENDERS = bounded(SENDER_LIMIT);
    private static long newest;

    /** False until a room drops its first comment, so a chat with nothing to mark costs nothing. */
    private static volatile boolean any;

    /** The rows dimmed here and how opaque they were. Main thread only. */
    private static final Map<TextView, Float> DIMMED = new WeakHashMap<>();

    /** Marks the label in front of a row's text, so a row is labeled once however often it draws. */
    private static final class Label extends StyleSpan {
        Label() {
            super(Typeface.BOLD);
        }
    }

    private static <K, V> Map<K, V> bounded(int limit) {
        return new LinkedHashMap<K, V>(64, 0.75f, false) {
            @Override protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > limit;
            }
        };
    }

    static boolean enabled() {
        return SettingsStatus.liveControlsEnabled && Settings.KEEP_DELETED_LIVE_COMMENTS.get();
    }

    /** Called with every LIVE message before TikTok's own listeners see it. */
    static void onMessage(Object message, String type) {
        if (!enabled()) return;
        try {
            if (DELETE_MESSAGE.equals(type)) {
                keep(message);
            } else if (LiveMentions.CHAT_MESSAGE.equals(type)) {
                long id = idOf(message);
                synchronized (LOCK) {
                    if (id > newest) newest = id;
                }
            }
        } catch (Throwable failure) {
            // The lists are only emptied once they're remembered, so TikTok deletes as usual.
            HookStatus.threw(HOOK_FAMILY, "delete message", failure);
        }
    }

    private static void keep(Object message) {
        // Without a chat to mark them in, kept comments would look like nobody deleted them.
        if (!LiveChat.watching()) return;
        Object comments = Reflect.requiredField(message, "deleteMsgIds", HOOK_FAMILY);
        Object senders = Reflect.requiredField(message, "deleteUserIds", HOOK_FAMILY);
        List<Long> ids = numbers(comments);
        List<Long> people = numbers(senders);
        if (ids.isEmpty() && people.isEmpty()) return;
        String room = LiveMentions.roomOf(message);
        long until = idOf(message);
        synchronized (LOCK) {
            for (Long id : ids) COMMENTS.put(id, Boolean.TRUE);
            // Ids grow with time, so a sender's later comments stay unmarked. A delete message
            // without an id of its own covers what has come in so far.
            for (Long person : people) SENDERS.put(room + ':' + person, until > 0 ? until : newest + 1);
        }
        any = true;
        if (comments instanceof List) ((List<?>) comments).clear();
        if (senders instanceof List) ((List<?>) senders).clear();
        HookStatus.bound(HOOK_FAMILY, "delete message");
        Logger.printDebug(() -> "Kept deleted LIVE comments: " + ids.size() + " by id, "
                + people.size() + " by sender");
        LiveChat.redraw();
    }

    private static List<Long> numbers(Object list) {
        List<Long> found = new ArrayList<>();
        if (list instanceof List) {
            for (Object item : new ArrayList<>((List<?>) list)) {
                if (item instanceof Number && ((Number) item).longValue() != 0) found.add(((Number) item).longValue());
            }
        }
        return found;
    }

    private static long idOf(Object message) {
        Object id = message == null ? null : Reflect.invoke(message, "getMessageId");
        return id instanceof Number ? ((Number) id).longValue() : 0;
    }

    /**
     * Whether a moderator took this comment out. A comment kept once stays marked while its row
     * lives, even after the switch goes off, since unmarked it would read as if it were still up.
     */
    static boolean deleted(Object message) {
        long id = idOf(message);
        if (id <= 0) return false;
        String type = message.getClass().getName();
        synchronized (LOCK) {
            if (COMMENTS.containsKey(id)) return true;
            if (SENDERS.isEmpty()) return false;
        }
        String sender = LiveMentions.userId(sender(message, type));
        if (sender == null) return false;
        String key = LiveMentions.roomOf(message) + ':' + sender;
        synchronized (LOCK) {
            Long until = SENDERS.get(key);
            return until != null && id < until;
        }
    }

    /** Who wrote a comment, or null for a row that isn't one (a gift, a join, a notice). */
    private static Object sender(Object message, String type) {
        switch (type) {
            case LiveMentions.CHAT_MESSAGE:
                return Reflect.readField(message, "userInfo");
            case "com.bytedance.android.livesdk.model.message.EmoteChatMessage":
            case "com.bytedance.android.livesdk.model.message.WhisperMessage":
                return Reflect.readField(message, "user");
            default:
                return null;
        }
    }

    /** Called before each frame a room's chat would draw. */
    static void onPreDraw(View chat) {
        if (!any || !(chat instanceof ViewGroup)) return;
        try {
            rows((ViewGroup) chat, 0);
        } catch (Throwable failure) {
            any = false;
            HookStatus.threw(HOOK_FAMILY, "comment row", failure);
        }
    }

    private static void rows(ViewGroup group, int depth) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            Object holder = LiveChatLog.holderOf(child);
            TextView line = LiveChatLog.lineOf(holder);
            if (line != null) {
                show(line, deleted(LiveChatLog.messageOf(holder)));
            } else if (child instanceof ViewGroup && depth < DEEPEST_ROW) {
                rows((ViewGroup) child, depth + 1);
            }
        }
    }

    private static void show(TextView line, boolean deleted) {
        if (deleted) {
            CharSequence text = line.getText();
            if (labelOf(text) == null) {
                String label = L10n.t(line.getContext(), "Deleted");
                SpannableStringBuilder marked = new SpannableStringBuilder(label).append(" · ");
                int end = marked.length();
                marked.append(text);
                marked.setSpan(new Label(), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                line.setText(marked);
                HookStatus.bound(HOOK_FAMILY, "comment row");
            }
            if (!DIMMED.containsKey(line)) {
                DIMMED.put(line, line.getAlpha());
                line.setAlpha(DIM * line.getAlpha());
            }
        } else if (DIMMED.containsKey(line)) {
            // The row was handed to another comment, which came with its own text.
            Float before = DIMMED.remove(line);
            line.setAlpha(before == null ? 1f : before);
            CharSequence text = line.getText();
            Label label = labelOf(text);
            if (label != null) line.setText(new SpannableStringBuilder(text).delete(0, ((Spanned) text).getSpanEnd(label)));
        }
    }

    private static Label labelOf(CharSequence text) {
        if (!(text instanceof Spanned)) return null;
        Label[] labels = ((Spanned) text).getSpans(0, text.length(), Label.class);
        return labels.length == 0 ? null : labels[0];
    }

    static void resetForTests() {
        synchronized (LOCK) {
            COMMENTS.clear();
            SENDERS.clear();
            newest = 0;
        }
        any = false;
        DIMMED.clear();
    }
}
