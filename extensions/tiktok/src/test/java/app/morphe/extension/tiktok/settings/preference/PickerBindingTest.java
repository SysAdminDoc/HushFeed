package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.*;

import android.content.Context;
import android.preference.Preference;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.inbox.StreakPicker;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@SuppressWarnings("deprecation")
public class PickerBindingTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void reset() {
        BaseSettings.DEBUG.resetToDefault();
        Settings.AUTO_STREAK_STICKER.resetToDefault();
        Settings.SHARE_ACTION_LAYOUT.resetToDefault();
        Settings.LONG_PRESS_ACTION_LAYOUT.resetToDefault();
        LogBufferManager.clearLogBuffer();
    }

    @Test public void stickerSummaryTracksBackupChangesWithoutReopeningThePage() {
        TikTokPreferenceFragment page = new TikTokPreferenceFragment();
        StreakPicker row = new StreakPicker(Utils.getContext(), (TogglePreference) null);
        String initial = row.getSummary().toString();
        Settings.AUTO_STREAK_STICKER.save("saved-sticker");
        page.syncSettingWithPreference(row, Settings.AUTO_STREAK_STICKER, true);
        assertNotEquals(initial, row.getSummary().toString());
        assertFalse(page.prefIsSetToDefault(row, Settings.AUTO_STREAK_STICKER));
        Settings.AUTO_STREAK_STICKER.resetToDefault();
        page.syncSettingWithPreference(row, Settings.AUTO_STREAK_STICKER, true);
        assertEquals(initial, row.getSummary().toString());
        assertTrue(page.prefIsSetToDefault(row, Settings.AUTO_STREAK_STICKER));
    }

    @Test public void bothMenusAndTheStickerPickerKeepTheirOwnValuesWithoutReportingErrors() {
        TikTokPreferenceFragment page = new TikTokPreferenceFragment();
        Context context = Utils.getContext();
        Preference[] rows = {new ShareActionChecklistPreference(context, false),
                new ShareActionChecklistPreference(context, true), new StreakPicker(context, (TogglePreference) null)};
        Settings.SHARE_ACTION_LAYOUT.save("save");
        Settings.LONG_PRESS_ACTION_LAYOUT.save("copy");
        Settings.AUTO_STREAK_STICKER.save("saved-sticker");
        BaseSettings.DEBUG.save(true);
        LogBufferManager.clearLogBuffer();
        for (Preference row : rows) {
            Setting<?> value = Setting.getSettingFromPath(row.getKey());
            assertNotNull(value);
            Object stored = value.savedValue();
            page.syncSettingWithPreference(row, value, true);
            page.syncSettingWithPreference(row, value, false);
            assertEquals(stored, value.savedValue());
        }
        String log = LogBufferManager.buildExportText();
        assertFalse(log, log.contains("| ERROR |"));
        for (Preference row : rows) assertFalse(page.prefIsSetToDefault(row, Setting.getSettingFromPath(row.getKey())));
    }
}
