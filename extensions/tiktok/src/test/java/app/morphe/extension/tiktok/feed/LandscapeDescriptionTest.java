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

    /** The view is as wide as the room for the text, and the band reached its end behind one short word. */
    @Test public void theBackdropStopsWhereTheTextDoes() {
        View view = new View(RuntimeEnvironment.getApplication());
        view.setPadding(10, 0, 10, 0);
        view.layout(0, 0, 392, 60);
        Settings.FEED_TEXT_BACKDROP.save("black");
        Layout one = text("Short"), two = text("A much longer first row\nand a second");
        LandscapeDescription.lines(view, one);
        drawn(view);
        int wide = (int) Math.ceil(one.getLineRight(0));
        assertEquals("the text's end and the corner's 4 dp", 10 + wide + 4, view.getBackground().getBounds().right);
        assertEquals("the text's start less 4 dp", 10 - 4, view.getBackground().getBounds().left);
        assertEquals(60, view.getBackground().getBounds().height());

        LandscapeDescription.lines(view, two);
        drawn(view);
        assertEquals("the longest line", 10 + (int) Math.ceil(two.getLineRight(0)) + 4,
                view.getBackground().getBounds().right);

        // Aligned to the other side, as right-to-left text is.
        TextPaint paint = new TextPaint();
        Layout end = new StaticLayout("Short", paint, 372, Layout.Alignment.ALIGN_OPPOSITE, 1, 0, false);
        LandscapeDescription.lines(view, end);
        drawn(view);
        assertEquals(10 + (int) Math.floor(end.getLineLeft(0)) - 4, view.getBackground().getBounds().left);
        assertEquals("never past the view", 10 + 372 + 4, view.getBackground().getBounds().right);

        // Relaid out wider or narrower, the band still follows the text.
        LandscapeDescription.lines(view, one);
        view.layout(0, 0, 14, 90);
        drawn(view);
        assertEquals(14, view.getBackground().getBounds().right);
        view.layout(0, 0, 392, 90);
        drawn(view);
        assertEquals(10 + wide + 4, view.getBackground().getBounds().right);
        assertEquals(90, view.getBackground().getBounds().height());
    }

    private static void drawn(View view) {
        view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(392, 90, android.graphics.Bitmap.Config.ARGB_8888)));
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

    /** The name is in a pill of the player's own, with a view the feed never binds. */
    @Test public void theCreatorsNameTakesTheColorAndBackdropAndGivesBothBack() {
        TextView name = new TextView(RuntimeEnvironment.getApplication());
        name.setTextColor(TIKTOK);
        float size = name.getTextSize();
        Drawable own = new ColorDrawable(Color.TRANSPARENT);
        name.setBackground(own);
        LandscapeDescription.name(name);
        assertEquals("off", TIKTOK, name.getCurrentTextColor());
        assertSame(own, name.getBackground());

        Settings.FEED_TEXT_COLOR.save("yellow");
        Settings.FEED_TEXT_BACKDROP.save("black");
        changed();
        assertEquals("the name that's already up", YELLOW, name.getCurrentTextColor());
        assertEquals(0x99000000, ((android.graphics.drawable.GradientDrawable) name.getBackground()).getColor().getDefaultColor());

        // The next video writes a name into the same pill, and TikTok's own color with it.
        name.setTextColor(Color.RED);
        LandscapeDescription.name(name);
        assertEquals("the next video's name", YELLOW, name.getCurrentTextColor());
        assertEquals("the pill has no room for a bigger one", size, name.getTextSize(), 0);

        PausedProcess.set(true);
        changed();
        assertEquals("TikTok's newest color", Color.RED, name.getCurrentTextColor());
        assertSame(own, name.getBackground());
        PausedProcess.set(false);
        Settings.FEED_TEXT_COLOR.save("off");
        Settings.FEED_TEXT_BACKDROP.save("off");
        changed();
        assertEquals(Color.RED, name.getCurrentTextColor());
        assertSame(own, name.getBackground());
        LandscapeDescription.name(null);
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
