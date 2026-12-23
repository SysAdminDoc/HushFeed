/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.Nullable;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The "more" and "Hide" pieces of the creator's caption at the top of the comments (#792).
 *
 * <p>TikTok doesn't shorten the caption for them. The last line it shows runs on to the end of the
 * row, and "... 4d ago more" sits on top of it in a box of the sheet's own color, with a short fade
 * at its start. On a see-through comment sheet that box is a dark patch, and with only the box gone
 * the words would print over the caption's. So while the sheet is see-through the box is drawn as an
 * eraser instead: it takes the caption's letters away where it lies, the fade included, and leaves
 * nothing of its own. The row they share draws in a layer of its own for that, so nothing under the
 * row is erased with them.
 *
 * <p>On a solid sheet, and on a row that left the comments, TikTok's own box is back.
 */
public final class CommentCaptionToggle {
    /** How many levels under the piece hold its backgrounds: the fade and the box, one level down. */
    private static final int MAX_DEPTH = 3;

    private static final Map<View, Toggle> TOGGLES = new WeakHashMap<>();

    private CommentCaptionToggle() {
    }

    /** From the caption row's constructor, with the view that holds "more" or "Hide" and its box. */
    public static void toggleCreated(@Nullable View view) {
        try {
            if (view == null || TOGGLES.containsKey(view)) return;
            HookStatus.bound(GlassSheets.FAMILY, "comment caption");
            Toggle toggle = new Toggle(view);
            TOGGLES.put(view, toggle);
            view.addOnAttachStateChangeListener(toggle);
            if (view.isAttachedToWindow()) toggle.sync(true);
        } catch (RuntimeException failure) {
            HookStatus.threw(GlassSheets.FAMILY, "comment caption", failure);
        }
    }

    /** Looks at every caption again, after a comment sheet turned see-through or solid. */
    static void sync() {
        if (TOGGLES.isEmpty()) return;
        for (Toggle toggle : new ArrayList<>(TOGGLES.values())) {
            View view = toggle.view.get();
            if (view != null) toggle.sync(view.isAttachedToWindow());
        }
    }

    /** Whether {@code view} is one of the pieces, whose box this class looks after. */
    static boolean holds(View view) {
        return !TOGGLES.isEmpty() && TOGGLES.containsKey(view);
    }

    /** Test seam: forgets every caption. */
    static void resetForTests() {
        TOGGLES.clear();
    }

    private static final class Toggle implements View.OnAttachStateChangeListener {
        final WeakReference<View> view;
        /** The row whose layer this put on, or null while there's none. */
        @Nullable private WeakReference<View> layered;
        private boolean failed;

        Toggle(View view) {
            this.view = new WeakReference<>(view);
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            sync(true);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            sync(false);
        }

        void sync(boolean attached) {
            View toggle = view.get();
            if (toggle == null || failed) return;
            try {
                if (attached && GlassSheets.overSeeThroughComments(toggle)) clear(toggle);
                else giveBack(toggle);
            } catch (RuntimeException failure) {
                failed = true;
                HookStatus.threw(GlassSheets.FAMILY, "comment caption", failure);
                Logger.printException(() -> "Glass sheets: could not clear the box in the comments' caption", failure);
            }
        }

        private void clear(View toggle) {
            if (!(toggle.getParent() instanceof View)) return;
            View row = (View) toggle.getParent();
            // An opened caption can be taller than a layer can be. It has "Hide" on a line of its
            // own then, so with no layer the box is left out and there's nothing under it to erase.
            boolean fits = row.getHeight() <= row.getResources().getDisplayMetrics().heightPixels;
            if (!fits) {
                dropLayer();
            } else if (row.getLayerType() == View.LAYER_TYPE_NONE) {
                row.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                layered = new WeakReference<>(row);
            }
            swap(toggle, row, 0);
        }

        private void giveBack(View toggle) {
            swap(toggle, null, 0);
            dropLayer();
        }

        private void dropLayer() {
            View row = layered == null ? null : layered.get();
            layered = null;
            if (row != null && row.getLayerType() == View.LAYER_TYPE_HARDWARE) {
                row.setLayerType(View.LAYER_TYPE_NONE, null);
            }
        }

        /** Every box from {@code view} down as an eraser of {@code row}, or TikTok's own again for null. */
        private static void swap(View view, @Nullable View row, int depth) {
            Drawable box = view.getBackground();
            if (row == null) {
                if (box instanceof Eraser) view.setBackground(((Eraser) box).getDrawable());
            } else if (!(box instanceof Eraser) && (box instanceof GradientDrawable || GlassSheets.solid(box) != null)) {
                view.setBackground(new Eraser(box, row));
            }
            if (!(view instanceof ViewGroup) || depth >= MAX_DEPTH) return;
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) swap(group.getChildAt(i), row, depth + 1);
        }
    }

    /** Takes away what the row drew where TikTok's box would cover it, as much as the box covers it. */
    static final class Eraser extends DrawableWrapper {
        private final WeakReference<View> row;
        private final Paint erase = new Paint();

        Eraser(Drawable box, View row) {
            super(box);
            this.row = new WeakReference<>(row);
            erase.setColor(Color.BLACK);
            erase.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        }

        @Override
        public void draw(Canvas canvas) {
            View row = this.row.get();
            Drawable box = getDrawable();
            // With no layer this would cut through the sheet and the video under it as well.
            if (box == null || row == null || row.getLayerType() == View.LAYER_TYPE_NONE) return;
            Rect at = getBounds();
            if (box instanceof ColorDrawable) {
                canvas.drawRect(at, erase);
                return;
            }
            int saved = canvas.saveLayer(at.left, at.top, at.right, at.bottom, erase);
            box.draw(canvas);
            canvas.restoreToCount(saved);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
