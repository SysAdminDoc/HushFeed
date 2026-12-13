/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

/**
 * #413, #554: Follow in Hushfeed's LIVE menu sends the request TikTok's own Follow sends, through
 * the general request service Account cleanup's unfollow uses, and says whether it took.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class HostFollowTest {
    private static final String FOLLOW = "doPost /aweme/v1/commit/follow/user/ ";
    private static final String TOOK = "Followed the host";
    private static final String DIDNT = "Couldn't follow. Try again.";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private FakeTikTok.Account account;
    private final List<Runnable> queued = new ArrayList<>();
    private final List<String> marked = new ArrayList<>();

    @Before public void setUp() {
        SignedInUser.idForTests = "7001";
        account = new FakeTikTok.Account();
        HostFollow.servicesForTests = account;
        HostFollow.executorForTests = queued::add;
    }

    @After public void tearDown() {
        HostFollow.servicesForTests = null;
        HostFollow.executorForTests = null;
        SignedInUser.idForTests = null;
    }

    @Test public void aFollowPostsTikToksOwnFormOnceAndSaysItTook() {
        HostFollow.follow("7000000001", "MS4wHost", () -> marked.add("first tap"));
        // A second tap while the first is out sends nothing more.
        HostFollow.follow("7000000001", "MS4wHost", () -> marked.add("second tap"));
        assertEquals(1, queued.size());
        send();

        assertEquals(List.of(FOLLOW + "{sec_user_id=MS4wHost, type=1, channel_id=-1, city=}"), account.requests);
        assertEquals(List.of("MS4wHost"), account.following);
        assertEquals(List.of("first tap"), marked);
        assertEquals(TOOK, ShadowToast.getTextOfLatestToast());

        // Once it's back a tap sends again, and a host with no secure id goes by its plain id.
        HostFollow.follow("7000000002", null, () -> marked.add("plain id"));
        send();
        assertEquals(FOLLOW + "{user_id=7000000002, type=1, channel_id=-1, city=}", account.requests.get(1));
        assertEquals(List.of("first tap", "plain id"), marked);
    }

    /** An answer without the follow in it goes by TikTok's status code, as the unfollow does. */
    @Test public void anAnswerThatLeavesTheFollowOutCountsAsTaken() {
        account.followStatusAfterFollow = -1;
        HostFollow.follow("7000000001", "MS4wHost", () -> marked.add("taken"));
        send();
        assertEquals(List.of("taken"), marked);
        assertEquals(TOOK, ShadowToast.getTextOfLatestToast());
    }

    @Test public void aFollowThatDidntTakeSaysSoAndMarksNothing() {
        account.refuse = "MS4wHost";
        HostFollow.follow("7000000001", "MS4wHost", () -> marked.add("refused"));
        send();
        assertEquals(DIDNT, ShadowToast.getTextOfLatestToast());

        account.refuse = null;
        account.followStatusAfterFollow = 0;
        ShadowToast.reset();
        HostFollow.follow("7000000001", "MS4wHost", () -> marked.add("still not following"));
        send();
        assertEquals(DIDNT, ShadowToast.getTextOfLatestToast());

        // A build without Account cleanup has no request service to send it through.
        HostFollow.servicesForTests = null;
        ShadowToast.reset();
        HostFollow.follow("7000000001", "MS4wHost", () -> marked.add("unpatched"));
        send();
        assertEquals(DIDNT, ShadowToast.getTextOfLatestToast());
        assertTrue(marked.toString(), marked.isEmpty());
    }

    @Test public void followIsOnOfferOnlyWithSomeoneSignedInAndTheRequestService() {
        assertTrue(HostFollow.available());
        SignedInUser.idForTests = null;
        assertFalse("nobody signed in", HostFollow.available());
        SignedInUser.idForTests = "7001";
        HostFollow.servicesForTests = null;
        assertFalse("unpatched, the request service is null", HostFollow.available());
    }

    /** Runs the request queued last, then the main thread's answer to it. */
    private void send() {
        queued.remove(queued.size() - 1).run();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
}
