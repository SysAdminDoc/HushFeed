/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ImageSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;
import com.ss.android.ugc.aweme.feed.model.PhotoModeImageInfo;
import com.ss.android.ugc.aweme.feed.model.PhotoModeTextInfo;

import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.publishdate.AlwaysShowPublishDatePatch;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/**
 * #449: Hide view counts on profile grids. The count goes from each cell's text, the play icon
 * TikTok puts in front of it goes from the view, and the date, length and rate that are on move
 * up to the first line.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class GridViewCountTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** 2025-10-07 15:04:05 UTC. */
    private static final long POSTED = 1_759_849_445L;
    private static final int BAR_HEIGHT = 150;

    public static final class Stats extends AwemeStatistics {
        @Override public long getPlayCount() { return 1000; }
        @Override public long getDiggCount() { return 40; }
        @Override public long getCommentCount() { return 2; }
        @Override public long getShareCount() { return 0; }
        @Override public long getCollectCount() { return 0; }
    }

    public static final class Clip {
        public Object getDuration() { return 42_000; }
    }

    /** A grid cell's video: 1,000 views, 42 likes and comments, 42 seconds long. */
    public static final class Cell extends Aweme {
        public Object getVideo() { return new Clip(); }
        @Override public AwemeStatistics getStatistics() { return new Stats(); }
        @Override public List getImageInfos() { return null; }
        @Override public PhotoModeImageInfo getPhotoModeImageInfo() { return null; }
        @Override public PhotoModeTextInfo getPhotoModeTextInfo() { return null; }
        @Override public long getCreateTime() { return POSTED; }
        @Override public String getAid() { return "1"; }
    }

    private Locale locale;
    private TimeZone zone;
    private boolean publishDateEnabled;
    private boolean engagementEnabled;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        locale = Locale.getDefault();
        zone = TimeZone.getDefault();
        publishDateEnabled = SettingsStatus.alwaysShowPublishDateEnabled;
        engagementEnabled = SettingsStatus.engagementRateEnabled;
        Locale.setDefault(Locale.US);
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SettingsStatus.alwaysShowPublishDateEnabled = true;
        SettingsStatus.engagementRateEnabled = true;
    }

    @After public void tearDown() {
        setPaused(false);
        Locale.setDefault(locale);
        TimeZone.setDefault(zone);
        SettingsStatus.alwaysShowPublishDateEnabled = publishDateEnabled;
        SettingsStatus.engagementRateEnabled = engagementEnabled;
        Settings.HIDE_GRID_VIEW_COUNT.resetToDefault();
        Settings.VIDEO_LENGTH_ON_GRID.resetToDefault();
        Settings.PUBLISH_DATE_ON_GRID.resetToDefault();
        Settings.PUBLISH_DATE_GRID_SPOT.resetToDefault();
        Settings.SHOW_ENGAGEMENT_RATE.resetToDefault();
    }

    private static void setPaused(boolean value) {
        ReflectionHelpers.callStaticMethod(Setting.class, "setPausedForProcess",
                ClassParameter.from(boolean.class, value));
    }

    @Test public void theSwitchStartsOffAndTheCountStays() {
        assertFalse(Settings.HIDE_GRID_VIEW_COUNT.defaultValue);
        assertEquals("1K", ProfileGridCount.text("1K", new Cell()));
    }

    @Test public void theCountGoesAndACellWithNothingElseIsBlank() {
        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        assertEquals("", ProfileGridCount.text("1K", new Cell()));
        assertNull("TikTok's own null still passes through", ProfileGridCount.text(null, new Cell()));
    }

    @Test public void theDateAndLengthMoveUpToTheFirstLine() {
        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        Settings.VIDEO_LENGTH_ON_GRID.save(true);
        assertEquals("0:42", ProfileGridCount.text("1K", new Cell()));
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        String date = AlwaysShowPublishDatePatch.gridDate(new Cell());
        assertNotNull(date);
        assertEquals(date + " · 0:42", ProfileGridCount.text("1K", new Cell()));
    }

    @Test public void theRateStaysOnItsOwnAboveTheDate() {
        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        Settings.SHOW_ENGAGEMENT_RATE.save(true);
        assertEquals("4.2%", ProfileGridCount.text("1K", new Cell()));
        Settings.VIDEO_LENGTH_ON_GRID.save(true);
        assertEquals("4.2%\n0:42", ProfileGridCount.text("1K", new Cell()));
        Settings.HIDE_GRID_VIEW_COUNT.save(false);
        assertEquals("1K · 4.2%\n0:42", ProfileGridCount.text("1K", new Cell()));
    }

    @Test public void thePlayIconGoesOnlyWhileTheCountIsHidden() {
        TextView view = new TextView(RuntimeEnvironment.getApplication());
        Drawable icon = new ColorDrawable();
        view.setCompoundDrawablesRelative(icon, null, null, null);
        ProfileGridCount.show(view, "1K");
        assertEquals("1K", view.getText().toString());
        assertEquals("the icon went with the count shown", icon, view.getCompoundDrawablesRelative()[0]);

        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        // TikTok puts the icon back on every bind, right before this call.
        view.setCompoundDrawablesRelative(icon, null, null, null);
        ProfileGridCount.show(view, "");
        assertEquals("", view.getText().toString());
        assertArrayEquals(new Drawable[4], view.getCompoundDrawablesRelative());
    }

    /**
     * #519: with a date or length on a line under the count, Android centered the play icon on
     * the whole label, between the two lines. It stays on the count's line now.
     */
    @Test public void thePlayIconStaysOnTheCountsLineAboveADate() {
        TextView view = countInBar();
        Drawable icon = new ColorDrawable(0xFFFFFFFF);
        icon.setBounds(0, 0, 24, 24);
        view.setCompoundDrawablePadding(6);
        view.setCompoundDrawablesRelative(icon, null, null, null);
        ProfileGridCount.show(view, "1K\nOct 7, 2025");
        assertNull("no longer centered on the whole label", view.getCompoundDrawablesRelative()[0]);
        CharSequence shown = view.getText();
        assertEquals(" 1K\nOct 7, 2025", shown.toString());
        ImageSpan[] spans = ((Spanned) shown).getSpans(0, shown.length(), ImageSpan.class);
        assertEquals(1, spans.length);
        assertEquals("on the first line, before the count", 0, ((Spanned) shown).getSpanStart(spans[0]));
        assertEquals("TikTok's size plus its gap", new Rect(0, 0, 30, 24), spans[0].getDrawable().getBounds());

        // The next bind has one line: TikTok puts the icon back, and there it stays.
        view.setCompoundDrawablesRelative(icon, null, null, null);
        ProfileGridCount.show(view, "1K");
        assertEquals(icon, view.getCompoundDrawablesRelative()[0]);
        assertEquals("1K", view.getText().toString());
    }

    /** Issue #546: above the count, the date takes the length along, and after it the length stays under. */
    @Test public void theDateCanSitBesideOrAboveTheCountWithTheLength() {
        Settings.SHOW_ENGAGEMENT_RATE.save(true);
        Settings.VIDEO_LENGTH_ON_GRID.save(true);
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        String date = AlwaysShowPublishDatePatch.gridDate(new Cell());
        assertNotNull(date);
        assertEquals("1K · 4.2%\n" + date + " · 0:42", ProfileGridCount.text("1K", new Cell()));
        Settings.PUBLISH_DATE_GRID_SPOT.save("beside");
        assertEquals("1K · 4.2% · " + date + "\n0:42", ProfileGridCount.text("1K", new Cell()));
        Settings.PUBLISH_DATE_GRID_SPOT.save("above");
        assertEquals(date + " · 0:42\n1K · 4.2%", ProfileGridCount.text("1K", new Cell()));

        // With nothing on the count's line, the date and length lead as before.
        Settings.SHOW_ENGAGEMENT_RATE.save(false);
        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        assertEquals(date + " · 0:42", ProfileGridCount.text("1K", new Cell()));
        // The spot follows the grid date only: with it off, the length stays under the count.
        Settings.HIDE_GRID_VIEW_COUNT.save(false);
        Settings.PUBLISH_DATE_ON_GRID.save(false);
        assertEquals("1K\n0:42", ProfileGridCount.text("1K", new Cell()));
    }

    /** Issue #546: with the date above the count, the play icon goes on the count's line, the last one. */
    @Test public void thePlayIconFollowsTheCountUnderADateAbove() {
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        Settings.PUBLISH_DATE_GRID_SPOT.save("above");
        TextView view = countInBar();
        Drawable icon = new ColorDrawable(0xFFFFFFFF);
        icon.setBounds(0, 0, 24, 24);
        view.setCompoundDrawablePadding(6);
        view.setCompoundDrawablesRelative(icon, null, null, null);
        ProfileGridCount.show(view, "Oct 7, 2025\n1K");
        assertNull(view.getCompoundDrawablesRelative()[0]);
        CharSequence shown = view.getText();
        assertEquals("Oct 7, 2025\n 1K", shown.toString());
        ImageSpan[] spans = ((Spanned) shown).getSpans(0, shown.length(), ImageSpan.class);
        assertEquals(1, spans.length);
        assertEquals("before the count", "Oct 7, 2025\n".length(), ((Spanned) shown).getSpanStart(spans[0]));
    }

    /** The count's view inside TikTok's cell: a weighted child of a bar with a fixed height. */
    private static TextView countInBar() {
        Context context = RuntimeEnvironment.getApplication();
        TextView view = new TextView(context);
        LinearLayout bar = new LinearLayout(context);
        bar.addView(view, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        new FrameLayout(context).addView(bar,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, BAR_HEIGHT));
        return view;
    }

    private static View barOf(TextView view) {
        return (View) view.getParent();
    }

    @Test public void aSecondLineLetsTheBarGrowAndKeepsItsHeightAsTheFloor() {
        TextView view = countInBar();
        ProfileGridCount.show(view, "1K\nOct 7, 2025 · 0:42");
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, barOf(view).getLayoutParams().height);
        assertEquals(BAR_HEIGHT, barOf(view).getMinimumHeight());

        // A recycled cell comes back already grown, and its floor has to survive that.
        ProfileGridCount.show(view, "1K\n0:42");
        assertEquals(BAR_HEIGHT, barOf(view).getMinimumHeight());
    }

    @Test public void aLabelWithoutTheCountCanWrapSoItsBarGrowsToo() {
        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        TextView view = countInBar();
        ProfileGridCount.show(view, "Oct 7, 2025 · 0:42");
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, barOf(view).getLayoutParams().height);
    }

    @Test public void aPlainCountLeavesTikToksBarAlone() {
        TextView view = countInBar();
        ProfileGridCount.show(view, "1K");
        assertEquals(BAR_HEIGHT, barOf(view).getLayoutParams().height);
        assertEquals(0, barOf(view).getMinimumHeight());
    }

    /**
     * #588: TikTok Lite's grid cell has its play icon as a view of its own, right before the
     * count, which Lite shows again on every bind. A hidden count takes it away; otherwise the
     * cell is left as Lite drew it, a date's line included.
     */
    @Test public void tikTokLiteLosesItsOwnPlayIconOnlyWhileTheCountIsHidden() {
        FrameLayout cell = new FrameLayout(RuntimeEnvironment.getApplication());
        View cover = new View(RuntimeEnvironment.getApplication());
        ImageView icon = new ImageView(RuntimeEnvironment.getApplication());
        TextView view = new TextView(RuntimeEnvironment.getApplication());
        cell.addView(cover);
        cell.addView(icon);
        cell.addView(view);

        ProfileGridCount.showOnLite(view, "1K\nOct 7, 2025");
        assertEquals("1K\nOct 7, 2025", view.getText().toString());
        assertEquals(View.VISIBLE, icon.getVisibility());
        assertEquals(View.VISIBLE, cover.getVisibility());

        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        ProfileGridCount.showOnLite(view, "Oct 7, 2025");
        assertEquals("Oct 7, 2025", view.getText().toString());
        assertEquals(View.GONE, icon.getVisibility());
        assertEquals("only the icon goes", View.VISIBLE, cover.getVisibility());

        // Lite's next bind shows the icon again before the count is set.
        Settings.HIDE_GRID_VIEW_COUNT.save(false);
        icon.setVisibility(View.VISIBLE);
        ProfileGridCount.showOnLite(view, "1K");
        assertEquals("1K", view.getText().toString());
        assertEquals(View.VISIBLE, icon.getVisibility());

        // A count without a cell around it, or the first view in it, is just set.
        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        TextView alone = new TextView(RuntimeEnvironment.getApplication());
        ProfileGridCount.showOnLite(alone, "");
        assertEquals("", alone.getText().toString());
        FrameLayout first = new FrameLayout(RuntimeEnvironment.getApplication());
        TextView lead = new TextView(RuntimeEnvironment.getApplication());
        first.addView(lead);
        first.addView(new ImageView(RuntimeEnvironment.getApplication()));
        ProfileGridCount.showOnLite(lead, "");
        assertEquals(View.VISIBLE, first.getChildAt(1).getVisibility());
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * #588: a grid switch changed in settings reached a profile left open under them only at its
     * next bind, which it never got, so the cells looked unchanged until a restart. The cells on
     * screen are redrawn as the switch changes, TikTok's play icon handed back as its bind set it.
     */
    @Test public void aGridSwitchRedrawsTikToksCellsOnScreen() {
        Cell item = new Cell();
        TextView view = countInBar();
        Drawable icon = new ColorDrawable(0xFFFFFFFF);
        icon.setBounds(0, 0, 24, 24);
        view.setCompoundDrawablesRelative(icon, null, null, null);
        ProfileGridCount.show(view, ProfileGridCount.text("1K", item));
        assertEquals("1K", view.getText().toString());

        Settings.PUBLISH_DATE_ON_GRID.save(true);
        String date = AlwaysShowPublishDatePatch.gridDate(item);
        assertNotNull(date);
        idle();
        assertEquals("the icon moves into the count's line", " 1K\n" + date, view.getText().toString());
        assertNull(view.getCompoundDrawablesRelative()[0]);

        Settings.PUBLISH_DATE_ON_GRID.save(false);
        idle();
        assertEquals("1K", view.getText().toString());
        assertEquals("TikTok's icon is back where its bind put it", icon, view.getCompoundDrawablesRelative()[0]);

        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        idle();
        assertEquals("", view.getText().toString());
        assertArrayEquals(new Drawable[4], view.getCompoundDrawablesRelative());
        Settings.HIDE_GRID_VIEW_COUNT.save(false);
        idle();
        assertEquals("1K", view.getText().toString());
        assertEquals(icon, view.getCompoundDrawablesRelative()[0]);

        // A view TikTok has set another count on since is left to its next bind.
        view.setText("2K");
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        idle();
        assertEquals("2K", view.getText().toString());

        // A label TikTok set without asking here first isn't redrawn either.
        TextView unasked = countInBar();
        ProfileGridCount.show(unasked, "3K");
        Settings.PUBLISH_DATE_ON_GRID.save(false);
        idle();
        assertEquals("3K", unasked.getText().toString());

        assertTrue(ProfileGridCount.shapesLabel(Settings.PUBLISH_DATE_GRID_SPOT.key));
        assertTrue(ProfileGridCount.shapesLabel(Settings.VIDEO_LENGTH_ON_GRID.key));
        assertFalse("the corners and gaps change no label", ProfileGridCount.shapesLabel(Settings.GRID_GAP.key));
    }

    /** #588: TikTok Lite's Show dates on profile grids turned off took a restart to show. */
    @Test public void aGridSwitchRedrawsTikTokLiteCellsAndGivesTheIconBack() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout cell = new FrameLayout(context);
        ImageView icon = new ImageView(context);
        TextView view = new TextView(context);
        cell.addView(new View(context));
        cell.addView(icon);
        cell.addView(view);
        Cell item = new Cell();
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        String date = AlwaysShowPublishDatePatch.gridDate(item);
        assertNotNull(date);
        ProfileGridCount.showOnLite(view, ProfileGridCount.text("1K", item));
        assertEquals("1K\n" + date, view.getText().toString());

        Settings.PUBLISH_DATE_ON_GRID.save(false);
        idle();
        assertEquals("the date goes without a restart", "1K", view.getText().toString());

        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        idle();
        assertEquals("", view.getText().toString());
        assertEquals(View.GONE, icon.getVisibility());
        Settings.HIDE_GRID_VIEW_COUNT.save(false);
        idle();
        assertEquals("1K", view.getText().toString());
        assertEquals("the icon comes back with the count", View.VISIBLE, icon.getVisibility());

        // A cell Lite hid since (a story or a private video) stays as Lite left it.
        view.setVisibility(View.GONE);
        icon.setVisibility(View.GONE);
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        idle();
        assertEquals("1K", view.getText().toString());
        assertEquals(View.GONE, icon.getVisibility());
    }

    @Test public void pauseAndAMissingPatchKeepTheCount() {
        Settings.HIDE_GRID_VIEW_COUNT.save(true);
        setPaused(true);
        assertEquals("1K", ProfileGridCount.text("1K", new Cell()));
        setPaused(false);
        SettingsStatus.alwaysShowPublishDateEnabled = false;
        assertEquals("1K", ProfileGridCount.text("1K", new Cell()));
        TextView view = new TextView(RuntimeEnvironment.getApplication());
        Drawable icon = new ColorDrawable();
        view.setCompoundDrawablesRelative(icon, null, null, null);
        ProfileGridCount.show(view, "1K");
        assertEquals(icon, view.getCompoundDrawablesRelative()[0]);
    }

    /**
     * #647: with the date after the count, a cell too narrow for the line shrinks the date alone
     * once it's laid out, so it fits; the count and the dot keep their size. A wide cell, and a
     * label with no date after the count, are left as they are.
     */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void aDateAfterTheCountShrinksToFitANarrowCell() {
        Settings.SHOW_ENGAGEMENT_RATE.save(true);
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        Settings.PUBLISH_DATE_GRID_SPOT.save("beside");
        Cell item = new Cell();
        String date = AlwaysShowPublishDatePatch.gridDate(item);
        TextView view = countInBar();
        view.setSingleLine(true);
        ProfileGridCount.show(view, ProfileGridCount.text("1K", item));
        String dot = " " + (char) 0x00B7 + " ";
        String label = "1K" + dot + "4.2%" + dot + date;
        assertEquals(label, view.getText().toString());
        float line = Layout.getDesiredWidth(label, view.getPaint());
        float own = Layout.getDesiredWidth(date, view.getPaint());
        int width = Math.round(line - own * 0.25f);

        View root = (View) barOf(view).getParent();
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(BAR_HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, BAR_HEIGHT);
        CharSequence shown = view.getText();
        assertEquals("the words stay", label, shown.toString());
        ProfileGridCount.DateSize[] sizes = ((Spanned) shown).getSpans(0, shown.length(), ProfileGridCount.DateSize.class);
        assertEquals(1, sizes.length);
        assertEquals("only the date", label.length() - date.length(), ((Spanned) shown).getSpanStart(sizes[0]));
        assertEquals(label.length(), ((Spanned) shown).getSpanEnd(sizes[0]));
        assertTrue("it shrank " + sizes[0].getSizeChange(),
                sizes[0].getSizeChange() < 0.8f && sizes[0].getSizeChange() >= ProfileGridCount.SMALLEST_DATE);
        assertTrue("it fits", Layout.getDesiredWidth(shown, 0, shown.length(), view.getPaint()) <= width + 1);

        // A second layout at the same width changes nothing.
        root.requestLayout();
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(BAR_HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, BAR_HEIGHT);
        assertTrue(shown == view.getText());

        // Wide enough, the date is back at full size.
        int wide = Math.round(line) + 40;
        root.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(BAR_HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, wide, BAR_HEIGHT);
        shown = view.getText();
        assertEquals(0, shown instanceof Spanned
                ? ((Spanned) shown).getSpans(0, shown.length(), ProfileGridCount.DateSize.class).length : 0);

        // Under the count, nothing shrinks, however narrow the cell.
        Settings.PUBLISH_DATE_GRID_SPOT.save("under");
        ProfileGridCount.show(view, ProfileGridCount.text("1K", item));
        root.measure(View.MeasureSpec.makeMeasureSpec(width / 2, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(BAR_HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width / 2, BAR_HEIGHT);
        shown = view.getText();
        assertEquals(0, shown instanceof Spanned
                ? ((Spanned) shown).getSpans(0, shown.length(), ProfileGridCount.DateSize.class).length : 0);
    }

    /**
     * #647 on the S22 (TikTok 48.2.3, a profile's older videos): the date was sized to fill the
     * cell to the last pixel, and glyphs don't narrow in exact step with the text size, so two
     * cells in three came out a hair too wide and TikTok's label, which can wrap, put the year on a
     * second line. A line only a pixel or two too wide wasn't shrunk at all, since a change under a
     * hundredth of the date's size was skipped, which left a cell made a pixel narrower with the
     * date sized for the wider one. At every width the shrink covers, up to the last pixel under
     * the full line and back down again, at phone sizes, bold or not and with hinted glyph widths
     * too, the count and the shrunk date stay on one line.
     */
    @Config(sdk = 35, qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void aShrunkDateKeepsItsYearOnTheCountsLine() {
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        Settings.PUBLISH_DATE_GRID_SPOT.save("beside");
        Cell item = new Cell();
        String date = AlwaysShowPublishDatePatch.gridDate(item);
        assertTrue("the date has a space to wrap at: " + date, date.indexOf(' ') > 0);
        StringBuilder wrapped = new StringBuilder();
        int tried = 0;
        for (float sp : new float[] {12f, 13f, 15f}) {
            for (boolean bold : new boolean[] {false, true}) {
                for (boolean hinted : new boolean[] {false, true}) {
                    String setup = sp + "sp" + (bold ? " bold" : "") + (hinted ? " hinted" : "");
                    TextView view = countInBar();
                    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
                    if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
                    if (hinted) {
                        TextPaint paint = view.getPaint();
                        paint.setSubpixelText(false);
                        paint.setLinearText(false);
                        paint.setHinting(Paint.HINTING_ON);
                    }
                    ProfileGridCount.show(view, ProfileGridCount.text("2.5M", item));
                    String label = view.getText().toString();
                    int dateAt = label.lastIndexOf(date);
                    assertTrue(setup + ": " + label, dateAt > 0);
                    float line = Layout.getDesiredWidth(label, view.getPaint());
                    // From the narrowest width the floor still fits, measured with the date at the floor.
                    SpannableStringBuilder floor = new SpannableStringBuilder(label);
                    floor.setSpan(new RelativeSizeSpan(ProfileGridCount.SMALLEST_DATE), dateAt,
                            dateAt + date.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    // The date also keeps its gap before the cell's end (#829).
                    int gap = Math.round(ProfileGridCount.END_GAP_DP
                            * view.getResources().getDisplayMetrics().density);
                    int narrowest = (int) Math.ceil(Layout.getDesiredWidth(floor, view.getPaint())) + 1 + gap;
                    View root = (View) barOf(view).getParent();
                    int widest = (int) Math.ceil(line) - 1;
                    // Wider a pixel at a time, then narrower: a date fitted to the pixel before has
                    // to shrink again, however little.
                    for (int step = 0; step <= 2 * (widest - narrowest) + 1; step++) {
                        boolean narrowing = step > widest - narrowest;
                        int width = narrowing ? widest - (step - (widest - narrowest) - 1) : narrowest + step;
                        for (int pass = 0; pass < 2; pass++) {
                            root.requestLayout();
                            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                                    View.MeasureSpec.makeMeasureSpec(BAR_HEIGHT, View.MeasureSpec.EXACTLY));
                            root.layout(0, 0, width, BAR_HEIGHT);
                        }
                        tried++;
                        assertEquals(setup + ": the words stay", label, view.getText().toString());
                        if (view.getLayout().getLineCount() > 1) {
                            wrapped.append(" [").append(setup).append(" at ").append(width)
                                    .append(narrowing ? " narrowing" : "").append(']');
                        }
                    }
                }
            }
        }
        assertTrue("tried " + tried, tried > 100);
        assertEquals("widths where the year went to a second line:", "", wrapped.toString());
    }

    /**
     * #829: with a date under the count, the play icon moves onto the count's line. As an
     * ImageSpan it sat on the line's box, which a tall icon only grows upward, so it hung low
     * beside the digits. It's level with the middle of the count now.
     */
    @Config(sdk = 35, qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void thePlayIconSitsLevelWithTheCountOverADate() {
        TextView view = countInBar();
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        view.setTextColor(Color.TRANSPARENT);
        Drawable icon = new ColorDrawable(Color.RED);
        icon.setBounds(0, 0, 48, 48);
        view.setCompoundDrawablePadding(9);
        view.setCompoundDrawablesRelative(icon, null, null, null);
        ProfileGridCount.show(view, "1.2K\nOct 7, 2025");
        View root = (View) barOf(view).getParent();
        root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 600, 400);
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        int first = -1;
        int last = -1;
        for (int y = 0; y < bitmap.getHeight(); y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) {
                int pixel = bitmap.getPixel(x, y);
                if (Color.alpha(pixel) > 200 && Color.red(pixel) > 200 && Color.green(pixel) < 60) {
                    if (first < 0) first = y;
                    last = y;
                    break;
                }
            }
        }
        assertTrue("the icon was drawn", first >= 0);
        Layout layout = view.getLayout();
        Paint.FontMetricsInt metrics = view.getPaint().getFontMetricsInt();
        float textMiddle = view.getTotalPaddingTop() + layout.getLineBaseline(0)
                + (metrics.ascent + metrics.descent) / 2f;
        float iconMiddle = (first + last + 1) / 2f;
        assertEquals("the icon's middle against the count's", textMiddle, iconMiddle, 1.5f);
        assertTrue("the icon stays out of the date's line",
                last < view.getTotalPaddingTop() + layout.getLineTop(1));
    }

    /**
     * #829: a cell too narrow for the date after the count even at its smallest wrapped the line
     * at the edge. The date goes to the line under the count instead, before the length, and the
     * play icon goes with the count.
     */
    @Config(sdk = 35, qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void aDateThatCantFitAfterTheCountGoesUnderItInsteadOfWrapping() {
        Settings.PUBLISH_DATE_ON_GRID.save(true);
        Settings.PUBLISH_DATE_GRID_SPOT.save("beside");
        Cell item = new Cell();
        String date = AlwaysShowPublishDatePatch.gridDate(item);
        String dot = " " + (char) 0x00B7 + " ";
        for (boolean length : new boolean[] {false, true}) {
            Settings.VIDEO_LENGTH_ON_GRID.save(length);
            TextView view = countInBar();
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            Drawable icon = new ColorDrawable(0xFFFFFFFF);
            icon.setBounds(0, 0, 36, 36);
            view.setCompoundDrawablePadding(12);
            view.setCompoundDrawablesRelative(icon, null, null, null);
            ProfileGridCount.show(view, ProfileGridCount.text("2.5M", item));
            assertTrue(view.getText().toString(), view.getText().toString().startsWith("2.5M" + dot + date)
                    || view.getText().toString().startsWith(" 2.5M" + dot + date));
            TextPaint paint = view.getPaint();
            SpannableStringBuilder floor = new SpannableStringBuilder("2.5M" + dot + date);
            floor.setSpan(new RelativeSizeSpan(ProfileGridCount.SMALLEST_DATE), floor.length() - date.length(),
                    floor.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            // A few pixels short of the count with the smallest date, beside the 36 px icon and its
            // 12 px padding, less the end gap.
            int gap = Math.round(ProfileGridCount.END_GAP_DP
                    * view.getResources().getDisplayMetrics().density);
            int width = (int) Math.floor(Layout.getDesiredWidth(floor, paint)) + 36 + 12 + gap - 4;
            View root = (View) barOf(view).getParent();
            // A tree no window holds never resolves its layout direction, and TextView then leaves
            // a start icon out of its padding. TikTok's cell is in a window, so it counts.
            root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            for (int pass = 0; pass < 2; pass++) {
                root.requestLayout();
                root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, width, 400);
            }
            String wanted = " 2.5M\n" + date + (length ? dot + "0:42" : "");
            assertEquals("the date has the line under the count", wanted, view.getText().toString());
            assertNull("the icon went onto the count's line", view.getCompoundDrawablesRelative()[0]);
            assertEquals("no line wrapped", 2, view.getLayout().getLineCount());
        }
    }
}
