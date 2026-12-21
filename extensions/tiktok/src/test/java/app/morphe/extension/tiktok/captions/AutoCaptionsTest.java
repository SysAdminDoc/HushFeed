/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.captions;

import static android.media.AudioManager.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.captions.CaptionToolsTest.CaptionActivity;
import app.morphe.extension.tiktok.captions.CaptionToolsTest.Video;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AutoCaptionsTest {
    private ActivityController<CaptionActivity> owner;
    private CaptionActivity activity;
    private AudioManager audio;
    private FrameLayout content;
    private FrameLayout first;

    @Before public void open() {
        owner = Robolectric.buildActivity(CaptionActivity.class).setup().visible();
        activity = owner.get();
        Utils.setContext(activity);
        audio = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
        audio.setRingerMode(RINGER_MODE_NORMAL);
        audio.setStreamVolume(STREAM_MUSIC, audio.getStreamMaxVolume(STREAM_MUSIC), 0);
        content = new FrameLayout(activity);
        first = new FrameLayout(activity);
        content.addView(first);
        activity.setContentView(content);
        owner.windowFocusChanged(true);
        reset();
        CaptionTools.onVideoChanged("first");
    }

    private void reset() {
        pause(false);
        Settings.KEEP_CAPTIONS_CLEAR_DISPLAY.save(false);
        Settings.AUTO_CAPTIONS_SILENT.save(false);
        Settings.AUTO_CAPTIONS_LOW_VOLUME.save(false);
        Settings.AUTO_CAPTIONS_VOLUME_PERCENT.save(10);
        CaptionTools.resetForTests();
    }

    @After public void close() {
        reset();
        owner.close();
    }

    @Test public void quietPhoneAloneChangesNothingAndPauseGivesTheCueBack() {
        audio.setRingerMode(RINGER_MODE_SILENT);
        audio.setStreamVolume(STREAM_MUSIC, 0, 0);
        CaptionTools.onClear(new Video("first"), true);
        CaptionTools.onCaption(first, "first", "HIDDEN", "First cue");
        assertFalse(shows("First cue"));
        Settings.AUTO_CAPTIONS_SILENT.save(true);
        CaptionTools.onSettingChanged();
        assertTrue(shows("First cue"));
        pause(true);
        CaptionTools.onSettingChanged();
        assertFalse(shows("First cue"));
        CaptionTools.onCaption(first, null, "HIDDEN", "Next cue");
        assertFalse(shows("Next cue"));
        assertEquals(RINGER_MODE_SILENT, audio.getRingerMode());
        assertEquals(0, audio.getStreamVolume(STREAM_MUSIC));
    }

    @Test public void ringerChangesAndEarlySwipeCuesFollowTheCurrentVideo() {
        Settings.AUTO_CAPTIONS_SILENT.save(true);
        CaptionTools.onCaption(first, "first", "HIDDEN", "First cue");
        CaptionTools.onClear(new Video("first"), true);
        assertFalse(shows("First cue"));
        ringer(RINGER_MODE_VIBRATE);
        assertTrue(shows("First cue"));
        FrameLayout second = new FrameLayout(activity);
        content.addView(second);
        CaptionTools.onCaption(second, "second", "HIDDEN", "Incoming");
        CaptionTools.onClear(new Video("second"), true);
        assertFalse(shows("Incoming"));
        CaptionTools.onVideoChanged("second");
        assertTrue(shows("Incoming"));
        assertFalse(shows("First cue"));
        ringer(RINGER_MODE_NORMAL);
        assertFalse(shows("Incoming"));
        ringer(RINGER_MODE_SILENT);
        assertTrue(shows("Incoming"));
        CaptionTools.onCaption(second, null, "HIDDEN", "");
        assertFalse(shows("Incoming"));
        ringer(RINGER_MODE_NORMAL);
        ringer(RINGER_MODE_VIBRATE);
        assertFalse(shows("Incoming"));
    }

    @Test public void thresholdIncludesTheChosenLevelAndZeroMeansMuted() {
        Settings.AUTO_CAPTIONS_LOW_VOLUME.save(true);
        Settings.AUTO_CAPTIONS_VOLUME_PERCENT.save(0);
        audio.setRingerMode(RINGER_MODE_SILENT);
        CaptionTools.onClear(new Video("first"), true);
        CaptionTools.onCaption(first, "first", "HIDDEN", "Quiet");
        assertFalse(shows("Quiet"));
        volume(0);
        assertTrue(shows("Quiet"));
        volume(1);
        assertFalse(shows("Quiet"));
        Settings.AUTO_CAPTIONS_VOLUME_PERCENT.save(100);
        volume(audio.getStreamMaxVolume(STREAM_MUSIC));
        assertTrue(shows("Quiet"));
        Settings.AUTO_CAPTIONS_VOLUME_PERCENT.save(99);
        CaptionTools.onSettingChanged();
        assertFalse(shows("Quiet"));
        Settings.AUTO_CAPTIONS_SILENT.save(true);
        CaptionTools.onSettingChanged();
        assertTrue(shows("Quiet"));
        volume(0);
        ringer(RINGER_MODE_NORMAL);
        assertTrue(shows("Quiet"));
        volume(audio.getStreamMaxVolume(STREAM_MUSIC));
        assertFalse(shows("Quiet"));
    }

    @Test public void aManualCaptionSurvivesSoundChangesAndBackgrounding() {
        Settings.KEEP_CAPTIONS_CLEAR_DISPLAY.save(true);
        Settings.AUTO_CAPTIONS_SILENT.save(true);
        CaptionTools.onClear(new Video("first"), true);
        CaptionTools.onCaption(first, "first", "EXPANDED", "Manual");
        ringer(RINGER_MODE_SILENT);
        assertTrue(shows("Manual"));
        ringer(RINGER_MODE_NORMAL);
        assertTrue(shows("Manual"));
        CaptionTools.onCaption(first, null, "HIDDEN", "Hidden");
        assertFalse(shows("Hidden"));
        ringer(RINGER_MODE_SILENT);
        assertTrue(shows("Hidden"));
        owner.windowFocusChanged(false);
        assertFalse(shows("Hidden"));
        ringer(RINGER_MODE_NORMAL);
        owner.windowFocusChanged(true);
        assertFalse(shows("Hidden"));
        ringer(RINGER_MODE_VIBRATE);
        assertTrue(shows("Hidden"));
        content.removeView(first);
        assertFalse(shows("Hidden"));
    }

    @Test public void aStaleTranslationOrDuplicateTrackStaysHiddenUntilTikTokAcceptsIt() {
        Settings.AUTO_CAPTIONS_SILENT.save(true);
        audio.setRingerMode(RINGER_MODE_VIBRATE);
        Video video = new Video("first");
        CaptionTools.onClear(video, true);
        CaptionTools.onTrackFiltered(video, 0, 1);
        CaptionTools.onCaption(first, "first", "HIDDEN", "Stale");
        assertFalse(shows("Stale"));
        ringer(RINGER_MODE_NORMAL);
        ringer(RINGER_MODE_SILENT);
        assertFalse(shows("Stale"));
        CaptionTools.onTrackFiltered(video, 1, 0);
        assertFalse(CaptionTools.expandForSound(first, null, "HIDDEN", "Duplicate"));
        CaptionTools.onCaption(first, null, "HIDDEN", "Duplicate");
        assertFalse(shows("Duplicate"));
        CaptionTools.onTrackFiltered(video, 0, 0);
        assertTrue(CaptionTools.expandForSound(first, null, "HIDDEN", "Available"));
        CaptionTools.onCaption(first, null, "HIDDEN", "Available");
        assertTrue(shows("Available"));
    }

    private void ringer(int mode) {
        audio.setRingerMode(mode);
        changed(RINGER_MODE_CHANGED_ACTION);
        assertEquals(mode, audio.getRingerMode());
    }

    private void volume(int value) {
        audio.setStreamVolume(STREAM_MUSIC, value, 0);
        changed("android.media.VOLUME_CHANGED_ACTION");
        assertEquals(value, audio.getStreamVolume(STREAM_MUSIC));
    }

    private void changed(String action) {
        activity.sendBroadcast(new Intent(action));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void pause(boolean value) {
        ReflectionHelpers.callStaticMethod(Setting.class, "setPausedForProcess",
                ReflectionHelpers.ClassParameter.from(boolean.class, value));
    }

    private boolean shows(String line) {
        return shows(activity.getWindow().getDecorView(), line);
    }

    private static boolean shows(View view, String line) {
        if (view instanceof TextView) return view.isShown() && line.contentEquals(((TextView) view).getText());
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (shows(group.getChildAt(i), line)) return true;
            }
        }
        return false;
    }
}
