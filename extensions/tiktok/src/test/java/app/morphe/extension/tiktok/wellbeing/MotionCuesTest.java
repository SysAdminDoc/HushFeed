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
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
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

    @After public void tearDown() {
        Settings.VEHICLE_MOTION_CUES.resetToDefault();
        MotionCues.resetForTests();
        owner.pause().stop().destroy();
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
