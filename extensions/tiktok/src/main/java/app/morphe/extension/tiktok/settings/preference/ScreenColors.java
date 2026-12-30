/*
 * Copyright 2026 Hushfacebook contributors
 * https://github.com/SysAdminDoc/Hushfacebook
 *
 * Modified for HushGram (Instagram), 2026.
 * Modified for hushfeed (TikTok), 2026.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.TwoStatePreference;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;

import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The settings screen's colour roles, in TikTok's red and cyan: the black page by default and the
 * light one when TikTok is light. Every role is a token from {@link SettingsUi}, which carries
 * each one's measured contrast beside it.
 */
public final class ScreenColors {
    public final boolean light;
    /** The page, behind the bar and every row. */
    public final @ColorInt int background;
    /** A dialog's surface. */
    public final @ColorInt int dialog;
    /** Row and dialog titles. */
    public final @ColorInt int title;
    /** Row summaries and a dialog's message. */
    public final @ColorInt int summary;
    /**
     * A field's placeholder. Quieter than {@link #summary}, so an example in an empty field
     * doesn't read as a value already saved, and still 4.5:1 on every surface.
     */
    public final @ColorInt int hint;
    /** Section titles, row icons, the bar's back arrow and every focus outline. */
    public final @ColorInt int heading;
    /** A switch that's on, a dialog's main action and a field's cursor and focused outline. */
    public final @ColorInt int accent;
    /**
     * A switch that's off. A field's outline at rest is {@link #outline} instead: this grey
     * against the accent of a focused field is only 1.45:1 on the dark theme.
     */
    public final @ColorInt int switchOff;
    /** Rows. A card has no edge of its own: its grey sets it off the page. */
    public final @ColorInt int card;
    /** A field's or a chip's edge, and a dialog's. */
    public final @ColorInt int outline;
    /** The hairline where two rows of one card meet. */
    public final @ColorInt int divider;
    /** The tile behind an icon. */
    public final @ColorInt int iconSurface;
    /** Text and the thumb on {@link #accent}. */
    public final @ColorInt int onAccent;
    /** Validation feedback. */
    public final @ColorInt int error;

    public static final ScreenColors DARK = new ScreenColors(true);
    public static final ScreenColors LIGHT = new ScreenColors(false);

    /** The colours to paint with now, read on each bind so a theme change shows on the next one. */
    public static ScreenColors current() {
        return SettingsUi.isDarkMode() ? DARK : LIGHT;
    }

    ScreenColors(boolean dark) {
        light = !dark;
        background = SettingsUi.backgroundOn(dark);
        dialog = dark ? SettingsUi.DARK_DIALOG : SettingsUi.LIGHT_DIALOG;
        title = SettingsUi.textPrimaryOn(dark);
        summary = SettingsUi.textSecondaryOn(dark);
        hint = SettingsUi.hintOn(dark);
        heading = SettingsUi.headingOn(dark);
        accent = SettingsUi.accentOn(dark);
        switchOff = SettingsUi.switchOffOn(dark);
        card = dark ? SettingsUi.DARK_CARD : SettingsUi.LIGHT_CARD;
        outline = SettingsUi.borderOn(dark);
        divider = SettingsUi.dividerOn(dark);
        iconSurface = dark ? SettingsUi.DARK_ICON_SURFACE : SettingsUi.LIGHT_ICON_SURFACE;
        onAccent = SettingsUi.onAccentOn(dark);
        error = dark ? SettingsUi.DARK_ERROR : SettingsUi.LIGHT_ERROR;
    }

    /**
     * An unchecked switch's knob: a light grey on the dark look's grey track and white on the light
     * look's, 3:1 or more from the track either way.
     */
    @ColorInt int offThumb() {
        return light ? SettingsUi.SWITCH_THUMB : SettingsUi.DARK_SWITCH_THUMB_OFF;
    }

