/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import app.morphe.extension.tiktok.SettingsContextRule;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BottomBarPictureTest {
    private static final Rect ALL = new Rect(0, 0, 600, 140);
    private static final Rect BAR = new Rect(0, 40, 600, 140);

    @Rule public final SettingsContextRule context = new SettingsContextRule();

    /** The editor's bar has no finger on it, so nothing swells its highlight first. */
    @Test public void aHighlightNobodyPressedIsRound() {
        BottomBarPicture picture = new BottomBarPicture(2f);
        BottomBarPicture.Look look = new BottomBarPicture.Look();
        look.seeThrough = look.floating = look.glass = true;
        Rect room = new Rect();
        picture.tabRoom(BAR, look, room);
        RectF lens = new RectF();
        RectF tab = new RectF(room.left, room.top, room.left + room.width() / 5f, room.bottom);
        assertTrue(picture.highlight(tab, 5, BAR, look, lens));
        Bitmap without = drawn(picture, look, null);
        Bitmap with = drawn(picture, look, lens);
        int left = (int) Math.ceil(lens.left) + 2, top = (int) Math.ceil(lens.top) + 2;
        assertEquals("the highlight has square corners", without.getPixel(left, top), with.getPixel(left, top));
        int x = (int) lens.centerX(), y = (int) lens.centerY();
        assertNotEquals("there's no highlight", without.getPixel(x, y), with.getPixel(x, y));
    }

    private static Bitmap drawn(BottomBarPicture picture, BottomBarPicture.Look look, RectF lens) {
        Bitmap bitmap = Bitmap.createBitmap(ALL.width(), ALL.height(), Bitmap.Config.ARGB_8888);
        picture.draw(new Canvas(bitmap), ALL, BAR, look, lens, 0f, 0f);
        return bitmap;
    }
}
