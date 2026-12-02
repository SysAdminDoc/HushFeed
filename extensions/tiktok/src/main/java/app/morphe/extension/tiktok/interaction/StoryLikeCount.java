/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.feed.ExactCounts;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Show likes on stories (#586). The like button on someone else's story is a slot component of
 * its own, a vertical column that holds only the heart, and TikTok shows no count there. Its bind
 * hands over the story's VideoItemParams, and a story carries the same statistics a feed video
 * does, so the bind puts the like count under the heart when the story has one.
 *
 * <p>The label reads the count again before each frame. That's how your own like shows up:
 * TikTok's like adds one to the story's statistics, and the next frame writes the new number. A
 * story TikTok sends no count for, or a count of 0, shows nothing.
 */
public final class StoryLikeCount {
    static final String TAG = "morphe_story_like_count";
    private static final String FAMILY = "story controls";
    /** How far below the component's view the heart's column may sit. */
    private static final int MAX_DEPTH = 3;
    private static final long THOUSAND = 1_000L;
    private static final String[] UNITS = {"K", "M", "B"};

    private StoryLikeCount() {}

    /** The story like button's bind, called first with the component and its VideoItemParams. */
    public static void onBound(Object component, Object params) {
        HookStatus.bound(FAMILY, "story like button");
        Object story = Reflect.invoke(params, "getAweme");
        Utils.runOnMainThreadNowOrLater(() -> {
            // A bind can come before the component has made its view; look again after it.
            if (!bind(component, story)) Utils.runOnMainThread(() -> bind(component, story));
        });
    }

    /** False when the component has no heart column yet. */
    static boolean bind(Object component, Object story) {
        Object content = Reflect.invoke(component, "getContentView");
        LinearLayout column = content instanceof View ? column((View) content) : null;
        if (column == null) return false;
        View tagged = column.findViewWithTag(TAG);
        Label label = tagged instanceof Label ? (Label) tagged : null;
        if (label == null) {
            if (!Settings.STORY_LIKE_COUNT.get()) return true;
            label = new Label(column.getContext());
            column.addView(label, label.under(column.getChildAt(0)));
        }
        label.show(story);
        return true;
    }

    /** The first vertical LinearLayout at or a few levels under the component's view. */
    static LinearLayout column(View content) {
        ArrayDeque<View> level = new ArrayDeque<>();
        level.add(content);
        for (int depth = 0; depth <= MAX_DEPTH && !level.isEmpty(); depth++) {
            ArrayDeque<View> next = new ArrayDeque<>();
            for (View view : level) {
                if (view instanceof LinearLayout
                        && ((LinearLayout) view).getOrientation() == LinearLayout.VERTICAL) {
                    return (LinearLayout) view;
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) next.add(group.getChildAt(i));
                }
            }
            level = next;
        }
        return null;
    }

    /** The count to show for the story, or null when it has none to show. */
    static String text(Object story) {
        if (!(story instanceof Aweme)) return null;
        AwemeStatistics statistics = ((Aweme) story).getStatistics();
        long likes = statistics == null ? 0 : statistics.getDiggCount();
        return likes > 0 ? format(likes) : null;
    }

    /**
     * A count the way TikTok's rail writes one: whole under 10,000, then one decimal cut short
     * with K, M or B (12.3K). Show exact counts gets the whole number instead.
     */
    static String format(long count) {
        String exact = ExactCounts.format(count);
        if (exact != null) return exact;
        if (count < 10 * THOUSAND) return Long.toString(count);
        long unit = THOUSAND;
        int index = 0;
        while (index < UNITS.length - 1 && count / unit >= THOUSAND) {
            unit *= THOUSAND;
            index++;
        }
        long tenths = count / (unit / 10);
        long tenth = tenths % 10;
        return (tenths / 10) + (tenth == 0 ? "" : "." + tenth) + UNITS[index];
    }

    /** The count under the heart. It follows the story it was last shown and the switch. */
    @SuppressLint("ViewConstructor")
    static final class Label extends TextView implements ViewTreeObserver.OnPreDrawListener {
        private WeakReference<Object> story = new WeakReference<>(null);
        private ViewTreeObserver observer;

        Label(Context context) {
            super(context);
            setTag(TAG);
            setTextColor(Color.WHITE);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            setTypeface(Typeface.DEFAULT_BOLD);
            setGravity(Gravity.CENTER);
            setSingleLine(true);
            setIncludeFontPadding(false);
            setShadowLayer(dp(2), 0, dp(1), 0x66000000);
            setVisibility(GONE);
        }

        /** Centered under the heart, as wide as its frame, pulled up into the frame's padding. */
        LinearLayout.LayoutParams under(View heart) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.gravity = Gravity.CENTER_HORIZONTAL;
            ViewGroup.LayoutParams frame = heart == null ? null : heart.getLayoutParams();
            if (frame != null && frame.width > 0) setMinWidth(frame.width);
            if (frame instanceof LinearLayout.LayoutParams) {
                params.gravity = ((LinearLayout.LayoutParams) frame).gravity;
            }
            params.topMargin = -dp(4);
            return params;
        }

        void show(Object story) {
            this.story = new WeakReference<>(story);
            refresh();
        }

        void refresh() {
            String text = Settings.STORY_LIKE_COUNT.get() ? text(story.get()) : null;
            if (text == null) {
                if (getVisibility() != GONE) setVisibility(GONE);
                return;
            }
            if (!TextUtils.equals(getText(), text)) setText(text);
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
        }

        @Override
        public boolean onPreDraw() {
            refresh();
            return true;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            observer = getViewTreeObserver();
            observer.addOnPreDrawListener(this);
            refresh();
        }

        @Override
        protected void onDetachedFromWindow() {
            ViewTreeObserver current = observer != null && observer.isAlive() ? observer : getViewTreeObserver();
            current.removeOnPreDrawListener(this);
            observer = null;
            super.onDetachedFromWindow();
        }

        private int dp(int value) {
            return Math.round(value * getResources().getDisplayMetrics().density);
        }
    }
}
