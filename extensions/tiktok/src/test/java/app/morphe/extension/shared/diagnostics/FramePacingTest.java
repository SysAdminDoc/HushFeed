/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.shared.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.shared.GlobalLayoutHook;
import app.morphe.extension.tiktok.SettingsContextRule;

/** The frame counts a feed capture takes of the main screen, and that nothing listens outside one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FramePacingTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** A listener of Hushfeed's own, as the window would hold one. */
    static final class OwnListener implements ViewTreeObserver.OnPreDrawListener {
        @Override public boolean onPreDraw() {
            return true;
        }
    }

    @After public void tearDown() {
        FramePacing.resetForTests();
    }

    @Test public void eachFrameCountsInEveryLineItRanPast() {
        FramePacing.Stats stats = new FramePacing.Stats();
        stats.add(10_000_000L);
        // 16.7 ms itself is on time; a nanosecond more is late.
        stats.add(16_700_000L);
        stats.add(16_700_001L);
        stats.add(34_000_000L);
        stats.add(101_000_000L);
        stats.missed(2);
        stats.missed(-1);

        assertEquals(Arrays.asList(
                "frames: 5 in 3 s",
                "frames_over_8.3ms: 5 (100.0%)",
                "frames_over_16.7ms: 3 (60.0%)",
                "frames_over_33ms: 2 (40.0%)",
                "frames_over_100ms: 1 (20.0%)",
                "frames_not_reported: 2"), stats.lines(3, false));
        assertEquals("1 (33.3%)", FramePacing.share(1, 3));
        assertEquals("0 (-)", FramePacing.share(0, 0));
    }

    @Test public void framesAreHeldToTheirOwnDeadlineWhereAndroidGivesOne() {
        // Android 12 and up, at 120 Hz: an 8.3 ms deadline, and the window's first frame left out.
        FramePacing.Stats stats = new FramePacing.Stats();
        stats.add(9_000_000L);
        stats.stages(9_000_000L, 3_000_000L, 1_000_000L, 2_000_000L, 4_000_000L, 8_300_000L, false);
        stats.add(8_000_000L);
        stats.stages(8_000_000L, 3_000_000L, 1_000_000L, 2_000_000L, 2_000_000L, 8_300_000L, false);
        stats.add(30_000_000L);
        stats.stages(30_000_000L, 20_000_000L, 1_000_000L, 2_000_000L, 0L, 8_300_000L, true);
        List<String> lines = stats.lines(1, false);
        assertTrue(lines.toString(), lines.contains("frames_over_their_deadline: 1 (50.0%), first draws left out: 1"));
        assertTrue(lines.toString(), lines.contains(
                "frame_stage_avg_ms: main thread 8.7, draw 1.0, render thread 2.0, gpu 2.0 (stages overlap)"));

        // Below Android 12 there's no deadline or GPU time, so only the fixed lines count.
        FramePacing.Stats older = new FramePacing.Stats();
        older.add(20_000_000L);
        older.stages(20_000_000L, 5_000_000L, 1_000_000L, 2_000_000L, -1L, -1L, false);
        List<String> old = older.lines(1, false);
        assertTrue(old.contains("frames_over_16.7ms: 1 (100.0%)"));
        assertFalse(old.toString(), old.toString().contains("deadline"));
        assertTrue(old.toString(), old.contains("frame_stage_avg_ms: main thread 5.0, draw 1.0, render thread 2.0 (stages overlap)"));
    }

    @Test public void nothingListensOutsideACapture() {
        assertFalse(FramePacing.isListening());
        FramePacing.start(null);
        assertFalse("there was no main screen to listen to", FramePacing.isListening());
        assertEquals(Collections.singletonList(
                "frames: none, the main screen wasn't open when the capture started"), FramePacing.current());
        FramePacing.stop();
        assertFalse(FramePacing.isListening());
    }

    @Test public void aCaptureListensToTheMainScreenUntilItStopsAndNamesHushfeedsListeners() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            ViewTreeObserver observer = activity.getWindow().getDecorView().getViewTreeObserver();
            OwnListener own = new OwnListener();
            observer.addOnPreDrawListener(own);
            observer.addOnPreDrawListener(new OwnListener());

            FramePacing.start(activity);
            assertTrue(FramePacing.isListening());
            List<String> lines = FramePacing.stop();
            assertFalse("the listener stayed on after the capture", FramePacing.isListening());

            assertTrue(String.join("\n", lines), lines.get(0).startsWith("frames: 0 in "));
            assertTrue(lines.contains("hushfeed_predraw_listeners: shared.diagnostics.FramePacingTest x2"));
            assertTrue(lines.contains("hushfeed_layout_listeners: none"));
            assertEquals("a stopped capture's lines stay for the report", lines, FramePacing.current());
            observer.removeOnPreDrawListener(own);
        }
    }

    @Test @Config(sdk = 29)
    public void aCaptureSaysHowHotThePhoneGotAndLeavesOutWhatItCantRead() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            android.os.PowerManager power = activity.getSystemService(android.os.PowerManager.class);
            org.robolectric.Shadows.shadowOf(power).setCurrentThermalStatus(1);
            FramePacing.start(activity);
            org.robolectric.Shadows.shadowOf(power).setCurrentThermalStatus(3);
            String lines = String.join("\n", FramePacing.stop());
            assertTrue(lines, lines.contains("heat_level: 1 at the start, 3 at the end"));
            assertFalse("no battery gauge answered: " + lines, lines.contains("battery_current"));
        }
        assertEquals(Arrays.asList(
                "processor_time_ms: 4500 in 3000 ms, 150% of one core",
                "battery_current: -350000 at the start, -900000 at the end"
                        + " (microamps on most phones, below 0 draining)"),
                FramePacing.Load.lines(
                        new FramePacing.Load(1_000, 500, FramePacing.Load.UNKNOWN, -350_000),
                        new FramePacing.Load(4_000, 5_000, FramePacing.Load.UNKNOWN, -900_000)));
    }

    @Test @Config(sdk = 23)
    public void belowAndroid7TheSectionSaysThereIsNoFrameData() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup()) {
            FramePacing.start(controller.get());
            assertFalse(FramePacing.isListening());
            assertEquals(Collections.singletonList("frames: not available below Android 7 (API 24)"),
                    FramePacing.current());
        }
    }

    @Test public void sharedLayoutHooksAreNamedAndTimedPerFeatureOnlyDuringACapture() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            activity.setContentView(root);
            int[] calls = new int[1];
            GlobalLayoutHook hook = new GlobalLayoutHook();
            hook.install(root, () -> calls[0]++);
            ViewTreeObserver observer = activity.getWindow().getDecorView().getViewTreeObserver();

            observer.dispatchOnGlobalLayout();
            assertEquals(1, calls[0]);
            assertFalse("nothing is timed outside a capture", FramePacing.timing());

            FramePacing.start(activity);
            assertTrue(FramePacing.timing());
            observer.dispatchOnGlobalLayout();
            observer.dispatchOnGlobalLayout();
            List<String> lines = FramePacing.stop();
            assertFalse("timing ends with the capture", FramePacing.timing());
            assertEquals(3, calls[0]);

            String all = String.join("\n", lines);
            assertTrue(all, lines.contains("hushfeed_layout_listeners: shared.diagnostics.FramePacingTest"));
            assertTrue(all, all.contains("hushfeed_layout_time: shared.diagnostics.FramePacingTest 2 calls "));
            assertTrue(all, all.contains("frames_over_8.3ms: "));
            assertFalse("the hook is named after its feature", all.contains("GlobalLayoutHook"));
            hook.detach();
        }
    }

    @Test public void aTimedPreDrawListenerIsReportedApartFromLayoutUnderItsFeature() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            int[] calls = new int[1];
            ViewTreeObserver.OnPreDrawListener timed = new FramePacing.TimedPreDraw(() -> {
                calls[0]++;
                return false;
            });
            assertFalse("the listener's answer is kept", timed.onPreDraw());

            FramePacing.start(activity);
            timed.onPreDraw();
            timed.onPreDraw();
            List<String> lines = FramePacing.stop();
            assertEquals(3, calls[0]);

            String all = String.join("\n", lines);
            assertTrue(all, all.contains("shared.diagnostics.FramePacingTest.preDraw 2 calls "));
            assertEquals(Arrays.asList("shared.diagnostics.FramePacingTest"),
                    FramePacing.ownNames(Arrays.asList(timed)));
        }
    }

    @Test public void onlyHushfeedsOwnListenersAreNamed() {
        Runnable lambda = () -> { };
        assertEquals(Arrays.asList("shared.diagnostics.FramePacingTest x3"), FramePacing.ownNames(
                Arrays.asList(new OwnListener(), new Object(), lambda, null, new OwnListener())));
    }
}
