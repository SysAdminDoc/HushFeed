/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.share;

import android.content.Context;
import android.os.Bundle;
import android.util.DisplayMetrics;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.feedfilter.PromoteOffers;
import app.morphe.extension.tiktok.settings.Settings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Runs before the share panel builds its rows. Never mutates the builder's lists.
 *
 * <p>These three run inside the share model's own constructor, so anything that escapes here
 * escapes into TikTok. A reader upstream had the Share button do nothing and then the app stop,
 * which is what that looks like from the outside: the model never finishes building, the sheet
 * never opens, and the next throw on the main thread takes the process with it. So each entry
 * point catches for itself and hands back exactly what TikTok passed in. A share sheet that is
 * missing none of the rows you hid is a much smaller failure than no share sheet at all, and
 * the export names which hook gave up.
 */
public final class ShareModelFilter {
    static final String FAMILY = "share sheet";
    /** TikTok's key for its Not interested action, as ShareActionCatalog.canonical spells it. */
    private static final String NOT_INTERESTED = "dislike";

    /**
     * The sheet being built now. The patch sets it first thing in the share model's constructor,
     * before the three filters below run, and the layout pass that hides rows by name reads it
     * after. One sheet is open at a time, so the last one built is the one on screen.
     */
    private static volatile ShareSurface current = ShareSurface.VIDEO;
    /**
     * TikTok's key for Promote, as ShareActionCatalog.canonical spells it. On a video you posted
     * the action reads Increase views and opens TikTok's Promote order page (#695).
     */
    private static final String PROMOTE = "promote for others fyp";
    /** Whether the sheet being built shares a video the signed-in account posted, set beside [current]. */
    private static volatile boolean ownPost;

    private ShareModelFilter() {}

    /** Only post packages have these two layouts. A comment also uses ShareSurface.VIDEO. */
    static Boolean longPress(Object pkg) {
        if (!ShareSurface.isPost(Reflect.string(pkg, "getItemType", "itemType"))) return null;
        Object extras = Reflect.readField(pkg, "extras");
        return extras instanceof Bundle && "long_press".equals(((Bundle) extras).getString("panel_source"));
    }

    /** Runs at the adapter, after TikTok sorts the list and Hushfeed adds its own actions. */
    public static List<?> menuActions(Object pkg, List<?> items) {
        return ShareFullScreen.pin(pkg, arrange(pkg, items));
    }

    private static List<?> arrange(Object pkg, List<?> items) {
        if (items == null || items.isEmpty()) return items;
        try {
            Boolean press = longPress(pkg);
            if (press == null) return items;
            String value = (press ? Settings.LONG_PRESS_ACTION_LAYOUT : Settings.SHARE_ACTION_LAYOUT).get();
            if (value.isEmpty()) return items;
            Map<String, Integer> order = new HashMap<>();
            Set<String> hidden = new HashSet<>();
            for (String line : value.split("\n")) {
                if (line.length() < 2) continue;
                String key = line.substring(1);
                if (line.startsWith("!")) hidden.add(key);
                else if (line.startsWith("+") && !order.containsKey(key)) order.put(key, order.size());
            }
            List<Object> kept = new ArrayList<>();
            Map<Object, Integer> ranks = new java.util.IdentityHashMap<>();
            for (Object action : items) {
                String key = ShareActionCatalog.keyOf(action);
                if (hidden.contains(key)) continue;
                kept.add(action);
                ranks.put(action, order.containsKey(key) ? order.get(key) : order.size());
            }
            // Stable for duplicates and for actions the user hasn't seen yet.
            Collections.sort(kept, (a, b) -> Integer.compare(ranks.get(a), ranks.get(b)));
            return kept;
        } catch (RuntimeException | LinkageError error) {
            Logger.printException(() -> "Could not arrange the post actions", error);
            return items;
        }
    }

    /** Zero keeps the native size. Horizontal rows fit their cells to the available width. */
    public static int visibleActions(Object pkg) {
        Boolean press = longPress(pkg);
        if (press == null || (press ? Settings.LONG_PRESS_FULL_HEIGHT : Settings.SHARE_FULL_HEIGHT).get()) return 0;
        return (press ? Settings.LONG_PRESS_VISIBLE_ACTIONS : Settings.SHARE_VISIBLE_ACTIONS).get();
    }

