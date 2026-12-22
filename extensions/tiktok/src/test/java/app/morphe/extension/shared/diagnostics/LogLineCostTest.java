/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.shared.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SettingsContextRule;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * What one log line costs the thread that writes it (#759). Hooks log from the main thread, a few
 * lines for each video, and a line went through the redactor's dozen patterns seven times.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class LogLineCostTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before public void setUp() {
        BaseSettings.DEBUG.save(false);
        BaseSettings.DEBUG_STACKTRACE.save(false);
        LogBufferManager.clearLogBuffer();
    }

    @After public void tearDown() {
        BaseSettings.DEBUG.resetToDefault();
        BaseSettings.DEBUG_STACKTRACE.resetToDefault();
        LogBufferManager.clearLogBuffer();
    }

    @Test public void anInfoLineIsRedactedOnce() {
        // The first line learns the class, thread and level names.
        Logger.printInfo(() -> "Playback quality high picked 720p");
        int before = DiagnosticRedactor.PASSES.get();
        for (int i = 0; i < 10; i++) {
            int n = i;
            Logger.printInfo(() -> "Playback quality high picked 720p, video " + n);
        }
        assertEquals("passes for ten lines", 10, DiagnosticRedactor.PASSES.get() - before);
        assertTrue(LogBufferManager.buildExportText().contains("picked 720p, video 9"));
    }

    @Test public void aNameSeenBeforeIsStillRedacted() {
        for (int i = 0; i < 3; i++) {
            Logger.diagnosticInfo(DiagnosticCategory.DOWNLOADS, "sessionid=NAME_SENTINEL", () -> "phase=fetch");
            assertFalse(DiagnosticRedactor.redactName("sessionid=NAME_SENTINEL").contains("NAME_SENTINEL"));
        }
        String report = LogBufferManager.snapshotForCrash(10_000);
        assertTrue(report, report.contains("phase=fetch"));
        assertFalse(report, report.contains("NAME_SENTINEL"));
        assertEquals("", DiagnosticRedactor.redactName(null));
    }

    @Test public void aStreamOfNewNamesIsNeverKeptWithoutEnd() {
        for (int i = 0; i < 1000; i++) {
            assertEquals("pool-" + i + "-thread", DiagnosticRedactor.redactName("pool-" + i + "-thread"));
        }
        assertTrue("" + DiagnosticRedactor.namesKept(), DiagnosticRedactor.namesKept() <= 128);
    }
}
