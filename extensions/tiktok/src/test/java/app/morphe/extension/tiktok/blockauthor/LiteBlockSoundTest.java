/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.blockauthor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.feedfilter.SoundIdentity;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Block sound on TikTok Lite (#860): a long press on a feed cell's music disc blocks the sound of
 * the video that cell's author row bound last, into the list the feed filter reads.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiteBlockSoundTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private String previousIds;
    private String previousNames;
    private boolean previousHide;

    /** Lite's sound model, by the getters SoundIdentity reads. */
    public static final class Music {
        private final String mid;

        Music(String mid) {
            this.mid = mid;
        }

        public String getMid() {
            return mid;
        }

        public String getMusicName() {
            return "Song " + mid;
        }

        public String getAuthorName() {
            return "Band";
        }
    }

    /** Lite's video model, by its sound getter. */
    public static final class Video {
        private final Music music;

        Video(String mid) {
            this.music = new Music(mid);
        }

        public Object getMusic() {
            return music;
        }
    }

    @Before public void setUp() {
        LiteBlockSound.resetForTests();
        PausedProcess.set(false);
        previousIds = Settings.BLOCKED_SOUND_IDS.savedValue();
        previousNames = Settings.BLOCKED_SOUND_NAMES.savedValue();
        previousHide = Settings.HIDE_BLOCKED_SOUNDS.savedValue();
        Settings.BLOCKED_SOUND_IDS.save("");
        Settings.BLOCKED_SOUND_NAMES.save("");
        Settings.HIDE_BLOCKED_SOUNDS.save(true);
    }

    @After public void reset() {
        LiteBlockSound.resetForTests();
        PausedProcess.set(false);
        Settings.BLOCKED_SOUND_IDS.save(previousIds);
        Settings.BLOCKED_SOUND_NAMES.save(previousNames);
        Settings.HIDE_BLOCKED_SOUNDS.save(previousHide);
    }

    /** A cell with its author row's name view and its disc, bound to the video with sound [mid]. */
    private static View[] cell(Activity activity, LinearLayout feed, String mid) {
        FrameLayout cell = new FrameLayout(activity);
        LinearLayout row = new LinearLayout(activity);
        TextView name = new TextView(activity);
        View disc = new View(activity);
        row.addView(name);
        cell.addView(row);
        cell.addView(disc);
        feed.addView(cell);
        LiteBlockSound.install(cell);
        LiteBlockSound.bind(name, new Video(mid));
        return new View[]{cell, disc};
    }

    @Test public void aLongPressBlocksTheSoundOfTheVideoInTheDiscsOwnCell() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout feed = new LinearLayout(activity);
        activity.setContentView(feed);
        View disc = cell(activity, feed, "7012")[1];
        cell(activity, feed, "999");

        assertTrue(LiteBlockSound.onLongPress(disc));
        assertTrue(SoundIdentity.containsEntry(Settings.BLOCKED_SOUND_IDS.get(), "7012"));
        assertFalse(SoundIdentity.containsEntry(Settings.BLOCKED_SOUND_IDS.get(), "999"));
        assertEquals("", Settings.BLOCKED_SOUND_NAMES.get());
    }

    @Test public void withBlockedSoundsOffTheLongPressIsLeftToLite() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout feed = new LinearLayout(activity);
        activity.setContentView(feed);
        View disc = cell(activity, feed, "7012")[1];
        Settings.HIDE_BLOCKED_SOUNDS.save(false);

        assertFalse(LiteBlockSound.onLongPress(disc));
        assertEquals("", Settings.BLOCKED_SOUND_IDS.get());
    }
}
