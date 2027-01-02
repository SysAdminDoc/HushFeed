/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.PopupWindow;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Glass sheets and menus (#549): the bottom bar's glass on TikTok's comment sheet, its TUX sheets
 * (the share sheet, a video's long-press menu and every other sheet built on BaseSheet), the
 * profile's side menu and Hushfeed's own dialogs.
 *
 * <p>Each one's solid surface gives way to a see-through tint of TikTok's own color for it, as
 * solid as Glass opacity says, rounded by Pill corners and edged with the bar's thin rim. Keeping
 * the sheet's own color is what keeps its text readable in the light theme and the dark one. On
 * Android 12 and up what's behind is blurred: a sheet's or a dialog's own window blurs the screen
 * under it, the comment sheet blurs the video behind it the way the bar does, and the side menu
 * blurs the profile page under it. A phone that can't blur across windows gets the app's own
 * screen under the sheet or dialog blurred instead, only while that window shows: for Share and
 * the long-press menu a blurred copy of the screen with the video read in, since a blur of the
 * activity's views never reaches the video's own surface (#784). A window over a
 * blurred screen dims it only a little, since its full dim on top of the blur read as the screen
 * going dark (#809). Where nothing can blur, the tint is more solid, and nearly solid for a window
 * with nothing blurred behind it. The side menu keeps TikTok's surface while the profile is pushed
 * aside for it, since there's only the dimmed window behind it then (#809).
 *
 * <p>The comment sheet has two settings of its own, Comment sheet opacity and Comment sheet blur
 * (#792), which work with the switch off too: the sheet keeps TikTok's shape then, with no rim.
 * Over a photo post it draws the photo itself, since TikTok only clears a video's caption, buttons
 * and tabs away for the comments.
 *
 * <p>Everything is read as a sheet lays out, so the switch needs no restart, and with it off the
 * next layout puts TikTok's surface back. A sheet with no solid surface to find is left as TikTok
 * draws it.
 */
public final class GlassSheets {
    static final String FAMILY = "glass sheets";

    static final int TOP_LEFT = 1, TOP_RIGHT = 2, BOTTOM_RIGHT = 4, BOTTOM_LEFT = 8;
    static final int ALL = TOP_LEFT | TOP_RIGHT | BOTTOM_RIGHT | BOTTOM_LEFT;
    static final int TOP = TOP_LEFT | TOP_RIGHT, BOTTOM = BOTTOM_LEFT | BOTTOM_RIGHT;
    static final int LEFT = TOP_LEFT | BOTTOM_LEFT, RIGHT = TOP_RIGHT | BOTTOM_RIGHT;

    /** How far a window blurs the screen behind it, in dp. */
    static final float WINDOW_BLUR_DP = 24f;
    /** How far the side menu blurs the page under it, in dp. */
    static final float PAGE_BLUR_DP = 16f;
    /**
     * How much a window dims the screen behind it while that screen is blurred. A dialog's own dim
     * on top of the blur turned the whole screen dark (#809), so it dims as little as Android's
     * own blur examples do.
     */
    static final float DIM_OVER_BLUR = 0.15f;
    /** The most views one look through a sheet visits, so a long list costs a bounded pass. */
    static final int MAX_VISITS = 400;
    /** How many times one sheet's surface is dressed again after TikTok swapped it out. */
    static final int MAX_DRESSINGS = 20;
    /** Comment sheet blur's size in dp just above 0 with the glass off, and at 100. */
    static final float COMMENT_BLUR_LEAST_DP = 3f, COMMENT_BLUR_MOST_DP = 40f;
    /** How solid the blurred comment sheet is while Comment sheet opacity is at 100 and the glass off. */
    static final float BLURRED_COMMENT_SHARE = 0.8f;

    /** The phone's blurs, which a test stands in for: Robolectric draws no window blur. */
    interface Backdrop {
        /** True when this window can blur what's behind it now (Android 12 and up, blur not turned off). */
        boolean windowBlurAvailable(Window window);

        /** Blurs the whole screen behind {@code window} by {@code radius} pixels, or stops at 0. */
        void blurBehind(Window window, int radius);

        /** Blurs the screen behind {@code window}'s own background by {@code radius} pixels. */
        void blurBackground(Window window, int radius);

        /** Blurs {@code view} as it draws by {@code radius} pixels, or stops at 0. */
        void blurView(View view, float radius);
    }

    static Backdrop backdrop = new SystemBackdrop();

    private static boolean tuxHooked, commentHooked, sidebarHooked, pageMenuHooked;
    private static boolean hooksChecked, missingNoted, commentResizeHooked, captionHooked, captionNoted;
    /** Whether the feed's comments last said they show any of themselves. */
    private static boolean commentsOpen;

    private static final Map<View, Sheet> SHEETS = new WeakHashMap<>();
    /** The windows Share or the long-press menu laid out their rows in (#784). */
    private static final Set<View> SHARE_ROOTS = Collections.newSetFromMap(new WeakHashMap<>());
    /** Every photo page TikTok has bound a slide to. Weak, so a page goes when TikTok drops it. */
    private static final Set<View> PHOTO_PAGES = Collections.newSetFromMap(new WeakHashMap<>());
    /** TikTok's holder of each photo page, which knows where on the page its picture is (#866). */
    private static final Map<View, WeakReference<Object>> PHOTO_HOLDERS = new WeakHashMap<>();
    /** The holder's method answering its picture's place in the window, from the patch. */
    @Nullable private static String photoPictureMethod;
    @Nullable private static WeakReference<View> lastPhotoBound;
    /** The blur under the chat's hold menu shown last, for the message the menu is for. */
    @Nullable private static WeakReference<Behind> popupBehind;
    private static final Map<Object, Menu> MENUS = new WeakHashMap<>();
    /** The blur under each window's decor that asked for one, by that decor. */
    private static final Map<View, Behind> BEHINDS = new WeakHashMap<>();
    /** How many showing windows blur each activity's content, so stacked dialogs blur it once. */
    private static final Map<View, Integer> BLURRED_UNDER = new WeakHashMap<>();
    /** Activities paused since they were last resumed. */
    private static final Map<Activity, Boolean> PAUSED = new WeakHashMap<>();
    /** The dim each window had before it dimmed less over a blur, for putting it back. */
    private static final Map<Window, Float> DIMS = new WeakHashMap<>();
    @Nullable private static WeakReference<Application> lifecycleOn;
    @Nullable private static SharedPreferences switchWatched;
    /** Held here, since SharedPreferences keeps its listeners weakly. */
    private static final SharedPreferences.OnSharedPreferenceChangeListener SWITCH = (preferences, key) -> {
        if (key == null || key.equals(Settings.GLASS_SHEETS.key) || key.equals(Settings.SHARE_SHEET_BLUR.key)) {
            syncBehinds(null);
        }
    };

    /** What sits behind a sheet or dialog in its own window. */
    enum Backing {
        /** The phone blurs the screen behind the window. */
        WINDOW_BLUR,
        /** The phone can't blur across windows, so the activity's own content under it is blurred. */
        BLUR_UNDER,
        /** Nothing behind is blurred, so the tint is nearly solid. */
        SOLID_TINT
    }

    /** Which backing a window gets: the phone's blur, else the activity's content blurred, else a solid tint. */
    static Backing backing(boolean android12, boolean windowBlur, boolean activityUnder) {
        if (!android12) return Backing.SOLID_TINT;
        if (windowBlur) return Backing.WINDOW_BLUR;
        return activityUnder ? Backing.BLUR_UNDER : Backing.SOLID_TINT;
    }

    private GlassSheets() {
    }

    // The patch calls these at settings load, one for each hook it put in.

    public static void tuxSheetHooked() {
        tuxHooked = true;
    }

    public static void commentSheetHooked() {
        commentHooked = true;
    }

    public static void sidebarMenuHooked() {
        sidebarHooked = true;
    }

    public static void pageMenuHooked() {
        pageMenuHooked = true;
    }

    /** True while Hushfeed writes a sheet's background, which a card with its look locked lets through. */
    private static boolean dressing;

    /**
     * Asked by TUX's RadiusLayout before it drops a background. TikTok 48.4.2 locks the look of its
     * newest dialogs' card once it's painted ("Do not restyle the dialog's views"), so the menu
     * behind a held story ring and the block warning kept their solid card over a blurred screen
     * (#866).
     */
    public static boolean dressing() {
        return dressing;
    }

    private static void putBackground(View surface, Drawable background) {
        dressing = true;
        try {
            surface.setBackground(background);
        } finally {
            dressing = false;
        }
    }

    /** Runs after the markers above: a hook this build didn't take shows as missing once the switch is on. */
    public static void checkHooks() {
        hooksChecked = true;
        noteMissing();
    }

    /** Puts each hook the patch couldn't place in the report, once, while the switch is on. */
    static void noteMissing() {
        if (missingNoted || !hooksChecked || !Settings.GLASS_SHEETS.get()) return;
        missingNoted = true;
        if (!tuxHooked) HookStatus.missingMember(FAMILY, "hook", "BaseSheet", "onStart");
        if (!commentHooked) HookStatus.missingMember(FAMILY, "hook", "BaseCommentPageContainerFragment", "onViewCreated");
        if (!sidebarHooked) HookStatus.missingMember(FAMILY, "hook", "ProfileSidebarPageFragment", "onViewCreated");
        if (!pageMenuHooked) HookStatus.missingMember(FAMILY, "hook", "ProfilePageMenuFragment", "onViewCreated");
    }

    /** Test seam: forgets what the patch said and what was reported. */
    static void resetForTests() {
        tuxHooked = commentHooked = sidebarHooked = pageMenuHooked = false;
        hooksChecked = missingNoted = commentResizeHooked = captionHooked = captionNoted = commentsOpen = false;
        CommentCaptionToggle.resetForTests();
        SHEETS.clear();
        SHARE_ROOTS.clear();
        PHOTO_PAGES.clear();
        PHOTO_HOLDERS.clear();
        photoPictureMethod = null;
        lastPhotoBound = null;
        popupBehind = null;
        MENUS.clear();
        // A decor from an earlier test still holds its Behind as a listener: it must do nothing now.
        for (Behind behind : new ArrayList<>(BEHINDS.values())) {
            behind.wanted = false;
            behind.on = false;
            if (behind.cover != null) behind.cover.remove();
            behind.cover = null;
            if (behind.heldRow != null) behind.heldRow.remove();
            behind.heldRow = null;
        }
        BEHINDS.clear();
        BLURRED_UNDER.clear();
        PAUSED.clear();
        DIMS.clear();
        backdrop = new SystemBackdrop();
    }

    /** The most a glass window dims the screen: nothing with No dimming behind glass on (#866), little over a blur. */
    private static float mostDim(boolean blurred) {
        if (Settings.GLASS_SHEETS.get() && Settings.GLASS_NO_DIM.get()) return 0f;
        return blurred ? DIM_OVER_BLUR : 1f;
    }

    /**
     * Dims less behind {@code window} while what's behind it is blurred, or not at all with No
     * dimming behind glass on, and puts its own dim back once neither holds. A window that dims no
     * more than that already is left alone.
     */
    static void dimOverBlur(@Nullable Window window, boolean blurred) {
        if (window == null) return;
        WindowManager.LayoutParams params = window.getAttributes();
        Float before = DIMS.get(window);
        float most = mostDim(blurred);
        if (before == null) {
            if ((params.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) == 0 || params.dimAmount <= most) return;
            DIMS.put(window, params.dimAmount);
        } else if (before <= most) {
            dimBack(window);
            return;
        }
        if (params.dimAmount != most) window.setDimAmount(most);
    }

    /** Gives {@code window} the dim it had, for one that is TikTok's own again. */
    private static void dimBack(@Nullable Window window) {
        Float before = window == null ? null : DIMS.remove(window);
        if (before != null) window.setDimAmount(before);
    }

    /**
     * How solid TikTok's cover over the chat is while the menu of a held message is up (#866). It
     * lays the chat's own color over everything but that message, 85% solid, which left next to
     * nothing of the blur to see. Over the blur it's as light as every other glass window's dim.
     */
    public static float heldDim(float dim) {
        if (dim <= 0f || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !Settings.GLASS_SHEETS.get()) return dim;
        return Math.min(dim, mostDim(true));
    }

    // Hook entry points.

    public static void commentResizeHooked() {
        commentResizeHooked = true;
    }

    public static void commentCaptionHooked() {
        captionHooked = true;
    }

    /** The box in the comments' caption shows on a see-through sheet when this build didn't take its hook. */
    private static void noteCaptionMissing() {
        if (captionNoted || captionHooked || !hooksChecked) return;
        captionNoted = true;
        HookStatus.missingMember(FAMILY, "hook", "comment caption row", "<init>");
    }

    public static boolean canAdjustComments() {
        return SettingsStatus.videoOverlaysEnabled && (!hooksChecked || (commentHooked && commentResizeHooked));
    }

    /** Share sheet opacity and blur (#784) need the TUX sheet hook, which dresses Share's window. */
    public static boolean canAdjustShare() {
        return SettingsStatus.videoOverlaysEnabled && (!hooksChecked || tuxHooked);
    }

    /**
     * From each layout of Share's or the long-press menu's rows: the window they're in is that
     * sheet's, so its opacity and blur come from the Share sheet rows (#784). A TUX sheet starts
     * before its rows are in, so the one already tracked there is looked at again.
     */
    public static void shareSheetLaidOut(@Nullable View rows) {
        if (rows == null || !rows.isAttachedToWindow()) return;
        View root = rows.getRootView();
        if (!SHARE_ROOTS.add(root)) return;
        Sheet sheet = SHEETS.get(root);
        if (sheet != null && sheet.window != null) refreshSafely(sheet);
    }

    private static boolean shareSheet(Sheet sheet, View root) {
        return sheet.window != null && SHARE_ROOTS.contains(root);
    }

    private static int shareOpacity() {
        return canAdjustShare() ? Settings.SHARE_SHEET_OPACITY.get() : 100;
    }

    /** Share sheet blur, 0 to 100, and 0 wherever the sheet can't have one. */
    private static int shareBlur() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canAdjustShare() ? Settings.SHARE_SHEET_BLUR.get() : 0;
    }

    /**
     * How far a sheet's window blurs the screen behind it, in px: the glass's own size, and with
     * Share sheet blur above 0 from nearly sharp up to {@link #COMMENT_BLUR_MOST_DP}, the same
     * scale Comment sheet blur uses.
     */
    static int windowBlurPx(int blur, float density) {
        if (blur <= 0) return Math.round(WINDOW_BLUR_DP * density);
        return Math.round((COMMENT_BLUR_LEAST_DP + (COMMENT_BLUR_MOST_DP - COMMENT_BLUR_LEAST_DP) * blur / 100f) * density);
    }

    private static int commentOpacity() {
        return canAdjustComments() ? Settings.COMMENT_SHEET_OPACITY.get() : 100;
    }

    /** Comment sheet blur, 0 to 100, and 0 wherever the sheet can't have one. */
    static int commentBlur() {
        return GlassVideoBlur.supported() && canAdjustComments() ? Settings.COMMENT_SHEET_BLUR.get() : 0;
    }

    /**
     * How far the comment sheet blurs the video behind it, in dp: the glass's own size at 0, and
     * from there, or from nearly sharp with the glass off, up to {@link #COMMENT_BLUR_MOST_DP}.
     */
    static float commentBlurDp() {
        int blur = commentBlur();
        if (blur <= 0) return GlassVideoBlur.BLUR_DP;
        float least = Settings.GLASS_SHEETS.get() ? GlassVideoBlur.BLUR_DP : COMMENT_BLUR_LEAST_DP;
        return least + (COMMENT_BLUR_MOST_DP - least) * blur / 100f;
    }

    /**
     * Only the comment listener reports a closed sheet. Search and shop use the same player. It
     * reports every frame the sheet moves, so all but the first of those only reads the settings.
     */
    public static float commentShown(float shown) {
        boolean open = shown > 0f;
        if (open != commentsOpen) {
            commentsOpen = open;
            if (open) commentsOpening();
        }
        return open && (commentOpacity() < 100 || commentBlur() > 0) ? 0f : shown;
    }

    /**
     * TikTok opens one comment sheet again and again without laying it out or drawing its
     * background, so what changed while it was closed is picked up here.
     */
    private static void commentsOpening() {
        for (Sheet sheet : new ArrayList<>(SHEETS.values())) {
            if (!sheet.videoBlur) continue;
            refreshSafely(sheet);
            View surface = sheet.surface.get();
            if (surface == null || sheet.face == null || sheet.face.blur == null) continue;
            try {
                sheet.face.blur.opening(surface);
            } catch (RuntimeException failure) {
                HookStatus.threw(FAMILY, sheet.kind, failure);
            }
        }
    }

    /** Whether any of the comments show in {@code view}'s window. A sheet that's gone doesn't count. */
    static boolean commentsOver(View view) {
        if (!commentsOpen) return false;
        for (Map.Entry<View, Sheet> entry : SHEETS.entrySet()) {
            View root = entry.getKey();
            if (root != null && entry.getValue().videoBlur && root.isAttachedToWindow()
                    && root.getRootView() == view.getRootView()) return true;
        }
        return false;
    }

    /** Whether {@code view} is in a comment sheet the video shows through right now. */
    public static boolean overSeeThroughComments(View view) {
        for (ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) {
            Sheet sheet = SHEETS.get((View) parent);
            if (sheet != null && sheet.videoBlur) return sheet.open;
        }
        return false;
    }

    /**
     * TikTok bound a photo post's slide to {@code page}, the ones off the screen included. It loads
     * the picture into a view on the page later and hands none over here, so the page is what's kept.
     */
    public static void photoBound(@Nullable View page) {
        // Kept with everything off too, for a photo that's up when the sheet is made see-through.
        if (page == null) return;
        PHOTO_PAGES.add(page);
        lastPhotoBound = new WeakReference<>(page);
    }

    /** The name of the holder's own answer to where its picture is, said right after {@link #photoBound}. */
    public static void photoPictureFrom(@Nullable String method) {
        photoPictureMethod = method;
    }

    /** The holder of the page bound last. */
    public static void photoHeldBy(@Nullable Object holder) {
        View page = lastPhotoBound == null ? null : lastPhotoBound.get();
        if (page != null && holder != null) PHOTO_HOLDERS.put(page, new WeakReference<>(holder));
    }

    /**
     * Fills {@code out} with where the picture on a photo {@code page} shows in the window, inside
     * the page. False when TikTok's holder can't say, or no picture has loaded.
     */
    static boolean pictureOn(View page, RectF out) {
        WeakReference<Object> held = PHOTO_HOLDERS.get(page);
        Object holder = held == null ? null : held.get();
        String method = photoPictureMethod;
        if (holder == null || method == null) return false;
        try {
            Object picture = answer(holder, method), image = answer(holder, "getImageView");
            if (!(picture instanceof RectF) || !(image instanceof View) || ((RectF) picture).isEmpty()) return false;
            // It's measured unscaled from the image view's corner, and TikTok can scale the page.
            int[] corner = new int[2];
            ((View) image).getLocationInWindow(corner);
            out.set((RectF) picture);
            out.offset(-corner[0], -corner[1]);
            GlassVideoBlur.toWindow((View) image, new android.graphics.Matrix()).mapRect(out);
            return out.intersect(new RectF(GlassVideoBlur.boundsInWindow(page)));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            photoPictureMethod = null;
            HookStatus.threw(FAMILY, "photo under the comments", failure);
            return false;
        }
    }

    private static Object answer(Object holder, String method) throws ReflectiveOperationException {
        java.lang.reflect.Method asked = holder.getClass().getMethod(method);
        // A public method of a class that isn't public itself is still closed to other packages.
        asked.setAccessible(true);
        return asked.invoke(holder);
    }

    /**
     * The photo pages that show in {@code panel}'s window while the comment sheet is see-through:
     * none over a video, one over a photo post, and two while its slides change. Another window's
     * and the slides TikTok keeps ready beside the screen stay out.
     */
    static List<View> photosUnder(View panel) {
        if (!Settings.GLASS_SHEETS.get() && commentBlur() == 0 && commentOpacity() == 100) return Collections.emptyList();
        return photosOnScreen(panel);
    }

    /** The photo pages on the screen in {@code view}'s window, whatever the switches say. */
    static List<View> photosOnScreen(View view) {
        if (PHOTO_PAGES.isEmpty()) return Collections.emptyList();
        View window = view.getRootView();
        Rect screen = new Rect(0, 0, window.getWidth(), window.getHeight());
        List<View> found = new ArrayList<>(2);
        for (View page : PHOTO_PAGES) {
            if (page == null || !page.isAttachedToWindow() || page.getRootView() != window || !page.isShown()
                    || page.getAlpha() == 0f || page.getWidth() == 0 || page.getHeight() == 0
                    || !Rect.intersects(GlassVideoBlur.boundsInWindow(page), screen)) continue;
            found.add(page);
        }
        return found;
    }

    /**
     * The comment sheet's background holds a drawing of the photo page under it, which goes stale
     * when the slides change, a page moves or its picture comes in. Runs before every frame the
     * window draws, and asks for a new drawing only in the frame something changed.
     */
    private static void followPhotos(Sheet sheet) {
        View surface = sheet.surface.get();
        if (sheet.failed || surface == null || sheet.glass == null) return;
        if (!surface.getGlobalVisibleRect(new Rect())) {
            sheet.photoMark = 0;
            return;
        }
        int mark = 0;
        boolean dirty = false;
        for (View page : photosUnder(surface)) {
            mark += 31 * System.identityHashCode(page) + GlassVideoBlur.boundsInWindow(page).hashCode();
            dirty |= page.isDirty();
        }
        if (mark == sheet.photoMark && !dirty) return;
        sheet.photoMark = mark;
        refreshSafely(sheet);
        surface = sheet.surface.get();
        if (surface != null) surface.invalidate();
    }

    /** Inbox uses a TUX tooltip and chat a moving popup. Neither has a Dialog window. */
    public static void popupShown(@Nullable Object popup) {
        if (!(popup instanceof PopupWindow)) return;
        View content = ((PopupWindow) popup).getContentView();
        if (content == null) return;
        try {
            Sheet sheet = track(content, "message popup", null, false);
            Activity activity = activityOf(content.getContext());
            if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
            View under = activity.findViewById(android.R.id.content);
            if (under == null || under.getRootView() == content.getRootView()) return;
            sheet.behind = behindOf(content, sheet.kind);
            // The same popup can come back for another message, or for none.
            sheet.behind.hold(null);
            popupBehind = new WeakReference<>(sheet.behind);
            sheet.behind.want(activity, under, PAGE_BLUR_DP * density(content));
            backdropBlurred(sheet, sheet.behind.on);
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "message popup", failure);
        }
    }

    /**
     * The message the chat's hold menu is for, said right after {@link #popupShown}, when TikTok
     * leaves it in the list. For a copy it puts in the menu's own window it says nothing.
     */
    public static void messageHeld(@Nullable View held) {
        Behind behind = popupBehind == null ? null : popupBehind.get();
        if (behind == null) return;
        try {
            behind.hold(held);
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "held message", failure);
        }
    }

    /** Chat also puts the actions directly over its own list on some layouts, for the message {@code held}. */
    public static void messageMenuShown(@Nullable View view, @Nullable View held) {
        if (view == null) return;
        try {
            Menu menu = menu(view);
            menu.held = new WeakReference<>(held);
            menu.attach(view, track(view, "message menu", null, false));
            menu.shown = true;
            syncPage(menu);
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "message menu", failure);
        }
    }

    /** Only the in-app banner gets glass. An alert must leave the conversation below readable. */
    public static void notificationCreated(@Nullable View banner) {
        if (banner != null) track(banner, "message notification", null, false);
    }

    /** From BaseSheet.onStart, with the dialog it just read (null before it has one). */
    public static void tuxSheetShown(@Nullable Dialog dialog) {
        try {
            if (dialog == null) return;
            Window window = dialog.getWindow();
            if (window == null) return;
            HookStatus.bound(FAMILY, "tux sheet");
            View decor = window.peekDecorView();
            if (decor != null) track(decor, "tux sheet", window, false);
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "tux sheet", failure);
            Logger.printException(() -> "Glass sheets: could not dress a TUX sheet", failure);
        }
    }

    /** From the comment sheet's onViewCreated, before TikTok's own, with its view. */
    public static void commentSheetCreated(@Nullable View view) {
        try {
            if (view == null) return;
            HookStatus.bound(FAMILY, "comment sheet");
            track(view, "comment sheet", null, true);
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "comment sheet", failure);
            Logger.printException(() -> "Glass sheets: could not dress the comment sheet", failure);
        }
    }

    /** From the profile menu pages' onViewCreated: the side menu and the server-built menu page. */
    public static void menuPageCreated(@Nullable Object fragment, @Nullable View view) {
        String kind = menuKind(fragment);
        try {
            if (fragment == null || view == null) return;
            HookStatus.bound(FAMILY, kind);
            Sheet sheet = track(view, kind, null, false);
            menu(fragment).attach(view, sheet);
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, kind, failure);
            Logger.printException(() -> "Glass sheets: could not dress the " + kind, failure);
        }
    }

    /** From a menu page's onNodeShow: it's on screen now. */
    public static void menuPageShown(@Nullable Object fragment) {
        menuNode(fragment, true);
    }

    /** From a menu page's onNodeHide: it's gone from the screen. */
    public static void menuPageHidden(@Nullable Object fragment) {
        menuNode(fragment, false);
    }

    private static void menuNode(@Nullable Object fragment, boolean shown) {
        if (fragment == null) return;
        try {
            Menu menu = menu(fragment);
            menu.shown = shown;
            syncPage(menu);
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, menuKind(fragment), failure);
            Logger.printException(() -> "Glass sheets: could not follow the profile menu", failure);
        }
    }

    static String menuKind(@Nullable Object fragment) {
        return fragment != null && fragment.getClass().getName().contains("Sidebar") ? "side menu" : "page menu";
    }

    /**
     * Hushfeed's own dialogs, from SettingsUi.styleFramedDialog once it gave the window its panel:
     * with the switch on, the panel becomes glass of the same color and, where the phone can, the
     * screen behind the dialog blurs. A phone that can't blur across windows gets the settings
     * under the dialog blurred while it shows. Returns the glass it put on, or null when it left
     * the panel.
     */
    @Nullable
    public static Drawable ownDialog(Window window, int surfaceColor) {
        try {
            if (window == null || !Settings.GLASS_SHEETS.get()) return null;
            noteMissing();
            float density = window.getContext().getResources().getDisplayMetrics().density;
            Face face = new Face(density, surfaceColor, radiusPx(Settings.GLASS_CORNERS.get(), density));
            boolean android12 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
            boolean blur = android12 && backdrop.windowBlurAvailable(window);
            View under = android12 && !blur ? contentUnder(window) : null;
            Backing backing = backing(android12, blur, under != null);
            face.backdropBlurred = backing != Backing.SOLID_TINT;
            face.nothingBehind = backing == Backing.SOLID_TINT;
            GlassGradient glass = new GlassGradient(face);
            window.setBackgroundDrawable(glass);
            if (blur) {
                backdrop.blurBackground(window, Math.round(WINDOW_BLUR_DP * density));
                HookStatus.bound(FAMILY, "own dialog blurred");
            }
            Behind behind = BEHINDS.get(window.getDecorView());
            if (backing == Backing.BLUR_UNDER) {
                behindOf(window.getDecorView(), "own dialog").want(window, under, WINDOW_BLUR_DP * density);
            } else if (behind != null) {
                behind.drop();
            }
            // Where the settings under it are blurred, the blur sees to the dim as it comes on.
            if (backing != Backing.BLUR_UNDER) dimOverBlur(window, false);
            HookStatus.bound(FAMILY, "own dialog");
            return glass;
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "own dialog", failure);
            Logger.printException(() -> "Glass sheets: could not dress a Hushfeed dialog", failure);
            return null;
        }
    }

    // The look's numbers.

    /** The radius Pill corners gives a sheet: 12dp for "standard" up to 28dp for "round". */
    static float radiusPx(String corners, float density) {
        if ("rounder".equals(corners)) return 20f * density;
        return (12f + 16f * SeeThroughBottomBar.cornerPercent(corners) / 100f) * density;
    }

    /**
     * How much of the tint is the sheet's own color: 78% over a blurred backdrop and 90% over a
     * sharp one at Standard, Glass opacity moving it the way it moves the bar's, never under 60%
     * and 80%, so the sheet's text stays readable over anything.
     */
    static float share(boolean blurred, String opacity) {
        float base = blurred ? 0.78f : 0.9f;
        float floor = blurred ? 0.6f : 0.8f;
        float shown = 1f - (1f - base) / SeeThroughBottomBar.opacityScale(opacity);
        return Math.max(floor, Math.min(0.97f, shown));
    }

    /**
     * The tint of a sheet or dialog in its own window with nothing blurred behind it: 96% of its
     * own color at Standard, never under 92%, so the busy text behind can't read through its own.
     */
    static float solidShare(String opacity) {
        float shown = 1f - (1f - 0.96f) / SeeThroughBottomBar.opacityScale(opacity);
        return Math.max(0.92f, Math.min(0.98f, shown));
    }

    /**
     * Which corners round for a surface at {@code box} in a window {@code width} by {@code height}:
     * the top two for a sheet up from the bottom, the inner two for a full height page in from a
     * side, none for one filling the window, else all four.
     */
    static int corners(Rect box, int width, int height, float density) {
        boolean left = box.left <= 2f * density;
        boolean right = box.right >= width - 2f * density;
        boolean top = box.top <= 56f * density;
        boolean bottom = box.bottom >= height - 64f * density;
        if (top && bottom && left && right) return 0;
        if (top && bottom && right && !left) return LEFT;
        if (top && bottom && left && !right) return RIGHT;
        if (bottom) return TOP;
        if (top && left && right) return BOTTOM;
        return ALL;
    }

    /** The color of a solid, nearly opaque background, or null for anything else. */
    @Nullable
    static Integer solid(@Nullable Drawable background) {
        if (background == null || background instanceof GlassGradient || background instanceof GlassColor) return null;
        int color;
        if (background instanceof ColorDrawable) {
            color = ((ColorDrawable) background).getColor();
        } else if (background instanceof GradientDrawable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ColorStateList colors = ((GradientDrawable) background).getColor();
            if (colors == null || colors.isStateful()) return null;
            if (background.getAlpha() < 0xE6) return null;
            color = colors.getDefaultColor();
        } else {
            return null;
        }
        return Color.alpha(color) >= 0xE6 ? color : null;
    }

    /**
     * The sheet's surface: the first shown view, nearest the top of the tree, with a solid
     * background at least half as wide as the sheet and 48dp tall. A dialog's own window
     * background is left out, since a sheet draws inside a see-through window.
     */
    @Nullable
    static View findSurface(View root, boolean skipRoot, float density) {
        int minWidth = root.getWidth() / 2;
        float minHeight = 48f * density;
        ArrayDeque<View> queue = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        queue.add(root);
        depths.add(0);
        int visits = 0;
        while (!queue.isEmpty() && visits++ < MAX_VISITS) {
            View view = queue.poll();
            int depth = depths.poll();
            if (view.getVisibility() != View.VISIBLE) continue;
            if (!(skipRoot && view == root) && view.getWidth() >= minWidth && view.getHeight() >= minHeight
                    && solid(view.getBackground()) != null) {
                return view;
            }
            if (view instanceof ViewGroup && depth < 8) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.add(group.getChildAt(i));
                    depths.add(depth + 1);
                }
            }
        }
        return null;
    }

    // One sheet.

    /** One sheet or menu page: its root, where its glass went and what was there before. */
    static final class Sheet implements ViewTreeObserver.OnGlobalLayoutListener, ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {
        final String kind;
        final WeakReference<View> root;
        @Nullable final WeakReference<Window> window;
        /** The comment sheet, which blurs the video behind it the way the bar does. */
        final boolean videoBlur;
        WeakReference<View> surface = new WeakReference<>(null);
        Drawable original;
        Drawable glass;
        int appliedAlpha = -1;
        Face face;
        /** The fills under the glass in the sheet's own color, with the alpha each had. */
        final Map<Drawable, Integer> cleared = new WeakHashMap<>();
        boolean windowBlurred;
        /** The radius the phone was last asked to blur behind the window with, 0 for none. */
        int windowBlurPx;
        /** The activity's content blurred under a sheet in its own window, where the phone can't blur across windows. */
        @Nullable Behind behind;
        /** Set by the side menu while the page under it is blurred. */
        boolean pageBlurred;
        /** The side menu's own surface and the pages drawn before it, as the last layout found them. */
        WeakReference<View> drawer = new WeakReference<>(null);
        List<WeakReference<View>> pages = new ArrayList<>();
        /** True while the side menu keeps TikTok's surface, with the page beside it. */
        boolean beside;
        /** Which blur Share's window got, as last written to the log, null since it last showed. */
        @Nullable String blurPath;
        boolean listening;
        boolean failed;
        boolean notedNoSurface;
        /** True while the fills under the surface are opened up, so what's behind the sheet shows. */
        boolean open;
        /** Which photo pages were under the comment sheet at the last frame, and where. 0 for none. */
        int photoMark;
        int dressings;

        Sheet(View root, String kind, @Nullable Window window, boolean videoBlur) {
            this.root = new WeakReference<>(root);
            this.kind = kind;
            this.window = window == null ? null : new WeakReference<>(window);
            this.videoBlur = videoBlur;
        }

        @Override
        public void onGlobalLayout() {
            refreshSafely(this);
        }

        @Override
        public boolean onPreDraw() {
            try {
                followPhotos(this);
            } catch (RuntimeException failure) {
                failed = true;
                HookStatus.threw(FAMILY, kind, failure);
            }
            return true;
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            listen(view);
            refreshSafely(this);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (listening && observer.isAlive()) {
                observer.removeOnGlobalLayoutListener(this);
                observer.removeOnPreDrawListener(this);
            }
            listening = false;
            blurPath = null;
            if (videoBlur) {
                restore(this);
                CommentCaptionToggle.sync();
            } else if (face != null && face.blur != null) {
                face.blur.release();
            }
        }

        void listen(View view) {
            if (listening) return;
            view.getViewTreeObserver().addOnGlobalLayoutListener(this);
            if (videoBlur) view.getViewTreeObserver().addOnPreDrawListener(this);
            listening = true;
        }
    }

    static Sheet track(View root, String kind, @Nullable Window window, boolean videoBlur) {
        Sheet sheet = SHEETS.get(root);
        if (sheet == null) {
            sheet = new Sheet(root, kind, window, videoBlur);
            SHEETS.put(root, sheet);
            root.addOnAttachStateChangeListener(sheet);
            if (root.isAttachedToWindow()) sheet.listen(root);
        }
        refreshSafely(sheet);
        return sheet;
    }

    /**
     * True while the page the side menu belongs to isn't behind it. TikTok pushes the profile aside
     * as the menu comes in, so the glass there showed the dimmed, empty window (#809).
     */
    static boolean besidePage(Sheet sheet) {
        View drawer = sheet.drawer.get();
        if (drawer == null || sheet.pages.isEmpty()) return false;
        int[] at = new int[2];
        drawer.getLocationInWindow(at);
        int left = at[0], width = drawer.getWidth();
        for (WeakReference<View> held : sheet.pages) {
            View page = held.get();
            if (page == null) continue;
            page.getLocationInWindow(at);
            int across = Math.min(left + width, at[0] + page.getWidth()) - Math.max(left, at[0]);
            if (across * 2 >= width) return false;
        }
        return true;
    }

    /** The sheet tracked at {@code root}, for the tests. */
    @Nullable
    static Sheet sheetAt(View root) {
        return SHEETS.get(root);
    }

    static void refreshSafely(Sheet sheet) {
        if (sheet.failed) return;
        try {
            refresh(sheet);
        } catch (RuntimeException failure) {
            sheet.failed = true;
            HookStatus.threw(FAMILY, sheet.kind, failure);
            Logger.printException(() -> "Glass sheets: could not dress the " + sheet.kind, failure);
        }
        if (sheet.videoBlur) CommentCaptionToggle.sync();
    }

    /** Dresses the sheet while the switch is on and undresses it while it's off. Safe on every layout. */
    static void refresh(Sheet sheet) {
        View root = sheet.root.get();
        if (root == null) return;
        boolean glass = Settings.GLASS_SHEETS.get();
        boolean share = shareSheet(sheet, root);
        int opacity = sheet.videoBlur ? commentOpacity() : share ? shareOpacity() : 100;
        int blur = sheet.videoBlur ? commentBlur() : share ? shareBlur() : 0;
        if (!glass && opacity == 100 && blur == 0) {
            restore(sheet);
            return;
        }
        if ("side menu".equals(sheet.kind)) {
            View drawer = sheet.surface.get();
            if (drawer == null) drawer = findSurface(root, false, density(root));
            sheet.drawer = new WeakReference<>(drawer);
            sheet.pages.clear();
            for (View under : under(root)) sheet.pages.add(new WeakReference<>(under));
            sheet.beside = besidePage(sheet);
            if (sheet.beside) {
                restore(sheet);
                return;
            }
        }
        // A plain comment sheet uses a copy of TikTok's fill, and a blurred one or one over a photo
        // post the glass's own drawable in TikTok's shape. Going from one to another starts again
        // from the original drawable, so its shape and alpha come back intact.
        boolean faced = glass || blur > 0 || sheet.videoBlur && !photosUnder(root).isEmpty();
        if (sheet.glass != null && ((sheet.face != null) != faced || faced && sheet.face.plain == glass)) restore(sheet);
        if (glass) noteMissing();
        View surface = sheet.surface.get();
        if (surface != null && surface.getBackground() != sheet.glass) {
            // TikTok gave the surface another background: start over from what's there now,
            // with the fills it opened up given back (#645).
            Logger.printDebug(() -> "Glass sheets: TikTok gave the " + sheet.kind + " another background, its fills go back");
            forget(sheet);
            surface = null;
        }
        if (surface == null) {
            if (root.getWidth() <= 0 || root.getHeight() <= 0 || sheet.dressings >= MAX_DRESSINGS) return;
            surface = findSurface(root, sheet.window != null, density(root));
            if (surface == null) {
                if (!sheet.notedNoSurface) {
                    sheet.notedNoSurface = true;
                    Logger.printDebug(() -> "Glass sheets: no solid surface in the " + sheet.kind + ", left as TikTok draws it");
                }
                return;
            }
            if (faced) dress(sheet, surface, !glass);
            else {
                Drawable original = surface.getBackground();
                Drawable.ConstantState state = original.getConstantState();
                if (state == null) return;
                sheet.original = original;
                sheet.glass = state.newDrawable(surface.getResources()).mutate();
                sheet.surface = new WeakReference<>(surface);
                sheet.dressings++;
                putBackground(surface, sheet.glass);
            }
        }
        if (!faced) {
            if (nativeFillChanged(sheet)) {
                // TikTok can repaint the same drawable on a theme change or dismissal.
                giveFillsBack(sheet);
                Drawable.ConstantState state = sheet.glass.getConstantState();
                if (state == null) {
                    forget(sheet);
                    return;
                }
                int alpha = nativeAlpha(sheet);
                sheet.original = state.newDrawable(surface.getResources()).mutate();
                sheet.original.setAlpha(alpha);
                sheet.appliedAlpha = sheet.glass.getAlpha();
            }
            Integer color = solid(sheet.original);
            if (color == null) return;
            sheet.glass.setAlpha(Math.round(255f * opacity / 100f));
            sheet.appliedAlpha = sheet.glass.getAlpha();
            clearFills(sheet, root, surface, color);
            return;
        }
        if (sheet.face == null) return;
        if (sheet.face.commentOpacity != opacity) {
            sheet.face.commentOpacity = opacity;
            sheet.glass.invalidateSelf();
        }
        if (sheet.face.commentBlur != blur) {
            sheet.face.commentBlur = blur;
            sheet.glass.invalidateSelf();
        }
        if (!sheet.face.plain) shape(sheet, surface);
        // While TikTok keeps its surface see-through the glass draws nothing, and the fills it
        // opened up showed the video sharp, with no tint and no blur (#645): they go back until
        // TikTok paints the surface solid again.
        if (sheet.face.showing()) clearFills(sheet, root, surface, sheet.face.base);
        else giveFillsBack(sheet);
        if (sheet.window != null) blurWindow(sheet);
        else if (sheet.behind != null) backdropBlurred(sheet, sheet.behind.on);
        if (sheet.videoBlur && sheet.face.blur != null) sheet.face.blur.resume(surface);
    }

    /** Glass on {@code surface}, or with {@code plain} only the blurred video in TikTok's own shape. */
    private static void dress(Sheet sheet, View surface, boolean plain) {
        Drawable original = surface.getBackground();
        Integer color = solid(original);
        if (color == null) return;
        float density = density(surface);
        Face face = new Face(density, color, radiusPx(Settings.GLASS_CORNERS.get(), density));
        face.backdropBlurred = sheet.windowBlurred || sheet.pageBlurred;
        if (plain) face.keepShape(original);
        Drawable glass = original instanceof ColorDrawable ? new GlassColor(face) : new GlassGradient(face);
        if (sheet.videoBlur) face.blur = new GlassVideoBlur(density, glass, Settings.GLASS_SHEETS, false);
        if ("message notification".equals(sheet.kind)) {
            face.blur = new GlassVideoBlur(density, glass, Settings.GLASS_SHEETS, false).withBackdropViews();
        }
        face.blurDetail = sheet.kind + " blur";
        sheet.original = original;
        sheet.glass = glass;
        sheet.face = face;
        face.turned = () -> {
            if (sheet.face != face) return;
            Logger.printDebug(() -> "Glass sheets: TikTok painted the " + sheet.kind
                    + (face.showing() ? " solid again, glass back on" : " see-through, its fills go back"));
            refreshSafely(sheet);
        };
        sheet.surface = new WeakReference<>(surface);
        sheet.dressings++;
        putBackground(surface, glass);
        HookStatus.bound(FAMILY, sheet.kind + (plain ? " see-through" : " glass"));
    }

    /** Lets go of a surface TikTok took back, keeping its new background, and gives the fills back (#645). */
    private static void forget(Sheet sheet) {
        if (sheet.face != null) {
            if (sheet.face.blur != null) sheet.face.blur.release();
            sheet.face.turned = null;
        }
        sheet.surface = new WeakReference<>(null);
        sheet.original = null;
        sheet.appliedAlpha = -1;
        sheet.glass = null;
        sheet.face = null;
        giveFillsBack(sheet);
    }

    /** Puts back the alpha of every fill {@link #clearFills} opened up. */
    private static void giveFillsBack(Sheet sheet) {
        for (Map.Entry<Drawable, Integer> fill : new ArrayList<>(sheet.cleared.entrySet())) {
            fill.getKey().setAlpha(fill.getValue());
        }
        sheet.cleared.clear();
        sheet.open = false;
    }

    // GradientDrawable.setColor preserves the current alpha, which may be our tint.
    private static int nativeAlpha(Sheet sheet) {
        int current = sheet.glass.getAlpha();
        return current == sheet.appliedAlpha ? sheet.original.getAlpha() : current;
    }

    private static boolean nativeFillChanged(Sheet sheet) {
        if (sheet.appliedAlpha < 0 || sheet.face != null) return false;
        if (sheet.glass.getAlpha() != sheet.appliedAlpha) return true;
        if (sheet.glass instanceof ColorDrawable copy && sheet.original instanceof ColorDrawable original) {
            return (copy.getColor() | Color.BLACK) != (original.getColor() | Color.BLACK);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && sheet.glass instanceof GradientDrawable copy
                && sheet.original instanceof GradientDrawable original) {
            return !java.util.Objects.equals(copy.getColor(), original.getColor());
        }
        return false;
    }

    /** Puts TikTok's surface, fills and window back as they were. */
    static void restore(Sheet sheet) {
        View surface = sheet.surface.get();
        if (surface != null && sheet.glass != null && surface.getBackground() == sheet.glass) {
            if (nativeFillChanged(sheet)) {
                sheet.glass.setAlpha(nativeAlpha(sheet));
            } else {
                if (sheet.face != null && sheet.face.plain) sheet.face.handBack(sheet.original);
                putBackground(surface, sheet.original);
            }
        }
        forget(sheet);
        if (sheet.windowBlurred) {
            Window window = sheet.window == null ? null : sheet.window.get();
            if (window != null) backdrop.blurBehind(window, 0);
            sheet.windowBlurred = false;
            sheet.windowBlurPx = 0;
        }
        if (sheet.behind != null) sheet.behind.drop();
        if (sheet.window != null) dimBack(sheet.window.get());
        sheet.dressings = 0;
    }

    /** Rounds the corners for where the surface sits now, at Pill corners' radius. */
    private static void shape(Sheet sheet, View surface) {
        Face face = sheet.face;
        if (face == null) return;
        View top = surface.getRootView();
        int[] at = new int[2];
        surface.getLocationInWindow(at);
        Rect box = new Rect(at[0], at[1], at[0] + surface.getWidth(), at[1] + surface.getHeight());
        int corners = corners(box, top.getWidth(), top.getHeight(), face.density);
        float radius = radiusPx(Settings.GLASS_CORNERS.get(), face.density);
        if (corners != face.corners || radius != face.radius) {
            face.corners = corners;
            face.radius = radius;
            face.rebuild();
            sheet.glass.invalidateSelf();
        }
    }

    /**
     * Opens up what would hide the glass: the views inside the surface, at least 60% as wide,
     * filled with the sheet's own color (TikTok paints its lists and headers again), and the ones
     * between it and the root in that color.
     */
    private static void clearFills(Sheet sheet, View root, View surface, int color) {
        sheet.open = true;
        if (sheet.videoBlur) noteCaptionMissing();
        int rgb = color & 0x00FFFFFF;
        // Never above the root: the window behind a sheet that is its own root keeps its color.
        ViewParent parent = surface == root ? null : surface.getParent();
        while (parent instanceof View) {
            View above = (View) parent;
            clear(sheet, above.getBackground(), rgb);
            if (above == root) break;
            parent = above.getParent();
        }
        if (!(surface instanceof ViewGroup)) return;
        int minWidth = Math.round(surface.getWidth() * 0.6f);
        ArrayDeque<View> queue = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        addChildren((ViewGroup) surface, 1, queue, depths);
        int visits = 0;
        while (!queue.isEmpty() && visits++ < MAX_VISITS) {
            View view = queue.poll();
            int depth = depths.poll();
            if (view.getVisibility() != View.VISIBLE || CommentCaptionToggle.holds(view)) continue;
            if (view.getWidth() >= minWidth) clear(sheet, view.getBackground(), rgb);
            if (view instanceof ViewGroup && depth < 6) addChildren((ViewGroup) view, depth + 1, queue, depths);
        }
    }

    private static void addChildren(ViewGroup group, int depth, ArrayDeque<View> queue, ArrayDeque<Integer> depths) {
        for (int i = 0; i < group.getChildCount(); i++) {
            queue.add(group.getChildAt(i));
            depths.add(depth);
        }
    }

    private static void clear(Sheet sheet, @Nullable Drawable background, int rgb) {
        Integer color = solid(background);
        if (color == null || (color & 0x00FFFFFF) != rgb) return;
        Drawable own = background.mutate();
        if (!sheet.cleared.containsKey(own)) sheet.cleared.put(own, own.getAlpha());
        own.setAlpha(0);
    }

    /**
     * A sheet in its own window blurs the screen behind it while the phone can, else the
     * activity's content under it while it shows, else gets a nearly solid tint.
     */
    private static void blurWindow(Sheet sheet) {
        Window window = sheet.window.get();
        View root = sheet.root.get();
        if (window == null || root == null || sheet.face == null) return;
        boolean android12 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
        boolean windowBlur = android12 && backdrop.windowBlurAvailable(window);
        View under = android12 && !windowBlur ? contentUnder(window) : null;
        Backing backing = backing(android12, windowBlur, under != null);
        boolean want = backing == Backing.WINDOW_BLUR;
        // Share sheet blur (#784) sets the size; every other sheet keeps the glass's own.
        int radius = windowBlurPx(sheet.face.commentBlur, sheet.face.density);
        if (want != sheet.windowBlurred || want && radius != sheet.windowBlurPx) {
            backdrop.blurBehind(window, want ? radius : 0);
            sheet.windowBlurred = want;
            sheet.windowBlurPx = want ? radius : 0;
            if (want) HookStatus.bound(FAMILY, sheet.kind + " blurred");
        }
        // Share and the long-press menu sit over the video, which plays in a surface of its own that
        // a blur of the activity's views never reaches, so where the phone can't blur across
        // windows they get a blurred copy of the screen, the video read in (#784).
        boolean share = shareSheet(sheet, root);
        if (backing == Backing.BLUR_UNDER) {
            if (sheet.behind == null) sheet.behind = behindOf(root, sheet.kind);
            sheet.behind.want(window, under, radius, share);
        } else if (sheet.behind != null) {
            sheet.behind.drop();
        }
        dimOverBlur(window, want || sheet.behind != null && sheet.behind.on);
        if (share) noteSharePath(sheet, backing);
        boolean nothingBehind = backing == Backing.SOLID_TINT && !sheet.pageBlurred;
        if (sheet.face.nothingBehind != nothingBehind) {
            sheet.face.nothingBehind = nothingBehind;
            sheet.glass.invalidateSelf();
        }
        backdropBlurred(sheet, want || backing == Backing.BLUR_UNDER || sheet.pageBlurred);
    }

    /** Says once each time Share shows which blur its window got, so a report tells the phone's blur from the copy (#784). */
    private static void noteSharePath(Sheet sheet, Backing backing) {
        String path = backing == Backing.WINDOW_BLUR ? "the phone's blur behind the window"
                : backing == Backing.BLUR_UNDER ? "a blurred copy of the screen under it, since this phone can't blur across windows"
                : Build.VERSION.SDK_INT < Build.VERSION_CODES.S ? "no blur, which needs Android 12"
                : "no blur, with nothing under it to blur";
        if (path.equals(sheet.blurPath)) return;
        sheet.blurPath = path;
        int blur = sheet.face == null ? 0 : sheet.face.commentBlur;
        Logger.printInfo(() -> "Glass sheets: Share sheet blur " + blur + " uses " + path);
    }

    private static void backdropBlurred(Sheet sheet, boolean blurred) {
        if (sheet.face == null || sheet.face.backdropBlurred == blurred) return;
        sheet.face.backdropBlurred = blurred;
        sheet.glass.invalidateSelf();
    }

    // The activity under a window, blurred where the phone can't blur across windows.

    /** The activity a context belongs to, through its wrappers, or null for none. */
    @Nullable
    static Activity activityOf(@Nullable Context context) {
        for (int depth = 0; context != null && depth < 12; depth++) {
            if (context instanceof Activity) return (Activity) context;
            if (!(context instanceof ContextWrapper)) return null;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    /** The content of the activity {@code window} floats over, or null when there's none on screen to blur. */
    @Nullable
    static View contentUnder(Window window) {
        Activity activity = activityOf(window.getContext());
        if (activity == null || activity.getWindow() == window || activity.isFinishing() || activity.isDestroyed()) {
            return null;
        }
        View content = activity.findViewById(android.R.id.content);
        return content != null && content.isAttachedToWindow() ? content : null;
    }

    static Behind behindOf(View decor, String kind) {
        Behind behind = BEHINDS.get(decor);
        if (behind == null) {
            behind = new Behind(decor, kind);
            BEHINDS.put(decor, behind);
            decor.addOnAttachStateChangeListener(behind);
            watchSwitch();
        }
        return behind;
    }

    /** Looks again at every blur under a window, or only those over {@code activity}. */
    static void syncBehinds(@Nullable Activity activity) {
        for (Behind behind : new ArrayList<>(BEHINDS.values())) {
            if (activity == null || behind.activity.get() == activity) behind.sync(false);
        }
    }

    /** The switch going off takes every blur under a window off at once, not at the next layout. */
    private static void watchSwitch() {
        try {
            SharedPreferences store = Setting.preferences.preferences;
            if (store == switchWatched) return;
            if (switchWatched != null) switchWatched.unregisterOnSharedPreferenceChangeListener(SWITCH);
            store.registerOnSharedPreferenceChangeListener(SWITCH);
            switchWatched = store;
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Glass sheets: could not watch the switch", failure);
        }
    }

    private static void watchLifecycle(Activity activity) {
        Application application = activity.getApplication();
        if (application == null) return;
        if (lifecycleOn != null && lifecycleOn.get() == application) return;
        application.registerActivityLifecycleCallbacks(LIFECYCLE);
        lifecycleOn = new WeakReference<>(application);
    }

    /** A paused activity keeps nothing blurred, and gets it back on resume while the window still shows. */
    private static final Application.ActivityLifecycleCallbacks LIFECYCLE = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityResumed(Activity activity) {
            PAUSED.remove(activity);
            syncBehindsSafely(activity);
        }

        @Override public void onActivityPaused(Activity activity) {
            PAUSED.put(activity, Boolean.TRUE);
            syncBehindsSafely(activity);
        }

        @Override public void onActivityDestroyed(Activity activity) {
            PAUSED.put(activity, Boolean.TRUE);
            syncBehindsSafely(activity);
        }

        @Override public void onActivityCreated(Activity activity, @Nullable Bundle saved) {
        }

        @Override public void onActivityStarted(Activity activity) {
        }

        @Override public void onActivityStopped(Activity activity) {
        }

        @Override public void onActivitySaveInstanceState(Activity activity, Bundle out) {
        }
    };

    private static void syncBehindsSafely(Activity activity) {
        try {
            syncBehinds(activity);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Glass sheets: could not follow the activity", failure);
        }
    }

    private static void blurUnder(View content, float radius) {
        Integer count = BLURRED_UNDER.get(content);
        BLURRED_UNDER.put(content, count == null ? 1 : count + 1);
        if (count == null) backdrop.blurView(content, radius);
    }

    private static void unblurUnder(View content) {
        Integer count = BLURRED_UNDER.get(content);
        if (count == null) return;
        if (count > 1) {
            BLURRED_UNDER.put(content, count - 1);
            return;
        }
        BLURRED_UNDER.remove(content);
        backdrop.blurView(content, 0f);
    }

    /**
     * The activity's content blurred under one sheet or dialog in its own window (#549). It's on
     * only while that window shows on a resumed activity with the switch on: a dismiss, cancel or
     * hide, the activity pausing or the switch going off takes it off, and the activity coming
     * back puts it back while the window still shows.
     */
    static final class Behind implements View.OnAttachStateChangeListener, ViewTreeObserver.OnWindowFocusChangeListener {
        final String kind;
        final WeakReference<View> decor;
        WeakReference<View> content = new WeakReference<>(null);
        WeakReference<Activity> activity = new WeakReference<>(null);
        /** The window over the blur, which dims less while it's on. None for a popup. */
        WeakReference<Window> window = new WeakReference<>(null);
        float radius;
        boolean wanted;
        boolean on;
        /**
         * Share's and the long-press menu's: a blurred copy of the screen, the video read in, drawn
         * over the activity, in place of a blur of its views that leaves the video sharp (#784).
         */
        boolean copy;
        /** That copy while it's on the screen. */
        @Nullable private ScreenCopy cover;
        /** The chat message this is the menu of, drawn sharp over the blur (#866). */
        private WeakReference<View> held = new WeakReference<>(null);
        @Nullable private GlassHeldRow heldRow;
        @Nullable private WeakReference<View> focusWatched;

        Behind(View decor, String kind) {
            this.decor = new WeakReference<>(decor);
            this.kind = kind;
        }

        /**
         * Blurs {@code under} while {@code window} shows. The activity comes from the window's
         * context: the content's own is the decor's context, not the activity, from Android 7 on.
         */
        void want(Window window, View under, float radius) {
            want(window, under, radius, false);
        }

        /** As above, with a blurred copy of the screen when {@code copy}, for Share (#784). */
        void want(Window window, View under, float radius, boolean copy) {
            this.window = new WeakReference<>(window);
            if (copy != this.copy) {
                off();
                this.copy = copy;
            }
            want(activityOf(window.getContext()), under, radius);
        }

        void want(@Nullable Activity owner, View under, float radius) {
            View held = content.get();
            if (held != null && held != under) {
                // The window moved over another activity's content.
                off();
            }
            content = new WeakReference<>(under);
            activity = new WeakReference<>(owner);
            if (owner != null) watchLifecycle(owner);
            this.radius = radius;
            if (cover != null) cover.blurPx(radius);
            wanted = true;
            sync(false);
        }

        /** Keeps {@code view}'s row of the chat out of the blur, or nothing any more for null. */
        void hold(@Nullable View view) {
            held = new WeakReference<>(view);
            if (heldRow != null) heldRow.remove();
            heldRow = null;
            View under = content.get();
            if (on && !copy && view != null && under != null) heldRow = GlassHeldRow.over(view, under);
        }

        /** Stops asking: the sheet went back to TikTok's look or the window blurs itself now. */
        void drop() {
            wanted = false;
            sync(false);
        }

        void sync(boolean detaching) {
            View window = decor.get();
            View under = content.get();
            Activity owner = activity.get();
            // Share sheet blur works with the glass off, the way Comment sheet blur does.
            boolean asked = Settings.GLASS_SHEETS.get() || copy && shareBlur() > 0;
            boolean want = wanted && !detaching && window != null && under != null && owner != null
                    && window.isAttachedToWindow() && window.getVisibility() == View.VISIBLE
                    && under.isAttachedToWindow() && !owner.isFinishing() && !PAUSED.containsKey(owner)
                    && asked;
            if (want == on) return;
            if (want) {
                if (copy) {
                    cover = ScreenCopy.over(owner, radius);
                    if (cover == null) return;
                } else {
                    blurUnder(under, radius);
                }
                dimOverBlur(this.window.get(), true);
                on = true;
                hold(held.get());
                watchFocus(under);
                HookStatus.bound(FAMILY, kind + (copy ? " screen copy under it" : " blurred behind"));
            } else {
                off();
            }
        }

        /** The held message drawn over the blur now, for the tests. */
        @Nullable
        GlassHeldRow heldRow() {
            return heldRow;
        }

        /** The copy of the screen on the screen now, for the tests. */
        @Nullable
        ScreenCopy cover() {
            return cover;
        }

        private void off() {
            if (!on) return;
            on = false;
            if (heldRow != null) heldRow.remove();
            heldRow = null;
            View under = content.get();
            if (cover != null) {
                cover.remove();
                cover = null;
            } else if (under != null) {
                unblurUnder(under);
            }
            dimOverBlur(this.window.get(), false);
            View watched = focusWatched == null ? null : focusWatched.get();
            if (watched != null && watched.getViewTreeObserver().isAlive()) {
                watched.getViewTreeObserver().removeOnWindowFocusChangeListener(this);
            }
            focusWatched = null;
        }

        /** The activity's window getting focus back while this one is hidden (Dialog.hide) ends the blur. */
        private void watchFocus(View under) {
            if (focusWatched != null && focusWatched.get() == under) return;
            under.getViewTreeObserver().addOnWindowFocusChangeListener(this);
            focusWatched = new WeakReference<>(under);
        }

        @Override
        public void onWindowFocusChanged(boolean hasFocus) {
            if (!hasFocus) return;
            try {
                sync(false);
            } catch (RuntimeException failure) {
                Logger.printException(() -> "Glass sheets: could not look at the " + kind + " again", failure);
            }
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            sync(false);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            // Still attached while this runs, so the dismiss is said outright.
            sync(true);
        }
    }

    // The side menu's page under it.

    /** A profile menu page: whether TikTok says it's shown, and the page under it it blurred. */
    static final class Menu implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        WeakReference<View> page = new WeakReference<>(null);
        @Nullable Sheet sheet;
        String kind = "page menu";
        boolean shown;
        boolean blurring;
        boolean watching;
        /** The chat message a message menu is for, kept out of the blur (#866). */
        WeakReference<View> held = new WeakReference<>(null);
        @Nullable GlassHeldRow heldRow;
        final List<WeakReference<View>> blurred = new ArrayList<>();

        void attach(View view, Sheet sheet) {
            this.sheet = sheet;
            this.kind = sheet.kind;
            View old = page.get();
            if (old == view) return;
            if (old != null) {
                old.removeOnAttachStateChangeListener(this);
                stopWatching(old);
                unblur(this);
            }
            page = new WeakReference<>(view);
            view.addOnAttachStateChangeListener(this);
            if (view.isAttachedToWindow()) watch(view);
        }

        @Override
        public boolean onPreDraw() {
            if (!shown && !blurring) return true;
            try {
                syncPage(this);
            } catch (RuntimeException failure) {
                shown = false;
                unblur(this);
                HookStatus.threw(FAMILY, kind, failure);
                Logger.printException(() -> "Glass sheets: could not blur under the profile menu", failure);
            }
            return true;
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            watch(view);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            stopWatching(view);
            unblur(this);
        }

        private void watch(View view) {
            if (watching) return;
            view.getViewTreeObserver().addOnPreDrawListener(this);
            watching = true;
        }

        private void stopWatching(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (watching && observer.isAlive()) observer.removeOnPreDrawListener(this);
            watching = false;
        }
    }

    static Menu menu(Object fragment) {
        Menu menu = MENUS.get(fragment);
        if (menu == null) {
            menu = new Menu();
            MENUS.put(fragment, menu);
        }
        return menu;
    }

    /** The menu kept for {@code fragment}, for the tests. */
    @Nullable
    static Menu menuOf(Object fragment) {
        return MENUS.get(fragment);
    }

    /**
     * Blurs the page under the menu while TikTok says the menu is shown and it's really on
     * screen, and takes the blur off the moment either stops.
     */
    static void syncPage(Menu menu) {
        View page = menu.page.get();
        Sheet side = menu.sheet != null && "side menu".equals(menu.sheet.kind) ? menu.sheet : null;
        // A menu that slides in over the page gets its glass once the page is behind it.
        if (side != null && menu.shown && besidePage(side) != side.beside) refreshSafely(side);
        boolean want = page != null && menu.shown && (side == null || !side.beside) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && Settings.GLASS_SHEETS.get() && page.isAttachedToWindow() && page.isShown()
                && onScreen(probe(menu, page));
        if (want == menu.blurring) return;
        if (want) {
            float radius = PAGE_BLUR_DP * density(page);
            for (View under : under(page)) {
                backdrop.blurView(under, radius);
                menu.blurred.add(new WeakReference<>(under));
                View held = menu.held.get();
                if (menu.heldRow == null && held != null && GlassHeldRow.inside(held, under)) {
                    menu.heldRow = GlassHeldRow.behind(held, page);
                }
            }
            menu.blurring = true;
            if (!menu.blurred.isEmpty()) HookStatus.bound(FAMILY, menu.kind + " blurred under");
        } else {
            unblur(menu);
        }
        Sheet sheet = menu.sheet;
        if (sheet != null) {
            sheet.pageBlurred = !menu.blurred.isEmpty();
            backdropBlurred(sheet, sheet.pageBlurred || sheet.windowBlurred);
        }
    }

    private static View probe(Menu menu, View page) {
        View surface = menu.sheet == null ? null : menu.sheet.surface.get();
        return surface != null ? surface : page;
    }

    static void unblur(Menu menu) {
        for (WeakReference<View> held : menu.blurred) {
            View view = held.get();
            if (view != null) backdrop.blurView(view, 0f);
        }
        menu.blurred.clear();
        menu.blurring = false;
        if (menu.heldRow != null) menu.heldRow.remove();
        menu.heldRow = null;
        Sheet sheet = menu.sheet;
        if (sheet != null && sheet.pageBlurred) {
            sheet.pageBlurred = false;
            backdropBlurred(sheet, sheet.windowBlurred);
        }
    }

    /** True when at least half of {@code view} is inside its window each way. */
    static boolean onScreen(View view) {
        View top = view.getRootView();
        int[] at = new int[2];
        view.getLocationInWindow(at);
        int width = view.getWidth(), height = view.getHeight();
        if (width <= 0 || height <= 0) return false;
        int across = Math.min(top.getWidth(), at[0] + width) - Math.max(0, at[0]);
        int down = Math.min(top.getHeight(), at[1] + height) - Math.max(0, at[1]);
        return across * 2 >= width && down * 2 >= height;
    }

    /**
     * What draws under the menu page: the views before it in its parent that cover at least half
     * of it, or else in the parent's parent, up to four levels. A view holding the video's
     * SurfaceView is left out, since a blur can't reach the video's own surface.
     */
    static List<View> under(View page) {
        View child = page;
        for (int level = 0; level < 4; level++) {
            ViewParent parent = child.getParent();
            if (!(parent instanceof ViewGroup)) break;
            ViewGroup group = (ViewGroup) parent;
            List<View> found = new ArrayList<>();
            int index = group.indexOfChild(child);
            long area = (long) group.getWidth() * group.getHeight();
            for (int i = 0; i < index; i++) {
                View sibling = group.getChildAt(i);
                if (sibling.getVisibility() != View.VISIBLE) continue;
                if ((long) sibling.getWidth() * sibling.getHeight() * 2 < area) continue;
                if (holdsSurface(sibling, 0)) continue;
                found.add(sibling);
            }
            if (!found.isEmpty()) return found;
            child = group;
        }
        return Collections.emptyList();
    }

    private static boolean holdsSurface(View view, int depth) {
        if (view instanceof SurfaceView) return true;
        if (!(view instanceof ViewGroup) || depth >= 6) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (holdsSurface(group.getChildAt(i), depth + 1)) return true;
        }
        return false;
    }

    static float density(View view) {
        return view.getResources().getDisplayMetrics().density;
    }

    // The glass itself.

    /**
     * What a glass surface draws: the blurred video where it has one, the tint of the surface's
     * own color over it, and the rim. Shared by the two drawables so TikTok's casts keep working
     * on whichever type its surface had.
     */
    static final class Face {
        final float density;
        int base;
        boolean hidden;
        int corners = ALL;
        float radius;
        int alpha = 255;
        int commentOpacity = 100;
        int commentBlur;
        /** The comment sheet blurred or over a photo with the glass off: TikTok's own corners and no rim. */
        boolean plain;
        /** What TikTok did to a plain surface since it was dressed, null or false for nothing. */
        @Nullable private Integer painted;
        private boolean faded;
        @Nullable private float[] reshaped;
        /** True while the window or the page behind is blurred, so the tint can be thinner. */
        boolean backdropBlurred;
        /** True for a sheet or dialog in its own window with nothing blurred behind it: the tint is nearly solid. */
        boolean nothingBehind;
        @Nullable GlassVideoBlur blur;
        String blurDetail = "blur";
        private boolean blurNoted;
        final Rect bounds = new Rect();
        final Path fillPath = new Path();
        final Path rimPath = new Path();
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);

        Face(float density, int base, float radius) {
            this.density = density;
            this.base = base | 0xFF000000;
            this.radius = radius;
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(1f, density));
        }

        void shape(Rect to) {
            bounds.set(to);
            rebuild();
        }

        /**
         * Runs when the glass starts or stops drawing: TikTok painting its surface see-through,
         * fading it out, or painting it solid again (#645).
         */
        @Nullable Runnable turned;

        /** True while the glass draws: TikTok's surface solid enough and not faded out. */
        boolean showing() {
            return !hidden && alpha != 0;
        }

        /** Takes TikTok's own corners from {@code original} and gives up the rim. */
        void keepShape(Drawable original) {
            plain = true;
            float[] all = null;
            if (original instanceof GradientDrawable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                GradientDrawable shape = (GradientDrawable) original;
                all = eachCorner(shape);
                if (all == null) {
                    float one = shape.getCornerRadius();
                    all = new float[]{one, one, one, one, one, one, one, one};
                }
            }
            cornersFrom(all);
        }

        /** The radii set corner by corner, or null. The getter throws on the versions that keep none. */
        @Nullable
        @RequiresApi(Build.VERSION_CODES.N)
        private static float[] eachCorner(GradientDrawable shape) {
            try {
                return shape.getCornerRadii();
            } catch (NullPointerException none) {
                return null;
            }
        }

        private void cornersFrom(@Nullable float[] all) {
            corners = 0;
            radius = 0f;
            for (int corner = 0; all != null && all.length == 8 && corner < 4; corner++) {
                // Two numbers for each corner, clockwise from the top left, as the corner bits run.
                if (all[corner * 2] <= 0f) continue;
                corners |= 1 << corner;
                radius = Math.max(radius, all[corner * 2]);
            }
            rebuild();
        }

        /** TikTok gave the surface other corners, which only a plain sheet follows. */
        void reshape(@Nullable float[] all) {
            if (!plain) return;
            reshaped = all == null ? new float[8] : all.clone();
            cornersFrom(all);
        }

        /** Puts what TikTok did to the surface since on its own drawable, before that goes back. */
        void handBack(Drawable original) {
            if (painted == null && !faded && reshaped == null) return;
            Drawable own = original.mutate();
            if (own instanceof ColorDrawable) {
                if (painted != null) ((ColorDrawable) own).setColor(painted);
            } else if (own instanceof GradientDrawable) {
                if (painted != null) ((GradientDrawable) own).setColor(painted);
                if (reshaped != null) ((GradientDrawable) own).setCornerRadii(reshaped);
            }
            if (faded) own.setAlpha(alpha);
        }

        void recolor(int color) {
            painted = color;
            boolean was = showing();
            hidden = Color.alpha(color) < 0x80;
            if (!hidden) {
                base = color | 0xFF000000;
                rebuild();
            }
            turnedFrom(was);
        }

        /** Fades the glass with the alpha TikTok gave its surface. */
        void fade(int to) {
            faded = true;
            boolean was = showing();
            alpha = to;
            turnedFrom(was);
        }

        private void turnedFrom(boolean was) {
            if (was != showing() && turned != null) turned.run();
        }

        void rebuild() {
            fillPath.reset();
            rimPath.reset();
            if (bounds.isEmpty()) return;
            fillPath.addRoundRect(new RectF(bounds), radii(corners, radius), Path.Direction.CW);
            // The rim runs past a side with no rounded corner, so a sheet's edge on the screen's
            // edge has none.
            float half = rim.getStrokeWidth() / 2f;
            RectF edge = new RectF(bounds);
            edge.inset(half, half);
            float past = radius + rim.getStrokeWidth();
            if ((corners & TOP) == 0) edge.top -= past;
            if ((corners & BOTTOM) == 0) edge.bottom += past;
            if ((corners & LEFT) == 0) edge.left -= past;
            if ((corners & RIGHT) == 0) edge.right += past;
            rimPath.addRoundRect(edge, radii(corners, Math.max(0f, radius - half)), Path.Direction.CW);
            boolean light = SeeThroughBottomBar.isLight(base);
            int top = light ? SeeThroughBottomBar.GLASS_RIM_TOP_ON_LIGHT : SeeThroughBottomBar.GLASS_RIM_TOP;
            int side = light ? SeeThroughBottomBar.GLASS_RIM_SIDE_ON_LIGHT : SeeThroughBottomBar.GLASS_RIM_SIDE;
            int bottom = light ? SeeThroughBottomBar.GLASS_RIM_BOTTOM_ON_LIGHT : SeeThroughBottomBar.GLASS_RIM_BOTTOM;
            float fade = Math.min(0.5f, 24f * density / Math.max(1, bounds.height()));
            rim.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom,
                    new int[]{top, side, side, bottom}, new float[]{0f, fade, 1f - fade, 1f},
                    Shader.TileMode.CLAMP));
        }

        /** The tint's color for this draw. */
        int tint(boolean blurred) {
            // Without the glass a blurred sheet is only here for its blur, which a more solid one would hide.
            float most = commentBlur > 0 ? BLURRED_COMMENT_SHARE : 1f;
            if (plain) return SeeThroughBottomBar.withAlpha(base, alpha * Math.min(commentOpacity / 100f, most));
            if (commentOpacity < 100) return SeeThroughBottomBar.withAlpha(base, alpha * commentOpacity / 100f);
            String opacity = Settings.GLASS_OPACITY.get();
            float share = !blurred && nothingBehind ? solidShare(opacity) : share(blurred, opacity);
            return SeeThroughBottomBar.withAlpha(base, 255f * share * alpha / 255f);
        }

        void draw(Canvas canvas, Drawable owner) {
            if (hidden || bounds.isEmpty() || alpha == 0) return;
            boolean blurred = backdropBlurred;
            if (blur != null && owner.getCallback() instanceof View) {
                int saved = canvas.save();
                canvas.clipPath(fillPath);
                blur.drawBehind(canvas, (View) owner.getCallback(), bounds, 0f);
                canvas.restoreToCount(saved);
                if (blur.drawnBackdrop() != null) {
                    blurred = true;
                    if (!blurNoted) {
                        blurNoted = true;
                        HookStatus.bound(FAMILY, blurDetail);
                    }
                }
            }
            fill.setColor(tint(blurred));
            canvas.drawPath(fillPath, fill);
            if (plain) return;
            rim.setAlpha(alpha);
            int saved = canvas.save();
            canvas.clipRect(bounds);
            canvas.drawPath(rimPath, rim);
            canvas.restoreToCount(saved);
        }

        void outline(Outline outline) {
            if (bounds.isEmpty()) {
                outline.setEmpty();
                return;
            }
            if (corners == 0 || radius <= 0f) {
                outline.setRect(bounds);
            } else {
                int past = Math.round(radius);
                Rect box = new Rect(bounds);
                if ((corners & TOP) == 0) box.top -= past;
                if ((corners & BOTTOM) == 0) box.bottom += past;
                if ((corners & LEFT) == 0) box.left -= past;
                if ((corners & RIGHT) == 0) box.right += past;
                outline.setRoundRect(box, radius);
            }
            // No shadow: it would show through the glass as a dark blot.
            outline.setAlpha(0f);
        }

        static float[] radii(int corners, float radius) {
            float tl = (corners & TOP_LEFT) != 0 ? radius : 0f;
            float tr = (corners & TOP_RIGHT) != 0 ? radius : 0f;
            float br = (corners & BOTTOM_RIGHT) != 0 ? radius : 0f;
            float bl = (corners & BOTTOM_LEFT) != 0 ? radius : 0f;
            return new float[]{tl, tl, tr, tr, br, br, bl, bl};
        }
    }

    /** The glass in place of a GradientDrawable surface, still one to TikTok's code. */
    static final class GlassGradient extends GradientDrawable {
        final Face face;

        GlassGradient(Face face) {
            super();
            this.face = face;
            super.setColor(face.base);
        }

        @Override
        public void draw(Canvas canvas) {
            face.draw(canvas, this);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            if (face != null) face.shape(bounds);
        }

        @Override
        public void getOutline(Outline outline) {
            face.outline(outline);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public void setColor(int argb) {
            super.setColor(argb);
            if (face != null) face.recolor(argb);
        }

        @Override
        public void setColor(@Nullable ColorStateList colors) {
            super.setColor(colors);
            if (face != null && colors != null) face.recolor(colors.getDefaultColor());
        }

        @Override
        public void setCornerRadii(@Nullable float[] radii) {
            super.setCornerRadii(radii);
            if (face != null) face.reshape(radii);
        }

        @Override
        public void setCornerRadius(float radius) {
            super.setCornerRadius(radius);
            if (face != null) face.reshape(new float[]{radius, radius, radius, radius, radius, radius, radius, radius});
        }

        @Override
        public void setAlpha(int alpha) {
            super.setAlpha(alpha);
            if (face != null) face.fade(alpha);
        }
    }

    /** The glass in place of a ColorDrawable surface, still one to TikTok's code. */
    static final class GlassColor extends ColorDrawable {
        final Face face;

        GlassColor(Face face) {
            super(face.base);
            this.face = face;
        }

        @Override
        public void draw(Canvas canvas) {
            face.draw(canvas, this);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            if (face != null) face.shape(bounds);
        }

        @Override
        public void getOutline(Outline outline) {
            face.outline(outline);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public void setColor(int color) {
            super.setColor(color);
            if (face != null) face.recolor(color);
        }

        @Override
        public void setAlpha(int alpha) {
            super.setAlpha(alpha);
            if (face != null) face.fade(alpha);
        }
    }

    /**
     * Share sheet blur's copy of the screen under a sheet in its own window, for a phone that can't
     * blur across windows (#784). A blur of the activity's views left the feed's video as sharp as
     * at 0, since it plays in a surface of its own under the window. So a view over the whole
     * activity, the last in its decor, draws TikTok's views and the video read back from its
     * surface, blurred, the way the comment sheet draws the video behind it. Touches go through
     * it, and it comes off with the sheet.
     */
    static final class ScreenCopy extends View {
        final GlassVideoBlur blur;

        private ScreenCopy(Context context, float density, float dp) {
            super(context);
            CopyDrawable drawable = new CopyDrawable(this);
            blur = new GlassVideoBlur(density, drawable, Settings.GLASS_SHEETS, false).screenCopy(dp);
            setBackground(drawable);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            setOutlineProvider(null);
            setFocusable(false);
            setClickable(false);
        }

        /** Puts a copy blurred by {@code radius} px over {@code activity}'s screen, or null with no decor to put it in. */
        @Nullable
        static ScreenCopy over(Activity activity, float radius) {
            Window window = activity.getWindow();
            View decor = window == null ? null : window.peekDecorView();
            if (!(decor instanceof ViewGroup)) return null;
            float density = density(decor);
            ScreenCopy copy = new ScreenCopy(activity, density, radius / density);
            ((ViewGroup) decor).addView(copy, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return copy;
        }

        /** A new size for the blur, in px. */
        void blurPx(float radius) {
            float density = density(this);
            if (blur.screenBlurDp() == Math.max(0.5f, radius / density)) return;
            blur.screenCopy(radius / density);
            invalidate();
        }

        /** Takes the copy off the screen and lets go of the video. */
        void remove() {
            blur.release();
            ViewParent parent = getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(this);
        }
    }

    /** What a {@link ScreenCopy} draws: the blurred screen, over all of it. */
    private static final class CopyDrawable extends Drawable {
        private final WeakReference<ScreenCopy> owner;

        CopyDrawable(ScreenCopy owner) {
            this.owner = new WeakReference<>(owner);
        }

        @Override
        public void draw(Canvas canvas) {
            ScreenCopy view = owner.get();
            if (view == null) return;
            try {
                view.blur.drawBehind(canvas, view, getBounds(), 0f);
            } catch (RuntimeException failure) {
                HookStatus.threw(FAMILY, "share screen copy", failure);
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable android.graphics.ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** The phone's own blurs, Android 12 and up. Built on every phone, so each call checks the version. */
    static final class SystemBackdrop implements Backdrop {
        @Override
        public boolean windowBlurAvailable(Window window) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false;
            WindowManager manager = window.getContext().getSystemService(WindowManager.class);
            return manager != null && manager.isCrossWindowBlurEnabled();
        }

        @Override
        public void blurBehind(Window window, int radius) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
            if (radius > 0) window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            else window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.setBlurBehindRadius(radius);
            window.setAttributes(params);
        }

        @Override
        public void blurBackground(Window window, int radius) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setBackgroundBlurRadius(radius);
        }

        @Override
        public void blurView(View view, float radius) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
            view.setRenderEffect(radius > 0f
                    ? RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) : null);
        }
    }
}
