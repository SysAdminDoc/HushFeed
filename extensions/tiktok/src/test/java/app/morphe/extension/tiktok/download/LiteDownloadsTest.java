/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.preference.Preference;
import android.preference.PreferenceGroup;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.DownloadsPreferenceCategory;
import com.ss.android.ugc.aweme.feed.model.ACLCommonShare;
import com.ss.android.ugc.aweme.feed.model.AwemeACLShare;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Downloads in TikTok Lite (#588). Lite reads a video's download permissions straight from the
 * entries TikTok sent, so the reader hands them over as they arrive: each download entry comes
 * out allowed and offered, and asked for without the watermark while Remove watermark is on.
 * Sharing stays as TikTok sent it. Lite's Downloads page holds that one switch.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiteDownloadsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void tearDown() {
        Settings.REMOVE_DOWNLOAD_WATERMARK.resetToDefault();
        SettingsStatus.liteDownloadsEnabled = false;
    }

    private static ACLCommonShare entry(int code, int showType, int transcode) {
        ACLCommonShare entry = new ACLCommonShare();
        entry.code = code;
        entry.showType = showType;
        entry.transcode = transcode;
        return entry;
    }

    /** What TikTok sends for a video whose creator turned downloads off. */
    private static AwemeACLShare closed() {
        AwemeACLShare share = new AwemeACLShare();
        share.downloadGeneral = entry(1, 0, 0);
        share.downloadMaskPanel = entry(1, 0, 0);
        share.downloadSharePanel = entry(1, 0, 0);
        share.shareGeneral = entry(1, 0, 0);
        return share;
    }

    private static void assertEntry(String what, ACLCommonShare entry, int code, int showType, int transcode) {
        assertEquals(what + ": code", code, entry.code);
        assertEquals(what + ": show type", showType, entry.showType);
        assertEquals(what + ": transcode", transcode, entry.transcode);
    }

    @Test public void everyDownloadEntryComesOutAllowedOfferedAndWithoutTheWatermark() {
        assertTrue(Settings.REMOVE_DOWNLOAD_WATERMARK.get());
        AwemeACLShare share = closed();

        DownloadsPatch.openLiteDownloads(share);

        assertEntry("download", share.downloadGeneral, 0, 2, 1);
        assertEntry("the mask panel's download", share.downloadMaskPanel, 0, 2, 1);
        assertEntry("the share panel's download", share.downloadSharePanel, 0, 2, 1);
        assertEntry("sharing stays TikTok's", share.shareGeneral, 1, 0, 0);
    }

    @Test public void withRemoveWatermarkOffTheTranscodeStaysAsTikTokSentIt() {
        Settings.REMOVE_DOWNLOAD_WATERMARK.save(false);
        AwemeACLShare share = closed();
        share.downloadSharePanel.transcode = 1;

        DownloadsPatch.openLiteDownloads(share);

        assertEntry("download", share.downloadGeneral, 0, 2, 0);
        assertEntry("the mask panel's download", share.downloadMaskPanel, 0, 2, 0);
        assertEntry("the share panel's download", share.downloadSharePanel, 0, 2, 1);
    }

    @Test public void saveVideoTakesTheCleanRouteWhileRemoveWatermarkIsOn() {
        assertTrue(Settings.REMOVE_DOWNLOAD_WATERMARK.get());
        assertTrue("Lite's route off, the clean one taken", DownloadsPatch.saveLiteVideoClean(false));
        assertTrue(DownloadsPatch.saveLiteVideoClean(true));

        Settings.REMOVE_DOWNLOAD_WATERMARK.save(false);
        assertFalse("Lite's own answer with the switch off", DownloadsPatch.saveLiteVideoClean(false));
        assertTrue(DownloadsPatch.saveLiteVideoClean(true));
    }

    @Test public void entriesTikTokLeftOutStayOut() {
        DownloadsPatch.openLiteDownloads(null);
        AwemeACLShare share = new AwemeACLShare();
        share.downloadGeneral = entry(3, 0, 0);

        DownloadsPatch.openLiteDownloads(share);

        assertEntry("download", share.downloadGeneral, 0, 2, 1);
        assertNull(share.downloadMaskPanel);
        assertNull(share.downloadSharePanel);
        assertNull(share.shareGeneral);
    }

    @Test public void litesDownloadsPageHoldsRemoveWatermarkAlone() {
        try (var owner = Robolectric.buildActivity(AdvancedDownloadsTest.TestActivity.class).setup()) {
            var activity = owner.get();
            Utils.setContext(activity);
            assertFalse("nothing patched, no page", DownloadsPreferenceCategory.isAvailable());

            SettingsStatus.liteDownloadsEnabled = true;
            assertTrue(DownloadsPreferenceCategory.isAvailable());
            var screen = activity.getPreferenceManager().createPreferenceScreen(activity);
            new DownloadsPreferenceCategory(activity, screen);

            List<Preference> rows = new ArrayList<>();
            collect(screen, rows);
            assertEquals(1, rows.size());
            Preference row = rows.get(0);
            assertEquals(Settings.REMOVE_DOWNLOAD_WATERMARK.key, row.getKey());
            assertEquals("Remove watermark", row.getTitle().toString());
            assertEquals("Videos you save in TikTok Lite come without the watermark. A change applies to "
                    + "videos Lite loads after it.", row.getSummary().toString());
        }
    }

    private static void collect(PreferenceGroup group, List<Preference> rows) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference preference = group.getPreference(index);
            if (preference instanceof PreferenceGroup) collect((PreferenceGroup) preference, rows);
            else rows.add(preference);
        }
    }
}
