/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;

/** The buttons Hushfeed adds to the bar take taps and never the lens. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TapOnlyCellTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final class Button extends View implements TapOnlyCell {
        Button(Context context) {
            super(context);
        }
    }

    private final List<Float> lens = new ArrayList<>();
    private final List<String> clicked = new ArrayList<>();
    private Activity activity;
    private boolean slides = true;
    private GlassTabSlide slide;

    /** Home at 0 to 100, Inbox at 100 to 200, Comments at 200 to 300. */
    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        FrameLayout bar = new FrameLayout(activity);
        activity.setContentView(bar);
        View[] cells = {new View(activity), new View(activity), new Button(activity)};
        String[] names = {"home", "inbox", "comments"};
        for (int i = 0; i < cells.length; i++) {
            String name = names[i];
            cells[i].setOnClickListener(view -> clicked.add(name));
            bar.addView(cells[i]);
            cells[i].layout(i * 100, 0, i * 100 + 100, 100);
        }
        cells[0].setSelected(true);
        slide = new GlassTabSlide(bar, new GlassTabSlide.Host() {
            @Override public boolean onPill(float x, float y) { return true; }
            @Override public void follow(float x) { if (!Float.isNaN(x)) lens.add(x); }
            @Override public void hold(boolean held, float x) { if (held) lens.add(x); }
        }, () -> slides, () -> true);
        int[] at = new int[2];
        bar.getLocationOnScreen(at);
        left = at[0];
        top = at[1];
    }

    private int left, top;

    private boolean touch(int action, float x) {
        MotionEvent event = MotionEvent.obtain(0, 10, action, left + x, top + 50, 0);
        try {
            return slide.onTouch(event, activity);
        } finally {
            event.recycle();
        }
    }

    @Test public void aTapThatDriftsStaysTheButtonsOwn() {
        for (boolean slidesOn : new boolean[] {true, false}) {
            slides = slidesOn;
            assertFalse(touch(MotionEvent.ACTION_DOWN, 250));
            assertFalse("the tap was taken for a slide", touch(MotionEvent.ACTION_MOVE, 210));
            assertFalse(touch(MotionEvent.ACTION_MOVE, 120));
            assertFalse(touch(MotionEvent.ACTION_UP, 120));
            assertTrue("the lens left its tab: " + lens, lens.isEmpty());
            assertTrue(clicked.isEmpty());
        }
    }

    @Test public void aSlideStopsAtTheLastTab() {
        touch(MotionEvent.ACTION_DOWN, 50);
        assertTrue(touch(MotionEvent.ACTION_MOVE, 150));
        assertTrue(touch(MotionEvent.ACTION_MOVE, 260));
        assertEquals("the lens went onto the button", 150f, lens.get(lens.size() - 1), 0.5f);
        assertTrue(touch(MotionEvent.ACTION_UP, 260));
        assertTrue("lifting over the button pressed something: " + clicked, clicked.isEmpty());
        touch(MotionEvent.ACTION_DOWN, 50);
        touch(MotionEvent.ACTION_MOVE, 150);
        touch(MotionEvent.ACTION_UP, 150);
        assertEquals("[inbox]", clicked.toString());
    }

    @Test public void aHeldLensStopsAtTheLastTabToo() {
        slides = false;
        touch(MotionEvent.ACTION_DOWN, 50);
        touch(MotionEvent.ACTION_MOVE, 150);
        touch(MotionEvent.ACTION_MOVE, 260);
        assertEquals(150f, lens.get(lens.size() - 1), 0.5f);
    }
}
