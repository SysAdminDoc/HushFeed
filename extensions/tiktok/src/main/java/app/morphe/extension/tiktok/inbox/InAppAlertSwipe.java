/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Swipe in-app alerts away sideways (#577). TikTok's alert banner ("sent you new messages" and the
 * rest) sits in InnerPushPullUpLayout, which only lets go when it's pushed up. The patch asks
 * {@link #intercept} first in its onInterceptTouchEvent and {@link #touch} first in its onTouchEvent:
 * a drag that's mostly sideways is taken from the banner, the banner follows the finger and fades,
 * and a release far enough out (or a fling) slides it off and hands TikTok's own swipe-up dismiss
 * its turn. A short drag springs back.
 *
 * <p>TikTok's own intercept takes any move of more than 3 px up or down, since it measures the
 * rise against the touch slop less the status bar's height, which is below zero. A finger
 * swiping sideways always wobbles that much before it has gone the slop across, so the swipe
 * up took every sideways swipe before this code could. While the switch is on, moves inside the
 * slop are held back from TikTok's intercept: the first move past it decides, sideways for this
 * code, up or down for TikTok's own, as it always was. A tap never leaves the slop, so it still
 * opens the alert.
 */
public final class InAppAlertSwipe {
    /** {@link #touch}'s answers: TikTok runs its own code, the event is used up, or dismiss now. */
    public static final int PASS = 0;
    public static final int CONSUMED = 1;
    public static final int DISMISS = 2;

    /**
     * {@link #intercept}'s answers past {@link #PASS}, which runs TikTok's own intercept: the drag
     * hasn't left the slop and the banner's content keeps it, or the drag is taken. The hook
     * answers the frame with the answer less one, false for {@code HOLD} and true for {@code TAKE}.
     */
    public static final int HOLD = 1;
    public static final int TAKE = 2;

    /** How far out, as a share of the banner's width, a release dismisses it. */
    static final float DISMISS_SHARE = 0.35f;
    /** A sideways fling at least this fast (dp per second) dismisses it from anywhere past the slop. */
    static final float FLING_DP_PER_SECOND = 400f;
    /** How faint the banner gets at the far edge of a drag. */
    static final float FAINTEST = 0.2f;
    static final long SLIDE_MS = 160L;
    /** When the banner is still up this long after a dismiss, nothing took it down, so it comes back. */
    static final long RESTORE_AFTER_MS = 1000L;

    /** Where a drag is going: still inside the slop, sideways (this code's), or up or down (TikTok's). */
    private static final int UNDECIDED = 0;
    private static final int SIDEWAYS = 1;
    private static final int UP_OR_DOWN = 2;

    private static final Map<View, Drag> DRAGS = new WeakHashMap<>();

    private InAppAlertSwipe() {}

    private static final class Drag {
        final float downX;
        final float downY;
        final VelocityTracker velocity = VelocityTracker.obtain();
        boolean sideways;

        Drag(MotionEvent down) {
            downX = down.getRawX();
            downY = down.getRawY();
            velocity.addMovement(down);
        }
    }

    /**
     * Asked first by the banner's onInterceptTouchEvent. {@link #TAKE} takes the gesture from the
     * banner's content: a drag past the touch slop that's more sideways than up or down. While the
     * drag is still inside the slop the answer is {@link #HOLD}, so TikTok's own intercept doesn't
     * take a sideways swipe for a swipe up at its first wobble. Anything else is {@link #PASS}.
     */
    public static int intercept(View layout, MotionEvent event) {
        if (layout == null || event == null) return PASS;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            end(layout);
            boolean on = Settings.SWIPE_IN_APP_ALERTS_AWAY.get();
            HookStatus.bound("in-app alert swipe", on ? "sideways swipe on" : "sideways swipe off");
            if (on) DRAGS.put(layout, new Drag(event));
            return PASS;
        }
        Drag drag = DRAGS.get(layout);
        if (drag == null) return PASS;
        if (action == MotionEvent.ACTION_MOVE) {
            drag.velocity.addMovement(event);
            switch (decide(layout, drag, event)) {
                case SIDEWAYS:
                    return TAKE;
                case UNDECIDED:
                    return HOLD;
                default:
                    return PASS;
            }
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) end(layout);
        return PASS;
    }

    /**
     * Asked first by the banner's onTouchEvent. Anything but a sideways drag passes to TikTok.
     * {@link #DISMISS} means the banner is on its way out sideways and TikTok's own dismiss should
     * run now. A drag that started where nothing in the banner took the touch down never reaches
     * the intercept, so it's decided here the same way, its moves inside the slop used up.
     */
    public static int touch(View layout, MotionEvent event) {
        if (layout == null || event == null) return PASS;
        Drag drag = DRAGS.get(layout);
        if (drag == null) return PASS;
        int action = event.getActionMasked();
        if (!drag.sideways) {
            if (action != MotionEvent.ACTION_MOVE) {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) end(layout);
                return PASS;
            }
            drag.velocity.addMovement(event);
            int where = decide(layout, drag, event);
            if (where == UNDECIDED) return CONSUMED;
            if (where == UP_OR_DOWN) return PASS;
        } else {
            drag.velocity.addMovement(event);
        }
        float dx = event.getRawX() - drag.downX;
        switch (action) {
            case MotionEvent.ACTION_MOVE:
                follow(layout, dx);
                return CONSUMED;
            case MotionEvent.ACTION_UP:
                drag.velocity.computeCurrentVelocity(1000);
                float speed = drag.velocity.getXVelocity();
                end(layout);
                if (dismisses(layout, dx, speed)) {
                    slideOut(layout, dx != 0f ? dx : speed);
                    return DISMISS;
                }
                springBack(layout);
                return CONSUMED;
            case MotionEvent.ACTION_CANCEL:
                end(layout);
                springBack(layout);
                return CONSUMED;
            default:
                return CONSUMED;
        }
    }

    /**
     * Where [drag] is going at [event]. Past the slop and more sideways than up or down, it's
     * this code's for the rest of the gesture. Past the slop any other way, it's TikTok's, and
     * the drag is forgotten so every later event goes to TikTok's own code.
     */
    private static int decide(View layout, Drag drag, MotionEvent event) {
        if (drag.sideways) return SIDEWAYS;
        float dx = event.getRawX() - drag.downX;
        float dy = event.getRawY() - drag.downY;
        int slop = ViewConfiguration.get(layout.getContext()).getScaledTouchSlop();
        if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
            drag.sideways = true;
            return SIDEWAYS;
        }
        if (Math.abs(dy) > slop) {
            end(layout);
            return UP_OR_DOWN;
        }
        return UNDECIDED;
    }

    /** True when a release at [dx] moving at [speed] px/s should take the banner away. */
    static boolean dismisses(View layout, float dx, float speed) {
        int width = layout.getWidth();
        if (width > 0 && Math.abs(dx) >= width * DISMISS_SHARE) return true;
        float density = layout.getResources().getDisplayMetrics().density;
        return Math.abs(speed) >= FLING_DP_PER_SECOND * density && Math.signum(speed) == Math.signum(dx);
    }

    private static void follow(View layout, float dx) {
        layout.animate().cancel();
        layout.setTranslationX(dx);
        int width = layout.getWidth();
        float share = width > 0 ? Math.min(1f, Math.abs(dx) / width) : 0f;
        layout.setAlpha(1f - share * (1f - FAINTEST));
    }

    private static void springBack(View layout) {
        layout.animate().cancel();
        layout.animate().translationX(0f).alpha(1f).setDuration(SLIDE_MS).start();
    }

    private static void slideOut(View layout, float direction) {
        int width = layout.getWidth();
        float away = Math.signum(direction) * (width > 0 ? width : layout.getResources().getDisplayMetrics().widthPixels);
        layout.animate().cancel();
        layout.animate().translationX(away).alpha(0f).setDuration(SLIDE_MS).start();
        // TikTok may show the next alert in the same view, so put it back once it leaves the
        // window. If nothing takes it down (no dismiss listener yet), bring it back in place.
        layout.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}

            @Override public void onViewDetachedFromWindow(View view) {
                view.removeOnAttachStateChangeListener(this);
                view.animate().cancel();
                view.setTranslationX(0f);
                view.setAlpha(1f);
            }
        });
        layout.postDelayed(() -> {
            if (layout.isAttachedToWindow() && layout.getTranslationX() != 0f) springBack(layout);
        }, RESTORE_AFTER_MS);
    }

    private static void end(View layout) {
        Drag drag = DRAGS.remove(layout);
        if (drag != null) drag.velocity.recycle();
    }
}
