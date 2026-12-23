/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hide the translate link under captions (#777): See translation, and the Translating and See
 * original texts that take its place.
 *
 * <p>TikTok shows it in two ways. A video's caption lays it out after its own text, unless the
 * caption is already in the reader's language. Photo posts and longer captions have a row of their
 * own, which is left without a view while there's nothing to offer. A caption with no room for its
 * own link asks for that row too, and then its place is shown with the view it had before, without
 * the row being filled again. The patch asks here in each of them, so nothing keeps room for the
 * link, and a caption TikTok translates by itself still is.
 */
public final class CaptionTranslateLink {
    static final String FAMILY = "caption translate link";

    private CaptionTranslateLink() {
    }

    /** Whether a caption's own link stays away. */
    public static boolean hide() {
        HookStatus.bound(FAMILY, "link in the caption");
        if (!Settings.HIDE_CAPTION_TRANSLATE_LINK.get()) return false;
        HookStatus.bound(FAMILY, "link kept away");
        return true;
    }

    /** Whether the row under a caption goes without a view: TikTok's own answer, or yes with the switch on. */
    public static boolean emptyRow(boolean empty) {
        HookStatus.bound(FAMILY, "row under the caption");
        return empty || Settings.HIDE_CAPTION_TRANSLATE_LINK.get();
    }

    /** Whether the row's place shows: TikTok's own answer, or no with the switch on. */
    public static boolean showRow(boolean shown) {
        HookStatus.bound(FAMILY, "place of the row");
        return shown && !Settings.HIDE_CAPTION_TRANSLATE_LINK.get();
    }
}
