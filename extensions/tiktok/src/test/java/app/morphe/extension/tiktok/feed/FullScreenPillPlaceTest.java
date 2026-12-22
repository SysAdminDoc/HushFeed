/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import static app.morphe.extension.tiktok.feed.FeedCellTree.BAR;
import static app.morphe.extension.tiktok.feed.FeedCellTree.BLANK;
import static app.morphe.extension.tiktok.feed.FeedCellTree.WIDTH;

import android.app.Activity;
import android.widget.RelativeLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/**
 * The Full screen button under a wide video and See-through bottom bar (#771). It hangs from the
 * picture, inside the layer that's lifted with the caption, so it went up over the picture.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "xxhdpi")
public class FullScreenPillPlaceTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int LAYER_ID = 0x7f0a7ff2, CAPTION_ID = 0x7f0a7ff3, CAPTION = 210;

    private boolean overlays;
    private ActivityController<Activity> controller;
    private FeedCellTree feed;
    private RelativeLayout layer;
    private FullScreenPill pill;

    @Before
    public void setUp() {
        overlays = SettingsStatus.videoOverlaysEnabled;
        SettingsStatus.videoOverlaysEnabled = true;
        FeedCellTree.resolve();
        VideoOverlayHider.resolveForTests("widget_container", LAYER_ID);
        VideoOverlayHider.resolveForTests("48.3.3:dis", CAPTION_ID);
        SeeThroughBottomBar.reset();
        controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        activity.setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen);
        controller.setup().visible();
        Utils.setContext(activity);
        feed = new FeedCellTree(activity);
        layer = new RelativeLayout(activity);
        layer.setId(LAYER_ID);
        feed.cell.addView(layer);
        pill = new FullScreenPill(activity, layer, CAPTION_ID, CAPTION, 0);
        feed.playShort(WIDTH, 718);
    }

    @After
    public void tearDown() {
        Settings.SEE_THROUGH_BOTTOM_BAR.resetToDefault();
        settle();
        float left = pill.slot.getTranslationY();
        VideoOverlayHider.resolveForTests("widget_container", 0);
        VideoOverlayHider.resolveForTests("48.3.3:dis", 0);
        SettingsStatus.videoOverlaysEnabled = overlays;
        SeeThroughBottomBar.reset();
        FeedCellTree.forget();
        controller.pause().stop().destroy();
        assertEquals("the button was left moved", 0f, left, 0f);
    }

    /** TikTok places the button again on each layout, and so does the pass. */
    private void settle() {
        for (int i = 0; i < 3; i++) {
            feed.settle();
            pill.place(feed.surface, BLANK);
            feed.layOut();
        }
        feed.settle();
    }

    private void seeThrough(boolean on) {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(on);
        settle();
    }

    @Test
    public void theButtonStaysUnderAWidePictureOverASeeThroughBar() {
        // The S22's own: 848x564, 718 px tall across the screen.
        for (int height : new int[] {718, 608, 810}) {
            seeThrough(false);
            feed.playShort(WIDTH, height);
            settle();
            float solid = pill.top();
            assertEquals("not under the picture at " + height, feed.drawnBottom() + pill.gap, solid, 1f);

            seeThrough(true);
            assertEquals("the caption didn't go up with its layer", -BAR, layer.getTranslationY(), 0f);
            assertEquals("the button moved at " + height, solid, pill.top(), 1f);
        }
    }

    /**
     * A picture that ends just over the caption. TikTok hangs the button from the caption then, but
     * with the bar's rows added to the page it finds room under the picture that isn't there.
     */
    @Test
    public void theButtonStaysOverTheCaptionWhenThePictureReachesDownToIt() {
        int hung = 0;
        for (int height : new int[] {1350, 1440, 1500, 1600}) {
            seeThrough(false);
            feed.playShort(WIDTH, height);
            settle();
            float solid = pill.top();
            boolean fromPicture = pill.underPicture();

            seeThrough(true);
            assertEquals("the button moved at " + height, solid, pill.top(), 1f);
            assertTrue("it's over the caption at " + height, pill.top() + FullScreenPill.HEIGHT
                    <= SeeThroughBottomBar.topInWindow(pill.caption));
            if (!fromPicture && pill.underPicture()) hung++;
        }
        assertTrue("no picture here is one TikTok sees differently over the two bars", hung > 0);
    }

    @Test
    public void theButtonGoesUpWithTheCaptionWhileTikTokHangsItThere() {
        seeThrough(true);
        feed.playFull(WIDTH, 1920);
        for (int i = 0; i < 3; i++) {
            feed.settle();
            pill.place(feed.surface, FeedCellTree.STATUS);
            feed.layOut();
        }
        feed.settle();
        assertFalse(pill.underPicture());
        assertEquals(SeeThroughBottomBar.topInWindow(pill.caption) - pill.gap - FullScreenPill.HEIGHT, pill.top(), 1f);
        assertEquals("moved on its own", 0f, pill.slot.getTranslationY(), 0f);
    }
}
