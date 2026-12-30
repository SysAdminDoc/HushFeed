/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/**
 * The bottom bar over a made-up video, in a look that isn't saved yet. {@link SeeThroughBottomBar}
 * draws from the saved settings, so this paints the same shapes from its sizes and colors.
 */
public final class BottomBarPicture {
    /** A bar's look. The words are the ones the settings save. */
    public static final class Look {
        public boolean seeThrough, floating, glass, blur, edgeLight, hidesLine;
        /** The video ends at the bar's top, with black behind the bar. */
        public boolean videoStops;
        /** The glass swells and lights up under a held finger. */
        public boolean moves;
        public String pillHeight = "standard", pillWidth = "standard", corners = "round", opacity = "standard", blurStrength = "standard";
    }

    private static final int[] SKY = {0xFF1F5A78, 0xFF3C8D7A, 0xFFE0A555, 0xFFC24A5E};
    private static final int SHADE = 0x80000000;
    private static final int LINE = 0x29FFFFFF;

    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path clip = new Path();
    private final RectF box = new RectF();
    private final GlassEdgeLight edgeLight = new GlassEdgeLight();
    private Bitmap video;
    private Bitmap blurred;
    private String blurredBy;
    private final GlassLens magnifier = new GlassLens();
    private final RectF tabBox = new RectF();
    private float lensCorner;

    public BottomBarPicture(float density) {
        this.density = density;
    }

    /** Where the tabs go: on the pill, or along the whole bar. */
    public void tabRoom(Rect bar, Look look, Rect out) {
        out.set(bar);
        if (!look.floating) return;
        SeeThroughBottomBar.pillBounds(bar, density, look.pillHeight, look.pillWidth, out);
        int inner = Math.round(SeeThroughBottomBar.TAB_INNER_DP * density);
        out.inset(inner, 0);
    }

    /** The highlight's place behind a tab spanning {@code tab}. */
    public boolean highlight(RectF tab, int tabs, Rect bar, Look look, RectF out) {
        if (!SeeThroughBottomBar.lensSpan(tab, area(bar, look), tabs, density, out)) return false;
        lensCorner = SeeThroughBottomBar.cornerPx(look.corners, true, out.height(), density);
        return true;
    }

    private Rect area(Rect bar, Look look) {
        Rect area = new Rect(bar);
        if (look.floating) SeeThroughBottomBar.pillBounds(bar, density, look.pillHeight, look.pillWidth, area);
        return area;
    }

    /** How long a press takes to swell, and to wobble back. */
    public static long pressMs(boolean held) {
        return held ? SeeThroughBottomBar.LIQUID_PRESS_MS : SeeThroughBottomBar.LIQUID_RELEASE_MS;
    }

    /** How pressed the glass is {@code elapsed} ms after a finger went down or let go, 0 to 1. */
    public static float press(long elapsed, boolean held, float from) {
        return SeeThroughBottomBar.liquidPress(elapsed, held, from);
    }

    /** Grows {@code lens} by its slide's {@code swell} and a finger's {@code press}. */
    public void swell(RectF lens, Look look, float swell, float press) {
        float size = SeeThroughBottomBar.heldBubble(swell, press);
        lensCorner = SeeThroughBottomBar.cornerPx(look.corners, true, lens.height(), density) * size;
        lens.inset(-lens.width() * (size - 1f) / 2f, -lens.height() * (size - 1f) / 2f);
    }

    /** Grows {@code tab} under a pressed {@code lens} and, on Android 13 and up, bends it at the lens's edge. */
    public void press(View tab, RectF lens, float press) {
        float scale = SeeThroughBottomBar.tabGrowth(tab.getLeft() + tab.getWidth() / 2f, lens.centerX(), lens.width(), press);
        tab.setScaleX(scale);
        tab.setScaleY(scale);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        tab.setRenderEffect(press > 0f && SeeThroughBottomBar.TabLens.inTab(tab, lens, tabBox)
                ? magnifier.tabBend(tabBox, lensCorner / scale, press) : null);
    }

