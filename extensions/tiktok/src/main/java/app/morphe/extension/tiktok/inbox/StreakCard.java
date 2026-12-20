/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Locale;

import app.morphe.extension.tiktok.settings.L10n;

/** A snapshot of what the user entered. Preview and MP4 draw the same portrait frame. */
public final class StreakCard {
    public static final int ANIMATION_MS = 2000;
    private static final int GOLD = 0xffffd59c, CREAM = 0xfffff7ee;
    private static final Typeface HEAVY = Typeface.create("sans-serif-black", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final int days;
    private final String friends, messages, mine, theirs, pet;
    private final Bitmap myPhoto, theirPhoto;
    private final String daysLabel, friendsLabel, messagesLabel, petLabel;

    public StreakCard(Context context, int days, String friends, String messages, String mine, String theirs,
            String pet, Bitmap myPhoto, Bitmap theirPhoto) {
        this.days = days;
        this.friends = friends;
        this.messages = messages;
        this.mine = handle(mine);
        this.theirs = handle(theirs);
        this.pet = pet;
        this.myPhoto = myPhoto;
        this.theirPhoto = theirPhoto;
        daysLabel = L10n.t(context, "Streak days");
        friendsLabel = L10n.t(context, "Days as friends");
        messagesLabel = L10n.t(context, "Messages");
        petLabel = L10n.t(context, "Streak Pet");
    }

    private static String handle(String value) {
        String name = value.trim().replaceFirst("^@+", "");
        return name.isEmpty() ? "" : "@" + name;
    }

    String description() {
        return daysLabel + " " + days + (mine.isEmpty() ? "" : ", " + mine)
                + (theirs.isEmpty() ? "" : ", " + theirs)
                + (friends.isEmpty() ? "" : ", " + friendsLabel + " " + friends)
                + (messages.isEmpty() ? "" : ", " + messagesLabel + " " + messages)
                + (pet.isEmpty() ? "" : ", " + petLabel + " " + pet);
    }

    int countAt(long elapsed) {
        float t = Math.max(0f, Math.min(1f, elapsed / 1600f));
        return t >= 1f ? days : Math.min(days - 1, (int) (days * (1 - (1 - t) * (1 - t))));
    }

    public void draw(Canvas canvas, int width, int height, long elapsed) {
        int saved = canvas.save();
        float scale = Math.min(width / 360f, height / 640f);
        canvas.translate((width - 360 * scale) / 2f, (height - 640 * scale) / 2f);
        canvas.scale(scale, scale);
        canvas.clipRect(0, 0, 360, 640);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setShader(new RadialGradient(180, 258, 407,
                new int[]{0xffab3e50, 0xff4c2049, 0xff161328}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 360, 640, paint);
        paint.setShader(null);
        float time = Math.min(1f, elapsed / (float) ANIMATION_MS);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(0x30ffd59c);
        canvas.drawCircle(180, 296, 215, paint);
        canvas.drawCircle(180, 296, 221, paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 32; i++) {
            float x = 8 + i * 137 % 344;
            float y = 30 + i * 83 % 600 - time * (i % 3 + 1) * 10;
            if (x > 38 && x < 322 && y > 60 && y < 575) continue;
            paint.setColor(i % 2 == 0 ? 0x99ffb580 : 0x88fff3d1);
            canvas.drawCircle(x, y, i % 3 + 1, paint);
        }
        boolean first = !mine.isEmpty() || myPhoto != null;
        boolean second = !theirs.isEmpty() || theirPhoto != null;
        boolean stats = !friends.isEmpty() || !messages.isEmpty();
        int offset = (first || second ? 0 : -62) + (stats ? 0 : 46) + (pet.isEmpty() ? 18 : 0);
        canvas.translate(0, offset);
        if (first) avatar(canvas, paint, mine, myPhoto, second ? 110 : 180, 0xffff9a74);
        if (second) avatar(canvas, paint, theirs, theirPhoto, first ? 250 : 180, 0xffa6cfec);
        if (first && second) star(canvas, paint, 180, 104, 9);
        float pulse = (float) Math.sin(time * Math.PI * 3);
        star(canvas, paint, 111, 209, 7 + 2 * pulse);
        star(canvas, paint, 243, 239, 10 - 2 * pulse);
        flame(canvas, paint, pulse);
        text(canvas, paint, Integer.toString(countAt(elapsed)), 180, 316, 294, 112, CREAM, HEAVY);
        text(canvas, paint, daysLabel, 180, 385, 290, 24, GOLD, MEDIUM);
        if (stats) {
            paint.setColor(0x22ffffff);
            canvas.drawRoundRect(31, 427, 329, 505, 24, 24, paint);
            boolean pair = !friends.isEmpty() && !messages.isEmpty();
            if (pair) canvas.drawRect(179.5f, 445, 180.5f, 487, paint);
            if (!friends.isEmpty()) stat(canvas, paint, friends, friendsLabel, pair ? 105 : 180, pair);
            if (!messages.isEmpty()) stat(canvas, paint, messages, messagesLabel, pair ? 255 : 180, pair);
        }
        if (!pet.isEmpty()) {
            int y = stats ? 542 : 451;
            text(canvas, paint, petLabel, 180, y, 270, 14, GOLD, MEDIUM);
            text(canvas, paint, pet, 180, y + 24, 270, 21, CREAM, HEAVY);
        }
        canvas.restoreToCount(saved);
    }

    private static void avatar(Canvas canvas, Paint p, String name, Bitmap photo, int x, int color) {
        p.setColor(CREAM);
        canvas.drawCircle(x, 104, 35, p);
        p.setColor(color);
        canvas.drawCircle(x, 104, 32, p);
        if (photo != null) {
            Path mask = new Path();
            mask.addCircle(x, 104, 32, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(mask);
            canvas.drawBitmap(photo, null, new RectF(x - 32, 72, x + 32, 136), p);
            canvas.restoreToCount(save);
        } else {
            String initial = name.substring(1, name.offsetByCodePoints(1, 1)).toUpperCase(Locale.ROOT);
            text(canvas, p, initial, x, 104, 45, 32, 0xff321b39, HEAVY);
        }
        text(canvas, p, name, x, 156, 133, 15, CREAM, MEDIUM);
    }

    private static void stat(Canvas canvas, Paint p, String number, String label, int x, boolean pair) {
        int limit = pair ? 128 : 270;
        text(canvas, p, number, x, 456, limit, 27, CREAM, HEAVY);
        text(canvas, p, label, x, 483, limit, 14, GOLD, MEDIUM);
    }

    private static void text(Canvas canvas, Paint p, String value, int x, int y, int width, int size,
            int color, Typeface face) {
        if (value.isEmpty()) return;
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(color);
        p.setTypeface(face);
        p.setTextSize(size);
        float measured = p.measureText(value);
        if (measured > width) p.setTextSize(size * width / measured);
        canvas.drawText(value, x, y - (p.ascent() + p.descent()) * 0.5f, p);
    }

    private static void star(Canvas canvas, Paint p, int x, int y, float r) {
        p.setColor(GOLD);
        Path sparkle = new Path();
        sparkle.moveTo(x, y - r);
        sparkle.quadTo(x, y, x + r, y);
        sparkle.quadTo(x, y, x, y + r);
        sparkle.quadTo(x, y, x - r, y);
        sparkle.quadTo(x, y, x, y - r);
        canvas.drawPath(sparkle, p);
    }

    private static void flame(Canvas canvas, Paint p, float pulse) {
        Path fire = new Path();
        fire.moveTo(172 + 5 * pulse, 179);
        fire.cubicTo(192, 190, 197, 201, 195, 215);
        fire.quadTo(204, 210, 204, 199);
        fire.cubicTo(235, 239, 200, 262, 180, 262);
        fire.cubicTo(154, 262, 130, 237, 157, 210);
        fire.quadTo(176, 192, 172 + 5 * pulse, 179);
        p.setShader(new LinearGradient(180, 181, 180, 260, 0xffffc24b, 0xffff5160, Shader.TileMode.CLAMP));
        canvas.drawPath(fire, p);
        p.setShader(null);
        star(canvas, p, 180, 231, 18 + 3 * pulse);
    }
}
