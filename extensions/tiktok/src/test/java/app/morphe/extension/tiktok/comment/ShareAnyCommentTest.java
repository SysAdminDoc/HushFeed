/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import com.ss.android.ugc.aweme.comment.model.Comment;
import com.ss.android.ugc.aweme.comment.model.CommentShareACL;
import com.ss.android.ugc.aweme.comment.model.CommentShareInfo;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ShareAnyCommentTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void setUp() {
        Settings.SHARE_ANY_COMMENT.resetToDefault();
        HookStatus.clear();
    }

    @After public void tearDown() {
        Settings.SHARE_ANY_COMMENT.resetToDefault();
        HookStatus.clear();
    }

    @Test public void tikTokKeepsItsShareBlockByDefault() {
        assertFalse(Settings.SHARE_ANY_COMMENT.get());
        assertFalse("TikTok's own answer goes through", ShareAnyComment.allow());
    }

    @Test public void theSwitchLiftsTheShareBlock() {
        Settings.SHARE_ANY_COMMENT.save(true);
        assertTrue(ShareAnyComment.allow());
    }

    @Test public void anAccountTikTokLeftWithoutCommentShareGetsTheButtonAndTheChatRowBack() {
        String button = "comment_share_expose_revamp";
        String chat = "long_press_to_share_comment";
        assertEquals("switch off: no share button, as TikTok set it", 0, ShareAnyComment.shareGate(button, 0));
        assertEquals("switch off: no chat row", 0, ShareAnyComment.shareGate(chat, 0));

        Settings.SHARE_ANY_COMMENT.save(true);
        assertEquals("the share button shows", 1, ShareAnyComment.shareGate(button, 0));
        assertEquals("the chat row checks the comment, as TikTok's 1 does", 1, ShareAnyComment.shareGate(chat, 0));
        assertEquals("TikTok's popover on long press isn't this switch's to change", 3, ShareAnyComment.shareGate(button, 3));
        assertEquals("TikTok's always-on chat row stays", 2, ShareAnyComment.shareGate(chat, 2));
        assertEquals("any other gate is TikTok's", 0, ShareAnyComment.shareGate("comment_panel_full_page", 0));
        assertEquals(0, ShareAnyComment.shareGate(null, 0));
    }

    /**
     * #667: the box beside a comment's heart is TikTok's share arrow at a gate of 1 or more and its
     * thumbs down below that. What TikTok was last answered says which, after this switch.
     */
    @Test public void theBoxBesideTheHeartFollowsTheLastAnswerTheShareGateGot() {
        String button = "comment_share_expose_revamp";
        ShareAnyComment.shareGate(button, 0);
        assertFalse("TikTok left it at 0: the thumbs down", ShareAnyComment.shareButtonBesideHeart());
        ShareAnyComment.shareGate(button, 1);
        assertTrue("TikTok's own 1: the share arrow", ShareAnyComment.shareButtonBesideHeart());
        ShareAnyComment.shareGate("long_press_to_share_comment", 0);
        ShareAnyComment.shareGate("comment_panel_full_page", 0);
        assertTrue("other gates leave it", ShareAnyComment.shareButtonBesideHeart());
        ShareAnyComment.shareGate(button, 0);
        assertFalse(ShareAnyComment.shareButtonBesideHeart());

        Settings.SHARE_ANY_COMMENT.save(true);
        ShareAnyComment.shareGate(button, 0);
        assertTrue("the switch's 1 puts the share arrow there", ShareAnyComment.shareButtonBesideHeart());
        ShareAnyComment.shareGate(button, 3);
        assertTrue(ShareAnyComment.shareButtonBesideHeart());
        Settings.SHARE_ANY_COMMENT.save(false);
        ShareAnyComment.shareGate(button, 0);
        assertFalse(ShareAnyComment.shareButtonBesideHeart());
    }

    /** #872: with no share details, or none about who may share it, TikTok shows no share row at all. */
    @Test public void aCommentThatCameWithoutShareDetailsGetsThem() {
        Object video = new Object();
        Comment bare = new Comment("c1", false);
        ShareAnyComment.beforeShareCheck(bare, video);
        assertNull("switch off: as TikTok sent it", bare.getShareInfo());

        Settings.SHARE_ANY_COMMENT.save(true);
        ShareAnyComment.beforeShareCheck(bare, video);
        assertEquals("can be shared", 0, bare.getShareInfo().getAcl().getCode());
        assertEquals("TikTok's own link for it", "https://video?share_comment_id=c1", bare.getShareInfo().getUrl());

        Comment half = new Comment("c2", false);
        half.setShareInfo(new CommentShareInfo());
        ShareAnyComment.beforeSharePanel(video, half);
        assertEquals(0, half.getShareInfo().getAcl().getCode());
        assertEquals("https://video?share_comment_id=c2", half.getShareInfo().getUrl());

        Comment whole = new Comment("c3", false);
        CommentShareInfo sent = new CommentShareInfo();
        CommentShareACL acl = new CommentShareACL(3);
        sent.setAcl(acl);
        sent.url = "https://sent";
        whole.setShareInfo(sent);
        ShareAnyComment.beforeShareCheck(whole, video);
        assertSame("details TikTok sent stay", sent, whole.getShareInfo());
        assertSame(acl, sent.getAcl());
        assertEquals("https://sent", sent.getUrl());

        ShareAnyComment.beforeShareCheck(null, video);
        Comment alone = new Comment("c4", false);
        ShareAnyComment.beforeShareCheck(alone, null);
        assertNull("no video, no link to share", alone.getShareInfo());
    }

    @Test public void theExportCountsTheReadAndTheLift() {
        int[] found = new int[1];
        HookStatus.setLineWriter((family, count, missing, truncated, firstMiss) -> {
            if (ShareAnyComment.FAMILY.equals(family)) found[0] = count;
            return family;
        });
        try {
            ShareAnyComment.allow();
            HookStatus.report();
            assertEquals("the read alone", 1, found[0]);
            Settings.SHARE_ANY_COMMENT.save(true);
            ShareAnyComment.allow();
            HookStatus.report();
            assertEquals("and the block lifted", 2, found[0]);
        } finally {
            HookStatus.setLineWriter(null);
        }
    }
}
