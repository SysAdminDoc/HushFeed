package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Hide the Post to feed prompt (#673): the comment's row is turned down when it signs up. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CommentToPostPromptTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void setUp() {
        Settings.HIDE_COMMENT_TO_POST_PROMPT.resetToDefault();
        HookStatus.clear();
    }

    @After public void tearDown() {
        Settings.HIDE_COMMENT_TO_POST_PROMPT.resetToDefault();
        PausedProcess.set(false);
        HookStatus.clear();
    }

    @Test public void theBoxShowsByDefault() {
        assertFalse(Settings.HIDE_COMMENT_TO_POST_PROMPT.get());
        assertFalse("the row was turned down with the switch off", CommentToPostPrompt.hide());
    }

    @Test public void theSwitchKeepsTheBoxAway() {
        Settings.HIDE_COMMENT_TO_POST_PROMPT.save(true);
        assertTrue(CommentToPostPrompt.hide());
    }

    @Test public void pausedTheBoxShowsAgain() {
        Settings.HIDE_COMMENT_TO_POST_PROMPT.save(true);
        PausedProcess.set(true);
        assertFalse("Pause Hushfeed left the box hidden", CommentToPostPrompt.hide());
    }

    @Test public void theExportCountsTheSignUpAndTheBoxKeptAway() {
        int[] found = new int[1];
        HookStatus.setLineWriter((family, count, missing, truncated, firstMiss) -> {
            if (CommentToPostPrompt.FAMILY.equals(family)) found[0] = count;
            return family;
        });
        try {
            CommentToPostPrompt.hide();
            HookStatus.report();
            assertEquals("the sign-up alone", 1, found[0]);
            Settings.HIDE_COMMENT_TO_POST_PROMPT.save(true);
            CommentToPostPrompt.hide();
            HookStatus.report();
            assertEquals("and the box kept away", 2, found[0]);
        } finally {
            HookStatus.setLineWriter(null);
        }
    }
}
