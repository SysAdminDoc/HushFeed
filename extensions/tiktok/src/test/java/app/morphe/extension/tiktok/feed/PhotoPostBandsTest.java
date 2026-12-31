/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Color;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.lang.reflect.Method;
import java.util.List;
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

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor;

/** The report lists what lies across a photo post, so a line on it is named by where it is (#777). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h780dp-xxhdpi")
public class PhotoPostBandsTest {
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
        public Object getPhotoModeImageInfo() { return photos ? this : null; }
        /** The item TikTok hands the video tracker holds the post. */
        public Object getAweme() { return this; }
    }

    @Before @After public void clean() throws Exception {
        PhotoPostBands.resetForTests();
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

    private static void show(Activity activity, Post post) throws Exception {
        tracker("update", post);
        tracker("onPlaying", post.getAid());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(PhotoPostBands.SETTLED_MS, TimeUnit.MILLISECONDS);
        PhotoPostBands.look(activity);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(PhotoPostBands.SETTLED_MS, TimeUnit.MILLISECONDS);
    }

    private static void band(ViewGroup root, View view, int width, int height, int top) {
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(width, height, Gravity.TOP);
        at.topMargin = top;
        root.addView(view, at);
    }

    @Test public void aPhotoPostsLinesAreListedWithTheirPlaceAndColor() throws Exception {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            activity.setContentView(root, new ViewGroup.LayoutParams(1080, 2100));
            View line = new View(activity);
            line.setBackgroundColor(Color.BLACK);
            band(root, line, 1080, 3, 1800);
            View button = new View(activity);
            button.setBackgroundColor(Color.RED);
            band(root, button, 120, 120, 900);
            View away = new View(activity);
            away.setBackgroundColor(Color.GREEN);
            away.setVisibility(View.GONE);
            band(root, away, 1080, 40, 400);
            // Nothing drawn and not thin: a frame that only holds others.
            band(root, new FrameLayout(activity), 1080, 600, 100);
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            show(activity, new Post("video", false));
            assertTrue("read on a video", PhotoPostBands.sectionForTests().lines().isEmpty());

            show(activity, new Post("photos", true));
            List<String> lines = PhotoPostBands.sectionForTests().lines();
            int[] at = new int[2];
            line.getLocationInWindow(at);
            assertTrue(lines.toString(), lines.contains(at[1] + " to " + (at[1] + 3) + " View, color #FF000000"));
            String all = lines.toString();
            assertFalse("a button isn't a band: " + all, all.contains("#FFFF0000"));
            assertFalse("a hidden view isn't there: " + all, all.contains("#FF00FF00"));
            assertFalse("a bare frame draws nothing: " + all, all.contains("FrameLayout"));

            // Read once a post, and again for the next one.
            line.setBackgroundColor(Color.WHITE);
            show(activity, new Post("photos", true));
            assertEquals(lines, PhotoPostBands.sectionForTests().lines());
            show(activity, new Post("more photos", true));
            assertTrue(PhotoPostBands.sectionForTests().lines().toString().contains("View, color #FFFFFFFF"));
        }
    }
}
