/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SystemBarInsets;

/**
 * What the Open the comments at full height patch asks while the comment sheet is sized
 * (issue #191).
 *
 * <p>TikTok sizes the comment sheet from a server mode: 68 or 73 percent of the screen, a ratio
 * it picks, or a fixed height from its resources when the mode is 0. The method that turns the
 * mode into pixels asks here first, and while the switch is on it hands back its sibling's
 * answer instead, trimmed to the room the window has under its status bar. The sheet's own sizing
 * asks for the mode too, and skips the pixels method when it is 0, so that answer is lifted to
 * a mode that goes through it. Dragging the sheet down to close is TikTok's own and still works.
 *
 * <p>Comment sheet height (#666) goes through the same three places: with a height picked there
 * and the full height switch off, the sheet gets that share of the same room instead of all of
 * it. The full height switch wins while it is on.
 *
 * <p>Both off, paused, or a failure in here, and the sheet opens at the height TikTok gave it.
 */
public final class CommentSheetHeight {
    /** The least and the most of the room Comment sheet height can ask for, in percent. */
    static final int SMALLEST_SHARE = 30;
    static final int FULL_SHARE = 100;
    /**
     * From this share up the sheet leaves no video worth a search icon above it: the same share
     * of the screen {@link ExpandedComments} takes as already stretched.
     */
    static final int COVERS_VIDEO_SHARE = 90;

    private CommentSheetHeight() {
    }

    /**
     * Injection point, first thing in the method that turns the sheet's mode into pixels: whether
     * the sheet is sized here, to the full height or to the height picked. Never throws.
     */
    public static boolean openAtFullHeight() {
        try {
            int share = share();
            if (share <= 0) return false;
            Logger.printDebug(() -> "Comment sheet sized to " + share + " percent of the screen");
            return true;
        } catch (Throwable failure) {
            return false;
        }
    }

    /**
     * How much of the room under the status bar the sheet opens at, in percent: all of it with
     * Open the comments at full height on, the height picked in Comment sheet height otherwise
     * (#666), and 0 when TikTok's own height stands.
     */
    static int share() {
        if (Settings.COMMENTS_FULL_HEIGHT.get()) return FULL_SHARE;
        return shareOf(Settings.COMMENT_SHEET_HEIGHT.get());
    }