    public static float initialRatio(Object pkg, Context context) {
        try {
            Boolean press = longPress(pkg);
            if (press == null) return 0f;
            if ((press ? Settings.LONG_PRESS_FULL_HEIGHT : Settings.SHARE_FULL_HEIGHT).get()) return 1f;
            int count = Settings.LONG_PRESS_VISIBLE_ACTIONS.get();
            if (!press || count == 0 || context == null) return 0f;
            DisplayMetrics screen = context.getResources().getDisplayMetrics();
            if (screen.heightPixels <= 0) return 0f;
            // The long-press header includes the Share row and the drag handle.
            return Math.min(1f, (124 + 52 * count) * screen.density / screen.heightPixels);
        } catch (RuntimeException | LinkageError error) {
            Logger.printException(() -> "Could not size the post menu", error);
            return 0f;
        }
    }

    /** Called with the {@code BaseSharePackage} the share model is being built from. */
    public static void surface(Object sharePackage) {
        ownPost = false;
        try {
            ownPost = postedBySignedInUser(sharePackage);
        } catch (Throwable ex) {
            HookStatus.threw(FAMILY, "own post", ex);
            Logger.printException(() -> "Could not tell whose video the share sheet is for", ex);
        }
        try {
            current = ShareSurface.of(Reflect.string(sharePackage, "getItemType", "itemType"));
            // The export then says which sheets this process has actually opened.
            HookStatus.bound(FAMILY, "surface " + current.name().toLowerCase(Locale.ROOT));
        } catch (Throwable ex) {
            current = ShareSurface.VIDEO;
            HookStatus.threw(FAMILY, "surface", ex);
            Logger.printException(() -> "Could not tell which share sheet is opening", ex);
        }
    }

    static ShareSurface current() {
        return current;
    }

    /** Whether [sharePackage] shares a post whose author is the signed-in account. */
    static boolean postedBySignedInUser(Object sharePackage) {
        if (sharePackage == null || !ShareSurface.isPost(Reflect.string(sharePackage, "getItemType", "itemType"))) {
            return false;
        }
        Object author = Reflect.invoke(Reflect.readField(sharePackage, "aweme"), "getAuthor");
        String uid = Reflect.string(author, "getUid", "uid");
        return uid != null && uid.equals(SignedInUser.id());
    }

    /** The setting that holds [surface]'s own list. Videos and every other kind share the original. */
    public static StringSetting hiddenSetting(ShareSurface surface) {
        switch (surface) {
            case PROFILE:
                return Settings.SHARE_HIDDEN_ITEMS_PROFILE;
            case LIVE:
                return Settings.SHARE_HIDDEN_ITEMS_LIVE;
            default:
                return Settings.SHARE_HIDDEN_ITEMS;
        }
    }

    /** What [surface] hides: its own list once saved, the video list until then. */
    public static String hiddenItems(ShareSurface surface) {
        return resolveHidden(hiddenSetting(surface).get(), Settings.SHARE_HIDDEN_ITEMS.get());
    }

    /** The same, from the saved lists: the settings row shows these even while Hushfeed is paused. */
    public static String savedHiddenItems(ShareSurface surface) {
        return resolveHidden(hiddenSetting(surface).savedValue(), Settings.SHARE_HIDDEN_ITEMS.savedValue());
    }

    private static String resolveHidden(String own, String videoList) {
        return own == null || Settings.SHARE_HIDDEN_ITEMS_FOLLOW_VIDEO.equals(own) ? videoList : own;
    }

    /** What the sheet on screen hides. */
    public static String hiddenItems() {
        return hiddenItems(current);
    }

    public static List<?> channels(List<?> items) {
        try {
            boolean hideRow = Settings.HIDE_SHARE_CHANNELS.get();
            if (hideRow && Settings.KEEP_SHARE_REPOST.get() && items != null) {
                List<?> reposts = reposts(items);
                List<?> kept = filter(reposts, false);
                Logger.printDebug(() -> "Share sheet model " + current + " channels: " + items.size() + " in "
                        + keys(items) + ", " + kept.size() + " kept for Repost");
                return kept;
            }
            return filter("channels", items, hideRow);
        } catch (Throwable ex) {
            HookStatus.threw(FAMILY, "channels", ex);
            Logger.printException(() -> "Could not filter the share channels row", ex);
            return items;
        }
    }

    public static List<?> actions(List<?> items) {
        HELD_REPORT.remove();
        try {
            ShareActionCatalog.observe(items, current);
        } catch (Throwable ex) {
            HookStatus.threw(FAMILY, "action catalog", ex);
            Logger.printException(() -> "Could not record the share actions", ex);
        }
        try {
            List<?> kept = filter("actions", items, Settings.HIDE_SHARE_ACTIONS.get());
            return holdHiddenReport(items, kept);
        } catch (Throwable ex) {
            HookStatus.threw(FAMILY, "actions", ex);
            Logger.printException(() -> "Could not filter the share actions row", ex);
            return items;
        }
    }

