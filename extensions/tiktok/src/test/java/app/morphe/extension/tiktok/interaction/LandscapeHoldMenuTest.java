/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.*;

import android.app.Activity;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;
import com.ss.android.ugc.aweme.feed.landscape.LandscapeFeedActivity;
import com.ss.android.ugc.aweme.feed.model.Aweme;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LandscapeHoldMenuTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private static final class Clip extends Aweme {
        @Override public String getAid() { return "42"; }
    }

    /** A share package the way TikTok's carries its extras. */
    private static final class Package {
        public final Bundle extras;
        Package(Bundle extras) { this.extras = extras; }
    }

    private final List<Object[]> opened = new ArrayList<>();
    private LandscapeHoldMenu.Opener stock;
    private Activity viewer;
    private final Clip clip = new Clip();

    @Before public void setUp() {
        stock = LandscapeHoldMenu.opener;
        LandscapeHoldMenu.opener = (activity, cell, post) -> opened.add(new Object[] {activity, cell, post});
        viewer = Robolectric.buildActivity(LandscapeFeedActivity.class).setup().visible().get();
        Utils.setActivity(viewer);
        VerticalViewPager pager = new VerticalViewPager(viewer);
        pager.current = 0;
        pager.adapter = new Object() {
            public Aweme getItem(int at) { return at == 0 ? clip : null; }
        };
        viewer.setContentView(pager);
        View root = pager.getRootView();
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 400);
    }

    @After public void tearDown() {
        LandscapeHoldMenu.opener = stock;
        Settings.FULL_SCREEN_HOLD_MENU.resetToDefault();
        Utils.setActivity(null);
    }

    private MotionEvent at(float x) {
        return MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, x, 10f, 0);
    }

    @Test public void aMiddleHoldOpensTheMenuAndTheSidesKeepTikToksDoubleSpeed() {
        int width = viewer.getResources().getDisplayMetrics().widthPixels;
        Object cell = new Object();
        assertFalse("off by default", LandscapeHoldMenu.press(cell, at(width / 2f)));
        assertTrue(opened.isEmpty());

        Settings.FULL_SCREEN_HOLD_MENU.save(true);
        assertFalse(LandscapeHoldMenu.press(cell, at(1f)));
        assertFalse(LandscapeHoldMenu.press(cell, at(width - 1f)));
        assertTrue("a side hold never opens the menu", opened.isEmpty());
        assertFalse("TikTok's own release runs after a side hold", LandscapeHoldMenu.release(cell));

        assertTrue(LandscapeHoldMenu.press(cell, at(width / 2f)));
        assertEquals(1, opened.size());
        assertSame(viewer, opened.get(0)[0]);
        assertSame(cell, opened.get(0)[1]);
        assertSame(clip, opened.get(0)[2]);
        assertFalse("another cell's release isn't skipped", LandscapeHoldMenu.release(new Object()));
        assertTrue("the release skips the speed the press never saved", LandscapeHoldMenu.release(cell));
        assertFalse("only once", LandscapeHoldMenu.release(cell));

        LandscapeHoldMenu.opener = (activity, held, post) -> false;
        assertFalse("a menu that didn't open leaves the hold to TikTok", LandscapeHoldMenu.press(cell, at(width / 2f)));
        assertFalse(LandscapeHoldMenu.release(cell));
    }

    @Test public void thePanelOpensAsAHoldAndTheHoldRowsKnowIt() {
        Bundle extras = LandscapeHoldMenu.extras("");
        assertEquals("homepage_hot", extras.getString("event_type"));
        assertEquals("long_press", extras.getString("panel_source"));
        assertEquals("long_press", extras.getString("enter_method"));
        assertFalse(extras.getBoolean("is_portrait", true));
        assertEquals("homepage_follow", LandscapeHoldMenu.extras("homepage_follow").getString("event_type"));

        assertTrue(LandscapeHoldMenu.heldMenu(new Package(extras)));
        Bundle stockHold = new Bundle();
        stockHold.putString("panel_source", "long_press");
        assertFalse(LandscapeHoldMenu.heldMenu(new Package(stockHold)));
        assertFalse(LandscapeHoldMenu.heldMenu(new Package(null)));
        assertFalse(LandscapeHoldMenu.heldMenu(null));
    }
}
