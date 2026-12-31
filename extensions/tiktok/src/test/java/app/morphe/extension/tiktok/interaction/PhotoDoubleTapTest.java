/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor;
import app.morphe.extension.tiktok.settings.Settings;

/** The Double tap choice on the black beside a photo, where TikTok's tap listener isn't (#784). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h800dp-xxhdpi")
public class PhotoDoubleTapTest {
    private static final int PAGER = 0x7f0a59e5;

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** A post by TikTok's own getters, with photos or without. */
    public static final class Post {
        private final String id;
        private final boolean photos;

        Post(String id, boolean photos) {
            this.id = id;
            this.photos = photos;
        }

        public String getAid() { return id; }
        public String getShareUrl() { return "https://www.tiktok.com/@me/photo/" + id; }
        public Object getPhotoModeImageInfo() { return photos ? this : null; }
        /** The item TikTok hands the video tracker holds the post. */
        public Object getAweme() { return this; }
    }

    private Activity activity;
    private FrameLayout root;
    private FrameLayout pager;
    private ClipboardManager clipboard;

    @Before public void setUp() throws Exception {
        reset();
        Settings.DOUBLE_TAP_ACTION.save("copy_link");
    }

    @After public void reset() throws Exception {
        Settings.DOUBLE_TAP_ACTION.resetToDefault();
        GestureActions.forgetDoubleTaps();
        tracker("resetForTests");
    }

    private static void tracker(String name, Object... arguments) throws Exception {
        for (Method method : CurrentVideoAuthor.class.getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterTypes().length != arguments.length) continue;
            method.setAccessible(true);
            method.invoke(null, arguments);
            return;
        }
        throw new AssertionError(name);
    }

    private static void show(Post post) throws Exception {
        tracker("update", post);
        tracker("onPlaying", post.getAid());
    }

    /** A photo page: the pager over the whole window, a picture across its middle and a button by it. */
    private void open(Activity shown) {
        activity = shown;
        Utils.setActivity(shown);
        PhotoDoubleTap.pagerForTests(shown.getPackageName(), PAGER);
        clipboard = (ClipboardManager) shown.getSystemService(Context.CLIPBOARD_SERVICE);
        root = new FrameLayout(shown);
        shown.setContentView(root, new ViewGroup.LayoutParams(1080, 2100));
        pager = new FrameLayout(shown);
        pager.setId(PAGER);
        root.addView(pager, new FrameLayout.LayoutParams(1080, 2100));
        View picture = new View(shown);
        // TikTok's listener on the picture: a second touch there asks for a double tap.
        picture.setOnTouchListener(new View.OnTouchListener() {
            private long last = -10_000;

            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
                if (event.getEventTime() - last < 300) GestureActions.onDoubleTap(event);
                last = event.getEventTime();
                return true;
            }
        });
        FrameLayout.LayoutParams middle = new FrameLayout.LayoutParams(1080, 800, Gravity.TOP);
        middle.topMargin = 600;
        pager.addView(picture, middle);
        View button = new View(shown);
        button.setClickable(true);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(140, 140, Gravity.TOP | Gravity.END);
        corner.topMargin = 1600;
        root.addView(button, corner);
        idle(10);
        PhotoDoubleTap.sync(shown);
        PhotoDoubleTap.sync(shown);
    }

    private static void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }

    private void tap(float x, float y) {
        int[] at = new int[2];
        root.getLocationInWindow(at);
        long down = SystemClock.uptimeMillis();
        MotionEvent press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x + at[0], y + at[1], 0);
        activity.getWindow().getCallback().dispatchTouchEvent(press);
        idle(40);
        MotionEvent lift = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x + at[0], y + at[1], 0);
        activity.getWindow().getCallback().dispatchTouchEvent(lift);
        press.recycle();
        lift.recycle();
    }

    /** What two quick taps at a point copied, or null. The clipboard and the taps are forgotten after. */
    private String doubleTap(float x, float y) {
        clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
        tap(x, y);
        idle(100);
        tap(x, y);
        idle(20);
        String copied = String.valueOf(clipboard.getPrimaryClip().getItemAt(0).getText());
        idle(2_000);
        return copied.isEmpty() ? null : copied;
    }

    @Test public void theBlackBesideAPhotoRunsTheDoubleTapToo() throws Exception {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            open(controller.get());
            show(new Post("11", true));
            String link = "https://www.tiktok.com/@me/photo/11";
            assertEquals("on the picture TikTok asks, as before", link, doubleTap(500, 1000));
            assertEquals("above the picture", link, doubleTap(500, 200));
            assertEquals("and under it", link, doubleTap(500, 1900));
        }
    }

    @Test public void onlyThePhotosOwnBlackCounts() throws Exception {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            open(controller.get());
            show(new Post("12", true));
            assertEquals("a button has a tap of its own", null, doubleTap(1080 - 70, 1670));

            tap(500, 200);
            idle(1_000);
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
            tap(500, 200);
            assertEquals("two slow taps", "", String.valueOf(clipboard.getPrimaryClip().getItemAt(0).getText()));
            idle(1_000);

            Settings.DOUBLE_TAP_ACTION.save("default");
            assertEquals("TikTok's own choice is TikTok's to make", null, doubleTap(500, 200));
            Settings.DOUBLE_TAP_ACTION.save("copy_link");

            View page = new View(activity);
            page.setBackgroundColor(Color.WHITE);
            root.addView(page, new FrameLayout.LayoutParams(1080, 2100));
            idle(10);
            assertEquals("a page over the photos", null, doubleTap(500, 200));
            root.removeView(page);

            show(new Post("13", false));
            assertEquals("a video hears every tap itself", null, doubleTap(500, 200));
        }
    }

    @Test public void anActionRunsOnceWhereTikTokAsked() throws Exception {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            open(controller.get());
            show(new Post("14", true));
            int[] copies = {0};
            clipboard.addPrimaryClipChangedListener(() -> copies[0]++);
            tap(500, 1000);
            idle(100);
            tap(500, 1000);
            idle(20);
            assertEquals("once, not again from the window", 1, copies[0]);
            assertTrue(GestureActions.askedForDoubleTapSince(0));
        }
    }
}
