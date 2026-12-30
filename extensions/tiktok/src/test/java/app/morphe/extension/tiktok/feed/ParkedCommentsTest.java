/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;

@RunWith(RobolectricTestRunner.class)
public class ParkedCommentsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** The raised pill stops the bar's parent clipping, and comments parked outside it stay closed. */
    @Test public void closedCommentsStayClosedUnderARaisedPill() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        String app = activity.getPackageName();
        int sheetId = View.generateViewId(), titleId = View.generateViewId();
        FeedVisibility.resolveForTests(app, "48.4.2:rvm", sheetId);
        FeedVisibility.resolveForTests(app, "48.4.2:yl4", titleId);
        try {
            FrameLayout content = activity.findViewById(android.R.id.content);
            FrameLayout page = new FrameLayout(activity), sheet = new FrameLayout(activity);
            View bar = new View(activity), title = new View(activity);
            sheet.setId(sheetId);
            title.setId(titleId);
            sheet.addView(title, new FrameLayout.LayoutParams(20, 20));
            page.addView(sheet, new FrameLayout.LayoutParams(100, 200));
            page.addView(bar, new FrameLayout.LayoutParams(100, 50));
            content.addView(page, new FrameLayout.LayoutParams(200, 200));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(FeedVisibility.isCommentSheetVisible(activity));

            sheet.setTranslationX(200);
            assertFalse(FeedVisibility.isCommentSheetVisible(activity));
            SeeThroughBottomBar.letPillRise(bar, true);
            assertFalse(page.getClipChildren());
            assertFalse("parked comments count as open", FeedVisibility.isCommentSheetVisible(activity));

            sheet.setTranslationX(0);
            assertTrue(FeedVisibility.isCommentSheetVisible(activity));
            SeeThroughBottomBar.letPillRise(bar, false);
            assertTrue(page.getClipChildren());
        } finally {
            FeedVisibility.resolveForTests(app, "48.4.2:rvm", 0);
            FeedVisibility.resolveForTests(app, "48.4.2:yl4", 0);
        }
    }
}
