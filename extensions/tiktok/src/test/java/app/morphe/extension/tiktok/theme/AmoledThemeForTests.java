/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.theme;

import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * AMOLED dark mode as a build with its switch has it, for tests outside this package. The switch
 * itself is the test's to set, once it has a context.
 */
public final class AmoledThemeForTests {
    private AmoledThemeForTests() {
    }

    /** The build's AMOLED color. */
    public static void use(int color) {
        SettingsStatus.amoledDarkModeEnabled = true;
        AmoledTheme.setForTests(color, AmoledTheme.Ids.NONE);
    }

    /** Back to a build without it. */
    public static void reset() {
        AmoledTheme.resetForTests();
        SettingsStatus.amoledDarkModeEnabled = false;
    }
}
