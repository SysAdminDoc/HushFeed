/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;

import app.morphe.extension.shared.Logger;

/** Reads the picture an ImageView shows, all of it or the part inside a frame on screen (#765). */
final class ScreenPicture {
    /** A frame with a side under this many pixels holds nothing to read, so the whole picture goes. */
    private static final int SMALLEST_SIDE = 8;

    interface Reader {
        /** @param picture null when it couldn't be read. On the main thread. */
        void read(Bitmap picture);
    }

    /** Copies part of the window as the phone drew it. */
    interface WindowReader {
        void read(Window window, Rect part, Reader reader);
    }

    /** PixelCopy on a phone; a test stands in its own. */
    static WindowReader windowReader = ScreenPicture::copyWindow;

    private ScreenPicture() {
    }

    /**
     * The picture a photo post shows at ({@code x}, {@code y}) in the window: the front one of the
     * ImageViews there that are at least half as wide and a sixth as tall as {@code root}. A shade
     * drawn over the photo is an ImageView too, so a plain color or gradient doesn't count.
     */
    static ImageView at(View root, int x, int y) {
        return at(root, x, y, root.getWidth() / 2, root.getHeight() / 6, new Rect());
    }

    private static ImageView at(View view, int x, int y, int wide, int tall, Rect bounds) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return null;
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                ImageView found = at(group.getChildAt(i), x, y, wide, tall, bounds);
                if (found != null) return found;
            }
            return null;
        }
        if (!(view instanceof ImageView image) || !isPicture(image.getDrawable())) return null;
        return image.getGlobalVisibleRect(bounds) && bounds.contains(x, y)
                && bounds.width() >= wide && bounds.height() >= tall ? image : null;
    }

    private static boolean isPicture(Drawable drawable) {
        return drawable != null && !(drawable instanceof ColorDrawable) && !(drawable instanceof GradientDrawable);
    }

    /**
     * Reads {@code view}'s picture, or what of it shows inside {@code frame}, a rectangle in
     * screen coordinates. The picture itself goes first, since it's sharper than the screen; one
     * that isn't a plain bitmap is drawn at the size it shows, and one that can't be drawn (it
     * lives in the GPU's memory) is copied off the window.
     */
    static void read(Activity activity, ImageView view, Rect frame, Reader reader) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        float[] scale = scaleOf(view);
        RectF part = frame == null ? null : new RectF(
                (frame.left - at[0]) / scale[0], (frame.top - at[1]) / scale[1],
                (frame.right - at[0]) / scale[0], (frame.bottom - at[1]) / scale[1]);
        try {
            Bitmap picture = ofBitmap(view, part);
            if (picture == null) picture = drawn(view, part);
            if (picture != null) {
                reader.read(picture);
                return;
            }
        } catch (RuntimeException | OutOfMemoryError refused) {
            Logger.printInfo(() -> "The picture couldn't be read itself: " + refused);
        }
        Rect window = new Rect();
        if (!view.getGlobalVisibleRect(window)) {
            reader.read(null);
            return;
        }
        if (frame != null) {
            int[] inWindow = new int[2];
            view.getLocationInWindow(inWindow);
            Rect wanted = new Rect(frame);
            wanted.offset(inWindow[0] - at[0], inWindow[1] - at[1]);
            if (wanted.intersect(window) && bigEnough(wanted)) window = wanted;
        }
        windowReader.read(activity.getWindow(), window, reader);
    }

    private static Bitmap ofBitmap(ImageView view, RectF part) {
        if (!(view.getDrawable() instanceof BitmapDrawable drawable)) return null;
        Bitmap bitmap = drawable.getBitmap();
        if (bitmap == null || bitmap.isRecycled()) return null;
        Rect crop = part == null ? null : inBitmap(part, view.getPaddingLeft() - view.getScrollX(),
                view.getPaddingTop() - view.getScrollY(), view.getImageMatrix(),
                drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight(), bitmap.getWidth(), bitmap.getHeight());
        Bitmap cut = crop == null ? bitmap
                : Bitmap.createBitmap(bitmap, crop.left, crop.top, crop.width(), crop.height());
        return cut.getConfig() == Bitmap.Config.ARGB_8888 ? cut : cut.copy(Bitmap.Config.ARGB_8888, false);
    }

    /**
     * {@code part} of the view as a rectangle of the bitmap the view shows, or null when it holds
     * none of it. The matrix maps the drawable to the view, and a drawable is the bitmap at the
     * screen's density, not always pixel for pixel.
     */
    static Rect inBitmap(RectF part, int left, int top, Matrix matrix, int drawableWidth, int drawableHeight,
            int bitmapWidth, int bitmapHeight) {
        Matrix back = new Matrix();
        if (drawableWidth <= 0 || drawableHeight <= 0 || !matrix.invert(back)) return null;
        RectF shown = new RectF(part);
        shown.offset(-left, -top);
        back.mapRect(shown);
        float across = (float) bitmapWidth / drawableWidth;
        float down = (float) bitmapHeight / drawableHeight;
        Rect crop = new Rect(Math.round(shown.left * across), Math.round(shown.top * down),
                Math.round(shown.right * across), Math.round(shown.bottom * down));
        return crop.intersect(0, 0, bitmapWidth, bitmapHeight) && bigEnough(crop) ? crop : null;
    }

    private static Bitmap drawn(ImageView view, RectF part) {
        Rect crop = new Rect(0, 0, view.getWidth(), view.getHeight());
        if (part != null) {
            Rect wanted = new Rect();
            part.roundOut(wanted);
            if (wanted.intersect(crop) && bigEnough(wanted)) crop = wanted;
        }
        if (crop.isEmpty()) return null;
        Bitmap picture = Bitmap.createBitmap(crop.width(), crop.height(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(picture);
        canvas.translate(-crop.left, -crop.top);
        view.draw(canvas);
        return picture;
    }

    private static boolean bigEnough(Rect rect) {
        return rect.width() >= SMALLEST_SIDE && rect.height() >= SMALLEST_SIDE;
    }

    /** How much the view and the views it's in are scaled on screen. */
    private static float[] scaleOf(View view) {
        float[] scale = {1f, 1f};
        for (Object at = view; at instanceof View v; at = v.getParent()) {
            if (v.getScaleX() > 0f) scale[0] *= v.getScaleX();
            if (v.getScaleY() > 0f) scale[1] *= v.getScaleY();
        }
        return scale;
    }

    private static void copyWindow(Window window, Rect part, Reader reader) {
        if (Build.VERSION.SDK_INT < 26 || window == null || part.isEmpty()) {
            reader.read(null);
            return;
        }
        try {
            Bitmap picture = Bitmap.createBitmap(part.width(), part.height(), Bitmap.Config.ARGB_8888);
            PixelCopy.request(window, part, picture,
                    result -> reader.read(result == PixelCopy.SUCCESS ? picture : null),
                    new Handler(Looper.getMainLooper()));
        } catch (RuntimeException | OutOfMemoryError refused) {
            Logger.printInfo(() -> "The window couldn't be read: " + refused);
            reader.read(null);
        }
    }
}
