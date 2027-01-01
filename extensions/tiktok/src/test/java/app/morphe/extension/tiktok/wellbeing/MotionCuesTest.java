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
import java.util.Arrays;
import java.util.Random;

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
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSensorManager;
import org.robolectric.shadows.ShadowToast;

/**
 * Vehicle motion cues (#651): dots that sway against the car's push, shown only with the switch
 * on, only while a TikTok screen is in front, and only for a push no hand could give (#815, #870).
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
        Settings.MOTION_CUES_EXPLAINED.resetToDefault();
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

    /**
     * #815, a TECNO Spark Go: with no gyroscope the sensor that takes gravity out only averages the
     * plain one, and a tilt reads as seconds of pushing.
     */
    @Test public void withNoGyroscopeItReadsThePlainAccelerometer() {
        sensors.addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER));
        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        assertTrue(MotionCues.find(activity).model.raw);

        sensors.addSensor(ShadowSensor.newInstance(Sensor.TYPE_GYROSCOPE));
        owner.pause().resume();
        assertFalse(MotionCues.find(activity).model.raw);
    }

    /** #870: whoever sees the dots for the first time reads what they are, once. */
    @Test public void theFirstDotsSayWhatTheyAre() {
        ShadowToast.reset();
        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        long at = sense(0f, STEP, 1);
        assertEquals("said it with nothing on the screen", 0, ShadowToast.shownToastCount());
        at = sense(-2f, at, 3);
        ShadowLooper.idleMainLooper();
        assertEquals(2, ShadowToast.shownToastCount());
        assertTrue(ShadowToast.showedToast("These dots are Vehicle motion cues"));
        assertEquals("Turn them off in Hushfeed settings > App", ShadowToast.getTextOfLatestToast());

        at = sense(0f, at, 12);
        assertEquals(0f, MotionCues.find(activity).model.alpha, 0f);
        sense(2f, at, 3);
        ShadowLooper.idleMainLooper();
        assertEquals("said it again", 2, ShadowToast.shownToastCount());
    }

    private long sense(float x, long at, int seconds) {
        SensorManager manager = (SensorManager) activity.getSystemService(Context.SENSOR_SERVICE);
        Sensor sensor = manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        for (int i = 0; i < seconds * 50; i++, at += STEP) {
            MotionCues.find(activity).onSensorChanged(SensorEventBuilder.newBuilder()
                    .setSensor(sensor).setValues(new float[]{x, 0f, 0f}).setTimestamp(at).build());
        }
        return at;
    }

    @Test public void turningTheSwitchOffWhileViewingReleasesTheSensorAndDropsTheLastRide() {
        Settings.VEHICLE_MOTION_CUES.save(true);
        owner.pause().resume();
        MotionCues.Cues cues = MotionCues.find(activity);
        assertNotNull(cues);
        long at = feed(cues.model, 0f, 0f, 0f, STEP, 1);
        at = feed(cues.model, -2f, 0f, 0f, at, 3);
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

    /**
     * #815, #870: dots came and went for readers who weren't in a car. Half a metre up, down or
     * across, slowly or in a flick, is as far as a hand takes a phone in one go.
     */
    @Test public void movingThePhoneByHandShowsNothing() {
        for (boolean raw : new boolean[]{false, true}) {
            for (float seconds : new float[]{0.3f, 0.6f, 0.9f, 1.2f, 1.6f, 2f}) {
                for (int way = 0; way < 6; way++) {
                    MotionCues.Model model = new MotionCues.Model(raw);
                    Random noise = new Random(way);
                    long at = rest(model, noise, 0f, 6.94f, 6.94f, STEP, 2f);
                    float peak = 0.5f * 2f * (float) Math.PI / (seconds * seconds) * (way % 2 == 0 ? 1 : -1);
                    int readings = Math.round(seconds * 50);
                    for (int again = 0; again < 5; again++) {
                        for (int i = 0; i < readings; i++, at += STEP) {
                            float push = peak * (float) Math.sin(2 * Math.PI * i / readings);
                            read(model, noise, way / 2 == 0 ? push : 0f, way / 2 == 1 ? push : 0f,
                                    way / 2 == 2 ? push : 0f, 0f, 6.94f, 6.94f, at);
                            assertEquals("half a metre in " + seconds + " s, way " + way + ", raw " + raw
                                    + ", lit the dots", 0f, model.alpha, 0f);
                        }
                        at = rest(model, noise, 0f, 6.94f, 6.94f, at, 1f);
                        assertEquals("raw " + raw, 0f, model.alpha, 0f);
                    }
                }
            }
        }
    }

    /** #815: a phone with no gyroscope turned in the hand, on sensors a little off on each side. */
    @Test public void turningAPhoneWithNoGyroscopeShowsNothing() {
        float[][] poses = {{0f, 9.81f, 0f}, {0f, 6.94f, 6.94f}, {0f, 0f, 9.81f}, {6.94f, 6.94f, 0f},
                {-9.81f, 0f, 0f}, {0f, 9.2f, 3.4f}, {2.5f, 8.9f, 3.3f}};
        float[] error = {0.2f, -0.15f, 0.25f};
        for (float seconds : new float[]{0.3f, 1f, 3f}) {
            for (float[] from : poses) {
                for (float[] to : poses) {
                    MotionCues.Model model = new MotionCues.Model(true);
                    Random noise = new Random(7);
                    long at = rest(model, noise, from[0] + error[0], from[1] + error[1], from[2] + error[2], STEP, 2f);
                    int readings = Math.round(seconds * 50);
                    for (int i = 0; i < readings; i++, at += STEP) {
                        float t = (float) i / readings;
                        float x = from[0] + (to[0] - from[0]) * t;
                        float y = from[1] + (to[1] - from[1]) * t;
                        float z = from[2] + (to[2] - from[2]) * t;
                        // A turn keeps gravity's strength all the way.
                        float scale = 9.81f / (float) Math.max(1f, Math.sqrt(x * x + y * y + z * z));
                        read(model, noise, 0f, 0f, 0f, x * scale + error[0], y * scale + error[1], z * scale + error[2], at);
                    }
                    rest(model, noise, to[0] + error[0], to[1] + error[1], to[2] + error[2], at, 15f);
                    assertEquals("a turn in " + seconds + " s from " + Arrays.toString(from) + " to "
                            + Arrays.toString(to) + " lit the dots", 0f, model.alpha, 0f);
                }
            }
        }
    }

    /** A sensor that rests off zero pushes forever and mustn't light the dots, nor hide a real push. */
    @Test public void aSensorThatRestsOffZeroShowsOnlyRealPushes() {
        for (float off : new float[]{0.3f, 0.6f, 0.9f}) {
            MotionCues.Model model = new MotionCues.Model(false);
            long at = feed(model, off, 0f, off / 2, STEP, 60);
            assertEquals("resting " + off + " off zero lit the dots", 0f, model.alpha, 0f);
            feed(model, off - 2f, 0f, off / 2, at, 4);
            assertEquals("missed a turn resting " + off + " off zero", 1f, model.alpha, 0.001f);
        }
    }

    /** Pulling away, braking and turning as a car does, over a rough road. */
    @Test public void aCarsOwnPushesShowOnARoughRoad() {
        for (boolean raw : new boolean[]{false, true}) {
            // A phone held at 45 degrees, facing back: ahead is up the screen and out of its back.
            float[][] pushes = {{0f, 1.9f, -1.9f}, {0f, -1.9f, 1.9f}, {-2.7f, 0f, 0f}, {2.7f, 0f, 0f}};
            for (float[] push : pushes) {
                MotionCues.Model model = new MotionCues.Model(raw);
                Random road = new Random(3);
                long at = rest(model, road, 0f, 6.94f, 6.94f, STEP, 2f);
                for (int i = 0; i < 200; i++, at += STEP) {
                    float ramp = Math.min(1f, i / 35f);
                    float shake = 0.4f;
                    read(model, road, push[0] * ramp + shake * (float) road.nextGaussian(),
                            push[1] * ramp + shake * (float) road.nextGaussian(),
                            push[2] * ramp + shake * (float) road.nextGaussian(), 0f, 6.94f, 6.94f, at);
                }
                assertEquals("missed " + Arrays.toString(push) + ", raw " + raw, 1f, model.alpha, 0.001f);
                assertTrue(push[0] == 0f || model.offsetX() * push[0] < 0f);
                assertTrue(push[1] == 0f || model.offsetY() * push[1] > 0f);
            }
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
        feed(raw, -2.7f, 9.81f * 0.5f, 8.496f, at, 4);
        assertEquals("missed acceleration after the tilt", 1f, raw.alpha, 0.001f);
        assertTrue(raw.offsetX() > 0f);
    }

    @Test public void aPushHasToLastAtBothFastAndSlowSensorRates() {
        for (long interval : new long[]{10_000_000L, 50_000_000L}) {
            MotionCues.Model model = new MotionCues.Model(false);
            long at = interval;
            for (; at <= 1_000_000_000L; at += interval) model.feed(0f, 0f, 0f, at);
            for (long end = at + 3_000_000_000L, start = at; at <= end; at += interval) {
                model.feed(0f, 0f, -2f, at);
                if (at - start <= 1_400_000_000L) assertEquals("showed too soon", 0f, model.alpha, 0f);
            }
            assertEquals("missed the sustained push", 1f, model.alpha, 0.001f);
            assertTrue(model.offsetY() > 0.5f);
        }
    }

    @Test public void aLateTapCannotCompleteAPushThatStoppedShort() {
        MotionCues.Model model = new MotionCues.Model(false);
        long at = feed(model, 0f, 0f, 0f, STEP, 1);
        for (int i = 0; i < 60; i++, at += STEP) assertFalse(model.feed(3f, 0f, 0f, at));
        at += 400_000_000L;
        assertFalse(model.feed(3f, 0f, 0f, at));
        for (int i = 1; i < 100; i++) assertFalse(model.feed(0f, 0f, 0f, at + i * STEP));
    }

    @Test public void aLongGapCannotCarryMovementIntoTheNextReading() {
        MotionCues.Model model = new MotionCues.Model(false);
        long at = feed(model, 0f, 0f, 0f, STEP, 1);
        at = feed(model, -2f, 0f, 0f, at, 4);
        assertEquals(1f, model.alpha, 0.001f);
        assertTrue("the previous frame needs clearing", model.feed(0f, 0f, 0f, at + 12_000_000_000L));
        assertEquals(0f, model.alpha, 0f);
        assertEquals(0f, model.offsetX(), 0f);
    }

    @Test public void easingIntoATurnOnThePlainAccelerometer() {
        for (float leaning : new float[]{0f, -0.2f, -0.56f}) {
            for (float gravity : new float[]{9.81f, 9.78f}) {
                MotionCues.Model raw = new MotionCues.Model(true);
                long at = feed(raw, leaning, gravity, 0f, STEP, 1);
                for (int i = 1; i <= 50; i++, at += STEP) raw.feed(leaning + 2.7f * i / 50f, gravity, 0f, at);
                feed(raw, leaning + 2.7f, gravity, 0f, at, 3);
                assertEquals("missed a turn leaning " + leaning, 1f, raw.alpha, 0.001f);
                assertTrue(raw.offsetX() < 0f);
            }
        }
    }

    @Test public void aKnockIsNeverTakenForGravityOrACar() {
        // At the start, while settling, after a gap and long after, in one reading or several.
        float[][] knocks = {{24f, 9.81f, 0f}, {0f, 18f, 0f}, {0f, 60f, -50f}, {2.1f, 9.81f, 0f}, {0f, 9.91f, 0f}};
        for (float[] knock : knocks) {
            for (int when : new int[]{0, 5, 12, 60, 200}) {
                for (int readings : new int[]{1, 2, 4}) {
                    for (long gap : new long[]{0L, 400_000_000L, 12_000_000_000L}) {
                        MotionCues.Model raw = new MotionCues.Model(true);
                        long at = STEP;
                        for (int i = 0; i < when; i++, at += STEP) assertFalse(raw.feed(0f, 9.81f, 0f, at));
                        at += gap;
                        for (int i = 0; i < readings; i++, at += STEP) assertFalse(raw.feed(knock[0], knock[1], knock[2], at));
                        for (int i = 0; i < 250; i++, at += STEP) {
                            assertFalse(Arrays.toString(knock) + " after " + when + " readings", raw.feed(0f, 9.81f, 0f, at));
                        }
                    }
                }
            }
        }
    }

    @Test public void oneLateReadingCannotProveASustainedPush() {
        MotionCues.Model model = new MotionCues.Model(false);
        model.feed(0f, 0f, 0f, 0L);
        assertFalse("a single reading lit the dots", model.feed(2f, 0f, 0f, 400_000_000L));
        assertEquals(0f, model.alpha, 0f);
    }

    @Test public void aLeftTurnSwaysTheDotsRightAndSpeedingUpSwaysThemDown() {
        MotionCues.Model turn = new MotionCues.Model(false);
        feed(turn, -2f, 0f, 0f, feed(turn, 0f, 0f, 0f, STEP, 1), 3);
        assertEquals(1f, turn.alpha, 0.001f);
        assertTrue("a left turn didn't move the dots right: " + turn.offsetX(), turn.offsetX() > 0.5f);
        assertEquals(0f, turn.offsetY(), 0.01f);

        MotionCues.Model faster = new MotionCues.Model(false);
        feed(faster, 0f, 0f, -2f, feed(faster, 0f, 0f, 0f, STEP, 1), 3);
        assertTrue("speeding up didn't move the dots down: " + faster.offsetY(), faster.offsetY() > 0.5f);

        MotionCues.Model hard = new MotionCues.Model(false);
        feed(hard, 9f, 0f, 9f, STEP, 3);
        assertEquals("a hard push sways the dots past their reach", -1f, hard.offsetX(), 0f);
        assertEquals(-1f, hard.offsetY(), 0f);
    }

    @Test public void tenCalmSecondsFadeTheDotsOut() {
        MotionCues.Model model = new MotionCues.Model(false);
        long at = feed(model, 0f, 0f, 0f, STEP, 1);
        at = feed(model, -2f, 0f, 0f, at, 4);
        assertEquals(1f, model.alpha, 0.001f);
        at = feed(model, 0f, 0f, 0f, at, 8);
        assertEquals("the dots went before ten calm seconds", 1f, model.alpha, 0.001f);
        feed(model, 0f, 0f, 0f, at, 4);
        assertEquals(0f, model.alpha, 0f);
    }

    @Test public void stepsAndARestingPhoneShowNothing() {
        for (boolean raw : new boolean[]{false, true}) {
            MotionCues.Model walking = new MotionCues.Model(raw);
            Random noise = new Random(1);
            long at = rest(walking, noise, 0f, 9.81f, 0f, STEP, 2f);
            for (int i = 0; i < 1500; i++, at += STEP) {
                float bob = (float) (2 * Math.sin(2 * Math.PI * 2 * i * 0.02));
                read(walking, noise, bob * 0.3f, bob, bob * 0.5f, 0f, 9.81f, 0f, at);
                assertEquals("steps brought the dots in, raw " + raw, 0f, walking.alpha, 0f);
            }
        }
        MotionCues.Model resting = new MotionCues.Model(true);
        feed(resting, 0f, 9.81f, 0.4f, STEP, 10);
        assertEquals("gravity alone brought the dots in", 0f, resting.alpha, 0f);
    }

    /** One reading of a push on a phone held at (gx, gy, gz), with a real sensor's noise on it. */
    private static void read(MotionCues.Model model, Random noise, float x, float y, float z,
                             float gx, float gy, float gz, long at) {
        float n = 0.04f;
        if (model.raw) {
            x += gx;
            y += gy;
            z += gz;
        }
        model.feed(x + n * (float) noise.nextGaussian(), y + n * (float) noise.nextGaussian(),
                z + n * (float) noise.nextGaussian(), at);
    }

    private static long rest(MotionCues.Model model, Random noise, float gx, float gy, float gz, long at, float seconds) {
        for (int i = 0; i < seconds * 50; i++, at += STEP) read(model, noise, 0f, 0f, 0f, gx, gy, gz, at);
        return at;
    }

    /** Feeds one reading every 20 ms for {@code seconds}, from {@code at}, and returns the next time. */
    private static long feed(MotionCues.Model model, float x, float y, float z, long at, int seconds) {
        for (int i = 0; i < seconds * 50; i++, at += STEP) model.feed(x, y, z, at);
        return at;
    }
}
