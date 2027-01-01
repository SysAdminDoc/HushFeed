/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.os.Parcelable;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.navigation.BottomBarHeight;
import app.morphe.extension.tiktok.navigation.BottomBarLayout;
import app.morphe.extension.tiktok.navigation.BottomTabIcons;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** Picking the bottom bar's look over a picture of it, in Modify bottom bar's Appearance tab. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w400dp-h900dp")
public class BottomBarLookPreferenceTest {
    private static final String[] HOOKS = {"feedNavigationEnabled", "bottomTabIconsEnabled",
            "bottomTabLabelsEnabled", "bottomBarHeightEnabled", "videoOverlaysEnabled"};

    private ActivityController<Activity> owner;
    private BottomBarEditorPreference row;
    private BottomBarLookView look;
    private AlertDialog screen;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        for (String hook : HOOKS) ReflectionHelpers.setStaticField(SettingsStatus.class, hook, true);
        reset();
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        Utils.setContext(owner.get());
        row = row();
        row.showDialog(null);
        opened(row);
    }

    @After public void tearDown() {
        if (screen.isShowing()) screen.dismiss();
        reset();
        for (String hook : HOOKS) ReflectionHelpers.setStaticField(SettingsStatus.class, hook, false);
        AbstractPreferenceFragment.restartPending.clear();
        TikTokPreferenceFragment.onSettingsBatchChanged(Collections.emptyMap());
        owner.pause().stop().destroy();
    }

    private static void reset() {
        for (Setting<?> setting : BottomBarLookView.settings()) setting.resetToDefault();
        for (Setting<?> setting : BottomBarLayout.settings()) setting.resetToDefault();
    }

    private BottomBarEditorPreference row() {
        return BottomBarEditorPreferenceTest.row(owner.get());
    }

    private void opened(BottomBarEditorPreference by) {
        look = by.lookForTests();
        screen = (AlertDialog) by.getDialog();
        tab("Appearance").performClick();
        layOut();
    }

    @Test public void eachStyleSetsTheSwitchesUnderIt() {
        boolean[][] switches = {{false, false, false}, {true, false, false}, {true, true, false}, {true, true, true}};
        String[] names = {"TikTok default", "See-through", "Floating", "Glass"};
        for (int style = 3; style >= 0; style--) {
            assertTrue(described(names[style]).performClick());
            assertEquals(style, look.style());
            assertEquals(Arrays.asList(switches[style][0], switches[style][1], switches[style][2]), Arrays.asList(
                    look.values().get(Settings.SEE_THROUGH_BOTTOM_BAR), look.values().get(Settings.FLOATING_BOTTOM_BAR),
                    look.values().get(Settings.LIQUID_GLASS_BOTTOM_BAR)));
            assertTrue(described(names[style]).isSelected());
        }
    }

    @Test public void onlyChoicesThatDoSomethingAreThere() {
        look.setStyle(BottomBarLookView.TIKTOK);
        assertShown(Settings.HIDE_BOTTOM_BAR_LINE);
        assertHidden(Settings.GLASS_BAR_HEIGHT, Settings.GLASS_CORNERS, Settings.GLASS_OPACITY, Settings.GLASS_VIDEO_BLUR,
                Settings.GLASS_EDGE_LIGHT, Settings.PAGES_UNDER_BOTTOM_BAR, Settings.FEED_VIDEOS_UNDER_BAR);
        look.setStyle(BottomBarLookView.SEE_THROUGH);
        assertShown(Settings.PAGES_UNDER_BOTTOM_BAR, Settings.FEED_VIDEOS_UNDER_BAR, Settings.SEE_THROUGH_VIDEO_IN_WINDOW);
        assertHidden(Settings.HIDE_BOTTOM_BAR_LINE, Settings.GLASS_BAR_HEIGHT, Settings.GLASS_OPACITY);
        look.setStyle(BottomBarLookView.FLOATING);
        assertShown(Settings.GLASS_BAR_HEIGHT, Settings.GLASS_CORNERS);
        assertHidden(Settings.GLASS_OPACITY, Settings.GLASS_VIDEO_BLUR, Settings.GLASS_BAR_MOTION);
        look.setStyle(BottomBarLookView.GLASS);
        assertShown(Settings.GLASS_OPACITY, Settings.GLASS_VIDEO_BLUR, Settings.GLASS_EDGE_LIGHT, Settings.GLASS_BAR_MOTION);
        look.pick(Settings.GLASS_BAR_MOTION, false);
        assertHidden(Settings.GLASS_BAR_SHRINK);
        look.pick(Settings.GLASS_BAR_MOTION, true);
        assertShown(Settings.GLASS_BAR_SHRINK);
        look.pick(Settings.GLASS_VIDEO_BLUR, false);
        assertHidden(Settings.GLASS_REFRACTION);
        look.pick(Settings.GLASS_VIDEO_BLUR, true);
        assertShown(Settings.GLASS_REFRACTION);
    }

    @Test public void theHighlightsChoicesWaitForIt() {
        look.pick(Settings.GLASS_TAB_LENS, false);
        assertHidden(Settings.GLASS_TAB_SLIDE, Settings.GLASS_LIQUID_HOLD, Settings.GLASS_HAPTICS, Settings.GLASS_HAPTIC_STYLE);
        look.pick(Settings.GLASS_TAB_LENS, true);
        look.pick(Settings.GLASS_HAPTICS, false);
        assertShown(Settings.GLASS_TAB_SLIDE, Settings.GLASS_LIQUID_HOLD, Settings.GLASS_HAPTICS);
        assertHidden(Settings.GLASS_HAPTIC_STYLE);
        look.pick(Settings.GLASS_HAPTICS, true);
        assertShown(Settings.GLASS_HAPTIC_STYLE);
    }

    @Test @Config(sdk = 28) public void anOlderAndroidDoesNotOfferWhatItCannotDraw() {
        look.setStyle(BottomBarLookView.GLASS);
        layOut();
        for (Setting<?> setting : new Setting<?>[]{Settings.GLASS_VIDEO_BLUR, Settings.GLASS_REFRACTION,
                Settings.GLASS_EDGE_LIGHT, Settings.GLASS_BAR_MOTION, Settings.GLASS_BAR_SHRINK}) {
            assertEquals(setting.key, null, look.findViewWithTag(setting.key));
        }
        assertShown(Settings.GLASS_OPACITY);
    }

    @Test public void theBlurAndItsStrengthAreOneSlider() {
        look.setStyle(BottomBarLookView.GLASS);
        SeekBar blur = look.findViewWithTag(Settings.GLASS_VIDEO_BLUR.key);
        assertEquals(3, blur.getMax());
        blur.setProgress(3);
        assertEquals(true, look.values().get(Settings.GLASS_VIDEO_BLUR));
        assertEquals("strong", look.values().get(Settings.GLASS_BLUR_STRENGTH));
        blur.setProgress(0);
        assertEquals(false, look.values().get(Settings.GLASS_VIDEO_BLUR));
        assertEquals("the strength is kept for the next time", "strong", look.values().get(Settings.GLASS_BLUR_STRENGTH));
    }

    @Test public void everySliderSavesTheWordsTheBarReads() {
        look.setStyle(BottomBarLookView.GLASS);
        assertSlider(Settings.GLASS_BAR_HEIGHT, "shorter", "short", "compact", "standard");
        assertSlider(Settings.GLASS_OPACITY, "clear", "light", "standard", "frosted");
        assertSlider(Settings.BOTTOM_BAR_HEIGHT, BottomBarHeight.SHORTER, BottomBarHeight.SHORT, BottomBarHeight.TIKTOK,
                BottomBarHeight.TALL, BottomBarHeight.TALLER);
    }

    @Test public void pillCornersSlideFreelyAndKeepAnOlderPick() {
        look.setStyle(BottomBarLookView.FLOATING);
        SeekBar slider = look.findViewWithTag(Settings.GLASS_CORNERS.key);
        assertEquals("it starts fully round", 100, slider.getProgress());
        slider.setProgress(37);
        assertEquals("37", look.values().get(Settings.GLASS_CORNERS));
        slider.setProgress(0);
        assertEquals("standard", look.values().get(Settings.GLASS_CORNERS));
        slider.setProgress(100);
        assertEquals("round", look.values().get(Settings.GLASS_CORNERS));
        look.pick(Settings.GLASS_CORNERS, "rounder");
        assertEquals(60, slider.getProgress());
        assertEquals("showing it doesn't change it", "rounder", look.values().get(Settings.GLASS_CORNERS));
    }

    @Test public void pillWidthSlidesFreelyAndStaysStandardUntilMoved() {
        look.setStyle(BottomBarLookView.FLOATING);
        SeekBar slider = look.findViewWithTag(Settings.GLASS_BAR_WIDTH.key);
        int standard = slider.getProgress();
        assertEquals("standard", look.values().get(Settings.GLASS_BAR_WIDTH));
        slider.setProgress(0);
        assertEquals("50", look.values().get(Settings.GLASS_BAR_WIDTH));
        slider.setProgress(23);
        assertEquals("73", look.values().get(Settings.GLASS_BAR_WIDTH));
        slider.setProgress(slider.getMax());
        assertEquals("100", look.values().get(Settings.GLASS_BAR_WIDTH));
        slider.setProgress(standard);
        assertEquals("standard", look.values().get(Settings.GLASS_BAR_WIDTH));
    }

    @Test public void videosUnderTheBarSitsWithPagesUnderTheBar() {
        look.setStyle(BottomBarLookView.GLASS);
        layOut();
        View videos = look.findViewWithTag(Settings.FEED_VIDEOS_UNDER_BAR.key);
        View pages = look.findViewWithTag(Settings.PAGES_UNDER_BOTTOM_BAR.key);
        View opacity = look.findViewWithTag(Settings.GLASS_OPACITY.key);
        assertNotNull(pages);
        assertTrue(topIn(videos) > topIn(opacity));
        assertTrue(topIn(videos) < topIn(pages));
    }

    private int topIn(View view) {
        int top = 0;
        for (View at = view; at != look; at = (View) at.getParent()) top += at.getTop();
        return top;
    }

    private void assertSlider(StringSetting setting, String... words) {
        SeekBar slider = look.findViewWithTag(setting.key);
        assertEquals(setting.key, words.length - 1, slider.getMax());
        assertEquals(setting.key + " starts on its default", Arrays.asList(words).indexOf(setting.defaultValue), slider.getProgress());
        for (int i = 0; i < words.length; i++) {
            slider.setProgress(i);
            assertEquals(words[i], look.values().get(setting));
        }
    }

    @Test public void theBarOnTopFollowsTheHeightAndTheNames() {
        int before = look.preview().getHeight();
        assertEquals(2, ((ViewGroup) look.preview().getChildAt(0)).getChildCount());
        look.pick(Settings.BOTTOM_BAR_HEIGHT, BottomBarHeight.TALLER);
        look.pick(Settings.HIDE_BOTTOM_TAB_LABELS, true);
        layOut();
        assertTrue(look.preview().getHeight() > before);
        assertEquals("the names are gone", 1, ((ViewGroup) look.preview().getChildAt(0)).getChildCount());
    }

    @Test public void aTapOnATabSlidesTheHighlightOver() {
        look.pick(Settings.GLASS_TAB_LENS, true);
        assertEquals("Home", look.preview().selectedForTests());
        touch(3, MotionEvent.ACTION_DOWN);
        touch(3, MotionEvent.ACTION_UP);
        settle();
        assertEquals("Inbox", look.preview().selectedForTests());
        assertEquals(3f, look.preview().highlightForTests(), 0.01f);
        touch(2, MotionEvent.ACTION_DOWN);
        touch(2, MotionEvent.ACTION_UP);
        settle();
        assertEquals("Create opens and never stays picked", "Inbox", look.preview().selectedForTests());
        assertEquals("the highlight goes back", 3f, look.preview().highlightForTests(), 0.01f);
    }

    @Test public void aFingerDragsTheHighlightAlong() {
        look.pick(Settings.GLASS_TAB_LENS, true);
        look.pick(Settings.GLASS_TAB_SLIDE, true);
        touch(0, MotionEvent.ACTION_DOWN);
        touch(1, MotionEvent.ACTION_MOVE);
        assertEquals(1f, look.preview().highlightForTests(), 0.05f);
        touch(4, MotionEvent.ACTION_MOVE);
        touch(4, MotionEvent.ACTION_UP);
        settle();
        assertEquals("Profile", look.preview().selectedForTests());
    }

    @Test public void aHeldFingerSwellsTheHighlightAndTheTabUnderIt() {
        look.setStyle(BottomBarLookView.GLASS);
        look.pick(Settings.GLASS_TAB_LENS, true);
        look.pick(Settings.GLASS_LIQUID_HOLD, true);
        layOut();
        BottomBarPreview preview = look.preview();
        float rest = preview.lensWidthForTests();
        touch(1, MotionEvent.ACTION_DOWN);
        settle();
        assertEquals("the highlight comes to the finger", 1f, preview.highlightForTests(), 0.05f);
        assertEquals(rest * 1.3f, preview.lensWidthForTests(), rest * 0.02f);
        assertEquals(1.15f, preview.getChildAt(1).getScaleX(), 0.01f);
        assertEquals("a tab far off stays", 1f, preview.getChildAt(4).getScaleX(), 0f);
        touch(1, MotionEvent.ACTION_UP);
        settle();
        assertEquals(rest, preview.lensWidthForTests(), 0.5f);
        assertEquals(1f, preview.getChildAt(1).getScaleX(), 0f);
    }

    @Test public void withLiquidGlassOffAHeldFingerSwellsNothing() {
        look.setStyle(BottomBarLookView.GLASS);
        look.pick(Settings.GLASS_TAB_LENS, true);
        look.pick(Settings.GLASS_LIQUID_HOLD, false);
        layOut();
        float rest = look.preview().lensWidthForTests();
        touch(0, MotionEvent.ACTION_DOWN);
        settle();
        assertEquals(rest, look.preview().lensWidthForTests(), 0.5f);
        assertEquals(1f, look.preview().getChildAt(0).getScaleX(), 0f);
    }

    @Test public void nothingIsSavedUntilSave() throws Exception {
        look.setStyle(BottomBarLookView.GLASS);
        look.pick(Settings.BOTTOM_TAB_ICON_STYLE, BottomTabIcons.NEW_STYLE_1);
        ((Switch) look.findViewWithTag(Settings.HIDE_TAB_BADGES.key)).setChecked(true);
        assertFalse(Settings.LIQUID_GLASS_BOTTOM_BAR.savedValue());
        action("Save").performClick();
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertFalse(screen.isShowing());
        assertTrue(Settings.SEE_THROUGH_BOTTOM_BAR.savedValue());
        assertTrue(Settings.FLOATING_BOTTOM_BAR.savedValue());
        assertTrue(Settings.LIQUID_GLASS_BOTTOM_BAR.savedValue());
        assertTrue(Settings.HIDE_TAB_BADGES.savedValue());
        assertEquals(BottomTabIcons.NEW_STYLE_1, Settings.BOTTOM_TAB_ICON_STYLE.savedValue());
    }

    @Test public void everyChangeAsksForARestart() throws Exception {
        java.util.Set<String> pending = AbstractPreferenceFragment.restartPending;
        pending.clear();
        action("Save").performClick();
        idle();
        assertFalse("nothing changed", pending.contains(Settings.BOTTOM_BAR_ORDER.key));
        row.showDialog(null);
        opened(row);
        look.setStyle(BottomBarLookView.GLASS);
        action("Save").performClick();
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertTrue(pending.contains(Settings.BOTTOM_BAR_ORDER.key));
    }

    /** Back leaves like Cancel, with no question first: Hushfeed's dialogs never ask to confirm. */
    @Test public void backLeavesWithoutAskingOrSaving() {
        look.pick(Settings.HIDE_TAB_BADGES, true);
        back();
        assertFalse(screen.isShowing());
        assertTrue("nothing asked", ShadowDialog.getLatestDialog() == screen);
        assertFalse(Settings.HIDE_TAB_BADGES.savedValue());
        row.showDialog(null);
        opened(row);
        assertEquals("the left draft didn't come back", false, look.values().get(Settings.HIDE_TAB_BADGES));
    }

    @Test public void cancelLeavesWithoutSaving() {
        look.pick(Settings.HIDE_TAB_BADGES, true);
        action("Cancel").performClick();
        idle();
        assertFalse(screen.isShowing());
        assertFalse(Settings.HIDE_TAB_BADGES.savedValue());
    }

    private void back() {
        screen.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        screen.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
        idle();
    }

    @Test public void theBarArrangedOnTheOtherTabIsTheOneShownHere() {
        tab("Modify bottom bar").performClick();
        BottomBarEditorView editor = row.editorForTests();
        assertTrue(editor.isShown());
        assertFalse(look.isShown());
        editor.setBar(Arrays.asList("search", "HOME", "INBOX", "PROFILE"));
        editor.setNames(Collections.singletonMap("INBOX", "Mail"));
        tab("Appearance").performClick();
        layOut();
        assertTrue(look.isShown());
        assertEquals(4, look.preview().getChildCount());
        assertEquals("Home", look.preview().selectedForTests());
        touch(2, MotionEvent.ACTION_DOWN);
        touch(2, MotionEvent.ACTION_UP);
        settle();
        assertEquals("Mail", look.preview().selectedForTests());
        assertEquals("nothing is saved yet", "", Settings.BOTTOM_BAR_ORDER.get());
    }

    @Test public void theLookPickedHereIsOnTheBarOnTheOtherTab() {
        BottomBarEditorView editor = row.editorForTests();
        look.pick(Settings.HIDE_BOTTOM_TAB_LABELS, true);
        tab("Modify bottom bar").performClick();
        layOut();
        int before = strip(editor).getHeight();
        tab("Appearance").performClick();
        look.pick(Settings.BOTTOM_BAR_HEIGHT, BottomBarHeight.TALLER);
        tab("Modify bottom bar").performClick();
        layOut();
        assertTrue(strip(editor).getHeight() > before);
        assertEquals(View.GONE, ((ViewGroup) editor.findViewWithTag("HOME")).getChildAt(1).getVisibility());
        look.setStyle(BottomBarLookView.GLASS);
        tab("Appearance").performClick();
        tab("Modify bottom bar").performClick();
        layOut();
        View home = editor.findViewWithTag("HOME");
        assertTrue("the first button isn't in the pill", home.getLeft() > 0);
    }

    private static View strip(BottomBarEditorView editor) {
        return (View) editor.findViewWithTag("HOME").getParent();
    }

    @Test public void oneSaveKeepsBothTabs() throws Exception {
        look.setStyle(BottomBarLookView.SEE_THROUGH);
        tab("Modify bottom bar").performClick();
        row.editorForTests().putOn("search");
        action("Save").performClick();
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertFalse(screen.isShowing());
        assertTrue(Settings.SEE_THROUGH_BOTTOM_BAR.savedValue());
        assertFalse(Settings.FLOATING_BOTTOM_BAR.savedValue());
        assertTrue(Settings.SEARCH_BOTTOM_TAB.savedValue());
    }

    /** Every row that moved here from the Feed tabs and Feed screen pages, at each value it could have. */
    @Test public void whatWasPickedOnTheOldPagesIsStillPickedAndSurvivesASave() throws Exception {
        ReflectionHelpers.setStaticField(SettingsStatus.class, "hideReadReceiptsEnabled", true);
        screen.dismiss();
        try {
            row = row();
            row.showDialog(null);
            opened(row);
            List<Setting<?>> moved = new ArrayList<>(BottomBarLookView.settings());
            moved.addAll(row.editorForTests().picks().keySet());
            screen.dismiss();
            int checked = 0;
            for (Setting<?> setting : moved) {
                for (Object old : oldValues(setting)) {
                    for (Setting<?> each : moved) each.resetToDefault();
                    for (Setting<?> each : BottomBarLayout.settings()) each.resetToDefault();
                    Setting.saveAll(Collections.singletonMap(setting, old));
                    row = row();
                    row.showDialog(null);
                    opened(row);
                    Object shown = look.values().containsKey(setting) ? look.values().get(setting)
                            : row.editorForTests().picks().get(setting);
                    assertEquals(setting.key + " opens on", old, shown);
                    tab("Modify bottom bar").performClick();
                    row.editorForTests().putOn("search");
                    action("Save").performClick();
                    Utils.awaitBackgroundTasksForTests();
                    idle();
                    assertTrue("the bar was saved", Settings.SEARCH_BOTTOM_TAB.savedValue());
                    assertEquals(setting.key + " after a save", old, setting.savedValue());
                    checked++;
                    System.out.println("KEPT " + setting.key + "=" + old);
                }
            }
            assertTrue("only " + checked, checked > 55);
        } finally {
            for (Setting<?> each : row.editorForTests().picks().keySet()) each.resetToDefault();
            ReflectionHelpers.setStaticField(SettingsStatus.class, "hideReadReceiptsEnabled", false);
        }
    }

    private static List<?> oldValues(Setting<?> setting) {
        if (setting.defaultValue instanceof Boolean) return Arrays.asList(true, false);
        if (setting == Settings.BOTTOM_TAB_ICON_STYLE) return Arrays.asList(BottomTabIcons.TIKTOK,
                BottomTabIcons.ORIGINAL, BottomTabIcons.NEW_STYLE_1, BottomTabIcons.NEW_STYLE_2);
        if (setting == Settings.BOTTOM_BAR_HEIGHT) return Arrays.asList(BottomBarHeight.SHORTER,
                BottomBarHeight.SHORT, BottomBarHeight.TIKTOK, BottomBarHeight.TALL, BottomBarHeight.TALLER);
        if (setting == Settings.GLASS_BAR_HEIGHT) return Arrays.asList("compact", "standard");
        if (setting == Settings.GLASS_CORNERS) return Arrays.asList("standard", "rounder", "round");
        if (setting == Settings.GLASS_OPACITY) return Arrays.asList("clear", "light", "standard", "frosted");
        if (setting == Settings.GLASS_BLUR_STRENGTH) return Arrays.asList("light", "standard", "strong");
        if (setting == Settings.GLASS_HAPTIC_STYLE) return Arrays.asList("short", "system", "soft", "full");
        if (setting == Settings.FEED_VIDEOS_UNDER_BAR) return Arrays.asList("all", "shorter_stay", "none");
        assertEquals("a moved row without its old values here", Settings.GLASS_BAR_WIDTH, setting);
        return Collections.emptyList();
    }

    @Test public void resetLeavesTheOtherTabAlone() {
        look.setStyle(BottomBarLookView.GLASS);
        BottomBarEditorView editor = row.editorForTests();
        tab("Modify bottom bar").performClick();
        editor.putOn("search");
        action("Reset").performClick();
        assertFalse(editor.bar().contains("search"));
        assertEquals(BottomBarLookView.GLASS, look.style());
        editor.putOn("search");
        tab("Appearance").performClick();
        action("Reset").performClick();
        assertEquals(BottomBarLookView.TIKTOK, look.style());
        assertTrue(editor.bar().contains("search"));
    }

    @Test public void theDialogKeepsItsSizeBetweenTabs() {
        int height = look.getHeight();
        assertTrue(height > 0);
        tab("Modify bottom bar").performClick();
        layOut();
        assertEquals(height, look.getHeight());
        assertTrue(tab("Modify bottom bar").isSelected());
        assertFalse(tab("Appearance").isSelected());
    }

    @Test public void withoutTheTabHooksOnlyTheLookIsThere() {
        screen.dismiss();
        ReflectionHelpers.setStaticField(SettingsStatus.class, "feedNavigationEnabled", false);
        row = row();
        assertEquals("Bottom bar appearance", String.valueOf(row.getTitle()));
        row.showDialog(null);
        screen = (AlertDialog) row.getDialog();
        look = row.lookForTests();
        layOut();
        assertTrue(look.isShown());
        assertTrue(look.getHeight() > 0);
        assertEquals(null, row.editorForTests());
        look.setStyle(BottomBarLookView.GLASS);
        Parcelable state = row.onSaveInstanceState();
        screen.dismiss();
        BottomBarEditorPreference again = row();
        again.onRestoreInstanceState(state);
        screen = (AlertDialog) again.getDialog();
        assertEquals(BottomBarLookView.GLASS, again.lookForTests().style());
    }

    private TextView tab(String name) {
        ArrayList<View> found = new ArrayList<>();
        screen.getWindow().getDecorView().findViewsWithText(found, name, View.FIND_VIEWS_WITH_TEXT);
        for (View view : found) if (view.isClickable() && name.contentEquals(((TextView) view).getText())) return (TextView) view;
        throw new AssertionError("no tab called " + name);
    }

    @Test public void resetPutsTikToksBarBackWithoutSaving() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        look.setStyle(BottomBarLookView.GLASS);
        look.pick(Settings.BOTTOM_BAR_HEIGHT, BottomBarHeight.TALL);
        action("Reset").performClick();
        for (Setting<?> setting : BottomBarLookView.settings()) {
            assertEquals(setting.key, setting.defaultValue, look.values().get(setting));
        }
        assertTrue(screen.isShowing());
        assertTrue(Settings.SEE_THROUGH_BOTTOM_BAR.savedValue());
    }

    @Test public void aTurnedPhoneKeepsWhatWasPicked() {
        look.setStyle(BottomBarLookView.FLOATING);
        look.pick(Settings.GLASS_CORNERS, "rounder");
        Parcelable state = row.onSaveInstanceState();
        screen.dismiss();
        BottomBarEditorPreference again = row();
        again.onRestoreInstanceState(state);
        assertTrue("it went back to the first tab", again.lookForTests().getVisibility() == View.VISIBLE);
        opened(again);
        assertEquals(BottomBarLookView.FLOATING, look.style());
        assertEquals("rounder", look.values().get(Settings.GLASS_CORNERS));
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void withNoVideoUnderTheBarThePreviewShowsBlackBehindIt() {
        look.setStyle(BottomBarLookView.SEE_THROUGH);
        layOut();
        int corner = barCorner();
        assertTrue("the video isn't behind the bar", corner != Color.BLACK);
        look.pick(Settings.FEED_VIDEOS_UNDER_BAR, "none");
        layOut();
        assertEquals(Color.BLACK, barCorner());
    }

    private int barCorner() {
        View preview = look.preview();
        Bitmap drawn = Bitmap.createBitmap(preview.getWidth(), preview.getHeight(), Bitmap.Config.ARGB_8888);
        preview.draw(new Canvas(drawn));
        return drawn.getPixel(1, preview.getHeight() - 2);
    }

    /** The rows' pictures moved here with them. {@link SettingPicturesTest} leaves these out. */
    static final List<String> PICTURED = Collections.unmodifiableList(Arrays.asList("hide_tab_badges", "bottom_bar_height",
            "hide_bottom_tab_labels", "collapse_bottom_bar", "hide_bottom_bar_line", "feed_videos_under_bar",
            "see_through_bottom_bar", "glass_bar_height", "glass_bar_width"));

    @Test public void theRowsKeepTheirHelpAndPictures() {
        for (String key : PICTURED) {
            look.setStyle(key.startsWith("glass_") ? BottomBarLookView.FLOATING
                    : "feed_videos_under_bar".equals(key) ? BottomBarLookView.SEE_THROUGH : BottomBarLookView.TIKTOK);
            layOut();
            View control = look.findViewWithTag(key);
            TextView title;
            if (control instanceof SeekBar || control instanceof Switch) {
                ViewGroup line = control instanceof SeekBar
                        ? (ViewGroup) ((ViewGroup) control.getParent()).getChildAt(0) : (ViewGroup) control.getParent();
                title = (TextView) ((ViewGroup) line.getChildAt(0)).getChildAt(0);
            } else if (control instanceof TextView) {
                // A heading over tiles, Bar style, wears the "?" itself.
                title = (TextView) control;
            } else {
                title = (TextView) ((ViewGroup) ((ViewGroup) control).getChildAt(0)).getChildAt(0);
            }
            long now = SystemClock.uptimeMillis();
            for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                MotionEvent tap = MotionEvent.obtain(now, now, action, title.getWidth() - 4, title.getHeight() / 2f, 0);
                title.dispatchTouchEvent(tap);
                tap.recycle();
            }
            idle();
            Dialog help = ShadowDialog.getLatestDialog();
            assertTrue(key + "'s question mark opened nothing", help != screen && help.isShowing());
            assertNotNull(key + "'s picture", RowMarks.picture((AlertDialog) help));
            help.dismiss();
        }
    }

    @Test public void theSearchFindsWhatIsOnTheScreen() {
        assertTrue(row.labels().containsAll(Arrays.asList("Bar style", "Glass", "Pill height", "Bottom bar icons",
                "Bottom bar height", "Hide the bottom tab names", "Pages under the bar", "Haptic style")));
    }

    /** A search result for a moved setting opens the editor on its tab, wherever it was left. */
    @Test public void aSearchResultOpensTheEditorAtItsRow() {
        java.util.Map<String, BottomBarEditorPreference.Place> places = row.places();
        assertEquals("Bottom bar height", places.get(Settings.BOTTOM_BAR_HEIGHT.key).title);
        assertEquals("Glass lens on the current tab", places.get(Settings.GLASS_TAB_LENS.key).title);
        assertEquals("Menu on a held bottom tab", places.get(Settings.TAB_HOLD_MENU.key).title);
        assertEquals("Block new bottom tabs", places.get(Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.key).title);
        assertFalse("Feed screen keeps its Pill corners row", places.containsKey(Settings.GLASS_CORNERS.key));

        tab("Modify bottom bar").performClick();
        row.openAt(Settings.GLASS_TAB_LENS.key);
        layOut();
        assertTrue("on Appearance", look.isShown());
        row.openAt(Settings.TAB_HOLD_MENU.key);
        layOut();
        assertTrue("on Modify", row.editorForTests().isShown());
        assertFalse(look.isShown());

        screen.dismiss();
        idle();
        row.openAt(Settings.BOTTOM_BAR_HEIGHT.key);
        look = row.lookForTests();
        screen = (AlertDialog) row.getDialog();
        layOut();
        assertTrue("it opened again", screen.isShowing());
        assertTrue(look.findViewWithTag(Settings.BOTTOM_BAR_HEIGHT.key).isShown());
    }

    private void assertShown(Setting<?>... settings) {
        layOut();
        for (Setting<?> setting : settings) assertTrue(setting.key + " isn't there", shown(setting));
    }

    private void assertHidden(Setting<?>... settings) {
        layOut();
        for (Setting<?> setting : settings) assertFalse(setting.key + " does nothing here", shown(setting));
    }

    private boolean shown(Setting<?> setting) {
        View control = look.findViewWithTag(setting.key);
        return control != null && control.isShown();
    }

    private View described(String words) {
        ArrayList<View> found = new ArrayList<>();
        look.findViewsWithText(found, words, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for (View view : found) if (words.contentEquals(view.getContentDescription())) return view;
        throw new AssertionError("nothing called " + words);
    }

    private View action(String word) {
        return screen.getButton("Save".equals(word) ? AlertDialog.BUTTON_POSITIVE
                : "Cancel".equals(word) ? AlertDialog.BUTTON_NEGATIVE : AlertDialog.BUTTON_NEUTRAL);
    }

    /** Puts a finger on the middle of tab {@code index} of the five. */
    private void touch(int index, int action) {
        View tab = look.preview().getChildAt(index);
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, (tab.getLeft() + tab.getRight()) / 2f,
                (tab.getTop() + tab.getBottom()) / 2f, 0);
        look.preview().dispatchTouchEvent(event);
        event.recycle();
    }

    private static void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
    }

    private void layOut() {
        idle();
        View decor = screen.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        idle();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
