/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.blockauthor.OverlayGlyphDrawable;
import app.morphe.extension.tiktok.seekbar.SeekbarTime;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;
import app.morphe.extension.tiktok.wellbeing.FeedLock;
import app.morphe.extension.tiktok.wellbeing.SessionBudget;

/**
 * Collapse the bottom bar (#766): a small arrow at the end of the bottom tab bar, beside Profile.
 * A tap slides the whole bar away and leaves the arrow in the bottom corner, and the next tap
 * brings it back. While it's away the feed has the bar's height: the caption, the buttons and the
 * progress line go down to the lower edge.
 *
 * <p>The bar is never hidden, only moved below its frame and faded out. TikTok watches its
 * visibility, places the Inbox bubble by its tabs, and Hushfeed tells Clear display from a covered
 * feed by it, so all of those go on as if it stood where TikTok laid it out. What does ask where
 * it is leaves the slide out with {@link #slideOf}.
 *
 * <p>This class holds the state, the slide and the arrow. {@link VideoOverlayHider}'s pass does the
 * moving, by {@link #share}: 0 with the bar up, 1 with it away, and in between while it slides.
 *
 * <p>Every tab has the arrow, and one choice for all of them: 0.89.0 had it on the feed alone, and
 * Shop, Inbox and Profile kept an empty spot for it (#779). What stops at the bar's top there gets
 * the bar's place from {@link PageUnderBar}. Only a feed under a daily hold or a feed lock has the
 * bar whatever was chosen, with no arrow, and the choice is back once the hold is over.
 */
public final class CollapsibleBar {
    /** The arrow's side, all of which takes the tap. */
    static final int SIZE_DP = 40;
    private static final long SLIDE_MS = 200;
    /** How far above the lower edge the progress line and the caption stop, in dp. */
    static final int CLEAR_DP = 4;
    /** The same with the time at the end of that line, whose text is taller than the line. */
    static final int CLEAR_WITH_TIME_DP = 9;

    /** How far the bar has gone: 0 up, 1 away. Main thread only, like everything here. */
    private static float away;
    /** {@link #away} as this pass uses it: 0 in a window with no bar to put away. */
    private static float share;
    /** Whether this pass's window has a bar and the switch is on. */
    private static boolean offered;
    /** Whether a hold over the feed in front keeps the bar up. */
    private static boolean held;
    /** Where the bar is or is going. */
    private static boolean down;
    /** A tap slides the bar; anything else that moves it does so at once. */
    private static boolean tapped;
    @Nullable
    private static ValueAnimator slide;

    private static WeakReference<View> barReference = new WeakReference<>(null);
    private static WeakReference<View> arrowReference = new WeakReference<>(null);
    /** Bars moved down, with the offset written. */
    static final Map<View, Float> SLID = new WeakHashMap<>();
    /** End padding given up for the arrow, the bar's and the search strips': TikTok's own, then what this class wrote. */
    private static final Map<View, int[]> PADDED = new WeakHashMap<>();

    private CollapsibleBar() {
    }

    /**
     * Settles where the bar goes in this pass and answers {@link #share}. {@code bar} is the
     * window's tab bar, null in a window without one, whose pass moves nothing here.
     */
    static float update(Activity activity, @Nullable View bar, boolean wanted) {
        share = 0f;
        offered = held = false;
        if (bar == null) return 0f;
        try {
            offered = wanted && bar.getParent() instanceof FrameLayout;
            if (barReference.get() != bar) {
                // Another window's bar, or this one's built again: nothing to slide from.
                stop();
                barReference = new WeakReference<>(bar);
            }
            // The panel over a held feed leaves the bar free, as the way to the other tabs.
            held = offered && (SessionBudget.isLocked() || FeedLock.covers())
                    && FeedVisibility.feedTabPicked(activity);
            boolean next = offered && !held && Settings.BOTTOM_BAR_COLLAPSED.get();
            if (next != down) {
                down = next;
                Logger.printDebug(() -> "Bottom bar: " + (next ? "put away" : "back")
                        + (tapped ? ", tapped" : ", page or switch changed"));
                stop();
                if (tapped && SeeThroughBottomBar.animatorsEnabled()) slideTo(activity, next ? 1f : 0f);
            }
            if (slide == null) away = down ? 1f : 0f;
            share = away;
        } catch (Throwable error) {
            Logger.printException(() -> "Could not settle the bottom bar", error);
            stop();
            offered = held = false;
            down = false;
            share = away = 0f;
        }
        return share;
    }

