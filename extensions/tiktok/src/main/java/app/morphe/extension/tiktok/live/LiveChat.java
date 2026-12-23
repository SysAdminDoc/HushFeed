/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hide LIVE chat (#525): keeps the messages that scroll over a LIVE room's stream out of sight.
 * TikTok calls that list the public screen, and each room loads it as a widget whose show and
 * clear screen code set its view visible again whenever they run. So rather than hide it once,
 * the view is checked before each frame it would draw and made invisible while the switch is on.
 * Invisible keeps its place in the layout, so nothing around it moves, and an invisible view takes
 * no touches, so a tap there reaches the stream. The comment box is its own widget and stays.
 */
public final class LiveChat {
    static final String HOOK_FAMILY = "LIVE chat";

    private static final Map<View, Watch> watched = Collections.synchronizedMap(new WeakHashMap<>());

    private LiveChat() {}

    /** True while the chat should stay out of sight. Paused, the switch answers off. */
    static boolean hidden() {
        return SettingsStatus.liveControlsEnabled && Settings.HIDE_LIVE_CHAT.get();
    }

    // The same room DataChannel reaches the portrait detector and every public screen widget.
    // A late release in the previous room must not end a new room's pinch.
    private static WeakReference<Object> pinching = new WeakReference<>(null);

    public static boolean pinchZoomEnabled() {
        return SettingsStatus.liveControlsEnabled && Settings.PINCH_LIVE_ZOOM.get();
    }

    public static boolean pinchOnlyInClearScreen(boolean original) {
        return original && !pinchZoomEnabled();
    }

    public static void onPinchStart(@Nullable Object channel) {
        if (channel != null && pinchZoomEnabled()) pinching = new WeakReference<>(channel);
    }

    public static void onPinchEnd(@Nullable Object channel) {
        if (pinching.get() == channel) pinching.clear();
    }

    /** Called first in the chat widget's onLoad, with the widget's view, as each room loads it. */
    public static void onLoad(@Nullable View chat, @Nullable Object channel) {
        if (chat == null) return;
        try {
            Watch watch = watched.get(chat);
            if (watch == null) {
                watch = new Watch(chat);
                watched.put(chat, watch);
                chat.addOnAttachStateChangeListener(watch);
                if (chat.isAttachedToWindow()) watch.observe(chat);
            }
            watch.channel = new WeakReference<>(channel);
            watch.apply(chat);
            HookStatus.bound(HOOK_FAMILY, "chat");
        } catch (Throwable failure) {
            HookStatus.threw(HOOK_FAMILY, "chat", failure);
        }
    }

    /** Whether a room's chat has loaded, so a mark on one of its rows has somewhere to show. */
    static boolean watching() {
        return !watched.isEmpty();
    }

    /** Has every loaded chat draw again, from any thread. */
    static void redraw() {
        Utils.runOnMainThread(() -> {
            List<View> chats;
            synchronized (watched) {
                chats = new ArrayList<>(watched.keySet());
            }
            for (View chat : chats) chat.invalidate();
        });
    }

    static void resetForTests() {
        watched.clear();
    }

    /** Keeps one chat view hidden while it's attached to a window, and its deleted comments marked. */
    static final class Watch implements ViewTreeObserver.OnPreDrawListener, ViewTreeObserver.OnDrawListener,
            View.OnAttachStateChangeListener {
        private final WeakReference<View> chat;
        private WeakReference<Object> channel = new WeakReference<>(null);
        @Nullable private ViewTreeObserver observer;
        /** Whether the view is invisible because of the switch, so turning it off shows it again. */
        private boolean hid;

        Watch(View chat) {
            this.chat = new WeakReference<>(chat);
        }

        void observe(View view) {
            stop();
            observer = view.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
            observer.addOnDrawListener(this);
        }

        private void stop() {
            ViewTreeObserver old = observer;
            observer = null;
            if (old != null && old.isAlive()) {
                old.removeOnPreDrawListener(this);
                old.removeOnDrawListener(this);
            }
        }

        void apply(View view) {
            Object zoom = pinching.get();
            if (zoom != null && !pinchZoomEnabled()) {
                pinching.clear();
                zoom = null;
            }
            if (hidden() || (zoom != null && zoom == channel.get())) {
                if (view.getVisibility() == View.VISIBLE) {
                    view.setVisibility(View.INVISIBLE);
                    hid = true;
                }
            } else if (hid) {
                hid = false;
                if (view.getVisibility() == View.INVISIBLE) view.setVisibility(View.VISIBLE);
            }
        }

        @Override public boolean onPreDraw() {
            View view = chat.get();
            if (view == null) {
                stop();
                return true;
            }
            try {
                apply(view);
                if (view.getVisibility() == View.VISIBLE) LiveDeletedComments.onPreDraw(view);
            } catch (RuntimeException failure) {
                stop();
                HookStatus.threw(HOOK_FAMILY, "chat", failure);
            }
            // The frame goes ahead: the view is already invisible for it, and holding frames back
            // while something sets it visible every frame would freeze the room.
            return true;
        }

        @Override public void onDraw() {
            // A later pre-draw listener can still cancel the whole frame.
            View view = chat.get();
            if (view != null) LiveChatLog.onDraw(view);
        }

        @Override public void onViewAttachedToWindow(View view) {
            observe(view);
            apply(view);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            stop();
        }
    }
}
