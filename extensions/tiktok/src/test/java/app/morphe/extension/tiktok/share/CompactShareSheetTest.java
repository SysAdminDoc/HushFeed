/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import static org.junit.Assert.assertEquals;

import android.view.View;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/** The bar above the Share sheet's rows (#784). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CompactShareSheetTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void tearDown() {
        Settings.SHARE_COMPACT.resetToDefault();
        CompactShareSheet.resetForTests();
    }

    @Test public void theBarFoldsAndStaysFoldedWhenTikTokShowsItAgain() {
        Settings.SHARE_COMPACT.save(true);
        View bar = new View(RuntimeEnvironment.getApplication());
        CompactShareSheet.bar(bar);
        assertEquals(View.GONE, bar.getVisibility());
        bar.setVisibility(View.VISIBLE);
        CompactShareSheet.settle();
        assertEquals("TikTok showed it for someone picked", View.GONE, bar.getVisibility());

        Settings.SHARE_COMPACT.save(false);
        CompactShareSheet.settle();
        assertEquals("back with the switch off", View.VISIBLE, bar.getVisibility());
    }

    @Test public void aBarTikTokKeepsAwayStaysAway() {
        View bar = new View(RuntimeEnvironment.getApplication());
        CompactShareSheet.bar(bar);
        CompactShareSheet.settle();
        assertEquals("off changes nothing", View.VISIBLE, bar.getVisibility());

        bar.setVisibility(View.GONE);
        Settings.SHARE_COMPACT.save(true);
        CompactShareSheet.settle();
        Settings.SHARE_COMPACT.save(false);
        CompactShareSheet.settle();
        assertEquals("the hold menu has no bar of its own to give back", View.GONE, bar.getVisibility());
    }
}
