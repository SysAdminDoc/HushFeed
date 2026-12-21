/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** Names and the selected-tab line on the feed's own strip (#732). */
final class FeedTabLabels {
    private static final Map<TextView, Name> NAMES = new WeakHashMap<>();
    private static final Map<Paint, ColorFilter> FILTERS = new WeakHashMap<>();
    private static final ColorStateList BLACK = ColorStateList.valueOf(Color.BLACK);
    private static final ColorFilter CLEAR =
            new PorterDuffColorFilter(Color.TRANSPARENT, PorterDuff.Mode.SRC_IN);

    private FeedTabLabels() {}

    /** Bind before measurement so TikTok centers its own indicator on the new tab width. */
    static void bind(View tab, String key) {
        if (!SettingsStatus.feedNavigationEnabled) return;
        StringSetting setting = NavigationTabOptions.HOT.equals(key) ? Settings.FOR_YOU_TAB_NAME
                : NavigationTabOptions.FOLLOWING.equals(key) ? Settings.FOLLOWING_TAB_NAME : null;
        if (setting == null && NAMES.isEmpty()) return;
        Object text = Reflect.invoke(tab, "getCustomTextView");
        if (!(text instanceof TextView)) return;
        TextView label = (TextView) text;
        Name old = NAMES.remove(label);
        if (old != null) {
            label.removeOnAttachStateChangeListener(old);
            if (label.isAttachedToWindow()) old.onViewDetachedFromWindow(label);
            old.restore(label);
            old.releaseColor(label);
        }
        if (setting == null) return;
        Name name = new Name(label, setting);
        NAMES.put(label, name);
        name.apply(label);
        label.addOnAttachStateChangeListener(name);
        if (label.isAttachedToWindow()) name.onViewAttachedToWindow(label);
    }

    /** The slider's selected-line paint is separate from its dividers and edge fades.
     * Its alpha animates, so let that continue while the filter makes the line transparent. */
    static void updateUnderline(View strip) {
        boolean hide = Settings.HIDE_FEED_TAB_UNDERLINE.get();
        if ((!hide && FILTERS.isEmpty()) || !(strip instanceof ViewGroup)) return;
        View slider = ((ViewGroup) strip).getChildAt(0);
        Object value = Reflect.invoke(slider, "getMSelectedIndicatorPaint");
        if (!(value instanceof Paint)) return;
        Paint line = (Paint) value;
        if (hide && line.getColorFilter() != CLEAR) {
            FILTERS.put(line, line.getColorFilter());
            line.setColorFilter(CLEAR);
            slider.invalidate();
        } else if (!hide && FILTERS.containsKey(line)) {
            ColorFilter previous = FILTERS.remove(line);
            if (line.getColorFilter() == CLEAR) {
                line.setColorFilter(previous);
                slider.invalidate();
            }
        }
    }

    // Native writes can copy even the spans from a replacement. Count changes on the
    // label itself, without removing observers while Android dispatches text changes.
    private static final Map<TextView, Writes> WRITES = new WeakHashMap<>();

    private static final class Writes implements TextWatcher {
        int count;

        @Override public void beforeTextChanged(CharSequence text, int start, int length, int after) {
            count++;
        }

        @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
        @Override public void afterTextChanged(Editable text) {}
    }

    /** TikTok can rewrite a title when a tab changes state. Keep its latest text for Pause. */
    private static final class Name implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        private final WeakReference<TextView> label;
        private final StringSetting setting;
        private CharSequence original;
        private Writes writes;
        private int ourWrite;
        private ColorStateList nativeColors;

        void releaseColor(TextView view) {
            if (nativeColors == null) return;
            if (view.getTextColors() == BLACK) view.setTextColor(nativeColors);
            nativeColors = null;
        }

        Name(TextView label, StringSetting setting) {
            this.label = new WeakReference<>(label);
            this.setting = setting;
        }

        void restore(TextView view) {
            CharSequence saved = original;
            original = null;
            if (saved != null && writes.count == ourWrite) view.setText(saved);
        }

        void apply(TextView view) {
            if (Settings.BLACK_FEED_NAMES.get()) {
                if (view.getTextColors() != BLACK) {
                    nativeColors = view.getTextColors();
                    view.setTextColor(BLACK);
                }
            } else {
                releaseColor(view);
            }
            String title = setting.get().trim();
            CharSequence shown = view.getText();
            if (title.isEmpty()) {
                restore(view);
            } else if (!TextUtils.equals(shown, title)) {
                if (writes == null) {
                    writes = WRITES.get(view);
                    if (writes == null) {
                        writes = new Writes();
                        WRITES.put(view, writes);
                        view.addTextChangedListener(writes);
                    }
                }
                if (original == null || writes.count != ourWrite) original = TextUtils.stringOrSpannedString(shown);
                // A nested rewrite by another observer advances past this number.
                ourWrite = writes.count + 1;
                view.setText(title);
            }
        }

        @Override public void onViewAttachedToWindow(View view) {
            view.getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            view.getViewTreeObserver().removeOnPreDrawListener(this);
            restore((TextView) view);
            releaseColor((TextView) view);
        }

        @Override public boolean onPreDraw() {
            TextView view = label.get();
            if (view != null && view.isAttachedToWindow() && NAMES.get(view) == this) apply(view);
            return true;
        }
    }
}
