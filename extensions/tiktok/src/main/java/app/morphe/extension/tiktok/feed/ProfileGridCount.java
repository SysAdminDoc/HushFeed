/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ImageSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.download.SavedVideoMark;
import app.morphe.extension.tiktok.publishdate.AlwaysShowPublishDatePatch;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.AnimatedText;

/**
 * What a profile grid cell shows for its view count. The grid adapter's bind and the cell holder's
 * own bind both ask here right after TikTok formats the count, as does TikTok Lite's own cell
 * (#588), and Show engagement rate,
 * Always show publish date and Advanced downloads each add their part while their switch is on:
 * the rate after the count ("12.3K · 4.2%"), the date and the video's length on a line of their
 * own under it ("Oct 7 · 0:42"; Where the date goes on grids can put the date after the count or
 * that line above it, #546), and a check mark before the count for a video saved here. The
 * count's view takes the cell's width less its icons, so the date and length get their own line
 * rather than pushing the count and the rate over it. TikTok's bar is a fixed 50dp and a long date
 * wraps to a third line, which it cut in half (#449, #462), so {@link #show} lets the bar grow.
 *
 * <p>Hide view counts on profile grids (#449) drops the count and, through {@link #show}, the play
 * icon in front of it. Whatever else is on moves up to the first line, and a cell with nothing
 * else to show is left blank.
 *
 * <p>The cells on screen follow those switches as they change (#588). A profile left open under
 * settings never binds its cells again, so each cell drawn here is kept in mind with its count and
 * video and redrawn in place when a switch that shapes the label changes.
 */
public final class ProfileGridCount {
    private static final String SEPARATOR = " · ";
    /** Where the date goes on grids (#546): after the count on its line, or on a line above it. */
    static final String SPOT_BESIDE = "beside";
    static final String SPOT_ABOVE = "above";

    /** A cell as it was last drawn here: what from, the label it got and the bind's own icons. */
    private static final class Drawn {
        final String count;
        final Object item;
        final boolean lite;
        /** TikTok's icons as its bind left them, before a date's line or a hidden count moved them. */
        final Drawable[] icons;
        /** Lite's play icon's visibility before a hidden count took it away, or -1 when it's untouched. */
        final int iconWas;
        final String shown;

        Drawn(String count, Object item, boolean lite, Drawable[] icons, int iconWas, String shown) {
            this.count = count;
            this.item = item;
            this.lite = lite;
            this.icons = icons;
            this.iconWas = iconWas;
            this.shown = shown;
        }
    }

    /** Every cell drawn here and what from, until its view goes. Main thread. */
    private static final Map<TextView, Drawn> DRAWN = new WeakHashMap<>();
    /** The label {@link #text} answered last and what from, for the show call right after it. */
    private static String answered;
    private static String answeredCount;
    private static Object answeredItem;
    /** The date {@link #label} put after the count, or null, for the same show call. */
    private static String answeredBeside;
    private static String besideDate;
    /** The date each cell shrinks to fit after its count (#647), until its next show. Main thread. */
    private static final Map<TextView, String> BESIDE = new WeakHashMap<>();
    /** The smallest a date after the count gets, against the count's size. */
    static final float SMALLEST_DATE = 0.6f;
    /** How far a date that still came out too wide steps down at a time. */
    private static final float DATE_STEP = 0.01f;
    /**
     * Room a date after the count leaves before the cell's end (#829). It ran right up to the
     * edge, where a line that tight wrapped as soon as a glyph came out a hair wider.
     */
    static final int END_GAP_DP = 4;
    private static final View.OnLayoutChangeListener FIT_DATE =
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> fitDate((TextView) view);
    /** The store the switches are watched in. The app has one; tests hand each test its own. */
    private static SharedPreferences watched;
    /** Held here, since SharedPreferences keeps its listeners weakly. */
    private static final SharedPreferences.OnSharedPreferenceChangeListener FLIPPED = (preferences, key) -> {
        if (shapesLabel(key)) redrawSoon();
    };

    private ProfileGridCount() {
    }

    public static String text(String count, Object item) {
        besideDate = null;
        String label = label(count, item);
        answered = label;
        answeredCount = count;
        answeredItem = item;
        answeredBeside = besideDate;
        return label;
    }

