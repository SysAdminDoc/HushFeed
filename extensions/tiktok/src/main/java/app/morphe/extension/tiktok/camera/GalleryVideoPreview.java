/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.camera;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.morphe.extension.tiktok.settings.preference.SettingsUi.dp;

import android.app.Activity;
import android.app.Dialog;
import android.app.Fragment;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.VideoView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

import java.lang.ref.WeakReference;

/** A local player in its own window. The camera and broadcast never receive the selection. */
@SuppressWarnings("deprecation")
public final class GalleryVideoPreview implements View.OnAttachStateChangeListener, Runnable {
    private static final String TAG = "hushfeed_video_preview";
    private static WeakReference<GalleryVideoPreview> recorder = new WeakReference<>(null);
    private static WeakReference<GalleryVideoPreview> live = new WeakReference<>(null);
    private static volatile WeakReference<Picker> current = new WeakReference<>(null);

    private final Object owner;
    private final View root;
    private final Activity activity;
    private final boolean broadcast;
    private final Rect bounds = new Rect();
    private Button button;

    public static void recorder(Object owner, View view) {
        bind(owner, view, false);
    }

    public static void live(Object owner, View view) {
        bind(owner, view, true);
    }

    /** Also invalidates an outstanding picker result, including a result waiting for resume. */
    public static void dismiss() {
        Picker picker = current.get();
        if (picker != null) Utils.runOnMainThreadNowOrLater(picker::close);
    }

    /** A departing recorder and its replacement LIVE host may overlap during a tab switch. */
    public static void leave(Object owner) {
        Picker picker = current.get();
        if (picker != null) Utils.runOnMainThreadNowOrLater(() -> {
            GalleryVideoPreview screen = picker.screen;
            if (screen == null) return;
            // onHideTab can arrive between visibility checks on a quick return to the recorder.
            GalleryVideoPreview host = live.get();
            if (screen.owner == owner || (!screen.broadcast && host != null && host.owner == owner
                    && host.activity == screen.activity && host.visible())) picker.close();
        });
    }

    private static void bind(Object owner, View view, boolean broadcast) {
        if (owner == null || view == null || !Settings.GALLERY_VIDEO_PREVIEW.get()) return;
        GalleryVideoPreview previous = (broadcast ? live : recorder).get();
        if (previous != null && previous.root == view && previous.owner == owner) return;
        Context context = view.getContext();
        while (context instanceof ContextWrapper wrapper && !(context instanceof Activity)) {
            context = wrapper.getBaseContext();
        }
        if (!(context instanceof Activity activity)) return;
        if (previous != null) previous.unbind();
        GalleryVideoPreview screen = new GalleryVideoPreview(owner, view, activity, broadcast);
        if (broadcast) live = new WeakReference<>(screen);
        else recorder = new WeakReference<>(screen);
        view.addOnAttachStateChangeListener(screen);
        if (view.isAttachedToWindow()) screen.onViewAttachedToWindow(view);
    }

    private GalleryVideoPreview(Object owner, View root, Activity activity, boolean broadcast) {
        this.owner = owner;
        this.root = root;
        this.activity = activity;
        this.broadcast = broadcast;
    }

    @Override public void onViewAttachedToWindow(View view) {
        view.post(this);
    }

    @Override public void onViewDetachedFromWindow(View view) {
        unbind();
    }

    private void unbind() {
        root.removeOnAttachStateChangeListener(this);
        root.removeCallbacks(this);
        WeakReference<GalleryVideoPreview> screen = broadcast ? live : recorder;
        if (screen.get() == this) screen.clear();
        Picker picker = current.get();
        if (picker != null && picker.screen == this) picker.close();
        if (button != null && button.getParent() instanceof FrameLayout parent) {
            button.setVisibility(View.GONE);
            parent.post(() -> parent.removeView(button));
        }
    }

    private boolean visible() {
        return !activity.isFinishing() && !activity.isDestroyed() && root.isShown()
                && root.getWindowVisibility() == View.VISIBLE && root.getAlpha() > 0
                && root.getGlobalVisibleRect(bounds);
    }

