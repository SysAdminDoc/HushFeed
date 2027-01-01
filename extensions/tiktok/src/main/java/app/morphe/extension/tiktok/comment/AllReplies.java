/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.ref.WeakReference;
import java.text.NumberFormat;
import java.util.List;

/**
 * Open every reply at once: Show all replies in a comment's hold menu opens the whole thread.
 *
 * <p>TikTok keeps one row under a comment with replies, View replies at first and View more after
 * that, and one method of the list's model answers its tap: it shows replies that already loaded,
 * or asks for the next page. This makes that tap for the reader until the row says the thread is
 * all there, {@link #STEP_MS} apart, which is the comment export's own pace. Nothing is read or
 * shown any other way, so TikTok's sign-in, its paging and the reader's comment filters all stand.
 *
 * <p>It stops when a page fails, which is also what a "Verify to continue" makes of one, when the
 * list holds {@link CommentSearch#MAX_LOADED_COMMENTS} rows, when the sheet closes, moves on to
 * another video or leaves the screen, and when the reader folds the thread again or picks Stop
 * opening replies. Whatever opened stays open.
 */
public final class AllReplies {
    static final String FAMILY = "all replies";
    static final long STEP_MS = ReplyPages.PAGE_GAP_MS;
    static final long LOAD_WAIT_MS = ReplyPages.PAGE_TIMEOUT_MS;
    /**
     * Pages in a row that opened nothing. A page can come back with only replies the reader's
     * filters take out, so one isn't the end, and a run of them is.
     */
    static final int MAX_EMPTY_PAGES = 5;

    /** The row's own states, as TikTok's cell reads them. Any other is a thread that is all open. */
    private static final int VIEW_REPLIES = 0;
    private static final int VIEW_MORE = 1;
    private static final int LOADING = 3;

    /** What only the patched app can answer, kept apart so a test can stand in for it. */
    static class Host {
        List<?> rows(Object screen) { return rowsOf(screen); }
        Object parent(Object row) { return parentOf(row); }
        int state(Object row) { return stateOf(row); }
        int shown(Object row) { return shownOf(row); }
        void open(Object screen, Object row) { openMoreOf(screen, row); }
    }

    static Host host = new Host();

    /** One thread being opened. */
    private static final class Run {
        final WeakReference<Object> screen;
        final String thread;
        /** How many replies were open at the last tap. */
        int shown;
        boolean tapped;
        boolean waiting;
        int empty;
        long since = SystemClock.uptimeMillis();
        /** Set from whichever thread TikTok's answer came in on. */
        volatile boolean refused;

        Run(Object screen, String thread) {
            this.screen = new WeakReference<>(screen);
            this.thread = thread;
        }
    }

    private static volatile Run running;

    private AllReplies() {}

    private static boolean on() {
        return SettingsStatus.commentToolsEnabled && Settings.OPEN_ALL_REPLIES.get() && !HushfeedPause.isPaused();
    }

    // ---- the menu row -------------------------------------------------------------------

