package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** See translation under a caption (#777), both the caption's own link and the row under it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CaptionTranslateLinkTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void restore() {
        PausedProcess.set(false);
        Settings.HIDE_CAPTION_TRANSLATE_LINK.resetToDefault();
        HookStatus.clear();
    }

    @Test public void offTikTokDecides() {
        assertFalse(Settings.HIDE_CAPTION_TRANSLATE_LINK.get());
        assertFalse(CaptionTranslateLink.hide());
        assertFalse(CaptionTranslateLink.emptyRow(false));
        assertTrue("a row TikTok leaves empty was filled", CaptionTranslateLink.emptyRow(true));
        assertTrue(CaptionTranslateLink.showRow(true));
        assertFalse("a row TikTok put away was shown", CaptionTranslateLink.showRow(false));
    }

    @Test public void onNeitherShows() {
        Settings.HIDE_CAPTION_TRANSLATE_LINK.save(true);
        assertTrue("the caption's own link showed", CaptionTranslateLink.hide());
        assertTrue("the row under it showed", CaptionTranslateLink.emptyRow(false));
        assertFalse("a photo post's row showed", CaptionTranslateLink.showRow(true));
    }

    @Test public void pausedTikTokDecides() {
        Settings.HIDE_CAPTION_TRANSLATE_LINK.save(true);
        PausedProcess.set(true);
        assertFalse(CaptionTranslateLink.hide());
        assertFalse(CaptionTranslateLink.emptyRow(false));
        assertTrue(CaptionTranslateLink.showRow(true));
    }
}
