/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hide your own videos in For You (#784). TikTok puts your own posts in your For You now and then,
 * with its promote and AI offers on them. With the switch on, a post whose author is the signed-in
 * account stays out of For You. Your profile, Following and a post you open from a link or a
 * notification keep it: only the main feed's own lists run this filter (see FeedItemsFilter).
 * While the account can't be read, nothing is hidden.
 */
public final class OwnVideosFilter implements IFilter {
    @Override
    public boolean getEnabled() {
        return Settings.HIDE_OWN_FOR_YOU.get();
    }

    @Override
    public boolean getFiltered(Aweme item) {
        String own = SignedInUser.id();
        return own != null && own.equals(CreatorIdentity.uidOf(item));
    }
}
