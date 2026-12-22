/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.settings.preference.AnimatedText;

/** Black ink and outlines on idle rail buttons, leaving TikTok's reaction pictures and animations intact. */
final class FeedButtonColors {
    private static final ColorFilter BLACK = new PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN);
    /** Takes the solid picture away under an outline (#760). */
    private static final ColorFilter CLEAR = new PorterDuffColorFilter(Color.TRANSPARENT, PorterDuff.Mode.SRC_IN);
    private static final ColorStateList COUNT = new ColorStateList(new int[][]{new int[0]}, new int[]{Color.BLACK});
    private static final Map<View, FeedButtonColors> HELD = new WeakHashMap<>();
    private static final Paint BLACK_LAYER = new Paint();
    static { BLACK_LAYER.setColorFilter(BLACK); }

    private boolean found;
    private boolean reaction;
    private boolean black;
    /** The button's index in the rail when it's drawn as an outline (#760), or 0. */
    private int outline;
    private RailOutlineIcons.Over over;
    private Drawable imageForeground;
    /** The picture {@link #usual} was last asked about, and its answer. */
    private Drawable asked;
    private boolean usual;
    private ColorFilter imageFilter;
    /** Whether the view draws through {@link #BLACK_LAYER}, and the layer it had before. */
    private boolean layered;
    private int imageLayer;
    private ColorStateList textColors;
    /** The background {@link #clear} took away, and how solid it was. */
    private Drawable ground;
    private int groundAlpha;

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

    /** {@code outline} is the button's index in the rail to draw it as an outline, or 0. */
    static void icon(View view, boolean reaction, boolean black, int outline) {
        if (!(view instanceof ImageView)) return;
        FeedButtonColors ink = hold(view);
        ink.found = true;
        ink.reaction = reaction;
        ink.black = black;
        if (ink.outline != outline) ink.asked = null;
        ink.outline = outline;
    }

    static void count(TextView text) {
        // A gradient on the paint would cover the chosen text color.
        AnimatedText.takeOff(text);
        hold(text).found = true;
    }

    /** Takes away the background under black ink, which can't be read on a dark one. */
    static void ground(View view) {
        if (view instanceof ImageView || view instanceof TextView) return;
        hold(view).found = true;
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
            } else if (!(view instanceof TextView)) {
                ink.clear(view, keep);
            } else {
                TextView text = (TextView) view;
                if (text.getTextColors() != COUNT) ink.textColors = text.getTextColors();
                ColorStateList wanted = keep ? COUNT : ink.textColors;
                if (text.getTextColors() != wanted) text.setTextColor(wanted);
            }
        }
    }

    private void clear(View view, boolean keep) {
        Drawable now = view.getBackground();
        if (now != ground) {
            // Shared with every other view that has this background until it's mutated.
            ground = now == null ? null : now.mutate();
            groundAlpha = now == null ? 255 : now.getAlpha();
        }
        if (ground == null) return;
        int wanted = keep ? 0 : groundAlpha;
        if (ground.getAlpha() == wanted) return;
        ground.setAlpha(wanted);
        // A plain color reports its own alpha here, then takes that share of whatever it's given.
        if (ground.getAlpha() != wanted) ground.setAlpha(255);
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

    /** Whether a reaction shows its selected picture. Pressing one doesn't change its picture. */
    private static boolean picked(ImageView image) {
        if (image.isSelected()) return true;
        Drawable now = image.getDrawable();
        if (now == null) return false;
        for (int state : now.getState()) {
            if (state == android.R.attr.state_selected) return true;
        }
        return false;
    }

    /** Whether the button's outline goes over the picture it has now. */
    private boolean outlined(ImageView image, boolean keep) {
        if (!keep || outline == 0 || reaction && picked(image)) return false;
        Drawable now = image.getDrawable();
        if (now == null) return false;
        if (asked != now) {
            asked = now;
            usual = RailOutlineIcons.stock(image, now, outline);
        }
        if (!usual) return false;
        Bitmap picture = RailOutlineIcons.picture(image, outline);
        if (over == null || over.picture != picture) {
            over = picture == null ? null : new RailOutlineIcons.Over(image, picture);
        }
        return over != null;
    }

    /** Black over everything the view draws, with its picture left alone. */
    private void layer(ImageView image, boolean on) {
        if (on) {
            if (!layered) imageLayer = image.getLayerType();
            // An animation that ran on a layer hands it back without its paint. The same paint
            // again redraws nothing.
            image.setLayerType(View.LAYER_TYPE_HARDWARE, BLACK_LAYER);
        } else if (layered) {
            image.setLayerType(imageLayer, null);
        }
        layered = on;
    }

    private void paint(ImageView image, boolean keep) {
        // Like and Save both use a state list for the idle and selected pictures. A Lottie
        // animation temporarily replaces it. Never tint that sequence or the picked color.
        boolean idle = keep && black && !selected(image)
                && (!reaction || image.getDrawable() instanceof StateListDrawable);
        ColorFilter current = image.getColorFilter();
        if (current != BLACK && current != CLEAR) imageFilter = current;
        boolean outlined = outlined(image, keep);
        // TikTok's icons keep their own color as a filter inside. One on the view wipes it, and goes
        // on wiping it from every later icon even once it's off, which left Auto scroll's black.
        boolean icon = idle && !outlined && RailOutlineIcons.isIcon(image.getDrawable());
        layer(image, icon);
        ColorFilter wanted = outlined ? CLEAR : idle && !icon ? BLACK : imageFilter;
        if (current != wanted) image.setColorFilter(wanted);
        Drawable foreground = image.getForeground();
        if (outlined) {
            over.setColorFilter(black ? BLACK : imageFilter);
            if (foreground != over) {
                if (!(foreground instanceof RailOutlineIcons.Over)) imageForeground = foreground;
                image.setForeground(over);
            }
        } else if (foreground instanceof RailOutlineIcons.Over) {
            image.setForeground(imageForeground);
        }
    }
}
