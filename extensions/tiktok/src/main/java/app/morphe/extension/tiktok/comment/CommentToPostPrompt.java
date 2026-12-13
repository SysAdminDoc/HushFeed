/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keeps TikTok's "Comment refined by AI for faster answers" box away (#673).
 *
 * <p>Now and then, mostly after a question, TikTok rewrites a comment you just posted with its AI
 * and offers it under the comment with a Post to feed button, and once that box is closed the
 * comment keeps a "Post to get answers" line. Each comment's row signs up with TikTok's
 * text-to-image service as it binds and draws the box when the service says the rewrite is ready.
 * The patch asks here before the sign-up, and turning it down leaves the row as a plain comment.
 * The comment itself is posted as it always was.
 */
public final class CommentToPostPrompt {
    static final String FAMILY = "comment to post prompt";

    private CommentToPostPrompt() {
    }

    /** Whether a comment's row is kept from signing up for the box. */
    public static boolean hide() {
        HookStatus.bound(FAMILY, "box sign-up");
        if (!Settings.HIDE_COMMENT_TO_POST_PROMPT.get()) return false;
        HookStatus.bound(FAMILY, "box kept away");
        return true;
    }
}
