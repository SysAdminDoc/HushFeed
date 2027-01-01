/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsSeekBar;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.settings.Settings;

/**
 * Glass progress bar (#866): a round tube of the bottom bar's glass that TikTok's progress line
 * runs through, with the video blurred behind it on Android 12 and newer.
 *
 * <p>The frame around TikTok's seek bar gets the glass as its background, so the line, its chapter
 * marks and the handle stay TikTok's own and draw over it, and hiding or fading the bar takes the
 * glass with it. The tube sits where the line is, not across the whole frame: the frame is as
 * tall as the part you can drag.
 */
public final class GlassSeekbar {
    /** Thicker than the handle while the video plays (4dp) and paused (8dp). */
    private static final float TUBE_DP = 12f;
    /** With Bigger progress bar handle, whose handle is 12dp. */
    private static final float BIG_HANDLE_TUBE_DP = 16f;

    /** Frames holding the glass, with the background each had, which is none on TikTok's own. */
    private static final Map<View, Drawable> ORIGINALS = new WeakHashMap<>();

    private GlassSeekbar() {
    }

    /** Called on each progress report with the frame that holds the seek bar. */
    public static void apply(View frame) {
        if (frame == null) return;
        Drawable current = frame.getBackground();
        if (Settings.GLASS_SEEKBAR.get()) {
            if (current instanceof StoriesPillGlass.Glass) {
                ((StoriesPillGlass.Glass) current).follow(frame);
                return;
            }
            ORIGINALS.put(frame, current);
            frame.setBackground(new StoriesPillGlass.Glass(
                    frame.getResources().getDisplayMetrics().density, Settings.GLASS_SEEKBAR));
            return;
        }
        if (!ORIGINALS.containsKey(frame)) return;
        Drawable original = ORIGINALS.remove(frame);
        if (current instanceof StoriesPillGlass.Glass) {
            ((StoriesPillGlass.Glass) current).release();
            frame.setBackground(original);
        }
    }

    /** The tube in {@code frame}'s own coordinates, or nothing while there is no seek bar to run it behind. */
    static List<Rect> panes(View frame, float density) {
        View bar = seekBarIn(frame);
        if (bar == null || bar.getVisibility() != View.VISIBLE || bar.getAlpha() == 0f
                || bar.getWidth() == 0 || frame.getHeight() == 0) {
            return Collections.emptyList();
        }
        Rect at = new Rect(0, 0, bar.getWidth(), bar.getHeight());
        if (bar != frame) ((ViewGroup) frame).offsetDescendantRectToMyCoords(bar, at);
        int tall = Math.min(frame.getHeight(),
                Math.round((Settings.SEEKBAR_BIG_HANDLE.get() ? BIG_HANDLE_TUBE_DP : TUBE_DP) * density));
        // The line runs through the middle of the seek bar's own padding, and its ends are round,
        // so the tube reaches half its height past them where there's room.
        int middle = (at.top + bar.getPaddingTop() + at.bottom - bar.getPaddingBottom()) / 2;
        int top = Math.max(0, Math.min(frame.getHeight() - tall, middle - tall / 2));
        int left = Math.max(0, at.left + bar.getPaddingLeft() - tall / 2);
        int right = Math.min(frame.getWidth(), at.right - bar.getPaddingRight() + tall / 2);
        if (right - left < tall) return Collections.emptyList();
        return Collections.singletonList(new Rect(left, top, right, top + tall));
    }

    private static View seekBarIn(View view) {
        if (view instanceof AbsSeekBar) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = seekBarIn(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }
}
