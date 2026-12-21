/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.follow;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.follow.FollowDiagnosticsTest.UrlRequest;
import app.morphe.extension.tiktok.follow.FollowResponseShapeTest.RawResponse;
import app.morphe.extension.tiktok.follow.FollowResponseShapeTest.SsResponse;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VideoLikeReadbackTest {
    private static final String ACCOUNT = "9234567890";
    private static final String VIDEO = "7300000000000000001";
    private static final String WRITE = "/aweme/v1/commit/item/digg/";
    private static final String LIKE = WRITE + "?aweme_id=" + VIDEO + "&type=1";
    private static final String DETAIL_PATH = "/aweme/v1/aweme/detail/";
    private static final String DETAIL = DETAIL_PATH + "?aweme_id=" + VIDEO;
    private static final String LIST = "/aweme/v1/aweme/favorite/";
    private static final String OK = "{\"status_code\":0}";
    private static final String WAITING = "no matching later reply";
    private boolean debug;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        debug = BaseSettings.DEBUG.get();
        BaseSettings.DEBUG.save(false);
        SignedInUser.idForTests = ACCOUNT;
        FollowDiagnostics.resetForTests();
    }

    @After public void tearDown() {
        SignedInUser.idForTests = null;
        BaseSettings.DEBUG.save(debug);
        FollowDiagnostics.resetForTests();
    }

    private static Object start(String path) {
        UrlRequest request = new UrlRequest("https://example.invalid" + path);
        FollowDiagnostics.logNetworkRequest(request);
        return request;
    }

    private static void answer(Object request, int http, Object body) {
        FollowDiagnostics.logParsedResponse(request, SsResponse.LIZJ(body, new RawResponse(http)));
    }

    private static String detail(int liked) {
        return "{\"status_code\":0,\"aweme_detail\":{\"aweme_id\":\"" + VIDEO
                + "\",\"user_digged\":" + liked + ",\"desc\":\"private caption\"}}";
    }

    private static String report() {
        String report = String.join("\n", TikTokAnswers.INSTANCE.lines());
        for (String privateText : new String[]{VIDEO, ACCOUNT, "private caption", "example.invalid", "private-key"}) {
            assertFalse(report, report.contains(privateText));
        }
        return report;
    }

    @Test public void onlyTheMatchingFreshReplyCanChangeTheStatusZeroObservation() {
        Object write = start(LIKE + "&token=private-key");
        Object before = start(DETAIL);
        answer(write, 200, OK);
        assertTrue(report().contains("accepted a video like"));
        assertTrue(report().contains(WAITING));
        answer(before, 200, detail(0));
        answer(start(LIST), 200, "{\"status_code\":0,\"aweme_list\":[]}");
        answer(start(DETAIL), 200, detail(0).replace(VIDEO, "72"));
        answer(start(DETAIL), 200, detail(0).replace("user_digged", "collect_stat"));
        answer(start(DETAIL), 200, detail(2));
        answer(start(DETAIL), 200, detail(0).replace("status_code\":0", "status_code\":4"));
        answer(start(DETAIL), 503, detail(0));
        assertTrue(report().contains(WAITING));
        answer(start(DETAIL), 200, detail(1));
        assertTrue(report().contains("liked=1"));
        answer(start(DETAIL), 200, detail(0));
        assertTrue(report().contains("liked=0"));
        assertFalse(report().contains("liked=1"));
    }

    @Test public void aMatchingReplyCannotStandInForADetailRequestAboutAnotherVideo() {
        answer(start(LIKE), 200, OK);
        answer(start(DETAIL_PATH + "?aweme_id=72"), 200, detail(0));
        assertTrue(report().contains(WAITING));
        answer(start(DETAIL_PATH), 200, detail(0));
        assertTrue(report().contains(WAITING));

        Object request = new LiveRoomHashTest.ChatRequest(DETAIL_PATH,
                new LiveRoomHashTest.FormUrlEncodedTypedOutput("aweme_id=" + VIDEO));
        FollowDiagnostics.logNetworkRequest(request);
        answer(request, 200, detail(1));
        assertTrue(report().contains("liked=1"));
    }

    public static final class FreshVideo {
        public final String aid = VIDEO;
        public int userDigg;
        public int getUserDigg() { throw new AssertionError("the heart can have a local override"); }
    }

    public static final class FreshPage {
        public int status_code;
        public final List<FreshVideo> items = Collections.singletonList(new FreshVideo());
    }

    @Test public void aFormLikeAndTheRawParsedVideoFieldWorkWithoutReadingTheLocalHeart() {
        Object write = new LiveRoomHashTest.ChatRequest(WRITE,
                new LiveRoomHashTest.FormUrlEncodedTypedOutput("aweme_id=" + VIDEO + "&type=1"));
        FollowDiagnostics.logNetworkRequest(write);
        answer(write, 200, OK);
        Object earlier = start(LIST);
        FreshPage fresh = new FreshPage();
        answer(start(LIST), 200, fresh);
        assertTrue(report().contains("liked=0"));
        fresh.items.get(0).userDigg = 1;
        answer(earlier, 200, fresh);
        assertTrue(report().contains("liked=0"));
        answer(start(LIST), 200, fresh);
        assertTrue(report().contains("liked=1"));
    }

    @Test public void errorsUnlikesAndAccountChangesCannotCreateARollback() {
        answer(start(LIKE), 200, "{}");
        answer(start(LIKE), 200, "{\"status_code\":52}");
        answer(start(LIKE), 503, OK);
        answer(start(DETAIL), 200, detail(0));
        assertFalse(report().contains("video like check"));
        Object write = start(LIKE);
        SignedInUser.idForTests = "second";
        answer(write, 200, OK);
        answer(start(DETAIL), 200, detail(0));
        assertFalse(report().contains("video like check"));
        answer(start(LIKE), 200, OK);
        Object read = start(DETAIL);
        SignedInUser.idForTests = ACCOUNT;
        answer(read, 200, detail(0));
        assertFalse(report().contains("video like check"));
        answer(start(LIKE), 200, OK);
        assertTrue(report().contains(WAITING));
        Object inFlight = start(DETAIL);
        start(WRITE + "?aweme_id=" + VIDEO + "&type=0");
        answer(inFlight, 200, detail(0));
        assertFalse(report().contains("video like check"));
    }

    @Test public void oldOrUnpairedRepliesAndOtherAccountsLeaveNoObservation() {
        answer(start(LIKE), 200, OK);
        answer(new UrlRequest(DETAIL), 200, detail(0));
        assertTrue(report().contains(WAITING));
        ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(6));
        answer(start(DETAIL), 200, detail(0));
        assertFalse(report().contains("video like check"));
        answer(start(LIKE), 200, OK);
        answer(start(DETAIL), 200, detail(1));
        assertTrue(report().contains("liked=1"));
        SignedInUser.idForTests = "";
        assertFalse(report().contains("video like check"));
        answer(start(LIKE), 200, OK);
        answer(start(DETAIL), 200, detail(0));
        assertFalse(report().contains("video like check"));
    }
}
