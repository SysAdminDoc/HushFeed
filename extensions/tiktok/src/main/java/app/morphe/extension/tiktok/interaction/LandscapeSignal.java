/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.SystemClock;
import android.telephony.SignalStrength;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.HushfeedPause;

/**
 * The full screen player draws its own clock, battery and signal. The first two are the phone's,
 * but the signal is one fixed picture for Wi-Fi and one for mobile data, full whatever the phone
 * gets, and none at all on 5G, a kind of network the player doesn't know (#732). This draws the
 * level Android gives any app that holds what TikTok already does.
 */
public final class LandscapeSignal {
    /** How long a reading stands. The phone's own bars settle about as slowly. */
    static final long AGAIN_MS = 3_000;
    static final int UNKNOWN = -1;
    /** Added to a level of 0 to 4 that came from Wi-Fi. */
    static final int WIFI = 8;
    private static final int TOP = 4;

    private LandscapeSignal() { }

    /** The player's signal icon, as TikTok finds it in each video's status row. */
    public static void icon(ImageView view) {
        if (view == null) return;
        try {
            Watch watch = new Watch(view);
            view.addOnAttachStateChangeListener(watch);
            if (view.isAttachedToWindow()) watch.onViewAttachedToWindow(view);
        } catch (Throwable error) {
            Logger.printException(() -> "Could not show the phone's signal in the full screen player", error);
        }
    }

    /** The signal the phone reports now, or {@link #UNKNOWN} to leave TikTok's picture up. */
    @SuppressLint("MissingPermission") // TikTok declares ACCESS_NETWORK_STATE and ACCESS_WIFI_STATE.
    @SuppressWarnings("deprecation")
    static int read(Context context) {
        if (HushfeedPause.isPaused()) return UNKNOWN;
        Context app = context.getApplicationContext();
        ConnectivityManager networks = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkCapabilities network = networks.getNetworkCapabilities(networks.getActiveNetwork());
        if (network == null) return UNKNOWN;
        if (network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            int strength = ((WifiManager) app.getSystemService(Context.WIFI_SERVICE)).getConnectionInfo().getRssi();
            // -127 is Android's "no reading".
            return strength <= -127 || strength >= 0 ? UNKNOWN
                    : WIFI + WifiManager.calculateSignalLevel(strength, TOP + 1);
        }
        // Asking for the last mobile reading came with Android 9.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P
                || !network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return UNKNOWN;
        TelephonyManager phone = (TelephonyManager) app.getSystemService(Context.TELEPHONY_SERVICE);
        int line = SubscriptionManager.getDefaultDataSubscriptionId();
        if (line != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            TelephonyManager data = phone.createForSubscriptionId(line);
            if (data != null) phone = data;
        }
        SignalStrength strength = phone.getSignalStrength();
        return strength == null ? UNKNOWN : Math.max(0, Math.min(TOP, strength.getLevel()));
    }

    /** Keeps one icon on the phone's level while its row is on screen. */
    private static final class Watch implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnPreDrawListener, Runnable {
        private final ImageView view;
        private final Bars bars = new Bars();
        private final Rect seen = new Rect();
        private ViewTreeObserver frames;
        /** The last picture TikTok put up. It picks another when the phone changes networks. */
        private Drawable stock;
        private int level = UNKNOWN;
        /** TikTok took the icon down. On 5G it does, with bars to show all the same. */
        private boolean hidden;
        private long readAt;
        private boolean failed;

        Watch(ImageView view) {
            this.view = view;
        }

        @Override public void onViewAttachedToWindow(View ignored) {
            onViewDetachedFromWindow(view);
            frames = view.getViewTreeObserver();
            frames.addOnPreDrawListener(this);
            view.postDelayed(this, AGAIN_MS);
        }

        @Override public void onViewDetachedFromWindow(View ignored) {
            if (frames != null && frames.isAlive()) frames.removeOnPreDrawListener(this);
            else view.getViewTreeObserver().removeOnPreDrawListener(this);
            frames = null;
            view.removeCallbacks(this);
        }

        @Override public void run() {
            // A frame since the last tick may have read it, which would leave this tick just short.
            readAt = 0;
            refresh();
            view.postDelayed(this, AGAIN_MS);
        }

        @Override public boolean onPreDraw() {
            refresh();
            return true;
        }

        private void refresh() {
            // The row goes away with Clear mode, and the next video's waits off screen.
            // Asked of the row, since an icon TikTok took down has no place of its own.
            if (failed || !(view.getParent() instanceof View)) return;
            View row = (View) view.getParent();
            if (!row.isShown() || !row.getGlobalVisibleRect(seen)) return;
            try {
                Drawable now = view.getDrawable();
                boolean changed = now != bars && now != stock;
                if (changed) stock = now;
                // It puts a picture up again with every network it does know.
                if (view.getVisibility() != View.VISIBLE) hidden = true;
                else if (changed) hidden = false;
                long time = SystemClock.uptimeMillis();
                if (changed || readAt == 0 || time - readAt >= AGAIN_MS) {
                    readAt = time;
                    level = read(view.getContext());
                }
                if (level != UNKNOWN && stock != null) {
                    bars.show(level, stock);
                    if (now != bars) view.setImageDrawable(bars);
                    if (hidden) view.setVisibility(View.VISIBLE);
                } else {
                    giveBack();
                }
            } catch (Throwable error) {
                failed = true;
                giveBack();
                Logger.printException(() -> "Could not read the phone's signal", error);
            }
        }

        private void giveBack() {
            if (view.getDrawable() == bars) view.setImageDrawable(stock);
            if (hidden) view.setVisibility(View.GONE);
        }
    }

    /** Four bars, or a dot under three arcs for Wi-Fi, faint past the phone's level. */
    static final class Bars extends Drawable {
        /**
         * The color of the clock beside it, and half of it for what the phone doesn't get. Any
         * fainter and an icon with nothing lit is as good as gone over a bright video (#732).
         */
        static final int INK = 0xE6FFFFFF, FAINT = 0x80FFFFFF;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int level;
        private int width = -1, height = -1;

        void show(int level, Drawable like) {
            if (this.level == level && width == like.getIntrinsicWidth() && height == like.getIntrinsicHeight()) return;
            this.level = level;
            width = like.getIntrinsicWidth();
            height = like.getIntrinsicHeight();
            invalidateSelf();
        }

        int level() {
            return level;
        }

        @Override public void draw(Canvas canvas) {
            Rect box = getBounds();
            float w = box.width(), h = box.height();
            boolean wifi = level >= WIFI;
            int on = wifi ? level - WIFI : level;
            for (int i = 0; i < TOP; i++) {
                paint.setColor(i < on ? INK : FAINT);
                if (!wifi) {
                    float left = box.left + w * (0.08f + i * 0.22f), foot = box.top + h * 0.88f;
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawRect(left, foot - h * (0.2f + i * 0.18f), left + w * 0.16f, foot, paint);
                    continue;
                }
                float x = box.left + w / 2, y = box.top + h * 0.82f;
                if (i == 0) {
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(x, y, h * 0.08f, paint);
                } else {
                    float r = h * 0.21f * i;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(h * 0.1f);
                    canvas.drawArc(x - r, y - r, x + r, y + r, 225, 90, false, paint);
                }
            }
        }

        @Override public int getIntrinsicWidth() {
            return width;
        }

        @Override public int getIntrinsicHeight() {
            return height;
        }

        @Override public void setAlpha(int alpha) { }

        @Override public void setColorFilter(ColorFilter filter) { }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
