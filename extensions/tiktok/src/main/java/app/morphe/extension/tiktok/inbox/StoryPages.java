/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.WeakHashMap;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The pages of a stories tray (#738). TikTok fetches a tray a page at a time, the next one only
 * once the tray or its viewer gets near the end, and its order isn't by time. Sorting the pages it
 * has so far put the oldest story of the first page right in front of the newest one of the second,
 * for anyone who follows enough people. So while the order is on, a tray that has just refreshed
 * asks for the rest itself, the way a long scroll would: one page at a time, with the cursor
 * TikTok's own loader kept, and no more than {@link #MAX_PAGES}.
 */
public final class StoryPages implements LogBufferManager.ReportSection {
    static final String TITLE = "STORY TRAY";
    /** What a refresh is followed by at most. */
    static final int MAX_PAGES = 10;
    /** From a published page to asking for the next, so TikTok's loader has put its cursor away. */
    static final long NEXT_PAGE_MS = 300;
    private static final int MAX_AGES = 24;

    private static final StoryPages INSTANCE = new StoryPages();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Object, Tray> TRAYS = new WeakHashMap<>();
    /** What each tray last showed, by scene. */
    private static final Order[] ORDERS = new Order[2];
    private static boolean installed;

    private StoryPages() {
    }

    /** One tray's model, and what was asked of it since it last refreshed. */
    private static final class Tray implements Runnable {
        final WeakReference<Object> model;
        final int scene;
        /** The refresh the count belongs to. Another object is another refresh. */
        @Nullable
        Object refresh;
        @Nullable
        Object asked;
        int pages;

        Tray(Object model, int scene) {
            this.model = new WeakReference<>(model);
            this.scene = scene;
        }

        @Override
        public void run() {
            Object list = model.get();
            if (list == null || !Settings.SHOW_NEWEST_FOLLOWING_STORIES.get()) return;
            try {
                Object cursor = nextPage(list);
                note(scene, pages, cursor != null);
                // The same cursor again is a page that failed, or one still on its way.
                if (cursor == null || cursor.equals(asked) || pages >= MAX_PAGES) return;
                Method more = Reflect.requiredMethod(list.getClass(), "manualListLoadMore", "story tray", Object.class);
                if (more == null) return;
                asked = cursor;
                pages++;
                note(scene, pages, true);
                more.invoke(list, cursor);
            } catch (Throwable ex) {
                Logger.printException(() -> "Could not ask the stories tray for its next page", ex);
            }
        }
    }

    /** The order a tray was last given. */
    private static final class Order {
        final int items;
        final long[] newest;
        final long[] oldest;
        final boolean moved;
        final long at = System.currentTimeMillis();
        int pages;
        boolean more;

        Order(int items, long[] newest, long[] oldest, boolean moved) {
            this.items = items;
            this.newest = newest;
            this.oldest = oldest;
            this.moved = moved;
        }
    }

    /**
     * A tray's model published a list, on whichever thread TikTok's state runs on.
     *
     * @param refresh the state of its last refresh. TikTok prints it as Success(...) once the first
     *                page is in, and hands out a new object for every refresh.
     */
    public static void published(Object model, Object refresh, int scene) {
        try {
            if (model == null || !StoryTray.sorts(scene) || !Settings.SHOW_NEWEST_FOLLOWING_STORIES.get()) return;
            boolean loaded = String.valueOf(refresh).startsWith("Success(");
            Tray tray;
            synchronized (TRAYS) {
                tray = TRAYS.get(model);
                if (tray == null) {
                    tray = new Tray(model, scene);
                    TRAYS.put(model, tray);
                }
            }
            Tray asking = tray;
            MAIN.post(() -> {
                MAIN.removeCallbacks(asking);
                if (!loaded) return;
                if (asking.refresh != refresh) {
                    asking.refresh = refresh;
                    asking.asked = null;
                    asking.pages = 0;
                }
                MAIN.postDelayed(asking, NEXT_PAGE_MS);
            });
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not follow the stories tray's pages", ex);
        }
    }

    /** The cursor TikTok's loader kept for the next page, the second of a pair, or null at the end. */
    @Nullable
    private static Object nextPage(Object model) throws IllegalAccessException {
        Object loader = Reflect.invoke(Reflect.invoke(model, "getConfig"), "getOperator");
        if (loader == null) return null;
        for (Field field : loader.getClass().getDeclaredFields()) {
            if (!"kotlin.Pair".equals(field.getType().getName())) continue;
            field.setAccessible(true);
            return Reflect.invoke(field.get(loader), "getSecond");
        }
        return null;
    }

    /** What {@link StoryTray#newestFirst} made of a list. The times are in milliseconds, in the order shown. */
    static void ordered(int scene, int items, long[] newest, long[] oldest, boolean moved) {
        synchronized (ORDERS) {
            int slot = scene == StoryTray.INBOX ? 0 : 1;
            Order order = new Order(items, newest, oldest, moved);
            Order before = ORDERS[slot];
            if (before != null) {
                order.pages = before.pages;
                order.more = before.more;
            }
            ORDERS[slot] = order;
            if (installed) return;
            installed = true;
        }
        LogBufferManager.registerReportSection(INSTANCE);
    }

    private static void note(int scene, int pages, boolean more) {
        synchronized (ORDERS) {
            Order order = ORDERS[scene == StoryTray.INBOX ? 0 : 1];
            if (order == null) return;
            order.pages = pages;
            order.more = more;
        }
    }

    @Override
    public String title() {
        return TITLE;
    }

    /** How many circles, how many pages, and how old each story was, with nobody's name. */
    @Override
    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        synchronized (ORDERS) {
            for (int slot = 0; slot < ORDERS.length; slot++) {
                Order order = ORDERS[slot];
                if (order == null) continue;
                lines.add((slot == 0 ? "Inbox: " : "Following: ") + order.items + " circles, " + order.newest.length
                        + " in order of time" + (order.moved ? "" : " as TikTok sent them") + ", " + order.pages
                        + " more pages asked for, " + (order.more ? "more to come" : "no more to come"));
                StringBuilder ages = new StringBuilder("Newest story of each when shown: ");
                for (int i = 0; i < Math.min(order.newest.length, MAX_AGES); i++) {
                    if (i > 0) ages.append(", ");
                    ages.append(age(order.at - order.newest[i]));
                    // The viewer starts a person at the first one not seen yet, which can be this old.
                    if (order.newest[i] - order.oldest[i] >= 60_000L) {
                        ages.append(" (first ").append(age(order.at - order.oldest[i])).append(')');
                    }
                }
                if (order.newest.length > MAX_AGES) ages.append(" and ").append(order.newest.length - MAX_AGES).append(" more");
                lines.add(ages.toString());
            }
        }
        return lines;
    }

    static String age(long millis) {
        long minutes = Math.max(0, millis / 60_000L);
        return minutes < 60 ? minutes + "m" : minutes / 60 + "h" + (minutes % 60 == 0 ? "" : minutes % 60 + "m");
    }

    static StoryPages sectionForTests() {
        return INSTANCE;
    }

    static void resetForTests() {
        synchronized (TRAYS) {
            for (Tray tray : TRAYS.values()) MAIN.removeCallbacks(tray);
            TRAYS.clear();
        }
        synchronized (ORDERS) {
            Arrays.fill(ORDERS, null);
        }
    }
}
