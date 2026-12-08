/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.tiktok.SettingsContextRule;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * #642: a For You video selling a TikTok Shop product, its product card drawn from the
 * e-commerce anchor TikTok sends with it, stayed in the feed with Hide TikTok Shop on. The fake
 * carries the field by the name 48.1.3's Aweme gives it (ShopAnchorFieldsTest holds the APK to it).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ShopFilterTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** TikTok's view object for a product card, the shape of what 48.1.3 parses from it. */
    private static final String PRODUCT_CARD =
            "{\"view_object\":{\"product_id\":\"1729384756\",\"sold_count\":\"10.2K sold\"}}";

    @Test public void aVideoWithAShopProductCardIsHidden() {
        ShopFilter shop = new ShopFilter();
        assertTrue("a video selling a product stayed in the feed",
                shop.getFiltered(new AnchorAweme(PRODUCT_CARD)));
    }

    @Test public void aVideoWithNoProductCardStays() {
        ShopFilter shop = new ShopFilter();
        assertFalse("no anchor", shop.getFiltered(new AnchorAweme(null)));
        assertFalse("TikTok draws no card for an empty anchor", shop.getFiltered(new AnchorAweme("")));
        assertFalse("a build without the field", shop.getFiltered(new PlainAweme()));
    }

    /** A feed video the way 48.1.3's Aweme holds its e-commerce anchor. */
    public static class AnchorAweme extends PlainAweme {
        public String ecomAnchorViewObject;

        AnchorAweme(String anchor) {
            ecomAnchorViewObject = anchor;
        }
    }

    /** A plain feed video: no LIVE, no share-link placeholder. */
    public static class PlainAweme extends Aweme {
        @Override public long getLiveId() { return 0; }
        @Override public boolean isLiveReplay() { return false; }
        @Override public String getLiveType() { return null; }
        @Override public String getShareUrl() { return "https://www.tiktok.com/@someone/video/1"; }
    }
}
