/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;

import androidx.annotation.Nullable;

/**
 * For You and Following trade places from the video hold menu (#732), so Clear display can stay
 * on while you change feeds. TikTok's tab host says which feed shows, and its own switch moves.
 */
public final class FeedTabSwitch {
    private FeedTabSwitch() {
    }

    /**
     * The feed a hold on {@code activity}'s video goes to: Following from For You, For You from
     * Following, or null on any other tab or when Home has no page for the other one.
     *
     * @param heldFrom where TikTok says the held video's cell opened it from, read when the tab
     *                 host names no feed tab ({@code homepage_hot}, {@code homepage_follow})
     */
    @Nullable
    public static String otherFeed(@Nullable Activity activity, @Nullable String heldFrom) {
        if (activity == null) return null;
        String shown = FeedTabs.shownKey(activity);
        if (!NavigationTabOptions.HOT.equals(shown) && !NavigationTabOptions.FOLLOWING.equals(shown)) {
            shown = heldFrom == null ? null : NavigationTabOptions.normalizeRuntimeTag(heldFrom);
        }
        String other = NavigationTabOptions.HOT.equals(shown) ? NavigationTabOptions.FOLLOWING
                : NavigationTabOptions.FOLLOWING.equals(shown) ? NavigationTabOptions.HOT : null;
        return other != null && FeedTabs.has(other) ? other : null;
    }

    /** Switches Home to the feed with the key through TikTok's own switch. */
    public static boolean open(@Nullable Activity activity, String key) {
        return FeedTabs.open(activity, key);
    }
}
