/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Repost in a comment's menu (#694).
 *
 * <p>A long press on a comment offers Repost only while TikTok's comment repost experiment is on
 * for the account. The check behind that row (48.4.2 {@code LX/0BmI;->LIZIZ()Z}) asks two App AB
 * ints, {@code tt_comment_repost} for one group of accounts and
 * {@code tt_comment_repost_interaction} for the group TikTok's upvote service puts in its newer
 * repost style, and either one at 1 builds the row. An account left at 0 on its group's key has no
 * Repost at all, which is what the reporter's account met after moving from 48.1.3 to 48.2.1.
 *
 * <p>Every App AB int TikTok reads passes through {@link #answer}. With the switch on, both keys
 * answer {@link #ON}, so whichever group the account is in gets the row its group would show. The
 * repost itself still goes to TikTok's server, which can turn it down. Both values are read once
 * into a lazy holder and kept until TikTok restarts, so the switch is restart-gated.
 *
 * <p>An account whose comments have a share arrow (or anyone with Share any comment on) loses the
 * row again: the menu builds it, then leaves it to the arrow's panel. {@link #heldRow} hands it
 * back to the menu (#866).
 */
public final class CommentReposts {
    static final String REPOST_KEY = "tt_comment_repost";
    static final String INTERACTION_KEY = "tt_comment_repost_interaction";
    static final int ON = 1;
    static final String FAMILY = "comment reposts";

    private CommentReposts() {
    }

    /** Never throws; any key but the two, and any value already 1, comes back as TikTok gave it. */
    public static int answer(String key, int value) {
        if (value == ON || !(REPOST_KEY.equals(key) || INTERACTION_KEY.equals(key))) return value;
        if (!SettingsStatus.commentToolsEnabled || !Settings.REPOST_FROM_COMMENT_MENU.get()) return value;
        HookStatus.bound(FAMILY, "repost offered");
        return ON;
    }

    /** The Repost row the menu built and is about to drop for the arrow's panel, or null to let it. */
    public static Object heldRow(Object row) {
        if (row == null || !SettingsStatus.commentToolsEnabled || !Settings.REPOST_FROM_COMMENT_MENU.get()) return null;
        HookStatus.bound(FAMILY, "repost kept in the menu");
        return row;
    }
}
