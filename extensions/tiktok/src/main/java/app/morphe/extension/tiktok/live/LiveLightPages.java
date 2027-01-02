/*
 * Copyright 2027 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.interaction.Haptics;

/**
 * The web pages a LIVE room opens that TikTok only draws light: a creator's League page and the
 * ranking's questions page stay white even when the page is told its theme is dark (#871, S22
 * 2027-01-02). Over a room Dark LIVE panels darkened, such a page's own drawing goes through a
 * color matrix that turns light into dark and keeps each hue, so white turns black, the text turns
 * white and a League's blue stays blue. The room's video is another window and isn't touched.
 */
final class LiveLightPages {
    /** The questions page and a League page, in an address as it is or encoded inside a schema. */
    private static final Pattern LIGHT_PAGE = Pattern.compile(
            "pages(?:/|%2F)(?:ranking-rules|ranking-detail)(?:/|%2F)",
            Pattern.CASE_INSENSITIVE);

    /** Invert, then turn the hue half a circle, which is invert with the colors kept. */
    private static final float[] DARKEN = {
            0.574f, -1.430f, -0.144f, 0, 255,
            -0.426f, -0.430f, -0.144f, 0, 255,
            -0.426f, -1.430f, 0.856f, 0, 255,
            0, 0, 0, 1, 0};

    /** The page's view is made a moment after its theme is asked for, and its content after that. */
    private static final int TRIES = 100;
    private static final long TRY_DELAY_MS = 50;
    private static final int MAX_DEPTH = 64;

    /** Pages already being looked for, so the several theme questions of one page start one search. */
    private static final Map<Object, Boolean> ASKED = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Boolean> DARKENED = Collections.synchronizedMap(new WeakHashMap<>());
    /** Each view class's getSparkContext, and its getKitView; null for a class without them. */
    private static final Map<Class<?>, Method[]> PAGE_VIEWS = new ConcurrentHashMap<>();
    private static final Method[] NOT_A_PAGE = new Method[0];

    private static volatile boolean failureLogged;

    private LiveLightPages() {
    }

    /** Whether the page (a SparkContext) is one TikTok has no dark look for. */
    static boolean lightOnly(Object page) {
        if (page == null) {
            return false;
        }
        for (Object url : new Object[] {Reflect.readField(page, "fullUrl"),
                Reflect.invoke(Reflect.readField(page, "schemaBundle"), "getUrl")}) {
            if (url instanceof String && LIGHT_PAGE.matcher((String) url).find()) {
                return true;
            }
        }
        return false;
    }

    /** Looks for the page's view from now on and darkens it once it has its content. */
    static void darken(Object page) {
        if (ASKED.put(page, Boolean.TRUE) == null) {
            new Handler(Looper.getMainLooper()).post(() -> look(0));
        }
    }

    private static void look(int attempt) {
        try {
            List<View> windows = Haptics.windowRoots();
            for (int i = windows.size() - 1; i >= 0; i--) {
                if (darkenIn(windows.get(i), 0)) {
                    return;
                }
            }
            if (attempt < TRIES) {
                new Handler(Looper.getMainLooper()).postDelayed(() -> look(attempt + 1), TRY_DELAY_MS);
            } else {
                Logger.printDebug(() -> "No view to darken for a LIVE page");
            }
        } catch (Throwable failure) {
            logOnce(failure);
        }
    }

    /** Darkens the light-only page under the view that isn't dark yet; true when there was one. */
    static boolean darkenIn(View view, int depth) throws ReflectiveOperationException {
        if (view == null || depth > MAX_DEPTH) {
            return false;
        }
        Method[] asks = pageView(view.getClass());
        if (asks.length != 0) {
            Object content = lightOnly(asks[0].invoke(view)) ? asks[1].invoke(view) : null;
            if (!(content instanceof View) || DARKENED.put((View) content, Boolean.TRUE) != null) {
                return false;
            }
            PageLook look = new PageLook(view, asks[0]);
            look.onViewAttachedToWindow((View) content);
            ((View) content).addOnAttachStateChangeListener(look);
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                if (darkenIn(group.getChildAt(i), depth + 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Method[] pageView(Class<?> type) {
        Method[] asks = PAGE_VIEWS.get(type);
        if (asks == null) {
            asks = NOT_A_PAGE;
            if (!type.getName().startsWith("android")) {
                try {
                    asks = new Method[] {type.getMethod("getSparkContext"), type.getMethod("getKitView")};
                } catch (NoSuchMethodException | RuntimeException another) {
                    // Any other view.
                }
            }
            PAGE_VIEWS.put(type, asks);
        }
        return asks;
    }

    private static void logOnce(Throwable failure) {
        if (!failureLogged) {
            failureLogged = true;
            Logger.printException(() -> "Could not darken a LIVE page", failure);
        }
    }

    /**
     * Keeps the look on while the view shows a light-only page. TikTok can keep a page's view and
     * give it another page later, which mustn't come out with its colors turned.
     */
    private static final class PageLook implements View.OnAttachStateChangeListener {
        private final View page;
        private final Method context;

        PageLook(View page, Method context) {
            this.page = page;
            this.context = context;
        }

        @Override
        public void onViewAttachedToWindow(View content) {
            try {
                if (lightOnly(context.invoke(page))) {
                    Paint paint = new Paint();
                    paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(DARKEN)));
                    content.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
                }
            } catch (Throwable failure) {
                logOnce(failure);
            }
        }

        @Override
        public void onViewDetachedFromWindow(View content) {
            content.setLayerType(View.LAYER_TYPE_NONE, null);
        }
    }
}
