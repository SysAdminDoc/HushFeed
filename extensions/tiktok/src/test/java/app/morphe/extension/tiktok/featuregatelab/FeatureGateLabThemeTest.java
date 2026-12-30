/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.featuregatelab;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Feature Gate Lab keeps the Settings theme choice, as the settings pages it opens from do. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "notnight")
public class FeatureGateLabThemeTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void tearDown() {
        Settings.SETTINGS_THEME.resetToDefault();
        Utils.setIsDarkModeEnabled(false);
    }

    @Test public void theLabKeepsTheSettingsThemeOverTikToksMode() {
        Context light = RuntimeEnvironment.getApplication();
        Configuration nightConfig = new Configuration(light.getResources().getConfiguration());
        nightConfig.uiMode = Configuration.UI_MODE_NIGHT_YES
                | (nightConfig.uiMode & ~Configuration.UI_MODE_NIGHT_MASK);
        Context night = light.createConfigurationContext(nightConfig);

        Settings.SETTINGS_THEME.save("dark");
        FeatureGateLabUi.syncTheme(light);
        assertTrue("Dark drew the Lab light under TikTok's light mode", Utils.isDarkModeEnabled());

        Settings.SETTINGS_THEME.save("light");
        FeatureGateLabUi.syncTheme(night);
        assertFalse("Light drew the Lab dark under TikTok's dark mode", Utils.isDarkModeEnabled());

        Settings.SETTINGS_THEME.save("tiktok");
        FeatureGateLabUi.syncTheme(night);
        assertTrue("Match TikTok didn't follow TikTok's dark mode", Utils.isDarkModeEnabled());
    }
}
