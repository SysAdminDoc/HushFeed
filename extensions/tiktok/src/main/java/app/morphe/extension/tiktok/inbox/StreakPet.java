/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.view.View;
import android.widget.FrameLayout;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.settings.Settings;

/** Hide only the chat controls TikTok has built. The pet and invitations stay on TikTok. */
public final class StreakPet {
    private static final Set<View> HIDDEN = Collections.newSetFromMap(new WeakHashMap<>());

    private StreakPet() {}

    /** The action bar above the message box and the + panel each use their own button type. */
    public static boolean hideAction(Integer type, int petType) {
        return type != null && type == petType && Settings.HIDE_STREAK_PET.get();
    }

    /** Keep TikTok's original page positions and click handlers on the other shortcuts. */
    public static void addShortcut(List<Object> items, Object item, int type, int petType) {
        if (type != petType || !Settings.HIDE_STREAK_PET.get()) items.add(item);
    }

    /**
     * TikTok changes the child as the pet moves and reads its frame's width. Hide just that
     * frame without changing its size. A frame TikTok already hid stays hidden on a rebind.
     */
    public static void onWidgetCreated(View frame) {
        if (frame == null) return;
        if (Settings.HIDE_STREAK_PET.get() && frame instanceof FrameLayout
                && ((FrameLayout) frame).getChildCount() == 1) {
            if (frame.getVisibility() == View.VISIBLE) {
                HIDDEN.add(frame);
                frame.setVisibility(View.INVISIBLE);
            }
        } else if (HIDDEN.remove(frame) && frame.getVisibility() == View.INVISIBLE) {
            frame.setVisibility(View.VISIBLE);
        }
    }
}
