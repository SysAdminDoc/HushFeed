/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 *
 * Modified for HushPine (PineDrama), 2026, and for Hushfeed (TikTok): Hushfeed's rows and TikTok's screens.
 */
package app.morphe.extension.tiktok.settings.preference.pictures;

import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone;

/**
 * The settings rows whose help sheet shows a picture of what they change, by setting key, and the
 * sketch each one draws. Keys are written out rather than taken from the settings class, so this
 * file loads on its own; a test checks each one is a real row on its page.
 * <p>
 * To add a sketch:
 * <ol>
 * <li>Write a method {@code static void name(Phone p, boolean on)} that draws one frame: the setting
 * off when {@code on} is false (or the first end of a choice), on when it's true (or the other end).
 * A frame on a screen the kit already draws calls that: {@link FeedSketches#feed} for the feed,
 * {@link PageSketches} for the comments, the Inbox, a chat, a profile, search and the share sheet.</li>
 * <li>Draw in screen units: the screen is {@link Phone#WIDTH} by {@link Phone#HEIGHT} (84 by 168)
 * with (0, 0) at its top left, the status bar the top {@link Phone#STATUS}, the gesture area the
 * bottom {@link Phone#NAVIGATION}, TikTok's tab bar {@link Phone#TAB_BAR} tall. Anything past the
 * screen's edge is cut off. Simple shapes only, and no letters: blocks, lines of text, circles,
 * rings and the kit's bars.</li>
 * <li>Draw the part the setting changes in {@code p.accent} (or {@code p.soft} for a changed surface,
 * or {@link Phone#tint} over what's drawn) and everything else in the quiet {@code p.block},
 * {@code p.bar} and {@code p.line}. Off and on must differ somewhere a reader can see.</li>
 * <li>Add one line to the table below: {@link #toggle} for a switch, whose frames are labeled Off and
 * On, or {@link #choice} for a list with the labels of the two ends it shows.</li>
 * </ol>
 * The frames mirror themselves right to left and follow the page's dark and light looks, so a sketch
 * does neither.
 */
public final class Sketches {
    /** Draws one frame of a sketch on [phone]: the setting [on], or off. */
    public interface Drawer {
        void draw(Phone phone, boolean on);
    }

    /**
     * A frame's label, read when the sheet opens so it follows the settings' language. Not
     * Supplier: java.util.function arrived at API 24, and the payload also runs on API 23.
     */
    public interface Label {
        CharSequence get();
    }

    /** A row's sketch, and what its two frames are called when they aren't Off and On. */
    public static final class Sketch {
        public final Drawer drawer;
        /** The first frame's label, or null for Off. */
        @Nullable public final Label off;
        /** The second frame's label, or null for On. */
        @Nullable public final Label on;

        public Sketch(Drawer drawer, @Nullable Label off, @Nullable Label on) {
            this.drawer = drawer;
            this.off = off;
            this.on = on;
        }
    }

    private static final Map<String, Sketch> BY_KEY = new LinkedHashMap<>();

