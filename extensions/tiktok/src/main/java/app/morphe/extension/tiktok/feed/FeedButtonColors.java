/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.settings.preference.AnimatedText;

/** Black ink on idle rail buttons, leaving TikTok's reaction pictures and animations intact. */
final class FeedButtonColors {
    private static final ColorFilter BLACK = new PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN);
    private static final ColorStateList COUNT = new ColorStateList(new int[][]{new int[0]}, new int[]{Color.BLACK});
    private static final Map<View, FeedButtonColors> HELD = new WeakHashMap<>();

    private boolean found;
    private boolean reaction;
    private ColorFilter imageFilter;
    private ColorStateList textColors;

    private FeedButtonColors() {}

    static boolean active() {
        return !HELD.isEmpty();
    }

    private static FeedButtonColors hold(View view) {
        FeedButtonColors ink = HELD.get(view);
        if (ink == null) {
            ink = new FeedButtonColors();
            HELD.put(view, ink);
        }
        return ink;
    }

    static void icon(View view, boolean reaction) {
        if (!(view instanceof ImageView)) return;
        FeedButtonColors ink = hold(view);
        ink.found = true;
        ink.reaction = reaction;
    }

    static void count(TextView text) {
        // A gradient on the paint would cover the chosen text color.
        AnimatedText.takeOff(text);
        hold(text).found = true;
    }

    /** The walk drops recycled views. The frame pass catches selections that don't trigger layout. */
    static void refresh(View walked) {
        View window = walked == null ? null : walked.getRootView();
        if (HELD.isEmpty()) return;
        Iterator<Map.Entry<View, FeedButtonColors>> it = HELD.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<View, FeedButtonColors> entry = it.next();
            View view = entry.getKey();
            FeedButtonColors ink = entry.getValue();
            // A second window can lay out while this one is still visible.
            if (window != null && view.isAttachedToWindow() && view.getRootView() != window) continue;
            boolean keep = window != null ? ink.found : view.isAttachedToWindow();
            if (window != null) ink.found = false;
            if (!keep) it.remove();
            if (view instanceof ImageView) {
                ink.paint((ImageView) view, keep);
            } else {
                TextView text = (TextView) view;
                if (text.getTextColors() != COUNT) ink.textColors = text.getTextColors();
                ColorStateList wanted = keep ? COUNT : ink.textColors;
                if (text.getTextColors() != wanted) text.setTextColor(wanted);
            }
        }
    }

    private static boolean selected(ImageView image) {
        if (image.isSelected() || image.isActivated() || image.isPressed()) return true;
        if (image.getDrawable() == null) return false;
        for (int state : image.getDrawable().getState()) {
            if (state == android.R.attr.state_selected || state == android.R.attr.state_activated
                    || state == android.R.attr.state_pressed || state == android.R.attr.state_checked) return true;
        }
        return false;
    }

    private void paint(ImageView image, boolean keep) {
        // Like and Save both use a state list for the idle and selected pictures. A Lottie
        // animation temporarily replaces it. Never tint that sequence or the picked color.
        boolean idle = keep && !selected(image)
                && (!reaction || image.getDrawable() instanceof StateListDrawable);
        ColorFilter current = image.getColorFilter();
        if (current != BLACK) imageFilter = current;
        ColorFilter wanted = idle ? BLACK : imageFilter;
        if (current != wanted) image.setColorFilter(wanted);
    }
}