    /**
     * Paints the video, the bar at its foot and the highlight, if there's one, already swollen.
     * {@code finger} is where a finger presses, or last pressed.
     */
    public void draw(Canvas canvas, Rect all, Rect bar, Look look, @Nullable RectF highlight, float press, float finger) {
        if (all.isEmpty()) return;
        canvas.drawBitmap(video(all.width(), all.height()), all.left, all.top, plain());
        if (look.seeThrough && look.videoStops) fill(canvas, bar, 0f, Color.BLACK);
        Rect area = area(bar, look);
        float corner = SeeThroughBottomBar.cornerPx(look.corners, false, area.height(), density);
        canvas.save();
        if (look.moves) {
            canvas.scale(GlassBarMotion.scaleX(0f, press), GlassBarMotion.scaleY(0f, press), area.exactCenterX(), area.exactCenterY());
        }
        if (!look.seeThrough) {
            fill(canvas, bar, 0f, Color.BLACK);
            if (!look.hidesLine) {
                box.set(bar.left, bar.top, bar.right, bar.top + Math.max(1f, density / 2f));
                paint.setColor(LINE);
                canvas.drawRect(box, paint);
            }
        } else if (look.glass) {
            glass(canvas, all, area, look, corner);
            if (look.moves) glow(canvas, area, corner, press, finger);
        } else if (look.floating) {
            fill(canvas, area, corner, SeeThroughBottomBar.PILL_COLOR);
            rim(canvas, area, corner, density, SeeThroughBottomBar.PILL_EDGE_COLOR, SeeThroughBottomBar.PILL_EDGE_COLOR);
        }
        if (highlight != null) highlight(canvas, all, highlight, look, press);
        canvas.restore();
    }

    private void glow(Canvas canvas, Rect area, float corner, float press, float finger) {
        int color = GlassBarMotion.PRESS_GLOW;
        int strength = GlassBarMotion.glowAlpha(color, press, 255);
        if (strength <= 0) return;
        int clear = color & 0x00FFFFFF;
        plain().setShader(new RadialGradient(Math.max(area.left, Math.min(area.right, finger)), area.exactCenterY(),
                Math.max(1f, area.width() * GlassBarMotion.GLOW_REACH), clear | strength << 24, clear, Shader.TileMode.CLAMP));
        box.set(area);
        canvas.drawRoundRect(box, corner, corner, paint);
        plain();
    }

    private void glass(Canvas canvas, Rect all, Rect area, Look look, float corner) {
        if (look.blur && !look.videoStops) {
            canvas.save();
            clip.reset();
            clip.addRoundRect(new RectF(area), corner, corner, Path.Direction.CW);
            canvas.clipPath(clip);
            canvas.drawBitmap(blurred(look.blurStrength), null, all, plain());
            canvas.restore();
        }
        float scale = SeeThroughBottomBar.opacityScale(look.opacity);
        int tint = SeeThroughBottomBar.GLASS_TINT;
        fill(canvas, area, corner, SeeThroughBottomBar.withAlpha(tint, Color.alpha(tint) * scale));
        int frost = SeeThroughBottomBar.GLASS_FROST_TOP;
        shaded(canvas, area, corner, area.bottom, SeeThroughBottomBar.withAlpha(frost, Color.alpha(frost) * Math.min(1f, scale)));
        shaded(canvas, area, corner, area.exactCenterY(), SeeThroughBottomBar.GLASS_SHEEN);
        if (look.edgeLight) {
            box.set(area);
            if (edgeLight.draw(canvas, box, corner, density, 255)) return;
        }
        rim(canvas, area, corner, Math.max(1f, density), SeeThroughBottomBar.GLASS_RIM_TOP,
                SeeThroughBottomBar.GLASS_RIM_SIDE, SeeThroughBottomBar.GLASS_RIM_BOTTOM);
    }

