/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/** Highlighted commenters (#763), read off the pixels a comment row draws. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CommentHighlightTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int WIDTH = 200, HEIGHT = 60;

    /** The comments, held the way TikTok's list holds the ones it loaded. */
    private final List<Object> loaded = new ArrayList<>();
    private Activity activity;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        Utils.setActivity(activity);
    }

    @After public void tearDown() {
        Settings.HIGHLIGHTED_COMMENTERS.resetToDefault();
        CommentHighlight.refresh();
        activity.finish();
    }

    private View row() {
        View row = new View(activity);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.layout(0, 0, WIDTH, HEIGHT);
        return row;
    }

    private static int pixel(View row, int x) {
        Bitmap drawn = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        row.draw(new Canvas(drawn));
        return drawn.getPixel(x, HEIGHT / 2);
    }

    private int accent() {
        return SettingsUi.accentOn(SettingsUi.isDarkContext(activity));
    }

    private OneCommenterTest.Said by(String uid) {
        OneCommenterTest.Said comment = new OneCommenterTest.Said("c" + uid, uid, "v1");
        loaded.add(comment);
        return comment;
    }

    @Test public void aListedCommentersRowGetsTheEdgeAndLosesItWhenRecycled() {
        Settings.HIGHLIGHTED_COMMENTERS.save("someone, @Name200 ");
        View row = row();
        CommentTools.registerCommentCell(row, by("200"));
        assertEquals(accent(), pixel(row, 0));
        assertNotEquals("a tint over the rest", Color.TRANSPARENT, pixel(row, WIDTH / 2));
        assertTrue(Color.alpha(pixel(row, WIDTH / 2)) < 0x40);
        assertNotEquals(accent(), pixel(row, WIDTH - 1));

        CommentTools.registerCommentCell(row, by("300"));
        assertEquals(Color.TRANSPARENT, pixel(row, 0));
        assertEquals(Color.TRANSPARENT, pixel(row, WIDTH / 2));

        CommentTools.registerCommentCell(row, by("200"));
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        assertEquals("the edge is on the side a row starts at", accent(), pixel(row, WIDTH - 1));
        assertNotEquals(accent(), pixel(row, 0));
    }

    @Test public void anEmptyListDrawsNothing() {
        View row = row();
        CommentTools.registerCommentCell(row, by("200"));
        assertEquals(Color.TRANSPARENT, pixel(row, 0));
        assertFalse(CommentHighlight.watches());
    }

    @Test public void theMenuRowChangesTheListAndTheRowsOnScreen() {
        Settings.HIGHLIGHTED_COMMENTERS.save("someone");
        View row = row();
        CommentTools.registerCommentCell(row, by("200"));
        assertEquals(Color.TRANSPARENT, pixel(row, 0));

        CommentHighlight.change("name200", true);
        assertEquals("someone, name200", Settings.HIGHLIGHTED_COMMENTERS.get());
        assertEquals(accent(), pixel(row, 0));
        CommentHighlight.change("name200", true);
        assertEquals("listed once", "someone, name200", Settings.HIGHLIGHTED_COMMENTERS.get());

        CommentHighlight.change("@NAME200", false);
        assertEquals("someone", Settings.HIGHLIGHTED_COMMENTERS.get());
        assertEquals(Color.TRANSPARENT, pixel(row, 0));
    }
}
