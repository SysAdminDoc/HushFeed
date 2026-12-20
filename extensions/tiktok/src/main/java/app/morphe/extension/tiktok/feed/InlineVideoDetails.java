/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import java.lang.ref.WeakReference;

import app.morphe.extension.tiktok.publishdate.AlwaysShowPublishDatePatch;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** Style only country and time, leaving the creator, badges and engagement text alone. */
final class InlineVideoDetails extends MetricAffectingSpan {
    private final float pixels;
    private final int opacity;

    private InlineVideoDetails(Context context) {
        pixels = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size(),
                context.getResources().getDisplayMetrics());
        opacity = opacity();
    }

    @Override public void updateMeasureState(TextPaint paint) {
        if (pixels > 0) paint.setTextSize(pixels);
    }

    @Override public void updateDrawState(TextPaint paint) {
        updateMeasureState(paint);
        paint.setAlpha(Math.round(paint.getAlpha() * opacity / 100f));
    }

    private static int size() {
        return SettingsStatus.authorRegionEnabled ? FeedTextSize.clampSize(Settings.COUNTRY_DATE_TEXT_SIZE.get()) : 0;
    }

    private static int opacity() {
        return SettingsStatus.authorRegionEnabled ? Math.max(10, Math.min(100, Settings.COUNTRY_DATE_OPACITY.get())) : 100;
    }

    static int style() {
        return 101 * size() + opacity() - 100;
    }

    static CharSequence styled(Context context, CharSequence text, int start, int end) {
        if (context == null || start < 0 || end <= start || style() == 0) return text;
        SpannableString styled = new SpannableString(text);
        styled.setSpan(new InlineVideoDetails(context), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return styled;
    }

    // TikTok reuses the same views on a swipe. Restore only text we actually put there.
    private static WeakReference<TextView> last = new WeakReference<>(null);
    private static WeakReference<Object> item = new WeakReference<>(null);
    private static CharSequence original, written;
    private static int visibility, lastStyle;
    private static boolean forced, wasStory;

    static void clear() {
        TextView date = last.get();
        if (date != null && date.getText() == written) {
            date.setText(original);
            if (date.getVisibility() == View.VISIBLE) date.setVisibility(visibility);
        }
        last.clear();
        item.clear();
        original = written = null;
    }

    static void bind(TextView date, Object video, boolean story) {
        boolean force = SettingsStatus.alwaysShowPublishDateEnabled && Settings.ALWAYS_SHOW_PUBLISH_DATE.get();
        int style = style();
        if (date != null && date == last.get() && date.getText() == written
                && date.getVisibility() == View.VISIBLE && item.get() == video
                && lastStyle == style && forced == force && wasStory == story) return;
        clear();
        if (date == null) return;
        CharSequence text = date.getText();
        boolean hidden = date.getVisibility() != View.VISIBLE || text == null || text.length() == 0;
        if (hidden) {
            if (!force) return;
            String fallback = AlwaysShowPublishDatePatch.missingDate(date.getContext(), video, story);
            if (fallback == null) return;
            text = AuthorRegion.SEPARATOR + fallback;
        } else if (style == 0) {
            return;
        }
        original = date.getText();
        visibility = date.getVisibility();
        last = new WeakReference<>(date);
        item = new WeakReference<>(video);
        forced = force;
        wasStory = story;
        lastStyle = style;
        date.setText(styled(date.getContext(), text, 0, text.length()));
        written = date.getText();
        if (visibility != View.VISIBLE) date.setVisibility(View.VISIBLE);
    }
}
