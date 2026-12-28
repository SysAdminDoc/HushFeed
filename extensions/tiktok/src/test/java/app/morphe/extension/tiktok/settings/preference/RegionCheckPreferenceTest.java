package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.preference.TwoStatePreference;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.spoof.sim.RegionSignals;

/**
 * The Region page's check card (#688): each signal read from the settings and from TikTok's own
 * store-region file, the three ways they can read together, and the one tap that turns the
 * overrides off with Undo putting them back. The card only shows while a spoof is on.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w480dp-h960dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class RegionCheckPreferenceTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** TikTok's network stack's own file, as ImageLoads names it. */
    private static final String STORE_FILE = "ttnet_store_region";
    private static final String MATCH = "These all point to the same country.";
    private static final String NORMAL = "TikTok's servers are told your phone's real SIM, so the store "
            + "region follows the country you're in. That difference is normal with these settings.";
    private static final String KEPT = "TikTok's servers are told the SIM above and still kept their "
            + "own answer. Your IP address or account history can keep a region in place.";
    private static final String MISMATCH = "Your own settings point to more than one country. Set them "
            + "all to the same country, or turn the overrides off.";

    private boolean simPatch;
    private boolean regionPatch;

    public static class PageActivity extends Activity {
        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
            // Where the settings screen's Undo bar goes, as TikTokActivityHook marks it.
            findViewById(android.R.id.content).setTag(SettingsActionBanner.CONTENT_ROOT_TAG);
        }
    }

    /** Every setting these tests write, put back after each one: Setting objects are process-wide. */
    private static List<Setting<?>> touched() {
        return Arrays.asList(Settings.SIM_SPOOF, Settings.REGION_SPOOF, Settings.SIM_SPOOF_ISO,
                Settings.SIMSPOOF_MCCMNC, Settings.SIMSPOOF_OP_NAME, Settings.SIM_SPOOF_TIME_ZONE,
                Settings.SIM_SPOOF_KEEP_NETWORK, Settings.REGION_STORE_SPOOF, Settings.SIM_SPOOF_PRESETS,
                Settings.REGION_REQUEST_SPOOF, Settings.SIM_SPOOF_FEED_REAL, Settings.REGION_ONLY_FROM,
                Settings.REGION_FORCED_COUNTRY);
    }

    private boolean feedFilterPatch;

    @Before public void bothPatches() {
        simPatch = SettingsStatus.simSpoofEnabled;
        regionPatch = SettingsStatus.regionSpoofEnabled;
        feedFilterPatch = SettingsStatus.feedFilterEnabled;
        SettingsStatus.simSpoofEnabled = true;
        SettingsStatus.regionSpoofEnabled = true;
        SettingsStatus.feedFilterEnabled = true;
        for (Setting<?> setting : touched()) setting.resetToDefault();
        store().edit().clear().commit();
    }

    @After public void putBack() {
        for (Setting<?> setting : touched()) setting.resetToDefault();
        store().edit().clear().commit();
        SettingsStatus.simSpoofEnabled = simPatch;
        SettingsStatus.regionSpoofEnabled = regionPatch;
        SettingsStatus.feedFilterEnabled = feedFilterPatch;
        AbstractPreferenceFragment.restartPending.clear();
    }

    private static android.content.SharedPreferences store() {
        return RuntimeEnvironment.getApplication().getSharedPreferences(STORE_FILE, Context.MODE_PRIVATE);
    }

    /** TikTok's saved answer, the way its network stack writes it, with the account id beside it. */
    private static void tiktokSaved(String region, String source) {
        store().edit()
                .putString("store_region", region)
                .putString("store_region_src", source)
                .putString("store_idc", "useast5")
                .putString("uid", "7000000000000000001")
                .commit();
    }

    /** Japan on every signal Hushfeed sets: SIM, operator, locale and a typed zone. */
    private static void japanEverywhere() {
        Settings.SIM_SPOOF.save(true);
        Settings.REGION_SPOOF.save(true);
        Settings.SIM_SPOOF_ISO.save("jp");
        Settings.SIMSPOOF_MCCMNC.save("44010");
        Settings.SIMSPOOF_OP_NAME.save("NTT DOCOMO");
        // Typed in lower case: the card names it the way the zone table spells it.
        Settings.SIM_SPOOF_TIME_ZONE.save("asia/tokyo");
    }

    private static String cardText() {
        Context context = RuntimeEnvironment.getApplication();
        return RegionCheckPreference.text(context, RegionSignals.read(context));
    }

    @Test public void eachSignalIsReadFromTheSettingsAndTikToksOwnFile() {
        japanEverywhere();
        tiktokSaved("br", "uid");

        RegionSignals signals = RegionSignals.read(RuntimeEnvironment.getApplication());
        assertEquals("JP", signals.simCountry);
        assertEquals("44010", signals.operatorCode);
        assertEquals("the operator code's MCC is Japan's in the preset list", "JP", signals.operatorCountry);
        assertEquals("JP", signals.regionCountry);
        assertEquals("Asia/Tokyo", signals.timeZone);
        assertEquals("JP", signals.timeZoneCountry);
        assertEquals("BR", signals.storeRegion);
        assertEquals("uid", signals.storeSource);
        assertFalse("with the keep switch off the servers get the real SIM", signals.serversSeePreset);

        // An MCC no preset has is a code with no country, never a guess.
        Settings.SIMSPOOF_MCCMNC.save("99999");
        signals = RegionSignals.read(RuntimeEnvironment.getApplication());
        assertEquals("99999", signals.operatorCode);
        assertEquals("", signals.operatorCountry);

        // A zone with no country behind it says nothing about one.
        Settings.SIM_SPOOF_TIME_ZONE.save("Etc/UTC");
        signals = RegionSignals.read(RuntimeEnvironment.getApplication());
        assertEquals("Etc/UTC", signals.timeZone);
        assertEquals("", signals.timeZoneCountry);

        // The locale and zone signals belong to the region switch; off, only the SIM's are read.
        Settings.REGION_SPOOF.save(false);
        signals = RegionSignals.read(RuntimeEnvironment.getApplication());
        assertEquals("JP", signals.simCountry);
        assertEquals("", signals.regionCountry);
        assertEquals("", signals.timeZone);

        // A bundle without the SIM patch: the region spoof alone, which still hangs on the switch.
        Settings.REGION_SPOOF.save(true);
        SettingsStatus.simSpoofEnabled = false;
        signals = RegionSignals.read(RuntimeEnvironment.getApplication());
        assertEquals("", signals.simCountry);
        assertEquals("", signals.operatorCode);
        assertEquals("JP", signals.regionCountry);
        assertTrue(RegionSignals.anySpoofOn());

        // Override SIM details off turns both off, whatever the region switch says.
        SettingsStatus.simSpoofEnabled = true;
        Settings.SIM_SPOOF.save(false);
        assertFalse(RegionSignals.anySpoofOn());
        signals = RegionSignals.read(RuntimeEnvironment.getApplication());
        assertEquals("", signals.simCountry);
        assertEquals("", signals.regionCountry);
        assertEquals("TikTok's own answer is still read", "BR", signals.storeRegion);
    }

    @Test public void signalsThatAgreeSaySo() {
        japanEverywhere();
        tiktokSaved("JP", "uid");

        String text = cardText();
        assertEquals("SIM country: Japan (JP)\n"
                + "Operator code 44010: Japan (JP)\n"
                + "Locale and time zone: Japan (JP)\n"
                + "Time zone Asia/Tokyo: Japan (JP)\n"
                + "TikTok's store region: Japan (JP), from the account\n\n"
                + MATCH, text);

        // Each place TikTok can say the answer came from, and no answer yet.
        tiktokSaved("jp", "did");
        assertTrue(cardText().contains("TikTok's store region: Japan (JP), from the device\n"));
        tiktokSaved("jp", "local");
        assertTrue(cardText().contains("TikTok's store region: Japan (JP), worked out on the phone\n"));
        tiktokSaved("jp", "");
        assertTrue(cardText().contains("TikTok's store region: Japan (JP)\n"));
        store().edit().clear().commit();
        text = cardText();
        assertTrue(text, text.contains("TikTok hasn't saved a store region yet\n"));
        assertTrue("nothing saved leaves nothing to disagree with", text.endsWith(MATCH));
    }

    @Test public void aStoreRegionApartFromThePresetIsNormalWhileTheServersGetTheRealSim() {
        japanEverywhere();
        tiktokSaved("BR", "uid");

        String text = cardText();
        assertTrue(text, text.contains("TikTok's store region: Brazil (BR), from the account\n"));
        assertTrue("a difference the default setup makes reads as normal: " + text, text.endsWith(NORMAL));
        assertFalse(text.contains(MISMATCH));

        // With the servers told the preset, the same answer says they kept their own.
        Settings.SIM_SPOOF_KEEP_NETWORK.save(true);
        RegionSignals signals = RegionSignals.read(RuntimeEnvironment.getApplication());
        assertTrue(signals.serversSeePreset);
        assertEquals(RegionSignals.Verdict.SERVERS_KEPT, signals.verdict);
        assertTrue(cardText().endsWith(KEPT));
    }

    @Test public void onlyHushfeedsOwnSignalsDisagreeingReadAsAMismatch() {
        japanEverywhere();
        tiktokSaved("JP", "uid");
        // The SIM says Japan and the typed zone says Brazil.
        Settings.SIM_SPOOF_TIME_ZONE.save("America/Sao_Paulo");
        String text = cardText();
        assertTrue(text, text.contains("Time zone America/Sao_Paulo: Brazil (BR)\n"));
        assertTrue(text, text.endsWith(MISMATCH));

        // An operator code from another country's preset, with the zone back on Japan's.
        Settings.SIM_SPOOF_TIME_ZONE.save("");
        Settings.SIMSPOOF_MCCMNC.save("72410");
        text = cardText();
        assertTrue(text, text.contains("Operator code 72410: Brazil (BR)\n"));
        assertFalse("an empty zone is the country's own, so it has no line", text.contains("Time zone "));
        assertTrue(text, text.endsWith(MISMATCH));

        // A mismatch of their own wins over a store region that differs as well.
        tiktokSaved("US", "uid");
        assertEquals(RegionSignals.Verdict.LOCAL_MISMATCH,
                RegionSignals.read(RuntimeEnvironment.getApplication()).verdict);
    }

    @Test public void theCardOnlyShowsWhileASpoofIsOn() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attach(activity, "REGION");
            ListView list = list(page);
            assertNotNull("the card isn't built with the Region page", page.findPreference(RegionCheckPreference.KEY));
            assertEquals("the card showed with both spoofs off", -1, positionOf(list, RegionCheckPreference.KEY));

            // Match locale saved on with Override SIM details off does nothing, so still no card.
            Settings.REGION_SPOOF.save(true);
            page = attach(activity, "REGION");
            assertEquals(-1, positionOf(list(page), RegionCheckPreference.KEY));

            // Turning the SIM switch on from its own row brings the card without a rebuild.
            TwoStatePreference sim = (TwoStatePreference) page.findPreference(Settings.SIM_SPOOF.key);
            assertNotNull("the SIM switch isn't on the page", sim);
            sim.setChecked(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            list = list(page);
            int card = positionOf(list, RegionCheckPreference.KEY);
            assertTrue("the card didn't come with the switch", card >= 0);
            assertTrue("the card isn't at the top of the page", card < positionOf(list, Settings.SIM_SPOOF.key));
            View view = rendered(list, card);
            assertNotNull(findText(view, "Region check"));
            assertNotNull("the card has no button", view.findViewWithTag(RegionCheckPreference.BUTTON_TAG));

            sim.setChecked(false);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("the card stayed after the switch went off", -1,
                    positionOf(list(page), RegionCheckPreference.KEY));
        }
    }

    @Test public void oneTapTurnsOnlyTheOverridesOffAndUndoPutsThemBack() {
        japanEverywhere();
        Settings.SIM_SPOOF_KEEP_NETWORK.save(true);
        Settings.REGION_STORE_SPOOF.save(true);
        tiktokSaved("BR", "uid");
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attach(activity, "REGION");
            ListView list = list(page);
            int card = positionOf(list, RegionCheckPreference.KEY);
            assertTrue("the card isn't on the page with the spoofs on", card >= 0);
            View view = rendered(list, card);
            TextView button = view.findViewWithTag(RegionCheckPreference.BUTTON_TAG);
            assertEquals("Turn overrides off", String.valueOf(button.getText()));
            TwoStatePreference sim = (TwoStatePreference) page.findPreference(Settings.SIM_SPOOF.key);
            assertTrue(sim.isChecked());

            assertTrue(button.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertFalse("the tap didn't turn Override SIM details off", Settings.SIM_SPOOF.savedValue());
            assertFalse("the switch on the page didn't follow", sim.isChecked());
            // Nothing else moved: turning the SIM switch back on brings back the same setup.
            assertTrue(Settings.REGION_SPOOF.savedValue());
            assertTrue(Settings.REGION_STORE_SPOOF.savedValue());
            assertTrue(Settings.SIM_SPOOF_KEEP_NETWORK.savedValue());
            assertEquals("jp", Settings.SIM_SPOOF_ISO.savedValue());
            assertEquals("44010", Settings.SIMSPOOF_MCCMNC.savedValue());
            assertEquals("NTT DOCOMO", Settings.SIMSPOOF_OP_NAME.savedValue());
            assertEquals("asia/tokyo", Settings.SIM_SPOOF_TIME_ZONE.savedValue());
            assertEquals("TikTok's own file is only ever read", "BR", store().getString("store_region", null));
            assertTrue("the change owes a restart", AbstractPreferenceFragment.restartPending.contains(Settings.SIM_SPOOF.key));
            assertTrue("the page doesn't offer the restart", page.restartButtonShown());
            assertEquals("the card stayed with both spoofs off", -1, positionOf(list(page), RegionCheckPreference.KEY));

            View content = activity.findViewById(android.R.id.content);
            TextView message = content.findViewWithTag(SettingsActionBanner.MESSAGE_TAG);
            assertNotNull("no banner after the tap", message);
            assertEquals("Overrides turned off", String.valueOf(message.getText()));
            TextView undo = content.findViewWithTag(SettingsActionBanner.ACTION_TAG);
            assertEquals("Undo", String.valueOf(undo.getText()));

            assertTrue(undo.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertTrue("Undo didn't turn Override SIM details back on", Settings.SIM_SPOOF.savedValue());
            assertTrue(sim.isChecked());
            assertTrue(Settings.REGION_SPOOF.savedValue());
            assertEquals("jp", Settings.SIM_SPOOF_ISO.savedValue());
            assertFalse("back where it runs, so no restart is owed",
                    AbstractPreferenceFragment.restartPending.contains(Settings.SIM_SPOOF.key));
            assertTrue("the card didn't come back", positionOf(list(page), RegionCheckPreference.KEY) >= 0);
            message = content.findViewWithTag(SettingsActionBanner.MESSAGE_TAG);
            assertEquals("Settings put back", String.valueOf(message.getText()));
        }
    }

    /**
     * #807: Force this country sets every region switch to the SIM's country and lists it in Only
     * from these countries, Undo puts each back, and Turn overrides off takes the listed country
     * out again while a country typed there by hand stays.
     */
    @Test public void forceSetsEveryRegionSwitchForTheSimsCountryAndTurningOffTakesItBack() {
        Settings.SIM_SPOOF.save(true);
        Settings.SIM_SPOOF_ISO.save("jp");
        Settings.SIM_SPOOF_FEED_REAL.save(true);
        Settings.REGION_ONLY_FROM.save("BR");
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attach(activity, "REGION");
            View view = rendered(list(page), positionOf(list(page), RegionCheckPreference.KEY));
            TextView force = view.findViewWithTag(RegionCheckPreference.FORCE_TAG);
            assertNotNull("the card has no Force button", force);
            assertEquals("Force this country", String.valueOf(force.getText()));

            assertTrue(force.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertTrue(Settings.REGION_SPOOF.savedValue());
            assertTrue(Settings.REGION_STORE_SPOOF.savedValue());
            assertTrue(Settings.REGION_REQUEST_SPOOF.savedValue());
            assertTrue(Settings.SIM_SPOOF_KEEP_NETWORK.savedValue());
            assertFalse("For You still asked with the real SIM", Settings.SIM_SPOOF_FEED_REAL.savedValue());
            assertEquals("BR, JP", Settings.REGION_ONLY_FROM.savedValue());
            assertEquals("JP", Settings.REGION_FORCED_COUNTRY.savedValue());
            assertTrue("the change owes a restart", page.restartButtonShown());
            View content = activity.findViewById(android.R.id.content);
            TextView message = content.findViewWithTag(SettingsActionBanner.MESSAGE_TAG);
            assertEquals("Region forced to Japan (JP)", String.valueOf(message.getText()));

            TextView undo = content.findViewWithTag(SettingsActionBanner.ACTION_TAG);
            assertTrue(undo.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(Settings.REGION_SPOOF.savedValue());
            assertFalse(Settings.REGION_STORE_SPOOF.savedValue());
            assertFalse(Settings.REGION_REQUEST_SPOOF.savedValue());
            assertFalse(Settings.SIM_SPOOF_KEEP_NETWORK.savedValue());
            assertTrue(Settings.SIM_SPOOF_FEED_REAL.savedValue());
            assertEquals("BR", Settings.REGION_ONLY_FROM.savedValue());
            assertEquals("", Settings.REGION_FORCED_COUNTRY.savedValue());

            // Forced again, then every override off: the forced country leaves the list.
            view = rendered(list(page), positionOf(list(page), RegionCheckPreference.KEY));
            assertTrue(((TextView) view.findViewWithTag(RegionCheckPreference.FORCE_TAG)).performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("BR, JP", Settings.REGION_ONLY_FROM.savedValue());
            view = rendered(list(page), positionOf(list(page), RegionCheckPreference.KEY));
            assertTrue(((TextView) view.findViewWithTag(RegionCheckPreference.BUTTON_TAG)).performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(Settings.SIM_SPOOF.savedValue());
            assertEquals("the country typed by hand stays", "BR", Settings.REGION_ONLY_FROM.savedValue());
            assertEquals("", Settings.REGION_FORCED_COUNTRY.savedValue());
        }
    }

    private static TikTokPreferenceFragment attach(Activity activity, String section) {
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        Bundle arguments = new Bundle();
        arguments.putString("morphe_settings_section", section);
        fragment.setArguments(arguments);
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return fragment;
    }

    private static ListView list(TikTokPreferenceFragment fragment) {
        return fragment.getView().findViewById(android.R.id.list);
    }

    private static int positionOf(ListView list, String key) {
        for (int position = 0; position < list.getAdapter().getCount(); position++) {
            Object item = list.getAdapter().getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return position;
        }
        return -1;
    }

    private static View rendered(ListView list, int position) {
        assertTrue("the row isn't in the list", position >= 0);
        list.setSelectionFromTop(position, 0);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        View row = list.getChildAt(position - list.getFirstVisiblePosition());
        assertNotNull("the row didn't render", row);
        return row;
    }

    private static TextView findText(View view, String text) {
        if (view instanceof TextView && text.equals(String.valueOf(((TextView) view).getText()))) {
            return (TextView) view;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findText(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
