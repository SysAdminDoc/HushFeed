/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.shared.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import app.morphe.extension.shared.Utils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowProcess;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Find the switch causing this: what it names, and that nothing saved changes on the way. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SwitchSearchTest {
    private static final int CHANGED = 40, OTHERS = 20;
    private static List<Setting<?>> changed, others;

    private Context context;

    /** Once, from a test: a setting can't be made before there is a context, nor twice. */
    private static void createSettings() {
        if (changed != null) return;
        changed = new ArrayList<>();
        others = new ArrayList<>();
        for (int index = 0; index < CHANGED; index++) changed.add(new BooleanSetting("search_test_changed_" + index, false));
        for (int index = 0; index < OTHERS; index++) others.add(new BooleanSetting("search_test_default_" + index, true));
    }

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        createSettings();
        HushfeedPause.resetForTests();
        SwitchSearch.finish(context);
        SwitchSearch.resetForTests();
        new File(context.getFilesDir(), HushfeedPause.START_RECORD_NAME).delete();
        for (Setting<?> setting : changed) ((BooleanSetting) setting).save(true);
    }

    @After public void tearDown() {
        setUp();
    }

    private static boolean on(Setting<?> setting) {
        return (Boolean) setting.get();
    }

    private void restart() {
        SwitchSearch.resetForTests();
        SwitchSearch.atProcessStart(context);
        Setting.restAgain();
    }

    /** Answers as somebody would whose problem needs every one of {@code culprits} off. */
    private SwitchSearch search(Setting<?>... culprits) {
        assertTrue(SwitchSearch.begin(context, changed, others, Collections.emptyMap()));
        for (int restarts = 0; restarts < 40; restarts++) {
            restart();
            SwitchSearch search = SwitchSearch.current();
            assertNotNull(search);
            boolean gone = culprits.length > 0;
            for (Setting<?> culprit : culprits) gone &= !on(culprit);
            for (Setting<?> setting : changed) assertEquals("saved values stay", true, setting.savedValue());
            assertTrue(search.answer(context, gone));
            if (search.isOver()) return search;
        }
        throw new AssertionError("the search never ended");
    }

    @Test public void namesTheOneSwitchOrThePairBehindAProblem() {
        for (int index = 0; index < CHANGED; index++) {
            SwitchSearch search = search(changed.get(index));
            assertEquals(Collections.singletonList(changed.get(index).key), search.foundKeys());
            assertTrue("restarts: " + search.steps(), search.steps() <= 8);
            SwitchSearch.finish(context);
        }

        // One that's on by default comes up when the reader's own choices aren't it.
        assertEquals(Collections.singletonList(others.get(13).key), search(others.get(13)).foundKeys());
        SwitchSearch.finish(context);

        SwitchSearch pair = search(changed.get(4), changed.get(31));
        List<String> found = pair.foundKeys();
        Collections.sort(found);
        assertEquals(Arrays.asList(changed.get(31).key, changed.get(4).key), found);
        assertTrue(SwitchSearch.lastResult(context).contains(changed.get(31).key));

        assertTrue(pair.turnOffFound());
        SwitchSearch.finish(context);
        restart();
        assertNull(SwitchSearch.current());
        for (int index = 0; index < CHANGED; index++) assertEquals(index != 4 && index != 31, on(changed.get(index)));
    }

    @Test public void saysSoWhenItIsNoneOfThemAfterTwoRestarts() {
        SwitchSearch search = search();
        assertEquals(2, search.steps());
        assertTrue(search.foundKeys().isEmpty());
    }

    @Test public void anAbandonedSearchPutsEverythingBack() {
        // Stop.
        assertTrue(SwitchSearch.begin(context, changed, others, Collections.emptyMap()));
        restart();
        assertFalse(on(changed.get(0)));
        SwitchSearch.finish(context);
        assertTrue(on(changed.get(0)));

        // TikTok crashed while the question was up. Robolectric's own process id is 0, which no app has.
        ShadowProcess.setPid(4321);
        assertTrue(SwitchSearch.begin(context, changed, others, Collections.emptyMap()));
        restart();
        assertFalse(on(changed.get(0)));
        HushfeedPause.write(new File(context.getFilesDir(), HushfeedPause.START_RECORD_NAME),
                android.os.Process.myPid() + " 1000 crashed");
        restart();
        assertEquals(SwitchSearch.Ended.CRASH, SwitchSearch.takeEnded());
        assertNull(SwitchSearch.current());
        for (Setting<?> setting : changed) assertTrue(on(setting));

        // A later start has nothing left to end.
        restart();
        assertEquals(SwitchSearch.Ended.NO, SwitchSearch.takeEnded());
    }
}
