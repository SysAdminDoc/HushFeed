/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.os.Looper;
import android.view.View;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Clear display for stories (#836) and its smaller sibling, Hide the story reply box (#732).
 *
 * <p>TikTok builds one story cell per person, for video and photo stories alike, and each part laid
 * over the story is a component of its own: the top area with the progress bars, the name and Close,
 * the middle, the row above the reply box, the bottom bar, and the two shades behind them. Each one
 * hands its view over here as it's made, so nothing is looked up by id and the story itself, a pager
 * beside those views, is never touched.
 *
 * <p>The views are watched rather than hidden once: TikTok shows and hides its own controls while a
 * story plays, and the switches are read before each frame, so either works from the next frame on
 * and turning it off gives back what was hidden. INVISIBLE keeps every view's place, so the row
 * beside the reply box doesn't move, and an invisible view takes no taps.
 */
public final class StoryClearDisplay {
    private static final String FAMILY = "story controls";
    private static final WeakHashMap<View, Guard> GUARDS = new WeakHashMap<>();

    private StoryClearDisplay() {
    }

    /** A part TikTok lays over a story, as its component gets the view. */
    public static void onOverlay(View view) {
        HookStatus.bound(FAMILY, "story overlay");
        watch(view, Settings.STORY_CLEAR_DISPLAY);
    }

    /** The message box in a story's bottom bar, without the like and share buttons beside it. */
    public static void onReplyBox(View view) {
        HookStatus.bound(FAMILY, "story reply box");
        watch(view, Settings.STORY_HIDE_REPLY);
    }

    private static void watch(View view, BooleanSetting setting) {
        if (view == null) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Utils.runOnMainThread(() -> watch(view, setting));
            return;
        }
        if (GUARDS.containsKey(view)) return;
        Guard guard = new Guard(view, setting);
        GUARDS.put(view, guard);
        view.addOnAttachStateChangeListener(guard);
        if (view.isAttachedToWindow()) guard.onViewAttachedToWindow(view);
        guard.update(view);
    }

    /** Keeps one view hidden for as long as its switch is on. */
    private static final class Guard implements ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {
        private final WeakReference<View> target;
        private final BooleanSetting setting;
        /** True while this guard is what keeps the view from showing. */
        private boolean hidden;

        Guard(View view, BooleanSetting setting) {
            target = new WeakReference<>(view);
            this.setting = setting;
        }

        void update(View view) {
            int visibility = view.getVisibility();
            // TikTok took the view away by itself, so there's nothing to give back later.
            if (visibility == View.GONE) hidden = false;
            if (setting.get()) {
                if (visibility != View.VISIBLE) return;
                hidden = true;
                view.setVisibility(View.INVISIBLE);
            } else if (hidden) {
                hidden = false;
                if (visibility == View.INVISIBLE) view.setVisibility(View.VISIBLE);
            }
        }

        @Override public boolean onPreDraw() {
            View view = target.get();
            if (view == null) return true;
            int before = view.getVisibility();
            update(view);
            return before == view.getVisibility();
        }

        @Override public void onViewAttachedToWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            observer.removeOnPreDrawListener(this);
            observer.addOnPreDrawListener(this);
            update(view);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        }
    }
}
