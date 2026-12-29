package app.morphe.extension.tiktok.share;

import static org.junit.Assert.*;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class ShareModelFilterTest {
    public static final class Item {
        private final String key;
        private final String label;
        Item(String key) { this(key, null); }
        Item(String key, String label) { this.key = key; this.label = label; }
        public String key() { return key; }
        public String getLabel() { return label; }
    }
    /** Stands in for BaseSharePackage, whose itemType is a public field TikTok never renames. */
    public static final class Package {
        public final String itemType;
        Package(String itemType) { this.itemType = itemType; }
    }
    private static class Post {
        public String itemType = "aweme";
        public final android.os.Bundle extras = new android.os.Bundle();

        Post(String source) {
            extras.putString("panel_source", source);
        }
    }

    @Test public void postMenusOrderAndHideIndependentlyWithoutLosingUnknownActions() {
        Post share = new Post("click_share_button");
        Post press = new Post("long_press");
        Object report = new Item("report"), save = new Item("download"), odd = new Object();
        Object copy = new Item("copy_link"), again = new Item("save");
        List<?> input = List.of(report, save, copy, odd, again);
        assertSame(input, ShareModelFilter.menuActions(share, input));
        Settings.SHARE_ACTION_LAYOUT.save("+copy\n!save\n+report");
        Settings.LONG_PRESS_ACTION_LAYOUT.save("+save\n!copy\n+report");
        assertEquals(List.of(copy, report, odd), ShareModelFilter.menuActions(share, input));
        assertEquals(List.of(save, again, report, odd), ShareModelFilter.menuActions(press, input));
        press.itemType = "aweme_photo";
        assertEquals(List.of(save, again, report, odd), ShareModelFilter.menuActions(press, input));
        for (String type : List.of("comment", "live", "user", "story_highlight")) {
            press.itemType = type;
            assertSame(input, ShareModelFilter.menuActions(press, input));
        }
        assertEquals(5, input.size());
    }

    @Test public void recyclingAHiddenChoiceDoesNotResetTheChosenWidthOnEveryDraw() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        android.widget.FrameLayout row = new android.widget.FrameLayout(context);
        android.view.View cell = new android.view.View(context);
        row.addView(cell, 130, 100);
        row.layout(0, 0, 1000, 240);
        ShareSheetTools.setCellHidden(cell, true);
        ShareSheetTools.setCellHidden(cell, false);
        Settings.SHARE_VISIBLE_ACTIONS.save(4);
        ShareSheetTools.actionBar(new Post("click_share_button"), row);
        ShareSheetTools.sizeActions(row);
        ShareSheetTools.setCellHidden(cell, false);
        assertEquals("the next label pass must leave a visible cell alone", 250, cell.getLayoutParams().width);
    }

    @Test public void aShortVerticalBarIsNeverNarrowedAndACountWithNoRoomShowsWhatFits() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        android.widget.FrameLayout row = new android.widget.FrameLayout(context);
        android.view.View cell = new android.view.View(context);
        row.addView(cell, 390, 62);
        row.layout(0, 0, 390, 240);
        Settings.SHARE_VISIBLE_ACTIONS.save(12);
        ShareSheetTools.actionBar(new Post("click_share_button"), row);
        ShareSheetTools.actionOrientation(row, 1);
        ShareSheetTools.sizeActions(row);
        assertEquals(390, cell.getLayoutParams().width);
        ShareSheetTools.actionOrientation(row, 0);
        ShareSheetTools.sizeActions(row);
        assertEquals("the circles and labels ran into each other",
                ShareSheetTools.NARROWEST_ACTION_DP, cell.getLayoutParams().width);
        Settings.SHARE_VISIBLE_ACTIONS.save(6);
        ShareSheetTools.actionBar(new Post("click_share_button"), row);
        ShareSheetTools.sizeActions(row);
        assertEquals(65, cell.getLayoutParams().width);
    }

    @Test public void horizontalCellsFitTheChosenCountAndRecoverOnReuse() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        android.widget.FrameLayout bar = new android.widget.FrameLayout(context);
        android.widget.FrameLayout row = new android.widget.FrameLayout(context);
        bar.addView(row);
        android.view.View cell = new android.view.View(context);
        row.addView(cell, 130, 100);
        row.setPadding(20, 0, 20, 0);
        row.layout(0, 0, 1040, 240);
        Settings.SHARE_VISIBLE_ACTIONS.save(4);
        ShareSheetTools.actionBar(new Post("click_share_button"), bar);
        ShareSheetTools.sizeActions(row);
        assertEquals(250, cell.getLayoutParams().width);
        ShareSheetTools.actionBar(new Post("long_press"), bar);
        ShareSheetTools.sizeActions(row);
        assertEquals(130, cell.getLayoutParams().width);
    }

    /**
     * The row as TikTok lays it out (S22, 48.3.3): 25 px before the first action and 11 px between
     * two, in neither the row's padding nor the actions' margins.
     */
    private static final class SpacedRow extends android.view.ViewGroup {
        int scrolled;

        SpacedRow(android.content.Context context) {
            super(context);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean mirrored = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int at = 25 - scrolled;
            for (int i = 0; i < getChildCount(); i++) {
                android.view.View cell = getChildAt(i);
                int width = cell.getLayoutParams().width;
                int left = mirrored ? getWidth() - at - width : at;
                cell.layout(left, 0, left + width, 135);
                at += width + 11;
            }
        }

        @Override public boolean canScrollHorizontally(int direction) {
            boolean towardStart = direction < 0 != (getLayoutDirection() == LAYOUT_DIRECTION_RTL);
            return !towardStart || scrolled > 0;
        }

        void lay() {
            requestLayout();
            // Without a measure first, a layout with the same bounds leaves the actions where they were.
            measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(237, MeasureSpec.EXACTLY));
            layout(0, 0, 1080, 237);
        }

        /** How many actions show whole. */
        int whole() {
            int whole = 0;
            for (int i = 0; i < getChildCount(); i++) {
                android.view.View cell = getChildAt(i);
                if (cell.getLeft() >= 0 && cell.getRight() <= getWidth()) whole++;
            }
            return whole;
        }
    }

    /** #732: six chosen showed five and a half, since TikTok's own cells are a sixth of an S22 wide too. */
    @Test public void theGapsTikTokLeavesBetweenActionsCountTowardTheRow() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        for (int direction : new int[]{android.view.View.LAYOUT_DIRECTION_LTR, android.view.View.LAYOUT_DIRECTION_RTL}) {
            SpacedRow row = new SpacedRow(context);
            row.setLayoutDirection(direction);
            for (int i = 0; i < 9; i++) row.addView(new android.view.View(context), 180, 135);
            row.lay();
            assertEquals("the row isn't the phone's", 5, row.whole());
            for (int count : new int[]{6, 4, 7}) {
                Settings.SHARE_VISIBLE_ACTIONS.save(count);
                ShareSheetTools.actionBar(new Post("click_share_button"), row);
                ShareSheetTools.sizeActions(row);
                row.lay();
                assertEquals(count + " chosen, direction " + direction, count, row.whole());
                int width = row.getChildAt(0).getWidth();
                ShareSheetTools.sizeActions(row);
                row.lay();
                assertEquals("a second pass moved it", width, row.getChildAt(0).getWidth());
            }
            // An action that comes in while the row is scrolled gets the same width as the rest.
            int width = row.getChildAt(0).getWidth();
            row.scrolled = 60;
            row.lay();
            row.addView(new android.view.View(context), 180, 135);
            ShareSheetTools.sizeActions(row);
            assertEquals("scrolled, direction " + direction, width, row.getChildAt(9).getLayoutParams().width);
            assertEquals("scrolled, direction " + direction, width, row.getChildAt(0).getLayoutParams().width);
            Settings.SHARE_VISIBLE_ACTIONS.save(0);
            ShareSheetTools.actionBar(new Post("click_share_button"), row);
            ShareSheetTools.sizeActions(row);
            assertEquals("TikTok's own width didn't come back", 180, row.getChildAt(0).getLayoutParams().width);
        }
    }

    /** #732 again, at the phone's own density: the narrowest an action gets left no room for the sixth. */
    @Test @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    public void sixActionsFitAPhoneThreeHundredAndSixtyWide() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        assertEquals(3f, context.getResources().getDisplayMetrics().density, 0f);
        SpacedRow row = new SpacedRow(context);
        for (int i = 0; i < 9; i++) row.addView(new android.view.View(context), 180, 135);
        row.lay();
        Settings.SHARE_VISIBLE_ACTIONS.save(6);
        ShareSheetTools.actionBar(new Post("click_share_button"), row);
        ShareSheetTools.sizeActions(row);
        row.lay();
        assertEquals(6, row.whole());
        assertTrue("no room for the circle", row.getChildAt(0).getWidth() >= 48 * 3);
        Settings.SHARE_VISIBLE_ACTIONS.save(9);
        ShareSheetTools.actionBar(new Post("click_share_button"), row);
        ShareSheetTools.sizeActions(row);
        assertEquals("more than fit scroll", ShareSheetTools.NARROWEST_ACTION_DP * 3, row.getChildAt(0).getLayoutParams().width);
    }

    @Test public void onlyTheRequestedMenuIsSizedAndEveryActionStaysInIt() {
        Post share = new Post("click_share_button");
        Post press = new Post("long_press");
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        List<?> values = List.of(new Item("report"), new Item("save"), new Item("copy"));
        assertEquals(0, ShareSheetHeight.start(share, context));
        assertEquals(0, ShareSheetHeight.start(press, context));
        Settings.SHARE_VISIBLE_ACTIONS.save(2);
        Settings.LONG_PRESS_VISIBLE_ACTIONS.save(3);
        assertEquals(2, ShareModelFilter.visibleActions(share));
        assertEquals(3, ShareModelFilter.visibleActions(press));
        assertSame(values, ShareModelFilter.menuActions(share, values));
        int tallest = ShareSheetHeight.tallest(context);
        int part = ShareSheetHeight.start(press, context);
        assertTrue(part + " of " + tallest, part > 0 && part < tallest);
        assertEquals("Share's actions run sideways", 0, ShareSheetHeight.start(share, context));
        Settings.SHARE_FULL_HEIGHT.save(true);
        assertEquals(tallest, ShareSheetHeight.start(share, context));
        assertEquals(part, ShareSheetHeight.start(press, context));
        Settings.LONG_PRESS_FULL_HEIGHT.save(true);
        assertEquals(tallest, ShareSheetHeight.start(press, context));
        assertEquals(0, ShareModelFilter.visibleActions(press));
        share.itemType = "live";
        assertEquals(0, ShareSheetHeight.start(share, context));
        assertEquals(0, ShareModelFilter.visibleActions(share));
    }

    // Every case here writes a Setting. Run this class first in a sandbox and all three
    // failed, because Setting's static initialiser needs a context and only @After set one.
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    @After public void reset() {
        Settings.SHARE_ACTION_LAYOUT.resetToDefault();
        Settings.LONG_PRESS_ACTION_LAYOUT.resetToDefault();
        Settings.SHARE_FULL_HEIGHT.resetToDefault();
        Settings.LONG_PRESS_FULL_HEIGHT.resetToDefault();
        Settings.SHARE_VISIBLE_ACTIONS.resetToDefault();
        Settings.LONG_PRESS_VISIBLE_ACTIONS.resetToDefault();
        Settings.SHARE_HIDDEN_ITEMS.save("");
        Settings.HIDE_SHARE_CHANNELS.save(false);
        Settings.KEEP_SHARE_REPOST.save(false);
        Settings.KEEP_SHARE_COPY_LINK.save(false);
        Settings.HIDE_SHARE_ACTIONS.save(false);
        Settings.HIDE_SHARE_NOT_INTERESTED.save(false);
        Settings.HIDE_SHARE_CONTACTS.save(false);
        Settings.SHARE_ACTION_CATALOG.save("");
        Settings.SHARE_HIDDEN_ITEMS_PROFILE.save(Settings.SHARE_HIDDEN_ITEMS_FOLLOW_VIDEO);
        Settings.SHARE_HIDDEN_ITEMS_LIVE.save(Settings.SHARE_HIDDEN_ITEMS_FOLLOW_VIDEO);
        ShareModelFilter.surface(new Package("aweme"));
        HookStatus.clear();
    }
    @Test public void filtersBeforeRenderingWithoutChangingTheBuilderOrUnknownItems() {
        Object copy = new Item("copy"), save = new Item("save"), unknown = new Object();
        List<?> input = Arrays.asList(copy, save, unknown);
        assertSame(input, ShareModelFilter.channels(input));
        Settings.SHARE_HIDDEN_ITEMS.save("Copy link, save video");
        assertEquals(List.of(unknown), ShareModelFilter.channels(input));
        assertEquals(3, input.size());
        Settings.SHARE_HIDDEN_ITEMS.save("");
        assertSame(input, ShareModelFilter.channels(input));
    }
    /** With logging on, an export says what each row was handed and what it kept (#120). */
    @Test public void eachRowSaysWhatItWasHandedAndKept() {
        boolean debug = BaseSettings.DEBUG.get();
        try {
            BaseSettings.DEBUG.save(true);
            Settings.SHARE_HIDDEN_ITEMS.save("report");
            ShadowLog.clear();
            List<?> input = Arrays.asList(new Item("report"), new Item("captions"), new Object());
            assertEquals(2, ShareModelFilter.actions(input).size());
            List<?> untouched = input.subList(1, 3);
            assertSame(untouched, ShareModelFilter.channels(untouched));

            List<String> lines = new ArrayList<>();
            for (ShadowLog.LogItem item : ShadowLog.getLogs()) {
                if (item.msg.contains("Share sheet model")) lines.add(item.msg);
            }
            String all = String.join("\n", lines);
            assertTrue(all, all.contains("Share sheet model VIDEO actions: 3 in [report, captions, ?], 2 kept in a new list"));
            assertTrue(all, all.contains("Share sheet model VIDEO channels: 2 in [captions, ?], 2 kept"));
            assertFalse("an untouched row says so: " + all, all.contains("channels: 2 in [captions, ?], 2 kept in a new list"));
        } finally {
            BaseSettings.DEBUG.save(debug);
        }
    }

    @Test public void rowsCanBeHiddenIndependently() {
        List<?> input = List.of(new Item("save"));
        Settings.HIDE_SHARE_ACTIONS.save(true);
        assertTrue(ShareModelFilter.actions(input).isEmpty());
        assertSame(input, ShareModelFilter.channels(input));
        assertTrue(ShareModelFilter.contacts(true));
        Settings.HIDE_SHARE_CONTACTS.save(true);
        assertFalse(ShareModelFilter.contacts(true));
        assertFalse(ShareModelFilter.contacts(false));
    }

    /** Keep Repost leaves only TikTok's Repost in a hidden Share via row, on a video, a LIVE or a comment (#622). */
    @Test public void keepRepostLeavesOnlyRepostInTheHiddenRow() {
        Object repost = new Item("repost"), liveRepost = new Item("live_repost"), commentRepost = new Item("comment_repost");
        Object whatsapp = new Item("whatsapp"), copy = new Item("copy"), unknown = new Object();
        List<?> input = Arrays.asList(whatsapp, repost, copy, liveRepost, unknown, commentRepost);

        Settings.KEEP_SHARE_REPOST.save(true);
        assertSame("Keep Repost alone changes nothing", input, ShareModelFilter.channels(input));

        Settings.HIDE_SHARE_CHANNELS.save(true);
        assertEquals(List.of(repost, liveRepost, commentRepost), ShareModelFilter.channels(input));
        assertEquals(6, input.size());

        Settings.SHARE_HIDDEN_ITEMS.save("repost");
        assertEquals("a Repost hidden by name still goes", List.of(liveRepost, commentRepost), ShareModelFilter.channels(input));

        Settings.SHARE_HIDDEN_ITEMS.save("");
        Settings.KEEP_SHARE_REPOST.save(false);
        assertTrue(ShareModelFilter.channels(input).isEmpty());
    }

    /** Keep Copy link leaves Copy link in a hidden Share via row, alone or beside a kept Repost (#815). */
    @Test public void keepCopyLinkLeavesCopyLinkInTheHiddenRow() {
        Object repost = new Item("repost"), copy = new Item("copy"), copyLink = new Item("copy_link");
        Object whatsapp = new Item("whatsapp"), sms = new Item("sms");
        List<?> input = Arrays.asList(whatsapp, repost, copy, sms, copyLink);

        Settings.KEEP_SHARE_COPY_LINK.save(true);
        assertSame("Keep Copy link alone changes nothing", input, ShareModelFilter.channels(input));

        Settings.HIDE_SHARE_CHANNELS.save(true);
        assertEquals(List.of(copy, copyLink), ShareModelFilter.channels(input));

        Settings.KEEP_SHARE_REPOST.save(true);
        assertEquals("both kept in the row's order", List.of(repost, copy, copyLink), ShareModelFilter.channels(input));

        Settings.KEEP_SHARE_COPY_LINK.save(false);
        assertEquals(List.of(repost), ShareModelFilter.channels(input));
    }

    /** Hide Not interested takes TikTok's dislike action out of the row and leaves the rest (#580). */
    @Test public void notInterestedLeavesTheActionsRowOnItsOwnSwitch() {
        Object save = new Item("save"), dislike = new Item("dislike"), report = new Item("report");
        Object unknown = new Object();
        List<?> input = Arrays.asList(save, dislike, report, unknown);
        assertSame("off by default, the row is TikTok's own", input, ShareModelFilter.actions(input));

        Settings.HIDE_SHARE_NOT_INTERESTED.save(true);
        assertEquals(Arrays.asList(save, report, unknown), ShareModelFilter.actions(input));
        assertEquals("TikTok's list is never changed", 4, input.size());
        List<?> others = Arrays.asList(save, report);
        assertSame("a row without it stays the same list", others, ShareModelFilter.actions(others));

        Settings.SHARE_HIDDEN_ITEMS.save("report");
        assertEquals(Arrays.asList(save, unknown), ShareModelFilter.actions(input));

        Settings.HIDE_SHARE_NOT_INTERESTED.save(false);
        assertEquals(Arrays.asList(save, dislike, unknown), ShareModelFilter.actions(input));
    }

    /** Stands in for TikTok's post share package: its aweme field, the video's author and the author's uid. */
    public static final class PostPackage {
        public final String itemType = "aweme";
        public final Object aweme;
        PostPackage(String uid) { aweme = new Video(uid); }
    }
    public static final class Video {
        private final Author author;
        Video(String uid) { author = new Author(uid); }
        public Author getAuthor() { return author; }
    }
    public static final class Author {
        private final String uid;
        Author(String uid) { this.uid = uid; }
        public String getUid() { return uid; }
    }

    /**
     * Hide Promote offers on your videos takes Promote, which reads Increase views on a video you
     * posted, out of your own video's share sheet and nobody else's (#695).
     */
    @Test public void promoteLeavesYourOwnVideosSheetWithHidePromoteOffers() {
        String signedIn = app.morphe.extension.tiktok.SignedInUser.idForTests;
        try {
            app.morphe.extension.tiktok.SignedInUser.idForTests = "7001";
            Object save = new Item("save"), promote = new Item("promote_for_others_fyp"), unknown = new Object();
            List<?> input = Arrays.asList(save, promote, unknown);

            ShareModelFilter.surface(new PostPackage("7001"));
            assertSame("off by default, your own sheet keeps it", input, ShareModelFilter.actions(input));
            Settings.HIDE_PROMOTE_OFFERS.save(true);
            assertEquals(Arrays.asList(save, unknown), ShareModelFilter.actions(input));
            assertEquals("TikTok's list is never changed", 3, input.size());

            ShareModelFilter.surface(new PostPackage("8002"));
            assertSame("someone else's video keeps Promote", input, ShareModelFilter.actions(input));
            ShareModelFilter.surface(new Package("user"));
            assertSame("a profile's sheet isn't a post of yours", input, ShareModelFilter.actions(input));
            app.morphe.extension.tiktok.SignedInUser.idForTests = "";
            ShareModelFilter.surface(new PostPackage("7001"));
            assertSame("signed out, nothing is yours", input, ShareModelFilter.actions(input));
        } finally {
            app.morphe.extension.tiktok.SignedInUser.idForTests = signedIn;
            Settings.HIDE_PROMOTE_OFFERS.save(false);
        }
    }

    /** A list that behaves the way TikTok's own model does not, to prove the boundary holds. */
    static final class HostileList extends java.util.AbstractList<Object> {
        @Override public Object get(int index) { throw new IllegalStateException("hostile"); }
        @Override public int size() { throw new IllegalStateException("hostile"); }
        @Override public boolean isEmpty() { throw new IllegalStateException("hostile"); }
        @Override public java.util.Iterator<Object> iterator() {
            throw new IllegalStateException("hostile");
        }
    }

    @Test public void aFilterThatThrowsHandsTikTokItsOwnRowsBackAndSaysSo() {
        // These three run inside the share model's constructor. Anything that escapes takes the
        // sheet with it, which upstream saw as a Share button that did nothing and then a crash.
        HookStatus.clear();
        Settings.SHARE_HIDDEN_ITEMS.save("copy");
        List<?> hostile = new HostileList();

        assertSame("a failed channels filter leaves TikTok's own row alone",
                hostile, ShareModelFilter.channels(hostile));
        assertSame("a failed actions filter leaves TikTok's own row alone",
                hostile, ShareModelFilter.actions(hostile));

        List<String> missing = HookStatus.missing(ShareModelFilter.FAMILY);
        assertEquals("the catalogue and both filters are each named once", 3, missing.size());
        assertTrue(missing.toString(), missing.get(0).contains("'channels'"));
        assertTrue(missing.toString(), missing.get(0).contains("IllegalStateException"));
        assertTrue(HookStatus.report().toString(),
                HookStatus.report().get(0).startsWith(ShareModelFilter.FAMILY + ": 0 found, 3 missing"));
    }

    @Test public void actionModelsAreRememberedWithReadableLabelsAndStableKeys() {
        List<?> input = Arrays.asList(
                new Item("copy", "Copy link"),
                new Item("save_video", "Save video")
        );
        assertSame(input, ShareModelFilter.actions(input));
        List<ShareActionCatalog.Entry> catalog = ShareActionCatalog.entries();
        assertEquals(2, catalog.size());
        assertEquals("copy", catalog.get(0).key);
        assertEquals("Copy link", catalog.get(0).label);
        assertEquals("save", catalog.get(1).key);
        assertEquals("Save video", catalog.get(1).label);
    }

    @Test public void profileAndLiveFollowTheVideoListUntilTheirOwnIsSaved() {
        Object copy = new Item("copy"), save = new Item("save");
        List<?> input = Arrays.asList(copy, save);
        Settings.SHARE_HIDDEN_ITEMS.save("copy");

        for (String itemType : new String[] {"aweme", "user", "live"}) {
            ShareModelFilter.surface(new Package(itemType));
            assertEquals(itemType + " follows the video list", List.of(save), ShareModelFilter.actions(input));
        }

        Settings.SHARE_HIDDEN_ITEMS_PROFILE.save("save");
        ShareModelFilter.surface(new Package("user"));
        assertEquals("the profile sheet uses its own list", List.of(copy), ShareModelFilter.actions(input));
        assertEquals("and so does its channels row", List.of(copy), ShareModelFilter.channels(input));
        ShareModelFilter.surface(new Package("live"));
        assertEquals("LIVE still follows the video list", List.of(save), ShareModelFilter.actions(input));
        ShareModelFilter.surface(new Package("aweme"));
        assertEquals("the video sheet is untouched", List.of(save), ShareModelFilter.actions(input));

        Settings.SHARE_HIDDEN_ITEMS_LIVE.save("");
        ShareModelFilter.surface(new Package("live"));
        assertSame("an empty saved LIVE list hides nothing, it does not fall back", input,
                ShareModelFilter.actions(input));
    }

    @Test public void anUnknownKindOrAnUnreadablePackageIsTreatedAsAVideo() {
        Settings.SHARE_HIDDEN_ITEMS.save("copy");
        Settings.SHARE_HIDDEN_ITEMS_PROFILE.save("");
        Settings.SHARE_HIDDEN_ITEMS_LIVE.save("");
        List<?> input = List.of(new Item("copy"));
        for (Object pkg : new Object[] {new Package("aweme_photo"), new Package(null), new Object(), null}) {
            ShareModelFilter.surface(new Package("user"));
            ShareModelFilter.surface(pkg);
            assertEquals(String.valueOf(pkg), ShareSurface.VIDEO, ShareModelFilter.current());
            assertTrue(ShareModelFilter.actions(input).isEmpty());
        }
        ShareModelFilter.surface(new Package(" USER "));
        assertEquals(ShareSurface.PROFILE, ShareModelFilter.current());
    }

    @Test public void theCatalogueRemembersWhichSheetsEachActionWasSeenOn() {
        Settings.SHARE_ACTION_CATALOG.save("copy\tCopy link");
        ShareModelFilter.surface(new Package("user"));
        ShareModelFilter.actions(Arrays.asList(new Item("copy", "Copy link"), new Item("qr_code", "QR code")));
        ShareModelFilter.surface(new Package("live"));
        ShareModelFilter.actions(List.of(new Item("report", "Report")));

        assertEquals("a line written before the split counts as seen on videos",
                List.of("copy"), keys(ShareActionCatalog.entries(ShareSurface.VIDEO)));
        assertEquals(List.of("copy", "qr code"), keys(ShareActionCatalog.entries(ShareSurface.PROFILE)));
        assertEquals(List.of("report"), keys(ShareActionCatalog.entries(ShareSurface.LIVE)));
        assertEquals(3, ShareActionCatalog.entries().size());
    }

    private static List<String> keys(List<ShareActionCatalog.Entry> entries) {
        List<String> keys = new java.util.ArrayList<>();
        for (ShareActionCatalog.Entry entry : entries) keys.add(entry.key);
        return keys;
    }
}
