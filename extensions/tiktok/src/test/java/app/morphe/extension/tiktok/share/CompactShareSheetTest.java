/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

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

    /** The usual sheet has the bar in its own layout, and TikTok's other bar hidden under it. */
    @Test public void theSheetsOwnBarFoldsAndItsHiddenOneStaysOut() {
        Settings.SHARE_COMPACT.save(true);
        Context context = RuntimeEnvironment.getApplication();
        LinearLayout sheet = new LinearLayout(context);
        sheet.setPadding(0, 3, 0, 0);
        LinearLayout row = new LinearLayout(context);
        TextView title = new TextView(context);
        title.setId(101);
        row.addView(title);
        sheet.addView(row);
        View other = new View(context);
        other.setId(102);
        other.setVisibility(View.GONE);
        sheet.addView(other);
        View contacts = new View(context);
        sheet.addView(contacts);

        CompactShareSheet.panel(sheet, 101, 102);
        assertEquals(View.GONE, row.getVisibility());
        assertEquals("the people under it stay", View.VISIBLE, contacts.getVisibility());
        int gap = Math.round(12 * context.getResources().getDisplayMetrics().density);
        assertEquals("and keep clear of the rounded edge", 3 + gap, sheet.getPaddingTop());
        other.setVisibility(View.VISIBLE);
        CompactShareSheet.settle();
        assertEquals("TikTok swapped to its other bar", View.GONE, other.getVisibility());
        assertEquals("one gap for both bars", 3 + gap, sheet.getPaddingTop());

        Settings.SHARE_COMPACT.save(false);
        CompactShareSheet.settle();
        assertEquals("the switch off puts the sheet back", 3, sheet.getPaddingTop());
    }

    @Test public void aSheetWithoutTheBarIsLeftAlone() {
        Settings.SHARE_COMPACT.save(true);
        LinearLayout sheet = new LinearLayout(RuntimeEnvironment.getApplication());
        TextView title = new TextView(RuntimeEnvironment.getApplication());
        title.setId(101);
        sheet.addView(title);
        CompactShareSheet.panel(sheet, 101, 102);
        assertEquals("a title right in the sheet has no row of its own", View.VISIBLE, sheet.getVisibility());
        CompactShareSheet.panel(sheet, 0, 0);
        assertEquals(View.VISIBLE, title.getVisibility());
    }
}