    private static String label(String count, Object item) {
        if (count == null) {
            return null;
        }
        boolean hide = hidesViews();
        String top = hide ? EngagementRate.gridRate(item) : EngagementRate.gridCount(count, item);
        String date = AlwaysShowPublishDatePatch.gridDate(item);
        String length = GridVideoLength.gridLength(item);
        String spot = dateSpot();
        if (top != null && date != null && SPOT_BESIDE.equals(spot)) {
            top = top + SEPARATOR + date;
            besideDate = date;
            date = null;
        }
        String under = date == null ? length : length == null ? date : date + SEPARATOR + length;
        if (top != null && under != null && SPOT_ABOVE.equals(spot)) {
            // The count's line goes last, with a saved video's mark still in front of the count.
            return under + "\n" + SavedVideoMark.gridText(top, item);
        }
        String text = top == null ? under : under == null ? top : top + "\n" + under;
        if (text == null) {
            // Nothing left but a saved video's mark, if it has one.
            return SavedVideoMark.gridText("", item);
        }
        return SavedVideoMark.gridText(text, item);
    }

    /**
     * Stands in for the holder bind's setText on its count view, right after TikTok put the play
     * icon in front of it. With the count hidden the icon goes too; otherwise the view is left as
     * TikTok set it, so a recycled cell gets its icon back on the next bind. A label that can run
     * past one line gets a bar tall enough for it.
     */
    public static void show(TextView view, CharSequence text) {
        Drawable[] icons = view.getCompoundDrawablesRelative();
        boolean hide = hidesViews();
        boolean lines = text != null && TextUtils.indexOf(text, '\n') >= 0;
        String beside = text != null && text == answered ? answeredBeside : null;
        view.setText(!hide && lines ? iconOnCountLine(view, text) : text);
        remember(view, text, false, icons, -1);
        animate(view);
        besideFits(view, beside);
        if (hide || lines) {
            fitBar(view);
        }
        if (!hide) {
            return;
        }
        try {
            view.setCompoundDrawablesRelative(null, null, null, null);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not take the play icon off a grid cell", ex);
        }
    }

