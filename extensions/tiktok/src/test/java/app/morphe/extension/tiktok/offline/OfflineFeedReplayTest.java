package app.morphe.extension.tiktok.offline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import android.preference.Preference;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.DownloadsPreferenceCategory;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Keep offline videos coming in For You (#627): with the switch off For You gets what TikTok's
 * query found and the server's held-back count; on, nothing is held back, and an empty query asks
 * for the start over, which an empty answer never does with it off. Delete watched offline videos
 * turns it off, since it wants the watched ones gone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OfflineFeedReplayTest {
    private static final String TITLE = "Keep offline videos coming in For You";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void tearDown() {
        Settings.OFFLINE_FEED_REPLAY.resetToDefault();
        Settings.DELETE_WATCHED_OFFLINE_VIDEOS.resetToDefault();
        SettingsStatus.offlineFeedReplayEnabled = false;
    }

    @Test public void withTheSwitchOffForYouGetsWhatTikTokFound() {
        assertFalse("the switch starts on", Settings.OFFLINE_FEED_REPLAY.get());
        assertEquals(12, OfflineFeedReplay.selfKeepCount(12));
        List<String> found = Arrays.asList("1", "2");
        assertSame(found, OfflineFeedReplay.unwatchedOrStartOver(found));
        List<String> none = Collections.emptyList();
        assertSame("an empty query started the videos over with the switch off",
                none, OfflineFeedReplay.unwatchedOrStartOver(none));
        assertEquals("a missing list has the patch run the reset", Collections.emptyList(),
                OfflineFeedReplay.unwatchedOrStartOver(null));
    }

    @Test public void withTheSwitchOnNothingIsHeldBackAndNoneLeftStartsThemOver() {
        Settings.OFFLINE_FEED_REPLAY.save(true);
        assertEquals("TikTok still holds saved videos back", 0, OfflineFeedReplay.selfKeepCount(12));
        List<String> found = Collections.singletonList("1");
        assertSame("videos left unwatched were swapped for a start over", found, OfflineFeedReplay.unwatchedOrStartOver(found));
        assertNull(OfflineFeedReplay.unwatchedOrStartOver(Collections.emptyList()));
        assertNull(OfflineFeedReplay.unwatchedOrStartOver(null));
    }

    @Test public void deleteWatchedOfflineVideosTurnsItOff() {
        Settings.OFFLINE_FEED_REPLAY.save(true);
        Settings.DELETE_WATCHED_OFFLINE_VIDEOS.save(true);
        assertEquals(12, OfflineFeedReplay.selfKeepCount(12));
        List<String> none = Collections.emptyList();
        assertSame("watched videos came back that Delete watched is about to clear",
                none, OfflineFeedReplay.unwatchedOrStartOver(none));
        assertFalse("the switch reads as available beside Delete watched", Settings.OFFLINE_FEED_REPLAY.isAvailable());
    }

    /** The row shows only where the patch hooked For You's offline fallback, beside the other offline rows, and starts off. */
    @Test public void theRowShowsOnlyWhereThePatchHookedTheFallback() {
        boolean offline = SettingsStatus.customOfflineVideosEnabled;
        try (var controller = Robolectric.buildActivity(OfflineWatchedDeleteTest.TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.customOfflineVideosEnabled = true;

            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new DownloadsPreferenceCategory(activity, without);
            assertNotNull(find(without, "Offline videos limit"));
            assertNull("the row showed on a build where the fallback wasn't hooked", find(without, TITLE));

            SettingsStatus.offlineFeedReplayEnabled = true;
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new DownloadsPreferenceCategory(activity, with);
            Preference row = find(with, TITLE);
            assertNotNull(row);
            String summary = String.valueOf(row.getSummary());
            assertTrue("the summary doesn't say it starts over: " + summary, summary.contains("starts over"));
            assertTrue("the summary doesn't say only unwatched ones play: " + summary, summary.contains("haven't watched"));
        } finally {
            SettingsStatus.customOfflineVideosEnabled = offline;
        }
    }

    private static Preference find(PreferenceGroup group, String title) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference preference = group.getPreference(i);
            if (preference.getTitle() != null && title.contentEquals(preference.getTitle())) return preference;
            if (preference instanceof PreferenceGroup) {
                Preference nested = find((PreferenceGroup) preference, title);
                if (nested != null) return nested;
            }
        }
        return null;
    }
}
