/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.theme;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** Native primary buttons receive a fresh shape each time TikTok binds the variant. */
public final class ButtonGradient {
    private ButtonGradient() {}

    public static void apply(View button, int variant, int primaryAttr) {
        if (variant != 0 || !SettingsStatus.accentPickEnabled || Utils.getContext() == null) return;
        try {
            Integer end = AccentColors.colorOf(Settings.ACCENT_GRADIENT_END.get());
            if (end == null || !(button.getBackground() instanceof GradientDrawable shape)) return;

            // The theme has already applied the accent, including any custom palette match.
            int start;
            if (Build.VERSION.SDK_INT >= 24) {
                ColorStateList solid = shape.getColor();
                if (solid == null || solid.isStateful()) return;
                start = solid.getDefaultColor();
            } else {
                // Marshmallow has no GradientDrawable.getColor(). Use the same theme token.
                TypedValue value = new TypedValue();
                if (!button.getContext().getTheme().resolveAttribute(primaryAttr, value, true)
                        || value.type < TypedValue.TYPE_FIRST_COLOR_INT
                        || value.type > TypedValue.TYPE_LAST_COLOR_INT) return;
                start = value.data;
            }
            int finish = 0xFF000000 | end;
            if ((start >>> 24) != 255 || start == finish) return;
            int direction = button.isLayoutDirectionResolved() ? button.getLayoutDirection()
                    : button.getResources().getConfiguration().getLayoutDirection();
            shape.mutate();
            shape.setOrientation(direction == View.LAYOUT_DIRECTION_RTL
                    ? GradientDrawable.Orientation.RIGHT_LEFT : GradientDrawable.Orientation.LEFT_RIGHT);
            shape.setColors(new int[] {start, finish});
            if (!button.isLayoutDirectionResolved()) {
                // A button constructed before addView can inherit a different direction.
                button.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View view, int l, int t, int r, int b,
                                                         int oldL, int oldT, int oldR, int oldB) {
                        view.removeOnLayoutChangeListener(this);
                        if (view.getBackground() == shape && view.getLayoutDirection() != direction) {
                            shape.setOrientation(view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                                    ? GradientDrawable.Orientation.RIGHT_LEFT : GradientDrawable.Orientation.LEFT_RIGHT);
                        }
                    }
                });
            }
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not apply the button gradient", failure);
        }
    }
}
