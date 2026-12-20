/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.os.Looper;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.UiCapture;
import app.morphe.extension.tiktok.comment.CommentTools;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.SettingsUiTest.PreferenceDialogActivity;
import app.morphe.extension.tiktok.settings.preference.categories.CommentsPreferenceCategory;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w480dp-h960dp-night-mdpi")
@SuppressWarnings("deprecation")
public class CommentReplyPageSizeTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Test public void onlyExplicitChoicesChangePositiveReplyCounts() {
        var setting = Settings.COMMENT_REPLY_PAGE_SIZE;
        try {
            assertEquals("off", setting.defaultValue);
            assertEquals(3, CommentTools.replyPageSize(3));
            setting.save("20");
            assertEquals(20, CommentTools.replyPageSize(3));
            setting.save("50");
            assertEquals(50, CommentTools.replyPageSize(10));
            assertEquals(0, CommentTools.replyPageSize(0));
            assertEquals(-1, CommentTools.replyPageSize(-1));
            PausedProcess.set(true);
            assertEquals(10, CommentTools.replyPageSize(10));
            PausedProcess.set(false);
            setting.save("999");
            assertEquals(7, CommentTools.replyPageSize(7));
        } finally {
            PausedProcess.set(false);
            setting.resetToDefault();
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void commentsOfferOnePageAtATimeWithTikTokAsTheDefault() throws Exception {
        boolean previous = SettingsStatus.commentToolsEnabled;
        try (var owner = Robolectric.buildActivity(PreferenceDialogActivity.class).setup().visible()) {
            var activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.commentToolsEnabled = true;
            var screen = activity.getPreferenceManager().createPreferenceScreen(activity);
            var category = new CommentsPreferenceCategory(activity, screen);
            var row = (ChoicePreference) category.findPreference("comment_reply_page_size");
            assertNotNull("missing reply size in Comments", row);
            assertEquals("Replies per tap", row.getTitle());
            assertArrayEquals(new String[]{"off", "20", "50"}, row.getEntryValues());
            assertArrayEquals(new String[]{"TikTok default", "20", "50"}, row.getEntries());
            assertEquals("off", row.getValue());
            assertTrue(row.getSummary().toString().contains("TikTok may show fewer replies."));
            row.openChoices();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            var dialog = (AlertDialog) row.getDialog();
            var list = dialog.getListView();
            assertEquals(0, list.getCheckedItemPosition());
            UiCapture.save(dialog.getWindow().getDecorView(), "dialogs/dark/comment-replies.png");
            list.performItemClick(list.getChildAt(2), 2, list.getAdapter().getItemId(2));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("50", row.getValue());
        } finally {
            SettingsStatus.commentToolsEnabled = previous;
            Settings.COMMENT_REPLY_PAGE_SIZE.resetToDefault();
        }
    }
}
