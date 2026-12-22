/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 *
 * Modified for HushPine (PineDrama), 2026, and for Hushfeed (TikTok): TikTok's screens in place of Instagram's, and no app
 * icons, so every part is a plain shape.
 */
package app.morphe.extension.tiktok.settings.preference.pictures;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

/**
 * What a visual setting does, as two small phone sketches side by side: the setting off (or at one
 * end of its choices) and on (or at the other), each with its label under it. The sketches come from
 * {@link Sketches}.
 * <p>
 * Nothing in here knows Hushfeed's settings. The colors come in a {@link Palette} and a sketch that
 * fails is handed to a callback, so the settings side is one small adapter that builds the palette
 * and the strings.
 * <p>
 * Sized in dp, so it scales with the screen's density. In a right-to-left layout the pair is mirrored
 * as a whole: the first frame sits on the right, as its label does, and each sketch reads the other
 * way. Drawing never throws: a sketch that fails is reported once and the whole block hides, so
 * whatever holds it shows without it.
 */
public final class PicturePair extends LinearLayout {
    /** One phone's width, bezel included, in dp. */
    public static final int PHONE_DP = 84;
    /** The most room each half of the pair takes, in dp: a phone and the space round it. */
    public static final int HALF_DP = 112;
    /** The gap between a phone and its label, in dp. */
    static final int LABEL_GAP_DP = 6;

    /**
     * Hears of a sketch that threw. Not Consumer: java.util.function arrived at API 24, and the
     * payload also runs on API 23.
     */
    public interface Failed {
        void failed(Throwable failure);
    }

    /** The colors a picture is drawn in, all opaque. */
    public static final class Palette {
        /** The phone's screen, behind everything a sketch draws. */
        public final int screen;
        /** The phone's bezel round the screen. */
        public final int edge;
        /** Quiet blocks: videos, photos, cards. */
        public final int block;
        /** Quiet bars: the tab bar, a sheet, the band round a bar. */
        public final int bar;
        /** Quiet marks: lines of text, icons, rings, avatars on a block. */
        public final int line;
        /** The part the setting changes. */
        public final int accent;
        /** The labels under the frames. */
        public final int label;

        public Palette(int screen, int edge, int block, int bar, int line, int accent, int label) {
            this.screen = screen | 0xff000000;
            this.edge = edge | 0xff000000;
            this.block = block | 0xff000000;
            this.bar = bar | 0xff000000;
            this.line = line | 0xff000000;
            this.accent = accent | 0xff000000;
            this.label = label | 0xff000000;
        }

        /** [over] laid on [under] at [amount], 0 to 1. */
        public static int blend(int over, int under, float amount) {
            int r = Math.round(Color.red(over) * amount + Color.red(under) * (1 - amount));
            int g = Math.round(Color.green(over) * amount + Color.green(under) * (1 - amount));
            int b = Math.round(Color.blue(over) * amount + Color.blue(under) * (1 - amount));
            return Color.rgb(r, g, b);
        }
    }

    private final Frames frames;
    private final TextView first;
    private final TextView second;