    private void highlight(Canvas canvas, Rect all, RectF lens, Look look, float press) {
        float corner = lensCorner;
        Rect area = new Rect();
        lens.round(area);
        if (!look.seeThrough) {
            rim(canvas, area, corner, Math.max(1f, density * SeeThroughBottomBar.LENS_OUTLINE_DP),
                    SeeThroughBottomBar.LENS_OUTLINE, SeeThroughBottomBar.LENS_OUTLINE);
            return;
        }
        float clear = 1f - 0.4f * Math.max(0f, press);
        if (look.glass && look.blur && !look.videoStops && magnified(canvas, all, lens, look, press)) {
            int tint = SeeThroughBottomBar.GLASS_TINT;
            fill(canvas, area, corner, SeeThroughBottomBar.withAlpha(tint,
                    Color.alpha(tint) * SeeThroughBottomBar.opacityScale(look.opacity) * clear));
        }
        int color = SeeThroughBottomBar.LENS_FILL;
        fill(canvas, area, corner, SeeThroughBottomBar.withAlpha(color, Color.alpha(color) * clear));
        shaded(canvas, area, corner, area.bottom, SeeThroughBottomBar.LENS_SHEEN);
        rim(canvas, area, corner, Math.max(1f, density * SeeThroughBottomBar.LENS_RIM_DP),
                SeeThroughBottomBar.LENS_RIM_TOP, SeeThroughBottomBar.LENS_RIM_BOTTOM);
    }

    private boolean magnified(Canvas canvas, Rect all, RectF lens, Look look, float press) {
        if (!GlassLens.supported() || !canvas.isHardwareAccelerated()) return false;
        RenderNode behind = new RenderNode("hushfeed-bar-picture");
        behind.setPosition(0, 0, all.width(), all.height());
        Canvas recording = behind.beginRecording();
        try {
            recording.drawBitmap(blurred(look.blurStrength), null, all, plain());
        } finally {
            behind.endRecording();
        }
        return magnifier.paint(canvas, behind, 0f, 0f, all.width(), all.height(), lens, lensCorner, press);
    }

    private Paint plain() {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        return paint;
    }

    private void fill(Canvas canvas, Rect area, float corner, int color) {
        plain().setColor(color);
        box.set(area);
        canvas.drawRoundRect(box, corner, corner, paint);
    }

    /** {@code color} at the top of {@code area}, gone by {@code end}. */
    private void shaded(Canvas canvas, Rect area, float corner, float end, int color) {
        plain().setShader(new LinearGradient(0, area.top, 0, end, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        box.set(area);
        canvas.drawRoundRect(box, corner, corner, paint);
        paint.setShader(null);
    }

    private void rim(Canvas canvas, Rect area, float corner, float width, int... colors) {
        plain().setShader(new LinearGradient(0, area.top, 0, area.bottom, colors, null, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        box.set(area);
        box.inset(width / 2f, width / 2f);
        float inside = Math.max(0f, corner - width / 2f);
        canvas.drawRoundRect(box, inside, inside, paint);
        plain();
    }

    private Bitmap video(int width, int height) {
        if (video != null && video.getWidth() == width && video.getHeight() == height) return video;
        blurred = null;
        video = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(video);
        plain().setShader(new LinearGradient(0, 0, width, height, SKY, null, Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        plain().setColor(0x40FFFFFF);
        canvas.drawCircle(width * 0.72f, height * 0.45f, height * 0.42f, paint);
        paint.setColor(0x4D12303A);
        canvas.drawCircle(width * 0.3f, height * 1.15f, height * 0.62f, paint);
        paint.setColor(0x33FFFFFF);
        canvas.drawCircle(width * 0.1f, height * 0.7f, height * 0.2f, paint);
        // TikTok darkens a video's foot too, so white icons read on it.
        plain().setShader(new LinearGradient(0, height * 0.3f, 0, height, 0, SHADE, Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        plain();
        return video;
    }

    /** Shrunk and stretched back, which blurs it on any Android. */
    private Bitmap blurred(String strength) {
        if (blurred != null && strength.equals(blurredBy)) return blurred;
        float smaller = Math.max(2f, GlassVideoBlur.blurDp(strength) * density);
        Bitmap at = video;
        for (float done = 1f; done < smaller; done *= 2f) {
            at = Bitmap.createScaledBitmap(at, Math.max(2, at.getWidth() / 2), Math.max(2, at.getHeight() / 2), true);
        }
        blurredBy = strength;
        return blurred = at;
    }

    /** The tick a tab gives in {@code style}. */
    public static void tick(ViewGroup bar, String style) {
        GlassBarHaptics.tick(bar, style);
    }

    /** What this Android can draw: the blur, and the glass that needs a newer one. */
    public static boolean canBlur() {
        return GlassVideoBlur.supported();
    }

    public static boolean canMove() {
        return GlassBarMotion.supported();
    }

    public static boolean canBend() {
        return GlassRefraction.supported();
    }
}
