package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.BuildNames;
import app.morphe.extension.shared.ResourceIdCache;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.main.MainActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #652: with Hide the caption on, the caption's frame kept the height TikTok gave it for the
 * caption and the margin that keeps the caption off the progress bar, so a gap stood between the
 * creator's row and the progress bar. The cell is laid out the way CaptionLineTest has 47.9.3's:
 * the info column holds the creator's row, then the caption's frame, and deep in that frame the
 * caption block (a hidden title and {@code desc}) and a spacer.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class HiddenCaptionFrameTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int CELL = 0x7f0a7900;
    private static final int CAPTION = 0x7f0a7901;
    private static final int ROW = 60;
    private static final int CAPTION_HEIGHT = 106;
    private static final int GAP = 20;

    /** One video's info column, with the frame TikTok sizes for the caption. */
    private static final class Column {
        final LinearLayout column;
        final FrameLayout frame;
        final FrameLayout sized;
        final TextView caption;

        Column(Activity activity) {
            column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            TextView row = new TextView(activity);
            row.setText("aittaac");
            column.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ROW));

            frame = new FrameLayout(activity);
            LinearLayout frameColumn = new LinearLayout(activity);
            frameColumn.setOrientation(LinearLayout.VERTICAL);
            frame.addView(frameColumn);
            sized = new FrameLayout(activity);
            frameColumn.addView(sized, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, CAPTION_HEIGHT));
            LinearLayout captionColumn = new LinearLayout(activity);
            captionColumn.setOrientation(LinearLayout.VERTICAL);
            sized.addView(captionColumn);
            LinearLayout block = new LinearLayout(activity);
            block.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(activity);
            title.setVisibility(View.GONE);
            caption = new TextView(activity);
            caption.setId(CAPTION);
            caption.setText("sunday in baku #travel");
            block.addView(title);
            block.addView(caption, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, CAPTION_HEIGHT));
            captionColumn.addView(block);
            captionColumn.addView(new View(activity));
            LinearLayout.LayoutParams frameAt = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            frameAt.bottomMargin = GAP;
            column.addView(frame, frameAt);
        }

        int height() {
            column.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            return column.getMeasuredHeight();
        }
    }

    @Before public void setUp() {
        PausedProcess.set(false);
        Settings.HIDE_FEED_CAPTION.save(false);
        Settings.CAPTION_ABOVE_COMMENTS.save(false);
        Utils.setContext(RuntimeEnvironment.getApplication());
        BuildNames.setRunningBuildForTests("48.1.3");
        VideoOverlayHider.resolveForTests("view_rootview", CELL);
        VideoOverlayHider.resolveForTests("desc", CAPTION);
    }

    @After public void reset() throws ReflectiveOperationException {
        PausedProcess.set(false);
        Settings.HIDE_FEED_CAPTION.save(false);
        BuildNames.setRunningBuildForTests(null);
        var ids = VideoOverlayHider.class.getDeclaredField("RESOURCE_IDS");
        ids.setAccessible(true);
        ((ResourceIdCache) ids.get(null)).clear();
    }

    @Test public void aHiddenCaptionLeavesNoGapUnderTheCreatorsRow() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            Activity activity = controller.get();
            Column cell = new Column(activity);
            activity.setContentView(cell(activity, cell.column));
            assertEquals(ROW + CAPTION_HEIGHT + GAP, cell.height());

            Settings.HIDE_FEED_CAPTION.save(true);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, cell.caption.getVisibility());
            assertEquals("the row sits as it does on a post with no caption", ROW, cell.height());

            // TikTok shows the frame again as it binds the next video into the cell.
            cell.frame.setVisibility(View.VISIBLE);
            VideoOverlayHider.applyTo(activity);
            assertEquals(ROW, cell.height());

            Settings.HIDE_FEED_CAPTION.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.VISIBLE, cell.caption.getVisibility());
            assertEquals(View.VISIBLE, cell.frame.getVisibility());
            assertEquals(ROW + CAPTION_HEIGHT + GAP, cell.height());
        }
    }

    @Test public void somethingElseShowingInTheFrameKeepsIt() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            Activity activity = controller.get();
            Column cell = new Column(activity);
            TextView translate = new TextView(activity);
            translate.setText("See translation");
            cell.sized.addView(translate);
            activity.setContentView(cell(activity, cell.column));

            Settings.HIDE_FEED_CAPTION.save(true);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, cell.caption.getVisibility());
            assertEquals(View.VISIBLE, cell.frame.getVisibility());

            translate.setVisibility(View.GONE);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, cell.frame.getVisibility());

            // TikTok shows its button again for the next video: the frame comes back to hold it.
            translate.setVisibility(View.VISIBLE);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.VISIBLE, cell.frame.getVisibility());
            assertEquals(View.GONE, cell.caption.getVisibility());

            Settings.HIDE_FEED_CAPTION.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.VISIBLE, cell.frame.getVisibility());
        }
    }

    @Test public void aFrameTikTokHidItselfStaysHiddenAndPauseGivesTheCaptionBack() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            Activity activity = controller.get();
            Column cell = new Column(activity);
            cell.frame.setVisibility(View.GONE);
            activity.setContentView(cell(activity, cell.column));

            Settings.HIDE_FEED_CAPTION.save(true);
            VideoOverlayHider.applyTo(activity);
            Settings.HIDE_FEED_CAPTION.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals("a post with no caption keeps its frame hidden", View.GONE, cell.frame.getVisibility());

            cell.frame.setVisibility(View.VISIBLE);
            Settings.HIDE_FEED_CAPTION.save(true);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, cell.frame.getVisibility());
            PausedProcess.set(true);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.VISIBLE, cell.caption.getVisibility());
            assertEquals(View.VISIBLE, cell.frame.getVisibility());
            assertEquals(ROW + CAPTION_HEIGHT + GAP, cell.height());
        }
    }

    private static FrameLayout cell(Activity activity, View child) {
        FrameLayout cell = new FrameLayout(activity);
        cell.setId(CELL);
        cell.addView(child);
        return cell;
    }
}
