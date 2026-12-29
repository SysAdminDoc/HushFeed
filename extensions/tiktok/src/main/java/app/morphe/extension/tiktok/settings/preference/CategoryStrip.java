/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * The chips follow HushGram's category strip (SysAdminDoc/HushGram, SettingsDialog.categoryStrip),
 * the shared settings look of the Hush packages.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The row of tabs at the top of an open category's page, one per category by its name. The page
 * showing is underlined, and a tap on another switches to it in place. The strip sits on the
 * page's own background, and its pinned copy has a half-dp hairline under it, so rows scroll away
 * beneath it.
 */
final class CategoryStrip {
    /** Tags the strip, and each chip with its category's key, for tests and for scrolling to it. */
    static final String TAG = "hushfeed_category_strip";
    /** Tags the pinned copy's hairline. */
    static final String HAIRLINE_TAG = "hushfeed_category_strip_hairline";

    static final class Chip {
        final String key;
        final String title;
        final boolean current;
        final Runnable open;

        Chip(String key, String title, boolean current, Runnable open) {
            this.key = key;
            this.title = title;
            this.current = current;
            this.open = open;
        }
    }

    private CategoryStrip() {
    }

    /**
     * The chips as a row of the page, right under Search (Search, then the chips), on the page's
     * background. The pinned copy over the list takes their place once this row scrolls away.
     */
    @SuppressWarnings("deprecation")
    static final class Row extends android.preference.Preference {
        static final String KEY = "hushfeed_category_chips";

        /** The chips to show now, asked on each bind so a chip tap outlines the new page. */
        interface Source {
            List<Chip> chips();
        }

        private final Source source;

        Row(Context context, Source source) {
            super(context);
            this.source = source;
            setKey(KEY);
            setPersistent(false);
            setSelectable(false);
            // Right after the search (-900), before any page's own rows.
            setOrder(-899);
        }

        /** Draws the chips again, for a page that opened or changed. */
        void refresh() {
            notifyChanged();
        }

        @Override
        protected View onCreateView(ViewGroup parent) {
            return new android.widget.FrameLayout(getContext());
        }

        @Override
        protected void onBindView(View view) {
            super.onBindView(view);
            android.widget.FrameLayout holder = (android.widget.FrameLayout) view;
            holder.removeAllViews();
            List<Chip> chips = source.chips();
            if (chips.isEmpty()) return;
            holder.addView(build(getContext(), chips, false), new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** A tab's height, the room either side of its name, and its underline's thickness. */
    static final int TAB_HEIGHT_DP = 48;
    static final int TAB_SIDE_DP = 16;
    static final int UNDERLINE_DP = 2;
    static final int TAB_SP = 15;

    /**
     * The strip: [pinned] for the copy laid over the list's top, which ends in a hairline so rows
     * scrolling under it have an edge; the row at the page's top has none.
     */
    static View build(Context context, List<Chip> chips, boolean pinned) {
        ScreenColors colors = ScreenColors.current();
        LinearLayout strip = new LinearLayout(context);
        strip.setOrientation(LinearLayout.VERTICAL);
        strip.setTag(TAG);
        strip.setBackgroundColor(colors.background);

        HorizontalScrollView scroller = new HorizontalScrollView(context);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setClipToPadding(false);
        // A tab cut off at a screen edge fades out there, so it reads as "more this way" rather
        // than a stray piece of a word. Only an edge with more tabs past it fades.
        scroller.setHorizontalFadingEdgeEnabled(true);
        scroller.setFadingEdgeLength(SettingsUi.dp(context, 24));
        // The tabs' own side room lines their names up with the section labels under them.
        int side = SettingsUi.dp(context, ScreenColors.LABEL_SIDE_DP - TAB_SIDE_DP);
        scroller.setPaddingRelative(side, 0, side, 0);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        scroller.addView(row);
        View shown = null;
        for (Chip chip : chips) {
            View view = chip(context, colors, chip);
            row.addView(view);
            if (chip.current) shown = view;
        }
        strip.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (pinned) {
            View hairline = new View(context);
            hairline.setTag(HAIRLINE_TAG);
            hairline.setBackgroundColor(colors.divider);
            int half = Math.max(1, Math.round(context.getResources().getDisplayMetrics().density / 2f));
            strip.addView(hairline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, half));
        }

        // The page showing is in view when the strip arrives, wherever it sits in the row.
        View current = shown;
        if (current != null) scroller.post(() -> scroller.scrollTo(Math.max(0,
                current.getLeft() - SettingsUi.dp(context, ScreenColors.CARD_SIDE_DP)), 0));
        return strip;
    }

    /**
     * A tab (HushGram's 2026-12-28 redesign): the category's name alone, regular and grey, and the
     * open one's medium in the title colour over a 2 dp bar in the accent. No glyph, outline or
     * fill: a row of outlined chips with a glyph each was the busiest thing on the page.
     */
    private static View chip(Context context, ScreenColors colors, Chip chip) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTag(chip.key);
        view.setMinimumHeight(SettingsUi.dp(context, TAB_HEIGHT_DP));
        int side = SettingsUi.dp(context, TAB_SIDE_DP);
        view.setPaddingRelative(side, 0, side, 0);

        TextView name = new TextView(context);
        name.setText(chip.title);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, TAB_SP);
        name.setTextColor(chip.current ? colors.title : colors.summary);
        name.setSingleLine(true);
        name.setTypeface(Typeface.create(chip.current ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.addView(name);

        view.setBackground(new RippleDrawable(ScreenColors.interactionRipple(colors.heading),
                chip.current ? underline(colors.accent, side, context.getResources().getDisplayMetrics().density)
                        : null, new ColorDrawable(Color.WHITE)));
        view.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        view.setSelected(chip.current);
        view.setClickable(true);
        view.setFocusable(true);
        view.setContentDescription(chip.title);
        view.setOnClickListener(tapped -> {
            if (!chip.current && chip.open != null) chip.open.run();
        });
        return view;
    }

    /** The open tab's bar: [color] along the bottom, under the name and as wide as it. */
    static Drawable underline(int color, int side, float density) {
        LayerDrawable bar = new LayerDrawable(new Drawable[]{new ColorDrawable(color)});
        bar.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
        bar.setLayerHeight(0, Math.max(1, Math.round(UNDERLINE_DP * density)));
        bar.setLayerInsetRelative(0, side, 0, side, 0);
        return bar;
    }
}
