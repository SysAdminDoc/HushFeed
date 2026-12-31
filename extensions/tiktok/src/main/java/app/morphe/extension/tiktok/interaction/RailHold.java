/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.content.Context;
import android.graphics.RectF;
import android.os.Handler;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.download.OriginalPhotos;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * A long press on the Comment, Share or Favorites button plays the video at the hold speed while
 * it's held (upstream #87), the way a long press did before TikTok gave those buttons menus of
 * their own.
 *
 * <p>TikTok's hold gesture sits on the feed cell, sees every touch and speeds a video up when a
 * press lands near the left or right edge of the screen, where the side buttons are. As the press
 * lands it asks the buttons whether the press is on one of them, and a press on one is not a
 * hold. So the patch answers "not on it" for a chosen button, and TikTok's own hold runs there:
 * the hold speed, its banner, the pull-down lock and the release. The button's own long press,
 * the emoji row on Comment, the quick share row on Share and the new collection offer on
 * Favorites, is skipped for that press, so a hold doesn't open a menu too, and letting go doesn't
 * count as a tap. Comment's and Favorites' are skipped in the method that opens the menu, and
 * Share's by wrapping the listeners TikTok sets.
 *
 * <p>Only a press the hold check let through skips the menu, and only while TikTok still means to
 * hold it. The check turns a press down before it asks the buttons when Hushfeed has the edge for
 * a seek or the long press for an action of its own, and when TikTok won't speed up at all. TikTok
 * drops a hold it hasn't started yet when the finger moves off the spot or a second finger lands,
 * and ends every press on release, and each of those forgets the pass. The menu then opens as it
 * always did, as long as the button's own timer hasn't fired yet. Favorites' fires at 200 ms,
 * before the hold starts at 300 ms, so a release between the two gets neither.
 */
public final class RailHold {
    static final String FAMILY = "rail hold";

    /**
     * How long past the long-press timeout a long press still belongs to the press the hold check
     * let through. The check runs as the press lands and the long press comes a timeout later.
     */
    static final long GRACE_MS = 1_000;

    /** A side button a hold can be chosen for, and when the check last let a press on it through. */
    enum Button {
        COMMENT("comment", Settings.RAIL_HOLD_COMMENT),
        SHARE("share", Settings.RAIL_HOLD_SHARE),
        FAVORITES("favorites", Settings.RAIL_HOLD_FAVORITES);

        final String label;
        final BooleanSetting setting;
        /** In uptime, or -1. Touched on the main thread only, where TikTok's touches run. */
        long heldAt = -1;

        Button(String label, BooleanSetting setting) {
            this.label = label;
            this.setting = setting;
        }

        /** TikTok's hold check asks whether a press is on this button, where a hold doesn't start. */
        boolean stopsHold(boolean onButton) {
            HookStatus.bound(FAMILY, label + " check");
            if (!onButton || !setting.get() || (this == FAVORITES && holdDownloads())) return onButton;
            HookStatus.bound(FAMILY, "held on " + label);
            heldAt = SystemClock.uptimeMillis();
            return false;
        }

        /** This button in every cell TikTok still holds. */
        Collection<View> views() {
            if (this == COMMENT) return GestureActions.commentButtons();
            Collection<View> views = new ArrayList<>();
            for (Map.Entry<View, Button> seen : SEEN.entrySet()) {
                if (seen.getValue() == this) views.add(seen.getKey());
            }
            return views;
        }

        /** Whether the long press on this button now is one the hold check just let through. */
        boolean heldJustNow() {
            return heldAt >= 0 && setting.get()
                    && SystemClock.uptimeMillis() - heldAt <= ViewConfiguration.getLongPressTimeout() + GRACE_MS;
        }

        /** TikTok's long press on this button, about to open its menu. True skips the menu. */
        boolean skipsMenu() {
            HookStatus.bound(FAMILY, label + " long press");
            if (!heldJustNow()) return false;
            HookStatus.bound(FAMILY, label + " menu skipped");
            return true;
        }
    }

    private RailHold() {
    }

    /** The Share and Favorites buttons TikTok has set up, each with which one it is. Main thread only. */
    private static final Map<View, Button> SEEN = new WeakHashMap<>();

    public static boolean commentStopsHold(boolean onComment) {
        return Button.COMMENT.stopsHold(onComment);
    }

