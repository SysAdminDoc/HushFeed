/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.search.pages.visualsearch.landingpage.VisualSearchDetailSingleActivity;

import java.io.File;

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
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowToast;

/** The picture Translate sends and the app that gets it, from a paused post and the crop screen (#765). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PictureTranslateTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int MORE = 0x7804f001;
    private static final int FRAME = 0x7804f002;
    private static final int PICTURE = 0x7804f003;

    private PictureTranslate.Address address;
    private ScreenPicture.WindowReader windowReader;
    private ActivityController<? extends Activity> controller;

    @Before public void setUp() {
        address = PictureTranslate.address;
        windowReader = ScreenPicture.windowReader;
        PictureTranslate.address = (context, file) -> Uri.fromFile(file);
        ShadowToast.reset();
    }

    @After public void tearDown() {
        PictureTranslate.address = address;
        ScreenPicture.windowReader = windowReader;
        Settings.PAUSED_TRANSLATE.save(false);
        if (controller != null) controller.close();
    }

    private <T extends Activity> T screen(Class<T> type) {
        ActivityController<T> made = Robolectric.buildActivity(type).setup().visible();
        controller = made;
        idle();
        return made.get();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void install(Activity activity, String app) throws Exception {
        ComponentName target = new ComponentName(app, app + ".PictureActivity");
        ShadowPackageManager packages = Shadows.shadowOf(activity.getPackageManager());
        packages.addActivityIfNotPresent(target);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SEND, "image/*");
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        packages.addIntentFilterForActivity(target, filter);
    }

    private static Bitmap filled(int width, int height, int color) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    /** Red, green, blue and yellow quarters, so a crop says where it came from. */
    private static Bitmap quarters(int width, int height) {
        Bitmap bitmap = filled(width, height, Color.RED);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean right = x >= width / 2;
                row[x] = y < height / 2 ? right ? Color.GREEN : Color.RED : right ? Color.YELLOW : Color.BLUE;
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1);
        }
        return bitmap;
    }

    private static Bitmap sent(Intent intent) {
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        return BitmapFactory.decodeFile(uri.getPath());
    }

    private static void assertColor(int expected, int actual) {
        for (int shift : new int[]{0, 8, 16}) {
            assertEquals(Integer.toHexString(actual), (expected >> shift) & 0xff, (actual >> shift) & 0xff, 12);
        }
    }

    private Intent send(Activity activity, Bitmap picture) throws Exception {
        PictureTranslate.send(activity, picture);
        Utils.awaitBackgroundTasksForTests();
        idle();
        return Shadows.shadowOf(activity).getNextStartedActivity();
    }

    @Test public void googleTranslateGetsThePictureBeforeTheGoogleApp() throws Exception {
        Activity activity = screen(Activity.class);
        install(activity, PictureTranslate.GOOGLE_APP);
        Intent lens = send(activity, filled(40, 40, Color.RED));
        assertEquals(PictureTranslate.GOOGLE_APP, lens.getPackage());
        install(activity, PictureTranslate.TRANSLATE_APP);
        Intent translate = send(activity, filled(40, 40, Color.RED));
        assertEquals(PictureTranslate.TRANSLATE_APP, translate.getPackage());

        assertEquals(Intent.ACTION_SEND, translate.getAction());
        assertEquals("image/jpeg", translate.getType());
        assertTrue((translate.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertEquals("the grant covers the clip", translate.<Uri>getParcelableExtra(Intent.EXTRA_STREAM),
                translate.getClipData().getItemAt(0).getUri());
    }

    @Test public void anotherPictureAppIsOfferedWithoutGoogles() throws Exception {
        Activity activity = screen(Activity.class);
        install(activity, "org.example.reader");
        assertEquals(Intent.ACTION_CHOOSER, send(activity, filled(40, 40, Color.RED)).getAction());
    }

    @Test public void aPhoneWithNoSuchAppSaysSo() throws Exception {
        Activity activity = screen(Activity.class);
        assertNull(send(activity, filled(40, 40, Color.RED)));
        assertEquals(L10n.t("No app here reads pictures. Install the Google app."), ShadowToast.getTextOfLatestToast());
    }

    @Test public void noPictureSaysSo() throws Exception {
        Activity activity = screen(Activity.class);
        assertNull(send(activity, null));
        assertEquals(L10n.t("The picture couldn't be read. Try again."), ShadowToast.getTextOfLatestToast());
    }

    @Test public void theFileIsHeldTo1600AndOnlyTheLastOneStays() throws Exception {
        Activity activity = screen(Activity.class);
        install(activity, PictureTranslate.GOOGLE_APP);
        File folder = new File(activity.getCacheDir(), "picture");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        File old = new File(folder, "hushfeed_translate_1.jpg");
        File tiktoks = new File(folder, "avatar.jpg");
        assertTrue(old.createNewFile() | tiktoks.createNewFile());

        Bitmap read = sent(send(activity, filled(1000, 2000, Color.TRANSPARENT)));
        assertEquals(800, read.getWidth());
        assertEquals(1600, read.getHeight());
        assertColor(Color.WHITE, read.getPixel(400, 800));
        assertFalse("the last picture stayed", old.exists());
        assertTrue("TikTok's own file went", tiktoks.exists());
        assertEquals(2, folder.list().length);
    }

    @Test public void aSmallPictureKeepsItsSize() {
        Bitmap ready = PictureTranslate.ready(filled(300, 200, Color.RED));
        assertEquals(300, ready.getWidth());
        assertEquals(200, ready.getHeight());
    }

    @Test public void aFrameMapsToThePicturesOwnPixels() {
        // A 2000x1000 bitmap shown as a 1000x500 drawable, fitted to a 500 wide view 100 down.
        Matrix fit = new Matrix();
        fit.setScale(0.5f, 0.5f);
        fit.postTranslate(0, 100);
        assertEquals(new Rect(1000, 0, 2000, 1000),
                ScreenPicture.inBitmap(new RectF(250, 100, 500, 350), 0, 0, fit, 1000, 500, 2000, 1000));
        // Past the edge is cut to the picture, padding is taken off, and off it entirely is null.
        assertEquals(new Rect(0, 0, 1000, 1000),
                ScreenPicture.inBitmap(new RectF(-40, 60, 260, 900), 10, 0, fit, 1000, 500, 2000, 1000));
        assertNull(ScreenPicture.inBitmap(new RectF(0, 0, 500, 90), 0, 0, fit, 1000, 500, 2000, 1000));
    }

    @Test public void thePhotoInFrontIsPickedNotTheShadeOverIt() {
        Activity activity = screen(Activity.class);
        FrameLayout root = new FrameLayout(activity);
        ImageView behind = image(activity, new BitmapDrawable(activity.getResources(), filled(10, 10, Color.RED)));
        ImageView photo = image(activity, new BitmapDrawable(activity.getResources(), filled(10, 10, Color.BLUE)));
        ImageView shade = image(activity, new GradientDrawable());
        ImageView plain = image(activity, new ColorDrawable(Color.BLACK));
        ImageView small = image(activity, new BitmapDrawable(activity.getResources(), filled(10, 10, Color.GREEN)));
        for (View view : new View[]{behind, photo, shade, plain}) root.addView(view);
        root.addView(small, new FrameLayout.LayoutParams(180, 180, Gravity.CENTER));
        activity.setContentView(root);
        idle();
        int x = root.getWidth() / 2;
        int y = root.getHeight() / 2;
        assertSame(photo, ScreenPicture.at(root, x, y));
        photo.setVisibility(View.GONE);
        assertSame(behind, ScreenPicture.at(root, x, y));
        behind.setAlpha(0f);
        assertNull(ScreenPicture.at(root, x, y));
    }

    /** A picture that can't be drawn off screen comes off the window, inside the frame. */
    @Test public void aPictureThatWontDrawIsCopiedOffTheWindow() {
        Activity activity = screen(Activity.class);
        ImageView stubborn = new ImageView(activity) {
            @Override public void draw(android.graphics.Canvas canvas) {
                if (!canvas.isHardwareAccelerated()) throw new IllegalArgumentException("Software rendering doesn't support hardware bitmaps");
                super.draw(canvas);
            }
        };
        activity.setContentView(stubborn, new ViewGroup.LayoutParams(600, 600));
        idle();
        int[] at = new int[2];
        stubborn.getLocationOnScreen(at);
        Rect[] asked = new Rect[1];
        Bitmap copied = filled(10, 10, Color.RED);
        ScreenPicture.windowReader = (window, part, reader) -> {
            asked[0] = part;
            reader.read(copied);
        };
        Bitmap[] got = new Bitmap[1];
        ScreenPicture.read(activity, stubborn, new Rect(at[0] + 100, at[1] + 50, at[0] + 300, at[1] + 250), read -> got[0] = read);
        assertSame(copied, got[0]);
        int[] inWindow = new int[2];
        stubborn.getLocationInWindow(inWindow);
        assertEquals(new Rect(inWindow[0] + 100, inWindow[1] + 50, inWindow[0] + 300, inWindow[1] + 250), asked[0]);
    }

    private static ImageView image(Activity activity, android.graphics.drawable.Drawable drawable) {
        ImageView view = new ImageView(activity);
        view.setImageDrawable(drawable);
        view.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return view;
    }

    /** The crop frame, which answers where it stands the way TikTok's does. */
    public static final class Frame extends View {
        Rect target = new Rect();

        public Frame(Activity activity) {
            super(activity);
        }

        public Rect getTargetRectOnScreen() {
            return target;
        }
    }

    /** The crop screen: a 2:1 picture across the top, the crop frame over it, "..." in the corner. */
    private VisualSearchDetailSingleActivity cropScreen(Frame[] frame, boolean mirrored) {
        VisualSearchDetailSingleActivity activity = screen(VisualSearchDetailSingleActivity.class);
        CropTranslateButton.putIdForTests("48.3.3:qw", MORE);
        CropTranslateButton.putIdForTests("48.3.3:q0", FRAME);
        CropTranslateButton.putIdForTests("48.3.3:q1", PICTURE);
        FrameLayout root = new FrameLayout(activity);
        ImageView picture = new ImageView(activity);
        picture.setId(PICTURE);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        BitmapDrawable drawable = new BitmapDrawable(activity.getResources(), quarters(400, 200));
        picture.setImageDrawable(drawable);
        root.addView(picture, new FrameLayout.LayoutParams(1000, 500));
        frame[0] = new Frame(activity);
        frame[0].setId(FRAME);
        root.addView(frame[0], new FrameLayout.LayoutParams(1000, 500));
        ImageView more = new ImageView(activity);
        more.setId(MORE);
        more.setLayoutDirection(mirrored ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(72, 72, Gravity.TOP | (mirrored ? Gravity.LEFT : Gravity.RIGHT));
        corner.topMargin = 60;
        corner.leftMargin = corner.rightMargin = 48;
        root.addView(more, corner);
        activity.setContentView(root);
        idle();
        return activity;
    }

    private static CropTranslateButton button(Activity activity) {
        ViewGroup content = activity.findViewById(android.R.id.content);
        CropTranslateButton found = null;
        for (int i = 0; i < content.getChildCount(); i++) {
            if (content.getChildAt(i) instanceof CropTranslateButton button) {
                assertNull("two buttons", found);
                found = button;
            }
        }
        return found;
    }

    @Test public void theCropScreenGetsOneButtonBesideMore() {
        for (boolean mirrored : new boolean[]{false, true}) {
            Settings.PAUSED_TRANSLATE.save(true);
            VisualSearchDetailSingleActivity activity = cropScreen(new Frame[1], mirrored);
            CropTranslateButton.offer(activity);
            CropTranslateButton.offer(activity);
            idle();
            CropTranslateButton button = button(activity);
            assertNotNull(button);
            button.onPreDraw();
            assertEquals(View.VISIBLE, button.getVisibility());
            View more = activity.findViewById(MORE);
            int[] at = new int[2];
            int[] moreAt = new int[2];
            button.getLocationInWindow(at);
            more.getLocationInWindow(moreAt);
            if (mirrored) assertEquals(moreAt[0] + more.getWidth() + 24, at[0]);
            else assertEquals(moreAt[0] - 24, at[0] + button.getWidth());
            assertEquals(moreAt[1] + more.getHeight() / 2, at[1] + button.getHeight() / 2, 1);

            more.setVisibility(View.GONE);
            button.onPreDraw();
            assertEquals("it leaves with the header", View.INVISIBLE, button.getVisibility());

            Settings.PAUSED_TRANSLATE.save(false);
            CropTranslateButton.offer(activity);
            assertNull("the switch went off", button(activity));
            controller.close();
        }
    }

    @Test public void onlyTheCropScreenGetsIt() {
        Settings.PAUSED_TRANSLATE.save(true);
        Activity first = screen(Activity.class);
        PausedVideoButtons.install(first);
        try (var other = Robolectric.buildActivity(Activity.class).setup();
                var crop = Robolectric.buildActivity(VisualSearchDetailSingleActivity.class).setup()) {
            assertNull(button(other.get()));
            assertNotNull(button(crop.get()));
        }
    }

    @Test public void theCropScreenSendsWhatsInTheFrame() throws Exception {
        Settings.PAUSED_TRANSLATE.save(true);
        Frame[] frame = new Frame[1];
        VisualSearchDetailSingleActivity activity = cropScreen(frame, false);
        install(activity, PictureTranslate.GOOGLE_APP);
        CropTranslateButton.offer(activity);
        idle();
        int[] at = new int[2];
        frame[0].getLocationOnScreen(at);
        // The right half of the bottom half: yellow, 200x100 of the bitmap's 400x200.
        frame[0].target = new Rect(at[0] + 500, at[1] + 250, at[0] + 1000, at[1] + 500);
        button(activity).performClick();
        Utils.awaitBackgroundTasksForTests();
        idle();
        Bitmap read = sent(Shadows.shadowOf(activity).getNextStartedActivity());
        assertEquals(200, read.getWidth());
        assertEquals(100, read.getHeight());
        assertColor(Color.YELLOW, read.getPixel(100, 50));

        // With no frame to go by, the whole picture goes.
        frame[0].target = new Rect();
        button(activity).performClick();
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertEquals(400, sent(Shadows.shadowOf(activity).getNextStartedActivity()).getWidth());
    }
}
