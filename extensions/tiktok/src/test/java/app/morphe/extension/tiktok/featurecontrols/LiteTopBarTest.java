/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.featurecontrols;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Hide the LIVE button in TikTok Lite (#860): the icon items Lite's top bar builds its views from. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiteTopBarTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** Lite's item, which writes itself out with its icon's name first. */
    private static final class Item {
        private final String name;

        Item(String name) {
            this.name = name;
        }

        @Override public String toString() {
            return "TopAttachConfig(attachName=" + name + ", iconResId=1, useResource=true, onAttach=live)";
        }
    }

    private final Item menu = new Item("side_bar");
    private final Item live = new Item("live");
    private final Item other = new Item("live_shop");

    @Before
    public void setUp() {
        Settings.HIDE_LIVE_ENTRANCE.save(false);
    }

    @After
    public void tearDown() {
        Settings.HIDE_LIVE_ENTRANCE.save(false);
    }

    @Test
    public void theSameListComesBackWithTheSwitchOff() {
        List<Item> icons = Arrays.asList(menu, live, other);
        assertSame(icons, LiteTopBar.icons(icons));
    }

    @Test
    public void onlyTheLiveIconIsLeftOutAndLitesOwnListStays() {
        Settings.HIDE_LIVE_ENTRANCE.save(true);
        List<Item> icons = Arrays.asList(menu, live, other);
        assertEquals(Arrays.asList(menu, other), LiteTopBar.icons(icons));
        assertEquals(Arrays.asList(menu, live, other), icons);
    }

    @Test
    public void aListWithoutLiveOrNoListAtAllIsLeftAlone() {
        Settings.HIDE_LIVE_ENTRANCE.save(true);
        List<Item> icons = Arrays.asList(menu, null, other);
        assertSame(icons, LiteTopBar.icons(icons));
        assertSame(Collections.emptyList(), LiteTopBar.icons(Collections.emptyList()));
        assertNull(LiteTopBar.icons(null));
    }
}
