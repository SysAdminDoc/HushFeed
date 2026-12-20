/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.view.View;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.Settings;

/** Only views named by their own bind or their native input role. No gesture or send hooks. */
public final class ChatComposer {
    private static final WeakHashMap<View, Guard> HIDDEN = new WeakHashMap<>();

    private ChatComposer() {
    }

    public static void camera(View button) {
        bind(button, Settings.HIDE_CHAT_CAMERA);
    }

    public static void emoji(View button) {
        bind(button, Settings.HIDE_CHAT_EMOJI);
    }

    public static void voice(View button) {
        bind(button, Settings.HIDE_CHAT_VOICE);
    }

    public static void reaction(View tray) {
        bind(tray, Settings.HIDE_CHAT_REACTIONS);
    }

    /** InputIconBtn is shared with other actions. V7 ends in "_" plus the native TRACK_PERF_KEY. */
    public static void icon(String key, View button) {
        if (key != null && key.endsWith("_camera_btn")) camera(button);
        else if (key != null && key.endsWith("_scaling_album_btn")) bind(button, Settings.HIDE_CHAT_GALLERY);
        else if (key != null && key.endsWith("_emoji_btn")) emoji(button);
        else if (key != null && key.endsWith("_voice_record_btn")) voice(button);
        else bind(button, null);
    }

    /** Recycled post cards can use the same button for a different action on the next bind. */
    public static void effect(View button, boolean tryEffect) {
        bind(button, tryEffect ? Settings.HIDE_CHAT_TRY_EFFECT : null);
    }

    private static void bind(View view, BooleanSetting setting) {
        if (view == null) return;
        Guard old = HIDDEN.get(view);
        if (old != null && old.setting != setting) old.release(view);
        if (old != null && old.setting == setting) {
            old.update(view);
        } else if (setting != null && setting.get()) {
            Guard guard = new Guard(view, setting);
            HIDDEN.put(view, guard);
            view.addOnAttachStateChangeListener(guard);
            if (view.isAttachedToWindow()) guard.onViewAttachedToWindow(view);
            guard.update(view);
        }
    }

    /** A native state update can show the control again after the initial bind. */
    private static final class Guard implements ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {
        final WeakReference<View> target;
        final BooleanSetting setting;
        int original = View.GONE;

        Guard(View view, BooleanSetting setting) {
            target = new WeakReference<>(view);
            this.setting = setting;
        }

        void release(View view) {
            HIDDEN.remove(view);
            view.removeOnAttachStateChangeListener(this);
            onViewDetachedFromWindow(view);
            if (view.getVisibility() == View.GONE && original != View.GONE) view.setVisibility(original);
        }

        void update(View view) {
            if (!setting.get()) {
                release(view);
            } else if (view.getVisibility() != View.GONE) {
                original = view.getVisibility();
                view.setVisibility(View.GONE);
            }
        }

        @Override public boolean onPreDraw() {
            View view = target.get();
            if (view == null || HIDDEN.get(view) != this) return true;
            int before = view.getVisibility();
            update(view);
            return before == view.getVisibility();
        }

        @Override public void onViewAttachedToWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            observer.removeOnPreDrawListener(this);
            observer.addOnPreDrawListener(this);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        }
    }
}
