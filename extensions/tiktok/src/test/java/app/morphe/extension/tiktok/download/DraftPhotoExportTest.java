/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DraftPhotoExportTest {
    private final Edit edit = new Edit();
    private Method restore;
    private Method watermark;

    @Before public void setUp() throws Exception {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.REMOVE_DOWNLOAD_WATERMARK.save(true);
        SignedInUser.idForTests = "123";
        // Exercise the public entry points with exactly the signatures the injected calls use.
        Class<?> bridge = Class.forName("app.morphe.extension.tiktok.download.DraftPhotoExport");
        restore = bridge.getMethod("restore", String.class, String.class, boolean.class);
        watermark = bridge.getMethod("watermark", Object.class, boolean.class);
        restore.invoke(null, "draft-a", "123", false);
    }

    @After public void tearDown() {
        SignedInUser.idForTests = null;
        Settings.REMOVE_DOWNLOAD_WATERMARK.resetToDefault();
    }

    private boolean marked() throws Exception {
        return (boolean) watermark.invoke(null, edit, true);
    }

    @Test public void onlyAnEnabledLocalSaveOfTheRestoredDraftUsesTheCleanCopy() throws Exception {
        assertFalse(marked());
        assertFalse(marked()); // Compilation and the gallery callback both ask.
        edit.key = "another-draft";
        assertTrue(marked());
        assertFalse((boolean) watermark.invoke(null, edit, false));
        edit.key = "draft-a";
        Settings.REMOVE_DOWNLOAD_WATERMARK.save(false);
        assertTrue(marked());
    }

    @Test public void accountChangesAndMissingOwnersNeverInheritTheEarlierChoice() throws Exception {
        SignedInUser.idForTests = "456";
        assertTrue(marked());
        SignedInUser.idForTests = "";
        assertTrue(marked());
        SignedInUser.idForTests = "123";
        restore.invoke(null, "draft-a", "456", false);
        assertTrue(marked());
        restore.invoke(null, "draft-a", null, false);
        assertTrue(marked());
        restore.invoke(null, "", "123", false);
        edit.key = "";
        assertTrue(marked());
    }

    @Test public void aMissingOrInvalidAccountDuringRestorationCannotAuthorizeExport() throws Exception {
        for (String owner : new String[]{"", " ", "0", "00", "unknown"}) {
            SignedInUser.idForTests = owner;
            restore.invoke(null, "draft-a", owner, false);
            assertTrue("invalid draft owner", marked());
        }
    }

    @Test public void publicationInEitherCopyOfTheDraftPreservesTheMark() throws Exception {
        restore.invoke(null, "draft-a", "123", true);
        assertTrue(marked());
        restore.invoke(null, "draft-a", "123", false);
        edit.creativeModel.draftInfoModel.isPublishedDraft = true;
        assertTrue(marked());
        edit.creativeModel.draftInfoModel.isPublishedDraft = false;
        edit.creativeModel.draftInfoModel.publishedAwemeId = "post";
        assertTrue(marked());
    }

    @Test public void otherPostsAndRequiredOverlaysKeepTheirNativeSavePath() throws Exception {
        edit.fromItemId = "post";
        assertTrue(marked());
        edit.fromItemId = "";
        edit.duet = true;
        assertTrue(marked());
        edit.duet = false;
        edit.story = true;
        assertTrue(marked());
        edit.story = false;
        edit.creativeModel.editSaveLocalModel.forceSaveWithWatermark = true;
        assertTrue(marked());
        edit.creativeModel.editSaveLocalModel.forceSaveWithWatermark = false;
        edit.creativeModel.editSaveLocalModel.aigcInfoList = Collections.singletonList("label");
        assertTrue(marked());
        edit.creativeModel = null;
        assertTrue(marked());
        assertTrue((boolean) watermark.invoke(null, new Object(), true));
    }

    public static class Edit {
        Creative creativeModel = new Creative();
        String key = "draft-a", fromItemId = "";
        boolean duet, story;
        public String getDraftPrimaryKey() { return key; }
        public String getFromItemId() { return fromItemId; }
        public String getShareId() { return ""; }
        public boolean isDuet() { return duet; }
        public boolean isStitchMode() { return false; }
        public boolean isPhotoSwap() { return false; }
        public boolean isEnterFromLinkShare() { return false; }
        public boolean isEnterFromDM() { return false; }
        public boolean isCommentReply() { return false; }
        public boolean isSilentShare() { return false; }
        public boolean isStoryEditMode() { return story; }
    }

    public static class Creative {
        Draft draftInfoModel = new Draft();
        Local editSaveLocalModel = new Local();
    }

    public static class Draft {
        boolean isPublishedDraft;
        String publishedAwemeId = "";
        long publishedTime;
        int draftAIGCType = -1;
    }

    public static class Local {
        boolean forceSaveWithWatermark, isAiSelf, isFromDMPanel;
        List<?> aigcInfoList = Collections.emptyList();
    }
}
