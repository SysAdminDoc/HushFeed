/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Glass behind a chat's title bar and message box (#866).
 *
 * <p>TikTok 48.4.2 carries its own layouts where the messages scroll under both, behind two tests
 * it hasn't turned on, with a plain view under each bar that it fills with a fade of the chat's
 * color. The switch takes those layouts, and that fill becomes the messages and the wallpaper
 * blurred, with a tint of TikTok's own color for it over them, as solid as Glass opacity says.
 * Below Android 12, where nothing can blur, the tint alone is a little more solid.
 */
public final class ChatGlass {
    static final String FAMILY = "chat glass";
    /** How far the bars blur the messages under them, the profile menu's size. */
    static final float BLUR_DP = GlassSheets.PAGE_BLUR_DP;
    /** The edge facing the messages fades out over this much, the room TikTok leaves under the title bar. */
    static final float FADE_DP = 12f;

    private static final Map<View, Bar> BARS = new WeakHashMap<>();

    private ChatGlass() {
    }

    /** Whether the messages go under a bar. {@code own} is TikTok's answer, which a yes keeps. */
    public static boolean floats(boolean own) {
        return own || Settings.GLASS_CHAT_BARS.get();
    }

    /** From each layout of a chat's title bar, with the view TikTok lays under it. */
    public static void titleScrim(@Nullable View scrim) {
        follow(scrim, true);
    }

    /** From a chat opening, with the view TikTok lays under the message box. */
    public static void boxScrim(@Nullable View scrim) {
        follow(scrim, false);
    }

