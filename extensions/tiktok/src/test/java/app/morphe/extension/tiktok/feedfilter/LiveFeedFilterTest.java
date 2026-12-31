/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The LIVE feed filter (issue #57) against stand-ins that carry the field names of TikTok's
 * FeedItem, Room and User, read by name the way the filter reads the real ones. The values are
 * the shapes seen on a phone: no verified flag but a custom_verify text, a shop flag with a
 * product count of 0, a sponsor label in bc_toggle_info.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiveFeedFilterTest {
    private static final String ANY = "0-" + Long.MAX_VALUE;

    static final class Item {
        final int type;
        final Room room;
        Item(int type, Room room) {
            this.type = type;
            this.room = room;
        }
        public Room getRoom() { return room; }
    }

    static final class Room {
        long id = 1;
        String title;
        Long userCount = 100L;
        final User owner = new User();
        Hashtag hashtag;
        Taxonomy taxonomyTagInfo;
        GameCategory gameCategoryInfo;
        List<GameTag> gameTags;
        Boolean hasCommerceGoods;
        Bc bcToggleInfo;
        Partnership partnershipInfo;
        Link linkMicInfoGson;
        Age ageRestricted;
    }

    static final class Link {
        long channelId = 4;
        long rivalAnchorId = 5;
        Battle battleInfo;
    }

    static final class Battle {
        Long battleId = 71L;
        BattleTimes setting = new BattleTimes();
    }

    static final class Age {
        boolean restricted;
        int ageInterval;
        int source;
    }

    static final class BattleTimes {
        int status = 1;
        long startTimeMs;
        int duration;
        long extraDurationSecond;
        long endTimeMs;
    }

    static final class User {
        long id = 42;
        String username = "host";
        String nickName = "Host";
        boolean isVerified;
        Auth authenticationInfo;
        Follow followInfo = new Follow();
    }

    static final class Follow { Long followerCount = 1000L; }
    static final class Auth { String customVerify; }
    static final class Hashtag { Long id; String title; }
    static final class Taxonomy { List<String> level1Tag; }
    static final class GameCategory { String title; }
    static final class GameTag { String showName; }
    static final class Bc { String toggleText; }
    static final class Partnership { boolean promotingRoom; }

    private static Room room(String handle) {
        Room room = new Room();
        room.owner.username = handle;
        room.owner.nickName = handle;
        return room;
    }

    private static Room gaming(String handle) {
        Room room = room(handle);
        room.gameCategoryInfo = new GameCategory();
        room.gameCategoryInfo.title = "Gaming";
        GameTag tag = new GameTag();
        tag.showName = "Fortnite";
        room.gameTags = new ArrayList<>(Arrays.asList(tag));
        return room;
    }

    private static List<Object> page(Room... rooms) {
        List<Object> items = new ArrayList<>();
        for (Room room : rooms) items.add(new Item(1, room));
        return items;
    }

    private static List<String> handles(List<?> items) {
        List<String> handles = new ArrayList<>();
        for (Object item : items) handles.add(((Item) item).room.owner.username);
        return handles;
    }

    @Before
    public void reset() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        LiveFeedFilter.resetForTests();
        Settings.LIVE_FEED_FILTER.save(true);
        Settings.LIVE_HIDE_BATTLES.save(false);
        Settings.LIVE_HIDE_AGE_RESTRICTED.save(false);
        Settings.LIVE_HIDE_GAMING.save(false);
        Settings.LIVE_HIDE_SHOPPING.save(false);
        Settings.LIVE_HIDE_SPONSORED.save(false);
        Settings.LIVE_HIDE_VERIFIED.save(false);
        Settings.LIVE_HIDDEN_CATEGORIES.save("");
        Settings.LIVE_MIN_MAX_VIEWERS.save(ANY);
        Settings.LIVE_MIN_MAX_FOLLOWERS.save(ANY);
        Settings.LIVE_MIN_MAX_MINUTES.save(ANY);
        Settings.BLOCKED_CREATORS.save("");
        Settings.LOCAL_HIDDEN_CREATORS.save("");
        Settings.BLOCKED_CAPTION_WORDS.save("");
        Settings.CREATOR_FILTER_EXCEPTIONS.save("");
    }

    @Test
    public void aLocalRoomBlockWorksWithoutBroadFiltersAndNeverBecomesTheAllHiddenFallback() {
        Settings.LIVE_FEED_FILTER.save(false);
        Settings.LIVE_HIDDEN_CREATORS.save("@first");
        try {
            List<Object> rooms = page(room("first"), gaming("second"));
            Settings.LIVE_HIDE_GAMING.save(true);
            assertEquals(List.of("second"), handles(LiveFeedFilter.filter(rooms)));
            assertEquals(List.of("second"), handles(LiveFeedFilter.filter(rooms, "following_window_live_cell_refresh")));
            for (int i = 0; i < 9; i++) assertTrue(LiveFeedFilter.filter(page(room("first"))).isEmpty());
            app.morphe.extension.shared.settings.PausedProcess.set(true);
            assertSame(rooms, LiveFeedFilter.filter(rooms));
        } finally {
            app.morphe.extension.shared.settings.PausedProcess.set(false);
            Settings.LIVE_HIDDEN_CREATORS.resetToDefault();
        }
    }

    @Test
    public void aPageComesBackAsItWasWhenNothingIsHidden() {
        List<Object> items = page(gaming("a"), room("b"));
        assertSame(items, LiveFeedFilter.filter(items));

        Settings.LIVE_HIDE_GAMING.save(true);
        Settings.LIVE_FEED_FILTER.save(false);
        assertSame("the switch off leaves the page alone", items, LiveFeedFilter.filter(items));
    }

    @Test
    public void onlyAnActiveBattleIsHiddenAndTheFollowingStripKeepsIt() {
        Room match = room("match");
        match.linkMicInfoGson = new Link();
        match.linkMicInfoGson.battleInfo = new Battle();
        Room guests = room("guests");
        guests.linkMicInfoGson = new Link();
        Room plain = room("plain");
        List<Object> rooms = page(match, guests, plain);
        assertSame(rooms, LiveFeedFilter.filter(rooms));
        Settings.LIVE_HIDE_BATTLES.save(true);
        assertEquals(Arrays.asList("guests", "plain"), handles(LiveFeedFilter.filter(rooms)));
        assertSame(rooms, LiveFeedFilter.filter(rooms, "following_window_live_cell_refresh"));
        Battle battle = match.linkMicInfoGson.battleInfo;
        battle.setting.status = 3;
        assertEquals(Arrays.asList("guests", "plain"), handles(LiveFeedFilter.filter(rooms)));
        Settings.CREATOR_FILTER_EXCEPTIONS.save("@match");
        assertSame(rooms, LiveFeedFilter.filter(rooms));
        Settings.BLOCKED_CREATORS.save("@match");
        assertEquals(Arrays.asList("guests", "plain"), handles(LiveFeedFilter.filter(rooms)));
    }

    @Test
    public void aLiveMarkedForAdultsIsHiddenAndOneTikTokSaysNothingAboutStays() {
        Room marked = room("marked");
        marked.ageRestricted = new Age();
        marked.ageRestricted.restricted = true;
        Room mature = room("mature");
        mature.ageRestricted = new Age();
        mature.ageRestricted.ageInterval = 4;
        Room everybody = room("everybody");
        everybody.ageRestricted = new Age();
        Room unsaid = room("unsaid");
        List<Object> rooms = page(marked, mature, everybody, unsaid);
        assertSame("the switch starts off", rooms, LiveFeedFilter.filter(rooms));
        Settings.LIVE_HIDE_AGE_RESTRICTED.save(true);
        assertEquals(Arrays.asList("everybody", "unsaid"), handles(LiveFeedFilter.filter(rooms)));
        assertSame("someone you follow keeps their place in the row", rooms,
                LiveFeedFilter.filter(rooms, "following_window_live_cell_refresh"));
        Settings.CREATOR_FILTER_EXCEPTIONS.save("@marked");
        assertEquals(Arrays.asList("marked", "everybody", "unsaid"), handles(LiveFeedFilter.filter(rooms)));
    }

    @Test
    public void expiredAndIncompleteBattleRecordsStayInTheFeed() {
        Settings.LIVE_HIDE_BATTLES.save(true);
        Room match = room("match");
        Link link = match.linkMicInfoGson = new Link();
        Battle battle = link.battleInfo = new Battle();
        List<Object> page = page(match, room("next"));
        battle.setting.startTimeMs = System.currentTimeMillis() - 600_000;
        battle.setting.duration = 60;
        assertSame("expired by duration alone", page, LiveFeedFilter.filter(page));
        battle.setting.endTimeMs = System.currentTimeMillis() + 120_000;
        assertSame("inconsistent times should keep the room", page, LiveFeedFilter.filter(page));
        battle.setting.endTimeMs = 0;
        battle.setting.extraDurationSecond = 600;
        assertEquals("the battle is in overtime", Arrays.asList("next"), handles(LiveFeedFilter.filter(page)));
        battle.setting.startTimeMs = System.currentTimeMillis() + 120_000;
        assertSame("the battle hasn't started", page, LiveFeedFilter.filter(page));
        battle.setting.startTimeMs = 0;
        battle.setting.endTimeMs = System.currentTimeMillis() - 1;
        assertSame(page, LiveFeedFilter.filter(page));
        battle.setting.endTimeMs = System.currentTimeMillis() + 120_000;
        battle.setting.status = 2;
        assertSame(page, LiveFeedFilter.filter(page));
        battle.setting.status = 1;
        battle.battleId = 0L;
        assertSame(page, LiveFeedFilter.filter(page));
        battle.battleId = 72L;
        link.rivalAnchorId = 0;
        assertSame(page, LiveFeedFilter.filter(page));
        link.rivalAnchorId = 5;
        assertEquals(Arrays.asList("next"), handles(LiveFeedFilter.filter(page)));
        battle.setting = null;
        assertSame(page, LiveFeedFilter.filter(page));
    }

    @Test
    public void eachKindRuleHidesItsOwnRooms() {
        Room game = gaming("game");
        Room shop = room("shop");
        shop.hasCommerceGoods = true;
        Room sponsor = room("sponsor");
        sponsor.bcToggleInfo = new Bc();
        sponsor.bcToggleInfo.toggleText = "Paid partnership";
        Room checked = room("checked");
        checked.owner.authenticationInfo = new Auth();
        checked.owner.authenticationInfo.customVerify = "verified account";
        Room plain = room("plain");
        List<Object> items = page(game, shop, sponsor, checked, plain);

        Settings.LIVE_HIDE_GAMING.save(true);
        assertEquals(Arrays.asList("shop", "sponsor", "checked", "plain"), handles(LiveFeedFilter.filter(items)));
        Settings.LIVE_HIDE_GAMING.save(false);
        Settings.LIVE_HIDE_SHOPPING.save(true);
        assertEquals(Arrays.asList("game", "sponsor", "checked", "plain"), handles(LiveFeedFilter.filter(items)));
        Settings.LIVE_HIDE_SHOPPING.save(false);
        Settings.LIVE_HIDE_SPONSORED.save(true);
        assertEquals(Arrays.asList("game", "shop", "checked", "plain"), handles(LiveFeedFilter.filter(items)));
        Settings.LIVE_HIDE_SPONSORED.save(false);
        Settings.LIVE_HIDE_VERIFIED.save(true);
        assertEquals(Arrays.asList("game", "shop", "sponsor", "plain"), handles(LiveFeedFilter.filter(items)));
    }

    @Test
    public void theVerifiedFlagAndTheBadgeTextBothCount() {
        Room flagged = room("flagged");
        flagged.owner.isVerified = true;
        assertEquals("verified", LiveFeedFilter.LiveRoom.of(flagged).verifiedBy);
        Room badged = room("badged");
        badged.owner.authenticationInfo = new Auth();
        badged.owner.authenticationInfo.customVerify = "verified account";
        assertEquals("custom_verify", LiveFeedFilter.LiveRoom.of(badged).verifiedBy);
        assertNull(LiveFeedFilter.LiveRoom.of(room("plain")).verifiedBy);
    }

    @Test
    public void aGamePartnershipCountsAsSponsored() {
        Room partner = room("partner");
        partner.partnershipInfo = new Partnership();
        partner.partnershipInfo.promotingRoom = true;
        Settings.LIVE_HIDE_SPONSORED.save(true);
        assertEquals(Arrays.asList("plain"), handles(LiveFeedFilter.filter(page(partner, room("plain")))));
    }

    @Test
    public void theGamingCategoryCountsWithoutAGameTag() {
        // A stream filed under Gaming with no game picked comes with the category alone.
        Room byId = room("byId");
        byId.hashtag = new Hashtag();
        byId.hashtag.id = LiveFeedFilter.GAMING_HASHTAG_ID;
        byId.hashtag.title = "Juegos";
        Room byTitle = room("byTitle");
        byTitle.hashtag = new Hashtag();
        byTitle.hashtag.title = "Gaming";
        Room music = room("music");
        music.hashtag = new Hashtag();
        music.hashtag.id = 7L;
        music.hashtag.title = "Music";
        Settings.LIVE_HIDE_GAMING.save(true);
        assertEquals(Arrays.asList("music"), handles(LiveFeedFilter.filter(page(byId, byTitle, music))));
    }

    @Test
    public void categoriesMatchTheTopicTheTagsAndTheGame() {
        Room music = room("music");
        music.hashtag = new Hashtag();
        music.hashtag.title = "Music";
        Room chat = room("chat");
        chat.taxonomyTagInfo = new Taxonomy();
        chat.taxonomyTagInfo.level1Tag = Arrays.asList("chatting", "creative");
        Room game = gaming("game");
        Settings.LIVE_HIDDEN_CATEGORIES.save("music, chat, fortnite");
        assertEquals(Arrays.asList("plain"),
                handles(LiveFeedFilter.filter(page(music, chat, game, room("plain")))));
    }

    @Test
    public void rangesAreInclusiveAndAnUnknownCountKeepsTheRoom() {
        Room few = room("few");
        few.userCount = 9L;
        Room low = room("low");
        low.userCount = 10L;
        Room high = room("high");
        high.userCount = 500L;
        Room over = room("over");
        over.userCount = 501L;
        Room unknown = room("unknown");
        unknown.userCount = null;
        Settings.LIVE_MIN_MAX_VIEWERS.save("10-500");
        assertEquals(Arrays.asList("low", "high", "unknown"),
                handles(LiveFeedFilter.filter(page(few, low, high, over, unknown))));

        Settings.LIVE_MIN_MAX_VIEWERS.save(ANY);
        Room small = room("small");
        small.owner.followInfo.followerCount = 50L;
        Room big = room("big");
        big.owner.followInfo.followerCount = 5_000_000L;
        Room noFollow = room("noFollow");
        noFollow.owner.followInfo = null;
        Settings.LIVE_MIN_MAX_FOLLOWERS.save("100-100000");
        assertEquals(Arrays.asList("plain", "noFollow"),
                handles(LiveFeedFilter.filter(page(small, room("plain"), big, noFollow))));
    }

    @Test
    public void blockedCreatorsAndTitleWordsComeAlongFromTheVideoFilter() {
        Room blocked = room("blocked");
        Room worded = room("worded");
        worded.title = "GIVEAWAY tonight";
        Settings.BLOCKED_CREATORS.save("@blocked");
        Settings.BLOCKED_CAPTION_WORDS.save("giveaway");
        assertEquals(Arrays.asList("plain"),
                handles(LiveFeedFilter.filter(page(blocked, worded, room("plain")))));
    }

    @Test
    public void anExceptionGetsPastTheKindRulesButNeverPastABlockOrShopping() {
        Settings.CREATOR_FILTER_EXCEPTIONS.save("@friend");
        Settings.LIVE_HIDE_GAMING.save(true);
        Settings.LIVE_MIN_MAX_VIEWERS.save("1000-" + Long.MAX_VALUE);
        assertEquals(Arrays.asList("friend"),
                handles(LiveFeedFilter.filter(page(gaming("friend"), gaming("stranger")))));

        Room shop = room("friend");
        shop.hasCommerceGoods = true;
        Settings.LIVE_HIDE_SHOPPING.save(true);
        assertEquals("shopping is a hard rule", 0, LiveFeedFilter.filter(page(shop)).size());

        Settings.LIVE_HIDE_SHOPPING.save(false);
        Settings.BLOCKED_CREATORS.save("@friend");
        assertEquals("so is a block", 0, LiveFeedFilter.filter(page(gaming("friend"))).size());
    }

    @Test
    public void itemsThatAreNotRoomsPassUntouched() {
        Settings.LIVE_HIDE_GAMING.save(true);
        Item banner = new Item(3, gaming("banner"));
        List<Object> items = new ArrayList<>(Arrays.asList(banner, new Item(1, gaming("game"))));
        List<?> kept = LiveFeedFilter.filter(items);
        assertEquals(1, kept.size());
        assertSame(banner, kept.get(0));
    }

    @Test
    public void aRunOfWholeHiddenPagesLetsOneRoomThroughSoTheFeedKeepsLoading() {
        Settings.LIVE_HIDE_GAMING.save(true);
        Settings.BLOCKED_CREATORS.save("@blocked");
        for (int run = 1; run <= LiveFeedFilter.HIDDEN_PAGES_BEFORE_ONE_SHOWS; run++) {
            assertEquals("page " + run + " stays hidden", 0,
                    LiveFeedFilter.filter(page(gaming("a" + run), gaming("b" + run))).size());
        }
        // The next whole page gives up one room, and never a blocked creator's.
        assertEquals(Arrays.asList("next"),
                handles(LiveFeedFilter.filter(page(room("blocked"), gaming("next"), gaming("after")))));
        // The run starts over after that.
        assertEquals(0, LiveFeedFilter.filter(page(gaming("again"))).size());

        // A page that keeps a room of its own resets the run too.
        LiveFeedFilter.resetForTests();
        for (int run = 1; run <= LiveFeedFilter.HIDDEN_PAGES_BEFORE_ONE_SHOWS; run++) {
            LiveFeedFilter.filter(page(gaming("c" + run)));
        }
        assertEquals(Arrays.asList("plain"), handles(LiveFeedFilter.filter(page(gaming("d"), room("plain")))));
        assertEquals(0, LiveFeedFilter.filter(page(gaming("e"))).size());
    }

    @Test
    public void aPageOfOnlyBlockedCreatorsNeverStandsIn() {
        Settings.BLOCKED_CREATORS.save("@blocked");
        for (int run = 0; run <= LiveFeedFilter.HIDDEN_PAGES_BEFORE_ONE_SHOWS + 2; run++) {
            assertEquals(0, LiveFeedFilter.filter(page(room("blocked"))).size());
        }
    }

    /**
     * The handler that fills the LIVE feed also fills the Following tab's LIVE row and the Inbox's
     * LIVE line, named by the provider's request type (#212: two of six live friends left in the
     * Inbox). Those are creators the viewer follows, so the rules about a LIVE's kind and numbers
     * stay off them and only a block hides one. A page of the feed, named or not, gets every rule.
     */
    @Test
    public void theFollowingAndInboxRowsLoseBlockedCreatorsAndNothingElse() {
        Settings.LIVE_HIDE_GAMING.save(true);
        Settings.LIVE_MIN_MAX_VIEWERS.save("1000-" + Long.MAX_VALUE);
        Settings.BLOCKED_CREATORS.save("@blocked");
        Room big = room("big");
        big.userCount = 5000L;
        for (String row : new String[]{
                "following_window_live_cell_refresh", "homepage_follow_video_head_load_more",
                "message_live_cell_refresh", "tiktok_message_inner_loadmore",
                "push_push_refresh", "inner_push_inner_push_refresh", "friends_feed_refresh", "live_watch_later_refresh"}) {
            assertEquals(row, Arrays.asList("friend", "small"),
                    handles(LiveFeedFilter.filter(page(gaming("friend"), room("blocked"), room("small")), row)));
        }
        assertEquals("a page of the feed", Arrays.asList("big"),
                handles(LiveFeedFilter.filter(page(gaming("friend"), room("blocked"), room("small"), big), "toplive_user_host_room_loadmore")));
        assertEquals("a page the patch didn't name", Arrays.asList("big"),
                handles(LiveFeedFilter.filter(page(gaming("friend"), room("blocked"), room("small"), big), null)));
        assertEquals("the explore drawer", Arrays.asList("big"),
                handles(LiveFeedFilter.filter(page(gaming("friend"), big), "tikcast_game_drawer_inner_sub_feed_refresh")));
    }

    /** A Following row of only blocked creators is not a hidden page of the feed, which loads the next one. */
    @Test
    public void aFollowingRowNeverCountsTowardTheFeedsRunOfHiddenPages() {
        Settings.LIVE_HIDE_GAMING.save(true);
        Settings.BLOCKED_CREATORS.save("@blocked");
        for (int run = 0; run <= LiveFeedFilter.HIDDEN_PAGES_BEFORE_ONE_SHOWS + 2; run++) {
            assertEquals(0, LiveFeedFilter.filter(page(room("blocked")), "message_live_cell_refresh").size());
        }
        // A Following row keeping its room between two hidden feed pages doesn't end the run either.
        for (int run = 1; run <= LiveFeedFilter.HIDDEN_PAGES_BEFORE_ONE_SHOWS; run++) {
            assertEquals("feed page " + run, 0, LiveFeedFilter.filter(page(gaming("a" + run))).size());
            assertEquals("the row keeps a gaming LIVE", 1,
                    LiveFeedFilter.filter(page(gaming("row" + run)), "following_window_live_cell_loadmore").size());
        }
        assertEquals("the fifth hidden feed page gives up one room", 1, LiveFeedFilter.filter(page(gaming("next"))).size());
    }

    @Test
    public void theReportCountsPagesRoomsAndRules() {
        Settings.LIVE_HIDE_GAMING.save(true);
        Settings.LIVE_HIDE_SHOPPING.save(true);
        Room shop = room("shop");
        shop.hasCommerceGoods = true;
        LiveFeedFilter.filter(page(gaming("a"), shop, room("plain")));
        LiveFeedFilter.filter(page(gaming("b")), "message_live_cell_refresh");
        String report = String.join("\n", LiveFeedFilter.Report.INSTANCE.lines());
        assertTrue(report, report.contains("Filter the LIVE feed: on"));
        assertTrue(report, report.contains("LIVE feed pages since TikTok started: 2"));
        assertTrue(report, report.contains("LIVE rows outside the feed (Following, Inbox, pushes), blocked creators only: 1"));
        assertTrue(report, report.contains("Rooms checked: 4, hidden: 2"));
        assertTrue(report, report.contains("Hidden by rule: gaming 1, shopping 1"));
    }

    /** A LIVE room ID made at {@code ms}: the time it was made, in seconds, in its top 32 bits. */
    private static long idMadeAt(long ms) {
        return ((ms / 1000) << 32) | 4242;
    }

    /**
     * #57: the LIVE feed sends each room's start time as 0, so how long a LIVE had been on was
     * out of reach. A room's ID carries the time the room was made, the way the host's pill over
     * a LIVE watched unseen reads it, so the range applies to that. A room whose ID says nothing
     * is kept, the way a count TikTok didn't send is.
     */
    @Test
    public void minutesLiveComeFromTheRoomsIdAndAnUnknownKeepsTheRoom() {
        long now = System.currentTimeMillis();
        Room fresh = room("fresh");
        fresh.id = idMadeAt(now - 5 * 60_000L);
        Room hourOld = room("hourOld");
        hourOld.id = idMadeAt(now - 65 * 60_000L);
        Room unknown = room("unknown");
        assertEquals(5, LiveFeedFilter.LiveRoom.of(fresh, now).minutesLive);
        assertEquals(65, LiveFeedFilter.LiveRoom.of(hourOld, now).minutesLive);
        assertEquals(-1, LiveFeedFilter.LiveRoom.of(unknown, now).minutesLive);

        List<Object> items = page(fresh, hourOld, unknown);
        assertSame("the whole range keeps them all", items, LiveFeedFilter.filter(items));

        Settings.LIVE_MIN_MAX_MINUTES.save("10-" + Long.MAX_VALUE);
        assertEquals(Arrays.asList("hourOld", "unknown"),
                handles(LiveFeedFilter.filter(page(fresh, hourOld, unknown))));

        Settings.LIVE_MIN_MAX_MINUTES.save("0-30");
        assertEquals(Arrays.asList("fresh", "unknown"),
                handles(LiveFeedFilter.filter(page(fresh, hourOld, unknown))));

        // A row outside the feed keeps every rule but a block off.
        assertEquals(Arrays.asList("fresh", "hourOld", "unknown"),
                handles(LiveFeedFilter.filter(page(fresh, hourOld, unknown), "following_live_skylight")));
        String report = String.join("\n", LiveFeedFilter.Report.INSTANCE.lines());
        assertTrue(report, report.contains("Hidden by rule: minutes live 2"));
    }
}
