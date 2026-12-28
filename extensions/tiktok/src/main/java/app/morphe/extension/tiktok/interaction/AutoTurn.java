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

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The slide to the next video. When nobody swiped (#732), TikTok starts the slide's clock and then,
 * before the first frame is drawn, gets the next video ready. Its curve does most of the distance
 * in the first fifth of the time, which suits a swipe that's already moving. From a standstill the
 * first frame anyone saw was more than halfway there, and the rest crept in. This slide speeds up
 * and slows down evenly, and its clock runs on frames that were drawn.
 *
 * <p>After a swipe, Slower swipes in the feed makes TikTok's time longer and its stop softer (#799).
 */
public final class AutoTurn {
    private static final String FAMILY = "auto-advance";
    private static final String SWIPES = "slower swipes";
    /** {@link #letGoAt} answers this to leave the release to TikTok. */
    private static final float TIKTOKS = -1;
    /** A finger that moved less than this since it caught the slide was only touching it. */
    private static final int STILL_DP = 8;

    /** The slowed slide the finger on the screen stopped, until it lets go or the pager slides again. */
    private static WeakReference<SwipeSlide> caught = new WeakReference<>(null);

    /**
     * What the pager should slide with, as a page turn starts. A swipe gets TikTok's own scroller,
     * or a slower one while that option is on. {@code autoPlayed} is TikTok's mark on its auto
     * scroll. Auto-advance on a profile's videos and the landscape player turn pages without it,
     * but from a page at rest, which a finger never leaves behind.
     */
    public static Scroller scroller(View pager, Scroller current, boolean autoPlayed) {
        try {
            caught.clear();
            Slide slide = current instanceof Slide ? (Slide) current : null;
            Scroller stock = slide != null ? slide.stock : current;
            SwipeSlide swipe = slide instanceof SwipeSlide ? (SwipeSlide) slide : null;
            if (on(pager) && (autoPlayed || atRest(pager))) {
                return slide != null && swipe == null ? slide : new Slide(pager.getContext(), stock);
            }
            float times = autoPlayed || page(pager) <= 0 || atRest(pager) ? 1 : times();
            if (times <= 1) return stock;
            if (swipe == null) swipe = new SwipeSlide(pager, stock);
            swipe.times = times;
            HookStatus.bound(SWIPES, "slide");
            return swipe;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "page turn", failure);
            return current;
        }
    }

    /**
     * Where the pager should think it is as a finger lets go, in pages, or less than zero for where
     * it is. TikTok turns one page from the page on screen, so a second swipe that caught a slide
     * halfway only finished the first one, and a tap could send it back. Its own slide is over too
     * soon for that to show, but a slowed one isn't. So a slide a finger caught counts as already on
     * the page it was going to, and TikTok decides from there. {@code moved} is how far the finger
     * went and {@code velocity} how fast, both below zero for a swipe up.
     */
    public static float letGoAt(View pager, int page, float offset, int velocity, int moved) {
        try {
            SwipeSlide slide = caught.get();
            if (slide == null || slide.pager.get() != pager) return TIKTOKS;
            caught.clear();
            Object current = Reflect.required(pager, "getCurrentItem", SWIPES);
            if (!(current instanceof Integer)) return TIKTOKS;
            int heading = (Integer) current;
            HookStatus.bound(SWIPES, "caught slide");
            float density = pager.getResources().getDisplayMetrics().density;
            if (Math.abs(moved) < STILL_DP * density) return heading;
            if (velocity < 0 && moved < 0 && page < heading) return heading;
            // Just short of the page, so the one before it is the page on screen.
            if (velocity > 0 && moved > 0 && page >= heading && offset > 0 && heading > 0) return heading - 0.01f;
            return TIKTOKS;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(SWIPES, "let go", failure);
            return TIKTOKS;
        }
    }

    private static boolean on(View pager) {
        return Settings.AUTO_ADVANCE.get() || AutoAdvance.menuRowShown()
                || Settings.FULL_SCREEN_NEXT_VIDEOS.get() && LandscapeControls.viewer(pager.getContext()) != null;
    }

    /** How many times as long as TikTok's a swipe's slide takes. */
    private static float times() {
        String times = Settings.SLOWER_FEED_SWIPES.get();
        if (times.equals(Settings.SLOWER_FEED_SWIPES.defaultValue)) return 1;
        try {
            return Math.min(3, Float.parseFloat(times));
        } catch (NumberFormatException notOurs) {
            return 1;
        }
    }

    /** Auto-advance slide speed (#732) as a share of TikTok's time: fast is 0.6, slow 1.6. */
    static final float FAST_SLIDE = 0.6f;
    static final float SLOW_SLIDE = 1.6f;

    static float slideSpeed() {
        String speed = Settings.AUTO_ADVANCE_SLIDE_SPEED.get();
        if ("fast".equals(speed)) return FAST_SLIDE;
        if ("slow".equals(speed)) return SLOW_SLIDE;
        return 1;
    }

    private static int page(View pager) {
        return pager.getHeight() - pager.getPaddingTop() - pager.getPaddingBottom();
    }

    private static boolean atRest(View pager) {
        int page = page(pager);
        return page > 0 && pager.getScrollY() % page == 0;
    }

    /** The share of the slide that's done, eased. The scroller's own time isn't used. */
    private static class Ease implements Interpolator {
        float share;

        @Override public float getInterpolation(float time) {
            return (float) (0.5 - Math.cos(share * Math.PI) / 2);
        }
    }

    /** Moving from the start, as the finger was, with a longer stop than TikTok's fifth power. */
    private static final class SoftStop extends Ease {
        @Override public float getInterpolation(float time) {
            float left = 1 - share;
            return 1 - left * left * left;
        }
    }

    static class Slide extends Scroller {
        /** Longer than this between two frames is a stall, and the slide goes on from where it was. */
        static final long STALL_MS = 50;
        static final long FRAME_MS = 16;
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

        /** How far into the slide its first frame is. */
        long firstFrame() {
            return 0;
        }

        /** How many times TikTok's time this slide takes: Auto-advance slide speed's (#732). */
        float stretch() {
            return slideSpeed();
        }

        /** How far into the slide a frame goes that came this long after the one before it. */
        long step(long gap) {
            return gap > STALL_MS ? FRAME_MS : gap;
        }

        @Override public void startScroll(int x, int y, int dx, int dy, int duration) {
            length = Math.max(1, Math.round(duration * stretch()));
            shown = 0;
            last = -1;
            ease.share = 0;
            super.startScroll(x, y, dx, dy, length + GRACE_MS);
        }

        @Override public boolean computeScrollOffset() {
            if (isFinished()) return false;
            long now = AnimationUtils.currentAnimationTimeMillis();
            shown += last < 0 ? firstFrame() : step(now - last);
            last = now;
            ease.share = Math.min(1f, shown / (float) length);
            boolean moving = super.computeScrollOffset();
            if (ease.share >= 1f) forceFinished(true);
            return moving;
        }
    }

    /** The slide after a swipe, some times as long as TikTok's (#799). */
    static final class SwipeSlide extends Slide {
        final WeakReference<View> pager;
        float times = 1;
        private long before;

        SwipeSlide(View pager, Scroller stock) {
            super(pager.getContext(), stock, new SoftStop());
            this.pager = new WeakReference<>(pager);
        }

        /** The finger already moved the page, so the slide doesn't hold still for a frame. */
        @Override long firstFrame() {
            return FRAME_MS;
        }

        /** A swipe's time is stretched by Slower swipes in startScroll, never by Auto-advance's speed. */
        @Override float stretch() {
            return 1;
        }

        /**
         * TikTok gets the next video ready right after the finger lifts, and the frame after that
         * is late by less than a stall. The slide is fastest there, so a quarter of the screen went
         * by in one jump. One late frame counts as a normal one, and only a second in a row means
         * the phone draws that slowly.
         */
        @Override long step(long gap) {
            long step = Math.min(gap, Math.max(FRAME_MS, before));
            before = Math.min(gap, STALL_MS);
            return step;
        }

        @Override public void startScroll(int x, int y, int dx, int dy, int duration) {
            before = 0;
            super.startScroll(x, y, dx, dy, Math.round(duration * times));
        }

        /** What the pager calls as a finger comes down on a slide that's still going. */
        @Override public void abortAnimation() {
            if (!isFinished()) caught = new WeakReference<>(this);
            super.abortAnimation();
        }
    }

    private AutoTurn() {}
}
