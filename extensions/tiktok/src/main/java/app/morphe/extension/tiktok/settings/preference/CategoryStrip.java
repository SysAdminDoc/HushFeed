/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * The chips follow HushGram's category strip (SysAdminDoc/HushGram, SettingsDialog.categoryStrip),
 * the shared settings look of the Hush packages.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The row of chips pinned over an open category's page, one per category with its glyph and name.
 * The page showing wears an outline, and a tap on another switches to it in place. The strip sits
 * on the page's own background with a half-dp hairline under it, so rows scroll away beneath it.
 */
final class CategoryStrip {
    /** Tags the strip, and each chip with its category's key, for tests and for scrolling to it. */
    static final String TAG = "hushfeed_category_strip";
    /** Tags the pinned copy's hairline. */
    static final String HAIRLINE_TAG = "hushfeed_category_strip_hairline";

    static final class Chip {
        final String key;
        final String title;
        final SettingsMenuPreference.Icon icon;
        final boolean current;
        final Runnable open;

        Chip(String key, String title, SettingsMenuPreference.Icon icon, boolean current, Runnable open) {
            this.key = key;
            this.title = title;
            this.icon = icon;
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

    /**
     * The strip: [pinned] for the copy laid over the list's top, which ends in a hairline so rows
     * scrolling under it have an edge; the row under Search has none.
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
        int side = SettingsUi.dp(context, ScreenColors.CARD_SIDE_DP);
        scroller.setPaddingRelative(side - SettingsUi.dp(context, 4), 0, side - SettingsUi.dp(context, 4), 0);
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
            hairline.setBackgroundColor(colors.outline);
            int half = Math.max(1, Math.round(context.getResources().getDisplayMetrics().density / 2f));
            strip.addView(hairline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, half));
        }

        // The page showing is in view when the strip arrives, wherever it sits in the row.
        View current = shown;
        if (current != null) scroller.post(() -> scroller.scrollTo(Math.max(0,
                current.getLeft() - SettingsUi.dp(context, ScreenColors.CARD_SIDE_DP)), 0));
        return strip;
    }

    private static View chip(Context context, ScreenColors colors, Chip chip) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTag(chip.key);
        view.setMinimumHeight(SettingsUi.dp(context, 48));
        view.setPaddingRelative(SettingsUi.dp(context, 16), 0, SettingsUi.dp(context, 16), 0);

        ImageView glyph = new ImageView(context);
        glyph.setImageDrawable(SettingsMenuPreference.lineIconDrawable(context, chip.icon));
        glyph.setImageTintList(ColorStateList.valueOf(colors.heading));
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = SettingsUi.dp(context, 18);
        LinearLayout.LayoutParams glyphRoom = new LinearLayout.LayoutParams(size, size);
        glyphRoom.setMarginEnd(SettingsUi.dp(context, 6));
        view.addView(glyph, glyphRoom);

        TextView name = new TextView(context);
        name.setText(chip.title);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        name.setTextColor(colors.title);
        name.setSingleLine(true);
        name.setTypeface(Typeface.create(chip.current ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.addView(name);

        // A 36 dp pill inside a 48 dp touch target: the current page outlined, the rest filled.
        // Round ends, the shared Hush chip, whatever height the chip's text gives it.
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(SettingsUi.dp(context, SettingsUi.RADIUS_ROUND_ENDS));
        pill.setColor(chip.current ? colors.background : colors.card);
        pill.setStroke(SettingsUi.dp(context, chip.current ? 2 : 1), chip.current ? colors.heading : colors.outline);
        int gap = SettingsUi.dp(context, 6);
        InsetDrawable inset = new InsetDrawable(pill, 0, gap, 0, gap);
        view.setBackground(new RippleDrawable(ScreenColors.interactionRipple(colors.heading), inset, null));
        LinearLayout.LayoutParams room = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        room.setMarginStart(SettingsUi.dp(context, 4));
        room.setMarginEnd(SettingsUi.dp(context, 4));
        view.setLayoutParams(room);

        view.setSelected(chip.current);
        view.setClickable(true);
        view.setFocusable(true);
        view.setContentDescription(chip.title);
        view.setOnClickListener(tapped -> {
            if (!chip.current && chip.open != null) chip.open.run();
        });
        return view;
    }
}
