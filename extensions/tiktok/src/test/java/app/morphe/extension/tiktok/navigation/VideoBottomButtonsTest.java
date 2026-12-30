/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.feed.VideoOverlayHider;
import app.morphe.extension.tiktok.interaction.GestureActions;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;
import com.ss.android.ugc.aweme.feed.assem.ability.IVideoCommentAbility;
import com.ss.android.ugc.feed.platform.cell.ability.VideoDiggAssemAbility;
import com.ss.android.ugc.feed.platform.cell.ability.VideoFavoriteAssemAbility;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/** Each button in the bottom bar presses TikTok's own, with its column off the video. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VideoBottomButtonsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int HOME_ID = 0x7f0a4b89, SHARE_ID = 0x7f0a4b90, LIKE_COUNT_ID = 0x7f0a4b91,
            LIKE_ID = 0x7f0a4b92;

    /** Not a constant: Settings read before a test has its context breaks every class after this one. */
    private static BooleanSetting[] picks() {
        return new BooleanSetting[] {Settings.BOTTOM_BAR_LIKE, Settings.BOTTOM_BAR_COMMENTS,
                Settings.BOTTOM_BAR_SAVE, Settings.BOTTOM_BAR_SHARE};
    }

    public static final class Clip {
        public final String aid;
        public int userDigg;
        public int collectStatus;

        Clip(String aid) {
            this.aid = aid;
        }
    }

    public static final class Params {
        public final Clip aweme;

        Params(Clip aweme) {
            this.aweme = aweme;
        }
    }

    private static final BottomBarHeight.Drawing REAL_DRAWING = BottomBarHeight.drawing;

    private final List<String> pressed = new ArrayList<>();
    private final List<Object> held = new ArrayList<>();
    private ActivityController<Activity> owner;
    private Activity activity;
    private FrameLayout content;
    private LinearLayout bar;
    private SearchInsteadOfHomeTest.FakeTab home;
    private SearchInsteadOfHomeTest.FakeTab inbox;
    private VerticalViewPager pager;
    private Clip first;

    public final class CommentAssem implements IVideoCommentAbility {
        final String id;
        CommentAssem(String id) { this.id = id; }
        @Override public void Id0() { pressed.add("comments " + id); }
        @Override public void XZ1(String enterMethod) { }
        @Override public boolean c00(float x, float y) { return false; }
        @Override public void jo2(int jumpType) { }
        @Override public android.graphics.Rect nw2() { return new android.graphics.Rect(); }
        @Override public void qg1(CharSequence text, String source) { }
    }

    public final class HeartAssem implements VideoDiggAssemAbility {
        final String id;
        HeartAssem(String id) { this.id = id; }
        @Override public Long CI0() { return 0L; }
        @Override public void Dw0(String enterMethod) { pressed.add("like " + id); }
        @Override public void MG0() { }
        @Override public android.graphics.Rect Oq1() { return new android.graphics.Rect(); }
        @Override public boolean nY2() { return false; }
        @Override public boolean vp0(float x, float y) { return false; }
    }

    public final class SaveAssem implements VideoFavoriteAssemAbility {
        final String id;
        SaveAssem(String id) { this.id = id; }
        @Override public void FB1(String enterMethod) { pressed.add("save " + id); }
        @Override public boolean N01(float x, float y) { return false; }
        @Override public long oE0() { return 0; }
    }

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        HomeTabSettingsShortcut.resetForTests();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", true);
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = owner.get();
        Utils.setContext(activity);
        PausedProcess.set(false);
        content = new FrameLayout(activity);
        pager = new VerticalViewPager(activity);
        content.addView(pager, new FrameLayout.LayoutParams(300, 400));
        first = cell(0, "one");
        cell(1, "two");
        bar = new LinearLayout(activity);
        content.addView(bar, new FrameLayout.LayoutParams(-1, 60, Gravity.BOTTOM));
        activity.setContentView(content);
        fillBar();
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", HOME_ID);
        resolve("48.4.2:y_m", SHARE_ID);
        resolve("48.4.2:ika", LIKE_COUNT_ID);
        HomeTabSettingsShortcut.install(activity);
        owner.pause().resume();
        idle();
    }

    private static void resolve(String name, int id) {
        ReflectionHelpers.callStaticMethod(VideoOverlayHider.class, "resolveForTests",
                ReflectionHelpers.ClassParameter.from(String.class, name),
                ReflectionHelpers.ClassParameter.from(int.class, id));
    }

    /** A page of the feed with its button column gone, as Hidden leaves it. */
    private Clip cell(int at, String id) {
        FrameLayout cell = new FrameLayout(activity);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(300, 400);
        place.topMargin = at * 400;
        pager.addView(cell, place);
        LinearLayout rail = new LinearLayout(activity);
        rail.setVisibility(View.GONE);
        cell.addView(rail, new FrameLayout.LayoutParams(40, 200, Gravity.END));
        View like = new View(activity), comments = new View(activity), save = new View(activity);
        rail.addView(like);
        rail.addView(comments);
        rail.addView(save);
        TextView count = new TextView(activity);
        count.setId(LIKE_COUNT_ID);
        count.setText("one".equals(id) ? "12.3K" : "7");
        rail.addView(count);
        // TikTok listens on the button's layout; the icon inside it has no listener here.
        FrameLayout shareRoot = new FrameLayout(activity);
        shareRoot.setOnClickListener(view -> pressed.add("share " + id));
        View share = new View(activity);
        share.setId(SHARE_ID);
        shareRoot.addView(share);
        rail.addView(shareRoot);

        Clip clip = new Clip(id);
        Object[] owners = {new CommentAssem(id), new HeartAssem(id), new SaveAssem(id), clip};
        held.addAll(java.util.Arrays.asList(owners));
        GestureActions.registerCommentView(owners[0], comments);
        GestureActions.bindCommentView(owners[0], new Params(clip));
        GestureActions.registerLikeView(owners[1], like);
        GestureActions.registerSaveView(owners[2], save);
        return clip;
    }

    private void fillBar() {
        bar.removeAllViews();
        home = tab("Home");
        home.setId(HOME_ID);
        home.setSelected(true);
        inbox = tab("Inbox");
        idle();
    }

    private SearchInsteadOfHomeTest.FakeTab tab(String name) {
        SearchInsteadOfHomeTest.FakeTab tab = new SearchInsteadOfHomeTest.FakeTab(activity);
        tab.title.setText(name);
        bar.addView(tab, new LinearLayout.LayoutParams(0, -1, 1f));
        return tab;
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        HomeTabSettingsShortcut.resetForTests();
        FeedVisibility.resolveForTests(activity.getPackageName(), "48.4.2:qmz", 0);
        resolve("48.4.2:y_m", 0);
        resolve("48.4.2:ika", 0);
        resolve("48.4.2:ik_", 0);
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", false);
        for (BooleanSetting pick : picks()) pick.resetToDefault();
        Settings.SEARCH_BOTTOM_TAB.resetToDefault();
        Settings.BOTTOM_SHORTCUT_TAB.resetToDefault();
        Settings.HIDE_RAIL_COUNTS.resetToDefault();
        Settings.HIDE_BOTTOM_TAB_LABELS.resetToDefault();
        Settings.BOTTOM_BAR_HEIGHT.resetToDefault();
        BottomBarHeight.drawing = REAL_DRAWING;
        BottomBarHeight.resetForTests();
        owner.pause().stop().destroy();
    }

    @Test public void eachPressesItsButtonOfTheVideoOnScreen() {
        assertEquals("a button showed with none picked", 2, bar.getChildCount());
        for (BooleanSetting pick : picks()) pick.save(true);
        layoutPass();
        assertEquals(6, bar.getChildCount());
        for (int i = 2; i < 6; i++) bar.getChildAt(i).performClick();
        assertEquals(List.of("like one", "comments one", "save one", "share one"), pressed);

        pressed.clear();
        pager.scrollTo(0, 400);
        for (int i = 2; i < 6; i++) bar.getChildAt(i).performClick();
        assertEquals("after a swipe", List.of("like two", "comments two", "save two", "share two"), pressed);
    }

    /** Unfolded, the comments open beside the video and the bar stays in reach. */
    @Test public void aSecondTapOnCommentsClosesThem() {
        int sheetId = View.generateViewId(), titleId = View.generateViewId(), closeId = View.generateViewId();
        String app = activity.getPackageName();
        FeedVisibility.resolveForTests(app, "48.4.2:rvm", sheetId);
        FeedVisibility.resolveForTests(app, "48.4.2:yl4", titleId);
        resolveClose(closeId);
        try {
            Settings.BOTTOM_BAR_COMMENTS.save(true);
            layoutPass();
            View comments = bar.getChildAt(2);
            comments.performClick();
            assertEquals(List.of("comments one"), pressed);

            FrameLayout sheet = new FrameLayout(activity);
            sheet.setId(sheetId);
            View title = new View(activity), close = new View(activity);
            title.setId(titleId);
            close.setId(closeId);
            close.setVisibility(View.GONE);
            close.setOnClickListener(view -> {
                pressed.add("close");
                sheet.setVisibility(View.GONE);
            });
            sheet.addView(title, new FrameLayout.LayoutParams(50, 20));
            sheet.addView(close, new FrameLayout.LayoutParams(20, 20));
            content.addView(sheet, new FrameLayout.LayoutParams(100, 200));
            idle();
            comments.performClick();
            comments.performClick();
            assertEquals(List.of("comments one", "close", "comments one"), pressed);
        } finally {
            FeedVisibility.resolveForTests(app, "48.4.2:rvm", 0);
            FeedVisibility.resolveForTests(app, "48.4.2:yl4", 0);
            resolveClose(0);
        }
    }

    private static void resolveClose(int id) {
        ReflectionHelpers.callStaticMethod(app.morphe.extension.tiktok.comment.CommentHeaderButtons.class, "resolveForTests",
                ReflectionHelpers.ClassParameter.from(String.class, "48.4.2:e9k"),
                ReflectionHelpers.ClassParameter.from(int.class, id));
    }

    @Test public void onlyThePickedOnesShowAfterEveryOtherButton() {
        Settings.BOTTOM_BAR_COMMENTS.save(true);
        Settings.BOTTOM_BAR_LIKE.save(true);
        Settings.SEARCH_BOTTOM_TAB.save(true);
        Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.FAVORITES);
        layoutPass();
        layoutPass();
        List<View> before = children();
        assertEquals(6, before.size());
        assertSame(SearchBottomTab.cellForTests(), before.get(2));
        assertSame(ShortcutBottomTab.cellForTests(), before.get(3));
        assertEquals("Like, 12.3K", String.valueOf(before.get(4).getContentDescription()));
        assertEquals("Comments", String.valueOf(before.get(5).getContentDescription()));
        layoutPass();
        assertEquals("the buttons moved on a pass with nothing changed", before, children());

        fillBar();
        layoutPass();
        layoutPass();
        assertEquals("a rebuilt bar lost the order", before.subList(2, 6), children().subList(2, 6));

        Settings.BOTTOM_BAR_LIKE.save(false);
        layoutPass();
        assertEquals(5, bar.getChildCount());
        PausedProcess.set(true);
        layoutPass();
        assertEquals("a paused Hushfeed kept a button", 2, bar.getChildCount());
    }

    @Test public void theCountAndTheStateAreTheVideosOnScreen() {
        Settings.BOTTOM_BAR_LIKE.save(true);
        Settings.BOTTOM_BAR_SAVE.save(true);
        home.title.setTextColor(0xFF8A8A8A);
        first.userDigg = 1;
        first.collectStatus = 1;
        layoutPass();
        VideoBottomButtons.VideoCell like = (VideoBottomButtons.VideoCell) bar.getChildAt(2);
        VideoBottomButtons.VideoCell save = (VideoBottomButtons.VideoCell) bar.getChildAt(3);
        frame();
        frame();
        assertEquals("12.3K", like.name.getText().toString());
        assertEquals("Favorites", save.name.getText().toString());
        assertTrue(like.shortcut.isFilled() && save.shortcut.isFilled());
        // The colors of TikTok's own liked and saved pictures, read from its files.
        assertEquals(0xFFFE2C55, like.shortcut.getColor());
        assertEquals(0xFFFACE15, save.shortcut.getColor());

        pager.scrollTo(0, 400);
        frame();
        frame();
        assertEquals("7", like.name.getText().toString());
        assertFalse("the video before's like stayed", like.shortcut.isFilled());
        assertEquals(like.name.getCurrentTextColor(), like.shortcut.getColor());

        Settings.HIDE_RAIL_COUNTS.save(true);
        frame();
        assertEquals("Like", like.name.getText().toString());
    }

    /** The bar goes by TikTok's picture, which changes with the tap, before the post's flag does. */
    @Test public void aTapColorsTheButtonBeforeTikToksServerAnswers() {
        resolve("48.4.2:ik_", LIKE_ID);
        ImageView heart = new ImageView(activity);
        FrameLayout button = new FrameLayout(activity);
        button.setId(LIKE_ID);
        button.addView(heart);
        ((android.view.ViewGroup) ((android.view.ViewGroup) pager.getChildAt(0)).getChildAt(0)).addView(button);
        Settings.BOTTOM_BAR_LIKE.save(true);
        layoutPass();
        VideoBottomButtons.VideoCell like = (VideoBottomButtons.VideoCell) bar.getChildAt(2);
        frame();
        assertFalse(like.shortcut.isFilled());

        like.performClick();
        heart.setSelected(true);
        assertEquals("the post isn't liked yet", 0, first.userDigg);
        idle();
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
        assertTrue("the tap didn't fill the heart", like.shortcut.isFilled());
        assertEquals(0xFFFE2C55, like.shortcut.getColor());

        // The server said no, and TikTok took it back with no frame drawn for it.
        heart.setSelected(false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        assertFalse("a like TikTok took back stayed", like.shortcut.isFilled());
    }

    @Test public void theyLeaveTheBarOnATabWithNoVideo() {
        Settings.BOTTOM_BAR_LIKE.save(true);
        layoutPass();
        View like = bar.getChildAt(2);
        assertEquals(View.VISIBLE, like.getVisibility());
        home.setSelected(false);
        inbox.setSelected(true);
        frame();
        assertEquals(View.GONE, like.getVisibility());
        home.setSelected(true);
        frame();
        assertEquals(View.VISIBLE, like.getVisibility());
    }

    /** With the tab names hidden TikTok's icons are drawn lower than they're laid out. */
    @Test public void everyAddedButtonLinesUpWithTikToksIconsWhileTheNamesAreHidden() {
        Settings.HIDE_BOTTOM_TAB_LABELS.save(true);
        addEveryKind();
        assertTrue("TikTok's icon wasn't drawn lower", BottomBarHeight.drawnTop(inbox.icon) > 0f);
        for (int i = 2; i < bar.getChildCount(); i++) {
            SearchBottomTab.Cell cell = (SearchBottomTab.Cell) bar.getChildAt(i);
            assertEquals("button " + i, 138 / 2f, cell.icon.getTop() + cell.icon.getHeight() / 2f, 1f);
            assertEquals("button " + i, inbox.icon.getHeight(), cell.icon.getHeight());
        }

        // The names back on, TikTok's icons go up again and the added ones with them.
        Settings.HIDE_BOTTOM_TAB_LABELS.save(false);
        BottomBarHeight.refitTab(home.title);
        BottomBarHeight.refitTab(inbox.title);
        settle();
        for (int i = 2; i < bar.getChildCount(); i++) {
            assertEquals("button " + i, inbox.icon.getTop(), ((SearchBottomTab.Cell) bar.getChildAt(i)).icon.getTop());
        }
    }

    /** A shorter bar draws TikTok's icons and names smaller, and the added ones are as small. */
    @Test public void everyAddedButtonIsAsSmallAsTikToksOnAShorterBar() {
        Settings.BOTTOM_BAR_HEIGHT.save(BottomBarHeight.SHORTER);
        BottomBarHeight.resetForTests();
        BottomBarHeight.navHeight(49);
        addEveryKind();
        float scale = 42f / 49;
        for (int i = 2; i < bar.getChildCount(); i++) {
            SearchBottomTab.Cell cell = (SearchBottomTab.Cell) bar.getChildAt(i);
            assertEquals("button " + i, inbox.icon.getHeight() * scale, cell.icon.getHeight(), 1f);
            assertEquals("button " + i, inbox.title.getTextSize() * scale, cell.name.getTextSize(), 0.1f);
            // The name's baseline sits on TikTok's, drawn smaller at the bar's foot.
            assertEquals("button " + i, 138 - (inbox.title.getHeight() - inbox.title.getBaseline()) * scale,
                    cell.name.getTop() + cell.name.getBaseline(), 1f);
        }
    }

    /** Search, the extra button and all four video buttons in a bar as tall as TikTok's. */
    private void addEveryKind() {
        BottomBarHeight.drawing = (view, matrix) -> true;
        bar.getLayoutParams().height = 138;
        bar.requestLayout();
        BottomBarHeight.onBarCell(home);
        BottomBarHeight.onBarCell(inbox);
        for (BooleanSetting pick : picks()) pick.save(true);
        Settings.SEARCH_BOTTOM_TAB.save(true);
        Settings.BOTTOM_SHORTCUT_TAB.save(ShortcutBottomTab.FAVORITES);
        layoutPass();
        settle();
        assertEquals(8, bar.getChildCount());
    }

    private void settle() {
        for (int i = 0; i < 3; i++) frame();
        idle();
    }

    private List<View> children() {
        List<View> children = new ArrayList<>();
        for (int i = 0; i < bar.getChildCount(); i++) children.add(bar.getChildAt(i));
        return children;
    }

    private void layoutPass() {
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();
        idle();
    }

    /** A frame far enough on from the last that the video is read again. */
    private void frame() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
