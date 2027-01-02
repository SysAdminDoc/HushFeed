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
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * Glass sheets and menus (#549): a sheet's solid surface becomes see-through glass of its own
 * color with Pill corners' radius, the fills in that color under it open up, a sheet or dialog in
 * its own window blurs the screen behind it on Android 12 and up (or the activity under it while it
 * shows, where the phone can't blur across windows), the side menu blurs the page under it while
 * TikTok says it's shown, and with the switch off everything goes back.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GlassSheetsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private HookStatus.Snapshot hooks;
    private FakeBackdrop backdrop;
    private boolean oldOverlays;

    /** Stands in for the phone's blurs and writes down each one asked for. */
    private static final class FakeBackdrop implements GlassSheets.Backdrop {
        boolean available = true;
        final List<String> calls = new ArrayList<>();

        @Override public boolean windowBlurAvailable(Window window) {
            return available;
        }

        @Override public void blurBehind(Window window, int radius) {
            calls.add("behind " + radius);
        }

        @Override public void blurBackground(Window window, int radius) {
            calls.add("background " + radius);
        }

        @Override public void blurView(View view, float radius) {
            calls.add("view " + view.getTag() + (radius > 0f ? " on" : " off"));
        }
    }

    /** Named like TikTok's side bar fragment, which is how the menu tells its kind. */
    private static final class FakeProfileSidebarPageFragment {
    }

    @Before public void setUp() {
        oldOverlays = SettingsStatus.videoOverlaysEnabled;
        hooks = HookStatus.snapshotAndClear();
        GlassSheets.resetForTests();
        backdrop = new FakeBackdrop();
        GlassSheets.backdrop = backdrop;
    }

    @After public void tearDown() {
        SettingsStatus.videoOverlaysEnabled = oldOverlays;
        Settings.COMMENT_SHEET_OPACITY.resetToDefault();
        Settings.GLASS_SHEETS.save(false);
        Settings.GLASS_NO_DIM.resetToDefault();
        Settings.GLASS_OPACITY.save("standard");
        Settings.GLASS_CORNERS.save("round");
        GlassSheets.resetForTests();
        HookStatus.restore(hooks);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** Lets the window lay out, then runs its layout listeners once more for certain. */
    private static void settle(View view) {
        idle();
        view.getViewTreeObserver().dispatchOnGlobalLayout();
    }

    private static View block(Activity activity, String tag, int width, int height, int color) {
        View view = new View(activity);
        view.setTag(tag);
        view.setBackground(new ColorDrawable(color));
        view.setLayoutParams(new LinearLayout.LayoutParams(width, height));
        return view;
    }

    @Test public void theSwitchIsOffByDefaultAndNeedsNoRestart() {
        assertEquals("glass_sheets", Settings.GLASS_SHEETS.key);
        assertFalse(Settings.GLASS_SHEETS.defaultValue);
        assertFalse(Settings.GLASS_SHEETS.rebootApp);
    }

    @Test public void theTintKeepsMostOfTheSheetsColorAndGlassOpacityMovesIt() {
        assertEquals(0.78f, GlassSheets.share(true, "standard"), 0.001f);
        assertEquals(0.9f, GlassSheets.share(false, "standard"), 0.001f);
        assertTrue(GlassSheets.share(true, "frosted") > GlassSheets.share(true, "standard"));
        assertTrue(GlassSheets.share(true, "light") < GlassSheets.share(true, "standard"));
        // Most see-through still leaves text readable over anything.
        assertEquals(0.6f, GlassSheets.share(true, "clear"), 0.001f);
        assertEquals(0.8f, GlassSheets.share(false, "clear"), 0.001f);
        // A window with nothing blurred behind it is nearly solid, so busy text can't read through.
        assertEquals(0.96f, GlassSheets.solidShare("standard"), 0.001f);
        assertEquals(0.92f, GlassSheets.solidShare("clear"), 0.001f);
        assertTrue(GlassSheets.solidShare("frosted") > GlassSheets.solidShare("standard"));
        assertTrue(GlassSheets.solidShare("frosted") <= 0.98f);
    }

    @Test public void aWindowGetsThePhonesBlurThenTheActivityUnderItBlurredThenASolidTint() {
        assertEquals(GlassSheets.Backing.WINDOW_BLUR, GlassSheets.backing(true, true, true));
        assertEquals(GlassSheets.Backing.WINDOW_BLUR, GlassSheets.backing(true, true, false));
        assertEquals(GlassSheets.Backing.BLUR_UNDER, GlassSheets.backing(true, false, true));
        assertEquals(GlassSheets.Backing.SOLID_TINT, GlassSheets.backing(true, false, false));
        // Before Android 12 nothing blurs, whatever the phone says.
        assertEquals(GlassSheets.Backing.SOLID_TINT, GlassSheets.backing(false, true, true));
        assertEquals(GlassSheets.Backing.SOLID_TINT, GlassSheets.backing(false, false, true));
    }

    @Test public void pillCornersSetTheSheetsRadius() {
        assertEquals(24f, GlassSheets.radiusPx("standard", 2f), 0.001f);
        assertEquals(40f, GlassSheets.radiusPx("rounder", 2f), 0.001f);
        assertEquals(32f, GlassSheets.radiusPx("25", 2f), 0.001f);
        assertEquals(56f, GlassSheets.radiusPx("round", 2f), 0.001f);
    }

    @Test public void theCornersFollowWhereTheSurfaceSits() {
        // A sheet up from the bottom, a drawer in from the right, a full page and a card.
        assertEquals(GlassSheets.TOP, GlassSheets.corners(new Rect(0, 900, 1080, 2400), 1080, 2400, 2.625f));
        assertEquals(GlassSheets.LEFT, GlassSheets.corners(new Rect(240, 0, 1080, 2400), 1080, 2400, 2.625f));
        assertEquals(GlassSheets.RIGHT, GlassSheets.corners(new Rect(0, 60, 800, 2400), 1080, 2400, 2.625f));
        assertEquals(0, GlassSheets.corners(new Rect(0, 0, 1080, 2400), 1080, 2400, 2.625f));
        assertEquals(GlassSheets.ALL, GlassSheets.corners(new Rect(60, 600, 1020, 1400), 1080, 2400, 2.625f));
    }

    @Test public void theGlassLetsWhatsBehindShowThroughInTheSheetsOwnColor() {
        GlassSheets.Face face = new GlassSheets.Face(1f, Color.WHITE, 12f);
        GlassSheets.GlassColor glass = new GlassSheets.GlassColor(face);
        glass.setBounds(0, 0, 100, 100);
        Bitmap bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.RED);
        glass.draw(canvas);
        int middle = bitmap.getPixel(50, 50);
        assertEquals(255, Color.red(middle));
        assertTrue("some red shows through: " + Integer.toHexString(middle), Color.green(middle) < 245);
        assertTrue("mostly the sheet's white: " + Integer.toHexString(middle), Color.green(middle) > 200);
        assertEquals("the corner is rounded off", Color.RED, bitmap.getPixel(0, 0));
        assertEquals(PixelFormat.TRANSLUCENT, glass.getOpacity());

        // TikTok painting its surface again recolors the glass, still see-through.
        glass.setColor(Color.BLACK);
        canvas.drawColor(Color.RED);
        glass.draw(canvas);
        middle = bitmap.getPixel(50, 50);
        assertTrue(Integer.toHexString(middle), Color.red(middle) > 0 && Color.red(middle) < 60);
        assertEquals(Color.BLACK, glass.getColor());
    }

    @Test public void commentOpacityKeepsTheVideoBehindOnlyTheSheetAndRestoresOnPauseOrReset() {
        SettingsStatus.videoOverlaysEnabled = true;
        assertEquals(100, Settings.COMMENT_SHEET_OPACITY.defaultValue.intValue());
        assertFalse(Settings.COMMENT_SHEET_OPACITY.rebootApp);
        assertEquals(200f, GlassSheets.commentShown(200f), 0f);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        LinearLayout sheet = dressedCommentSheet(activity, root);
        Drawable nativeFill = sheet.getBackground();
        View list = sheet.getChildAt(0);
        Settings.COMMENT_SHEET_OPACITY.save(40);
        settle(root);
        assertEquals(0f, GlassSheets.commentShown(200f), 0f);
        assertEquals(-1f, GlassSheets.commentShown(-1f), 0f);
        assertEquals(0, list.getBackground().getAlpha());
        assertEquals(1f, list.getAlpha(), 0f);
        assertEquals(102, Color.green(drawnOverRed(root, list)), 1);
        Settings.COMMENT_SHEET_OPACITY.save(70);
        settle(root);
        assertEquals(179, Color.green(drawnOverRed(root, list)), 1);
        app.morphe.extension.shared.settings.PausedProcess.set(true);
        try {
            settle(root);
            assertSame(nativeFill, sheet.getBackground());
            assertEquals(255, list.getBackground().getAlpha());
            assertEquals(200f, GlassSheets.commentShown(200f), 0f);
        } finally {
            app.morphe.extension.shared.settings.PausedProcess.set(false);
        }
        settle(root);
        assertEquals(179, Color.green(drawnOverRed(root, list)), 1);
        Settings.COMMENT_SHEET_OPACITY.save(100);
        settle(root);
        assertSame(nativeFill, sheet.getBackground());
        assertEquals(255, list.getBackground().getAlpha());
        assertEquals(200f, GlassSheets.commentShown(200f), 0f);
    }

    @Test public void aCommentOverrideKeepsTheGlassBlurAndLeavesOtherSheetsAlone() {
        SettingsStatus.videoOverlaysEnabled = false;
        Settings.COMMENT_SHEET_OPACITY.save(55);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        LinearLayout sheet = dressedCommentSheet(activity, root);
        assertEquals(255, sheet.getBackground().getAlpha());
        assertEquals(220f, GlassSheets.commentShown(220f), 0f);
        SettingsStatus.videoOverlaysEnabled = true;
        Settings.GLASS_SHEETS.save(true);
        settle(root);
        GlassSheets.Face face = ((GlassSheets.GlassColor) sheet.getBackground()).face;
        assertNotNull(face.blur);
        assertEquals(140, Color.alpha(face.tint(true)), 1);
        assertEquals(140, Color.alpha(face.tint(false)), 1);
        GlassSheets.Face other = new GlassSheets.Face(1f, Color.BLACK, 0f);
        assertEquals(199, Color.alpha(other.tint(true)), 1);
        Settings.COMMENT_SHEET_OPACITY.save(100);
        settle(root);
        assertSame(face, ((GlassSheets.GlassColor) sheet.getBackground()).face);
        assertEquals(199, Color.alpha(face.tint(true)), 1);
    }

    @Test public void nativeFadesAndRecolorsSurviveAnOpacityChange() {
        SettingsStatus.videoOverlaysEnabled = true;
        Settings.COMMENT_SHEET_OPACITY.save(55);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        LinearLayout sheet = dressedCommentSheet(activity, root);
        Drawable fill = sheet.getBackground();
        fill.setAlpha(0);
        settle(root);
        assertEquals(0, sheet.getBackground().getAlpha());
        assertEquals(255, sheet.getChildAt(0).getBackground().getAlpha());
        ((ColorDrawable) fill).setColor(Color.BLACK);
        settle(root);
        assertEquals(140, sheet.getBackground().getAlpha(), 1);
        assertEquals(255, sheet.getChildAt(0).getBackground().getAlpha());
        Settings.COMMENT_SHEET_OPACITY.save(100);
        settle(root);
        assertEquals(Color.BLACK, ((ColorDrawable) sheet.getBackground()).getColor());
    }

    @Test public void aMissingResizeHookLeavesTheWholeSheetAlone() {
        SettingsStatus.videoOverlaysEnabled = true;
        Settings.COMMENT_SHEET_OPACITY.save(55);
        GlassSheets.commentSheetHooked();
        GlassSheets.checkHooks();
        assertEquals(220f, GlassSheets.commentShown(220f), 0f);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout sheet = dressedCommentSheet(activity, new FrameLayout(activity));
        assertEquals(255, sheet.getBackground().getAlpha());
    }

    @Test public void inPlaceGradientRepaintDoesNotKeepTheSliderAlphaAfterReset() {
        SettingsStatus.videoOverlaysEnabled = true;
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        LinearLayout sheet = dressedCommentSheet(activity, root);
        for (boolean layout : new boolean[]{true, false}) {
            GradientDrawable nativeFill = new GradientDrawable();
            nativeFill.setColor(Color.WHITE);
            sheet.setBackground(nativeFill);
            Settings.COMMENT_SHEET_OPACITY.save(55);
            settle(root);
            GradientDrawable current = (GradientDrawable) sheet.getBackground();
            assertEquals(140, current.getAlpha(), 1);
            current.setColor(Color.BLACK);
            if (layout) settle(root);
            Settings.COMMENT_SHEET_OPACITY.save(100);
            settle(root);
            assertEquals(255, sheet.getBackground().getAlpha());
            assertEquals(Color.BLACK, ((GradientDrawable) sheet.getBackground()).getColor().getDefaultColor());
        }
    }

    @Test public void lateFillsAndReusedCommentSheetsKeepTheirOwnColorAndScrim() {
        SettingsStatus.videoOverlaysEnabled = true;
        Settings.COMMENT_SHEET_OPACITY.save(55);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(0x44000000);
        LinearLayout sheet = dressedCommentSheet(activity, root);
        GradientDrawable dark = new GradientDrawable();
        dark.setColor(Color.BLACK);
        dark.setCornerRadius(18f);
        sheet.setBackground(dark);
        View bar = block(activity, "footer", ViewGroup.LayoutParams.MATCH_PARENT, 50, Color.BLACK);
        sheet.addView(bar);
        settle(root);
        assertEquals(140, sheet.getBackground().getAlpha(), 1);
        assertEquals(0, bar.getBackground().getAlpha());
        assertEquals(255, sheet.getChildAt(0).getBackground().getAlpha());
        assertEquals(0x44, root.getBackground().getAlpha());
        GlassSheets.Sheet tracked = GlassSheets.sheetAt(root);
        assertTrue(tracked.listening);
        activity.setContentView(new FrameLayout(activity));
        idle();
        assertFalse(tracked.listening);
        assertSame(dark, sheet.getBackground());
        assertEquals(255, dark.getAlpha());
        assertEquals(255, bar.getBackground().getAlpha());
        activity.setContentView(root);
        settle(root);
        assertSame(tracked, GlassSheets.sheetAt(root));
        assertTrue(tracked.listening);
        assertEquals(0, bar.getBackground().getAlpha());
    }

    @Test public void theCommentSheetBecomesGlassAndComesBackWithTheSwitchOff() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        ColorDrawable surface = new ColorDrawable(Color.WHITE);
        sheet.setBackground(surface);
        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 300);
        bottom.gravity = Gravity.BOTTOM;
        root.addView(sheet, bottom);
        View header = block(activity, "header", ViewGroup.LayoutParams.MATCH_PARENT, 50, Color.GRAY);
        View list = block(activity, "list", ViewGroup.LayoutParams.MATCH_PARENT, 200, Color.WHITE);
        View badge = block(activity, "badge", 20, 20, Color.WHITE);
        sheet.addView(header);
        sheet.addView(list);
        sheet.addView(badge);

        // As TikTok calls it: in onViewCreated, before the view is in the window.
        GlassSheets.commentSheetCreated(root);
        activity.setContentView(root);
        settle(root);

        Drawable glass = sheet.getBackground();
        assertTrue("the surface is glass: " + glass, glass instanceof GlassSheets.GlassColor);
        assertTrue("still a ColorDrawable to TikTok", glass instanceof ColorDrawable);
        assertEquals(Color.WHITE, ((ColorDrawable) glass).getColor());
        assertEquals("a sheet up from the bottom rounds its top", GlassSheets.TOP, ((GlassSheets.GlassColor) glass).face.corners);
        assertNotNull("the comment sheet blurs the video behind it", ((GlassSheets.GlassColor) glass).face.blur);
        assertEquals("the list in the sheet's white opens up", 0, list.getBackground().getAlpha());
        assertEquals("a small white badge keeps its fill", 255, badge.getBackground().getAlpha());
        assertEquals("a header in another color keeps it", 255, header.getBackground().getAlpha());

        Settings.GLASS_SHEETS.save(false);
        root.requestLayout();
        settle(root);
        assertSame("TikTok's surface is back", surface, sheet.getBackground());
        assertEquals(255, list.getBackground().getAlpha());
    }

    /** A comment sheet in TikTok's white over a list in the same white, dressed as glass in {@code root}. */
    private static LinearLayout dressedCommentSheet(Activity activity, FrameLayout root) {
        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(new ColorDrawable(Color.WHITE));
        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 300);
        bottom.gravity = Gravity.BOTTOM;
        root.addView(sheet, bottom);
        sheet.addView(block(activity, "list", ViewGroup.LayoutParams.MATCH_PARENT, 250, Color.WHITE));
        GlassSheets.commentSheetCreated(root);
        activity.setContentView(root);
        settle(root);
        return sheet;
    }

    @Test public void aPollAnswerInSeeThroughCommentsDropsTheSolidFillItPaintsItself() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        LinearLayout sheet = dressedCommentSheet(activity, root);
        View answer = new View(activity);
        sheet.addView(answer);
        android.graphics.Paint fill = new android.graphics.Paint();
        fill.setColor(Color.BLACK);
        app.morphe.extension.tiktok.comment.PollResults.answerPainted(answer, fill);
        assertEquals("the answer stayed a black box over the video (#784)", 0, fill.getAlpha());

        // Outside the sheet, and on comments TikTok draws solid, the box keeps its color.
        fill.setColor(Color.BLACK);
        app.morphe.extension.tiktok.comment.PollResults.answerPainted(new View(activity), fill);
        assertEquals(255, fill.getAlpha());
        Settings.GLASS_SHEETS.save(false);
        root.requestLayout();
        settle(root);
        app.morphe.extension.tiktok.comment.PollResults.answerPainted(answer, fill);
        assertEquals(255, fill.getAlpha());
    }

    /** The color drawn in the middle of {@code view}, with red behind the sheet where the video would be. */
    private static int drawnOverRed(View root, View view) {
        Bitmap bitmap = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.RED);
        root.draw(canvas);
        int[] rootAt = new int[2];
        int[] viewAt = new int[2];
        root.getLocationInWindow(rootAt);
        view.getLocationInWindow(viewAt);
        int color = bitmap.getPixel(viewAt[0] - rootAt[0] + view.getWidth() / 2,
                viewAt[1] - rootAt[1] + view.getHeight() / 2);
        bitmap.recycle();
        return color;
    }

    /**
     * TikTok painting the comment sheet's surface see-through hides the glass, and the list it had
     * opened up stayed clear, so the sheet showed the video sharp, with no tint and no blur (#645).
     * The list gets TikTok's fill back the moment the glass goes, and opens up again once TikTok
     * paints its surface solid.
     */
    @Test public void aSurfaceTikTokPaintsSeeThroughGivesItsFillsBack() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        LinearLayout sheet = dressedCommentSheet(activity, root);
        View list = sheet.getChildAt(0);
        assertTrue(sheet.getBackground() instanceof GlassSheets.GlassColor);
        assertEquals(0, list.getBackground().getAlpha());
        int glass = drawnOverRed(root, list);
        assertTrue("the glass is mostly the sheet's white: " + Integer.toHexString(glass), Color.green(glass) > 180);

        ((ColorDrawable) sheet.getBackground()).setColor(Color.TRANSPARENT);
        assertEquals("the list stayed open with no glass over it", 255, list.getBackground().getAlpha());
        int theirs = drawnOverRed(root, list);
        assertEquals("the sheet went clear over the video: " + Integer.toHexString(theirs), Color.WHITE, theirs);

        ((ColorDrawable) sheet.getBackground()).setColor(Color.WHITE);
        settle(root);
        assertEquals("the glass is back, so the list opens up again", 0, list.getBackground().getAlpha());
        assertTrue(Color.green(drawnOverRed(root, list)) > 180);
    }

    /**
     * TikTok giving the comment sheet's surface another background lets the glass go, and the list
     * it had opened up stayed clear: over a see-through background the sheet showed the video with
     * no tint and no blur (#645). The list gets its fill back.
     */
    @Test public void aSurfaceTikTokTakesBackGivesItsFillsBack() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        LinearLayout sheet = dressedCommentSheet(activity, root);
        View list = sheet.getChildAt(0);
        assertEquals(0, list.getBackground().getAlpha());

        sheet.setBackground(new ColorDrawable(0x40FFFFFF));
        root.requestLayout();
        settle(root);
        int shown = drawnOverRed(root, list);
        assertTrue("the sheet went clear over the video: " + Integer.toHexString(shown), Color.green(shown) > 180);
    }

    @Test public void withTheSwitchOffTheCommentSheetIsLeftAlone() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        ColorDrawable surface = new ColorDrawable(Color.WHITE);
        root.setBackground(surface);
        GlassSheets.commentSheetCreated(root);
        activity.setContentView(root);
        idle();
        assertSame(surface, root.getBackground());
        assertTrue(HookStatus.missing(GlassSheets.FAMILY).isEmpty());
    }

    private Dialog sheetDialog(Activity activity, View surface) {
        Dialog dialog = new Dialog(activity);
        FrameLayout content = new FrameLayout(activity);
        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 200);
        bottom.gravity = Gravity.BOTTOM;
        content.addView(surface, bottom);
        dialog.setContentView(content);
        dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        dialog.show();
        idle();
        return dialog;
    }

    /** TikTok binds the slides beside the screen too, and hands over no picture for any of them. */
    @Test public void onlyThePhotoPagesOnTheScreenAreUnderTheSheet() {
        Settings.GLASS_SHEETS.save(true);
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            FrameLayout root = new FrameLayout(activity);
            View page = new View(activity);
            View next = new View(activity);
            View panel = new View(activity);
            root.addView(page);
            root.addView(next);
            root.addView(panel);
            activity.setContentView(root);
            settle(root);
            next.setTranslationX(root.getWidth());
            GlassSheets.photoBound(page);
            GlassSheets.photoBound(next);
            assertEquals(List.of(page), GlassSheets.photosUnder(panel));
            page.setTranslationX(-root.getWidth() / 2f);
            next.setTranslationX(root.getWidth() / 2f);
            assertEquals("both halves while the slides change", Set.of(page, next),
                    Set.copyOf(GlassSheets.photosUnder(panel)));
            page.setTranslationX(-root.getWidth());
            next.setTranslationX(0);
            assertEquals(List.of(next), GlassSheets.photosUnder(panel));
            next.setVisibility(View.INVISIBLE);
            assertEquals(List.of(), GlassSheets.photosUnder(panel));
            next.setVisibility(View.VISIBLE);
            Settings.GLASS_SHEETS.save(false);
            assertEquals("a solid sheet draws nothing", List.of(), GlassSheets.photosUnder(panel));
            Settings.GLASS_SHEETS.save(true);
            root.removeView(next);
            assertEquals(List.of(), GlassSheets.photosUnder(panel));
        }
    }

    @Test public void heldMessageAndInboxPopupBlurOnlyTheActivityBelowThem() {
        Settings.GLASS_SHEETS.save(true);
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            View content = activity.findViewById(android.R.id.content);
            content.setTag("inbox");
            View body = block(activity, "menu", 320, 200, Color.BLACK);
            PopupWindow popup = new PopupWindow(body, 320, 200);
            popup.showAtLocation(content, Gravity.CENTER, 0, 0);
            GlassSheets.popupShown(popup);
            settle(body);
            assertTrue(body.getBackground() instanceof GlassSheets.GlassColor);
            assertTrue(backdrop.calls.toString(), backdrop.calls.contains("view inbox on"));
            GlassSheets.popupShown(popup);
            popup.dismiss();
            idle();
            assertEquals(List.of("view inbox on", "view inbox off"), backdrop.calls);
        }
    }

    /** A chat's list with two messages in it, under a top bar. */
    private static ListView chat(Activity activity, LinearLayout screen) {
        ListView chat = new ListView(activity);
        chat.setTag("chat");
        chat.setAdapter(new BaseAdapter() {
            @Override public int getCount() {
                return 2;
            }

            @Override public Object getItem(int position) {
                return position;
            }

            @Override public long getItemId(int position) {
                return position;
            }

            @Override public View getView(int position, View old, ViewGroup parent) {
                FrameLayout row = new FrameLayout(activity);
                row.setLayoutParams(new AbsListView.LayoutParams(-1, 60));
                View bubble = new View(activity);
                bubble.setTag("bubble " + position);
                bubble.setBackground(new ColorDrawable(position == 0 ? Color.RED : Color.BLUE));
                row.addView(bubble, new FrameLayout.LayoutParams(80, 60));
                return row;
            }
        });
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.addView(new View(activity), new LinearLayout.LayoutParams(-1, 40));
        screen.addView(chat, new LinearLayout.LayoutParams(-1, 200));
        return chat;
    }

    private static Bitmap drawn(View view, Drawable drawable) {
        Bitmap picture = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        drawable.draw(new Canvas(picture));
        return picture;
    }

    /** #866: holding a message blurred that message with the rest of the chat. */
    @Test public void theHeldMessageStaysSharpOverTheBlurredChat() {
        Settings.GLASS_SHEETS.save(true);
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            LinearLayout screen = new LinearLayout(activity);
            ListView chat = chat(activity, screen);
            activity.setContentView(screen);
            settle(screen);
            View held = chat.findViewWithTag("bubble 1");
            ViewGroup content = activity.findViewById(android.R.id.content);
            assertSame("TikTok hands over the bubble, and its row is what's drawn",
                    held.getParent(), GlassHeldRow.rowOf(held));
            assertNull("not in the blurred view", GlassHeldRow.over(new View(activity), content));

            GlassHeldRow row = GlassHeldRow.over(held, content);
            assertNotNull(row);
            ViewGroup host = (ViewGroup) content.getParent();
            Rect at = GlassVideoBlur.boundsInWindow(held);
            Bitmap picture = drawn(host, row);
            assertEquals(Color.BLUE, picture.getPixel(at.left + 10, at.top + 30));
            assertEquals("only the held row", 0, picture.getPixel(at.left + 10, at.top - 30));

            // TikTok slides the row up to make room, and the list still cuts it off at its top.
            View slid = (View) held.getParent();
            slid.setTranslationY(-80f);
            Rect list = GlassVideoBlur.boundsInWindow(chat);
            picture = drawn(host, row);
            assertEquals(Color.BLUE, picture.getPixel(at.left + 10, list.top + 5));
            assertEquals(0, picture.getPixel(at.left + 10, list.top - 5));
            slid.setAlpha(0f);
            assertEquals(0, drawn(host, row).getPixel(at.left + 10, list.top + 5));
            row.remove();
        }
    }

    @Test public void theChatsMenuKeepsItsMessageOutOfTheBlurOnlyWhileItsUp() {
        Settings.GLASS_SHEETS.save(true);
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            FrameLayout root = new FrameLayout(activity);
            LinearLayout screen = new LinearLayout(activity);
            ListView chat = chat(activity, screen);
            screen.setTag("chat");
            root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
            // The one that sits in the chat's own window: a clear cover with the panels in it.
            FrameLayout menu = new FrameLayout(activity);
            menu.addView(block(activity, "actions", 100, 100, Color.BLACK), new FrameLayout.LayoutParams(100, 100));
            root.addView(menu, new FrameLayout.LayoutParams(-1, -1));
            activity.setContentView(root);
            settle(root);
            GlassSheets.messageMenuShown(menu, chat.findViewWithTag("bubble 0"));
            settle(root);
            root.getViewTreeObserver().dispatchOnPreDraw();
            assertTrue(backdrop.calls.toString(), backdrop.calls.contains("view chat on"));
            assertTrue("under the menu's panels", menu.getBackground() instanceof GlassHeldRow);
            menu.setVisibility(View.GONE);
            root.getViewTreeObserver().dispatchOnPreDraw();
            assertTrue(backdrop.calls.toString(), backdrop.calls.contains("view chat off"));
            assertNull(menu.getBackground());

            View content = activity.findViewById(android.R.id.content);
            View body = block(activity, "menu", 100, 100, Color.BLACK);
            PopupWindow popup = new PopupWindow(body, 100, 100);
            popup.showAtLocation(content, Gravity.CENTER, 0, 0);
            GlassSheets.popupShown(popup);
            GlassSheets.messageHeld(chat.findViewWithTag("bubble 1"));
            settle(body);
            GlassSheets.Behind behind = GlassSheets.sheetAt(body).behind;
            assertTrue(behind.on);
            assertNotNull(behind.heldRow());
            popup.dismiss();
            idle();
            assertNull(behind.heldRow());
        }
    }

    /** TikTok covers the chat at 85% while the menu is up, which hid the blur under it (#866). */
    @Test @Config(sdk = {30, 33}) public void tikTokCoversTheBlurredChatOnlyALittle() {
        boolean blurs = android.os.Build.VERSION.SDK_INT >= 31;
        assertEquals("TikTok's own with the switch off", 0.85f, GlassSheets.heldDim(0.85f), 0f);
        Settings.GLASS_SHEETS.save(true);
        assertEquals(blurs ? GlassSheets.DIM_OVER_BLUR : 0.85f, GlassSheets.heldDim(0.85f), 0f);
        assertEquals("the closing end of the fade", 0f, GlassSheets.heldDim(0f), 0f);
        Settings.GLASS_NO_DIM.save(true);
        assertEquals(blurs ? 0f : 0.85f, GlassSheets.heldDim(0.85f), 0f);
        Settings.GLASS_SHEETS.save(false);
        assertEquals("it needs the glass", 0.85f, GlassSheets.heldDim(0.85f), 0f);
    }

    /** Stands in for TikTok's photo holder. */
    public static final class Holder {
        final ImageView image;

        Holder(ImageView image) {
            this.image = image;
        }

        public ImageView getImageView() {
            return image;
        }

        /** The picture's place in the window with no scaling in it, as TikTok's answers. */
        public RectF Q7() {
            int[] corner = new int[2];
            image.getLocationInWindow(corner);
            RectF picture = new RectF(0, 100, 200, 300);
            picture.offset(corner[0], corner[1]);
            return picture;
        }
    }

    @Test public void theHolderSaysWhereASquarePhotoIsOnItsPage() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            FrameLayout root = new FrameLayout(activity);
            FrameLayout page = new FrameLayout(activity);
            ImageView image = new ImageView(activity);
            page.addView(image, new FrameLayout.LayoutParams(-1, -1));
            root.addView(page, new FrameLayout.LayoutParams(200, 400));
            activity.setContentView(root);
            settle(root);
            Rect at = GlassVideoBlur.boundsInWindow(page);
            RectF picture = new RectF();
            GlassSheets.photoBound(page);
            assertFalse("no holder yet", GlassSheets.pictureOn(page, picture));
            Holder holder = new Holder(image);
            GlassSheets.photoPictureFrom("Q7");
            GlassSheets.photoHeldBy(holder);
            assertTrue(GlassSheets.pictureOn(page, picture));
            assertEquals(new RectF(at.left, at.top + 100, at.left + 200, at.top + 300), picture);
            page.setPivotX(0f);
            page.setPivotY(0f);
            page.setScaleX(0.5f);
            page.setScaleY(0.5f);
            assertTrue(GlassSheets.pictureOn(page, picture));
            assertEquals(new RectF(at.left, at.top + 50, at.left + 100, at.top + 150), picture);
            GlassSheets.photoPictureFrom("gone");
            assertFalse("a holder without the method is left alone", GlassSheets.pictureOn(page, picture));
        }
    }

    @Test public void messageBannerAndInlineLongPressUseTheirOwnSurfaces() {
        Settings.GLASS_SHEETS.save(true);
        try (var owner = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = owner.get();
            FrameLayout root = new FrameLayout(activity);
            View chat = block(activity, "conversation", 360, 480, Color.WHITE);
            root.addView(chat, new FrameLayout.LayoutParams(-1, -1));
            View menu = block(activity, "actions", 300, 180, Color.BLACK);
            root.addView(menu, new FrameLayout.LayoutParams(300, 180));
            View banner = block(activity, "notification", 300, 72, Color.BLACK);
            GlassSheets.notificationCreated(banner);
            root.addView(banner, new FrameLayout.LayoutParams(300, 72));
            activity.setContentView(root);
            settle(root);
            assertTrue(banner.getBackground() instanceof GlassSheets.GlassColor);
            assertFalse(chat.getBackground() instanceof GlassSheets.GlassColor);
            assertTrue("the notification blurred the entire chat", backdrop.calls.isEmpty());
            GlassSheets.messageMenuShown(menu, null);
            settle(root);
            root.getViewTreeObserver().dispatchOnPreDraw();
            assertTrue(menu.getBackground() instanceof GlassSheets.GlassColor);
            assertTrue(backdrop.calls.toString(), backdrop.calls.contains("view conversation on"));
            root.removeView(menu);
            assertTrue(backdrop.calls.toString(), backdrop.calls.contains("view conversation off"));
            Settings.GLASS_SHEETS.save(false);
            settle(root);
            assertFalse(banner.getBackground() instanceof GlassSheets.GlassColor);
        }
    }

    @Test public void aTuxSheetBecomesGlassOverABlurredScreen() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View surface = new View(activity);
        GradientDrawable theirs = new GradientDrawable();
        theirs.setColor(Color.rgb(18, 18, 18));
        surface.setBackground(theirs);
        Dialog dialog = sheetDialog(activity, surface);

        GlassSheets.tuxSheetShown(dialog);
        settle(dialog.getWindow().getDecorView());

        Drawable glass = surface.getBackground();
        assertTrue("the surface is glass: " + glass, glass instanceof GlassSheets.GlassGradient);
        assertTrue("still a GradientDrawable to TikTok", glass instanceof GradientDrawable);
        assertEquals(Color.rgb(18, 18, 18), ((GradientDrawable) glass).getColor().getDefaultColor());
        assertTrue(backdrop.calls.toString(), backdrop.calls.contains("behind 24"));
        assertTrue("the tint thins over the blur", ((GlassSheets.GlassGradient) glass).face.backdropBlurred);

        // A second onStart, as a sheet comes back, dresses nothing twice.
        GlassSheets.tuxSheetShown(dialog);
        settle(dialog.getWindow().getDecorView());
        assertEquals(1, backdrop.calls.size());

        Settings.GLASS_SHEETS.save(false);
        dialog.getWindow().getDecorView().requestLayout();
        settle(dialog.getWindow().getDecorView());
        assertSame(theirs, surface.getBackground());
        assertEquals(backdrop.calls.toString(), "behind 0", backdrop.calls.get(backdrop.calls.size() - 1));
    }

    /** TUX's dialog card from 48.4.2 on: once painted, it drops any other background it's given. */
    private static final class LockedCard extends FrameLayout {
        boolean locked;
        int dropped;

        LockedCard(Activity activity) {
            super(activity);
        }

        @Override public void setBackground(Drawable background) {
            if (locked && !GlassSheets.dressing()) dropped++;
            else super.setBackground(background);
        }
    }

    /** The menu behind a held story ring blurred the Inbox but kept its solid card (#866). */
    @Test public void aDialogCardWithItsLookLockedTakesTheGlassAndNothingElse() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LockedCard card = new LockedCard(activity);
        GradientDrawable theirs = new GradientDrawable();
        theirs.setColor(Color.rgb(250, 250, 250));
        card.setBackground(theirs);
        card.locked = true;
        Dialog dialog = sheetDialog(activity, card);

        GlassSheets.tuxSheetShown(dialog);
        settle(dialog.getWindow().getDecorView());
        assertTrue("" + card.getBackground(), card.getBackground() instanceof GlassSheets.GlassGradient);
        assertFalse("the lock is back on", GlassSheets.dressing());
        card.setBackground(new ColorDrawable(Color.GREEN));
        assertEquals("everyone else is still turned away", 1, card.dropped);

        Settings.GLASS_SHEETS.save(false);
        dialog.getWindow().getDecorView().requestLayout();
        settle(dialog.getWindow().getDecorView());
        assertSame(theirs, card.getBackground());
    }

    @Test public void shareSheetOpacityAndBlurReachOnlyTheSheetShareLaidItsRowsIn() {
        SettingsStatus.videoOverlaysEnabled = true;
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        assertEquals("the blur sizes below are for density 1", 1f,
                activity.getResources().getDisplayMetrics().density, 0f);
        FrameLayout surface = new FrameLayout(activity);
        GradientDrawable theirs = new GradientDrawable();
        theirs.setColor(Color.rgb(18, 18, 18));
        surface.setBackground(theirs);
        View rows = new View(activity);
        surface.addView(rows, new FrameLayout.LayoutParams(100, 50));
        Dialog share = sheetDialog(activity, surface);
        View other = new View(activity);
        GradientDrawable otherFill = new GradientDrawable();
        otherFill.setColor(Color.rgb(18, 18, 18));
        other.setBackground(otherFill);
        Dialog menu = sheetDialog(activity, other);
        View decor = share.getWindow().getDecorView();
        try {
            Settings.SHARE_SHEET_OPACITY.save(60);
            GlassSheets.tuxSheetShown(share);
            GlassSheets.tuxSheetShown(menu);
            settle(decor);
            assertSame("a TUX sheet is no share sheet until Share lays its rows out in it", theirs, surface.getBackground());

            GlassSheets.shareSheetLaidOut(rows);
            settle(decor);
            settle(menu.getWindow().getDecorView());
            assertEquals("60 percent of the fill shows", 153, surface.getBackground().getAlpha());
            assertSame("another TUX sheet keeps TikTok's look", otherFill, other.getBackground());
            assertTrue("no blur asked for at 0: " + backdrop.calls, backdrop.calls.isEmpty());

            // From 3 dp just above 0 to 40 dp at 100, the scale Comment sheet blur uses.
            Settings.SHARE_SHEET_BLUR.save(50);
            decor.requestLayout();
            settle(decor);
            assertEquals(backdrop.calls.toString(), "behind 22", backdrop.calls.get(backdrop.calls.size() - 1));
            Settings.SHARE_SHEET_BLUR.save(100);
            decor.requestLayout();
            settle(decor);
            assertEquals(backdrop.calls.toString(), "behind 40", backdrop.calls.get(backdrop.calls.size() - 1));

            Settings.SHARE_SHEET_OPACITY.save(100);
            Settings.SHARE_SHEET_BLUR.save(0);
            decor.requestLayout();
            settle(decor);
            assertSame(theirs, surface.getBackground());
            assertEquals(backdrop.calls.toString(), "behind 0", backdrop.calls.get(backdrop.calls.size() - 1));
        } finally {
            Settings.SHARE_SHEET_OPACITY.resetToDefault();
            Settings.SHARE_SHEET_BLUR.resetToDefault();
        }
    }

    /** An activity whose content view the fake backdrop names "content". */
    private static ActivityController<Activity> taggedActivity() {
        ActivityController<Activity> owner = Robolectric.buildActivity(Activity.class).setup();
        owner.get().findViewById(android.R.id.content).setTag("content");
        return owner;
    }

    /** The names hookdetails prints for the family on a phone. */
    private static java.util.Collection<?> bound() {
        java.util.Map<?, ?> families = ReflectionHelpers.getStaticField(HookStatus.class, "FAMILIES");
        Object family = families.get(GlassSheets.FAMILY);
        return family == null ? List.of() : ReflectionHelpers.getField(family, "bound");
    }

    /** What ViewRootImpl tells the activity's window when it gets focus back. */
    private static void focusBack(Activity activity) {
        ReflectionHelpers.callInstanceMethod(activity.findViewById(android.R.id.content).getViewTreeObserver(),
                "dispatchOnWindowFocusChange", ReflectionHelpers.ClassParameter.from(boolean.class, true));
    }

    @Test public void withNoCrossWindowBlurATuxSheetBlursTheActivityUnderItWhileItShows() {
        Settings.GLASS_SHEETS.save(true);
        backdrop.available = false;
        Activity activity = taggedActivity().get();
        View surface = new View(activity);
        surface.setBackground(new ColorDrawable(Color.WHITE));
        Dialog dialog = sheetDialog(activity, surface);

        GlassSheets.tuxSheetShown(dialog);
        settle(dialog.getWindow().getDecorView());

        assertTrue(surface.getBackground() instanceof GlassSheets.GlassColor);
        GlassSheets.Face face = ((GlassSheets.GlassColor) surface.getBackground()).face;
        assertTrue("the tint thins over the blurred page", face.backdropBlurred);
        assertFalse(face.nothingBehind);
        assertEquals(List.of("view content on"), backdrop.calls);
        assertTrue(bound().toString(), bound().contains("tux sheet blurred behind"));

        // Laying out again blurs nothing twice.
        settle(dialog.getWindow().getDecorView());
        assertEquals(1, backdrop.calls.size());

        dialog.dismiss();
        idle();
        assertEquals(List.of("view content on", "view content off"), backdrop.calls);

        // The same sheet back again, then cancelled.
        dialog.show();
        GlassSheets.tuxSheetShown(dialog);
        settle(dialog.getWindow().getDecorView());
        assertEquals("view content on", backdrop.calls.get(backdrop.calls.size() - 1));
        dialog.cancel();
        idle();
        assertEquals(backdrop.calls.toString(), "view content off", backdrop.calls.get(backdrop.calls.size() - 1));
        assertEquals(4, backdrop.calls.size());
    }

    /** The blurred copy of the screen Share got over {@code activity}, or null for none. */
    private static GlassSheets.ScreenCopy screenCopy(Activity activity) {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        for (int i = 0; i < decor.getChildCount(); i++) {
            if (decor.getChildAt(i) instanceof GlassSheets.ScreenCopy) return (GlassSheets.ScreenCopy) decor.getChildAt(i);
        }
        return null;
    }

    @Test public void withNoCrossWindowBlurShareSheetBlurCopiesTheScreenUnderShareWithTheGlassOff() {
        // The S22 can't blur across windows, and Share sheet blur 60 and 100 left the video behind
        // Share as sharp as at 0 (#784): the blur under the sheet waited for the glass switch, and
        // a blur of the activity's views never reaches the video's own surface anyway.
        SettingsStatus.videoOverlaysEnabled = true;
        backdrop.available = false;
        Activity activity = taggedActivity().get();
        FrameLayout surface = new FrameLayout(activity);
        GradientDrawable theirs = new GradientDrawable();
        theirs.setColor(Color.rgb(18, 18, 18));
        surface.setBackground(theirs);
        View rows = new View(activity);
        surface.addView(rows, new FrameLayout.LayoutParams(100, 50));
        Dialog share = sheetDialog(activity, surface);
        View decor = share.getWindow().getDecorView();
        try {
            assertFalse(Settings.GLASS_SHEETS.get());
            Settings.SHARE_SHEET_OPACITY.save(60);
            GlassSheets.tuxSheetShown(share);
            GlassSheets.shareSheetLaidOut(rows);
            settle(decor);
            assertEquals("see-through at 60", 153, surface.getBackground().getAlpha());
            assertNull("Share sheet blur 0 puts nothing under Share", screenCopy(activity));

            Settings.SHARE_SHEET_BLUR.save(60);
            decor.requestLayout();
            settle(decor);
            GlassSheets.ScreenCopy copy = screenCopy(activity);
            assertNotNull("blur 60 puts a blurred copy of the screen under Share: " + backdrop.calls, copy);
            assertEquals("the copy is the last thing in the activity's window", copy,
                    ((ViewGroup) activity.getWindow().getDecorView()).getChildAt(
                            ((ViewGroup) activity.getWindow().getDecorView()).getChildCount() - 1));
            assertEquals("Share sheet blur's own size, 3 dp plus 60% of the way to 40", 25f, copy.blur.screenBlurDp(), 0.01f);
            assertTrue("it runs with the glass off and the window unfocused", copy.blur.on());
            assertFalse("no blur of the views alone: " + backdrop.calls, backdrop.calls.contains("view content on"));
            assertTrue(bound().toString(), bound().contains("tux sheet screen copy under it"));

            Settings.SHARE_SHEET_BLUR.save(100);
            decor.requestLayout();
            settle(decor);
            assertSame("one copy, its blur grown", copy, screenCopy(activity));

            // A photo post keeps an idle player, and reading it failed until the copy gave up and
            // the page showed through the holes in it (#866).
            int[] looks = {0};
            GlassVideoBlur.Finder finder = GlassVideoBlur.finder;
            GlassVideoBlur.finder = bar -> {
                looks[0]++;
                return null;
            };
            try {
                copy.draw(new Canvas(Bitmap.createBitmap(320, 470, Bitmap.Config.ARGB_8888)));
                copy.blur.step(SystemClock.uptimeMillis() + 10_000);
                assertEquals("a page without photos is searched for its video", 1, looks[0]);
                View page = new View(activity);
                activity.setContentView(page);
                settle(activity.getWindow().getDecorView());
                GlassSheets.photoBound(page);
                copy.blur.step(SystemClock.uptimeMillis() + 20_000);
                assertEquals("a photo post has none to look for", 1, looks[0]);
            } finally {
                GlassVideoBlur.finder = finder;
            }
            assertEquals(40f, copy.blur.screenBlurDp(), 0.01f);

            share.dismiss();
            idle();
            assertNull("the copy goes with Share", screenCopy(activity));
        } finally {
            Settings.SHARE_SHEET_OPACITY.resetToDefault();
            Settings.SHARE_SHEET_BLUR.resetToDefault();
        }
    }

    @Test public void theBlurUnderASheetComesOffWhenItHidesThePagePausesOrTheSwitchGoesOff() {
        Settings.GLASS_SHEETS.save(true);
        backdrop.available = false;
        ActivityController<Activity> owner = taggedActivity();
        Activity activity = owner.get();
        View surface = new View(activity);
        surface.setBackground(new ColorDrawable(Color.WHITE));
        Dialog dialog = sheetDialog(activity, surface);
        GlassSheets.tuxSheetShown(dialog);
        settle(dialog.getWindow().getDecorView());
        assertEquals(List.of("view content on"), backdrop.calls);

        // Leaving the app with the sheet open, then coming back to it.
        owner.pause();
        assertEquals(List.of("view content on", "view content off"), backdrop.calls);
        owner.resume();
        assertEquals(List.of("view content on", "view content off", "view content on"), backdrop.calls);

        // Hidden without a dismiss, the way a DialogFragment's stop hides it.
        dialog.hide();
        focusBack(activity);
        assertEquals("view content off", backdrop.calls.get(backdrop.calls.size() - 1));
        dialog.show();
        GlassSheets.tuxSheetShown(dialog);
        settle(dialog.getWindow().getDecorView());
        assertEquals("view content on", backdrop.calls.get(backdrop.calls.size() - 1));

        // The switch going off doesn't wait for a layout.
        int before = backdrop.calls.size();
        Settings.GLASS_SHEETS.save(false);
        assertEquals(backdrop.calls.toString(), before + 1, backdrop.calls.size());
        assertEquals("view content off", backdrop.calls.get(before));
        dialog.getWindow().getDecorView().requestLayout();
        settle(dialog.getWindow().getDecorView());
        assertFalse(surface.getBackground() instanceof GlassSheets.GlassColor);
        dialog.dismiss();
        idle();
        assertEquals("nothing's left blurred", before + 1, backdrop.calls.size());
    }

    @Config(sdk = 28)
    @Test public void beforeAndroid12ASheetIsGlassWithNoBlur() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View surface = new View(activity);
        surface.setBackground(new ColorDrawable(Color.WHITE));
        Dialog dialog = sheetDialog(activity, surface);

        GlassSheets.tuxSheetShown(dialog);
        settle(dialog.getWindow().getDecorView());

        assertTrue(surface.getBackground() instanceof GlassSheets.GlassColor);
        assertFalse(((GlassSheets.GlassColor) surface.getBackground()).face.backdropBlurred);
        assertTrue("nothing blurs, so the tint is nearly solid",
                ((GlassSheets.GlassColor) surface.getBackground()).face.nothingBehind);
        assertTrue(backdrop.calls.toString(), backdrop.calls.isEmpty());
    }

    @Test public void withNoCrossWindowBlurHushfeedsOwnDialogBlursTheSettingsUnderIt() {
        Settings.GLASS_SHEETS.save(true);
        backdrop.available = false;
        Activity activity = taggedActivity().get();
        Dialog dialog = new Dialog(activity);
        dialog.setContentView(new View(activity));
        dialog.show();
        idle();

        Drawable glass = GlassSheets.ownDialog(dialog.getWindow(), Color.rgb(30, 30, 46));
        GlassSheets.Face face = ((GlassSheets.GlassGradient) glass).face;
        assertTrue(face.backdropBlurred);
        assertFalse(face.nothingBehind);
        assertEquals(List.of("view content on"), backdrop.calls);
        assertTrue(bound().toString(), bound().contains("own dialog blurred behind"));

        // A second dialog over the first blurs the page once, and it stays blurred until both close.
        Dialog second = new Dialog(activity);
        second.setContentView(new View(activity));
        second.show();
        idle();
        GlassSheets.ownDialog(second.getWindow(), Color.rgb(30, 30, 46));
        assertEquals(1, backdrop.calls.size());
        second.dismiss();
        idle();
        assertEquals(1, backdrop.calls.size());
        dialog.dismiss();
        idle();
        assertEquals(List.of("view content on", "view content off"), backdrop.calls);

        // Styled before it shows, it blurs once it's on screen.
        Dialog early = new Dialog(activity);
        early.setContentView(new View(activity));
        GlassSheets.ownDialog(early.getWindow(), Color.rgb(30, 30, 46));
        assertEquals(2, backdrop.calls.size());
        early.show();
        idle();
        assertEquals("view content on", backdrop.calls.get(2));
        early.dismiss();
        idle();
        assertEquals(List.of("view content on", "view content off", "view content on", "view content off"),
                backdrop.calls);
    }

    /**
     * #809: the window's own dim stayed on top of the blur, and the whole screen went dark behind
     * the profile menu and a settings help sheet. Over a blur a window dims only a little, and its
     * own dim comes back with the blur gone.
     */
    @Test public void aWindowOverABlurredScreenDimsItOnlyALittle() {
        Settings.GLASS_SHEETS.save(true);
        backdrop.available = false;
        Activity activity = taggedActivity().get();
        Dialog help = new Dialog(activity);
        help.setContentView(new View(activity));
        help.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        help.getWindow().setDimAmount(0.6f);
        help.show();
        idle();

        GlassSheets.ownDialog(help.getWindow(), Color.rgb(30, 30, 46));
        assertEquals("view content on", backdrop.calls.get(0));
        assertEquals(GlassSheets.DIM_OVER_BLUR, help.getWindow().getAttributes().dimAmount, 0.001f);
        help.dismiss();
        idle();
        assertEquals("the help sheet's own dim is back", 0.6f, help.getWindow().getAttributes().dimAmount, 0.001f);

        backdrop.available = true;
        View surface = new View(activity);
        surface.setBackground(new ColorDrawable(Color.rgb(18, 18, 18)));
        Dialog menu = new Dialog(activity);
        menu.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        menu.getWindow().setDimAmount(0.5f);
        FrameLayout content = new FrameLayout(activity);
        content.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 200, Gravity.BOTTOM));
        menu.setContentView(content);
        menu.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        menu.show();
        idle();
        GlassSheets.tuxSheetShown(menu);
        settle(menu.getWindow().getDecorView());
        assertTrue(backdrop.calls.toString(), backdrop.calls.contains("behind 24"));
        assertEquals(GlassSheets.DIM_OVER_BLUR, menu.getWindow().getAttributes().dimAmount, 0.001f);

        // No dimming behind glass (#866) takes the rest off, with the phone's blur or without one.
        Settings.GLASS_NO_DIM.save(true);
        menu.getWindow().getDecorView().requestLayout();
        settle(menu.getWindow().getDecorView());
        assertEquals(0f, menu.getWindow().getAttributes().dimAmount, 0f);
        Dialog bright = new Dialog(activity);
        bright.setContentView(new View(activity));
        bright.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        bright.getWindow().setDimAmount(0.6f);
        GlassSheets.ownDialog(bright.getWindow(), Color.rgb(30, 30, 46));
        assertEquals(0f, bright.getWindow().getAttributes().dimAmount, 0f);
        Settings.GLASS_NO_DIM.save(false);
        menu.getWindow().getDecorView().requestLayout();
        settle(menu.getWindow().getDecorView());
        assertEquals(GlassSheets.DIM_OVER_BLUR, menu.getWindow().getAttributes().dimAmount, 0.001f);

        Settings.GLASS_SHEETS.save(false);
        menu.getWindow().getDecorView().requestLayout();
        settle(menu.getWindow().getDecorView());
        assertEquals("the sheet's own dim is back", 0.5f, menu.getWindow().getAttributes().dimAmount, 0.001f);
        menu.dismiss();
        idle();
    }

    @Test public void withNothingUnderItToBlurADialogGetsANearlySolidTint() {
        Settings.GLASS_SHEETS.save(true);
        backdrop.available = false;
        Dialog dialog = new Dialog(RuntimeEnvironment.getApplication());
        Drawable glass = GlassSheets.ownDialog(dialog.getWindow(), Color.rgb(30, 30, 46));
        GlassSheets.Face face = ((GlassSheets.GlassGradient) glass).face;
        assertFalse(face.backdropBlurred);
        assertTrue(face.nothingBehind);
        assertTrue(backdrop.calls.toString(), backdrop.calls.isEmpty());
        assertEquals(Math.round(255 * 0.96f), Color.alpha(face.tint(false)));
        assertTrue("thicker than a sharp backdrop's", Color.alpha(face.tint(false))
                > Math.round(255 * GlassSheets.share(false, "standard")));
    }

    @Test public void hushfeedsOwnDialogsTurnToGlassWithTheSwitch() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Dialog dialog = new Dialog(activity);
        assertNull("off: the panel stays", GlassSheets.ownDialog(dialog.getWindow(), Color.rgb(30, 30, 46)));

        Settings.GLASS_SHEETS.save(true);
        Settings.GLASS_CORNERS.save("standard");
        Drawable glass = GlassSheets.ownDialog(dialog.getWindow(), Color.rgb(30, 30, 46));
        assertTrue(String.valueOf(glass), glass instanceof GlassSheets.GlassGradient);
        GlassSheets.Face face = ((GlassSheets.GlassGradient) glass).face;
        assertEquals(GlassSheets.ALL, face.corners);
        assertEquals(12f, face.radius, 0.001f);
        assertTrue(face.backdropBlurred);
        assertEquals(List.of("background 24"), backdrop.calls);
    }

    @Test public void theSideMenuBlursThePageUnderItWhileItsShown() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View profile = new View(activity);
        profile.setTag("profile");
        root.addView(profile, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout page = new FrameLayout(activity);
        page.setBackground(new ColorDrawable(Color.WHITE));
        FrameLayout.LayoutParams right = new FrameLayout.LayoutParams(200, ViewGroup.LayoutParams.MATCH_PARENT);
        right.gravity = Gravity.END;
        Object fragment = new FakeProfileSidebarPageFragment();

        GlassSheets.menuPageCreated(fragment, page);
        root.addView(page, right);
        activity.setContentView(root);
        settle(root);

        assertTrue(page.getBackground() instanceof GlassSheets.GlassColor);
        GlassSheets.Face face = ((GlassSheets.GlassColor) page.getBackground()).face;
        assertEquals("a drawer in from the right rounds its inner side", GlassSheets.LEFT, face.corners);
        assertTrue("nothing blurred before TikTok shows it", backdrop.calls.isEmpty());

        GlassSheets.menuPageShown(fragment);
        assertEquals(List.of("view profile on"), backdrop.calls);
        assertTrue(face.backdropBlurred);
        assertEquals("side menu", GlassSheets.menuOf(fragment).kind);

        GlassSheets.menuPageHidden(fragment);
        assertEquals(List.of("view profile on", "view profile off"), backdrop.calls);
        assertFalse(face.backdropBlurred);
    }

    /** TikTok pushes the profile aside for its menu, so there's nothing behind the menu (#809). */
    @Test public void theSideMenuKeepsItsSurfaceWhileThePageIsPushedAside() {
        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View profile = new View(activity);
        profile.setTag("profile");
        profile.setTranslationX(-200);
        root.addView(profile, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout page = new FrameLayout(activity);
        Drawable white = new ColorDrawable(Color.WHITE);
        page.setBackground(white);
        FrameLayout.LayoutParams right = new FrameLayout.LayoutParams(200, ViewGroup.LayoutParams.MATCH_PARENT);
        right.gravity = Gravity.END;
        Object fragment = new FakeProfileSidebarPageFragment();
        GlassSheets.menuPageCreated(fragment, page);
        root.addView(page, right);
        activity.setContentView(root);
        settle(root);

        GlassSheets.menuPageShown(fragment);
        assertSame(white, page.getBackground());
        assertTrue("the page beside it stays sharp", backdrop.calls.isEmpty());

        profile.setTranslationX(0);
        root.getViewTreeObserver().dispatchOnPreDraw();
        assertTrue("with the page behind it, it's glass", page.getBackground() instanceof GlassSheets.GlassColor);
        assertEquals(List.of("view profile on"), backdrop.calls);
    }

    @Test public void theSideMenuNeverBlursAPageHoldingTheVideo() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        FrameLayout feed = new FrameLayout(activity);
        feed.addView(new android.view.SurfaceView(activity));
        root.addView(feed, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View page = new View(activity);
        root.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        activity.setContentView(root);
        idle();
        assertTrue(GlassSheets.under(page).isEmpty());
    }

    @Test public void aHookTheBuildLackedShowsAsMissingOnceTheSwitchIsOn() {
        GlassSheets.tuxSheetHooked();
        GlassSheets.commentSheetHooked();
        GlassSheets.checkHooks();
        assertTrue("off: nothing to report", HookStatus.missing(GlassSheets.FAMILY).isEmpty());

        Settings.GLASS_SHEETS.save(true);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        GlassSheets.ownDialog(new Dialog(activity).getWindow(), Color.WHITE);
        List<String> missing = HookStatus.missing(GlassSheets.FAMILY);
        assertEquals(missing.toString(), 2, missing.size());
        assertTrue(missing.toString(), missing.get(0).contains("ProfileSidebarPageFragment"));
        assertTrue(missing.toString(), missing.get(1).contains("ProfilePageMenuFragment"));
    }
}
