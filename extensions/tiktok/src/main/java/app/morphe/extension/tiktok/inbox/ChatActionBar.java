/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.view.View;
import android.view.ViewTreeObserver;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hides the row of shortcuts above a chat's message box (#681): Share post, Saved replies, a wave,
 * a sticker and whatever else TikTok puts there. The row is the chat's action bar slot, and its
 * view is handed over as the slot creates it. TikTok shows the row again as its buttons arrive,
 * so, like the call buttons in {@link ChatTitleBar}, it's kept out of sight for as long as it's
 * on screen. The message box, the + button and the sticker picker are other views.
 */
public final class ChatActionBar {
    private static final Set<View> GUARDED = Collections.newSetFromMap(new WeakHashMap<>());

    private ChatActionBar() {
    }

    /** Called with the action bar's view at the top of its onViewCreated. */
    public static void hide(View bar) {
        if (bar == null || !Settings.HIDE_CHAT_ACTION_BAR.get()) return;
        if (bar.getVisibility() != View.GONE) bar.setVisibility(View.GONE);
        synchronized (GUARDED) {
            if (!GUARDED.add(bar)) return;
        }
        new Guard(bar);
    }

    /** Whether the row may be drawn. Puts it back out of sight when TikTok showed it. */
    static boolean enforce(View bar) {
        if (!Settings.HIDE_CHAT_ACTION_BAR.get() || bar.getVisibility() == View.GONE) return true;
        bar.setVisibility(View.GONE);
        return false;
    }

    /** Keeps the row gone while it is attached to a window. */
    private static final class Guard implements ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {
        private final View bar;

        Guard(View bar) {
            this.bar = bar;
            bar.addOnAttachStateChangeListener(this);
            if (bar.isAttachedToWindow()) onViewAttachedToWindow(bar);
        }

        @Override
        public boolean onPreDraw() {
            return enforce(bar);
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            observer.removeOnPreDrawListener(this);
            observer.addOnPreDrawListener(this);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        }
    }
}
