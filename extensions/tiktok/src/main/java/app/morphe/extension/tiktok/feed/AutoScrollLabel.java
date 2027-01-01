/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** TikTok's Auto scroll button over the video, black along with the buttons beside it (#732). */
public final class AutoScrollLabel {
    private static final Set<View> PARTS = Collections.newSetFromMap(new WeakHashMap<>());

    private AutoScrollLabel() { }

    /** The button's text, its icon and the dark pill under them, each as TikTok finds it. */
    public static void part(View view) {
        if (view != null) PARTS.add(view);
    }

    /** Black ink without the pill, which is nearly black itself. Undone with the other colors. */
    static void blacken(Activity activity) {
        View window = activity.getWindow().getDecorView();
        for (View part : PARTS) {
            if (part.getRootView() != window) continue;
            if (part instanceof ImageView) FeedButtonColors.icon(part, false, Color.BLACK, 0);
            else if (part instanceof TextView) FeedButtonColors.count((TextView) part, Color.BLACK);
            else FeedButtonColors.ground(part);
        }
    }
}
