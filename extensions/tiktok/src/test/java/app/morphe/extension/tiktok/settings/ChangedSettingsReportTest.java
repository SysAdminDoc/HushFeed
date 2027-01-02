package app.morphe.extension.tiktok.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.diagnostics.DiagnosticCategory;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SettingsContextRule;

import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The export says which settings the reader changed. #149's reporter's export couldn't: a search
 * bar and captions were missing, and nothing in it said whether a switch was on.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ChangedSettingsReportTest {
    private static final String BLOCKED_NAME = "a sound somebody blocked";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void setUp() {
        BaseSettings.DEBUG_LOG_FILTERS.resetToDefault();
    }

    @After public void tearDown() {
        for (Setting<?> setting : some()) setting.resetToDefault();
        for (Setting<?> setting : kindsOfText()) setting.resetToDefault();
    }

    @Test public void unreadEditsStartOffAndTheChatListStaysOffExports() {
        Settings.PIN_MORE_CHATS.get();
        Setting<?> toggle = Setting.getSettingFromPath("unread_count_edits");
        Setting<?> chats = Setting.getSettingFromPath("unread_count_values");
        assertTrue("Missing Inbox count switch", toggle != null);
        assertEquals(Boolean.FALSE, toggle.defaultValue);
        assertTrue("Missing private chat store", chats != null);
        assertFalse(chats.includeWithImportExport);
        assertFalse(ChangedSettingsReport.showsItsValue(chats));
    }

    private static List<Setting<?>> some() {
        return Arrays.<Setting<?>>asList(Settings.HIDE_BOTTOM_SEARCH_BAR, Settings.SHOW_AUTHOR_REGION,
                Settings.HIDE_BLOCKED_SOUNDS, Settings.FADE_CONTROLS_OPACITY,
                Settings.BLOCKED_SOUND_NAMES, Settings.FEED_MUTED);
    }

    private static List<Setting<?>> kindsOfText() {
        return Arrays.<Setting<?>>asList(Settings.SWIPE_LEFT_ACTION, Settings.SHARE_ACTION_CATALOG,
                Settings.FEED_MUTE_BUTTON_POSITION, Settings.SIM_SPOOF_ISO, Settings.BLOCKED_SOUND_NAMES);
    }

    @Test public void aHeavySwitchIsNamedOnceItsParentIsOn() {
        // #859's best lead was this switch, and no export said it was in effect.
        List<Setting<?>> settings = Arrays.<Setting<?>>asList(
                Settings.PLAY_SDR, Settings.PLAY_SDR_IN_WINDOW, Settings.GRAYSCALE_VIDEOS);
        assertEquals(List.of(ChangedSettingsReport.NONE), ChangedSettingsReport.lines(settings));
        try {
            Settings.PLAY_SDR_IN_WINDOW.save(true);
            assertEquals("its parent is off, so it does nothing", List.of(
                    "1 of 3 settings differ from their defaults; typed text shows no value",
                    "on: play_sdr_in_window_v2"),
                    ChangedSettingsReport.lines(settings));
            Settings.PLAY_SDR.save(true);
            assertEquals(List.of(
                    "2 of 3 settings differ from their defaults; typed text shows no value",
                    "on: play_sdr, play_sdr_in_window_v2",
                    "heavy on the phone, in effect: play_sdr_in_window_v2"),
                    ChangedSettingsReport.lines(settings));
        } finally {
            Settings.PLAY_SDR_IN_WINDOW.resetToDefault();
            Settings.PLAY_SDR.resetToDefault();
        }
    }

    @Test public void changedSettingsAreListedByKindAndATextSettingKeepsItsValue() {
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(true);
        Settings.SHOW_AUTHOR_REGION.save(true);
        Settings.HIDE_BLOCKED_SOUNDS.save(false);
        Settings.FADE_CONTROLS_OPACITY.save(50);
        Settings.BLOCKED_SOUND_NAMES.save(BLOCKED_NAME);

        assertEquals(List.of(
                "5 of 5 settings differ from their defaults; typed text shows no value",
                "on: hide_bottom_search_bar, show_author_region",
                "off: hide_blocked_sounds",
                "set: fade_controls_opacity 50",
                "text changed: blocked_sound_names"),
                ChangedSettingsReport.lines(some()));
    }

    @Test public void untouchedSettingsSaySo() {
        assertEquals(List.of(ChangedSettingsReport.NONE), ChangedSettingsReport.lines(some()));
    }

    @Test public void whatABackupLeavesOutIsNotAChoice() {
        Settings.FEED_MUTED.save(true);
        assertEquals(List.of(ChangedSettingsReport.NONE), ChangedSettingsReport.lines(some()));
    }

    /**
     * The S22's first export with the section named swipe_left_action and left out what it was
     * set to, which is the half a report needs.
     */
    @Test public void aChoiceKeptAsTextShowsItsValue() {
        Settings.SWIPE_LEFT_ACTION.save("nothing");

        assertEquals(List.of(
                "1 of 3 settings differ from their defaults; typed text shows no value",
                "set: swipe_left_action nothing"),
                ChangedSettingsReport.lines(kindsOfText()));
    }

    /** That export also listed two of TikTok's own lists and four dragged buttons as changed. */
    @Test public void whatTikTokSentAndWhereAButtonSitsAreNotChoices() {
        Settings.SHARE_ACTION_CATALOG.save("stitch\tStitch\tv");
        Settings.FEED_MUTE_BUTTON_POSITION.save("0.901,0.208");

        assertEquals(List.of(ChangedSettingsReport.NONE), ChangedSettingsReport.lines(kindsOfText()));
    }

    /** One word typed where a list of names goes reads like a choice. Its default says it isn't. */
    @Test public void typedTextIsNamedHoweverShortItIs() {
        Settings.BLOCKED_SOUND_NAMES.save("cats");
        Settings.SIM_SPOOF_ISO.save("de");
        Settings.SWIPE_LEFT_ACTION.save("a value no list offers");

        assertEquals(List.of(
                "3 of 3 settings differ from their defaults; typed text shows no value",
                "text changed: blocked_sound_names, simspoof_iso, swipe_left_action"),
                ChangedSettingsReport.lines(kindsOfText()));
    }

    /**
     * Every text setting whose value an export can carry, each of them a pick from a list, a
     * number or a range. A new text setting that starts on a word lands here and fails this until
     * someone has checked that nothing typed into it is private.
     */
    @Test public void theTextSettingsThatShowAValueAreTheReviewedOnes() {
        // Each setting is a static field of Settings, so reading one is what creates the rest.
        assertEquals("swipe_left_action", Settings.SWIPE_LEFT_ACTION.key);
        TreeSet<String> shown = new TreeSet<>();
        for (Setting<?> setting : Setting.allLoadedSettings()) {
            if (setting.includeWithImportExport && ChangedSettingsReport.showsItsValue(setting)) {
                shown.add(setting.key);
            }
        }

        assertEquals(new TreeSet<>(List.of(
                "accent_pick", "animated_text", "app_lock_timeout", "auto_advance_slide_speed", "bottom_bar_height", "bottom_navigation_tabs", "bottom_shortcut_tab", "burn_in_guard", "caption_background",
                "caption_clear_display_spot", "comment_font", "comment_reply_page_size", "comment_translation_service",
                "caption_font_weight", "comment_sheet_height", "count_reset", "daily_comment_limit", "daily_follow_limit", "daily_like_limit", "default_speed",
                "hourly_comment_limit", "hourly_follow_limit", "hourly_like_limit", "double_tap_action", "double_tap_bottom_left_action",
                "double_tap_bottom_right_action", "double_tap_profile", "double_tap_when", "double_tap_top_left_action", "double_tap_top_right_action",
                "download_saves_at_once",
                "download_sound_format", "download_sticker_format", "download_video_codec",
                "download_video_quality", "feed_navigation_tabs", "story_circle_size", "story_ring_color", "story_tray_shows", "feed_button_color",
                "color_like_button", "color_comments_button", "color_save_button", "color_share_button", "color_like_count",
                "color_comments_count", "color_save_count", "color_share_count", "color_feed_tabs", "color_live_button",
                "color_bottom_bar", "color_progress_bar", "color_comment_names", "color_comment_text", "feed_text_backdrop", "feed_text_color", "feed_videos_under_bar",
                "foldable_split_view_panel_side", "follow_list_export_format",
                "glass_bar_height", "glass_bar_width", "glass_blur_strength",
                "glass_corners", "glass_haptic_style", "glass_opacity", "hold_save_with", "hold_speed", "hold_speed_hud_style", "hushfeed_language", "keep_for_you_list_hours",
                "hold_speed_slide_axis",
                "live_auto_tap_rate", "live_button_size", "live_card_background", "live_card_text", "live_chat_translation", "live_min_max_followers",
                "live_min_max_minutes", "live_min_max_viewers", "live_photo_story_save","live_record_quality", "live_record_source", "live_start_quality", "live_window_share_opens", "like_follow_wait", "like_pick", "save_pick", "liked_grid_sort", "favorites_grid_sort", "collection_grid_sort", "long_press_action", "lynx_text_pick", "min_max_comments", "min_max_favourites",
                "min_max_likes", "min_max_shares", "min_max_views", "network_proxy_type",
                "playback_bitrate_limit", "playback_quality", "playback_quality_metered", "profile_grid_sort", "publish_date_grid_spot", "region_code_letters", "seekbar_time_placement", "settings_theme", "share_sheet_height", "sound_grid_sort", "start_page",
                "feed_button_shift",
                "bottom_tab_icon_style", "store_identity_installer", "slower_feed_swipes", "subtitle_language", "swipe_left_action", "swipe_left_profile", "swipe_left_when", "swipe_levels_left", "swipe_levels_right",
                "touch_target_scale", "video_button_size", "video_buttons_place", "whole_profile_quality", "ytdlnis_download_type")), shown);
    }

    @Test public void aLongListWraps() {
        Setting<?>[] many = new Setting<?>[ChangedSettingsReport.PER_LINE + 1];
        Arrays.fill(many, Settings.HIDE_BOTTOM_SEARCH_BAR);
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(true);

        List<String> lines = ChangedSettingsReport.lines(Arrays.asList(many));

        assertEquals(3, lines.size());
        assertEquals("on: hide_bottom_search_bar", lines.get(2));
    }

    /**
     * The redactor blanks the value after a name holding "auth", so a switch written as
     * {@code show_author_region: on} would reach the tracker as "[omitted]".
     */
    @Test public void theExportCarriesTheKeysTheRedactorWouldBlankAndNoTextValue() {
        ChangedSettingsReport.install();
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(true);
        Settings.SHOW_AUTHOR_REGION.save(true);
        Settings.BLOCKED_SOUND_NAMES.save(BLOCKED_NAME);

        LogBufferManager.appendEvent(DiagnosticCategory.FEED_AND_NAVIGATION, "Test", "INFO", "something worth reporting");
        String report = LogBufferManager.buildExportText();

        assertTrue(report, report.contains("[" + ChangedSettingsReport.TITLE + "]\n"));
        assertTrue(report, report.contains("hide_bottom_search_bar"));
        assertTrue(report, report.contains("show_author_region"));
        assertTrue(report, report.contains("blocked_sound_names"));
        assertFalse(report, report.contains(BLOCKED_NAME));
    }
}
