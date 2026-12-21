/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ProfileViewHistoryTest {
    @Rule public final SettingsContextRule context = new SettingsContextRule();
    private View row;
    private ViewGroup.MarginLayoutParams params;
    private long before;
    private long later;

    @Before public void setUp() {
        SignedInUser.idForTests = "7001";
        row = new View(RuntimeEnvironment.getApplication());
        params = new ViewGroup.MarginLayoutParams(-1, 132);
        params.setMargins(5, -2, 6, 8);
        row.setLayoutParams(params);
        before = System.currentTimeMillis() - 10_000;
        later = before + 30_000;
    }

    @After public void tearDown() {
        SignedInUser.idForTests = null;
        PausedProcess.set(false);
    }

    @Test public void clearingDoesNotBlockNewVisitsOrHoldSpaceInAReusedCell() {
        ProfileViewHistory.bind(row, before);
        visible();
        assertFalse(ProfileViewHistory.cleared());
        assertTrue(ProfileViewHistory.clear());
        ProfileViewHistory.bind(row, before);
        ProfileViewHistory.bind(row, before);
        assertEquals(View.GONE, row.getVisibility());
        assertEquals(0, params.height);
        assertEquals(0, params.topMargin);
        assertEquals(0, params.bottomMargin);
        ProfileViewHistory.bind(row, later);
        visible();
        ProfileViewHistory.bind(row, before);
        assertTrue(ProfileViewHistory.restore());
        ProfileViewHistory.bind(row, before);
        visible();
        assertFalse(ProfileViewHistory.cleared());
    }

    @Test public void aNewVisitInTheSameSecondIsNotKnownToBeOld() {
        assertTrue(ProfileViewHistory.clear());
        long time = RuntimeEnvironment.getApplication().getSharedPreferences(
                "hushfeed_profile_visits", 0).getLong("7001", 0);
        assertTrue(time > 0);
        ProfileViewHistory.bind(row, time / 1000);
        visible();
        ProfileViewHistory.bind(row, time);
        visible();
        ProfileViewHistory.bind(row, time * 1_000_000 + 500_000);
        visible();
        ProfileViewHistory.bind(row, time - 1);
        assertEquals(View.GONE, row.getVisibility());
    }

    @Test public void datesAreComparedByInstantAndUnknownValuesStayVisible() {
        assertTrue(ProfileViewHistory.clear());
        for (long old : new long[]{before / 1000, before, before * 1000, before * 1_000_000}) {
            ProfileViewHistory.bind(row, old);
            assertEquals(View.GONE, row.getVisibility());
        }
        for (long keep : new long[]{0, -1, 42, Long.MAX_VALUE, later / 1000, later,
                later * 1000, later * 1_000_000}) {
            ProfileViewHistory.bind(row, keep);
            visible();
        }
    }

    @Test public void switchingAccountsOrPausingNeverHidesSomeoneElsesRows() {
        assertTrue(ProfileViewHistory.clear());
        ProfileViewHistory.bind(row, before);
        assertEquals(View.GONE, row.getVisibility());
        SignedInUser.idForTests = "7002";
        assertFalse(ProfileViewHistory.cleared());
        ProfileViewHistory.bind(row, before);
        visible();
        SignedInUser.idForTests = "";
        assertFalse(ProfileViewHistory.clear());
        assertFalse(ProfileViewHistory.restore());
        SignedInUser.idForTests = "7001";
        assertTrue(ProfileViewHistory.cleared());
        ProfileViewHistory.bind(row, before);
        assertEquals(View.GONE, row.getVisibility());
        PausedProcess.set(true);
        ProfileViewHistory.bind(row, before);
        visible();
        PausedProcess.set(false);
        ProfileViewHistory.bind(row, before);
        assertEquals(View.GONE, row.getVisibility());
    }

    private void visible() {
        assertEquals(View.VISIBLE, row.getVisibility());
        assertEquals(132, params.height);
        assertEquals(-1, params.width);
        assertEquals(-2, params.topMargin);
        assertEquals(8, params.bottomMargin);
        assertEquals(5, params.leftMargin);
        assertEquals(6, params.rightMargin);
    }
}
