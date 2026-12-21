package app.morphe.extension.tiktok.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Feed presets (#685): a preset sets only its own settings, only those a page shows, never one
 * that changes what TikTok's servers receive on its own, and comes back out of a file as it went in.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FeedPresetsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static List<Setting<?>> touched() {
        return Arrays.<Setting<?>>asList(Settings.HIDE_SHOP, Settings.HIDE_LIVE, Settings.REMOVE_ADS,
                Settings.PLAYBACK_QUALITY, Settings.HIDE_STORY, Settings.SIM_SPOOF, Settings.NETWORK_PROXY_HOST,
                Settings.BLOCKED_CAPTION_WORDS, Settings.FADE_CONTROLS_OPACITY, Settings.SKIP_SPLASH_AD,
                Settings.KEEP_CAPTIONS_AVAILABLE, Settings.HIDE_SEARCH_SHOP, Settings.HIDE_INBOX_SHOP,
                Settings.HIDE_HOMEPAGE_COIN, Settings.HIDE_COIN_PURCHASES);
    }

    @After public void tearDown() {
        for (Setting<?> setting : touched()) setting.resetToDefault();
        Utils.getContext().getSharedPreferences(FeedPresets.PREFS_NAME, 0).edit().clear().commit();
    }

    /** Every key a built-in preset names is a real setting it may carry, with a value of its kind. */
    @Test public void theBuiltInPresetsNameRealSettingsAndLeaveTheServerSideOnesOut() {
        Set<String> leftOut = FeedPresets.leftOut();
        assertTrue(leftOut.contains(Settings.SIM_SPOOF.key));
        assertTrue(leftOut.contains(Settings.REGION_SPOOF.key));
        assertTrue(leftOut.contains(Settings.NETWORK_PROXY.key));
        assertTrue(leftOut.contains(Settings.DISABLE_QUIC.key));
        assertTrue(leftOut.contains(Settings.SCHEDULE_POSTS.key));
        assertTrue(leftOut.contains(Settings.LIVE_AUTO_TAP.key));
        List<String> names = new ArrayList<>();
        for (FeedPresets.Preset preset : FeedPresets.builtIns()) {
            names.add(preset.name);
            assertTrue(preset.builtIn);
            assertTrue(preset.name + " is empty", preset.size() > 0);
            for (String key : preset.keys()) {
                Setting<?> setting = Setting.getSettingFromPath(key);
                assertNotNull(preset.name + " names no setting " + key, setting);
                assertFalse(preset.name + " carries " + key, leftOut.contains(key));
                assertTrue(preset.name + " carries " + key + ", which a preset may not", FeedPresets.allowed(setting));
                assertNotNull(preset.name + " gives " + key + " a value of the wrong kind",
                        FeedPresets.typed(setting, preset.valueOf(key)));
            }
        }
        assertEquals(Arrays.asList("Viewer", "Privacy", "Creator", "Research"), names);
    }

    /** Only the preset's keys change, and only those a page shows. Undo puts them back. */
    @Test public void applyingChangesOnlyThePresetsSettingsOnPagesAndUndoPutsThemBack() throws Exception {
        FeedPresets.Preset viewer = FeedPresets.builtIns().get(0);
        Settings.HIDE_STORY.save(true);
        Settings.FADE_CONTROLS_OPACITY.save(40);
        Set<String> onPages = new HashSet<>(viewer.keys());
        onPages.remove(Settings.HIDE_LIVE.key);

        List<FeedPresets.Change> changes = FeedPresets.changes(viewer, onPages);
        List<String> changed = new ArrayList<>();
        for (FeedPresets.Change change : changes) changed.add(change.setting.key);
        assertFalse("Remove feed ads is on already, so it's no change", changed.contains(Settings.REMOVE_ADS.key));
        assertFalse("a setting no page shows was offered", changed.contains(Settings.HIDE_LIVE.key));
        assertTrue(changed.contains(Settings.HIDE_SHOP.key));
        assertTrue(changed.contains(Settings.PLAYBACK_QUALITY.key));

        FeedPresets.Result result = FeedPresets.apply(viewer, onPages);
        assertEquals(changes.size(), result.changedCount());
        assertTrue(Settings.HIDE_SHOP.get());
        assertEquals("highest", Settings.PLAYBACK_QUALITY.get());
        assertFalse("a setting no page shows was changed out of sight", Settings.HIDE_LIVE.get());
        assertTrue("a setting the preset doesn't name moved", Settings.HIDE_STORY.get());
        assertEquals(Integer.valueOf(40), Settings.FADE_CONTROLS_OPACITY.get());
        assertTrue("a second apply found something left to change", FeedPresets.changes(viewer, onPages).isEmpty());

        FeedPresets.undo(result);
        assertFalse(Settings.HIDE_SHOP.get());
        assertEquals("auto", Settings.PLAYBACK_QUALITY.get());
        assertTrue("Undo touched a setting the preset never changed", Settings.HIDE_STORY.get());
    }

    /**
     * What you saved is what you changed from the defaults, less what a preset can't carry, and a
     * file brings it back the same.
     */
    @Test public void aSavedPresetHoldsYourChangesAndTravelsThroughAFile() throws Exception {
        Settings.HIDE_STORY.save(true);
        Settings.FADE_CONTROLS_OPACITY.save(40);
        Settings.BLOCKED_CAPTION_WORDS.save("spoilers");
        Settings.SIM_SPOOF.save(true);
        Settings.NETWORK_PROXY_HOST.save("10.0.0.2");

        FeedPresets.Preset mine = FeedPresets.fromCurrent("  My   evening\nsetup ");
        assertEquals("My evening setup", mine.name);
        assertEquals(Boolean.TRUE, mine.valueOf(Settings.HIDE_STORY.key));
        assertEquals(40, mine.valueOf(Settings.FADE_CONTROLS_OPACITY.key));
        assertEquals("spoilers", mine.valueOf(Settings.BLOCKED_CAPTION_WORDS.key));
        assertNull("the SIM spoof went into a preset", mine.valueOf(Settings.SIM_SPOOF.key));
        assertNull("the proxy went into a preset", mine.valueOf(Settings.NETWORK_PROXY_HOST.key));
        assertNull("a setting at its default went into a preset", mine.valueOf(Settings.HIDE_SHOP.key));

        assertTrue(FeedPresets.save(mine));
        assertEquals(1, FeedPresets.saved().size());
        assertEquals(mine.keys(), FeedPresets.savedNamed("my EVENING setup").keys());

        FeedPresets.Imported back = FeedPresets.fromFile(FeedPresets.toFile(mine));
        assertEquals(0, back.leftOut);
        assertEquals("My evening setup", back.preset.name);
        assertEquals(mine.keys(), back.preset.keys());
        for (String key : mine.keys()) assertEquals(key, mine.valueOf(key), back.preset.valueOf(key));

        assertTrue(FeedPresets.delete("My evening setup"));
        assertTrue(FeedPresets.saved().isEmpty());
    }

    /** A shared file can't sneak in a spoof, a setting this build lacks or a value of the wrong kind. */
    @Test public void anImportedFileDropsWhatAPresetMayNotCarry() throws Exception {
        JSONObject settings = new JSONObject()
                .put(Settings.HIDE_SHOP.key, true)
                .put(Settings.SIM_SPOOF.key, true)
                .put(Settings.NETWORK_PROXY_HOST.key, "203.0.113.9")
                .put("a_setting_from_somewhere_else", true)
                .put(Settings.FADE_CONTROLS_OPACITY.key, "forty")
                .put(Settings.PLAYBACK_QUALITY.key, "720");
        String file = new JSONObject().put("format", FeedPresets.FORMAT).put("schema", 1)
                .put("name", "Shared").put("settings", settings).toString();

        FeedPresets.Imported imported = FeedPresets.fromFile(file);
        assertEquals(4, imported.leftOut);
        assertEquals(new HashSet<>(Arrays.asList(Settings.HIDE_SHOP.key, Settings.PLAYBACK_QUALITY.key)),
                imported.preset.keys());
        assertFalse(imported.preset.builtIn);
    }

    @Test public void aFileThatIsntAPresetSaysWhy() throws Exception {
        assertRefused("{\"format\":\"hushfeed-settings\",\"settings\":{}}", "That file isn't a Hushfeed preset");
        assertRefused("not json", "That file isn't a Hushfeed preset");
        assertRefused(new JSONObject().put("format", FeedPresets.FORMAT).put("schema", 2)
                        .put("settings", new JSONObject().put(Settings.HIDE_SHOP.key, true)).toString(),
                "That preset is from a newer Hushfeed. Update Hushfeed, then import it again.");
        assertRefused(new JSONObject().put("format", FeedPresets.FORMAT)
                        .put("settings", new JSONObject().put(Settings.SIM_SPOOF.key, true)).toString(),
                "Nothing in that preset can be changed here");
    }

    /** Twenty kept, a same name replaces, and a twenty-first is refused rather than dropping one. */
    @Test public void thePhoneKeepsTwentyAndASameNameReplaces() {
        Settings.HIDE_STORY.save(true);
        for (int index = 0; index < FeedPresets.MAX_SAVED; index++) {
            assertTrue(FeedPresets.save(FeedPresets.fromCurrent("Preset " + index)));
        }
        assertFalse(FeedPresets.save(FeedPresets.fromCurrent("One more")));
        Settings.HIDE_SHOP.save(true);
        assertTrue("a same name didn't replace", FeedPresets.save(FeedPresets.fromCurrent("preset 3")));
        assertEquals(FeedPresets.MAX_SAVED, FeedPresets.saved().size());
        assertEquals(Boolean.TRUE, FeedPresets.savedNamed("Preset 3").valueOf(Settings.HIDE_SHOP.key));
    }

    private static void assertRefused(String text, String reason) {
        try {
            FeedPresets.fromFile(text);
            fail("accepted " + text);
        } catch (FeedPresets.RejectedFile rejected) {
            assertEquals(reason, rejected.reason);
        }
    }
}
