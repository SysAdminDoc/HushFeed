package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.*;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.banner.BannerCommonKey;
import com.ss.android.ugc.aweme.feed.model.banner.BannerCommonStruct;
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

/** Hide Promote offers on your videos (#695): the banner under your video and the service's three checks. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 35})
public class PromoteOffersTest {
    private static final String PROMOTE = "bottom_banner_promote_video_entrance";

    static class Video extends Aweme {
        List banners;
        int replacements;
        @Override public List getBanners() { return banners; }
        @Override public void setBanners(List value) { banners = value; replacements++; }
    }

    @Before public void setup() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.HIDE_PROMOTE_OFFERS.save(false);
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(false);
        Settings.HIDE_TAKO_AI.save(false);
        Settings.HIDE_AI_LABEL.save(false);
        HookStatus.clear();
    }

    @After public void cleanup() {
        Settings.HIDE_PROMOTE_OFFERS.resetToDefault();
        Settings.HIDE_BOTTOM_SEARCH_BAR.resetToDefault();
        Settings.HIDE_TAKO_AI.resetToDefault();
        Settings.HIDE_AI_LABEL.resetToDefault();
        HookStatus.clear();
    }

    private static BannerCommonStruct banner(String key) {
        BannerCommonStruct value = new BannerCommonStruct();
        value.bannerKey = new BannerCommonKey();
        value.bannerKey.componentKey = key;
        return value;
    }

    @Test public void thePromoteBannerStaysUntilTheSwitchIsOn() {
        List<?> original = Collections.singletonList(banner(PROMOTE));
        Video video = new Video();
        video.banners = original;
        assertSame(original, TakoAiFilter.filterBanners(video, original));
        assertEquals(0, video.replacements);
    }

    @Test public void onTheSwitchTakesOutOnlyThePromoteBannerAndKeepsTheOrder() {
        Settings.HIDE_PROMOTE_OFFERS.save(true);
        Object search = banner("bottom_banner_search_rs"), drama = banner("bottom_banner_series_mini_drama");
        List<?> original = Collections.unmodifiableList(Arrays.asList(search, banner(PROMOTE), drama));
        Video video = new Video();
        video.banners = original;
        List<?> kept = TakoAiFilter.filterBanners(video, original);
        assertEquals(Arrays.asList(search, drama), kept);
        assertSame(kept, video.banners);
        assertEquals(3, original.size());
        assertSame(kept, TakoAiFilter.filterBanners(video, kept));
        assertEquals(1, video.replacements);
    }

    @Test public void similarKeysAndOddEntriesStay() {
        Settings.HIDE_PROMOTE_OFFERS.save(true);
        List<?> original = Arrays.asList(null, new Object(), new BannerCommonStruct(), banner(null),
                banner("bottom_banner_promote"), banner(PROMOTE.toUpperCase(java.util.Locale.ROOT)),
                banner(PROMOTE + "_extra"));
        Video video = new Video();
        assertSame(original, TakoAiFilter.filterBanners(video, original));
        assertEquals(0, video.replacements);
    }

    @Test public void theOtherBannerSwitchesLeaveThePromoteBanner() {
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(true);
        Settings.HIDE_TAKO_AI.save(true);
        Object promote = banner(PROMOTE);
        List<?> kept = TakoAiFilter.filterBanners(new Video(),
                Arrays.asList(banner("bottom_banner_tako"), promote, banner("bottom_banner_search_rs")));
        assertEquals(Collections.singletonList(promote), kept);
    }

    /**
     * #777: Hide the AI label takes TikTok's two AI banners and no other. The one that tells a
     * creator TikTok suspects their own video stays, since it's about their account, not a label.
     */
    @Test public void theAiLabelSwitchTakesOutBothAiBannersAndNothingElse() {
        Object under = banner("bottom_banner_aigc_underlabel"), over = banner("bottom_banner_aigc_overlabel");
        Object suspected = banner("bottom_banner_aigc_suspected"), search = banner("bottom_banner_search_rs");
        List<?> original = Collections.unmodifiableList(Arrays.asList(under, search, banner(PROMOTE), over, suspected));
        Video video = new Video();
        video.banners = original;
        assertSame(original, TakoAiFilter.filterBanners(video, original));
        Settings.HIDE_AI_LABEL.save(true);
        List<?> kept = TakoAiFilter.filterBanners(video, original);
        assertEquals(Arrays.asList(search, original.get(2), suspected), kept);
        assertSame(kept, video.banners);
        assertTrue(String.join(" ", HookStatus.report()).contains("AI label"));
    }

    @Test public void theServiceChecksFollowTheSwitch() {
        assertFalse(PromoteOffers.hideBanner());
        assertFalse(PromoteOffers.hideButton());
        assertFalse(PromoteOffers.hidePostPush());
        Settings.HIDE_PROMOTE_OFFERS.save(true);
        assertTrue(PromoteOffers.hideBanner());
        assertTrue(PromoteOffers.hideButton());
        assertTrue(PromoteOffers.hidePostPush());
    }
}
