/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Clear display for stories (#836) and Hide the reply box on stories (#732). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StoryClearDisplayTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private ActivityController<Activity> controller;
    private FrameLayout story;
    private View pager;
    private View top;
    private FrameLayout bottom;
    private View reply;
    private View like;

    @Before public void setUp() {
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        Activity activity = controller.get();
        story = new FrameLayout(activity);
        pager = new View(activity);
        top = new View(activity);
        bottom = new FrameLayout(activity);
        reply = new View(activity);
        like = new View(activity);
        bottom.addView(reply);
        bottom.addView(like);
        story.addView(pager);
        story.addView(top);
        story.addView(bottom);
        activity.setContentView(story);
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        controller.close();
        Settings.STORY_CLEAR_DISPLAY.resetToDefault();
        Settings.STORY_HIDE_REPLY.resetToDefault();
    }

    private void bind() {
        StoryClearDisplay.onOverlay(top);
        StoryClearDisplay.onOverlay(bottom);
        StoryClearDisplay.onReplyBox(reply);
    }

    private void frame() {
        controller.get().getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
    }

    @Test public void offByDefaultAndNothingIsHidden() {
        assertFalse(Settings.STORY_CLEAR_DISPLAY.get());
        assertFalse(Settings.STORY_HIDE_REPLY.get());
        bind();
        frame();
        assertEquals(View.VISIBLE, top.getVisibility());
        assertEquals(View.VISIBLE, bottom.getVisibility());
        assertEquals(View.VISIBLE, reply.getVisibility());
    }

    @Test public void clearDisplayHidesEachPartAndLeavesTheStory() {
        Settings.STORY_CLEAR_DISPLAY.save(true);
        bind();
        assertEquals(View.INVISIBLE, top.getVisibility());
        assertEquals(View.INVISIBLE, bottom.getVisibility());
        assertEquals("the reply box has its own switch", View.VISIBLE, reply.getVisibility());
        assertEquals(View.VISIBLE, pager.getVisibility());
    }

    /** TikTok makes the bottom bar gone and shows it once the story is bound. */
    @Test public void aPartTikTokShowsLaterIsHiddenBeforeItsFrame() {
        Settings.STORY_CLEAR_DISPLAY.save(true);
        bottom.setVisibility(View.GONE);
        bind();
        frame();
        assertEquals("a part TikTok hid itself was changed", View.GONE, bottom.getVisibility());
        bottom.setVisibility(View.VISIBLE);
        frame();
        assertEquals(View.INVISIBLE, bottom.getVisibility());
    }

    @Test public void turningItOffGivesBackOnlyWhatItHid() {
        Settings.STORY_CLEAR_DISPLAY.save(true);
        bind();
        bottom.setVisibility(View.GONE);
        frame();
        Settings.STORY_CLEAR_DISPLAY.save(false);
        frame();
        assertEquals(View.VISIBLE, top.getVisibility());
        assertEquals("TikTok's own GONE came back", View.GONE, bottom.getVisibility());

        // A view TikTok keeps invisible by itself stays that way with the switch off.
        top.setVisibility(View.INVISIBLE);
        frame();
        assertEquals(View.INVISIBLE, top.getVisibility());
    }

    @Test public void theReplyBoxGoesAloneAndPausingGivesItBack() {
        Settings.STORY_HIDE_REPLY.save(true);
        bind();
        frame();
        assertEquals(View.INVISIBLE, reply.getVisibility());
        assertEquals(View.VISIBLE, like.getVisibility());
        assertEquals(View.VISIBLE, bottom.getVisibility());
        assertEquals(View.VISIBLE, top.getVisibility());

        PausedProcess.set(true);
        frame();
        assertEquals("a paused Hushfeed kept the reply box hidden", View.VISIBLE, reply.getVisibility());
    }

    @Test public void aViewMadeBeforeItsScreenIsWatchedOnceItShows() {
        story.removeView(top);
        Settings.STORY_CLEAR_DISPLAY.save(true);
        StoryClearDisplay.onOverlay(top);
        StoryClearDisplay.onOverlay(null);
        story.addView(top);
        top.setVisibility(View.VISIBLE);
        frame();
        assertEquals(View.INVISIBLE, top.getVisibility());
    }
}
