/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import app.morphe.extension.tiktok.settings.Settings;

/**
 * The color and the backdrop picked for the text on a video (#318). {@link FeedTextSize} owns the
 * views these go on, since it already follows their binds. Zero means TikTok's own.
 */
final class FeedTextStyle {
    private static final float CORNER_DP = 4;

    private FeedTextStyle() { }

    static int color() {
        switch (Settings.FEED_TEXT_COLOR.get()) {
            case "white": return 0xFFFFFFFF;
            case "light_gray": return 0xFFC8C8C8;
            case "gray": return 0xFF8C8C8C;
            case "black": return 0xFF000000;
            case "yellow": return 0xFFFFD60A;
            default: return 0;
        }
    }

    /** See-through, so the video still shows behind the words. */
    static int backdrop() {
        switch (Settings.FEED_TEXT_BACKDROP.get()) {
            case "black": return 0x99000000;
            case "dark_gray": return 0x99303030;
            case "gray": return 0x99707070;
            case "white": return 0xCCFFFFFF;
            default: return 0;
        }
    }

    /** One text view's color, and the colors to give back when it goes. */
    static final class Tint {
        private ColorStateList nativeColors;
        private int written;

        void apply(TextView text) {
            int color = color();
            if (color == 0) {
                restore(text);
                return;
            }
            // A color TikTok wrote since ours is the newer one to go back to.
            if (written == 0 || text.getCurrentTextColor() != written) nativeColors = text.getTextColors();
            if (text.getCurrentTextColor() != color) text.setTextColor(color);
            written = color;
        }

        void restore(TextView text) {
            if (written == 0) return;
            if (text.getCurrentTextColor() == written) text.setTextColor(nativeColors);
            nativeColors = null;
            written = 0;
        }
    }

    /** One view's backdrop, and the background to give back when it goes. */
    static final class Band {
        private Drawable nativeBackground;
        private TextBand written;
        private int writtenColor;

        void apply(View view) {
            int color = backdrop();
            if (color == 0) {
                restore(view);
                return;
            }
            // A background TikTok set since our write is the newer one to go back to.
            if (written == null || view.getBackground() != written) {
                nativeBackground = view.getBackground();
                written = null;
                writtenColor = 0;
            }
            if (writtenColor == color) return;
            TextBand band = new TextBand();
            band.setColor(color);
            band.setCornerRadius(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, CORNER_DP,
                    view.getResources().getDisplayMetrics()));
            view.setBackground(band);
            written = band;
            writtenColor = color;
        }

        /**
         * The view is as wide as the room for its text, so the band behind a short text goes only
         * as far as its longest line (#732).
         */
        void apply(View view, Layout lines) {
            apply(view);
            if (written == null) return;
            if (lines == null) {
                written.behind(null);
                return;
            }
            float left = Float.MAX_VALUE, right = 0;
            for (int line = 0; line < lines.getLineCount(); line++) {
                if (lines.getLineMax(line) <= 0) continue;
                left = Math.min(left, lines.getLineLeft(line));
                right = Math.max(right, lines.getLineRight(line));
            }
            int edge = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, CORNER_DP,
                    view.getResources().getDisplayMetrics()));
            int start = view.getPaddingLeft();
            written.behind(right <= left ? null : new Rect(start + (int) Math.floor(left) - edge, 0,
                    start + (int) Math.ceil(right) + edge, 0));
        }

        void restore(View view) {
            if (written == null) return;
            if (view.getBackground() == written) view.setBackground(nativeBackground);
            nativeBackground = null;
            written = null;
            writtenColor = 0;
        }
    }

    /** A backdrop that can stop short of its view's sides. */
    private static final class TextBand extends GradientDrawable {
        private final Rect view = new Rect();
        private Rect text;

        /** Where the text starts and ends across the view, or null to fill it. */
        void behind(Rect text) {
            this.text = text;
            setBounds(view.left, view.top, view.right, view.bottom);
        }

        @Override public void setBounds(int left, int top, int right, int bottom) {
            view.set(left, top, right, bottom);
            if (text != null) {
                right = Math.min(right, left + text.right);
                left = Math.min(right, Math.max(left, left + text.left));
            }
            super.setBounds(left, top, right, bottom);
        }
    }
}