    /** Whether this comment has replies on screen that aren't all open, or are being opened now. */
    static boolean offered(Object comment) {
        try {
            String thread = id(comment);
            if (thread == null || !on()) return false;
            if (opening(thread)) return true;
            for (Object screen : CommentListScreen.showing()) {
                Object row = rowOf(host.rows(screen), thread);
                if (row != null && !finished(host.state(row))) return true;
            }
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "menu row", failure);
            Logger.printException(() -> "Could not tell whether a comment has more replies", failure);
        }
        return false;
    }

    static String label(Object comment) {
        return L10n.t(opening(id(comment)) ? "Stop opening replies" : "Show all replies");
    }

    private static boolean opening(String thread) {
        Run run = running;
        return run != null && run.thread.equals(thread);
    }

    /** The menu row's tap: opens the thread, or stops while this one is being opened. */
    static void toggle(Object comment) {
        String thread = id(comment);
        if (thread == null) return;
        boolean stop = opening(thread);
        // One thread at a time: a second would double the pace TikTok sees.
        running = null;
        if (stop || !on()) return;
        for (Object screen : CommentListScreen.showing()) {
            if (rowOf(host.rows(screen), thread) == null) continue;
            running = new Run(screen, thread);
            HookStatus.bound(FAMILY, "started");
            step(running);
            return;
        }
    }

    // ---- opening ------------------------------------------------------------------------

    private static void later(Run run) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> step(run), STEP_MS);
    }

    private static void step(Run run) {
        if (running != run) return;
        try {
            Object screen = run.screen.get();
            if (screen == null || !on() || !CommentListScreen.showing().contains(screen)) {
                running = null;
                return;
            }
            List<?> rows = host.rows(screen);
            Object row = rowOf(rows, run.thread);
            if (row == null) {
                end(L10n.t("All replies are open"));
                return;
            }
            int state = host.state(row);
            int shown = host.shown(row);
            if (run.refused) {
                end(cutShort());
                return;
            }
            if (state == LOADING) {
                run.waiting = true;
                if (SystemClock.uptimeMillis() - run.since > LOAD_WAIT_MS) end(cutShort());
                else later(run);
                return;
            }
            if (finished(state)) {
                end(L10n.t("All replies are open"));
                return;
            }
            if (run.waiting) {
                // The page just landed. The next is asked for a step later, as the export does.
                run.waiting = false;
                later(run);
                return;
            }
            if (run.tapped) {
                if (shown < run.shown) {
                    // The reader folded the thread.
                    running = null;
                    return;
                }
                run.empty = shown == run.shown ? run.empty + 1 : 0;
                if (run.empty >= MAX_EMPTY_PAGES) {
                    end(cutShort());
                    return;
                }
            }
            if (rows.size() >= CommentSearch.MAX_LOADED_COMMENTS) {
                end(L10n.f("Stopped at %1$s loaded comments",
                        NumberFormat.getIntegerInstance().format(CommentSearch.MAX_LOADED_COMMENTS)));
                return;
            }
            run.tapped = true;
            run.shown = shown;
            run.since = SystemClock.uptimeMillis();
            host.open(screen, row);
            // The tap itself can end it: TikTok asks a guest to sign in instead.
            if (running == run) later(run);
        } catch (Throwable failure) {
            running = null;
            HookStatus.threw(FAMILY, "open", failure);
            Logger.printException(() -> "Could not open the rest of the replies", failure);
        }
    }

    private static String cutShort() {
        return L10n.t("TikTok didn't send the rest of the replies");
    }

    private static void end(String message) {
        running = null;
        Utils.showToastLong(message);
    }

    private static boolean finished(int state) {
        return state != VIEW_REPLIES && state != VIEW_MORE && state != LOADING;
    }

    /** The row under one comment that opens its replies, or null when it has none left. */
    private static Object rowOf(List<?> rows, String thread) {
        if (rows == null) return null;
        for (Object row : rows) {
            Object parent = row == null ? null : host.parent(row);
            if (parent != null && thread.equals(id(parent))) return row;
        }
        return null;
    }

    private static String id(Object comment) {
        String id = comment == null ? null : Reflect.string(comment, "getCid", "cid");
        return id == null || id.isEmpty() ? null : id;
    }

    // ---- what else ends it --------------------------------------------------------------

    /** The sheet closed, or moved on to another video. */
    static void onGone(Object screen) {
        Run run = running;
        if (run != null && run.screen.get() == screen) running = null;
    }

    /** TikTok answered a tap with its sign-in sheet, which says all there is to say. */
    static void onIntercepted(Object row) {
        Run run = running;
        if (run != null && sameThread(run, row)) running = null;
    }

    /** A page of replies came back, or an error did, on any thread. */
    static void onResult(Object row, Object result) {
        Run run = running;
        if (run == null || !sameThread(run, row)) return;
        Object status = result instanceof Throwable ? null : Reflect.readField(result, "status_code");
        if (result instanceof Throwable || status instanceof Integer && (int) status != 0) run.refused = true;
    }

    private static boolean sameThread(Run run, Object row) {
        try {
            return row != null && run.thread.equals(id(host.parent(row)));
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "answer", failure);
            return false;
        }
    }

    /** Whether a list is somewhere the reader can see it. */
    static boolean onScreen(ViewGroup list) {
        return list != null && list.isAttachedToWindow() && list.isShown()
                && list.getWindowVisibility() == View.VISIBLE;
    }

    static void forgetForTests() {
        running = null;
        host = new Host();
    }

    static boolean runningForTests() {
        return running != null;
    }

    // ---- filled in by the patch, from TikTok's own tap ----------------------------------

    /** The rows of the list a screen shows, comments and the rows between them. */
    private static List<?> rowsOf(Object screen) { return null; }
    /** The comment a row opens the replies of, or null for any other row. */
    private static Object parentOf(Object row) { return null; }
    /** What that row offers now, as TikTok's cell asks it. */
    private static int stateOf(Object row) { return 4; }
    /** How many replies it has open. */
    private static int shownOf(Object row) { return 0; }
    /** The row's tap. */
    private static void openMoreOf(Object screen, Object row) {}
}
