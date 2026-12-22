/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;

/**
 * The card behind TikTok's in-app alerts ("sent you a message" and the rest), in the app's theme (#758).
 *
 * <p>TikTok reads the card's color from the page on top when the alert is built, and paints the card
 * white when there's no such page or its theme hasn't got the color. The alert's text reads its own
 * color from the alert, so in dark mode that left near-white text on a white card. The patch calls
 * {@link #paint} once the background is built, and it reads the same color from the card itself.
 * The corners go through {@link #radius}, which holds them to the 16 dp TikTok's menus and sheets have.
 */
public final class InAppAlertCard {
    static final String HOOK_FAMILY = "in-app alert card";
    /** The corner TikTok's popover menus and bottom sheets use for the same surface. */
    static final float CORNER_DP = 16f;

    private InAppAlertCard() {
    }

    public static void paint(@Nullable LayerDrawable background, @Nullable View card, int colorAttribute) {
        try {
            if (background == null || card == null) return;
            Integer color = themeColor(card.getContext(), colorAttribute);
            if (color == null) return;
            for (int i = 0; i < background.getNumberOfLayers(); i++) {
                Drawable layer = background.getDrawable(i);
                if (!(layer instanceof ShapeDrawable)) continue;
                Paint paint = ((ShapeDrawable) layer).getPaint();
                int stock = paint.getColor();
                if (stock == color) continue;
                paint.setColor(color);
                Logger.printDebug(() -> "In-app alert card: " + Integer.toHexString(stock) + " to " + Integer.toHexString(color));
            }
            HookStatus.bound(HOOK_FAMILY, "color");
        } catch (Throwable ex) {
            HookStatus.threw(HOOK_FAMILY, "color", ex);
            Logger.printException(() -> "In-app alert card color failed", ex);
        }
    }

    /** The card's radius in pixels: TikTok's, or 16 dp when TikTok's is smaller. */
    public static float radius(float stock) {
        try {
            return Math.max(stock, CORNER_DP * Resources.getSystem().getDisplayMetrics().density);
        } catch (Throwable ex) {
            HookStatus.threw(HOOK_FAMILY, "corners", ex);
            return stock;
        }
    }

    @Nullable
    private static Integer themeColor(@Nullable Context context, int attribute) {
        if (context == null) return null;
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(attribute, value, true)) return null;
        boolean plain = value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT;
        return plain ? value.data : null;
    }
}
