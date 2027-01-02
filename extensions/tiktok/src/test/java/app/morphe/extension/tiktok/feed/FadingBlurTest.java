package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

/**
 * Fading blur at the top and bottom (#881): where the blur is whole and where it's gone, and which
 * layers carry it. The blurred picture itself is the GPU's, so that's checked on a phone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class FadingBlurTest {
    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @After
    public void tearDown() {
        FadingBlur.clear();
        Settings.FADING_BLUR.save(false);
    }

    @Test
    public void theBlurIsWholeUnderTheBarsAndGoneALittleFurtherIn() {
        // A 2400 px cell at density 3: tabs down to 250, the bar from 2250, 150 px tall.
        assertArrayEquals(new int[]{250, 442, 2100, 2250}, FadingBlur.stops(0, 2400, 250, 2250, 150, 3f));
        // A cell that starts under the status bar counts from its own top.
        assertArrayEquals(new int[]{150, 342, 2000, 2150}, FadingBlur.stops(100, 2300, 250, 2250, 150, 3f));
        // No tabs and no bar leave the whole picture clear.
        assertArrayEquals(new int[]{0, 0, 2400, 2400}, FadingBlur.stops(0, 2400, 0, 2400, 0, 3f));
        assertNull("the ends would meet", FadingBlur.stops(0, 400, 250, 300, 150, 3f));
    }

    @Test
    public void eachVideosCaptionLayerCarriesItAndGivesItBack() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            FrameLayout root = new FrameLayout(controller.get());
            View first = new View(controller.get()), second = new View(controller.get());
            View own = new View(controller.get());
            Drawable theirs = new ColorDrawable(0xff112233);
            own.setBackground(theirs);
            root.addView(first);
            root.addView(second);
            root.addView(own);
            controller.get().setContentView(root);

            assertFalse("starts off", FadingBlur.wanted());
            Settings.FADING_BLUR.save(true);
            assertTrue(FadingBlur.wanted());

            FadingBlur.apply(Arrays.asList(first, own), 0, 250, 2250, 150);
            Drawable blur = first.getBackground();
            assertEquals(FadingBlur.Strips.class, blur.getClass());
            assertSame("TikTok's own background stays", theirs, own.getBackground());

            FadingBlur.apply(Arrays.asList(first, own), 0, 250, 2250, 150);
            assertSame("the same one from pass to pass", blur, first.getBackground());

            FadingBlur.apply(Collections.singletonList(second), 0, 250, 2250, 150);
            assertNull("a layer that left gives it back", first.getBackground());
            assertEquals(FadingBlur.Strips.class, second.getBackground().getClass());

            FadingBlur.clear();
            assertNull(second.getBackground());
            assertFalse(FadingBlur.holdsAny());
        }
    }

    @Test
    public void aLiftedLayersBlurStillReachesTheCellsEnd() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            FrameLayout cell = new FrameLayout(controller.get());
            View layer = new View(controller.get());
            cell.addView(layer);
            controller.get().setContentView(cell);
            cell.layout(0, 0, 1080, 2316);
            layer.layout(0, 0, 1080, 2316);
            Settings.FADING_BLUR.save(true);

            FadingBlur.apply(Collections.singletonList(layer), 0, 250, 2100, 150);
            assertEquals(2316, layer.getBackground().getBounds().bottom);
            assertTrue("a layer that fills its cell is cut as before", cell.getClipChildren());

            layer.setTranslationY(-48f);
            FadingBlur.apply(Collections.singletonList(layer), 0, 250, 2100, 150);
            assertEquals("the strip the lift left", 2364, layer.getBackground().getBounds().bottom);
            assertFalse(cell.getClipChildren());
            // A view hands its background its own size when it's laid out again.
            layer.getBackground().setBounds(0, 0, 1080, 2316);
            assertEquals(2364, layer.getBackground().getBounds().bottom);

            FadingBlur.clear();
            assertTrue("the cell cuts its children again", cell.getClipChildren());
        }
    }
}
