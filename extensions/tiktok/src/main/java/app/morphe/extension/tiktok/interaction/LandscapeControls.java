/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

    // A cell owns its view. Keep both weakly and read the post at click time after any reuse.
    private static final Map<View, Controls> CELLS = new WeakHashMap<>();

    private static final class Controls {
        final WeakReference<Object> cell;
        final String model;
        final String show;

        Controls(Object cell, String model, String show) {
            this.cell = new WeakReference<>(cell);
            this.model = model;
            this.show = show;
        }
    }

    public static void controls(Object cell, View view, String model, String show) {
        CELLS.put(view, new Controls(cell, model, show));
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
            // The viewer loses focus while the menu is open. Match the attached cell by window
            // and post, even when all its controls are currently hidden.
            View root = activity.getWindow().getDecorView();
            for (Map.Entry<View, Controls> entry : CELLS.entrySet()) {
                View view = entry.getKey();
                if (!view.isAttachedToWindow() || view.getRootView() != root) continue;
                Controls controls = entry.getValue();
                Object cell = controls.cell.get();
                Object item = Reflect.invoke(cell, "getItem");
                Object post = Reflect.invoke(item, "getAweme");
                if (!(post instanceof Aweme clip) || !current.getAid().equals(clip.getAid())) continue;
                Object model = Reflect.required(cell, controls.model, FAMILY);
                if (model == null) continue;
                if (clear) return fullClean(model) ? "controls hidden" : "TikTok's clean mode setter is missing";
                Method show = Reflect.requiredMethod(model.getClass(), controls.show, FAMILY);
                if (show == null) return "TikTok's show controls call is missing";
                show.invoke(model);
                return keepShown(model) ? "controls shown until a tap on the video"
                        : "controls shown for TikTok's three seconds";
            }
            return "no landscape cell for the current video";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, clear ? "clear landscape controls" : "restore landscape controls", failure);
            return "failed, see the hook status";
        }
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

    /** Both native layouts attach a scrolling list inside a FrameLayout. Leave that list intact. */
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
            }
            if (bar.getChildCount() == 0 || !threeDot) return;
            for (int i = 0; i < bar.getChildCount(); i++) {
                if (bar.getChildAt(i) instanceof ExitButton) return;
            }
            View actions = bar.getChildAt(0);
            FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) actions.getLayoutParams();
            // One row that turns Clear display on and off, so leaving it no longer takes the way
            // back with it (#732).
            ExitButton toggle = new ExitButton(bar.getContext());
            toggle.setText(clearLabel());
            toggle.setTextColor(Color.WHITE);
            toggle.setGravity(Gravity.CENTER);
            toggle.setBackgroundColor(Color.BLACK);
            toggle.setFocusable(true);
            int height = Math.round(48 * bar.getResources().getDisplayMetrics().density);
            layout.topMargin += height;
            actions.setLayoutParams(layout);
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
            bar.addView(toggle, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, height));
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "landscape menu", failure);
        }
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
