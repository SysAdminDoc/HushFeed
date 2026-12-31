/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Glass title bar and message box (#866): the messages go under both only when the switch or TikTok
 * says so, TikTok's fade under each becomes a tint of its own color that lets them through, TikTok
 * painting that view again loses nothing, and with the switch off the fade is back.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ChatGlassTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private HookStatus.Snapshot hooks;
    private FrameLayout chat;
    private View messages;
    private View scrim;

    @Before public void setUp() {
        hooks = HookStatus.snapshotAndClear();
        ChatGlass.resetForTests();
        Settings.GLASS_CHAT_BARS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        chat = new FrameLayout(activity);
        messages = new View(activity);
        messages.setBackground(new ColorDrawable(Color.RED));
        chat.addView(messages, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 400));
        scrim = new View(activity);
        chat.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100));
        activity.setContentView(chat);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    @After public void tearDown() {
        Settings.GLASS_CHAT_BARS.resetToDefault();
        Settings.GLASS_OPACITY.resetToDefault();
        ChatGlass.resetForTests();
        HookStatus.restore(hooks);
    }

    private static GradientDrawable fade(int solid) {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {solid, solid & 0x00FFFFFF});
    }

    private void frame() {
        chat.getViewTreeObserver().dispatchOnPreDraw();
    }

    @Test public void theSwitchIsOffByDefaultAndTikToksOwnYesStands() {
        assertFalse(Settings.GLASS_CHAT_BARS.defaultValue);
        assertFalse(Settings.GLASS_CHAT_BARS.rebootApp);
        assertTrue(ChatGlass.floats(false));
        Settings.GLASS_CHAT_BARS.save(false);
        assertFalse(ChatGlass.floats(false));
        assertTrue(ChatGlass.floats(true));
        ChatGlass.titleScrim(scrim);
        assertNull("nothing is followed with the switch off", ChatGlass.barAt(scrim));
        assertFalse(Settings.GLASS_OPACITY.isAvailable());
        Settings.GLASS_CHAT_BARS.save(true);
        assertTrue("Glass opacity works with this switch alone", Settings.GLASS_OPACITY.isAvailable());
    }

    @Test public void theFadeBecomesGlassInItsOwnColorAndComesBackWithTheSwitchOff() {
        GradientDrawable theirs = fade(Color.rgb(18, 20, 22));
        scrim.setBackground(theirs);
        ChatGlass.titleScrim(scrim);
        ChatGlass.titleScrim(scrim);
        frame();

        Drawable glass = scrim.getBackground();
        assertTrue("" + glass, glass instanceof ChatGlass.Glass);
        assertEquals(Color.rgb(18, 20, 22), ((ChatGlass.Glass) glass).base);
        frame();
        assertSame("one glass for as long as TikTok leaves it", glass, scrim.getBackground());

        Settings.GLASS_CHAT_BARS.save(false);
        frame();
        assertSame(theirs, scrim.getBackground());
        assertTrue(HookStatus.missing(ChatGlass.FAMILY).isEmpty());
    }

    @Test public void tikTokPaintingTheViewAgainIsTakenUpWithItsNewColor() {
        ChatGlass.boxScrim(scrim);
        frame();
        assertEquals("the light theme's plain background with no fade yet", Color.WHITE,
                ((ChatGlass.Glass) scrim.getBackground()).base);

        GradientDrawable wallpaper = fade(Color.rgb(90, 40, 10));
        scrim.setBackground(wallpaper);
        frame();
        assertEquals(Color.rgb(90, 40, 10), ((ChatGlass.Glass) scrim.getBackground()).base);
        Settings.GLASS_CHAT_BARS.save(false);
        frame();
        assertSame(wallpaper, scrim.getBackground());
    }

    @Test public void aViewTikTokHidesStaysHiddenAndItsOwn() {
        GradientDrawable theirs = fade(Color.BLACK);
        scrim.setBackground(theirs);
        scrim.setVisibility(View.INVISIBLE);
        ChatGlass.titleScrim(scrim);
        frame();
        assertEquals(View.INVISIBLE, scrim.getVisibility());
        assertSame(theirs, scrim.getBackground());
        scrim.setVisibility(View.VISIBLE);
        frame();
        assertTrue(scrim.getBackground() instanceof ChatGlass.Glass);
    }

    @Test public void theBarDrawsAgainOnlyWhenTheMessagesUnderItMoveOrChange() {
        ChatGlass.titleScrim(scrim);
        frame();
        ChatGlass.Bar bar = ChatGlass.barAt(scrim);
        assertNotNull(bar);
        chat.draw(new Canvas(Bitmap.createBitmap(chat.getWidth(), chat.getHeight(), Bitmap.Config.ARGB_8888)));
        frame();
        int drawn = bar.redraws;
        chat.draw(new Canvas(Bitmap.createBitmap(chat.getWidth(), chat.getHeight(), Bitmap.Config.ARGB_8888)));
        frame();
        assertEquals("a still chat costs nothing", drawn, bar.redraws);
        messages.offsetTopAndBottom(-40);
        frame();
        assertEquals(drawn + 1, bar.redraws);
        chat.removeView(messages);
        frame();
        assertEquals("nothing under it any more", drawn + 2, bar.redraws);
    }

    /** A software canvas has no blur, as below Android 12: the messages show through the tint. */
    @Test public void theMessagesShowThroughAndTheEdgeFacingThemFadesOut() {
        scrim.setBackground(fade(Color.BLACK));
        ChatGlass.titleScrim(scrim);
        frame();
        Bitmap drawn = Bitmap.createBitmap(chat.getWidth(), chat.getHeight(), Bitmap.Config.ARGB_8888);
        chat.draw(new Canvas(drawn));
        int middle = Color.red(drawn.getPixel(chat.getWidth() / 2, 40));
        int edge = Color.red(drawn.getPixel(chat.getWidth() / 2, 98));
        assertTrue("some of the messages: " + middle, middle > 10 && middle < 80);
        assertTrue("nearly all of them at the edge: " + edge, edge > 200);
        assertEquals("the bar under the glass is solid at its other end", middle,
                Color.red(drawn.getPixel(chat.getWidth() / 2, 1)), 2);

        Settings.GLASS_OPACITY.save("clear");
        chat.draw(new Canvas(drawn));
        assertTrue("Glass opacity lets more through", Color.red(drawn.getPixel(chat.getWidth() / 2, 40)) > middle);
        assertTrue("a blur needs less tint", ChatGlass.Glass.tintAlpha(true) < ChatGlass.Glass.tintAlpha(false));
    }

    @Test public void theMessageBoxFadesOutAtItsTop() {
        scrim.setBackground(fade(Color.BLACK));
        ChatGlass.boxScrim(scrim);
        frame();
        Bitmap drawn = Bitmap.createBitmap(chat.getWidth(), chat.getHeight(), Bitmap.Config.ARGB_8888);
        chat.draw(new Canvas(drawn));
        assertTrue(Color.red(drawn.getPixel(chat.getWidth() / 2, 1)) > 200);
        assertTrue(Color.red(drawn.getPixel(chat.getWidth() / 2, 98)) < 80);
    }

    @Test public void aClosedChatIsLetGoAndAnOpenedOnePicksUpAgain() {
        ChatGlass.titleScrim(scrim);
        chat.removeView(scrim);
        scrim.setBackground(null);
        frame();
        assertNull("no longer watched", scrim.getBackground());
        chat.addView(scrim);
        scrim.layout(0, 0, 100, 100);
        frame();
        assertTrue(scrim.getBackground() instanceof ChatGlass.Glass);
        ChatGlass.titleScrim(null);
        ChatGlass.boxScrim(null);
    }
}
