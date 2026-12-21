/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.theme;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.View;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ButtonGradientTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int START = 0xFF2D7FF9;
    private static final int END = 0xFF8B5CF6;
    private View button;

    @Before public void setUp() {
        button = new View(new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
                android.R.style.Theme_Material_Light));
        SettingsStatus.accentPickEnabled = true;
        Settings.ACCENT_GRADIENT_END.save("#8b5cf6");
    }

    @After public void cleanUp() {
        PausedProcess.set(false);
        Settings.ACCENT_GRADIENT_END.resetToDefault();
        SettingsStatus.accentPickEnabled = false;
    }

    // Each bind supplies a fresh shape whose fill already includes the selected accent.
    private GradientDrawable bind(int variant, int start) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(start);
        shape.setCornerRadius(12f);
        button.setBackground(shape);
        ButtonGradient.apply(button, variant, android.R.attr.colorAccent);
        assertSame(shape, button.getBackground());
        return shape;
    }

    @Test public void primaryUsesTheActualFillAndKeepsTheDisabledShape() {
        button.setEnabled(false);
        button.setAlpha(0.4f);
        GradientDrawable shape = bind(0, START);
        assertArrayEquals(new int[] {START, END}, shape.getColors());
        assertEquals(GradientDrawable.Orientation.LEFT_RIGHT, shape.getOrientation());
        assertEquals(12f, shape.getCornerRadius(), 0f);
        assertEquals(0.4f, button.getAlpha(), 0f);
    }

    @Test public void rebindsPickUpTheNewThemeAndLeaveOtherVariantsAlone() {
        button.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Settings.ACCENT_GRADIENT_END.save("ff8B5CF6");
        GradientDrawable first = bind(0, START);
        assertEquals(GradientDrawable.Orientation.RIGHT_LEFT, first.getOrientation());
        for (int variant : new int[] {-1, 1, 2, 3, 4, 5, 99}) {
            assertEquals(START, bind(variant, START).getColor().getDefaultColor());
        }
        assertArrayEquals(new int[] {0xFFFE2C55, END}, bind(0, 0xFFFE2C55).getColors());
        assertArrayEquals(new int[] {START, END}, first.getColors());
    }

    @Test public void aButtonBoundBeforeAttachmentInheritsItsParentsDirection() {
        android.widget.FrameLayout parent = new android.widget.FrameLayout(button.getContext());
        parent.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable shape = bind(0, START);
        parent.addView(button, 120, 48);
        int exact = View.MeasureSpec.EXACTLY;
        parent.measure(View.MeasureSpec.makeMeasureSpec(120, exact), View.MeasureSpec.makeMeasureSpec(48, exact));
        parent.layout(0, 0, 120, 48);
        assertEquals(View.LAYOUT_DIRECTION_RTL, button.getLayoutDirection());
        assertEquals(GradientDrawable.Orientation.RIGHT_LEFT, shape.getOrientation());
    }

    @Test public void namedPresetAppliesItsExactColor() {
        Settings.ACCENT_GRADIENT_END.save("blue");
        assertArrayEquals(new int[] {END, START}, bind(0, END).getColors());
    }

    @Test public void offInvalidAndPausedAllPreserveTheSolidButton() {
        Settings.ACCENT_GRADIENT_END.resetToDefault();
        assertEquals(START, bind(0, START).getColor().getDefaultColor());
        Settings.ACCENT_GRADIENT_END.save("#008B5CF6");
        assertEquals(START, bind(0, START).getColor().getDefaultColor());
        Settings.ACCENT_GRADIENT_END.save("#8B5CF6");
        SettingsStatus.accentPickEnabled = false;
        assertEquals(START, bind(0, START).getColor().getDefaultColor());
        SettingsStatus.accentPickEnabled = true;
        PausedProcess.set(true);
        assertEquals(START, bind(0, START).getColor().getDefaultColor());
    }

    @Test public void leavesCustomBackgroundsAndStateListsIntact() {
        ColorDrawable custom = new ColorDrawable(START);
        button.setBackground(custom);
        ButtonGradient.apply(button, 0, 0);
        assertSame(custom, button.getBackground());
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(new ColorStateList(new int[][] {{android.R.attr.state_pressed}, {}},
                new int[] {START, END}));
        button.setBackground(shape);
        ButtonGradient.apply(button, 0, 0);
        assertNotNull(shape.getColor());
        assertTrue(shape.getColor().isStateful());
        assertEquals(0x402D7FF9, bind(0, 0x402D7FF9).getColor().getDefaultColor());
    }

    @Test @Config(sdk = 23) public void marshmallowReadsTheSameTokenFromTheButtonsTheme() {
        TypedValue value = new TypedValue();
        assertTrue(button.getContext().getTheme().resolveAttribute(android.R.attr.colorAccent, value, true));
        class Capture extends GradientDrawable {
            int[] applied;
            @Override public void setColors(int[] colors) {
                applied = colors;
                super.setColors(colors);
            }
        }
        Capture shape = new Capture();
        shape.setColor(value.data);
        button.setBackground(shape);
        ButtonGradient.apply(button, 0, android.R.attr.colorAccent);
        assertArrayEquals(new int[] {value.data, END}, shape.applied);
    }
}
