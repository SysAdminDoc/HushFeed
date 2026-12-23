package app.morphe.extension.tiktok.comment;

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

/** The "First comment" label (#777): the comment's flag goes through the switch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FirstCommentLabelTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void restore() {
        PausedProcess.set(false);
        Settings.HIDE_FIRST_COMMENT_LABEL.resetToDefault();
        HookStatus.clear();
    }

    @Test public void offTheFlagIsTikToks() {
        assertFalse(Settings.HIDE_FIRST_COMMENT_LABEL.get());
        assertTrue("the label went", FirstCommentLabel.shown(true));
        assertFalse("another comment got the label", FirstCommentLabel.shown(false));
    }

    @Test public void onNoCommentHasIt() {
        Settings.HIDE_FIRST_COMMENT_LABEL.save(true);
        assertFalse("the label still showed", FirstCommentLabel.shown(true));
        assertFalse(FirstCommentLabel.shown(false));
    }

    @Test public void pausedTheFlagIsTikToks() {
        Settings.HIDE_FIRST_COMMENT_LABEL.save(true);
        PausedProcess.set(true);
        assertTrue(FirstCommentLabel.shown(true));
    }
}
