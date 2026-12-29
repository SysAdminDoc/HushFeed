/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import com.ss.android.ugc.aweme.feed.model.banner.BannerCommonKey;
import com.ss.android.ugc.aweme.feed.model.banner.BannerCommonStruct;

/**
 * TikTok's Promote offers on your own videos (#695): the "Lift video views with Promote" banner
 * under a video you posted, the Promote button beside its view count, and the "Your video is
 * uploaded. Tap go to start promoting it." push that comes up right after you post.
 *
 * <p>The banner is one of the common bottom banners every feed cell reads through
 * {@code Aweme.getBanners()}, keyed {@code bottom_banner_promote_video_entrance}, so the banner
 * filter takes it out of the list. TikTok's promote service also answers three questions, one per
 * offer, and each is asked here first: a yes from these hooks makes the service answer no, the
 * answer TikTok gives for a video that isn't eligible. The Promote bubble over a video you posted
 * is shown by the cell itself, and {@link #hideBubble} is asked before it. The share sheet of a video you posted has
 * Promote too, as Increase views, and the share sheet filter asks {@link #hideShareAction} before
 * it leaves that in.
 */
public final class PromoteOffers {
    static final String HOOK_FAMILY = "promote offers";
    /** The component key of the Promote banner under your own video. */
    static final String BANNER_KEY = "bottom_banner_promote_video_entrance";
    /** The export's reason for a Promote banner taken out of a video's banner list. */
    static final String BANNER_REASON = "promoteBanner";

    private PromoteOffers() {
    }

    static boolean isPromoteBanner(Object banner) {
        if (!(banner instanceof BannerCommonStruct)) return false;
        BannerCommonKey key = ((BannerCommonStruct) banner).bannerKey;
        return key != null && BANNER_KEY.equals(key.componentKey);
    }

    /** Asked before the service decides whether a video shows the Promote banner. */
    public static boolean hideBanner() {
        return answer("promote banner check");
    }

    /** Asked before the service decides whether a video shows the Promote button. */
    public static boolean hideButton() {
        return answer("promote button check");
    }

    /** Asked before the service shows its Promote push after you post. */
    public static boolean hidePostPush() {
        return answer("promote push after posting");
    }

    /**
     * Asked as a video you posted plays its first frame, before TikTok shows its Promote bubble
     * over the video, the tip it logs as Promote_bubble_show. Only Promote bubbles come here.
     */
    public static boolean hideBubble() {
        return answer("promote bubble");
    }

    /**
     * Asked as the share sheet of a video you posted is built with TikTok's Promote action in it,
     * the one that reads Increase views there and opens the Promote order page.
     */
    public static boolean hideShareAction() {
        return answer("promote share action");
    }

    private static boolean answer(String hook) {
        boolean hide = Settings.HIDE_PROMOTE_OFFERS.get();
        HookStatus.bound(HOOK_FAMILY, hook + (hide ? ": skipped" : ": left"));
        return hide;
    }
}