    public static boolean shareStopsHold(boolean onShare) {
        return Button.SHARE.stopsHold(onShare);
    }

    public static boolean favoritesStopsHold(boolean onFavorites) {
        return Button.FAVORITES.stopsHold(onFavorites);
    }

    /**
     * TikTok's App AB switch that puts its hold ahead of the side buttons. Accounts in that test
     * get a hold check that never asks Share, Comment or Like whether a press is on them, and a
     * Like that says "not on me" without looking, so a hold on any of the three opened the
     * button's own menu and played the video at the hold speed under it (#661).
     */
    static final String HOLD_FIRST_GATE = "feed_speed_up_increase_priority";

    private static volatile boolean describedGate;

    /**
     * Every App AB boolean TikTok reads passes here. Only the switch above is answered, and only
     * when it came back on: it reads as off, so the hold check asks the buttons on every account
     * and a press on one is no hold. The switches above still give Comment, Share or Favorites
     * the hold back.
     */
    public static boolean buttonsBeforeHold(String key, boolean value) {
        if (!value || !HOLD_FIRST_GATE.equals(key) || HushfeedPause.isPaused()) return value;
        HookStatus.bound(FAMILY, "buttons before the hold");
        if (!describedGate) {
            describedGate = true;
            Logger.printInfo(() -> "Rail hold: " + key + " came back true and is read as false, so a hold "
                    + "on Like, Comment or Share isn't played at the hold speed");
        }
        return false;
    }

    private static volatile boolean describedLikeGate;

    /**
     * Like's answer to TikTok's hold check starts with TikTok's own question of whether a hold on
     * Like does anything: the held-Like repost, which TikTok gives only some accounts (its
     * tt_upvote_long_press_experiment, with reposts on and no Repost button of its own in the
     * column). Where it says no, Like answered "not on me" without looking where the press
     * landed, so a hold on the heart played the video at the hold speed (#675, after #661 on an
     * account that has the repost). The question reads as yes here, so Like looks where the press
     * is and a press on the heart is no hold. Like's own long press still asks TikTok, so an
     * account without the repost doesn't get one.
     *
     * @param holdDoesSomething TikTok's answer, non-zero for yes
     */
    public static boolean likeChecksPress(int holdDoesSomething) {
        HookStatus.bound(FAMILY, "like hit test");
        if (holdDoesSomething != 0) return true;
        if (HushfeedPause.isPaused()) return false;
        HookStatus.bound(FAMILY, "like hit test without the held repost");
        if (!describedLikeGate) {
            describedLikeGate = true;
            Logger.printInfo(() -> "Rail hold: TikTok gives a held Like nothing to do on this account, and Like "
                    + "still looks where a press is, so a hold on it isn't played at the hold speed");
        }
        return true;
    }

    /**
     * TikTok's own test of whether this account gets the repost panel on a held Like
     * ({@code enableLongPress} in tt_upvote_long_press_experiment, off unless TikTok's server says
     * otherwise). The switch says yes for the accounts left out (#675). TikTok still turns it down
     * where reposts are off or the column has a Repost button of its own, and Repost in the share
     * sheet, which asks the same test, isn't asked here and stays.
     */
    public static boolean offersHeldRepost(boolean inTest) {
        if (inTest || !Settings.LIKE_HOLD_REPOST.get()) return inTest;
        HookStatus.bound(FAMILY, "held Like repost");
        return true;
    }

    /**
     * Comment's long press, about to open the emoji row. TikTok marks the press as a long one
     * before it gets here, so a true answer skips the row and letting go still isn't a tap.
     */
    public static boolean skipCommentMenu() {
        return Button.COMMENT.skipsMenu();
    }

    /**
     * Favorites' long press, about to offer a new collection. TikTok marks the press as a long one
     * before it gets here, so a true answer skips the offer and letting go doesn't save the video.
     * With Hold TikTok's Favorites button to download on, the press saves the video with the download
     * settings instead (#433).
     */
    public static boolean skipFavoritesMenu() {
        if (holdDownloads()) {
            HookStatus.bound(FAMILY, "favorites hold download");
            saveOnScreen();
            return true;
        }
        return Button.FAVORITES.skipsMenu();
    }

