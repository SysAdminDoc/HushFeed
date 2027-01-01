/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.CommentsPreferenceCategory;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Repost from a comment's menu (#694): both comment repost keys answer 1 while the switch is on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CommentRepostsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class TestActivity extends PreferenceActivity {
        @Override public void onCreate(android.os.Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    @Before public void setUp() {
        Settings.REPOST_FROM_COMMENT_MENU.resetToDefault();
        SettingsStatus.commentToolsEnabled = true;
        HookStatus.clear();
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.REPOST_FROM_COMMENT_MENU.resetToDefault();
        SettingsStatus.commentToolsEnabled = false;
        HookStatus.clear();
    }

    @Test public void tikTokKeepsItsOwnAnswerUntilTheSwitchIsOn() {
        assertEquals(Boolean.FALSE, Settings.REPOST_FROM_COMMENT_MENU.defaultValue);
        assertTrue("both keys sit in a lazy holder until TikTok restarts",
                Settings.REPOST_FROM_COMMENT_MENU.rebootApp);
        assertEquals(0, CommentReposts.answer(CommentReposts.REPOST_KEY, 0));
        assertEquals(0, CommentReposts.answer(CommentReposts.INTERACTION_KEY, 0));
        assertEquals(-1, CommentReposts.answer(CommentReposts.REPOST_KEY, -1));
    }

    @Test public void theSwitchOffersRepostInEitherGroupsKey() {
        Settings.REPOST_FROM_COMMENT_MENU.save(true);
        assertEquals("the older repost style's key", 1, CommentReposts.answer("tt_comment_repost", 0));
        assertEquals("the newer interaction style's key", 1, CommentReposts.answer("tt_comment_repost_interaction", 0));
        assertEquals("a key TikTok never set", 1, CommentReposts.answer("tt_comment_repost", -1));
        assertEquals("TikTok's own 1 stays", 1, CommentReposts.answer("tt_comment_repost", 1));
        assertEquals("any other value TikTok sent comes back as 1",
                1, CommentReposts.answer("tt_comment_repost_interaction", 2));
    }

    @Test public void everyOtherKeyIsTikToks() {
        Settings.REPOST_FROM_COMMENT_MENU.save(true);
        assertEquals(0, CommentReposts.answer("tt_comment_repost_support_audio_and_live_photo", 0));
        assertEquals(0, CommentReposts.answer("comment_share_expose_revamp", 0));
        assertEquals(0, CommentReposts.answer("tt_repost_with_note", 0));
        assertEquals(0, CommentReposts.answer(null, 0));
    }

    @Test public void pauseAndAnUnpatchedCommentToolsLeaveTheKeysAlone() {
        Settings.REPOST_FROM_COMMENT_MENU.save(true);
        PausedProcess.set(true);
        assertEquals(0, CommentReposts.answer(CommentReposts.REPOST_KEY, 0));
        PausedProcess.set(false);

        SettingsStatus.commentToolsEnabled = false;
        assertEquals(0, CommentReposts.answer(CommentReposts.REPOST_KEY, 0));
        assertFalse(String.join("\n", HookStatus.report()).contains(CommentReposts.FAMILY));
    }

    /** The menu builds the row and drops it once comments have a share arrow (#866). */
    @Test public void theMenuKeepsTheRowItBuiltWhileTheSwitchIsOn() {
        Object row = new Object();
        assertNull("TikTok drops it", CommentReposts.heldRow(row));
        Settings.REPOST_FROM_COMMENT_MENU.save(true);
        assertSame(row, CommentReposts.heldRow(row));
        assertNull("a comment that can't be reposted built none", CommentReposts.heldRow(null));
        PausedProcess.set(true);
        assertNull(CommentReposts.heldRow(row));
        PausedProcess.set(false);
        SettingsStatus.commentToolsEnabled = false;
        assertNull(CommentReposts.heldRow(row));
    }

    @Test public void theRowIsOnTheCommentsPageOnlyWithCommentTools() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);

            SettingsStatus.commentToolsEnabled = false;
            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new CommentsPreferenceCategory(activity, without);
            assertNull(without.findPreference(Settings.REPOST_FROM_COMMENT_MENU.key));

            SettingsStatus.commentToolsEnabled = true;
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new CommentsPreferenceCategory(activity, with);
            assertNotNull(with.findPreference(Settings.REPOST_FROM_COMMENT_MENU.key));
            assertNotNull("it sits with Share any comment", with.findPreference(Settings.SHARE_ANY_COMMENT.key));
        }
    }
}
