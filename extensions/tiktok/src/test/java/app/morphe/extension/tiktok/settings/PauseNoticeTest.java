/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.SettingsContextRule;

/** The notice on TikTok's first screen when a start runs paused without the reader asking. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PauseNoticeTest {
    private static final String WAY_BACK = "Turn it back on in Hushfeed settings";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private final List<String> toasts = Collections.synchronizedList(new ArrayList<>());

    @Before public void setUp() {
        StartupMessage.resetForTests();
        PauseNotice.resetForTests();
        ShadowAlertDialog.reset();
        Utils.setToastObserver(toasts::add);
    }

    @After public void tearDown() throws Exception {
        Utils.setToastObserver(null);
        StartupMessage.resetForTests();
        PauseNotice.resetForTests();
        Method reset = HushfeedPause.class.getDeclaredMethod("resetForTests");
        reset.setAccessible(true);
        reset.invoke(null);
    }

    /** HushfeedPause decides once per process; its test seam sets that answer. */
    private static void pauseFor(HushfeedPause.Reason why) throws Exception {
        Method pause = HushfeedPause.class.getDeclaredMethod("pauseForTests", HushfeedPause.Reason.class);
        pause.setAccessible(true);
        pause.invoke(null, why);
    }

    /** What the patched MainActivity.onCreate does, then the first frames. */
    private static ActivityController<StartupMessageTest.MainScreen> open() {
        ActivityController<StartupMessageTest.MainScreen> controller =
                Robolectric.buildActivity(StartupMessageTest.MainScreen.class).setup();
        Utils.setContext(controller.get());
        StartupMessage.onMainActivityCreate(controller.get());
        shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    @Test public void aCrashLoopStartSaysWhyAndTheWayBackOnce() throws Exception {
        pauseFor(HushfeedPause.Reason.CRASH_LOOP);
        try (ActivityController<StartupMessageTest.MainScreen> ignored = open()) {
            assertEquals(Arrays.asList("Hushfeed is paused: TikTok kept closing at start", WAY_BACK), toasts);
            assertNull("the notice is never a dialog", ShadowAlertDialog.getLatestAlertDialog());
        }
        // TikTok left and opened again in the same process is the same start.
        try (ActivityController<StartupMessageTest.MainScreen> ignored = open()) {
            assertEquals("the notice came back in the same start", 2, toasts.size());
        }
    }

    @Test public void theMarkerFileStartNamesTheFile() throws Exception {
        pauseFor(HushfeedPause.Reason.MARKER_FILE);
        try (ActivityController<StartupMessageTest.MainScreen> ignored = open()) {
            assertEquals(Arrays.asList("Hushfeed is paused by the hushfeed-safe-mode file", WAY_BACK), toasts);
        }
    }

    @Test public void thePauseSwitchAndAnUnpausedStartSayNothing() throws Exception {
        pauseFor(HushfeedPause.Reason.SWITCH);
        try (ActivityController<StartupMessageTest.MainScreen> ignored = open()) {
            assertEquals("the reader paused it and knows", Collections.emptyList(), toasts);
        }
        StartupMessage.resetForTests();
        pauseFor(HushfeedPause.Reason.NONE);
        try (ActivityController<StartupMessageTest.MainScreen> ignored = open()) {
            assertEquals(Collections.emptyList(), toasts);
        }
    }
}
