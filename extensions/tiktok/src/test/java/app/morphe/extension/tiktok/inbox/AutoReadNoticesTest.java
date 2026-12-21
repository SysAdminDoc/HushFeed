/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en")
public class AutoReadNoticesTest {
    @Rule public final SettingsContextRule context = new SettingsContextRule();

    @After public void restore() {
        Settings.INBOX_AUTO_READ.resetToDefault();
        SignedInUser.idForTests = null;
    }

    private static class Notices implements AutoReadNotices.Host {
        final int[] unread = {0, 7, 2};
        final List<String> calls = new ArrayList<>();
        @Override public int count(int entrance) { return unread[entrance]; }
        @Override public boolean mark(int entrance) {
            calls.add("mark " + entrance);
            return true;
        }
        @Override public void clear(int entrance) {
            calls.add("clear " + entrance);
            unread[entrance] = 0;
        }
    }

    @Test public void onlyAcknowledgedUnreadRowsAreClearedAndOnlyOnce() {
        SignedInUser.idForTests = "a";
        Notices host = new Notices();
        AutoReadNotices.read("a", host);
        assertTrue(host.calls.isEmpty());
        Settings.INBOX_AUTO_READ.save(true);
        AutoReadNotices.read("a", host);
        AutoReadNotices.read("a", host);
        assertEquals(Arrays.asList("mark 1", "clear 1", "mark 2", "clear 2"), host.calls);
    }

    @Test public void aFailedRequestLeavesThatBadgeAndStillProcessesTheOther() {
        SignedInUser.idForTests = "a";
        Settings.INBOX_AUTO_READ.save(true);
        Notices host = new Notices() {
            @Override public boolean mark(int row) { return super.mark(row) && row == 2; }
        };
        AutoReadNotices.read("a", host);
        assertEquals(Arrays.asList("mark 1", "mark 2", "clear 2"), host.calls);
    }

    @Test public void newerNoticesAndAccountChangesAreNeverClearedByAnOldReply() {
        SignedInUser.idForTests = "a";
        Settings.INBOX_AUTO_READ.save(true);
        Notices host = new Notices() {
            @Override public boolean mark(int row) {
                if (row == 1) unread[1]++;
                else SignedInUser.idForTests = "b";
                return super.mark(row);
            }
        };
        AutoReadNotices.read("a", host);
        AutoReadNotices.read("a", host);
        AutoReadNotices.read(null, host);
        assertEquals(Arrays.asList("mark 1", "mark 2"), host.calls);
    }
}
