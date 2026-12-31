/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;
import android.view.View;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.interaction.KeptFeed;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keeps the For You feed where it is when TikTok would reload it: a tap on Home or on the For You
 * tab while For You is showing, or a pull down at the top of the feed. The Following, Friends and
 * Nearby feeds are left alone.
 *
 * <p>A tap reaches the For You fragment's refresh from the home pager with TikTok's trigger
 * (CLICK_BOTTOM or CLICK_TOP). TikTok's own reloads, like the one after you block the creator on
 * screen, come through the fragment's wrapper with the same trigger, and the patch marks those, so
 * they go on. A pull is answered earlier, by the pull layout before anything moves, and behind that at
 * the refresh panel's pull listener: past the fragment's refresh, that listener tells the feed and
 * the fragment's other refresh listeners, and those load the feed on their own. A refresh kept after it
 * was asked for ends the way TikTok ends one that arrives while the feed is still loading, which the
 * patch writes: the spinner stops and TikTok's refresh-end event goes out, which turns the Home icon
 * back from its refresh arrow.
 *
 * <p>With both kept, Refresh For You in a held Home tab's menu is the way to a fresh feed (#790). It
 * goes through that same wrapper, so nothing here stops it.
 */
public final class FeedRefresh {
    static final String FAMILY = "for you refresh";
    private static final String FOR_YOU_FRAGMENT = "com.ss.android.ugc.aweme.feed.ui.FeedRecommendFragment";

    /** Set right before the fragment's own wrapper asks for a refresh, and spent by that ask. */
    private static boolean throughWrapper;
    /** The For You page TikTok made last. The main thread's own. */
    private static WeakReference<Object> forYou = new WeakReference<>(null);
    /** That page's pull layout, once a touch found it there. */
    private static WeakReference<View> forYouLayout = new WeakReference<>(null);

    private FeedRefresh() {
    }

    /**
     * Said by the patch right before the For You fragment's refresh wrapper calls the refresh. The
     * wrapper is how TikTok reloads the feed for its own reasons (after you block the creator on
     * screen, from its observers). A tap on Home or the For You tab comes from the home pager and a
     * pull from the refresh panel's listener, both straight to the refresh, so neither is marked.
     */
    public static void refreshFromWrapper() {
        throughWrapper = true;
    }

    /** Whether the For You fragment may go on with the refresh {@code trigger} asks for. */
    public static boolean allowRefresh(Object trigger) {
        HookStatus.bound(FAMILY, "refresh");
        boolean own = throughWrapper;
        throughWrapper = false;
        if (own) {
            HookStatus.bound(FAMILY, "TikTok's own reload");
            return true;
        }
        String name = trigger instanceof Enum ? ((Enum<?>) trigger).name() : null;
        if (("CLICK_BOTTOM".equals(name) || "CLICK_TOP".equals(name)) && Settings.KEEP_FOR_YOU_ON_TAB_TAP.get()) {
            HookStatus.bound(FAMILY, "tab tap kept");
            return false;
        }
        // The home pager hands on anything that isn't a tab tap with the pull trigger. That is the
        // Previous action TikTok's accessibility tools offer at the top of For You, a pull by
        // other means; a real pull the switch keeps never gets this far.
        if ("PULL_DOWN_REFRESH".equals(name) && Settings.KEEP_FOR_YOU_ON_PULL_DOWN.get()) {
            HookStatus.bound(FAMILY, "previous at the top kept");
            return false;
        }
        return true;
    }

    /** Said by the patch as TikTok puts the For You page's view up. */
    public static void forYouIs(Object fragment) {
        forYou = new WeakReference<>(fragment);
        forYouLayout = new WeakReference<>(null);
    }

    /**
     * Goes to For You and has TikTok load it from the top, whatever the switches keep. TikTok says
     * so itself when the phone is offline, and the feed stays. False when TikTok has no For You to
     * go to.
     */
    static boolean startOver(Activity activity) {
        Object page = forYou.get();
        // TikTok started on another tab hasn't made the page yet. It loads as it's made, so all
        // there is to take away is the list it would put back.
        boolean up = page != null && Boolean.TRUE.equals(Reflect.invoke(page, "isViewValid"));
        if (!up) KeptFeed.forget();
        boolean there = FeedTabs.open(activity, NavigationTabOptions.HOT);
        if (!up) return there;
        boolean started = startRefresh(page, 0);
        Logger.printInfo(() -> "Refresh For You from the menu: " + (started ? "asked" : "TikTok said no"));
        return true;
    }

    /**
     * Has the For You page refresh through its own wrapper, and says whether TikTok took it. The
     * patch replaces this body. {@code spare} is always 0: the patched body uses it as its working
     * register, since the compiled stub may have none of its own.
     */
    static boolean startRefresh(Object page, int spare) {
        return refreshForTests != null && refreshForTests.apply(page);
    }

    /** Stands in for the patched body in a test. */
    interface Refresh {
        boolean apply(Object page);
    }

    static Refresh refreshForTests;

    static void resetForTests() {
        throughWrapper = false;
        forYou = new WeakReference<>(null);
        forYouLayout = new WeakReference<>(null);
        refreshForTests = null;
    }

    /** Whether a pull down on {@code fragment}'s feed ends before it reloads anything. */
    public static boolean keepPull(Object fragment) {
        HookStatus.bound(FAMILY, "pull");
        if (!Settings.KEEP_FOR_YOU_ON_PULL_DOWN.get() || !isForYou(fragment)) return false;
        HookStatus.bound(FAMILY, "pull down kept");
        return true;
    }

    /**
     * Whether a finger moving down may start to pull {@code layout}, asked by the feed's pull layout on
     * every touch. TikTok's {@code may} stands everywhere but on the For You page with the pull switch
     * on. There the pull never begins, so no spinner comes down and Home doesn't turn to its refresh
     * arrow for a refresh that isn't coming (#761). {@link #keepPull} stays behind it.
     */
    public static boolean pullMayStart(boolean may, View layout) {
        HookStatus.bound(FAMILY, "pull start");
        if (!may || !Settings.KEEP_FOR_YOU_ON_PULL_DOWN.get() || !isOnForYou(layout)) return may;
        HookStatus.bound(FAMILY, "pull start kept");
        return false;
    }

    /** Whether {@code layout} is inside the For You page TikTok made last. */
    private static boolean isOnForYou(View layout) {
        if (layout == null) return false;
        if (forYouLayout.get() == layout) return true;
        Object page = forYou.get();
        Object view = page == null ? null : Reflect.invoke(page, "getView");
        if (!(view instanceof View)) return false;
        for (Object at = layout; at instanceof View; at = ((View) at).getParent()) {
            if (at != view) continue;
            forYouLayout = new WeakReference<>(layout);
            return true;
        }
        return false;
    }

    private static boolean isForYou(Object fragment) {
        for (Class<?> type = fragment == null ? null : fragment.getClass(); type != null; type = type.getSuperclass()) {
            if (FOR_YOU_FRAGMENT.equals(type.getName())) return true;
        }
        return false;
    }
}
