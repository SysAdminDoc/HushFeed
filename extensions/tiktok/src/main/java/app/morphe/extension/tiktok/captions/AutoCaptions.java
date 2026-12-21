/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.captions;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;
import java.lang.ref.WeakReference;

/** Listen only while the current caption's window has focus. All callbacks run on the UI thread. */
final class AutoCaptions extends BroadcastReceiver implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnWindowFocusChangeListener {
    private WeakReference<View> source = new WeakReference<>(null);
    private Context registered;
    private boolean active;

    boolean active() { return active; }

    private static boolean enabled() {
        return Settings.AUTO_CAPTIONS_SILENT.get() || Settings.AUTO_CAPTIONS_LOW_VOLUME.get();
    }

    /** Only an actual sound change, focus change or settings edit needs another audio service read. */
    void bind(View view) {
        if (!enabled()) view = null;
        View old = source.get();
        if (old == view && view != null) return;
        if (old != null) {
            old.removeOnAttachStateChangeListener(this);
            removeFocusListener(old);
        }
        stop();
        if (view == null && old == null) return;
        source = new WeakReference<>(view);
        if (view == null) return;
        view.addOnAttachStateChangeListener(this);
        if (view.isAttachedToWindow()) watch(view);
    }

    void recheck(View view) {
        bind(view);
        if (source.get() != null) active = read(view);
    }

    private void watch(View view) {
        view.getViewTreeObserver().addOnWindowFocusChangeListener(this);
        if (view.hasWindowFocus()) start(view);
    }

    private void removeFocusListener(View view) {
        ViewTreeObserver observer = view.getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnWindowFocusChangeListener(this);
    }

    private void start(View view) {
        if (registered == null) {
            Context app = view.getContext().getApplicationContext();
            IntentFilter filter = new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
            // Android sends these for the hardware buttons and for a media route or mute change.
            // A broadcast only prompts a fresh AudioManager read. Its extras are never trusted.
            filter.addAction("android.media.VOLUME_CHANGED_ACTION");
            filter.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
            filter.addAction("android.media.STREAM_DEVICES_CHANGED_ACTION");
            try {
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(this, filter, Context.RECEIVER_NOT_EXPORTED);
                else app.registerReceiver(this, filter);
                registered = app;
            } catch (RuntimeException failure) {
                Logger.printDebug(() -> "Could not watch sound changes for captions", failure);
            }
        }
        active = read(view);
    }

    private void stop() {
        active = false;
        if (registered == null) return;
        try {
            registered.unregisterReceiver(this);
        } catch (IllegalArgumentException failure) {
            Logger.printDebug(() -> "Caption sound receiver already removed", failure);
        }
        registered = null;
    }

    private static boolean read(View view) {
        if (!view.isAttachedToWindow() || !view.hasWindowFocus() || !enabled()) return false;
        try {
            AudioManager audio = (AudioManager) view.getContext().getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return false;
            if (Settings.AUTO_CAPTIONS_SILENT.get()) {
                int mode = audio.getRingerMode();
                if (mode == AudioManager.RINGER_MODE_SILENT || mode == AudioManager.RINGER_MODE_VIBRATE) return true;
            }
            if (!Settings.AUTO_CAPTIONS_LOW_VOLUME.get()) return false;
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            return audio.isStreamMute(AudioManager.STREAM_MUSIC) || (max > 0 && volume >= 0
                    && 100L * volume <= (long) max * Settings.AUTO_CAPTIONS_VOLUME_PERCENT.get());
        } catch (RuntimeException failure) {
            Logger.printDebug(() -> "Could not read sound levels for captions", failure);
            return false;
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        View view = source.get();
        if (view == null) {
            stop();
            return;
        }
        boolean previous = active;
        active = read(view);
        if (active != previous) CaptionTools.onSoundChanged();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        View view = source.get();
        if (view != null && focused) start(view);
        else stop();
        CaptionTools.onSoundChanged();
    }

    @Override public void onViewAttachedToWindow(View view) {
        watch(view);
        CaptionTools.onSoundChanged();
    }

    @Override public void onViewDetachedFromWindow(View view) {
        removeFocusListener(view);
        stop();
        CaptionTools.onSoundChanged();
    }
}
