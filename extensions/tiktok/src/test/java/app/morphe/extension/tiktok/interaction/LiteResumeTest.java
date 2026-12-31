/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.HashMap;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * TikTok Lite's resume after scrolling (#860): what its player session's pause keeps, and what
 * goes into Lite's start map when the same video is prepared again.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiteResumeTest {
    private static final String VIDEO = "7301234567890123456";

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.RESUME_VIDEO_AFTER_SCROLL.resetToDefault();
        ResumeVideoAfterScrollPatch.resetForTests();
    }

    @After
    public void tearDown() {
        Settings.RESUME_VIDEO_AFTER_SCROLL.resetToDefault();
        ResumeVideoAfterScrollPatch.resetForTests();
    }

    private static Map<Object, Object> prepare(String video) {
        Map<Object, Object> starts = new HashMap<>();
        ResumeVideoAfterScrollPatch.queueLiteStart(starts, video);
        return starts;
    }

    @Test
    public void aVideoScrolledAwayFromStartsWhereItWasLeft() {
        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, 12_500, 30_000, 0);
        assertEquals(12_500L, prepare(VIDEO).get(VIDEO));
        assertTrue("another video starts at its start", prepare("7300000000000000001").isEmpty());

        // A stop, a release or sleep pauses again once the engine is gone: -1 leaves the position be.
        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, -1, -1, 0);
        // So does a pause in the first second.
        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, 400, 30_000, 0);
        assertEquals(12_500L, prepare(VIDEO).get(VIDEO));
    }

    @Test
    public void aVideoThatPlayedToTheEndStartsOver() {
        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, 12_500, 30_000, 0);
        // Lite loops a finished video, so the pause after a finish is early in the next loop.
        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, 4_000, 30_000, 1);
        assertTrue(prepare(VIDEO).isEmpty());

        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, 12_500, 30_000, 0);
        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, 30_000, 30_000, 0);
        assertTrue(prepare(VIDEO).isEmpty());
    }

    @Test
    public void litesOwnStartWins() {
        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, 12_500, 30_000, 0);
        Map<Object, Object> starts = new HashMap<>();
        starts.put(VIDEO, 8_000L);
        ResumeVideoAfterScrollPatch.queueLiteStart(starts, VIDEO);
        assertEquals(8_000L, starts.get(VIDEO));
    }

    @Test
    public void onlyTheNewestFiftyVideosKeepAPosition() {
        for (int i = 0; i < ResumeVideoAfterScrollPatch.LITE_POSITIONS + 10; i++) {
            ResumeVideoAfterScrollPatch.recordLitePosition("video" + i, 5_000 + i, 60_000, 0);
        }
        for (int i = 0; i < 10; i++) assertNull(prepare("video" + i).get("video" + i));
        int newest = ResumeVideoAfterScrollPatch.LITE_POSITIONS + 9;
        assertEquals(5_000L + newest, prepare("video" + newest).get("video" + newest));
        assertEquals(5_010L, prepare("video10").get("video10"));
    }

    @Test
    public void switchedOffNothingIsKeptOrHandedBack() {
        ResumeVideoAfterScrollPatch.recordLitePosition(VIDEO, 12_500, 30_000, 0);
        Settings.RESUME_VIDEO_AFTER_SCROLL.save(false);
        assertTrue(prepare(VIDEO).isEmpty());
        ResumeVideoAfterScrollPatch.recordLitePosition("7300000000000000002", 9_000, 30_000, 0);
        Settings.RESUME_VIDEO_AFTER_SCROLL.save(true);
        assertTrue(prepare("7300000000000000002").isEmpty());
    }
}
