/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.feed.VideoOverlayHider;
import app.morphe.extension.tiktok.interaction.GestureActions;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.theme.ReactionPick;

/**
 * Like, Comments, Favorites and Share as cells after every tab, each pressing TikTok's own button.
 * That button works even while Move video buttons has it off the video.
 */
public final class VideoBottomButtons {
    /** The buttons in the order they stand in the bar, which is the order VideoOverlayHider#videoButton counts in. */
    private enum Button {
        LIKE("like", "Like", ShortcutGlyph.Kind.HEART, Settings.BOTTOM_BAR_LIKE, GestureActions::tapLike),
        COMMENTS("comments", "Comments", ShortcutGlyph.Kind.BUBBLE, Settings.BOTTOM_BAR_COMMENTS, GestureActions::tapComments),
        SAVE("save", "Favorites", ShortcutGlyph.Kind.BOOKMARK, Settings.BOTTOM_BAR_SAVE, GestureActions::tapSave),
        SHARE("share", "Share", ShortcutGlyph.Kind.ARROW, Settings.BOTTOM_BAR_SHARE, GestureActions::tapShare);

        final String key;
        final String label;
        final ShortcutGlyph.Kind mark;
        final BooleanSetting setting;
        final Runnable tap;

        Button(String key, String label, ShortcutGlyph.Kind mark, BooleanSetting setting, Runnable tap) {
            this.key = key;
            this.label = label;
            this.mark = mark;
            this.setting = setting;
            this.tap = tap;
        }

        /**
         * Whether the video is liked or saved. TikTok's button changes with the tap, {@code post}'s
         * flag only once the server answers.
         */
        boolean on(View cell, Object post) {
            if (this != LIKE && this != SAVE) return false;
            Boolean shown = VideoOverlayHider.videoButtonOn(cell, ordinal());
            if (shown != null) return shown;
            if (post == null) return false;
            Object flag = this == LIKE ? Reflect.property(post, "getUserDigg", "userDigg")
                    : Reflect.property(post, "getCollectStatus", "collectStatus");
            return flag instanceof Number && ((Number) flag).intValue() == 1;
        }
    }

    static final String SAVE = Button.SAVE.key;
    /** Each button's key and the setting that has it on the bar. */
    static final Map<String, BooleanSetting> SETTINGS = settings();

    /** How long a reading of the video stands. Finding it walks the feed, too much for every frame. */
    private static final long READ_EVERY_MS = 250;
    /** Five seconds of readings after a tap. */
    private static final int READS_AFTER_TAP = 20;

    /** The cells in the bar, in order. Main thread only. */
    private static final List<VideoCell> CELLS = new ArrayList<>();

    private VideoBottomButtons() {
    }

    private static Map<String, BooleanSetting> settings() {
        Map<String, BooleanSetting> settings = new LinkedHashMap<>();
        for (Button button : Button.values()) settings.put(button.key, button.setting);
        return Collections.unmodifiableMap(settings);
    }

    @Nullable
    private static Button button(String key) {
        for (Button button : Button.values()) if (button.key.equals(key)) return button;
        return null;
    }

    /** The name under the button, or null for a key that isn't one of these. */
    @Nullable
    static String buttonName(String key) {
        Button button = button(key);
        return button == null ? null : L10n.t(button.label);
    }

    @Nullable
    static ShortcutGlyph.Kind kindOf(String key) {
        Button button = button(key);
        return button == null ? null : button.mark;
    }