    /**
     * Saves the video on screen with the download settings, as a hold on Favorites does, and
     * with the app Hold saves with picks (#570).
     */
    private static void saveOnScreen() {
        Context context = Utils.getActivity();
        OriginalPhotos.startFromHold(GestureActions.onScreenAweme(),
                context != null ? context : Utils.getContext());
    }

    /**
     * Buttons Favorites' bind gave only a plain click, which carry Hushfeed's own long press, each
     * with whether it took long presses before. Main thread only, where TikTok binds.
     */
    private static final Map<View, Boolean> CLICK_ONLY = new WeakHashMap<>();

    /**
     * Favorites' bind, right after TikTok took its touch listener off the button. A button given
     * Hushfeed's long press on an earlier bind loses it here, so a bind that hands the button
     * TikTok's own long press never leaves both on it (#499).
     */
    public static void favoritesBound(View button) {
        HookStatus.bound(FAMILY, "favorites bind");
        SEEN.put(button, Button.FAVORITES);
        Boolean longClickable = CLICK_ONLY.remove(button);
        if (longClickable == null) return;
        button.setOnLongClickListener(null);
        button.setLongClickable(longClickable);
    }

    /**
     * Favorites' bind giving the button only a plain click: signed out, in the landscape feed, or
     * on a post still publishing or scheduled. TikTok then has no long press on it at all, so a
     * hold did nothing however Hold TikTok's Favorites button to download was set (#499). The button
     * gets a long press of Hushfeed's own, which asks the switches at each press, so a change
     * applies to buttons already on screen.
     */
    public static void favoritesClickOnly(View button) {
        HookStatus.bound(FAMILY, "favorites click only");
        if (!CLICK_ONLY.containsKey(button)) CLICK_ONLY.put(button, button.isLongClickable());
        button.setOnLongClickListener(FavoritesHold.INSTANCE);
    }

    /**
     * The long press a plain-click Favorites button gets. With the hold save on it saves the
     * video; a press the hold check let through at the hold speed is taken too, so letting go
     * after the hold doesn't count as a tap. Anything else is left to TikTok's click, as before.
     */
    static final class FavoritesHold implements View.OnLongClickListener {
        static final FavoritesHold INSTANCE = new FavoritesHold();

        private FavoritesHold() {
        }

        @Override public boolean onLongClick(View view) {
            HookStatus.bound(FAMILY, "favorites own long press");
            if (holdDownloads()) {
                HookStatus.bound(FAMILY, "favorites hold download");
                saveOnScreen();
                return true;
            }
            return Button.FAVORITES.skipsMenu();
        }
    }

    /**
     * Favorites' answer to whether a press is on the button, which TikTok's hold check and the
     * video's long-press panel ask, at its first step: whether you're signed in. Signed out it
     * says no without looking, so a hold on the button saved the video with the long press above
     * and played it at the hold speed as well (#499). With Hold TikTok's Favorites button to download
     * on, it goes on to look where the press landed, and a press on the button isn't held.
     *
     * @param signedIn TikTok's answer, non-zero for yes
     */
    public static boolean favoritesChecksPress(int signedIn) {
        HookStatus.bound(FAMILY, "favorites hit test");
        if (signedIn != 0) return true;
        if (!holdDownloads()) return false;
        HookStatus.bound(FAMILY, "favorites hit test signed out");
        return true;
    }

    /**
     * Whether Favorites' answer above measures only the icon and its count, which accounts in
     * TikTok's tt_interaction_area_ux_opt test get, or the whole button. With Hold TikTok's Favorites
     * button to download on, a press anywhere on the button saves (see favoritesPressCounts), so
     * the whole button is measured too, and a press beside the icon wasn't held as well (#499).
     *
     * @param iconOnly TikTok's answer, non-zero for yes
     */
    public static boolean favoritesIconOnly(int iconOnly) {
        HookStatus.bound(FAMILY, "favorites hit area");
        if (iconOnly == 0) return false;
        if (!holdDownloads()) return true;
        HookStatus.bound(FAMILY, "favorites hit area widened");
        return false;
    }

