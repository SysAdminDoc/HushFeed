/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.FrameSaver;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Hands a paused video's frame, a photo post's picture or a cropped part of one to an app that
 * translates pictures (#765): Google Translate when it takes one, then the Google app, whose Lens
 * does, then whatever else on the phone accepts a picture. TikTok has no translator for pictures.
 */
final class PictureTranslate {
    /** The longest side sent. Lens reads small print at this size, and it's quick to hand over. */
    static final int MAX_SIDE = 1600;
    private static final int JPEG_QUALITY = 88;

    static final String TRANSLATE_APP = "com.google.android.apps.translate";
    static final String GOOGLE_APP = "com.google.android.googlequicksearchbox";

    /** A folder of the cache TikTok's own file provider already shares from. */
    private static final String FOLDER = "picture";
    private static final String FILE_PREFIX = "hushfeed_translate_";
    private static final String FILE_PROVIDER = "androidx.core.content.FileProvider";

    /** Turns the file into an address other apps can read. A test stands in its own. */
    interface Address {
        Uri of(Context context, File file) throws Exception;
    }

    static Address address = PictureTranslate::providerAddress;

    private static final AtomicBoolean BUSY = new AtomicBoolean();

    private PictureTranslate() {
    }

    /** The post paused under {@code icon}: a photo post's picture, or the video's frame. */
    static void pausedPost(Activity activity, View icon) {
        Object aweme = GestureActions.onScreenAweme();
        if (GestureActions.isPhotoPost(aweme)) {
            photo(activity, icon);
            return;
        }
        FrameSaver.onScreen(activity, aweme, MAX_SIDE, frame -> {
            // No frame at all is what a photo post TikTok didn't mark as one looks like.
            if (frame == null) photo(activity, icon);
            else send(activity, frame);
        });
    }

    private static void photo(Activity activity, View icon) {
        View content = activity.findViewById(android.R.id.content);
        ImageView picture = null;
        if (content != null && icon != null) {
            int[] at = new int[2];
            icon.getLocationInWindow(at);
            picture = ScreenPicture.at(content, at[0] + icon.getWidth() / 2, at[1] + icon.getHeight() / 2);
        }
        if (picture == null) couldNotRead();
        else ScreenPicture.read(activity, picture, null, read -> send(activity, read));
    }

    /** Writes {@code picture} for other apps to read, off the main thread, then opens one. */
    static void send(Activity activity, Bitmap picture) {
        if (picture == null) {
            couldNotRead();
            return;
        }
        // A second tap while the first is still being written would open the app twice.
        if (!BUSY.compareAndSet(false, true)) return;
        Context app = activity.getApplicationContext();
        WeakReference<Activity> screen = new WeakReference<>(activity);
        boolean queued = Utils.runOnBackgroundThread(() -> {
            Uri written = null;
            try {
                written = address.of(app, write(app, picture));
            } catch (Exception | OutOfMemoryError failure) {
                Logger.printException(() -> "Could not write the picture to translate", failure);
            }
            Uri uri = written;
            Utils.runOnMainThread(() -> {
                BUSY.set(false);
                Activity on = screen.get();
                if (uri == null) couldNotRead();
                else if (on != null && !on.isFinishing() && !on.isDestroyed()) open(on, uri);
            });
        });
        if (!queued) {
            BUSY.set(false);
            couldNotRead();
        }
    }

    private static void couldNotRead() {
        Utils.showToastShort(L10n.t("The picture couldn't be read. Try again."));
    }

    /** At most {@link #MAX_SIDE} on its longer side, on white, since a JPEG has no clear parts. */
    static Bitmap ready(Bitmap picture) {
        float scale = Math.min(1f, (float) MAX_SIDE / Math.max(picture.getWidth(), picture.getHeight()));
        int width = Math.max(1, Math.round(picture.getWidth() * scale));
        int height = Math.max(1, Math.round(picture.getHeight() * scale));
        Bitmap ready = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(ready);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(picture, null, new RectF(0, 0, width, height),
                new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return ready;
    }

    static File write(Context context, Bitmap picture) throws IOException {
        File folder = new File(context.getCacheDir(), FOLDER);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder for the picture");
        // Only the last one is kept: the app it went to has read the ones before.
        File[] older = folder.listFiles((in, name) -> name.startsWith(FILE_PREFIX));
        if (older != null) {
            for (File file : older) {
                if (!file.delete()) Logger.printInfo(() -> "An older picture to translate stayed behind");
            }
        }
        File file = new File(folder, FILE_PREFIX + System.currentTimeMillis() + ".jpg");
        try (OutputStream out = new FileOutputStream(file)) {
            if (!ready(picture).compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                throw new IOException("The picture couldn't be written as a JPEG");
            }
        }
        return file;
    }

    private static Uri providerAddress(Context context, File file) throws Exception {
        Method method = Reflect.requiredMethod(Reflect.requiredClass(FILE_PROVIDER, PausedVideoButtons.FAMILY),
                "getUriForFile", PausedVideoButtons.FAMILY, Context.class, String.class, File.class);
        if (method == null) return null;
        return (Uri) method.invoke(null, context, context.getPackageName() + ".fileprovider", file);
    }

    /** Opens the first app that takes the picture, or says there's none. */
    static void open(Activity activity, Uri uri) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("image/jpeg")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        // The app picked reads the file through this grant.
        send.setClipData(ClipData.newRawUri(null, uri));
        PackageManager packages = activity.getPackageManager();
        for (String app : new String[]{TRANSLATE_APP, GOOGLE_APP}) {
            Intent to = new Intent(send).setPackage(app);
            if (!packages.queryIntentActivities(to, 0).isEmpty() && start(activity, to)) return;
        }
        if (!packages.queryIntentActivities(send, 0).isEmpty()
                && start(activity, Intent.createChooser(send, null))) return;
        Utils.showToastLong(L10n.t("No app here reads pictures. Install the Google app."));
    }

    private static boolean start(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException refused) {
            Logger.printInfo(() -> "An app didn't take the picture to translate: " + refused);
            return false;
        }
    }
}
