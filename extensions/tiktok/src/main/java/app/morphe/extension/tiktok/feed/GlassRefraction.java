/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.os.Build;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Bend the video at the edges (#231): the glass pill's rim bending the blurred video behind it,
 * the way the edge of a real lens does, with its colors lifted a little. That is the look of the
 * liquid glass bar the issue showed (KernelSU's, drawn with Kyant0's AndroidLiquidGlass): a band
 * along the rim where the picture is pulled in from further inside, more the closer to the edge,
 * on a quarter circle, so it reads as a rounded glass edge rather than a frame.
 *
 * <p>It runs on the strip {@link GlassVideoBlur} draws into the pill, in the shader that blurs it,
 * so nothing more is read back from the video. The pull points inward, so every point it samples
 * is inside the strip. Android 13 added the shaders this needs; below it, or if the shader fails
 * to build, the pill keeps Android's plain blur.
 *
 * <p>The blur is in the same shader with the bend on or off (#797). Android's own takes a pass
 * each way with the edges drawn apart, on every frame of a swipe, and this one takes a single one.
 */
final class GlassRefraction {
    /** How wide the bending band along the rim is, in dp, at most. */
    static final float BAND_DP = 16f;
    /** How far in the rim itself reaches for its picture, in dp, at most. */
    static final float REACH_DP = 20f;
    /** The color lift: the saturation the blurred video is drawn at. */
    static final float SATURATION = 1.5f;

    /**
     * The most pixels the shader blurs in one go, about four times a pill's strip. It reads 81
     * points for each, so on a comment sheet's bigger one Android's two passes are cheaper.
     */
    static final int ONE_PASS_PIXELS = 1 << 15;
    /** How far out the shader's points reach, in deviations of the blur's bell curve. */
    private static final float TAIL = 2.5f;

    /** Nine points each way under a bell curve, none outside the strip, then the bend. */
    private static final String SHADER = ""
            + "uniform shader content;\n"
            + "uniform float2 size;\n"
            + "uniform float2 last;\n"
            + "uniform float gap;\n"
            + "uniform float fall;\n"
            + "uniform float radius;\n"
            + "uniform float band;\n"
            + "uniform float reach;\n"
            + "half4 soft(float2 p) {\n"
            + "  float4 sum = float4(0.0);\n"
            + "  float whole = 0.0;\n"
            + "  for (int y = -4; y <= 4; y++) {\n"
            + "    for (int x = -4; x <= 4; x++) {\n"
            + "      float2 o = float2(float(x), float(y)) * gap;\n"
            + "      float w = exp(-dot(o, o) * fall);\n"
            + "      sum += float4(content.eval(clamp(p + o, float2(0.5), last))) * w;\n"
            + "      whole += w;\n"
            + "    }\n"
            + "  }\n"
            + "  return half4(sum / whole);\n"
            + "}\n"
            + "half4 main(float2 p) {\n"
            + "  if (band <= 0.0) return soft(p);\n"
            + "  float2 hs = size * 0.5;\n"
            + "  float2 c = p - hs;\n"
            + "  float2 q = abs(c) - (hs - float2(radius));\n"
            + "  float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;\n"
            + "  if (-d >= band) return soft(p);\n"
            + "  float t = clamp(1.0 + min(d, 0.0) / band, 0.0, 1.0);\n"
            + "  float bend = 1.0 - sqrt(1.0 - t * t);\n"
            + "  float gr = min(radius * 1.5, min(hs.x, hs.y));\n"
            + "  float2 g = abs(c) - (hs - float2(gr));\n"
            + "  float2 m = max(g, float2(0.0));\n"
            + "  float2 n = float2(0.0, 1.0);\n"
            + "  if (length(m) > 0.0) {\n"
            + "    n = m / length(m);\n"
            + "  } else if (g.x > g.y) {\n"
            + "    n = float2(1.0, 0.0);\n"
            + "  }\n"
            + "  float2 s = float2(c.x < 0.0 ? -1.0 : 1.0, c.y < 0.0 ? -1.0 : 1.0);\n"
            + "  return soft(p - s * n * bend * reach);\n"
            + "}\n";

    private RuntimeShader shader;
    private boolean broken;

    /** Whether this Android can run the shader at all. */
    static boolean supported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    /** True while the switch is on, Hushfeed isn't paused and the phone can draw it. */
    static boolean wanted() {
        return supported() && Settings.GLASS_REFRACTION.get();
    }

    /**
     * The band and the reach, in pixels, for a pill this size: {@link #BAND_DP} and
     * {@link #REACH_DP} at most, and no more than three quarters of and all of the pill's half
     * height, so a thin pill still has a middle the rim leaves alone.
     */
    static float[] size(int width, int height, float density) {
        float half = Math.max(0f, Math.min(width, height) / 2f);
        return new float[]{
                Math.min(BAND_DP * density, half * 0.75f),
                Math.min(REACH_DP * density, half),
        };
    }

    /** The corner radius the shader is given: the pill's own, never more than half its short side. */
    static float radius(int width, int height, float radius) {
        return Math.max(0f, Math.min(radius, Math.min(width, height) / 2f));
    }

    /** The bell curve's deviation for a blur of this size, both in the pill's pixels: Android's own rule. */
    static float deviation(float blur) {
        return blur > 0f ? 0.57735f * blur + 0.5f : 0f;
    }

    /**
     * The shader's blur of {@code blur} pixels, with the color lift and the bent rim when {@code
     * bend}, for a pill {@code width} by {@code height} with {@code radius} corners whose picture
     * is drawn {@code by} times smaller. {@code blurred}, Android's own blur, when there's nothing
     * to bend and the picture is big, or when the shader can't run here or failed once already.
     */
    RenderEffect over(RenderEffect blurred, float blur, boolean bend, int width, int height, float radius,
            float density, int by) {
        if (broken || !supported() || width < by || height < by || blur <= 0f
                || (!bend && (long) (width / by) * (height / by) > ONE_PASS_PIXELS)) return blurred;
        try {
            return drawnWith(prepared(blur, bend, width, height, radius, density, by), bend);
        } catch (RuntimeException failure) {
            broken = true;
            Logger.printException(() -> "Could not blur the glass pill in one pass", failure);
            return blurred;
        }
    }

    /** True once the shader failed, which leaves the plain blur for the rest of this bar. */
    boolean broken() {
        return broken;
    }

    @android.annotation.TargetApi(33)
    private static RenderEffect drawnWith(RuntimeShader shader, boolean bend) {
        RenderEffect soft = RenderEffect.createRuntimeShaderEffect(shader, "content");
        return bend ? lifted(soft) : soft;
    }

    /** {@code soft} with its colors brought out, as glass does to what's behind it. */
    @android.annotation.TargetApi(31)
    static RenderEffect lifted(RenderEffect soft) {
        ColorMatrix lift = new ColorMatrix();
        lift.setSaturation(SATURATION);
        return RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(lift), soft);
    }

    /** The shader set for a pill this size. Its "content" is the picture, {@code by} times smaller. */
    @android.annotation.TargetApi(33)
    RuntimeShader prepared(float blur, boolean bend, int width, int height, float radius, float density, int by) {
        float[] reach = size(width, height, density);
        boolean rim = bend && reach[0] >= 1f && reach[1] > 0f;
        float deviation = deviation(blur) / by;
        if (shader == null) shader = new RuntimeShader(SHADER);
        shader.setFloatUniform("size", width / (float) by, height / (float) by);
        // The middle of the last pixel the picture covers whole.
        shader.setFloatUniform("last", width / by - 0.5f, height / by - 0.5f);
        shader.setFloatUniform("gap", TAIL * deviation / 4f);
        shader.setFloatUniform("fall", 1f / (2f * deviation * deviation));
        shader.setFloatUniform("radius", radius(width, height, radius) / by);
        shader.setFloatUniform("band", rim ? reach[0] / by : 0f);
        shader.setFloatUniform("reach", rim ? reach[1] / by : 0f);
        return shader;
    }
}
