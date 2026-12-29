/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * The tile sizes and colours follow HushGram's CategoryTiles (SysAdminDoc/HushGram), the shared
 * settings look of the Hush packages.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/**
 * The coloured tiles the grid view's categories wear: a rounded square per category with its
 * glyph in white over it. The list's rows lead with the glyph alone, in grey, since HushGram's
 * 2026-12-28 redesign. The glyph says nothing the title doesn't, so a screen reader skips the tile.
 */
public final class CategoryTiles {
    /** A tile, and how far its glyph sits in from the tile's edge. */
    public static final int TILE_DP = 30;
    public static final int GLYPH_INSET_DP = 6;
    public static final int RADIUS_DP = 8;

    public static final int INDIGO = 0xFF6C6AE8;
    public static final int PURPLE = 0xFFB661E1;
    public static final int GREEN = 0xFF46CC68;
    public static final int CYAN = 0xFF44B4E8;
    public static final int TEAL = 0xFF42B7CC;
    public static final int PINK = 0xFFFF4064;
    public static final int RED = 0xFFFF4C42;
    public static final int ORANGE = 0xFFFF9E17;
    public static final int GREY = 0xFF98989C;

    private CategoryTiles() {
    }

    /** A rounded square of [color] with [radiusDp] corners, as big as the view it's drawn behind. */
    public static Drawable tile(Context context, int color, int radiusDp) {
        GradientDrawable tile = new GradientDrawable();
        tile.setColor(color);
        tile.setCornerRadius(radiusDp * context.getResources().getDisplayMetrics().density);
        return tile;
    }

    /** A row's tile. */
    public static Drawable tile(Context context, int color) {
        return tile(context, color, RADIUS_DP);
    }
}
