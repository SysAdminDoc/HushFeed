/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Looper;
import android.widget.FrameLayout;
import android.widget.TextView;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Comment text color (#732): the comment's own words, and nothing else in its row. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CommentTextColorTest {
    private static final int TIKTOK = 0xFF161823;
    private static final int PICKED = 0xFF00AA88;
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private FrameLayout cell;
    private TextView name;
    private TextView words;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        cell = new FrameLayout(activity);
        name = new TextView(activity);
        name.setText("River");
        words = new TextView(activity);
        for (TextView view : new TextView[]{name, words}) {
            view.setTextColor(TIKTOK);
            cell.addView(view);
        }
        activity.setContentView(cell);
    }

    @After public void tearDown() {
        Settings.COLOR_COMMENT_TEXT.resetToDefault();
        PausedProcess.set(false);
    }

    private void bind(String said) {
        CommentTextColor.onCellBound(cell, said);
        words.setText(said);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void onlyTheCommentsWordsTakeTheColorAndTheyGiveItBack() {
        bind("so good");
        assertEquals(TIKTOK, words.getCurrentTextColor());

        Settings.COLOR_COMMENT_TEXT.save("#00AA88");
        assertTrue(CommentTextColor.watches());
        bind("so good");
        assertEquals(PICKED, words.getCurrentTextColor());
        assertEquals(TIKTOK, name.getCurrentTextColor());

        // A recycled row: TikTok writes its own color for the next comment, and ours follows.
        words.setTextColor(0xFFFFFFFF);
        bind("where is this from?");
        assertEquals(PICKED, words.getCurrentTextColor());

        Settings.COLOR_COMMENT_TEXT.resetToDefault();
        assertTrue("a row still wears it", CommentTextColor.watches());
        bind("where is this from?");
        assertEquals("the last color TikTok wrote", 0xFFFFFFFF, words.getCurrentTextColor());
        assertFalse(CommentTextColor.watches());
    }

    @Test public void aPausedHushfeedGivesTheColorBackOnTheNextBind() {
        Settings.COLOR_COMMENT_TEXT.save("#00AA88");
        bind("so good");
        assertEquals(PICKED, words.getCurrentTextColor());
        PausedProcess.set(true);
        bind("so good");
        assertEquals(TIKTOK, words.getCurrentTextColor());
    }
}
