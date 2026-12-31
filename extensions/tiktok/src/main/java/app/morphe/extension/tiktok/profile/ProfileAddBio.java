/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.Space;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The "+ Add bio" prompt on your own profile (#466), the pill TikTok puts under your name while
 * the profile has no bio, and the "+ Add college" pill under the bio (#647).
 *
 * <p>The header's Add bio component shows its view when the bio is empty and hides it when there
 * is one, every time the header binds. The patch asks here right after the view is shown, so with
 * the switch on it goes straight back to gone, and the rest of the bind (which reads the view's
 * visibility to decide whether it was shown) sees a profile with nothing to prompt for. The Add
 * college component builds its pill once, and the patch hands it here as it's built.
 *
 * <p>Each view is also its component's whole view, and TikTok's profile framework keeps a
 * visibility of its own for each component that it puts back on that view when the header
 * updates. Clearing your bio in Edit profile and coming back showed the prompt again that way
 * (S22, 2026-11-18), so every layout pass while the switch is on puts it back to gone too. The
 * view is only ever the prompt, so nothing else is hidden by that, and the switch turned off
 * leaves it to TikTok.
 *
 * <p>Both prompts sit in a column of their own under your name, together with the bio, and TikTok
 * gives that column its spacing however little is in it (#769). With nothing else to show there it
 * is only a blank strip, so {@link #fit} takes its height and margins away until something is.
 *
 * <p>The same switch, Hide tips on your profile, keeps TikTok's tip bubbles closed there (#546):
 * both Tux tip windows ask {@link #skipTip} before they open a message tip (the plain bubble with
 * a line of text), and one pointing at a view on your own profile never shows. Popovers and
 * action menus, like the comment sort menu, are built the same way but never asked about.
 *
 * <p>Clearing your bio also has TikTok open a pop-up by the bottom bar that asks for a new one, as
 * it does for a missing photo or name (#783). It isn't a tip and points at nothing, so its own
 * launcher asks {@link #keepsEditBannerClosed} first.
 *
 * <p>It also keeps out the post idea TikTok puts in a row over your posts (#767), like "Design a
 * creative triangle banner" with a Create button. The posts grid shows the row while it holds an
 * idea, and with the switch on {@link #postIdea} gives it none.
 */
public final class ProfileAddBio {
    private static final String FAMILY = "profile add bio";
    private static final String SCHOOL = "profile add school";
    private static final String TIPS = "profile tips";
    private static final String IDEA = "profile post idea";
    private static final String EDIT_BANNER = "profile edit pop-up";
    private static final WeakHashMap<View, Keeper> KEEPERS = new WeakHashMap<>();
    /** The rows around a hidden prompt that are closed up right now, with what TikTok gave them. */
    private static final WeakHashMap<View, Room> CLOSED = new WeakHashMap<>();
    /** The most rows around a prompt: a flow row, the row of pills and the bio's column. */
    private static final int ROWS_AROUND = 3;
    /** The tag TikTok's header puts on the blank views it spaces the column's parts with. */
    private static final String SPACER_TAG = "divider";

    private ProfileAddBio() {
    }

    /** Called with the prompt's view right after TikTok shows it. */
    public static void shown(View prompt) {
        boolean hide = Settings.HIDE_ADD_BIO.get();
        HookStatus.bound(FAMILY, hide ? "prompt hidden" : "prompt left");
        keep(prompt, hide);
    }

    /** Called with the Add college pill as its component returns it, null when it built none. */
    public static void schoolBuilt(View prompt) {
        if (prompt == null) return;
        boolean hide = Settings.HIDE_ADD_BIO.get();
        HookStatus.bound(SCHOOL, hide ? "prompt hidden" : "prompt left");
        keep(prompt, hide);
    }

    /**
     * Called with the post idea TikTok is about to show over your posts, null when it has none
     * (#767). Answers what the grid gets instead: nothing while the switch is on.
     */
    public static Object postIdea(Object idea) {
        if (idea == null) return null;
        boolean hide = Settings.HIDE_ADD_BIO.get();
        HookStatus.bound(IDEA, hide ? "row left out" : "row left");
        return hide ? null : idea;
    }

    /** Asked as TikTok is about to open its pop-up for a missing photo, name or bio (#783). */
    public static boolean keepsEditBannerClosed() {
        boolean hide = Settings.HIDE_ADD_BIO.get();
        HookStatus.bound(EDIT_BANNER, hide ? "kept closed" : "left");
        return hide;
    }

    /** Hides the prompt now with the switch on, and watches it so a later show is undone too. */
    private static void keep(View prompt, boolean hide) {
        if (prompt == null) return;
        if (hide) prompt.setVisibility(View.GONE);
        try {
            if (KEEPERS.containsKey(prompt)) return;
            Keeper keeper = new Keeper(prompt);
            KEEPERS.put(prompt, keeper);
            prompt.addOnAttachStateChangeListener(keeper);
            if (prompt.isAttachedToWindow()) keeper.onViewAttachedToWindow(prompt);
        } catch (RuntimeException error) {
            Logger.printException(() -> "Could not keep a profile prompt hidden", error);
        }
    }

    /**
     * Closes the rows around a hidden prompt while nothing in them shows, and gives them back what
     * TikTok set once something does, or once the switch is off (#769). They stay visible at no
     * height: a layout pass never reaches into a gone row, so a bio showing up in one later would
     * go unnoticed.
     */
    private static void fit(View prompt, boolean hide) {
        View inside = prompt;
        for (int row = 0; row < ROWS_AROUND && inside.getParent() instanceof ViewGroup; row++) {
            ViewGroup around = (ViewGroup) inside.getParent();
            if (around.getId() == android.R.id.content) return;
            Room room = CLOSED.get(around);
            if (hide && around.isLaidOut() && blank(around)) {
                if (room == null) {
                    room = new Room();
                    CLOSED.put(around, room);
                    Logger.printDebug(() -> "Profile add bio: closed an empty row around a prompt");
                }
                room.close(around);
            } else if (room != null) {
                CLOSED.remove(around);
                room.open(around);
            }
            inside = around;
        }
    }

    /** Whether a row draws nothing: no background, and no child of it that shows. */
    private static boolean blank(ViewGroup row) {
        if (row.getBackground() != null || !row.willNotDraw()) return false;
        int children = row.getChildCount();
        // A view of some other kind with no children may well draw something itself.
        if (children == 0) return row instanceof LinearLayout;
        for (int i = 0; i < children; i++) {
            View child = row.getChildAt(i);
            if (child.getVisibility() == View.GONE || child instanceof Space
                    || SPACER_TAG.equals(child.getTag())) continue;
            if (!(child instanceof ViewGroup) || !blank((ViewGroup) child)) return false;
        }
        return true;
    }

    /** What TikTok set for a closed row: its height and the margins above and below it. */
    private static final class Room {
        private boolean closed;
        private int height;
        private int above;
        private int below;

        /** Closes the row, keeping anything TikTok set on it since the last time. */
        void close(View row) {
            ViewGroup.LayoutParams params = row.getLayoutParams();
            if (params == null) return;
            ViewGroup.MarginLayoutParams margins = params instanceof ViewGroup.MarginLayoutParams
                    ? (ViewGroup.MarginLayoutParams) params : null;
            if (!closed || params.height != 0) height = params.height;
            if (margins != null && (!closed || margins.topMargin != 0)) above = margins.topMargin;
            if (margins != null && (!closed || margins.bottomMargin != 0)) below = margins.bottomMargin;
            closed = true;
            if (params.height == 0 && (margins == null || margins.topMargin == 0 && margins.bottomMargin == 0)) return;
            params.height = 0;
            if (margins != null) margins.topMargin = margins.bottomMargin = 0;
            row.setLayoutParams(params);
        }

        /** Gives the row its room back, except where TikTok has set something newer. */
        void open(View row) {
            ViewGroup.LayoutParams params = row.getLayoutParams();
            if (params == null || !closed) return;
            if (params.height == 0) params.height = height;
            if (params instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                if (margins.topMargin == 0) margins.topMargin = above;
                if (margins.bottomMargin == 0) margins.bottomMargin = below;
            }
            closed = false;
            row.setLayoutParams(params);
        }
    }

    /**
     * Called as one of TikTok's message tips is about to open, with the view it points at (#546).
     * True, so the bubble never opens, while the switch is on and that view is on your own
     * profile; tips anywhere else, and every tip with the switch off, are TikTok's.
     */
    public static boolean skipTip(View anchor) {
        try {
            if (!Settings.HIDE_ADD_BIO.get() || !ProfileTopBar.onOwnProfile(anchor)) return false;
            HookStatus.bound(TIPS, "tip hidden");
            Logger.printDebug(() -> "Profile add bio: a tip on your profile kept closed");
            return true;
        } catch (RuntimeException error) {
            Logger.printException(() -> "Could not check a tip on your profile", error);
            return false;
        }
    }

    /**
     * Puts the prompt back to gone whenever a layout pass finds it showing with the switch on, and
     * fits the rows around it to what they show.
     */
    private static final class Keeper implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnGlobalLayoutListener {
        private final WeakReference<View> prompt;
        private ViewTreeObserver observer;

        Keeper(View prompt) {
            this.prompt = new WeakReference<>(prompt);
        }

        @Override public void onViewAttachedToWindow(View view) {
            if (observer != null) return;
            observer = view.getViewTreeObserver();
            observer.addOnGlobalLayoutListener(this);
            onGlobalLayout();
        }

        @Override public void onViewDetachedFromWindow(View view) {
            if (observer != null && observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
            observer = null;
            // Nothing watches the rows from here on, and TikTok may be taking the prompt out of them.
            update(view, false);
        }

        @Override public void onGlobalLayout() {
            View view = prompt.get();
            if (view == null) return;
            boolean hide = Settings.HIDE_ADD_BIO.get();
            if (hide && view.getVisibility() != View.GONE) {
                view.setVisibility(View.GONE);
                Logger.printDebug(() -> "Profile add bio: TikTok showed a prompt again, hidden");
            }
            update(view, hide);
        }

        private static void update(View view, boolean hide) {
            try {
                fit(view, hide);
            } catch (RuntimeException error) {
                Logger.printException(() -> "Could not fit the rows around a profile prompt", error);
            }
        }
    }
}
