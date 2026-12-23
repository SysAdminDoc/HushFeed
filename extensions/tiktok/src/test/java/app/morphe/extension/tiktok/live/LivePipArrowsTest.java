/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import com.bytedance.android.livesdk.pip.PipVideoViewContainDialog;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.playback.PictureInPicture;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * #413: TikTok's LIVE window had Record but no way to the next LIVE, while the feed's window has
 * arrows. With Keep watching in a small window on, previous and next sit either side of Record
 * (or of TikTok's own button), move TikTok's pager of rooms the way a swipe does, and dim at the
 * ends. A LIVE outside that pager gets none.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
@LooperMode(LooperMode.Mode.PAUSED)
public class LivePipArrowsTest {
    /** 47.9.3's pager of LIVE rooms, by the methods the window looks for. Its class name is renamed. */
    public static class RoomPager extends ViewGroup {
        int current;
        int count;
        final List<Integer> asked = new ArrayList<>();

        public RoomPager(Context context) {
            super(context);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        }

        public int getCurrentItem() { return current; }
        public void setCurrentItem(int item) { asked.add(item); current = item; }
        public void setCurrentItemWithDefaultVelocity(int item) { setCurrentItem(item); }
        public void setIsCanChangePage(boolean can) { }
        public Pages getAdapter() { return new Pages(count); }
    }

    /** Stands in for the pager's adapter: only its count is read. */
    public static class Pages {
        private final int count;
        Pages(int count) { this.count = count; }
        public int getCount() { return count; }
    }

    /** A LIVE activity holding the pager, keeping the params it was handed as Android's window would. */
    public static class Room extends Activity {
        RoomPager pager;
        PictureInPictureParams last;
        int sent;

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            FrameLayout root = new FrameLayout(this);
            pager = new RoomPager(this);
            pager.count = 3;
            pager.current = 1;
            root.addView(pager);
            setContentView(root);
        }

        @Override public void setPictureInPictureParams(PictureInPictureParams params) {
            last = params;
            sent++;
        }

        int most = 3;

        @Override public int getMaxNumPictureInPictureActions() { return most; }

        boolean inWindow;

        @Override public boolean isInPictureInPictureMode() { return inWindow; }

        /** Lays the activity out at {@code width} by {@code height} px, as Android does as the window opens or is resized. */
        void sized(int width, int height) {
            android.view.View decor = getWindow().getDecorView();
            decor.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY));
            decor.layout(0, 0, width, height);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        }
    }

    /** A LIVE activity whose current fragment is the room page it shows, as LivePlayActivity's is. */
    public static class PagedRoom extends Room {
        RoomPage current;

        public Object getCurrentFragment() { return current; }
    }

    /** A room page, holding its room and TikTok's window dialog as LivePlayFragment does. */
    public static class RoomPage {
        private final Activity activity;
        final com.bytedance.android.livesdkapi.depend.model.live.Room room =
                new com.bytedance.android.livesdkapi.depend.model.live.Room();
        /** The page's own field, the first of its type, which TikTok clears as it takes its dialog down. */
        PipVideoViewContainDialog up;
        /** The same dialog, for the tests to ask about once the page has let go of it. */
        final PipVideoViewContainDialog window = new PipVideoViewContainDialog();

        RoomPage(Activity activity, String id, boolean dialogUp) {
            this.activity = activity;
            room.idStr = id;
            window.showing = dialogUp;
            up = window;
        }

        public Activity getActivity() { return activity; }
    }

    private Room room;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SettingsStatus.liveControlsEnabled = true;
        SettingsStatus.pictureInPictureEnabled = true;
        Settings.RECORD_LIVE.save(true);
        Settings.PICTURE_IN_PICTURE.save(true);
        room = Robolectric.buildActivity(Room.class).setup().get();
        ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(room));
    }

    @After public void tearDown() {
        LiveRecordChip.holdForTests(null, false);
        ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(null));
        ReflectionHelpers.setStaticField(LivePipRecord.class, "theirs", Collections.emptyList());
        ReflectionHelpers.setStaticField(LivePipRecord.class, "theirsOn", new WeakReference<>(null));
        ReflectionHelpers.setStaticField(LivePipRecord.class, "shown", LivePipRecord.HIDDEN);
        ReflectionHelpers.setStaticField(LivePipRecord.class, "shownRooms", LivePipRecord.NO_ARROWS);
        ReflectionHelpers.setStaticField(LivePipRecord.class, "receiver", null);
        SettingsStatus.liveControlsEnabled = false;
        SettingsStatus.pictureInPictureEnabled = false;
        Settings.RECORD_LIVE.save(Settings.RECORD_LIVE.defaultValue);
        Settings.PICTURE_IN_PICTURE.save(Settings.PICTURE_IN_PICTURE.defaultValue);
    }

    @Test public void recordSitsBetweenTheArrowsInPlaceOfTikToksButton() {
        RemoteAction theirs = LivePipRecord.button(room, LivePipRecord.STOP);
        List<Object> actions = new ArrayList<>(Collections.singletonList(theirs));
        LivePipRecord.addTo(actions);
        assertEquals(List.of("Previous LIVE", "Record", "Next LIVE"), titles(actions));
        assertTrue(((RemoteAction) actions.get(0)).isEnabled());
        assertTrue(((RemoteAction) actions.get(2)).isEnabled());
    }

    @Test public void withoutRecordTikToksButtonStaysInTheMiddleAndTheFirstRoomDimsPrevious() {
        Settings.RECORD_LIVE.save(false);
        room.pager.current = 0;
        RemoteAction theirs = LivePipRecord.button(room, LivePipRecord.STOP);
        List<Object> actions = new ArrayList<>(Collections.singletonList(theirs));
        LivePipRecord.addTo(actions);
        assertEquals(3, actions.size());
        assertSame(theirs, actions.get(1));
        assertFalse("nothing above the first LIVE", ((RemoteAction) actions.get(0)).isEnabled());
        assertTrue(((RemoteAction) actions.get(2)).isEnabled());
    }

    @Test public void withTheSmallWindowSwitchOffOrNoPagerTheWindowKeepsItsOldButtons() {
        Settings.PICTURE_IN_PICTURE.save(false);
        RemoteAction theirs = LivePipRecord.button(room, LivePipRecord.STOP);
        List<Object> actions = new ArrayList<>(Collections.singletonList(theirs));
        LivePipRecord.addTo(actions);
        assertEquals(List.of("Stop", "Record"), titles(actions));

        Settings.PICTURE_IN_PICTURE.save(true);
        ((ViewGroup) room.pager.getParent()).removeView(room.pager);
        assertNull(LivePipRecord.pagerIn(room));
        assertEquals(LivePipRecord.NO_ARROWS, LivePipRecord.rooms(room));
    }

    @Test public void onlyTikToksLivePagerCountsAsOne() {
        assertTrue(LivePipRecord.isPager(RoomPager.class));
        assertFalse(LivePipRecord.isPager(FrameLayout.class));
        assertFalse(LivePipRecord.isPager(android.widget.ListView.class));
    }

    @Test public void nextMovesThePagerAndTheArrowsFollowTheNewRoom() {
        LivePipRecord.addTo(new ArrayList<>());
        LivePipRecord.onMove(1);
        assertEquals(List.of(2), room.pager.asked);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        List<RemoteAction> sent = ReflectionHelpers.callInstanceMethod(room.last, "getActions");
        assertEquals(List.of("Previous LIVE", "Record", "Next LIVE"), titlesOf(sent));
        assertTrue(sent.get(0).isEnabled());
        assertFalse("the last LIVE has none below it", sent.get(2).isEnabled());

        // Nothing below the last room: next does nothing.
        LivePipRecord.onMove(1);
        assertEquals(List.of(2), room.pager.asked);
        LivePipRecord.onMove(-1);
        assertEquals(List.of(2, 1), room.pager.asked);
    }

    /**
     * #554: after Next LIVE and Expand, the first room's window dialog stayed up over the new room
     * as a transparent window holding its last frame, until Back. TikTok takes the dialog down only
     * for the room the window grows back into, so a little after it grows back, the dialog of each
     * room the arrows moved off goes, once, the way that Back took it.
     */
    @Test public void growingBackAfterAnArrowTakesDownTheDialogTheLastRoomLeftUp() {
        PagedRoom paged = pagedRoom();
        try {
            RoomPage first = new RoomPage(paged, "1", true);
            RoomPage second = new RoomPage(paged, "2", false);
            paged.current = first;
            LivePipRecord.addTo(new ArrayList<>());
            paged.inWindow = true;
            LivePipRecord.onMove(1);
            assertEquals(List.of(2), paged.pager.asked);
            paged.current = second;
            idle(1000);
            assertEquals("nothing comes down while the window is small", 0, first.window.dismissed);

            paged.inWindow = false;
            PictureInPicture.onModeChanged(paged, false);
            assertEquals("not as the window grows", 0, first.window.dismissed);
            idle(LivePipRecord.LEFT_DIALOG_CHECKS_MS[0]);
            assertEquals(1, first.window.dismissed);
            assertFalse(first.window.showing);
            idle(3000);
            assertEquals("once", 1, first.window.dismissed);
            assertEquals("the room it grew back into has none to take down", 0, second.window.dismissed);
        } finally {
            LivePipRecord.forget(paged);
        }
    }

    /**
     * #554: the room the window grows back into keeps its dialog, which TikTok takes down itself,
     * and so does every room while the window is small again or can't tell which room it shows.
     */
    @Test public void theRoomItGrewBackIntoAndAWindowSmallAgainKeepTheirDialogs() {
        PagedRoom paged = pagedRoom();
        try {
            RoomPage first = new RoomPage(paged, "1", true);
            RoomPage second = new RoomPage(paged, "2", true);
            paged.current = first;
            LivePipRecord.addTo(new ArrayList<>());
            paged.inWindow = true;
            LivePipRecord.onMove(1);
            paged.current = second;
            LivePipRecord.onMove(-1);
            assertEquals(List.of(2, 1), paged.pager.asked);
            paged.current = first;
            idle(1000);

            paged.inWindow = false;
            PictureInPicture.onModeChanged(paged, false);
            paged.inWindow = true;
            idle(3000);
            assertEquals("small again before the first look", 0, second.window.dismissed);

            paged.inWindow = false;
            paged.current = null;
            PictureInPicture.onModeChanged(paged, false);
            idle(3000);
            assertEquals("no room it can tell it shows", 0, second.window.dismissed);

            paged.current = first;
            PictureInPicture.onModeChanged(paged, false);
            idle(3000);
            assertEquals("the room it grew back into is TikTok's to take down", 0, first.window.dismissed);
            assertTrue(first.window.showing);
            assertEquals(1, second.window.dismissed);
        } finally {
            LivePipRecord.forget(paged);
        }
    }

    /**
     * #413: a guest room opened with Next LIVE was sized for the small window, 495x880 px on the
     * S22, and kept that size after Expand: the picture sat in the top left of a black screen. It
     * takes the full width once the window has grown back, and so does the room loaded beside it.
     * The room the window opened with, one TikTok sized again itself, a guest's own small picture
     * and a video that fills its box keep their layouts.
     */
    @Test public void aRoomLoadedInTheSmallWindowFillsTheScreenOnceItGrowsBack() {
        PagedRoom paged = pagedRoom();
        try {
            RoomPage first = new RoomPage(paged, "1", false);
            RoomPage second = new RoomPage(paged, "2", false);
            paged.current = first;
            LivePipRecord.addTo(new ArrayList<>());
            FrameLayout box = new FrameLayout(paged);
            ((ViewGroup) paged.pager.getParent()).addView(box, new FrameLayout.LayoutParams(1080, 2199));
            paged.inWindow = true;
            idle(100);
            // The window's own width here; the S22's was 495.
            int window = paged.getWindow().getDecorView().getWidth();
            assertTrue("a small window: " + window, window > 0 && window < 800);
            int tall = window * 16 / 9;
            LivePipRecord.onMove(1);
            paged.current = second;
            android.view.SurfaceView loaded = video(box, window, tall, 150);
            android.view.SurfaceView beside = video(box, window, window, 150);
            beside.setTranslationX(5000);
            android.view.SurfaceView sizedByTikTok = video(box, 1080, 1920, 150);
            android.view.SurfaceView guest = video(box, window / 2, window / 2, 0);
            android.view.SurfaceView filling = video(box, ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, 0);
            idle(1000);
            assertLayout("small while the window is", loaded, window, tall);

            paged.inWindow = false;
            PictureInPicture.onModeChanged(paged, false);
            idle(LivePipRecord.LEFT_DIALOG_CHECKS_MS[0]);
            int full = Math.round(tall * 1080f / window);
            assertLayout("the room it shows", loaded, 1080, full);
            assertEquals("its place from the top", 150,
                    ((FrameLayout.LayoutParams) loaded.getLayoutParams()).topMargin);
            assertLayout("the room loaded beside it", beside, 1080, 1080);
            assertLayout("sized by TikTok since", sizedByTikTok, 1080, 1920);
            assertLayout("a guest's own picture", guest, window / 2, window / 2);
            assertLayout("a video that fills its box", filling, ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);

            // TikTok puts the layout it kept back once more, a second on: the next look catches it.
            loaded.setLayoutParams(new FrameLayout.LayoutParams(window, tall));
            idle(3000);
            assertLayout("put back small", loaded, 1080, full);
        } finally {
            LivePipRecord.forget(paged);
        }
    }

    /**
     * #413: with TikTok's window dialog up, Next LIVE left the small window on the last room's
     * frame until it was expanded, 28 s on the S22, while the next room played under it. That
     * dialog goes the moment the next room shows its picture, and TikTok's page lets go of it, so
     * the room makes a new one the next time the window opens with it.
     */
    @Test public void theNextRoomsPictureTakesTheLastRoomsDialogOffTheSmallWindow() {
        PagedRoom paged = pagedRoom();
        boolean[] picture = {false};
        ReflectionHelpers.setStaticField(PictureInPicture.class, "pictures", pictureReader(picture));
        try {
            RoomPage first = new RoomPage(paged, "1", true);
            RoomPage second = new RoomPage(paged, "2", false);
            openSmallWindow(paged, first);

            LivePipRecord.onMove(1);
            paged.current = second;
            pageVideo(paged);
            idle(750);
            assertEquals("the last frame stays while the next room loads", 0, first.window.dismissed);
            picture[0] = true;
            idle(500);
            assertEquals(1, first.window.dismissed);
            assertFalse(first.window.showing);
            assertNull("the page let go of it", first.up);

            LivePipRecord.onMove(-1);
            paged.current = first;
            idle(5000);
            assertEquals("once", 1, first.window.dismissed);
            assertEquals("the next room had none up", 0, second.window.dismissed);
        } finally {
            closeSmallWindow(paged);
        }
    }

    /**
     * #413: a next room with no picture yet, or with no video at all, still takes the last room's
     * frame off the window once it has had its wait, the way that room's own videos go.
     */
    @Test public void aNextRoomWithNoPictureLosesTheLastRoomsDialogOnceItHasWaited() {
        for (boolean video : new boolean[] {true, false}) {
            PagedRoom paged = pagedRoom();
            ReflectionHelpers.setStaticField(PictureInPicture.class, "pictures",
                    pictureReader(new boolean[] {false}));
            try {
                RoomPage first = new RoomPage(paged, "1", true);
                openSmallWindow(paged, first);
                LivePipRecord.onMove(1);
                paged.current = new RoomPage(paged, "2", false);
                if (video) pageVideo(paged);
                idle(1250);
                assertEquals("with a video " + video, 0, first.window.dismissed);
                idle(500);
                assertEquals("with a video " + video, 1, first.window.dismissed);
                assertNull("with a video " + video, first.up);
            } finally {
                closeSmallWindow(paged);
            }
        }
    }

    /**
     * #413: Previous LIVE before the next room's picture came goes back to the first room, whose
     * own dialog still held its old frame. It stays until that room's video is seen moving under
     * it, since until then the dialog may be the one that shows the room. The same goes for a
     * Previous pressed before the pager had settled on the next room.
     */
    @Test public void goingBackBeforeThePictureLeavesNoOldFrameOverTheFirstRoom() {
        for (long gap : new long[] {750, 100}) {
            PagedRoom paged = pagedRoom();
            boolean[] picture = {false};
            ReflectionHelpers.setStaticField(PictureInPicture.class, "pictures", pictureReader(picture));
            try {
                RoomPage first = new RoomPage(paged, "1", true);
                openSmallWindow(paged, first);
                LivePipRecord.onMove(1);
                paged.current = new RoomPage(paged, "2", false);
                pageVideo(paged);
                idle(gap);
                assertEquals("after " + gap, 0, first.window.dismissed);

                LivePipRecord.onMove(-1);
                paged.current = first;
                pageVideo(paged);
                idle(1750);
                assertEquals("no picture seen under it, after " + gap, 0, first.window.dismissed);
                picture[0] = true;
                idle(1000);
                assertEquals("after " + gap, 1, first.window.dismissed);
            } finally {
                closeSmallWindow(paged);
            }
        }
    }

    /**
     * #413: Previous LIVE pressed just before Next LIVE's room had settled, as the pager starts back.
     * Each arrow's wait used to end on its own, so the first one's kept the next room's video alone
     * with the first room's page set aside, and that page then slid in and stayed hidden: a black
     * window for good. The first room had no dialog up either, its own having gone the arrow before.
     */
    @Test public void goingBackBeforeTheNextRoomSettledShowsTheFirstRoom() {
        PagedRoom paged = pagedRoom();
        ReflectionHelpers.setStaticField(PictureInPicture.class, "pictures", pictureReader(new boolean[] {true}));
        try {
            FrameLayout[] pages = slidingPages(paged);
            RoomPage first = new RoomPage(paged, "1", false);
            paged.current = first;
            LivePipRecord.addTo(new ArrayList<>());
            paged.inWindow = true;
            PictureInPicture.onModeChanged(paged, true);
            idle(1000);

            LivePipRecord.onMove(1);
            paged.current = new RoomPage(paged, "2", false);
            idle(600);
            paged.pager.scrollTo(0, 350);
            idle(60);
            LivePipRecord.onMove(-1);
            paged.current = first;
            // The first arrow's wait ends here, with the pager hardly on its way back.
            idle(200);
            paged.pager.scrollTo(0, 0);
            idle(2000);
            assertTrue("the first room shows", pages[0].getChildAt(0).isShown());

            LivePipRecord.onMove(1);
            paged.pager.scrollTo(0, 350);
            idle(2000);
            assertTrue("the next room shows", pages[1].getChildAt(0).isShown());
            assertFalse("with the first set aside", pages[0].getChildAt(0).isShown());
        } finally {
            closeSmallWindow(paged);
        }
    }

    /**
     * #413: the next room's picture is seen while TikTok can't say yet which room that is. What was
     * seen is under the last room's dialog all the same, and nothing looks again after it.
     */
    @Test public void aPictureSeenWithTheRoomUnknownStillTakesTheLastRoomsDialogDown() {
        PagedRoom paged = pagedRoom();
        ReflectionHelpers.setStaticField(PictureInPicture.class, "pictures", pictureReader(new boolean[] {true}));
        try {
            RoomPage first = new RoomPage(paged, "1", true);
            openSmallWindow(paged, first);
            LivePipRecord.onMove(1);
            paged.current = null;
            pageVideo(paged);
            idle(3000);
            assertEquals(1, first.window.dismissed);
        } finally {
            closeSmallWindow(paged);
        }
    }

    /** Two room pages one above the other in the pager, each with its video, the first on screen. */
    private static FrameLayout[] slidingPages(PagedRoom paged) {
        paged.pager.current = 0;
        FrameLayout[] pages = new FrameLayout[2];
        for (int i = 0; i < pages.length; i++) {
            pages[i] = new FrameLayout(paged);
            android.view.TextureView video = new android.view.TextureView(paged);
            pages[i].addView(video);
            paged.pager.addView(pages[i]);
            pages[i].layout(0, i * 350, 200, i * 350 + 350);
            video.layout(0, 0, 200, 350);
        }
        return pages;
    }

    /** #413: an arrow whose room never moved keeps the dialog, which shows that room live. */
    @Test public void anArrowThatWentNowhereKeepsTheRoomsDialog() {
        PagedRoom paged = pagedRoom();
        ReflectionHelpers.setStaticField(PictureInPicture.class, "pictures", pictureReader(new boolean[] {true}));
        try {
            RoomPage first = new RoomPage(paged, "1", true);
            openSmallWindow(paged, first);
            LivePipRecord.onMove(1);
            paged.pager.current = 1;
            idle(5000);
            assertEquals(0, first.window.dismissed);
            assertTrue(first.window.showing);
            assertSame(first.window, first.up);
        } finally {
            closeSmallWindow(paged);
        }
    }

    /** TikTok's small window opens on {@code page}'s room, whose video the pager shows. */
    private static void openSmallWindow(PagedRoom paged, RoomPage page) {
        paged.current = page;
        pageVideo(paged);
        LivePipRecord.addTo(new ArrayList<>());
        paged.inWindow = true;
        PictureInPicture.onModeChanged(paged, true);
    }

    private static void closeSmallWindow(PagedRoom paged) {
        LivePipRecord.forget(paged);
        ReflectionHelpers.setStaticField(PictureInPicture.class, "pictures",
                ReflectionHelpers.getStaticField(PictureInPicture.class, "PIXEL_COPY"));
        // Looks a test left posted go with its looper, and would keep the next test's from posting.
        ReflectionHelpers.setStaticField(PictureInPicture.class, "surfaceCheckDue", false);
        ReflectionHelpers.setStaticField(PictureInPicture.class, "settleDue", false);
    }

    /** A room page's video in the pager, laid out here since the stand-in pager lays out nothing. */
    private static void pageVideo(PagedRoom paged) {
        android.view.TextureView video = new android.view.TextureView(paged);
        paged.pager.addView(video);
        video.layout(0, 0, 200, 350);
    }

    /** Stands in for the window's read of a video's picture: answers {@code picture[0]}. */
    private static Object pictureReader(boolean[] picture) {
        try {
            Class<?> reader = Class.forName(PictureInPicture.class.getName() + "$PictureReader");
            java.lang.reflect.Method shows = Class.forName(PictureInPicture.class.getName() + "$Picture")
                    .getMethod("shows", boolean.class);
            shows.setAccessible(true);
            return java.lang.reflect.Proxy.newProxyInstance(reader.getClassLoader(), new Class<?>[] {reader},
                    (proxy, method, args) -> {
                        if (method.getName().equals("read")) shows.invoke(args[1], picture[0]);
                        return null;
                    });
        } catch (ReflectiveOperationException missing) {
            throw new AssertionError("no picture reader", missing);
        }
    }

    private static android.view.SurfaceView video(FrameLayout box, int width, int height, int top) {
        android.view.SurfaceView video = new android.view.SurfaceView(box.getContext());
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
        params.topMargin = top;
        box.addView(video, params);
        return video;
    }

    private static void assertLayout(String what, android.view.View video, int width, int height) {
        assertEquals(what, width + "x" + height, video.getLayoutParams().width + "x" + video.getLayoutParams().height);
    }

    private PagedRoom pagedRoom() {
        PagedRoom paged = Robolectric.buildActivity(PagedRoom.class).setup().get();
        ReflectionHelpers.setStaticField(LiveRecordChip.class, "host", new WeakReference<>(paged));
        return paged;
    }

    private static void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    /**
     * #413: a narrow window used to get two buttons, with Previous LIVE moved into the menu, and
     * making the window bigger didn't always bring Previous back. Every window keeps all three,
     * whatever size it's made or passes through, so there's nothing new to send as it changes.
     */
    @Test public void aLiveWindowKeepsPreviousWhateverItsSize() {
        Settings.LIVE_WINDOW_SHARE.save(true);
        try {
            List<Object> actions = new ArrayList<>(Collections.singletonList(LivePipRecord.button(room, LivePipRecord.STOP)));
            LivePipRecord.addTo(actions);
            assertEquals(List.of("Previous LIVE", "Hushfeed menu", "Next LIVE"), titles(actions));
            room.inWindow = true;
            for (int[] size : new int[][] {{108, 216}, {216, 108}, {300, 600}, {108, 216}}) {
                room.sized(size[0], size[1]);
                LivePipRecord.update(room);
                assertEquals("nothing new to send at " + size[0] + "x" + size[1], 0, room.sent);
            }
            assertFalse(LivePipRecord.menuHasPrevious());
            assertTrue("Previous has a button of its own, so the menu has none",
                    LiveWindowMenu.rows(new Object(), LivePipRecord.HIDDEN, false, null).isEmpty());
        } finally {
            LivePipRecord.forget(room);
            Settings.LIVE_WINDOW_SHARE.save(Settings.LIVE_WINDOW_SHARE.defaultValue);
        }
    }

    /**
     * #413: a phone that allows only two buttons gets the menu and Next, since moving on is what
     * the arrows are for, and the menu carries Previous LIVE, which goes up a room the way the
     * arrow does.
     */
    @Test public void aPhoneThatAllowsTwoButtonsHasPreviousInTheMenu() {
        Settings.LIVE_WINDOW_SHARE.save(true);
        room.most = 2;
        try {
            List<Object> actions = new ArrayList<>(Collections.singletonList(LivePipRecord.button(room, LivePipRecord.STOP)));
            LivePipRecord.addTo(actions);
            assertEquals(List.of("Hushfeed menu", "Next LIVE"), titles(actions));
            List<LiveWindowMenu.Row> rows = LiveWindowMenu.rows(new Object(), LivePipRecord.HIDDEN, false, null);
            assertEquals(1, rows.size());
            assertEquals("Previous LIVE", rows.get(0).label);
            assertTrue("there's a room above this one", rows.get(0).enabled);
            LiveWindowMenu.act(room, null, rows.get(0));
            assertEquals("the menu's Previous goes up a room", List.of(0), room.pager.asked);
        } finally {
            LivePipRecord.forget(room);
            Settings.LIVE_WINDOW_SHARE.save(Settings.LIVE_WINDOW_SHARE.defaultValue);
        }
    }

    /**
     * #413: with Keep watching in a small window off, Home leaves a LIVE with no window, so the
     * LIVE window's Share row and the choice under it wait for that switch in the settings screen,
     * as its other rows do. A build without the small window patch leaves the window to TikTok.
     */
    @Test public void theLiveWindowsShareRowsWaitForKeepWatching() {
        try {
            Settings.LIVE_WINDOW_SHARE.save(true);
            assertTrue(Settings.LIVE_WINDOW_SHARE.isAvailable());
            assertTrue(Settings.LIVE_WINDOW_SHARE_OPENS.isAvailable());

            Settings.PICTURE_IN_PICTURE.save(false);
            assertFalse(Settings.LIVE_WINDOW_SHARE.isAvailable());
            assertEquals(List.of(Settings.PICTURE_IN_PICTURE), Settings.LIVE_WINDOW_SHARE.getParentSettings());
            assertFalse("its choice waits for both", Settings.LIVE_WINDOW_SHARE_OPENS.isAvailable());
            assertEquals(List.of(Settings.PICTURE_IN_PICTURE, Settings.LIVE_WINDOW_SHARE),
                    Settings.LIVE_WINDOW_SHARE_OPENS.getParentSettings());

            Settings.PICTURE_IN_PICTURE.save(true);
            Settings.LIVE_WINDOW_SHARE.save(false);
            assertFalse(Settings.LIVE_WINDOW_SHARE_OPENS.isAvailable());

            SettingsStatus.pictureInPictureEnabled = false;
            Settings.PICTURE_IN_PICTURE.save(false);
            Settings.LIVE_WINDOW_SHARE.save(true);
            assertTrue(Settings.LIVE_WINDOW_SHARE.isAvailable());
            assertTrue(Settings.LIVE_WINDOW_SHARE.getParentSettings().isEmpty());
            assertTrue(Settings.LIVE_WINDOW_SHARE_OPENS.isAvailable());
        } finally {
            Settings.LIVE_WINDOW_SHARE.save(Settings.LIVE_WINDOW_SHARE.defaultValue);
        }
    }

    @Test public void onlyTheArrowsThemselvesCanChangeTheRoom() {
        Intent next = Shadows.shadowOf(LivePipRecord.arrow(room, LivePipRecord.ACTION_NEXT, true)
                .getActionIntent()).getSavedIntent();
        Intent previous = Shadows.shadowOf(LivePipRecord.arrow(room, LivePipRecord.ACTION_PREVIOUS, true)
                .getActionIntent()).getSavedIntent();
        assertTrue(LivePipRecord.fromTheButton(next));
        assertTrue(LivePipRecord.fromTheButton(previous));
        assertEquals(LivePipRecord.ACTION_NEXT, next.getAction());
        assertFalse(LivePipRecord.fromTheButton(new Intent(LivePipRecord.ACTION_NEXT)));
        assertFalse(LivePipRecord.fromTheButton(new Intent(LivePipRecord.ACTION_NEXT)
                .putExtra(LivePipRecord.EXTRA_TOKEN, "guessed")));
    }

    private static List<String> titles(List<Object> actions) {
        List<String> titles = new ArrayList<>();
        for (Object action : actions) titles.add(((RemoteAction) action).getTitle().toString());
        return titles;
    }

    private static List<String> titlesOf(List<RemoteAction> actions) {
        return titles(new ArrayList<>(actions));
    }
}
