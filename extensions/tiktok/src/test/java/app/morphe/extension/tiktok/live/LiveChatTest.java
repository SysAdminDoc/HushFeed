package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.settings.PausedProcess;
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
import org.robolectric.annotation.Config;

/** #525: Hide LIVE chat keeps the room's chat invisible whatever shows it again, and only then. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiveChatTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private View chat;
    private final Object roomChannel = new Object();

    @Before public void setUp() {
        SettingsStatus.liveControlsEnabled = true;
        Activity room = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout page = new FrameLayout(room);
        chat = new View(room);
        page.addView(chat);
        room.setContentView(page);
    }

    @After public void tearDown() {
        SettingsStatus.liveControlsEnabled = false;
        LiveChat.onPinchEnd(roomChannel);
        Settings.PINCH_LIVE_ZOOM.resetToDefault();
        Settings.HIDE_LIVE_CHAT.resetToDefault();
        PausedProcess.set(false);
    }

    private void nextFrame() {
        chat.getViewTreeObserver().dispatchOnPreDraw();
    }

    @Test public void zoomKeepsTikToksChoicesUnlessEnabledForThisBuild() {
        assertEquals(false, Settings.PINCH_LIVE_ZOOM.defaultValue);
        LiveChat.onLoad(chat, roomChannel);
        assertStockPinch();
        Settings.PINCH_LIVE_ZOOM.save(true);
        PausedProcess.set(true);
        assertStockPinch();
        PausedProcess.set(false);
        SettingsStatus.liveControlsEnabled = false;
        assertStockPinch();
        SettingsStatus.liveControlsEnabled = true;
        assertEquals(true, LiveChat.pinchZoomEnabled());
        assertEquals(false, LiveChat.pinchOnlyInClearScreen(true));
        assertEquals(false, LiveChat.pinchOnlyInClearScreen(false));
    }

    private void assertStockPinch() {
        assertEquals(false, LiveChat.pinchZoomEnabled());
        assertEquals(false, LiveChat.pinchOnlyInClearScreen(false));
        assertEquals(true, LiveChat.pinchOnlyInClearScreen(true));
        LiveChat.onPinchStart(roomChannel);
        nextFrame();
        assertEquals(View.VISIBLE, chat.getVisibility());
        LiveChat.onPinchEnd(roomChannel);
    }

    @Test public void aPinchHidesOnlyItsRoomsChatAndRestoresItOnRelease() {
        Settings.PINCH_LIVE_ZOOM.save(true);
        LiveChat.onLoad(chat, roomChannel);
        Object other = new Object();
        View adjacent = new View(chat.getContext());
        ((FrameLayout) chat.getParent()).addView(adjacent);
        LiveChat.onLoad(adjacent, other);
        LiveChat.onPinchStart(roomChannel);
        nextFrame();
        assertEquals(View.INVISIBLE, chat.getVisibility());
        assertEquals(View.VISIBLE, adjacent.getVisibility());
        assertEquals(false, Settings.HIDE_LIVE_CHAT.get());
        chat.setVisibility(View.VISIBLE);
        LiveChat.onPinchEnd(other);
        nextFrame();
        assertEquals(View.INVISIBLE, chat.getVisibility());
        LiveChat.onPinchEnd(roomChannel);
        nextFrame();
        assertEquals(View.VISIBLE, chat.getVisibility());
    }

    @Test public void zoomRespectsReusedWidgetsPauseAndChatsThatStayHidden() {
        Settings.PINCH_LIVE_ZOOM.save(true);
        LiveChat.onLoad(chat, roomChannel);
        LiveChat.onPinchStart(roomChannel);
        nextFrame();
        assertEquals(View.INVISIBLE, chat.getVisibility());
        LiveChat.onLoad(chat, new Object());
        assertEquals(View.VISIBLE, chat.getVisibility());
        LiveChat.onLoad(chat, roomChannel);
        assertEquals(View.INVISIBLE, chat.getVisibility());
        PausedProcess.set(true);
        nextFrame();
        assertEquals(View.VISIBLE, chat.getVisibility());
        PausedProcess.set(false);
        Settings.HIDE_LIVE_CHAT.save(true);
        LiveChat.onPinchEnd(roomChannel);
        nextFrame();
        assertEquals(View.INVISIBLE, chat.getVisibility());
        Settings.HIDE_LIVE_CHAT.save(false);
        nextFrame();
        chat.setVisibility(View.INVISIBLE);
        LiveChat.onPinchStart(roomChannel);
        nextFrame();
        LiveChat.onPinchEnd(roomChannel);
        nextFrame();
        assertEquals(View.INVISIBLE, chat.getVisibility());
    }

    @Test public void pausingACurrentPinchReleasesItEvenIfTheRoomSurvives() {
        Settings.PINCH_LIVE_ZOOM.save(true);
        LiveChat.onLoad(chat, roomChannel);
        LiveChat.onPinchStart(roomChannel);
        nextFrame();
        assertEquals(View.INVISIBLE, chat.getVisibility());
        PausedProcess.set(true);
        nextFrame();
        PausedProcess.set(false);
        nextFrame();
        assertEquals(View.VISIBLE, chat.getVisibility());
        assertTrue(Settings.PINCH_LIVE_ZOOM.rebootApp);
    }

    @Test public void theChatStaysInvisibleWhenTikTokShowsItAgain() {
        Settings.HIDE_LIVE_CHAT.save(true);
        LiveChat.onLoad(chat, roomChannel);
        assertEquals(View.INVISIBLE, chat.getVisibility());
        // The widget's show and clear screen code set the view visible again.
        chat.setVisibility(View.VISIBLE);
        nextFrame();
        assertEquals(View.INVISIBLE, chat.getVisibility());
        // A room loading the same view again watches it once.
        LiveChat.onLoad(chat, roomChannel);
        chat.setVisibility(View.VISIBLE);
        nextFrame();
        assertEquals(View.INVISIBLE, chat.getVisibility());
    }

    @Test public void turningTheSwitchOffShowsTheChatAtTheNextFrame() {
        Settings.HIDE_LIVE_CHAT.save(true);
        LiveChat.onLoad(chat, roomChannel);
        Settings.HIDE_LIVE_CHAT.save(false);
        nextFrame();
        assertEquals(View.VISIBLE, chat.getVisibility());
        nextFrame();
        assertEquals(View.VISIBLE, chat.getVisibility());
    }

    @Test public void offOrPausedTheChatIsLeftAsTikTokHasIt() {
        LiveChat.onLoad(chat, roomChannel);
        assertEquals(View.VISIBLE, chat.getVisibility());
        Settings.HIDE_LIVE_CHAT.save(true);
        PausedProcess.set(true);
        nextFrame();
        assertEquals(View.VISIBLE, chat.getVisibility());
    }

    @Test public void aChatTikTokHidItselfIsNotShownWhenTheSwitchGoesOff() {
        Settings.HIDE_LIVE_CHAT.save(true);
        LiveChat.onLoad(chat, roomChannel);
        chat.setVisibility(View.GONE);
        nextFrame();
        assertEquals(View.GONE, chat.getVisibility());
        Settings.HIDE_LIVE_CHAT.save(false);
        nextFrame();
        assertEquals(View.GONE, chat.getVisibility());
    }

    @Test public void withoutTheLiveControlsPatchNothingIsHidden() {
        SettingsStatus.liveControlsEnabled = false;
        Settings.HIDE_LIVE_CHAT.save(true);
        LiveChat.onLoad(chat, roomChannel);
        assertEquals(View.VISIBLE, chat.getVisibility());
    }

    @Test public void aRoomWithNoChatViewIsLeftAlone() {
        Settings.HIDE_LIVE_CHAT.save(true);
        LiveChat.onLoad(null, null);
    }
}
