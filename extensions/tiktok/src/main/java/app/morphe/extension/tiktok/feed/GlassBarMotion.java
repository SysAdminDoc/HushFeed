/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import app.morphe.extension.tiktok.settings.Settings;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Glass bar motion (#573): the main feed's glass pill moves with the hand and with the feed. A
 * finger held anywhere on the pill swells it a little and lights the glass out from under the
 * finger, the light following the finger along the bar; let go, it springs back the way a held
 * lens does ({@link SeeThroughBottomBar#liquidPress}). While the feed scrolls under it the pill
 * squishes, flatter and a touch wider the faster the feed goes, and eases back as it settles.
 *
 * <p>The overlay pass hands over the feed's pager under the bar ({@link #followFeed}), and the
 * glass reads how far that pager scrolled before each frame ({@link #frame}): a scroll draws a
 * frame for each step, so nothing is polled, and a glass still moving asks for the next one. The
 * pill and what it carries move, the lens included, while the tabs stay where they are. Off to
 * begin with, and like Light the glass rim only on Android 13 and up. With the system's
 * animations off the pill neither squishes nor swells, and a held finger only lights it.
 *
 * <p>With Smaller bar while you scroll (#874) the whole bar, tabs included, also gets smaller while
 * a swipe moves the page over it, the feed, a profile or the Inbox alike, and springs back once the
 * page stops. The window's own word that something in it scrolled stands for every kind of page, and
 * only a finger that dragged the page up or down starts it: a LIVE's chat scrolls by itself.
 *
 * <p>Main thread only, as the bar's drawing is.
 */
final class GlassBarMotion {
    /** How much flatter the pill gets at most while the feed scrolls, as a share of its height. */
    static final float SQUISH_MAX = 0.12f;
    /** How much wider the pill gets for each bit it goes flatter. */
    static final float SQUISH_WIDEN = 0.35f;
    /** The feed's speed, in dp per ms, where the squish starts, and where it's full. */
    static final float SQUISH_FROM = 0.3f, SQUISH_FULL = 4f;
    /** How quickly, in ms, the squish follows a faster feed, and settles once it slows. */
    static final float SQUISH_RISE_MS = 40f, SQUISH_SETTLE_MS = 140f;
    /** A settling squish below this is done. */
    static final float SQUISH_REST = 0.002f;
    /** A gap between frames longer than this, in ms, starts the speed over: nothing watched the feed meanwhile. */
    static final long FRAME_GAP_MS = 100;
    /** How much larger a fully held pill is. */
    static final float PRESS_SWELL = 0.04f;
    /** The light under a held finger at its brightest: white on the dark glass, dark on the light one. */
    static final int PRESS_GLOW = 0x40FFFFFF, PRESS_GLOW_ON_LIGHT = 0x1F000000;
    /** How far that light reaches from the finger, as a share of the pill's width. */
    static final float GLOW_REACH = 0.6f;

    /** How much smaller the whole bar gets while the page moves, as a share of its size. */
    static final float SHRINK = 0.14f;
    /** The spring that takes the bar there and back: how stiff, and how soon its bounce dies down. */
    static final float SPRING = 273f, SPRING_DAMPING = 20.5f;
    /** A bar this close to its size and this slow has settled. */
    static final float SHRINK_REST = 0.002f;
    /** With the finger up and nothing scrolled for this long, in ms, the page has stopped. */
    static final long QUIET_MS = 110;
    /** A page still scrolling this long after the finger left, in ms, scrolls by itself. */
    static final long GLIDE_MAX_MS = 3_000;

    /** Each bar's motion, kept only as long as the bar is. */
    private static final Map<View, Motion> BARS = new WeakHashMap<>();

    private GlassBarMotion() {
    }

    /** Whether this Android moves the glass at all. */
    static boolean supported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    /** True while the switch is on, Hushfeed isn't paused and the phone can draw it. */
    static boolean wanted() {
        return supported() && Settings.GLASS_BAR_MOTION.get();
    }

    /** True while the whole bar also gets smaller with a moving page. */
    static boolean shrinks() {
        return wanted() && Settings.GLASS_BAR_SHRINK.get() && SeeThroughBottomBar.animatorsEnabled();
    }

    /**
     * How squished the pill wants to be with the feed moving {@code pxPerMs} either way at
     * {@code density}: nothing below {@link #SQUISH_FROM} dp a ms, rising evenly to
     * {@link #SQUISH_MAX} at {@link #SQUISH_FULL} and staying there.
     */
    static float squishFor(float pxPerMs, float density) {
        float dpPerMs = Math.abs(pxPerMs) / Math.max(0.1f, density);
        if (!(dpPerMs > SQUISH_FROM)) return 0f;
        return SQUISH_MAX * Math.min(1f, (dpPerMs - SQUISH_FROM) / (SQUISH_FULL - SQUISH_FROM));
    }

    /**
     * The squish {@code elapsed} ms on from {@code level}, heading for {@code target}: quickly
     * toward a deeper one, more slowly back, and at rest once it settles under {@link #SQUISH_REST}.
     */
    static float follow(float level, float target, long elapsed) {
        if (elapsed <= 0) return level;
        float constant = target > level ? SQUISH_RISE_MS : SQUISH_SETTLE_MS;
        float next = target + (level - target) * (float) Math.exp(-elapsed / constant);
        return next < SQUISH_REST && target < SQUISH_REST ? 0f : next;
    }

    /** How much wider the pill is drawn {@code squish}ed and {@code press}ed. */
    static float scaleX(float squish, float press) {
        return (1f + SQUISH_WIDEN * squish) * (1f + PRESS_SWELL * press);
    }

    /** How much taller the pill is drawn {@code squish}ed and {@code press}ed: under 1 is flatter. */
    static float scaleY(float squish, float press) {
        return (1f - squish) * (1f + PRESS_SWELL * press);
    }

    /** The light's alpha at the finger for {@code color} with the glass {@code press}ed and drawn at {@code alpha}. */
    static int glowAlpha(int color, float press, int alpha) {
        float share = Math.max(0f, Math.min(1f, press));
        return Math.round(Color.alpha(color) * share * Math.max(0, Math.min(255, alpha)) / 255f);
    }

    /**
     * The overlay pass's word on {@code bar}: {@code pager} is the main feed's pager under it, or
     * null when the feed isn't in front. Nothing is kept without the switch.
     */
    static void followFeed(View bar, View pager) {
        if (bar == null) return;
        Motion motion = BARS.get(bar);
        if (pager == null || !wanted()) {
            if (motion != null) motion.pager = null;
            return;
        }
        if (motion == null) BARS.put(bar, motion = new Motion());
        if (motion.pager == null || motion.pager.get() != pager) {
            motion.pager = new WeakReference<>(pager);
            motion.sampled = false;
        }
    }

    /** A finger went down on {@code bar}'s glass at {@code x}, in the bar's pixels ({@code held}), or let go of it. */
    static void press(View bar, boolean held, float x) {
        if (bar == null) return;
        Motion motion = BARS.get(bar);
        if (motion == null) {
            if (!held || !wanted()) return;
            BARS.put(bar, motion = new Motion());
        }
        // Let go, the light fades where the finger last was.
        if (held && !Float.isNaN(x)) motion.pressX = x;
        if (held == motion.held) return;
        long now = SystemClock.uptimeMillis();
        motion.pressFrom = pressAt(motion, now);
        motion.held = held;
        motion.heldChange = Math.max(1L, now);
    }

    /**
     * Before each of {@code bar}'s frames at {@code now}: how far the feed scrolled since the
     * last one sets how squished the glass wants to be. True while the glass still moves, so the
     * frame should draw it again.
     */
    static boolean frame(View bar, long now, float density) {
        Motion motion = BARS.get(bar);
        if (motion == null) return false;
        if (!wanted()) {
            tabsBack(bar);
            BARS.remove(bar);
            return true;
        }
        motion.watch(shrinks() ? bar : null);
        if (now <= motion.steppedAt) return moving(motion, now);
        long step = motion.steppedAt == 0 ? 0 : now - motion.steppedAt;
        motion.steppedAt = now;
        float target = 0f;
        View pager = motion.pager == null ? null : motion.pager.get();
        if (pager != null && pager.isAttachedToWindow() && SeeThroughBottomBar.animatorsEnabled()) {
            int scroll = pager.getScrollY();
            int moved = scroll - motion.lastScroll;
            // A jump of a page or more in one frame is the pager being rebuilt, not a scroll.
            if (motion.sampled && step > 0 && step <= FRAME_GAP_MS && Math.abs(moved) < Math.max(1, pager.getHeight())) {
                target = squishFor(moved / (float) step, density);
            }
            motion.lastScroll = scroll;
            motion.sampled = true;
        } else {
            motion.sampled = false;
        }
        motion.squish = SeeThroughBottomBar.animatorsEnabled() ? follow(motion.squish, target, step) : 0f;
        if (shrinks()) {
            motion.settlePage(now);
            motion.spring(Math.min(step, FRAME_GAP_MS));
        } else {
            motion.stopShrink();
        }
        return moving(motion, now);
    }

    /**
     * A touch of the window {@code bar} is in, before the page gets it. One that starts off the bar
     * and goes up or down further than sideways drags the page.
     */
    static void touched(View bar, MotionEvent event) {
        if (!shrinks()) return;
        Motion motion = BARS.get(bar);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (motion == null) BARS.put(bar, motion = new Motion());
            int[] place = new int[2];
            bar.getLocationOnScreen(place);
            motion.downX = event.getRawX();
            motion.downY = event.getRawY();
            motion.onPage = bar.isShown() && event.getRawY() < place[1];
            motion.dragged = false;
            return;
        }
        if (motion == null || !motion.onPage) return;
        if (action == MotionEvent.ACTION_MOVE && !motion.dragged) {
            float up = Math.abs(event.getRawY() - motion.downY);
            if (up < ViewConfiguration.get(bar.getContext()).getScaledTouchSlop()
                    || up <= Math.abs(event.getRawX() - motion.downX)) return;
            motion.dragged = true;
            motion.draggedAt = SystemClock.uptimeMillis();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            motion.onPage = false;
            if (!motion.dragged) return;
            motion.dragged = false;
            motion.liftedAt = SystemClock.uptimeMillis();
            // A page that had stopped under the finger draws no frame of its own anymore.
            bar.postInvalidateOnAnimation();
        }
    }

    /** How large the bar is drawn with its shrink at {@code level}: 1 is its full size. */
    static float sizeAt(float level) {
        return 1f - SHRINK * level;
    }

    /** Takes {@code bar}'s tabs along with its glass, whose {@code pill} they stand on. */
    static void carryTabs(ViewGroup bar, Rect pill) {
        Motion motion = BARS.get(bar);
        float size = motion == null || pill.isEmpty() ? 1f : sizeAt(motion.shrink);
        if (size == 1f) {
            tabsBack(bar);
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        motion.carries = true;
        for (int i = 0; i < bar.getChildCount(); i++) {
            View tab = bar.getChildAt(i);
            // Over whatever place and size the tab has, so nothing else that moves tabs is in the way.
            motion.along.setScale(size, size, pill.exactCenterX() - tab.getLeft(), pill.bottom - tab.getTop());
            tab.setAnimationMatrix(motion.along);
        }
    }

    /** Draws {@code bar}'s tabs at their own size again. */
    static void tabsBack(View bar) {
        Motion motion = BARS.get(bar);
        if (motion == null || !motion.carries || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        motion.carries = false;
        ViewGroup tabs = (ViewGroup) bar;
        for (int i = 0; i < tabs.getChildCount(); i++) tabs.getChildAt(i).setAnimationMatrix(null);
    }

    /**
     * Scales {@code canvas} for {@code bar}'s glass around the middle of {@code pill} and
     * answers what to restore it to, or -1 when the glass sits as it is.
     */
    static int transform(Canvas canvas, View bar, Rect pill, long now) {
        Motion motion = BARS.get(bar);
        if (motion == null || pill.isEmpty() || !wanted() || !SeeThroughBottomBar.animatorsEnabled()) return -1;
        float press = pressAt(motion, now);
        float sx = scaleX(motion.squish, press), sy = scaleY(motion.squish, press);
        float size = sizeAt(motion.shrink);
        if (sx == 1f && sy == 1f && size == 1f) return -1;
        int saved = canvas.save();
        canvas.scale(size, size, pill.exactCenterX(), pill.bottom);
        canvas.scale(sx, sy, pill.exactCenterX(), pill.exactCenterY());
        return saved;
    }

    /**
     * The light under a finger holding {@code bar}'s glass, over {@code pill} with
     * {@code radius} corners, dark over the {@code onLight} glass, at {@code alpha}.
     */
    static void glow(Canvas canvas, View bar, Rect pill, float radius, boolean onLight, int alpha, long now) {
        Motion motion = BARS.get(bar);
        if (motion == null || pill.isEmpty() || Float.isNaN(motion.pressX) || !wanted()) return;
        int color = onLight ? PRESS_GLOW_ON_LIGHT : PRESS_GLOW;
        int strength = glowAlpha(color, pressAt(motion, now), alpha);
        if (strength <= 0) return;
        int rgb = color & 0x00FFFFFF;
        float x = Math.max(pill.left, Math.min(pill.right, motion.pressX));
        motion.light.setShader(new RadialGradient(x, pill.exactCenterY(), Math.max(1f, pill.width() * GLOW_REACH),
                new int[]{rgb | (strength << 24), rgb}, null, Shader.TileMode.CLAMP));
        motion.box.set(pill);
        canvas.drawRoundRect(motion.box, radius, radius, motion.light);
    }

    /** How pressed {@code motion}'s glass is at {@code now}: 0 at rest, 1 fully held, a little under 0 as it wobbles back. */
    private static float pressAt(Motion motion, long now) {
        if (motion.heldChange == 0) return 0f;
        if (!SeeThroughBottomBar.animatorsEnabled()) return motion.held ? 1f : 0f;
        return SeeThroughBottomBar.liquidPress(now - motion.heldChange, motion.held, motion.pressFrom);
    }

    /** Whether the squish or the press still changes, so the next frame has to draw. */
    private static boolean moving(Motion motion, long now) {
        if (motion.squish > 0f || motion.shrinking()) return true;
        if (motion.heldChange == 0 || !SeeThroughBottomBar.animatorsEnabled()) return false;
        long since = now - motion.heldChange;
        return since < (motion.held ? SeeThroughBottomBar.LIQUID_PRESS_MS : SeeThroughBottomBar.LIQUID_RELEASE_MS);
    }

    /** One bar's glass: the pager it watches, its squish and the finger holding it. */
    private static final class Motion implements ViewTreeObserver.OnScrollChangedListener {
        WeakReference<View> pager;
        /** The pager's scroll at the last frame, and whether that frame read it. */
        int lastScroll;
        boolean sampled;
        /** When the squish last stepped, 0 before the first frame. */
        long steppedAt;
        float squish;
        boolean held;
        /** When {@link #held} last changed, 0 before it ever did, and how pressed the glass was then. */
        long heldChange;
        float pressFrom;
        /** Where the finger holding the glass is, or last was, in the bar's pixels. */
        float pressX = Float.NaN;
        /** Where the finger on the page went down, and whether it did so off the bar. */
        float downX, downY;
        boolean onPage;
        /** Whether that finger drags up or down, since when, and when the last one that did lifted. */
        boolean dragged;
        long draggedAt, liftedAt;
        /** When anything in the window last scrolled. */
        long scrolledAt;
        /** Whether a drag moved the page and it hasn't stopped since. */
        boolean pageMoves;
        /** How far the bar has shrunk, 0 at full size, and how fast that changes, per second. */
        float shrink, shrinkSpeed;
        /** Whether the tabs are drawn at the glass's size right now. */
        boolean carries;
        /** The window's observer this listens to. */
        private WeakReference<ViewTreeObserver> heard;
        final Matrix along = new Matrix();
        final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF box = new RectF();

        /** Hears every scroll in {@code bar}'s window, or none for null. */
        void watch(View bar) {
            ViewTreeObserver now = bar == null ? null : bar.getViewTreeObserver();
            ViewTreeObserver before = heard == null ? null : heard.get();
            if (now == before && (now == null || now.isAlive())) return;
            if (before != null && before.isAlive()) before.removeOnScrollChangedListener(this);
            heard = null;
            if (now == null || !now.isAlive()) return;
            now.addOnScrollChangedListener(this);
            heard = new WeakReference<>(now);
        }

        @Override public void onScrollChanged() {
            scrolledAt = SystemClock.uptimeMillis();
            if (dragged && scrolledAt >= draggedAt) pageMoves = true;
        }

        /** The page stops once the finger is off it and nothing has scrolled for a moment. */
        void settlePage(long now) {
            if (!pageMoves || dragged) return;
            if (now - Math.max(scrolledAt, liftedAt) > QUIET_MS || now - liftedAt > GLIDE_MAX_MS) pageMoves = false;
        }

        /** Takes the shrink {@code ms} on toward where the page wants it, in steps small enough to stay steady. */
        void spring(long ms) {
            float target = pageMoves ? 1f : 0f;
            for (long left = ms; left > 0; left -= 4) {
                float step = Math.min(4, left) / 1000f;
                shrinkSpeed += (SPRING * (target - shrink) - SPRING_DAMPING * shrinkSpeed) * step;
                shrink += shrinkSpeed * step;
            }
            if (Math.abs(target - shrink) < SHRINK_REST && Math.abs(shrinkSpeed) < SHRINK_REST * 10f) {
                shrink = target;
                shrinkSpeed = 0f;
            }
        }

        void stopShrink() {
            pageMoves = dragged = false;
            shrink = shrinkSpeed = 0f;
        }

        /** Whether the size still changes, or a page the finger has left has yet to stop. */
        boolean shrinking() {
            return pageMoves && !dragged || shrink != (pageMoves ? 1f : 0f);
        }
    }
}
