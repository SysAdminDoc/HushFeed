/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The symbols of the Record, Auto tap and Hushfeed menu rows in a LIVE's menu (#359, #554): a
 * solid record dot, a small dot with short rays around it for a tap, and three dots in a row for
 * the menu, as on the small window's button. LIVE recording quality already uses a ring with a
 * dot in it, so none looks like that row.
 */
public final class LiveButtonGlyphDrawable extends Drawable {
    private static final int RECORD = 0;
    private static final int AUTO_TAP = 1;
    private static final int MENU = 2;
    private static final float RECORD_RADIUS = 0.26f;
    private static final float TAP_RADIUS = 0.11f;
    private static final float RAY_FROM = 0.2f;
    private static final float RAY_TO = 0.33f;
    private static final int RAYS = 8;
    private static final float DOT_RADIUS = 0.08f;
    private static final float DOT_GAP = 0.25f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int kind;

    private LiveButtonGlyphDrawable(int color, float strokeWidthPx, int kind) {
        this.kind = kind;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(strokeWidthPx);
        line.setColor(color);
    }

    static Drawable forRecord(int color, float strokeWidthPx) {
        return new LiveButtonGlyphDrawable(color, strokeWidthPx, RECORD);
    }

    static Drawable forAutoTap(int color, float strokeWidthPx) {
        return new LiveButtonGlyphDrawable(color, strokeWidthPx, AUTO_TAP);
    }

    static Drawable forMenu(int color, float strokeWidthPx) {
        return new LiveButtonGlyphDrawable(color, strokeWidthPx, MENU);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) {
            return;
        }
        float size = Math.min(bounds.width(), bounds.height());
        float x = bounds.exactCenterX();
        float y = bounds.exactCenterY();
        if (kind == RECORD) {
            canvas.drawCircle(x, y, size * RECORD_RADIUS, fill);
            return;
        }
        if (kind == MENU) {
            for (int i = -1; i <= 1; i++) canvas.drawCircle(x + i * size * DOT_GAP, y, size * DOT_RADIUS, fill);
            return;
        }
        canvas.drawCircle(x, y, size * TAP_RADIUS, fill);
        for (int i = 0; i < RAYS; i++) {
            double angle = 2 * Math.PI * i / RAYS;
            float dx = (float) Math.cos(angle) * size;
            float dy = (float) Math.sin(angle) * size;
            canvas.drawLine(x + dx * RAY_FROM, y + dy * RAY_FROM, x + dx * RAY_TO, y + dy * RAY_TO, line);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        line.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        fill.setColorFilter(colorFilter);
        line.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
