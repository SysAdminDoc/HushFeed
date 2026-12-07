/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Matrix;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.IdentityHashMap;
import java.util.Map;

/** The bottom bar's height: TikTok's unless picked, and the bar and what sits on it move together. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class BottomBarHeightTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private static final BottomBarHeight.Drawing REAL_DRAWING = BottomBarHeight.drawing;

    @Before public void setUp() {
        BottomBarHeight.resetForTests();
    }

    @After public void tearDown() {
        BottomBarHeight.drawing = REAL_DRAWING;
        setPaused(false);
        Settings.BOTTOM_BAR_HEIGHT.resetToDefault();
        BottomBarHeight.resetForTests();
    }

    private static void setPaused(boolean value) {
        ReflectionHelpers.callStaticMethod(Setting.class, "setPausedForProcess",
                ClassParameter.from(boolean.class, value));
    }

    private static void pick(String choice) {
        Settings.BOTTOM_BAR_HEIGHT.save(choice);
        BottomBarHeight.resetForTests();
    }

    @Test public void tikTokKeepsItsBarByDefaultAndAPickNeedsARestart() {
        assertEquals(BottomBarHeight.TIKTOK, Settings.BOTTOM_BAR_HEIGHT.defaultValue);
        assertTrue(Settings.BOTTOM_BAR_HEIGHT.rebootApp);
        assertEquals(126f, BottomBarHeight.barPixels(126f), 0f);
        assertEquals(126, BottomBarHeight.barPixels(126));
        assertEquals(47f, BottomBarHeight.aboveBar(47f), 0f);
        assertEquals(49, BottomBarHeight.navHeight(49));
    }

    @Test public void eachChoiceIsItsHeightInDp() {
        assertEquals(40, BottomBarHeight.heightFor(BottomBarHeight.SHORTER));
        assertEquals(44, BottomBarHeight.heightFor(BottomBarHeight.SHORT));
        assertEquals(47, BottomBarHeight.heightFor(BottomBarHeight.TIKTOK));
        assertEquals(52, BottomBarHeight.heightFor(BottomBarHeight.TALL));
        assertEquals(56, BottomBarHeight.heightFor(BottomBarHeight.TALLER));
        assertEquals(47, BottomBarHeight.heightFor("100"));
        assertEquals(47, BottomBarHeight.heightFor(null));
    }

    /** At 2.75x the 47 dp bar is 129.25 pixels, and the 49 dp room above it grows with it. */
    @Test public void aTallerBarScalesAndEverythingOnItMovesUp() {
        pick(BottomBarHeight.TALLER);
        assertEquals(129.25f * 56 / 47, BottomBarHeight.barPixels(129.25f), 0.001f);
        assertEquals(154, BottomBarHeight.barPixels(129));
        assertEquals(56f, BottomBarHeight.aboveBar(47f), 0f);
        assertEquals(54f, BottomBarHeight.aboveBar(45f), 0f);
        assertEquals(58, BottomBarHeight.navHeight(49));
    }

    @Test public void aShorterBarLeavesLessRoom() {
        pick(BottomBarHeight.SHORTER);
        assertEquals(110, BottomBarHeight.barPixels(129));
        assertEquals(40f, BottomBarHeight.aboveBar(47f), 0f);
        assertEquals(42, BottomBarHeight.navHeight(49));
        assertEquals(0, BottomBarHeight.navHeight(3));
    }

    /**
     * TikTok pads its tabs one way while the nav height is its standard one and another way when it
     * isn't, so the standard moves with the nav height when the two matched and stays put otherwise.
     */
    @Test public void theStandardNavHeightMovesOnlyWhenItMatchedTikToks() {
        pick(BottomBarHeight.TALLER);
        assertEquals(49, BottomBarHeight.standardNavHeight(49));
        assertEquals(58, BottomBarHeight.navHeight(49));
        assertEquals(58, BottomBarHeight.standardNavHeight(49));
        assertEquals(42, BottomBarHeight.standardNavHeight(42));
        assertEquals(0, BottomBarHeight.standardNavHeight(0));

        pick(BottomBarHeight.SHORTER);
        assertEquals(42, BottomBarHeight.navHeight(49));
        assertEquals(42, BottomBarHeight.standardNavHeight(49));
    }

    @Test public void tikToksOwnBarLeavesTheStandardNavHeightAlone() {
        assertEquals(49, BottomBarHeight.navHeight(49));
        assertEquals(49, BottomBarHeight.standardNavHeight(49));
    }

    /** The height is read once a launch, like TikTok's static, so a pick waits for the restart. */
    @Test public void aPickTakesHoldOnTheNextLaunch() {
        assertEquals(49, BottomBarHeight.navHeight(49));
        Settings.BOTTOM_BAR_HEIGHT.save(BottomBarHeight.TALL);
        assertEquals(49, BottomBarHeight.navHeight(49));
        BottomBarHeight.resetForTests();
        assertEquals(54, BottomBarHeight.navHeight(49));
    }

    /** TikTok can work its static out while its Application is still attaching. */
    @Test public void beforeTheContextArrivesTikTokKeepsItsBarForThatLaunchOnly() {
        Settings.BOTTOM_BAR_HEIGHT.save(BottomBarHeight.SHORT);
        BottomBarHeight.resetForTests();
        Object context = ReflectionHelpers.getStaticField(Utils.class, "context");
        ReflectionHelpers.setStaticField(Utils.class, "context", null);
        try {
            assertEquals(49, BottomBarHeight.navHeight(49));
        } finally {
            ReflectionHelpers.setStaticField(Utils.class, "context", context);
        }
        assertEquals(46, BottomBarHeight.navHeight(49));
    }

    /**
     * At 2x TikTok's bar is 94 pixels and a 56 dp one 112, so the icon and the name each move 9 apart.
     * A shorter bar shrinks the tab's content instead, so nothing moves.
     */
    @Test public void aTallerBarsTabContentMovesHalfWhatTheBarGained() {
        assertEquals(0, BottomBarHeight.contentShift(2f));
        pick(BottomBarHeight.TALLER);
        assertEquals(-9, BottomBarHeight.contentShift(2f));
        // Once the bar's dimension is read, its own pixels count: 138 * 9 / 94 is 13.2.
        BottomBarHeight.barPixels(138f);
        assertEquals(-13, BottomBarHeight.contentShift(2f));
        pick(BottomBarHeight.SHORTER);
        BottomBarHeight.barPixels(138);
        assertEquals(0, BottomBarHeight.contentShift(2f));
    }

    /** A tab is as tall as the room above the bar, so a shorter bar shrinks its content by as much. */
    @Test public void aShorterBarsTabContentShrinksWithTheTab() {
        assertEquals(1f, BottomBarHeight.contentScale(), 0f);
        pick(BottomBarHeight.TALLER);
        assertEquals(1f, BottomBarHeight.contentScale(), 0f);
        // Before TikTok works its room out, it goes by the 49 dp most phones get.
        pick(BottomBarHeight.SHORTER);
        assertEquals(42f / 49, BottomBarHeight.contentScale(), 0.0001f);
        pick(BottomBarHeight.SHORT);
        assertEquals(46f / 49, BottomBarHeight.contentScale(), 0.0001f);
        BottomBarHeight.navHeight(52);
        assertEquals(49f / 52, BottomBarHeight.contentScale(), 0.0001f);
    }

    /**
     * On a 40 dp bar the icon and the name didn't fit inside the selected tab's outline at TikTok's
     * size, so they shrink with the tab, each toward its own edge, and land where TikTok's bar would
     * put them at that scale.
     */
    @Test public void aShorterBarShrinksTheIconAndTheNameTowardTheirEdges() {
        pick(BottomBarHeight.SHORTER);
        BottomBarHeight.barPixels(138);
        BottomBarHeight.navHeight(49);
        float scale = 42f / 49;
        BottomBarHeight.drawing = (view, matrix) -> {
            drawings.put(view, matrix);
            return true;
        };
        FrameLayout tab = new FrameLayout(RuntimeEnvironment.getApplication());
        View icon = child(tab, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 11, 0);
        icon.getLayoutParams().width = 60;
        icon.getLayoutParams().height = 60;
        View centered = child(tab, Gravity.CENTER, 0, 0);
        View unpinned = child(tab, -1, 5, 0);
        View filling = new View(tab.getContext());
        tab.addView(filling, new FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.MATCH_PARENT));

        BottomBarHeight.onBarCell(tab);
        View name = new View(tab.getContext());
        FrameLayout.LayoutParams nameParams = new FrameLayout.LayoutParams(100, 20, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        nameParams.bottomMargin = 11;
        tab.addView(name, nameParams);
        layOut(tab, 216, 118);

        // Where they're drawn: the icon's top 11 * scale below the tab's, the name's bottom 11 * scale
        // above the tab's, each that much smaller and still centered across the tab.
        assertDrawn(icon, 11 * scale, 60 * scale, 60 * scale);
        assertEquals(118 - 11 * scale, drawn(name).bottom, 0.01f);
        assertEquals(20 * scale, drawn(name).height(), 0.01f);
        assertEquals(108f, drawn(name).centerX(), 0.01f);
        assertEquals(5 * scale, drawn(unpinned).top, 0.01f);
        assertNull(drawings.get(centered));
        assertNull(drawings.get(filling));
        // The margins and the views' own scale stay TikTok's.
        assertEquals(11, margins(icon).topMargin);
        assertEquals(11, margins(name).bottomMargin);
        assertEquals(5, margins(unpinned).topMargin);
        assertEquals(1f, icon.getScaleX(), 0f);

        // TikTok sets an icon's own scale once its tab is picked, and the shrink stays on top of it.
        icon.setScaleX(1f);
        icon.setScaleY(1f);
        assertDrawn(icon, 11 * scale, 60 * scale, 60 * scale);

        // Taken out and put back, it stays where it went the first time.
        tab.removeView(name);
        tab.addView(name);
        layOut(tab, 216, 118);
        assertEquals(118 - 11 * scale, drawn(name).bottom, 0.01f);
    }

    /**
     * With the tab names hidden the icon has a shorter tab to itself and keeps TikTok's size, in the
     * tab's middle: at the top, the names' empty room stayed as a gap at the bar's bottom (D#614).
     * Showing the names again shrinks the tab's content, and hiding them puts the icon back, without
     * a restart.
     */
    @Test public void aShorterBarKeepsTheIconAtTikToksSizeWhileTheNamesAreHidden() {
        pick(BottomBarHeight.SHORTER);
        BottomBarHeight.barPixels(138);
        BottomBarHeight.navHeight(49);
        float scale = 42f / 49;
        BottomBarHeight.drawing = (view, matrix) -> {
            drawings.put(view, matrix);
            return true;
        };
        Settings.HIDE_BOTTOM_TAB_LABELS.save(true);
        try {
            FrameLayout tab = new FrameLayout(RuntimeEnvironment.getApplication());
            FrameLayout icon = new FrameLayout(tab.getContext());
            tab.addView(icon, new FrameLayout.LayoutParams(60, 60, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            margins(icon).topMargin = 11;
            View name = new View(tab.getContext());
            icon.addView(name, new FrameLayout.LayoutParams(40, 10, Gravity.BOTTOM));
            BottomBarHeight.onBarCell(tab);
            layOut(tab, 216, 118);
            // As much room over the icon as under it: (118 - 60) / 2.
            assertDrawn(icon, 29, 60, 60);

            Settings.HIDE_BOTTOM_TAB_LABELS.save(false);
            BottomBarHeight.refitTab(name);
            assertDrawn(icon, 11 * scale, 60 * scale, 60 * scale);

            Settings.HIDE_BOTTOM_TAB_LABELS.save(true);
            BottomBarHeight.refitTab(name);
            assertDrawn(icon, 29, 60, 60);
        } finally {
            Settings.HIDE_BOTTOM_TAB_LABELS.resetToDefault();
        }
    }

    /**
     * A dot over the icon's corner goes down with the icon, and both follow the icon's size: the
     * middle is the tallest view's, whatever order TikTok lays them out in (D#614). The tab's
     * padding stays out of the middle's room.
     */
    @Test public void theViewsOverTheIconGoDownWithItWhileTheNamesAreHidden() {
        pick(BottomBarHeight.SHORTER);
        BottomBarHeight.barPixels(138);
        BottomBarHeight.navHeight(49);
        BottomBarHeight.drawing = (view, matrix) -> {
            drawings.put(view, matrix);
            return true;
        };
        Settings.HIDE_BOTTOM_TAB_LABELS.save(true);
        try {
            FrameLayout tab = new FrameLayout(RuntimeEnvironment.getApplication());
            tab.setPadding(0, 4, 0, 6);
            View icon = child(tab, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 11, 0);
            icon.getLayoutParams().width = 60;
            icon.getLayoutParams().height = 60;
            View dot = child(tab, Gravity.TOP | Gravity.END, 8, 0);
            dot.getLayoutParams().width = 16;
            dot.getLayoutParams().height = 16;
            View name = new View(tab.getContext());
            tab.addView(name, new FrameLayout.LayoutParams(100, 20, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            name.setVisibility(View.GONE);
            BottomBarHeight.onBarCell(tab);
            layOut(tab, 216, 118);

            // The room inside the padding is 108: the icon's top goes from 4 + 11 to 4 + 24.
            float shift = 4 + (108 - 60) / 2f - (4 + 11);
            assertEquals(13f, shift, 0f);
            assertDrawn(icon, 4 + 24, 60, 60);
            assertEquals(4 + 8 + shift, drawn(dot).top, 0.01f);
            assertEquals(16f, drawn(dot).height(), 0.01f);

            // A smaller icon: it and the dot go further down, together.
            icon.getLayoutParams().height = 40;
            icon.getLayoutParams().width = 40;
            icon.requestLayout();
            layOut(tab, 216, 118);
            float smaller = 4 + (108 - 40) / 2f - (4 + 11);
            assertEquals(4 + 11 + smaller, drawn(icon).top, 0.01f);
            assertEquals(4 + 8 + smaller, drawn(dot).top, 0.01f);

            // Names shown: TikTok's places, shrunk toward the edges, nothing moved down.
            Settings.HIDE_BOTTOM_TAB_LABELS.save(false);
            BottomBarHeight.refitTab(name);
            float scale = 42f / 49;
            assertEquals((4 + 8) * scale, drawn(dot).top, 0.01f);
        } finally {
            Settings.HIDE_BOTTOM_TAB_LABELS.resetToDefault();
        }
    }

    /**
     * At TikTok's own height the icon goes to the tab's middle too while the names are hidden, with
     * the dot over its corner: it stayed at the top with the names' empty room under it (#643).
     * With the names shown nothing in the tab is drawn differently, and TikTok's margins and the
     * icon's own scale stay as they were.
     */
    @Test public void atTikToksHeightTheIconSitsInTheTabsMiddleWhileTheNamesAreHidden() {
        BottomBarHeight.drawing = (view, matrix) -> {
            drawings.put(view, matrix);
            return true;
        };
        try {
            FrameLayout tab = new FrameLayout(RuntimeEnvironment.getApplication());
            View icon = iconDotAndName(tab);
            View dot = tab.getChildAt(1);
            View name = tab.getChildAt(2);
            BottomBarHeight.onBarCell(tab);
            layOut(tab, 216, 118);
            assertTrue("a tab with its name was drawn differently", drawings.isEmpty());

            showNames(name, false);
            layOut(tab, 216, 118);
            // As much room over the icon as under it: (118 - 60) / 2, 18 below TikTok's 11.
            assertDrawn(icon, 29, 60, 60);
            assertEquals(8 + 18, drawn(dot).top, 0.01f);
            assertEquals(16f, drawn(dot).height(), 0.01f);
            assertEquals(11, margins(icon).topMargin);
            assertEquals(1f, icon.getScaleX(), 0f);

            showNames(name, true);
            layOut(tab, 216, 118);
            assertDrawn(icon, 11, 60, 60);
            assertEquals(8, drawn(dot).top, 0.01f);
            assertEquals(118 - 4, drawn(name).bottom, 0.01f);
        } finally {
            Settings.HIDE_BOTTOM_TAB_LABELS.resetToDefault();
        }
    }

    /**
     * A taller bar moves the icon down by half what it gained, and with the names hidden it still
     * ends in the tab's middle (#643). With the names back it sits where the taller bar put it.
     */
    @Test public void aTallerBarPutsTheIconInTheTabsMiddleWhileTheNamesAreHidden() {
        pick(BottomBarHeight.TALLER);
        BottomBarHeight.barPixels(138);
        BottomBarHeight.drawing = (view, matrix) -> {
            drawings.put(view, matrix);
            return true;
        };
        try {
            FrameLayout tab = new FrameLayout(RuntimeEnvironment.getApplication());
            View icon = iconDotAndName(tab);
            View name = tab.getChildAt(2);
            BottomBarHeight.onBarCell(tab);
            assertEquals(24, margins(icon).topMargin);
            showNames(name, false);
            layOut(tab, 216, 118);
            assertDrawn(icon, 29, 60, 60);

            showNames(name, true);
            layOut(tab, 216, 118);
            assertDrawn(icon, 24, 60, 60);
        } finally {
            Settings.HIDE_BOTTOM_TAB_LABELS.resetToDefault();
        }
    }

    /**
     * A tab as 48.1.3 fills it: the icon pinned to the top 11 down, a 16px dot over its corner 8
     * down, and the name across the tab's width pinned to the bottom 4 up. Returns the icon.
     */
    private static View iconDotAndName(FrameLayout tab) {
        View icon = child(tab, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 11, 0);
        icon.getLayoutParams().width = 60;
        icon.getLayoutParams().height = 60;
        View dot = child(tab, Gravity.TOP | Gravity.END, 8, 0);
        dot.getLayoutParams().width = 16;
        dot.getLayoutParams().height = 16;
        View name = new View(tab.getContext());
        FrameLayout.LayoutParams nameAt = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 20,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        nameAt.bottomMargin = 4;
        tab.addView(name, nameAt);
        return icon;
    }

    /** What the tab names switch does: the name comes or goes, and its tab is fitted again. */
    private static void showNames(View name, boolean shown) {
        Settings.HIDE_BOTTOM_TAB_LABELS.save(!shown);
        name.setVisibility(shown ? View.VISIBLE : View.GONE);
        BottomBarHeight.refitTab(name);
    }

    /** A view outside any bottom tab is left alone, at TikTok's height and a shorter one. */
    @Test public void refittingLeavesEverythingElseAlone() {
        BottomBarHeight.drawing = (view, matrix) -> {
            drawings.put(view, matrix);
            return true;
        };
        FrameLayout other = new FrameLayout(RuntimeEnvironment.getApplication());
        View inside = child(other, Gravity.TOP, 11, 0);
        BottomBarHeight.refitTab(inside);
        pick(BottomBarHeight.SHORTER);
        BottomBarHeight.refitTab(inside);
        assertTrue(drawings.isEmpty());
    }

    private final Map<View, Matrix> drawings = new IdentityHashMap<>();

    private static void layOut(FrameLayout tab, int width, int height) {
        tab.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        tab.layout(0, 0, width, height);
    }

    /**
     * Where a view is drawn in its tab: Android applies its own scale, then the animation matrix
     * the shrink recorded, then moves it to its place.
     */
    private RectF drawn(View view) {
        RectF rect = new RectF(0, 0, view.getWidth(), view.getHeight());
        Matrix own = new Matrix();
        own.setScale(view.getScaleX(), view.getScaleY(), view.getPivotX(), view.getPivotY());
        own.mapRect(rect);
        Matrix animation = drawings.get(view);
        if (animation != null) animation.mapRect(rect);
        rect.offset(view.getLeft(), view.getTop());
        return rect;
    }

    private void assertDrawn(View view, float top, float width, float height) {
        RectF rect = drawn(view);
        assertEquals(top, rect.top, 0.01f);
        assertEquals(width, rect.width(), 0.01f);
        assertEquals(height, rect.height(), 0.01f);
        assertEquals(108f, rect.centerX(), 0.01f);
    }

    @Test public void aTallerBarMovesThemApartAndTikToksLeavesThemBe() {
        FrameLayout tab = new FrameLayout(RuntimeEnvironment.getApplication());
        View icon = child(tab, Gravity.TOP, 11, 0);
        BottomBarHeight.onBarCell(tab);
        assertEquals(11, margins(icon).topMargin);

        // A pick takes hold on the next launch, which makes its tabs anew.
        pick(BottomBarHeight.TALLER);
        BottomBarHeight.barPixels(138);
        FrameLayout taller = new FrameLayout(RuntimeEnvironment.getApplication());
        View tallerIcon = child(taller, Gravity.TOP, 11, 0);
        BottomBarHeight.onBarCell(taller);
        assertEquals(24, margins(tallerIcon).topMargin);
    }

    private static View child(FrameLayout tab, int gravity, int top, int bottom) {
        View view = new View(tab.getContext());
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2, gravity);
        params.topMargin = top;
        params.bottomMargin = bottom;
        tab.addView(view, params);
        return view;
    }

    private static FrameLayout.LayoutParams margins(View view) {
        return (FrameLayout.LayoutParams) view.getLayoutParams();
    }

    @Test public void pausedHushfeedKeepsTikToksBar() {
        Settings.BOTTOM_BAR_HEIGHT.save(BottomBarHeight.TALLER);
        setPaused(true);
        BottomBarHeight.resetForTests();
        assertEquals(49, BottomBarHeight.navHeight(49));
        assertEquals(129, BottomBarHeight.barPixels(129));
    }
}
