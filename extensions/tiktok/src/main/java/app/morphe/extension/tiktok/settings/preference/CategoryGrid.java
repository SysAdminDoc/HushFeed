/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * The grid follows HushGram's CategoryGrid (SysAdminDoc/HushGram, from SysAdminDoc/Hushfacebook),
 * the shared settings look of the Hush packages.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.preference.Preference;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The categories as tiles in two columns (three in a list 600 dp wide or more), in place of
 * the rows on cards, when Show categories as a grid is picked. One row of the list holds the
 * whole grid. A tile shows the category's colored tile and its name, and a tap opens its page.
 * Beside an open page on a wide screen (#856) the open category's tile wears the accent's outline.
 */
@SuppressWarnings("deprecation")
final class CategoryGrid extends Preference {
    static final String KEY = "hushfeed_category_grid";
    /** Marks a tile's view, so a test can find it. */
    static final String TILE_TAG = "hushfeed_category_tile";

    /** The categories' rows, each standing for its tile: its title, glyph, color and tap. */
    interface Tiles {
        List<SettingsMenuPreference> tiles();
    }

    /** How wide, in dp, the list the grid sits in is: the screen's, or its pane's beside a page (#856). */
    interface Width {
        int dp();
    }

    private final Tiles source;
    private final Width width;

    CategoryGrid(Context context, Tiles source, Width width) {
        super(context);
        this.source = source;
        this.width = width;
        setKey(KEY);
        setPersistent(false);
        setSelectable(false);
    }

    /** Draws the tiles again: a title, a new-row dot or the look changed. */
    void refresh() {
        notifyChanged();
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        LinearLayout grid = new LinearLayout(getContext());
        grid.setOrientation(LinearLayout.VERTICAL);
        return grid;
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        LinearLayout grid = (LinearLayout) view;
        grid.removeAllViews();
        Context context = grid.getContext();
        List<SettingsMenuPreference> tiles = new ArrayList<>(source.tiles());
        int gap = SettingsUi.dp(context, 4);
        // Tiles on the cards' 18 dp side line, counting each tile's own 4 dp margin.
        int side = SettingsUi.dp(context, ScreenColors.CARD_SIDE_DP) - gap;
        grid.setPaddingRelative(side, gap, side, gap);
        int listWidth = width == null ? 0 : width.dp();
        if (listWidth <= 0) listWidth = context.getResources().getConfiguration().screenWidthDp;
        int columns = listWidth >= 600 ? 3 : 2;
        for (int start = 0; start < tiles.size(); start += columns) {
            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int column = 0; column < columns; column++) {
                int at = start + column;
                LinearLayout.LayoutParams room = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                room.setMargins(gap, gap, gap, gap);
                line.addView(at < tiles.size() ? tile(context, tiles.get(at)) : new View(context), room);
            }
            grid.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private View tile(Context context, SettingsMenuPreference category) {
        ScreenColors colors = ScreenColors.current();
        int pad = SettingsUi.dp(context, 14);
        LinearLayout tile = new LinearLayout(context);
        tile.setTag(TILE_TAG);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.START);
        tile.setPaddingRelative(pad, pad, pad, pad);
        tile.setMinimumHeight(SettingsUi.dp(context, 88));
        tile.setClickable(true);
        tile.setFocusable(true);
        boolean current = category.isCurrent();
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(current ? colors.currentCard() : colors.card);
        surface.setCornerRadius(SettingsUi.dp(context, ScreenColors.CARD_RADIUS_DP));
        surface.setStroke(SettingsUi.dp(context, current ? 2 : 1), current ? colors.accent : colors.outline);
        tile.setActivated(current);
        tile.setBackground(new RippleDrawable(ScreenColors.interactionRipple(colors.heading), surface, null));

        ImageView glyph = new ImageView(context);
        glyph.setImageDrawable(SettingsMenuPreference.lineIconDrawable(context, category.menuIcon()));
        glyph.setImageTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        int inset = SettingsUi.dp(context, CategoryTiles.GLYPH_INSET_DP);
        glyph.setPadding(inset, inset, inset, inset);
        glyph.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int color = category.pageColor() != 0 ? category.pageColor() : colors.heading;
        glyph.setBackground(CategoryTiles.tile(context, color));
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = SettingsUi.dp(context, CategoryTiles.TILE_DP);
        tile.addView(glyph, new LinearLayout.LayoutParams(size, size));

        TextView title = new TextView(context);
        title.setId(android.R.id.title);
        title.setText(category.getTitle());
        title.setTextColor(colors.title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleRoom = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleRoom.topMargin = SettingsUi.dp(context, 10);
        tile.addView(title, titleRoom);
        NewSettingDots.paint(tile, category, SettingsUi.accent());

        tile.setOnClickListener(tapped -> {
            OnPreferenceClickListener open = category.getOnPreferenceClickListener();
            if (open != null) open.onPreferenceClick(category);
        });
        tile.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
                CharSequence said = title.getContentDescription();
                info.setContentDescription(TextUtils.isEmpty(said) ? category.getTitle() : said);
                if (current) info.setSelected(true);
            }
        });
        return tile;
    }
}