    private static void slideTo(Activity activity, float end) {
        ValueAnimator animator = ValueAnimator.ofFloat(away, end);
        animator.setDuration(Math.round(SLIDE_MS * Math.abs(end - away)));
        animator.setInterpolator(new DecelerateInterpolator());
        WeakReference<Activity> window = new WeakReference<>(activity);
        animator.addUpdateListener(running -> {
            if (slide != running) return;
            away = (float) running.getAnimatedValue();
            pass(window.get());
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator ended) {
                if (slide != ended) return;
                slide = null;
                away = end;
                pass(window.get());
            }
        });
        slide = animator;
        animator.start();
    }

    private static void pass(@Nullable Activity activity) {
        if (activity != null) VideoOverlayHider.applyTo(activity);
    }

    private static void stop() {
        ValueAnimator running = slide;
        slide = null;
        if (running != null) running.cancel();
    }

    /** How far the bar has gone in this pass: 0 up, 1 away. */
    static float share() {
        return share;
    }

    /** True while the pass has to come by: the switch is on, or something is left to put back. */
    static boolean holdsAny() {
        return offered || !SLID.isEmpty() || !PADDED.isEmpty() || arrowReference.get() != null;
    }

    /** How far down {@code view} is moved as the tab bar, 0 for any other view or with the bar up. */
    public static float slideOf(View view) {
        if (SLID.isEmpty()) return 0f;
        Float wrote = SLID.get(view);
        return wrote != null && view.getTranslationY() == wrote ? wrote : 0f;
    }

    /**
     * Moves {@code bar} by this pass's share and fades it out ahead of the arrow: at half way it's
     * gone, so it never reads as a bar cut off by the screen's edge. {@code level} is the opacity
     * the fade gives it, and what's answered is the one left of it.
     */
    static int slideBar(View bar, int level) {
        if (share <= 0f && SLID.isEmpty()) return level;
        View mask = bar.getParent() instanceof View ? (View) bar.getParent() : null;
        boolean ours = share > 0f && bar == barReference.get() && mask != null;
        // The pill stands above the bar, so it takes that much more to be out of the frame.
        float full = ours ? Math.max(0, mask.getHeight() - bar.getTop()) + SeeThroughBottomBar.riseOver(bar) : 0f;
        VideoOverlayHider.offsetOwned(SLID, bar, Math.round(full * share));
        return ours ? fade(level) : level;
    }

    /** {@code level} with this pass's share of the bar faded out of it. */
    static int fade(int level) {
        return share <= 0f ? level : Math.round(level * Math.max(0f, 1f - 2f * share));
    }

    /** Where the frame around the bar ends for what's shown, above the phone's own gesture bar. */
    private static int floor(View mask) {
        return mask.getHeight() - mask.getPaddingBottom();
    }

    /**
     * The top of what the bar takes from the feed, in the window: its own top while it's up, and
     * the frame's lower edge once it's away.
     */
    static float edge(View bar) {
        float top = SeeThroughBottomBar.topInWindow(bar);
        if (share <= 0f || bar != barReference.get() || !(bar.getParent() instanceof View)) return top;
        View mask = (View) bar.getParent();
        float laid = top - bar.getTranslationY();
        float end = laid - bar.getTop() + floor(mask);
        return laid + (end - laid) * share;
    }

    /** How far above the lower edge the line and the caption stop, in px. */
    private static int clear(View view) {
        return SettingsUi.dp(view.getContext(), SeekbarTime.isEnabled() ? CLEAR_WITH_TIME_DP : CLEAR_DP);
    }

    /**
     * What's left of a lift over the bar's place, {@code gained} px with the bar up. Away, the
     * layer only keeps the gap the progress line needs under it.
     */
    static float lift(View layer, float gained) {
        return share <= 0f ? gained : Math.round(gained + (Math.min(gained, clear(layer)) - gained) * share);
    }

    /**
     * How far a layer that TikTok itself keeps {@code room} px clear of the cell's bottom comes
     * down, as on Following, whose pager reaches under the bar with no strip to take away.
     */
    static float drop(View layer, float room) {
        return share <= 0f ? 0f : Math.round(Math.max(0f, room - clear(layer)) * share);
    }

    /**
     * How much further a layer lifted by {@link #lift} or dropped by {@link #drop} still comes
     * down this slide, in px: 0 with the bar up or all the way away. What's left under it then is
     * where it ends up, which is what the buttons over the arrow are kept clear of on the way.
     */
    static float stillToLift(View layer, float gained) {
        return share <= 0f ? 0f : lift(layer, gained) - Math.round(Math.min(gained, clear(layer)));
    }

    static float stillToDrop(View layer, float room) {
        return share <= 0f ? 0f : Math.round(Math.max(0f, room - clear(layer))) - drop(layer, room);
    }

    /**
     * The offset of the progress line's {@code row}: {@code lift} px up for the pill while the bar
     * is up, and with its line just above the lower edge once it's away.
     */
    static float seekOffset(View row, float lift) {
        View bar = barReference.get();
        if (share <= 0f || bar == null || row.getParent() != bar.getParent() || row.getHeight() == 0) return 0f - lift;
        int line = row.getTop() + row.getHeight() / 2;
        int drop = Math.max(0, floor((View) row.getParent()) - clear(row) - line);
        return Math.round(-lift * (1f - share) + drop * share);
    }

    /** The arrow's side in px. */
    static int size(View view) {
        return SettingsUi.dp(view.getContext(), SIZE_DP);
    }

    /**
     * The room {@code view} leaves at its end for the arrow while the bar is away, in px. 0 with
     * the bar up, where the bar keeps its own room, and in a window without the arrow.
     */
    public static int roomAtEnd(View view) {
        View bar = barReference.get();
        if (away <= 0f || bar == null || bar.getRootView() != view.getRootView()) return 0;
        return Math.round(size(view) * away);
    }

    /** The arrow's top in the window once the bar is away, or null while the bar is up. */
    @Nullable
    static Float arrowTop() {
        View bar = barReference.get();
        if (share <= 0f || bar == null || !(bar.getParent() instanceof View)) return null;
        View mask = (View) bar.getParent();
        return SeeThroughBottomBar.topInWindow(mask) + floor(mask) - size(bar);
    }

    /**
     * Keeps the arrow and its room in the bar in step with this pass. {@code level} is the opacity
     * the fade gives the bar; the arrow shows wherever the bar does, or would.
     */
    static void apply(@Nullable View bar, int level) {
        try {
            if (bar == null) return;
            makeRoom(bar);
            View arrow = arrowReference.get();
            if (!offered) {
                // Another window's arrow stays; it goes with that window's own pass.
                if (arrow != null && (!arrow.isAttachedToWindow() || arrow.getRootView() == bar.getRootView())) {
                    remove(arrow);
                }
                return;
            }
            FrameLayout mask = (FrameLayout) bar.getParent();
            if (arrow == null || arrow.getParent() != mask) {
                if (arrow != null) remove(arrow);
                arrow = create(bar);
                int size = size(bar);
                // Last in the frame: the progress row lies over the bar's place and takes touches
                // near its line, and the arrow ends up beside it.
                mask.addView(arrow, new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.END));
                arrowReference = new WeakReference<>(arrow);
            }
            // Clear display takes the bar off, TikTok's own way or Hushfeed's, and the arrow with it.
            int visibility = !held && bar.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE;
            if (arrow.getVisibility() != visibility) arrow.setVisibility(visibility);
            color(arrow, bar);
            place(mask, bar, arrow);
            label(arrow);
            VideoOverlayHider.setFaded(arrow, level);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not place the bottom bar's arrow", error);
        }
    }

    /** In the middle of the bar, or of the pill over it, and down in the corner once that's gone. */
    private static void place(View mask, View bar, View arrow) {
        int size = size(bar);
        int rise = SeeThroughBottomBar.riseOver(bar);
        float middle = bar.getTop() + (bar.getHeight() - rise) / 2f;
        float up = bar.getHeight() == 0 ? 0f : middle - (floor(mask) - size / 2f);
        float offset = Math.round(up * (1f - share));
        if (arrow.getTranslationY() != offset) arrow.setTranslationY(offset);
        float turned = 180f * share;
        if (arrow.getRotation() != turned) arrow.setRotation(turned);
    }

    private static void label(View arrow) {
        String text = L10n.t(arrow.getContext(), down ? "Show the bottom bar" : "Hide the bottom bar");
        if (!text.contentEquals(arrow.getContentDescription() == null ? "" : arrow.getContentDescription())) {
            arrow.setContentDescription(text);
        }
    }

    private static View create(View bar) {
        View arrow = new View(bar.getContext());
        arrow.setClickable(true);
        arrow.setFocusable(true);
        SettingsUi.markAsButton(arrow);
        arrow.setOnClickListener(CollapsibleBar::toggle);
        return arrow;
    }

    /**
     * White over a dark edge, since with the bar away it lies on the video, whatever that shows.
     * On a light bar, and the light page over it, it's the other way around.
     */
    private static void color(View arrow, View bar) {
        boolean light = SeeThroughBottomBar.isLight(bar.getBackground())
                || bar instanceof ViewGroup && SeeThroughBottomBar.tabsOnLight((ViewGroup) bar);
        if (arrow.getBackground() instanceof Glyph && ((Glyph) arrow.getBackground()).onLight == light) return;
        arrow.setBackground(new Glyph(arrow, light));
    }

    private static final class Glyph extends LayerDrawable {
        final boolean onLight;

        Glyph(View arrow, boolean onLight) {
            super(new Drawable[] {
                    new OverlayGlyphDrawable(OverlayGlyphDrawable.Shape.CHEVRON,
                            onLight ? 0x99FFFFFF : 0x99000000, SettingsUi.dp(arrow.getContext(), 4)),
                    new OverlayGlyphDrawable(OverlayGlyphDrawable.Shape.CHEVRON,
                            onLight ? 0xF2161823 : 0xF2FFFFFF, SettingsUi.dp(arrow.getContext(), 2)),
            });
            this.onLight = onLight;
        }
    }

    private static void toggle(View arrow) {
        try {
            arrow.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            Settings.BOTTOM_BAR_COLLAPSED.save(!Settings.BOTTOM_BAR_COLLAPSED.get());
            tapped = true;
            pass(SeeThroughBottomBar.activityOf(arrow.getContext()));
        } catch (Throwable error) {
            Logger.printException(() -> "Could not move the bottom bar", error);
        } finally {
            tapped = false;
        }
    }

    /**
     * Has the tabs share the bar's width with the arrow, so it never lies over Profile. A bar that
     * TikTok narrows or pads itself, as on a tablet, gives only what's still missing.
     */
    private static void makeRoom(View bar) {
        int theirs = theirEnd(bar);
        int wanted = theirs;
        if (offered && !held && bar.getWidth() > 0) {
            View mask = (View) bar.getParent();
            boolean mirrored = bar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int beside = Math.max(0, mirrored ? bar.getLeft() : mask.getWidth() - bar.getRight());
            boolean pill = SeeThroughBottomBar.riseOver(bar) > 0;
            int pillSide = pill ? SettingsUi.dp(bar.getContext(), SeeThroughBottomBar.PILL_MIN_SIDE_DP) : 0;
            wanted = Math.max(theirs, size(bar) - beside - pillSide);
        }
        padEnd(bar, theirs, wanted);
    }

    /**
     * Ends what a search, playlist or shop {@code strip} shows short of the arrow while the bar is
     * away: it lies along the lower edge then, with its own button at the end the arrow stands at.
     * Over a row of buttons moved to the bottom it's well above the arrow already.
     */
    static void clearEnd(View strip) {
        View bar = barReference.get();
        boolean beside = share > 0f && !BottomVideoActions.under(strip)
                && bar != null && bar.getRootView() == strip.getRootView();
        if (!beside && PADDED.isEmpty()) return;
        int theirs = theirEnd(strip);
        padEnd(strip, theirs, beside ? theirs + size(strip) : theirs);
    }

    /** TikTok's own end padding of {@code view}, under whatever this class wrote there. */
    private static int theirEnd(View view) {
        int[] held = PADDED.get(view);
        int now = view.getPaddingEnd();
        return held != null && now == held[1] ? held[0] : now;
    }

    private static void padEnd(View view, int theirs, int wanted) {
        if (wanted == theirs) PADDED.remove(view);
        else PADDED.put(view, new int[] {theirs, wanted});
        if (view.getPaddingEnd() != wanted) {
            view.setPaddingRelative(view.getPaddingStart(), view.getPaddingTop(), wanted, view.getPaddingBottom());
        }
    }

    /** The arrow while it's on screen in {@code root}'s window, for what fades the controls as one. */
    @Nullable
    static View shownArrow(View root) {
        View arrow = arrowReference.get();
        return arrow != null && arrow.isShown() && arrow.getRootView() == root.getRootView() ? arrow : null;
    }

    private static void remove(View arrow) {
        VideoOverlayHider.setFaded(arrow, 100);
        if (arrow.getParent() instanceof ViewGroup) ((ViewGroup) arrow.getParent()).removeView(arrow);
        arrowReference = new WeakReference<>(null);
    }

    @Nullable
    static View arrowForTests() {
        return arrowReference.get();
    }

    static void resetForTests() {
        stop();
        View arrow = arrowReference.get();
        if (arrow != null) remove(arrow);
        for (View bar : new ArrayList<>(SLID.keySet())) VideoOverlayHider.offsetOwned(SLID, bar, 0f);
        SLID.clear();
        PADDED.clear();
        barReference = new WeakReference<>(null);
        away = share = 0f;
        offered = held = down = tapped = false;
    }
}