    private boolean eligible() {
        if (!Settings.GALLERY_VIDEO_PREVIEW.get() || !visible()) return false;
        if (broadcast) {
            return Reflect.invoke(owner, "getView") == root && Boolean.TRUE.equals(Reflect.invoke(owner, "fT"));
        }
        GalleryVideoPreview host = live.get();
        if (host != null && host.activity == activity && host.visible()) return false;
        // The camera surface can stay visible when TikTok hides the record controls, the panel the
        // scene finds by its id (48.3.3's LJJLJLI; LJJLIIJ is the whole root, always shown).
        Object controls = Reflect.invoke(owner, "LJJLL");
        if (!(controls instanceof View scene) || !scene.isShown() || scene.getAlpha() <= 0
                || scene.getWindowToken() != root.getWindowToken() || !scene.getGlobalVisibleRect(bounds)
                || Reflect.readField(owner, "LLLLIILL") != root) return false;
        Object control = Reflect.readField(owner, "LLLLLL");
        Object recording = Reflect.invoke(control, "isRecording");
        return Boolean.FALSE.equals(Reflect.invoke(recording, "LIZJ"));
    }

    private boolean waitingForWindow() {
        if (!Settings.GALLERY_VIDEO_PREVIEW.get() || activity.isDestroyed() || activity.isFinishing()) return false;
        if (broadcast) return Reflect.invoke(owner, "getView") == root;
        GalleryVideoPreview host = live.get();
        if (host != null && host.activity == activity && host.visible()) return false;
        Object control = Reflect.readField(owner, "LLLLLL");
        return Reflect.readField(owner, "LLLLIILL") == root
                && !Boolean.TRUE.equals(Reflect.invoke(Reflect.invoke(control, "isRecording"), "LIZJ"));
    }

