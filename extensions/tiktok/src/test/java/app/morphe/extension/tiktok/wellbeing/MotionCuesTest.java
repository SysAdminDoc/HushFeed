package app.morphe.extension.tiktok.wellbeing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.view.View;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.settings.Settings;

import java.lang.reflect.Method;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.SensorEventBuilder;
import org.robolectric.shadows.ShadowSensor;
import org.robolectric.shadows.ShadowSensorManager;

/**
 * Vehicle motion cues (#651): dots that sway against the car's push, shown only with the switch
 * on, only while a TikTok screen is in front, and only once the phone feels a steady push.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MotionCuesTest {
    private static final long STEP = 20_000_000L;

    private ActivityController<Activity> owner;
    private Activity activity;
    private ShadowSensorManager sensors;

    @Before public void setUp() {
        MotionCues.resetForTests();
        owner = Robolectric.buildActivity(Activity.class).setup();
        activity = owner.get();
        Utils.setContext(activity);
        sensors = Shadows.shadowOf((SensorManager) activity.getSystemService(Context.SENSOR_SERVICE));
        sensors.addSensor(ShadowSensor.newInstance(Sensor.TYPE_LINEAR_ACCELERATION));
        MotionCues.onMainActivityCreate(activity);
    }

    @After public void tearDown() throws Exception {
        pause(HushfeedPause.Reason.NONE);
        Settings.VEHICLE_MOTION_CUES.resetToDefault();
        owner.pause().stop().destroy();
        MotionCues.resetForTests();
    }

    private static void pause(HushfeedPause.Reason why) throws Exception {
        Method pause = HushfeedPause.class.getDeclaredMethod("pauseForTests", HushfeedPause.Reason.class);
        pause.setAccessible(true);
        pause.invoke(null, why);
    }

    @Test public void offByDefaultAddsNothingAndLeavesTheSensorAlone() {
        assertFalse(Settings.VEHICLE_MOTION_CUES.defaultValue);
        owner.pause().resume();
        assertNull("dots went over the screen with the switch off", MotionCues.find(activity));
        assertTrue("the sensor was asked for with the switch off", sensors.getListeners().isEmpty());
    }

    @Test public void theSensorIsHeldOnlyWhileTikTokIsInFront() {
        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        MotionCues.Cues cues = MotionCues.find(activity);
        assertNotNull("no dots over the screen in front", cues);
        assertTrue(cues.listening());
        assertTrue(sensors.hasListener(cues));
        assertEquals("the dots take touches", false, cues.isClickable());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, cues.getImportantForAccessibility());

        owner.pause();
        assertFalse("the sensor stayed on after TikTok went to the back", sensors.hasListener(cues));
        assertNull("the dots stayed after TikTok went to the back", MotionCues.find(activity));

        owner.resume();
        assertNotNull(MotionCues.find(activity));
        Settings.VEHICLE_MOTION_CUES.save(false);
        owner.pause().resume();
        assertNull("the dots stayed after the switch went off", MotionCues.find(activity));
        assertTrue(sensors.getListeners().isEmpty());
    }

    @Test public void withNoSensorThatTakesOutGravityItUsesThePlainOne() {
        SensorManager manager = (SensorManager) activity.getSystemService(Context.SENSOR_SERVICE);
        sensors.removeSensor(manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION));
        sensors.addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER));
        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        MotionCues.Cues cues = MotionCues.find(activity);
        assertNotNull(cues);
        assertTrue(cues.listening());
        assertTrue(cues.model.raw);
    }

    @Test public void turningTheSwitchOffWhileViewingReleasesTheSensorAndDropsTheLastRide() {
        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        MotionCues.Cues cues = MotionCues.find(activity);
        assertNotNull(cues);
        long at = feed(cues.model, -2f, 0f, 0f, STEP, 2);
        assertEquals(1f, cues.model.alpha, 0.001f);

        Settings.VEHICLE_MOTION_CUES.save(false);
        SensorManager manager = (SensorManager) activity.getSystemService(Context.SENSOR_SERVICE);
        cues.onSensorChanged(SensorEventBuilder.newBuilder()
                .setSensor(manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION))
                .setValues(new float[]{-2f, 0f, 0f}).setTimestamp(at).build());
        assertFalse("still listening after switching off", sensors.hasListener(cues));
        assertNull(cues.model);
        assertNull(MotionCues.find(activity));

        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        MotionCues.Cues fresh = MotionCues.find(activity);
        assertNotNull(fresh);
        assertEquals(0f, fresh.model.alpha, 0f);
        assertEquals(0f, fresh.model.offsetX(), 0f);
    }

    @Test public void disablingWithoutAnotherReadingAlsoReleasesTheSensor() {
        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        MotionCues.Cues cues = MotionCues.find(activity);
        assertNotNull(cues);
        Settings.VEHICLE_MOTION_CUES.save(false);
        assertFalse(sensors.hasListener(cues));
        assertNull(MotionCues.find(activity));
    }

    @Test public void pausingHushfeedKeepsTheSavedChoiceAndRestartsFromRest() throws Exception {
        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        MotionCues.Cues cues = MotionCues.find(activity);
        assertNotNull(cues);
        feed(cues.model, -2f, 0f, 0f, STEP, 2);
        owner.pause();
        assertNull(cues.model);
        pause(HushfeedPause.Reason.SWITCH);
        owner.resume();
        assertNull(MotionCues.find(activity));
        assertTrue(sensors.getListeners().isEmpty());
        pause(HushfeedPause.Reason.NONE);
        owner.pause().resume();
        assertTrue(Settings.VEHICLE_MOTION_CUES.get());
        assertEquals(0f, MotionCues.find(activity).model.alpha, 0f);
    }

    @Test public void aTapAndItsAftershockNeverBringTheDotsIn() {
        MotionCues.Model model = new MotionCues.Model(false);
        long at = feed(model, 0f, 0f, 0f, STEP, 1);
        for (int i = 0; i < 100; i++, at += STEP) {
            float pulse = i < 4 ? 8f : i < 6 ? -4f : 0f;
            assertFalse("tap lit the dots at reading " + i, model.feed(pulse, 0f, 0f, at));
        }
    }

    @Test public void tippingThePhoneAndHoldingItStillIsNotAcceleration() {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, 0f, 9.81f, 0f, STEP, 1);
        for (int i = 1; i <= 200; i++, at += STEP) {
            double angle = Math.min(i, 50) * Math.PI / 150;
            float y = 9.81f * (float) Math.cos(angle);
            float z = 9.81f * (float) Math.sin(angle);
            assertFalse("tilt lit the dots at reading " + i, raw.feed(0f, y, z, at));
        }
        feed(raw, -2f, 9.81f * 0.5f, 8.496f, at, 2);
        assertEquals("missed acceleration after the tilt", 1f, raw.alpha, 0.001f);
        assertTrue(raw.offsetX() > 0f);
    }

    @Test public void aSmallInitialSidewaysOffsetDoesNotMaskASteadyPush() {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, -0.45f, 9.8f, 0f, STEP, 1);
        feed(raw, 0.55f, 9.8f, 0f, at, 3);
        assertEquals(1f, raw.alpha, 0.001f);
    }

    @Test public void aSteadyPushHasToLastAtBothFastAndSlowSensorRates() {
        for (long interval : new long[]{10_000_000L, 50_000_000L}) {
            MotionCues.Model model = new MotionCues.Model(false);
            for (long t = interval; t <= 1_500_000_000L; t += interval) {
                model.feed(0f, 0f, -2f, t);
                if (t <= 300_000_000L) assertEquals("showed too soon", 0f, model.alpha, 0f);
            }
            assertEquals("missed the sustained push", 1f, model.alpha, 0.001f);
            assertTrue(model.offsetY() > 0.5f);
        }
    }

    @Test public void aLateTapCannotCompleteAPushThatStoppedShort() {
        MotionCues.Model model = new MotionCues.Model(false);
        for (int i = 0; i < 20; i++) assertFalse(model.feed(3f, 0f, 0f, i * STEP));
        assertFalse(model.feed(3f, 0f, 0f, 19 * STEP + 400_000_000L));
        for (int i = 40; i < 140; i++) assertFalse(model.feed(0f, 0f, 0f, i * STEP));
    }

    @Test public void aLongGapCannotCarryMovementIntoTheNextReading() {
        MotionCues.Model model = new MotionCues.Model(false);
        long at = feed(model, -2f, 0f, 0f, STEP, 2);
        assertEquals(1f, model.alpha, 0.001f);
        assertTrue("the previous frame needs clearing", model.feed(0f, 0f, 0f, at + 12_000_000_000L));
        assertEquals(0f, model.alpha, 0f);
        assertEquals(0f, model.offsetX(), 0f);
    }

    @Test public void gentleSustainedTurnsStillShowOnThePlainAccelerometer() {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, 0f, 9.81f, 0f, STEP, 1);
        feed(raw, 1f, 9.81f, 0f, at, 2);
        assertEquals("missed a gentle turn", 1f, raw.alpha, 0.001f);
        assertTrue(raw.offsetX() < 0f);
    }

    @Test public void aGradualTurnStillShowsOnThePlainAccelerometer() {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, 0f, 9.81f, 0f, STEP, 1);
        for (int i = 1; i <= 4; i++, at += STEP) raw.feed(i * 0.25f, 9.81f, 0f, at);
        feed(raw, 1f, 9.81f, 0f, at, 2);
        assertEquals("missed a gradual turn", 1f, raw.alpha, 0.001f);
        assertTrue(raw.offsetX() < 0f);
    }

    @Test public void aFirstImpactDoesNotSetTheRestingDirection() {
        MotionCues.Model raw = new MotionCues.Model(true);
        assertFalse(raw.feed(10f, 9.81f, 0f, 0L));
        for (int i = 1; i <= 150; i++) assertFalse(raw.feed(0f, 9.81f, 0f, i * STEP));
        raw = new MotionCues.Model(true);
        assertFalse(raw.feed(2.1f, 9.81f, 0f, 0L));
        assertFalse(raw.feed(2f, 9.81f, 0f, STEP));
        for (int i = 1; i <= 150; i++) assertFalse(raw.feed(0f, 9.81f, 0f, i * STEP));
    }

    @Test public void easingIntoATurnFromASlightAngle() {
        startAt(-0.2f, 9.808f);
        startAt(-0.45f, 9.80f);
        startAt(-0.48f, 9.80f);
        startAt(-0.56f, 9.80f);
    }

    private static void startAt(float x, float y) {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, x, y, 0f, STEP, 1);
        for (int i = 1; i <= 75; i++, at += STEP) raw.feed(x + i / 75f, y, 0f, at);
        feed(raw, x + 1f, y, 0f, at, 3);
        assertEquals(1f, raw.alpha, 0.001f);
        assertTrue(raw.offsetX() < 0f);
    }

    @Test public void anIsolatedSideImpactCannotCauseAFalseReturnTrip() {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, 0f, 9.81f, 0f, STEP, 1) - STEP + 400_000_000L;
        assertFalse(raw.feed(24f, 9.81f, 0f, at));
        for (int i = 1; i <= 150; i++) assertFalse(raw.feed(0f, 9.81f, 0f, at + i * STEP));
    }

    @Test public void easingIntoATurnAtDifferentRestingStrengths() {
        for (float gravity : new float[]{9.81f, 9.78f}) {
            MotionCues.Model raw = new MotionCues.Model(true);
            long at = feed(raw, 0f, gravity, 0f, STEP, 1);
            for (int i = 1; i <= 75; i++, at += STEP) raw.feed(i / 75f, gravity, 0f, at);
            feed(raw, 1f, gravity, 0f, at, 3);
            assertEquals("missed a turn at " + gravity, 1f, raw.alpha, 0.001f);
            assertTrue(raw.offsetX() < 0f);
        }
    }

    @Test public void aSmallTapDuringCalibrationDoesNotSpoilTheNextTilt() {
        startup(9.91f);
        startup(9.82f);
        startup(9.85f);
    }

    private static void startup(float peak) {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = STEP;
        for (int i = 1; i <= 50; i++, at += STEP) raw.feed(0f, i == 13 || i == 14 ? peak : 9.81f, 0f, at);
        for (int i = 1; i <= 200; i++, at += STEP) {
            double angle = Math.min(i, 50) * Math.PI / 150;
            assertFalse(raw.feed(0f, 9.81f * (float) Math.cos(angle),
                    9.81f * (float) Math.sin(angle), at));
        }
    }

    @Test public void aTapWhileSettlingAfterATiltDoesNotShowAMovingCar() {
        tapAfterTilt(12f, 0f, 400_000_000L, 2);
        tapAfterTilt(0f, 0.9f, 400_000_000L, 2);
        tapAfterTilt(0f, 0.375f, STEP, 4);
        tapAfterTilt(0f, 0.18f, 100_000_000L, 4);
    }

    private static void tapAfterTilt(float dx, float dz, long delay, int samples) {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, 0f, 9.81f, 0f, STEP, 1);
        for (int i = 1; i <= 50; i++, at += STEP) {
            double angle = i * Math.PI / 150;
            raw.feed(0f, 9.81f * (float) Math.cos(angle), 9.81f * (float) Math.sin(angle), at);
        }
        at = feed(raw, 0f, 4.905f, 8.496f, at, 1) - STEP + delay;
        for (int i = 0; i <= 150; i++) {
            assertFalse(raw.feed(i < samples ? dx : 0f, 4.905f,
                    8.496f + (i < samples ? dz : 0f), at + i * STEP));
        }
    }

    @Test public void aShortImpactAcrossSeveralReadingsCannotSetGravity() {
        for (long interval : new long[]{STEP, 5_000_000L}) {
            MotionCues.Model raw = new MotionCues.Model(true);
            long at = feed(raw, 0f, 9.81f, 0f, STEP, 1) - STEP + 400_000_000L;
            long end = at + 40_000_000L;
            for (; at < end; at += interval) assertFalse(raw.feed(0f, 60f, -50f, at));
            for (int i = 0; i <= 200; i++) assertFalse(raw.feed(0f, 9.81f, 0f, at + i * STEP));
        }
    }

    @Test public void aLateTapDoesNotDistortTheGravityEstimate() {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, 0f, 9.81f, 0f, STEP, 1) - STEP + 400_000_000L;
        assertFalse(raw.feed(0f, 18f, 0f, at));
        for (int i = 1; i <= 150; i++) {
            assertFalse("false motion after a delayed tap at reading " + i,
                    raw.feed(0f, 9.81f, 0f, at + i * STEP));
        }
    }

    @Test public void oneLateReadingCannotProveASustainedPush() {
        MotionCues.Model model = new MotionCues.Model(false);
        model.feed(0f, 0f, 0f, 0L);
        assertFalse("a single reading lit the dots", model.feed(2f, 0f, 0f, 400_000_000L));
        assertEquals(0f, model.alpha, 0f);
    }

    @Test public void aTapAfterAGapDoesNotBecomeTheNewGravity() {
        MotionCues.Model raw = new MotionCues.Model(true);
        long at = feed(raw, 0f, 9.81f, 0f, STEP, 1) + 12_000_000_000L;
        assertFalse(raw.feed(0f, 14f, 0f, at));
        for (int i = 1; i <= 150; i++) {
            assertFalse("false motion after the tap at reading " + i,
                    raw.feed(0f, 9.81f, 0f, at + i * STEP));
        }
    }

    @Test public void aLeftTurnSwaysTheDotsRightAndSpeedingUpSwaysThemDown() {
        MotionCues.Model turn = new MotionCues.Model(false);
        long at = feed(turn, -2f, 0f, 0f, STEP, 3);
        assertEquals(1f, turn.alpha, 0.001f);
        assertTrue("a left turn didn't move the dots right: " + turn.offsetX(), turn.offsetX() > 0.5f);
        assertEquals(0f, turn.offsetY(), 0.01f);

        MotionCues.Model faster = new MotionCues.Model(false);
        feed(faster, 0f, 0f, -2f, STEP, 3);
        assertTrue("speeding up didn't move the dots down: " + faster.offsetY(), faster.offsetY() > 0.5f);

        MotionCues.Model hard = new MotionCues.Model(false);
        feed(hard, 9f, 0f, 9f, STEP, 3);
        assertEquals("a hard push sways the dots past their reach", -1f, hard.offsetX(), 0f);
        assertEquals(-1f, hard.offsetY(), 0f);
        assertTrue(at > 0);
    }

    @Test public void tenCalmSecondsFadeTheDotsOut() {
        MotionCues.Model model = new MotionCues.Model(false);
        long at = feed(model, -2f, 0f, 0f, STEP, 2);
        assertEquals(1f, model.alpha, 0.001f);
        at = feed(model, 0f, 0f, 0f, at, 8);
        assertEquals("the dots went before ten calm seconds", 1f, model.alpha, 0.001f);
        feed(model, 0f, 0f, 0f, at, 4);
        assertEquals(0f, model.alpha, 0f);
    }

    @Test public void stepsAndARestingPhoneShowNothing() {
        MotionCues.Model walking = new MotionCues.Model(false);
        long at = STEP;
        for (int i = 0; i < 500; i++, at += STEP) {
            float bob = (float) (2 * Math.sin(2 * Math.PI * 2 * i * 0.02));
            walking.feed(0f, bob, bob * 0.5f, at);
        }
        assertEquals("steps brought the dots in", 0f, walking.alpha, 0f);

        MotionCues.Model resting = new MotionCues.Model(true);
        feed(resting, 0f, 9.81f, 0.4f, STEP, 10);
        assertEquals("gravity alone brought the dots in", 0f, resting.alpha, 0f);
    }

    /** Feeds one reading every 20 ms for {@code seconds}, from {@code at}, and returns the next time. */
    private static long feed(MotionCues.Model model, float x, float y, float z, long at, int seconds) {
        for (int i = 0; i < seconds * 50; i++, at += STEP) model.feed(x, y, z, at);
        return at;
    }
}
