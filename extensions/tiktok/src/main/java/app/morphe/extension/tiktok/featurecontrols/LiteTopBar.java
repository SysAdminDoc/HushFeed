/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.featurecontrols;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The icons TikTok Lite puts beside its top tabs (#860). Lite describes each icon to its top bar
 * in an item that names it, and the bar builds a view for every item it's handed, so an item left
 * out of the list is an icon that's never made and takes no room.
 */
public final class LiteTopBar {
    /** How Lite's item for the LIVE icon starts when it writes itself out; the class has no name left. */
    static final String LIVE_ITEM = "TopAttachConfig(attachName=live,";

    private LiteTopBar() {
    }

    /** The list Lite's top bar is about to build: the same list, or one without the LIVE icon. */
    public static List<?> icons(List<?> icons) {
        if (icons == null) return null;
        try {
            List<Object> kept = new ArrayList<>(icons.size());
            for (Object icon : icons) {
                if (!String.valueOf(icon).startsWith(LIVE_ITEM)) kept.add(icon);
            }
            if (kept.size() == icons.size()) return icons;
            boolean hide = Settings.HIDE_LIVE_ENTRANCE.get();
            LiveButtonReport.record(hide ? LiveButtonReport.Route.SWITCH_HID : LiveButtonReport.Route.SHOWN);
            return hide ? kept : icons;
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not hide the LIVE button in TikTok Lite", ex);
            return icons;
        }
    }
}
