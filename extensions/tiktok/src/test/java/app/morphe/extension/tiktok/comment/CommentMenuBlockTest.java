/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ListView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorService;
import app.morphe.extension.tiktok.blockauthor.VideoAuthor;
import app.morphe.extension.tiktok.feed.AuthorRegion;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.android.ugc.aweme.comment.model.Comment;
import com.ss.android.ugc.aweme.commentv2.commentlist.viewmodel.CommentDeleteVM;
import com.ss.android.ugc.aweme.profile.model.User;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Block this commenter (#169) and Show account country (#417) in the comment menu, against
 * stand-ins shaped like 47.1.4's rows.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
public class CommentMenuBlockTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int TOP = 0x1;
    private static final int BOTTOM = 0x10;
    private static final int BLOCK_GLYPH = 0x7f01002c;
    private static final int REPORT_GLYPH = 0x7f01078f;

    /** The panel: one Comment field among others, as CommentLongPressFragment holds it. */
    public static final class Panel {
        public String enterFrom = "comment_list";
        public Comment comment;

        Panel(Comment comment) { this.comment = comment; }
    }

    public static final class UserComment extends Comment {
        public final User user;
        public Sticker stickerStruct;
        public List<Object> replyComments;

        UserComment(String cid, User user) {
            super(cid, false);
            this.user = user;
        }

        public User getUser() { return user; }
    }

    public static final class Sticker {
        public String id;
        public String stickerEnterMethod;
        Sticker(String id) { this.id = id; }
    }

    private static UserComment sticker(String cid, String author, String id) {
        UserComment comment = new UserComment(cid, user(author));
        comment.stickerStruct = new Sticker(id);
        return comment;
    }

    private static BooleanSetting toggle(String key) {
        BooleanSetting setting = (BooleanSetting) Setting.getSettingFromPath(key);
        assertNotNull(key, setting);
        assertFalse(setting.defaultValue);
        return setting;
    }

    @Test public void stickerBlockHidesOnlyThatStickerAndUndoRestoresItWithoutBlockingTheAuthor() {
        BooleanSetting block = toggle("block_sticker_from_comment");
        StringSetting ids = (StringSetting) Setting.getSettingFromPath("blocked_sticker_ids");
        assertNotNull(ids);
        Settings.BLOCK_FROM_COMMENT_MENU.save(false);
        UserComment target = sticker("1", "200", "s12");
        Panel panel = new Panel(target);
        String key = "hushfeed_block_sticker";
        try {
            assertNull(keyed(CommentMenuBlock.items(panel, menu()), key));
            block.save(true);
            assertEquals(2, CommentMenuBlock.panelGate(CommentMenuBlock.PANEL_GATE, 3));
            assertNull(keyed(CommentMenuBlock.items(new Panel(new UserComment("3", user("200"))), menu()), key));
            assertNull(keyed(CommentMenuBlock.items(new Panel(sticker("4", "200", "0")), menu()), key));
            assertNull(keyed(CommentMenuBlock.items(new Panel(sticker("5", "100", "s12")), menu()), key));
            Row old = keyed(CommentMenuBlock.items(panel, menu()), key);
            assertNotNull(old);
            target.stickerStruct = new Sticker("s123");
            old.click.invoke();
            assertEquals("", ids.get());
            target.stickerStruct = new Sticker("s12");
            View cell = new View(activity);
            CommentTools.registerCommentCell(cell, target);
            Row row = keyed(CommentMenuBlock.items(panel, menu()), key);
            assertEquals("Block this sticker", row.label);
            row.click.invoke();
            row.click.invoke();
            assertEquals("s12", ids.get());
            assertTrue(requests.isEmpty());
            assertTrue(CommentDeleteVM.POSTED.isEmpty());
            assertEquals(View.GONE, cell.getVisibility());
            assertEquals(1, undos.size());
            UserComment other = sticker("2", "200", "s123");
            UserComment own = sticker("6", "100", "s12");
            other.replyComments = new ArrayList<>(Arrays.asList(sticker("7", "300", "s12"), own));
            CommentMediaFilterTest.ItemList page = new CommentMediaFilterTest.ItemList(
                    new ArrayList<>(Arrays.asList(other, target)));
            CommentTools.onCommentListLoaded(page);
            assertEquals(List.of(other), page.items);
            assertEquals(List.of(own), other.replyComments);
            ids.save("s12,s123");
            undos.get(0).run();
            assertEquals("s123", ids.get());
            assertEquals(View.VISIBLE, cell.getVisibility());
            page.items.add(target);
            CommentTools.onCommentListLoaded(page);
            assertEquals(List.of(target), page.items);
        } finally {
            block.resetToDefault();
            ids.resetToDefault();
        }
    }

    enum Tab { FAV_STICKER, POPULAR_STICKER, SYSTEM_EMOJI, SET_STICKERS }

    static final class TrendingItem {
        final Base stickerBase;
        TrendingItem(long id, String thirdPartyId) { stickerBase = new Base(id, thirdPartyId); }
    }

    static final class Base {
        final Long id;
        final String thirdPartyStickerId;
        Base(long id, String external) { this.id = id; thirdPartyStickerId = external; }
    }

    @Test public void theTabIsAProjectionAndTrendingFollowsLoadedPagesAndRecycledRows() {
        BooleanSetting hideTab = toggle("hide_trending_sticker_tab");
        BooleanSetting hideComments = toggle("hide_trending_sticker_comments");
        List<Tab> tabs = List.of(Tab.FAV_STICKER, Tab.POPULAR_STICKER, Tab.SYSTEM_EMOJI, Tab.SET_STICKERS);
        UserComment popular = sticker("1", "200", "123");
        UserComment external = sticker("2", "200", "Animated1");
        UserComment samePrefix = sticker("3", "200", "1234");
        UserComment sameLetters = sticker("4", "200", "animated1");
        UserComment mine = sticker("5", "100", "123");
        try {
            assertSame(tabs, StickerFilter.panelTabs(tabs));
            hideTab.save(true);
            assertEquals(List.of(Tab.FAV_STICKER, Tab.SYSTEM_EMOJI, Tab.SET_STICKERS), StickerFilter.panelTabs(tabs));
            assertEquals(4, tabs.size());
            hideComments.save(true);
            View cell = new View(activity);
            CommentTools.registerCommentCell(cell, popular);
            assertEquals(View.VISIBLE, cell.getVisibility());
            StickerFilter.trendingPage(List.of(new TrendingItem(123, null)), 0);
            assertEquals(View.GONE, cell.getVisibility());
            CommentTools.registerCommentCell(cell, samePrefix);
            assertEquals(View.VISIBLE, cell.getVisibility());
            StickerFilter.trendingPage(List.of(new TrendingItem(0, "Animated1")), 20);
            CommentMediaFilterTest.ItemList page = new CommentMediaFilterTest.ItemList(
                    new ArrayList<>(Arrays.asList(popular, external, samePrefix, sameLetters, mine)));
            CommentTools.onCommentListLoaded(page);
            assertEquals(Arrays.asList(samePrefix, sameLetters, mine), page.items);
            PausedProcess.set(true);
            assertSame(tabs, StickerFilter.panelTabs(tabs));
            assertFalse(StickerFilter.matches(popular));
            PausedProcess.set(false);
            StickerFilter.trendingPage(List.of(new TrendingItem(987, null)), 0);
            assertFalse(StickerFilter.matches(popular));
            assertFalse(StickerFilter.matches(external));
        } finally {
            PausedProcess.set(false);
            StickerFilter.trendingPage(List.of(), 0);
            hideTab.resetToDefault();
            hideComments.resetToDefault();
        }
    }

    @Test public void aCachedPageWhileFilteringIsOffReplacesThePreviousTrendingList() {
        BooleanSetting hide = toggle("hide_trending_sticker_comments");
        UserComment previous = sticker("1", "200", "123");
        UserComment current = sticker("2", "200", "Animated1");
        try {
            hide.save(true);
            StickerFilter.trendingPage(List.of(new TrendingItem(123, null)), 0);
            assertTrue(StickerFilter.matches(previous));
            hide.save(false);
            StickerFilter.trendingPage(List.of(new TrendingItem(0, " Animated1 ")), 0);
            assertFalse(StickerFilter.matches(current));
            hide.save(true);
            assertFalse(StickerFilter.matches(previous));
            assertTrue(StickerFilter.matches(current));
        } finally {
            StickerFilter.trendingPage(List.of(), 0);
            hide.resetToDefault();
        }
    }

    @Test public void trendingCommentsAreIndependentOfHidingTheTabAndKeepMyOwnStickers() {
        BooleanSetting hideTab = toggle("hide_trending_sticker_tab");
        BooleanSetting hideComments = toggle("hide_trending_sticker_comments");
        UserComment popular = sticker("1", "200", "789");
        popular.stickerStruct.stickerEnterMethod = "dm_popular_sticker_tab";
        UserComment mine = sticker("2", "100", "789");
        mine.stickerStruct.stickerEnterMethod = "dm_popular_sticker_tab";
        UserComment other = sticker("3", "200", "456");
        other.stickerStruct.stickerEnterMethod = "favourites";
        CommentMediaFilterTest.ItemList page = new CommentMediaFilterTest.ItemList(
                new ArrayList<>(Arrays.asList(popular, mine, other)));
        try {
            hideTab.save(true);
            CommentTools.onCommentListLoaded(page);
            assertEquals(3, page.items.size());
            hideTab.save(false);
            hideComments.save(true);
            CommentTools.onCommentListLoaded(page);
            assertEquals(Arrays.asList(mine, other), page.items);
        } finally {
            hideTab.resetToDefault();
            hideComments.resetToDefault();
        }
    }

    /** The menu's click callback and its second callback, both one-method interfaces. */
    public interface Click { Object invoke(); }
    public interface Measure { Object invoke(Object value); }

    public enum Tone { PLAIN }

    /** The row style: corner flags, a text colour switch and a tone, built with a defaults mask. */
    public static final class Style {
        public int corners;
        public final boolean alternate;
        public final Tone tone;

        public Style(int corners, boolean alternate, Tone tone, int defaults) {
            this.corners = (defaults & 1) != 0 ? 0 : corners;
            this.alternate = (defaults & 2) == 0 && alternate;
            this.tone = (defaults & 4) != 0 ? null : tone;
        }
    }

    public static class Item {
        public final int viewType;

        Item(int viewType) { this.viewType = viewType; }
    }

    public static final class Row extends Item {
        public final String key;
        public final Integer icon;
        public final String label;
        public final Click click;
        public final Style style;
        public final Measure measure;

        public Row(String key, Integer icon, String label, Click click, Style style, Measure measure) {
            super(1);
            this.key = key;
            this.icon = icon;
            this.label = label;
            this.click = click;
            this.style = style;
            this.measure = measure;
        }
    }

    private static final class Request {
        final VideoAuthor author;
        final String account;
        final boolean undo;
        final BlockAuthorService.Callback callback;

        Request(VideoAuthor author, String account, boolean undo, BlockAuthorService.Callback callback) {
            this.author = author; this.account = account; this.undo = undo; this.callback = callback;
        }
    }

    private static final class Asked {
        final String uid;
        final String secUid;
        final AccountCountry.Callback callback;

        Asked(String uid, String secUid, AccountCountry.Callback callback) {
            this.uid = uid; this.secUid = secUid; this.callback = callback;
        }
    }

    private static final int GLOBE_GLYPH = 0x7f010801;

    private final List<Request> requests = new ArrayList<>();
    private final List<Asked> lookups = new ArrayList<>();
    private final List<Runnable> undos = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();
    private final List<String> notices = new ArrayList<>();
    private Activity activity;
    private boolean oldMenu;
    private boolean oldCountry;
    private boolean oldTools;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setActivity(activity);
        oldTools = SettingsStatus.commentToolsEnabled;
        oldMenu = Settings.BLOCK_FROM_COMMENT_MENU.get();
        oldCountry = Settings.COUNTRY_FROM_COMMENT_MENU.get();
        SettingsStatus.commentToolsEnabled = true;
        Settings.BLOCK_FROM_COMMENT_MENU.save(true);
        Settings.COUNTRY_FROM_COMMENT_MENU.save(false);
        AuthorRegion.forgetSeenRegions();
        CommentMenuBlock.lookupForTests = (uid, secUid, callback) -> lookups.add(new Asked(uid, secUid, callback));
        SignedInUser.idForTests = "100";
        CommentMenuBlock.setIcon(BLOCK_GLYPH);
        CommentMenuBlock.transportForTests = (author, account, undo, callback) ->
                requests.add(new Request(author, account, undo, callback));
        CommentMenuBlock.feedbackForTests = new CommentMenuBlock.Feedback() {
            @Override public void undo(String message, Runnable undo) {
                messages.add(message);
                undos.add(undo);
            }
            @Override public void notice(String message) { notices.add(message); }
        };
        CommentDeleteVM.POSTED.clear();
    }

    @After public void tearDown() {
        CommentMenuBlock.transportForTests = null;
        CommentMenuBlock.feedbackForTests = null;
        CommentMenuBlock.lookupForTests = null;
        CommentMenuBlock.globe = -1;
        CommentMenuBlock.setIcon(0);
        AuthorRegion.forgetSeenRegions();
        Settings.COUNTRY_FROM_COMMENT_MENU.save(oldCountry);
        ((List<?>) ReflectionHelpers.getStaticField(CommentMenuBlock.class, "BUILT")).clear();
        ((Map<?, ?>) ReflectionHelpers.getStaticField(CommentMenuBlock.class, "IN_FLIGHT")).clear();
        ((List<?>) ReflectionHelpers.getStaticField(CommentMenuBlock.class, "MOVED")).clear();
        CommentDeleteVM.POSTED.clear();
        SignedInUser.idForTests = null;
        Settings.BLOCK_FROM_COMMENT_MENU.save(oldMenu);
        SettingsStatus.commentToolsEnabled = oldTools;
        activity.finish();
    }

    private static User user(String uid) {
        User user = new User();
        user.uid = uid;
        user.uniqueId = "commenter" + uid;
        return user;
    }

    private static Row row(String key, int corners) {
        return new Row(key, key.equals("report") ? REPORT_GLYPH : 0x7f010001, key, () -> null,
                new Style(corners, false, Tone.PLAIN, 0), null);
    }

    /** Copy alone in its group, then Delete and Report sharing one. */
    private static List<Object> menu() {
        return new ArrayList<>(Arrays.asList(row("copy", TOP | BOTTOM), row("delete", TOP), row("report", BOTTOM)));
    }

    private static Row owned(List<?> rows) {
        return keyed(rows, CommentMenuBlock.KEY);
    }

    private static Row country(List<?> rows) {
        return keyed(rows, CommentMenuBlock.COUNTRY_KEY);
    }

    private static Row keyed(List<?> rows, String key) {
        Row found = null;
        for (Object item : rows) {
            if (item instanceof Row && key.equals(((Row) item).key)) {
                assertNull("one " + key + " row", found);
                found = (Row) item;
            }
        }
        return found;
    }

    /**
     * #667: Send to is a row of TikTok's full menu. At 3 the share revamp opens a small popover
     * without it, so holding a comment to share means never 3, plus the row's own gate from 1.
     */
    @Test public void holdingACommentToShareOpensTheFullMenuWithItsChatRow() {
        String menu = "comment_share_expose_revamp";
        String chat = "long_press_to_share_comment";
        Settings.BLOCK_FROM_COMMENT_MENU.save(false);
        Settings.COUNTRY_FROM_COMMENT_MENU.save(false);
        boolean share = Settings.SHARE_ANY_COMMENT.get();
        try {
            Settings.COMMENT_SHARE_PANEL.save(true);
            assertEquals("the full menu, not the popover", 2, CommentMenuBlock.panelGate(menu, 3));
            for (int value : new int[]{0, 1, 2}) {
                assertEquals("the button beside the heart is TikTok's", value, CommentMenuBlock.panelGate(menu, value));
            }
            assertEquals("Send to, after TikTok's check of the comment", 1, CommentMenuBlock.panelGate(chat, 0));
            for (int value : new int[]{1, 2}) assertEquals(value, CommentMenuBlock.panelGate(chat, value));
            assertEquals(0, CommentMenuBlock.panelGate("other", 0));
            assertEquals(3, CommentMenuBlock.panelGate("other", 3));
            assertEquals(3, CommentMenuBlock.panelGate(null, 3));

            // Share any comment answers the same two gates, and either may be asked first.
            Settings.SHARE_ANY_COMMENT.save(true);
            for (String gate : new String[]{menu, chat}) {
                for (int value : new int[]{0, 1, 2, 3}) {
                    int answer = CommentMenuBlock.panelGate(gate, ShareAnyComment.shareGate(gate, value));
                    assertEquals(answer, ShareAnyComment.shareGate(gate, CommentMenuBlock.panelGate(gate, value)));
                    assertTrue(gate + " offers the share: " + answer, answer >= 1);
                    if (menu.equals(gate)) assertTrue("never the popover: " + answer, answer < 3);
                }
            }

            Settings.SHARE_ANY_COMMENT.save(false);
            SettingsStatus.commentToolsEnabled = false;
            assertEquals(3, CommentMenuBlock.panelGate(menu, 3));
            assertEquals(0, CommentMenuBlock.panelGate(chat, 0));
            SettingsStatus.commentToolsEnabled = true;
            Settings.COMMENT_SHARE_PANEL.save(false);
            assertEquals("off, the hold is TikTok's", 3, CommentMenuBlock.panelGate(menu, 3));
            assertEquals(0, CommentMenuBlock.panelGate(chat, 0));
        } finally {
            Settings.COMMENT_SHARE_PANEL.resetToDefault();
            Settings.SHARE_ANY_COMMENT.save(share);
        }
    }

    // ---- Show account country (#417) ----------------------------------------------------

    /**
     * At 3, TikTok's comment share revamp opens a small popover the rows never reach (#417).
     * 2 keeps its share button and brings the menu back, but only while a row is on.
     */
    @Test public void theShareStylePanelGivesWayToTheMenuWhileARowIsOn() {
        String gate = "comment_share_expose_revamp";
        Settings.BLOCK_FROM_COMMENT_MENU.save(false);
        Settings.COUNTRY_FROM_COMMENT_MENU.save(true);
        assertEquals(2, CommentMenuBlock.panelGate(gate, 3));
        Settings.COUNTRY_FROM_COMMENT_MENU.save(false);
        Settings.BLOCK_FROM_COMMENT_MENU.save(true);
        assertEquals(2, CommentMenuBlock.panelGate(gate, 3));
        for (int value : new int[]{0, 1, 2, 4}) assertEquals(value, CommentMenuBlock.panelGate(gate, value));
        assertEquals(3, CommentMenuBlock.panelGate("comment_share_expose", 3));
        assertEquals(3, CommentMenuBlock.panelGate(null, 3));

        Settings.BLOCK_FROM_COMMENT_MENU.save(false);
        assertEquals(3, CommentMenuBlock.panelGate(gate, 3));
        // #872: the popover has no share rows, so Share any comment needs the menu as well.
        Settings.SHARE_ANY_COMMENT.save(true);
        assertEquals(2, CommentMenuBlock.panelGate(gate, 3));
        Settings.SHARE_ANY_COMMENT.resetToDefault();
        Settings.BLOCK_FROM_COMMENT_MENU.save(true);
        SettingsStatus.commentToolsEnabled = false;
        assertEquals(3, CommentMenuBlock.panelGate(gate, 3));
    }

    @Test public void theCountryRowGoesLastAndOnlyItClosesTheGroup() {
        Settings.COUNTRY_FROM_COMMENT_MENU.save(true);
        CommentMenuBlock.globe = GLOBE_GLYPH;
        Panel panel = new Panel(new UserComment("c1", user("200")));
        List<Object> nativeRows = menu();
        Row report = (Row) nativeRows.get(2);

        List<?> both = CommentMenuBlock.items(panel, nativeRows);
        assertEquals(5, both.size());
        Row block = owned(both);
        Row country = country(both);
        assertSame(report, both.get(2));
        assertSame(block, both.get(3));
        assertSame(country, both.get(4));
        assertEquals("Block sits inside the group now", 0, block.style.corners);
        assertEquals(BOTTOM, country.style.corners);
        assertEquals(0, report.style.corners);
        assertEquals("Show account country", country.label);
        assertEquals(Integer.valueOf(GLOBE_GLYPH), country.icon);
        assertSame(Tone.PLAIN, country.style.tone);
        assertNull(country.measure);
        assertTrue(CommentMenuBlock.owns(country));

        Settings.BLOCK_FROM_COMMENT_MENU.save(false);
        List<?> alone = CommentMenuBlock.items(panel, new ArrayList<>(both));
        assertEquals(4, alone.size());
        assertNull(owned(alone));
        assertSame(country(alone), alone.get(3));
        assertEquals(BOTTOM, country(alone).style.corners);
        assertEquals(0, report.style.corners);

        Settings.COUNTRY_FROM_COMMENT_MENU.save(false);
        List<?> none = CommentMenuBlock.items(panel, new ArrayList<>(alone));
        assertEquals(3, none.size());
        assertEquals("Report gets its corners back", BOTTOM, report.style.corners);
    }

    @Test public void withoutTikToksGlobeTheCountryRowBorrowsReportsGlyph() {
        Settings.BLOCK_FROM_COMMENT_MENU.save(false);
        Settings.COUNTRY_FROM_COMMENT_MENU.save(true);
        Row country = country(CommentMenuBlock.items(new Panel(new UserComment("c1", user("200"))), menu()));
        assertEquals(Integer.valueOf(REPORT_GLYPH), country.icon);
        assertEquals("a missing globe is looked up once", 0, CommentMenuBlock.globe);
    }

    @Test public void aCountryTapAsksTikTokAndShowsAndRemembersTheCountry() {
        Settings.COUNTRY_FROM_COMMENT_MENU.save(true);
        Panel panel = new Panel(new UserComment("c1", user("200")));
        Row country = country(CommentMenuBlock.items(panel, menu()));
        country.click.invoke();

        assertEquals(1, lookups.size());
        assertEquals("200", lookups.get(0).uid);
        assertTrue("the country row never blocks", requests.isEmpty());
        lookups.get(0).callback.onAnswer(new AccountCountry.Answer(AccountCountry.Outcome.FOUND, "DE"));
        assertEquals(Arrays.asList("Account based in Germany"), notices);
        assertEquals("comments by that account can show it now", "DE", AuthorRegion.seenRegionByUid("200"));

        country.click.invoke();
        assertEquals("a used row asks nothing more", 1, lookups.size());
    }

    @Test public void noCountryOrAFailedLookupSaysSo() {
        Settings.COUNTRY_FROM_COMMENT_MENU.save(true);
        country(CommentMenuBlock.items(new Panel(new UserComment("c1", user("200"))), menu())).click.invoke();
        lookups.get(0).callback.onAnswer(new AccountCountry.Answer(AccountCountry.Outcome.NONE, null));
        country(CommentMenuBlock.items(new Panel(new UserComment("c2", user("300"))), menu())).click.invoke();
        lookups.get(1).callback.onAnswer(AccountCountry.failed());
        assertEquals(Arrays.asList("TikTok gives no country for this account", "Couldn't get the country. Try again."), notices);
        assertNull(AuthorRegion.seenRegionByUid("200"));
        assertNull(AuthorRegion.seenRegionByUid("300"));

        CommentMenuBlock.lookupForTests = (uid, secUid, callback) -> { throw new IllegalStateException("no client"); };
        country(CommentMenuBlock.items(new Panel(new UserComment("c3", user("400"))), menu())).click.invoke();
        assertEquals("Couldn't get the country. Try again.", notices.get(2));
    }

    @Test public void anOldOrSwitchedOffCountryRowAsksNothing() {
        Settings.COUNTRY_FROM_COMMENT_MENU.save(true);
        Panel panel = new Panel(new UserComment("c1", user("200")));
        Row country = country(CommentMenuBlock.items(panel, menu()));
        panel.comment = new UserComment("c2", user("300"));
        country.click.invoke();

        Row second = country(CommentMenuBlock.items(new Panel(new UserComment("c3", user("200"))), menu()));
        Settings.COUNTRY_FROM_COMMENT_MENU.save(false);
        second.click.invoke();
        assertTrue(lookups.isEmpty());
        assertTrue(notices.isEmpty());
    }

    @Test public void addsTheRowAfterReportAndTakesItsBottomCorners() {
        Panel panel = new Panel(new UserComment("c1", user("200")));
        List<Object> nativeRows = menu();
        Row report = (Row) nativeRows.get(2);
        List<?> rows = CommentMenuBlock.items(panel, nativeRows);

        assertEquals("TikTok's own list is left as it was", 3, nativeRows.size());
        assertEquals(4, rows.size());
        Row block = owned(rows);
        assertSame(block, rows.get(3));
        assertSame(report, rows.get(2));
        assertEquals("Block this commenter", block.label);
        assertEquals(Integer.valueOf(BLOCK_GLYPH), block.icon);
        assertEquals(BOTTOM, block.style.corners);
        assertFalse(block.style.alternate);
        assertSame(Tone.PLAIN, block.style.tone);
        assertNull(block.measure);
        assertEquals("Report no longer rounds the group's bottom", 0, report.style.corners);
        assertTrue(CommentMenuBlock.owns(block));
    }

    @Test public void aRebuildKeepsOneRowAndTurningItOffPutsReportBack() {
        Panel panel = new Panel(new UserComment("c1", user("200")));
        List<Object> nativeRows = menu();
        Row report = (Row) nativeRows.get(2);
        List<?> first = CommentMenuBlock.items(panel, nativeRows);
        List<?> again = CommentMenuBlock.items(panel, nativeRows);
        assertEquals(4, again.size());
        assertNotSame(owned(first), owned(again));
        assertEquals(BOTTOM, owned(again).style.corners);
        assertEquals(0, report.style.corners);

        // An earlier pass's row handed back in is taken out, not doubled.
        List<?> fed = CommentMenuBlock.items(panel, new ArrayList<>(again));
        assertEquals(4, fed.size());

        Settings.BLOCK_FROM_COMMENT_MENU.save(false);
        assertSame(nativeRows, CommentMenuBlock.items(panel, nativeRows));
        assertEquals(BOTTOM, report.style.corners);
        List<?> stripped = CommentMenuBlock.items(panel, new ArrayList<>(fed));
        assertEquals(3, stripped.size());
        assertNull(owned(stripped));
    }

    @Test public void noRowForYourOwnCommentAnUnreadableOneOrWhenSignedOut() {
        List<Object> nativeRows = menu();
        assertSame(nativeRows, CommentMenuBlock.items(new Panel(new UserComment("c1", user("100"))), nativeRows));
        assertSame(nativeRows, CommentMenuBlock.items(new Panel(new UserComment("c2", null)), nativeRows));
        assertSame(nativeRows, CommentMenuBlock.items(new Panel(new Comment("c3", false)), nativeRows));
        assertSame(nativeRows, CommentMenuBlock.items(new Panel(new UserComment("c4", user("0"))), nativeRows));
        assertSame(nativeRows, CommentMenuBlock.items(new Panel(null), nativeRows));
        assertSame(nativeRows, CommentMenuBlock.items(null, nativeRows));

        SignedInUser.idForTests = "";
        assertSame(nativeRows, CommentMenuBlock.items(new Panel(new UserComment("c5", user("200"))), nativeRows));

        SignedInUser.idForTests = "100";
        SettingsStatus.commentToolsEnabled = false;
        assertSame(nativeRows, CommentMenuBlock.items(new Panel(new UserComment("c6", user("200"))), nativeRows));

        SettingsStatus.commentToolsEnabled = true;
        List<Object> noReport = new ArrayList<>(Arrays.asList(row("copy", TOP | BOTTOM)));
        assertSame(noReport, CommentMenuBlock.items(new Panel(new UserComment("c7", user("200"))), noReport));
        assertEquals(TOP | BOTTOM, ((Row) noReport.get(0)).style.corners);
        assertEquals(BOTTOM, ((Row) nativeRows.get(2)).style.corners);
    }

    private static final String ONLY = "hushfeed_only_commenter";
    private static final String HIGHLIGHT = "hushfeed_highlight_commenter";

    @Test public void oneSwitchAddsOnlyTheirCommentsAndHighlightAfterTheOtherRows() {
        UserComment theirs = new UserComment("c1", user("200"));
        Panel panel = new Panel(theirs);
        assertNull(keyed(CommentMenuBlock.items(panel, menu()), ONLY));
        Settings.FIND_COMMENTER.save(true);
        try {
            List<Object> stock = menu();
            Row report = (Row) stock.get(2);
            List<?> rows = CommentMenuBlock.items(panel, stock);
            assertEquals(6, rows.size());
            assertSame(owned(rows), rows.get(3));
            Row only = (Row) rows.get(4);
            Row highlight = (Row) rows.get(5);
            assertEquals(ONLY, only.key);
            assertEquals("Only comments by @commenter200", only.label);
            assertEquals(HIGHLIGHT, highlight.key);
            assertEquals("Highlight @commenter200", highlight.label);
            assertEquals(0, only.style.corners);
            assertEquals("the last one closes the group", BOTTOM, highlight.style.corners);
            assertEquals(0, report.style.corners);

            // Neither one acts on an account, so your own comment gets them, and so does signed out.
            Settings.BLOCK_FROM_COMMENT_MENU.save(false);
            assertEquals("the long press keeps the menu they are in", 2,
                    CommentMenuBlock.panelGate(CommentMenuBlock.PANEL_GATE, 3));
            assertNotNull(keyed(CommentMenuBlock.items(new Panel(new UserComment("c2", user("100"))), menu()), ONLY));
            SignedInUser.idForTests = null;
            List<?> signedOut = CommentMenuBlock.items(panel, menu());
            assertNotNull(keyed(signedOut, ONLY));
            assertNotNull(keyed(signedOut, HIGHLIGHT));
            Settings.BLOCK_FROM_COMMENT_MENU.save(true);
            assertNull(owned(CommentMenuBlock.items(panel, menu())));

            // The list goes by username, so an account without one has nothing to put on it.
            User nameless = user("300");
            nameless.uniqueId = "";
            nameless.nickname = "Sam";
            List<?> named = CommentMenuBlock.items(new Panel(new UserComment("c3", nameless)), menu());
            assertEquals("Only comments by Sam", keyed(named, ONLY).label);
            assertNull(keyed(named, HIGHLIGHT));
        } finally {
            Settings.FIND_COMMENTER.resetToDefault();
        }
        assertNull(keyed(CommentMenuBlock.items(panel, menu()), ONLY));
    }

    @Test public void theirRowNarrowsTheOpenCommentsAndThenBringsThemBack() {
        Settings.FIND_COMMENTER.save(true);
        try {
            UserComment theirs = new UserComment("c1", user("200"));
            Panel panel = new Panel(theirs);
            // No comment section on screen to narrow.
            keyed(CommentMenuBlock.items(panel, menu()), ONLY).click.invoke();
            assertEquals(List.of("Couldn't filter these comments. Open them again."), notices);

            LinearLayout column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            LinearLayout list = new LinearLayout(activity);
            column.addView(list);
            activity.setContentView(column);
            View shown = new View(activity);
            View stranger = new View(activity);
            list.addView(shown);
            list.addView(stranger);
            CommentTools.registerCommentCell(shown, theirs);
            CommentTools.registerCommentCell(stranger, new UserComment("c2", user("300")));
            shadowOf(Looper.getMainLooper()).idle();

            Row only = keyed(CommentMenuBlock.items(panel, menu()), ONLY);
            only.click.invoke();
            assertEquals(View.VISIBLE, shown.getVisibility());
            assertEquals(View.GONE, stranger.getVisibility());
            assertNotNull(column.findViewWithTag(OneCommenter.BAR_TAG));

            Row all = keyed(CommentMenuBlock.items(panel, menu()), ONLY);
            assertEquals("Show all comments", all.label);
            assertEquals("someone else's comment offers them instead", "Only comments by @commenter300",
                    keyed(CommentMenuBlock.items(new Panel(new UserComment("c2", user("300"))), menu()), ONLY).label);
            only.click.invoke();
            assertEquals("a row answers one tap", View.GONE, stranger.getVisibility());
            all.click.invoke();
            assertEquals(View.VISIBLE, stranger.getVisibility());
            assertNull(column.findViewWithTag(OneCommenter.BAR_TAG));
            assertEquals("nothing more was said", 1, notices.size());
            assertTrue("and TikTok was asked for nothing", requests.isEmpty() && lookups.isEmpty());
        } finally {
            OneCommenter.clear();
            Settings.FIND_COMMENTER.resetToDefault();
        }
    }

    @Test public void theHighlightRowPutsTheUsernameOnTheListAndTakesItOff() {
        Settings.FIND_COMMENTER.save(true);
        try {
            Panel panel = new Panel(new UserComment("c1", user("200")));
            keyed(CommentMenuBlock.items(panel, menu()), HIGHLIGHT).click.invoke();
            assertEquals("commenter200", Settings.HIGHLIGHTED_COMMENTERS.get());
            Row off = keyed(CommentMenuBlock.items(panel, menu()), HIGHLIGHT);
            assertEquals("Stop highlighting @commenter200", off.label);
            off.click.invoke();
            assertEquals("", Settings.HIGHLIGHTED_COMMENTERS.get());
        } finally {
            Settings.HIGHLIGHTED_COMMENTERS.resetToDefault();
            Settings.FIND_COMMENTER.resetToDefault();
        }
    }

    /** The row shows on a comment whose replies aren't all open, and its tap opens them. */
    @Test public void theRepliesRowShowsOnACommentWithMoreToOpen() {
        Object[] thread = {null};
        int[] taps = {0};
        Activity activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        ListView list = AllRepliesTest.shownList(activity);
        activity.setContentView(list);
        CommentListScreen.host = new CommentListScreen.Host() {
            @Override Object list(Object screen) { return list; }
        };
        AllReplies.host = new AllReplies.Host() {
            @Override List<?> rows(Object screen) { return thread[0] == null ? List.of() : List.of(thread[0]); }
            @Override Object parent(Object row) { return row; }
            @Override int state(Object row) { return 0; }
            @Override int shown(Object row) { return 0; }
            @Override void open(Object screen, Object row) { taps[0]++; }
        };
        Object sheet = new Object();
        try {
            CommentListScreen.onCreated(sheet);
            UserComment comment = new UserComment("c1", user("200"));
            Panel panel = new Panel(comment);
            Settings.OPEN_ALL_REPLIES.save(true);
            assertNull("no replies left to open",
                    keyed(CommentMenuBlock.items(panel, menu()), CommentMenuBlock.REPLIES_KEY));
            thread[0] = comment;
            Row row = keyed(CommentMenuBlock.items(panel, menu()), CommentMenuBlock.REPLIES_KEY);
            assertEquals("Show all replies", row.label);
            Settings.OPEN_ALL_REPLIES.save(false);
            assertNull(keyed(CommentMenuBlock.items(panel, menu()), CommentMenuBlock.REPLIES_KEY));
            Settings.OPEN_ALL_REPLIES.save(true);
            keyed(CommentMenuBlock.items(panel, menu()), CommentMenuBlock.REPLIES_KEY).click.invoke();
            assertTrue("the tap started nothing", AllReplies.runningForTests() || taps[0] > 0);
        } finally {
            Settings.OPEN_ALL_REPLIES.resetToDefault();
            AllReplies.forgetForTests();
            CommentListScreen.forgetForTests();
            activity.finish();
        }
    }

    @Test public void aTapBlocksTheCommenterTakesTheirCommentsOutAndUndoUnblocks() {
        User commenter = user("200");
        Panel panel = new Panel(new UserComment("c1", commenter));
        Row block = owned(CommentMenuBlock.items(panel, menu()));
        block.click.invoke();

        assertEquals(1, requests.size());
        Request request = requests.get(0);
        assertEquals("200", request.author.uid);
        assertEquals("c1", request.author.awemeId);
        assertEquals("100", request.account);
        assertFalse(request.undo);
        assertTrue("nothing leaves the list before TikTok confirms", CommentDeleteVM.POSTED.isEmpty());

        request.callback.onResult(BlockAuthorService.Result.CONFIRMED);
        assertEquals(Arrays.asList(commenter), CommentDeleteVM.POSTED);
        assertEquals(1, undos.size());
        assertTrue(messages.get(0).startsWith("Blocked "));
        assertTrue(messages.get(0).contains("commenter200"));

        undos.get(0).run();
        undos.get(0).run();
        assertEquals("Undo sends one unblock", 2, requests.size());
        Request undo = requests.get(1);
        assertTrue(undo.undo);
        assertSame(request.author, undo.author);
        assertEquals("100", undo.account);
        undo.callback.onResult(BlockAuthorService.Result.CONFIRMED);
        assertTrue(notices.get(0).startsWith("Unblocked "));

        block.click.invoke();
        assertEquals("a used row sends nothing more", 2, requests.size());
    }

    @Test public void aRefusedBlockLeavesTheCommentsAndOffersNoUndo() {
        Panel panel = new Panel(new UserComment("c1", user("200")));
        owned(CommentMenuBlock.items(panel, menu())).click.invoke();
        requests.get(0).callback.onResult(BlockAuthorService.Result.REJECTED);
        assertTrue(CommentDeleteVM.POSTED.isEmpty());
        assertTrue(undos.isEmpty());
        assertEquals(1, notices.size());
    }

    @Test public void aPanelNowShowingAnotherCommentOrAccountIgnoresTheOldRow() {
        Panel panel = new Panel(new UserComment("c1", user("200")));
        Row block = owned(CommentMenuBlock.items(panel, menu()));
        panel.comment = new UserComment("c2", user("300"));
        block.click.invoke();
        assertTrue(requests.isEmpty());

        Panel other = new Panel(new UserComment("c3", user("200")));
        Row second = owned(CommentMenuBlock.items(other, menu()));
        SignedInUser.idForTests = "400";
        second.click.invoke();
        assertTrue(requests.isEmpty());

        SignedInUser.idForTests = "100";
        Settings.BLOCK_FROM_COMMENT_MENU.save(false);
        second.click.invoke();
        assertTrue(requests.isEmpty());
    }

    @Test public void anUndoTappedWhileTheBlockIsPendingWaitsForIt() {
        Panel first = new Panel(new UserComment("c1", user("200")));
        owned(CommentMenuBlock.items(first, menu())).click.invoke();
        assertEquals(1, requests.size());
        requests.get(0).callback.onResult(BlockAuthorService.Result.CONFIRMED);
        Runnable undo = undos.get(0);

        // A second block of the same commenter from another comment, still on its way.
        Panel second = new Panel(new UserComment("c2", user("200")));
        owned(CommentMenuBlock.items(second, menu())).click.invoke();
        assertEquals(2, requests.size());
        undo.run();
        assertEquals("the Undo waits for the pending block", 2, requests.size());
        requests.get(1).callback.onResult(BlockAuthorService.Result.CONFIRMED);
        assertEquals(3, requests.size());
        assertTrue(requests.get(2).undo);
        assertEquals("the queued Undo already follows that block", 1, undos.size());
    }
}