    /**
     * [color], at Material's 38% on a disabled row. A plain colour replaced the theme's own
     * disabled state, so a row that ignored taps looked the same as one that would take them.
     */
    static ColorStateList dimmedWhenDisabled(@ColorInt int color) {
        int dimmed = (color & 0x00FFFFFF) | 0x61000000;
        return new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{dimmed, color});
    }

    /**
     * [color] for a disabled row's summary, at 75%. The summary is where a greyed-out row says
     * what to turn on first, and at 38% it read at about 2:1 on the card. The title and switch
     * keep the 38% that shows the row is off.
     */
    static ColorStateList readableWhenDisabled(@ColorInt int color) {
        int dimmed = (color & 0x00FFFFFF) | 0xC0000000;
        return new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{dimmed, color});
    }

    /** Native list navigation uses selected and activated as well as focused. Keep each visible. */
    ColorStateList interactionOutline(@ColorInt int normal) {
        return interactionOutline(normal, heading);
    }

    ColorStateList interactionOutline(@ColorInt int normal, @ColorInt int focused) {
        return interactionOutline(normal, focused,
                (normal & 0x00FFFFFF) | (Math.round(Color.alpha(normal) * 0.38f) << 24));
    }

    ColorStateList interactionOutline(@ColorInt int normal, @ColorInt int focused, @ColorInt int disabled) {
        return new ColorStateList(new int[][]{
                {-android.R.attr.state_enabled}, {android.R.attr.state_focused},
                {android.R.attr.state_hovered}, {android.R.attr.state_selected},
                {android.R.attr.state_activated}, {android.R.attr.state_checked}, {}},
                new int[]{disabled, focused, focused, focused, focused, focused, normal});
    }

    /**
     * A row card's edge: [fill] at rest, the heading under a keyboard's focus. The list marks the
     * focused row selected, and a greyed row a tap still reaches takes that focus too, so selected
     * comes before disabled here (#857); the list's own grey used to show it around the card. The
     * category open beside the list is activated and keeps an accent edge, so the focus still
     * shows when it reaches that row.
     */
    private ColorStateList rowOutline(@ColorInt int fill) {
        return new ColorStateList(new int[][]{
                {android.R.attr.state_selected}, {-android.R.attr.state_enabled},
                {android.R.attr.state_focused}, {android.R.attr.state_hovered},
                {android.R.attr.state_activated}, {android.R.attr.state_checked}, {}},
                new int[]{heading, fill, heading, heading, accent, heading, fill});
    }

    /** A press in [color] at 20%, and none on a disabled row. */
    static ColorStateList interactionRipple(@ColorInt int color) {
        return new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{Color.TRANSPARENT, (color & 0x00FFFFFF) | 0x33000000});
    }

    /** A picked choice's fill: the accent at 13% inside its corners. */
    ColorStateList choiceFill(@ColorInt int normal) {
        return new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{(accent & 0x00FFFFFF) | 0x22000000, normal});
    }

    /**
     * Whether [preference] is the category open in the pane beside the list on a wide screen
     * (#856), whose row the list marks.
     */
    static boolean isCurrent(Preference preference) {
        return preference instanceof SettingsMenuPreference && ((SettingsMenuPreference) preference).isCurrent();
    }

    /**
     * The card under the category open beside the list: the card with the accent mixed in at 16%,
     * opaque, so the page's background never shows through it and the title keeps its contrast.
     */
    @ColorInt int currentCard() {
        float share = 0.16f;
        return Color.rgb(
                Math.round(Color.red(card) + (Color.red(accent) - Color.red(card)) * share),
                Math.round(Color.green(card) + (Color.green(accent) - Color.green(card)) * share),
                Math.round(Color.blue(card) + (Color.blue(accent) - Color.blue(card)) * share));
    }

    /** A switch's track and thumb while greyed: the colour at half strength, as Material draws it. */
    public static @ColorInt int half(@ColorInt int color) {
        return (color & 0x00FFFFFF) | 0x80000000;
    }

    /**
     * [color] for a disabled row's title, at 60% (HushGram's 2026-12-28 review): at 38% the title
     * read dimmer than its own summary at 75%, so a resting row's order turned upside down.
     */
    static ColorStateList titleWhenDisabled(@ColorInt int color) {
        int dimmed = (color & 0x00FFFFFF) | 0x99000000;
        return new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{dimmed, color});
    }

    /** Every row's name, on the main page and a category's alike: one size, one weight. */
    static final int TITLE_SP = 17;
    /** The line under a name. */
    static final int SUMMARY_SP = 14;
    /** The main page's glyphs, drawn in the summary grey with no tile behind them. */
    static final int GLYPH_DP = 22;
    /** The room between a main page glyph and its row's name. */
    static final int GLYPH_GAP_DP = 16;

    /**
     * Paints [row] the way the page draws it. An [overview] row sits on the main page's cards and
     * leads with its glyph; any other is part of its page's card and goes by its name alone, which
     * [first] opens and [last] closes. Two rows of one card meet at a hairline that starts where
     * the text does. Follows HushGram's ScreenColors.paintRow (the 2026-12-28 redesign).
     */
    @SuppressWarnings("deprecation")
    void paintRow(View row, Preference preference, boolean overview, boolean first, boolean last) {
        TextView title = row.findViewById(android.R.id.title);
        if (title != null) {
            title.setTextColor(titleWhenDisabled(this.title));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP);
            title.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            title.setSingleLine(false);
            title.setMaxLines(Integer.MAX_VALUE);
            title.setEllipsize(null);
            // Android 9 and older hyphenate by default, and the line balancer split words that
            // fit ("co-mentarios" in a 222 px card at twice the size). Android 10 doesn't.
            title.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            if (title.getParent() instanceof View && title.getParent() != row) {
                View text = (View) title.getParent();
                text.setPadding(0, 0, 0, 0);
                text.setMinimumHeight(0);
            }
        }
        TextView summary = row.findViewById(android.R.id.summary);
        if (summary != null) {
            summary.setTextColor(readableWhenDisabled(this.summary));
            summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, SUMMARY_SP);
            summary.setLineSpacing(0, 1);
            summary.setSingleLine(false);
            summary.setMaxLines(Integer.MAX_VALUE);
            summary.setEllipsize(null);
            summary.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            summary.setPaddingRelative(0, dp(row, 2), 0, 0);
        }
        // The category open in the pane beside the list (#856) names itself in medium.
        if (title != null && isCurrent(preference)) {
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        SettingsUi.styleSwitches(row);
        paintChevron(row, preference);
        int lead = paintLead(row, preference, overview);
        paintSurface(row, preference, overview, first, last);
        // After the surface, which sets the padding the line starts from. It stops as far in from
        // the card's other edge, so it never runs into the card's side.
        row.setForeground(first ? null : new Hairline(divider, row.getPaddingStart() + lead,
                dp(row, CARD_SIDE_DP + CARD_TEXT_DP), Math.max(1, dp(row, 1) / 2)));
    }

    /**
     * What a row leads with, and how far past the row's padding its text starts. A main page row
     * leads with its glyph alone, in the summary's grey: the coloured tiles made a column of badges
     * down the page (the grid view keeps its tiles). A page's rows go by their names alone, the
     * page's tab already says what they're about, so their frame is gone and the text takes the room.
     */
    private int paintLead(View row, Preference preference, boolean overview) {
        ImageView icon = row.findViewById(android.R.id.icon);
        if (icon == null) return 0;
        // Decoration: the row's title already says what it is, so a screen reader skips the icon.
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        View frame = icon.getParent() instanceof View && icon.getParent() != row ? (View) icon.getParent() : null;
        if (overview && preference.getIcon() != null) {
            int size = dp(row, GLYPH_DP);
            ViewGroup.LayoutParams params = icon.getLayoutParams();
            if (params != null && (params.width != size || params.height != size)) {
                params.width = size;
                params.height = size;
                icon.setLayoutParams(params);
            }
            icon.setPadding(0, 0, 0, 0);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImageTintList(dimmedWhenDisabled(isCurrent(preference) ? accent : summary));
            icon.setBackground(null);
            icon.setVisibility(View.VISIBLE);
            if (frame != null) frame.setVisibility(View.VISIBLE);
            placeIconFrame(icon, size, dp(row, GLYPH_GAP_DP));
            return frame != null ? size + dp(row, GLYPH_GAP_DP) : 0;
        }
        if (overview) return 0;
        if (frame != null && frame.getId() != View.NO_ID) frame.setVisibility(View.GONE);
        else icon.setVisibility(View.GONE);
        return 0;
    }

    /** A row's icon at [size] in the heading colour, in a frame that ends 14 dp before the text. */
    void paintIcon(ImageView icon, int size) {
        paintIcon(icon, size, heading);
    }

    void paintIcon(ImageView icon, int size, @ColorInt int color) {
        ViewGroup.LayoutParams params = icon.getLayoutParams();
        if (params != null && (params.width != size || params.height != size)) {
            params.width = size;
            params.height = size;
            icon.setLayoutParams(params);
        }
        icon.setPadding(0, 0, 0, 0);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setImageTintList(dimmedWhenDisabled(color));
        icon.setBackground(null);
        placeIconFrame(icon, size, dp(icon, 14));
    }

    private static void placeIconFrame(ImageView icon, int size, int gap) {
        if (!(icon.getParent() instanceof View)) return;
        View frame = (View) icon.getParent();
        frame.setPaddingRelative(0, 0, gap, 0);
        frame.setMinimumWidth(0);
        ViewGroup.LayoutParams room = frame.getLayoutParams();
        if (room == null) return;
        // Android's own row pulls its frame 4 dp toward the edge, off the line the text starts on.
        boolean pulled = room instanceof ViewGroup.MarginLayoutParams
                && ((ViewGroup.MarginLayoutParams) room).getMarginStart() != 0;
        // A page row's frame is as tall as its plain icon, which would cut a taller one.
        boolean cut = room.height >= 0 && room.height != size;
        if (room.width != size + gap || cut || pulled) {
            room.width = size + gap;
            if (cut) room.height = size;
            if (pulled) ((ViewGroup.MarginLayoutParams) room).setMarginStart(0);
            frame.setLayoutParams(room);
        }
    }

    /**
     * The line across the top of a row that shares a card with the one above, from [start] in from
     * the reading start to [end] in from the other side, so it never touches the card's edge.
     * HushGram's ScreenColors.Hairline.
     */
    static final class Hairline extends Drawable {
        final @ColorInt int color;
        final int start;
        final int end;
        final int width;
        private final Paint paint = new Paint();

        Hairline(@ColorInt int color, int start, int end, int width) {
            this.color = color;
            this.start = start;
            this.end = end;
            this.width = width;
            paint.setColor(color);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int left = bounds.left + (rtl ? end : start);
            int right = bounds.right - (rtl ? start : end);
            if (right > left) canvas.drawRect(left, bounds.top, right, bounds.top + width, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Keyed tag in the app's id space: what a row's surface was last painted as. */
    static final int TAG_SURFACE = 0x7f7f4007;

    /** A card's outer corners. The rows inside one meet square, a hairline between them. */
    public static final int CARD_RADIUS_DP = 12;
    /** How far a card keeps from either side of the screen. */
    public static final int CARD_SIDE_DP = 16;
    /** How far a row's text keeps from its card's edge. */
    public static final int CARD_TEXT_DP = 16;
    /** The least a row inside a card is tall: a category's, and the main page's, the same rhythm. */
    static final int ROW_MIN_DP = 52;
    /** The air outside each end of a card. */
    static final int CARD_AIR_DP = 6;

    /**
     * The row's card, on the main page as on a category's: inset 16 dp from both sides, rounded
     * where the card opens and closes and square where two rows meet, with 6 dp of air outside
     * each end. The card has no edge of its own (HushGram's 2026-12-28 redesign, after "too many
     * outlined boxes"): its grey sets it off the black page, and a keyboard's focus still outlines
     * the row it's on. A row that's turned off dims its content, never its card. Follows HushGram's
     * ScreenColors.paintSurface.
     */
    void paintSurface(View row, Preference preference, boolean overview, boolean first, boolean last) {
        boolean selectable = preference.isSelectable();
        boolean current = isCurrent(preference);
        // A list recycles its rows on every frame of a scroll. One that comes back with the same
        // shape in the same theme keeps the card it has.
        Integer look = (light ? 1 : 0) | (overview ? 2 : 0) | (first ? 4 : 0) | (last ? 8 : 0)
                | (selectable ? 16 : 0) | (current ? 32 : 0);
        if (!look.equals(row.getTag(TAG_SURFACE)) || row.getBackground() == null) {
            float radius = dp(row, CARD_RADIUS_DP);
            GradientDrawable surface = new GradientDrawable();
            int fill = current ? currentCard() : card;
            surface.setColor(fill);
            surface.setStroke(dp(row, 1), selectable ? rowOutline(fill) : ColorStateList.valueOf(fill));
            float top = first ? radius : 0;
            float bottom = last ? radius : 0;
            surface.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
            int side = dp(row, CARD_SIDE_DP);
            Drawable inset = new InsetDrawable(surface, side, first ? dp(row, CARD_AIR_DP) : 0, side,
                    last ? dp(row, CARD_AIR_DP) : 0);
            row.setBackground(selectable ? new RippleDrawable(interactionRipple(heading), inset, null).mutate() : inset);
            row.setTag(TAG_SURFACE, look);
        }
        // After the background: a view takes its background's padding, and an InsetDrawable's is
        // its insets. Every row's text starts 16 dp in from its card's edge.
        int horizontal = CARD_SIDE_DP + CARD_TEXT_DP;
        boolean compact = Settings.SETTINGS_COMPACT_ROWS.get();
        int vertical = compact ? 3 : overview ? 8 : 10;
        int above = first ? CARD_AIR_DP : 0;
        int below = last ? CARD_AIR_DP : 0;
        row.setPaddingRelative(dp(row, horizontal), dp(row, vertical + above),
                dp(row, horizontal), dp(row, vertical + below));
        boolean toggle = SettingsViewTogglePreference.KEY.equals(preference.getKey())
                || SettingsViewTogglePreference.GRID_KEY.equals(preference.getKey());
        row.setMinimumHeight(dp(row, compact || toggle ? 48 : ROW_MIN_DP) + dp(row, above + below));
    }

    /** A label's size, and how far it keeps from the screen's side: just in from the card's edge. */
    static final int LABEL_SP = 15;
    static final int LABEL_SIDE_DP = CARD_SIDE_DP + 4;
    /** A label's room over it and under it, before the card's own 6 dp of air. */
    static final int LABEL_ABOVE_DP = 14;
    static final int LABEL_BELOW_DP = 4;

    /**
     * A group's name over its card on the main page: a quiet grey label in sentence case outside
     * any card (HushGram's 2026-12-28 redesign; small capitals before that).
     */
    void paintGroupLabel(View row) {
        TextView title = row.findViewById(android.R.id.title);
        if (title != null) paintLabelText(title);
        row.setBackground(null);
        row.setForeground(null);
        row.setPaddingRelative(dp(row, LABEL_SIDE_DP), dp(row, LABEL_ABOVE_DP), dp(row, LABEL_SIDE_DP),
                dp(row, LABEL_BELOW_DP));
        row.setMinimumHeight(0);
    }

    private void paintLabelText(TextView title) {
        title.setTextColor(summary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setLetterSpacing(0);
        title.setAllCaps(false);
    }

    /** A section's heading on a page: the same quiet grey label as a group's name. */
    void paintHeading(View row) {
        TextView title = row.findViewById(android.R.id.title);
        row.setForeground(null);
        if (title != null) paintLabelText(title);
        row.setPaddingRelative(dp(row, LABEL_SIDE_DP), dp(row, LABEL_ABOVE_DP), dp(row, LABEL_SIDE_DP),
                dp(row, LABEL_BELOW_DP));
    }

    /** A value this short sits at the end of its title's line; a longer one stays under the title. */
    static final int VALUE_AT_END_CHARS = 24;

    /**
     * A title beside its value keeps room for its longest word and at least this many ems of its
     * size; with less the value goes under it.
     */
    static final int TITLE_BESIDE_VALUE_EMS = 4;

    /**
     * A row of choices shows what's picked at the end of the title's line, before the chevron, as
     * HushGram's 2026-12-28 redesign draws them. Only a short one-line value: a greyed row's reason,
     * a red line or a long choice stays under the title, as on every other row. A recycled row moved
     * here is put back. True when [row]'s summary now sits at the end.
     *
     * <p>The title has the width first: a row [rowWidth] pixels wide is measured with the value at
     * the end, and when that leaves the title less than its longest word or
     * {@link #TITLE_BESIDE_VALUE_EMS} ems, the value stays under it instead. In the page beside
     * the categories (#856) "Video download quality" came out a letter or two a line beside
     * "Automatic", and "Saves at once" 52 px wide. Zero skips the measuring.
     */
    @SuppressWarnings("deprecation")
    static boolean valueAtEnd(View row, Preference preference, int rowWidth) {
        boolean atEnd = moveValueToEnd(row, preference);
        if (!atEnd || rowWidth <= 0) return atEnd;
        TextView title = row.findViewById(android.R.id.title);
        row.measure(View.MeasureSpec.makeMeasureSpec(rowWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        if (title.getMeasuredWidth() >= Math.min(fullWidth(title), titleMinimum(title))) return true;
        valueUnder(row);
        return false;
    }

    /** What [title] needs on one line, its "?" and padding included. */
    private static int fullWidth(TextView title) {
        CharSequence text = title.getText();
        return (int) Math.ceil(title.getPaint().measureText(text, 0, text.length()))
                + title.getCompoundPaddingLeft() + title.getCompoundPaddingRight();
    }

    /** The least a title beside its value keeps: its longest word, and never under a few ems. */
    static int titleMinimum(TextView title) {
        CharSequence text = title.getText();
        float longest = 0;
        int start = 0;
        for (int i = 0; i <= text.length(); i++) {
            if (i < text.length() && !Character.isWhitespace(text.charAt(i))) continue;
            if (i > start) longest = Math.max(longest, title.getPaint().measureText(text, start, i));
            start = i + 1;
        }
        float least = Math.max(longest, title.getTextSize() * TITLE_BESIDE_VALUE_EMS);
        return (int) Math.ceil(least) + title.getCompoundPaddingLeft() + title.getCompoundPaddingRight();
    }

    /** Puts a value {@link #valueAtEnd} moved to the end back under its title. */
    @SuppressWarnings("deprecation")
    private static void valueUnder(View row) {
        TextView title = row.findViewById(android.R.id.title);
        TextView summary = row.findViewById(android.R.id.summary);
        RelativeLayout.LayoutParams titleAt = (RelativeLayout.LayoutParams) title.getLayoutParams();
        RelativeLayout.LayoutParams summaryAt = (RelativeLayout.LayoutParams) summary.getLayoutParams();
        titleAt.removeRule(RelativeLayout.START_OF);
        titleAt.removeRule(RelativeLayout.ALIGN_PARENT_START);
        summaryAt.removeRule(RelativeLayout.ALIGN_BASELINE);
        summaryAt.removeRule(RelativeLayout.ALIGN_PARENT_END);
        summaryAt.addRule(RelativeLayout.BELOW, android.R.id.title);
        summaryAt.addRule(RelativeLayout.ALIGN_START, android.R.id.title);
        summaryAt.setMarginStart(0);
        title.setLayoutParams(titleAt);
        summary.setLayoutParams(summaryAt);
        summary.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    }

    /** {@link #valueAtEnd} without the measuring: the value at the end whenever it's short. */
    @SuppressWarnings("deprecation")
    private static boolean moveValueToEnd(View row, Preference preference) {
        TextView title = row.findViewById(android.R.id.title);
        TextView summary = row.findViewById(android.R.id.summary);
        if (title == null || summary == null || !(title.getParent() instanceof RelativeLayout)
                || summary.getParent() != title.getParent()
                || !(title.getLayoutParams() instanceof RelativeLayout.LayoutParams)
                || !(summary.getLayoutParams() instanceof RelativeLayout.LayoutParams)) {
            return false;
        }
        CharSequence text = summary.getText();
        boolean wanted = preference instanceof ListPreference
                && summary.getVisibility() == View.VISIBLE && !TextUtils.isEmpty(text)
                && text.length() <= VALUE_AT_END_CHARS && TextUtils.indexOf(text, '\n') < 0;
        if (!wanted) {
            // Android's own layout: the summary under the title, lined up with its start.
            if (atEnd(summary)) valueUnder(row);
            return false;
        }
        RelativeLayout.LayoutParams titleAt = (RelativeLayout.LayoutParams) title.getLayoutParams();
        RelativeLayout.LayoutParams summaryAt = (RelativeLayout.LayoutParams) summary.getLayoutParams();
        // Both ends held: the title starts at the row's text inset and stops at the value. With
        // only its end tied to the value, a short title lined its end up there instead and
        // floated toward the value, and moved again whenever its width changed.
        titleAt.addRule(RelativeLayout.ALIGN_PARENT_START);
        titleAt.addRule(RelativeLayout.START_OF, android.R.id.summary);
        summaryAt.removeRule(RelativeLayout.BELOW);
        summaryAt.removeRule(RelativeLayout.ALIGN_START);
        summaryAt.removeRule(RelativeLayout.ALIGN_LEFT);
        summaryAt.addRule(RelativeLayout.ALIGN_BASELINE, android.R.id.title);
        summaryAt.addRule(RelativeLayout.ALIGN_PARENT_END);
        summaryAt.setMarginStart(dp(row, 12));
        title.setLayoutParams(titleAt);
        summary.setLayoutParams(summaryAt);
        summary.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_END);
        return true;
    }

    /** Whether [summary] sits at the end of its title's line, put there by {@link #valueAtEnd}. */
    static boolean atEnd(TextView summary) {
        return summary.getLayoutParams() instanceof RelativeLayout.LayoutParams
                && ((RelativeLayout.LayoutParams) summary.getLayoutParams()).getRule(RelativeLayout.ALIGN_BASELINE)
                == android.R.id.title;
    }

    /** The tag the chevron wears in a row's widget frame. */
    static final String CHEVRON = "hushfeed_chevron";

    /**
     * Whether a tap on [preference] opens something: a page, a picker, a dialog or a link. A
     * switch flips and an action acts, and a chevron on either makes the wrong promise.
     */
    @SuppressWarnings("deprecation")
    static boolean opensSomething(Preference preference) {
        return preference.isSelectable() && !(preference instanceof TwoStatePreference)
                && !(preference instanceof ImmediateAction && ((ImmediateAction) preference).actsOnTap());
    }

    /**
     * The chevron at the row's end, on the rows a tap opens something from: pointing on, or down
     * and up on a section that opens in place. A recycled row loses one it no longer earns.
     */
    void paintChevron(View row, Preference preference) {
        View widget = row.findViewById(android.R.id.widget_frame);
        if (!(widget instanceof ViewGroup)) return;
        ViewGroup frame = (ViewGroup) widget;
        View chevron = frame.findViewWithTag(CHEVRON);
        if (!opensSomething(preference)) {
            if (chevron != null) {
                ((ViewGroup) chevron.getParent()).removeView(chevron);
                // The frame is here for the chevron on these rows, and an empty one still takes
                // width. Preference hides it when the view is built, which reuse skips.
                if (frame.getChildCount() == 0) frame.setVisibility(View.GONE);
            }
            return;
        }
        ImageView image;
        if (chevron instanceof ImageView) {
            image = (ImageView) chevron;
        } else {
            if (chevron != null) ((ViewGroup) chevron.getParent()).removeView(chevron);
            image = new ImageView(row.getContext());
            image.setTag(CHEVRON);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(dp(row, 16), dp(row, 24));
            slot.gravity = Gravity.CENTER_VERTICAL;
            frame.addView(image, slot);
        }
        int direction = 0;
        if (preference instanceof SettingsMenuPreference && ((SettingsMenuPreference) preference).isExpandable()
                && !((SettingsMenuPreference) preference).opensPage()) {
            direction = ((SettingsMenuPreference) preference).isExpanded() ? -1 : 1;
        }
        Drawable drawn = image.getDrawable();
        if (!(drawn instanceof Chevron) || ((Chevron) drawn).color != summary
                || ((Chevron) drawn).direction != direction) {
            image.setImageDrawable(new Chevron(summary, dp(row, 2), direction));
        }
        image.setEnabled(preference.isEnabled());
        frame.setVisibility(View.VISIBLE);
    }

    private static int dp(View view, int value) {
        return SettingsUi.dp(view.getContext(), value);
    }

    /**
     * A chevron drawn in code with a round 2 dp stroke: pointing the way the reader reads, or down
     * on a closed section and up on an open one. It dims with its row.
     */
    static final class Chevron extends Drawable {
        final @ColorInt int color;
        /** 0 points on, 1 down, -1 up. */
        final int direction;
        private final ColorStateList colors;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Chevron(@ColorInt int color, float stroke) {
            this(color, stroke, 0);
        }

        Chevron(@ColorInt int color, float stroke, int direction) {
            this.color = color;
            this.direction = direction;
            colors = dimmedWhenDisabled(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        /** The three points of the stroke, mirrored for a right-to-left reader. */
        float[] points() {
            Rect bounds = getBounds();
            float half = bounds.height() * 0.19f;
            float x = bounds.exactCenterX();
            float y = bounds.exactCenterY();
            if (direction != 0) {
                float tip = half / 2 * direction;
                return new float[]{x - half, y - tip, x, y + tip, x + half, y - tip};
            }
            float reach = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -half / 2 : half / 2;
            return new float[]{x - reach, y - half, x + reach, y, x - reach, y + half};
        }

        @ColorInt int currentColor() {
            return paint.getColor();
        }

        @Override
        public void draw(Canvas canvas) {
            float[] points = points();
            path.rewind();
            path.moveTo(points[0], points[1]);
            path.lineTo(points[2], points[3]);
            path.lineTo(points[4], points[5]);
            canvas.drawPath(path, paint);
        }

        @Override
        public boolean isAutoMirrored() {
            return true;
        }

        @Override
        public boolean onLayoutDirectionChanged(int layoutDirection) {
            invalidateSelf();
            return true;
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            int now = colors.getColorForState(state, color);
            if (now == paint.getColor()) return false;
            paint.setColor(now);
            invalidateSelf();
            return true;
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
