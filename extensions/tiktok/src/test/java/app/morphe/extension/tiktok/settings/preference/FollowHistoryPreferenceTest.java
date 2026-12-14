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

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.profile.FollowHistory;
import app.morphe.extension.tiktok.profile.FollowLists;
import app.morphe.extension.tiktok.profile.FollowLists.End;
import app.morphe.extension.tiktok.profile.FollowLists.Kind;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.ExtensionPreferenceCategory;

/**
 * Follow history's row and dialog (#689): it sits under Export followers and following, says how
 * to start a history, names each change's accounts with a count of the rest, and says how an
 * update ended.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
public class FollowHistoryPreferenceTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private boolean followStatus;

    public static final class TestActivity extends PreferenceActivity {
    }

    @Before public void setUp() throws Exception {
        followStatus = SettingsStatus.followStatusEnabled;
        historyField("fileForTests").set(null, new File(folder.getRoot(), "history.json"));
        reset();
    }

    @After public void tearDown() throws Exception {
        SettingsStatus.followStatusEnabled = followStatus;
        Settings.FOLLOW_HISTORY.resetToDefault();
        historyField("fileForTests").set(null, null);
        reset();
    }

    @Test public void theRowsSitUnderExportFollowersAndFollowingWithFollowStatus() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);

            SettingsStatus.followStatusEnabled = false;
            PreferenceScreen without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new ExtensionPreferenceCategory(activity, without);
            assertNull(find(without, FollowHistoryPreference.KEY));
            assertNull(find(without, Settings.FOLLOW_HISTORY.key));

            SettingsStatus.followStatusEnabled = true;
            PreferenceScreen with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new ExtensionPreferenceCategory(activity, with);
            List<String> keys = keys(with);
            int export = keys.indexOf(FollowListExportPreference.KEY);
            assertTrue("Export followers and following is missing", export >= 0);
            assertEquals(Settings.FOLLOW_HISTORY.key, keys.get(export + 1));
            assertEquals(FollowHistoryPreference.KEY, keys.get(export + 2));
            assertFalse("Keep a follow history starts off", Settings.FOLLOW_HISTORY.get());
        }
    }

    @Test public void anEmptyHistorySaysHowToStartOne() {
        Context context = RuntimeEnvironment.getApplication();
        FollowHistory.Summary empty = FollowHistory.summary("100");
        assertEquals("Nothing is in the history yet. Update now reads both of your lists to start it.",
                FollowHistoryPreference.text(context, empty, true));
        assertEquals("Turn on Keep a follow history to start one.",
                FollowHistoryPreference.text(context, empty, false));
    }

    @Test public void eachChangeNamesItsFirstAccountsAndCountsTheRest() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        List<String> start = new ArrayList<>();
        List<String> later = new ArrayList<>();
        for (int index = 1; index <= 12; index++) start.add(String.valueOf(index));
        for (int index = 2; index <= 13; index++) later.add(String.valueOf(index));
        for (int index = 100; index < 110; index++) later.add(String.valueOf(index));
        record("100", Kind.FOLLOWERS, start, 1_700_000_000_000L);
        record("100", Kind.FOLLOWING, List.of("100", "1", "50"), 1_700_000_000_000L);
        record("100", Kind.FOLLOWERS, later, 1_700_086_400_000L);

        String text = FollowHistoryPreference.text(context, FollowHistory.summary("100"), true);
        assertTrue(text, text.startsWith("History started "));
        assertTrue(text, text.contains("\n\nNew followers: 11\n"));
        assertTrue("eight names, then the rest counted: " + text, text.contains("\nAnd 3 more"));
        assertTrue(text, text.contains("\n\nUnfollowed you: 1\n@user1  "));
        assertTrue(text, text.contains("\n\nFollowed you back: 1\n@user100  "));
        assertTrue("1 and 50 are followed and aren't followers: " + text, text.contains("\n\nNot following you back: 2"));
        assertFalse(text, text.contains("is off"));

        String off = FollowHistoryPreference.text(context, FollowHistory.summary("100"), false);
        assertTrue(off, off.endsWith("\n\nKeep a follow history is off, so new reads aren't noted."));
    }

    @Test public void anUpdateSaysHowItEnded() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals("Follow history started", FollowHistoryPreference.ended(context, End.DONE, End.DONE, true));
        assertEquals("Follow history updated", FollowHistoryPreference.ended(context, End.DONE, End.CAPPED, false));
        assertEquals("Stopped before the end of the list",
                FollowHistoryPreference.ended(context, End.DONE, End.STOPPED, false));
        assertEquals("Couldn't read the list. Try again in a moment.",
                FollowHistoryPreference.ended(context, End.FAILED, End.FAILED, false));
        assertEquals("Sign in to TikTok first",
                FollowHistoryPreference.ended(context, End.SIGNED_OUT, End.SIGNED_OUT, false));
    }

    @Test public void theFileIsNamedForTheAccount() {
        String name = FollowHistoryPreference.fileName("Some.User!");
        assertTrue(name, name.startsWith("tiktok-follow-history-some.user-"));
        assertTrue(name, name.endsWith(".csv"));
        assertTrue(FollowHistoryPreference.fileName(null).startsWith("tiktok-follow-history-"));
    }

    private static Preference find(PreferenceScreen screen, String key) {
        return screen.findPreference(key);
    }

    private static List<String> keys(PreferenceScreen screen) {
        List<String> keys = new ArrayList<>();
        collect(screen, keys);
        return keys;
    }

    private static void collect(android.preference.PreferenceGroup group, List<String> keys) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference preference = group.getPreference(index);
            if (preference.getKey() != null) keys.add(preference.getKey());
            if (preference instanceof android.preference.PreferenceGroup) {
                collect((android.preference.PreferenceGroup) preference, keys);
            }
        }
    }

    /** FollowHistory.record, which the profile package keeps to itself. */
    private static void record(String owner, Kind kind, List<String> uids, long now) throws Exception {
        var make = FollowLists.Account.class.getDeclaredConstructor(String.class, String.class, String.class,
                String.class, int.class, int.class);
        make.setAccessible(true);
        List<Object> accounts = new ArrayList<>();
        for (String uid : uids) accounts.add(make.newInstance(uid, "user" + uid, "Name " + uid, "MS4w" + uid, 0, 1));
        Method record = FollowHistory.class.getDeclaredMethod("record", String.class, Kind.class, List.class,
                End.class, long.class);
        record.setAccessible(true);
        record.invoke(null, owner, kind, accounts, End.DONE, now);
    }

    private static Field historyField(String name) throws Exception {
        Field field = FollowHistory.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void reset() throws Exception {
        Method reset = FollowHistory.class.getDeclaredMethod("resetForTests");
        reset.setAccessible(true);
        reset.invoke(null);
    }
}
