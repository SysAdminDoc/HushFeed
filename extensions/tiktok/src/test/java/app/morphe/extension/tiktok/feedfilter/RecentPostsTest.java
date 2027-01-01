/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.seen.LocalWatchHistory;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The word lists' count over loaded posts, and the list a hidden post opens from once. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class RecentPostsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void setUp() {
        BaseSettings.DEBUG.save(false);
        Settings.REMOVE_ADS.save(false);
        for (app.morphe.extension.shared.settings.StringSetting list : lists()) list.save("");
        Settings.BLOCKED_WORDS_IN_STICKERS.save(false);
        Settings.BLOCKED_WORDS_IN_SEARCHES.save(false);
        FeedItemsFilter.resetDiagnosticsForTests();
        LinkedVideo.forgetForTests();
    }

    @After public void tearDown() {
        Settings.REMOVE_ADS.resetToDefault();
        for (app.morphe.extension.shared.settings.StringSetting list : lists()) list.resetToDefault();
        Settings.BLOCKED_WORDS_IN_STICKERS.resetToDefault();
        Settings.BLOCKED_WORDS_IN_SEARCHES.resetToDefault();
        BaseSettings.DEBUG.resetToDefault();
        FeedItemsFilter.resetDiagnosticsForTests();
        LinkedVideo.forgetForTests();
    }

    private static List<app.morphe.extension.shared.settings.StringSetting> lists() {
        return List.of(Settings.BLOCKED_CAPTION_WORDS, Settings.KEPT_CAPTION_WORDS, Settings.BLOCKED_CREATORS,
                Settings.CREATOR_FILTER_EXCEPTIONS);
    }

    private static CreatorExceptionsTest.Item post(String aid, String caption) {
        CreatorExceptionsTest.Item item = new CreatorExceptionsTest.Item(aid);
        item.author.handle = "creator_" + aid;
        item.author.nickname = "Creator " + aid;
        item.author.uid = "uid_" + aid;
        item.author.secUid = "sec_" + aid;
        item.desc = caption;
        return item;
    }

    private static FeedItemList load(Aweme... items) {
        FeedItemList page = new FeedItemList();
        page.items = new ArrayList<>(Arrays.asList(items));
        FeedItemsFilter.filter(page);
        return page;
    }

    private static List<String> aids(FeedItemList page) {
        List<String> aids = new ArrayList<>();
        for (Object item : page.items) aids.add(((Aweme) item).getAid());
        return aids;
    }

    private static List<String> hidden() {
        List<String> aids = new ArrayList<>();
        for (LocalWatchHistory.Entry row : RecentPosts.hidden()) aids.add(row.aid);
        return aids;
    }

    private static String lastLine(String shown) {
        return shown.substring(shown.lastIndexOf('\n') + 1);
    }

    @Test public void typingARuleCountsTheLoadedPostsItWouldHide() {
        assertFalse("nothing is loaded yet",
                KeywordRulePreview.blocked("dance", "").contains("Loaded posts"));
        load(post("1", "New Dance"), post("2", "pasta"), post("3", "dance again"));

        assertEquals("Loaded posts these words would hide: 2 of 3",
                lastLine(KeywordRulePreview.blocked("dance", "")));
        assertEquals("the sample's own answer stays, with the count under it",
                "Word rules only, not every feed filter:\nMatches the rule: pasta\n"
                        + "Loaded posts these words would hide: 1 of 3",
                KeywordRulePreview.blocked("pasta", "a pasta dish"));
        assertFalse("a list that can't be read has no count",
                KeywordRulePreview.blocked("\"dance\" & ", "").contains("Loaded posts"));
        assertFalse("LIVE categories aren't checked against posts",
                KeywordRulePreview.result("dance", "").contains("Loaded"));
        assertEquals("looking changes nothing", "", Settings.BLOCKED_CAPTION_WORDS.get());
    }

    @Test public void aPostTheSavedListHidStillCountsWhileItsWordsAreEdited() {
        Settings.BLOCKED_CAPTION_WORDS.save("dance");
        assertEquals(List.of("2"), aids(load(post("1", "dance"), post("2", "pasta"))));

        assertEquals("Loaded posts these words would hide: 1 of 2",
                lastLine(KeywordRulePreview.blocked("dance", "")));
        assertEquals("Loaded posts these words would hide: 2 of 2",
                lastLine(KeywordRulePreview.blocked("dance, pasta", "")));
    }

    @Test public void aPostAnotherRuleHidIsLeftOutOfTheCount() {
        Settings.BLOCKED_CREATORS.save("creator_1");
        load(post("1", "dance"), post("2", "dance"), post("3", "pasta"));

        assertEquals("Loaded posts these words would hide: 1 of 2",
                lastLine(KeywordRulePreview.blocked("dance", "")));
    }

    @Test public void stickerWordsCountOnlyWithTheirSwitchOn() {
        CreatorExceptionsTest.Item typed = post("1", "no words here");
        typed.stickers = List.of(new Sticker("big dance"));
        load(typed, post("2", "pasta"));

        assertEquals("Loaded posts these words would hide: 0 of 2",
                lastLine(KeywordRulePreview.blocked("dance", "")));
        Settings.BLOCKED_WORDS_IN_STICKERS.save(true);
        assertEquals("Loaded posts these words would hide: 1 of 2",
                lastLine(KeywordRulePreview.blocked("dance", "")));
    }

    @Test public void aSuggestedSearchWithABlockedWordHidesThePostAndTheListSaysWhichSearch() {
        CreatorExceptionsTest.Item teased = post("1", "wait for it");
        teased.searches = new CreatorExceptionsTest.Searches("kitchen fail", "video Part 2");
        Settings.BLOCKED_CAPTION_WORDS.save("part 2");
        assertEquals("the switch is off", List.of("1", "2"), aids(load(teased, post("2", "pasta"))));
        assertEquals("Loaded posts these words would hide: 0 of 2",
                lastLine(KeywordRulePreview.blocked("part 2", "")));

        Settings.BLOCKED_WORDS_IN_SEARCHES.save(true);
        assertEquals("no suggested search, nothing to match", List.of("2"), aids(load(teased, post("2", "pasta"))));
        assertEquals("Suggested search words: kitchen fail, video Part 2\nwait for it",
                RecentPosts.hidden().get(0).caption);
        assertEquals("Loaded posts these words would hide: 1 of 2",
                lastLine(KeywordRulePreview.blocked("part 2", "")));
    }

    public static final class Sticker {
        private final String text;
        Sticker(String text) { this.text = text; }
        public Integer getType() { return AdvancedFeedRules.TEXT_STICKER_TYPE; }
        public String getTextStruct() { return text; }
    }

    @Test public void onlyShowVideosWithTheseWordsCountsWhatForYouKeeps() {
        Settings.CREATOR_FILTER_EXCEPTIONS.save("creator_3");
        load(post("1", "#recipe soup"), post("2", "prank"), post("3", "gotcha"));

        assertEquals("a creator you always keep counts as kept",
                "Loaded For You posts these words would keep: 2 of 3",
                lastLine(KeywordRulePreview.kept("#recipe", "")));

        // A Friends tab post isn't one this rule decides on.
        RecentPosts.saw(post("4", "#recipe stew"), null, false);
        assertEquals("Loaded For You posts these words would keep: 2 of 3",
                lastLine(KeywordRulePreview.kept("#recipe", "")));
    }

    @Test public void aHiddenPostIsListedWithItsRuleAndTheLatestIsFirst() {
        Settings.BLOCKED_CAPTION_WORDS.save("dance");
        Settings.BLOCKED_CREATORS.save("creator_3");
        load(post("1", "a dance\nclip"), post("2", "pasta"), post("3", "soup"));

        assertEquals(List.of("3", "1"), hidden());
        LocalWatchHistory.Entry first = RecentPosts.hidden().get(1);
        assertEquals("Creator 1", first.creator);
        assertEquals("Blocked caption words\na dance clip", first.caption);
        assertEquals("Blocked and hidden creators\nsoup", RecentPosts.hidden().get(0).caption);
    }

    @Test public void adsAreNeverListed() {
        Settings.REMOVE_ADS.save(true);
        CreatorExceptionsTest.Item ad = post("1", "buy this");
        ad.ad = true;
        assertEquals(List.of("2"), aids(load(ad, post("2", "pasta"))));
        assertEquals(List.of(), hidden());
        assertEquals("Loaded posts these words would hide: 0 of 1",
                lastLine(KeywordRulePreview.blocked("buy", "")));
    }

    @Test public void theOnePostABatchWithoutAMatchKeepsIsNotListed() {
        Settings.KEPT_CAPTION_WORDS.save("cooking");
        assertEquals(List.of("1"), aids(load(post("1", "dance"), post("2", "prank"))));
        assertEquals(List.of("2"), hidden());
    }

    @Test public void aPickedPostOpensOnceAndTheRuleStays() {
        Settings.BLOCKED_CAPTION_WORDS.save("dance");
        assertEquals(List.of("2"), aids(load(post("1", "dance"), post("2", "pasta"))));

        LinkedVideo.letThrough("1");
        assertEquals("its own page keeps it", List.of("1"), aids(load(post("1", "dance"))));
        assertEquals("it stays on the list", List.of("1"), hidden());
        assertEquals("another post with the word still goes",
                List.of("4"), aids(load(post("3", "dance"), post("4", "soup"))));
        assertEquals("dance", Settings.BLOCKED_CAPTION_WORDS.get());
    }

    @Test public void clearingEmptiesTheListAndUndoBringsItBack() {
        Settings.BLOCKED_CAPTION_WORDS.save("dance");
        load(post("1", "dance"), post("2", "pasta"));

        List<LocalWatchHistory.Entry> removed = RecentPosts.clearHidden();
        assertEquals(1, removed.size());
        assertEquals(List.of(), hidden());
        assertEquals("the count doesn't follow the list", "Loaded posts these words would hide: 1 of 2",
                lastLine(KeywordRulePreview.blocked("dance", "")));

        RecentPosts.restoreHidden(removed);
        assertEquals(List.of("1"), hidden());
    }

    @Test public void onlyTheLatestPostsAreHeld() {
        for (int at = 0; at < RecentPosts.MAX_POSTS + 5; at++) {
            RecentPosts.saw(post(String.valueOf(at), at < 5 ? "early" : "late"), null, true);
        }
        assertEquals("Loaded posts these words would hide: 0 of " + RecentPosts.MAX_POSTS,
                lastLine(KeywordRulePreview.blocked("early", "")));
    }

    @Test public void aListThatGrowsIsReadAgainWithNoRuleOn() {
        FeedItemList page = load(post("1", "dance"));
        page.items.add(post("2", "dance"));
        FeedItemsFilter.filterOnRead(page);
        assertTrue(lastLine(KeywordRulePreview.blocked("dance", "")).endsWith("2 of 2"));
    }
}
