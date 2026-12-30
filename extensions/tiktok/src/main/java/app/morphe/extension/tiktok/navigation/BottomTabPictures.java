/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;

/** TikTok's own pictures of its bottom tabs in each of the sets {@link BottomTabIcons} picks from. */
final class BottomTabPictures {
    /** What the two newer sets call each tab. */
    private static final Map<String, String> NAMES = new HashMap<>();

    static {
        NAMES.put(BottomNavigationTabOptions.HOME, "home");
        NAMES.put(BottomNavigationTabOptions.FRIENDS, "friends");
        NAMES.put(DiscoverTab.FILTER_KEY, "discover");
        NAMES.put(DiscoverTab.COMMUNITY_FILTER_KEY, "explore");
        NAMES.put(BottomNavigationTabOptions.MALL, "bag");
        NAMES.put(BottomNavigationTabOptions.PUBLISH, "color_create");
        NAMES.put(BottomNavigationTabOptions.INBOX, "inbox");
        NAMES.put(BottomNavigationTabOptions.PROFILE, "profile");
    }

    private BottomTabPictures() {
    }

    /** The pictures TikTok's code loads for its tabs. The patch writes the body. */
    private static String loadedByTikTok() {
        return loadedForTests;
    }

    /** Stands in for the patched body in a test. */
    static String loadedForTests = "";

    /**
     * The file of {@code key}'s icon in one of the newer sets, or null without one.
     *
     * @param open whether it's the tab that's open, which most sets fill in.
     */
    @Nullable
    static String file(String key, String style, boolean open, boolean dark) {
        String name = NAMES.get(key);
        if (name == null || !BottomTabIcons.NEW_STYLE_1.equals(style) && !BottomTabIcons.NEW_STYLE_2.equals(style)) return null;
        // Create stands out from the bar: a light one is for a dark screen.
        if (BottomNavigationTabOptions.PUBLISH.equals(key)) return "icon_bitmap_exp_02_icon_" + name + (dark ? "_light" : "_dark");
        // New style 2 fills in the open tab with style 1's picture.
        String set = open || BottomTabIcons.NEW_STYLE_1.equals(style) ? "02" : "05";
        return "icon_bitmap_exp_" + set + "_icon_" + name + (open ? "_fill" : "") + (dark ? "_dark" : "_light");
    }

    /** {@code key}'s picture in the original set, or 0. Its name changes with every build, so a newer set's file finds it. */
    static int original(Resources resources, String app, String key, boolean open, boolean dark) {
        String newer = file(key, BottomTabIcons.NEW_STYLE_1, false, false);
        int known = newer == null ? 0 : resources.getIdentifier(newer, "raw", app);
        if (known == 0) return 0;
        for (String line : loadedByTikTok().split(";")) {
            List<String> ids = Arrays.asList(line.split(","));
            if (!ids.contains(String.valueOf(known))) continue;
            int first = Integer.parseInt(ids.get(0));
            int second = Integer.parseInt(ids.get(1));
            // The newer sets are raw files.
            if (!"drawable".equals(resources.getResourceTypeName(first))
                    || !"drawable".equals(resources.getResourceTypeName(second))) continue;
            return (BottomNavigationTabOptions.PUBLISH.equals(key) ? dark : open) ? second : first;
        }
        return 0;
    }

    /** {@code key}'s icon in {@code style}, or null when this build doesn't have it. */
    @Nullable
    static Drawable of(Context context, String key, String style, boolean open, boolean dark, int color) {
        try {
            Resources resources = context.getResources();
            String app = context.getPackageName();
            String file = file(key, style, open, dark);
            int id = file != null ? resources.getIdentifier(file, "raw", app)
                    : BottomTabIcons.ORIGINAL.equals(style) ? original(resources, app, key, open, dark) : 0;
            if (id == 0) return null;
            Drawable picture = resources.getDrawable(id, context.getTheme());
            if (!(picture instanceof BitmapDrawable)) return null;
            boolean oneColor = BottomTabIcons.ORIGINAL.equals(style) && !BottomNavigationTabOptions.PUBLISH.equals(key);
            return trimmed(context, ((BitmapDrawable) picture).getBitmap(), oneColor ? color : null);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not load a bottom tab's icon", error);
            return null;
        }
    }

    /** {@code image} without the empty edge the sets leave at different widths, in {@code color} unless it's null. */
    static Drawable trimmed(Context context, Bitmap image, @Nullable Integer color) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixels(pixels, 0, width, 0, 0, width, height);
        Rect drawn = new Rect(width, height, 0, 0);
        for (int i = 0; i < pixels.length; i++) {
            if (pixels[i] >>> 24 < 16) continue;
            int x = i % width;
            int y = i / width;
            drawn.set(Math.min(drawn.left, x), Math.min(drawn.top, y), Math.max(drawn.right, x + 1), Math.max(drawn.bottom, y + 1));
        }
        Bitmap square = image;
        if (drawn.width() > 0 && drawn.height() > 0) {
            int side = Math.max(drawn.width(), drawn.height()) * 10 / 9;
            square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            Rect place = new Rect(0, 0, drawn.width(), drawn.height());
            place.offset((side - drawn.width()) / 2, (side - drawn.height()) / 2);
            // Pixel for pixel. A canvas scales a picture of another density, and the newer sets are at 160 dpi.
            new Canvas(square).drawBitmap(image, drawn, place, null);
        }
        Drawable trimmed = new BitmapDrawable(context.getResources(), square);
        if (color != null) trimmed.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        return trimmed;
    }
}