    /**
     * Stands in for the setText of TikTok Lite's grid cell (#588). Lite's play icon is a view of
     * its own, right before the count in the cell, so a hidden count takes that view away. Lite
     * shows it again on every bind, so a recycled cell gets it back once the switch is off. The
     * count's view sits at the bottom of the cell and grows upward, so a second line needs no
     * room made for it.
     */
    public static void showOnLite(TextView view, CharSequence text) {
        view.setText(text);
        int iconWas = -1;
        try {
            View icon = hidesViews() ? liteIcon(view) : null;
            if (icon != null) {
                iconWas = icon.getVisibility();
                icon.setVisibility(View.GONE);
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not take the play icon off a TikTok Lite grid cell", ex);
        }
        remember(view, text, true, null, iconWas);
        animate(view);
    }

    /** Lite's play icon: the image view right before the count in its cell, if there is one. */
    private static View liteIcon(TextView view) {
        if (!(view.getParent() instanceof ViewGroup)) {
            return null;
        }
        ViewGroup cell = (ViewGroup) view.getParent();
        int at = cell.indexOfChild(view);
        View icon = at > 0 ? cell.getChildAt(at - 1) : null;
        return icon instanceof ImageView ? icon : null;
    }

    /**
     * Keeps {@code view} in mind with the count and video {@link #text} answered for it, when
     * {@code text} is that answer (#588). Anything else on the view now isn't ours to redraw.
     */
    private static void remember(TextView view, CharSequence text, boolean lite, Drawable[] icons, int iconWas) {
        try {
            // The same object, not an equal label: the hooks hand the answer straight to the view.
            if (text == null || text != answered) {
                DRAWN.remove(view);
                return;
            }
            DRAWN.put(view, new Drawn(answeredCount, answeredItem, lite, icons, iconWas, view.getText().toString()));
            watch();
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not note a grid cell for redrawing", ex);
        } finally {
            answered = null;
            answeredCount = null;
            answeredItem = null;
            answeredBeside = null;
        }
    }

    /** The date's own size, so a cell can tell its shrink from the rest of the label's spans. */
    static final class DateSize extends RelativeSizeSpan {
        DateSize(float proportion) {
            super(proportion);
        }
    }

    /**
     * With the date after the count (#647), a narrow cell cut the date off. The date alone shrinks
     * as far as the cell's width needs, down to {@link #SMALLEST_DATE}, and the count and the dot
     * before it keep their size. The width is only known once the cell is laid out, so each layout
     * fits it again; a cell given other text, or no date after its count, is left as it is.
     */
    private static void besideFits(TextView view, String date) {
        try {
            if (date == null) {
                BESIDE.remove(view);
                return;
            }
            BESIDE.put(view, date);
            view.removeOnLayoutChangeListener(FIT_DATE);
            view.addOnLayoutChangeListener(FIT_DATE);
            fitDate(view);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not fit a grid cell's date", ex);
        }
    }

    static void fitDate(TextView view) {
        try {
            String date = BESIDE.get(view);
            int gap = Math.round(END_GAP_DP * view.getResources().getDisplayMetrics().density);
            int width = view.getWidth() - view.getTotalPaddingLeft() - view.getTotalPaddingRight() - gap;
            if (date == null || width <= 0) return;
            CharSequence shown = view.getText();
            int lineEnd = TextUtils.indexOf(shown, '\n');
            if (lineEnd < 0) lineEnd = shown.length();
            int start = shown.toString().lastIndexOf(date, lineEnd - date.length());
            if (start < 0) return;
            int end = start + date.length();
            SpannableStringBuilder label = new SpannableStringBuilder(shown);
            float was = 1f;
            for (DateSize old : label.getSpans(0, label.length(), DateSize.class)) {
                was = old.getSizeChange();
                label.removeSpan(old);
            }
            TextPaint paint = view.getPaint();
            float line = Layout.getDesiredWidth(label, 0, lineEnd, paint);
            float own = Layout.getDesiredWidth(label, start, end, paint);
            float size = line <= width || own <= 0 ? 1f
                    : Math.max(SMALLEST_DATE, Math.min(1f, (width - (line - own)) / own));
            // Glyphs don't narrow in exact step with the text size, so a date sized to fill the
            // line to the last pixel can come out a hair too wide, and TikTok's label then wraps
            // the year onto a second line (#647, S22). Measure the line at that size and step down.
            while (size < 1f && size > SMALLEST_DATE && lineWidth(label, lineEnd, start, end, size, paint) > width) {
                size = Math.max(SMALLEST_DATE, size - DATE_STEP);
            }
            // Too narrow even at the smallest size, the line wrapped mid-date at the cell's edge
            // (#829). The date goes to the line under the count instead, where it sits with
            // Under the view count, whole.
            if (size <= SMALLEST_DATE && lineWidth(label, lineEnd, start, end, SMALLEST_DATE, paint) > width
                    && dateUnder(view, label, start, end, lineEnd)) {
                return;
            }
            // Only a real change sets the text, which lays the cell out and comes back here. A date
            // already at most a hair smaller than it needs to be still fits, so it stays. Any other
            // shrink is set, however small: a line a pixel too wide wraps just the same.
            if (size >= 1f ? was >= 1f : was <= size && size - was < 0.01f) return;
            if (size < 1f) label.setSpan(new DateSize(size), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            view.setText(label);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not fit a grid cell's date", ex);
        }
    }

    /** The width of the label's first line with the date at {@code size} of its own size. */
    private static float lineWidth(SpannableStringBuilder label, int lineEnd, int start, int end, float size,
                                   TextPaint paint) {
        SpannableStringBuilder sized = new SpannableStringBuilder(label);
        sized.setSpan(new DateSize(size), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return Layout.getDesiredWidth(sized, 0, lineEnd, paint);
    }

    /**
     * Moves the date after the count down to the start of the line under it, before the length if
     * that line has one, the way Under the view count writes it (#829). The play icon goes onto the
     * count's line, as for any label with a second line, and the bar grows to fit. The cell keeps
     * that until its next bind. False leaves the label as it was.
     */
    private static boolean dateUnder(TextView view, SpannableStringBuilder label, int start, int end, int lineEnd) {
        int cut = start - SEPARATOR.length();
        if (cut < 0 || !SEPARATOR.contentEquals(label.subSequence(cut, start))) return false;
        String date = label.subSequence(start, end).toString();
        label.delete(cut, end);
        int countLineEnd = lineEnd - (end - cut);
        if (countLineEnd < label.length()) {
            label.insert(countLineEnd + 1, date + SEPARATOR);
        } else {
            label.append('\n').append(date);
        }
        fitUnder(view, label, countLineEnd + 1, countLineEnd + 1 + date.length());
        BESIDE.remove(view);
        CharSequence shown = iconOnCountLine(view, label);
        view.setText(shown);
        fitBar(view);
        Drawn drawn = DRAWN.get(view);
        if (drawn != null) {
            DRAWN.put(view, new Drawn(drawn.count, drawn.item, drawn.lite, drawn.icons, drawn.iconWas,
                    view.getText().toString()));
        }
        return true;
    }

    /**
     * Shrinks a date moved under the count until its line fits, the length after it included, so
     * that line doesn't wrap either. The play icon leaves the side for the count's line, so this
     * line has the cell's whole width less the end gap.
     */
    private static void fitUnder(TextView view, SpannableStringBuilder label, int start, int end) {
        int lineEnd = TextUtils.indexOf(label, '\n', end);
        if (lineEnd < 0) lineEnd = label.length();
        int gap = Math.round(END_GAP_DP * view.getResources().getDisplayMetrics().density);
        int width = view.getWidth() - view.getPaddingLeft() - view.getPaddingRight() - gap;
        TextPaint paint = view.getPaint();
        float line = Layout.getDesiredWidth(label, start, lineEnd, paint);
        float own = Layout.getDesiredWidth(label, start, end, paint);
        if (width <= 0 || own <= 0 || line <= width) return;
        float size = Math.max(SMALLEST_DATE, Math.min(1f, (width - (line - own)) / own));
        while (size > SMALLEST_DATE && underWidth(label, start, end, lineEnd, size, paint) > width) {
            size = Math.max(SMALLEST_DATE, size - DATE_STEP);
        }
        label.setSpan(new DateSize(size), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static float underWidth(SpannableStringBuilder label, int start, int end, int lineEnd, float size,
                                    TextPaint paint) {
        SpannableStringBuilder sized = new SpannableStringBuilder(label);
        sized.setSpan(new DateSize(size), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return Layout.getDesiredWidth(sized, start, lineEnd, paint);
    }

    /**
     * The play icon on the count's line, level with the count (#829). An ImageSpan centers the
     * icon on its line's box, and an icon taller than the text grows that box upward only, so the
     * icon sat low beside the digits (and lower still before Android 10, where it stood on the
     * line's bottom). This one centers on the middle of the text, the way Android centers TikTok's
     * own icon on a one-line label, and grows the line evenly above and below when it's taller.
     */
    static final class CountIcon extends ImageSpan {
        CountIcon(Drawable icon) {
            super(icon, ALIGN_BOTTOM);
        }

        /** How far the icon's top sits from the baseline, for text drawn with {@code paint}. */
        private int top(Paint paint) {
            Paint.FontMetricsInt own = paint.getFontMetricsInt();
            return (own.ascent + own.descent) / 2 - getDrawable().getBounds().height() / 2;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            Rect bounds = getDrawable().getBounds();
            if (fm != null) {
                Paint.FontMetricsInt own = paint.getFontMetricsInt();
                int top = top(paint);
                int bottom = top + bounds.height();
                fm.ascent = Math.min(own.ascent, top);
                fm.descent = Math.max(own.descent, bottom);
                fm.top = Math.min(own.top, top);
                fm.bottom = Math.max(own.bottom, bottom);
                fm.leading = own.leading;
            }
            return bounds.right;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y,
                         int bottom, Paint paint) {
            Drawable icon = getDrawable();
            canvas.save();
            canvas.translate(x, y + top(paint) - icon.getBounds().top);
            icon.draw(canvas);
            canvas.restore();
        }
    }

    /** Whether {@code key} is a switch the grid's label reads, or every key at once (null). */
    static boolean shapesLabel(String key) {
        return key == null || key.startsWith("publish_date_")
                || key.equals(Settings.VIDEO_LENGTH_ON_GRID.key) || key.equals(Settings.HIDE_GRID_VIEW_COUNT.key)
                || key.equals(Settings.SHOW_ENGAGEMENT_RATE.key) || key.equals(Settings.MARK_SAVED_VIDEOS.key)
                || key.equals(Settings.CHECK_SAVED_VIDEOS.key);
    }

    /**
     * Redraws once the store is done telling its listeners, so the settings page's own listener
     * has moved a flipped switch's value into its setting first. Main thread.
     */
    private static void redrawSoon() {
        new Handler(Looper.getMainLooper()).post(ProfileGridCount::redraw);
    }

    /**
     * Draws every cell still showing what was drawn here again from its count and video, with
     * TikTok's icons from its bind put back first (#588). A cell TikTok has hidden or set other
     * text on since is left to its next bind. Main thread.
     */
    static void redraw() {
        int redrawn = 0;
        for (Map.Entry<TextView, Drawn> entry : new ArrayList<>(DRAWN.entrySet())) {
            TextView view = entry.getKey();
            Drawn drawn = entry.getValue();
            if (view == null || drawn == null) continue;
            if (view.getVisibility() != View.VISIBLE || !drawn.shown.equals(view.getText().toString())) {
                DRAWN.remove(view);
                continue;
            }
            try {
                if (drawn.lite) {
                    View icon = drawn.iconWas >= 0 ? liteIcon(view) : null;
                    if (icon != null) icon.setVisibility(drawn.iconWas);
                    showOnLite(view, text(drawn.count, drawn.item));
                } else {
                    Drawable[] icons = drawn.icons;
                    view.setCompoundDrawablesRelative(icons[0], icons[1], icons[2], icons[3]);
                    show(view, text(drawn.count, drawn.item));
                }
                redrawn++;
            } catch (Throwable ex) {
                Logger.printException(() -> "Could not redraw a grid cell", ex);
            }
        }
        int count = redrawn;
        if (count > 0) Logger.printDebug(() -> "Profile grids: redrew " + count + " cells for a changed grid switch");
    }

    private static void watch() {
        SharedPreferences store = Setting.preferences.preferences;
        if (store == watched) return;
        if (watched != null) watched.unregisterOnSharedPreferenceChangeListener(FLIPPED);
        store.registerOnSharedPreferenceChangeListener(FLIPPED);
        watched = store;
    }

    /**
     * Keeps the play icon beside the count when a date or length takes a line under it (#519).
     * Android centers a start icon on the whole label, so with two lines it sat between them and
     * with three by the date. The icon moves into the count's line instead, at TikTok's size and
     * with its gap, and the other lines start at the cell's edge. That's the first line, or the
     * last with the date above the count (#546). TikTok puts the icon back on the next bind, so a
     * recycled cell with one line shows it as before.
     */
    static CharSequence iconOnCountLine(TextView view, CharSequence text) {
        try {
            Drawable[] icons = view.getCompoundDrawablesRelative();
            Drawable icon = icons[0];
            if (icon == null) {
                return text;
            }
            Rect bounds = icon.getBounds();
            int width = bounds.width() > 0 ? bounds.width() : icon.getIntrinsicWidth();
            int height = bounds.height() > 0 ? bounds.height() : icon.getIntrinsicHeight();
            if (width <= 0 || height <= 0) {
                return text;
            }
            // Its own copy, as the cells may share the one TikTok hands out.
            Drawable.ConstantState state = icon.getConstantState();
            Drawable own = state != null ? state.newDrawable(view.getResources()).mutate() : icon;
            int gap = Math.max(0, view.getCompoundDrawablePadding());
            boolean rtl = view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            Drawable placed = new InsetDrawable(own, rtl ? gap : 0, 0, rtl ? 0 : gap, 0);
            placed.setBounds(0, 0, width + gap, height);
            int at = SPOT_ABOVE.equals(dateSpot()) ? TextUtils.lastIndexOf(text, '\n') + 1 : 0;
            SpannableStringBuilder label = new SpannableStringBuilder(text);
            label.insert(at, " ");
            label.setSpan(new CountIcon(placed), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            view.setCompoundDrawablesRelative(null, icons[1], icons[2], icons[3]);
            return label;
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not keep the play icon by a grid cell's count", ex);
            return text;
        }
    }

    /**
     * Turns the bar's fixed height into its minimum, so it looks the same until the label needs
     * more and then grows up the cell from the bottom edge it's pinned to. A recycled cell's bar is
     * already done, and a shorter label in it still sits at TikTok's height.
     */
    private static void fitBar(TextView view) {
        try {
            if (!(view.getParent() instanceof View)) {
                return;
            }
            View bar = (View) view.getParent();
            ViewGroup.LayoutParams params = bar.getLayoutParams();
            if (params == null || params.height <= 0) {
                return;
            }
            bar.setMinimumHeight(params.height);
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            bar.setLayoutParams(params);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not make room for a grid cell's label", ex);
        }
    }

    static boolean hidesViews() {
        return SettingsStatus.alwaysShowPublishDateEnabled && Settings.HIDE_GRID_VIEW_COUNT.get();
    }

    /** Whether this build hooks the grid's count, so Animated counts can reach it (#606). */
    public static boolean hooked() {
        return SettingsStatus.engagementRateEnabled || SettingsStatus.alwaysShowPublishDateEnabled
                || SettingsStatus.advancedDownloadsEnabled;
    }

    /**
     * Animated counts (#606). Every cell is noted, so the switch reaches the grid on screen as it
     * changes; a cell wears the look only while the switch is on and a look is picked.
     */
    private static void animate(TextView view) {
        try {
            AnimatedText.wearChosen(view, AnimatedText.GRID_COUNTS);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not animate a grid cell's count", ex);
        }
    }

    /**
     * Where the date's line goes (#546): "under" the count as before, "beside" it after the
     * count, or "above" it, which takes the length along. Under while grid dates are off.
     */
    private static String dateSpot() {
        if (!SettingsStatus.alwaysShowPublishDateEnabled || !Settings.PUBLISH_DATE_ON_GRID.get()) return "under";
        return Settings.PUBLISH_DATE_GRID_SPOT.get();
    }
}
