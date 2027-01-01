/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.shared.settings;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsReturn;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.Arrays;

/** Each TikTok account's own Hushfeed settings, swapped into the live file at start (#864). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28) // Copies are written over more than once; see the Temurin renameTo note.
public class AccountProfilesTest {
    private static final String VALUE = "account_profiles_test_value";
    private static final String COUNT = "account_profiles_test_count";
    private static final String ALPHA = "111";
    private static final String BRAVO = "222";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private Context context;
    private SharedPreferences live;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        live = context.getSharedPreferences(Setting.PREFERENCES_NAME, Context.MODE_PRIVATE);
        live.edit().clear().commit();
        AccountProfiles.resetForTests();
    }

    /**
     * The files outlive the test's application, and the launch-crash keep-list lists every copy
     * on disk, so a copy left here turns up in the next class's list.
     */
    @After public void tearDown() {
        for (String name : Arrays.asList(AccountProfiles.INDEX_NAME, AccountProfiles.GLOBAL_COPY_NAME,
                AccountProfiles.COPY_PREFIX + ALPHA, AccountProfiles.COPY_PREFIX + BRAVO,
                AccountProfiles.TIKTOK_USER_FILE)) {
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit();
            File file = AccountProfiles.prefsFile(context, name);
            if (file == null) continue;
            file.delete();
            new File(file.getPath() + ".bak").delete();
        }
        live.edit().clear().commit();
        AccountProfiles.resetForTests();
    }

    @Test public void eachAccountGetsItsOwnSettingsBackAndThePhoneKeysStayPut() {
        live.edit().putString(VALUE, "shared").putInt(COUNT, 1)
                .putBoolean(EarlySwitch.SAFE_MODE_KEY, true).commit();

        assertTrue(AccountProfiles.turnOn(context, ALPHA, "alpha"));
        assertEquals("turning it on makes the live settings the account's", ALPHA, AccountProfiles.live(context));
        assertTrue(AccountProfiles.hasOwn(context, ALPHA));
        assertEquals("alpha", AccountProfiles.handle(context, ALPHA));
        assertNull("nothing owed while the account's settings are live", AccountProfiles.owed(context, ALPHA));
        assertEquals("another account owes the shared ones",
                AccountProfiles.GLOBAL, AccountProfiles.owed(context, BRAVO));

        // What changes now is alpha's. The safe-mode switch belongs to the phone.
        live.edit().putString(VALUE, "alpha's").remove(COUNT)
                .putBoolean(EarlySwitch.SAFE_MODE_KEY, false).commit();

        assertTrue(AccountProfiles.swapTo(context, BRAVO));
        assertEquals("bravo starts on the shared settings", "shared", live.getString(VALUE, null));
        assertEquals("a key alpha removed comes back with the shared ones", 1, live.getInt(COUNT, 0));
        assertFalse("a swap leaves safe mode as it was", live.getBoolean(EarlySwitch.SAFE_MODE_KEY, true));
        assertEquals(AccountProfiles.GLOBAL, AccountProfiles.live(context));
        assertFalse("alpha's copy never carries a phone key", copy(ALPHA).contains(EarlySwitch.SAFE_MODE_KEY));

        live.edit().putBoolean(EarlySwitch.SAFE_MODE_KEY, true).commit();
        assertTrue(AccountProfiles.swapTo(context, ALPHA));
        assertEquals("alpha gets its own back", "alpha's", live.getString(VALUE, null));
        assertFalse("and not a key it removed", live.contains(COUNT));
        assertTrue(live.getBoolean(EarlySwitch.SAFE_MODE_KEY, false));
        assertEquals(ALPHA, AccountProfiles.live(context));

        assertFalse("an unreadable account changes nothing", AccountProfiles.swapTo(context, null));
        assertFalse("the same account changes nothing", AccountProfiles.swapTo(context, ALPHA));
        assertEquals("alpha's", live.getString(VALUE, null));

        assertTrue(AccountProfiles.swapTo(context, AccountProfiles.SIGNED_OUT));
        assertEquals("signed out uses the shared settings", "shared", live.getString(VALUE, null));

        // Back on alpha, then alpha gives its own up: the next start loads the shared ones and
        // nothing is saved into the copy it gave up.
        assertTrue(AccountProfiles.swapTo(context, ALPHA));
        assertTrue(AccountProfiles.turnOff(context, ALPHA));
        assertFalse(AccountProfiles.hasOwn(context, ALPHA));
        assertEquals(AccountProfiles.GLOBAL, AccountProfiles.owed(context, ALPHA));
        assertTrue(AccountProfiles.swapTo(context, ALPHA));
        assertEquals("shared", live.getString(VALUE, null));
        assertTrue("its copy stays gone", copy(ALPHA).getAll().isEmpty());
        assertFalse("nothing left to swap", AccountProfiles.inUse(context));
    }

    @Test public void theStartReadsTikToksAccountRecordAndSwapsOnce() {
        assertNull("no record yet: unknown, so nothing changes", AccountProfiles.startUid(context));
        SharedPreferences record = context.getSharedPreferences(
                AccountProfiles.TIKTOK_USER_FILE, Context.MODE_PRIVATE);
        record.edit().putString(AccountProfiles.TIKTOK_CURRENT_UID, "0").commit();
        assertEquals(AccountProfiles.SIGNED_OUT, AccountProfiles.startUid(context));

        live.edit().putString(VALUE, "shared").commit();
        assertTrue(AccountProfiles.turnOn(context, ALPHA, null));
        live.edit().putString(VALUE, "alpha's").commit();

        record.edit().putString(AccountProfiles.TIKTOK_CURRENT_UID, BRAVO).commit();
        assertEquals(BRAVO, AccountProfiles.startUid(context));
        AccountProfiles.atProcessStart(context);
        assertEquals("shared", live.getString(VALUE, null));
        assertArrayEquals("the launch-crash cleanup keeps alpha's copy",
                new String[] {AccountProfiles.COPY_PREFIX + ALPHA}, AccountProfiles.copyNamesOnDisk());

        record.edit().putString(AccountProfiles.TIKTOK_CURRENT_UID, ALPHA).commit();
        AccountProfiles.atProcessStart(context);
        assertEquals("once per process", "shared", live.getString(VALUE, null));
    }

    @Test public void thePhoneKeysAreTheOnesTheirSettingsSaveUnder() {
        for (String key : Arrays.asList(BaseSettings.SAFE_MODE.key, BaseSettings.PAUSED.key,
                BaseSettings.DEBUG_CAPTURE.key, Settings.DIAGNOSTIC_REPORT_SALT.key,
                BaseSettings.FIRST_TIME_APP_LAUNCHED.key, BaseSettings.CHECK_ENVIRONMENT_WARNINGS_ISSUED.key,
                BaseSettings.EXPERIMENTAL_APP_CONFIRMED.key, SettingsReturn.PAGE_KEY, SettingsReturn.AT_KEY,
                SwitchSearch.STATE_KEY, SwitchSearch.RESULT_KEY)) {
            assertTrue(key, AccountProfiles.STAY_GLOBAL.contains(key));
        }
        assertEquals(11, AccountProfiles.STAY_GLOBAL.size());
    }

    private SharedPreferences copy(String profile) {
        return context.getSharedPreferences(AccountProfiles.COPY_PREFIX + profile, Context.MODE_PRIVATE);
    }
}
