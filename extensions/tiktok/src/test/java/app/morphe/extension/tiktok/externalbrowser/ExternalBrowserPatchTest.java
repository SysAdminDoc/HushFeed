package app.morphe.extension.tiktok.externalbrowser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ExternalBrowserPatchTest {
    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        HookStatus.clear();
        Settings.OPEN_EXTERNAL_LINKS.save(true);
    }

    @After public void tearDown() {
        Settings.OPEN_EXTERNAL_LINKS.save(false);
        HookStatus.clear();
    }

    @Test public void resolverAcceptsPlainHttpsTargetsAndKnownWrappers() {
        assertEquals("https://example.com/path",
                ExternalBrowserPatch.resolveTarget("example.com/path").toString());
        assertEquals("https://example.com/path",
                ExternalBrowserPatch.resolveTarget(
                        "aweme://webview?url=https%3A%2F%2Fexample.com%2Fpath").toString());
        assertEquals("https://example.com/path",
                ExternalBrowserPatch.resolveTarget(
                        "https://www.tiktok.com/link//?aid=1233&lang=en&scene=bio_url&jumper_version=1&target=https%3A%2F%2Fexample.com%2Fpath").toString());
    }

    @Test public void resolverRefusesNonWebSchemesMissingHostsAndWrapperLoops() {
        assertNull(ExternalBrowserPatch.resolveTarget("file:///sdcard/private.txt"));
        assertNull(ExternalBrowserPatch.resolveTarget("javascript:alert(1)"));
        assertNull(ExternalBrowserPatch.resolveTarget("https:///path"));
        assertNull(ExternalBrowserPatch.resolveTarget(
                "aweme://webview?url=aweme%3A%2F%2Fwebview%3Furl%3Daweme%253A%252F%252Fwebview"));
    }

    @Test public void ordinaryWebsitesKeepTheirTargetParameters() {
        for (String source : new String[]{
                "https://example.com/page?target=dashboard&mode=preview",
                "https://example.com/page?target=https%3A%2F%2Fother.example%2Faccount",
                "https://example.com/page?target=&mode=preview",
                "https://example.com/page?target=one&target=two"
        }) {
            assertEquals("A site's own query parameter changed its destination", source,
                    String.valueOf(ExternalBrowserPatch.resolveTarget(source)));
        }
    }

    @Test public void onlyTheLinkSafetyRouteUnwrapsTargetsOnTikTokHosts() {
        for (String source : new String[]{
                "https://www.tiktok.com/@creator?target=dashboard",
                "https://www.tiktoklinksafety.com/help?target=dashboard",
                "https://www.tiktok.com.attacker.example/link//?target=https%3A%2F%2Fexample.com",
                "https://www.tiktoklinksafety.us.attacker.example/link//?target=dashboard"
        }) {
            assertEquals(source, String.valueOf(ExternalBrowserPatch.resolveTarget(source)));
        }
    }

    @Test public void unicodeCaseEquivalentsAreNotWebSchemes() {
        assertNull(ExternalBrowserPatch.resolveTarget("http\u017f://example.com/path"));
        assertEquals("HTTPS://example.com/path", String.valueOf(
                ExternalBrowserPatch.resolveTarget("HTTPS://example.com/path")));
    }

    @Test public void unicodeLookalikeHostsKeepTheirOwnTargets() {
        for (String host : new String[]{"www.t\u0131ktok.com", "www.t%C4%B1ktok.com"}) {
            String source = "https://" + host + "/link//?target=dashboard";
            assertEquals("A different hostname was treated as a native TikTok wrapper", source,
                    String.valueOf(ExternalBrowserPatch.resolveTarget(source)));
        }
        assertEquals("https://example.com/path", String.valueOf(ExternalBrowserPatch.resolveTarget(
                "HTTPS://WWW.TIKTOK.COM/link//?target=https%3A%2F%2Fexample.com%2Fpath")));
    }

    @Test public void supportedNativeLinkSafetyWrappersStillOpenTheirDestination() {
        // Both supported APKs configure these bases. The SDK appends an encoded target and,
        // for its alternate page, /middle-page after the configured /link// base.
        for (String host : new String[]{"www.tiktok.com", "www.tiktoklinksafety.us",
                "www.tiktoklinksafety.eu", "www.tiktoklinksafety.com"}) {
            for (String path : new String[]{"/link//", "/link///middle-page"}) {
                String source = "https://" + host + path
                        + "?aid=1233&lang=en&scene=bio_url&jumper_version=1"
                        + "&target=https%3A%2F%2Fexample.com%2Fpath%3Ftarget%3Ddashboard";
                assertEquals("https://example.com/path?target=dashboard",
                        String.valueOf(ExternalBrowserPatch.resolveTarget(source)));
            }
        }
    }

    @Test public void publicHooksRejectDisallowedScreensBeforeOpeningAService() {
        assertFalse(ExternalBrowserPatch.openSparkThirdContext(null, new Object()));
        assertFalse(ExternalBrowserPatch.openStoryLink(new Object(), new Object()));
    }

    /** A news link as TikTok 48.3.3 reads it: its own page, with the address in url (#764). */
    @Test public void aNewsLinkGivesThePageItsAddressNames() {
        String page = "https://www.cnn.com/2026/12/19/middleeast/story?a=1&b=two%20words";
        String once = android.net.Uri.encode(page);
        String twice = android.net.Uri.encode(once);
        for (String link : new String[]{
                "aweme://news_anchor_iab?anchor_id=7&url=" + once,
                "aweme://news_anchor_iab?anchor_id=7&url=" + twice,
                "snssdk1233://webview/?url=" + once + "&hide_nav_bar=1"}) {
            assertEquals(link, page, ExternalBrowserPatch.newsPage(link));
            assertEquals(link, page, String.valueOf(
                    ExternalBrowserPatch.resolveTarget(ExternalBrowserPatch.newsPage(link))));
        }
        assertNull(ExternalBrowserPatch.newsPage("aweme://news_anchor_iab?anchor_id=7"));
        assertNull(ExternalBrowserPatch.newsPage("mailto:news@example.com"));
        assertNull(ExternalBrowserPatch.newsPage(null));
    }

    @Test public void newsArticleAndChatLinksGoToTheBrowserWhileTheSwitchIsOn() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        String news = "aweme://news_anchor_iab?url=https%3A%2F%2Fexample.com%2Fstory";
        Runnable[] taps = {
                () -> ExternalBrowserPatch.openNewsLink(context, news),
                () -> ExternalBrowserPatch.openArticleSticker(context, "https://example.com/story"),
                () -> ExternalBrowserPatch.openChatLink(context, "https://example.com/story", true),
                () -> ExternalBrowserPatch.openChatLink(context, "example.com/story", true),
        };
        for (int i = 0; i < taps.length; i++) {
            // The browser service only exists inside TikTok, so asking for it is the handoff.
            HookStatus.clear();
            taps[i].run();
            assertEquals("tap " + i, 2, HookStatus.missing("external browser").size());

            HookStatus.clear();
            Settings.OPEN_EXTERNAL_LINKS.save(false);
            taps[i].run();
            assertEquals("tap " + i + " with the switch off", 0,
                    HookStatus.missing("external browser").size());
            Settings.OPEN_EXTERNAL_LINKS.save(true);
        }
    }

    @Test public void chatLinksToTikTokStayInTheApp() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        for (String link : new String[]{
                "https://www.tiktok.com/@creator/video/7673789440308858126",
                "http://www.tiktok.com/@creator",
                "https://vt.tiktok.com/ZSabc/",
                "vm.tiktok.com/ZSabc/",
                "https://inapp.tiktokv.com/page",
                "aweme://webview?url=https%3A%2F%2Fwww.tiktok.com%2Fevent",
                "aweme://aweme/detail/7673789440308858126"}) {
            assertFalse(link, ExternalBrowserPatch.openChatLink(context, link, true));
            assertEquals(link, 0, HookStatus.missing("external browser").size());
        }
        // One of TikTok's own cards: the same opener, without the web address flag.
        assertFalse(ExternalBrowserPatch.openChatLink(context, "https://example.com/story", false));
        assertEquals(0, HookStatus.missing("external browser").size());
        // A site that only looks like TikTok is a website.
        ExternalBrowserPatch.openChatLink(context, "https://tiktok.com.example/story", true);
        assertEquals(2, HookStatus.missing("external browser").size());
    }

    @Test public void aRenamedBrowserServiceIsVisibleInHookStatus() {
        AllowedSparkContext spark = new AllowedSparkContext();
        assertFalse(ExternalBrowserPatch.openSparkThirdContext(
                RuntimeEnvironment.getApplication(), spark));

        List<String> missing = HookStatus.missing("external browser");
        assertEquals(missing.toString(), 2, missing.size());
        assertTrue(missing.get(0), missing.get(0).contains("IMainService"));
        assertTrue(missing.get(1), missing.get(1).contains("ServiceManager"));
    }

    public static final class AllowedSparkContext {
        public final String url = "https://example.com/path";
        public final Map<String, String> defaultParams =
                Map.of("sec_link_scene", "bio_url");
    }
}
