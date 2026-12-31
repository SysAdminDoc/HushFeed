/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Looper;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.shadows.ShadowSubscriptionManager;
import org.robolectric.shadows.ShadowWifiInfo;
import org.robolectric.shadows.ShadowWifiManager;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.time.Duration;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;

/** The full screen player's signal shows what the phone reports, not one fixed picture (#732). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LandscapeSignalTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private Context app;
    private ConnectivityManager networks;
    private WifiManager wifi;
    private TelephonyManager phone;

    @Before public void setUp() {
        PausedProcess.set(false);
        app = RuntimeEnvironment.getApplication();
        networks = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        wifi = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
        phone = (TelephonyManager) app.getSystemService(Context.TELEPHONY_SERVICE);
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        ShadowSubscriptionManager.setDefaultDataSubscriptionId(-1);
        ShadowWifiManager.setSignalLevelInPercent(1f);
    }

    private void on(int transport) {
        NetworkCapabilities now = ShadowNetworkCapabilities.newInstance();
        shadowOf(now).addTransportType(transport);
        shadowOf(networks).setNetworkCapabilities(networks.getActiveNetwork(), now);
    }

    /** The levels are Android's own, from -100 dBm for none to -55 for all. Robolectric is told one. */
    private void wifi(int strength) {
        ShadowWifiManager.setSignalLevelInPercent(Math.max(0f, Math.min(1f, (strength + 100) / 45f)));
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setRssi(strength);
        shadowOf(wifi).setConnectionInfo(info);
    }

    /** {@code strength} is the 0 to 31 of a GSM reading, or 99 for none. */
    private static void mobile(TelephonyManager phone, int strength) {
        SignalStrength reading = ReflectionHelpers.callConstructor(SignalStrength.class,
                ClassParameter.from(boolean.class, true));
        ReflectionHelpers.setField(reading, "mGsmSignalStrength", strength);
        shadowOf(phone).setSignalStrength(reading);
    }

    @Test public void theLevelIsAndroidsOwnForTheNetworkInUse() {
        on(NetworkCapabilities.TRANSPORT_WIFI);
        int[][] readings = {{-45, 4}, {-100, 0}, {-88, 1}, {-70, 2}};
        for (int[] reading : readings) {
            wifi(reading[0]);
            assertEquals(reading[0] + " dBm", LandscapeSignal.WIFI + reading[1], LandscapeSignal.read(app));
        }
        wifi(-127);
        assertEquals("no reading", LandscapeSignal.UNKNOWN, LandscapeSignal.read(app));

        on(NetworkCapabilities.TRANSPORT_CELLULAR);
        for (int[] reading : new int[][]{{20, 4}, {8, 3}, {5, 2}, {3, 1}, {99, 0}}) {
            mobile(phone, reading[0]);
            assertEquals("reading " + reading[0], reading[1], LandscapeSignal.read(app));
        }

        on(NetworkCapabilities.TRANSPORT_ETHERNET);
        assertEquals(LandscapeSignal.UNKNOWN, LandscapeSignal.read(app));
    }

    @Test public void twoLinesShowTheOneThatCarriesTheData() {
        on(NetworkCapabilities.TRANSPORT_CELLULAR);
        mobile(phone, 20);
        TelephonyManager data = ReflectionHelpers.callConstructor(TelephonyManager.class,
                ClassParameter.from(Context.class, app), ClassParameter.from(int.class, 2));
        mobile(data, 5);
        shadowOf(phone).setTelephonyManagerForSubscriptionId(2, data);
        ShadowSubscriptionManager.setDefaultDataSubscriptionId(2);
        assertEquals(2, LandscapeSignal.read(app));
    }

    /** Asking for the last reading came with Android 9, and the method isn't there before it. */
    @Test public void beforeAndroid9OnlyWifiHasALevel() {
        int sdk = Build.VERSION.SDK_INT;
        try {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", Build.VERSION_CODES.O_MR1);
            on(NetworkCapabilities.TRANSPORT_CELLULAR);
            mobile(phone, 20);
            assertEquals(LandscapeSignal.UNKNOWN, LandscapeSignal.read(app));
            on(NetworkCapabilities.TRANSPORT_WIFI);
            wifi(-45);
            assertEquals(LandscapeSignal.WIFI + 4, LandscapeSignal.read(app));
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", sdk);
        }
    }

    private static int shown(ImageView icon) {
        icon.getViewTreeObserver().dispatchOnPreDraw();
        assertTrue("TikTok's fixed picture is up", icon.getDrawable() instanceof LandscapeSignal.Bars);
        return ((LandscapeSignal.Bars) icon.getDrawable()).level();
    }

    private static void later() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LandscapeSignal.AGAIN_MS));
    }

    @Test public void theIconFollowsThePhoneAndGivesTikToksPictureBack() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            ImageView icon = new ImageView(activity);
            Drawable wifiPicture = new ColorDrawable(Color.WHITE), mobilePicture = new ColorDrawable(Color.WHITE);
            icon.setImageDrawable(wifiPicture);
            on(NetworkCapabilities.TRANSPORT_WIFI);
            wifi(-45);
            LandscapeSignal.icon(icon);
            activity.setContentView(icon, new FrameLayout.LayoutParams(40, 40));
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(LandscapeSignal.WIFI + 4, shown(icon));

            wifi(-100);
            assertEquals("read once every few seconds", LandscapeSignal.WIFI + 4, shown(icon));
            later();
            assertEquals(LandscapeSignal.WIFI, shown(icon));

            // The phone leaves Wi-Fi, and TikTok puts up its other picture.
            on(NetworkCapabilities.TRANSPORT_CELLULAR);
            mobile(phone, 8);
            icon.setImageDrawable(mobilePicture);
            assertEquals(3, shown(icon));

            PausedProcess.set(true);
            later();
            assertSame(mobilePicture, icon.getDrawable());
            PausedProcess.set(false);
            later();
            assertEquals(3, shown(icon));

            on(NetworkCapabilities.TRANSPORT_ETHERNET);
            later();
            assertSame("nothing to show, so TikTok's stays", mobilePicture, icon.getDrawable());
        }
    }

    /** The player takes its icon down on 5G, a kind of network its own list doesn't have. */
    @Test public void theIconTikTokHidesOn5gComesBackWithTheBars() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            ImageView icon = new ImageView(activity);
            Drawable picture = new ColorDrawable(Color.WHITE), wifiPicture = new ColorDrawable(Color.WHITE);
            icon.setImageDrawable(picture);
            icon.setVisibility(View.GONE);
            on(NetworkCapabilities.TRANSPORT_CELLULAR);
            mobile(phone, 8);
            LandscapeSignal.icon(icon);
            activity.setContentView(icon, new FrameLayout.LayoutParams(40, 40));
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(3, shown(icon));
            assertEquals(View.VISIBLE, icon.getVisibility());

            PausedProcess.set(true);
            later();
            assertSame(picture, icon.getDrawable());
            assertEquals("TikTok had it down", View.GONE, icon.getVisibility());
            PausedProcess.set(false);
            later();
            assertEquals(View.VISIBLE, icon.getVisibility());

            // Flight mode: no network, so the icon stays down as TikTok left it.
            on(NetworkCapabilities.TRANSPORT_ETHERNET);
            icon.setVisibility(View.GONE);
            later();
            assertEquals(View.GONE, icon.getVisibility());

            // Wi-Fi again: the player puts its own picture up, and Pause leaves that one alone.
            on(NetworkCapabilities.TRANSPORT_WIFI);
            wifi(-45);
            icon.setImageDrawable(wifiPicture);
            icon.setVisibility(View.VISIBLE);
            assertEquals(LandscapeSignal.WIFI + 4, shown(icon));
            PausedProcess.set(true);
            later();
            assertSame(wifiPicture, icon.getDrawable());
            assertEquals(View.VISIBLE, icon.getVisibility());
        }
    }

    /** With no signal nothing is lit, and the icon still has to be seen. */
    @Test public void aReadingOfZeroIsStillAnIconYouCanSee() {
        assertTrue(Color.alpha(LandscapeSignal.Bars.FAINT) >= 0x80);
        assertTrue(Color.alpha(LandscapeSignal.Bars.INK) - Color.alpha(LandscapeSignal.Bars.FAINT) >= 0x50);
    }

    @Test public void eachLevelLightsThatManyBarsOrArcs() {
        for (int level = 0; level <= 4; level++) {
            Bitmap bars = draw(level), arcs = draw(LandscapeSignal.WIFI + level);
            for (int part = 0; part < 4; part++) {
                int wanted = Color.alpha(part < level ? LandscapeSignal.Bars.INK : LandscapeSignal.Bars.FAINT);
                assertEquals("bar " + part + " at " + level, wanted,
                        Color.alpha(bars.getPixel(16 + part * 22, 80)), 1);
                assertEquals("arc " + part + " at " + level, wanted,
                        Color.alpha(arcs.getPixel(50, 82 - part * 21)), 1);
            }
        }
    }

    private static Bitmap draw(int level) {
        LandscapeSignal.Bars bars = new LandscapeSignal.Bars();
        bars.show(level, new ColorDrawable(Color.WHITE));
        bars.setBounds(0, 0, 100, 100);
        Bitmap picture = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        bars.draw(new Canvas(picture));
        return picture;
    }
}
