/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The rows of the menu your profile's top right button opens, each with the switch that hides it
 * (#877). Every row TikTok 48.4.2 names in its code is here but one: Settings and privacy, which
 * can't be hidden, since it's the way to everything else. A row TikTok adds later isn't in the
 * list, so it shows, and {@link ProfileMenuCells} writes its id to the debug log.
 */
public final class ProfileMenuRows {
    /** What a row's id starts with in the menu, and in the sheet some accounts get instead. */
    private static final String CELL = "content_section_cell_";
    private static final String SHEET = "settings_semi_pop_up_";

    /** One row: its name as an English key, its switch, and its ids without what they start with. */
    public static final class Row {
        public final String label;
        public final BooleanSetting setting;
        final String[] ids;

        Row(String label, BooleanSetting setting, String... ids) {
            this.label = label;
            this.setting = setting;
            this.ids = ids;
        }

        /** The card of icons belongs to the TikTok Minis row above it, and goes with it. */
        boolean hidden() {
            return setting.get() || (setting == Settings.HIDE_PROFILE_MENU_MINIS_ICONS
                    && Settings.HIDE_PROFILE_MENU_MINIS.get());
        }
    }

    public static final List<Row> ALL = Collections.unmodifiableList(Arrays.asList(
            new Row("Balance", Settings.HIDE_PROFILE_MENU_BALANCE, "balance"),
            new Row("TikTok Studio", Settings.HIDE_PROFILE_MENU_STUDIO, "creator_studio", "creator_tools"),
            new Row("Activity center", Settings.HIDE_PROFILE_MENU_ACTIVITY, "activity_center"),
            new Row("Offline videos", Settings.HIDE_PROFILE_MENU_OFFLINE, "offline_videos", "offline_video"),
            new Row("Your QR code", Settings.HIDE_PROFILE_MENU_QR_CODE, "my_qr_code", "qr_code"),
            new Row("Watch history", Settings.HIDE_PROFILE_MENU_WATCH_HISTORY, "watch_history"),
            new Row("TikTok Minis", Settings.HIDE_PROFILE_MENU_MINIS, "tiktok_minis"),
            new Row("TikTok Minis icons only", Settings.HIDE_PROFILE_MENU_MINIS_ICONS, "tiktok_minis_rich_card"),
            new Row("Your orders", Settings.HIDE_PROFILE_MENU_ORDERS, "order_center"),
            new Row("Shop", Settings.HIDE_PROFILE_MENU_SHOP, "shop", "e_commerce_center"),
            new Row("Seller Center", Settings.HIDE_PROFILE_MENU_SELLER, "seller_hub"),
            new Row("Showcase", Settings.HIDE_PROFILE_MENU_SHOWCASE, "showcase"),
            new Row("Business Suite", Settings.HIDE_PROFILE_MENU_BUSINESS, "business_suite", "business_suit"),
            new Row("Promote", Settings.HIDE_PROFILE_MENU_PROMOTE, "commerce_promote"),
            new Row("Leads", Settings.HIDE_PROFILE_MENU_LEADS, "leads_gen"),
            new Row("TikTok GO", Settings.HIDE_PROFILE_MENU_GO, "local_service_tiktok_go"),
            new Row("LIVE events and subscriptions", Settings.HIDE_PROFILE_MENU_LIVE, "live_events", "live_subscription"),
            new Row("Supporting", Settings.HIDE_PROFILE_MENU_SUPPORTING, "supporting"),
            new Row("Music", Settings.HIDE_PROFILE_MENU_MUSIC, "my_music", "music_pre_save"),
            new Row("Purchased content", Settings.HIDE_PROFILE_MENU_PURCHASES, "purchased_content", "purchased_series"),
            new Row("Bulletin board", Settings.HIDE_PROFILE_MENU_BULLETIN, "bulletin_board"),
            new Row("Creation credits", Settings.HIDE_PROFILE_MENU_CREDITS, "creation_credits"),
            new Row("Transparency", Settings.HIDE_PROFILE_MENU_TRANSPARENCY, "transparency_mstv")));

    private static final Map<String, Row> BY_ID = new HashMap<>();

    static {
        for (Row row : ALL) {
            for (String id : row.ids) BY_ID.put(id, row);
        }
    }

    private ProfileMenuRows() {
    }

    /** The row with this id, or null for anything else: an unknown row, or Settings and privacy. */
    static Row of(String cell) {
        if (cell == null) return null;
        if (cell.startsWith(CELL)) return BY_ID.get(cell.substring(CELL.length()));
        if (cell.startsWith(SHEET)) return BY_ID.get(cell.substring(SHEET.length()));
        return null;
    }

    /** Whether any row is hidden, so the menu's lists pass untouched while none is. */
    static boolean anyHidden() {
        for (Row row : ALL) {
            if (row.setting.get()) return true;
        }
        return false;
    }
}
