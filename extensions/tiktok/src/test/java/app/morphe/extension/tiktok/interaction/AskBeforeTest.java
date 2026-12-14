/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.profile.model.User;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * #639, Ask before: with the switch off every action goes through on the tap, as it always did.
 * With it on, Hushfeed's own actions wait for a Yes, and TikTok's Not interested and unfollow are
 * stopped at their click and run again on a Yes, that one run let through.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class AskBeforeTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** TikTok's follow button logic keeps its account in a field of the base class. */
    public abstract static class ButtonLogic {
        private User account;

        void showing(int followStatus) {
            account = new User();
            account.followStatus = followStatus;
        }
    }

    /** The class TikTok's follow button actually makes, which adds nothing the extension reads. */
    public static final class RelationButtonLogic extends ButtonLogic {
        public Object button;
    }

    /**
     * The Follow button on an account's profile, which holds no User and asks the profile page
     * for it through one getter, the way TikTok 48.2.3's HeaderCTAFollowComponent does.
     */
    public static final class ProfileFollowButton {
        private int followStatus = -1;
        public Object page;

        void showing(int status) {
            followStatus = status;
        }

        public User Mu() {
            if (followStatus < 0) return null;
            User account = new User();
            account.followStatus = followStatus;
            return account;
        }
    }

    private final List<String> asked = new ArrayList<>();
    private final List<Runnable> yes = new ArrayList<>();

    @Before
    public void standInForTheSheet() {
        AskBefore.sheetForTests = (question, go) -> {
            asked.add(question);
            yes.add(go);
        };
    }

    @After
    public void putBack() {
        AskBefore.sheetForTests = null;
        AskBefore.againForTests = null;
        Settings.ASK_BEFORE_ACTIONS.resetToDefault();
    }

    @Test public void withTheSwitchOffEveryActionGoesThroughOnTheTap() {
        assertFalse(Settings.ASK_BEFORE_ACTIONS.defaultValue);
        int[] ran = {0};
        AskBefore.askFirst("Block this creator?", () -> ran[0]++);
        assertEquals(1, ran[0]);
        assertFalse(AskBefore.holdNotInterested(new Object(), new Object(), null));
        RelationButtonLogic logic = new RelationButtonLogic();
        logic.showing(1);
        assertFalse(AskBefore.holdUnfollow(logic, null, 0));
        ProfileFollowButton button = new ProfileFollowButton();
        button.showing(1);
        assertFalse(AskBefore.holdProfileUnfollow(button, -1));
        assertEquals("nothing asked", List.of(), asked);
    }

    /**
     * #639: on a profile, the Following button opens TikTok's sheet (Customize name and Unfollow)
     * and its Unfollow row sent the request at once, past the switch, because that request isn't
     * the follow button logic {@link AskBefore#holdUnfollow} stops.
     */
    @Test public void theProfileSheetsUnfollowIsStoppedAndAYesSendsTheSameRequestOnce() {
        Settings.ASK_BEFORE_ACTIONS.save(true);
        ProfileFollowButton button = new ProfileFollowButton();
        for (int status : new int[]{0, 4}) {
            button.showing(status);
            assertFalse("status " + status + " follows", AskBefore.holdProfileUnfollow(button, -1));
        }
        assertEquals(List.of(), asked);
        for (int status : new int[]{1, 2}) {
            button.showing(status);
            assertTrue("status " + status + " unfollows", AskBefore.holdProfileUnfollow(button, -1));
        }
        assertEquals(List.of("Unfollow this account?", "Unfollow this account?"), asked);

        List<Boolean> again = new ArrayList<>();
        AskBefore.againForTests = () -> again.add(AskBefore.holdProfileUnfollow(button, -1));
        yes.get(0).run();
        assertEquals("the request a Yes sends goes through", List.of(false), again);
        assertTrue("the next tap asks again", AskBefore.holdProfileUnfollow(button, -1));
        assertEquals(List.of(), HookStatus.missing("ask before"));
    }

    @Test public void withTheSwitchOnHushfeedsOwnActionsWaitForYes() {
        Settings.ASK_BEFORE_ACTIONS.save(true);
        int[] ran = {0};
        AskBefore.askFirst("Block this creator?", () -> ran[0]++);
        AskBefore.askFirst("Not interested in this video?", () -> ran[0]++);
        assertEquals(List.of("Block this creator?", "Not interested in this video?"), asked);
        assertEquals("a Cancel sends nothing", 0, ran[0]);
        yes.get(1).run();
        assertEquals(1, ran[0]);
    }

    @Test public void tikToksNotInterestedIsStoppedAndAYesRunsTheSameClickOnce() {
        Settings.ASK_BEFORE_ACTIONS.save(true);
        Object action = new Object();
        Object sharePackage = new Object();
        assertTrue(AskBefore.holdNotInterested(action, sharePackage, null));
        assertEquals(List.of("Not interested in this video?"), asked);

        // The bridge runs TikTok's click again, and its hook comes back here.
        List<Boolean> again = new ArrayList<>();
        AskBefore.againForTests = () -> again.add(AskBefore.holdNotInterested(action, sharePackage, null));
        yes.get(0).run();
        assertEquals("the click a Yes runs goes through", List.of(false), again);
        assertTrue("the next tap asks again", AskBefore.holdNotInterested(action, sharePackage, null));
        assertEquals(2, asked.size());
        assertEquals(List.of(), HookStatus.missing("ask before"));
    }

    @Test public void onlyAnUnfollowAsksAndAYesSendsTheSameRequestOnce() {
        Settings.ASK_BEFORE_ACTIONS.save(true);
        RelationButtonLogic logic = new RelationButtonLogic();
        Object callback = new Object();
        for (int status : new int[]{0, 4}) {
            logic.showing(status);
            assertFalse("status " + status + " follows", AskBefore.holdUnfollow(logic, callback, 1));
        }
        assertEquals(List.of(), asked);
        for (int status : new int[]{1, 2}) {
            logic.showing(status);
            assertTrue("status " + status + " unfollows", AskBefore.holdUnfollow(logic, callback, 1));
        }
        assertEquals(List.of("Unfollow this account?", "Unfollow this account?"), asked);

        List<Boolean> again = new ArrayList<>();
        AskBefore.againForTests = () -> again.add(AskBefore.holdUnfollow(logic, callback, 1));
        yes.get(0).run();
        assertEquals("the request a Yes sends goes through", List.of(false), again);
        assertTrue("the next tap asks again", AskBefore.holdUnfollow(logic, callback, 1));
        assertEquals(List.of(), HookStatus.missing("ask before"));
    }

    @Test public void anAccountNotYetBoundNeverHoldsTheButton() {
        Settings.ASK_BEFORE_ACTIONS.save(true);
        assertFalse(AskBefore.holdUnfollow(new RelationButtonLogic(), null, 0));
        assertFalse(AskBefore.holdUnfollow(null, null, 0));
        assertFalse(AskBefore.holdProfileUnfollow(new ProfileFollowButton(), -1));
        assertFalse(AskBefore.holdProfileUnfollow(null, -1));
        assertEquals(List.of(), asked);
    }
}