    /** Both owners can become ready long after inflation, without another layout pass. */
    @Override public void run() {
        if (!root.isAttachedToWindow() || activity.isDestroyed() || activity.isFinishing()
                || !Settings.GALLERY_VIDEO_PREVIEW.get()) {
            unbind();
            return;
        }
        boolean ready = eligible();
        Picker picker = current.get();
        // A LIVE tab can become visible before its preview is ready. It has already
        // replaced the recorder, even when the picker has not returned a selection yet.
        if (broadcast && picker != null && picker.screen != null && !picker.screen.broadcast
                && picker.screen.activity == activity && visible()) {
            picker.close();
        }
        // Opening the system picker itself pauses LIVE. Check again after the user returns.
        if (picker != null && picker.screen == this) {
            if (picker.dialog != null) {
                if (!ready) picker.close();
            } else if (picker.selection != null && picker.isResumed()) {
                picker.show();
            }
        }
        if (ready && button == null && activity.getWindow().getDecorView() instanceof FrameLayout decor) {
            button = action(activity, L10n.t(activity, "Preview video"));
            button.setOnClickListener(v -> choose());
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    WRAP_CONTENT, WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL);
            params.setMarginStart(dp(activity, 12));
            decor.addView(button, params);
        }
        if (button != null) button.setVisibility(ready ? View.VISIBLE : View.GONE);
        root.postDelayed(this, 400);
    }

    private void choose() {
        if (!eligible()) return;
        Picker pending = current.get();
        if (pending != null) {
            if (pending.screen == this || pending.dialog != null) return;
            pending.close();
        }
        Picker picker = new Picker();
        picker.screen = this;
        current = new WeakReference<>(picker);
        activity.getFragmentManager().beginTransaction().add(picker, TAG).commitAllowingStateLoss();
    }

    private static Button action(Context context, String text) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setMinHeight(dp(context, 48));
        int pad = dp(context, 16);
        button.setPadding(pad, dp(context, 8), pad, dp(context, 8));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xDB202126);
        pill.setCornerRadius(dp(context, 24));
        pill.setStroke(dp(context, 1), 0x80FFFFFF);
        button.setBackground(pill);
        return button;
    }

    /** One request per fragment. Restored fragments have no matching camera owner. */
    public static final class Picker extends Fragment {
        private static final int REQUEST = 0x15D;
        private GalleryVideoPreview screen;
        private Uri selection;
        private Dialog dialog;
        private VideoView video;
        private final Runnable showWhenReady = this::show;

        @Override public void onCreate(Bundle state) {
            super.onCreate(state);
            if (state != null || screen == null || !screen.eligible()) {
                close();
                return;
            }
            Intent intent = Build.VERSION.SDK_INT >= 33
                    ? new Intent("android.provider.action.PICK_IMAGES")
                    : new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
            try {
                startActivityForResult(intent.setType("video/*"), REQUEST);
            } catch (RuntimeException failure) {
                close();
                Logger.printException(() -> "Could not open the video picker", failure);
                Utils.showToastShort(L10n.t("Couldn't open your videos. Try again."));
            }
        }

        @Override public void onActivityResult(int request, int result, Intent data) {
            if (request != REQUEST || screen == null || selection != null) return;
            Uri uri = result == Activity.RESULT_OK && data != null ? data.getData() : null;
            if (uri == null || !"content".equals(uri.getScheme()) || uri.getAuthority() == null
                    || uri.getAuthority().isEmpty()) {
                close();
                return;
            }
            selection = uri;
            if (isResumed()) show();
        }

        @Override public void onResume() {
            super.onResume();
            // The native LIVE fragment resumes after the platform fragment manager.
            if (selection != null && screen != null) screen.root.post(showWhenReady);
        }

        private void show() {
            if (screen == null || dialog != null) return;
            if (!isResumed() || screen.activity != getActivity() || current.get() != this
                    || !screen.root.isAttachedToWindow()) {
                close();
                return;
            }
            if (!screen.eligible()) {
                // The host may resume before its window or the native LIVE fragment does.
                // Never carry a selection past a different preview surface or a recording.
                // The screen's readiness check retries while this owner remains resumed.
                // Only eligible() can start playback, after an explicit idle answer.
                if (!screen.waitingForWindow()) close();
                return;
            }
            Activity activity = screen.activity;
            dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            FrameLayout player = new FrameLayout(activity);
            player.setBackgroundColor(Color.BLACK);
            video = new VideoView(activity);
            video.setSecure(true);
            if (Build.VERSION.SDK_INT >= 26) video.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
            video.setOnPreparedListener(media -> {
                if (screen == null) return;
                if (!screen.eligible() || !dialog.isShowing()) {
                    // VideoView still reads the player dimensions after this callback returns.
                    screen.root.post(this::close);
                    return;
                }
                media.setVolume(0, 0);
                media.setLooping(true);
                video.start();
            });
            video.setOnErrorListener((media, what, extra) -> {
                close();
                Utils.showToastShort(L10n.t("Couldn't play this video. Try another one."));
                return true;
            });
            player.addView(video, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER));
            TextView label = new TextView(activity);
            label.setText(L10n.t(activity, "Local preview"));
            label.setTextSize(16);
            label.setTextColor(Color.WHITE);
            label.setBackgroundColor(0xCC000000);
            int pad = dp(activity, 8);
            label.setPadding(2 * pad, pad, 2 * pad, pad);
            FrameLayout.LayoutParams top = new FrameLayout.LayoutParams(
                    WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            top.topMargin = dp(activity, 48);
            player.addView(label, top);
            Button close = action(activity, L10n.t(activity, "Close preview"));
            close.setOnClickListener(v -> close());
            FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(
                    WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            bottom.bottomMargin = dp(activity, 48);
            player.addView(close, bottom);
            dialog.setContentView(player);
            dialog.setOnDismissListener(closed -> { if (dialog == closed) close(); });
            video.setVideoURI(selection);
            dialog.show();
        }

        @Override public void onPause() {
            if (dialog != null || selection != null) close();
            super.onPause();
        }

        @Override public void onDestroy() {
            release();
            super.onDestroy();
        }

        private void release() {
            if (current.get() == this) current.clear();
            if (screen != null) screen.root.removeCallbacks(showWhenReady);
            screen = null;
            selection = null;
            if (video != null) video.stopPlayback();
            video = null;
            if (dialog != null) dialog.dismiss();
            dialog = null;
        }

        private void close() {
            release();
            if (isAdded() && !isRemoving()) {
                getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
            }
        }
    }
}
