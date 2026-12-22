/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.widget.TextView;

import com.ss.android.ugc.aweme.main.MainActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/** The video text color and backdrop in the full screen player, whose description is its own (#732). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LandscapeDescriptionTest {
    private static final int TIKTOK = 0xE6FFFFFF, YELLOW = 0xFFFFD60A;
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void setUp() {
        FeedTextSize.resetForTests();
        PausedProcess.set(false);
    }

    @After public void tearDown() {
        FeedTextSize.resetForTests();
        PausedProcess.set(false);
        Settings.FEED_TEXT_COLOR.resetToDefault();
        Settings.FEED_TEXT_BACKDROP.resetToDefault();
    }

    private static Layout text(String words) {
        TextPaint paint = new TextPaint();
        paint.setColor(TIKTOK);
        return new StaticLayout(words, paint, 372, Layout.Alignment.ALIGN_NORMAL, 1, 0, false);
    }

    private static void changed() {
        FeedTextSize.onSettingChanged();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void theDescriptionTakesTheColorAndBackdropAndGivesBothBack() {
        View view = new View(RuntimeEnvironment.getApplication());
        Drawable own = new ColorDrawable(Color.TRANSPARENT);
        view.setBackground(own);
        Layout folded = text("Folded"), full = text("The whole description");
        LandscapeDescription.lines(view, folded);
        assertSame("off", own, view.getBackground());
        assertEquals(TIKTOK, folded.getPaint().getColor());

        Settings.FEED_TEXT_BACKDROP.save("black");
        Settings.FEED_TEXT_COLOR.save("yellow");
        changed();
        assertEquals("the text that's already up", YELLOW, folded.getPaint().getColor());
        Drawable band = view.getBackground();
        assertEquals(0x99000000, ((android.graphics.drawable.GradientDrawable) band).getColor().getDefaultColor());

        // Opened and folded again: the folded text comes back with our color still in it.
        LandscapeDescription.lines(view, full);
        assertEquals(YELLOW, full.getPaint().getColor());
        assertSame("one backdrop for both", band, view.getBackground());
        LandscapeDescription.lines(view, folded);

        PausedProcess.set(true);
        changed();
        assertEquals(TIKTOK, folded.getPaint().getColor());
        assertSame(own, view.getBackground());
        PausedProcess.set(false);
        changed();
        assertEquals(YELLOW, folded.getPaint().getColor());

        Settings.FEED_TEXT_BACKDROP.save("off");
        Settings.FEED_TEXT_COLOR.save("off");
        LandscapeDescription.lines(view, full);
        assertEquals("the text that was out of sight", TIKTOK, full.getPaint().getColor());
        assertSame(own, view.getBackground());
    }

    @Test public void aNewVideoInTheSameRowIsStyledAndTikToksLaterColorWins() {
        View view = new View(RuntimeEnvironment.getApplication());
        Settings.FEED_TEXT_COLOR.save("yellow");
        LandscapeDescription.lines(view, text("One"));
        Layout next = text("Two");
        LandscapeDescription.lines(view, next);
        assertEquals(YELLOW, next.getPaint().getColor());

        next.getPaint().setColor(Color.RED);
        LandscapeDescription.lines(view, next);
        assertEquals(YELLOW, next.getPaint().getColor());
        Settings.FEED_TEXT_COLOR.save("off");
        changed();
        assertEquals(Color.RED, next.getPaint().getColor());
        LandscapeDescription.lines(view, null);
        LandscapeDescription.lines(null, next);
    }

    /** Coming back to the player from Hushfeed's settings binds nothing, so its names keep their look. */
    @Test public void theNameBesideItStaysStyledWhenThePlayerComesBack() {
        Settings.FEED_TEXT_BACKDROP.save("black");
        try (var feed = Robolectric.buildActivity(MainActivity.class).setup();
                var player = Robolectric.buildActivity(Activity.class).setup()) {
            FeedTextSize.install(feed.get());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            TextView below = new TextView(feed.get()), name = new TextView(player.get());
            feed.get().setContentView(below);
            player.get().setContentView(name);
            FeedTextSize.authorBound(below);
            FeedTextSize.authorBound(name);
            assertNotNull(name.getBackground());

            player.pause().resume();
            assertNotNull("the name lost its backdrop", name.getBackground());
            assertNull("the feed's own are given back as before", below.getBackground());
        }
    }
}
