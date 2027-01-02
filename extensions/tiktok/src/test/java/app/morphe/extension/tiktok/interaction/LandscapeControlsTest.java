/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;
import com.ss.android.ugc.aweme.feed.landscape.LandscapeFeedActivity;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.VideoItemParams;
import com.ss.android.ugc.aweme.share.base.model.BaseSharePackage;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Set;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LandscapeControlsTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private static class Clip extends Aweme {
        int width = 720;
        int height = 1280;
        @Override public String getAid() { return "42"; }
        @Override public int getAwemeType() { return 0; }
        @Override public boolean isAd() { return false; }
        @Override public boolean isSoftAd() { return false; }
        @Override public boolean getIsTikTokStory() { return false; }
        @Override public long getLiveId() { return 0; }
        public Object getVideo() { return this; }
        public int getWidth() { return width; }
        public int getHeight() { return height; }
    }

    @After public void reset() {
        Settings.FULL_SCREEN_IN_HOLD_MENU.resetToDefault();
        SettingsStatus.fullScreenNextVideosEnabled = false;
        SettingsStatus.shareSheetEnabled = false;
        SettingsStatus.videoOverlaysEnabled = false;
        Settings.FULL_SCREEN_BUTTON.resetToDefault();
        Settings.FULL_SCREEN_CLEAR.resetToDefault();
        Settings.FULL_SCREEN_COLLECTIONS.resetToDefault();
        Settings.FULL_SCREEN_BLACK_MENU.resetToDefault();
        Utils.setActivity(null);
    }

    private static void enableHoldMenu() {
        SettingsStatus.fullScreenNextVideosEnabled = true;
        SettingsStatus.shareSheetEnabled = true;
        SettingsStatus.videoOverlaysEnabled = true;
        Settings.FULL_SCREEN_IN_HOLD_MENU.save(true);
    }

    @Test public void holdMenuKeepsTheNativeEntranceBoundForEveryVideoShape() {
        enableHoldMenu();
        Clip clip = new Clip();
        for (int[] size : new int[][] {{720, 1280}, {720, 720}, {1280, 720}}) {
            clip.width = size[0];
            clip.height = size[1];
            assertTrue(LandscapeControls.offer(false, clip));
        }
        assertFalse(LandscapeControls.offer(false, new Clip() {
            @Override public int getAwemeType() { return 150; }
        }));
        assertFalse(LandscapeControls.offer(false, new Clip() {
            @Override public boolean getIsTikTokStory() { return true; }
        }));
        SettingsStatus.shareSheetEnabled = false;
        assertFalse(LandscapeControls.offer(false, clip));
    }

    @Test public void aHiddenButtonOpensOnlyTheCurrentlyBoundVideoInTheSameWindow() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        Utils.setActivity(activity);
        enableHoldMenu();
        Clip clip = new Clip();
        clip.height = clip.width;
        VerticalViewPager pager = new VerticalViewPager(activity);
        FrameLayout cell = new FrameLayout(activity);
        View button = new View(activity);
        button.setVisibility(View.GONE);
        cell.addView(button);
        pager.addView(cell);
        show(activity, pager);
        int orientation = activity.getRequestedOrientation();
        int[] launched = {0};
        Cell binding = new Cell(clip);
        button.setOnClickListener(v -> {
            assertSame(clip, binding.getItem().getAweme());
            launched[0]++;
        });
        LandscapeControls.entrance(binding, button);
        assertTrue(LandscapeControls.openVideo(activity, clip));
        assertEquals(orientation, activity.getRequestedOrientation());
        assertEquals(View.GONE, button.getVisibility());
        cell.offsetTopAndBottom(cell.getHeight() * 3 / 4);
        assertFalse(LandscapeControls.openVideo(activity, clip));
        cell.offsetTopAndBottom(-cell.getTop());
        cell.setVisibility(View.GONE);
        assertFalse(LandscapeControls.openVideo(activity, clip));
        cell.setVisibility(View.VISIBLE);
        assertFalse(LandscapeControls.openVideo(activity, new Clip() {
            @Override public String getAid() { return "43"; }
        }));
        Settings.FULL_SCREEN_IN_HOLD_MENU.save(false);
        assertFalse(LandscapeControls.openVideo(activity, clip));
        Settings.FULL_SCREEN_IN_HOLD_MENU.save(true);
        cell.removeView(button);
        assertFalse(LandscapeControls.openVideo(activity, clip));
        // An outgoing cell can remain attached while being moved out of the pager.
        FrameLayout stash = new FrameLayout(activity);
        stash.addView(button);
        show(activity, stash);
        stash.offsetTopAndBottom(stash.getHeight());
        assertFalse(LandscapeControls.openVideo(activity, clip));
        assertEquals(1, launched[0]);
    }

    @Test public void theMenuNeverOffersAViewerForAnAdLiveOrMissingClip() {
        assertFalse(LandscapeControls.eligibleVideo(null));
        assertFalse(LandscapeControls.eligibleVideo(new Clip() {
            @Override public String getAid() { return ""; }
        }));
        assertFalse(LandscapeControls.eligibleVideo(new Clip() {
            @Override public boolean isSoftAd() { return true; }
        }));
        assertFalse(LandscapeControls.eligibleVideo(new Clip() {
            @Override public boolean isAd() { return true; }
        }));
        assertFalse(LandscapeControls.eligibleVideo(new Clip() {
            @Override public long getLiveId() { return 1; }
        }));
        assertFalse(LandscapeControls.eligibleVideo(new Clip() {
            @Override public Object getVideo() { return null; }
        }));
    }

    @Test public void theButtonCanStartLandscapeFromAnOrdinaryClip() {
        Clip clip = new Clip();
        assertFalse(LandscapeControls.offer(false, clip));
        assertTrue(LandscapeControls.offer(true, null));
        Settings.FULL_SCREEN_BUTTON.save(true);
        assertTrue(LandscapeControls.offer(false, clip));
        assertFalse(LandscapeControls.offer(false, new Clip() {
            @Override public int getAwemeType() { return 150; }
        }));
        assertFalse(LandscapeControls.offer(false, new Clip() {
            @Override public boolean isAd() { return true; }
        }));
        assertFalse(LandscapeControls.offer(false, new Clip() {
            @Override public long getLiveId() { return 5; }
        }));
        assertFalse(LandscapeControls.offer(false, new Clip() {
            @Override public Object getVideo() { return null; }
        }));
        assertFalse(LandscapeControls.offer(false, null));
    }

    /** TikTok's share panel layout enum (48.4.2 {@code 1H8q}); only its constant names survive. */
    private enum ShowStyle { HORIZONTAL, HORIZONTAL_WITH_FILLMODE, VERTICAL }

    /** The panel's config (48.4.2 {@code 0Qbe}): it holds the package the panel was built from. */
    private static final class Config {
        final BaseSharePackage LJIJJ = new BaseSharePackage();
    }

    /** TikTok's share action panel view ({@code 1HAt}), with its config in {@code LLJLLIL}. */
    private static final class SharePanel extends FrameLayout {
        final ShowStyle style;
        final Config LLJLLIL = new Config();
        SharePanel(android.content.Context context, ShowStyle style) {
            super(context);
            this.style = style;
        }
        public ShowStyle getShowStyle() { return style; }
    }

    /** The landscape three-dot menu: its row reads HORIZONTAL and the share click says not portrait. */
    private static SharePanel threeDotMenu(Context context) {
        SharePanel panel = new SharePanel(context, ShowStyle.HORIZONTAL);
        panel.LLJLLIL.LJIJJ.extras.putBoolean("is_portrait", false);
        return panel;
    }

    /** 48.4.2 layouts dlm, dln and dlo hold the action bar in a vertical list: a title, the bar, a divider. */
    private static LinearLayout list(SharePanel bar) {
        Context context = bar.getContext();
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.addView(new TextView(context));
        list.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        list.addView(new View(context), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return list;
    }

    /** The row goes in once TikTok's attach is done, from a post. */
    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * #732: a hold sheet already has TikTok's Clear display in its rows, and the S22's list style
     * hold sheet reads VERTICAL, so the show style can't pick the menu. Hold sheets, list or share
     * style, never get the row; the three-dot menu gets it whatever its style.
     */
    @Test public void onlyTheThreeDotMenuGetsTheClearDisplayRow() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        Settings.FULL_SCREEN_BLACK_MENU.save(true);
        for (ShowStyle style : ShowStyle.values()) {
            for (Boolean portrait : new Boolean[] {null, true}) {
                SharePanel sheet = new SharePanel(viewer, style);
                if (portrait != null) sheet.LLJLLIL.LJIJJ.extras.putBoolean("is_portrait", portrait);
                View actions = new View(viewer);
                sheet.addView(actions);
                LinearLayout list = list(sheet);
                show(viewer, list);
                LandscapeControls.menu(sheet);
                idle();
                String what = style + " hold sheet, is_portrait " + portrait;
                assertEquals(what, 3, list.getChildCount());
                assertEquals(what, 1, sheet.getChildCount());
                assertEquals(0, ((FrameLayout.LayoutParams) actions.getLayoutParams()).topMargin);
                assertEquals(Color.BLACK, ((ColorDrawable) sheet.getBackground()).getColor());
            }
            SharePanel menu = threeDotMenu(viewer);
            menu.addView(new View(viewer));
            LinearLayout list = list(menu);
            show(viewer, list);
            LandscapeControls.menu(menu);
            idle();
            assertEquals(style + " three-dot menu", 4, list.getChildCount());
            assertEquals("Clear display", ((TextView) list.getChildAt(1)).getText().toString());
            assertEquals(1, menu.getChildCount());
        }
    }

    /**
     * ConstraintLayout as 48.4.2 layout dlm uses it: the scroll view is wrap_content under the
     * title with nothing holding its bottom, so it's measured against the whole height and laid
     * out below the title.
     */
    private static final class Constraint extends ViewGroup {
        Constraint(Context context) { super(context); }

        @Override protected void onMeasure(int width, int height) {
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                ViewGroup.LayoutParams params = child.getLayoutParams();
                child.measure(getChildMeasureSpec(width, 0, params.width), getChildMeasureSpec(height, 0, params.height));
            }
            setMeasuredDimension(MeasureSpec.getSize(width), MeasureSpec.getSize(height));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int y = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.layout(0, y, child.getMeasuredWidth(), y + child.getMeasuredHeight());
                y += child.getMeasuredHeight();
            }
        }
    }

    /**
     * #732 point 1: TikTok's attach sets the action list's top margin again after the hook (48.4.2
     * 1HAt.LJFF, then 05nR.LJIIIZ to 9dp), so a row inside the bar sat on the action icons, and
     * the panel's scroll view ran a title's height past the bottom edge, cutting the Copy video ID
     * chip. The row takes its own slot in the list above the bar, and the panel scrolls to its end.
     */
    @Test public void theClearDisplayRowTakesItsOwnPlaceAndThePanelScrollsToItsEnd() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        Constraint panel = new Constraint(viewer);
        panel.addView(new TextView(viewer), new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 35));
        ScrollView scroll = new ScrollView(viewer);
        panel.addView(scroll, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout content = new LinearLayout(viewer);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        content.addView(new View(viewer), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 250));
        SharePanel bar = threeDotMenu(viewer);
        View actions = new View(viewer);
        bar.addView(actions, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 89));
        LinearLayout list = list(bar);
        content.addView(list);
        View last = new View(viewer);
        content.addView(last, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        FrameLayout window = new FrameLayout(viewer);
        window.addView(panel, new FrameLayout.LayoutParams(800, 400));
        show(viewer, window);
        LandscapeControls.menu(bar);
        ((FrameLayout.LayoutParams) actions.getLayoutParams()).topMargin = 9;
        actions.requestLayout();
        for (int i = 0; i < 3; i++) {
            idle();
            show(viewer, window);
        }
        assertEquals(1, bar.getChildCount());
        View above = list.getChildAt(list.indexOfChild(bar) - 1);
        assertTrue("the row sits in the list right above the bar", above instanceof TextView);
        assertEquals("Clear display", ((TextView) above).getText().toString());
        assertTrue(above.getHeight() > 0);
        assertTrue(above.getBottom() <= bar.getTop());
        int[] row = new int[2];
        int[] icons = new int[2];
        above.getLocationInWindow(row);
        actions.getLocationInWindow(icons);
        assertTrue("the icons start below the row", icons[1] >= row[1] + above.getHeight());
        assertTrue("the scroll view ends inside the panel", scroll.getBottom() <= panel.getHeight());
        scroll.scrollTo(0, 100_000);
        int[] end = new int[2];
        int[] edge = new int[2];
        last.getLocationInWindow(end);
        panel.getLocationInWindow(edge);
        assertTrue("the last row scrolls fully into view", end[1] + last.getHeight() <= edge[1] + panel.getHeight());
    }

    /** TikTok's sheet frame (48.4.2 0K2b): its handle (03PC) frames the 48 by 4dp pill image. */
    private static final class Sheet extends FrameLayout {
        final FrameLayout handle;
        Sheet(Context context) {
            super(context);
            handle = new FrameLayout(context);
            handle.addView(new ImageView(context));
            addView(handle);
        }
        public FrameLayout getHandleView() { return handle; }
    }

    /**
     * #732 point 3: the hold sheet's grab handle is a see-through dark pill that vanished on the
     * black paint. With Black landscape menu on it's drawn light grey; off, it stays TikTok's.
     */
    @Test public void blackMenuLightsTheHoldSheetHandleOnlyWhenOn() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        for (boolean on : new boolean[] {true, false}) {
            Settings.FULL_SCREEN_BLACK_MENU.save(on);
            Sheet sheet = new Sheet(viewer);
            FrameLayout fragment = new FrameLayout(viewer);
            fragment.setTag("SKELETON_SHARE_FRAGMENT_ROOT_VIEW");
            SharePanel bar = new SharePanel(viewer, ShowStyle.VERTICAL);
            bar.LLJLLIL.LJIJJ.extras.putBoolean("is_portrait", true);
            bar.addView(new View(viewer));
            fragment.addView(bar);
            sheet.addView(fragment);
            show(viewer, sheet);
            LandscapeControls.menu(bar);
            ImageView pill = (ImageView) sheet.handle.getChildAt(0);
            if (on) {
                assertEquals(new PorterDuffColorFilter(0xFFCCCCCC, PorterDuff.Mode.SRC), pill.getColorFilter());
                assertEquals(Color.BLACK, ((ColorDrawable) fragment.getBackground()).getColor());
            } else {
                assertNull(pill.getColorFilter());
                assertNull(fragment.getBackground());
            }
        }
    }

    /** TikTok's see-through gray (48.4.2 attribute ss) as the landscape share dialog's shape (avx). */
    private static final int GRAY = 0xB3161823;

    private static GradientDrawable gray() {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadii(new float[] {24, 24, 0, 0, 0, 0, 24, 24});
        shape.setColor(GRAY);
        return shape;
    }

    /**
     * #732 point 1: the three-dot menu is TikTok's share dialog, with no skeleton tag, so Black
     * landscape menu only reached the action row and the gray panel stayed see-through. Built like
     * 48.4.2 layout dlm: a root, the panel and the list in it each filled with the same gray shape,
     * the frames around the row. On, both gray layers go black with their corners, the white title
     * stays white and the row keeps its Clear display row. The dialog's window, which spans the
     * video, and the gray shape other sheets share are left alone. Off, or for a portrait package
     * (a hold sheet), the gray stays.
     */
    @Test public void blackMenuReachesTheWholeThreeDotPanel() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        for (boolean on : new boolean[] {true, false}) {
            for (Boolean portrait : new Boolean[] {false, null, true}) {
                Settings.FULL_SCREEN_BLACK_MENU.save(on);
                GradientDrawable shared = gray();
                Dialog dialog = new Dialog(viewer);
                android.content.Context context = dialog.getContext();
                FrameLayout root = new FrameLayout(context);
                FrameLayout panel = new FrameLayout(context);
                panel.setBackground(shared.getConstantState().newDrawable());
                TextView title = new TextView(context);
                title.setTextColor(Color.WHITE);
                LinearLayout list = new LinearLayout(context);
                list.setBackground(shared.getConstantState().newDrawable());
                LinearLayout rows = new LinearLayout(context);
                rows.setOrientation(LinearLayout.VERTICAL);
                SharePanel bar = new SharePanel(context, ShowStyle.HORIZONTAL);
                if (portrait != null) bar.LLJLLIL.LJIJJ.extras.putBoolean("is_portrait", portrait);
                bar.addView(new View(context));
                rows.addView(bar);
                list.addView(rows);
                panel.addView(title);
                panel.addView(list);
                root.addView(panel);
                dialog.setContentView(root);
                dialog.show();
                View decor = dialog.getWindow().getDecorView();
                Drawable window = decor.getBackground();
                LandscapeControls.menu(bar);
                idle();
                String what = (on ? "on" : "off") + ", is_portrait " + portrait;
                boolean threeDot = Boolean.FALSE.equals(portrait);
                int fill = on && threeDot ? Color.BLACK : GRAY;
                for (View layer : new View[] {panel, list}) {
                    GradientDrawable shape = (GradientDrawable) layer.getBackground();
                    assertEquals(what, fill, shape.getColor().getDefaultColor());
                    assertEquals(what, 24f, shape.getCornerRadii()[0], 0f);
                }
                assertEquals(what, GRAY, shared.getColor().getDefaultColor());
                assertNull(what, root.getBackground());
                assertNull(what, rows.getBackground());
                assertNull(what, decor.findViewById(android.R.id.content).getBackground());
                assertSame(what, window, decor.getBackground());
                assertEquals(what, Color.WHITE, title.getCurrentTextColor());
                assertEquals(what, threeDot ? 2 : 1, rows.getChildCount());
                assertEquals(what, 1, bar.getChildCount());
                dialog.dismiss();
            }
        }
    }

    /** #732: the row stays after leaving Clear display, so the same menu turns it back on. */
    @Test public void landscapeMenuTurnsClearDisplayOffAndBackOnWithoutDuplicatingTheRow() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        SharePanel panel = threeDotMenu(new ContextThemeWrapper(viewer, android.R.style.Theme_Material));
        FrameLayout window = new FrameLayout(viewer);
        FrameLayout sheet = new FrameLayout(viewer);
        sheet.setTag("SKELETON_SHARE_FRAGMENT_ROOT_VIEW");
        window.addView(sheet);
        View actions = new View(viewer);
        panel.addView(actions);
        LinearLayout list = list(panel);
        sheet.addView(list);
        show(viewer, window);
        assertTrue(LandscapeControls.showTitle(true));
        LandscapeControls.menu(panel);
        idle();
        assertEquals(4, list.getChildCount());
        assertEquals("Clear display", ((TextView) list.getChildAt(1)).getText().toString());
        list.removeViewAt(1);
        Settings.FULL_SCREEN_CLEAR.save(true);
        Settings.FULL_SCREEN_BLACK_MENU.save(true);
        assertFalse(LandscapeControls.showTitle(true));
        LandscapeControls.menu(panel);
        LandscapeControls.menu(panel);
        idle();
        assertEquals(Color.BLACK, ((ColorDrawable) panel.getBackground()).getColor());
        assertEquals(Color.BLACK, ((ColorDrawable) sheet.getBackground()).getColor());
        assertNull(window.getBackground());
        assertEquals(4, list.getChildCount());
        assertEquals(1, panel.getChildCount());
        assertEquals(0, ((FrameLayout.LayoutParams) actions.getLayoutParams()).topMargin);
        TextView toggle = (TextView) list.getChildAt(1);
        assertEquals("Exit clear display", toggle.getText().toString());
        assertTrue(toggle.performClick());
        assertFalse(Settings.FULL_SCREEN_CLEAR.get());
        assertEquals(4, list.getChildCount());
        assertEquals("Clear display", toggle.getText().toString());
        assertTrue(LandscapeControls.showTitle(true));
        assertTrue(toggle.performClick());
        assertTrue(Settings.FULL_SCREEN_CLEAR.get());
        assertEquals("Exit clear display", toggle.getText().toString());
        assertFalse(LandscapeControls.showTitle(true));
        assertFalse(LandscapeControls.showTitle(false));
        assertTrue(Settings.FULL_SCREEN_BLACK_MENU.get());
    }

    @Test public void theExtraButtonNeedsKnownPortraitMediaButStockAlwaysWins() {
        Settings.FULL_SCREEN_BUTTON.save(true);
        Clip video = new Clip();
        for (int[] size : new int[][] {{1280, 720}, {720, 720}, {0, 720}, {720, -1}}) {
            video.width = size[0];
            video.height = size[1];
            assertTrue(LandscapeControls.offer(true, video));
            assertFalse(LandscapeControls.offer(false, video));
        }
        assertFalse(LandscapeControls.offer(false, new Clip() {
            @Override public Object getVideo() { return new Object(); }
        }));
    }

    private static final class Cell {
        final VideoItemParams item;
        final Controls model = new Controls();
        Cell(Clip post) { item = new VideoItemParams(post); }
        public VideoItemParams getItem() { return item; }
        public Controls controls() { return model; }
    }

    /** TikTok's clean-mode enum: the obfuscator keeps only its constant names. */
    private enum Mode { NO_CLEAN, TITLE_CLEAN, FULL_CLEAN }

    private static final class Controls {
        int restores;
        int kept;
        Mode state;
        public void show() { restores++; }
        // Drops the pending hide that would take shown controls away three seconds later.
        public void Bb3(boolean drop) { if (drop) kept++; }
        // The setter and its delayed look-alike, as 48.4.2 names them.
        public void Fb3(Mode mode) { state = mode; }
        public void Eb3(Mode mode, long delay) { throw new AssertionError("not the setter"); }
    }

    @Test public void exitImmediatelyRestoresOnlyTheCurrentPostBehindTheOpenMenu() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        Settings.FULL_SCREEN_CLEAR.save(true);
        FrameLayout window = new FrameLayout(viewer);
        VerticalViewPager pager = new VerticalViewPager(viewer);
        Adapter adapter = new Adapter();
        pager.current = 0;
        pager.adapter = adapter;
        window.addView(pager);
        Cell current = new Cell(adapter.clip);
        Cell next = new Cell(new Clip() { @Override public String getAid() { return "43"; } });
        View first = new View(viewer);
        View second = new View(viewer);
        pager.addView(first);
        pager.addView(second);
        SharePanel panel = threeDotMenu(viewer);
        panel.setBackgroundColor(Color.BLACK);
        panel.addView(new View(viewer));
        LinearLayout list = list(panel);
        window.addView(list);
        show(viewer, window);
        LandscapeControls.controls(current, first, "controls", "show");
        LandscapeControls.controls(next, second, "controls", "show");
        LandscapeControls.menu(panel);
        idle();
        View row = list.getChildAt(1);
        VerticalViewPager leaving = new VerticalViewPager(viewer);
        leaving.adapter = new Adapter();
        leaving.current = 0;
        window.addView(leaving);
        show(viewer, window);
        assertTrue(row.performClick());
        assertTrue("Exit is still available during a page change", Settings.FULL_SCREEN_CLEAR.get());
        assertEquals(4, list.getChildCount());
        window.removeView(leaving);
        assertEquals(0, current.model.restores);
        assertTrue(row.performClick());
        assertEquals(1, current.model.restores);
        // #732: shown behind the open menu, they stay until a tap instead of TikTok's 3 s timer.
        assertEquals(1, current.model.kept);
        assertEquals(0, next.model.restores);
        assertEquals(0, next.model.kept);
        assertFalse(Settings.FULL_SCREEN_CLEAR.get());
        // Back on: only the current video's controls go, straight to TikTok's full clean.
        assertTrue(row.performClick());
        assertTrue(Settings.FULL_SCREEN_CLEAR.get());
        assertEquals(Mode.FULL_CLEAN, current.model.state);
        assertNull(next.model.state);
        assertEquals(1, current.model.restores);
    }

    /**
     * #732 point 2: on the S22 Clear display found "no landscape cell for the current video". The
     * cells were kept by the view each got at creation, but 48.4.2's landscape adapter reuses
     * views, so a later cell took over the current one's entry, and a cell whose view was swapped
     * out was skipped. TikTok's own clean-mode event picks the cell by its post alone, and so does
     * the row now.
     */
    @Test public void clearDisplayFindsTheCurrentCellWhateverViewItWasMadeWith() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        FrameLayout window = new FrameLayout(viewer);
        VerticalViewPager pager = new VerticalViewPager(viewer);
        Adapter adapter = new Adapter();
        pager.current = 0;
        pager.adapter = adapter;
        window.addView(pager);
        View page = new View(viewer);
        pager.addView(page);
        Cell swappedOut = new Cell(adapter.clip);
        Cell current = new Cell(adapter.clip);
        Cell next = new Cell(new Clip() { @Override public String getAid() { return "43"; } });
        LandscapeControls.controls(swappedOut, new View(viewer), "controls", "show");
        LandscapeControls.controls(current, page, "controls", "show");
        LandscapeControls.controls(next, page, "controls", "show");
        SharePanel panel = threeDotMenu(viewer);
        panel.addView(new View(viewer));
        LinearLayout list = list(panel);
        window.addView(list);
        show(viewer, window);
        LandscapeControls.menu(panel);
        idle();
        View row = list.getChildAt(1);
        assertTrue(row.performClick());
        assertTrue(Settings.FULL_SCREEN_CLEAR.get());
        assertEquals(Mode.FULL_CLEAN, current.model.state);
        assertEquals(Mode.FULL_CLEAN, swappedOut.model.state);
        assertNull(next.model.state);
        assertTrue(row.performClick());
        assertFalse(Settings.FULL_SCREEN_CLEAR.get());
        assertEquals(1, current.model.restores);
        assertEquals(1, current.model.kept);
        assertEquals(0, next.model.restores);
    }

    /** TikTok's clean state for the cell's own controls (48.4.2 17Jf): only the names are kept. */
    private enum CleanState { IS_CLEAN, IS_LANDSCAPE_CLEAN, IS_NOT_CLEAN }

    /**
     * 48.4.2's LandscapeVideoViewCell, which runs the controls itself when TikTok's experiment
     * leaves out the clean-mode assem (the S22): the controls in a set (LLZL), its clean flags
     * (LLLLL, LLLLLIL), the handler holding the three second hide (LLLLZLLLI), and the reset that
     * binding and selecting run (LLLFF), which the patch ends with the hook.
     */
    private static final class LandscapeCell {
        final Set<View> LLZL = new LinkedHashSet<>();
        boolean LLLLL;
        boolean LLLLLIL;
        final Handler LLLLZLLLI = new Handler(Looper.getMainLooper());
        int hides;

        public void LLLIIIIL(CleanState state) {
            LLLLL = state == CleanState.IS_CLEAN;
            LLLLLIL = state == CleanState.IS_LANDSCAPE_CLEAN;
        }

        public void LLLFF() {
            for (View view : LLZL) {
                view.setVisibility(View.VISIBLE);
                view.setAlpha(0.99f);
            }
            LLLIIIIL(CleanState.IS_NOT_CLEAN);
            LandscapeControls.controlsReset(this);
        }

        /** Selecting a video resets the controls, then starts the three second hide (LLLFZ). */
        void select() {
            LLLFF();
            LLLLZLLLI.postDelayed(() -> hides++, 3000);
        }
    }

    /** The landscape pager's adapter (48.4.2 07ls): its one static lookup reads a page's cell from its tag. */
    private static final class LandscapeAdapter {
        final Clip clip = new Clip() { @Override public String getAid() { return "77"; } };
        public Aweme getItem(int at) { return at == 0 ? clip : null; }
        public static LandscapeCell LJJLIIIIJ(View page) { return (LandscapeCell) page.getTag(); }
    }

    /**
     * #732 point 2, third report: on the S22 TikTok's landscape experiment leaves out the
     * clean-mode assem, so nothing ever registered and Clear display found "no landscape cell for
     * the current video". The page's own cell runs the controls there. Clear display hides them,
     * every later bind and select hides them again, and Exit shows them until a tap.
     */
    @Test public void clearDisplayHidesTheCellsOwnControlsWhenThereIsNoCleanModeAssem() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        FrameLayout window = new FrameLayout(viewer);
        VerticalViewPager pager = new VerticalViewPager(viewer);
        pager.current = 0;
        pager.adapter = new LandscapeAdapter();
        window.addView(pager);
        FrameLayout page = new FrameLayout(viewer);
        LandscapeCell cell = new LandscapeCell();
        page.setTag(cell);
        View top = new View(viewer);
        View bottom = new View(viewer);
        page.addView(top);
        page.addView(bottom);
        cell.LLZL.add(top);
        cell.LLZL.add(bottom);
        pager.addView(page);
        // The next video's page, bound before Clear display is turned on and still below the screen.
        FrameLayout below = new FrameLayout(viewer);
        LandscapeCell bound = new LandscapeCell();
        below.setTag(bound);
        View boundControls = new View(viewer);
        below.addView(boundControls);
        bound.LLZL.add(boundControls);
        pager.addView(below);
        below.setTranslationY(5000f);
        SharePanel panel = threeDotMenu(viewer);
        panel.addView(new View(viewer));
        LinearLayout list = list(panel);
        window.addView(list);
        show(viewer, window);
        cell.select();
        bound.LLLFF();
        assertEquals(View.VISIBLE, boundControls.getVisibility());
        LandscapeControls.menu(panel);
        idle();
        View row = list.getChildAt(1);
        assertTrue(row.performClick());
        assertTrue(Settings.FULL_SCREEN_CLEAR.get());
        for (View control : cell.LLZL) {
            assertEquals(View.INVISIBLE, control.getVisibility());
            assertEquals(0f, control.getAlpha(), 0f);
        }
        assertTrue("a tap shows them again and the pending hide does nothing", cell.LLLLL);
        assertEquals("the next video slides in clean on the first swipe", View.INVISIBLE, boundControls.getVisibility());

        // The next video: its select shows the controls, and they go before that call is over,
        // since anything posted waits for the swipe and the details flash (#732).
        LandscapeCell next = new LandscapeCell();
        View nextControls = new View(viewer);
        next.LLZL.add(nextControls);
        next.select();
        assertEquals(View.INVISIBLE, nextControls.getVisibility());
        assertEquals(0f, nextControls.getAlpha(), 0f);
        assertTrue(next.LLLLL);
        // A cell whose controls are added after its first reset.
        LandscapeCell late = new LandscapeCell();
        late.LLLFF();
        View lateControls = new View(viewer);
        late.LLZL.add(lateControls);
        idle();
        assertEquals(View.INVISIBLE, lateControls.getVisibility());

        // Exit: shown until a tap, so the three second hide still pending from the select is dropped.
        assertTrue(row.performClick());
        assertFalse(Settings.FULL_SCREEN_CLEAR.get());
        for (View control : cell.LLZL) {
            assertEquals(View.VISIBLE, control.getVisibility());
            assertEquals(0.99f, control.getAlpha(), 0f);
        }
        assertFalse(cell.LLLLL);
        assertEquals(View.VISIBLE, boundControls.getVisibility());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        assertEquals(0, cell.hides);
        next.select();
        idle();
        assertEquals(View.VISIBLE, nextControls.getVisibility());
    }

    @Test public void ordinarySharePanelStaysStockEvenOnAWideScreen() {
        Activity ordinary = Robolectric.buildActivity(Activity.class).setup().visible().get();
        Utils.setActivity(ordinary);
        FrameLayout panel = new FrameLayout(ordinary);
        Settings.FULL_SCREEN_CLEAR.save(true);
        Settings.FULL_SCREEN_BLACK_MENU.save(true);
        LandscapeControls.menu(panel);
        assertNull(panel.getBackground());
        assertEquals(0, panel.getChildCount());
    }

    private static final class Adapter {
        final Clip clip = new Clip();
        public Aweme getItem(int at) { return at == 0 ? clip : null; }
    }

    private static void show(Activity viewer, View content) {
        viewer.setContentView(content);
        View root = content.getRootView();
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 400);
    }

    @Test public void aLateSaveDuringAPagerTransitionNeverPromptsOnTheWrongVideo() throws Exception {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        Settings.FULL_SCREEN_COLLECTIONS.save(true);
        FrameLayout window = new FrameLayout(viewer);
        VerticalViewPager outgoing = new VerticalViewPager(viewer);
        outgoing.adapter = new Adapter();
        outgoing.current = 0;
        VerticalViewPager incoming = new VerticalViewPager(viewer);
        incoming.adapter = new Object() {
            public Aweme getItem(int at) {
                return new Clip() { @Override public String getAid() { return "43"; } };
            }
        };
        incoming.current = 0;
        window.addView(outgoing);
        window.addView(incoming);
        show(viewer, window);
        assertNull(LandscapeControls.savedPost(viewer, "42"));
        assertNull(LandscapeControls.savedPost(viewer, "43"));
        outgoing.setVisibility(View.GONE);
        assertNotNull(LandscapeControls.savedPost(viewer, "43"));
    }

    @Test public void onlyOfferCollectionsForTheSaveThatStillMatchesTheViewer() throws Exception {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        VerticalViewPager pager = new VerticalViewPager(viewer);
        Adapter adapter = new Adapter();
        pager.current = 0;
        pager.adapter = adapter;
        show(viewer, pager);
        assertNull(LandscapeControls.savedPost(viewer, "42"));
        Settings.FULL_SCREEN_COLLECTIONS.save(true);
        assertSame(adapter.clip, LandscapeControls.savedPost(viewer, "42"));
        assertNull(LandscapeControls.savedPost(viewer, ""));
        assertNull(LandscapeControls.savedPost(viewer, "45"));
        pager.current = 1;
        assertNull(LandscapeControls.savedPost(viewer, "42"));
        pager.current = 0;
        Utils.setActivity(null);
        assertNull(LandscapeControls.savedPost(viewer, "42"));
    }
}
