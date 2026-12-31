/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.bytedance.router.SmartRouter;
import com.ss.android.ugc.aweme.profile.model.User;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.List;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import kotlin.jvm.functions.Function1;

/** Visit profile in the menu a held story ring opens (#866). */
@RunWith(RobolectricTestRunner.class)
public class StoryRingMenuTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** TikTok's account has more fields than the shared stand-in carries. */
    public static final class Account extends User {
        public String secUid = "MS4w.LjAB+x";
    }

    private HookStatus.Snapshot hooks;

    @Before public void setUp() {
        hooks = HookStatus.snapshotAndClear();
        SmartRouter.OPENED.clear();
    }

    @After public void tearDown() {
        Settings.STORY_RING_VISIT_PROFILE.resetToDefault();
        SmartRouter.OPENED.clear();
        HookStatus.restore(hooks);
    }

    @Test public void theRowShowsOnlyWithTheSwitchOnAndAnAccountToOpen() {
        Account user = new Account();
        user.uid = "6812345";
        assertFalse(Settings.STORY_RING_VISIT_PROFILE.defaultValue);
        assertNull(StoryRingMenu.profileRow(RuntimeEnvironment.getApplication(), user));
        Settings.STORY_RING_VISIT_PROFILE.save(true);
        assertEquals("Visit profile", StoryRingMenu.profileRow(RuntimeEnvironment.getApplication(), user).toString());
        user.uid = "";
        assertNull(StoryRingMenu.profileRow(RuntimeEnvironment.getApplication(), user));
        user.uid = "0";
        assertNull(StoryRingMenu.profileRow(RuntimeEnvironment.getApplication(), user));
        assertNull(StoryRingMenu.profileRow(RuntimeEnvironment.getApplication(), null));
        assertNull(StoryRingMenu.profileRow(null, user));
    }

    @Test public void aTapOpensThatAccountThroughTikToksRouter() {
        Account user = new Account();
        user.uid = "6812345";
        Object action = StoryRingMenu.profileAction(RuntimeEnvironment.getApplication(), user);
        assertTrue("" + action, action instanceof Function1);
        assertNotNull(action.toString());
        assertEquals(action, action);
        assertEquals(List.of(), SmartRouter.OPENED);
        invoke(action);
        assertEquals(List.of("aweme://user/profile/6812345?sec_user_id=MS4w.LjAB%2Bx"), SmartRouter.OPENED);
        user.secUid = null;
        invoke(action);
        assertEquals("aweme://user/profile/6812345", SmartRouter.OPENED.get(1));
    }

    @SuppressWarnings("unchecked")
    private static void invoke(Object action) {
        ((Function1<Object, Object>) action).invoke("a dialog");
    }
}
