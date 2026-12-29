/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/** The bottom bar's icon set (#285): left to TikTok unless picked, and what each pick answers. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class BottomTabIconsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
    }

    @After public void tearDown() {
        setPaused(false);
        Settings.BOTTOM_TAB_ICON_STYLE.resetToDefault();
        BottomTabIcons.resetForTests();
    }

    private static void setPaused(boolean value) {
        ReflectionHelpers.callStaticMethod(Setting.class, "setPausedForProcess",
                ClassParameter.from(boolean.class, value));
    }

    @Test public void itIsLeftToTikTokByDefaultAndNeedsARestart() {
        assertEquals(BottomTabIcons.TIKTOK, Settings.BOTTOM_TAB_ICON_STYLE.defaultValue);
        assertTrue(Settings.BOTTOM_TAB_ICON_STYLE.rebootApp);
        assertEquals(BottomTabIcons.KEEP, BottomTabIcons.version());
    }

    @Test public void eachPickAnswersTheVersionTikTokKnows() {
        Settings.BOTTOM_TAB_ICON_STYLE.save(BottomTabIcons.ORIGINAL);
        assertEquals(0, BottomTabIcons.version());
        Settings.BOTTOM_TAB_ICON_STYLE.save(BottomTabIcons.NEW_STYLE_1);
        assertEquals(2, BottomTabIcons.version());
        Settings.BOTTOM_TAB_ICON_STYLE.save(BottomTabIcons.NEW_STYLE_2);
        assertEquals(5, BottomTabIcons.version());
    }

    @Test public void eachNewSetHasAPictureOfEveryTab() {
        assertEquals("icon_bitmap_exp_02_icon_home_light",
                BottomTabPictures.file("HOME", BottomTabIcons.NEW_STYLE_1, false, false));
        assertEquals("icon_bitmap_exp_05_icon_home_dark",
                BottomTabPictures.file("HOME", BottomTabIcons.NEW_STYLE_2, false, true));
        assertEquals("the second new set has no filled pictures of its own", "icon_bitmap_exp_02_icon_home_fill_dark",
                BottomTabPictures.file("HOME", BottomTabIcons.NEW_STYLE_2, true, true));
        assertEquals("Create is light on a dark screen", "icon_bitmap_exp_02_icon_color_create_light",
                BottomTabPictures.file("PUBLISH", BottomTabIcons.NEW_STYLE_2, true, true));
        for (String style : new String[]{BottomTabIcons.NEW_STYLE_1, BottomTabIcons.NEW_STYLE_2}) {
            for (String key : new String[]{"HOME", "FRIENDS", DiscoverTab.FILTER_KEY, DiscoverTab.COMMUNITY_FILTER_KEY,
                    BottomNavigationTabOptions.MALL, "PUBLISH", "INBOX", "PROFILE"}) {
                assertNotNull(style + " " + key, BottomTabPictures.file(key, style, false, false));
            }
            assertNull(BottomTabPictures.file("search", style, false, false));
        }
        assertNull(BottomTabPictures.file("HOME", BottomTabIcons.ORIGINAL, false, false));
        assertNull(BottomTabPictures.file("HOME", BottomTabIcons.TIKTOK, false, false));
    }

    @Test @SuppressWarnings("deprecation")
    public void theOriginalPicturesAreTheOnesLoadedWithANewerSets() {
        Resources app = RuntimeEnvironment.getApplication().getResources();
        Resources tiktok = new Resources(app.getAssets(), app.getDisplayMetrics(), app.getConfiguration()) {
            @Override public int getIdentifier(String name, String type, String owner) {
                if (name.equals("icon_bitmap_exp_02_icon_home_light")) return 101;
                return name.equals("icon_bitmap_exp_02_icon_color_create_dark") ? 102 : 0;
            }

            @Override public String getResourceTypeName(int id) {
                return id < 200 ? "raw" : "drawable";
            }
        };
        BottomTabPictures.loadedForTests = "150,151,150,151,201,202,101;201,202,150,151,201,202,101;203,204,203,204,102";
        try {
            assertEquals("closed", 201, BottomTabPictures.original(tiktok, "app", "HOME", false, true));
            assertEquals("open", 202, BottomTabPictures.original(tiktok, "app", "HOME", true, false));
            assertEquals("Create on a light screen", 203, BottomTabPictures.original(tiktok, "app", "PUBLISH", true, false));
            assertEquals("Create on a dark screen", 204, BottomTabPictures.original(tiktok, "app", "PUBLISH", false, true));
            assertEquals("not loaded by this build", 0, BottomTabPictures.original(tiktok, "app", "INBOX", false, false));
            assertEquals(0, BottomTabPictures.original(tiktok, "app", "search", false, false));
        } finally {
            BottomTabPictures.loadedForTests = "";
        }
    }

    @Test @Config(sdk = 35, qualifiers = "xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aPictureOfAnotherDensityIsShownWhole() {
        Bitmap image = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        for (int x = 20; x < 110; x++) for (int y = 30; y < 100; y++) image.setPixel(x, y, 0xFFFF0000);
        for (int density : new int[]{160, 480}) {
            image.setDensity(density);
            Bitmap shown = ((BitmapDrawable) BottomTabPictures.trimmed(RuntimeEnvironment.getApplication(), image, null)).getBitmap();
            int drawn = 0;
            for (int x = 0; x < shown.getWidth(); x++) {
                for (int y = 0; y < shown.getHeight(); y++) if (shown.getPixel(x, y) >>> 24 != 0) drawn++;
            }
            assertEquals("at " + density + " dpi", 90 * 70, drawn);
        }
    }

    @Test public void theBarKeepsTheSetItStartedWith() {
        Settings.BOTTOM_TAB_ICON_STYLE.save(BottomTabIcons.NEW_STYLE_1);
        BottomTabIcons.version();
        Settings.BOTTOM_TAB_ICON_STYLE.save(BottomTabIcons.ORIGINAL);
        assertTrue(BottomTabIcons.isDrawn(BottomTabIcons.NEW_STYLE_1));
        assertFalse(BottomTabIcons.isDrawn(BottomTabIcons.ORIGINAL));
    }

    @Test public void aValueFromAnotherBuildLeavesItToTikTok() {
        Settings.BOTTOM_TAB_ICON_STYLE.save("something_else");
        assertEquals(BottomTabIcons.KEEP, BottomTabIcons.version());
    }

    @Test public void pausedHushfeedLeavesItToTikTok() {
        Settings.BOTTOM_TAB_ICON_STYLE.save(BottomTabIcons.NEW_STYLE_1);
        setPaused(true);
        assertEquals(BottomTabIcons.KEEP, BottomTabIcons.version());
    }
}
