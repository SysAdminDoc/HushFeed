/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

import java.lang.reflect.Method;

/**
 * Lets a comment TikTok marks as not shareable be shared and sent like any other (#481).
 *
 * <p>TikTok's server answers two things on a comment: why it may not be sent to a chat (0 when it
 * may) and the code of its share ACL (0 when it may be shared outside TikTok). The long-press
 * menu, the comment's action sheet and the share step read only those two getters, and the link
 * TikTok shares is built on the phone from the video's own link and the comment's id. With the
 * switch on both getters answer 0. The comment status check before them is left alone, so a
 * deleted or held comment still can't be sent to a chat, and a comment on a video that can't be
 * shared has no share at all.
 *
 * <p>A comment can also arrive with no share details, or details without an ACL. TikTok takes
 * that as a no before it asks either getter, so {@link #fill} puts the details in first (#872).
 */
public final class ShareAnyComment {
    static final String FAMILY = "share any comment";
    /**
     * App AB gate for the share button under each comment: 1 or more shows it, 3 also swaps the
     * long-press menu for a small popover without its share rows ({@link CommentMenuBlock}). An
     * account TikTok leaves at 0 has no share button (D#632).
     */
    static final String SHARE_BUTTON_GATE = "comment_share_expose_revamp";
    /** App AB gate for sending a comment to a chat: 0 never, 1 checks the comment, 2 always. */
    static final String CHAT_SHARE_GATE = "long_press_to_share_comment";
    private static final String INFO = "com.ss.android.ugc.aweme.comment.model.CommentShareInfo";
    private static final String ACL = "com.ss.android.ugc.aweme.comment.model.CommentShareACL";
    /** Writes the link, title and text of a comment's share details from its video, on the phone. */
    private static final String WRITER = "com.ss.android.ugc.aweme.comment.model.CommentShareInfoKt";
    /** The lowest value that offers the share, keeping each gate's own comment checks. */
    static final int SHARE_OFFERED = 1;

    /**
     * What TikTok was last answered for {@link #SHARE_BUTTON_GATE}, after this switch. The button
     * beside a comment's heart is one slot: at 1 or more it's TikTok's share arrow and Dislike moves
     * into the long-press menu, below 1 it's the thumbs down (#667). False until TikTok asks.
     */
    private static volatile boolean shareButtonBesideHeart;

    private ShareAnyComment() {
    }

    /**
     * Every App AB int read on its way back. With the switch on, the two comment share gates
     * TikTok left off answer {@link #SHARE_OFFERED}, so the share button and the chat row come
     * back. A value TikTok already set is kept, and so is every other key.
     */
    public static int shareGate(String key, int value) {
        boolean button = SHARE_BUTTON_GATE.equals(key);
        int answer = value;
        if (value < SHARE_OFFERED && (button || CHAT_SHARE_GATE.equals(key)) && Settings.SHARE_ANY_COMMENT.get()) {
            HookStatus.bound(FAMILY, "share gate opened");
            answer = SHARE_OFFERED;
        }
        if (button) shareButtonBesideHeart = answer >= SHARE_OFFERED;
        return answer;
    }

    /**
     * Whether the slot beside a comment's heart holds TikTok's share arrow rather than its thumbs
     * down, from the last answer TikTok got for the gate. Comment tools leaves that slot alone for
     * Hide the thumbs down then, since what it would hide is Share.
     */
    public static boolean shareButtonBesideHeart() {
        return shareButtonBesideHeart;
    }

    /** Whether a comment's share block reads as 0, TikTok's "can share". */
    public static boolean allow() {
        HookStatus.bound(FAMILY, "share block read");
        if (!Settings.SHARE_ANY_COMMENT.get()) return false;
        HookStatus.bound(FAMILY, "share block lifted");
        return true;
    }

    /** TikTok is about to ask whether a comment can be sent to a chat, which comes first of its share checks. */
    public static void beforeShareCheck(Object comment, Object video) {
        fill(comment, video);
    }

    /** TikTok is about to build the share panel for a comment, from the arrow or the long-press menu. */
    public static void beforeSharePanel(Object video, Object comment) {
        fill(comment, video);
    }

    /**
     * Gives a comment that came without them its share details: an empty block with an ACL of 0,
     * and TikTok's own link and text for it. Details that are there stay as they are.
     */
    private static void fill(Object comment, Object video) {
        try {
            if (comment == null || video == null || !Settings.SHARE_ANY_COMMENT.get()) return;
            Object info = Reflect.invoke(comment, "getShareInfo");
            boolean added = info == null;
            if (added) {
                info = create(comment, INFO);
                set(comment, "setShareInfo", info);
            }
            if (Reflect.invoke(info, "getAcl") == null) {
                set(info, "setAcl", create(comment, ACL));
                added = true;
            }
            String link = Reflect.string(info, "getUrl", "url");
            if (link == null || link.isEmpty()) {
                Method write = null;
                for (Method method : type(comment, WRITER).getMethods()) {
                    if ("updateShareInfo".equals(method.getName())) write = method;
                }
                if (write == null) throw new NoSuchMethodException("updateShareInfo");
                write.invoke(null, comment, video);
                added = true;
            }
            if (added) HookStatus.bound(FAMILY, "share details filled in");
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "share details", failure);
            Logger.printException(() -> "Could not fill in a comment's share details", failure);
        }
    }

    private static Class<?> type(Object comment, String name) throws ClassNotFoundException {
        return Class.forName(name, true, comment.getClass().getClassLoader());
    }

    private static Object create(Object comment, String name) throws ReflectiveOperationException {
        return type(comment, name).getConstructor().newInstance();
    }

    private static void set(Object target, String setter, Object value) throws ReflectiveOperationException {
        target.getClass().getMethod(setter, value.getClass()).invoke(target, value);
    }
}
