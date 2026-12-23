/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.L10n;

import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;
import com.ss.android.ugc.aweme.search.df.api.visualsearch.ISearchVisualSearchService;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowToast;

/** TikTok's visual search with the picture on screen, opened from the held Home tab (#784). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VisualSearchTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** A post as TikTok's model answers: a photo post, or a video with no pictures. */
    public static final class Post {
        final Object photos;
        final Info info;
        Post(boolean photo, Info info) {
            photos = photo ? new Object() : null;
            this.info = info;
        }
        public String getAid() { return "784"; }
        public Object getPhotoModeImageInfo() { return photos; }
        public Info getVisualSearchInfo() { return info; }
    }

    /** VisualSearchInfoStruct's author switch: 1, 0 or not sent. */
    public static final class Info {
        final Integer author;
        Info(Integer author) { this.author = author; }
        public Integer getAuthorVisualSearchEnable() { return author; }
    }

    public static final class Cell {
        public final Post aweme;
        public final String mEventType;
        Cell(Post aweme, String from) { this.aweme = aweme; mEventType = from; }
    }

    /** Not a public class, as TikTok's own implementation needn't be. */
    private static final class Fake implements ISearchVisualSearchService {
        boolean ready = true;
        RuntimeException broken;
        final List<Bitmap> pictures = new ArrayList<>();
        Post post;
        String from;

        @Override public boolean isFeatureAvailable() { return ready; }
        @Override public void LJIIZILJ(Activity activity, Bitmap picture, Post aweme, String enterFrom) {
            if (broken != null) throw broken;
            pictures.add(picture);
            post = aweme;
            from = enterFrom;
        }
        @Override public void LJJIIZI(long at, Bitmap picture, String key) { throw new AssertionError(); }
        @Override public void LJJJLL(Activity activity, Bitmap picture, Post aweme, String enterFrom, String source,
                                     boolean recycle, String token) { throw new AssertionError(); }
        @Override public String LJIJI(String first, String second) { throw new AssertionError(); }
    }

    /** Two ways in of the same shape, on a build that moved things. */
    public interface Twice {
        void one(Activity activity, Bitmap picture, Post aweme, String enterFrom);
        void two(Activity activity, Bitmap picture, Post aweme, String enterFrom);
    }

    private final Fake tikTok = new Fake();
    private final Object owner = new Object();
    private VisualSearch.Service service;
    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout root;
    private Bitmap photo;
    private Cell bound;

    @Before public void setUp() {
        service = VisualSearch.service;
        VisualSearch.service = () -> tikTok;
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = controller.get();
        Utils.setContext(activity);
        controller.pause().resume();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        ShadowToast.reset();
    }

    @After public void tearDown() {
        VisualSearch.service = service;
        controller.close();
    }

    /** A feed with one cell on screen, its photo filling it when it's a photo post. */
    private void show(Post post, boolean picture) {
        VerticalViewPager pager = new VerticalViewPager(activity);
        root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout cell = new FrameLayout(activity);
        pager.addView(cell, new FrameLayout.LayoutParams(-1, -1));
        if (picture) {
            photo = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888);
            photo.eraseColor(Color.BLUE);
            ImageView view = new ImageView(activity);
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
            view.setImageDrawable(new BitmapDrawable(activity.getResources(), photo));
            cell.addView(view, new FrameLayout.LayoutParams(-1, -1));
        }
        View comments = new View(activity);
        cell.addView(comments, new FrameLayout.LayoutParams(40, 40));
        GestureActions.registerCommentView(owner, comments);
        bound = new Cell(post, "homepage_follow");
        GestureActions.bindCommentView(owner, bound);
        idle();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void aPhotoPostsPictureGoesToTikToksVisualSearch() {
        Post post = new Post(true, null);
        show(post, true);
        assertTrue(VisualSearch.canSearch());

        VisualSearch.open(activity);
        idle();
        assertEquals(1, tikTok.pictures.size());
        Bitmap handed = tikTok.pictures.get(0);
        assertNotSame("TikTok got the bitmap that's on screen and may recycle it", photo, handed);
        assertEquals(300, handed.getWidth());
        assertEquals(400, handed.getHeight());
        assertEquals(Color.BLUE, handed.getPixel(150, 200));
        assertSame(post, tikTok.post);
        assertEquals("homepage_follow", tikTok.from);
        assertNull(ShadowToast.getTextOfLatestToast());

        // Nothing is left held once it's done.
        VisualSearch.open(activity);
        idle();
        assertEquals(2, tikTok.pictures.size());
    }

    @Test public void aPostWithNothingToReadSaysSo() {
        show(new Post(false, null), false);
        VisualSearch.open(activity);
        idle();
        assertTrue(tikTok.pictures.isEmpty());
        assertEquals(L10n.t("The picture couldn't be read. Try again."), ShadowToast.getTextOfLatestToast());
    }

    @Test public void aCreatorsNoIsKept() {
        show(new Post(true, new Info(0)), true);
        VisualSearch.open(activity);
        idle();
        assertTrue(tikTok.pictures.isEmpty());
        assertEquals(L10n.t("Image search is off for this post"), ShadowToast.getTextOfLatestToast());

        assertFalse(VisualSearch.refusedByCreator(new Post(true, new Info(1))));
        assertFalse("nothing sent isn't a no", VisualSearch.refusedByCreator(new Post(true, new Info(null))));
        assertFalse(VisualSearch.refusedByCreator(new Post(true, null)));
    }

    @Test public void itIsOnlyOfferedOverAPostWithTikToksSearchThere() {
        assertFalse("with no feed in front there's no picture", VisualSearch.canSearch());
        show(new Post(true, null), true);
        assertTrue(VisualSearch.canSearch());
        tikTok.ready = false;
        assertFalse(VisualSearch.canSearch());
        VisualSearch.service = () -> null;
        assertFalse(VisualSearch.canSearch());
        VisualSearch.service = () -> { throw new ClassNotFoundException(VisualSearch.SERVICE); };
        assertFalse(VisualSearch.canSearch());
    }

    @Test public void aSearchThatWontOpenSaysSo() {
        show(new Post(true, null), true);
        tikTok.broken = new IllegalStateException("moved");
        VisualSearch.open(activity);
        idle();
        assertEquals(L10n.t("TikTok didn't open that page"), ShadowToast.getTextOfLatestToast());
    }

    @Test public void theWayInIsKnownByItsShape() {
        Post post = new Post(true, null);
        assertEquals("LJIIZILJ", VisualSearch.opener(ISearchVisualSearchService.class, activity, post).getName());
        assertNull("two alike say nothing", VisualSearch.opener(Twice.class, activity, post));
        assertNull(VisualSearch.opener(ISearchVisualSearchService.class, activity, "another model"));
    }
}
