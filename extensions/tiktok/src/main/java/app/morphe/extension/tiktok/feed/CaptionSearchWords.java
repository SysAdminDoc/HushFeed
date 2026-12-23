/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hide the search words in captions (#777): the dotted line TikTok puts under some words of a
 * caption, and the search a tap on one opens.
 *
 * <p>One method marks those words, for a video's caption, a photo post's and the caption panel. It
 * takes a flag for a caption shown in another language, and with it leaves the words plain. The
 * patch hands that flag here on its way in. Hashtags and mentions are marked elsewhere and stay.
 */
public final class CaptionSearchWords {
    static final String FAMILY = "caption search words";

    private CaptionSearchWords() {
    }

    /** Whether the caption keeps its words plain: TikTok's own answer, or yes with the switch on. */
    public static boolean plain(boolean translated) {
        HookStatus.bound(FAMILY, "word marks");
        if (!Settings.HIDE_CAPTION_SEARCH_WORDS.get()) return translated;
        HookStatus.bound(FAMILY, "words kept plain");
        return true;
    }
}
