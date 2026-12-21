/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Environment;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.inbox.StreakCard;

/** One silent portrait MP4. Reuse the gallery writer's pending row and failure cleanup. */
public final class StreakCardVideo {
    private static final int FPS = 24;
    private static final int SECONDS = 4;

    private StreakCardVideo() {}

    interface Encode { void write(File output) throws IOException; }
    interface Frame { void add(Bitmap bitmap) throws IOException; }

    public static String export(Context app, StreakCard card) throws IOException {
        return save(app, output -> {
            try (SlideshowEncoder encoder = SlideshowEncoder.open(output,
                    Arrays.asList(new int[]{720, 1280}, new int[]{432, 768}), FPS)) {
                frames(card, encoder.width, encoder.height, image -> encoder.add(image, 1, null));
                encoder.finish();
            }
        });
    }

    static void frames(StreakCard card, int width, int height, Frame target) throws IOException {
        Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(frame);
            for (int i = 0; i < FPS * SECONDS; i++) {
                int time = i * 1000 / FPS;
                // The final two seconds hold the finished card.
                if (time <= StreakCard.ANIMATION_MS) card.draw(canvas, width, height, time);
                target.add(frame);
            }
        } finally {
            frame.recycle();
        }
    }

    static String save(Context app, Encode encoder) throws IOException {
        File staged = MediaCache.createTempFile(app, "streak-card-", ".mp4");
        try {
            encoder.write(staged);
            if (staged.length() == 0) throw new IOException("The streak video has no frames");
            return MediaFileWriter.publish(app, staged, "Streak_" + System.currentTimeMillis() + ".mp4",
                    "video/mp4", Environment.DIRECTORY_MOVIES + "/Hushfeed", true);
        } finally {
            if (!MediaCache.delete(staged)) Logger.printInfo(() -> "Could not remove the temporary streak video");
        }
    }
}
