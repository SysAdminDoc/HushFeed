/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.FeedItemList;

import java.util.ArrayList;
import java.util.List;

/** Hides a post by its caption for the settings tests, which can't reach the feed's own classes. */
public final class HiddenPostsFixture {
    private HiddenPostsFixture() {
    }

    public static void hideOne(String aid) {
        FeedItemsFilter.resetDiagnosticsForTests();
        LinkedVideo.forgetForTests();
        Settings.BLOCKED_CAPTION_WORDS.save("dance");
        if (loadAgain(aid) != 0) throw new AssertionError("the rule kept the post");
    }

    /** How many of the page's one post the feed rules leave. */
    public static int loadAgain(String aid) {
        CreatorExceptionsTest.Item item = new CreatorExceptionsTest.Item(aid);
        item.author.handle = "someone";
        item.desc = "a dance";
        FeedItemList page = new FeedItemList();
        page.items = new ArrayList<Object>(List.of(item));
        FeedItemsFilter.filter(page);
        return page.items.size();
    }

    public static void reset() {
        Settings.BLOCKED_CAPTION_WORDS.resetToDefault();
        FeedItemsFilter.resetDiagnosticsForTests();
        LinkedVideo.forgetForTests();
    }
}
