/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * The extra bottom button's mark, drawn in lines like TikTok's tab icons in one color the button
 * takes from the tab beside it: a clock for Watch history, a bell for Activity center, a bookmark
 * for Favorites and a gear for Settings and privacy.
 */
public final class ShortcutGlyph extends Drawable {
    /** The same bookmark on a solid background so it works on any launcher's menu. */
    public static Bitmap collectionsIcon(Context context) {
        ShortcutGlyph mark = new ShortcutGlyph(context, Kind.BOOKMARK, 0xFFFFFFFF);
        int side = mark.getIntrinsicWidth();
        Bitmap image = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
        circle.setColor(0xFF161823);
        canvas.drawCircle(side / 2f, side / 2f, side / 2f, circle);
        mark.setBounds(0, 0, side, side);
        mark.draw(canvas);
        return image;
    }

    /** The first row is for {@link ShortcutBottomTab}, then {@link TabHoldMenu}, {@link VideoBottomButtons} and {@link BottomBarLayout}. */
    enum Kind {
        CLOCK, BELL, BOOKMARK, GEAR,
        PERSON, PEOPLE, FEED, CHECKS, SWITCH, PLUS, REFRESH, IMAGE_SEARCH,
        HEART, BUBBLE, ARROW,
        HOUSE, INBOX, BAG, COMPASS, PLANET
    }

    private final Kind kind;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private final int size;

