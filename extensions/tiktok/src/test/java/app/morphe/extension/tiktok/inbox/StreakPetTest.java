package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StreakPetTest {
    @Rule public final SettingsContextRule context = new SettingsContextRule();

    @After public void reset() {
        paused(false);
        Settings.HIDE_STREAK_PET.save(false);
        Settings.HIDE_MESSAGE_STREAKS.save(false);
        Settings.HIDE_STREAK_POPUPS.save(false);
    }

    @Test public void onlyTheNativePetTypesAreHiddenAndTheirNeighborsKeepTheirBindings() {
        assertFalse(Settings.HIDE_STREAK_PET.defaultValue);
        Object camera = new Object(), pet = new Object(), share = new Object();
        assertEquals(Arrays.asList(camera, pet, share), page(camera, pet, share));
        assertFalse(StreakPet.hideAction(20, 20));

        Settings.HIDE_STREAK_PET.save(true);
        assertEquals(Arrays.asList(camera, share), page(camera, pet, share));
        assertTrue(StreakPet.hideAction(20, 20));
        assertFalse(StreakPet.hideAction(null, 20));
        assertFalse("the + panel and action bar have different enums", StreakPet.hideAction(4, 20));
        assertTrue("match the host's type rather than a literal", StreakPet.hideAction(306, 306));
        assertFalse(NotificationControls.hideMessageStreaks());
        assertFalse(NotificationControls.hideStreakPopups());
        var invite = new NotificationControlsTest.Notice("streak_pet_invite_banner");
        assertSame(invite, NotificationControls.dmBannerNotice(invite));

        paused(true);
        assertEquals(Arrays.asList(camera, pet, share), page(camera, pet, share));
        assertFalse(StreakPet.hideAction(20, 20));
        paused(false);
        Settings.HIDE_STREAK_PET.save(false);
        Settings.HIDE_MESSAGE_STREAKS.save(true);
        Settings.HIDE_STREAK_POPUPS.save(true);
        assertEquals(Arrays.asList(camera, pet, share), page(camera, pet, share));
        assertFalse(StreakPet.hideAction(20, 20));
    }

    @Test public void theWidgetFrameKeepsItsSizeAndRestoresOnlyWhatWeHid() {
        var frame = new FrameLayout(RuntimeEnvironment.getApplication());
        var child = new View(frame.getContext());
        child.setVisibility(View.GONE);
        frame.addView(child);
        StreakPet.onWidgetCreated(frame);
        assertEquals(View.VISIBLE, frame.getVisibility());

        Settings.HIDE_STREAK_PET.save(true);
        StreakPet.onWidgetCreated(frame);
        child.setVisibility(View.VISIBLE);
        StreakPet.onWidgetCreated(frame);
        assertEquals(View.INVISIBLE, frame.getVisibility());
        assertEquals(View.VISIBLE, child.getVisibility());

        var ineligible = new FrameLayout(frame.getContext());
        ineligible.addView(new View(frame.getContext()));
        ineligible.setVisibility(View.INVISIBLE);
        StreakPet.onWidgetCreated(ineligible);
        var shared = new FrameLayout(frame.getContext());
        shared.addView(new View(frame.getContext()));
        shared.addView(new View(frame.getContext()));
        StreakPet.onWidgetCreated(shared);
        assertEquals("a shared parent stays visible", View.VISIBLE, shared.getVisibility());
        Settings.HIDE_STREAK_PET.save(false);
        StreakPet.onWidgetCreated(frame);
        StreakPet.onWidgetCreated(ineligible);
        assertEquals(View.VISIBLE, frame.getVisibility());
        assertEquals(View.INVISIBLE, ineligible.getVisibility());

        Settings.HIDE_STREAK_PET.save(true);
        StreakPet.onWidgetCreated(frame);
        frame.setVisibility(View.GONE);
        paused(true);
        StreakPet.onWidgetCreated(frame);
        assertEquals("TikTok dismissed it", View.GONE, frame.getVisibility());
    }

    private static List<Object> page(Object camera, Object pet, Object share) {
        var items = new ArrayList<>();
        StreakPet.addShortcut(items, camera, 7, 4);
        StreakPet.addShortcut(items, pet, 4, 4);
        StreakPet.addShortcut(items, share, 8, 4);
        return items;
    }

    private static void paused(boolean value) {
        ReflectionHelpers.callStaticMethod(Setting.class, "setPausedForProcess",
                ReflectionHelpers.ClassParameter.from(boolean.class, value));
    }
}
