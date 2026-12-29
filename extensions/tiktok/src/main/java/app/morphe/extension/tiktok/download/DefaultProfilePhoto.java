/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.Arrays;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * TikTok's default profile picture, the plain gray one an account starts with, back as your photo
 * (#815). TikTok's Change photo sheet has no remove option, so this gives it two ways back, both
 * through TikTok's own upload: a Use default photo row in that sheet, which hands the picture to
 * the same crop and upload step a gallery pick goes to, and a settings button that saves the
 * picture to Pictures/Hushfeed to pick with Upload photo. Nothing here talks to TikTok's servers.
 *
 * <p>TikTok ships the picture as a 72 pixel PNG (raw/icon_color_default_avatar_square), too small
 * to upload, so it's drawn here at 720 pixels from the same shapes and colors: a light silhouette,
 * head over shoulders, on the gray the avatar style fills an empty picture with.
 */
public final class DefaultProfilePhoto {
    static final String FAMILY = "default profile photo";
    /** The side of the drawn picture, the size TikTok's own medium avatar comes in. */
    static final int SIZE = 720;
    /** TikTok's gray behind an empty picture (the avatar style's placeholder color). */
    static final int BACKGROUND = 0xFFD0D1D3;
    /** The silhouette's color, read off TikTok's square default picture. */
    static final int SILHOUETTE = 0xFFF3F3F4;
    static final String GALLERY_FOLDER = "Pictures/Hushfeed";
    static final String FILE_NAME = "tiktok-default-profile-photo.png";
    private static final String CACHE_FOLDER = "hushfeed-default-photo";

    /** The step after a pick, as the row's tap calls it. Swapped in tests. */
    interface Crop {
        void open(Object helper, Uri picture, int requestCode);
    }

    static Crop crop = (helper, picture, requestCode) ->
            openCrop(helper, picture, false, requestCode, null, false, null);

    private DefaultProfilePhoto() {
    }

    /** The upload helper of the Change photo sheet being built, handed over as the sheet reads it. */
    private static volatile WeakReference<Object> sheetHelper = new WeakReference<>(null);

    static boolean rowEnabled() {
        return SettingsStatus.defaultPhotoRowEnabled && Settings.DEFAULT_PROFILE_PHOTO_ROW.get();
    }

    // The Change photo sheet's row. The patch builds the row like TikTok's own and fills in these.

    /**
     * The sheet's upload helper, right where the sheet reads it, a few lines before its rows are
     * built. The row's tap is made in the same call, so it gets this sheet's helper.
     */
    public static void rememberHelper(Object helper) {
        sheetHelper = new WeakReference<>(helper);
    }

    /** The row's label. */
    public static String rowTitle() {
        return L10n.t("Use default photo");
    }

    /** The row's icon: TikTok's person icon, or the sheet's own [fallback] on a build without one. */
    public static int rowIcon(int fallback) {
        int id = ResourceUtils.getIdentifier(ResourceType.RAW, "icon_person_circle");
        if (id <= 0) id = ResourceUtils.getIdentifier(ResourceType.RAW, "icon_person");
        return id > 0 ? id : fallback;
    }

    /**
     * The row's tap, for the upload helper of the sheet it goes in. It writes the picture to
     * TikTok's cache and hands that file to the helper's crop step, the one a picked picture
     * goes to, so TikTok crops and uploads it like any other.
     */
    public static View.OnClickListener rowTap() {
        WeakReference<Object> held = sheetHelper;
        return view -> pick(view.getContext(), held.get());
    }

    /** The sheet's rows with the default photo row last, or as they were with the switch off. */
    public static Object[] withRow(Object[] rows, Object row) {
        try {
            if (rows == null || row == null || !rowEnabled()) return rows;
            Object[] more = Arrays.copyOf(rows, rows.length + 1);
            more[rows.length] = row;
            HookStatus.bound(FAMILY, "change photo row");
            return more;
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "change photo row", failure);
            return rows;
        }
    }

    static void pick(Context context, Object helper) {
        try {
            if (helper == null) throw new IllegalStateException("the sheet's upload helper is gone");
            File picture = writeCacheCopy(context);
            crop.open(helper, Uri.fromFile(picture), pickRequestCode());
            HookStatus.bound(FAMILY, "change photo row tap");
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "change photo row tap", failure);
            Logger.printException(() -> "Could not hand the default photo to TikTok's crop", failure);
            Utils.showToastShort(L10n.t("Couldn't open the default photo. Try again."));
        }
    }

    // Filled in at patch time.

    /** The request code of TikTok's own gallery pick for a profile photo. */
    public static int pickRequestCode() {
        return 0;
    }

    /** TikTok's upload helper's step after a pick: crop [picture] and upload it as your photo. */
    public static void openCrop(Object helper, Uri picture, boolean fromCamera, int requestCode,
                                Intent result, boolean fromAiFlow, String pathMode) {
    }

    // The picture.

    /** The default picture, [size] pixels square. */
    static Bitmap render(int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(BACKGROUND);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(SILHOUETTE);
        float unit = size / 72f;
        // Read off TikTok's 72 pixel picture: a head of radius 13.5 centered at (36, 32.5), and
        // shoulders whose top is at 49, the top of a circle of radius 29.5.
        canvas.drawCircle(36 * unit, 32.5f * unit, 13.5f * unit, paint);
        canvas.drawCircle(36 * unit, 78.5f * unit, 29.5f * unit, paint);
        return bitmap;
    }

    /** Writes the picture as a PNG to [file]. */
    static void writePng(File file) throws IOException {
        Bitmap bitmap = render(SIZE);
        try (OutputStream output = new FileOutputStream(file)) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IOException("The default photo didn't encode");
            }
        } finally {
            bitmap.recycle();
        }
    }

    /** The picture in TikTok's cache, written fresh, for the crop step to read. */
    static File writeCacheCopy(Context context) throws IOException {
        File folder = new File(context.getCacheDir(), CACHE_FOLDER);
        if (!folder.mkdirs() && !folder.isDirectory()) throw new IOException("Could not make " + folder);
        File file = new File(folder, FILE_NAME);
        writePng(file);
        return file;
    }

    // The settings button.

    /** Saves the picture to Pictures/Hushfeed off the main thread and says where it went. */
    public static void saveToGallery(Context context) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        Utils.runOnBackgroundThread(() -> {
            try {
                saveToGalleryNow(app);
                Utils.showToastShort(L10n.t(app, "Saved to Pictures/Hushfeed"));
            } catch (Throwable failure) {
                Logger.printException(() -> "Could not save the default photo", failure);
                Utils.showToastShort(L10n.t(app, "Couldn't save the default photo. Try again."));
            }
        });
    }

    /** Saves the picture to Pictures/Hushfeed and returns the name it landed under. */
    static String saveToGalleryNow(Context context) throws IOException {
        File source = File.createTempFile("default-photo", ".png", context.getCacheDir());
        try {
            writePng(source);
            return MediaFileWriter.publishForResult(context, source, FILE_NAME, "image/png",
                    GALLERY_FOLDER, false).name;
        } finally {
            if (!source.delete()) source.deleteOnExit();
        }
    }
}
