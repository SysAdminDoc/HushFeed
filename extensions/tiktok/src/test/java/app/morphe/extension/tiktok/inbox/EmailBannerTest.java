package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.InboxPreferenceCategory;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * The Inbox's "Subscribe to get emails" banner (#641): the answer its resume hook reads, that
 * Pause gives the banner back, and that the row shows on the Inbox page only where the patch
 * found the banner.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EmailBannerTest {
    private static final String TITLE = "Hide the email prompt";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class TestActivity extends PreferenceActivity {
        @Override public void onCreate(android.os.Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    @After public void restore() {
        PausedProcess.set(false);
        HookStatus.clear();
        Settings.HIDE_INBOX_EMAIL_BANNER.resetToDefault();
        Settings.HIDE_INBOX_GROUP_CHAT_BANNER.resetToDefault();
    }

    @Test public void theBannerIsLeftAloneUntilItsSwitchIsOn() {
        assertFalse(Settings.HIDE_INBOX_EMAIL_BANNER.defaultValue);
        assertFalse(InboxControls.shouldHideEmailBanner());
        Settings.HIDE_INBOX_EMAIL_BANNER.save(true);
        assertTrue(InboxControls.shouldHideEmailBanner());
        Settings.HIDE_INBOX_EMAIL_BANNER.save(false);
        assertFalse(InboxControls.shouldHideEmailBanner());
    }

    @Test public void theGroupChatSwitchDoesNotHideIt() {
        Settings.HIDE_INBOX_GROUP_CHAT_BANNER.save(true);
        assertFalse(InboxControls.shouldHideEmailBanner());
        Settings.HIDE_INBOX_EMAIL_BANNER.save(true);
        Settings.HIDE_INBOX_GROUP_CHAT_BANNER.save(false);
        assertFalse("the email switch leaves the group chat prompt", InboxControls.shouldHideGroupChatBanner());
    }

    @Test public void pausedTheBannerIsTikToks() {
        Settings.HIDE_INBOX_EMAIL_BANNER.save(true);
        PausedProcess.set(true);
        assertFalse(InboxControls.shouldHideEmailBanner());
    }

    @Test public void theHookReportsWhatItDid() {
        Settings.HIDE_INBOX_EMAIL_BANNER.save(true);
        InboxControls.shouldHideEmailBanner();
        String report = String.join(" ", HookStatus.report());
        assertTrue(report, report.contains("email banner"));
    }

    @Test public void theRowShowsOnlyWhereTheBannerWasHooked() {
        boolean inbox = SettingsStatus.inboxFilterEnabled;
        boolean hooked = SettingsStatus.inboxEmailBannerEnabled;
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.inboxFilterEnabled = true;

            SettingsStatus.inboxEmailBannerEnabled = false;
            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new InboxPreferenceCategory(activity, without);
            assertNull(byTitle(without, TITLE));

            SettingsStatus.inboxEmailBannerEnabled = true;
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new InboxPreferenceCategory(activity, with);
            Preference row = byTitle(with, TITLE);
            assertNotNull(row);
            assertEquals(Settings.HIDE_INBOX_EMAIL_BANNER.key, row.getKey());
            String summary = row.getSummary().toString();
            assertFalse(summary, summary.indexOf((char) 0x2014) >= 0 || summary.indexOf((char) 0x2013) >= 0);
        } finally {
            SettingsStatus.inboxFilterEnabled = inbox;
            SettingsStatus.inboxEmailBannerEnabled = hooked;
        }
    }

    /** The one row with this title, or null when there's none. */
    private static Preference byTitle(PreferenceGroup group, String title) {
        List<Preference> found = new ArrayList<>();
        collect(group, title, found);
        assertTrue("rows titled " + title + ": " + found.size(), found.size() <= 1);
        return found.isEmpty() ? null : found.get(0);
    }

    private static void collect(PreferenceGroup group, String title, List<Preference> found) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference child = group.getPreference(i);
            if (child.getTitle() != null && title.contentEquals(child.getTitle())) found.add(child);
            if (child instanceof PreferenceGroup) collect((PreferenceGroup) child, title, found);
        }
    }
}
