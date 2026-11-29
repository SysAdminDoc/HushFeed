package app.morphe.extension.tiktok.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;

import com.bytedance.hybrid.spark.SparkContext;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/** Hide coin purchases (#565): which pages close, and only with the switch on. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
public class CoinPurchasePagesTest {
    private static final String GET_COINS =
            "https://inapp.tiktokv.com/falcon/webcast_mt/page/wallet_v2/recharge/index.html?flag=/wallet/recharge&enter_from=balance";
    private static final String BALANCE =
            "https://inapp.tiktokv.com/falcon/webcast_mt/page/wallet_v2/recharge/index.html?flag=/wallet/home";

    /** SparkActivity's shape as far as the extension reads it: a SparkContext field on the page. */
    public static final class SparkPage extends Activity {
        public SparkContext context = new SparkContext();
    }

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private ActivityController<SparkPage> owner;
    private boolean previous;

    @Before
    public void setUp() {
        previous = Settings.HIDE_COIN_PURCHASES.get();
        owner = Robolectric.buildActivity(SparkPage.class).setup();
    }

    @After
    public void tearDown() {
        Settings.HIDE_COIN_PURCHASES.save(previous);
        owner.destroy();
    }

    @Test
    public void theGetCoinsPageAndItsDeepLinkWrapAreCoinPurchasePages() {
        assertTrue(CoinPurchasePages.isCoinPurchasePage(GET_COINS));
        assertTrue(CoinPurchasePages.isCoinPurchasePage(
                "https://www.tiktok.com/falcon/webcast_mt/page/wallet_v2/recharge/index.html"));
        // GET_COINS percent-encoded inside TikTok's own deep link.
        assertTrue(CoinPurchasePages.isCoinPurchasePage("aweme://webview/?url="
                + "https%3A%2F%2Finapp.tiktokv.com%2Ffalcon%2Fwebcast_mt%2Fpage%2Fwallet_v2%2Frecharge%2Findex.html"
                + "%3Fflag%3D%2Fwallet%2Frecharge%26enter_from%3Dbalance&hide_nav_bar=1"));
        // Encoded twice over: the inner page's own flag was already encoded.
        assertTrue(CoinPurchasePages.isCoinPurchasePage("sslocal://webcast_webview?url="
                + "https%3A%2F%2Fwebcast.tiktokv.us%2Ffalcon%2Flive_web%2Frecharge%2F%3Fflag%3D%252Fwallet%252Frecharge"));
    }

    @Test
    public void balanceOtherPagesAndOtherSitesStayOpen() {
        assertFalse(CoinPurchasePages.isCoinPurchasePage(BALANCE));
        assertFalse(CoinPurchasePages.isCoinPurchasePage(
                "https://inapp.tiktokv.com/falcon/webcast_mt/page/wallet_v2/recharge/index.html?flag=/wallet/transactions"));
        assertFalse(CoinPurchasePages.isCoinPurchasePage("https://inapp.tiktokv.com/falcon/webcast_mt/page/gift_gallery/index.html"));
        assertFalse(CoinPurchasePages.isCoinPurchasePage("https://example.com/recharge/index.html"));
        assertFalse(CoinPurchasePages.isCoinPurchasePage("https://tiktokv.com.example.com/recharge/"));
        assertFalse(CoinPurchasePages.isCoinPurchasePage("https://inapp.tiktokv.com/recharged/index.html"));
        assertFalse(CoinPurchasePages.isCoinPurchasePage(null));
        assertFalse(CoinPurchasePages.isCoinPurchasePage(""));
    }

    @Test
    public void theLogNamesThePageAndItsRouteButNoTokens() {
        assertEquals("https://inapp.tiktokv.com/falcon/webcast_mt/page/wallet_v2/recharge/index.html flag=/wallet/home",
                CoinPurchasePages.pageForLog(BALANCE + "&token=secret123#top"));
        // A deep link logs the page it wraps, not its own query.
        assertEquals("https://inapp.tiktokv.com/falcon/webcast_mt/page/wallet_v2/recharge/index.html flag=/wallet/recharge",
                CoinPurchasePages.pageForLog("aweme://webview/?url="
                        + "https%3A%2F%2Finapp.tiktokv.com%2Ffalcon%2Fwebcast_mt%2Fpage%2Fwallet_v2%2Frecharge%2Findex.html"
                        + "%3Fflag%3D%2Fwallet%2Frecharge%26sec_token%3Dabc&access_key=xyz"));
        assertEquals("https://www.tiktok.com/falcon/live", CoinPurchasePages.pageForLog("https://www.tiktok.com/falcon/live?ticket=1"));
        assertEquals("(no web page)", CoinPurchasePages.pageForLog("aweme://webview/?access_key=xyz"));
        assertEquals("(none)", CoinPurchasePages.pageForLog(null));
    }

    @Test
    public void theGetCoinsPageClosesOnlyWithTheSwitchOn() {
        SparkPage page = owner.get();
        page.context.url = GET_COINS;

        Settings.HIDE_COIN_PURCHASES.save(false);
        assertFalse(CoinPurchasePages.closeSparkPage(page));
        assertFalse(page.isFinishing());

        Settings.HIDE_COIN_PURCHASES.save(true);
        assertTrue(CoinPurchasePages.closeSparkPage(page));
        assertTrue(page.isFinishing());
    }

    @Test
    public void balanceStaysOpenWithTheSwitchOn() {
        SparkPage page = owner.get();
        page.context.fullUrl = BALANCE;
        Settings.HIDE_COIN_PURCHASES.save(true);
        assertFalse(CoinPurchasePages.closeSparkPage(page));
        assertFalse(page.isFinishing());
    }
}
