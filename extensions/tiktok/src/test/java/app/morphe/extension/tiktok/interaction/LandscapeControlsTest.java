/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;
import com.ss.android.ugc.aweme.feed.landscape.LandscapeFeedActivity;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.VideoItemParams;
import com.ss.android.ugc.aweme.share.base.model.BaseSharePackage;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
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
    private static SharePanel threeDotMenu(android.content.Context context) {
        SharePanel panel = new SharePanel(context, ShowStyle.HORIZONTAL);
        panel.LLJLLIL.LJIJJ.extras.putBoolean("is_portrait", false);
        return panel;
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
                LandscapeControls.menu(sheet);
                assertEquals(style + " hold sheet, is_portrait " + portrait, 1, sheet.getChildCount());
                assertEquals(0, ((FrameLayout.LayoutParams) actions.getLayoutParams()).topMargin);
                assertEquals(Color.BLACK, ((ColorDrawable) sheet.getBackground()).getColor());
            }
            SharePanel menu = new SharePanel(viewer, style);
            menu.LLJLLIL.LJIJJ.extras.putBoolean("is_portrait", false);
            menu.addView(new View(viewer));
            LandscapeControls.menu(menu);
            assertEquals(style + " three-dot menu", 2, menu.getChildCount());
            assertEquals("Clear display", ((TextView) menu.getChildAt(1)).getText().toString());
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
                FrameLayout rows = new FrameLayout(context);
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
                assertEquals(what, threeDot ? 2 : 1, bar.getChildCount());
                dialog.dismiss();
            }
        }
    }

    /** #732: the row stays after leaving Clear display, so the same menu turns it back on. */
    @Test public void landscapeMenuTurnsClearDisplayOffAndBackOnWithoutDuplicatingTheRow() {
        Activity viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        FrameLayout panel = threeDotMenu(new ContextThemeWrapper(viewer, android.R.style.Theme_Material));
        FrameLayout window = new FrameLayout(viewer);
        FrameLayout sheet = new FrameLayout(viewer);
        sheet.setTag("SKELETON_SHARE_FRAGMENT_ROOT_VIEW");
        window.addView(sheet);
        sheet.addView(panel);
        View actions = new View(viewer);
        panel.addView(actions);
        assertTrue(LandscapeControls.showTitle(true));
        LandscapeControls.menu(panel);
        assertEquals(2, panel.getChildCount());
        assertEquals("Clear display", ((TextView) panel.getChildAt(1)).getText().toString());
        panel.removeViewAt(1);
        ((FrameLayout.LayoutParams) actions.getLayoutParams()).topMargin = 0;
        Settings.FULL_SCREEN_CLEAR.save(true);
        Settings.FULL_SCREEN_BLACK_MENU.save(true);
        assertFalse(LandscapeControls.showTitle(true));
        LandscapeControls.menu(panel);
        LandscapeControls.menu(panel);
        assertEquals(Color.BLACK, ((ColorDrawable) panel.getBackground()).getColor());
        assertEquals(Color.BLACK, ((ColorDrawable) sheet.getBackground()).getColor());
        assertNull(window.getBackground());
        assertEquals(2, panel.getChildCount());
        assertSame(actions, panel.getChildAt(0));
        int row = ((FrameLayout.LayoutParams) actions.getLayoutParams()).topMargin;
        assertTrue(row > 0);
        TextView toggle = (TextView) panel.getChildAt(1);
        assertEquals("Exit clear display", toggle.getText().toString());
        assertTrue(toggle.performClick());
        assertFalse(Settings.FULL_SCREEN_CLEAR.get());
        assertEquals(2, panel.getChildCount());
        assertEquals("Clear display", toggle.getText().toString());
        assertEquals(row, ((FrameLayout.LayoutParams) actions.getLayoutParams()).topMargin);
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
        FrameLayout panel = threeDotMenu(viewer);
        panel.setBackgroundColor(Color.BLACK);
        panel.addView(new View(viewer));
        window.addView(panel);
        show(viewer, window);
        LandscapeControls.controls(current, first, "controls", "show");
        LandscapeControls.controls(next, second, "controls", "show");
        LandscapeControls.menu(panel);
        VerticalViewPager leaving = new VerticalViewPager(viewer);
        leaving.adapter = new Adapter();
        leaving.current = 0;
        window.addView(leaving);
        show(viewer, window);
        assertTrue(panel.getChildAt(1).performClick());
        assertTrue("Exit is still available during a page change", Settings.FULL_SCREEN_CLEAR.get());
        assertEquals(2, panel.getChildCount());
        window.removeView(leaving);
        assertEquals(0, current.model.restores);
        assertTrue(panel.getChildAt(1).performClick());
        assertEquals(1, current.model.restores);
        // #732: shown behind the open menu, they stay until a tap instead of TikTok's 3 s timer.
        assertEquals(1, current.model.kept);
        assertEquals(0, next.model.restores);
        assertEquals(0, next.model.kept);
        assertFalse(Settings.FULL_SCREEN_CLEAR.get());
        // Back on: only the current video's controls go, straight to TikTok's full clean.
        assertTrue(panel.getChildAt(1).performClick());
        assertTrue(Settings.FULL_SCREEN_CLEAR.get());
        assertEquals(Mode.FULL_CLEAN, current.model.state);
        assertNull(next.model.state);
        assertEquals(1, current.model.restores);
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
