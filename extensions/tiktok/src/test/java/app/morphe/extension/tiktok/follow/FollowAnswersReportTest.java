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
 * The exported report says what TikTok answered the last follow and like. A follow TikTok
 * accepts and then undoes on its side looks on screen like one that worked (#579, Discussion
 * 553). The report only had the follow probe's own lines, which need logging on.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FollowAnswersReportTest {
    private static final String SECTION = "[WHAT TIKTOK ANSWERED]";
    private static final String TARGET_UID = "target-account-uid";
    private static final String TARGET_SEC_UID = "target-account-sec-uid";
    private static final String FOLLOW = "/aweme/v1/commit/follow/user/";
    private static final String LIKE = "/aweme/v1/commit/item/digg/";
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

    @Test public void nothingAnsweredLeavesTheSectionOut() {
        String report = report();
        assertFalse(report, report.contains(SECTION));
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
