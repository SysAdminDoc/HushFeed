/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Lets a comment TikTok marks as not shareable be shared and sent like any other (#481).
 *
 * <p>TikTok's server answers two things on a comment: why it may not be sent to a chat (0 when it
 * may) and the code of its share ACL (0 when it may be shared outside TikTok). The long-press
 * menu, the comment's action sheet and the share step read only those two getters, and the link
 * TikTok shares is built on the phone from the video's own link and the comment's id. With the
 * switch on both getters answer 0. The comment status check before them is left alone, so a
 * deleted or held comment still has no share, and so does one on a video that can't be shared.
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
}
