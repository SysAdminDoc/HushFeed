/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Dots in place of your coin count in a LIVE's gift panel (#868), for when somebody can see your screen.
 * Only the text changes: TikTok still knows the count, so buying and sending gifts work as before.
 */
public final class CoinBalance {
    static final String DOTS = "\u2022\u2022\u2022";

    private CoinBalance() {
    }

    /** Injected before TikTok writes the count in the panel, upright or sideways. */
    public static String shown(String count) {
        return Settings.HIDE_COIN_BALANCE.get() ? DOTS : count;
    }

    /** Injected before TikTok sets what a screen reader says for it. */
    public static CharSequence read(CharSequence count) {
        return Settings.HIDE_COIN_BALANCE.get() ? L10n.t("Coin balance hidden") : count;
    }
}