    /**
     * The pair for [sketch] in [palette], [offLabel] under the first frame and [onLabel] under the
     * second, read by a screen reader as [description]. [failed] hears of a sketch that throws, once.
     */
    public PicturePair(Context context, Sketches.Sketch sketch, Palette palette,
            CharSequence offLabel, CharSequence onLabel, CharSequence description,
            @Nullable Failed failed) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        // One stop for a screen reader: the description says both frames and their labels.
        setContentDescription(description);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (Build.VERSION.SDK_INT >= 28) setScreenReaderFocusable(true);
        frames = new Frames(context, sketch, palette, failed);
        frames.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addView(frames, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(HORIZONTAL);
        labels.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        first = label(context, offLabel, palette.label);
        second = label(context, onLabel, palette.label);
        labels.addView(first, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        labels.addView(second, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LayoutParams under = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        under.topMargin = dp(context, LABEL_GAP_DP);
        addView(labels, under);
    }

    private static TextView label(Context context, CharSequence text, int color) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextColor(color);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        label.setGravity(Gravity.CENTER);
        return label;
    }

    /** The label under the first frame and the one under the second, for the tests. */
    public TextView firstLabel() {
        return first;
    }

    public TextView secondLabel() {
        return second;
    }

    /** The view that draws the two frames, for the tests. */
    public View frames() {
        return frames;
    }

    /** Whether its sketch threw, which hides the pair. */
    public boolean failed() {
        return frames.failed;
    }

    /** No wider than two halves, centered by whatever holds it, so the labels stay under their phones. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int most = dp(getContext(), HALF_DP * 2);
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED || MeasureSpec.getSize(widthSpec) > most) {
            widthSpec = MeasureSpec.makeMeasureSpec(most, MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    /**
     * Draws [sketch]'s frame, the setting [on] or off, as a whole phone filling [bounds]'s width, in
     * [palette]. For the frames view and the tests; it throws what the sketch throws.
     */
    public static void drawPhone(Canvas canvas, RectF bounds, Sketches.Sketch sketch, boolean on, Palette palette) {
        Phone phone = new Phone(canvas, bounds, palette);
        int saved = canvas.save();
        try {
            phone.body();
            sketch.drawer.draw(phone, on);
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    /** A phone's height for [width], bezel included. */
    public static float phoneHeight(float width) {
        return width * Phone.OUTER_HEIGHT / Phone.OUTER_WIDTH;
    }

    /** The two phones, each centered in its half of the width. */
    static final class Frames extends View {
        private final Sketches.Sketch sketch;
        private final Palette palette;
        @Nullable private final Failed failedHere;
        private final RectF phone = new RectF();
        boolean failed;

        Frames(Context context, Sketches.Sketch sketch, Palette palette, @Nullable Failed failed) {
            super(context);
            this.sketch = sketch;
            this.palette = palette;
            this.failedHere = failed;
        }

        private float phoneWidth(int width) {
            float half = width / 2f;
            return Math.max(0, Math.min(dp(getContext(), PHONE_DP), half - dp(getContext(), 8)));
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) width = dp(getContext(), HALF_DP * 2);
            setMeasuredDimension(width, Math.round(phoneHeight(phoneWidth(width))));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (failed) return;
            float wide = phoneWidth(getWidth());
            if (wide <= 0) return;
            int saved = canvas.save();
            try {
                // Right to left mirrors the pair: Off on the right, as its label is, and each sketch turned round.
                if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) canvas.scale(-1, 1, getWidth() / 2f, 0);
                float half = getWidth() / 2f;
                for (int frame = 0; frame < 2; frame++) {
                    float center = half * frame + half / 2f;
                    phone.set(center - wide / 2f, 0, center + wide / 2f, phoneHeight(wide));
                    drawPhone(canvas, phone, sketch, frame == 1, palette);
                }
            } catch (Throwable failure) {
                failed = true;
                if (failedHere != null) failedHere.failed(failure);
                // Hidden after this draw, so the sheet shows the rest without it.
                post(() -> {
                    if (getParent() instanceof View) ((View) getParent()).setVisibility(GONE);
                });
            } finally {
                canvas.restoreToCount(saved);
            }
        }
    }

    /**
     * One phone a sketch draws on. Its screen is {@link #WIDTH} by {@link #HEIGHT} units, whatever
     * size it's drawn at, with (0, 0) at the screen's top left; everything outside the screen is cut
     * off. The shapes below are the whole kit: blocks, lines of text, circles and rings, and the bars
     * of a phone and of TikTok. Each takes its color, so a sketch draws the part its setting
     * changes in {@link #accent} and the rest in the quiet {@link #block}, {@link #bar} and
     * {@link #line}.
     */
    public static final class Phone {
        /** The screen's size, in units. */
        public static final float WIDTH = 84;
        public static final float HEIGHT = 168;
        /** The bezel round the screen, in units. */
        static final float BEZEL = 3;
        static final float OUTER_WIDTH = WIDTH + BEZEL * 2;
        static final float OUTER_HEIGHT = HEIGHT + BEZEL * 2;
        /** The status bar's and the navigation bar's heights, and TikTok's bottom tab bar's. */
        public static final float STATUS = 8;
        public static final float NAVIGATION = 8;
        public static final float TAB_BAR = 12;
        /** The top of TikTok's bottom tab bar, over the navigation bar. */
        public static final float TABS = HEIGHT - NAVIGATION - TAB_BAR;
        /** How many tabs TikTok's bottom bar holds, Create in the middle. */
        public static final int TAB_COUNT = 5;

        public final int screen;
        public final int block;
        public final int bar;
        public final int line;
        public final int accent;
        /** The accent laid faintly on the screen: a changed surface that's still a surface. */
        public final int soft;
        private final Canvas canvas;
        private final RectF outer;
        private final RectF inner = new RectF();
        private final RectF scratch = new RectF();
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Palette palette;
        private final float scale;

        Phone(Canvas canvas, RectF bounds, Palette palette) {
            this.canvas = canvas;
            this.palette = palette;
            scale = bounds.width() / OUTER_WIDTH;
            outer = new RectF(bounds.left, bounds.top, bounds.right, bounds.top + OUTER_HEIGHT * scale);
            screen = palette.screen;
            block = palette.block;
            bar = palette.bar;
            line = palette.line;
            accent = palette.accent;
            soft = Palette.blend(palette.accent, palette.screen, 0.35f);
        }

        /** The bezel and the screen, which everything after is cut to. */
        void body() {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(palette.edge);
            canvas.drawRoundRect(outer, 12 * scale, 12 * scale, paint);
            inner.set(outer.left + BEZEL * scale, outer.top + BEZEL * scale,
                    outer.right - BEZEL * scale, outer.bottom - BEZEL * scale);
            paint.setColor(palette.screen);
            canvas.drawRoundRect(inner, 9 * scale, 9 * scale, paint);
            path.rewind();
            path.addRoundRect(inner, 9 * scale, 9 * scale, Path.Direction.CW);
            canvas.clipPath(path);
        }

        private float x(float units) {
            return inner.left + units * scale;
        }

        private float y(float units) {
            return inner.top + units * scale;
        }

        // The kit's shapes, in screen units.

        /** A block from ([left], [top]) to ([right], [bottom]) with [round] corners. */
        public void rect(float left, float top, float right, float bottom, float round, int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            scratch.set(x(left), y(top), x(right), y(bottom));
            canvas.drawRoundRect(scratch, round * scale, round * scale, paint);
        }

        /** A block whose top corners are [round] and whose bottom ones are square: a sheet. */
        public void sheet(float top, float bottom, float round, int color) {
            rect(0, top, WIDTH, bottom, round, color);
            rect(0, top + round, WIDTH, bottom, 0, color);
        }

        /** The accent laid over what's already drawn from [top] to [bottom], so it shows through. */
        public void tint(float top, float bottom) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor((accent & 0x00ffffff) | 0x66000000);
            canvas.drawRect(x(0), y(top), x(WIDTH), y(bottom), paint);
        }

        /** The screen's color laid over what's drawn from [top] to [bottom]: a dimmed stretch. */
        public void dim(float top, float bottom) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor((screen & 0x00ffffff) | 0xa0000000);
            canvas.drawRect(x(0), y(top), x(WIDTH), y(bottom), paint);
        }

