package app.morphe.extension.tiktok.share;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.feed.SeeThroughStatusBar;
import app.morphe.extension.tiktok.settings.Settings;

/** The heights TikTok's sheet gets for Open at full height and Actions in view (#732). */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 30)
public class ShareSheetHeightTest {
    private static final int WIDTH = 1080, HEIGHT = 2316, ROW = 140;

    /** The accessors TikTok's sheet view has under these names, with a sheet's own bookkeeping. */
    public static final class Sheet extends LinearLayout {
        int variant = 2, start, tallest, asked;

        Sheet(Context context) {
            super(context);
            setOrientation(VERTICAL);
        }

        public int getVariant() { return variant; }
        public int getDynamicPeekHeightPx() { return start; }
        public void setDynamicPeekHeightPx(int px) { start = px; }
        public int getDynamicMaxHeightPx() { return tallest; }
        public void setDynamicMaxHeightPx(int px) { tallest = px; }
        @Override public void requestLayout() { asked++; super.requestLayout(); }
    }

    public static final class Post {
        public final String itemType = "aweme";
        public final Bundle extras = new Bundle();

        Post(String source) { extras.putString("panel_source", source); }
    }

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private Activity activity;
    private FrameLayout room;
    private Sheet sheet;
    private LinearLayout rows;
    private int bar;