    static {
        // Interface: the feed's buttons, dates and banners.
        toggle("hide_feed_follow_button", FeedSketches::hideFollowButton);
        toggle("hide_feed_save_button", FeedSketches::hideSaveButton);
        toggle("outline_feed_buttons", FeedSketches::outlineButtons);
        toggle("paused_find_song", FeedSketches::pausedFindSong);
        toggle("paused_translate", FeedSketches::pausedTranslate);
        toggle("always_show_publish_date", FeedSketches::alwaysShowDate);
        toggle("publish_date_exact_time", FeedSketches::exactTime);
        toggle("publish_date_time_zone", FeedSketches::timeZone);
        toggle("publish_date_short_date", FeedSketches::shortDate);
        toggle("publish_date_on_grid", PageSketches::datesOnGrid);
        toggle("video_length_on_grid", PageSketches::lengthOnGrid);
        toggle("hide_feed_search_button", FeedSketches::hideSearchButton);
        toggle("hide_bottom_search_bar", FeedSketches::hideBottomSearchBar);
        toggle("see_through_search_bar", FeedSketches::seeThroughSearchBar);
        toggle("hide_loading_line", FeedSketches::hideLoadingLine);
        toggle("hide_caption_search_words", FeedSketches::hideCaptionSearchWords);
        toggle("hide_caption_hashtags", FeedSketches::hideCaptionHashtags);
        toggle("hide_caption_translate_link", FeedSketches::hideCaptionTranslateLink);
        toggle("hide_playlist_bar", FeedSketches::hidePlaylistBar);
        toggle("hide_location_labels", FeedSketches::hidePlaceTag);
        toggle("hide_creation_tags", FeedSketches::hideEffectTag);
        toggle("hide_title_tags", FeedSketches::hideTitleTag);
        toggle("hide_ai_label", FeedSketches::hideAiLabel);
        toggle("hide_event_badge", FeedSketches::hideEventBadge);
        toggle("hide_inserted_cards", FeedSketches::hideInsertedCards);
        toggle("hide_homepage_coin", FeedSketches::hideFloatingPromotions);
        toggle("hide_sensitive_warnings", FeedSketches::skipContentWarnings);
        toggle("skip_flashing_lights_warnings", FeedSketches::skipContentWarnings);
        toggle("hide_unverified_notices", FeedSketches::hideUnverifiedNotices);
        toggle("hide_check_your_sources", FeedSketches::hideCheckYourSources);
        toggle("automatic_clear_display", FeedSketches::clearDisplay);
        toggle("hide_fullscreen_button", HushfeedSketches::hideFullscreenButton);
        // Feed tabs: the names over the feed and the bottom bar.
        toggle("hide_feed_tab_strip", HushfeedSketches::hideFeedTabNames);
        toggle("friends_top_tab", HushfeedSketches::friendsInTopTabs);
        toggle("hide_tab_badges", HushfeedSketches::hideTabBadges);
        choice("bottom_bar_height", HushfeedSketches::bottomBarHeight,
                () -> L10n.t("Shorter"), () -> L10n.t("Taller"));
        toggle("hide_bottom_tab_labels", HushfeedSketches::hideBottomTabLabels);
        // Modify bottom bar > Appearance: the bar's style and the floating pill's size and corners.
        choice("see_through_bottom_bar", HushfeedSketches::barStyle,
                () -> L10n.t("TikTok default"), () -> L10n.t("Glass"));
        choice("glass_bar_height", HushfeedSketches::pillHeight,
                () -> L10n.t("Standard"), () -> L10n.t("Shorter"));
        choice("glass_bar_width", HushfeedSketches::pillWidth,
                () -> L10n.t("Standard"), () -> java.text.NumberFormat.getPercentInstance().format(0.5));
        choice("glass_corners", HushfeedSketches::pillCorners,
                () -> L10n.t("Standard"), () -> L10n.t("Fully round"));
        toggle("collapse_bottom_bar", HushfeedSketches::collapseBottomBar);
        toggle("hide_bottom_bar_line", FeedSketches::hideBottomBarLine);
        choice("feed_videos_under_bar", FeedSketches::videosUnderBar,
                () -> L10n.t("All go under"), () -> L10n.t("None go under"));
        toggle("tab_hold_menu", HushfeedSketches::tabHoldMenu);
        toggle("hide_tako_ai", HushfeedSketches::hideTakoBubble);
        // Playback: the progress bar and how a video fills the screen.
        toggle("auto_advance_hide_panel_action", FeedSketches::hideAutoScroll);
        toggle("show_seekbar", FeedSketches::showSeekbar);
        toggle("seekbar_time", FeedSketches::seekbarTime);
        choice("seekbar_time_placement", FeedSketches::seekbarTimePlacement,
                () -> L10n.t("Beside the bar"), () -> L10n.t("Above the bar"));
        toggle("seekbar_full_width", FeedSketches::seekbarFullWidth);
        toggle("seekbar_big_handle", FeedSketches::seekbarBigHandle);
        toggle("story_seekbar", FeedSketches::storySeekbar);
        toggle("sound_seekbar", FeedSketches::soundSeekbar);
        toggle("show_seekbar_thumbnail", FeedSketches::seekbarThumbnail);
        toggle("fit_video_to_screen", FeedSketches::fitVideo);
        toggle("fill_video_to_screen", FeedSketches::fillVideo);
        toggle("center_tall_videos", FeedSketches::centerTallVideos);
        toggle("keep_whole_picture", FeedSketches::keepWholePicture);
        toggle("shift_wide_videos", FeedSketches::shiftWideVideos);
        toggle("wide_video_backdrop", FeedSketches::wideVideoBackdrop);
        toggle("ambient_light", FeedSketches::ambientLight);
        toggle("fading_blur", FeedSketches::fadingBlur);
        toggle("video_likes", FeedSketches::likedBy);
        toggle("hold_speed_slide", FeedSketches::holdSpeedSlide);
        // Comments.
        toggle("comment_translate_button", PageSketches::commentTranslateButton);
        toggle("comment_sort_controls", PageSketches::commentSortOptions);
        toggle("comment_sort_hide_newest", PageSketches::commentSortOneFewer);
        toggle("comment_sort_hide_media", PageSketches::commentSortOneFewer);
        toggle("comment_sort_hide_creator", PageSketches::commentSortOneFewer);
        toggle("comment_sheet_blur", PageSketches::commentSheetBlur);
        toggle("comments_full_height", PageSketches::commentsFullHeight);
        toggle("show_commenter_handle", PageSketches::commenterHandles);
        toggle("show_commenter_region", PageSketches::commenterRegions);
        toggle("color_commenter_names", PageSketches::commenterColors);
        toggle("find_commenter", PageSketches::onePersonsComments);
        toggle("hide_comment_quick_reactions", PageSketches::hideQuickReactions);
        toggle("hide_comment_eggs", PageSketches::hideCommentAds);
        toggle("hide_first_comment_label", PageSketches::hideFirstCommentLabel);
        toggle("comment_plain_mentions", PageSketches::plainMentions);
        toggle("enable_voice_comments", PageSketches::voiceComments);
        // Inbox and chats.
        toggle("hide_inbox_new_followers", PageSketches::hideNewFollowers);
        toggle("hide_inbox_activity", PageSketches::hideActivity);
        toggle("hide_inbox_archive", PageSketches::hideArchive);
        toggle("hide_inbox_tako", PageSketches::hideTakoChat);
        toggle("hide_inbox_shop", PageSketches::hideShop);
        toggle("hide_inbox_bulletin_boards", PageSketches::hideBulletinBoard);
        toggle("hide_inbox_message_requests", PageSketches::hideMessageRequests);
        toggle("hide_inbox_conversations", PageSketches::hideConversations);
        toggle("hide_inbox_add_people", PageSketches::hideAddPeople);
        toggle("hide_inbox_search", PageSketches::hideInboxSearch);
        toggle("hide_inbox_activity_status", PageSketches::hideActivityStatus);
        toggle("hide_inbox_group_chat_banner", PageSketches::hideGroupChatPrompt);
        toggle("hide_inbox_suggested_accounts", PageSketches::hideSuggestedAccounts);
        toggle("expand_activity_list", PageSketches::expandActivityList);
        toggle("show_seen_times", PageSketches::seenTimes);
        toggle("hide_chat_call_buttons", PageSketches::hideCallButtons);
        toggle("hide_chat_sticker_banner", PageSketches::hideStickerSuggestions);
        toggle("hide_message_streaks", PageSketches::hideMessageStreaks);
        // Search, profiles and the rest of the app.
        toggle("enable_live_search", PageSketches::liveSearch);
        toggle("hide_search_suggestions", PageSketches::hideSearchSuggestions);
        toggle("hide_search_rewards", PageSketches::hideSearchRewards);
        toggle("keep_favorites_tab", PageSketches::keepFavoritesTab);
        toggle("dark_quick_favorites", PageSketches::darkFavoritesPopup);
        toggle("hide_profile_rewards_shortcut", PageSketches::hideRewardsShortcut);
        toggle("hide_profile_thoughts", PageSketches::hideThoughts);
        toggle("hide_profile_photo_plus", PageSketches::hidePhotoPlus);
        toggle("default_profile_photo_row", PageSketches::defaultPhotoRow);
        toggle("enable_thoughts", PageSketches::turnOnThoughts);
        toggle("profile_background", PageSketches::profileBackground);
        toggle("hide_ai_cast", PageSketches::hideAiCast);
        toggle("hide_launcher_shortcuts", PageSketches::hideLauncherShortcuts);
        toggle("hide_settings_row", PageSketches::hideSettingsRow);
        // Sharing and saving.
        toggle("allow_duet_and_stitch", PageSketches::allowDuetAndStitch);
        toggle("allow_add_to_story", PageSketches::allowAddToStory);
        toggle("download_watermark_buttons", PageSketches::downloadButtons);
        toggle("save_cover_button", PageSketches::saveCoverButton);
        toggle("download_progress", FeedSketches::downloadProgress);
        toggle("down_watermark", PageSketches::removeWatermark);
        toggle("download_burn_caption", PageSketches::burnCaption);
        toggle("pick_grid_videos", PageSketches::pickGridVideos);
        toggle("mark_saved_videos", PageSketches::markSavedVideos);
        // The feed filter's count.
        toggle("feed_filter_count_pill", FeedSketches::filteredCount);
    }

    private Sketches() {
    }

    private static void toggle(String key, Drawer drawer) {
        BY_KEY.put(key, new Sketch(drawer, null, null));
    }

    private static void choice(String key, Drawer drawer, Label first, Label second) {
        BY_KEY.put(key, new Sketch(drawer, first, second));
    }

    /** [key]'s sketch, or null for a row without one. */
    @Nullable
    public static Sketch of(@Nullable String key) {
        return key == null ? null : BY_KEY.get(key);
    }

    /** Every key with a sketch, in the table's order. */
    public static Set<String> keys() {
        return Collections.unmodifiableSet(BY_KEY.keySet());
    }
}