    /**
     * TikTok's touch listener on Favorites, as a press lands, asking whether it landed on the icon
     * or its count; only then does the long press start. Accounts in TikTok's
     * tt_interaction_area_ux_opt test at 3 or more get this check and the rest don't, so a hold
     * beside the icon did nothing at all for some people (#499). With Hold TikTok's Favorites button
     * to download on, a press anywhere on the button counts. Taps are never asked.
     *
     * @param onIcon TikTok's answer, non-zero for yes
     */
    public static boolean favoritesPressCounts(int onIcon) {
        HookStatus.bound(FAMILY, "favorites press check");
        if (onIcon != 0) return true;
        if (!holdDownloads()) return false;
        HookStatus.bound(FAMILY, "favorites press widened");
        return true;
    }

    /**
     * Whether a long press on Favorites downloads the video (#433). It takes Favorites from the
     * hold speed too, so one press never both speeds the video up and saves it.
     */
    static boolean holdDownloads() {
        return Settings.HOLD_SAVE_TO_DOWNLOAD.get() && SettingsStatus.advancedDownloadsEnabled
                && !HushfeedPause.isPaused();
    }

    /**
     * TikTok's long press on Like falling back to a plain like, where its like panel is off,
     * which liked the video with nothing on screen as a hold there beside the save button went
     * on (#499). While a hold saves the video, that plain like is taken and does nothing. The
     * like panel, with its Repost, is never asked and always opens (#642). A tap still likes,
     * and with the switch off TikTok's long press stands.
     */
    public static boolean likeHoldTaken() {
        HookStatus.bound(FAMILY, "like long press");
        if (!holdDownloads()) return false;
        HookStatus.bound(FAMILY, "like long press taken");
        Logger.printDebug(() -> "Rail hold: a plain like on a long press is taken while a hold saves the video");
        return true;
    }

    /** Where TikTok gives the Share button, or one of its children, its long press. */
    public static void setShareLongClick(View button, View.OnLongClickListener listener) {
        HookStatus.bound(FAMILY, "share listener");
        SEEN.put(button, Button.SHARE);
        button.setOnLongClickListener(listener == null ? null : new ShareMenu(listener));
    }

    private static volatile boolean describedDrawn;

    /**
     * TikTok's hold check letting a press through, as the press lands and before TikTok sets its
     * hold to start. The check asks each side button whether the press is on it, and on most
     * accounts a button answers from where it was laid out, leaving out any shift it's drawn with.
     * The column is drawn higher while the captions and the buttons make room for a bar, so the
     * top button answered for a spot below itself. With the avatar and Comments hidden that's
     * Like, and a hold on the heart played the video at the hold speed (#675). So a press the
     * check let through is held against the buttons as they're drawn.
     *
     * <p>Like counts wherever it is. The others are only looked at while they're drawn somewhere
     * other than where they were laid out: TikTok finds them everywhere else, and its test of a
     * press on the icon alone stands there. A button picked for the hold speed keeps it.
     *
     * <p>A press on the system's gesture strip is never held: it's the handle's (#819).
     *
     * @param letThrough TikTok's answer, non-zero for a press it will hold
     * @param cell       the video's cell, which the press is placed in
     */
    public static boolean holdStarts(int letThrough, View cell, MotionEvent press) {
        HookStatus.bound(FAMILY, "hold checked");
        GestureStrip.notePress(cell, press);
        if (letThrough == 0) return false;
        if (HushfeedPause.isPaused() || cell == null || press == null) return true;
        if (GestureStrip.pressed()) return false;
        float x = press.getX();
        float y = press.getY();
        for (View heart : GestureActions.hearts()) {
            Drawn drawn = Drawn.in(cell, heart);
            if (drawn == null || !drawn.box.contains(x, y)) continue;
            HookStatus.bound(FAMILY, "hold kept off like");
            if (!describedDrawn) {
                describedDrawn = true;
                Logger.printInfo(() -> "Rail hold: TikTok's check let a press on Like through, so it isn't held here. Like is drawn "
                        + Math.round(drawn.right) + " px across and " + Math.round(drawn.down)
                        + " px down from where it was laid out");
            }
            return false;
        }
        for (Button button : Button.values()) {
            for (View view : button.views()) {
                Drawn drawn = Drawn.in(cell, view);
                if (drawn == null || !drawn.moved() || !drawn.box.contains(x, y) || !button.stopsHold(true)) continue;
                HookStatus.bound(FAMILY, "hold kept off " + button.label);
                return false;
            }
        }
        return true;
    }

    /** Where a view is drawn in its cell, and how far that is from where it was laid out. */
    private static final class Drawn {
        final RectF box;
        float right;
        float down;

