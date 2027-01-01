package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Hide your coin balance (#868): the gift panel gets dots, and only while the switch is on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CoinBalanceTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @After public void off() {
        Settings.HIDE_COIN_BALANCE.resetToDefault();
    }

    @Test public void theCountIsTiktoksWhileOff() {
        assertEquals("12.3K", CoinBalance.shown("12.3K"));
        assertEquals("12300 Coins", CoinBalance.read("12300 Coins"));
    }

    @Test public void neitherTheScreenNorAScreenReaderGivesTheCountAway() {
        Settings.HIDE_COIN_BALANCE.save(true);
        // An empty balance is dots too, or dots would only ever mean there is something to hide.
        for (String count : new String[]{"0", "12", "1,204", "12.3K", "2.5M"}) {
            assertEquals("\u2022\u2022\u2022", CoinBalance.shown(count));
            assertEquals("Coin balance hidden", CoinBalance.read(count).toString());
        }
    }
}
