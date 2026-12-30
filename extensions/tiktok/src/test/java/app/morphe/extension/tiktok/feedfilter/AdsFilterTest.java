/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.*;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.FeedFilterCounters;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeRawAd;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Structured ad evidence that TikTok keeps outside its existing Boolean and raw-ad fields. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AdsFilterTest {
    private final AdsFilter filter = new AdsFilter();
    private final AdsFilter.CreatorCommissionFilter commission = new AdsFilter.CreatorCommissionFilter();

    public static class Video extends Aweme {
        String anchorsExtras;
        boolean ad;
        boolean softAd;
        boolean promotionalMusic;
        AwemeRawAd rawAd;
        Object commerceVideoAuthInfo;
        Object contentModel;
        String aid;
        /** Read by their field names, like TikTok's answer sets them: 1 means liked, or saved. */
        public int userDigg;
        public int collectStatus;

        @Override public boolean isAd() { return ad; }
        @Override public boolean isSoftAd() { return softAd; }
        @Override public AwemeRawAd getAwemeRawAd() { return rawAd; }
        @Override public boolean isWithPromotionalMusic() { return promotionalMusic; }
        @Override public String getAid() { return aid; }
        public String getAnchorsExtras() { return anchorsExtras; }
        public Object getCommerceVideoAuthInfo() { return commerceVideoAuthInfo; }
        public Object getContentModel() { return contentModel; }
    }

    public static class Content {
        public Object standardBusinessModel;
        Content(Object business) { standardBusinessModel = business; }
    }

    public static class Business {
        private final Object alliance;
        Business(Object alliance) { this.alliance = alliance; }
        public Object getLocalAllianceInfo() { return alliance; }
    }

    /** Matches LocalAllianceInfo.showBottomLabel in every retained TikTok fixture. */
    public static class Alliance {
        final Integer type;
        final String label;
        Alliance(Integer type, String label) { this.type = type; this.label = label; }
        public boolean showBottomLabel() {
            return Integer.valueOf(1).equals(type) && label != null && !label.isEmpty();
        }
    }

    /** AwemeCommerceStruct's two pseudo-ad members, named as on every retained fixture. */
    public static class Commerce {
        boolean pseudoAd;
        Object pseudoAdData;
        public boolean isPseudoAd() { return pseudoAd; }
        public Object getPseudoAdData() { return pseudoAdData; }
    }

    /** Simulates a future host model where the required serialized anchor getter moved. */
    public static class VideoWithoutAnchors extends Aweme {
        @Override public boolean isAd() { return false; }
        @Override public boolean isSoftAd() { return false; }
        @Override public AwemeRawAd getAwemeRawAd() { return null; }
        @Override public boolean isWithPromotionalMusic() { return false; }
        public Object getContentModel() { return null; }
    }

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        HookStatus.clear();
        FeedFilterCounters.clear();
    }

    @After public void tearDown() {
        HookStatus.clear();
        FeedFilterCounters.clear();
    }

    @Test public void displayTextCommissionDisclosureIsAnAd() {
        Video video = video("{\"panel_top_disclosure_label\":"
                + "{\"display_text\":\"Creator earns commission\"}}");

        assertTrue(commission.getFiltered(video));
        assertTrue(HookStatus.missing("feed ad disclosures").isEmpty());
    }

    @Test public void truncatableCommissionDisclosureIsAnAdInAnyLanguage() {
        Video video = video("{\"panel_top_disclosure_label\":"
                + "{\"display_text\":\"  \","
                + "\"truncatable_text\":\"El creador recibe una comisión\"}}");

        assertTrue(commission.getFiltered(video));
    }

    @Test public void ordinaryAnchorMetadataIsKept() {
        assertFalse(commission.getFiltered(video("{\"product_cnt\":1,\"anchor_type\":4}")));
    }

    @Test public void locationAffiliateCommissionIsFilteredBeforeAnyLabelRenders() {
        Video video = video(null);
        video.contentModel = new Content(new Business(new Alliance(1, "Creator earns commission")));

        assertTrue(commission.getFiltered(video));
        assertTrue(HookStatus.missing("feed ad disclosures").isEmpty());
    }

    @Test public void locationAffiliateDisclosureDoesNotDependOnEnglishText() {
        Video video = video(null);
        video.contentModel = new Content(new Business(new Alliance(1, "يحصل المنشئ على عمولة")));

        assertTrue(commission.getFiltered(video));
    }

    @Test public void ordinaryLocationsAndIncompleteAllianceMetadataAreKept() {
        Video video = video(null);
        for (Object alliance : new Object[] {null, new Alliance(null, "label"),
                new Alliance(0, "label"), new Alliance(2, "label"),
                new Alliance(1, null), new Alliance(1, "")}) {
            video.contentModel = new Content(new Business(alliance));
            assertFalse(commission.getFiltered(video));
        }
        video.contentModel = new Content(null);
        assertFalse(commission.getFiltered(video));
    }

    @Test public void locationDisclosureHydrationInvalidatesTheFeedSignature() {
        Video video = video(null);
        int before = AdsFilter.evidenceFingerprint(video);
        video.contentModel = new Content(new Business(new Alliance(1, "Creator earns commission")));

        assertNotEquals(before, AdsFilter.evidenceFingerprint(video));
    }

    @Test public void theFingerprintReadsCommissionEvidenceOnlyWhileItsRuleIsOn() {
        try {
            Settings.HIDE_CREATOR_COMMISSION.save(false);
            Video video = video(null);
            int before = AdsFilter.evidenceFingerprint(video);
            video.contentModel = new Content(new Business(new Alliance(1, "Creator earns commission")));
            video.anchorsExtras = "{\"panel_top_disclosure_label\":{\"display_text\":\"Commission\"}}";
            assertEquals("evidence of a rule that's off", before, AdsFilter.evidenceFingerprint(video));
            AdsFilter.evidenceFingerprint(new VideoWithoutAnchors());
            assertTrue("not read, so nothing is reported missing", HookStatus.missing("feed ad disclosures").isEmpty());

            Settings.HIDE_CREATOR_COMMISSION.save(true);
            assertNotEquals(before, AdsFilter.evidenceFingerprint(video));
        } finally {
            Settings.HIDE_CREATOR_COMMISSION.resetToDefault();
        }
    }

    @Test public void aBrokenLocationContractFailsOpen() {
        Video video = video(null);
        video.contentModel = new Content(new Business(new Object() {
            public boolean showBottomLabel() { throw new IllegalStateException("host failure"); }
        }));

        assertFalse(commission.getFiltered(video));
    }

    @Test public void aBlankDisclosureIsNotAdEvidence() {
        assertFalse(commission.getFiltered(video("{\"panel_top_disclosure_label\":"
                + "{\"display_text\":\" \",\"truncatable_text\":\"\"}}")));
        assertFalse(commission.getFiltered(video("{\"panel_top_disclosure_label\":{}}")));
    }

    @Test public void malformedOrWrongTypeDisclosureIsKept() {
        assertFalse(commission.getFiltered(video("{not-json")));
        assertFalse(commission.getFiltered(video("{\"panel_top_disclosure_label\":true}")));
        assertFalse(commission.getFiltered(video("{\"panel_top_disclosure_label\":"
                + "{\"display_text\":42}}")));
    }

    @Test public void existingAdSignalsStillFilterWithoutAnchorMetadata() {
        Video ad = video(null);
        ad.ad = true;
        Video softAd = video(null);
        softAd.softAd = true;
        Video rawAd = video(null);
        rawAd.rawAd = new AwemeRawAd();

        assertTrue(filter.getFiltered(ad));
        assertTrue(filter.getFiltered(softAd));
        assertTrue(filter.getFiltered(rawAd));
    }

    @Test public void removeFeedAdsLeavesTheCategoriesWithTheirOwnSwitches() {
        Video promotional = video(null);
        promotional.promotionalMusic = true;
        Video branded = video(null);
        branded.commerceVideoAuthInfo = new Object() {
            public long getBrandedContentType() { return 1L; }
        };
        Video commissioned = video("{\"panel_top_disclosure_label\":"
                + "{\"display_text\":\"Creator earns commission\"}}");

        assertFalse(filter.getFiltered(promotional));
        assertFalse(filter.getFiltered(branded));
        assertFalse(filter.getFiltered(commissioned));
        assertFalse(commission.getFiltered(branded));
    }

    @Test public void aCreatorPostTikTokRunsAsAnAdIsAnAdAndIsCounted() {
        Video pseudo = video(null);
        Commerce both = new Commerce();
        both.pseudoAd = true;
        both.pseudoAdData = new AwemeRawAd();
        pseudo.commerceVideoAuthInfo = both;

        assertTrue(filter.getFiltered(pseudo));
        assertTrue(FeedFilterCounters.report().toString(),
                FeedFilterCounters.report().contains("AdSignals: 0 lists, 0 items, 0 removed. Kinds: pseudo ad 1"));
    }

    /** TikTok's isPseudoAd returns false unless the flag and the ad data are both there. */
    @Test public void theFlagOrTheAdDataAloneIsNotAPseudoAd() {
        Video ordinary = video(null);
        ordinary.commerceVideoAuthInfo = new Commerce();
        Video flagged = video(null);
        Commerce flag = new Commerce();
        flag.pseudoAd = true;
        flagged.commerceVideoAuthInfo = flag;
        Video carrying = video(null);
        Commerce data = new Commerce();
        data.pseudoAdData = new AwemeRawAd();
        carrying.commerceVideoAuthInfo = data;

        assertFalse(filter.getFiltered(ordinary));
        assertFalse(filter.getFiltered(flagged));
        assertFalse(filter.getFiltered(carrying));
        assertTrue(FeedFilterCounters.report().isEmpty());
    }

    /** TikTok Lite's Aweme: the anchor getter is there, ContentModel isn't (47.8.2, #48). */
    public static class LiteVideo extends Aweme {
        @Override public boolean isAd() { return false; }
        @Override public boolean isSoftAd() { return false; }
        @Override public AwemeRawAd getAwemeRawAd() { return null; }
        @Override public boolean isWithPromotionalMusic() { return false; }
        public String getAnchorsExtras() { return null; }
    }

    @Test public void liteReportsNoMissingDisclosureMembersWhileTikTokStillWould() {
        try {
            FeedItemsFilter.tiktokFeedItemListPresent = false;
            assertFalse(commission.getFiltered(new LiteVideo()));
            AdsFilter.evidenceFingerprint(new LiteVideo());
            assertEquals(Collections.emptyList(), HookStatus.missing("feed ad disclosures"));

            FeedItemsFilter.tiktokFeedItemListPresent = true;
            assertFalse(commission.getFiltered(new LiteVideo()));
            assertEquals(Collections.singletonList("method " + LiteVideo.class.getName() + "#getContentModel"),
                    HookStatus.missing("feed ad disclosures"));
        } finally {
            FeedItemsFilter.tiktokFeedItemListPresent = true;
        }
    }

    /**
     * Lite's place for another network's ad, as its For You response sends it (47.8.2): is3rdAd,
     * both as Lite's getter and its field, and none of the other ad signals until Lite's ad SDK
     * fills it in after the read (#668).
     */
    public static class LiteAdSlot extends LiteVideo {
        boolean is3rdAd = true;
        public boolean is3rdAd() { return is3rdAd; }
    }

    @Test public void aPlaceLiteKeepsForAnotherNetworksAdIsAnAdBeforeItIsFilled() {
        LiteAdSlot slot = new LiteAdSlot();
        try {
            FeedItemsFilter.tiktokFeedItemListPresent = false;
            assertTrue(filter.getFiltered(slot));
            assertTrue(FeedFilterCounters.report().toString(),
                    FeedFilterCounters.report().contains("AdSignals: 0 lists, 0 items, 0 removed. Kinds: third-party ad slot 1"));

            slot.is3rdAd = false;
            assertFalse(filter.getFiltered(slot));
            assertFalse(filter.getFiltered(new LiteVideo()));
        } finally {
            FeedItemsFilter.tiktokFeedItemListPresent = true;
        }
    }

    /**
     * The duplicate-list check compares this fingerprint, so evidence getFiltered reads that can
     * arrive on an Aweme already delivered has to change it, and reading it must count nothing.
     */
    @Test public void theListFingerprintSeesLateAdEvidenceWithoutCountingIt() {
        try {
            FeedItemsFilter.tiktokFeedItemListPresent = false;
            Video video = video(null);
            video.commerceVideoAuthInfo = new Commerce();
            int ordinary = AdsFilter.evidenceFingerprint(video);
            Commerce filled = new Commerce();
            filled.pseudoAd = true;
            filled.pseudoAdData = new AwemeRawAd();
            video.commerceVideoAuthInfo = filled;
            assertNotEquals("a pseudo ad filled in later", ordinary, AdsFilter.evidenceFingerprint(video));

            LiteAdSlot slot = new LiteAdSlot();
            slot.is3rdAd = false;
            int plain = AdsFilter.evidenceFingerprint(slot);
            slot.is3rdAd = true;
            assertNotEquals("a third-party ad slot", plain, AdsFilter.evidenceFingerprint(slot));
            assertTrue("the fingerprint counted an ad signal", FeedFilterCounters.report().isEmpty());
        } finally {
            FeedItemsFilter.tiktokFeedItemListPresent = true;
        }
    }

    @Test public void missingAnchorGetterFailsOpenAndNamesTheContract() {
        VideoWithoutAnchors video = new VideoWithoutAnchors();

        assertFalse(commission.getFiltered(video));
        assertEquals(java.util.Collections.singletonList(
                        "method " + VideoWithoutAnchors.class.getName() + "#getAnchorsExtras"),
                HookStatus.missing("feed ad disclosures"));
    }

    /** The grid routes leave what the reader liked or saved; the feed's routes never ask (#269). */
    @Test public void anAdTheReaderLikedOrSavedStaysOnGridsOnly() {
        assertEquals(Arrays.asList("liked", "saved"),
                aids(FeedItemsFilter.filterProfileAds(likedSavedAndPlainAds())));
        assertEquals(Arrays.asList("liked", "saved"),
                aids(FeedItemsFilter.filterProfileDetailAds(likedSavedAndPlainAds())));
        assertEquals(Collections.emptyList(),
                aids(FeedItemsFilter.filterLateInsertedAds("test", likedSavedAndPlainAds())));
        assertEquals(Collections.emptyList(),
                aids(FeedItemsFilter.filterDramaFeed(likedSavedAndPlainAds())));
    }

    private static List<Object> likedSavedAndPlainAds() {
        Video liked = ad("liked");
        liked.userDigg = 1;
        Video saved = ad("saved");
        saved.collectStatus = 1;
        return new ArrayList<>(Arrays.asList(liked, saved, ad("plain")));
    }

    private static Video ad(String aid) {
        Video video = video(null);
        video.ad = true;
        video.aid = aid;
        return video;
    }

    private static List<String> aids(List<?> items) {
        List<String> aids = new ArrayList<>();
        for (Object item : items) aids.add(((Aweme) item).getAid());
        return aids;
    }

    private static Video video(String anchorsExtras) {
        Video video = new Video();
        video.anchorsExtras = anchorsExtras;
        return video;
    }
}
