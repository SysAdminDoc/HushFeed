package app.morphe.extension.tiktok.live;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;
import android.os.Looper;
import app.morphe.extension.shared.Utils;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.download.LiveRecorder;
import app.morphe.extension.tiktok.live.TimedLiveService.Window;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 33, qualifiers = "en")
public class TimedLiveServiceTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private boolean previous;

    @Before public void before() {
        previous = SettingsStatus.liveControlsEnabled;
        SettingsStatus.liveControlsEnabled = true;
        Settings.RECORD_LIVE.save(true);
        SignedInUser.idForTests = "1234";
    }

    @After public void after() {
        SettingsStatus.liveControlsEnabled = previous;
        Settings.RECORD_LIVE.save(false);
        SignedInUser.idForTests = null;
    }

    private static Window window(String room) {
        return new Window("1234", "56789", new LiveRecorder.Target("https://example.invalid/secret",
                LiveRecorder.Transport.FLV, "creator", room, "hd"), 5, 15);
    }

    @Test public void delayedStartIsBoundedByBothClocksAndTheAccount() {
        long before = System.currentTimeMillis(), boot = SystemClock.elapsedRealtime();
        Window w = window("100");
        assertTrue(w.start >= before + 300000 && w.start <= System.currentTimeMillis() + 300000);
        assertTrue(w.elapsedStart >= boot + 300000 && w.elapsedStart <= SystemClock.elapsedRealtime() + 300000);
        long wall = w.start - 300000, elapsed = w.elapsedStart - 300000;
        assertFalse(w.ready(wall + 300000, elapsed + 299999));
        assertFalse(w.ready(wall + 299999, elapsed + 300000));
        assertTrue(w.ready(wall + 300000, elapsed + 300000));
        assertEquals(1, w.remaining(wall + 1199999, elapsed + 400000));
        assertEquals(0, w.remaining(wall - 10000, elapsed + 1200000));
        assertEquals(0, w.remaining(wall + 1200000, elapsed + 400000));
        assertTrue(w.matches("1234", "56789", "100"));
        assertFalse(w.matches("123", "56789", "100"));
        assertFalse(w.matches("1234", "4567", "100"));
        assertFalse(w.matches("1234", "56789", "101"));
        assertFalse(w.matches("1234", null, "100"));
    }

    private static void flush() throws Exception {
        Utils.awaitBackgroundTasksForTests();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void twoIndependentStopsIgnoreDuplicatesAndStaleIntents() throws Exception {
        var service = Robolectric.buildService(TimedLiveService.class).create();
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            Activity context = activity.get();
            TimedLiveService owner = service.get();
            Window first = window("111"), second = new Window("1234", "777",
                    new LiveRecorder.Target("https://example.invalid/second", LiveRecorder.Transport.FLV,
                            "secondHost", "222", "hd"), 5, 15);
            assertTrue(TimedLiveService.schedule(context, first, accepted -> assertTrue(accepted)));
            assertFalse(TimedLiveService.schedule(context, window("111"), accepted -> assertTrue(accepted)));
            assertTrue(TimedLiveService.schedule(context, second, accepted -> assertTrue(accepted)));
            assertFalse(TimedLiveService.schedule(context, window("333"), accepted -> assertTrue(accepted)));
            assertNull("no launch until the interruption record is on disk",
                    Shadows.shadowOf(context.getApplication()).getNextStartedService());
            flush();
            Intent begin = Shadows.shadowOf(context.getApplication()).getNextStartedService();
            assertNull(begin.getExtras());
            assertFalse(begin.toUri(0).contains("secret"));
            assertEquals(android.app.Service.START_NOT_STICKY, owner.onStartCommand(begin, 0, 1));
            var notification = Shadows.shadowOf(owner).getLastForegroundNotification();
            assertEquals(2, notification.actions.length);
            String text = notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString();
            assertTrue(text, text.contains("@creator") && text.contains("@secondHost"));
            Intent stop = Shadows.shadowOf(notification.actions[0].actionIntent).getSavedIntent();
            owner.onStartCommand(stop, 0, 2);
            assertFalse(TimedLiveService.active(first));
            assertTrue(TimedLiveService.active(second));
            Window later = window("111");
            assertTrue(TimedLiveService.schedule(context, later, accepted -> assertTrue(accepted)));
            flush();
            owner.onStartCommand(stop, 0, 3);
            assertTrue(TimedLiveService.active(later));
            SignedInUser.idForTests = "999";
            owner.onStartCommand(begin, 0, 4);
            assertFalse(TimedLiveService.active(second));
            assertFalse(TimedLiveService.active(later));
            String report = TimedLiveService.history(context);
            assertFalse(report.isEmpty());
            assertFalse(report.contains("creator"));
            assertFalse(report.contains("secret"));
            assertFalse(report.contains("56789"));
        } finally {
            service.destroy();
        }
    }

    @Test public void retiringServiceLeavesNewlyAdmittedJobsForItsReplacement() throws Exception {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            Activity context = activity.get();
            var old = Robolectric.buildService(TimedLiveService.class).create();
            old.get().onStartCommand(null, 0, 1);
            Window next = window("321");
            assertTrue(TimedLiveService.schedule(context, next, accepted -> assertTrue(accepted)));
            flush();
            // A previously dispatched Stop must never take ownership of a later admission.
            old.get().onStartCommand(new Intent().setAction("stop.retired"), 0, 2);
            old.destroy();
            assertTrue(TimedLiveService.active(next));
            var receiver = Robolectric.buildService(TimedLiveService.class).create();
            receiver.get().onStartCommand(new Intent(), 0, 2);
            receiver.destroy();
            assertFalse(TimedLiveService.active(next));
        }
    }

    @Test public void emptySegmentDoesNotEraseThePublishedFirstPart() throws Exception {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            Activity context = activity.get();
            var owner = Robolectric.buildService(TimedLiveService.class).create();
            Window job = window("222");
            assertTrue(TimedLiveService.schedule(context, job, accepted -> assertTrue(accepted)));
            flush();
            owner.get().onStartCommand(new Intent(), 0, 1);
            var result = LiveRecorder.Result.class.getDeclaredConstructor(LiveRecorder.Outcome.class,
                    LiveRecorder.End.class, long.class, String.class, Object.class, String.class);
            result.setAccessible(true);
            var completed = TimedLiveService.class.getDeclaredMethod("completed", Window.class, LiveRecorder.Result.class);
            completed.setAccessible(true);
            completed.invoke(owner.get(), job, result.newInstance(LiveRecorder.Outcome.SAVED_PARTIAL,
                    LiveRecorder.End.SIZE_LIMIT, 40000, "one.mp4", new Object(), null));
            assertTrue(TimedLiveService.active(job));
            completed.invoke(owner.get(), job, result.newInstance(LiveRecorder.Outcome.NOTHING_SAVED,
                    LiveRecorder.End.DISCONNECTED, 0, null, null, null));
            assertTrue(TimedLiveService.history(context).contains("Saved part of the LIVE"));
            owner.destroy();
        }
    }

    @Test public void interruptionLeavesAnOutcomeAndNeverRestartsTheStream() throws Exception {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            Activity context = activity.get();
            Window job = window("111");
            var service = Robolectric.buildService(TimedLiveService.class).create();
            assertTrue(TimedLiveService.schedule(context, job, accepted -> assertTrue(accepted)));
            flush();
            service.get().onStartCommand(new Intent(), 0, 1);
            service.destroy();
            assertFalse(TimedLiveService.active(job));
            assertTrue(TimedLiveService.history(context).contains("Interrupted"));
            var restarted = Robolectric.buildService(TimedLiveService.class).create();
            restarted.get().onStartCommand(null, 0, 1);
            assertNull(Shadows.shadowOf(restarted.get()).getLastForegroundNotification());
            restarted.destroy();
        }
    }
}
