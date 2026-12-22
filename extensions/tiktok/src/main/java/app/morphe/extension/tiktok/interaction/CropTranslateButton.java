/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceIdCache;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.OverlayGlyphDrawable;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * Translate beside the "..." button of the screen TikTok crops a picture on (#765), the one Search
 * this image opens over a paused video. It sends what's inside the crop frame.
 *
 * <p>The screen ships in TikTok's search module, whose code no patch reaches, so it's recognized
 * by its name as it comes up and its views are found by id.
 */
final class CropTranslateButton extends View implements ViewTreeObserver.OnPreDrawListener {
    static final String CROP_SCREEN =
            "com.ss.android.ugc.aweme.search.pages.visualsearch.landingpage.VisualSearchDetailSingleActivity";
    private static final String SEARCH_MODULE_PACKAGE = "com.zhiliaoapp.musically.df_search_biz";
    /** The "..." button at the end of the header. */
    private static final String[] MORE_IDS = {"48.3.3:qw"};
    /** The crop frame, which says where on the screen it stands. */
    private static final String[] FRAME_IDS = {"48.3.3:q0"};
    /** The picture under it. */
    private static final String[] PICTURE_IDS = {"48.3.3:q1"};
    private static final ResourceIdCache RESOURCE_IDS = new ResourceIdCache();
    private static final int SIZE_DP = 40;
    private static final int GAP_DP = 8;

    private static WeakReference<Application> followed = new WeakReference<>(null);

    private final Activity activity;
    private final int[] at = new int[2];
    private final int[] contentAt = new int[2];
    private WeakReference<View> more = new WeakReference<>(null);
    private ViewTreeObserver watched;

    private CropTranslateButton(Activity activity) {
        super(activity);
        this.activity = activity;
        setBackground(PausedVideoButtons.chip(activity, OverlayGlyphDrawable.Shape.TRANSLATE));
        setContentDescription(L10n.t(activity, "Translate"));
        setFocusable(true);
        SettingsUi.markAsButton(this);
        setOnClickListener(view -> {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            translate();
        });
        // Out of sight until the "..." button it stands beside is up.
        setVisibility(INVISIBLE);
    }

    static void follow(Activity activity) {
        Application application = activity == null ? null : activity.getApplication();
        if (application == null || followed.get() == application) return;
        followed = new WeakReference<>(application);
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity resumed) {
                if (CROP_SCREEN.equals(resumed.getClass().getName())) offer(resumed);
            }

            @Override public void onActivityCreated(Activity created, Bundle state) { }
            @Override public void onActivityStarted(Activity started) { }
            @Override public void onActivityPaused(Activity paused) { }
            @Override public void onActivityStopped(Activity stopped) { }
            @Override public void onActivitySaveInstanceState(Activity saved, Bundle state) { }
            @Override public void onActivityDestroyed(Activity destroyed) { }
        });
    }

    /** Puts the button on the crop screen, once, or takes it off when its switch went off. */
    static void offer(Activity activity) {
        try {
            ViewGroup content = activity.findViewById(android.R.id.content);
            if (content == null) return;
            CropTranslateButton button = null;
            for (int i = 0; i < content.getChildCount(); i++) {
                if (content.getChildAt(i) instanceof CropTranslateButton found) button = found;
            }
            if (!Settings.PAUSED_TRANSLATE.get()) {
                if (button != null) content.removeView(button);
                return;
            }
            if (button != null) return;
            int size = SettingsUi.dp(activity, SIZE_DP);
            content.addView(new CropTranslateButton(activity),
                    new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT));
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not show Translate on the crop screen", failure);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        watched = getViewTreeObserver();
        watched.addOnPreDrawListener(this);
    }

    @Override protected void onDetachedFromWindow() {
        if (watched != null && watched.isAlive()) watched.removeOnPreDrawListener(this);
        getViewTreeObserver().removeOnPreDrawListener(this);
        watched = null;
        super.onDetachedFromWindow();
    }

    @Override public boolean onPreDraw() {
        View more = this.more.get();
        if (more == null || !more.isAttachedToWindow()) {
            more = find(MORE_IDS);
            this.more = new WeakReference<>(more);
        }
        boolean beside = more != null && more.isShown() && more.getWidth() > 0
                && getParent() instanceof View content && place(more, content);
        int visibility = beside ? VISIBLE : INVISIBLE;
        if (getVisibility() != visibility) setVisibility(visibility);
        return true;
    }

    /** Before the "..." button in reading order, level with it. */
    private boolean place(View more, View content) {
        more.getLocationInWindow(at);
        content.getLocationInWindow(contentAt);
        int gap = SettingsUi.dp(activity, GAP_DP);
        float left = at[0] - contentAt[0];
        left = more.getLayoutDirection() == LAYOUT_DIRECTION_RTL ? left + more.getWidth() + gap : left - gap - getWidth();
        setTranslationX(left - getLeft());
        setTranslationY(at[1] - contentAt[1] + (more.getHeight() - getHeight()) / 2f - getTop());
        return true;
    }

    private View find(String[] names) {
        for (String name : names) {
            // The search module may still be loading, so a name that's missing is asked again.
            int id = RESOURCE_IDS.resolve(activity.getResources(), SEARCH_MODULE_PACKAGE, name, true);
            View view = id == 0 ? null : activity.findViewById(id);
            if (view != null) {
                HookStatus.bound(PausedVideoButtons.FAMILY, name);
                return view;
            }
        }
        return null;
    }

    private void translate() {
        View picture = find(PICTURE_IDS);
        if (!(picture instanceof ImageView image) || !image.isShown()) {
            Utils.showToastShort(L10n.t("The picture couldn't be read. Try again."));
            return;
        }
        ScreenPicture.read(activity, image, frame(), read -> PictureTranslate.send(activity, read));
    }

    /** Where the crop frame stands on the screen, or null for the whole picture. */
    private Rect frame() {
        View frame = find(FRAME_IDS);
        if (frame == null || !frame.isShown()) return null;
        Method where = Reflect.requiredMethod(frame.getClass(), "getTargetRectOnScreen", PausedVideoButtons.FAMILY);
        Object rect = Reflect.invokeRequired(where, frame, PausedVideoButtons.FAMILY);
        return rect instanceof Rect target && !target.isEmpty() ? target : null;
    }

    static void putIdForTests(String name, int id) {
        RESOURCE_IDS.putForTests(SEARCH_MODULE_PACKAGE, name, id);
    }
}
