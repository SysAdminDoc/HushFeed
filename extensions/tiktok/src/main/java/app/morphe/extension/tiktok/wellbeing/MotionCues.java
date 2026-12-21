/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.wellbeing;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * Vehicle motion cues (#651): dots along both sides of the screen that sway the way your body
 * does as the car speeds up, brakes and turns, so what you see agrees with what you feel. It's the
 * idea behind iOS's Vehicle Motion Cues, for watching as a passenger.
 *
 * <p>Off until the reader turns it on. The dots come from the phone's motion sensor alone, with no
 * location and no network, and only while a TikTok screen is in front: the sensor is let go the
 * moment that screen pauses. They fade in once the phone feels a steady push and fade out after
 * {@link Model#CALM_S} calm seconds, so a phone resting on a table or in a hand while walking
 * shows nothing. Pausing Hushfeed answers the switch's default, so it shows nothing then either.
 */
public final class MotionCues {
    static final String TAG = "hushfeed_motion_cues";

    private static WeakReference<Application> followed = new WeakReference<>(null);
    private static Application.ActivityLifecycleCallbacks callbacks;

    private MotionCues() {
    }

    /** Called from the patched MainActivity.onCreate: follows TikTok's screens from here on. */
    public static void onMainActivityCreate(Activity activity) {
        try {
            Application application = activity == null ? null : activity.getApplication();
            if (application == null || followed.get() == application) return;
            followed = new WeakReference<>(application);
            callbacks = new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityResumed(Activity resumed) { resumed(resumed); }
                @Override public void onActivityPaused(Activity paused) { paused(paused); }
                @Override public void onActivityCreated(Activity created, Bundle state) { }
                @Override public void onActivityStarted(Activity started) { }
                @Override public void onActivityStopped(Activity stopped) { }
                @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
                @Override public void onActivityDestroyed(Activity destroyed) { }
            };
            application.registerActivityLifecycleCallbacks(callbacks);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not follow TikTok's screens for the motion cues", error);
        }
    }

    static boolean wanted() {
        return Settings.VEHICLE_MOTION_CUES.get();
    }

    /** A TikTok screen came to the front: the dots go over it while the switch is on. */
    static void resumed(Activity activity) {
        try {
            Cues cues = find(activity);
            if (!wanted()) {
                if (cues != null) remove(cues);
                return;
            }
            if (cues == null) {
                ViewGroup decor = decor(activity);
                if (decor == null) return;
                cues = new Cues(activity);
                decor.addView(cues, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            cues.start();
        } catch (Throwable error) {
            Logger.printException(() -> "Could not show the motion cues", error);
        }
    }

    /** The screen went to the back: the sensor is let go and the dots come off it. */
    static void paused(Activity activity) {
        try {
            Cues cues = find(activity);
            if (cues != null) remove(cues);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not let go of the motion sensor", error);
        }
    }

    @Nullable
    private static ViewGroup decor(Activity activity) {
        View decor = activity.getWindow() == null ? null : activity.getWindow().peekDecorView();
        return decor instanceof ViewGroup ? (ViewGroup) decor : null;
    }

    @Nullable
    static Cues find(Activity activity) {
        ViewGroup decor = activity == null ? null : decor(activity);
        View found = decor == null ? null : decor.findViewWithTag(TAG);
        return found instanceof Cues ? (Cues) found : null;
    }

    private static void remove(Cues cues) {
        cues.stop();
        ViewParent parent = cues.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(cues);
    }

    static void resetForTests() {
        Application application = followed.get();
        if (application != null && callbacks != null) application.unregisterActivityLifecycleCallbacks(callbacks);
        followed = new WeakReference<>(null);
        callbacks = null;
    }

    /**
     * The push the phone feels, smoothed, and how far the dots show. Fed the sensor's values in
     * m/s² with gravity already taken out, or with it in when the phone has only a plain
     * accelerometer, which this then takes out itself.
     */
    static final class Model {
        /** Seconds the push is smoothed over, which irons out steps, bumps and a hand's shake. */
        static final float SMOOTH_S = 0.6f;
        /** Seconds gravity is averaged over when the phone has no sensor that removes it. */
        static final float GRAVITY_S = 4f;
        /** A steady push this strong, in m/s², brings the dots in. */
        static final float SHOW_AT = 0.4f;
        /** Seconds of sustained acceleration before a push counts. */
        static final float PUSH_S = 0.4f;
        /** A push this strong sways the dots their whole reach. */
        static final float FULL_AT = 3f;
        /** Seconds of calm before the dots fade out. */
        static final float CALM_S = 10f;
        /** Seconds a fade in or out takes. */
        static final float FADE_S = 0.5f;

        final boolean raw;
        private float gravityX;
        private float gravityY;
        private float gravityZ;
        private float gravityStrength;
        private float[] calibration;
        private int samples;
        private float lastX, lastY, lastZ;
        private boolean haveSample;
        private float settlingSeconds;
        private float strengthSeconds;
        private long lastAcceleration = -1;
        /** The smoothed push: sideways, right positive, and ahead, the car's way forward positive. */
        float side;
        float ahead;
        float alpha;
        private float pushSeconds;
        private long lastNanos = -1;
        private long pushedNanos = -1;

        Model(boolean raw) {
            this.raw = raw;
        }

        /** Takes one reading, and says whether the dots look any different after it. */
        boolean feed(float x, float y, float z, long nanos) {
            if (nanos <= lastNanos) return false;
            float before = alpha;
            float dt = lastNanos < 0 ? 0.02f : (nanos - lastNanos) / 1e9f;
            lastNanos = nanos;
            // A gap in delivery isn't evidence that the last push continued.
            if (dt >= 0.2f) {
                haveSample = false;
                samples = 0;
                settlingSeconds = strengthSeconds = 0f;
                lastAcceleration = -1;
                side = ahead = pushSeconds = 0f;
                if (dt >= CALM_S) alpha = 0f;
                dt = 0.02f;
            }
            // A late sample can't vouch for the whole interval before it.
            dt = Math.min(dt, 0.1f);
            float k = dt / (SMOOTH_S + dt);
            if (raw) {
                // A single bump spans several readings on fast sensors. Let the phone
                // settle after a jump before it can change the gravity estimate.
                boolean settled = haveSample && Math.abs(lastX - x) < 0.2f
                        && Math.abs(lastY - y) < 0.2f && Math.abs(lastZ - z) < 0.2f;
                lastX = x;
                lastY = y;
                lastZ = z;
                haveSample = true;
                float strength = (float) Math.sqrt(x * x + y * y + z * z);
                if (gravityStrength != 0f) {
                    settlingSeconds = settled ? Math.min(0.1f, settlingSeconds + dt) : 0f;
                    settled = settlingSeconds >= 0.1f;
                } else {
                    // A tap can span several readings at startup. Wait for a short quiet
                    // interval before choosing a resting direction.
                    if (!settled || Math.abs(gravityX - x) > 0.08f
                            || Math.abs(gravityY - y) > 0.08f || Math.abs(gravityZ - z) > 0.08f) {
                        gravityX = x;
                        gravityY = y;
                        gravityZ = z;
                        settlingSeconds = 0f;
                        samples = 0;
                    } else {
                        // At the game sensor rate a quarter second normally gives 12 readings.
                        // Discard isolated changes in strength without losing the mean direction.
                        if (calibration == null) calibration = new float[64];
                        calibration[samples++ % calibration.length] = strength;
                        settlingSeconds += dt;
                        float weight = dt / settlingSeconds;
                        gravityX += (x - gravityX) * weight;
                        gravityY += (y - gravityY) * weight;
                        gravityZ += (z - gravityZ) * weight;
                    }
                    if (settlingSeconds < 0.25f || strength == 0f || samples < 3) return false;
                    int count = Math.min(samples, calibration.length);
                    java.util.Arrays.sort(calibration, 0, count);
                    gravityStrength = calibration[count / 2];
                    calibration = null;
                    if (gravityStrength == 0f) {
                        samples = 0;
                        return false;
                    }
                }
                // A tilt rotates gravity without changing its strength. A gentle lateral
                // push of 1 m/s² changes strength by about 0.05. Follow large rotations
                // quickly but let small changes build up through a gradual turn.
                float change = strength - gravityStrength;
                // A slight lean can cancel the strength change partway through a turn.
                // Require several readings before using it, then bridge that dip. A brief
                // impulse mustn't recalibrate gravity while the phone is settling.
                boolean changed = Math.abs(change) >= 0.005f;
                strengthSeconds = settled && changed ? Math.min(0.2f, strengthSeconds + dt) : 0f;
                if (strengthSeconds >= 0.2f) lastAcceleration = nanos;
                boolean steady = !settled || lastAcceleration < 0 || nanos - lastAcceleration > 1_500_000_000L;
                float g = settled && Math.abs(change) < FULL_AT ? dt / (GRAVITY_S + dt) : 0f;
                if (!changed) gravityStrength += change * g;
                if (settled && !changed && steady && (Math.abs(gravityX - x) > 0.8f
                        || Math.abs(gravityY - y) > 0.8f || Math.abs(gravityZ - z) > 0.8f)) g = k;
                gravityX += (x - gravityX) * g;
                gravityY += (y - gravityY) * g;
                gravityZ += (z - gravityZ) * g;
                x = steady ? 0f : x - gravityX;
                y = steady ? 0f : y - gravityY;
                z = steady ? 0f : z - gravityZ;
            }
            // The screen faces you, so the car's way ahead is out of the phone's back, its -z, and
            // up the screen, its +y, once the phone lies back in your hand.
            side += (x - side) * k;
            ahead += ((y - z) - ahead) * k;
            // A tap leaves a tail in the smoothed signal. Count time only while the sensor still
            // feels a push in that direction, allowing a few noisy readings along the way.
            float push = (float) Math.hypot(side, ahead);
            boolean sustained = push >= SHOW_AT && x * side + (y - z) * ahead >= SHOW_AT * push;
            pushSeconds = clamp(pushSeconds + (sustained ? dt : -2f * dt), 0f, PUSH_S);
            if (pushSeconds >= PUSH_S) pushedNanos = nanos;
            boolean showing = pushedNanos >= 0 && nanos - pushedNanos < (long) (CALM_S * 1e9);
            float step = dt / FADE_S;
            alpha = showing ? Math.min(1f, alpha + step) : Math.max(0f, alpha - step);
            return alpha > 0f || before > 0f;
        }

        /**
         * Where the dots sit across, -1 to 1 of their reach: away from the push, the way your body
         * sways, so a left turn moves them right.
         */
        float offsetX() {
            return clamp(-side / FULL_AT, -1f, 1f);
        }

        /** Where the dots sit down the screen: speeding up moves them down, braking moves them up. */
        float offsetY() {
            return clamp(ahead / FULL_AT, -1f, 1f);
        }

        private static float clamp(float value, float low, float high) {
            return Math.max(low, Math.min(high, value));
        }
    }

    /** The dots: a column along each side, drawn over TikTok's screen and never touched. */
    static final class Cues extends View implements SensorEventListener {
        static final int DOTS_PER_SIDE = 5;

        @Nullable
        private final SensorManager sensors;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float radius;
        private final float inset;
        private final float reach;
        @Nullable
        Model model;
        private boolean listening;
        private final SharedPreferences.OnSharedPreferenceChangeListener toggled = (prefs, key) -> {
            if ((key == null || key.equals(Settings.VEHICLE_MOTION_CUES.key)) && !wanted()) remove(this);
        };

        Cues(Context context) {
            super(context);
            setTag(TAG);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            sensors = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
            fill.setColor(Color.WHITE);
            rim.setColor(Color.BLACK);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(SettingsUi.strokePx(context, 1.5f));
            radius = SettingsUi.dp(context, 5);
            inset = SettingsUi.dp(context, 16);
            reach = SettingsUi.dp(context, 24);
        }

        /** Starts listening, to the sensor that takes gravity out when the phone has one. */
        void start() {
            if (listening || sensors == null) return;
            Sensor sensor = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
            boolean raw = false;
            if (sensor == null) {
                sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                raw = true;
            }
            if (sensor == null) return;
            model = new Model(raw);
            listening = sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
            if (listening) Setting.preferences.preferences.registerOnSharedPreferenceChangeListener(toggled);
        }

        void stop() {
            if (listening) {
                Setting.preferences.preferences.unregisterOnSharedPreferenceChangeListener(toggled);
                if (sensors != null) sensors.unregisterListener(this);
            }
            listening = false;
            model = null;
            invalidate();
        }

        boolean listening() {
            return listening;
        }

        @Override public void onSensorChanged(SensorEvent event) {
            Model now = model;
            if (now == null || event == null || event.values == null || event.values.length < 3) return;
            if (!wanted()) {
                remove(this);
                return;
            }
            if (now.feed(event.values[0], event.values[1], event.values[2], event.timestamp)) invalidate();
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }

        @Override protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            Model now = model;
            if (now == null || now.alpha <= 0f || getWidth() == 0 || getHeight() == 0) return;
            float dx = now.offsetX() * reach;
            float dy = now.offsetY() * reach;
            fill.setAlpha(Math.round(200 * now.alpha));
            rim.setAlpha(Math.round(90 * now.alpha));
            float top = getHeight() * 0.25f;
            float gap = getHeight() * 0.5f / (DOTS_PER_SIDE - 1);
            float[] columns = {inset, getWidth() - inset};
            for (float column : columns) {
                for (int dot = 0; dot < DOTS_PER_SIDE; dot++) {
                    float x = column + dx;
                    float y = top + gap * dot + dy;
                    canvas.drawCircle(x, y, radius, fill);
                    canvas.drawCircle(x, y, radius, rim);
                }
            }
        }
    }
}
