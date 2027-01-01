/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.theme;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.shared.settings.StringSetting;

/**
 * A color the reader picked for one thing TikTok draws (#732): a button, its count, the tabs. The
 * setting holds {@link #OFF}, a preset's name or a typed code, as its row saves it.
 */
public final class OwnColor {
    public static final String OFF = "off";
    public static final String WHITE = "#FFFFFF";
    public static final String BLACK = "#000000";

    /** What each saved value stands for. Views ask on every frame, and a code takes parsing. */
    private static final Map<String, Integer> READ = new ConcurrentHashMap<>();

    private OwnColor() { }

    /** The picked color, opaque, or 0 to leave TikTok's. */
    public static int of(StringSetting setting) {
        String saved = setting.get();
        if (OFF.equals(saved)) return 0;
        Integer read = READ.get(saved);
        if (read == null) {
            Integer rgb = AccentColors.colorOf(saved);
            read = rgb == null ? 0 : 0xFF000000 | rgb;
            READ.put(saved, read);
        }
        return read;
    }
}
