/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.widget.ImageView;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;

import app.morphe.extension.shared.Logger;

/**
 * Like, Comment, Save and Share on the feed drawn as outlines (#760). TikTok ships the outlines
 * itself, the raw {@code icon_color_*_shadow_alt_3} pictures nothing on the feed loads, at the
 * size and with the shadow of the solid ones. An outline is drawn over the button's view while
 * {@link FeedButtonColors} clears the solid picture under it. The view's own drawable is never
 * replaced: Like is a Lottie view, and handing it a drawable cancels an animation being loaded.
 */
final class RailOutlineIcons {
    /** Which outline each button of VideoOverlayHider's rail takes, by its index. Null has none. */
    private static final String[] RAW_NAMES = {
            null, "icon_color_like_shadow_alt_3", "icon_color_comment_shadow_alt_3",
            "icon_color_bookmark_shadow_alt_3", null, "icon_color_share_shadow_alt_3",
    };
    /**
     * What the resource name of Comment's and Share's own picture holds. Share swaps its arrow
     * for an app's logo or three dots at times, and those have to stay what they are.
     */
    private static final String[] OWN_NAMES = {null, null, "comment", null, null, "share"};

    private static final Bitmap[] PICTURES = new Bitmap[RAW_NAMES.length];
    private static final boolean[] MISSING = new boolean[RAW_NAMES.length];

    /** TikTok's icon drawable keeps the resource it was made from in a field R8 left the name of. */
    private static Class<?> iconClass;
    private static Field iconRes;

    private RailOutlineIcons() {}

    static boolean has(int button) {
        return button > 0 && button < RAW_NAMES.length && RAW_NAMES[button] != null;
    }

    /**
     * Whether {@code drawable} is the button's usual picture. Like and Save pick theirs from a
     * state list, and an animation takes its place while it plays. Comment and Share have one icon
     * each, told by the name of the resource it was made from.
     */
    static boolean stock(ImageView view, Drawable drawable, int button) {
        if (drawable == null || !has(button)) return false;
        String own = OWN_NAMES[button];
        if (own == null) return drawable instanceof StateListDrawable;
        String name = nameOf(view.getResources(), drawable);
        return name != null && name.contains(own);
    }

    private static String nameOf(Resources resources, Drawable drawable) {
        if (!isIcon(drawable)) return null;
        try {
            int id = iconRes.getInt(drawable);
            return id == 0 ? null : resources.getResourceEntryName(id);
        } catch (IllegalAccessException | Resources.NotFoundException ignored) {
            return null;
        }
    }

    /** Whether {@code drawable} is one of TikTok's icons, drawn from a resource in a color it's told. */
    static boolean isIcon(Drawable drawable) {
        if (drawable == null) return false;
        if (iconClass != drawable.getClass()) {
            iconClass = drawable.getClass();
            iconRes = null;
            try {
                iconRes = iconClass.getField("iconRes");
            } catch (NoSuchFieldException ignored) {
            }
        }
        return iconRes != null;
    }

    /** The button's outline, read once, or null on a TikTok without it. */
    static Bitmap picture(ImageView view, int button) {
        Bitmap picture = PICTURES[button];
        if (picture != null || MISSING[button]) return picture;
        String name = RAW_NAMES[button];
        Resources resources = view.getResources();
        int id = resources.getIdentifier(name, "raw", view.getContext().getPackageName());
        if (id != 0) {
            try (InputStream in = resources.openRawResource(id)) {
                picture = BitmapFactory.decodeStream(in);
            } catch (Throwable ex) {
                Logger.printException(() -> "Could not read " + name, ex);
            }
        }
        if (picture == null) {
            MISSING[button] = true;
            Logger.printInfo(() -> "Outlined feed buttons: this TikTok has no " + name);
        }
        PICTURES[button] = picture;
        return picture;
    }

    static void pictureForTests(int button, Bitmap picture) {
        PICTURES[button] = picture;
        MISSING[button] = false;
    }

    /** A view's foreground: the outline, exactly where the view draws its own picture. */
    static final class Over extends Drawable {
        final Bitmap picture;
        private final WeakReference<ImageView> image;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

        Over(ImageView image, Bitmap picture) {
            this.image = new WeakReference<>(image);
            this.picture = picture;
        }

        @Override public void draw(Canvas canvas) {
            ImageView view = image.get();
            Drawable own = view == null ? null : view.getDrawable();
            if (own == null) return;
            int saved = canvas.save();
            canvas.translate(view.getPaddingLeft(), view.getPaddingTop());
            canvas.concat(view.getImageMatrix());
            canvas.drawBitmap(picture, null, own.getBounds(), paint);
            canvas.restoreToCount(saved);
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public void setColorFilter(ColorFilter filter) {
            if (paint.getColorFilter() == filter) return;
            paint.setColorFilter(filter);
            invalidateSelf();
        }

        @Override public ColorFilter getColorFilter() {
            return paint.getColorFilter();
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