    private static void follow(@Nullable View scrim, boolean title) {
        if (scrim == null || !Settings.GLASS_CHAT_BARS.get() || BARS.containsKey(scrim)) return;
        try {
            Bar bar = new Bar(scrim, title);
            BARS.put(scrim, bar);
            scrim.addOnAttachStateChangeListener(bar);
            if (scrim.isAttachedToWindow()) bar.onViewAttachedToWindow(scrim);
            HookStatus.bound(FAMILY, bar.name());
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, title ? "title bar" : "message box", failure);
        }
    }

    /** The bar's glass, for the tests. */
    @Nullable
    static Bar barAt(View scrim) {
        return BARS.get(scrim);
    }

    static void resetForTests() {
        BARS.clear();
    }

    /**
     * The color a bar's glass is tinted with: the most solid one in TikTok's own fade, which it
     * matches to the theme and the wallpaper, or the theme's plain background without one.
     */
    static int base(@Nullable Drawable fade, View view) {
        int found = 0;
        if (fade instanceof GradientDrawable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            int[] colors = ((GradientDrawable) fade).getColors();
            if (colors != null) {
                for (int color : colors) {
                    if (Color.alpha(color) > Color.alpha(found)) found = color;
                }
            }
        }
        if (Color.alpha(found) > 0) return found | Color.BLACK;
        int night = view.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES ? Color.BLACK : Color.WHITE;
    }

    /**
     * One bar's glass, kept on the view TikTok fills. TikTok paints that view again when the theme
     * or the wallpaper changes, and the messages scroll without a word to it, so both are looked at
     * before each frame the chat draws.
     */
    static final class Bar implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        private final WeakReference<View> view;
        private final boolean title;
        private final Rect box = new Rect();
        private final Rect inWindow = new Rect();
        private final Matrix toBar = new Matrix();
        @Nullable private Drawable original;
        @Nullable private Glass glass;
        private int mark;
        private boolean failed;
        /** Times the glass was asked to draw again, for the tests. */
        int redraws;

        Bar(View view, boolean title) {
            this.view = new WeakReference<>(view);
            this.title = title;
        }

        String name() {
            return title ? "title bar" : "message box";
        }

        @Override
        public void onViewAttachedToWindow(View scrim) {
            ViewTreeObserver observer = scrim.getViewTreeObserver();
            observer.removeOnPreDrawListener(this);
            observer.addOnPreDrawListener(this);
        }

        @Override
        public void onViewDetachedFromWindow(View scrim) {
            ViewTreeObserver observer = scrim.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        }

        @Override
        public boolean onPreDraw() {
            View scrim = view.get();
            if (scrim == null || failed) return true;
            try {
                look(scrim);
            } catch (RuntimeException failure) {
                failed = true;
                giveBack(scrim);
                HookStatus.threw(FAMILY, name(), failure);
                Logger.printException(() -> "Chat glass: the " + name() + " keeps TikTok's fade", failure);
            }
            return true;
        }

        private void look(View scrim) {
            if (!Settings.GLASS_CHAT_BARS.get()) {
                giveBack(scrim);
                return;
            }
            // TikTok hides this view until it knows a picture wallpaper's color.
            if (scrim.getVisibility() != View.VISIBLE || scrim.getHeight() == 0) return;
            Drawable now = scrim.getBackground();
            if (glass == null || now != glass) {
                original = now;
                glass = new Glass(this, base(now, scrim));
                scrim.setBackground(glass);
            }
            if (!GlassVideoBlur.supported()) return;
            List<View> under = under(scrim);
            int next = under.size();
            boolean dirty = false;
            for (View behind : under) {
                next = 31 * next + System.identityHashCode(behind) + 7 * GlassVideoBlur.boundsInWindow(behind).hashCode();
                dirty |= behind.isDirty();
            }
            if (next == mark && !dirty) return;
            mark = next;
            redraws++;
            scrim.invalidate();
        }

        /** The messages, the notices and the wallpaper the bar sits over, in the order they're drawn. */
        private List<View> under(View scrim) {
            box.set(0, 0, scrim.getWidth(), scrim.getHeight());
            if (box.isEmpty() || !GlassVideoBlur.windowToPill(scrim, box, toBar, inWindow)) return Collections.emptyList();
            return GlassVideoBlur.viewsBehind(scrim, inWindow);
        }

        private void giveBack(View scrim) {
            if (glass != null && scrim.getBackground() == glass) scrim.setBackground(original);
            glass = null;
            original = null;
            mark = 0;
        }
    }

    /** What the bar draws in place of TikTok's fade. */
    static final class Glass extends Drawable {
        private final Bar bar;
        final int base;
        private final Paint tint = new Paint();
        private final Paint fade = new Paint();
        private GlassVideoBlur.Painter painter;

        Glass(Bar bar, int base) {
            this.bar = bar;
            this.base = base;
            fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            View view = bar.view.get();
            float room = Math.min(bounds.height() / 2f, FADE_DP * (view == null ? 1f : GlassSheets.density(view)));
            fade.setShader(bar.title
                    ? new LinearGradient(0f, bounds.bottom - room, 0f, bounds.bottom, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                    : new LinearGradient(0f, bounds.top, 0f, bounds.top + room, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            View view = bar.view.get();
            if (bounds.isEmpty() || view == null) return;
            int layer = canvas.saveLayer(bounds.left, bounds.top, bounds.right, bounds.bottom, null);
            boolean blurred = false;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
                    List<View> under = bar.under(view);
                    if (!under.isEmpty()) {
                        // The plain color first, so a chat with no wallpaper doesn't show through sharp.
                        canvas.drawColor(base);
                        if (painter == null) painter = new GlassVideoBlur.Painter();
                        float density = GlassSheets.density(view);
                        painter.draw(canvas, null, bounds, 0f, BLUR_DP * density, false, density, under, bar.toBar, null, false);
                        blurred = true;
                    }
                }
                tint.setColor(base & 0x00FFFFFF | tintAlpha(blurred) << 24);
                canvas.drawRect(bounds, tint);
                canvas.drawRect(bounds, fade);
            } finally {
                canvas.restoreToCount(layer);
            }
        }

        static int tintAlpha(boolean blurred) {
            return Math.round(255f * GlassSheets.share(blurred, Settings.GLASS_OPACITY.get()));
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