        /** A line of text [wide] long starting at [left], centered on [middle]. */
        public void text(float left, float middle, float wide, int color) {
            rect(left, middle - 1.2f, left + wide, middle + 1.2f, 1.2f, color);
        }

        public void circle(float centerX, float centerY, float radius, int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawCircle(x(centerX), y(centerY), radius * scale, paint);
        }

        /** A ring [thick] wide whose outside is [radius]. */
        public void ring(float centerX, float centerY, float radius, float thick, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(thick * scale);
            paint.setColor(color);
            canvas.drawCircle(x(centerX), y(centerY), (radius - thick / 2f) * scale, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** A soft round glow of [color] on ([centerX], [centerY]) fading out by [radius]: a burst. */
        public void glow(float centerX, float centerY, float radius, int color) {
            int rgb = color & 0x00ffffff;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(x(centerX), y(centerY), radius * scale,
                    new int[]{rgb | 0xd0000000, rgb | 0x80000000, rgb}, new float[]{0, 0.5f, 1},
                    Shader.TileMode.CLAMP));
            try {
                canvas.drawCircle(x(centerX), y(centerY), radius * scale, paint);
            } finally {
                paint.setShader(null);
            }
        }

        /** A rounded outline [thick] wide just inside the block it would be. */
        public void outline(float left, float top, float right, float bottom, float round, float thick, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(thick * scale);
            paint.setColor(color);
            float half = thick / 2f;
            scratch.set(x(left + half), y(top + half), x(right - half), y(bottom - half));
            canvas.drawRoundRect(scratch, round * scale, round * scale, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** A play mark pointing right, [size] tall, centered on ([centerX], [centerY]). */
        public void play(float centerX, float centerY, float size, int color) {
            arrow(centerX, centerY, size, color, false);
        }

        /** The same mark pointing left: back, or the previous video. */
        public void back(float centerX, float centerY, float size, int color) {
            arrow(centerX, centerY, size, color, true);
        }

        private void arrow(float centerX, float centerY, float size, int color, boolean left) {
            float half = size / 2f;
            float lean = left ? -1 : 1;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            path.rewind();
            path.moveTo(x(centerX - half * 0.8f * lean), y(centerY - half));
            path.lineTo(x(centerX + half * 0.9f * lean), y(centerY));
            path.lineTo(x(centerX - half * 0.8f * lean), y(centerY + half));
            path.close();
            canvas.drawPath(path, paint);
        }

        /** An arrowhead [size] across pointing up, centered on ([centerX], [centerY]). */
        public void up(float centerX, float centerY, float size, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(0.8f, size / 4f) * scale);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(color);
            float half = size / 2f;
            path.rewind();
            path.moveTo(x(centerX - half), y(centerY + half * 0.5f));
            path.lineTo(x(centerX), y(centerY - half * 0.5f));
            path.lineTo(x(centerX + half), y(centerY + half * 0.5f));
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeCap(Paint.Cap.BUTT);
        }

        /** A plus [size] across, centered on ([centerX], [centerY]). */
        public void plus(float centerX, float centerY, float size, int color) {
            float half = size / 2f;
            float thick = Math.max(0.7f, size / 5f) / 2f;
            rect(centerX - half, centerY - thick, centerX + half, centerY + thick, thick, color);
            rect(centerX - thick, centerY - half, centerX + thick, centerY + half, thick, color);
        }

        /** A magnifying glass [size] times the usual size, centered on ([centerX], [centerY]). */
        public void magnifier(float centerX, float centerY, float size, int color) {
            ring(centerX - 0.6f * size, centerY - 0.6f * size, 2.2f * size, 0.8f * size, color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.9f * size * scale);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(color);
            canvas.drawLine(x(centerX + 0.9f * size), y(centerY + 0.9f * size), x(centerX + 2.4f * size),
                    y(centerY + 2.4f * size), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeCap(Paint.Cap.BUTT);
        }

        /** A check mark [size] across, centered on ([centerX], [centerY]). */
        public void check(float centerX, float centerY, float size, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(0.8f, size / 4f) * scale);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(color);
            float half = size / 2f;
            path.rewind();
            path.moveTo(x(centerX - half), y(centerY));
            path.lineTo(x(centerX - half * 0.2f), y(centerY + half * 0.7f));
            path.lineTo(x(centerX + half), y(centerY - half * 0.7f));
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeCap(Paint.Cap.BUTT);
        }

        // The phone's own bars.

        /** The status bar's clock and icons across the top, in [marks]. */
        public void statusBar(int marks) {
            text(7, STATUS / 2f, 8, marks);
            circle(66, STATUS / 2f, 1.2f, marks);
            circle(70, STATUS / 2f, 1.2f, marks);
            rect(73, STATUS / 2f - 1.4f, 79, STATUS / 2f + 1.4f, 0.6f, marks);
        }

        /** The navigation bar across the bottom, its gesture line on it. */
        public void navigationBar() {
            rect(0, HEIGHT - NAVIGATION, WIDTH, HEIGHT, 0, screen);
            text(WIDTH / 2f - 13, HEIGHT - NAVIGATION / 2f, 26, line);
        }

        // TikTok's own bars.

        /** The middle of bottom tab [slot] of [count] spread across the screen. */
        public static float tabX(int slot, int count) {
            return WIDTH / count * (slot + 0.5f);
        }

        /**
         * TikTok's bottom tab bar from {@link #TABS}: [count] tabs, Create's wide button in the
         * middle when [create], in [color].
         */
        public void tabBar(int count, boolean create, int color) {
            rect(0, TABS, WIDTH, TABS + TAB_BAR, 0, bar);
            float middle = TABS + TAB_BAR / 2f;
            for (int slot = 0; slot < count; slot++) {
                float center = tabX(slot, count);
                if (create && slot == count / 2) {
                    rect(center - 4.5f, middle - 2.8f, center + 4.5f, middle + 2.8f, 1.6f, color);
                    plus(center, middle, 3, bar);
                } else {
                    circle(center, middle, 1.8f, color);
                }
            }
        }

        /** The usual bottom tab bar: Home, Friends, Create, Inbox and Profile in quiet marks. */
        public void tabBar() {
            tabBar(TAB_COUNT, true, line);
        }

        /** A video from [top] to [bottom]: a quiet block, as a sketch's background. */
        public void video(float top, float bottom) {
            rect(0, top, WIDTH, bottom, 0, block);
        }

        /** A sheet's grab handle centered on [middle]. */
        public void handle(float middle, int color) {
            text(WIDTH / 2f - 5, middle, 10, color);
        }

        /** A row of a list centered on [middle]: a round picture and two lines, in [color]. */
        public void row(float middle, int color) {
            circle(9, middle, 4.5f, color);
            text(17, middle - 2, 30, color);
            text(17, middle + 2.2f, 44, color == line ? block : color);
        }

        /** A screen's title bar on [middle]: a back arrow and a centered title. */
        public void titleBar(float middle) {
            back(6, middle, 4, line);
            text(WIDTH / 2f - 12, middle, 24, line);
        }

        /** A grid of tiles from [top] to [bottom], three across, each a quiet block. */
        public void grid(float top, float bottom) {
            for (float row = top; row < bottom; row += gridTile() * 4 / 3f + 1) {
                for (int column = 0; column < 3; column++) {
                    float left = column * (gridTile() + 1);
                    rect(left, row, left + gridTile(), Math.min(bottom, row + gridTile() * 4 / 3f), 0, block);
                }
            }
        }

        /** A grid tile's width. Tiles run 3:4, as a profile's do. */
        public static float gridTile() {
            return (WIDTH - 2) / 3f;
        }
    }
}
