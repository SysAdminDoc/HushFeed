/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/** Controls for TikTok's landscape viewer (#732). A rotated feed is still the ordinary feed. */
public final class LandscapeControls {
    private static final String FAMILY = "full screen next videos";
    private static final String VIEWER = "com.ss.android.ugc.aweme.feed.landscape.LandscapeFeedActivity";
    private static final String SHARE_PACKAGE = "com.ss.android.ugc.aweme.share.base.model.BaseSharePackage";
    private static final String PORTRAIT = "is_portrait";

    /** Only the two Full screen button checks. The recommendation filter still requires wide videos. */
    public static boolean offer(boolean stock, Object post) {
        if (stock) return true;
        try {
            if (!(post instanceof Aweme clip)) return false;
            if (Settings.fullScreenInHoldMenu()) return eligibleVideo(clip);
            return Settings.FULL_SCREEN_BUTTON.get() && ordinary(clip)
                    && portrait(Reflect.invoke(clip, "getVideo"));
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "full screen button", failure);
            return false;
        }
    }

    private static boolean ordinary(Aweme clip) {
        return clip != null && clip.getAwemeType() == 0 && !clip.isAd() && !clip.isSoftAd()
                && !clip.getIsTikTokStory() && clip.getLiveId() <= 0
                && clip.getAid() != null && !clip.getAid().isEmpty();
    }

    public static boolean eligibleVideo(Aweme clip) {
        try {
            return ordinary(clip) && Reflect.invoke(clip, "getVideo") != null;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "full screen video", failure);
            return false;
        }
    }

    private static final Map<View, WeakReference<Object>> ENTRANCES = new WeakHashMap<>();

    public static void entrance(Object cell, View button) {
        ENTRANCES.put(button, new WeakReference<>(cell));
    }

    /** The native button hands the player and its position to the viewer. Its container is
     * hidden in menu mode, so check the feed cell above it and read the binding after reuse. */
    public static boolean openVideo(Activity activity, Aweme clip) {
        try {
            if (!Settings.fullScreenInHoldMenu() || !eligibleVideo(clip)
                    || activity == null || activity != Utils.getVisibleActivity()
                    || activity.isFinishing() || activity.isDestroyed() || viewer(activity) != null) return false;
            View root = activity.getWindow().getDecorView();
            View match = null;
            for (Map.Entry<View, WeakReference<Object>> entry : ENTRANCES.entrySet()) {
                View button = entry.getKey();
                if (!button.isAttachedToWindow() || button.getRootView() != root) continue;
                Object item = Reflect.invoke(entry.getValue().get(), "getItem");
                Object post = Reflect.invoke(item, "getAweme");
                if (!(post instanceof Aweme bound) || !clip.getAid().equals(bound.getAid())) continue;
                View cell = GestureActions.cellOf(button);
                if (cell == button || !currentPage(cell)) continue;
                if (match != null) return false;
                match = button;
            }
            return match != null && match.callOnClick();
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "open full screen", failure);
            return false;
        }
    }

    // A resize can clip the whole pager, even when this page fills the visible window.
    // Require a majority of the visible pager so a partial swipe can't choose a neighbor.
    private static boolean currentPage(View cell) {
        Rect page = new Rect();
        if (GestureActions.onScreenShare(cell, page) <= 0f) return false;
        Rect viewport = new Rect();
        if (!(cell.getParent() instanceof View pager) || !pager.getGlobalVisibleRect(viewport)
                || !page.intersect(viewport)) return false;
        return 2L * page.width() * page.height() > (long) viewport.width() * viewport.height();
    }

    private static boolean portrait(Object video) {
        Object width = Reflect.invoke(video, "getWidth");
        Object height = Reflect.invoke(video, "getHeight");
        return width instanceof Integer w && height instanceof Integer h && w > 0 && h > w;
    }

    public static boolean showTitle(boolean stock) {
        return stock && !Settings.FULL_SCREEN_CLEAR.get();
    }

    // TikTok's clean-mode assem of each landscape cell, kept weakly by the assem itself. The view it
    // got at creation is no key for it: on the S22 that lookup found no cell for the playing video
    // (#732). The post is read at click time, after any reuse.
    private static final Map<Object, Controls> CELLS = new WeakHashMap<>();

    private static final class Controls {
        final WeakReference<View> view;
        final String model;
        final String show;

        Controls(View view, String model, String show) {
            this.view = new WeakReference<>(view);
            this.model = model;
            this.show = show;
        }
    }

    public static void controls(Object cell, View view, String model, String show) {
        if (cell == null) return;
        synchronized (CELLS) {
            CELLS.put(cell, new Controls(view, model, show));
        }
    }

    /**
     * Shows the current video's controls, or with {@code clear} hides them the way Clear display
     * does, and says what it did. TikTok's landscape player has no lasting clear mode: it rests
     * with the controls hidden and a tap, the menu or a comment shows them for three seconds. So
     * Clear display hides them now, and leaving it shows them until the next tap on the video
     * instead of letting that timer hide them behind the open menu (#732).
     */
    private static String restore(Context context, boolean clear) {
        try {
            Activity activity = viewer(context);
            if (activity == null) return "the landscape viewer isn't showing";
            Aweme current = currentPost(activity);
            if (current == null || current.getAid() == null || current.getAid().isEmpty()) return "no current video";
            // TikTok's own clean-mode event picks its cell by the bound post's ID alone (48.4.2
            // LandscapeCellCleanModeAssem.onLandscapeCleanModeEvent), so match the same way. Only a
            // cell whose view sits in another activity is left out.
            Map<Object, Controls> cells;
            synchronized (CELLS) {
                cells = new IdentityHashMap<>(CELLS);
            }
            String did = null;
            int here = 0;
            for (Map.Entry<Object, Controls> entry : cells.entrySet()) {
                Object cell = entry.getKey();
                Controls controls = entry.getValue();
                View view = controls.view.get();
                if (view != null && otherActivity(view.getContext(), activity)) continue;
                here++;
                Object post = Reflect.invoke(Reflect.invoke(cell, "getItem"), "getAweme");
                if (!(post instanceof Aweme clip) || !current.getAid().equals(clip.getAid())) continue;
                Object model = Reflect.required(cell, controls.model, FAMILY);
                if (model == null) continue;
                did = clear ? (fullClean(model) ? "controls hidden" : "TikTok's clean mode setter is missing")
                        : show(model, controls.show);
            }
            if (did != null) return did;
            // That assem only exists when TikTok's landscape experiment turns it on, and on the S22
            // it was off, so nothing ever registered (#732). The page's cell runs the controls then.
            List<Object> pages = pageCells(activity);
            Object cell = pages.isEmpty() ? null : pages.get(0);
            String own = cell == null ? null : clear ? hide(cell) : showControls(cell);
            // The next video is bound already and its controls with it, so they slid in on the
            // first swipe after Clear display was turned on (#732).
            for (int i = 1; i < pages.size(); i++) {
                if (clear) hide(pages.get(i));
                else showControls(pages.get(i));
            }
            if (own != null) return own;
            return "no landscape cell for the current video (" + here + " clean-mode cells, none showing it; "
                    + (cell == null ? "no cell for the current page" : "no controls in " + cell.getClass().getName()) + ")";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, clear ? "clear landscape controls" : "restore landscape controls", failure);
            return "failed, see the hook status";
        }
    }

    private static String show(Object model, String name) throws ReflectiveOperationException {
        Method show = Reflect.requiredMethod(model.getClass(), name, FAMILY);
        if (show == null) return "TikTok's show controls call is missing";
        show.invoke(model);
        return keepShown(model) ? "controls shown until a tap on the video" : "controls shown for TikTok's three seconds";
    }

    /** Whether a context belongs to an activity other than {@code activity}. Unknown counts as no. */
    private static boolean otherActivity(Context context, Activity activity) {
        for (int depth = 0; context != null && depth < 16; depth++) {
            if (context instanceof Activity) return context != activity;
            if (!(context instanceof ContextWrapper wrapper)) return false;
            context = wrapper.getBaseContext();
        }
        return false;
    }

    /**
     * Cancels the timer that hides shown controls again, through the view model's one method
     * taking just a boolean (48.4.2 {@code Bb3}, which drops the pending hide).
     */
    private static boolean keepShown(Object model) throws ReflectiveOperationException {
        Method cancel = null;
        for (Method method : model.getClass().getDeclaredMethods()) {
            Class<?>[] takes = method.getParameterTypes();
            if (method.getReturnType() != void.class || takes.length != 1 || takes[0] != boolean.class
                    || java.lang.reflect.Modifier.isStatic(method.getModifiers())) continue;
            if (cancel != null) return false;
            cancel = method;
        }
        if (cancel == null) {
            HookStatus.missingMember(FAMILY, "method", model.getClass().getName(), "(Z)V");
            return false;
        }
        cancel.setAccessible(true);
        cancel.invoke(model, true);
        return true;
    }

    /**
     * Puts the cell's view model in its FULL_CLEAN state through the one method that takes just
     * its clean-mode enum (48.4.2 {@code Fb3}). Only the enum's constant names are kept by the
     * obfuscator, so the method is found by that shape.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean fullClean(Object model) throws ReflectiveOperationException {
        Method set = null;
        for (Method method : model.getClass().getMethods()) {
            Class<?>[] takes = method.getParameterTypes();
            if (method.getReturnType() != void.class || takes.length != 1 || !takes[0].isEnum()) continue;
            boolean full = false;
            for (Object constant : takes[0].getEnumConstants()) full |= "FULL_CLEAN".equals(((Enum<?>) constant).name());
            if (!full) continue;
            if (set != null) return false;
            set = method;
        }
        if (set == null) {
            HookStatus.missingMember(FAMILY, "method", model.getClass().getName(), "(clean mode)V");
            return false;
        }
        set.setAccessible(true);
        set.invoke(model, Enum.valueOf((Class) set.getParameterTypes()[0], "FULL_CLEAN"));
        return true;
    }

    /** The alpha TikTok's landscape cell gives shown controls. */
    private static final float SHOWN = 0.99f;

    /**
     * Called last thing in the landscape cell's controls reset (48.4.2 LandscapeVideoViewCell
     * LLLFF), which binding, selecting and leaving a video all run and which shows the controls
     * again. With Clear display on they go again inside that same call: a posted hide waits behind
     * the swipe's animation, so the details flashed on every new video (#732). TikTok adds the
     * controls a little later for some accounts, and a cell with none yet gets one more look.
     */
    public static void controlsReset(Object cell) {
        if (cell == null || !Settings.FULL_SCREEN_CLEAR.get()) return;
        Utils.runOnMainThreadNowOrLater(() -> {
            if (!keepClear(cell)) Utils.runOnMainThread(() -> keepClear(cell));
        });
    }

    /** False when the cell has no controls to hide yet. */
    private static boolean keepClear(Object cell) {
        if (!Settings.FULL_SCREEN_CLEAR.get()) return true;
        try {
            String did = hide(cell);
            if (did == null) return false;
            Logger.printDebug(() -> "Landscape Clear display kept: " + did);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "keep landscape controls clear", failure);
        }
        return true;
    }

    /**
     * The cells of the landscape pager's loaded pages, the page filling the pager first, or none
     * when no single page does. TikTok's pager adapter (48.4.2 07ls) reads a page's cell through
     * its one static method that takes just the page view (LJJLIIIIJ, which reads the page's tag),
     * so it's found by that shape.
     */
    private static List<Object> pageCells(Activity activity) throws ReflectiveOperationException {
        List<Object> cells = new ArrayList<>();
        List<View> pagers = new ArrayList<>();
        FullScreenNextVideos.findPagers(activity.findViewById(android.R.id.content), pagers);
        if (pagers.size() != 1 || !(pagers.get(0) instanceof ViewGroup pager)) return cells;
        View page = null;
        for (int i = 0; i < pager.getChildCount(); i++) {
            View child = pager.getChildAt(i);
            if (!currentPage(child)) continue;
            if (page != null) return cells;
            page = child;
        }
        Object adapter = page == null ? null : Reflect.invoke(pager, "getAdapter");
        for (Class<?> type = adapter == null ? null : adapter.getClass(); type != null && !platform(type.getName());
                type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                Class<?>[] takes = method.getParameterTypes();
                Class<?> gives = method.getReturnType();
                if (!Modifier.isStatic(method.getModifiers()) || takes.length != 1 || takes[0] != View.class
                        || gives.isPrimitive() || gives.isArray() || platform(gives.getName())) continue;
                method.setAccessible(true);
                Object cell = method.invoke(null, page);
                if (cell == null || controlViews(cell) == null) continue;
                cells.add(cell);
                for (int i = 0; i < pager.getChildCount(); i++) {
                    View child = pager.getChildAt(i);
                    Object other = child == page ? null : method.invoke(null, child);
                    if (other != null && other.getClass() == cell.getClass()) cells.add(other);
                }
                return cells;
            }
        }
        return cells;
    }

    /**
     * The views in the cell's sets of views (48.4.2 LLZL, the controls its play mode hides), or
     * null when it keeps none. Field names don't survive the obfuscator, so it goes by type.
     */
    private static List<View> controlViews(Object cell) throws IllegalAccessException {
        List<View> views = null;
        for (Field field : cell.getClass().getDeclaredFields()) {
            if (field.getType() != Set.class || Modifier.isStatic(field.getModifiers())) continue;
            if (views == null) views = new ArrayList<>();
            field.setAccessible(true);
            if (!(field.get(cell) instanceof Set<?> set)) continue;
            for (Object item : set.toArray()) {
                if (item instanceof View view && !views.contains(view)) views.add(view);
            }
        }
        return views;
    }

    /**
     * Hides the cell's own controls the way its play mode does (48.4.2 dc(true)): the views go
     * see-through and invisible and the cell reads as clean, so a tap on the video shows them
     * again and its pending three second hide does nothing. Null when it has no controls.
     */
    private static String hide(Object cell) throws ReflectiveOperationException {
        List<View> views = controlViews(cell);
        if (views == null || views.isEmpty()) return null;
        for (View view : views) {
            view.animate().cancel();
            view.setAlpha(0f);
            view.setVisibility(View.INVISIBLE);
        }
        String state = cleanState(cell, "IS_CLEAN") ? "" : " (TikTok's clean state setter is missing)";
        return "hid " + views.size() + " landscape controls in " + cell.getClass().getName() + state;
    }

    /**
     * Shows the cell's own controls and drops its pending hide, so they stay until a tap on the
     * video, which hides them as TikTok does. Null when it has no controls.
     */
    private static String showControls(Object cell) throws ReflectiveOperationException {
        List<View> views = controlViews(cell);
        if (views == null || views.isEmpty()) return null;
        for (View view : views) {
            view.animate().cancel();
            view.setVisibility(View.VISIBLE);
            view.setAlpha(SHOWN);
        }
        String state = cleanState(cell, "IS_NOT_CLEAN") ? "" : " (TikTok's clean state setter is missing)";
        return "showed " + views.size() + " landscape controls in " + cell.getClass().getName()
                + (dropTimers(cell) > 0 ? " until a tap on the video" : " for TikTok's three seconds") + state;
    }

    /**
     * Sets the cell's clean state through its one method taking just that enum (48.4.2 LLLIIIIL
     * with 17Jf). Only the enum's constant names are kept by the obfuscator.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean cleanState(Object cell, String name) throws ReflectiveOperationException {
        Method set = null;
        for (Method method : cell.getClass().getDeclaredMethods()) {
            Class<?>[] takes = method.getParameterTypes();
            if (method.getReturnType() != void.class || takes.length != 1 || !takes[0].isEnum()
                    || Modifier.isStatic(method.getModifiers())) continue;
            boolean clean = false;
            boolean shown = false;
            for (Object constant : takes[0].getEnumConstants()) {
                clean |= "IS_CLEAN".equals(((Enum<?>) constant).name());
                shown |= "IS_NOT_CLEAN".equals(((Enum<?>) constant).name());
            }
            if (!clean || !shown) continue;
            if (set != null) return false;
            set = method;
        }
        if (set == null) {
            HookStatus.missingMember(FAMILY, "method", cell.getClass().getName(), "(clean state)V");
            return false;
        }
        set.setAccessible(true);
        set.invoke(cell, Enum.valueOf((Class) set.getParameterTypes()[0], name));
        return true;
    }

    /**
     * Drops what the cell's own handlers have pending (48.4.2 LLLLZLLLI holds the three second
     * hide, LLLZZ a cover that's only pending before the first frame), so shown controls stay.
     */
    private static int dropTimers(Object cell) throws IllegalAccessException {
        int dropped = 0;
        for (Field field : cell.getClass().getDeclaredFields()) {
            if (!Handler.class.isAssignableFrom(field.getType()) || Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            if (field.get(cell) instanceof Handler handler) {
                handler.removeCallbacksAndMessages(null);
                dropped++;
            }
        }
        return dropped;
    }

    public static Activity viewer(Context context) {
        Activity activity = Utils.getVisibleActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        while (context instanceof ContextWrapper wrapper && context != activity) {
            Context next = wrapper.getBaseContext();
            if (next == context) return null;
            context = next;
        }
        if (activity != context) return null;
        for (Class<?> type = activity.getClass(); type != null; type = type.getSuperclass()) {
            if (VIEWER.equals(type.getName())) return activity;
        }
        return null;
    }

    /**
     * Called from the action bar's attach (48.4.2 1HAt.onAttachedToWindow, a FrameLayout holding
     * the scrolling action list). Leave that list intact.
     */
    public static void menu(View panel) {
        try {
            if (!(panel instanceof FrameLayout bar) || viewer(bar.getContext()) == null) return;
            boolean threeDot = threeDotPanel(bar);
            if (Settings.FULL_SCREEN_BLACK_MENU.get()) {
                bar.setBackgroundColor(Color.BLACK);
                // TikTok tags the share fragment itself. Its dialog also covers the playing video.
                for (View parent = bar; parent.getParent() instanceof View next; parent = next) {
                    if ("SKELETON_SHARE_FRAGMENT_ROOT_VIEW".equals(next.getTag())) {
                        next.setBackgroundColor(Color.BLACK);
                        break;
                    }
                }
                if (threeDot) blackDialog(bar);
                lightHandle(bar);
            }
            if (!threeDot) return;
            // The rest of TikTok's attach runs after this call and sets the action list's top
            // margin again (48.4.2 1HAt.LJFF to 0, then 05nR.LJIIIZ to 9dp for the landscape
            // dialog), so the row can't make room inside the bar: it sat on the action icons
            // (#732). It takes its own place in the panel's vertical list instead, once that
            // attach, and the parent's pass over its children, are done.
            bar.post(() -> clearRow(bar));
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "landscape menu", failure);
        }
    }

    /**
     * Puts the Clear display row in the three-dot panel's vertical list (48.4.2 layouts dlm, dln
     * and dlo, LinearLayout y86 inside the panel's NestedScrollView), just above the action bar.
     * Everything under it moves down and the panel scrolls to show the rest.
     */
    private static void clearRow(FrameLayout bar) {
        try {
            if (!(bar.getParent() instanceof LinearLayout list) || list.getOrientation() != LinearLayout.VERTICAL) {
                Logger.printDebug(() -> "Landscape Clear display row left out: the action bar isn't in a vertical list");
                return;
            }
            for (int i = 0; i < list.getChildCount(); i++) {
                if (list.getChildAt(i) instanceof ExitButton) return;
            }
            // One row that turns Clear display on and off, so leaving it no longer takes the way
            // back with it (#732).
            ExitButton toggle = new ExitButton(bar.getContext());
            toggle.setText(clearLabel());
            toggle.setTextColor(Color.WHITE);
            toggle.setGravity(Gravity.CENTER);
            toggle.setBackgroundColor(Color.BLACK);
            toggle.setFocusable(true);
            int height = Math.round(48 * bar.getResources().getDisplayMetrics().density);
            toggle.setOnClickListener(v -> {
                Activity activity = viewer(v.getContext());
                if (activity == null) return;
                List<View> pagers = new ArrayList<>();
                FullScreenNextVideos.findPagers(activity.findViewById(android.R.id.content), pagers);
                // Two pages can overlap for a frame. Keep the row as it is until one wins.
                if (pagers.size() > 1) return;
                boolean clear = !Settings.FULL_SCREEN_CLEAR.get();
                Settings.FULL_SCREEN_CLEAR.save(clear);
                String did = restore(v.getContext(), clear);
                Logger.printDebug(() -> "Landscape Clear display turned " + (clear ? "on" : "off") + ": " + did);
                toggle.setText(clearLabel());
            });
            list.addView(toggle, list.indexOfChild(bar),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height));
            fitScroll(list);
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "landscape menu", failure);
        }
    }

    /**
     * The panel's scroll view (48.4.2 02N5, a NestedScrollView) is wrap_content under the title of
     * a ConstraintLayout with no bottom constraint. Once its content is taller than the screen it
     * measures as tall as the whole panel, so its last part, the title's height, sits past the
     * bottom edge where no scroll reaches: that cut the Copy video ID chip in half (#732). It's
     * held to the space under its top instead, so it scrolls to the very end.
     */
    private static void fitScroll(View list) {
        for (View view = list; view.getParent() instanceof View parent; view = parent) {
            if (!scrolls(parent)) continue;
            parent.removeOnLayoutChangeListener(FIT);
            parent.addOnLayoutChangeListener(FIT);
            return;
        }
    }

    private static final View.OnLayoutChangeListener FIT = (scroll, left, top, right, bottom, l, t, r, b) -> {
        if (!(scroll.getParent() instanceof View parent)) return;
        int limit = parent.getHeight() - parent.getPaddingBottom();
        if (bottom <= limit || top >= limit) return;
        int height = limit - top;
        scroll.post(() -> {
            ViewGroup.LayoutParams params = scroll.getLayoutParams();
            if (params == null || params.height == height) return;
            params.height = height;
            scroll.setLayoutParams(params);
        });
    };

    /** A scrolling container overrides View's scroll range; plain layouts never do. */
    private static boolean scrolls(View view) {
        for (Class<?> type = view.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
            try {
                type.getDeclaredMethod("computeVerticalScrollRange");
                return true;
            } catch (NoSuchMethodException next) {
                // Keep climbing.
            }
        }
        return false;
    }

    /** TikTok's sheet handle as its light sheet shows it, (204, 204, 204). */
    static final int HANDLE = 0xFFCCCCCC;

    /**
     * A landscape hold sheet is a TuxSheet, and its grab handle (48.4.2 0K2b.getHandleView(), an
     * ImageView holding a 48 by 4dp pill drawable, 0K5S) is drawn in a see-through dark color that
     * vanishes on the black this switch paints (#732). It's drawn light grey in its own shape
     * instead: the pill's drawable applies a color filter to its paint.
     */
    private static void lightHandle(View bar) {
        for (View view = bar; view.getParent() instanceof View parent; view = parent) {
            Method handle;
            try {
                handle = parent.getClass().getMethod("getHandleView");
            } catch (NoSuchMethodException none) {
                continue;
            }
            if (!View.class.isAssignableFrom(handle.getReturnType())) continue;
            try {
                handle.setAccessible(true);
                ImageView pill = firstImage((View) handle.invoke(parent));
                if (pill != null) pill.setColorFilter(new PorterDuffColorFilter(HANDLE, PorterDuff.Mode.SRC));
            } catch (ReflectiveOperationException unreadable) {
                HookStatus.threw(FAMILY, "landscape sheet handle", unreadable);
            }
            return;
        }
    }

    private static ImageView firstImage(View view) {
        if (view instanceof ImageView image) return image;
        if (!(view instanceof ViewGroup group)) return null;
        for (int i = 0; i < group.getChildCount(); i++) {
            ImageView image = firstImage(group.getChildAt(i));
            if (image != null) return image;
        }
        return null;
    }

    /**
     * The three-dot menu is TikTok's share dialog laid out for landscape (48.4.2 layout dlm, or dlo
     * and dln when other checks pick them), and it has no skeleton tag. Its panel and the list
     * inside it each fill with TikTok's see-through gray (drawable avx, attribute ss), so painting
     * the row alone left the video showing through the rest (#732). Every layer from the row up to
     * the dialog's content goes black, a rounded shape keeping its corners on its own copy. The
     * window under the content spans the video too, so it stays as it is, and nothing is painted
     * unless the row sits in a window of its own.
     */
    private static void blackDialog(FrameLayout bar) {
        Activity activity = viewer(bar.getContext());
        if (activity == null || bar.getRootView() == activity.getWindow().getDecorView()) return;
        List<View> layers = new ArrayList<>();
        for (View view = bar; ; ) {
            if (!(view.getParent() instanceof View parent)) return;
            if (parent.getId() == android.R.id.content) break;
            layers.add(parent);
            view = parent;
        }
        for (View layer : layers) {
            Drawable fill = layer.getBackground();
            if (fill instanceof GradientDrawable) ((GradientDrawable) fill.mutate()).setColor(Color.BLACK);
            else if (fill != null) layer.setBackgroundColor(Color.BLACK);
        }
    }

    /**
     * Whether a panel is the landscape three-dot menu. That's TikTok's share dialog opened by the
     * landscape cell's share click (48.4.2 LandscapeVideoViewCell "video_share_click", then
     * ShareService.LJJLJLI), and the click puts is_portrait false in the bundle the dialog's share
     * package is built from. A hold sheet, list style or share style, is built from a portrait
     * hold's package, and its rows already hold TikTok's own Clear display, so a row there only
     * doubled it or covered its icons. The panel's show style can't tell them apart: the list
     * style hold sheet reads VERTICAL and the three-dot menu's row reads HORIZONTAL (#732).
     */
    static boolean threeDotPanel(View panel) {
        Bundle extras = packageExtras(panel);
        return extras != null && extras.containsKey(PORTRAIT) && !extras.getBoolean(PORTRAIT, true);
    }

    /**
     * The extras of the share package a panel was built from. The panel keeps it in its config
     * (48.4.2 1HAt.LLJLLIL, a 0Qbe holding it in LJIJJ), and only the package class keeps its name,
     * so the walk goes by type: the panel's own fields, then the fields of each of those.
     */
    private static Bundle packageExtras(View panel) {
        for (Class<?> type = panel.getClass(); type != null && type != FrameLayout.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                Object value = hostValue(field, panel);
                if (value == null) continue;
                Bundle extras = extrasOf(value);
                for (Class<?> inner = value.getClass(); extras == null && inner != null && !platform(inner.getName());
                        inner = inner.getSuperclass()) {
                    for (Field held : inner.getDeclaredFields()) {
                        extras = extrasOf(hostValue(held, value));
                        if (extras != null) break;
                    }
                }
                if (extras != null) return extras;
            }
        }
        return null;
    }

    /** A field's value when it's one of TikTok's own objects, or null. */
    private static Object hostValue(Field field, Object owner) {
        Class<?> type = field.getType();
        if (Modifier.isStatic(field.getModifiers()) || type.isPrimitive() || type.isArray()
                || platform(type.getName())) return null;
        try {
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return null;
        }
    }

    private static boolean platform(String name) {
        return name.startsWith("java.") || name.startsWith("android.") || name.startsWith("androidx.")
                || name.startsWith("kotlin.");
    }

    private static Bundle extrasOf(Object value) {
        for (Class<?> type = value == null ? null : value.getClass(); type != null; type = type.getSuperclass()) {
            if (SHARE_PACKAGE.equals(type.getName())) {
                return Reflect.readField(value, "extras") instanceof Bundle extras ? extras : null;
            }
        }
        return null;
    }

    private static String clearLabel() {
        return Settings.FULL_SCREEN_CLEAR.get() ? L10n.t("Exit clear display") : L10n.t("Clear display");
    }

    private static final class ExitButton extends TextView {
        ExitButton(Context context) { super(context); }
    }

    /** The completion callback passes the original post ID. A late reply must never open a
     * collection picker on the next video, or on another activity after the viewer closed. */
    static Object savedPost(Context context, Object id) throws ReflectiveOperationException {
        if (!Settings.FULL_SCREEN_COLLECTIONS.get() || !(id instanceof String aid) || aid.isEmpty()) return null;
        Activity activity = viewer(context);
        if (activity == null) return null;
        Aweme current = currentPost(activity);
        return current != null && aid.equals(current.getAid()) ? current : null;
    }

    static Aweme currentPost(Activity activity) throws ReflectiveOperationException {
        List<View> pagers = new ArrayList<>();
        FullScreenNextVideos.findPagers(activity.findViewById(android.R.id.content), pagers);
        // During a transition both pagers can still report a matching, visible video.
        if (pagers.size() != 1) return null;
        View pager = pagers.get(0);
        Object adapter = Reflect.invoke(pager, "getAdapter");
        Object index = Reflect.invoke(pager, "getCurrentItem");
        if (adapter == null || !(index instanceof Integer)) return null;
        Method item = adapter.getClass().getMethod("getItem", int.class);
        item.setAccessible(true);
        Object post = item.invoke(adapter, index);
        return post instanceof Aweme clip ? clip : null;
    }

    public static void saved(Context context, Object id) {
        if (!Settings.FULL_SCREEN_COLLECTIONS.get()) return;
        Utils.runOnMainThreadNowOrLater(() -> {
            try {
                Object post = savedPost(context, id);
                Activity activity = viewer(context);
                if (post != null && activity != null
                        && !GestureActions.openCollections(activity, post, "landscape_mode", null)) {
                    Utils.showToastShort(L10n.t("Collections aren't available for this video"));
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                HookStatus.threw(FAMILY, "landscape collections", failure);
            }
        });
    }

    private LandscapeControls() {}
}
