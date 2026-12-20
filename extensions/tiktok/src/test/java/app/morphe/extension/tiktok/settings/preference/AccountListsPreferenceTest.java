/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;

import com.bytedance.router.SmartRouter;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.FollowLists.End;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.ExtensionPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.PrivacyPreferenceCategory;

@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
public class AccountListsPreferenceTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    public static final class TestActivity extends PreferenceActivity {
    }

    @After public void tearDown() {
        SignedInUser.idForTests = null;
        SmartRouter.OPENED.clear();
    }

    @Test public void theTwoActionsFollowTheirPatchesAndOnlyTikTokOpensTheBlockedAccountRows() {
        boolean cleanup = SettingsStatus.accountCleanupEnabled;
        boolean follow = SettingsStatus.followStatusEnabled;
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.accountCleanupEnabled = false;
            SettingsStatus.followStatusEnabled = false;
            PreferenceScreen without = screen(activity);
            assertNull(without.findPreference("action_blocked_accounts"));
            assertNull(without.findPreference("action_search_followers"));

            SettingsStatus.accountCleanupEnabled = true;
            SettingsStatus.followStatusEnabled = true;
            PreferenceScreen with = screen(activity);
            Preference search = with.findPreference("action_search_followers");
            assertNotNull(search);
            assertFalse(search.isPersistent());
            assertTrue(search.getSummary().toString().contains("10,000"));
            Preference blocked = with.findPreference("action_blocked_accounts");
            assertNotNull(blocked);
            assertFalse(blocked.isPersistent());
            SignedInUser.idForTests = "";
            blocked.getOnPreferenceClickListener().onPreferenceClick(blocked);
            assertTrue(SmartRouter.OPENED.isEmpty());
            SignedInUser.idForTests = "100";
            blocked.getOnPreferenceClickListener().onPreferenceClick(blocked);
            assertEquals(Collections.singletonList("aweme://blocklist"), SmartRouter.OPENED);
        } finally {
            SettingsStatus.accountCleanupEnabled = cleanup;
            SettingsStatus.followStatusEnabled = follow;
        }
    }

    private static PreferenceScreen screen(TestActivity activity) {
        PreferenceScreen root = activity.getPreferenceManager().createPreferenceScreen(activity);
        new PrivacyPreferenceCategory(activity, root);
        new ExtensionPreferenceCategory(activity, root);
        return root;
    }

    @Test public void aLocalLimitIsDistinctFromTikTokReturningFewerFollowersOrStoppingEarly() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals("", FollowerSearchPreference.notice(context, End.DONE, 5001, -1));
        assertEquals("", FollowerSearchPreference.notice(context, End.DONE, 5001, 5001));
        assertEquals("TikTok returned fewer followers than it counted.",
                FollowerSearchPreference.notice(context, End.DONE, 5000, 8200));
        assertEquals("Search stopped at 10,000 followers.",
                FollowerSearchPreference.notice(context, End.CAPPED, 10000, 14000));
        assertEquals("Stopped before the end of the list",
                FollowerSearchPreference.notice(context, End.STOPPED, 65, -1));
        assertEquals("Couldn't read the list. Try again in a moment.",
                FollowerSearchPreference.notice(context, End.FAILED, 0, -1));
    }
}
