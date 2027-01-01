/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;

/**
 * Lets a new post past the minimum of a count range. A minimum of 1,000 likes would otherwise
 * hide everything posted in the last hour too, since nothing has 1,000 likes yet.
 */
final class NewPostGrace {
    private static final long HOUR_MS = 3_600_000L;

    private NewPostGrace() {
    }

    /** Whether {@code item} is younger than the reader's grace. A post with no usable time is old. */
    static boolean covers(Aweme item) {
        int hours = Settings.NEW_POST_GRACE_HOURS.get();
        if (hours <= 0) return false;
        long posted = AdvancedFeedRules.PublicationAgeFilter.publicationTimeMillis(
                Reflect.property(item, "getCreateTime", "createTime"));
        // A time a little ahead of this phone's clock is a post from just now.
        return posted > 0 && System.currentTimeMillis() - posted < hours * HOUR_MS;
    }
}
