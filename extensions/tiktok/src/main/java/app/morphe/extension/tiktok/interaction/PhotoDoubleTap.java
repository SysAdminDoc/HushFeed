/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceIdCache;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.ghostmode.DoubleTapWatch;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The Double tap choice on the black beside a photo (#784). A photo page hands TikTok's tap listener
 * the touches its picture gets. Where the picture doesn't fill the screen, a double tap on the black
 * can end at the pager under it instead, and the choice never ran.
 *
 * <p>The feed window's touches are watched, never taken. When two quick taps end on a photo post and
 * TikTok asked nothing since the second one landed, the choice runs from here. A tap over a button, a
 * caption or anything else with a tap of its own isn't one on the photos.
 */
public final class PhotoDoubleTap {
    static final String FAMILY = "photo double tap";
    /** The pager a photo post slides its photos in. No video's cell has one. */
    static final String PAGER = "48.4.2:t7n";

    private static final ResourceIdCache IDS = new ResourceIdCache();
    private static final Map<Window, Boolean> WATCHED = new WeakHashMap<>();

    private PhotoDoubleTap() {
    }

    /** Watches the feed window once a Double tap choice is Hushfeed's. Safe on every layout pass. */
    public static void sync(Activity activity) {
        if (activity == null || !chosen()) return;
        try {
            Window window = activity.getWindow();
            if (window == null || WATCHED.containsKey(window)) return;
            Window.Callback inner = window.getCallback();
            if (inner == null) return;
            Watcher watcher = new Watcher(activity);
            window.setCallback((Window.Callback) Proxy.newProxyInstance(Window.Callback.class.getClassLoader(),
                    new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                        try {
                            if (args == null || args.length != 1 || !(args[0] instanceof MotionEvent)
                                    || !"dispatchTouchEvent".equals(method.getName())) {
                                return method.invoke(inner, args);
                            }
                            MotionEvent event = (MotionEvent) args[0];
                            boolean doubled = watcher.feed(event);
                            boolean taken = inner.dispatchTouchEvent(event);
                            if (doubled) watcher.doubleTapped(event);
                            return taken;
                        } catch (InvocationTargetException ex) {
                            throw ex.getCause() != null ? ex.getCause() : ex;
                        }
                    }));
            WATCHED.put(window, Boolean.TRUE);
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "watch the feed's touches", failure);
            Logger.printException(() -> "Could not watch for a double tap beside a photo", failure);
        }
    }

    /** Whether a double tap may be anything but TikTok's own like. */
    private static boolean chosen() {
        return !"default".equals(Settings.DOUBLE_TAP_ACTION.get()) || Settings.DOUBLE_TAP_SPLIT_ZONES.get()
                || !"inherit".equals(Settings.DOUBLE_TAP_PROFILE.get());
    }

    /** One window's touches, on the main thread. */
    private static final class Watcher {
        private final Activity activity;
        private final DoubleTapWatch taps;

        Watcher(Activity activity) {
            this.activity = activity;
            ViewConfiguration touch = ViewConfiguration.get(activity);
            taps = new DoubleTapWatch(touch.getScaledTouchSlop(), touch.getScaledDoubleTapSlop());
        }

        /** True as the second of two taps on the photos ends. */
        boolean feed(MotionEvent event) {
            try {
                int action = event.getActionMasked();
                boolean doubled = taps.feed(action, event.getX(), event.getY(), event.getEventTime());
                if (action == MotionEvent.ACTION_DOWN && !onThePhotos(activity, event)) taps.skipGesture();
                return doubled;
            } catch (Throwable failure) {
                HookStatus.threw(FAMILY, "watch a touch", failure);
                taps.skipGesture();
                return false;
            }
        }

        /** TikTok runs its own as the second tap lands, so by now it has asked if it was going to. */
        void doubleTapped(MotionEvent event) {
            if (GestureActions.askedForDoubleTapSince(event.getDownTime())) return;
            try {
                String action = GestureActions.doubleTapAction(event);
                if ("default".equals(action)) return;
                HookStatus.bound(FAMILY, "beside the photo");
                Logger.printDebug(() -> "Double tap beside a photo, where TikTok doesn't look: " + action);
                GestureActions.onDoubleTap(event);
            } catch (Throwable failure) {
                HookStatus.threw(FAMILY, "run the choice", failure);
                Logger.printException(() -> "Could not run the double tap beside a photo", failure);
            }
        }
    }

    /** Whether a touch lands on a photo post's pages, with nothing over them there that takes a tap. */
    static boolean onThePhotos(Activity activity, MotionEvent event) {
        if (!chosen() || !GestureActions.isPhotoPost(GestureActions.onScreenAweme())
                || !FeedVisibility.isOnFeed(activity) || FeedVisibility.isCommentSheetVisible(activity)) {
            return false;
        }
        int pager = IDS.resolve(activity.getResources(), activity.getPackageName(), PAGER, false);
        if (pager == 0) {
            HookStatus.missingViewId(FAMILY, PAGER);
            return false;
        }
        View root = activity.getWindow().getDecorView();
        Under under = new Under(pager, (long) root.getWidth() * root.getHeight() / 2);
        under.look(root, event.getX(), event.getY(), false);
        return under.photos && !under.covered;
    }

    /** What's under a point of the window, from the back to the front. */
    private static final class Under {
        private final int pager;
        /** A view with a tap of its own and less room than this is a control, not the page. */
        private final long page;
        private final int[] at = new int[2];
        boolean photos;
        boolean covered;

        Under(int pager, long page) {
            this.pager = pager;
            this.page = page;
        }

        void look(View view, float x, float y, boolean inPager) {
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return;
            view.getLocationInWindow(at);
            if (x < at[0] || y < at[1] || x >= at[0] + view.getWidth() * view.getScaleX()
                    || y >= at[1] + view.getHeight() * view.getScaleY()) return;
            boolean pages = inPager || view.getId() == pager;
            if (pages) photos = true;
            else if (photos && solid(view.getBackground())) covered = true;
            if (photos && (long) view.getWidth() * view.getHeight() < page && takesATap(view)) covered = true;
            if (!(view instanceof ViewGroup)) return;
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) look(group.getChildAt(i), x, y, pages);
        }

        private static boolean takesATap(View view) {
            return view.isClickable() || view.isLongClickable()
                    || view instanceof TextView && ((TextView) view).length() > 0;
        }

        private static boolean solid(Drawable background) {
            return background instanceof ColorDrawable && ((ColorDrawable) background).getColor() >>> 24 == 0xFF;
        }
    }

    /** Stands in for this build's resource table in tests. */
    static void pagerForTests(String packageName, int id) {
        IDS.putForTests(packageName, PAGER, id);
    }
}
