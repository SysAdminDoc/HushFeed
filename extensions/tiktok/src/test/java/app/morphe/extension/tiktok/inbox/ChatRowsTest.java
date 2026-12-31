/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import com.ss.android.ugc.aweme.im.sdk.chat.data.model.ForwardItem;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The time lines between a chat's messages and the forward button beside them (#758). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ChatRowsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void tearDown() {
        PausedProcess.set(false);
        Settings.HIDE_CHAT_TIME_LINES.resetToDefault();
        Settings.HIDE_CHAT_FORWARD_BUTTON.resetToDefault();
    }

    @Test public void bothStayUntilTheirSwitchIsOnAndComeBackWhilePaused() {
        ForwardItem forward = new ForwardItem();
        assertFalse(Settings.HIDE_CHAT_TIME_LINES.get());
        assertFalse(Settings.HIDE_CHAT_FORWARD_BUTTON.get());
        assertTrue(ChatRows.showsTimeLine("Yesterday 10:24 PM"));
        assertTrue(ChatRows.showsSideAction(true, forward));

        Settings.HIDE_CHAT_TIME_LINES.save(true);
        assertFalse(ChatRows.showsTimeLine("Yesterday 10:24 PM"));
        assertTrue("one switch each", ChatRows.showsSideAction(true, forward));
        Settings.HIDE_CHAT_FORWARD_BUTTON.save(true);
        assertFalse(ChatRows.showsSideAction(true, forward));

        PausedProcess.set(true);
        assertTrue(ChatRows.showsTimeLine("Yesterday 10:24 PM"));
        assertTrue(ChatRows.showsSideAction(true, forward));
    }

    @Test public void onlyTheForwardButtonGoesAndNoneIsAdded() {
        Settings.HIDE_CHAT_FORWARD_BUTTON.save(true);
        // TikTok's failed-to-send mark, reply and add to story share the slot.
        assertTrue(ChatRows.showsSideAction(true, new Object()));
        assertTrue(ChatRows.showsSideAction(true, null));
        assertFalse(ChatRows.showsSideAction(false, new Object()));
        assertFalse(ChatRows.showsSideAction(false, new ForwardItem()));
        assertEquals(ForwardItem.class.getName(), ChatRows.FORWARD_ITEM);
    }
}
