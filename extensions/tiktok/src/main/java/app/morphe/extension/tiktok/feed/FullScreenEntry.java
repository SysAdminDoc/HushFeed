/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.RelativeLayout;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Keeps TikTok's Full screen button under a wide video while the layer it's in is lifted (#771).
 *
 * <p>The button's slot sits in the widget layer beside the caption, but TikTok hangs it from the
 * picture: aligned to the layer's top, 12 dp under the picture's bottom. The lift that keeps the
 * caption over a see-through bar took it up by as much, onto the picture. So the lift is taken back
 * for the slot alone.
 *
 * <p>TikTok hangs it 12 dp over the caption instead where the picture leaves too little room, and
 * there it goes up with the layer. It weighs that room by the layout, where a lifted caption is
 * still low, so a picture that ends just over the caption gets its button under it, behind the
 * text. The slot then stops 12 dp over the caption, where TikTok puts it over a solid bar.
 */
final class FullScreenEntry {
    private static final int GAP_DP = 12;
    /** How far above the bound view its slot can be: two frames on 48.3.3. */
    private static final int MOST_FRAMES = 5;
    /** The views TikTok bound the button with, one for each cell it built. */
    private static final Map<View, Boolean> NOTED = new WeakHashMap<>();

    private FullScreenEntry() {
    }

    static void note(View entry) {
        if (entry != null) NOTED.put(entry, Boolean.TRUE);
    }

    /**
     * Adds to {@code lifts}, how far each layer goes up in this pass, what puts every noted slot
     * back under its picture. {@code captionId} is the caption area beside the slot, or 0.
     */
    static void stayUnderPicture(Map<View, Float> lifts, int captionId) {
        if (NOTED.isEmpty() || lifts.isEmpty()) return;
        for (View entry : new ArrayList<>(NOTED.keySet())) {
            View slot = entry == null || !entry.isAttachedToWindow() ? null : slotOf(entry);
            if (slot == null || lifts.containsKey(slot)) continue;
            float lift = 0f;
            for (ViewParent at = slot.getParent(); at instanceof View; at = at.getParent()) {
                Float layer = lifts.get((View) at);
                if (layer != null) lift += layer;
            }
            if (lift > 0f) lift = Math.max(0f, Math.min(lift, roomOverCaption(slot, captionId)));
            if (lift != 0f) lifts.put(slot, -lift);
        }
    }

    /** The slot {@code entry} is in while TikTok hangs it from the picture, or null. */
    private static View slotOf(View entry) {
        View at = entry;
        for (int i = 0; i < MOST_FRAMES; i++) {
            if (at.getLayoutParams() instanceof RelativeLayout.LayoutParams place) {
                return place.getRule(RelativeLayout.ALIGN_PARENT_TOP) != 0 ? at : null;
            }
            if (!(at.getParent() instanceof View)) return null;
            at = (View) at.getParent();
        }
        return null;
    }

    /** How far {@code slot} can come down in its layer before it's 12 dp over the caption. */
    private static float roomOverCaption(View slot, int captionId) {
        ViewGroup beside = (ViewGroup) slot.getParent();
        for (int i = 0; captionId != 0 && i < beside.getChildCount(); i++) {
            View caption = beside.getChildAt(i);
            if (caption.getId() != captionId || caption.getVisibility() == View.GONE) continue;
            int gap = Math.round(GAP_DP * slot.getResources().getDisplayMetrics().density);
            return caption.getTop() - gap - slot.getBottom();
        }
        return Float.POSITIVE_INFINITY;
    }
}
