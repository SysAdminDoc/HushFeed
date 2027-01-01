/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Glass Stories pill (#409): the "N Stories" pill under the Following tab drawn as the bottom
 * bar's liquid glass, with round ends, in place of TikTok's flat gray. On Android 12 and newer the
 * video behind it is read back and blurred into it the way the bar's glass does it
 * ({@link GlassVideoBlur}); below that, or until a strip has been read, it is the plain glass.
 *
 * <p>TikTok paints the pill (the overlay pass's Following story target, a FrameLayout) with one
 * GradientDrawable, 15% black with a hairline (Login2, 47.9.2). The pass hands each pill it finds
 * to {@link #apply}, which swaps that background for {@link Glass} and puts TikTok's own back once
 * the switch is off or Hushfeed is paused. A background TikTok set since is never overwritten.
 */
final class StoriesPillGlass {
    /** Pills this class gave glass, with the background each had. Package-private for tests. */
    static final Map<View, Drawable> ORIGINALS = new WeakHashMap<>();

    private StoriesPillGlass() {
    }

    /** True while the switch is on and Hushfeed isn't paused. */
    static boolean wanted() {
        return Settings.GLASS_STORIES_PILL.get();
    }

    /** True while a pill holds the glass, so the pass keeps running to put TikTok's back. */
    static boolean holdsAny() {
        return !ORIGINALS.isEmpty();
    }

    /**
     * Gives {@code pill} the glass, or puts back the background it had. A pill with no background
     * of its own is a layout this wasn't written for, and keeps TikTok's look.
     */
    static void apply(View pill, boolean glass) {
        apply(pill, glass, Settings.GLASS_STORIES_PILL);
    }

    static void apply(View pill, boolean glass, BooleanSetting toggle) {
        if (pill == null) return;
        Drawable current = pill.getBackground();
        if (glass) {
            if (current instanceof Glass) {
                ((Glass) current).follow(pill);
                return;
            }
            if (current == null && toggle == Settings.GLASS_STORIES_PILL) return;
            ORIGINALS.put(pill, current);
            pill.setBackground(new Glass(pill.getResources().getDisplayMetrics().density, toggle));
            return;
        }
        if (!ORIGINALS.containsKey(pill)) return;
        Drawable original = ORIGINALS.remove(pill);
        if (current instanceof Glass ours) {
            ours.release();
            pill.setBackground(original);
        }
    }

    /** The pill's glass: the blurred video behind it where there is one, the glass over that. */
    static final class Glass extends Drawable {
        /** Null below Android 12, where only the plain glass is drawn. */
        final GlassVideoBlur blur;
        private final SeeThroughBottomBar.GlassPill pill;
        private final float density;
        /** True for the feed's top bar, which gets a pane behind its tabs and one behind each button (#866). */
        private final boolean topBar;
        /** True for the progress bar, whose glass is a tube along its line (#866). */
        private final boolean seekbar;
        /** True for the buttons beside a video, which get a pane as tall as the ones on show (#732). */
        private final boolean column;
        private final Path clip = new Path();
        private final RectF box = new RectF();
        /** The panes last drawn, empty for one over the whole background. */
        private List<Rect> panes = Collections.emptyList();

        Glass(float density, BooleanSetting toggle) {
            this.density = density;
            topBar = toggle == Settings.GLASS_FEED_TABS;
            seekbar = toggle == Settings.GLASS_SEEKBAR;
            column = toggle == Settings.GLASS_VIDEO_BUTTONS;
            pill = new SeeThroughBottomBar.GlassPill(density, false);
            blur = GlassVideoBlur.supported()
                    ? new GlassVideoBlur(density, this, toggle, false)
                    : null;
        }

        /** The bar laid out again: draws it anew when a tab, a button or the line came, went or moved. */
        void follow(View bar) {
            if ((topBar || seekbar || column) && !panesOf(bar).equals(panes)) invalidateSelf();
        }

        private List<Rect> panesOf(View bar) {
            if (bar == null) return Collections.emptyList();
            if (topBar) return GlassTopBar.panes(bar, density);
            if (column) return GlassButtonColumn.panes(bar, density);
            return seekbar ? GlassSeekbar.panes(bar, density) : Collections.emptyList();
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            pill.setBounds(bounds);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            Callback callback = getCallback();
            View bar = callback instanceof View ? (View) callback : null;
            panes = panesOf(bar);
            // No line to run along, or no button: glass the size of the whole frame would be worse than none.
            if ((seekbar || column) && panes.isEmpty()) return;
            if (panes.isEmpty()) {
                if (blur != null && bar != null) blur.drawBehind(canvas, bar, bounds, bounds.height() / 2f);
                pill.setBounds(bounds);
                pill.draw(canvas);
                return;
            }
            if (blur != null) {
                // One blurred picture of what's behind the bar, seen through the panes only.
                clip.rewind();
                for (Rect pane : panes) {
                    box.set(pane);
                    clip.addRoundRect(box, box.height() / 2f, box.height() / 2f, Path.Direction.CW);
                }
                int saved = canvas.save();
                canvas.clipPath(clip);
                blur.drawBehind(canvas, bar, bounds, 0f);
                canvas.restoreToCount(saved);
            }
            for (Rect pane : panes) {
                pill.setBounds(pane);
                pill.draw(canvas);
            }
        }

        /** Lets go of the picture of the video, for a view the glass is taken off. */
        void release() {
            if (blur != null) blur.release();
        }

        /** The panes last drawn, for the tests. */
        List<Rect> panes() {
            return panes;
        }

        @Override
        public void setAlpha(int alpha) {
            pill.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return pill.getAlpha();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            pill.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
