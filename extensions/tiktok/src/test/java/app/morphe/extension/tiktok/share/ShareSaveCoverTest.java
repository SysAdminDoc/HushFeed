/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.share.improve.pkg.AwemeSharePackage;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Save cover beside Download in a video's share sheet (#146). */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
public class ShareSaveCoverTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class UrlModel {
        public final List<String> urlList;
        UrlModel(String... urls) { urlList = Arrays.asList(urls); }
        public List<String> getUrlList() { return urlList; }
        public int getWidth() { return 720; }
        public int getHeight() { return 1280; }
    }

    public static final class Video {
        public UrlModel cover;
        public UrlModel getCover() { return cover; }
    }

    public static final class Post extends Aweme {
        public final Video video = new Video();
        /** Shaped like TikTok's: interactPermission.allowCreateSticker.status, 0 when stickers are allowed. */
        public Object interactPermission;
        private final String id;

        Post(String id, boolean withCover) {
            this.id = id;
            if (withCover) video.cover = new UrlModel("https://p16.example/" + id + ".jpeg");
        }
        public Video getVideo() { return video; }
        @Override public String getAid() { return id; }
    }

    /** A photo post, whose Download is an action of its own in TikTok's row (#873). */
    public static final class PhotoPost extends Aweme {
        private final String id;
        PhotoPost(String id) { this.id = id; }
        @Override public String getAid() { return id; }
        @Override public com.ss.android.ugc.aweme.feed.model.PhotoModeImageInfo getPhotoModeImageInfo() {
            return new com.ss.android.ugc.aweme.feed.model.PhotoModeImageInfo();
        }
    }

    public static final class Action {
        private final String originalKey;
        public Aweme boundPost;
        public Object hushfeedOriginalDownload;
        Action(String key) { originalKey = key; }
        public String key() {
            String owned = OwnedShareActions.key(this);
            return owned == null ? originalKey : owned;
        }
    }

    private final List<Object> saved = new ArrayList<>();
    private Activity activity;
    private int constructed;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setActivity(activity);
        SettingsStatus.advancedDownloadsEnabled = true;
        Settings.SAVE_COVER_BUTTON.save(true);
        ShareSaveCover.nativeForTests = (from, post) -> {
            assertSame(activity, from);
            assertTrue(post instanceof Post || post instanceof PhotoPost);
            constructed++;
            return new Action("report");
        };
        ShareSaveCover.saverForTests = (Context context, Object post) -> saved.add(post);
    }

    @After public void tearDown() {
        ShareSaveCover.nativeForTests = null;
        ShareSaveCover.saverForTests = null;
        ShareSaveCover.tapForTests = null;
        ((List<?>) ReflectionHelpers.getStaticField(ShareSaveCover.class, "BUILT")).clear();
        ((List<?>) ReflectionHelpers.getStaticField(ShareSaveCover.class, "ORIGINALS")).clear();
        Settings.SAVE_COVER_BUTTON.resetToDefault();
        Settings.DOWNLOAD_WATERMARK_BUTTONS.resetToDefault();
        Settings.DOWNLOAD_COVER.resetToDefault();
        Settings.HIDE_SHARE_ACTIONS.save(false);
        Settings.SHARE_HIDDEN_ITEMS.save("");
        SettingsStatus.advancedDownloadsEnabled = false;
        SettingsStatus.shareSheetEnabled = false;
        PausedProcess.set(false);
        activity.finish();
    }

    private static List<Object> row() {
        return new ArrayList<>(Arrays.asList(new Action("report"), new Action("save"), new Action("duet")));
    }

    private static AwemeSharePackage sheet(String id) { return new AwemeSharePackage(new Post(id, true)); }

    @Test public void separateDownloadsReplaceSaveOnlyForThisVideoAndRestoreItWhenOff() {
        AwemeSharePackage sheet = sheet("201");
        Settings.SAVE_COVER_BUTTON.save(false);
        List<Object> original = row();
        assertFalse(Settings.DOWNLOAD_WATERMARK_BUTTONS.defaultValue);
        assertSame(original, ShareSaveCover.actions(sheet, original));
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        List<?> both = ShareSaveCover.actions(sheet, original);
        assertEquals(4, both.size());
        assertSame(original.get(0), both.get(0));
        assertSame(original.get(2), both.get(3));
        assertFalse(both.contains(original.get(1)));
        Object marked = both.get(1), clean = both.get(2);
        assertNotEquals(OwnedShareActions.key(marked), OwnedShareActions.key(clean));
        assertEquals("Download with watermark", OwnedShareActions.label(marked));
        assertEquals("Download without watermark", OwnedShareActions.label(clean));
        assertNotNull(ShareSaveCover.icon(marked));
        assertNotNull(ShareSaveCover.icon(clean));
        assertSame(both, ShareSaveCover.actions(sheet, both));
        Settings.SAVE_COVER_BUTTON.save(true);
        List<?> cover = ShareSaveCover.actions(sheet, both);
        assertEquals(5, cover.size());
        assertEquals("Save cover", OwnedShareActions.label(cover.get(3)));
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(false);
        assertSame(original.get(1), ShareSaveCover.actions(sheet, cover).get(1));
        assertTrue(ShareSaveCover.click(marked, activity, sheet));
        assertTrue(ShareSaveCover.click(clean, activity, sheet("202")));
        assertTrue(saved.isEmpty());
    }

    /** A photo post gets both rows too, and each runs the Download it took the place of (#873). */
    @Test public void aPhotoPostsDownloadIsReplacedAndEachRowRunsIt() {
        Settings.SAVE_COVER_BUTTON.save(false);
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        AwemeSharePackage sheet = new AwemeSharePackage(new PhotoPost("873"));
        // TikTok's own name for a photo post's sheet, where a video's is "aweme".
        sheet.itemType = "aweme_photo";
        Action download = new Action("save_photo");
        List<Object> original = new ArrayList<>(Arrays.asList(new Action("report"), download));
        List<?> both = ShareSaveCover.actions(sheet, original);
        assertEquals(3, both.size());
        assertFalse(both.contains(download));
        assertEquals("Download with watermark", OwnedShareActions.label(both.get(1)));
        assertEquals("Download without watermark", OwnedShareActions.label(both.get(2)));
        List<Object> tapped = new ArrayList<>();
        ShareSaveCover.tapForTests = (action, from, context) -> {
            assertSame(sheet, from);
            assertSame(activity, context);
            return tapped.add(action);
        };
        assertTrue(ShareSaveCover.click(both.get(1), activity, sheet));
        assertTrue(ShareSaveCover.click(both.get(2), activity, sheet));
        assertEquals(List.of(download, download), tapped);

        SettingsStatus.shareSheetEnabled = true;
        Settings.SHARE_HIDDEN_ITEMS.save("save_photo");
        assertSame(original, ShareSaveCover.actions(sheet, original));
        Settings.SHARE_HIDDEN_ITEMS.save("");
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(false);
        assertSame(download, ShareSaveCover.actions(sheet, both).get(1));
    }

    @Test public void aReboundRowUsesTheFreshNativeActionAndNeverCarriesAnotherPostsSave() {
        Settings.SAVE_COVER_BUTTON.save(false);
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        AwemeSharePackage first = sheet("216");
        AwemeSharePackage next = sheet("217");
        List<Object> nativeRow = row();
        List<?> pair = ShareSaveCover.actions(first, nativeRow);
        List<Object> refreshed = new ArrayList<>(pair);
        Action fresh = new Action("save");
        refreshed.add(1, fresh);
        List<?> rebuilt = ShareSaveCover.actions(first, refreshed);
        assertEquals("only one pair, even if TikTok supplied a new Download", 4, rebuilt.size());
        assertFalse(rebuilt.contains(fresh));
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(false);
        assertSame(fresh, ShareSaveCover.actions(first, rebuilt).get(1));

        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        pair = ShareSaveCover.actions(first, nativeRow);
        List<Object> rebound = new ArrayList<>(pair);
        List<Object> second = row();
        rebound.add(1, second.get(1));
        List<?> other = ShareSaveCover.actions(next, rebound);
        assertEquals(4, other.size());
        assertNotSame(pair.get(1), other.get(1));
        assertTrue(ShareSaveCover.click(pair.get(1), activity, first));
        assertTrue(ShareSaveCover.click(pair.get(2), activity, next));
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(false);
        assertSame(second.get(1), ShareSaveCover.actions(next, other).get(1));
        assertFalse(ShareSaveCover.actions(next, pair).contains(nativeRow.get(1)));
        assertTrue(saved.isEmpty());
    }

    @Test public void restoredDownloadWithoutAPublicPostFieldCannotMigrateAcrossPosts() {
        Settings.SAVE_COVER_BUTTON.save(false);
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        AwemeSharePackage first = sheet("221");
        List<Object> nativeRow = row();
        List<?> split = ShareSaveCover.actions(first, nativeRow);
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(false);
        List<?> restored = new ArrayList<>(ShareSaveCover.actions(first, split));
        assertEquals(nativeRow, restored);
        assertFalse(ShareSaveCover.actions(sheet("222"), restored).contains(nativeRow.get(1)));
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        assertEquals(2, ShareSaveCover.actions(sheet("223"), restored).size());
    }

    @Test public void aRestoredActionStaysWithItsPostWhenTheMenuCopiesTheRow() {
        Settings.SAVE_COVER_BUTTON.save(false);
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        AwemeSharePackage first = sheet("218");
        AwemeSharePackage next = sheet("219");
        List<Object> nativeRow = row();
        Action nativeSave = (Action) nativeRow.get(1);
        nativeSave.boundPost = (Aweme) first.aweme;
        List<?> copy = new ArrayList<>(ShareSaveCover.actions(first, nativeRow));
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(false);
        List<?> restored = ShareSaveCover.actions(first, copy);
        assertSame(nativeSave, restored.get(1));
        assertFalse(ShareSaveCover.actions(next, restored).contains(nativeSave));
        assertSame("the carrier keeps the original alive when the row is copied",
                nativeSave, ((Action) copy.get(1)).hushfeedOriginalDownload);
    }

    @Test public void aCoverFailureCannotBringBackThePreviousVideosDownload() {
        Settings.SAVE_COVER_BUTTON.save(false);
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        AwemeSharePackage first = sheet("225");
        AwemeSharePackage next = sheet("226");
        Object save = new Action("save");
        List<?> pair = ShareSaveCover.actions(first, List.of(save));
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(false);
        List<?> restored = ShareSaveCover.actions(first, pair);
        assertSame(save, restored.get(0));
        Settings.SAVE_COVER_BUTTON.save(true);
        ShareSaveCover.nativeForTests = (activity, post) -> { throw new IllegalStateException("binder"); };
        assertTrue(ShareSaveCover.actions(next, restored).isEmpty());
        assertSame(save, ShareSaveCover.actions(first, restored).get(0));
        List<Object> fresh = row();
        assertEquals(fresh, ShareSaveCover.actions(next, fresh));
    }

    @Test public void separateDownloadsRespectHiddenSaveAndDoNotInventSave() {
        AwemeSharePackage sheet = sheet("205");
        Settings.SAVE_COVER_BUTTON.save(false);
        Settings.DOWNLOAD_WATERMARK_BUTTONS.save(true);
        List<Object> original = row();
        List<Object> none = List.of(original.get(0));
        assertSame(none, ShareSaveCover.actions(sheet, none));
        List<?> both = ShareSaveCover.actions(sheet, original);
        assertEquals(4, both.size());
        SettingsStatus.shareSheetEnabled = true;
        Settings.SHARE_HIDDEN_ITEMS.save("save");
        assertSame(original, ShareSaveCover.actions(sheet, original));
        assertEquals(original, ShareSaveCover.actions(sheet, both));
        Settings.SHARE_HIDDEN_ITEMS.save("");
        PausedProcess.set(true);
        assertSame(original, ShareSaveCover.actions(sheet, original));
    }

    @Test public void goesRightAfterDownloadOnceAndKeepsTheNativeRowAsItWas() {
        assertFalse(Settings.SAVE_COVER_BUTTON.defaultValue);
        AwemeSharePackage sheet = sheet("1");
        List<Object> nativeRow = row();
        List<?> finished = ShareSaveCover.actions(sheet, nativeRow);
        assertEquals(3, nativeRow.size());
        assertEquals(4, finished.size());
        assertSame(nativeRow.get(1), finished.get(1));
        assertEquals(ShareSaveCover.KEY, ((Action) finished.get(2)).key());
        assertSame(nativeRow.get(2), finished.get(3));
        assertSame(finished, ShareSaveCover.actions(sheet, finished));
        assertEquals(1, constructed);
        assertEquals("Save cover", OwnedShareActions.label(finished.get(2)));
        assertTrue(ShareActionCatalog.entries(ShareSurface.VIDEO).stream().anyMatch(entry ->
                entry.key.equals("hushfeed save cover") && entry.label.equals("Save cover")));
    }

    @Test public void withoutDownloadInTheRowItLeadsTheRow() {
        List<Object> nativeRow = new ArrayList<>(Arrays.asList(new Action("report"), new Action("duet")));
        List<?> finished = ShareSaveCover.actions(sheet("2"), nativeRow);
        assertEquals(ShareSaveCover.KEY, ((Action) finished.get(0)).key());
        assertEquals(3, finished.size());
    }

    @Test public void offPausedHiddenCoverlessAndOtherSheetsGetNoButton() {
        List<Object> nativeRow = row();
        Settings.SAVE_COVER_BUTTON.save(false);
        assertSame(nativeRow, ShareSaveCover.actions(sheet("3"), nativeRow));
        Settings.SAVE_COVER_BUTTON.save(true);
        SettingsStatus.advancedDownloadsEnabled = false;
        assertSame("needs Advanced downloads", nativeRow, ShareSaveCover.actions(sheet("3"), nativeRow));
        SettingsStatus.advancedDownloadsEnabled = true;
        PausedProcess.set(true);
        assertSame(nativeRow, ShareSaveCover.actions(sheet("3"), nativeRow));
        PausedProcess.set(false);

        assertSame("a photo post or a video without a cover", nativeRow,
                ShareSaveCover.actions(new AwemeSharePackage(new Post("4", false)), nativeRow));
        AwemeSharePackage profile = sheet("5");
        profile.itemType = "user";
        assertSame(nativeRow, ShareSaveCover.actions(profile, nativeRow));
        assertSame(nativeRow, ShareSaveCover.actions(new AwemeSharePackage(new Object()), nativeRow));
        assertSame(nativeRow, ShareSaveCover.actions(null, nativeRow));
        assertNull(ShareSaveCover.actions(sheet("5"), null));

        SettingsStatus.shareSheetEnabled = true;
        Settings.SHARE_HIDDEN_ITEMS.save("Save cover");
        assertSame("hidden with Share sheet tools", nativeRow, ShareSaveCover.actions(sheet("6"), nativeRow));
        Settings.SHARE_HIDDEN_ITEMS.save("");
        Settings.HIDE_SHARE_ACTIONS.save(true);
        assertSame(nativeRow, ShareSaveCover.actions(sheet("6"), nativeRow));
        assertEquals(0, constructed);
    }

    @Test public void turningItOffTakesABuiltButtonBackOut() {
        AwemeSharePackage sheet = sheet("7");
        List<?> finished = ShareSaveCover.actions(sheet, row());
        Object button = finished.get(2);
        Settings.SAVE_COVER_BUTTON.save(false);
        List<?> after = ShareSaveCover.actions(sheet, finished);
        assertEquals(3, after.size());
        assertFalse(after.contains(button));
        assertTrue("retired, not forgotten, until the sheet lets go", OwnedShareActions.owns(button));
        assertTrue(OwnedShareActions.click(button, activity, sheet));
        assertTrue(saved.isEmpty());
    }

    @Test public void aTapSavesThatSheetsCoverAndOnlyOwnedCarriersAreTaken() {
        AwemeSharePackage sheet = sheet("8");
        Object button = ShareSaveCover.actions(sheet, row()).get(2);
        assertTrue(OwnedShareActions.click(button, activity, sheet));
        assertEquals(List.of(sheet.aweme), saved);

        assertFalse("TikTok's own Report keeps its click", OwnedShareActions.click(new Action("report"), activity, sheet));
        assertTrue("another sheet's tap is taken but saves nothing", OwnedShareActions.click(button, activity, sheet("9")));
        assertEquals(1, saved.size());
    }

    @Test public void aPackageFirstTapIsTheSameTap() {
        AwemeSharePackage sheet = sheet("8");
        Object button = ShareSaveCover.actions(sheet, row()).get(2);
        assertTrue(OwnedShareActions.clickPackageFirst(button, sheet, activity));
        assertEquals(List.of(sheet.aweme), saved);
        assertFalse("TikTok's own Report keeps its click",
                OwnedShareActions.clickPackageFirst(new Action("report"), sheet, activity));
    }

    @Test public void theIconIsDrawnOnlyOnTheButton() {
        Object button = ShareSaveCover.actions(sheet("10"), row()).get(2);
        ImageView image = new ImageView(activity);
        ColorDrawable nativeIcon = new ColorDrawable();
        image.setImageDrawable(nativeIcon);
        OwnedShareActions.bindIcon(new Action("report"), image);
        assertSame(nativeIcon, image.getDrawable());
        OwnedShareActions.bindIcon(button, image);
        assertTrue(image.getDrawable() instanceof CoverGlyphDrawable);
    }

    /** The binder's framed-icon test sees Report's key on the button, so the button gets TikTok's frame. */
    @Test public void theButtonAsksForTikToksIconFrameAndNothingElseDoes() {
        Object button = ShareSaveCover.actions(sheet("11"), row()).get(2);
        assertEquals("report", OwnedShareActions.framedKey(button, "save_cover"));
        assertEquals("share", OwnedShareActions.framedKey(new Action("share"), "share"));
        assertNull(OwnedShareActions.framedKey(new Object(), null));
    }
}
