/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.DramaEpisodes;
import app.morphe.extension.tiktok.feedfilter.FeedItemsFilter;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;

/**
 * For You where it was left, after the app was closed (#761).
 *
 * <p>The videos around the one on screen are on the phone, each in a file of its own as the JSON
 * TikTok's own feed cache keeps a video as, and one more file says which they are and which is on
 * screen. On the next start they take the place of the list TikTok caches for a cold start, and the
 * pager is put on the same video before it's first drawn.
 *
 * <p>For You asks the server for more only once a page came from the server since its last
 * refresh, and a list read from TikTok's feed cache never counts as one. So a list put back sat
 * there with nothing coming under it, after a cold start and after a quick return alike (#761).
 * Until the feed starts over, the list put back counts as one. TikTok's own check for more goes by
 * a place of its own that only a scroll moves, not where a list put back opened, so a moment after
 * each video settles the panel's own request for more runs once the video on screen is within
 * TikTok's usual three of the end. The request is TikTok's, through its own checks.
 *
 * <p>All of it is written while the reader watches, a moment after each new video, and once more as
 * the app leaves the screen. Swiped out of Recents right after a video, TikTok is often gone before
 * it hears that it left the screen, and the next start had an older list or none (#789). A video is
 * turned into text once, and again after it was on screen, since a like is part of it.
 *
 * <p>The server doesn't know what was on that list, so its next pages can hold the same videos.
 * They're taken out of a page before the feed gets it.
 *
 * <p>A video's links run out after a day or so. The player leaves out the ones past their time and
 * plays from TikTok's own play address, which every video carries and which answers with a fresh
 * link, so an old video still plays.
 *
 * <p>The list is used once: the file that names it goes before it's handed over, and comes back
 * only when the feed has held for a moment. A list TikTok can't take can't spoil the start after it.
 *
 * <p>TikTok swiped out of Recents often keeps its process, and it asks for a cold start list only
 * once per process. As it closes it stashes the videos nobody saw in a copy of the feed's last
 * page, and the next opening in that process starts with the stash. The videos above and the one
 * on screen go in front of them there, so For You opens where it was and goes on loading from that
 * page's cursor. Making TikTok ask for a cold start list again instead left the feed stuck on the
 * last kept video, since its first page from the server went in above the list (#761).
 */
@SuppressWarnings("unused")
public final class KeptFeed {
    static final String FILE_NAME = "hushfeed-for-you";
    private static final String FOLDER_NAME = "hushfeed-for-you-videos";
    private static final String FAMILY = "kept For You list";
    private static final int FORMAT = 2;
    /** How many videos above the one on screen are kept. */
    static final int ABOVE = 20;
    /** How many videos below the one on screen are kept. */
    static final int BELOW = 30;
    /** How many videos already shown are remembered, so the server's pages can't bring them again. */
    private static final int MOST_KNOWN = 300;
    /** How long a new video has to stay before the place is written. A quick run of swipes is one write. */
    static final int SETTLE_MS = 300;
    /** How long a list the feed just took has to hold before it's written. */
    static final int PROVEN_MS = 2000;
    /** The most JSON the list holds before it's packed. A video is around 100 KB of it. */
    static final int MOST_BYTES = 8 * 1024 * 1024;
    private static final long HOUR_MS = 60 * 60 * 1000L;
    /** The hours a list is good for when the setting holds something that isn't a number of them. */
    private static final int USUAL_HOURS = 48;
    /** How long a quick return waits for the list to be written. TikTok holds its own request for 1.5 s. */
    private static final int SAVE_WAIT_MS = 1200;
    /** What TikTok marks a video read back from its feed cache with. */
    private static final int FROM_CACHE = 1;
    private static final Charset UTF_8 = Charset.forName("UTF-8");

    /** Turns a video into text and back. */
    interface Codec {
        String write(Object video) throws Exception;

        Object read(String json) throws Exception;
    }

    /** So a test can stand in for the app's Gson. */
    static volatile Codec codecForTests;
    /** So a test can change the app version a list belongs to. */
    static volatile String versionForTests;

    /** Held for a whole save, so two of them never write the same video. Taken before LOCK. */
    private static final Object SAVING = new Object();
    /** The videos on the phone, by id, with the length of their JSON. */
    private static final Map<String, Integer> STORED = new ConcurrentHashMap<>();
    /** Videos that were on screen since they were stored. */
    private static final Set<String> TOUCHED = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private static final Object LOCK = new Object();
    // Guarded by LOCK.
    private static boolean looked;
    private static Saved unpacked;
    private static FeedItemList ready;
    private static String readyId;