        private Drawn(View view) {
            box = new RectF(0, 0, view.getWidth(), view.getHeight());
        }

        /** Null when the view isn't on screen in that cell. */
        static Drawn in(View cell, View view) {
            if (!view.isShown()) return null;
            Drawn drawn = new Drawn(view);
            for (View at = view; at != cell; ) {
                if (!(at.getParent() instanceof View)) return null;
                View parent = (View) at.getParent();
                drawn.scale(at);
                drawn.right += at.getTranslationX();
                drawn.down += at.getTranslationY();
                drawn.box.offset(at.getX() - parent.getScrollX(), at.getY() - parent.getScrollY());
                at = parent;
            }
            return drawn;
        }

        private void scale(View at) {
            float across = at.getScaleX();
            float down = at.getScaleY();
            if (across == 1f && down == 1f) return;
            float pivotX = at.getPivotX();
            float pivotY = at.getPivotY();
            box.set(pivotX + (box.left - pivotX) * across, pivotY + (box.top - pivotY) * down,
                    pivotX + (box.right - pivotX) * across, pivotY + (box.bottom - pivotY) * down);
        }

        boolean moved() {
            return Math.abs(right) >= 1f || Math.abs(down) >= 1f;
        }
    }

    /** In uptime: until when the press TikTok is holding, or about to, can still end in a long press. 0 for none. */
    private static long heldUntil;

    /**
     * TikTok's hold, setting itself to start 300 ms after a press its check let through. The menu
     * runs off a timer of its own that asks the same check with the press placed on the whole
     * screen, where the hold places it in the video. Where the two differ, a press near a side
     * button was a hold to one and not to the other, and the menu opened over a video playing at
     * the hold speed (#780).
     */
    public static boolean holdPosted(Handler handler, Runnable start, long delay) {
        HookStatus.bound(FAMILY, "hold posted");
        heldUntil = SystemClock.uptimeMillis() + delay + ViewConfiguration.getLongPressTimeout() + GRACE_MS;
        return handler.postDelayed(start, delay);
    }

    /** Whether TikTok is playing this press at the hold speed, or about to, so its menu stays shut. */
    static boolean holdsPress() {
        if (SystemClock.uptimeMillis() >= heldUntil || HushfeedPause.isPaused()) return false;
        HookStatus.bound(FAMILY, "menu skipped for the hold");
        return true;
    }

    /**
     * What some accounts' second menu timer is told as it asks whether a press is a hold, before it
     * sets itself. It asks with the press placed on the whole screen, so near a side button it was
     * told no for a press the hold had just taken: 400 ms in it cancelled that press, which ended the
     * speed-up, and opened the menu. The hold listener is asked first, so its press is known here.
     * A press on the system's gesture strip is told it's held too, so the timer is never set (#819).
     */
    public static boolean heldForMenu(boolean held) {
        HookStatus.bound(FAMILY, "menu timer asked");
        return held || holdsPress() || GestureStrip.pressed();
    }

    /**
     * TikTok's hold, dropping the hold it had set to start 300 ms after the press landed: the
     * finger moved off the spot, a second finger landed, or the press ended. Every pass goes with
     * it, since none of them belongs to a press TikTok will hold.
     */
    public static void holdDropped(Handler handler, Runnable pending) {
        handler.removeCallbacks(pending);
        HookStatus.bound(FAMILY, "hold dropped");
        forgetPasses();
    }

    private static void forgetPasses() {
        heldUntil = 0;
        for (Button button : Button.values()) button.heldAt = -1;
    }

    static void resetForTests() {
        forgetPasses();
        GestureStrip.resetForTests();
        CLICK_ONLY.clear();
        SEEN.clear();
        describedGate = false;
        describedLikeGate = false;
        describedDrawn = false;
    }

    /**
     * Share's own long press, which opens its menu unless the press is being held at the hold
     * speed. Asked each time, so the switch applies to buttons already on screen. Taking the long
     * press is what keeps letting go from counting as a tap.
     */
    static final class ShareMenu implements View.OnLongClickListener {
        final View.OnLongClickListener tikTok;

        ShareMenu(View.OnLongClickListener tikTok) {
            this.tikTok = tikTok;
        }

        @Override public boolean onLongClick(View view) {
            return Button.SHARE.skipsMenu() || tikTok.onLongClick(view);
        }
    }
}
