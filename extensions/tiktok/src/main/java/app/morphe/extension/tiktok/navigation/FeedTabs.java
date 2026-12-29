/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * The feed tabs TikTok's Home has right now, and TikTok's own way of switching to one of them,
 * for the menu a held bottom tab opens ({@link TabHoldMenu}, #762).
 *
 * <p>Home builds a page for each tab the feed tab filter leaves, so a tab the reader turned off
 * has no page to switch to. Keep hidden feed tabs in the menu leaves those tabs in Home and takes
 * only their names off the strip. TikTok reads the list as Home starts, so it needs a restart.
 */
final class FeedTabs {
    /** TikTok's tab host. Its name is kept; its methods' names are not, so they're found by shape. */
    static final String HOST_CLASS = "com.bytedance.hox.Hox";

    /** Key to TikTok's tag for every tab the filter handed Home last, in TikTok's order. */
    private static volatile Map<String, String> tags = Collections.emptyMap();
    /** The keys that are in Home only for the menu. */
    private static volatile Set<String> menuOnly = Collections.emptySet();
    /** Strip tabs hidden here, so a view TikTok reuses for another tab shows again. */
    private static final Set<View> HIDDEN = Collections.newSetFromMap(new WeakHashMap<>());

    /** Finds a TikTok class by name, so a test can hand in a stand-in. */
    interface Classes {
        Class<?> named(String name) throws ClassNotFoundException;
    }

    static Classes classes = Class::forName;

    private FeedTabs() {
    }

    /**
     * Whether a tab the reader turned off stays in Home for the menu. Only one whose row is picked
     * does: Home's pager swipes to every tab it has, so any other would be a page with no name and
     * no row.
     */
    static boolean keepsHiddenTab(@Nullable String key) {
        if (key == null || !Settings.HOLD_HOME_HIDDEN_TABS.get() || !TabHoldMenu.isOn(TabHoldMenu.Tab.HOME)) return false;
        return NavigationTabOptions.FOLLOWING.equals(key) ? Settings.HOLD_HOME_FOLLOWING.get()
                : NavigationTabOptions.FRIENDS.equals(key) ? Settings.HOLD_HOME_FRIENDS.get()
                : Settings.HOLD_HOME_OTHER_TABS.get();
    }

    /** What the filter just handed Home: every tab's key and tag, and the ones kept for the menu. */
    static void note(Map<String, String> inHome, Set<String> keptForMenu) {
        tags = Collections.unmodifiableMap(new LinkedHashMap<>(inHome));
        menuOnly = Collections.unmodifiableSet(keptForMenu);
    }

    /** The keys of the tabs Home has, in TikTok's order. */
    static List<String> keys() {
        return new ArrayList<>(tags.keySet());
    }

    static boolean has(String key) {
        return tags.containsKey(key);
    }

    /** Takes the name of a tab kept for the menu off the strip, and puts back a reused view's. */
    static void bindName(View tab, String key) {
        if (menuOnly.contains(key)) {
            if (tab.getVisibility() == View.VISIBLE) {
                tab.setVisibility(View.GONE);
                HIDDEN.add(tab);
            }
        } else if (!HIDDEN.isEmpty() && HIDDEN.remove(tab)) {
            tab.setVisibility(View.VISIBLE);
        }
    }

    /** Switches Home to the feed tab with the key. */
    static boolean open(Activity activity, String key) {
        String tag = tags.get(key);
        return tag != null && openTag(activity, tag);
    }

    /**
     * Switches TikTok to the tab with the tag, a feed tab or a bottom one, through the switch
     * TikTok's own code makes for it. A tag it has no page for does nothing there.
     */
    static boolean openTag(@Nullable Activity activity, String tag) {
        if (activity == null) return false;
        try {
            Class<?> host = classes.named(HOST_CLASS);
            Object tabs = null;
            Method change = null;
            for (Method method : host.getDeclaredMethods()) {
                Class<?>[] takes = method.getParameterTypes();
                boolean ofActivity = Modifier.isStatic(method.getModifiers());
                if (ofActivity && method.getReturnType() == host && takes.length == 1
                        && takes[0].isInstance(activity)) {
                    method.setAccessible(true);
                    tabs = method.invoke(null, activity);
                } else if (!ofActivity && method.getReturnType() == void.class && takes.length == 3
                        && takes[0] == Bundle.class && takes[1] == String.class && takes[2] == boolean.class) {
                    method.setAccessible(true);
                    change = method;
                }
            }
            if (tabs == null || change == null) {
                Logger.printInfo(() -> "TikTok's tab switch wasn't found, so the menu couldn't open " + tag);
                return false;
            }
            change.invoke(tabs, new Bundle(), tag, false);
            Logger.printInfo(() -> "The held tab's menu opened " + tag);
            return true;
        } catch (Throwable error) {
            Logger.printException(() -> "Could not open a feed tab from the held tab's menu", error);
            return false;
        }
    }

    /**
     * The key of the tab TikTok's tab host says is showing in the activity, or null. Its one
     * instance method that takes nothing and returns a String hands back the shown tab's tag
     * ("" for none), on 48.4.2 {@code Hb3}.
     */
    @Nullable
    static String shownKey(@Nullable Activity activity) {
        if (activity == null) return null;
        try {
            Class<?> host = classes.named(HOST_CLASS);
            Object tabs = null;
            Method shown = null;
            for (Method method : host.getDeclaredMethods()) {
                Class<?>[] takes = method.getParameterTypes();
                boolean ofActivity = Modifier.isStatic(method.getModifiers());
                if (ofActivity && method.getReturnType() == host && takes.length == 1
                        && takes[0].isInstance(activity)) {
                    method.setAccessible(true);
                    tabs = method.invoke(null, activity);
                } else if (!ofActivity && method.getReturnType() == String.class && takes.length == 0) {
                    if (shown != null) return null;
                    shown = method;
                }
            }
            if (tabs == null || shown == null) return null;
            shown.setAccessible(true);
            Object tag = shown.invoke(tabs);
            return tag instanceof String ? NavigationTabOptions.normalizeRuntimeTag((String) tag) : null;
        } catch (Throwable error) {
            Logger.printException(() -> "Could not read which feed tab is showing", error);
            return null;
        }
    }

    static void resetForTests() {
        tags = Collections.emptyMap();
        menuOnly = Collections.emptySet();
        HIDDEN.clear();
        classes = Class::forName;
    }
}
