package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.media.Image;
import android.media.ImageReader;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Bend the video at the edges (#231): the switch and where it sits, how wide the bending rim is
 * and how far it reaches on pills of every size, and the plain blur it leaves where it can't run.
 * How it looks over a video is checked on the phone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class GlassRefractionTest {
    private static final float DELTA = 0.0001f;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @After
    public void tearDown() {
        PausedProcess.set(false);
        Settings.GLASS_REFRACTION.save(false);
    }

    @Test
    public void theSwitchStartsOffAndTakesNoRestart() {
        assertEquals("glass_refraction", Settings.GLASS_REFRACTION.key);
        assertFalse(Settings.GLASS_REFRACTION.defaultValue);
        assertFalse("read on each draw, so no restart", Settings.GLASS_REFRACTION.rebootApp);
        assertFalse("off to begin with", GlassRefraction.wanted());
        Settings.GLASS_REFRACTION.save(true);
        assertTrue(GlassRefraction.wanted());
        PausedProcess.set(true);
        assertFalse("Pause Hushfeed turns it off", GlassRefraction.wanted());
    }

    @Test
    @Config(sdk = 32)
    public void belowAndroid13ThePillKeepsThePlainBlur() {
        Settings.GLASS_REFRACTION.save(true);
        assertFalse(GlassRefraction.supported());
        assertFalse(GlassRefraction.wanted());
        assertNull("the blur it was given comes straight back", new GlassRefraction().over(null, 20f, true, 1000, 160, 80f, 2f, 4));
    }

    @Test
    public void aNormalPillBendsSixteenDpAndReachesTwentyDpIn() {
        assertArrayEquals(new float[]{32f, 40f}, GlassRefraction.size(1000, 160, 2f), DELTA);
        assertArrayEquals("the short side counts, either way round",
                new float[]{32f, 40f}, GlassRefraction.size(160, 1000, 2f), DELTA);
    }

    @Test
    public void aThinPillKeepsAMiddleTheRimLeavesAlone() {
        float[] thin = GlassRefraction.size(1000, 40, 2f);
        assertEquals("three quarters of the half height", 15f, thin[0], DELTA);
        assertEquals("never past the middle", 20f, thin[1], DELTA);
        assertArrayEquals(new float[]{0f, 0f}, GlassRefraction.size(0, 0, 2f), DELTA);
    }

    @Test
    public void theCornersAreNeverRounderThanHalfThePill() {
        assertEquals(80f, GlassRefraction.radius(1000, 160, 999f), DELTA);
        assertEquals(24f, GlassRefraction.radius(1000, 160, 24f), DELTA);
        assertEquals(0f, GlassRefraction.radius(1000, 160, -4f), DELTA);
    }

    /** A black and white strip with the effect on it, drawn by Android's own renderer {@code by} times smaller than the pill. */
    private static Bitmap blurred(float blur, boolean bend, int width, int height, int by) {
        int across = width / by, down = height / by;
        Bitmap picture = Bitmap.createBitmap(across, down, Bitmap.Config.ARGB_8888);
        picture.eraseColor(Color.BLACK);
        for (int x = across / 2; x < across; x++) for (int y = 0; y < down; y++) picture.setPixel(x, y, Color.WHITE);
        RenderNode strip = new RenderNode("strip"), root = new RenderNode("root");
        strip.setPosition(0, 0, across, down);
        strip.beginRecording().drawBitmap(picture, 0, 0, null);
        strip.endRecording();
        GlassRefraction refraction = new GlassRefraction();
        strip.setRenderEffect(refraction.over(null, blur, bend, width, height, height / 2f, 2f, by));
        assertFalse("the shader builds", refraction.broken());
        root.setPosition(0, 0, across, down);
        root.beginRecording().drawRenderNode(strip);
        root.endRecording();
        HardwareRenderer renderer = new HardwareRenderer();
        try (ImageReader reader = ImageReader.newInstance(across, down, PixelFormat.RGBA_8888, 1)) {
            renderer.setSurface(reader.getSurface());
            renderer.setContentRoot(root);
            renderer.createRenderRequest().syncAndDraw();
            try (Image image = reader.acquireNextImage()) {
                Image.Plane plane = image.getPlanes()[0];
                Bitmap drawn = Bitmap.createBitmap(plane.getRowStride() / plane.getPixelStride(), down, Bitmap.Config.ARGB_8888);
                drawn.copyPixelsFromBuffer(plane.getBuffer());
                return Bitmap.createBitmap(drawn, 0, 0, across, down);
            }
        } finally {
            renderer.destroy();
        }
    }

    /** One pass blurs as far as Android's own two do, and never lets the strip's edges go dark or clear (#797). */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = 35)
    public void theOnePassBlurSpreadsAnEdgeAndKeepsTheStripsOwn() {
        for (int by : new int[]{4, 8, 16}) {
            // The blur whose bell curve is two and a half of the strip's pixels wide.
            float blur = (2.5f * by - 0.5f) / 0.57735f;
            assertEquals(2.5f * by, GlassRefraction.deviation(blur), DELTA);
            Bitmap drawn = blurred(blur, false, 960, 160, by);
            int middle = drawn.getWidth() / 2, y = drawn.getHeight() / 2;
            assertEquals("one deviation into the white at " + by, 0.84f,
                    Color.red(drawn.getPixel(middle + 2, y)) / 255f, 0.03f);
            assertEquals("and into the black at " + by, 0.16f,
                    Color.red(drawn.getPixel(middle - 3, y)) / 255f, 0.03f);
            for (int x : new int[]{0, drawn.getWidth() - 1}) for (int row : new int[]{0, drawn.getHeight() - 1}) {
                assertEquals("a corner at " + by, x == 0 ? Color.BLACK : Color.WHITE, drawn.getPixel(x, row));
            }
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = 35)
    public void theBendPullsTheRimInAndLeavesTheMiddle() {
        Bitmap flat = blurred(4f, false, 400, 80, 1), bent = blurred(4f, true, 400, 80, 1);
        assertEquals("the middle row is the blur's", flat.getPixel(195, 40), bent.getPixel(195, 40));
        assertEquals("the picture's own right end, reached from further in", Color.WHITE, bent.getPixel(398, 40));
        assertEquals("the left end", Color.BLACK, bent.getPixel(1, 40));
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = 35)
    public void aPillTakesTheShaderAndACommentSheetAndroidsBlur() {
        GlassRefraction refraction = new GlassRefraction();
        RenderEffect own = RenderEffect.createBlurEffect(4f, 4f, Shader.TileMode.CLAMP);
        assertNotSame("a pill, no bend", own, refraction.over(own, 30f, false, 972, 146, 73f, 3f, 8));
        assertNotSame("a pill that bends", own, refraction.over(own, 30f, true, 972, 146, 73f, 3f, 8));
        assertSame("a sheet at half strength", own, refraction.over(own, 15f, false, 1080, 1400, 0f, 3f, 4));
        assertFalse("the shader builds", refraction.broken());
    }

    @Test
    public void anEmptyPillKeepsThePlainBlur() {
        GlassRefraction refraction = new GlassRefraction();
        assertNull(refraction.over(null, 20f, true, 0, 160, 80f, 2f, 4));
        assertNull(refraction.over(null, 20f, true, 1000, 0, 80f, 2f, 4));
        assertFalse("nothing failed", refraction.broken());
    }
}
