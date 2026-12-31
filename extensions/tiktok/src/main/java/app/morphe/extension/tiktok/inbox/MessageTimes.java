/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Show message times: the time each message was sent, in small gray text under its bubble in an
 * open chat. TikTok itself only puts a time over a message that comes after a gap.
 *
 * <p>TikTok binds every message row through one method in each of its two row slots, and each bind
 * sets the row's padding again. The patch calls {@link #bound} right after that, with the row
 * TikTok padded and the bound item. The time comes from the item's message through {@link
 * #createdAt}, which the patch writes. The row's bottom padding gets room for one line and the time
 * is drawn there by a drawable on the row's overlay, so TikTok's views, their gestures and the
 * row's recycling stay as they are. Formatting reuses one formatter until the clock style, the
 * language or the time zone changes, so a fast scroll allocates next to nothing.
 *
 * <p>With the switch off, or Hushfeed paused, the drawable is emptied and the padding TikTok just
 * set stays. The time follows the zone TikTok runs in, which Region spoof can set, so it agrees with
 * TikTok's own date headers in the chat.
 *
 * <p>The same line holds the small red bin a kept unsent message wears when {@link KeepUnsent}
 * marks with a bin (#833). It's drawn, not added to the message's text, so nobody can type it and
 * a photo or a sticker gets it too. Keep unsent messages is a patch of its own, and either patch
 * hooks the rows for both.
 */
@SuppressWarnings("unused")
public final class MessageTimes {
    private static final String HOOK_FAMILY = "message times";

    /** TikTok's gray for secondary text in a chat. */
    static final int COLOR = 0xFF8A8B91;
    static final float TEXT_SP = 11f;
    /** TikTok's own red, for the bin under a message that was unsent (#833). */
    static final int BIN_COLOR = 0xFFFE2C55;
    static final float BIN_DP = 11f;

    /**
     * A time this small is in seconds, not milliseconds (it would be a date in 1973 otherwise), and
     * gets scaled up.
     */
    private static final long SECONDS_BELOW = 100_000_000_000L;

    /** Each row's label. The label only holds its row weakly, so a row TikTok drops goes away. */
    static final Map<View, Label> LABELS = new WeakHashMap<>();

    private static java.text.DateFormat format;
    private static boolean formatTwentyFour;
    @Nullable private static Locale formatLocale;
    @Nullable private static Locale formatDefaultLocale;
    @Nullable private static String formatZone;

    private MessageTimes() {
    }

    /** Called on the main thread right after TikTok sets a message row's padding in its bind. */
    public static void bound(View row, Object item) {
        try {
            boolean unsent = KeepUnsent.marksWithBin() && KeepUnsent.wasKept(messageOf(item));
            show(row, Settings.SHOW_MESSAGE_TIMES.get() ? createdAt(item) : 0L, unsent);
        } catch (Throwable error) {
            // Recorded once; the row keeps what TikTok's bind set.
            HookStatus.threw(HOOK_FAMILY, "message row", error);
            Logger.printDebug(() -> "[MessageTimes] left a message row as TikTok set it: " + error);
        }
    }

    /** Shows {@code at}, a send time in milliseconds or seconds, under the row, or nothing for 0. */
    static void show(View row, long at) {
        show(row, at, false);
    }

    /** The same, with the red bin of a message that was unsent beside the time or on its own (#833). */
    static void show(View row, long at, boolean unsent) {
        Label label = LABELS.get(row);
        long millis = at > 0 && at < SECONDS_BELOW ? at * 1000L : at;
        if (millis <= 0 && !unsent) {
            // Off, or a row with no message time: TikTok's padding from this bind stays.
            if (label != null) label.set(null, false);
            return;
        }
        if (label == null) {
            label = new Label(row);
            row.getOverlay().add(label);
            LABELS.put(row, label);
        }
        label.set(millis > 0 ? format(row.getContext(), millis) : null, unsent);
        // The bind set this padding a moment ago, so the room is added once per bind.
        row.setPadding(row.getPaddingLeft(), row.getPaddingTop(), row.getPaddingRight(),
                row.getPaddingBottom() + label.lineHeight());
        HookStatus.bound(HOOK_FAMILY, "message row");
    }

    /** The time of day for {@code millis}, the way the phone's clock shows it. */
    @SuppressWarnings("deprecation") // getTimeFormat's pattern reads the same field
    static String format(Context context, long millis) {
        boolean twentyFour = DateFormat.is24HourFormat(context);
        // The row's language, which TikTok's in-app language sets and the pattern follows. The
        // process default can stay on the phone's language, and before Android 9 getTimeFormat
        // takes the AM and PM words and the digits from it, so both are part of the key.
        Locale locale = context.getResources().getConfiguration().locale;
        Locale defaultLocale = Locale.getDefault();
        TimeZone zone = TimeZone.getDefault();
        if (format == null || formatTwentyFour != twentyFour || !locale.equals(formatLocale)
                || !defaultLocale.equals(formatDefaultLocale) || !zone.getID().equals(formatZone)) {
            // The pattern the status bar clock uses, for the language and the 12 or 24 hour setting.
            format = DateFormat.getTimeFormat(context);
            format.setTimeZone(zone);
            formatTwentyFour = twentyFour;
            formatLocale = locale;
            formatDefaultLocale = defaultLocale;
            formatZone = zone.getID();
        }
        return format.format(new Date(millis));
    }

    /**
     * When the bound item's message was sent, or 0. Replaced by the patch with a read through
     * TikTok's row item to its message's {@code getCreatedAt()}.
     */
    private static long createdAt(Object item) {
        return 0L;
    }

    /** The bound item's message, or null. Replaced by the patch with the same read, one step short of the time. */
    private static Object messageOf(Object item) {
        return null;
    }

    /**
     * The message's bubble in the row: the widest shown part, looking inside any part that spans
     * nearly the whole row, as a layer that only handles swipes and long presses does. Null when
     * nothing narrower turns up, as for a notice across the chat.
     */
    @Nullable
    static View bubble(View row) {
        if (!(row instanceof ViewGroup)) return null;
        int rowWidth = row.getWidth();
        ViewGroup group = (ViewGroup) row;
        for (int depth = 0; depth < 4; depth++) {
            View widest = null;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE || child.getWidth() <= 0 || child.getHeight() <= 0) continue;
                if (widest == null || child.getWidth() > widest.getWidth()
                        || (child.getWidth() == widest.getWidth() && child.getHeight() > widest.getHeight())) {
                    widest = child;
                }
            }
            if (widest == null) return null;
            if (widest.getWidth() < rowWidth * 0.9f) return widest;
            if (!(widest instanceof ViewGroup)) return null;
            group = (ViewGroup) widest;
        }
        return null;
    }

    /** The time and the bin of an unsent message, drawn over the row in the room under the bubble. */
    static final class Label extends Drawable {
        private final WeakReference<View> row;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint binPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int gap;
        /** The bin's height and width, a little taller than wide inside it. */
        private final float binSize;
        private final Path bin;
        @Nullable String text;
        boolean unsent;

        Label(View row) {
            this.row = new WeakReference<>(row);
            DisplayMetrics metrics = row.getResources().getDisplayMetrics();
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SP, metrics));
            paint.setColor(COLOR);
            gap = Math.round(2 * metrics.density);
            binSize = BIN_DP * metrics.density;
            bin = binPath(binSize);
            binPaint.setColor(BIN_COLOR);
            // The overlay draws within the row's bounds whatever these are.
            setBounds(0, 0, 1 << 14, 1 << 14);
        }

        /** A bin with a handle, a lid and two slots, in a square this big. */
        private static Path binPath(float size) {
            float unit = size / 24f;
            Path path = new Path();
            path.setFillType(Path.FillType.EVEN_ODD);
            path.addRect(9 * unit, 1 * unit, 15 * unit, 3 * unit, Path.Direction.CW);
            path.addRect(4 * unit, 3 * unit, 20 * unit, 6 * unit, Path.Direction.CW);
            path.moveTo(5.5f * unit, 8 * unit);
            path.lineTo(18.5f * unit, 8 * unit);
            path.lineTo(17.5f * unit, 23 * unit);
            path.lineTo(6.5f * unit, 23 * unit);
            path.close();
            path.addRect(9 * unit, 11 * unit, 10.75f * unit, 20 * unit, Path.Direction.CW);
            path.addRect(13.25f * unit, 11 * unit, 15 * unit, 20 * unit, Path.Direction.CW);
            return path;
        }

        /** The room one line takes under the bubble. */
        int lineHeight() {
            int height = unsent ? (int) Math.ceil(binSize) : 0;
            if (text != null) {
                Paint.FontMetricsInt metrics = paint.getFontMetricsInt();
                height = Math.max(height, metrics.descent - metrics.ascent);
            }
            return height + gap * 2;
        }

        /** How wide the bin and the time are together, with a small space between them. */
        private float width() {
            float width = text == null ? 0f : paint.measureText(text);
            if (!unsent) return width;
            return text == null ? binSize : width + gap * 2 + binSize;
        }

        void set(@Nullable String value, boolean bin) {
            if (unsent == bin && (value == null ? text == null : value.equals(text))) return;
            text = value;
            unsent = bin;
            invalidateSelf();
            View host = row.get();
            if (host != null) host.invalidate();
        }

        /** Where the text starts: under the bubble's outer edge, or centered with no bubble. */
        float left(View host, float width) {
            int hostWidth = host.getWidth();
            View bubble = bubble(host);
            float x;
            if (bubble == null) {
                x = (hostWidth - width) / 2f;
            } else {
                int start = bubble.getLeft();
                for (ViewParent parent = bubble.getParent(); parent instanceof View && parent != host; parent = parent.getParent()) {
                    start += ((View) parent).getLeft() - ((View) parent).getScrollX();
                }
                int end = start + bubble.getWidth();
                // Your own messages sit on the right half, so the time lines up with the bubble's outer edge.
                x = start + end > hostWidth ? end - width : start;
            }
            float max = hostWidth - host.getPaddingRight() - width;
            return Math.max(host.getPaddingLeft(), Math.min(x, max));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            View host = row.get();
            if (host == null || (text == null && !unsent)) return;
            // The room starts where the row's content ends, above TikTok's own bottom padding.
            float top = host.getHeight() - host.getPaddingBottom() + gap;
            float room = lineHeight() - gap * 2;
            float x = left(host, width());
            if (unsent) {
                int saved = canvas.save();
                canvas.translate(x, top + (room - binSize) / 2f);
                canvas.drawPath(bin, binPaint);
                canvas.restoreToCount(saved);
                x += binSize + gap * 2;
            }
            if (text == null) return;
            Paint.FontMetricsInt metrics = paint.getFontMetricsInt();
            float line = metrics.descent - metrics.ascent;
            canvas.drawText(text, x, top + (room - line) / 2f - metrics.ascent, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            binPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {
            paint.setColorFilter(filter);
            binPaint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
