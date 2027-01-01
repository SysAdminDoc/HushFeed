/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import com.ss.android.ugc.aweme.feed.model.FeedItemList;

import java.util.ArrayList;
import java.util.List;

/**
 * Hides a post by its caption for the settings tests, which can't reach the feed's own classes. The
 * test sets the word rule itself: its rule installs the context that a setting needs.
 */
public final class HiddenPostsFixture {
    private HiddenPostsFixture() {
    }

    /** Hides one post with the word "dance" in its caption, which the test's rule has to block. */
    public static void hideOne(String aid) {
        FeedItemsFilter.resetDiagnosticsForTests();
        LinkedVideo.forgetForTests();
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
        FeedItemsFilter.resetDiagnosticsForTests();
        LinkedVideo.forgetForTests();
    }
}
