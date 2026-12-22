/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FeedTabLabelsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    // The top tab and the sliding strip that draws its underline in 48.3.3.
    public static class Tab extends LinearLayout {
        final TextView label;

        Tab(Context context, String name) {
            super(context);
            setClickable(true);
            setGravity(Gravity.CENTER);
            label = new TextView(context);
            label.setGravity(Gravity.CENTER);
            label.setText(name);
            addView(label);
        }

        public TextView getCustomTextView() { return label; }
    }

    public static class Slider extends LinearLayout {
        final Paint line = new Paint();

        Slider(Context context) { super(context); }

        public Paint getMSelectedIndicatorPaint() { return line; }
    }

    private ActivityController<Activity> owner;
    private HorizontalScrollView strip;
    private Slider slider;
    private boolean navigation;

    @Before public void setUp() {
        PausedProcess.set(false);
        navigation = SettingsStatus.feedNavigationEnabled;
        SettingsStatus.enableFeedNavigation();
        Settings.HIDE_FEED_TAB_STRIP.resetToDefault();
        ForYouTabSettingsShortcut.resetForTests();
        owner = Robolectric.buildActivity(Activity.class).setup().visible();
        strip = new HorizontalScrollView(owner.get());
        slider = new Slider(owner.get());
        strip.addView(slider);
        owner.get().setContentView(strip);
        NavigationTabsFilter.installLoneForYouHeaderHider(strip);
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        Settings.BLACK_FEED_NAMES.resetToDefault();
        Settings.FOR_YOU_TAB_NAME.resetToDefault();
        Settings.FOLLOWING_TAB_NAME.resetToDefault();
        Settings.HIDE_FEED_TAB_UNDERLINE.resetToDefault();
        SettingsStatus.feedNavigationEnabled = navigation;
        ForYouTabSettingsShortcut.resetForTests();
        owner.pause().stop().destroy();
    }

    private void names(String hot, String follow) {
        Settings.FOR_YOU_TAB_NAME.save(hot);
        Settings.FOLLOWING_TAB_NAME.save(follow);
    }

    private void hide(boolean hidden) {
        Settings.HIDE_FEED_TAB_UNDERLINE.save(hidden);
    }

    private Tab bind(String title, String tag) {
        Tab tab = new Tab(owner.get(), title);
        ForYouTabSettingsShortcut.onTopTab(tab, tag);
        slider.addView(tab, 180, 96);
        return tab;
    }

    private void frame() {
        NavigationTabsFilter.refreshTopTabStrips();
        ShadowLooper.idleMainLooper();
        strip.getViewTreeObserver().dispatchOnPreDraw();
    }

    @Test public void shortLabelsKeepTheNativeFontAndCenterAndHoldStillOpensSettings() {
        names("  Y  ", "My feed");
        Tab hot = new Tab(owner.get(), "Para ti");
        hot.label.setTypeface(Typeface.SERIF);
        hot.setContentDescription("Video feed");
        ForYouTabSettingsShortcut.onTopTab(hot, "homepage_hot");
        slider.addView(hot, 180, 96);
        Tab follow = bind("Siguiendo", "homepage_follow");
        Tab shop = bind("For You", "homepage_shop");
        frame();

        assertEquals("Y", hot.label.getText().toString());
        assertEquals("My feed", follow.label.getText().toString());
        assertEquals("For You", shop.label.getText().toString());
        assertSame(Typeface.SERIF, hot.label.getTypeface());
        assertEquals("Video feed", hot.getContentDescription());
        assertTrue(ForYouTabSettingsShortcut.opensSettingsNow());
        assertTrue(hot.getWidth() > 0 && hot.label.getWidth() > 0);
        assertEquals(hot.getWidth() / 2f, (hot.label.getLeft() + hot.label.getRight()) / 2f, 1f);
    }

    @Test public void changingTagBeforeTheNativeTitleArrivesReturnsTheOriginal() {
        names("X", "");
        Tab tab = bind("For You", "HOT");
        frame();
        assertEquals("X", tab.label.getText().toString());
        ForYouTabSettingsShortcut.onTopTab(tab, "MALL");
        frame();
        assertEquals("For You", tab.label.getText().toString());
    }

    @Test public void detachedTabReturnsItsColorsAndNameAndCanReattach() {
        names("X", "");
        Settings.BLACK_FEED_NAMES.save(true);
        Tab tab = new Tab(owner.get(), "For You");
        tab.label.setTextColor(Color.BLUE);
        ForYouTabSettingsShortcut.onTopTab(tab, "HOT");
        slider.addView(tab);
        frame();
        slider.removeView(tab);
        assertEquals("For You", tab.label.getText().toString());
        assertEquals(Color.BLUE, tab.label.getCurrentTextColor());
        slider.addView(tab);
        frame();
        assertEquals("X", tab.label.getText().toString());
        assertEquals(Color.BLACK, tab.label.getCurrentTextColor());
    }

    @Test public void rebindingDuringDrawCannotBringBackThePreviousTabName() {
        names("X", "");
        Tab tab = new Tab(owner.get(), "For You");
        android.view.ViewTreeObserver.OnPreDrawListener rebind = () -> {
            tab.label.setText("Shop");
            ForYouTabSettingsShortcut.onTopTab(tab, "MALL");
            return true;
        };
        strip.getViewTreeObserver().addOnPreDrawListener(rebind);
        ForYouTabSettingsShortcut.onTopTab(tab, "HOT");
        slider.addView(tab);
        strip.getViewTreeObserver().dispatchOnPreDraw();
        strip.getViewTreeObserver().removeOnPreDrawListener(rebind);
        assertEquals("Shop", tab.label.getText().toString());
    }

    @Test public void nativeTitleRewriteDuringBindingSurvivesReuse() {
        names("X", "");
        Tab tab = new Tab(owner.get(), "For You");
        tab.label.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable text) {
                if ("X".contentEquals(text)) tab.label.setText("Following");
            }
        });
        ForYouTabSettingsShortcut.onTopTab(tab, "HOT");
        ForYouTabSettingsShortcut.onTopTab(tab, "MALL");
        assertEquals("Following", tab.label.getText().toString());
    }

    @Test public void copiedTitleIsNowNativeEvenWhenItHasTheSameLetters() {
        names("X", "");
        Tab tab = bind("For You", "HOT");
        frame();
        tab.label.setText(new android.text.SpannableString(tab.label.getText()));
        ForYouTabSettingsShortcut.onTopTab(tab, "MALL");
        assertEquals("X", tab.label.getText().toString());
    }

    @Test public void copiedTitleWithAnAppendedSuffixComesBackOnPause() {
        names("X", "");
        Tab tab = bind("For You", "HOT");
        frame();
        tab.label.setText(new android.text.SpannableStringBuilder(tab.label.getText()).append(" Live"));
        frame();
        assertEquals("X", tab.label.getText().toString());
        PausedProcess.set(true);
        frame();
        assertEquals("X Live", tab.label.getText().toString());
    }

    @Test public void nativeTitleObserversAfterUsReceiveEveryWrite() {
        names("X", "");
        Tab tab = bind("For You", "HOT");
        frame();
        StringBuilder seen = new StringBuilder();
        tab.label.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable text) { seen.append(text); }
        });
        tab.label.setText("Updated");
        assertEquals("Updated", seen.toString());
        frame();
        assertEquals("UpdatedX", seen.toString());
        PausedProcess.set(true);
        frame();
        assertEquals("UpdatedXUpdated", seen.toString());
    }

    @Test public void reusedTabCanHaveTheSameNameAsTheOldOverride() {
        names("Following", "");
        Tab tab = bind("For You", "HOT");
        frame();
        assertEquals("Following", tab.label.getText().toString());
        tab.label.setText("Following");
        ForYouTabSettingsShortcut.onTopTab(tab, "homepage_following");
        frame();
        assertEquals("Following", tab.label.getText().toString());
    }

    @Test public void blackFeedNamesKeepSelectionAndRestoreTheNativeColor() {
        Tab tab = bind("For You", "HOT");
        Tab follow = bind("Following", "FOLLOWING");
        Tab other = bind("Other", "MALL");
        tab.label.setTextColor(Color.YELLOW);
        follow.label.setTextColor(Color.GREEN);
        other.label.setTextColor(Color.WHITE);
        android.content.res.ColorStateList nativeColors = tab.label.getTextColors();
        tab.label.setSelected(true);
        Settings.BLACK_FEED_NAMES.save(true);
        frame();
        assertEquals(Color.BLACK, tab.label.getCurrentTextColor());
        assertEquals(Color.BLACK, follow.label.getCurrentTextColor());
        assertTrue(tab.label.isSelected());
        assertEquals(Color.WHITE, other.label.getCurrentTextColor());
        PausedProcess.set(true);
        frame();
        assertSame(nativeColors, tab.label.getTextColors());
        PausedProcess.set(false);
        frame();
        Settings.BLACK_FEED_NAMES.resetToDefault();
        frame();
        assertEquals(Color.GREEN, follow.label.getCurrentTextColor());
    }

    @Test public void rebindingAndPauseGiveBackTheLatestNativeName() {
        names("X", "People");
        Tab tab = bind("For You", "HOT");
        frame();
        assertEquals("X", tab.label.getText().toString());
        tab.label.setText("Pour toi");
        frame();
        assertEquals("X", tab.label.getText().toString());
        PausedProcess.set(true);
        frame();
        assertEquals("Pour toi", tab.label.getText().toString());
        PausedProcess.set(false);
        tab.label.setText("Abonnements");
        ForYouTabSettingsShortcut.onTopTab(tab, "homepage_following");
        frame();
        assertEquals("People", tab.label.getText().toString());
        names("X", "   ");
        frame();
        assertEquals("Abonnements", tab.label.getText().toString());
        names("X", "People");
        frame();
        tab.label.setText("Shop");
        ForYouTabSettingsShortcut.onTopTab(tab, "MALL");
        frame();
        assertEquals("Shop", tab.label.getText().toString());
    }

    @Test public void onlyTheUnderlineDisappearsAndNativeAnimationsStillOwnItsAlpha() {
        ColorFilter nativeFilter = new PorterDuffColorFilter(Color.RED, PorterDuff.Mode.SRC_IN);
        slider.line.setColorFilter(nativeFilter);
        Tab tab = bind("Following", "FOLLOWING");
        frame();
        assertSame(nativeFilter, slider.line.getColorFilter());
        hide(true);
        frame();
        assertNotSame(nativeFilter, slider.line.getColorFilter());
        assertEquals(View.VISIBLE, strip.getVisibility());
        assertEquals("Following", tab.label.getText().toString());
        slider.line.setAlpha(79);
        PausedProcess.set(true);
        frame();
        assertSame(nativeFilter, slider.line.getColorFilter());
        assertEquals(79, slider.line.getAlpha());
        PausedProcess.set(false);
        frame();
        assertNotSame(nativeFilter, slider.line.getColorFilter());
        hide(false);
        frame();
        assertSame(nativeFilter, slider.line.getColorFilter());
        assertEquals(79, slider.line.getAlpha());
    }
}
