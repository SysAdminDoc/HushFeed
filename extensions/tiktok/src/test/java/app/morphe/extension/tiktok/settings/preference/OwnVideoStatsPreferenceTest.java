/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Constructor;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.profile.OwnVideoStats;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.ExtensionPreferenceCategory;

/**
 * Your video stats' rows and dialog (#690): the switch and the row sit under Follow history
 * whenever the feed filter is in, the dialog says how to start, ranks the best stretches of the
 * day, then lists the newest videos with their counts and speed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
public class OwnVideoStatsPreferenceTest {
    private static final long HOUR = 3_600_000L;
    /** 2023-11-14T22:13:20Z. */
    private static final long POSTED = 1_700_000_000_000L;
    private static final char ELLIPSIS = (char) 0x2026;
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private boolean feedFilter;
    private boolean followStatus;

    public static final class TestActivity extends PreferenceActivity {
    }

    @Before public void setUp() {
        feedFilter = SettingsStatus.feedFilterEnabled;
        followStatus = SettingsStatus.followStatusEnabled;
    }

    @After public void tearDown() {
        SettingsStatus.feedFilterEnabled = feedFilter;
        SettingsStatus.followStatusEnabled = followStatus;
        Settings.OWN_VIDEO_STATS.resetToDefault();
    }

    @Test public void theRowsSitUnderFollowHistoryWithTheFeedFilter() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            SettingsStatus.followStatusEnabled = true;

            SettingsStatus.feedFilterEnabled = false;
            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new ExtensionPreferenceCategory(activity, without);
            assertNull(without.findPreference(OwnVideoStatsPreference.KEY));
            assertNull(without.findPreference(Settings.OWN_VIDEO_STATS.key));

            SettingsStatus.feedFilterEnabled = true;
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new ExtensionPreferenceCategory(activity, with);
            List<String> keys = new ArrayList<>();
            collect(with, keys);
            int history = keys.indexOf(FollowHistoryPreference.KEY);
            assertTrue("Follow history is missing", history >= 0);
            assertEquals(Settings.OWN_VIDEO_STATS.key, keys.get(history + 1));
            assertEquals(OwnVideoStatsPreference.KEY, keys.get(history + 2));
            assertFalse("Keep stats of your videos starts off", Settings.OWN_VIDEO_STATS.get());
        }
    }

    @Test public void nothingNotedSaysHowToStart() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals("Nothing is noted yet. Open your profile and your videos' counts are noted as they load.",
                OwnVideoStatsPreference.text(context, List.of(), true, UTC));
        assertEquals("Turn on Keep stats of your videos to start.",
                OwnVideoStatsPreference.text(context, List.of(), false, UTC));
    }

    @Test public void theDialogRanksTheBestTimesThenListsTheNewestVideos() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        String longCaption = "A caption that runs on well past forty letters";
        long newer = POSTED + 100_000_000L; // 2023-11-16T02:00:00Z
        List<OwnVideoStats.Video> videos = List.of(
                video("2", newer, longCaption, sample(newer + 2 * HOUR, 50, 0)),
                video("1", POSTED, "First clip", sample(POSTED + 10 * HOUR, 2_000, 100),
                        sample(POSTED + 40 * HOUR, 6_000, 300)));

        DateFormat hour = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.ENGLISH);
        hour.setTimeZone(UTC);
        DateFormat day = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.ENGLISH);
        day.setTimeZone(UTC);
        String ninePm = hour.format(new Date(21 * HOUR));
        String midnight = hour.format(new Date(0));

        assertEquals("Videos noted: 2\n\n"
                        + "Best times to post, by views an hour in a video's first 3 days:\n"
                        + ninePm + " to " + midnight + ": 150 views an hour\n\n"
                        + day.format(new Date(newer)) + "  " + longCaption.substring(0, 40) + ELLIPSIS + "\n"
                        + "Views: 50, likes: 0\n"
                        + "Views an hour since posting: 25\n\n"
                        + day.format(new Date(POSTED)) + "  First clip\n"
                        + "Views: 6,000, likes: 300\n"
                        + "Views an hour since posting: 150\n"
                        + "Views in the last day: 4,000",
                OwnVideoStatsPreference.text(context, videos, true, UTC));

        String off = OwnVideoStatsPreference.text(context, videos, false, UTC);
        assertTrue(off, off.endsWith("\n\nKeep stats of your videos is off, so new counts aren't noted."));
    }

    @Test public void tenVideosAreNamedAndTheRestCounted() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        List<OwnVideoStats.Video> videos = new ArrayList<>();
        for (int index = 0; index < 12; index++) {
            long posted = POSTED - index * 24 * HOUR;
            videos.add(video(String.valueOf(index), posted, "", sample(posted + HOUR, 10, 1)));
        }
        String text = OwnVideoStatsPreference.text(context, videos, true, UTC);
        assertTrue(text, text.startsWith("Videos noted: 12\n\nBest times show up once videos are noted in their "
                + "first 3 days.\n\n"));
        assertEquals(text, OwnVideoStatsPreference.SHOWN, text.split("\nViews: 10, likes: 1", -1).length - 1);
        assertTrue(text, text.endsWith("\n\nAnd 2 more"));
    }

    @Test public void theFileIsNamedForTheAccount() {
        String name = OwnVideoStatsPreference.fileName("Some.User!");
        assertTrue(name, name.startsWith("tiktok-video-stats-some.user-"));
        assertTrue(name, name.endsWith(".csv"));
        assertTrue(OwnVideoStatsPreference.fileName(null).startsWith("tiktok-video-stats-"));
    }

    private static OwnVideoStats.Sample sample(long time, long views, long likes) throws Exception {
        Constructor<OwnVideoStats.Sample> make = OwnVideoStats.Sample.class.getDeclaredConstructor(long.class,
                long.class, long.class, long.class, long.class, long.class);
        make.setAccessible(true);
        return make.newInstance(time, views, likes, 0L, 0L, 0L);
    }

    private static OwnVideoStats.Video video(String id, long posted, String caption, OwnVideoStats.Sample... samples)
            throws Exception {
        Constructor<OwnVideoStats.Video> make = OwnVideoStats.Video.class.getDeclaredConstructor(String.class,
                long.class, String.class, List.class);
        make.setAccessible(true);
        return make.newInstance(id, posted, caption, List.of(samples));
    }

    private static void collect(PreferenceGroup group, List<String> keys) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference preference = group.getPreference(index);
            if (preference.getKey() != null) keys.add(preference.getKey());
            if (preference instanceof PreferenceGroup) collect((PreferenceGroup) preference, keys);
        }
    }
}
