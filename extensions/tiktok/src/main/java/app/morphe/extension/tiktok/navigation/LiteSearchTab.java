/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Search in place of Explore in TikTok Lite's bottom bar (#860).
 *
 * <p>Lite has no other page for that spot: its Drama page is an empty one in this build, Shop's
 * parts aren't in the app, and Friends has no page at the bottom. So the tab itself stays Lite's
 * and keeps its place and its tag. It's drawn with the magnifier Lite has in its top bar and the
 * name Search, and a tap opens Lite's own search page, with what the magnifier hands it.
 *
 * <p>With search turned off for the account in Family Pairing, Explore stays as it is.
 */
public final class LiteSearchTab {
    /** Lite's tag for its Explore tab. */
    static final String EXPLORE = "EXPLORE";
    /** Lite's search page, which kept its name. The top bar's magnifier starts it by class too. */
    static final String SEARCH_PAGE = "com.ss.android.ugc.aweme.main.homepage.FeedSearchActivity";

    /** The name of the tab that says Search now. A tap opens search on that tab and no other. */
    private static WeakReference<TextView> named = new WeakReference<>(null);

    /** Stands in for the patched body in a test. */
    static boolean searchOffForTests;

    private LiteSearchTab() {
    }

    /** Whether Family Pairing turned search off for this account. The patch writes the body. */
    private static boolean searchIsOff() {
        return searchOffForTests;
    }

    private static boolean searches(String tag) {
        return EXPLORE.equals(tag) && Settings.LITE_SEARCH_TAB.get() && !searchIsOff();
    }

    /** Lite just wrote the name of the bottom tab with this tag, which it does again on each change. */
    @SuppressWarnings("unused")
    public static void name(TextView label, String tag) {
        try {
            if (searches(tag)) {
                label.setText(L10n.t(label.getContext(), "Search"));
                named = new WeakReference<>(label);
            } else if (named.get() == label) {
                named = new WeakReference<>(null);
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not name TikTok Lite's Search tab", ex);
        }
    }

    /** The icon Lite is about to draw on the bottom tab with this tag: Lite's own, or its magnifier. */
    @SuppressWarnings("unused")
    public static int icon(int own, int magnifier, String tag) {
        try {
            return searches(tag) ? magnifier : own;
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not draw TikTok Lite's Search tab", ex);
            return own;
        }
    }

    /** Whether the tap on this bottom tab opened search, which leaves the tab you were on selected. */
    @SuppressWarnings("unused")
    public static boolean opens(View tab) {
        try {
            TextView label = named.get();
            if (tab == null || label == null || label.getParent() != tab || !searches(EXPLORE)) return false;
            Context context = tab.getContext();
            Intent search = new Intent()
                    .setClassName(context, SEARCH_PAGE)
                    .putExtra("enter_from", "homepage_hot")
                    .putExtra("destination", "searchTransfer")
                    .putExtra("search_enter_way", "FeedMagnifying")
                    .putExtra("enter_type", "click_feed_magnifier")
                    .putExtra("is_from_outside", "0")
                    .putExtra("click_start_time", String.valueOf(System.currentTimeMillis()));
            if (!isInActivity(context)) search.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(search);
            return true;
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not open search from TikTok Lite's bottom bar", ex);
            return false;
        }
    }

    private static boolean isInActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return true;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return false;
    }
}