    /** A saved Comment sheet height as a share in percent, or 0 for "off" and anything unreadable. */
    static int shareOf(String saved) {
        if (saved == null) return 0;
        try {
            int share = Integer.parseInt(saved.trim());
            return share >= SMALLEST_SHARE && share <= FULL_SHARE ? share : 0;
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }

    /** {@code share} percent of {@code room}; all of it at 100 or when the share can't be right. */
    static int sized(int room, int share) {
        if (room <= 0 || share <= 0 || share >= FULL_SHARE) return room;
        return (int) ((long) room * share / FULL_SHARE);
    }

    /**
     * Injection point, on the sibling's full height before the sheet gets it (#261). The sibling
     * answers the larger of the content view less the status bar and the display's height, and
     * the display's height takes in the status bar, so the sheet ran up under the clock and the
     * battery. The window's content less the status bar is the room the sheet has; the smaller of
     * the two wins, and with a height picked in Comment sheet height the sheet gets that share of
     * it (#666). No window to measure, or a failure, and the sibling's answer stands. Never
     * throws.
     */
    public static int belowStatusBar(Context context, int height) {
        try {
            int room = room(context);
            return sized(room > 0 && room < height ? room : height, share());
        } catch (Throwable failure) {
            Logger.printException(() -> "belowStatusBar failure", failure);
            return height;
        }
    }

    /**
     * Injection point, on the panel height the sheet's second sizing pass writes (#261). That pass
     * runs when the sheet opens with no comment source or with the video's description on top, the
     * first video after a cold start among them, and sets the panel to a share of the screen after
     * the first pass gave it the full height. With the switch on the panel gets the room up to the
     * status bar instead. TikTok can build the panel on a context that leads to no
     * activity, so the window is also looked for through the panel's root view and the activity in
     * front. Off, no window to measure, or a failure, and TikTok's height stands. Never throws.
     */
    public static int panelHeight(View panel, int height) {
        try {
            int share = share();
            if (panel == null || share <= 0) return height;
            int room = room(panel.getContext());
            String from = "panel context";
            if (room <= 0 && panel.isAttachedToWindow()) {
                room = roomIn(panel.getRootView());
                from = "panel root";
            }
            if (room <= 0) {
                Activity front = Utils.getVisibleActivity();
                room = front == null ? 0 : room(front);
                from = "front activity";
            }
            final int measured = room;
            final String source = from;
            Logger.printDebug(() -> "Comment panel height " + height + ", room " + measured + " from " + source
                    + ", share " + share);
            return room > 0 ? sized(room, share) : height;
        } catch (Throwable failure) {
            Logger.printException(() -> "panelHeight failure", failure);
            return height;
        }
    }

    /** The room the sheet has in the window, or 0 with no laid-out window. */
    private static int room(Context context) {
        return roomIn(decorView(context));
    }

    /**
     * The room a sheet has in the window {@code root} draws: from the bottom of the window's
     * content view, where the sheet's bottom edge sits, up to the status bar, or 0 when it isn't
     * laid out (#556). The navigation bar is not taken off. On an edge-to-edge window the content
     * view runs down behind it and so does the sheet, so taking it off left the sheet's top that
     * far short of the status bar. A window that keeps its content off the bars has a content view
     * that already ends above the navigation bar and starts below the status bar.
     */
    static int roomIn(View root) {
        if (root == null || root.getHeight() <= 0) return 0;
        Rect content = new Rect(0, 0, root.getWidth(), root.getHeight());
        View view = root.findViewById(android.R.id.content);
        if (view != null && view != root && view.getHeight() > 0 && root instanceof ViewGroup) {
            content.set(0, 0, view.getWidth(), view.getHeight());
            ((ViewGroup) root).offsetDescendantRectToMyCoords(view, content);
        }
        return fullHeight(content.top, content.bottom, SystemBarInsets.current(root).top);
    }

    /**
     * The full height of a sheet whose bottom edge sits at {@code contentBottom}: its top at the
     * status bar's bottom edge, {@code topBar} pixels down, or at the content's own top where that
     * is lower. 0 or below when the numbers leave no room.
     */
    static int fullHeight(int contentTop, int contentBottom, int topBar) {
        return contentBottom - Math.max(contentTop, Math.max(0, topBar));
    }

    private static View decorView(Context context) {
        while (context instanceof ContextWrapper && !(context instanceof Activity)) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        if (!(context instanceof Activity)) return null;
        Window window = ((Activity) context).getWindow();
        return window == null ? null : window.peekDecorView();
    }

    /**
     * Injection point, first thing in the method that shows or hides the search icon TikTok lays
     * over the shrunken video while comments are open (#435). At full height there is no video
     * left above the sheet, so the icon landed on the sheet's close button. A picked height that
     * leaves only a strip of video counts the same. Non-zero shows it, 0 hides it. Never throws.
     */
    public static int searchIconShown(int shown) {
        try {
            return share() >= COVERS_VIDEO_SHARE ? 0 : shown;
        } catch (Throwable failure) {
            return shown;
        }
    }

    /**
     * Injection point, on the least room TikTok leaves beside the video it moves up over the comments,
     * or 0 and below for none asked, which is what the comments send (#791). TikTok grows the video to
     * the height of the room over the sheet. A sheet that's shorter than its own leaves more room than a
     * wide video has height for, and the video lost its sides. With any room asked for, TikTok holds the
     * video to the width of the screen and centers it over the sheet. Never throws.
     */
    public static int sideSpace(int asked) {
        try {
            return asked <= 0 && share() > 0 ? 1 : asked;
        } catch (Throwable failure) {
            return asked;
        }
    }

    /**
     * Injection point, on the flag that lets a landscape video grow past its own size over the
     * comments (#791). TikTok moves those up in code of their own, which never reads the room to leave
     * beside the video. With the flag off it holds them to the size they play at. Never throws.
     */
    public static boolean growsPastTheSides(boolean grows) {
        try {
            return grows && share() <= 0;
        } catch (Throwable failure) {
            return grows;
        }
    }

    /**
     * Injection point, on the sheet's mode as its sizing reads it. A mode of 0 or below sends the
     * sheet to a fixed height that never asks for the tall one, and TikTok 48.4.2 opens the tall
     * sheet only at exactly 1, so with the switch on, or a height picked, every mode becomes 1.
     * Never throws.
     */
    public static int heightMode(int mode) {
        return openAtFullHeight() ? 1 : mode;
    }

    /**
     * Injection point, on the header anchor flag the panel's sizing reads right after the mode
     * (TikTok 48.4.2). Unless that flag is set, or TikTok's expand button experiment is on for the
     * account, the panel keeps the list at a fixed 430 dp and only wraps around it. The sheet then
     * moved up to the height asked for while the list and the comment box kept their size, with
     * blank space under the box. With the sheet sized here the flag reads set, so the list fills
     * the panel by weight. Non-zero is set. Never throws.
     */
    public static int fillsPanel(int anchored) {
        try {
            return share() > 0 ? 1 : anchored;
        } catch (Throwable failure) {
            return anchored;
        }
    }

    /**
     * Injection point, first thing after the sheet binds a video: whether to run the panel's
     * sizing again. TikTok sizes the panel when the sheet's video changes, so switching the full
     * height or a picked height on only showed after a restart. While the sheet is sized here it is
     * sized again on every bind, and once more on the first bind after both are off, so TikTok's
     * height comes back on the next open too. Never throws.
     */
    public static boolean resizeOnBind() {
        try {
            boolean ours = share() > 0;
            boolean again = ours || lastBindSized;
            lastBindSized = ours;
            return again;
        } catch (Throwable failure) {
            return false;
        }
    }

    /** Whether the last bind sized the sheet here. */
    private static volatile boolean lastBindSized;
}
