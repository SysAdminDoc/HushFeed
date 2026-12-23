/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

/**
 * Comment sheet blur (#792): the video behind the comments blurs with the glass off too, in
 * TikTok's own shape and more at higher values, 0 leaves the sheet as it was, and the reading stops
 * once the sheet is closed. Also the box behind "more" and "Hide" in the creator's caption, which a
 * see-through sheet draws as a gap in the caption's letters.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CommentSheetBlurTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private HookStatus.Snapshot hooks;
    private GlassVideoBlur.Finder realFinder;
    private boolean oldOverlays;
    private int reads;

    /** The sheet's surface, whose window focus the test sets: Robolectric never gives a window any. */
    private static final class Surface extends LinearLayout {
        Surface(Context context) {
            super(context);
            setOrientation(VERTICAL);
        }

        @Override public boolean hasWindowFocus() {
            return true;
        }
    }

    /** A video filling the window, which answers each read at once. */
    private final class Video implements GlassVideoBlur.Source {
        final Rect bounds;

        Video(View root) {
            bounds = new Rect(0, 0, root.getWidth(), root.getHeight());
        }

        @Override public Rect bounds() {
            return bounds;
        }

        @Override public int bufferWidth() {
            return Math.max(1, bounds.width());
        }

        @Override public int bufferHeight() {
            return Math.max(1, bounds.height());
        }

        @Override public void read(Rect from, Bitmap into, GlassVideoBlur.Done done) {
            reads++;
            done.done(true);
        }

        @Override public boolean current() {
            return true;
        }
    }

    @Before public void setUp() {
        oldOverlays = SettingsStatus.videoOverlaysEnabled;
        SettingsStatus.videoOverlaysEnabled = true;
        hooks = HookStatus.snapshotAndClear();
        GlassSheets.resetForTests();
        realFinder = GlassVideoBlur.finder;
        GlassVideoBlur.finder = view -> new Video(view.getRootView());
    }

    @After public void tearDown() {
        SettingsStatus.videoOverlaysEnabled = oldOverlays;
        Settings.COMMENT_SHEET_OPACITY.resetToDefault();
        Settings.COMMENT_SHEET_BLUR.resetToDefault();
        Settings.GLASS_SHEETS.resetToDefault();
        GlassVideoBlur.finder = realFinder;
        GlassSheets.resetForTests();
        HookStatus.restore(hooks);
    }

    private static void frames(int millis) {
        for (int at = 0; at < millis; at += 16) ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS);
    }

    private static void settle(View view) {
        ShadowLooper.idleMainLooper();
        view.getViewTreeObserver().dispatchOnGlobalLayout();
    }

    /** A comment sheet of {@code fill} up from the bottom of the window, with a white list in it. */
    private static final class Comments {
        final FrameLayout root;
        final Surface sheet;
        final FrameLayout list;

        Comments(Activity activity, Drawable fill) {
            root = new FrameLayout(activity);
            sheet = new Surface(activity);
            sheet.setBackground(fill);
            FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 300);
            bottom.gravity = Gravity.BOTTOM;
            root.addView(sheet, bottom);
            list = new FrameLayout(activity);
            list.setBackground(new ColorDrawable(Color.WHITE));
            sheet.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 250));
            GlassSheets.commentSheetCreated(root);
            activity.setContentView(root);
            settle(root);
        }

        GlassSheets.Face face() {
            Drawable background = sheet.getBackground();
            return background instanceof GlassSheets.GlassColor ? ((GlassSheets.GlassColor) background).face
                    : background instanceof GlassSheets.GlassGradient ? ((GlassSheets.GlassGradient) background).face : null;
        }

        /** Closes the sheet the way TikTok does: still shown, moved down past the window's edge. */
        void close() {
            sheet.setTranslationY(root.getHeight());
            GlassSheets.commentShown(0f);
        }

        void open() {
            GlassSheets.commentShown(1f);
            sheet.setTranslationY(0f);
            GlassSheets.commentShown(300f);
        }

        /** One frame, which Robolectric never draws by itself. The sheet's background has no size before it. */
        void draw() {
            Bitmap bitmap = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bitmap));
            bitmap.recycle();
        }

        /** What's drawn at {@code x}, {@code y} of {@code view}, with red where the video would be. */
        int at(View view, int x, int y) {
            Bitmap bitmap = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.RED);
            root.draw(canvas);
            int[] rootAt = new int[2];
            int[] viewAt = new int[2];
            root.getLocationInWindow(rootAt);
            view.getLocationInWindow(viewAt);
            int color = bitmap.getPixel(viewAt[0] - rootAt[0] + x, viewAt[1] - rootAt[1] + y);
            bitmap.recycle();
            return color;
        }
    }

    private static Activity activity() {
        return Robolectric.buildActivity(Activity.class).setup().visible().get();
    }

    @Test public void theBlurStartsAtZeroAndGrowsWithTheValue() {
        assertEquals(0, Settings.COMMENT_SHEET_BLUR.defaultValue.intValue());
        assertFalse(Settings.COMMENT_SHEET_BLUR.rebootApp);
        for (boolean glass : new boolean[]{false, true}) {
            Settings.GLASS_SHEETS.save(glass);
            Settings.COMMENT_SHEET_BLUR.save(0);
            assertEquals("the glass keeps its own size at 0", GlassVideoBlur.BLUR_DP, GlassSheets.commentBlurDp(), 0f);
            float last = glass ? GlassVideoBlur.BLUR_DP : GlassSheets.COMMENT_BLUR_LEAST_DP;
            for (int value = 1; value <= 100; value++) {
                Settings.COMMENT_SHEET_BLUR.save(value);
                float dp = GlassSheets.commentBlurDp();
                assertTrue(value + ": " + dp + " after " + last, dp > last);
                last = dp;
            }
            assertEquals(GlassSheets.COMMENT_BLUR_MOST_DP, last, 0.001f);
        }
    }

    @Test public void atZeroTheSheetIsWhatItWas() {
        ColorDrawable fill = new ColorDrawable(Color.WHITE);
        Comments comments = new Comments(activity(), fill);
        assertSame(fill, comments.sheet.getBackground());
        assertEquals(300f, GlassSheets.commentShown(300f), 0f);
        Settings.COMMENT_SHEET_OPACITY.save(55);
        settle(comments.root);
        assertNull("the plain see-through sheet reads no video", comments.face());
        Settings.COMMENT_SHEET_OPACITY.save(100);
        Settings.GLASS_SHEETS.save(true);
        settle(comments.root);
        assertFalse(comments.face().plain);
        assertEquals(GlassSheets.TOP, comments.face().corners);
        assertEquals("the glass still lets the player shrink", 300f, GlassSheets.commentShown(300f), 0f);
    }

    @Test public void withTheGlassOffTheVideoBehindTheCommentsBlurs() {
        ColorDrawable fill = new ColorDrawable(Color.WHITE);
        Comments comments = new Comments(activity(), fill);
        Settings.COMMENT_SHEET_BLUR.save(40);
        settle(comments.root);
        GlassSheets.Face face = comments.face();
        assertNotNull(face);
        assertTrue(face.plain);
        assertTrue(face.blur.on());
        assertEquals("the fills over it open up", 0, comments.list.getBackground().getAlpha());
        assertEquals("the video stays full size behind it", 0f, GlassSheets.commentShown(300f), 0f);
        assertEquals("a solid sheet would hide it", 204, Color.alpha(face.tint(true)), 1);
        assertEquals("and it doesn't change with the first frame", face.tint(true), face.tint(false));
        comments.draw();
        frames(200);
        assertTrue(face.blur.hasFrame());
        Settings.COMMENT_SHEET_OPACITY.save(60);
        settle(comments.root);
        assertSame("the same sheet goes on", face, comments.face());
        assertEquals(153, Color.alpha(face.tint(true)), 1);
        assertEquals(153, Color.green(comments.at(comments.list, 100, 100)), 1);

        Settings.COMMENT_SHEET_BLUR.save(0);
        settle(comments.root);
        assertNull("only the opacity is left", comments.face());
        assertFalse(face.blur.watchingWindow());
        Settings.COMMENT_SHEET_OPACITY.save(100);
        settle(comments.root);
        assertSame(fill, comments.sheet.getBackground());
        assertEquals(255, comments.list.getBackground().getAlpha());
        assertEquals(300f, GlassSheets.commentShown(300f), 0f);
    }

    @Test public void withTheGlassOffTheSheetKeepsTikToksShapeAndHasNoRim() {
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(Color.WHITE);
        fill.setCornerRadii(new float[]{18, 18, 18, 18, 0, 0, 0, 0});
        Comments comments = new Comments(activity(), fill);
        Settings.COMMENT_SHEET_BLUR.save(40);
        settle(comments.root);
        GlassSheets.Face face = comments.face();
        assertEquals(GlassSheets.TOP, face.corners);
        assertEquals(18f, face.radius, 0f);
        int middle = comments.at(comments.sheet, 100, 100);
        assertEquals("a rim along the top edge", middle, comments.at(comments.sheet, 100, 0));
        assertEquals("a square corner", Color.RED, comments.at(comments.sheet, 0, 0));

        ((GradientDrawable) comments.sheet.getBackground()).setCornerRadius(0f);
        assertEquals("TikTok squared it", middle, comments.at(comments.sheet, 0, 0));

        Settings.GLASS_SHEETS.save(true);
        settle(comments.root);
        assertNotSame(face, comments.face());
        assertFalse("the glass brings its own shape", comments.face().plain);
        Settings.GLASS_SHEETS.save(false);
        settle(comments.root);
        assertTrue(comments.face().plain);
    }

    @Test public void whatTikTokPaintsMeanwhileIsThereWhenTheBlurGoes() {
        for (boolean gradient : new boolean[]{false, true}) {
            Settings.COMMENT_SHEET_BLUR.save(40);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(Color.WHITE);
            Comments comments = new Comments(activity(), gradient ? shape : new ColorDrawable(Color.WHITE));
            Drawable shown = comments.sheet.getBackground();
            if (gradient) ((GradientDrawable) shown).setColor(Color.BLACK);
            else ((ColorDrawable) shown).setColor(Color.BLACK);
            Settings.COMMENT_SHEET_BLUR.save(0);
            settle(comments.root);
            Drawable theirs = comments.sheet.getBackground();
            assertEquals(Color.BLACK, gradient ? ((GradientDrawable) theirs).getColor().getDefaultColor()
                    : ((ColorDrawable) theirs).getColor());
            assertEquals(255, theirs.getAlpha());
        }
    }

    @Test @Config(sdk = 30) public void beforeAndroid12TheBlurLeavesTheSheetAlone() {
        ColorDrawable fill = new ColorDrawable(Color.WHITE);
        Settings.COMMENT_SHEET_BLUR.save(80);
        Comments comments = new Comments(activity(), fill);
        assertSame(fill, comments.sheet.getBackground());
        assertEquals(300f, GlassSheets.commentShown(300f), 0f);
        Settings.COMMENT_SHEET_OPACITY.save(55);
        settle(comments.root);
        assertNull(comments.face());
        assertEquals(140, comments.sheet.getBackground().getAlpha(), 1);
    }

    @Test public void nothingReadsTheVideoOnceTheCommentsAreClosed() {
        Settings.COMMENT_SHEET_BLUR.save(40);
        closesAndOpens();
    }

    @Test public void theGlassStopsReadingWithTheCommentsClosedToo() {
        Settings.GLASS_SHEETS.save(true);
        closesAndOpens();
    }

    private void closesAndOpens() {
        Comments comments = new Comments(activity(), new ColorDrawable(Color.WHITE));
        GlassVideoBlur blur = comments.face().blur;
        comments.draw();
        reads = 0;
        frames(300);
        assertTrue("open, it reads", reads > 2);
        assertTrue(blur.hasFrame());

        comments.close();
        frames(100);
        reads = 0;
        frames((int) GlassVideoBlur.AWAY_MS + 200);
        assertEquals("a closed sheet still read the video", 0, reads);
        assertFalse("the loop went on after the sheet closed", blur.sampling());
        assertFalse("the last video's picture stayed for the next one", blur.hasFrame());
        assertFalse("the window was still watched", blur.watchingWindow());
        // The feed lays out and TikTok redraws the closed sheet: still nothing.
        settle(comments.root);
        blur.drawBehind(new Canvas(), comments.sheet, new Rect(0, 0, 100, 100), 0f);
        frames(200);
        assertFalse(blur.sampling());
        assertEquals(0, reads);

        comments.open();
        frames(200);
        assertTrue("it reads again once the comments open", reads > 0);
        assertTrue(blur.hasFrame());
        assertSame("the same sheet goes on", blur, comments.face().blur);
    }

    @Test public void aPhotoPostUnderTheCommentsNeedsNoReading() {
        Settings.COMMENT_SHEET_BLUR.save(40);
        Activity activity = activity();
        Comments comments = new Comments(activity, new ColorDrawable(Color.WHITE));
        View page = new View(activity);
        comments.root.addView(page, 0);
        settle(comments.root);
        comments.draw();
        Bitmap photo = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888);
        GlassSheets.photoBound(page, photo);
        assertSame("the photo is kept for the blur with the glass off", photo, GlassSheets.activePhoto(comments.sheet));
        comments.close();
        frames((int) GlassVideoBlur.AWAY_MS + 200);
        reads = 0;
        comments.open();
        settle(comments.root);
        frames(200);
        assertEquals(0, reads);
        assertFalse(comments.face().blur.sampling());
        Settings.COMMENT_SHEET_BLUR.save(0);
        GlassSheets.photoBound(page, photo);
        assertNull(GlassSheets.activePhoto(comments.sheet));
    }

    /** The blur can be turned on from the settings with a photo post already up, which binds nothing again. */
    @Test public void aPhotoPostThatWasUpBeforeTheBlurIsUnderTheComments() {
        Activity activity = activity();
        Comments comments = new Comments(activity, new ColorDrawable(Color.WHITE));
        View page = new View(activity);
        comments.root.addView(page, 0);
        settle(comments.root);
        Bitmap photo = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888);
        GlassSheets.photoBound(page, photo);
        assertNull("nothing blurs it yet", GlassSheets.activePhoto(comments.sheet));
        Settings.COMMENT_SHEET_BLUR.save(40);
        assertSame(photo, GlassSheets.activePhoto(comments.sheet));
        GlassSheets.photoBound(page, null);
        assertNull("the page let it go", GlassSheets.activePhoto(comments.sheet));
    }

    /** With the glass off, 95 was more solid than 100, so the blur all but went on the first step down. */
    @Test public void turningTheOpacityDownNeverMakesABlurredSheetMoreSolid() {
        Settings.COMMENT_SHEET_BLUR.save(40);
        Comments comments = new Comments(activity(), new ColorDrawable(Color.WHITE));
        int last = 255;
        for (int opacity = 100; opacity >= 40; opacity -= 5) {
            Settings.COMMENT_SHEET_OPACITY.save(opacity);
            settle(comments.root);
            int solid = Color.alpha(comments.face().tint(true));
            assertTrue(opacity + ": " + solid + " after " + last, solid <= last);
            last = solid;
        }
        assertEquals("40, as far down as the setting goes", 102, last);
    }

    /** Closed and opened again before the loop had stopped, which it then did with the sheet on its way up. */
    @Test public void commentsOpenedAgainRightAwayAreStillRead() {
        Settings.COMMENT_SHEET_BLUR.save(40);
        Comments comments = new Comments(activity(), new ColorDrawable(Color.WHITE));
        GlassVideoBlur blur = comments.face().blur;
        comments.draw();
        frames(200);
        comments.close();
        frames((int) GlassVideoBlur.AWAY_MS - 100);
        assertTrue("the loop hasn't stopped yet", blur.sampling());
        GlassSheets.commentShown(1f);
        frames(250);
        comments.sheet.setTranslationY(0f);
        reads = 0;
        frames(300);
        assertTrue("the loop stopped while the sheet came up", blur.sampling());
        assertTrue(reads > 0);
        assertTrue(blur.hasFrame());
    }

    /** The caption row as TikTok builds it: letters across the whole row, and "more" in its box over their end. */
    private static final class Caption {
        final FrameLayout row;
        final LinearLayout toggle;
        final View fade;
        final LinearLayout box;
        final View more;
        final Drawable fadeFill, boxFill = new ColorDrawable(Color.WHITE);

        Caption(Activity activity) {
            row = new FrameLayout(activity);
            View letters = new View(activity);
            letters.setBackground(new ColorDrawable(Color.BLUE));
            row.addView(letters, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
            toggle = new LinearLayout(activity);
            fade = new View(activity);
            fadeFill = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0x00FFFFFF, Color.WHITE});
            fade.setBackground(fadeFill);
            toggle.addView(fade, new LinearLayout.LayoutParams(20, 40));
            box = new LinearLayout(activity);
            box.setBackground(boxFill);
            // Text, with no background of its own, as TikTok's word is.
            more = new View(activity) {
                @Override protected void onDraw(Canvas canvas) {
                    canvas.drawColor(Color.GREEN);
                }
            };
            LinearLayout.LayoutParams word = new LinearLayout.LayoutParams(30, 40);
            word.leftMargin = 20;
            box.addView(more, word);
            toggle.addView(box);
            FrameLayout.LayoutParams end = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 40);
            end.gravity = Gravity.BOTTOM | Gravity.END;
            row.addView(toggle, end);
            CommentCaptionToggle.toggleCreated(toggle);
        }

        void assertTikToks() {
            assertSame(fadeFill, fade.getBackground());
            assertSame(boxFill, box.getBackground());
            assertEquals(View.LAYER_TYPE_NONE, row.getLayerType());
        }
    }

    @Test public void moreHasNoBoxAndNoLettersUnderItOnASeeThroughSheet() {
        Activity activity = activity();
        Comments comments = new Comments(activity, new ColorDrawable(Color.WHITE));
        Caption caption = new Caption(activity);
        comments.list.addView(caption.row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        settle(comments.root);
        caption.assertTikToks();
        assertEquals("solid, the box is TikTok's", Color.WHITE, comments.at(caption.box, 10, 20));

        Runnable[] ways = {
                () -> Settings.COMMENT_SHEET_OPACITY.save(55),
                () -> Settings.COMMENT_SHEET_BLUR.save(40),
                () -> Settings.GLASS_SHEETS.save(true),
        };
        for (int way = 0; way < ways.length; way++) {
            ways[way].run();
            settle(comments.root);
            int sheet = comments.at(comments.list, 100, 200);
            assertTrue("the sheet is see-through", Color.green(sheet) < 250);
            assertEquals(way + ": a box or letters beside \"more\"", sheet, comments.at(caption.box, 10, 20));
            assertEquals(way + ": the word itself stays", Color.GREEN, comments.at(caption.more, 15, 20));
            assertEquals(way + ": the letters before it stay", Color.BLUE, comments.at(caption.row, 5, 20));
            int start = Color.blue(comments.at(caption.fade, 2, 20)) - Color.green(comments.at(caption.fade, 2, 20));
            int end = Color.blue(comments.at(caption.fade, 17, 20)) - Color.green(comments.at(caption.fade, 17, 20));
            assertTrue(way + ": the letters fade out, " + start + " to " + end, start > 180 && end < 60);

            Settings.COMMENT_SHEET_OPACITY.resetToDefault();
            Settings.COMMENT_SHEET_BLUR.resetToDefault();
            Settings.GLASS_SHEETS.resetToDefault();
            settle(comments.root);
            caption.assertTikToks();
            assertEquals(way + ": solid again", Color.WHITE, comments.at(caption.box, 10, 20));
        }
    }

    @Test public void theCaptionFollowsTheSettingTheNextTimeTheCommentsOpen() {
        Activity activity = activity();
        Comments comments = new Comments(activity, new ColorDrawable(Color.WHITE));
        Caption caption = new Caption(activity);
        comments.list.addView(caption.row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        settle(comments.root);
        comments.close();
        Settings.COMMENT_SHEET_OPACITY.save(55);
        comments.open();
        assertTrue(caption.box.getBackground() instanceof CommentCaptionToggle.Eraser);
        comments.close();
        Settings.COMMENT_SHEET_OPACITY.save(100);
        comments.open();
        caption.assertTikToks();
    }

    @Test public void aRecycledCaptionGetsItsBoxBack() {
        Settings.COMMENT_SHEET_OPACITY.save(55);
        Activity activity = activity();
        Comments comments = new Comments(activity, new ColorDrawable(Color.WHITE));
        Caption caption = new Caption(activity);
        comments.list.addView(caption.row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        assertTrue("dressed as it comes in, before any layout",
                caption.box.getBackground() instanceof CommentCaptionToggle.Eraser);
        comments.list.removeView(caption.row);
        caption.assertTikToks();
        FrameLayout elsewhere = new FrameLayout(activity);
        comments.root.addView(elsewhere);
        elsewhere.addView(caption.row);
        settle(comments.root);
        assertTrue("still inside the sheet's own page", caption.box.getBackground() instanceof CommentCaptionToggle.Eraser);
        elsewhere.removeView(caption.row);
        activity.addContentView(elsewhere = new FrameLayout(activity),
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100));
        elsewhere.addView(caption.row);
        settle(comments.root);
        caption.assertTikToks();

        // TikTok gives the box another color: that's the one that comes back.
        elsewhere.removeView(caption.row);
        comments.list.addView(caption.row);
        ColorDrawable theirs = new ColorDrawable(Color.LTGRAY);
        caption.box.setBackground(theirs);
        settle(comments.root);
        assertTrue(caption.box.getBackground() instanceof CommentCaptionToggle.Eraser);
        Settings.COMMENT_SHEET_OPACITY.save(100);
        settle(comments.root);
        assertSame(theirs, caption.box.getBackground());
    }

    @Test public void anOpenedCaptionTallerThanTheScreenLosesTheBoxWithoutALayer() {
        Settings.COMMENT_SHEET_OPACITY.save(55);
        Activity activity = activity();
        Comments comments = new Comments(activity, new ColorDrawable(Color.WHITE));
        Caption caption = new Caption(activity);
        comments.list.addView(caption.row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        settle(comments.root);
        assertEquals(View.LAYER_TYPE_HARDWARE, caption.row.getLayerType());
        int tall = activity.getResources().getDisplayMetrics().heightPixels + 1;
        caption.row.layout(0, 0, caption.row.getWidth(), tall);
        caption.row.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals(View.LAYER_TYPE_NONE, caption.row.getLayerType());
        // "Hide" has a line of its own then: nothing to erase, and never a hole through the sheet.
        Bitmap under = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        under.eraseColor(Color.CYAN);
        caption.box.getBackground().draw(new Canvas(under));
        assertEquals(Color.CYAN, under.getPixel(10, 10));
    }

    @Test public void aBuildWithoutTheCaptionsHookSaysSoOnlyOnASeeThroughSheet() {
        GlassSheets.commentSheetHooked();
        GlassSheets.commentResizeHooked();
        GlassSheets.checkHooks();
        Comments comments = new Comments(activity(), new ColorDrawable(Color.WHITE));
        assertTrue(HookStatus.missing(GlassSheets.FAMILY).isEmpty());
        Settings.COMMENT_SHEET_OPACITY.save(55);
        settle(comments.root);
        assertEquals(1, HookStatus.missing(GlassSheets.FAMILY).size());
    }
}
