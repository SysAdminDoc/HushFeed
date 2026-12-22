/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

/**
 * TikTok's Full screen button for a wide video, as 48.3.3 hangs it in a cell's widget layer: a slot
 * beside the caption, with the button two frames down. {@link #place} is TikTok's own rule, run on
 * each layout. The slot goes 12 dp under the picture while that leaves 42 dp over the caption, and
 * 12 dp over the caption otherwise. Both ends are read off the layout, so a layer this app lifted
 * looks to TikTok as if it had never moved.
 */
final class FullScreenPill {
    static final int WIDTH = 355, HEIGHT = 84;

    final RelativeLayout widgets;
    final View caption;
    final FrameLayout slot;
    final View pill;
    final int gap;
    private final View over;

    FullScreenPill(Activity activity, ViewGroup layer, int captionId, int captionHeight, int keptUp) {
        gap = Math.round(12 * activity.getResources().getDisplayMetrics().density);
        widgets = new RelativeLayout(activity);
        layer.addView(widgets, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        caption = new FrameLayout(activity);
        caption.setId(captionId);
        RelativeLayout.LayoutParams low = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, captionHeight);
        low.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        low.bottomMargin = keptUp;
        widgets.addView(caption, low);
        over = new View(activity);
        over.setId(0x7f0a7ff1);
        RelativeLayout.LayoutParams above = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        above.addRule(RelativeLayout.ABOVE, captionId);
        widgets.addView(over, above);
        slot = new FrameLayout(activity);
        FrameLayout row = new FrameLayout(activity);
        pill = new View(activity);
        row.addView(pill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        slot.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        RelativeLayout.LayoutParams at = new RelativeLayout.LayoutParams(WIDTH, HEIGHT);
        at.addRule(RelativeLayout.CENTER_HORIZONTAL);
        widgets.addView(slot, at);
        FeedOverlayControls.bindFullscreen(row);
    }

    /** {@code video} is the picture's own view and {@code blank} the rows over its space. */
    void place(View video, int blank) {
        RelativeLayout.LayoutParams at = (RelativeLayout.LayoutParams) slot.getLayoutParams();
        int picture = video.getBottom() + (int) video.getTranslationY() + blank;
        boolean under = over.getBottom() - gap - Math.round(gap * 2.5f) > gap + picture;
        at.removeRule(under ? RelativeLayout.ALIGN_BOTTOM : RelativeLayout.ALIGN_PARENT_TOP);
        if (under) at.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        else at.addRule(RelativeLayout.ALIGN_BOTTOM, over.getId());
        at.topMargin = under ? picture + gap : 0;
        at.bottomMargin = under ? 0 : gap;
        slot.setLayoutParams(at);
    }

    /** Whether TikTok hangs it from the picture, not from the caption. */
    boolean underPicture() {
        return ((RelativeLayout.LayoutParams) slot.getLayoutParams()).getRule(RelativeLayout.ALIGN_PARENT_TOP) != 0;
    }

    /** Its top in the window, moves included. */
    float top() {
        return SeeThroughBottomBar.topInWindow(pill);
    }
}
