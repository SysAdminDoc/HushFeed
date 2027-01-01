package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/**
 * Glass Stories pill (#409): the Following tab's Stories pill trades TikTok's flat gray for the
 * bar's glass with round ends and the video behind it blurred, under a switch of its own, and
 * gets TikTok's own background back once the switch is off or Hushfeed is paused.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StoriesPillGlassTest {
    private static final int WIDTH = 218;
    private static final int HEIGHT = 72;
    private static final int TOP = 384;

    /** A video under the whole window that records what it is asked to read. */
    private static final class Video implements GlassVideoBlur.Source {
        final Rect bounds = new Rect(0, 0, 1080, 2400);
        final List<Rect> reads = new ArrayList<>();

        @Override public Rect bounds() {
            return bounds;
        }

        @Override public int bufferWidth() {
            return 1080;
        }

        @Override public int bufferHeight() {
            return 2400;
        }

        @Override public void read(Rect from, Bitmap into, GlassVideoBlur.Done done) {
            reads.add(new Rect(from));
            done.done(true);
        }

        @Override public boolean current() {
            return true;
        }
    }

    /** A pill whose window focus the test sets, since Robolectric never gives a window focus. */
    private static final class Pill extends FrameLayout {
        Pill(Activity activity) {
            super(activity);
        }

        @Override public boolean hasWindowFocus() {
            return true;
        }
    }

    private GlassVideoBlur.Finder realFinder;
    private Video video;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        realFinder = GlassVideoBlur.finder;
        video = new Video();
        GlassVideoBlur.finder = bar -> video;
    }

    @After
    public void tearDown() {
        GlassVideoBlur.finder = realFinder;
        // A pill an earlier test left in glass would read as held in the next one.
        StoriesPillGlass.ORIGINALS.clear();
        PausedProcess.set(false);
        Settings.GLASS_STORIES_PILL.save(false);
        Settings.GLASS_VIDEO_BLUR.save(false);
    }

    @Test
    public void theSwitchStartsOffNeedsNoRestartAndPauseTurnsItOff() {
        assertEquals("glass_stories_pill", Settings.GLASS_STORIES_PILL.key);
        assertFalse(Settings.GLASS_STORIES_PILL.defaultValue);
        assertFalse("it is read on each layout", Settings.GLASS_STORIES_PILL.rebootApp);
        assertFalse(StoriesPillGlass.wanted());
        Settings.GLASS_STORIES_PILL.save(true);
        assertTrue(StoriesPillGlass.wanted());
        PausedProcess.set(true);
        assertFalse("Pause Hushfeed turns it off", StoriesPillGlass.wanted());
    }

    private static View button(Activity activity, int size) {
        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(new ColorDrawable(Color.WHITE));
        icon.setLayoutParams(new FrameLayout.LayoutParams(size, size));
        return icon;
    }

    /** #866: one pane ran behind the tabs, LIVE and Search alike, as wide as the screen. */
    @Test public void theTabsLiveAndSearchEachGetTheirOwnPane() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout bar = new FrameLayout(activity);
            FrameLayout start = new FrameLayout(activity);
            View live = button(activity, 40);
            start.addView(live);
            LinearLayout names = new LinearLayout(activity);
            for (String name : new String[]{"Following", "For You"}) {
                TextView tab = new TextView(activity);
                tab.setText(name);
                names.addView(tab, new LinearLayout.LayoutParams(60, 40));
            }
            HorizontalScrollView tabs = new HorizontalScrollView(activity);
            tabs.addView(names);
            FrameLayout end = new FrameLayout(activity);
            View search = button(activity, 40);
            end.addView(search);
            bar.addView(tabs, new FrameLayout.LayoutParams(120, 40, Gravity.CENTER));
            bar.addView(start, new FrameLayout.LayoutParams(40, 40, Gravity.LEFT));
            bar.addView(end, new FrameLayout.LayoutParams(40, 40, Gravity.RIGHT));
            FrameLayout root = new FrameLayout(activity);
            root.addView(bar, new FrameLayout.LayoutParams(320, 40));
            activity.setContentView(root);
            shadowOf(Looper.getMainLooper()).idle();

            assertEquals(List.of(new Rect(2, 2, 38, 38), new Rect(86, 2, 234, 38), new Rect(282, 2, 318, 38)),
                    GlassTopBar.panes(bar, 1f));
            // Hide the LIVE button, or a tab with no Search on it: that pane goes with the button.
            live.setVisibility(View.GONE);
            assertEquals(2, GlassTopBar.panes(bar, 1f).size());
            live.setVisibility(View.VISIBLE);
            // Two buttons side by side share one, and names that reach the button leave it a gap.
            FrameLayout.LayoutParams wide = new FrameLayout.LayoutParams(240, 40, Gravity.CENTER);
            tabs.setLayoutParams(wide);
            names.getChildAt(0).getLayoutParams().width = 120;
            names.getChildAt(1).getLayoutParams().width = 120;
            ImageView menu = (ImageView) button(activity, 40);
            ((FrameLayout.LayoutParams) menu.getLayoutParams()).leftMargin = 30;
            start.getLayoutParams().width = 70;
            start.addView(menu);
            root.requestLayout();
            shadowOf(Looper.getMainLooper()).idle();
            List<Rect> panes = GlassTopBar.panes(bar, 1f);
            assertEquals(3, panes.size());
            assertEquals(new Rect(2, 2, 68, 38), panes.get(0));
            assertEquals(68 + 6, panes.get(1).left);
            assertEquals(282 - 6, panes.get(1).right);

            // The glass draws in the panes and leaves the video between them alone.
            StoriesPillGlass.apply(bar, true, Settings.GLASS_FEED_TABS);
            StoriesPillGlass.Glass glass = (StoriesPillGlass.Glass) bar.getBackground();
            Bitmap picture = Bitmap.createBitmap(320, 40, Bitmap.Config.ARGB_8888);
            glass.setBounds(0, 0, 320, 40);
            glass.draw(new Canvas(picture));
            assertEquals(panes, glass.panes());
            assertEquals("between two panes", 0, picture.getPixel(71, 20));
            assertTrue("behind the names", Color.alpha(picture.getPixel(160, 20)) > 0);
            bar.removeView(tabs);
            assertEquals("no tabs to go by", List.of(), GlassTopBar.panes(bar, 1f));
            StoriesPillGlass.apply(bar, false, Settings.GLASS_FEED_TABS);
        }
    }

    /** #732: the pane goes round the buttons on show, not the taller frame TikTok keeps them in. */
    @Test public void theVideoButtonsShareOnePaneAsTallAsTheOnesOnShow() {
        boolean overlays = SettingsStatus.videoOverlaysEnabled;
        SettingsStatus.videoOverlaysEnabled = true;
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            int id = 0x7f0305a0;
            FrameLayout column = new FrameLayout(activity);
            column.setId(id);
            VideoOverlayHider.resolveForTests("48.4.2:nlb", id);
            View[] buttons = new View[3];
            for (int i = 0; i < buttons.length; i++) {
                FrameLayout slot = new FrameLayout(activity);
                slot.addView(buttons[i] = button(activity, 40));
                FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(40, 40);
                at.leftMargin = 10;
                at.topMargin = 100 + i * 60;
                column.addView(slot, at);
            }
            FrameLayout root = new FrameLayout(activity);
            root.addView(column, new FrameLayout.LayoutParams(60, 400));
            activity.setContentView(root);
            shadowOf(Looper.getMainLooper()).idle();

            assertEquals(List.of(new Rect(6, 90, 54, 270)), GlassButtonColumn.panes(column, 1f));
            // A hidden button at an end takes its piece of glass along.
            buttons[0].setVisibility(View.GONE);
            assertEquals(List.of(new Rect(6, 150, 54, 270)), GlassButtonColumn.panes(column, 1f));
            for (View button : buttons) button.setVisibility(View.GONE);
            assertEquals(List.of(), GlassButtonColumn.panes(column, 1f));
            for (View button : buttons) button.setVisibility(View.VISIBLE);

            VideoOverlayHider.applyTo(activity);
            assertNull("the switch starts off", column.getBackground());
            Settings.GLASS_VIDEO_BUTTONS.save(true);
            VideoOverlayHider.applyTo(activity);
            StoriesPillGlass.Glass glass = (StoriesPillGlass.Glass) column.getBackground();
            Bitmap picture = Bitmap.createBitmap(60, 400, Bitmap.Config.ARGB_8888);
            glass.setBounds(0, 0, 60, 400);
            glass.draw(new Canvas(picture));
            assertEquals("over the buttons", 0, picture.getPixel(30, 40));
            assertTrue("between two buttons", Color.alpha(picture.getPixel(30, 150)) > 0);
            Settings.GLASS_VIDEO_BUTTONS.save(false);
            VideoOverlayHider.applyTo(activity);
            assertNull(column.getBackground());
        } finally {
            Settings.GLASS_VIDEO_BUTTONS.resetToDefault();
            SettingsStatus.videoOverlaysEnabled = overlays;
            VideoOverlayHider.resolveForTests("48.4.2:nlb", 0);
        }
    }

    @Test public void followingAndTheOtherFeedTabsCanHaveTheirOwnGlass() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View tabs = pill(controller.get());
            int id = 0x7f030529;
            tabs.setId(id);
            tabs.setBackground(null);
            tabs.setPadding(7, 9, 11, 13);
            VideoOverlayHider.resolveForTests("48.4.2:wvg", id);
            assertFalse(Settings.GLASS_FEED_TABS.get());
            Settings.GLASS_FEED_TABS.save(true);
            VideoOverlayHider.applyTo(controller.get());
            assertTrue(tabs.getBackground() instanceof StoriesPillGlass.Glass);
            StoriesPillGlass.Glass current = (StoriesPillGlass.Glass) tabs.getBackground();
            assertTrue(current.blur.on());
            assertFalse(StoriesPillGlass.wanted());
            assertEquals(7, tabs.getPaddingLeft());
            VideoOverlayHider.applyTo(controller.get());
            assertSame(current, tabs.getBackground());
            Settings.GLASS_FEED_TABS.save(false);
            VideoOverlayHider.applyTo(controller.get());
            assertNull(tabs.getBackground());
            assertEquals(13, tabs.getPaddingBottom());
        } finally {
            Settings.GLASS_FEED_TABS.resetToDefault();
            VideoOverlayHider.resolveForTests("48.4.2:wvg", 0);
        }
    }

    @Test
    public void thePillGetsGlassAndThenTikToksOwnBackgroundBack() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View pill = pill(controller.get());
            Drawable tiktoks = pill.getBackground();

            StoriesPillGlass.apply(pill, true);
            assertTrue(pill.getBackground() instanceof StoriesPillGlass.Glass);
            assertTrue(StoriesPillGlass.holdsAny());
            Drawable glass = pill.getBackground();
            StoriesPillGlass.apply(pill, true);
            assertSame("a pass that finds the glass leaves it", glass, pill.getBackground());

            StoriesPillGlass.apply(pill, false);
            assertSame(tiktoks, pill.getBackground());
            assertFalse(StoriesPillGlass.holdsAny());
        }
    }

    @Test
    public void aBackgroundTikTokSetSinceIsLeftAlone() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View pill = pill(controller.get());
            StoriesPillGlass.apply(pill, true);
            ColorDrawable rebound = new ColorDrawable(Color.RED);
            pill.setBackground(rebound);
            StoriesPillGlass.apply(pill, false);
            assertSame(rebound, pill.getBackground());
            assertFalse(StoriesPillGlass.holdsAny());
        }
    }

    @Test
    public void aPillWithNoBackgroundKeepsTikToksLook() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View pill = pill(controller.get());
            pill.setBackground(null);
            StoriesPillGlass.apply(pill, true);
            assertNull(pill.getBackground());
            assertFalse(StoriesPillGlass.holdsAny());
        }
    }

    @Test
    public void theGlassHasRoundEnds() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View pill = pill(controller.get());
            StoriesPillGlass.apply(pill, true);
            Drawable glass = pill.getBackground();
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            Bitmap drawn = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
            glass.draw(new Canvas(drawn));
            // The bar's standard 12dp corner would cover this pixel; a half-circle end doesn't.
            assertEquals("the corner is outside a half-circle end", 0, Color.alpha(drawn.getPixel(6, 6)));
            assertTrue("the middle is glass", Color.alpha(drawn.getPixel(WIDTH / 2, HEIGHT / 2)) > 0);
            assertTrue("the end's middle is glass", Color.alpha(drawn.getPixel(4, HEIGHT / 2)) > 0);
        }
    }

    @Test
    public void itBlursTheVideoBehindItUnderItsOwnSwitch() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View pill = pill(controller.get());
            Settings.GLASS_STORIES_PILL.save(true);
            assertFalse("the bar's blur switch stays off", Settings.GLASS_VIDEO_BLUR.get());
            StoriesPillGlass.apply(pill, true);
            StoriesPillGlass.Glass glass = (StoriesPillGlass.Glass) pill.getBackground();
            assertNotNull(glass.blur);
            assertTrue(glass.blur.on());
            glass.setBounds(0, 0, WIDTH, HEIGHT);
            glass.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
            assertTrue("drawing starts the loop", glass.blur.sampling());
            glass.blur.step(1000);
            assertEquals(1, video.reads.size());
            int[] at = new int[2];
            pill.getLocationInWindow(at);
            assertEquals("the pill sits where it was laid out", TOP, at[1] - rootTop(pill));
            Rect behind = new Rect(at[0], at[1], at[0] + WIDTH, at[1] + HEIGHT);
            assertEquals("the strip right behind the pill",
                    GlassVideoBlur.sourceRect(behind, video.bounds, 1080, 2400), video.reads.get(0));
            assertTrue(glass.blur.hasFrame());

            Settings.GLASS_STORIES_PILL.save(false);
            assertFalse(glass.blur.on());
            glass.blur.step(1100);
            assertFalse("the loop stops with the switch", glass.blur.sampling());
            assertEquals(1, video.reads.size());
        }
    }

    @Test
    @Config(sdk = 28)
    public void belowAndroid12ItIsThePlainGlass() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            View pill = pill(controller.get());
            Settings.GLASS_STORIES_PILL.save(true);
            StoriesPillGlass.apply(pill, true);
            assertNull(((StoriesPillGlass.Glass) pill.getBackground()).blur);
        }
    }

    /** Where the pill's parent starts in the window. */
    private static int rootTop(View pill) {
        int[] at = new int[2];
        ((View) pill.getParent()).getLocationInWindow(at);
        return at[1];
    }

    /** A pill with TikTok's 15% black, laid out under the tabs of a 1080 by 2400 window. */
    private static View pill(Activity activity) {
        FrameLayout root = new FrameLayout(activity);
        FrameLayout pill = new Pill(activity);
        GradientDrawable tiktoks = new GradientDrawable();
        tiktoks.setColor(0x26000000);
        tiktoks.setCornerRadius(HEIGHT / 2f);
        pill.setBackground(tiktoks);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(WIDTH, HEIGHT);
        place.topMargin = TOP;
        root.addView(pill, place);
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2400);
        return pill;
    }
}