    ShortcutGlyph(Context context, Kind kind, int color) {
        this.kind = kind;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(SettingsUi.strokePx(context, 2f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        size = SettingsUi.dp(context, 24);
    }

    Kind kind() {
        return kind;
    }

    /** Whether the mark is filled in, as a liked video's heart is. */
    void setFilled(boolean filled) {
        Paint.Style style = filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE;
        if (paint.getStyle() == style) return;
        paint.setStyle(style);
        invalidateSelf();
    }

    boolean isFilled() {
        return paint.getStyle() != Paint.Style.STROKE;
    }

    void setColor(int color) {
        if (paint.getColor() == color) return;
        paint.setColor(color);
        invalidateSelf();
    }

    int getColor() {
        return paint.getColor();
    }

    @Override public int getIntrinsicWidth() {
        return size;
    }

    @Override public int getIntrinsicHeight() {
        return size;
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        float side = Math.min(bounds.width(), bounds.height());
        float left = bounds.exactCenterX() - side / 2f;
        float top = bounds.exactCenterY() - side / 2f;
        float x = left + side / 2f;
        float y = top + side / 2f;
        switch (kind) {
            case CLOCK: {
                float radius = side * 0.36f;
                canvas.drawCircle(x, y, radius, paint);
                canvas.drawLine(x, y, x, y - radius * 0.6f, paint);
                canvas.drawLine(x, y, x + radius * 0.45f, y + radius * 0.3f, paint);
                break;
            }
            case BELL: {
                path.rewind();
                path.moveTo(left + side * 0.2f, top + side * 0.72f);
                path.lineTo(left + side * 0.8f, top + side * 0.72f);
                path.lineTo(left + side * 0.72f, top + side * 0.62f);
                path.lineTo(left + side * 0.72f, top + side * 0.42f);
                oval.set(left + side * 0.28f, top + side * 0.18f, left + side * 0.72f, top + side * 0.62f);
                path.arcTo(oval, 0, -180, false);
                path.lineTo(left + side * 0.28f, top + side * 0.62f);
                path.close();
                canvas.drawPath(path, paint);
                canvas.drawLine(x - side * 0.07f, top + side * 0.84f, x + side * 0.07f, top + side * 0.84f, paint);
                break;
            }
            case BOOKMARK: {
                path.rewind();
                path.moveTo(left + side * 0.28f, top + side * 0.16f);
                path.lineTo(left + side * 0.72f, top + side * 0.16f);
                path.lineTo(left + side * 0.72f, top + side * 0.84f);
                path.lineTo(x, top + side * 0.66f);
                path.lineTo(left + side * 0.28f, top + side * 0.84f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case GEAR: {
                float inner = side * 0.13f;
                float ring = side * 0.26f;
                canvas.drawCircle(x, y, inner, paint);
                canvas.drawCircle(x, y, ring, paint);
                for (int tooth = 0; tooth < 8; tooth++) {
                    double angle = Math.PI / 4 * tooth;
                    float cos = (float) Math.cos(angle);
                    float sin = (float) Math.sin(angle);
                    canvas.drawLine(x + cos * ring, y + sin * ring, x + cos * side * 0.37f, y + sin * side * 0.37f, paint);
                }
                break;
            }
            case PERSON: {
                person(canvas, x, top, side, side * 0.28f);
                break;
            }
            case PEOPLE: {
                person(canvas, left + side * 0.36f, top, side, side * 0.23f);
                oval.set(left + side * 0.56f, top + side * 0.2f, left + side * 0.8f, top + side * 0.44f);
                canvas.drawArc(oval, -100, 200, false, paint);
                oval.set(left + side * 0.46f, top + side * 0.56f, left + side * 0.9f, top + side * 1.04f);
                canvas.drawArc(oval, -70, 70, false, paint);
                break;
            }
            case FEED: {
                oval.set(left + side * 0.24f, top + side * 0.14f, left + side * 0.76f, top + side * 0.86f);
                canvas.drawRoundRect(oval, side * 0.1f, side * 0.1f, paint);
                path.rewind();
                path.moveTo(left + side * 0.43f, top + side * 0.38f);
                path.lineTo(left + side * 0.61f, y);
                path.lineTo(left + side * 0.43f, top + side * 0.62f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case CHECKS: {
                check(canvas, left + side * 0.12f, top, side);
                canvas.drawLine(left + side * 0.52f, top + side * 0.66f, left + side * 0.86f, top + side * 0.32f, paint);
                break;
            }
            case SWITCH: {
                arrow(canvas, left + side * 0.2f, left + side * 0.8f, top + side * 0.36f, side * 0.14f);
                arrow(canvas, left + side * 0.8f, left + side * 0.2f, top + side * 0.64f, side * 0.14f);
                break;
            }
            case PLUS: {
                oval.set(left + side * 0.16f, top + side * 0.16f, left + side * 0.84f, top + side * 0.84f);
                canvas.drawRoundRect(oval, side * 0.18f, side * 0.18f, paint);
                canvas.drawLine(x - side * 0.16f, y, x + side * 0.16f, y, paint);
                canvas.drawLine(x, y - side * 0.16f, x, y + side * 0.16f, paint);
                break;
            }
            case REFRESH: {
                // Most of a circle, open at the upper right, with its arrowhead at the end there.
                float radius = side * 0.32f;
                oval.set(x - radius, y - radius, x + radius, y + radius);
                canvas.drawArc(oval, 0, 315, false, paint);
                float tipX = x + radius * 0.71f;
                float tipY = y - radius * 0.71f;
                canvas.drawLine(tipX, tipY, tipX, tipY - side * 0.17f, paint);
                canvas.drawLine(tipX, tipY, tipX - side * 0.17f, tipY, paint);
                break;
            }
            case HEART: {
                path.rewind();
                path.moveTo(x, top + side * 0.84f);
                path.cubicTo(left + side * 0.3f, top + side * 0.68f, left + side * 0.12f, top + side * 0.52f,
                        left + side * 0.12f, top + side * 0.38f);
                path.cubicTo(left + side * 0.12f, top + side * 0.14f, left + side * 0.4f, top + side * 0.1f,
                        x, top + side * 0.3f);
                path.cubicTo(left + side * 0.6f, top + side * 0.1f, left + side * 0.88f, top + side * 0.14f,
                        left + side * 0.88f, top + side * 0.38f);
                path.cubicTo(left + side * 0.88f, top + side * 0.52f, left + side * 0.7f, top + side * 0.68f,
                        x, top + side * 0.84f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case BUBBLE: {
                // A round bubble with its tail at the lower left, and three dots in it.
                oval.set(left + side * 0.12f, top + side * 0.14f, left + side * 0.88f, top + side * 0.76f);
                path.rewind();
                path.arcTo(oval, 150, 330, true);
                path.lineTo(left + side * 0.26f, top + side * 0.88f);
                path.close();
                canvas.drawPath(path, paint);
                for (int dot = -1; dot <= 1; dot++) {
                    canvas.drawPoint(x + dot * side * 0.17f, top + side * 0.45f, paint);
                }
                break;
            }
            case ARROW: {
                path.rewind();
                path.moveTo(left + side * 0.54f, top + side * 0.18f);
                path.lineTo(left + side * 0.88f, top + side * 0.48f);
                path.lineTo(left + side * 0.54f, top + side * 0.78f);
                path.lineTo(left + side * 0.54f, top + side * 0.6f);
                path.quadTo(left + side * 0.26f, top + side * 0.58f, left + side * 0.12f, top + side * 0.82f);
                path.quadTo(left + side * 0.16f, top + side * 0.4f, left + side * 0.54f, top + side * 0.36f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case HOUSE: {
                path.rewind();
                path.moveTo(left + side * 0.16f, top + side * 0.46f);
                path.lineTo(x, top + side * 0.16f);
                path.lineTo(left + side * 0.84f, top + side * 0.46f);
                path.lineTo(left + side * 0.84f, top + side * 0.84f);
                path.lineTo(left + side * 0.16f, top + side * 0.84f);
                path.close();
                canvas.drawPath(path, paint);
                canvas.drawLine(x, top + side * 0.62f, x, top + side * 0.84f, paint);
                break;
            }
            case INBOX: {
                oval.set(left + side * 0.14f, top + side * 0.18f, left + side * 0.86f, top + side * 0.74f);
                path.rewind();
                path.addRoundRect(oval, side * 0.14f, side * 0.14f, Path.Direction.CW);
                canvas.drawPath(path, paint);
                canvas.drawLine(left + side * 0.42f, top + side * 0.74f, x, top + side * 0.86f, paint);
                canvas.drawLine(x, top + side * 0.86f, left + side * 0.58f, top + side * 0.74f, paint);
                canvas.drawLine(left + side * 0.34f, top + side * 0.46f, left + side * 0.66f, top + side * 0.46f, paint);
                break;
            }
            case BAG: {
                path.rewind();
                path.moveTo(left + side * 0.22f, top + side * 0.34f);
                path.lineTo(left + side * 0.78f, top + side * 0.34f);
                path.lineTo(left + side * 0.84f, top + side * 0.86f);
                path.lineTo(left + side * 0.16f, top + side * 0.86f);
                path.close();
                canvas.drawPath(path, paint);
                oval.set(left + side * 0.36f, top + side * 0.12f, left + side * 0.64f, top + side * 0.56f);
                canvas.drawArc(oval, 180, 180, false, paint);
                break;
            }
            case COMPASS: {
                canvas.drawCircle(x, y, side * 0.37f, paint);
                path.rewind();
                path.moveTo(left + side * 0.66f, top + side * 0.34f);
                path.lineTo(left + side * 0.56f, top + side * 0.56f);
                path.lineTo(left + side * 0.34f, top + side * 0.66f);
                path.lineTo(left + side * 0.44f, top + side * 0.44f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case PLANET: {
                canvas.drawCircle(x, y, side * 0.26f, paint);
                canvas.save();
                canvas.rotate(-25, x, y);
                oval.set(x - side * 0.44f, y - side * 0.13f, x + side * 0.44f, y + side * 0.13f);
                canvas.drawArc(oval, -35, 250, false, paint);
                canvas.restore();
                break;
            }
            case IMAGE_SEARCH: {
                // A viewfinder's four corners around a magnifying glass.
                float edge = side * 0.36f;
                float arm = side * 0.14f;
                for (int corner = 0; corner < 4; corner++) {
                    float cornerX = corner % 2 == 0 ? x - edge : x + edge;
                    float cornerY = corner < 2 ? y - edge : y + edge;
                    canvas.drawLine(cornerX, cornerY, cornerX + (corner % 2 == 0 ? arm : -arm), cornerY, paint);
                    canvas.drawLine(cornerX, cornerY, cornerX, cornerY + (corner < 2 ? arm : -arm), paint);
                }
                float lens = side * 0.14f;
                canvas.drawCircle(x - side * 0.03f, y - side * 0.03f, lens, paint);
                canvas.drawLine(x + side * 0.08f, y + side * 0.08f, x + side * 0.18f, y + side * 0.18f, paint);
                break;
            }
        }
    }

    /** A head over shoulders [reach] wide each way of [x]. */
    private void person(Canvas canvas, float x, float top, float side, float reach) {
        canvas.drawCircle(x, top + side * 0.32f, side * 0.14f, paint);
        oval.set(x - reach, top + side * 0.56f, x + reach, top + side * 1.04f);
        canvas.drawArc(oval, 180, 180, false, paint);
    }

    private void check(Canvas canvas, float from, float top, float side) {
        path.rewind();
        path.moveTo(from, top + side * 0.5f);
        path.lineTo(from + side * 0.16f, top + side * 0.66f);
        path.lineTo(from + side * 0.5f, top + side * 0.32f);
        canvas.drawPath(path, paint);
    }

    private void arrow(Canvas canvas, float from, float to, float y, float head) {
        float back = to > from ? to - head : to + head;
        canvas.drawLine(from, y, to, y, paint);
        canvas.drawLine(to, y, back, y - head, paint);
        canvas.drawLine(to, y, back, y + head, paint);
    }

    @Override public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
