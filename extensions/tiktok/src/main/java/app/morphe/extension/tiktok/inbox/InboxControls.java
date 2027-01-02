/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 * Follows hxreborn/hxreborn-tiktok-patches (GPL-3.0).
 */
package app.morphe.extension.tiktok.inbox;

import android.widget.TextView;

import java.util.WeakHashMap;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Answers TikTok's own widget injectors so an Inbox section is never built, rather than
 * hidden once it is on screen the way {@link InboxFilter} does. Both read the same
 * settings, so a switch works with either patch applied, or both.
 */
public final class InboxControls {
    private InboxControls() {
    }

    public static boolean shouldShowSuggestedAccounts() {
        return !Settings.HIDE_INBOX_SUGGESTED_ACCOUNTS.get();
    }

    /** Leave TikTok's normal chat list and animator in place when stacks are off. */
    public static boolean shouldStackChatPosts() {
        return !Settings.SEPARATE_CHAT_POSTS.get();
    }

    /** Whether a chat goes without TikTok's banner of suggested stickers (#886). */
    public static boolean hideChatStickerBanner() {
        return hideStickerSuggestions("chat sticker banner");
    }

    /** Whether TikTok stops suggesting stickers and emoji from the text in the message box (#886). */
    public static boolean hideChatTypingStickers() {
        return hideStickerSuggestions("stickers while typing");
    }

    /**
     * Whether TikTok stops offering stickers as the answer to one (#886). Only when the keyboard
     * opened for the reply: a tap on a sticker's reply button asks for them.
     *
     * @param keyboardOpened non-zero when the keyboard opened on the reply
     */
    public static boolean hideChatReplyStickers(int keyboardOpened) {
        return keyboardOpened != 0 && hideStickerSuggestions("stickers for a reply");
    }

    private static boolean hideStickerSuggestions(String place) {
        boolean hide = Settings.HIDE_CHAT_STICKER_BANNER.get();
        HookStatus.bound(place, hide ? "hidden" : "left");
        return hide;
    }

    /**
     * Whether the Inbox's invitation to start a group chat is withheld. Asked at the top of the
     * banner's update, whose early return is the state it starts in, with nothing to show.
     */
    public static boolean shouldHideGroupChatBanner() {
        boolean hide = Settings.HIDE_INBOX_GROUP_CHAT_BANNER.get();
        HookStatus.bound("group chat banner", hide ? "update skipped" : "update left");
        return hide;
    }

    /**
     * Whether the Inbox's "Subscribe to get emails" banner is withheld (#641). Asked right after
     * the banner's resume has run its base class's, so the part that posts the banner is skipped
     * and the slot keeps the DISMISS its onCreate posted.
     */
    public static boolean shouldHideEmailBanner() {
        boolean hide = Settings.HIDE_INBOX_EMAIL_BANNER.get();
        HookStatus.bound("email banner", hide ? "resume skipped" : "resume left");
        return hide;
    }

    /** The Activity formatter clips the spannable before passing it to the row's TextView. */
    public static int activityLineLimit(int original) {
        return Settings.FULL_ACTIVITY_TEXT.get() ? Integer.MAX_VALUE : original;
    }

    /** Binds run on the UI thread. Keep the XML limit for recycled rows when the switch goes off. */
    private static final WeakHashMap<TextView, Integer> activityLimits = new WeakHashMap<>();

    public static void prepareActivityText(TextView view) {
        int lines = view.getMaxLines();
        if (Settings.FULL_ACTIVITY_TEXT.get()) {
            if (lines > 0 && lines < Integer.MAX_VALUE) {
                activityLimits.put(view, lines);
                view.setMaxLines(Integer.MAX_VALUE);
            }
        } else {
            Integer saved = activityLimits.remove(view);
            if (saved != null && lines == Integer.MAX_VALUE) view.setMaxLines(saved);
        }
    }

    /** The two lines a notification row in the Inbox list gets while Show full Activity text is on. */
    static final int ROW_PREVIEW_LINES = 2;

    /** Inbox rows wrapped here. TikTok's own layout has them on a single line. */
    private static final WeakHashMap<TextView, Boolean> wrappedRows = new WeakHashMap<>();

    /** Called with the preview of a notification row right before TikTok sets its text (#717). */
    public static void prepareRowPreview(TextView view) {
        if (view == null) return;
        android.text.TextUtils.TruncateAt cut = view.getEllipsize();
        if (Settings.FULL_ACTIVITY_TEXT.get()) {
            if (view.getMaxLines() != 1) return;
            wrappedRows.put(view, Boolean.TRUE);
            view.setSingleLine(false);
            view.setMaxLines(ROW_PREVIEW_LINES);
        } else {
            if (wrappedRows.remove(view) == null) return;
            view.setSingleLine(true);
        }
        view.setEllipsize(cut);
        HookStatus.bound("inbox row preview", view.getMaxLines() + " line(s)");
    }

    public static boolean shouldCollapseActivityList(boolean original) {
        return original && !Settings.EXPAND_ACTIVITY_LIST.get();
    }
}
