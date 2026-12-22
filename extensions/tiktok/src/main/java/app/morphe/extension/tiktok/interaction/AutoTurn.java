/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.content.Context;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.widget.Scroller;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The slide to the next video when nobody swiped (#732). TikTok starts the slide's clock and then,
 * before the first frame is drawn, gets the next video ready. Its curve does most of the distance
 * in the first fifth of the time, which suits a swipe that's already moving. From a standstill the
 * first frame anyone saw was more than halfway there, and the rest crept in. This slide speeds up
 * and slows down evenly, and its clock runs on frames that were drawn.
 */
public final class AutoTurn {
    private static final String FAMILY = "auto-advance";

    /**
     * What the pager should slide with, as a page turn starts. A swipe gets TikTok's own scroller.
     * {@code autoPlayed} is TikTok's mark on its auto scroll. Auto-advance on a profile's videos
     * and the landscape player turn pages without it, but from a page at rest, which a finger
     * never leaves behind.
     */
    public static Scroller scroller(View pager, Scroller current, boolean autoPlayed) {
        try {
            Slide slide = current instanceof Slide ? (Slide) current : null;
            if (on(pager) && (autoPlayed || atRest(pager))) {
                return slide != null ? slide : new Slide(pager.getContext(), current);
            }
            return slide != null ? slide.stock : current;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "page turn", failure);
            return current;
        }
    }

    private static boolean on(View pager) {
        return Settings.AUTO_ADVANCE.get() || AutoAdvance.menuRowShown()
                || Settings.FULL_SCREEN_NEXT_VIDEOS.get() && LandscapeControls.viewer(pager.getContext()) != null;
    }

    private static boolean atRest(View pager) {
        int page = pager.getHeight() - pager.getPaddingTop() - pager.getPaddingBottom();
        return page > 0 && pager.getScrollY() % page == 0;
    }

    /** The share of the slide that's done, eased. The scroller's own time isn't used. */
    private static final class Ease implements Interpolator {
        float share;

        @Override public float getInterpolation(float time) {
            return (float) (0.5 - Math.cos(share * Math.PI) / 2);
        }
    }

    static final class Slide extends Scroller {
        /** Longer than this between two frames is a stall, and the slide goes on from where it was. */
        private static final long STALL_MS = 50;
        private static final long FRAME_MS = 16;
        /** The scroller ends by itself this long after it should have, if nothing is drawn. */
        private static final int GRACE_MS = 2_000;

        final Scroller stock;
        private final Ease ease;
        private int length;
        private long shown;
        private long last = -1;

        Slide(Context context, Scroller stock) {
            this(context, stock, new Ease());
        }

        private Slide(Context context, Scroller stock, Ease ease) {
            super(context, ease);
            this.stock = stock;
            this.ease = ease;
        }

        @Override public void startScroll(int x, int y, int dx, int dy, int duration) {
            length = Math.max(1, duration);
            shown = 0;
            last = -1;
            ease.share = 0;
            super.startScroll(x, y, dx, dy, length + GRACE_MS);
        }

        @Override public boolean computeScrollOffset() {
            if (isFinished()) return false;
            long now = AnimationUtils.currentAnimationTimeMillis();
            if (last >= 0) shown += now - last > STALL_MS ? FRAME_MS : now - last;
            last = now;
            ease.share = Math.min(1f, shown / (float) length);
            boolean moving = super.computeScrollOffset();
            if (ease.share >= 1f) forceFinished(true);
            return moving;
        }
    }

    private AutoTurn() {}
}
