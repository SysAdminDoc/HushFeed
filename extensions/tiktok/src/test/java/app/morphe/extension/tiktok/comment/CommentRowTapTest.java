package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.view.accessibility.AccessibilityManager;

import app.morphe.extension.shared.Utils;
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
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Reply only from the Reply button (#827): a tap on a comment's row leaves the reply box closed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CommentRowTapTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void setUp() {
        Settings.REPLY_ONLY_FROM_REPLY_BUTTON.resetToDefault();
        HookStatus.clear();
    }

    @After public void tearDown() {
        Settings.REPLY_ONLY_FROM_REPLY_BUTTON.resetToDefault();
        PausedProcess.set(false);
        touchExploration(false);
        HookStatus.clear();
    }

    @Test public void aRowTapOpensTheReplyBoxByDefault() {
        assertFalse(Settings.REPLY_ONLY_FROM_REPLY_BUTTON.get());
        assertFalse("the row's tap was dropped with the switch off", CommentRowTap.leaveClosed());
    }

    @Test public void theSwitchLeavesTheReplyBoxClosed() {
        Settings.REPLY_ONLY_FROM_REPLY_BUTTON.save(true);
        assertTrue(CommentRowTap.leaveClosed());
    }

    @Test public void pausedTheRowOpensTheReplyBoxAgain() {
        Settings.REPLY_ONLY_FROM_REPLY_BUTTON.save(true);
        PausedProcess.set(true);
        assertFalse("Pause Hushfeed left the row's tap dropped", CommentRowTap.leaveClosed());
    }

    @Test public void aScreenReaderKeepsTheRowsTap() {
        Settings.REPLY_ONLY_FROM_REPLY_BUTTON.save(true);
        Utils.setContext(RuntimeEnvironment.getApplication());
        touchExploration(true);
        assertFalse("a screen reader's Reply action lost its only route", CommentRowTap.leaveClosed());
        touchExploration(false);
        assertTrue(CommentRowTap.leaveClosed());
    }

    @Test public void theExportCountsTheTapAndTheBoxLeftClosed() {
        int[] found = new int[1];
        HookStatus.setLineWriter((family, count, missing, truncated, firstMiss) -> {
            if (CommentRowTap.FAMILY.equals(family)) found[0] = count;
            return family;
        });
        try {
            CommentRowTap.leaveClosed();
            HookStatus.report();
            assertEquals("the tap alone", 1, found[0]);
            Settings.REPLY_ONLY_FROM_REPLY_BUTTON.save(true);
            CommentRowTap.leaveClosed();
            HookStatus.report();
            assertEquals("and the box left closed", 2, found[0]);
        } finally {
            HookStatus.setLineWriter(null);
        }
    }

    private static void touchExploration(boolean on) {
        AccessibilityManager manager = RuntimeEnvironment.getApplication()
                .getSystemService(AccessibilityManager.class);
        shadowOf(manager).setTouchExplorationEnabled(on);
    }
}
