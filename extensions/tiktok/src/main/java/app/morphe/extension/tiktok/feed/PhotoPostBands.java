/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.interaction.GestureActions;

/**
 * What draws from edge to edge over the last photo post on screen, and from where to where, for the
 * diagnostic export. A thin dark line shows on photo posts only and goes in Clear display (#777): it's
 * either a view of its own or the seam between two others, and this list tells which.
 */
final class PhotoPostBands implements LogBufferManager.ReportSection {
    static final String TITLE = "LAST PHOTO POST, TOP TO BOTTOM";
    /** How long a post is on screen before it's read, so its caption and bars have come in. */
    static final long SETTLED_MS = 1200;
    private static final long EVERY_MS = 500;
    private static final int MOST = 60;
    /** A view this thin is told even with nothing it draws itself. */
    private static final int THIN_DP = 8;

    private static final PhotoPostBands INSTANCE = new PhotoPostBands();
    private static volatile List<String> last = Collections.emptyList();
    private static String asked;
    private static long lookedAt = -EVERY_MS;
    private static boolean installed;

    private PhotoPostBands() {
    }

    /** One overlay pass: a photo post that wasn't read yet is, once it has settled. */
    static void look(Activity activity) {
        long now = SystemClock.uptimeMillis();
        if (now - lookedAt < EVERY_MS) return;
        lookedAt = now;
        try {
            String id = photoPost();
            if (id == null || id.equals(asked)) return;
            asked = id;
            View content = activity.findViewById(android.R.id.content);
            if (content == null) return;
            content.postDelayed(() -> {
                if (id.equals(photoPost())) read(content);
                else if (id.equals(asked)) asked = null;
            }, SETTLED_MS);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not look at the photo post", failure);
        }
    }

    private static String photoPost() {
        Object aweme = GestureActions.onScreenAweme();
        return Reflect.property(aweme, "getPhotoModeImageInfo", "photoModeImageInfo") != null
                ? Reflect.string(aweme, "getAid", "aid") : null;
    }

    private static void read(View content) {
        List<String> bands = new ArrayList<>();
        int[] at = new int[2];
        content.getLocationInWindow(at);
        bands.add("Screen " + content.getWidth() + "x" + content.getHeight() + " from " + at[1]);
        read(content, content, at, bands);
        last = bands;
        if (installed) return;
        installed = true;
        LogBufferManager.registerReportSection(INSTANCE);
    }

    private static void read(View view, View content, int[] at, List<String> bands) {
        if (bands.size() > MOST || view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return;
        view.getLocationInWindow(at);
        int top = at[1], bottom = top + Math.round(view.getHeight() * view.getScaleY());
        // Drawn in the order they're listed: a later one is over an earlier one.
        if (view.getWidth() >= content.getWidth() * 9 / 10 && view.getHeight() > 0
                && Math.abs(at[0]) < content.getWidth() / 2 && bottom > 0 && top < content.getHeight()) {
            String draws = draws(view);
            boolean thin = view.getHeight() <= THIN_DP * content.getResources().getDisplayMetrics().density;
            if (draws != null || thin) {
                bands.add(top + " to " + bottom + " " + name(view) + (draws == null ? "" : ", " + draws)
                        + (view.getAlpha() == 1f ? "" : String.format(Locale.ROOT, ", alpha %.2f", view.getAlpha())));
            }
        }
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) read(group.getChildAt(i), content, at, bands);
    }

    /** What {@code view} draws of its own, or null for nothing. */
    private static String draws(View view) {
        Drawable background = view.getBackground();
        if (background instanceof ColorDrawable) {
            int color = ((ColorDrawable) background).getColor();
            return color >>> 24 == 0 ? picture(view) : String.format(Locale.ROOT, "color #%08X", color);
        }
        return background != null ? background.getClass().getSimpleName() : picture(view);
    }

    private static String picture(View view) {
        return view instanceof ImageView && ((ImageView) view).getDrawable() != null ? "picture" : null;
    }

    private static String name(View view) {
        try {
            if (view.getId() != View.NO_ID) return view.getResources().getResourceEntryName(view.getId());
        } catch (Resources.NotFoundException ignored) {
            // An id made at run time has no name.
        }
        return view.getClass().getSimpleName();
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    public List<String> lines() {
        return last;
    }

    static PhotoPostBands sectionForTests() {
        return INSTANCE;
    }

    static void resetForTests() {
        last = Collections.emptyList();
        asked = null;
        lookedAt = -EVERY_MS;
    }
}
