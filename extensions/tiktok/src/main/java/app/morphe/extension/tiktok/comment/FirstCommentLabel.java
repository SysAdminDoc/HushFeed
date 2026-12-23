/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hides the "First comment" label under the first comment on a video (#777).
 *
 * <p>The comment comes with a flag for it, and its row reads the flag each time it draws, to show
 * the label and to keep room for it. The patch hands every one of those reads here, so a hidden
 * label leaves the row the way any other comment has it.
 */
public final class FirstCommentLabel {
    static final String FAMILY = "first comment label";

    private FirstCommentLabel() {
    }

    /** Whether the row shows the label: TikTok's flag, or no with the switch on. */
    public static boolean shown(boolean first) {
        HookStatus.bound(FAMILY, "label flag");
        if (!first || !Settings.HIDE_FIRST_COMMENT_LABEL.get()) return first;
        HookStatus.bound(FAMILY, "label hidden");
        return false;
    }
}
