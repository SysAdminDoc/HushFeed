/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Repeat a section: the player loops between the picked start and end until another video plays. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "en")
public class RepeatSectionTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    private static final String VIDEO = "123";
    private static final long LENGTH = 20_000;
    private final Object player = new Object();
    private final List<Long> seeks = new ArrayList<>();
    private Activity activity;

    @Before public void start() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setActivity(activity);
        SettingsStatus.shareSheetEnabled = true;
        Settings.REPEAT_IN_HOLD_MENU.save(true);
        RepeatSection.resetForTests();
        RepeatSection.seeker = (controller, target, length) -> {
            assertSame(player, controller);
            assertEquals(LENGTH, length);
            seeks.add(target);
            return true;
        };
    }

    @After public void reset() {
        RepeatSection.resetForTests();
        Settings.REPEAT_IN_HOLD_MENU.resetToDefault();
        SettingsStatus.shareSheetEnabled = false;
        Utils.setActivity(null);
        activity.finish();
    }

    private void tick(String id, long position) {
        RepeatSection.onProgress(player, id, position, LENGTH);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void later(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test public void theVideoLoopsBetweenTheStartAndTheEnd() {
        tick(VIDEO, 1_000);
        assertTrue(RepeatSection.start(VIDEO, 5_000, 8_000));
        assertEquals(List.of(5_000L), seeks);

        for (long at = 5_000; at < 8_000; at += 500) tick(VIDEO, at);
        assertEquals("nothing moves inside the section", 1, seeks.size());
        tick(VIDEO, 8_100);
        assertEquals(List.of(5_000L, 5_000L), seeks);
        // Late ticks from before the seek landed don't ask again.
        tick(VIDEO, 8_200);
        assertEquals(2, seeks.size());

        // The seek landed on a frame just before the start, and playing into the section is fine.
        tick(VIDEO, 4_700);
        tick(VIDEO, 4_950);
        tick(VIDEO, 5_200);
        assertEquals(2, seeks.size());
        tick(VIDEO, 8_050);
        assertEquals(3, seeks.size());
        // A seek that never lands is asked for again after a while.
        later(RepeatSection.SETTLE_MS + 1);
        tick(VIDEO, 8_300);
        assertEquals(4, seeks.size());
    }

    @Test public void aReplayOrADragToBeforeTheStartComesBack() {
        tick(VIDEO, 6_000);
        RepeatSection.start(VIDEO, 5_000, LENGTH);
        tick(VIDEO, 5_100);
        tick(VIDEO, 19_600);
        assertEquals("the end stays clear of the video's last moment", 1, seeks.size());
        tick(VIDEO, LENGTH - RepeatSection.END_ROOM_MS);
        assertEquals(2, seeks.size());
        tick(VIDEO, 5_100);
        // TikTok replays the whole video when a tick near the end was missed.
        tick(VIDEO, 100);
        assertEquals(List.of(5_000L, 5_000L, 5_000L), seeks);
    }

    @Test public void anotherVideoOrTheSwitchEndsIt() {
        tick(VIDEO, 6_000);
        RepeatSection.start(VIDEO, 5_000, 8_000);
        tick("456", 100);
        assertNull(RepeatSection.repeating(VIDEO));
        tick(VIDEO, 9_000);
        assertEquals("back on the video, it plays on", 1, seeks.size());

        RepeatSection.start(VIDEO, 5_000, 8_000);
        Settings.REPEAT_IN_HOLD_MENU.save(false);
        tick(VIDEO, 9_000);
        assertNull(RepeatSection.repeating(VIDEO));
        assertEquals(2, seeks.size());
        assertFalse("not the video playing", RepeatSection.start("456", 0, 5_000));
    }

    @Test public void theChoiceStartsWhereTheVideoIsAndReadsBothTimesOut() {
        tick(VIDEO, 4_700);
        assertTrue(RepeatSection.choose(activity, VIDEO));
        AlertDialog dialog = (AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        SeekBar from = find(dialog, "start_slider");
        SeekBar to = find(dialog, "end_slider");
        assertEquals("Section start", from.getContentDescription());
        assertEquals("0:04.5", from.getStateDescription());
        assertEquals("Section end", to.getContentDescription());
        assertEquals("0:20.0", to.getStateDescription());

        View later = find(dialog, "start_later");
        assertEquals("Start later", later.getContentDescription());
        later.performClick();
        TextView label = find(dialog, "start");
        assertEquals("Section start: 0:05.0", label.getText().toString());
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, label.getAccessibilityLiveRegion());
        assertEquals("the video shows the new start", List.of(5_000L), seeks);

        // The ends can't cross: a second is the least there is between them.
        for (int i = 0; i < 40; i++) find(dialog, "end_earlier").performClick();
        assertEquals("0:06.0", to.getStateDescription());
        assertEquals(12, to.getProgress());
        find(dialog, "end_later").performClick();
        seeks.clear();

        // Ticks while the choice is up don't fight the sliders.
        tick(VIDEO, 9_000);
        assertEquals(List.of(), seeks);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        later(100);
        assertEquals(List.of(5_000L), seeks);
        assertEquals("Repeating 0:05.0 to 0:06.5", ShadowToast.getTextOfLatestToast());
        tick(VIDEO, 5_100);
        tick(VIDEO, 6_600);
        assertEquals(List.of(5_000L, 5_000L), seeks);

        // Opened again, it holds the section and can stop it.
        RepeatSection.choose(activity, VIDEO);
        dialog = (AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertEquals("0:05.0", ((SeekBar) find(dialog, "start_slider")).getStateDescription());
        assertEquals("0:06.5", ((SeekBar) find(dialog, "end_slider")).getStateDescription());
        assertEquals("Stop repeating", dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        later(100);
        assertNull(RepeatSection.repeating(VIDEO));
    }

    @Test public void onlyAVideoLongEnoughAndPlayingIsOffered() {
        assertFalse(RepeatSection.offeredFor(VIDEO));
        RepeatSection.onProgress(player, VIDEO, 0, 1_500);
        assertFalse(RepeatSection.offeredFor(VIDEO));
        tick(VIDEO, 0);
        assertTrue(RepeatSection.offeredFor(VIDEO));
        assertFalse(RepeatSection.offeredFor("456"));
        assertFalse(RepeatSection.choose(activity, "456"));
        SettingsStatus.shareSheetEnabled = false;
        assertFalse(RepeatSection.offeredFor(VIDEO));
    }

    @SuppressWarnings("unchecked")
    private static <T extends View> T find(AlertDialog dialog, String tag) {
        View found = dialog.getWindow().getDecorView().findViewWithTag("repeat_section_" + tag);
        assertNotNull(tag, found);
        return (T) found;
    }
}