    @Before public void open() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        room = new FrameLayout(activity);
        sheet = new Sheet(activity);
        sheet.addView(new View(activity), new LinearLayout.LayoutParams(WIDTH, 90));
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 12; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WIDTH, ROW);
            if (i == 3 || i == 9) params.topMargin = 28;
            rows.addView(new View(activity), params);
        }
        sheet.addView(rows, new LinearLayout.LayoutParams(WIDTH, ViewGroup.LayoutParams.WRAP_CONTENT));
        room.addView(sheet, new FrameLayout.LayoutParams(WIDTH, ViewGroup.LayoutParams.WRAP_CONTENT));
        // A view outside a window has no position in it.
        ((ViewGroup) activity.getWindow().getDecorView()).addView(room);
        lay(HEIGHT);
        bar = SeeThroughStatusBar.statusBarHeight(room);
        assertEquals("the platform has a status bar to keep clear of", true, bar > 0);
        sheet.asked = 0;
    }

    @After public void reset() {
        Settings.SHARE_FULL_HEIGHT.resetToDefault();
        Settings.SHARE_SHEET_HEIGHT.resetToDefault();
        Settings.LONG_PRESS_FULL_HEIGHT.resetToDefault();
        Settings.LONG_PRESS_VISIBLE_ACTIONS.resetToDefault();
    }

    private void lay(int height) {
        room.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        room.layout(0, 0, WIDTH, height);
    }

    @Test public void fullHeightEndsBelowTheStatusBar() {
        View decor = activity.getWindow().getDecorView();
        decor.layout(0, 0, WIDTH, HEIGHT);
        Settings.SHARE_FULL_HEIGHT.save(true);
        assertEquals(HEIGHT - bar, ShareSheetHeight.tallest(activity));
        assertEquals(HEIGHT - bar, ShareSheetHeight.start(new Post("click_share_button"), activity));
    }

    @Test public void theSheetsOwnWindowHasTheLastWord() {
        Settings.SHARE_FULL_HEIGHT.save(true);
        ShareSheetHeight.bound(new Post("click_share_button"), rows);
        sheet.start = sheet.tallest = HEIGHT;
        // Three navigation buttons leave the sheet a shorter window than the video's.
        lay(HEIGHT - 135);
        ShareSheetHeight.settle(rows);
        assertEquals(HEIGHT - 135 - bar, sheet.tallest);
        assertEquals(HEIGHT - 135 - bar, sheet.start);
        assertEquals(1, sheet.asked);
        ShareSheetHeight.settle(rows);
        assertEquals("a settled sheet asks for no more layouts", 1, sheet.asked);
    }

    @Test public void shareSheetHeightOpensSharePartWayUpAndFullHeightWins() {
        View decor = activity.getWindow().getDecorView();
        decor.layout(0, 0, WIDTH, HEIGHT);
        int room = HEIGHT - bar;
        Settings.SHARE_SHEET_HEIGHT.save("60");
        assertEquals(room * 60 / 100, ShareSheetHeight.start(new Post("click_share_button"), activity));
        assertEquals("the long-press menu keeps its own rows", 0, ShareSheetHeight.start(new Post("long_press"), activity));
        ShareSheetHeight.bound(new Post("click_share_button"), rows);
        ShareSheetHeight.settle(rows);
        assertEquals(room * 60 / 100, sheet.start);
        assertEquals("the rest is a pull away", room, sheet.tallest);

        Settings.SHARE_FULL_HEIGHT.save(true);
        assertEquals(room, ShareSheetHeight.start(new Post("click_share_button"), activity));
        Settings.SHARE_FULL_HEIGHT.save(false);
        Settings.SHARE_SHEET_HEIGHT.save("150");
        assertEquals("a height not on offer leaves TikTok's", 0, ShareSheetHeight.start(new Post("click_share_button"), activity));
    }

    @Test public void theChosenNumberOfActionsIsInView() {
        Settings.LONG_PRESS_VISIBLE_ACTIONS.save(3);
        ShareSheetHeight.bound(new Post("long_press"), rows);
        ShareSheetHeight.settle(rows);
        assertEquals(90 + 3 * ROW, sheet.start);
        assertEquals("the rest is a pull away", HEIGHT - bar, sheet.tallest);
        // Scrolled, the rows sit higher and say nothing about the height any more.
        rows.offsetTopAndBottom(-300);
        ShareSheetHeight.settle(rows);
        assertEquals(90 + 3 * ROW, sheet.start);
    }

    @Test public void hiddenActionsAndGroupGapsCount() {
        Settings.LONG_PRESS_VISIBLE_ACTIONS.save(4);
        rows.getChildAt(1).setVisibility(View.GONE);
        lay(HEIGHT);
        ShareSheetHeight.bound(new Post("long_press"), rows);
        ShareSheetHeight.settle(rows);
        assertEquals(90 + 4 * ROW + 28, sheet.start);
    }

    @Test public void aSheetWithoutRowsYetIsMeasuredOnceItHasThem() {
        Settings.LONG_PRESS_VISIBLE_ACTIONS.save(2);
        LinearLayout empty = new LinearLayout(activity);
        empty.setOrientation(LinearLayout.VERTICAL);
        sheet.removeView(rows);
        sheet.addView(empty, new LinearLayout.LayoutParams(WIDTH, ViewGroup.LayoutParams.WRAP_CONTENT));
        lay(HEIGHT);
        sheet.start = 500;
        ShareSheetHeight.bound(new Post("long_press"), empty);
        ShareSheetHeight.settle(empty);
        assertEquals(500, sheet.start);
        for (int i = 0; i < 5; i++) empty.addView(new View(activity), new LinearLayout.LayoutParams(WIDTH, ROW));
        lay(HEIGHT);
        ShareSheetHeight.settle(empty);
        assertEquals(90 + 2 * ROW, sheet.start);
    }

    @Test public void aSheetNobodyAskedAboutIsLeftAlone() {
        ShareSheetHeight.bound(new Post("long_press"), rows);
        ShareSheetHeight.settle(rows);
        Settings.LONG_PRESS_VISIBLE_ACTIONS.save(3);
        sheet.variant = 0;
        ShareSheetHeight.bound(new Post("long_press"), rows);
        ShareSheetHeight.settle(rows);
        assertEquals("another type of sheet has no such heights", 0, sheet.asked);
        assertEquals(0, sheet.start);
    }
}
