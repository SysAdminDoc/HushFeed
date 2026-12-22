/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.feedfilter.FeedItemsFilter;
import app.morphe.extension.tiktok.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LandscapeDislikesTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private static final class Clip extends Aweme {
        final String aid;
        Clip(String aid) { this.aid = aid; }
        @Override public String getAid() { return aid; }
    }

    private static final Clip OPENED = new Clip("opened"), DISLIKED = new Clip("disliked"), NEXT = new Clip("next");

    @After public void forget() {
        for (Clip clip : new Clip[] {OPENED, DISLIKED, NEXT}) LandscapeDislikes.opened(clip);
        for (int i = 0; i < 600; i++) LandscapeDislikes.opened(new Clip("v" + i));
    }

    @Test public void aVideoMarkedNotInterestedStaysOutOfEveryLaterPage() {
        // TikTok's own list still holds it, and each load hands over the whole list.
        List<Aweme> whole = Arrays.asList(OPENED, DISLIKED, NEXT);
        assertSame("nothing to take out yet", whole, LandscapeDislikes.without(whole, true));

        LandscapeDislikes.notInterested(DISLIKED);
        assertEquals(Arrays.asList(OPENED, NEXT), LandscapeDislikes.without(whole, true));
        // A later copy of the same video is another object with the same ID.
        assertEquals(Collections.singletonList(NEXT),
                LandscapeDislikes.without(Arrays.asList(new Clip("disliked"), NEXT), true));
        // TikTok's list is never edited in place.
        assertEquals(3, whole.size());
    }

    @Test public void aListTheReaderOpenedStaysWhole() {
        LandscapeDislikes.notInterested(DISLIKED);
        List<Aweme> saved = Arrays.asList(DISLIKED, NEXT);
        assertSame(saved, LandscapeDislikes.without(saved, false));
        assertNull(LandscapeDislikes.without(null, true));
    }

    @Test public void openingTheVideoAgainBringsItBack() {
        LandscapeDislikes.notInterested(DISLIKED);
        LandscapeDislikes.opened(DISLIKED);
        List<Aweme> page = Arrays.asList(DISLIKED, NEXT);
        assertSame(page, LandscapeDislikes.without(page, true));
        LandscapeDislikes.opened(null);
        LandscapeDislikes.notInterested("not a video");
        assertSame(page, LandscapeDislikes.without(page, true));
    }

    @Test public void anAnswerFetchedByTheNextPlayerLeavesItOutToo() {
        LandscapeDislikes.notInterested(DISLIKED);
        FeedItemList page = new FeedItemList();
        page.items = new ArrayList<>(Arrays.asList(OPENED, DISLIKED, NEXT));
        FeedItemsFilter.filterLandscapePage(page, OPENED);
        assertEquals(Arrays.asList(OPENED, NEXT), page.items);
    }

    @Test public void notInterestedKeepsThePlayerOpenOnlyWithTheOptionOn() {
        assertFalse(LandscapeDislikes.staysOpen(false));
        assertTrue(LandscapeDislikes.staysOpen(true));
        Settings.FULL_SCREEN_NEXT_VIDEOS.save(true);
        try {
            assertTrue(LandscapeDislikes.staysOpen(false));
        } finally {
            Settings.FULL_SCREEN_NEXT_VIDEOS.resetToDefault();
        }
    }

    @Test public void onlyTheLastFiveHundredAreRemembered() {
        for (int i = 0; i < 501; i++) LandscapeDislikes.notInterested(new Clip("v" + i));
        Clip first = new Clip("v0"), second = new Clip("v1"), last = new Clip("v500");
        assertEquals(Collections.singletonList(first),
                LandscapeDislikes.without(Arrays.asList(first, second, last), true));
    }
}
