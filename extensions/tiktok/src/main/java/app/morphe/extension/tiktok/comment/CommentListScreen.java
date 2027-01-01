/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * TikTok's own screen around a comment list: whether it has another page, how to load it, and when
 * the panel closes or moves on to another video.
 *
 * <p>TikTok loads the next page of comments from the list's scroll listener and nowhere else. A
 * list narrowed by {@link CommentSearch} or {@link OneCommenter} can be shorter than the screen,
 * and then nothing ever scrolls and nothing more ever loads, so both offer a Load more button that
 * asks for the page the way that listener does (#763).
 */
public final class CommentListScreen {
    static final String FAMILY = "comment pages";
    /** How long a page may take before the button comes back for another try. */
    static final long LOAD_WAIT_MS = 15_000L;
    /** How often a page that is loading is looked at again. */
    static final long LOOK_AGAIN_MS = 500L;

    enum Page { NONE, READY, LOADING }

    /** What only the patched app can answer, kept apart so a test can stand in for it. */
    static class Host {
        Object list(Object screen) { return listOf(screen); }
        int nextPage(Object screen) { return nextPageOf(screen); }
        void load(Object screen) { loadNextPageOf(screen); }
    }

    static Host host = new Host();

    /** Each comment screen TikTok has built, and since when its next page has been loading, or 0. */
    private static final Map<Object, Long> SCREENS = new WeakHashMap<>();
    private static boolean lookingAgain;

    private CommentListScreen() {}

    // ---- what the patch calls -----------------------------------------------------------

    /** TikTok is about to set up a comment list. Its views aren't there yet, so it is only noted. */
    public static void onCreated(Object screen) {
        if (screen == null) return;
        SCREENS.put(screen, 0L);
        HookStatus.bound(FAMILY, "screen");
    }

    /** TikTok keeps one panel and moves it from video to video. This one is for {@code aweme} now. */
    public static void onReused(Object screen, Object aweme) {
        try {
            if (!SCREENS.containsKey(screen)) return;
            SCREENS.put(screen, 0L);
            AllReplies.onGone(screen);
            ViewGroup list = listIn(screen);
            if (list != null) CommentSearch.onListReused(list, Reflect.string(aweme, "getAid", "aid"));
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "reused", failure);
            Logger.printException(() -> "Could not start the comment search over for another video", failure);
        }
    }

    /** The panel is closing. TikTok hides it with its views still attached. */
    public static void onDismissed(Object screen) {
        try {
            AllReplies.onGone(screen);
            ViewGroup list = listIn(screen);
            if (list != null) CommentSearch.onListDismissed(list);
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "dismissed", failure);
            Logger.printException(() -> "Could not put the keyboard away with the comments", failure);
        }
    }

    // ---- pages --------------------------------------------------------------------------

    /** Whether the list has another page to load, or is loading it. */
    static Page page(ViewGroup list) {
        try {
            Object screen = screenOf(list);
            if (screen == null) return Page.NONE;
            int answer = host.nextPage(screen);
            boolean more = (answer & 1) != 0, loading = (answer & 2) != 0;
            if (!loading) SCREENS.put(screen, 0L);
            if (!more) return Page.NONE;
            if (!loading) return Page.READY;
            long now = SystemClock.uptimeMillis();
            Long since = SCREENS.get(screen);
            if (since == null || since == 0L) SCREENS.put(screen, since = now);
            return now - since < LOAD_WAIT_MS ? Page.LOADING : Page.READY;
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "next page", failure);
            Logger.printException(() -> "Could not tell whether there are more comments", failure);
            return Page.NONE;
        }
    }

    /** Asks TikTok for the list's next page. */
    static void loadNext(ViewGroup list) {
        try {
            Object screen = screenOf(list);
            if (screen == null) return;
            SCREENS.put(screen, SystemClock.uptimeMillis());
            host.load(screen);
            HookStatus.bound(FAMILY, "page asked for");
        } catch (Throwable failure) {
            HookStatus.threw(FAMILY, "load", failure);
            Logger.printException(() -> "Could not load the next page of comments", failure);
        }
    }

    /** The screens whose list is somewhere the reader can see it. */
    static List<Object> showing() {
        List<Object> showing = new ArrayList<>();
        for (Object screen : new ArrayList<>(SCREENS.keySet())) {
            if (screen != null && AllReplies.onScreen(listIn(screen))) showing.add(screen);
        }
        return showing;
    }

    private static Object screenOf(ViewGroup list) {
        if (list == null) return null;
        for (Object screen : new ArrayList<>(SCREENS.keySet())) {
            if (screen != null && listIn(screen) == list) return screen;
        }
        return null;
    }

    private static ViewGroup listIn(Object screen) {
        Object list = screen == null ? null : host.list(screen);
        return list instanceof ViewGroup ? (ViewGroup) list : null;
    }

    // ---- the button ---------------------------------------------------------------------

    /** A Load more button for a narrowed list, hidden until {@link #showMore} finds a page for it. */
    static TextView moreButton(Context context, boolean dark, String tag, ViewGroup list) {
        int touch = SettingsUi.dp(context, 48);
        int gap = SettingsUi.dp(context, 12);
        TextView more = new TextView(context);
        more.setTag(tag);
        more.setText(L10n.t(context, "Load more"));
        more.setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsUi.TEXT_BODY_SMALL);
        more.setTextColor(SettingsUi.accentOn(dark));
        more.setGravity(Gravity.CENTER);
        more.setPadding(gap, 0, gap, 0);
        more.setMinimumHeight(touch);
        more.setMinimumWidth(touch);
        more.setClickable(true);
        more.setFocusable(true);
        more.setVisibility(View.GONE);
        more.setOnClickListener(view -> {
            loadNext(list);
            CommentSearch.refreshMore();
        });
        return more;
    }

    /** Shows the button while there is a page to load, greyed while that page is on its way. */
    static void showMore(TextView more, ViewGroup list, boolean narrowed) {
        Page page = narrowed ? page(list) : Page.NONE;
        int wanted = page == Page.NONE ? View.GONE : View.VISIBLE;
        if (more.getVisibility() != wanted) more.setVisibility(wanted);
        boolean ready = page != Page.LOADING;
        if (more.isEnabled() != ready) {
            more.setEnabled(ready);
            more.setAlpha(ready ? 1f : 0.4f);
        }
        if (page == Page.LOADING) lookAgain();
    }

    /** A page that fails, or brings nothing that stays, binds no row, so nothing else would say so. */
    private static void lookAgain() {
        if (lookingAgain) return;
        lookingAgain = true;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            lookingAgain = false;
            CommentSearch.refreshMore();
        }, LOOK_AGAIN_MS);
    }

    static void forgetForTests() {
        SCREENS.clear();
        lookingAgain = false;
        host = new Host();
    }

    // ---- filled in by the patch, from the screen's own code -----------------------------

    /** The list the screen shows its comments in. */
    private static Object listOf(Object screen) { return null; }
    /** Bit 1 while TikTok has another page to ask for, bit 2 while it is loading one. */
    private static int nextPageOf(Object screen) { return 0; }
    /** Marks a page as loading and asks for it, as the screen's scroll listener does. */
    private static void loadNextPageOf(Object screen) {}
}