    /**
     * How near the end of For You's list TikTok asks for more: its check for more runs once the
     * video on screen is within this many of the last, unless a network experiment says otherwise.
     */
    static final int NEAR_END = 3;
    /** The For You panel's own request for more, by name, which takes TikTok's reason for asking. */
    private static volatile String loader;
    /** The video the first delivery opens at, or null when there's nothing to put back. */
    private static volatile String opening;
    /** Whether For You's activity was closed in this process, and no list has gone in since. */
    private static volatile boolean closed;
    /** Whether For You shows a list put back, and hasn't started over since. */
    private static volatile boolean putBack;
    /** Whether For You's check for more was reported for the list put back. */
    private static volatile boolean checkTold;
    /** The latest write, which may still be going. */
    private static volatile Future<?> saving;
    /** The number of the latest write. An older one still waiting has nothing to add. */
    private static volatile int latest;
    /** The videos shown before this start, oldest first. */
    private static volatile Set<String> shownBefore = Collections.emptySet();
    /** The ones among them further down than the reader has been. They go when the feed starts over. */
    private static volatile Set<String> stillBelow = Collections.emptySet();
    /** The videos the reader came to since this start, oldest first. */
    private static volatile Set<String> reached = Collections.emptySet();
    /** Whether the page this thread is fetching starts the feed over. */
    private static final ThreadLocal<Boolean> STARTS_OVER = new ThreadLocal<>();

    // The main thread's own.
    private static WeakReference<Activity> home = new WeakReference<>(null);
    private static WeakReference<Object> panel = new WeakReference<>(null);
    private static WeakReference<Application> followed = new WeakReference<>(null);
    private static Activity front;
    /** What For You held, and the id on screen, as the app closed, for TikTok's stash. */
    private static List<Object> left;
    private static String leftId;
    private static String lastSaved;
    /** Whether the last save was the one for leaving the screen. */
    private static boolean lastLeft;
    private static String lastCurrent;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable KEEP = () -> keep(false);

    private KeptFeed() {
    }

    /** What's on the phone. */
    static final class Saved {
        String version;
        String account;
        long at;
        /** The video on screen. */
        String current;
        /** The ids of the videos below that could be read, and their JSON, in the same order. */
        List<String> ids = new ArrayList<>();
        List<String> videos = new ArrayList<>();
        /** The ids of all of them, the ones that couldn't be read too. */
        List<String> order = new ArrayList<>();
        /** The videos shown up to then, oldest first. */
        Set<String> shown = new LinkedHashSet<>();
    }

    private static boolean isOn() {
        return Settings.KEEP_FOR_YOU_LIST.get();
    }