    /**
     * A Report this filter hides, kept in the row for Block this creator to take its place (#367).
     * Block goes beside Report and leaves rows TikTok built without one alone, so hiding Report
     * took Block with it. TikTok sorts the row after this filter runs (Report leads the sorted
     * row), so only the sorted row knows where Report belongs: the snapshot constructor runs this
     * filter, sorts, and then hands the row to ShareBlockAuthor on the same thread, which takes
     * Report out again and puts Block where it sat.
     */
    private static final ThreadLocal<Object> HELD_REPORT = new ThreadLocal<>();

    private static List<?> holdHiddenReport(List<?> items, List<?> kept) {
        if (items == null || kept == null || kept == items || !ShareBlockAuthor.wantsReportSlot()) return kept;
        Object report = null;
        for (Object item : items) {
            if ("report".equals(Reflect.string(item, "key", "key")) && !containsSame(kept, item)) {
                report = item;
                break;
            }
        }
        if (report == null) return kept;
        List<Object> held = new ArrayList<>(kept.size() + 1);
        for (Object item : items) if (item == report || containsSame(kept, item)) held.add(item);
        HELD_REPORT.set(report);
        Logger.printDebug(() -> "Share sheet model " + current + " actions: hidden Report held for Block this creator");
        return held;
    }

    private static boolean containsSame(List<?> list, Object item) {
        for (Object each : list) if (each == item) return true;
        return false;
    }

    /** The hidden Report this thread's last actions filter kept in its row, once; null when none. */
    static Object takeHeldReport() {
        Object report = HELD_REPORT.get();
        HELD_REPORT.remove();
        return report;
    }

    static void forgetHeldReportForTests() {
        HELD_REPORT.remove();
    }

    public static boolean contacts(boolean original) {
        try {
            return original && !Settings.HIDE_SHARE_CONTACTS.get();
        } catch (Throwable ex) {
            HookStatus.threw(FAMILY, "contacts", ex);
            Logger.printException(() -> "Could not read the Send to row setting", ex);
            return original;
        }
    }

    private static List<?> filter(String row, List<?> items, boolean hideRow) {
        if (items == null) return null;
        List<?> result = filter(items, hideRow);
        // What each row was handed and kept, by TikTok's own action names. #120's small sheet lost
        // its whole top row with only a few of those hidden, and no export could say whether the
        // row came in short or this let too much go.
        Logger.printDebug(() -> "Share sheet model " + current + " " + row + ": " + items.size() + " in "
                + keys(items) + ", " + result.size() + " kept" + (result == items ? "" : " in a new list"));
        return result;
    }

    private static String keys(List<?> items) {
        List<String> keys = new ArrayList<>(items.size());
        for (Object item : items) {
            String key = Reflect.string(item, "key", "key");
            keys.add(key == null ? "?" : key);
        }
        return keys.toString();
    }

    /**
     * The Share via row's Repost, in a new list, for a hidden row that keeps it (#622). TikTok names
     * it repost on a video, live_repost on a LIVE and comment_repost on a comment.
     */
    private static List<?> reposts(List<?> items) {
        List<Object> kept = new ArrayList<>();
        for (Object item : items) {
            String key = Reflect.string(item, "key", "key");
            if (key != null && REPOST_KEYS.contains(ShareActionCatalog.canonical(key))) kept.add(item);
        }
        return kept;
    }

    private static final Set<String> REPOST_KEYS = new HashSet<>(Arrays.asList("repost", "live repost", "comment repost"));

    private static List<?> filter(List<?> items, boolean hideRow) {
        if (hideRow) return new ArrayList<>();
        String hidden = hiddenItems();
        boolean hideNotInterested = Settings.HIDE_SHARE_NOT_INTERESTED.get();
        boolean ownVideo = ownPost;
        if (hidden.trim().isEmpty() && !hideNotInterested && !ownVideo) return items;
        List<Object> kept = new ArrayList<>(items.size());
        for (Object item : items) {
            String key = Reflect.string(item, "key", "key");
            String canonical = key == null ? null : ShareActionCatalog.canonical(key);
            boolean hide = hideNotInterested && NOT_INTERESTED.equals(canonical);
            // Hide Promote offers on your videos takes Increase views off your own video's sheet (#695).
            if (!hide && ownVideo && PROMOTE.equals(canonical)) hide = PromoteOffers.hideShareAction();
            if (key != null && !hide) {
                for (String entry : hidden.split("[,\\n]")) {
                    if (!entry.trim().isEmpty()
                            && ShareActionCatalog.canonical(entry).equals(ShareActionCatalog.canonical(key))) {
                        hide = true;
                        break;
                    }
                }
            }
            if (!hide) kept.add(item);
        }
        return kept.size() == items.size() ? items : kept;
    }

}