    /** Called on each layout pass of the main activity in front, after the extra button. */
    static void apply(Activity activity) {
        try {
            List<Button> wanted = new ArrayList<>();
            if (SettingsStatus.feedNavigationEnabled && !HushfeedPause.isPaused()) {
                for (Button button : Button.values()) if (button.setting.get()) wanted.add(button);
            }
            LinearLayout bar = wanted.isEmpty() ? null : SearchBottomTab.bar(FeedVisibility.homeTabView(activity));
            if (bar == null) {
                release();
                return;
            }
            if (!built(activity, wanted)) {
                release();
                for (Button button : wanted) CELLS.add(new VideoCell(activity, button));
            }
            boolean feed = FeedVisibility.feedTabPicked(activity);
            for (VideoCell cell : CELLS) cell.show(feed);
            if (last(bar)) return;
            // A rebuilt bar, or a tab added after these: they go back at the end.
            for (VideoCell cell : CELLS) {
                detach(cell);
                bar.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
        } catch (Throwable error) {
            Logger.printException(() -> "Could not add the video buttons to the bottom bar", error);
        }
    }

    private static boolean built(Activity activity, List<Button> wanted) {
        if (CELLS.size() != wanted.size()) return false;
        for (int i = 0; i < CELLS.size(); i++) {
            if (CELLS.get(i).button != wanted.get(i) || CELLS.get(i).getContext() != activity) return false;
        }
        return true;
    }

    /** Whether the bar ends in the cells, in their order. */
    private static boolean last(LinearLayout bar) {
        int from = bar.getChildCount() - CELLS.size();
        for (int i = 0; i < CELLS.size(); i++) {
            if (from + i < 0 || bar.getChildAt(from + i) != CELLS.get(i)) return false;
        }
        return true;
    }

    /** Whether nothing but these cells follows {@code at} in {@code bar}. */
    static boolean onlyThemAfter(LinearLayout bar, int at) {
        for (int i = at + 1; i < bar.getChildCount(); i++) {
            if (!(bar.getChildAt(i) instanceof VideoCell)) return false;
        }
        return true;
    }

    /** Takes every cell out: none is wanted, or the main activity they were for was destroyed. */
    static void release() {
        for (VideoCell cell : CELLS) detach(cell);
        CELLS.clear();
    }

    private static void detach(View cell) {
        ViewParent parent = cell.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(cell);
    }

    /**
     * The video on screen and its cell, read once for every button that reads within the same few
     * milliseconds. Each read walks the window for the feed's pager twice, and every button read
     * four times a second, so three buttons made 24 walks a second. Main thread.
     */
    private static final long SHARED_READ_MS = 40;
    private static long sharedAt = Long.MIN_VALUE;
    private static WeakReference<Object> sharedPost = new WeakReference<>(null);
    private static WeakReference<View> sharedCell = new WeakReference<>(null);

    private static void onScreenNow(long now) {
        if (sharedAt != Long.MIN_VALUE && now >= sharedAt && now - sharedAt < SHARED_READ_MS) return;
        sharedPost = new WeakReference<>(GestureActions.onScreenAweme());
        sharedCell = new WeakReference<>(GestureActions.onScreenCell());
        sharedAt = now;
    }

    /** One button. It's drawn like the tab beside it, with the video's number and state on it. */
    static final class VideoCell extends SearchBottomTab.Cell {
        private final Button button;
        private boolean on;
        private long readAt = -READ_EVERY_MS;
        private final Runnable read = this::read;
        /** Readings still to take after a tap, since TikTok can take a like back once its server says no. */
        private int readsLeft;
        private final Runnable afterTap = new Runnable() {
            @Override public void run() {
                read();
                if (--readsLeft > 0) postDelayed(this, READ_EVERY_MS);
            }
        };

        VideoCell(Activity activity, Button button) {
            super(activity, button.key, new ShortcutGlyph(activity, button.mark, 0xFFFFFFFF),
                    BottomTabLabels.nameOr(button.key, L10n.t(button.label)),
                    view -> button.tap.run());
            this.button = button;
        }

        /** TikTok changes its hidden button with no frame of its own to read it on. */
        @Override public boolean performClick() {
            boolean clicked = super.performClick();
            readsLeft = READS_AFTER_TAP;
            removeCallbacks(afterTap);
            post(afterTap);
            return clicked;
        }

        void show(boolean feed) {
            int visibility = feed ? VISIBLE : GONE;
            if (getVisibility() != visibility) setVisibility(visibility);
        }

        @Override public boolean onPreDraw() {
            if (getContext() instanceof Activity) show(FeedVisibility.feedTabPicked((Activity) getContext()));
            if (getVisibility() != VISIBLE) return true;
            if (SystemClock.uptimeMillis() - readAt >= READ_EVERY_MS) {
                read();
                // The last frame of a swipe can come before the next video counts as the one on screen.
                removeCallbacks(read);
                postDelayed(read, READ_EVERY_MS);
            }
            return super.onPreDraw();
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(read);
            removeCallbacks(afterTap);
            super.onDetachedFromWindow();
        }

        /** Takes the number and the state of the video on screen. Between two videos the last ones stay. */
        void read() {
            readAt = SystemClock.uptimeMillis();
            try {
                onScreenNow(readAt);
                Object post = sharedPost.get();
                View cell = sharedCell.get();
                String count = Settings.HIDE_RAIL_COUNTS.get() ? ""
                        : VideoOverlayHider.videoButtonCount(cell, button.ordinal());
                String label = L10n.t(button.label);
                // A name of the reader's own stays, and the count is still read out.
                String shown = BottomTabLabels.nameOr(button.key, count.isEmpty() ? label : count);
                if (!shown.contentEquals(name.getText())) {
                    name.setText(shown);
                    setContentDescription(count.isEmpty() || count.equals(label) ? shown : L10n.f("%1$s, %2$s",
                            shown.equals(count) ? label : shown, count));
                }
                on = button.on(cell, post);
                setSelectedState();
            } catch (Throwable error) {
                Logger.printException(() -> "Could not read the video for the bottom bar", error);
            }
        }

        private void setSelectedState() {
            if (shortcut == null || shortcut.isFilled() == on) return;
            shortcut.setFilled(on);
            // The color follows on the next frame.
            invalidate();
        }

        @Override int markColor(int tab) {
            return !on ? tab : 0xFF000000 | (button == Button.LIKE
                    ? ReactionPick.likedColor() : ReactionPick.savedColor());
        }
    }
}
