package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.InterfacePreferenceCategory;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The words TikTok marks for a search in a caption (#777): the switch answers for the flag that leaves them plain. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CaptionSearchWordsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class TestActivity extends PreferenceActivity {
        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    @After public void restore() {
        PausedProcess.set(false);
        Settings.HIDE_CAPTION_SEARCH_WORDS.resetToDefault();
        HookStatus.clear();
    }

    @Test public void offTheFlagIsTikToks() {
        assertFalse(Settings.HIDE_CAPTION_SEARCH_WORDS.get());
        assertFalse("the words lost their marks", CaptionSearchWords.plain(false));
        assertTrue("a translated caption got marks", CaptionSearchWords.plain(true));
    }

    @Test public void onEveryCaptionStaysPlain() {
        Settings.HIDE_CAPTION_SEARCH_WORDS.save(true);
        assertTrue(CaptionSearchWords.plain(false));
        assertTrue(CaptionSearchWords.plain(true));
    }

    @Test public void pausedTheFlagIsTikToks() {
        Settings.HIDE_CAPTION_SEARCH_WORDS.save(true);
        PausedProcess.set(true);
        assertFalse(CaptionSearchWords.plain(false));
    }

    @Test public void theRowWaitsForThePatch() {
        boolean hooked = SettingsStatus.hideCaptionExtrasEnabled;
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            TestActivity activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.hideCaptionExtrasEnabled = false;
            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new InterfacePreferenceCategory(activity, without);
            assertNull(byKey(without, Settings.HIDE_CAPTION_SEARCH_WORDS.key));

            SettingsStatus.hideCaptionExtrasEnabled = true;
            assertTrue("the page opens for this patch alone", InterfacePreferenceCategory.isAvailable());
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new InterfacePreferenceCategory(activity, with);
            Preference row = byKey(with, Settings.HIDE_CAPTION_SEARCH_WORDS.key);
            assertNotNull(row);
            assertEquals("Hide search words in captions", row.getTitle().toString());
        } finally {
            SettingsStatus.hideCaptionExtrasEnabled = hooked;
        }
    }

    private static Preference byKey(PreferenceGroup group, String key) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference child = group.getPreference(i);
            if (key.equals(child.getKey())) return child;
            if (child instanceof PreferenceGroup) {
                Preference inside = byKey((PreferenceGroup) child, key);
                if (inside != null) return inside;
            }
        }
        return null;
    }
}
