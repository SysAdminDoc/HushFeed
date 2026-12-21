/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Settings theme holds Hushfeed's own screens dark or light whatever mode TikTok is in (#434):
 * the reporter runs TikTok light and wanted these pages dark. Match TikTok keeps the old way.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w480dp-h960dp-notnight-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class SettingsThemeTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static class PageActivity extends Activity {
        int recreated;

        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_Light_NoActionBar);
            super.onCreate(state);
        }

        @Override public void recreate() {
            recreated++;
        }
    }

    @After public void tearDown() {
        Settings.SETTINGS_THEME.resetToDefault();
        Utils.setIsDarkModeEnabled(false);
    }

    @Test public void theChoiceWinsOverTikToksModeAndMatchTikTokFollowsIt() {
        assertEquals("tiktok", Settings.SETTINGS_THEME.defaultValue);
        assertFalse(Settings.SETTINGS_THEME.rebootApp);

        Context light = RuntimeEnvironment.getApplication();
        Configuration nightConfig = new Configuration(light.getResources().getConfiguration());
        nightConfig.uiMode = Configuration.UI_MODE_NIGHT_YES
                | (nightConfig.uiMode & ~Configuration.UI_MODE_NIGHT_MASK);
        Context night = light.createConfigurationContext(nightConfig);

        SettingsUi.syncDarkMode(light);
        assertFalse("Match TikTok in a light TikTok", SettingsUi.isDarkMode());
        SettingsUi.syncDarkMode(night);
        assertTrue("Match TikTok in a dark TikTok", SettingsUi.isDarkMode());

        Settings.SETTINGS_THEME.save("dark");
        SettingsUi.syncDarkMode(light);
        assertTrue("Always dark in a light TikTok", SettingsUi.isDarkMode());
        assertEquals(Color.BLACK, SettingsUi.background());

        Settings.SETTINGS_THEME.save("light");
        SettingsUi.syncDarkMode(night);
        assertFalse("Always light in a dark TikTok", SettingsUi.isDarkMode());
        assertEquals(SettingsUi.LIGHT_BACKGROUND, SettingsUi.background());

        // A value no build wrote, from a hand-edited backup, falls back to TikTok's mode.
        assertTrue(SettingsUi.darkFor("sepia", true));
        assertFalse(SettingsUi.darkFor("sepia", false));
    }

    @Test public void theHomePageOffersTheChoiceAndRepaintsOnAPick() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            PageActivity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = show(activity);
            assertEquals(SettingsUi.LIGHT_BACKGROUND, background(home));

            Preference row = home.findPreference(Settings.SETTINGS_THEME.key);
            assertNotNull("the home page has no Settings theme row", row);
            ChoicePreference theme = (ChoicePreference) row;
            assertEquals("Settings theme", String.valueOf(theme.getTitle()));
            assertArrayEquals(new CharSequence[]{"tiktok", "dark", "light"}, theme.getEntryValues());
            assertArrayEquals(new CharSequence[]{"Match TikTok", "Always dark", "Always light"},
                    theme.getEntries());
            assertNotNull("the row has no icon beside Pause Hushfeed's", theme.getIcon());

            assertTrue(theme.getOnPreferenceChangeListener().onPreferenceChange(theme, "dark"));
            assertEquals("dark", Settings.SETTINGS_THEME.get());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("the pick didn't rebuild the page to repaint it", 1, activity.recreated);

            // The rebuilt page, still in a light TikTok, comes up black.
            TikTokPreferenceFragment again = show(activity);
            assertEquals(Color.BLACK, background(again));
        }
    }

    @Test public void compactRowsKeepTouchTargetsAndAllowLongLabelsToWrap() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            PageActivity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = show(activity);
            Preference spacing = home.findPreference("settings_compact_rows");
            assertNotNull("no row spacing control", spacing);
            LinearLayout row = new LinearLayout(activity);
            TextView label = new TextView(activity);
            label.setId(android.R.id.title);
            label.setText("A long label that takes several lines in a narrow settings list.");
            row.addView(label);
            ScreenColors colors = ScreenColors.current();
            colors.paintRow(row, spacing, false, false, false);
            assertEquals(64, row.getMinimumHeight());
            int normalPadding = row.getPaddingTop();

            assertTrue(spacing.getOnPreferenceChangeListener().onPreferenceChange(spacing, true));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Boolean.TRUE, Setting.getSettingFromPath(spacing.getKey()).savedValue());
            colors.paintRow(row, spacing, false, false, false);
            assertEquals(48, row.getMinimumHeight());
            assertTrue(row.getPaddingTop() < normalPadding);
            row.measure(View.MeasureSpec.makeMeasureSpec(210, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            assertTrue(row.getMeasuredHeight() > 48);
            assertTrue(label.getLineCount() > 1);
            assertNull(label.getEllipsize());
            colors.paintRow(row, spacing, true, false, false);
            assertEquals(48, row.getMinimumHeight());
            assertTrue(spacing.getOnPreferenceChangeListener().onPreferenceChange(spacing, false));
            colors.paintRow(row, spacing, false, false, false);
            assertEquals(normalPadding, row.getPaddingTop());
            assertEquals(64, row.getMinimumHeight());
        } finally {
            resetStyle("settings_compact_rows");
        }
    }

    @Test public void theIconSwitchCoversMenusAndNavigationChipsAndCanBeUndone() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            PageActivity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = show(activity);
            Preference icons = home.findPreference("settings_material_icons");
            assertNotNull("no category icon setting", icons);
            SettingsMenuPreference.Icon glyph = SettingsMenuPreference.Icon.DOWNLOADS;
            Class<?> original = SettingsMenuPreference.lineIconDrawable(activity, glyph).getClass();
            assertTrue(icons.getOnPreferenceChangeListener().onPreferenceChange(icons, true));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, activity.recreated);
            for (SettingsMenuPreference.Icon icon : SettingsMenuPreference.Icon.values()) {
                assertTrue(SettingsMenuPreference.lineIconDrawable(activity, icon) instanceof BitmapDrawable);
                SettingsMenuPreference menu = new SettingsMenuPreference(activity, "Page", "", icon, null);
                menu.setCompact(true);
                assertTrue(menu.getIcon() instanceof BitmapDrawable);
                assertEquals(24, menu.getIcon().getIntrinsicWidth());
            }
            assertTrue(icons.getOnPreferenceChangeListener().onPreferenceChange(icons, false));
            assertEquals(original, SettingsMenuPreference.lineIconDrawable(activity, glyph).getClass());
        } finally {
            resetStyle("settings_material_icons");
        }
    }

    private static void resetStyle(String key) {
        Setting<?> setting = Setting.getSettingFromPath(key);
        if (setting != null) setting.resetToDefault();
    }

    private static TikTokPreferenceFragment show(Activity activity) {
        TikTokPreferenceFragment page = new TikTokPreferenceFragment();
        activity.getFragmentManager().beginTransaction()
                .replace(android.R.id.content, page).commit();
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return page;
    }

    private static int background(TikTokPreferenceFragment page) {
        return ((ColorDrawable) page.getView().getBackground()).getColor();
    }
}
