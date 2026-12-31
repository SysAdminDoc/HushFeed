/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.follow;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.DiagnosticCategory;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import com.ss.android.ugc.profile.platform.base.data.ProfileCommonInfo;
import com.ss.android.ugc.profile.platform.base.data.ProfileUser;
import com.ss.android.ugc.profile.platform.base.data.UserProfileInfo;
import com.ss.android.ugc.profile.platform.base.data.UserRelationInfo;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowToast;

/**
 * The exported report says what TikTok answered the last follow, like and sign-in step. A follow
 * TikTok accepts and then undoes on its side looks on screen like one that worked (#579,
 * Discussion 553), and a sign-in code TikTok won't send says why only in its answer (#455). The
 * report only had the follow probe's own lines, which need logging on, and no sign-in answer.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FollowAnswersReportTest {
    private static final String SECTION = "[WHAT TIKTOK ANSWERED]";
    private static final String TARGET_UID = "target-account-uid";
    private static final String TARGET_SEC_UID = "target-account-sec-uid";
    private static final String FOLLOW = "/aweme/v1/commit/follow/user/";
    private static final String LIKE = "/aweme/v1/commit/item/digg/";
    private static final String SEND_CODE = "/passport/mobile/send_code/v1/";
    private static final String MAX_ATTEMPTS = "Maximum number of attempts reached. Try again later.";
    private boolean previousDebug;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        previousDebug = BaseSettings.DEBUG.get();
        BaseSettings.DEBUG.save(true);
        BaseSettings.DEBUG_LOG_FILTERS.resetToDefault();
        FollowDiagnostics.resetForTests();
        ShadowLog.clear();
        ShadowToast.reset();
    }

    @After public void tearDown() {
        BaseSettings.DEBUG.save(previousDebug);
        FollowDiagnostics.resetForTests();
        ShadowLog.clear();
        ShadowToast.reset();
    }

    @Test public void aFollowTikTokTookAndThenUndidSaysSo() {
        FollowDiagnostics.logCommonFollowRequest(
                1, 0, 3, 14, TARGET_UID, TARGET_SEC_UID, null, null, null, null);
        FollowProfileReadbackTest.Request request = new FollowProfileReadbackTest.Request(FOLLOW);
        FollowProfileReadbackTest.FollowStatus body = new FollowProfileReadbackTest.FollowStatus();
        FollowDiagnostics.logNetworkRequest(request);
        FollowDiagnostics.logParsedResponse(request, new FollowProfileReadbackTest.ParsedResponse(body));
        FollowDiagnostics.logFollowResult(body);
        // TikTok's own profile of the account, read a few seconds later, says not following.
        FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request("/tiktok/user/profile/other/v1"),
                new FollowProfileReadbackTest.ParsedResponse(profile(0)));

        String report = report();
        assertTrue(report, report.contains(SECTION + "\n"));
        assertTrue(report, report.contains("follow: TikTok accepted it at "));
        assertTrue(report, report.contains("(status_code 0, now following), with Hushfeed on"));
        assertTrue(report, report.contains("said not following, so TikTok undid it on its side"));
        assertTrue(report, report.contains(
                "follows since TikTok started: 1 accepted, 0 refused, 1 undone afterwards, 0 confirmed kept"));
        assertTrue(report, report.contains("android: "));
        assertFalse(report, report.contains(TARGET_UID));
        assertFalse(report, report.contains(TARGET_SEC_UID));
    }

    @Test public void aFollowWithLoggingOffStillSaysWhatTikTokAnswered() {
        BaseSettings.DEBUG.save(false);
        FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request(FOLLOW),
                new FollowProfileReadbackTest.ParsedResponse(new FollowProfileReadbackTest.FollowStatus()));

        String report = report();
        assertTrue(report, report.contains("follow: TikTok accepted it at "));
        assertTrue(report, report.contains("follow check: not made, Log diagnostics was off"));
    }

    @Test public void aLikeTikTokRefusedShowsItsCode() {
        FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request(LIKE),
                FollowResponseShapeTest.SsResponse.LIZJ("{\"status_code\":10007,\"status_msg\":\"Too fast\"}",
                        new FollowResponseShapeTest.RawResponse(200)));

        String report = report();
        assertTrue(report, report.contains("like: TikTok refused a video like at "));
        assertTrue(report, report.contains("(status_code 10007: Too fast), with Hushfeed on"));
        assertTrue(report, report.contains("likes since TikTok started: 0 accepted, 1 refused"));
    }

    @Test public void anUnreadableLikeIsNotEvidenceOfAcceptanceOrRefusal() {
        for (String body : new String[]{null, "{}", "{\"status_code\":\"n/a\"}", "{\"status_code\":\"NaN\"}"}) {
            FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request(LIKE),
                    FollowResponseShapeTest.SsResponse.LIZJ(body, new FollowResponseShapeTest.RawResponse(200)));
            String report = report();
            assertTrue(report, report.contains("likes since TikTok started: 0 accepted, 0 refused"));
            assertTrue(report, report.contains("unconfirmed"));
        }
        FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request(LIKE),
                FollowResponseShapeTest.SsResponse.LIZJ("{\"status_code\":0}", new FollowResponseShapeTest.RawResponse(200)));
        String report = report();
        assertTrue(report, report.contains("likes since TikTok started: 1 accepted, 0 refused"));
    }

    /** What TikTok's batch detail call answers with, as its model names the list (#523). */
    public static class BatchDetailList {
        public java.util.List<Object> items;
        public int status_code;
        BatchDetailList(int code, Object... videos) {
            status_code = code;
            items = java.util.Arrays.asList(videos);
        }
    }

    /** One card's state, as TikTok's SingleResourceRefreshResp names it (#523). */
    public static class CardState {
        public final Long resId;
        public final Integer fallbackIconType;
        CardState(long resId, Integer fallbackIconType) {
            this.resId = resId;
            this.fallbackIconType = fallbackIconType;
        }
    }

    /** What TikTok's im/public/resource/refresh answers with, a PublicResourceResponse. */
    public static class PublicResourceResponse {
        public final java.util.List<Object> singleResourceRefreshRespList;
        public int status_code;
        PublicResourceResponse(int code, Object... cards) {
            status_code = code;
            singleResourceRefreshRespList = cards.length == 0 ? null : java.util.Arrays.asList(cards);
        }
    }

    private static void chatCards(int code, Object... cards) {
        FollowDiagnostics.logParsedResponse(
                new FollowProfileReadbackTest.Request("/tiktok/v1/im/public/resource/refresh"),
                new FollowProfileReadbackTest.ParsedResponse(new PublicResourceResponse(code, cards)));
    }

    /**
     * #523: "Unavailable" on a shared post is TikTok marking its card restricted (4) or abnormal
     * (5) in this answer, and the report has to say which, without the card's id.
     */
    @Test public void aChatCardTikTokMarksUnavailableIsCountedByItsType() {
        chatCards(0, new CardState(7123456789012345678L, 0), new CardState(1, null));
        String fine = report();
        assertTrue(fine, fine.contains("cards in chats (shared posts) TikTok checked since it started: 2 fine"));
        assertFalse(fine, fine.contains("marked unavailable"));

        chatCards(0, new CardState(2, 4), new CardState(3, 4), new CardState(4, 5), new CardState(5, 9));
        String report = report();
        assertTrue(report, report.contains("cards in chats (shared posts) TikTok checked since it started: "
                + "2 fine, 2 restricted, 1 abnormal, 1 something else"));
        assertTrue(report, report.contains("last chat card TikTok marked unavailable: "));
        assertFalse(report, report.contains("7123456789012345678"));
        assertFalse(report, report.contains("sent no state"));

        chatCards(2053);
        report = report();
        assertTrue(report, report.contains("last time TikTok sent no state for a chat's cards: "));
        assertTrue(report, report.contains("(status_code 2053"));
    }

    @Test public void aSharedVideoTikTokSendsNothingForIsCounted() {
        String path = "/aweme/v1/multi/aweme/detail/";
        FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request(path),
                new FollowProfileReadbackTest.ParsedResponse(new BatchDetailList(0, "7123456789012345678")));
        assertFalse(report(), report().contains("videos loaded by ID"));

        FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request(path),
                new FollowProfileReadbackTest.ParsedResponse(new BatchDetailList(2053)));
        String report = report();
        assertTrue(report, report.contains(
                "videos loaded by ID (chats, links) since TikTok started: 1 came back, 1 came back empty"));
        assertTrue(report, report.contains("last video TikTok sent nothing for: "));
        assertTrue(report, report.contains("(status_code 2053"));
        assertFalse(report, report.contains("7123456789012345678"));
    }

    @Test public void aSignInCodeTikTokTurnedDownStaysInTheReport() {
        signIn(SEND_CODE, "{\"data\":{\"captcha\":\"\",\"desc_url\":\"\",\"description\":\""
                + MAX_ATTEMPTS + "\",\"error_code\":7},\"message\":\"error\"}");
        // TikTok's own account refresh at a start is no step the user took, and an accepted step
        // keeps nothing from its answer.
        signIn("/passport/account/info/v2/", "{\"data\":{\"screen_name\":\"Dana Q\"},\"message\":\"success\"}");
        signIn("/passport/user/login/", "{\"data\":{\"screen_name\":\"Dana Q\",\"user_id\":42},"
                + "\"message\":\"success\"}");

        String report = report();
        assertTrue(report, report.contains("sign-in: TikTok accepted /passport/user/login/ at "));
        assertTrue(report, report.contains(
                "last sign-in step TikTok turned down: TikTok turned down " + SEND_CODE + " at "));
        assertTrue(report, report.contains("(error_code 7: " + MAX_ATTEMPTS + "), with Hushfeed on"));
        assertTrue(report, report.contains("sign-in steps since TikTok started: 1 accepted, 1 turned down"));
        assertFalse(report, report.contains("account/info"));
        assertFalse(report, report.contains("Dana Q"));
        assertFalse(report, report.contains("asked for a puzzle"));
    }

    @Test public void aSignInStepTikTokWantsAPuzzleForSaysSo() {
        signIn("/passport/user/login/", "{\"data\":{\"captcha\":\"a-puzzle\",\"description\":\"Verify to continue\","
                + "\"error_code\":1105},\"message\":\"error\"}");

        String report = report();
        assertTrue(report, report.contains("sign-in: TikTok turned down /passport/user/login/ at "));
        assertTrue(report, report.contains("(error_code 1105: Verify to continue), TikTok asked for a puzzle"));
    }

    /** TikTok's raw response as 48.4.2 has it: the headers are its one list, each a "Name: value". */
    public static final class RawAnswer {
        public final String LIZ = "https://example.invalid/passport/?email=dana%40example.invalid";
        public final int LIZIZ;
        public final java.util.List<Object> LIZLLL;
        RawAnswer(int code, Object... headers) {
            LIZIZ = code;
            LIZLLL = headers.length == 0 ? null : java.util.Arrays.asList(headers);
        }
        public boolean LIZJ() { return LIZIZ / 100 == 2; }
    }

    public static final class Header {
        private final String line;
        Header(String line) { this.line = line; }
        @Override public String toString() { return line; }
    }

    public static final class WrappedAnswer {
        public final Object LIZ;
        public final Object LIZIZ;
        WrappedAnswer(Object raw, Object body) { LIZ = raw; LIZIZ = body; }
    }

    private static String unread(Object raw, Object body) {
        FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request("/passport/auth/get_nonce/"),
                new WrappedAnswer(raw, body));
        return report();
    }

    /** #817: the report said only that it couldn't read the answer, which left nothing to go on. */
    @Test public void anUnreadableSignInAnswerSaysItsShapeAndNothingItHolds() {
        String report = unread(new RawAnswer(200, new Header("Server: nginx"), new Header("content-type: Text/HTML; charset=utf-8")),
                "<html>Dana Q, code 123456</html>");
        assertTrue(report, report.contains("sign-in: TikTok answered /passport/auth/get_nonce/ at "));
        assertTrue(report, report.contains(
                " in a form this report doesn't read (HTTP 200, text/html, a web page of 32 characters), with Hushfeed on"));
        assertFalse(report, report.contains("Dana Q"));
        assertFalse(report, report.contains("123456"));
        assertFalse(report, report.contains("nginx"));
        assertFalse(report, report.contains("example.invalid"));

        report = unread(new RawAnswer(200), null);
        assertTrue(report, report.contains("(HTTP 200, no content type, nothing in it)"));
        report = unread(new RawAnswer(200, new Header("Content-Type: application/json")), "{\"data\":");
        assertTrue(report, report.contains("(HTTP 200, application/json, JSON that doesn't parse of 8 characters)"));
        report = unread(new RawAnswer(200, new Header("Content-Type: Dana Q")), new Header("Dana Q"));
        assertTrue(report, report.contains("(HTTP 200, no content type, an object of " + Header.class.getName() + ")"));
        assertFalse(report, report.contains("Dana Q"));
        // A failed call still says its code and nothing else.
        report = unread(new RawAnswer(503, new Header("Content-Type: text/html")), "<html>");
        assertTrue(report, report.contains("sign-in: /passport/auth/get_nonce/ failed at "));
        assertTrue(report, report.contains("(HTTP 503)"));
    }

    /** 48.4.2's GetNonceResponse and SendSmsCodeResponse: a message and a data class, by name. */
    public static final class ModelAnswer {
        public final String message;
        public final Object data;
        ModelAnswer(String message, Object data) { this.message = message; this.data = data; }
    }

    public static final class NonceData {
        public final String description = "Maximum number of attempts reached. Try again later.";
        public final String nonce = "secret-nonce";
    }

    public static final class SmsData {
        public final Integer errorCode = 1206;
        public final String errorDescription = "Too many codes";
        public final String captcha = "a-puzzle";
        public final String mobile = "+1 555 0100";
        public final String ticket = "secret-ticket";
    }

    @Test public void aSignInAnswerTikTokMadeAClassOfIsReadByItsNames() {
        String report = unread(new RawAnswer(200), new ModelAnswer("error", new NonceData()));
        assertTrue(report, report.contains("sign-in: TikTok turned down /passport/auth/get_nonce/ at "));
        assertTrue(report, report.contains("(error_code none: Maximum number of attempts reached. Try again later.), with Hushfeed on"));
        assertFalse(report, report.contains("secret-nonce"));

        report = unread(new RawAnswer(200), new ModelAnswer("error", new SmsData()));
        assertTrue(report, report.contains("(error_code 1206: Too many codes), TikTok asked for a puzzle"));
        assertFalse(report, report.contains("555 0100"));
        assertFalse(report, report.contains("secret-ticket"));

        java.util.Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("error_code", 7.0);
        map.put("description", MAX_ATTEMPTS);
        map.put("user_id", "42424242");
        report = unread(new RawAnswer(200), new ModelAnswer("error", map));
        assertTrue(report, report.contains("(error_code 7: " + MAX_ATTEMPTS + ")"));
        assertFalse(report, report.contains("42424242"));

        report = unread(new RawAnswer(200), new ModelAnswer("success", new Header("{\"public_key\":\"secret-key\"}")));
        assertTrue(report, report.contains("sign-in: TikTok accepted /passport/auth/get_nonce/ at "));
        assertFalse(report, report.contains("secret-key"));

        report = unread(new RawAnswer(200), new ModelAnswer(null, null));
        assertTrue(report, report.contains("an object of " + ModelAnswer.class.getName()));
    }

    @Test public void nothingAnsweredLeavesTheSectionOut() {
        String report = report();
        assertFalse(report, report.contains(SECTION));
    }

    private static void signIn(String path, String body) {
        FollowDiagnostics.logParsedResponse(new FollowProfileReadbackTest.Request(path),
                FollowResponseShapeTest.SsResponse.LIZJ(body, new FollowResponseShapeTest.RawResponse(200)));
    }

    private static String report() {
        LogBufferManager.appendEvent(DiagnosticCategory.FEED_AND_NAVIGATION, "Test", "INFO", "something worth reporting");
        return LogBufferManager.buildExportText();
    }

    private static ProfileUser profile(int followStatus) {
        ProfileUser result = new ProfileUser();
        result.common = new ProfileCommonInfo();
        result.common.userProfileInfo = new UserProfileInfo();
        result.common.userProfileInfo.uid = TARGET_UID;
        result.common.userProfileInfo.secUid = TARGET_SEC_UID;
        result.common.userRelationInfo = new UserRelationInfo();
        result.common.userRelationInfo.followStatus = followStatus;
        result.common.userRelationInfo.followerStatus = 0;
        return result;
    }
}
