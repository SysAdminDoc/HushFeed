/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class RuleEndsTest {
    private static final long START = 1_800_000_000_000L;
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    public static final class Caption extends Aweme {
        final String desc;
        Caption(String desc) { this.desc = desc; }
        public String getDesc() { return desc; }
    }

    @Before public void setUp() {
        RuleEnds.testNow = START;
    }

    @After public void tearDown() {
        RuleEnds.testNow = 0;
    }

    @Test public void aRuleStopsAtItsTimeAndCanBeTurnedOnAgain() {
        String saved = "spoiler, \"part 2, final\" & \"win\", #cats";
        Settings.BLOCKED_CAPTION_WORDS.save(saved);
        AdvancedFeedRules.KeywordFilter feed = new AdvancedFeedRules.KeywordFilter();
        assertTrue(RuleEnds.set(Settings.BLOCKED_CAPTION_WORDS, "#Cats", 1));

        RuleEnds.testNow = START + RuleEnds.DAY_MS - 1;
        assertTrue(feed.getFiltered(new Caption("Monday #cats")));
        RuleEnds.testNow = START + RuleEnds.DAY_MS;
        assertFalse(feed.getFiltered(new Caption("Monday #cats")));
        assertTrue(feed.getFiltered(new Caption("big spoiler")));
        assertTrue(feed.getFiltered(new Caption("a win in part 2, final")));
        // The list an older Hushfeed reads from a backup still has every rule.
        assertEquals(saved, Settings.BLOCKED_CAPTION_WORDS.get());
        assertEquals(1, RuleEnds.endedIn(Settings.BLOCKED_CAPTION_WORDS));

        assertTrue(RuleEnds.set(Settings.BLOCKED_CAPTION_WORDS, "#cats", 0));
        assertTrue(feed.getFiltered(new Caption("Monday #cats")));
        assertEquals("", Settings.RULE_ENDS.get());
    }

    @Test public void onlyNewEntriesGetTheEndAndOneAddedAgainStartsFresh() {
        Settings.BLOCKED_CREATORS.save("@old, @Cat.Daily");
        RuleEnds.saved(Settings.BLOCKED_CREATORS, "@old", "@old, @Cat.Daily", 7);
        RuleEnds.testNow = START + 7 * RuleEnds.DAY_MS;
        assertEquals("@old", RuleEnds.active(Settings.BLOCKED_CREATORS));
        assertTrue(RuleEnds.ended(Settings.BLOCKED_CREATORS, "cat.daily"));

        RuleEnds.saved(Settings.BLOCKED_CREATORS, "@old, @Cat.Daily", "@old", 0);
        RuleEnds.saved(Settings.BLOCKED_CREATORS, "@old", "@old, @cat.daily", 0);
        assertEquals("@old, @Cat.Daily", RuleEnds.active(Settings.BLOCKED_CREATORS));
    }
}