    /**
     * Called on TikTok's own worker thread, before it reads its cold start list. True leaves that
     * list where it is, along with the first video it would get ready to play.
     */
    public static boolean replacesColdStart() {
        try {
            return look(false);
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "cold start", problem);
            return false;
        }
    }

    /**
     * Called on the main thread as TikTok stashes the videos nobody saw, which it does as For You
     * closes. The next first request in this process takes the stash as its page: a copy of the
     * feed's last page, cursor and all, holding the videos below the one on screen. With the app
     * closed for real, the kept videos above it and the one on screen go in front, so For You
     * opens where it was and the next page comes from the same cursor. An ad or a LIVE on screen
     * isn't kept and hands its place to the next video. TikTok empties the stash with null.
     */
    public static void stashes(Object unwatched) {
        List<Object> videos = left;
        String wanted = leftId;
        left = null;
        leftId = null;
        try {
            if (!(unwatched instanceof FeedItemList) || videos == null || !closed || !isOn()) return;
            int at = ids(videos).indexOf(wanted);
            if (at < 0) return;
            int first = Math.max(0, at - ABOVE);
            List<Object> back = new ArrayList<>();
            String open = null;
            for (int i = first; i < videos.size(); i++) {
                if (!worthKeeping(videos.get(i))) continue;
                back.add(videos.get(i));
                if (open == null && i >= at) open = id(videos.get(i));
            }
            if (back.isEmpty()) return;
            if (open == null) open = id(back.get(back.size() - 1));
            ((FeedItemList) unwatched).items = back;
            opening = open;
            // Those were shown, but they're this list now and not a server page bringing them again.
            Set<String> shown = new LinkedHashSet<>(shownBefore);
            shown.removeAll(ids(back));
            shownBefore = shown;
            int count = back.size();
            boolean moved = !open.equals(wanted);
            Logger.printInfo(() -> "Kept For You list: TikTok's stash carries " + count + " videos"
                    + (moved ? ", opening at the video nearest the LIVE or ad on screen, which isn't kept" : ""));
            HookStatus.bound(FAMILY, "stash");
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "stash", problem);
        }
    }

    /** What For You holds as the app closes, for {@link #stashes}. On the main thread. */
    private static void leaveBehind(Object forYou) {
        left = null;
        leftId = null;
        if (forYou == null || !isOn()) return;
        Object list = Reflect.invoke(forYou, "getAwemeList");
        Object current = Reflect.invoke(forYou, "getCurrentAweme");
        if (!(list instanceof List) || current == null) return;
        left = new ArrayList<>((List<?>) list);
        leftId = id(current);
    }

    /**
     * Called on a worker thread as the feed takes its cold start list. Answers the kept list, once,
     * or {@code own}.
     */
    public static Object coldStart(Object own) {
        try {
            if (closed) {
                closed = false;
                awaitSave();
                startOver();
            }
            if (!look(true)) return own;
            FeedItemList list;
            synchronized (LOCK) {
                list = ready;
                ready = null;
                if (list == null) return own;
                opening = readyId;
            }
            File file = file();
            if (file != null && file.exists() && !file.delete()) {
                // It would come back on every start from here on.
                opening = null;
                nothingShown();
                return own;
            }
            HookStatus.bound(FAMILY, list.items.size() + " videos put back");
            return list;
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "hand over", problem);
            opening = null;
            return own;
        }
    }

    /**
     * Drops the list, for a reader who asks for a fresh For You before this start has put it back.
     * Called on the main thread.
     */
    public static void forget() {
        closed = false;
        opening = null;
        putBack = false;
        synchronized (LOCK) {
            looked = true;
            unpacked = null;
            ready = null;
            readyId = null;
            nothingShown();
        }
        Utils.runOnBackgroundThread(KeptFeed::delete);
    }

    /** With no list put back, none of its videos is a repeat. Most of them were never on screen. */
    private static void nothingShown() {
        shownBefore = Collections.emptySet();
        stillBelow = Collections.emptySet();
        reached = Collections.emptySet();
        refreshing = false;
    }

    /** Forgets that this process already looked for a list. */
    private static void startOver() {
        synchronized (LOCK) {
            looked = false;
            unpacked = null;
            ready = null;
            readyId = null;
        }
    }

    /** A return right after closing the app can get here before the list is written. */
    private static void awaitSave() {
        Future<?> write = saving;
        if (write == null) return;
        try {
            write.get(SAVE_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (Exception late) {
            Logger.printInfo(() -> "The kept For You list isn't written yet: " + late);
        }
    }

    /**
     * Reads the file the first time, and answers whether a list is waiting. Until {@code last},
     * an account that doesn't match may only mean TikTok's account service isn't up yet, so that
     * isn't settled before then.
     */
    private static boolean look(boolean last) {
        synchronized (LOCK) {
            if (!looked) {
                looked = true;
                try {
                    load(last);
                } catch (Throwable problem) {
                    ready = null;
                    delete();
                    Logger.printException(() -> "Couldn't read the kept For You list", problem);
                }
                if (looked) unpacked = null;
            }
            return ready != null;
        }
    }

    private static void load(boolean last) throws Exception {
        long started = SystemClock.elapsedRealtime();
        // Those of an earlier list of this process.
        nothingShown();
        File file = file();
        if (file == null || !file.exists()) return;
        Saved saved = unpacked;
        if (saved == null && isOn()) saved = read(file);
        String why = saved == null ? "the option is off"
                : reject(saved, version(), System.currentTimeMillis());
        if (why == null && !saved.account.equals(account())) {
            if (!last) {
                looked = false;
                unpacked = saved;
                return;
            }
            why = "another account is signed in";
        }
        if (why != null) {
            String reason = why;
            delete();
            Logger.printInfo(() -> "Kept For You list dropped: " + reason);
            return;
        }
        Codec codec = codec();
        List<Object> videos = new ArrayList<>();
        for (String json : saved.videos) {
            try {
                Object video = codec.read(json);
                if (video != null) videos.add(video);
            } catch (Exception unreadable) {
                // One this build can't read back is left out.
            }
        }
        String next = saved.current;
        FeedItemList list = new FeedItemList();
        list.items = videos;
        list.hasMore = 1;
        // The same rules TikTok's own cached list goes through, so a video hidden since stays hidden.
        list = videos.isEmpty() ? null : FeedItemsFilter.filterCachedFeedList(list);
        if (list == null || list.items == null || list.items.isEmpty()) {
            delete();
            Logger.printInfo(() -> "Kept For You list dropped: the filters hide all of it");
            return;
        }
        Object request = Reflect.invoke(list.items.get(0), "getRequestId");
        if (request instanceof String && !((String) request).isEmpty()) list.requestId = (String) request;
        for (int i = 0; i < saved.ids.size(); i++) {
            STORED.put(saved.ids.get(i), saved.videos.get(i).getBytes(UTF_8).length);
        }
        Set<String> shown = new LinkedHashSet<>(saved.shown);
        shown.addAll(saved.ids);
        List<String> kept = ids(list.items);
        readyId = openAt(saved.order, kept, next);
        stillBelow = new LinkedHashSet<>(kept.subList(kept.indexOf(readyId) + 1, kept.size()));
        shownBefore = shown;
        ready = list;
        int count = list.items.size();
        long took = SystemClock.elapsedRealtime() - started;
        Logger.printInfo(() -> "Kept For You list read: " + count + " videos in " + took + " ms");
    }

    /** A list older than this is dropped, and the feed starts over. */
    private static long mostAgeMs() {
        int hours;
        try {
            hours = Integer.parseInt(Settings.KEEP_FOR_YOU_LIST_HOURS.get().trim());
        } catch (NumberFormatException notANumber) {
            hours = USUAL_HOURS;
        }
        return (hours > 0 ? hours : USUAL_HOURS) * HOUR_MS;
    }

    /** Why {@code saved} can't be put back, or null when it can. */
    static String reject(Saved saved, String version, long now) {
        if (!saved.version.equals(version)) return "TikTok was updated";
        if (saved.at > now || now - saved.at > mostAgeMs()) return "it's too old";
        return saved.videos.isEmpty() ? "it's empty" : null;
    }

    /**
     * The video to open at: {@code wanted}, or the nearest one after it that's still in
     * {@code kept}, or the last one before it.
     */
    static String openAt(List<String> order, List<String> kept, String wanted) {
        int at = Math.max(0, order.indexOf(wanted));
        for (int i = at; i < order.size(); i++) {
            if (kept.contains(order.get(i))) return order.get(i);
        }
        return kept.isEmpty() ? null : kept.get(kept.size() - 1);
    }

    /** Whether a page that starts the feed over took a list put back away, and For You hasn't taken it yet. */
    private static volatile boolean refreshing;

    /**
     * Called on the main thread with the list For You is about to take after a refresh, before it
     * has it. TikTok keeps the rest of a list read from its feed cache under the page that starts
     * the feed over, and the list put back goes in as that cache list. TikTok saw none of the
     * videos above where it was put back on screen in this process, so after a refresh they came
     * back below the new page (#761, S22 pass af). Those and the ones seen since are taken out of
     * the list. What the reader hadn't come to stays where TikTok put it, and the first video,
     * the new page's own, always stays.
     */
    public static void refreshArrives(List<?> videos) {
        if (!refreshing) return;
        refreshing = false;
        try {
            if (videos == null || videos.size() < 2 || !isOn()) return;
            Set<String> seen = new HashSet<>(shownBefore);
            seen.removeAll(stillBelow);
            seen.addAll(reached);
            int before = videos.size();
            for (int i = before - 1; i >= 1; i--) {
                if (seen.contains(id(videos.get(i)))) videos.remove(i);
            }
            int gone = before - videos.size();
            if (gone > 0) {
                Logger.printInfo(() -> "Kept For You list: " + gone
                        + " videos seen before were taken out from under the refreshed page");
            }
            HookStatus.bound(FAMILY, "a refresh without the videos seen before");
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "refresh", problem);
        }
    }

    /**
     * The same, for the page a tap on Home brings. TikTok doesn't hand that one over as a refresh:
     * it puts the page on top of everything the feed already held, the list put back included, and
     * goes to the top (#761, S22 2027-01-02). Every feed's panel takes such a page through this
     * method, so only For You's is looked at.
     */
    public static void latestArrives(Object feed, List<?> videos) {
        if (feed != null && feed == panel.get()) refreshArrives(videos);
    }

    /**
     * Called on the main thread right after For You took a refreshed list, before it's drawn.
     * {@code setCurrentItem} is the name of the panel's own (position, smooth) pager move.
     */
    public static void arrived(Object forYou, List<?> videos, String setCurrentItem) {
        try {
            panel = new WeakReference<>(forYou);
            home = new WeakReference<>(Utils.getActivity());
            closed = false;
            follow();
            if (isOn()) keepIn(PROVEN_MS);
            else if (folder() != null && folder().exists()) Utils.runOnBackgroundThread(KeptFeed::delete);
            Object own = Reflect.invoke(forYou, "getAwemeList");
            List<String> now = ids(own instanceof List ? (List<?>) own : videos);
            if (!stillBelow.isEmpty()) startedOver(now);
            String wanted = opening;
            opening = null;
            if (wanted == null) return;
            int at = now.indexOf(wanted);
            if (at >= 0 && isOn()) {
                putBack = true;
                checkTold = false;
                Logger.printDebug(() -> "Kept For You list: put back at video " + (at + 1) + " of " + now.size());
            }
            // Zero is where the pager is already.
            if (at > 0) {
                forYou.getClass().getMethod(setCurrentItem, int.class, boolean.class).invoke(forYou, at, false);
                // That's a new page to the pager, and not yet a list that held.
                if (isOn()) keepIn(PROVEN_MS);
            }
            HookStatus.bound(FAMILY, at < 0 ? "the video wasn't in the list" : "opened at video " + (at + 1));
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "position", problem);
        }
    }

    /**
     * Called on the main thread right before {@link #arrived} with the name of the For You panel's
     * request for more, the one TikTok's check for more ends in once the list nears its end. It
     * takes TikTok's reason for asking, and still asks only when TikTok's own checks let it.
     */
    public static void loadsMoreWith(String name) {
        loader = name;
    }

    /**
     * Has TikTok ask for more once the video on screen nears the end of a list put back. TikTok's
     * check for more compares the end with a place of its own that only a scroll moves, so a list
     * put back at a video further down never reached it after a cold start (#761).
     */
    private static void moreNearTheEnd(Object forYou, int at, int size) {
        String request = loader;
        if (!putBack || request == null) return;
        boolean near = at >= size - NEAR_END;
        Logger.printDebug(() -> "Kept For You list: on video " + (at + 1) + " of " + size
                + (near ? ", asking TikTok for more" : ""));
        if (!near) return;
        try {
            forYou.getClass().getMethod(request, String.class).invoke(forYou, "default_prefetch");
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "asking for more", problem);
        }
    }

    /**
     * Called on the main thread as For You decides whether it may ask the server for more, once
     * TikTok found it isn't loading already. {@code fetched} is TikTok's own mark for a page from
     * the server since the feed's last refresh, which a list read from its feed cache never sets.
     * The list put back goes in as that cache list, so For You never asked for the page after it
     * (#761). Until the feed starts over, the list put back counts as one. Answers TikTok's mark,
     * non-zero for yes.
     */
    public static int armed(int fetched) {
        if (!putBack) return fetched;
        if (!checkTold) {
            checkTold = true;
            Logger.printInfo(() -> "Kept For You list: For You checks for more"
                    + (fetched != 0 ? "" : ", and the list put back stands in for a page from the server"));
        } else {
            Logger.printDebug(() -> "Kept For You list: For You checks for more, TikTok's own mark " + fetched);
        }
        return 1;
    }

    /**
     * A refresh takes the kept list away with the videos the reader hadn't come to yet. Those were
     * never shown, so the server can bring them. {@code now} is what the feed holds from here on,
     * which can still be some of them.
     */
    private static void startedOver(List<String> now) {
        Set<String> gone = new HashSet<>(stillBelow);
        gone.removeAll(now);
        if (gone.isEmpty()) return;
        Set<String> shown = new LinkedHashSet<>(shownBefore);
        shown.removeAll(gone);
        shownBefore = shown;
        Set<String> below = new LinkedHashSet<>(stillBelow);
        below.retainAll(now);
        stillBelow = below;
    }

    /**
     * Called on the main thread as one of TikTok's video pagers goes to another page, whichever feed
     * it's in and whatever kind of post the page holds.
     */
    public static void pageSelected() {
        if (panel.get() != null) keepIn(SETTLE_MS);
    }

    private static void keepIn(int ms) {
        MAIN.removeCallbacks(KEEP);
        MAIN.postDelayed(KEEP, ms);
    }

    /**
     * Called on a worker thread as TikTok asks the server for a page of For You, which comes back to
     * {@link #withoutRepeats} on the same thread. {@code pullType} is TikTok's own: 1 and 3 start the
     * feed over, by a pull and by a tap on Home, and 2 is more for under the list.
     */
    public static void asks(int pullType) {
        STARTS_OVER.set(pullType == 1 || pullType == 3);
        if (putBack) Logger.printDebug(() -> "Kept For You list: For You asks the server for a page, pull " + pullType);
    }

    /**
     * Called on a worker thread with a page of For You from the server, before the feed has it. Takes
     * out the videos the reader was shown before this start. Within one run TikTok sees to that
     * itself. A page that starts the feed over takes the kept list's place, so what the reader hadn't
     * come to there isn't a repeat. A page of nothing else stays as it is, since an empty one is an
     * error to TikTok and a video opened by a link comes as a page of its own.
     */
    public static void withoutRepeats(FeedItemList page) {
        try {
            if (putBack && page != null && page.items != null && !page.items.isEmpty()) {
                int size = page.items.size();
                Logger.printDebug(() -> "Kept For You list: a page of " + size + " came from the server");
                // A page that starts the feed over takes the list put back away. One added below
                // leaves it on screen, so it goes on asking near its end (#761).
                if (Boolean.TRUE.equals(STARTS_OVER.get())) {
                    putBack = false;
                    refreshing = true;
                }
            }
            Set<String> shown = shownBefore;
            if (shown.isEmpty() || page == null || page.items == null || !isOn()) return;
            if (Boolean.TRUE.equals(STARTS_OVER.get()) && !stillBelow.isEmpty()) {
                shown = new HashSet<>(shown);
                shown.removeAll(stillBelow);
            }
            List<Object> fresh = new ArrayList<>();
            for (Object video : page.items) if (!shown.contains(id(video))) fresh.add(video);
            int repeats = page.items.size() - fresh.size();
            if (repeats == 0 || fresh.isEmpty()) return;
            page.items = fresh;
            Logger.printInfo(() -> "Kept For You list: " + repeats + " videos of it came again and were left out");
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, "repeats", problem);
        }
    }

    /** Watches for the app leaving the screen, once per process. */
    private static void follow() {
        Context context = Utils.getContext();
        Context app = context == null ? null : context.getApplicationContext();
        if (!(app instanceof Application) || followed.get() == app) return;
        followed = new WeakReference<>((Application) app);
        ((Application) app).registerActivityLifecycleCallbacks(SCREENS);
    }

    private static final Application.ActivityLifecycleCallbacks SCREENS = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityResumed(Activity activity) {
            front = activity;
        }

        @Override public void onActivityPaused(Activity activity) {
            if (front == activity) front = null;
        }

        @Override public void onActivityStopped(Activity activity) {
            // Another of TikTok's screens resumes before the one under it stops.
            if (front == null && !activity.isChangingConfigurations()) keep(true);
        }

        @Override public void onActivityCreated(Activity activity, Bundle state) { }
        @Override public void onActivityStarted(Activity activity) { }
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }

        @Override public void onActivityDestroyed(Activity activity) {
            if (activity != home.get() || activity.isChangingConfigurations()) return;
            try {
                leaveBehind(panel.get());
            } catch (Throwable problem) {
                HookStatus.threw(FAMILY, "closing", problem);
            }
            home = new WeakReference<>(null);
            panel = new WeakReference<>(null);
            // The list goes to the next opening, so the place it's left at next is new again.
            lastSaved = null;
            lastCurrent = null;
            closed = true;
        }
    };

    /**
     * Takes what's on screen on the main thread and writes it on another. {@code leaving} is for the
     * app going off screen, which writes the video on screen as it is by then.
     */
    private static void keep(boolean leaving) {
        try {
            Object forYou = panel.get();
            if (forYou == null) return;
            if (!isOn()) {
                if (lastSaved != null) Utils.runOnBackgroundThread(KeptFeed::delete);
                lastSaved = null;
                return;
            }
            Object list = Reflect.invoke(forYou, "getAwemeList");
            Object current = Reflect.invoke(forYou, "getCurrentAweme");
            if (!(list instanceof List) || current == null) return;
            List<Object> videos = new ArrayList<>((List<?>) list);
            String id = id(current);
            List<String> now = ids(videos);
            int at = now.indexOf(id);
            if (at < 0) return;
            if (!leaving) moreNearTheEnd(forYou, at, videos.size());
            String account = account();
            if (account == null) return;
            Set<String> seen = new LinkedHashSet<>(reached);
            addLast(seen, now.subList(0, at + 1));
            reached = seen;
            Set<String> below = new LinkedHashSet<>(stillBelow);
            below.removeAll(seen);
            stillBelow = below;
            // The ids of the list itself are written with it.
            Set<String> known = new LinkedHashSet<>(shownBefore);
            known.removeAll(below);
            addLast(known, seen);
            // The app leaves the screen many times without the feed having moved.
            String state = account + ' ' + id + ' ' + videos.size() + ' ' + id(videos.get(videos.size() - 1));
            if (state.equals(lastSaved) && (lastLeft || !leaving)) return;
            lastSaved = state;
            lastLeft = leaving;
            TOUCHED.add(id);
            if (lastCurrent != null) TOUCHED.add(lastCurrent);
            lastCurrent = id;
            int turn = ++latest;
            FutureTask<?> write = new FutureTask<>(() -> save(videos, at, known, account, turn), null);
            saving = write;
            if (!Utils.runOnBackgroundThread(write)) write.cancel(false);
        } catch (Throwable problem) {
            HookStatus.threw(FAMILY, leaving ? "leaving the app" : "watching", problem);
        }
    }

    /** Puts {@code ids} at the end of {@code known}, and lets the oldest go past {@link #MOST_KNOWN}. */
    private static void addLast(Set<String> known, Collection<String> ids) {
        for (String id : ids) {
            known.remove(id);
            if (!id.isEmpty()) known.add(id);
        }
        Iterator<String> oldest = known.iterator();
        for (int over = known.size() - MOST_KNOWN; over > 0; over--) {
            oldest.next();
            oldest.remove();
        }
    }

    /**
     * Writes the videos around {@code at}, and {@code known}, the ones the reader was shown up to
     * now. The ones nearest it go first toward the size limit.
     */
    private static void save(List<?> videos, int at, Set<String> known, String account, int turn) {
        synchronized (SAVING) {
            if (turn != latest) return;
            try {
                Codec codec = codec();
                int first = Math.max(0, at - ABOVE);
                int last = Math.min(videos.size() - 1, at + BELOW);
                // The place goes first, from the copies already on the phone (#761).
                Set<String> placed = keepPlace(videos, at, first, last, known, account);
                boolean[] kept = new boolean[videos.size()];
                int room = MOST_BYTES;
                int written = 0;
                for (int step = 0; step <= Math.max(at - first, last - at) && room > 0; step++) {
                    for (int side = 0; side < (step == 0 ? 1 : 2); side++) {
                        int index = side == 0 ? at + step : at - step;
                        if (index < first || index > last || !worthKeeping(videos.get(index))) continue;
                        String id = id(videos.get(index));
                        Integer length = STORED.get(id);
                        boolean stored = length != null && !TOUCHED.contains(id);
                        byte[] json = stored ? null : json(codec, videos.get(index));
                        // The copy from before is as good but for a like, and it's tried again next time.
                        if (json == null && length != null) stored = true;
                        if (!stored && json == null) continue;
                        room -= stored ? length : json.length;
                        if (room <= 0) break;
                        if (!stored) {
                            if (!store(id, json)) continue;
                            TOUCHED.remove(id);
                            written++;
                        }
                        kept[index] = true;
                    }
                }
                Set<String> list = new LinkedHashSet<>();
                for (int i = first; i <= last; i++) if (kept[i]) list.add(id(videos.get(i)));
                if (list.isEmpty()) {
                    delete();
                    return;
                }
                // An ad or a LIVE isn't kept, so one on screen hands its place to the next video.
                int open = at;
                while (open <= last && !kept[open]) open++;
                if (open > last) open = at;
                while (!kept[open]) open--;
                if (!list.equals(placed) || open != at) write(list, id(videos.get(open)), known, account);
                int count = written;
                boolean moved = open != at;
                Logger.printInfo(() -> "Kept " + list.size() + " For You videos for the next start, " + count + " of them new"
                        + (moved ? ", opening at the video nearest the LIVE or ad on screen, which isn't kept" : ""));
            } catch (Throwable problem) {
                Logger.printException(() -> "Couldn't keep the For You list", problem);
            }
        }
    }

    /**
     * Writes the place before any video is turned into text, from the copies already on the
     * phone, when the video on screen has one. Turning the videos on screen into text again takes
     * a moment on a phone, and TikTok swiped out of Recents in that moment opened at an older
     * video, four back on the reporter's phone (#761). Gives the list it wrote, or null.
     */
    private static Set<String> keepPlace(List<?> videos, int at, int first, int last, Set<String> known,
            String account) throws IOException {
        if (!worthKeeping(videos.get(at)) || !STORED.containsKey(id(videos.get(at)))) return null;
        boolean[] kept = new boolean[videos.size()];
        int room = MOST_BYTES;
        for (int step = 0; step <= Math.max(at - first, last - at) && room > 0; step++) {
            for (int side = 0; side < (step == 0 ? 1 : 2); side++) {
                int index = side == 0 ? at + step : at - step;
                if (index < first || index > last || !worthKeeping(videos.get(index))) continue;
                Integer length = STORED.get(id(videos.get(index)));
                if (length == null) continue;
                room -= length;
                if (room <= 0) break;
                kept[index] = true;
            }
        }
        if (!kept[at]) return null;
        Set<String> list = new LinkedHashSet<>();
        for (int i = first; i <= last; i++) if (kept[i]) list.add(id(videos.get(i)));
        write(list, id(videos.get(at)), known, account);
        return list;
    }

    /** Puts one video in its file. */
    private static boolean store(String id, byte[] json) throws IOException {
        File folder = folder();
        if (folder == null || !isFileName(id)) return false;
        if (!folder.mkdirs() && !folder.isDirectory()) throw new IOException("No folder for the videos");
        File file = new File(folder, id);
        File part = new File(folder, id + ".part");
        try (OutputStream out = new GZIPOutputStream(new FileOutputStream(part), 16 * 1024)) {
            out.write(json);
        }
        replace(part, file);
        STORED.put(id, json.length);
        return true;
    }

    /** TikTok's ids are digits. Anything that could name another place isn't one. */
    private static boolean isFileName(String id) {
        if (id.isEmpty() || id.length() > 64) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!(c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_' || c == '-')) return false;
        }
        return true;
    }

    /**
     * A start never sees half a file, nor none: Android puts the new one over the old one in one step.
     * The old one only goes first where that's refused.
     */
    static void replace(File part, File file) throws IOException {
        if (part.renameTo(file) || file.delete() && part.renameTo(file)) return;
        part.delete();
        throw new IOException("A file couldn't be put in place");
    }

    private static byte[] json(Codec codec, Object video) {
        for (int go = 0; go < 2; go++) {
            try {
                String json = codec.write(video);
                return json == null ? null : json.getBytes(UTF_8);
            } catch (Exception | LinkageError unwritable) {
                // The feed can change a video while it's read here, which a second go gets past.
            }
        }
        return null;
    }

    /**
     * Whether a video means anything a day later. TikTok's own cold start list leaves out LIVEs,
     * stories, ads and the cards it puts between videos too.
     */
    private static boolean worthKeeping(Object item) {
        return item instanceof Aweme && FeedItemsFilter.isPlainVideo((Aweme) item);
    }

    private static void write(Collection<String> videos, String current, Collection<String> shown, String account) throws IOException {
        File file = file();
        if (file == null) return;
        File part = new File(file.getPath() + ".part");
        synchronized (LOCK) {
            // Turned off meanwhile, and what was kept is gone.
            if (!isOn()) return;
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(part)))) {
                out.writeInt(FORMAT);
                out.writeUTF(version());
                out.writeUTF(account);
                out.writeLong(System.currentTimeMillis());
                out.writeUTF(current);
                out.writeInt(videos.size());
                for (String video : videos) out.writeUTF(video);
                out.writeInt(shown.size());
                for (String video : shown) out.writeUTF(video);
            }
            replace(part, file);
            STORED.keySet().retainAll(videos);
            Set<String> names = new HashSet<>(videos);
            File[] files = folder().listFiles();
            if (files != null) for (File old : files) if (!names.contains(old.getName())) old.delete();
        }
    }

    /**
     * The list {@code file} names, without the videos that can't be read. Throws when it isn't one of
     * these or is cut short.
     */
    static Saved read(File file) throws IOException {
        Saved saved = new Saved();
        List<String> names = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (in.readInt() != FORMAT) throw new IOException("Another format");
            saved.version = in.readUTF();
            saved.account = in.readUTF();
            saved.at = in.readLong();
            saved.current = in.readUTF();
            int count = in.readInt();
            if (count < 0 || count > ABOVE + BELOW + 1) throw new IOException("Too many videos");
            for (int i = 0; i < count; i++) names.add(in.readUTF());
            int shown = in.readInt();
            if (shown < 0 || shown > MOST_KNOWN) throw new IOException("Too many ids");
            for (int i = 0; i < shown; i++) saved.shown.add(in.readUTF());
        }
        saved.order.addAll(names);
        File folder = folder();
        int room = MOST_BYTES;
        for (String name : names) {
            if (folder == null || !isFileName(name)) continue;
            try {
                byte[] video = unpack(new File(folder, name), room);
                room -= video.length;
                saved.ids.add(name);
                saved.videos.add(new String(video, UTF_8));
            } catch (IOException unreadable) {
                // The rest of the list is still good.
            }
        }
        return saved;
    }

    private static byte[] unpack(File file, int most) throws IOException {
        try (InputStream in = new GZIPInputStream(new FileInputStream(file), 16 * 1024)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(128 * 1024);
            byte[] part = new byte[16 * 1024];
            for (int read; (read = in.read(part)) >= 0; ) {
                if (out.size() + read > most) throw new IOException("Too long");
                out.write(part, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static void delete() {
        synchronized (LOCK) {
            STORED.clear();
            File file = file();
            if (file == null) return;
            file.delete();
            new File(file.getPath() + ".part").delete();
            File folder = folder();
            File[] videos = folder.listFiles();
            if (videos != null) for (File video : videos) video.delete();
            folder.delete();
        }
    }

    /** Where the videos themselves are, next to {@link #file}. */
    static File folder() {
        File file = file();
        return file == null ? null : new File(file.getParentFile(), FOLDER_NAME);
    }

    /** Out of Android's backup: the list belongs to this phone and to one account. */
    static File file() {
        Context context = Utils.getContext();
        File folder = context == null ? null : context.getNoBackupFilesDir();
        return folder == null ? null : new File(folder, FILE_NAME);
    }

    /** The account the list belongs to, empty when signed out, or null when it can't be told. */
    private static String account() {
        String id = SignedInUser.id();
        return id != null ? id : SignedInUser.confirmedGuest() ? "" : null;
    }

    private static String version() {
        String forTests = versionForTests;
        if (forTests != null) return forTests;
        String name = Utils.getAppVersionName();
        return name == null ? "" : name;
    }

    private static List<String> ids(List<?> videos) {
        List<String> ids = new ArrayList<>();
        if (videos != null) for (Object video : videos) ids.add(id(video));
        return ids;
    }

    private static String id(Object video) {
        Object id = video instanceof Aweme ? ((Aweme) video).getAid() : null;
        return id instanceof String ? (String) id : "";
    }

    /** TikTok's own Gson both ways, the one its feed cache writes and reads a video with. */
    private static Codec codec() throws ReflectiveOperationException {
        Codec forTests = codecForTests;
        if (forTests != null) return forTests;
        Object gson = DramaEpisodes.tiktokGson();
        Method write = toJson(gson.getClass());
        Method read = DramaEpisodes.fromJson(gson.getClass());
        Method mark = Class.forName("com.ss.android.ugc.aweme.feed.model.AwemeBizOptExtKt")
                .getMethod("setAwemeCacheType", Aweme.class, int.class);
        return new Codec() {
            @Override public String write(Object video) throws Exception {
                return (String) write.invoke(gson, video);
            }

            @Override public Object read(String json) throws Exception {
                Object video = read.invoke(gson, json, Aweme.class);
                if (video != null) mark.invoke(null, video, FROM_CACHE);
                return video;
            }
        };
    }

    /** Gson's toJson(Object), found by shape since its name is shortened. */
    static Method toJson(Class<?> type) throws NoSuchMethodException {
        Method found = null;
        for (Method method : type.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (method.getReturnType() != String.class || parameters.length != 1 || parameters[0] != Object.class) continue;
            if (found != null) throw new NoSuchMethodException(type.getName() + " has two toJson shapes");
            found = method;
        }
        if (found == null) throw new NoSuchMethodException(type.getName() + " has no toJson");
        return found;
    }

    /** So a test starts as a new process does. */
    static void restartForTests() {
        startOver();
        loader = null;
        // Tests share one thread, and a pull asked for in one isn't the next one's.
        STARTS_OVER.remove();
        opening = null;
        closed = false;
        putBack = false;
        checkTold = false;
        saving = null;
        home = new WeakReference<>(null);
        panel = new WeakReference<>(null);
        front = null;
        left = null;
        leftId = null;
        lastSaved = null;
        lastLeft = false;
        lastCurrent = null;
        MAIN.removeCallbacks(KEEP);
        STORED.clear();
        TOUCHED.clear();
        nothingShown();
        Application app = followed.get();
        if (app != null) app.unregisterActivityLifecycleCallbacks(SCREENS);
        followed = new WeakReference<>(null);
    }
}
