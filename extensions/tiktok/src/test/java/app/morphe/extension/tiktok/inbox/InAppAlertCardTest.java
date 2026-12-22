package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.Utils;

/** Issue #758: a white in-app alert card under text made for a dark one, and its corners. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "xhdpi")
public class InAppAlertCardTest {
    private static final int SURFACE = android.R.attr.colorBackground;

    @Before public void setup() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @Test public void theCardTakesItsOwnThemesColor() {
        // White is what TikTok's background falls back to when it finds no page to ask.
        ShapeDrawable shape = shape(Color.WHITE);
        Context dark = themed(android.R.style.Theme_Material);
        InAppAlertCard.paint(card(shape), new FrameLayout(dark), SURFACE);
        assertEquals(color(dark), shape.getPaint().getColor());
        assertNotEquals("the dark theme's surface isn't white", Color.WHITE, shape.getPaint().getColor());

        Context light = themed(android.R.style.Theme_Material_Light);
        shape = shape(color(dark));
        InAppAlertCard.paint(card(shape), new FrameLayout(light), SURFACE);
        assertEquals("a light app gets the light card", color(light), shape.getPaint().getColor());
    }

    @Test public void theCardKeepsItsShadow() {
        ShapeDrawable shape = shape(Color.WHITE);
        shape.getPaint().setAlpha(255);
        shape.getPaint().setShadowLayer(12, 0, 2, 0x1F000000);
        InAppAlertCard.paint(card(shape), new FrameLayout(themed(android.R.style.Theme_Material)), SURFACE);
        assertEquals(12f, org.robolectric.Shadows.shadowOf(shape.getPaint()).getShadowRadius(), 0f);
    }

    @Test public void aColorTheThemeHasNotGotLeavesTikToksCard() {
        ShapeDrawable shape = shape(Color.WHITE);
        Context dark = themed(android.R.style.Theme_Material);
        InAppAlertCard.paint(card(shape), new FrameLayout(dark), 0x7f0603ef);
        assertEquals(Color.WHITE, shape.getPaint().getColor());
        InAppAlertCard.paint(card(shape), new FrameLayout(dark), android.R.attr.textAppearance);
        assertEquals("not a color", Color.WHITE, shape.getPaint().getColor());
        InAppAlertCard.paint(card(shape), null, SURFACE);
        InAppAlertCard.paint(null, new FrameLayout(dark), SURFACE);
        assertEquals(Color.WHITE, shape.getPaint().getColor());
    }

    @Test public void theCornersAreAtLeast16Dp() {
        float density = Resources.getSystem().getDisplayMetrics().density;
        assertEquals(16 * density, InAppAlertCard.radius(12 * density), 0f);
        assertEquals(16 * density, InAppAlertCard.radius(0), 0f);
        assertEquals("a rounder card TikTok asks for stays", 24 * density, InAppAlertCard.radius(24 * density), 0f);
    }

    private static Context themed(int style) {
        return new ContextThemeWrapper(RuntimeEnvironment.getApplication(), style);
    }

    private static int color(Context context) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(SURFACE, value, true);
        return value.data;
    }

    private static ShapeDrawable shape(int color) {
        ShapeDrawable shape = new ShapeDrawable();
        shape.getPaint().setColor(color);
        return shape;
    }

    private static LayerDrawable card(ShapeDrawable shape) {
        return new LayerDrawable(new Drawable[] {shape});
    }
}
