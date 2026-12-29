/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * The red risk mark follows HushGram's MetaSees, and the "?" badge its DescriptionInfo
 * (SysAdminDoc/HushGram), the shared settings look of the Hush packages.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.preference.Preference;
import android.preference.TwoStatePreference;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Two marks a row can carry on top of the page's own styling.
 *
 * <p>The red "!" and red line go on the switches that change what the app tells TikTok's servers,
 * so TikTok can see the difference when they're on: on their page, in the list view and in search.
 *
 * <p>The "?" badge goes after a switch's title on a page, and the description waits behind it in a
 * help sheet, so a page reads as a list of switches. A screen reader keeps the description in the
 * row, where it's read with the title. A choice keeps its value in sight and its note behind the
 * badge, and a greyed row keeps only what to turn on first. A row with a picture of what it
 * changes (HushGram's HelpSheet, by way of HushPine) shows it in the sheet over the description,
 * and keeps its badge greyed too.
 */
@SuppressWarnings("deprecation")
final class RowMarks {
    /** Tags the "?" badge a title wears, so a reused row can have it taken off. */
    static final String HELP_TAG = "hushfeed_help_badge";

    /** The switches TikTok can see, by setting key. */
    static final Set<String> TIKTOK_SEES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            // Each holds back a seen, typing, presence or watch report TikTok's app would send.
            Settings.GHOST_MODE.key,
            Settings.GHOST_HIDE_ONLINE_STATUS.key,
            Settings.GHOST_HIDE_STORY_VIEWS.key,
            Settings.GHOST_HIDE_PROFILE_VISITS.key,
            Settings.GHOST_HIDE_TYPING.key,
            Settings.GHOST_HIDE_LIVE_VIEWS.key,
            // A shared link reaches TikTok without who shared it.
            Settings.GHOST_PRIVATE_LINKS.key,
            Settings.HIDE_READ_RECEIPTS.key,
            Settings.STOP_WATCH_HISTORY.key,
            // TikTok's own usage reports, held back.
            Settings.DISABLE_ANALYTICS.key,
            // A made-up SIM, region or store country in what TikTok's servers receive.
            Settings.SIM_SPOOF.key,
            Settings.REGION_SPOOF.key,
            Settings.REGION_STORE_SPOOF.key,
            Settings.REGION_REQUEST_SPOOF.key,
            // A new Android ID and advertising ID: TikTok sees a phone it hasn't met.
            DeviceIdentityPreference.KEY,
            // A scheduled post reaches TikTok's servers from an account they didn't offer it to.
            Settings.SCHEDULE_POSTS.key)));

    /** The red on the dark look: Material's error at tone 60, 5.3:1 on the black page. */
    static final int DARK_RED = 0xFFFF5449;

    private RowMarks() {
    }

    static boolean marked(Preference row) {
        String key = row.getKey();
        return key != null && TIKTOK_SEES.contains(key);
    }

    /** The red for [colors]: its error red on the light look, a brighter one on the dark look. */
    static int red(ScreenColors colors) {
        return colors.light ? colors.error : DARK_RED;
    }

    /** The line under a marked switch. */
    static String line(Context context) {
        return L10n.t(context, "TikTok can see this.");
    }

    /** Paints the marks [preference] earns on its [row], and takes off those it doesn't. */
    static void paint(View row, Preference preference, ScreenColors colors, boolean onPage) {
        paint(row, preference, colors, onPage, false);
    }

    /**
     * As above. [saidAbove]: a greyed row above in the card already says what to turn on first, the
     * same switch, so this one leaves the line out and keeps only what's left, a choice's value.
     */
    static void paint(View row, Preference preference, ScreenColors colors, boolean onPage, boolean saidAbove) {
        Context context = row.getContext();
        boolean marked = marked(preference);
        int red = preference.isEnabled() ? red(colors) : ScreenColors.half(red(colors));
        TextView title = row.findViewById(android.R.id.title);
        TextView summary = row.findViewById(android.R.id.summary);
        CharSequence own = summary == null || summary.getVisibility() != View.VISIBLE ? null : summary.getText();
        boolean helps = onPage && wanted(context);
        // What stays in sight under the title, and what goes behind the badge. A switch on a page
        // with a description to tell keeps none of it in sight. A greyed one keeps the line that
        // says what to turn on first, and so does one whose line is its state right now, like a
        // Ghost mode problem. A choice keeps its value. Null in [sheet] is no badge.
        CharSequence sight = own;
        CharSequence sheet = null;
        String waiting = preference.isEnabled() ? null : waiting(preference);
        // A row greyed for some other reason keeps its whole line in sight: that's where it says why.
        boolean greyedForAReason = !preference.isEnabled() && waiting == null;
        if (helps && preference instanceof TwoStatePreference && !saysItsState(preference)
                && !greyedForAReason && !TextUtils.isEmpty(preference.getSummary())) {
            String text = preference.getSummary().toString();
            String described = waiting == null ? text : without(text, waiting);
            if (!described.isEmpty()) {
                sheet = described;
                sight = waiting == null ? null : waiting;
            }
        } else if (helps && preference instanceof ChoicePreference && !greyedForAReason && own != null) {
            String text = own.toString();
            if (waiting != null) text = without(text, waiting);
            int end = text.indexOf('\n');
            if (end >= 0 && end + 1 < text.length()) {
                sheet = text.substring(end + 1);
                sight = waiting == null ? text.substring(0, end) : text.substring(0, end) + "\n" + waiting;
            }
        }
        // A row with a picture keeps the badge whatever it says, greyed too: the sheet holds the
        // picture over its description, or alone.
        boolean pictured = helps && SettingPictures.has(preference.getKey());
        if (pictured && sheet == null) sheet = "";
        badge(row, title, sheet != null ? preference.getTitle() : null, sheet, preference.getKey(), colors);
        if (sheet != null && title != null && !title.isEnabled()) keepTappable(row, title);
        if (saidAbove && waiting != null && sight != null) {
            String rest = without(sight.toString(), waiting);
            sight = rest.isEmpty() ? null : rest;
        }
        if (summary == null) return;
        if (marked) {
            summary.setText(withLine(sight, red, context));
            summary.setVisibility(View.VISIBLE);
        } else if (sight == null) {
            summary.setVisibility(View.GONE);
        } else if (sight != own) {
            summary.setText(sight);
        }
    }

    /**
     * The line a greyed row's page adds to its summary, saying what to turn on first, by row. The
     * page notes it as it adds the line and forgets it as it takes it back off.
     */
    private static final Map<Preference, String> WAITING = new WeakHashMap<>();

    /** Notes [line] as what [row] says it waits on, or forgets it with null. */
    static void noteWaiting(Preference row, String line) {
        if (line == null) WAITING.remove(row);
        else WAITING.put(row, line.trim());
    }

    /** The line [row] says it waits on, or null. */
    static String waiting(Preference row) {
        return WAITING.get(row);
    }

    /**
     * What a waiting [line] says, to compare two rows by: the line with its direction marks taken
     * out (the left-to-right and right-to-left marks, embeddings, overrides and isolates), since one
     * row's name can come isolated and another's not (HushGram's ScreenColors.reason).
     */
    static String reason(CharSequence line) {
        StringBuilder kept = new StringBuilder(line.length());
        for (int at = 0; at < line.length(); at++) {
            char each = line.charAt(at);
            boolean mark = each == 0x200E || each == 0x200F || (each >= 0x202A && each <= 0x202E)
                    || (each >= 0x2066 && each <= 0x2069);
            if (!mark) kept.append(each);
        }
        return kept.toString().trim();
    }

    /** [text] without [line] at its end, and the space or line break before it. */
    private static String without(String text, String line) {
        if (!text.endsWith(line)) return text;
        return text.substring(0, text.length() - line.length()).trim();
    }

    private static boolean saysItsState(Preference preference) {
        return preference instanceof TogglePreference && ((TogglePreference) preference).summaryIsStatus();
    }

    /**
     * A disabled view never hears its touch listener, and a greyed row's bind disables its title,
     * so its "?" would open nothing. The title and the row itself take touches again, the title in
     * the greyed color it has, so the "?" and the reach around it answer; a touch anywhere else
     * still does nothing, as before. The next bind sets them back.
     */
    private static void keepTappable(View row, TextView title) {
        title.setTextColor(title.getTextColors().getColorForState(new int[0], title.getCurrentTextColor()));
        title.setEnabled(true);
        if (row != null) row.setEnabled(true);
    }

    /**
     * [own] with the red line after it, on a line of its own, led by a small red "!" drawn in the
     * line (HushGram's MetaSees.withLine, 2026-12-28): a marked row no longer swaps its icon for one.
     */
    static CharSequence withLine(CharSequence own, int color, Context context) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        if (!TextUtils.isEmpty(own)) text.append(own).append('\n');
        int start = text.length();
        text.append(BANG).append(' ').append(line(context));
        text.setSpan(new ForegroundColorSpan(color), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new BangSpan(color), start, start + BANG.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** The character the red "!" is drawn over, so the line still reads right copied or spoken. */
    static final String BANG = "!";

    /** The red "!" in its ring, as tall as the letters beside it, over {@link #BANG}. */
    static final class BangSpan extends android.text.style.ReplacementSpan {
        final int color;

        BangSpan(int color) {
            this.color = color;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            return Math.round(paint.getTextSize());
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom,
                Paint paint) {
            int size = Math.round(paint.getTextSize());
            int middle = Math.round(y + (paint.ascent() + paint.descent()) / 2);
            Bang bang = new Bang(color, size);
            bang.setBounds(Math.round(x), middle - size / 2, Math.round(x) + size, middle - size / 2 + size);
            bang.draw(canvas);
        }
    }

    /**
     * Whether descriptions go behind the badge: not while a screen reader explores by touch, and
     * not once the reader asked for them under each row's name (#676).
     */
    static boolean wanted(Context context) {
        if (Settings.SETTINGS_DESCRIPTIONS_UNDER_TITLES.get()) return false;
        AccessibilityManager accessibility = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        return accessibility == null || !accessibility.isTouchExplorationEnabled();
    }

    /**
     * Puts the "?" badge at the end of [title], beside a new row's dot when it has one, and opens
     * [description] in a help sheet when it's tapped, with [key]'s picture when it has one. A null
     * description takes the badge off.
     *
     * <p>The badge is drawn small, so its tap target is the {@link #TARGET_DP} square around it
     * (#676): the title takes the touches on itself, and [row] the ones above and below it that no
     * other view took, so a near miss opens the sheet rather than flipping the switch.
     */
    @SuppressLint("ClickableViewAccessibility") // A screen reader gets the description in the row instead.
    private static void badge(View row, TextView title, CharSequence name, CharSequence description, String key,
            ScreenColors colors) {
        if (title == null) return;
        Drawable[] drawables = title.getCompoundDrawablesRelative();
        Drawable end = drawables[2];
        Drawable dot = end instanceof Beside ? ((Beside) end).first : end instanceof Mark ? null : end;
        if (description == null) {
            if (end instanceof Beside || end instanceof Mark) {
                title.setCompoundDrawablesRelative(drawables[0], drawables[1], dot, drawables[3]);
            }
            title.setOnTouchListener(null);
            if (row != null) row.setOnTouchListener(null);
            return;
        }
        if (row != null) {
            row.setOnTouchListener((view, event) -> {
                if (!nearMark(view, title, event.getX(), event.getY())) return false;
                if (event.getActionMasked() == MotionEvent.ACTION_UP) show(view.getContext(), name, description, key);
                return true;
            });
        }
        int size = Math.max(SettingsUi.dp(title.getContext(), 16), Math.round(title.getTextSize()));
        Mark mark = new Mark(colors.hint, size);
        mark.setBounds(0, 0, size, size);
        int gap = SettingsUi.dp(title.getContext(), 6);
        title.setCompoundDrawablesRelative(drawables[0], drawables[1],
                dot != null ? new Beside(dot, mark, gap) : mark, drawables[3]);
        if (dot == null) title.setCompoundDrawablePadding(gap);
        title.setOnTouchListener((view, event) -> {
            if (!onMark((TextView) view, event.getX())) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_UP) show(view.getContext(), name, description, key);
            return true;
        });
    }

    /** Puts the "?" badge after a switch's title in a dialog, as a settings page does. */
    static void help(View row, TextView title, CharSequence description, String key) {
        badge(row, title, title.getText(), description, key, ScreenColors.current());
    }

    /** The badge's tap target, in dp each way: Android's 48 dp minimum. */
    static final int TARGET_DP = 48;

    /**
     * Whether a touch at [x] on the title lands on the badge: 12 dp of slack past the gap before
     * it, and never less than half of {@link #TARGET_DP} from its middle.
     */
    static boolean onMark(TextView title, float x) {
        Drawable end = title.getCompoundDrawablesRelative()[2];
        if (end == null) return false;
        int width = markWidth(end);
        int reach = end instanceof Beside
                ? width + ((Beside) end).gap + SettingsUi.dp(title.getContext(), 12)
                : width + title.getCompoundDrawablePadding() + SettingsUi.dp(title.getContext(), 12);
        reach = Math.max(reach, width / 2 + SettingsUi.dp(title.getContext(), TARGET_DP / 2));
        boolean rtl = title.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        return rtl ? x <= title.getPaddingLeft() + reach : x >= title.getWidth() - title.getPaddingRight() - reach;
    }

    private static int markWidth(Drawable end) {
        return end instanceof Beside ? ((Beside) end).second.getBounds().width() : end.getBounds().width();
    }

    /**
     * Whether a touch at [x], [y] on [row] lands in the {@link #TARGET_DP} square around [title]'s
     * badge. The badge sits at the title's end, across its middle.
     */
    static boolean nearMark(View row, TextView title, float x, float y) {
        Drawable end = title.getCompoundDrawablesRelative()[2];
        if (!(end instanceof Mark || end instanceof Beside) || title.getWidth() == 0) return false;
        float left = 0;
        float top = 0;
        View at = title;
        while (at != null && at != row) {
            left += at.getLeft() - at.getScrollX();
            top += at.getTop() - at.getScrollY();
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        if (at != row) return false;
        int width = markWidth(end);
        boolean rtl = title.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float centerX = left + (rtl ? title.getPaddingLeft() + width / 2f
                : title.getWidth() - title.getPaddingRight() - width / 2f);
        float centerY = top + title.getHeight() / 2f;
        float half = SettingsUi.dp(title.getContext(), TARGET_DP / 2);
        return Math.abs(x - centerX) <= half && Math.abs(y - centerY) <= half;
    }

    /** The help sheet: the row's name over its description, and Close. */
    static AlertDialog show(Context context, CharSequence name, CharSequence description) {
        return show(context, name, description, null);
    }

    /**
     * The help sheet: the row's name, then the picture of what [key]'s row changes when it has one,
     * then its description, and Close. With a picture and no description the sheet holds the
     * picture alone.
     */
    static AlertDialog show(Context context, CharSequence name, CharSequence description, String key) {
        View picture = SettingPictures.view(context, key, name);
        boolean empty = TextUtils.isEmpty(description);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(name)
                // The message's own view carries the picture, so a picture with no text still
                // needs one to sit in; it's hidden below.
                .setMessage(empty && picture != null ? " " : description)
                .setPositiveButton(L10n.t(context, "Close"), null)
                .show();
        SettingsUi.styleStandardAlertDialog(dialog);
        if (picture != null) placePicture(dialog, picture, empty);
        return dialog;
    }

    /**
     * Puts [picture] over the sheet's message, inside the message's scrolling column so a long
     * description still scrolls with it, and hides the message when there's no text. A dialog laid
     * out some other way shows its text without the picture.
     */
    private static void placePicture(AlertDialog dialog, View picture, boolean empty) {
        TextView message = dialog.findViewById(android.R.id.message);
        if (message == null) return;
        if (empty) message.setVisibility(View.GONE);
        if (!(message.getParent() instanceof LinearLayout)) return;
        LinearLayout column = (LinearLayout) message.getParent();
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        Context context = dialog.getContext();
        params.topMargin = SettingsUi.dp(context, 16);
        params.bottomMargin = SettingsUi.dp(context, 6);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(picture, column.indexOfChild(message), params);
    }

    /** The picture a help sheet holds, or null. For tests. */
    static View picture(AlertDialog dialog) {
        android.view.Window window = dialog.getWindow();
        return window == null ? null : window.getDecorView().findViewWithTag(SettingPictures.TAG);
    }

    /** Two end marks side by side: a new row's dot, then the badge. */
    static final class Beside extends Drawable {
        final Drawable first;
        final Drawable second;
        final int gap;

        Beside(Drawable first, Drawable second, int gap) {
            this.first = first;
            this.second = second;
            this.gap = gap;
            setBounds(0, 0, first.getBounds().width() + gap + second.getBounds().width(),
                    Math.max(first.getBounds().height(), second.getBounds().height()));
        }

        @Override public int getIntrinsicWidth() { return getBounds().width(); }
        @Override public int getIntrinsicHeight() { return getBounds().height(); }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            Drawable left = rtl ? second : first;
            Drawable right = rtl ? first : second;
            place(canvas, left, bounds.left, bounds);
            place(canvas, right, bounds.right - right.getBounds().width(), bounds);
        }

        private static void place(Canvas canvas, Drawable drawable, int left, Rect bounds) {
            Rect own = drawable.getBounds();
            int saved = canvas.save();
            canvas.translate(left - own.left, bounds.top + (bounds.height() - own.height()) / 2f - own.top);
            drawable.draw(canvas);
            canvas.restoreToCount(saved);
        }

        @Override public void setAlpha(int alpha) { first.setAlpha(alpha); second.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { first.setColorFilter(filter); second.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * The "?" badge: a plain "?" in the hint grey with no disc behind it (HushGram's DescriptionInfo,
     * 2026-12-28), so a page of switches doesn't grow a second column of badges beside them. It
     * reads at 4.5:1 or better on the cards in both looks.
     */
    static final class Mark extends Drawable {
        static final String GLYPH = "?";
        final int color;
        private final Paint letter = new Paint(Paint.ANTI_ALIAS_FLAG);

        Mark(int color, int size) {
            this.color = color;
            letter.setColor(color);
            letter.setTextAlign(Paint.Align.CENTER);
            letter.setTextSize(size * 0.95f);
            letter.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float x = bounds.exactCenterX();
            float y = bounds.exactCenterY();
            Paint.FontMetrics metrics = letter.getFontMetrics();
            canvas.drawText(GLYPH, x, y - (metrics.ascent + metrics.descent) / 2, letter);
        }

        @Override public void setAlpha(int alpha) { letter.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { letter.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** The red "!": a ring with a bar and a dot, on Material's 24 grid. */
    static final class Bang extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;

        Bang(int color, int size) {
            this.size = size;
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        int color() {
            return paint.getColor();
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float unit = Math.min(bounds.width(), bounds.height()) / 24f;
            float x = bounds.exactCenterX();
            float y = bounds.exactCenterY();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * unit);
            canvas.drawCircle(x, y, 9 * unit, paint);
            canvas.drawLine(x, y - 4 * unit, x, y, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x, y + 4 * unit, 1.2f * unit, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
