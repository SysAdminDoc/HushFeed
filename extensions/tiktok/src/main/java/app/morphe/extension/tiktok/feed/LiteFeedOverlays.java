/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.view.View;

import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceIdCache;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The Feed screen's hide switches on TikTok Lite's feed (#628): the right column's buttons and
 * their counts, the caption, and the search suggestion under a video. Lite draws each video in a
 * cell of its own, and the patch hands over each cell's root as Lite builds it. Lite shows those
 * views again as it binds each new video, so every layout of the cell takes them away again, and
 * a switch turned off puts back what this class hid.
 *
 * <p>Every id is looked up by its name on Lite 47.8.2, and RuntimeViewIdAnchorsTest holds each
 * name to the Lite class that loads it there. Most of them live in Lite's edit filter module,
 * whose resource package is the app's own with ".df_edit_filter" after it.
 */
public final class LiteFeedOverlays {
    static final String FAMILY = "lite overlay";

    // The right column, top to bottom. Each button is the same small layout, an icon with its
    // count under it, included under its own id. Like and Comment are in Lite's main package.
    static final String AVATAR_ID = "47.8.2:ew_";
    static final String LIKE_ID = "47.8.2:i79";
    static final String COMMENT_ID = "47.8.2:i69";
    static final String FAVORITE_ID = "47.8.2:egy";
    /** Save, which Lite's server gives some accounts in the Favorites button's place (#860). */
    static final String SAVE_ID = "47.8.2:ed2";
    static final String SHARE_ID = "47.8.2:euv";
    static final String MUSIC_DISC_ID = "47.8.2:fia";
    /** The count under a button, found inside that button. */
    static final String COUNT_ID = "47.8.2:eir";
    /** The description, a view Lite makes in code and gives this id. */
    static final String CAPTION_ID = "47.8.2:desc";
    /** The related search line in the strip at the bottom of the cell. */
    static final String RELATED_SEARCH_ID = "47.8.2:ev4";

    private static final BooleanSetting[] RAIL_SWITCHES = {
            Settings.HIDE_RAIL_FOLLOW, Settings.HIDE_RAIL_LIKE, Settings.HIDE_RAIL_COMMENTS,
            Settings.HIDE_RAIL_FAVOURITE, Settings.HIDE_RAIL_FAVOURITE, Settings.HIDE_RAIL_SHARE,
            Settings.HIDE_RAIL_MUSIC
    };
    /** The buttons with a count under them, in the order of {@link #RAIL_SWITCHES}. */
    private static final boolean[] RAIL_COUNTED = {false, true, true, true, true, true, false};

    private static final ResourceIdCache IDS = new ResourceIdCache();
    /** Views hidden here, with the visibility each had, so a switch turned off restores exactly that. */
    private static final Map<View, Integer> HIDDEN_HERE = new WeakHashMap<>();

    private static final View.OnLayoutChangeListener ON_LAYOUT =
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> apply(view);
    private static final View.OnLayoutChangeListener ON_COMMENT_BAR_LAYOUT =
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> applyCommentBar(view);

    private LiteFeedOverlays() {
    }

    /** Called with each feed cell's root as Lite builds the cell. */
    public static void install(View cell) {
        if (cell == null) return;
        try {
            HookStatus.bound(FAMILY, "feed cell");
            cell.removeOnLayoutChangeListener(ON_LAYOUT);
            cell.addOnLayoutChangeListener(ON_LAYOUT);
            apply(cell);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not watch a TikTok Lite feed cell", ex);
        }
    }

    /**
     * Called as Lite makes the Add comment bar at the foot of an opened video (#860): one opened
     * from a profile, from its reposts or from a chat. Lite shows the bar once the video allows
     * comments, so each layout of the bar takes it away again.
     */
    public static void commentBar(View bar) {
        if (bar == null) return;
        try {
            HookStatus.bound(FAMILY, "comment bar");
            bar.removeOnLayoutChangeListener(ON_COMMENT_BAR_LAYOUT);
            bar.addOnLayoutChangeListener(ON_COMMENT_BAR_LAYOUT);
            applyCommentBar(bar);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not watch TikTok Lite's comment bar", ex);
        }
    }

    private static void applyCommentBar(View bar) {
        try {
            setHidden(bar, Settings.HIDE_DETAIL_COMMENT_BAR.get());
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not hide TikTok Lite's comment bar", ex);
        }
    }

    /**
     * Lite's own answer to where Save and Favorites go (#860), which its server picks per account:
     * 1 puts Favorites in the right column, 2 puts Save in the share sheet and neither in the
     * column, 3 does both, and 4 puts Save in the column in the place of Favorites. With the switch
     * on, 2 and 4 answer 3, so the column has Favorites and Save stays in the share sheet.
     */
    public static int saveMode(int mode) {
        try {
            return (mode == 2 || mode == 4) && Settings.LITE_FAVORITES_FOR_SAVE.get() ? 3 : mode;
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not pick TikTok Lite's Favorites button", ex);
            return mode;
        }
    }

    /** Hides or puts back each view in [cell] by its switch. */
    static void apply(View cell) {
        try {
            boolean counts = Settings.HIDE_RAIL_COUNTS.get();
            boolean caption = Settings.HIDE_FEED_CAPTION.get();
            boolean search = Settings.HIDE_BOTTOM_SEARCH_BAR.get();
            boolean any = counts || caption || search;
            for (BooleanSetting setting : RAIL_SWITCHES) any |= setting.get();
            synchronized (HIDDEN_HERE) {
                if (!any && HIDDEN_HERE.isEmpty()) return;
            }

            View[] rail = {
                    find(cell, AVATAR_ID, cell.getContext().getPackageName() + ".df_edit_filter"),
                    find(cell, LIKE_ID, cell.getContext().getPackageName()),
                    find(cell, COMMENT_ID, cell.getContext().getPackageName()),
                    find(cell, FAVORITE_ID, cell.getContext().getPackageName() + ".df_edit_filter"),
                    find(cell, SAVE_ID, cell.getContext().getPackageName() + ".df_edit_filter"),
                    find(cell, SHARE_ID, cell.getContext().getPackageName() + ".df_edit_filter"),
                    find(cell, MUSIC_DISC_ID, cell.getContext().getPackageName() + ".df_edit_filter"),
            };
            for (int i = 0; i < rail.length; i++) {
                boolean hidden = RAIL_SWITCHES[i].get();
                View button = rail[i];
                setHidden(button, hidden);
                if (RAIL_COUNTED[i] && button != null) {
                    // A hidden button takes its count with it, so the count only goes on its own.
                    View count = find(button, COUNT_ID, cell.getContext().getPackageName() + ".df_edit_filter");
                    setHidden(count, counts && !hidden);
                }
            }
            setHidden(find(cell, CAPTION_ID, cell.getContext().getPackageName() + ".df_edit_filter"), caption);
            setHidden(find(cell, RELATED_SEARCH_ID, cell.getContext().getPackageName() + ".df_edit_filter"), search);
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not hide views on a TikTok Lite feed cell", ex);
        }
    }

    /** The music disc at the foot of [cell]'s right column, or null; Block sound's long press goes on it. */
    public static View musicDisc(View cell) {
        return find(cell, MUSIC_DISC_ID, cell.getContext().getPackageName() + ".df_edit_filter");
    }

    /** The view under [root] with the id [name] has in [packageName] on this build, or null. */
    private static View find(View root, String name, String packageName) {
        int id = IDS.resolve(root.getResources(), packageName, name, false);
        if (id == 0) {
            HookStatus.missingViewId(FAMILY, name);
            return null;
        }
        HookStatus.bound(FAMILY, name);
        return root.findViewById(id);
    }

    /** Lets a test stand in for one of Lite's ids, which only the real APK resolves. */
    static void resolveForTests(String packageName, String name, int id) {
        IDS.putForTests(packageName, name, id);
    }

    /**
     * Hides a showing view and remembers it, or puts back one this class hid. A view Lite had
     * already put away when the switch went on is left as Lite left it.
     */
    static void setHidden(View view, boolean hidden) {
        if (view == null) return;
        synchronized (HIDDEN_HERE) {
            if (hidden) {
                int visibility = view.getVisibility();
                if (visibility != View.GONE) {
                    HIDDEN_HERE.put(view, visibility);
                    view.setVisibility(View.GONE);
                }
                return;
            }
            Integer before = HIDDEN_HERE.remove(view);
            if (before != null && view.getVisibility() == View.GONE) {
                view.setVisibility(before);
            }
        }
    }
}
