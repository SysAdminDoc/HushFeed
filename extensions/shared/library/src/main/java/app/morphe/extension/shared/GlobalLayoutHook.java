/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.shared;

import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.diagnostics.FramePacing;

/**
 * Owns one global-layout listener and detaches it when its host root is replaced.
 *
 * <p>Each hook is a static field, and a closed window's observer still holds every listener its
 * views added. The root and the observer are both held weakly, so a dismissed sheet or a finished
 * activity is not kept alive until the next install.
 */
public final class GlobalLayoutHook {
    private WeakReference<ViewGroup> root = new WeakReference<>(null);
    private WeakReference<ViewTreeObserver> observer = new WeakReference<>(null);
    private ViewTreeObserver.OnGlobalLayoutListener listener;

    /** Installs the callback once for a root, replacing a callback owned by an older root. */
    public synchronized boolean install(ViewGroup nextRoot, Runnable callback) {
        if (nextRoot == null || callback == null) {
            detach();
            return false;
        }
        if (root.get() == nextRoot && listener != null) {
            ViewTreeObserver current = nextRoot.getViewTreeObserver();
            ViewTreeObserver previous = observer.get();
            if (previous == current && current.isAlive()) return false;
            // A reused Dialog root can have a new observer while the old one is still alive.
            // A listener added before attachment can instead have merged into the current
            // observer. Remove it from both before rebinding so either path keeps exactly one.
            remove(previous, listener);
            remove(current, listener);
            current.addOnGlobalLayoutListener(listener);
            observer = new WeakReference<>(current);
            return false;
        }

        detach();
        ViewTreeObserver nextObserver = nextRoot.getViewTreeObserver();
        ViewTreeObserver.OnGlobalLayoutListener nextListener = new Listener(callback);
        nextObserver.addOnGlobalLayoutListener(nextListener);
        root = new WeakReference<>(nextRoot);
        observer = new WeakReference<>(nextObserver);
        listener = nextListener;
        return true;
    }

    /** Removes the listener from its previous root, if that observer is still alive. */
    public synchronized void detach() {
        if (listener != null) {
            remove(observer.get(), listener);
            // A listener added before its root was attached now lives on the window's observer.
            ViewGroup held = root.get();
            if (held != null) remove(held.getViewTreeObserver(), listener);
        }
        root = new WeakReference<>(null);
        observer = new WeakReference<>(null);
        listener = null;
    }

    /**
     * The listener on the tree. It carries the class that made the callback, so the frame report
     * names the feature rather than this hook, and times the callback while a feed capture runs.
     * Outside a capture it is one volatile read and the call.
     */
    public static final class Listener implements ViewTreeObserver.OnGlobalLayoutListener {
        private final Runnable callback;
        private final String owner;

        Listener(Runnable callback) {
            this.callback = callback;
            owner = callback.getClass().getName();
        }

        /** The class name of the callback, a lambda's own class included. */
        public String owner() {
            return owner;
        }

        @Override
        public void onGlobalLayout() {
            if (!FramePacing.timing()) {
                callback.run();
                return;
            }
            long started = System.nanoTime();
            try {
                callback.run();
            } finally {
                FramePacing.timed(owner, System.nanoTime() - started);
            }
        }
    }

    private static void remove(ViewTreeObserver from, ViewTreeObserver.OnGlobalLayoutListener listener) {
        if (from == null) return;
        try {
            if (from.isAlive()) from.removeOnGlobalLayoutListener(listener);
        } catch (Throwable ignored) {
            // A destroyed window can invalidate its observer between the two calls.
        }
    }
}
