/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.theme;

import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** AMOLED dark mode as a build with its switch has it, for tests outside this package. */
public final class AmoledThemeForTests {
    private AmoledThemeForTests() {
    }

    /** The build's AMOLED color and the switch's state. */
    public static void use(int color, boolean on) {
        SettingsStatus.amoledDarkModeEnabled = true;
        Settings.AMOLED_DARK_MODE.save(on);
        AmoledTheme.setForTests(color, AmoledTheme.Ids.NONE);
    }

    /** Back to a build without it. */
    public static void reset() {
        AmoledTheme.resetForTests();
        SettingsStatus.amoledDarkModeEnabled = false;
        Settings.AMOLED_DARK_MODE.resetToDefault();
    }
}
