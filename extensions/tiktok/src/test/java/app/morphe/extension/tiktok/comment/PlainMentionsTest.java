/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;

import android.graphics.Color;
import android.text.TextPaint;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Plain names in comments (#777): an @name paints in the comment's own color, not TikTok's blue. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class PlainMentionsTest {
    private static final int TIKTOK_BLUE = 0xFF8CC5FA;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.COMMENT_PLAIN_MENTIONS.save(false);
        PausedProcess.set(false);
    }

    @After
    public void tearDown() {
        Settings.COMMENT_PLAIN_MENTIONS.save(false);
        PausedProcess.set(false);
    }

    @Test
    public void aNameTakesTheCommentsTextColorWhileTheSwitchIsOn() {
        TextPaint paint = new TextPaint();
        paint.setColor(Color.WHITE);
        assertEquals(TIKTOK_BLUE, PlainMentions.color(paint, TIKTOK_BLUE));
        Settings.COMMENT_PLAIN_MENTIONS.save(true);
        assertEquals(Color.WHITE, PlainMentions.color(paint, TIKTOK_BLUE));
        paint.setColor(Color.BLACK);
        assertEquals(Color.BLACK, PlainMentions.color(paint, TIKTOK_BLUE));
        PausedProcess.set(true);
        assertEquals(TIKTOK_BLUE, PlainMentions.color(paint, TIKTOK_BLUE));
        PausedProcess.set(false);
        assertEquals(TIKTOK_BLUE, PlainMentions.color(null, TIKTOK_BLUE));
    }
}
