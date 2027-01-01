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
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * Vehicle motion cues (#651): dots along both sides of the screen that sway the way your body
 * does as the car speeds up, brakes and turns, so what you see agrees with what you feel. It's the
 * idea behind iOS's Vehicle Motion Cues, for watching as a passenger.
 *
 * <p>Off until the reader turns it on. The dots come from the phone's motion sensor alone, with no
 * location and no network, and only while a TikTok screen is in front: the sensor is let go the
 * moment that screen pauses. They fade in once a push has lasted longer than a hand can move the
 * phone one way, and fade out after {@link Model#CALM_S} calm seconds, so lifting, tilting or
 * carrying the phone shows nothing. They used to come in after 0.4 seconds, and readers at home
 * reported dots that came and went by themselves (#815, #870). The first time they show, a short
 * message says what they are. Pausing Hushfeed answers the switch's default, so nothing shows then.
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

    /** Says once, as the dots first come in, what they are and where they turn off (#870). */
    private static void explainOnce() {
        if (Settings.MOTION_CUES_EXPLAINED.get()) return;
        Settings.MOTION_CUES_EXPLAINED.save(true);
        // Two toasts, one after the other: together they'd wrap past the two lines a toast shows.
        Utils.showToastLong(L10n.t("These dots are Vehicle motion cues"));
        Utils.showToastLong(L10n.t("Turn them off in Hushfeed settings > App"));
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
        /** Seconds gravity is averaged over on a plain accelerometer, slower than any push lasts. */
        static final float GRAVITY_S = 10f;
        /** A steady push this strong, in m/s², brings the dots in. */
        static final float SHOW_AT = 0.5f;
        /**
         * Seconds one push has to last. Even at {@link #SHOW_AT} that carries the phone over half a
         * metre one way, which a car does whenever it pulls away, brakes or turns and a hand doesn't.
         */
        static final float PUSH_S = 1.5f;
        /** Seconds the reading behind a push is smoothed over, so a rough road doesn't break it up. */
        static final float ROAD_S = 0.15f;
        /** Seconds a sensor's own error at rest is averaged over, and the most, in m/s², it can be. */
        static final float REST_S = 15f;
        static final float REST_MOST = 1f;
        /** Seconds without a push, once, before the first one counts. */
        static final float STILL_S = 0.5f;
        /** Seconds a plain accelerometer is smoothed over. */
        static final float PLAIN_S = 0.25f;
        /** Seconds gravity is taken straight from the reading once the phone is found turning. */
        static final float TURN_S = 1f;
        /** How far, in m/s, the change has to lean a tilt's way before it's taken for one. */
        static final float TILTED = 0.06f;
        /**
         * The least change, in m/s², a plain accelerometer can tell a push from a tilt by. Below it
         * the lean a tilt leaves is no bigger than a cheap sensor's own error.
         */
        static final float FIRM_AT = 2.2f;
        /** A reading this close to the smoothed one, in m/s² on each side, has no knock in it. */
        static final float QUIET_AT = 0.5f;
        /** The longest one push goes on, in seconds. A level change that stays is a sensor's error. */
        static final float HELD_MOST_S = 8f;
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
        /** The plain accelerometer's reading, smoothed, and the push {@link #findPush} finds in it. */
        private float nowX, nowY, nowZ;
        private float pushX, pushY, pushZ;
        private boolean haveSample;
        private float settledSeconds;
        private float heldSeconds;
        private float turningSeconds;
        private float leaned;
        /** The smoothed push: sideways, right positive, and ahead, the car's way forward positive. */
        float side;
        float ahead;
        float alpha;
        private float restX, restY, restZ;
        private float nearSide, nearAhead;
        private float stillSeconds;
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
                settledSeconds = turningSeconds = 0f;
                side = ahead = nearSide = nearAhead = pushSeconds = 0f;
                if (dt >= CALM_S) alpha = 0f;
                dt = 0.02f;
            }
            // A late sample can't vouch for the whole interval before it.
            dt = Math.min(dt, 0.1f);
            float k = dt / (SMOOTH_S + dt);
            if (raw) {
                if (!findPush(x, y, z, dt)) return false;
                x = pushX;
                y = pushY;
                z = pushZ;
            } else {
                // Sensors rest a few tenths off zero, some phones' more, which would read as a push
                // that never ends. The error is slow and small; a real push is over before it counts.
                if (Math.abs(x - restX) < REST_MOST && Math.abs(y - restY) < REST_MOST
                        && Math.abs(z - restZ) < REST_MOST) {
                    float slow = dt / (REST_S + dt);
                    restX += (x - restX) * slow;
                    restY += (y - restY) * slow;
                    restZ += (z - restZ) * slow;
                }
                x -= restX;
                y -= restY;
                z -= restZ;
            }
            // The screen faces you, so the car's way ahead is out of the phone's back, its -z, and
            // up the screen, its +y, once the phone lies back in your hand.
            side += (x - side) * k;
            ahead += ((y - z) - ahead) * k;
            // A tap leaves a tail in the smoothed signal. Count time only while the sensor still
            // feels a push in that direction, allowing a few noisy readings along the way.
            float road = dt / (ROAD_S + dt);
            nearSide += (x - nearSide) * road;
            nearAhead += ((y - z) - nearAhead) * road;
            if (stillSeconds < STILL_S) {
                stillSeconds = Math.hypot(nearSide, nearAhead) < SHOW_AT ? stillSeconds + dt : 0f;
            }
            float push = (float) Math.hypot(side, ahead);
            boolean sustained = stillSeconds >= STILL_S && push >= SHOW_AT
                    && nearSide * side + nearAhead * ahead >= SHOW_AT * push;
            pushSeconds = clamp(pushSeconds + (sustained ? dt : -2f * dt), 0f, PUSH_S);
            if (pushSeconds >= PUSH_S) pushedNanos = nanos;
            boolean showing = pushedNanos >= 0 && nanos - pushedNanos < (long) (CALM_S * 1e9);
            float step = dt / FADE_S;
            alpha = showing ? Math.min(1f, alpha + step) : Math.max(0f, alpha - step);
            return alpha > 0f || before > 0f;
        }

        /**
         * Splits a plain accelerometer's reading into gravity and a push, and says whether gravity is
         * known yet. Both a tilt and a push move the reading. A tilt turns it and keeps its length,
         * so the change leans back against gravity by its own square over twice gravity. A car pushes
         * level, so its change stands square to gravity and leans neither way.
         */
        private boolean findPush(float x, float y, float z, float dt) {
            pushX = pushY = pushZ = 0f;
            if (!haveSample) {
                nowX = x;
                nowY = y;
                nowZ = z;
                haveSample = true;
            }
            float k = dt / (PLAIN_S + dt);
            boolean quiet = Math.abs(x - nowX) < QUIET_AT && Math.abs(y - nowY) < QUIET_AT
                    && Math.abs(z - nowZ) < QUIET_AT;
            nowX += (x - nowX) * k;
            nowY += (y - nowY) * k;
            nowZ += (z - nowZ) * k;
            if (settledSeconds < STILL_S) {
                // The phone's resting direction: half a second more of quiet readings than knocks,
                // which a car on the road gives too.
                settledSeconds = Math.max(0f, settledSeconds + (quiet ? dt : -dt));
                restNow();
                return settledSeconds >= STILL_S;
            }
            if (turningSeconds > 0f) {
                turningSeconds -= dt;
                restNow();
                return true;
            }
            float dx = nowX - gravityX;
            float dy = nowY - gravityY;
            float dz = nowZ - gravityZ;
            float gravity = (float) Math.sqrt(gravityX * gravityX + gravityY * gravityY + gravityZ * gravityZ);
            float moved = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (moved < FIRM_AT || gravity == 0f) {
                float g = dt / (GRAVITY_S + dt);
                gravityX += dx * g;
                gravityY += dy * g;
                gravityZ += dz * g;
                heldSeconds = leaned = 0f;
                return true;
            }
            float lean = (dx * gravityX + dy * gravityY + dz * gravityZ) / gravity;
            // Halfway between a push's lean and a tilt's, added up, since a road shakes each reading.
            leaned = Math.min(TILTED, leaned + (lean + moved * moved / (4f * gravity)) * dt);
            heldSeconds += dt;
            if (leaned <= -TILTED || heldSeconds >= HELD_MOST_S) {
                turningSeconds = TURN_S;
                restNow();
            } else if (lean < moved / 2f) {
                pushX = dx;
                pushY = dy;
                pushZ = dz;
            }
            return true;
        }

        private void restNow() {
            gravityX = nowX;
            gravityY = nowY;
            gravityZ = nowZ;
            heldSeconds = leaned = 0f;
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

        /** Starts listening, to the sensor that takes gravity out when the phone has a good one. */
        void start() {
            if (listening || sensors == null) return;
            Sensor sensor = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
            Sensor plain = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            // With no gyroscope that sensor only averages the plain one, so tilting the phone reads
            // as seconds of pushing. The model tells a tilt from a push by itself.
            boolean raw = plain != null
                    && (sensor == null || sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE) == null);
            if (raw) sensor = plain;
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
            if (now.feed(event.values[0], event.values[1], event.values[2], event.timestamp)) {
                invalidate();
                if (now.alpha > 0f) explainOnce();
            }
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
