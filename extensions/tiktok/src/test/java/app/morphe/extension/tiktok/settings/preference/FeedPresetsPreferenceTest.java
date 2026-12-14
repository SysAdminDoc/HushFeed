package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Bundle;
import android.os.Looper;
import android.preference.PreferenceScreen;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.FeedPresets;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * The preset rows on Backup and restore (#685), and the preview that names each change the way
 * its row does before anything changes.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@SuppressWarnings("deprecation")
public class FeedPresetsPreferenceTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private boolean feedFilter, playbackQuality, ghostMode;
    private Activity activity;

    @Before public void setUp() {
        feedFilter = SettingsStatus.feedFilterEnabled;
        playbackQuality = SettingsStatus.playbackQualityEnabled;
        ghostMode = SettingsStatus.ghostModeEnabled;
        SettingsStatus.feedFilterEnabled = true;
        SettingsStatus.playbackQualityEnabled = true;
        SettingsStatus.ghostModeEnabled = true;
        activity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    @After public void tearDown() {
        SettingsStatus.feedFilterEnabled = feedFilter;
        SettingsStatus.playbackQualityEnabled = playbackQuality;
        SettingsStatus.ghostModeEnabled = ghostMode;
        for (Setting<?> setting : Arrays.<Setting<?>>asList(Settings.HIDE_STORY, Settings.GHOST_MODE)) {
            setting.resetToDefault();
        }
        Utils.getContext().getSharedPreferences(FeedPresets.PREFS_NAME, 0).edit().clear().commit();
    }

    @Test public void theBackupPageOffersTheFourPresetRows() {
        PreferenceScreen screen = backupPage().getPreferenceScreen();
        for (String key : new String[]{FeedPresetsPreference.APPLY, FeedPresetsPreference.SAVE,
                FeedPresetsPreference.EXPORT, FeedPresetsPreference.IMPORT}) {
            assertNotNull("the Backup and restore page has no " + key, screen.findPreference(key));
        }
    }

    /**
     * The preview reads each change as its row does: the row's title, On or Off, a choice's own
     * label, and the same mark a switch TikTok can see wears on its page.
     */
    @Test public void thePreviewNamesEachChangeTheWayItsRowDoes() {
        TikTokPreferenceFragment page = backupPage();
        Map<String, TikTokPreferenceFragment.SettingRow> rows = page.settingRows();
        assertEquals("Hide TikTok Shop", rows.get(Settings.HIDE_SHOP.key).title);
        assertEquals("Highest", rows.get(Settings.PLAYBACK_QUALITY.key).labels.get("highest"));
        assertNull("a row with no setting was taken for one", rows.get(FeedPresetsPreference.APPLY));

        FeedPresets.Preset viewer = FeedPresets.builtIns().get(0);
        String viewerText = FeedPresetsPreference.previewText(activity,
                FeedPresets.changes(viewer, rows.keySet()), rows);
        TikTokPreferenceFragment.SettingRow shop = rows.get(Settings.HIDE_SHOP.key);
        assertTrue(viewerText, viewerText.startsWith(shop.page + "\n"));
        assertTrue(viewerText, viewerText.contains("\nHide TikTok Shop: On"));
        assertTrue(viewerText, viewerText.contains(": Highest"));
        assertFalse("Viewer has nothing TikTok can see", viewerText.contains("! "));

        FeedPresets.Preset privacy = FeedPresets.builtIns().get(1);
        List<FeedPresets.Change> changes = FeedPresets.changes(privacy, rows.keySet());
        String privacyText = FeedPresetsPreference.previewText(activity, changes, rows);
        TikTokPreferenceFragment.SettingRow ghost = rows.get(Settings.GHOST_MODE.key);
        assertNotNull("Ghost mode has no row with its patch in", ghost);
        assertTrue(privacyText, privacyText.contains(ghost.page + "\n! " + ghost.title + ": On"));
        assertTrue(privacyText, privacyText.endsWith("\n\n! TikTok can see this."));
    }

    @Test public void aSavedPresetNeedsANameOfItsOwnAndSomethingToKeep() {
        // A Setting keeps its value in memory across classes, so one an earlier class saved
        // would count as a change here. Start from the defaults.
        for (String key : FeedPresets.fromCurrent("probe").keys()) {
            Setting.getSettingFromPath(key).resetToDefault();
        }
        assertEquals("Type a name for the preset", FeedPresetsPreference.saveCurrent("   "));
        assertEquals("A built-in preset has that name. Pick another.", FeedPresetsPreference.saveCurrent("privacy"));
        assertEquals("Every setting is at its default, so there's nothing to save.",
                FeedPresetsPreference.saveCurrent("Mine"));
        Settings.HIDE_STORY.save(true);
        assertNull(FeedPresetsPreference.saveCurrent("Mine"));
        assertEquals(Boolean.TRUE, FeedPresets.savedNamed("Mine").valueOf(Settings.HIDE_STORY.key));
        assertEquals("Viewer (2)", FeedPresetsPreference.uniqueName(
                FeedPresets.renamed(FeedPresets.savedNamed("Mine"), "Viewer")).name);
    }

    @Test public void aPresetFileIsNamedAfterThePreset() {
        String name = FeedPresetsPreference.fileName("My evening / setup!");
        assertTrue(name, name.startsWith("hushfeed-preset-my-evening-setup-"));
        assertTrue(name, name.endsWith(".json"));
    }

    private TikTokPreferenceFragment backupPage() {
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        Bundle arguments = new Bundle();
        arguments.putString("morphe_settings_section", "BACKUP");
        fragment.setArguments(arguments);
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return fragment;
    }
}
