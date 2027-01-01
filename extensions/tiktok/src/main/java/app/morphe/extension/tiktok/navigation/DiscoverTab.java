/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Puts Discover in the bottom bar, in the second spot where Friends sits (#98). Indonesia gets
 * that layout from TikTok; everywhere else needed a region change, which changes the feed too.
 *
 * <p>TikTok lays the bar out from a server gate it parses into its TabConfig class. It has three of
 * them, {@code tab_fcp_config_v2}, {@code tab_fcp_config} and {@code feed_tab_frame_config}, and
 * which one a screen reads depends on the install, so all three get the same edit.
 * TabConfig's {@code bottomTab} map holds five spots, "0" to "4", each a list
 * of candidate tabs, and TikTok shows the first candidate of a spot that passes its rules. In the
 * US spot "1" is [friends, discover], so Friends wins. With the switch on that spot holds Discover
 * alone, or every tab asked for, and {@link #addTabs} shows the ones behind the first. TikTok
 * checks the layout before using it, and a map without all five spots sends it back to its
 * built-in layout, so the one spot is replaced and every other one stays as sent.
 *
 * <p>The layout only says what's on offer. TikTok's Friends tabs each ask a check of their own, and
 * to TikTok "Friends is on top" and "Friends is in the bottom bar" are one answer: with Friends on
 * top the bottom tab turns itself off and Discover gets the spot. That's the layout some countries
 * have. {@link #friendsOnTop}, {@link #friendsTopIndex} and {@link #friendsInBottomBar} answer those
 * checks, and {@link #useSavedTabs} makes TikTok ask them: on its fast start it reuses the last run's
 * tab list without asking any tab.
 *
 * <p>Community goes in the same spot (#558). TikTok has a bottom Community tab of its own, with its
 * own icon, that turns on when a spot of this layout lists "explore", and its top tab turns off
 * when the top row doesn't. TikTok only lets that tab sit in the second spot.
 *
 * <p>Shop has the same two tabs under "mall", and TikTok hands its spot to Friends for some accounts
 * (#772). It asks three things before showing one: whether the bottom bar offers it, whether the top
 * row does, each from this layout or an older experiment, and whether the account has a Shop at all.
 * Community is asked about the same way, by {@link #communityInBottomBar} and {@link #communityOnTop}.
 * {@link #shopInBottomBar}, {@link #shopOnTop} and {@link #accountHasShop} answer those.
 */
public final class DiscoverTab {
    static final String GATE_KEY = "tab_fcp_config_v2";
    static final String OLDER_GATE_KEY = "tab_fcp_config";
    static final String FRAME_GATE_KEY = "feed_tab_frame_config";
    static final String SPOT = "1";
    static final String DISCOVER = "discover";
    /** The key both of TikTok's Community tabs look for in the layout. */
    static final String EXPLORE = "explore";
    /** The key both of TikTok's Shop tabs look for in the layout. */
    static final String MALL = "mall";
    static final String FRIENDS = "friends";
    static final String FOLLOWING = "following";
    private static final String BOTTOM_KEY_FIELD = "bottomTabKey";
    private static final String TOP_KEY_FIELD = "topTabKey";
    /** What the bottom tab filter calls the Discover tab once TikTok shows it. */
    public static final String FILTER_KEY = BottomNavigationTabOptions.normalizeRuntimeTag(DISCOVER);
    /** What the bottom tab filter calls the Community tab, whose tag is the top one's too. */
    public static final String COMMUNITY_FILTER_KEY = BottomNavigationTabOptions.normalizeRuntimeTag("homepage_explore");
    /** The {@code hookdetails} family that shows the Community edits landed. */
    static final String COMMUNITY_FAMILY = "community tab";
    /** The same for Shop. */
    static final String SHOP_FAMILY = "shop tab";

    private DiscoverTab() {
    }

    /**
     * The keys of the tabs the switches ask for in the second spot, none when TikTok keeps its own.
     * TikTok shows the first, and {@link #addTabs} the others where that hook was found.
     */
    static List<String> spotTabs() {
        List<String> tabs = new ArrayList<>();
        if (Settings.SHOP_BOTTOM_TAB.get()) tabs.add(MALL);
        if (Settings.COMMUNITY_BOTTOM_TAB.get()) tabs.add(EXPLORE);
        // Friends on top leaves its spot to Discover, unless another tab was asked for.
        if (Settings.DISCOVER_BOTTOM_TAB.get() || tabs.isEmpty() && Settings.FRIENDS_TOP_TAB.get()) tabs.add(DISCOVER);
        List<String> order = BottomBarLayout.split(Settings.BOTTOM_BAR_ORDER.get());
        // The old switches only ever gave one tab, so a bar the editor hasn't saved keeps that one.
        if (order.isEmpty() || !SettingsStatus.severalBottomTabsEnabled) return tabs.size() > 1 ? tabs.subList(0, 1) : tabs;
        // Friends has no switch: it stays when the bar it was arranged on has it.
        if (!tabs.isEmpty() && !Settings.FRIENDS_TOP_TAB.get() && order.contains(BottomNavigationTabOptions.FRIENDS)) {
            tabs.add(0, FRIENDS);
        }
        return tabs;
    }

    /** Whether the switches ask for the tab with this layout key. */
    static boolean asksFor(String key) {
        return spotTabs().contains(key);
    }

    /**
     * TikTok's finished list of bottom tabs, with the ones asked for that lost the second spot to
     * another. Some accounts fill the spot by rules of TikTok's own and keep Friends there, so a tab
     * nobody asked for comes off. TikTok pairs the buttons with the tabs, and both lists get them.
     */
    @SuppressWarnings("unused")
    public static Object addTabs(Object maker, Object context, Object made) {
        try {
            List<String> wanted = spotTabs();
            if (made == null || wanted.isEmpty()) return made;
            List<Object> buttons = new ArrayList<>((List<?>) Reflect.invoke(made, "getFirst"));
            List<Object> tabs = new ArrayList<>((List<?>) Reflect.invoke(made, "getSecond"));
            boolean changed = false;
            StringBuilder report = new StringBuilder("Bottom bar tabs asked for:");
            for (String key : wanted) {
                String said;
                // One tab that fails doesn't take the others with it.
                try {
                    said = addTab(maker, context, key, buttons, tabs);
                } catch (Throwable problem) {
                    Logger.printException(() -> "Bottom bar: could not add " + key, problem);
                    said = "failed with " + problem;
                }
                changed |= ADDED.equals(said);
                report.append(' ').append(key).append(' ').append(said).append(',');
            }
            changed |= takeOffUnasked(wanted, buttons, tabs);
            report.append(" bar now");
            for (Object tab : tabs) report.append(' ').append(tagOf(tab));
            Logger.printInfo(report::toString);
            return changed ? made.getClass().getConstructor(Object.class, Object.class).newInstance(buttons, tabs) : made;
        } catch (Throwable problem) {
            Logger.printException(() -> "Bottom bar: left TikTok's own tabs, without the extra ones", problem);
            return made;
        }
    }

    private static final String ADDED = "added";

    /** Puts one tab and its button behind the others of the spot, and says what came of it. */
    private static String addTab(Object maker, Object context, String key, List<Object> buttons, List<Object> tabs) {
        Object tab = bottomTab(maker, key);
        if (tab == null) return "isn't in TikTok's list";
        if (placeOf(tabs, tagOf(tab)) >= 0) return "is TikTok's own";
        if (!Boolean.TRUE.equals(Reflect.invoke(tab, "enable"))) return "is off for this account";
        Object button = bottomTabButton(maker, context, tab);
        if (button == null) return "got no button";
        int at = nextSpot(tabs);
        tabs.add(at, tab);
        buttons.add(Math.min(at, buttons.size()), button);
        return ADDED;
    }

    /** Takes the spot's other tabs off once one that was asked for is there. A saved bar keeps its own. */
    private static boolean takeOffUnasked(List<String> wanted, List<Object> buttons, List<Object> tabs) {
        List<String> keep = BottomBarLayout.split(Settings.BOTTOM_BAR_ORDER.get());
        boolean there = false;
        for (String key : wanted) {
            String tag = BottomBarLayout.keyOf(key);
            keep.add(tag);
            there |= placeOf(tabs, tag) >= 0;
        }
        if (!there || buttons.size() != tabs.size()) return false;
        boolean changed = false;
        for (int i = tabs.size() - 1; i >= 0; i--) {
            String tag = tagOf(tabs.get(i));
            if (!BottomBarLayout.sharesASpot(tag) || keep.contains(tag)) continue;
            tabs.remove(i);
            buttons.remove(i);
            changed = true;
        }
        return changed;
    }

    /** TikTok's bottom tab with this layout key, or null. The patch writes the body. */
    private static Object bottomTab(Object maker, String key) {
        return tabsForTests == null ? null : tabsForTests.tab(key);
    }

    /** The button TikTok makes for one of its bottom tabs. The patch writes the body. */
    private static Object bottomTabButton(Object maker, Object context, Object tab) {
        return tabsForTests == null ? null : tab;
    }

    /** Stands in for the patched bodies in a test. */
    static TabFinder tabsForTests;

    /** Java.util.function needs API 24. */
    interface TabFinder {
        Object tab(String key);
    }

    private static String tagOf(Object tab) {
        return BottomNavigationTabOptions.normalizeRuntimeTag(NavigationTabsFilter.getTag(tab));
    }

    private static int placeOf(List<Object> tabs, String tag) {
        for (int i = 0; i < tabs.size(); i++) if (tag != null && tag.equals(tagOf(tabs.get(i)))) return i;
        return -1;
    }

    /** Behind the last tab in the second spot, or behind Home. */
    private static int nextSpot(List<Object> tabs) {
        int last = 0;
        for (int i = 0; i < tabs.size(); i++) if (BottomBarLayout.sharesASpot(tagOf(tabs.get(i)))) last = i;
        return Math.min(last + 1, tabs.size());
    }

    /** The {@code hookdetails} family for a tab that has a place in both rows, or null for Discover and Friends. */
    private static String family(String spot) {
        return MALL.equals(spot) ? SHOP_FAMILY : EXPLORE.equals(spot) ? COMMUNITY_FAMILY : null;
    }

    /** Every value the App AB class's typed object getter returns, with its key. */
    @SuppressWarnings("unused")
    public static Object apply(String key, Object value) {
        if (value == null
                || !(GATE_KEY.equals(key) || OLDER_GATE_KEY.equals(key) || FRAME_GATE_KEY.equals(key))) {
            return value;
        }
        List<String> tabs = spotTabs();
        try {
            if (!tabs.isEmpty() && putInSecondSpot(value, tabs)) {
                for (String tab : tabs) if (family(tab) != null) HookStatus.bound(family(tab), "bottom bar");
            }
        } catch (Throwable problem) {
            Logger.printException(() -> "Bottom bar: left the second spot as TikTok sent it, without " + tabs, problem);
        }
        try {
            for (String tab : tabs) {
                if (family(tab) != null && takeOffTopRow(value, tab)) HookStatus.bound(family(tab), "top row");
            }
        } catch (Throwable problem) {
            Logger.printException(() -> "Bottom bar: left the top tabs as TikTok sent them, with " + tabs, problem);
        }
        try {
            if (Settings.FRIENDS_TOP_TAB.get()) {
                putFriendsOnTop(value);
            }
        } catch (Throwable problem) {
            Logger.printException(() -> "Friends tab: left the top tabs as TikTok sent them", problem);
        }
        return value;
    }

    /** TikTok's answer to whether Friends is in the top row. Most installs get it from an experiment. */
    @SuppressWarnings("unused")
    public static boolean friendsOnTop(boolean sent) {
        return sent || Settings.FRIENDS_TOP_TAB.get();
    }

    /** Where the experiment puts Friends in the top row, -1 meaning it isn't there. */
    @SuppressWarnings("unused")
    public static int friendsTopIndex(int sent) {
        return sent < 0 && Settings.FRIENDS_TOP_TAB.get() ? 1 : sent;
    }

    /** Whether TikTok's Friends tab stays in the bottom bar, so with this off the tab picked for the spot wins it. */
    @SuppressWarnings("unused")
    public static boolean friendsInBottomBar(boolean sent) {
        return sent && (spotTabs().isEmpty() || asksFor(FRIENDS));
    }

    /** TikTok's fast start reuses the last run's tab list and asks none of the checks above. */
    @SuppressWarnings("unused")
    public static boolean useSavedTabs(boolean sent) {
        return sent && spotTabs().isEmpty() && !AddedTopTabs.asksForAny();
    }

    /** Whether Community has its bottom tab. TikTok asks an older experiment where this layout isn't in use. */
    @SuppressWarnings("unused")
    public static boolean communityInBottomBar(boolean sent) {
        return asksFor(EXPLORE) || sent && !AddedTopTabs.asksFor(EXPLORE);
    }

    /** Whether Community is in the top row. TikTok shows it in one of the two rows, never both. */
    @SuppressWarnings("unused")
    public static boolean communityOnTop(boolean sent) {
        return (sent || AddedTopTabs.asksFor(EXPLORE)) && !asksFor(EXPLORE);
    }

    /** Whether the bottom bar offers Shop. TikTok asks an older experiment where this layout isn't in use. */
    @SuppressWarnings("unused")
    public static boolean shopInBottomBar(boolean sent) {
        return asksFor(MALL) || sent && !AddedTopTabs.asksFor(MALL);
    }

    /** Whether the top row offers Shop. TikTok shows it in one of the two rows, never both. */
    @SuppressWarnings("unused")
    public static boolean shopOnTop(boolean sent) {
        return (sent || AddedTopTabs.asksFor(MALL)) && !asksFor(MALL);
    }

    /** Whether TikTok's server gave this account a Shop tab. Every Shop tab asks it after the two above. */
    @SuppressWarnings("unused")
    public static boolean accountHasShop(boolean sent) {
        return sent || asksFor(MALL) || AddedTopTabs.asksFor(MALL);
    }

    /**
     * Adds Friends to the row along the top of the feed, just left of Following (#98). TikTok's
     * Friends tab asks this same layout whether it has an item with its key, so the item is what
     * turns it on. False when there's no row to add to, which leaves the layout as it was.
     */
    static boolean putFriendsOnTop(Object config) throws ReflectiveOperationException {
        List<Object> items = topRow(config);
        if (items == null || items.isEmpty()) {
            return false;
        }
        // Left of the last tab, For You, on an account with no Following tab to sit beside.
        int spot = items.size() - 1;
        for (int index = 0; index < items.size(); index++) {
            String itemKey = tabKey(items.get(index), TOP_KEY_FIELD);
            if (FRIENDS.equals(itemKey)) {
                return true;
            }
            if (FOLLOWING.equals(itemKey)) {
                spot = index;
            }
        }
        items.add(spot, newTopTab(items.get(0).getClass()));
        return true;
    }

    /**
     * Takes every item with the key out of the top row, which is what turns that top tab off.
     * False when there's no row, which leaves the layout as it was.
     */
    static boolean takeOffTopRow(Object config, String key) throws ReflectiveOperationException {
        List<Object> items = topRow(config);
        if (items == null) {
            return false;
        }
        for (int index = items.size() - 1; index >= 0; index--) {
            if (key.equals(tabKey(items.get(index), TOP_KEY_FIELD))) {
                items.remove(index);
            }
        }
        return true;
    }

    /** The layout's row of top tab items, as the list TikTok reads, or null when it has none. */
    @SuppressWarnings("unchecked")
    private static List<Object> topRow(Object config) throws IllegalAccessException {
        Field topField = findField(config.getClass(), "topTab");
        if (topField == null) {
            return null;
        }
        topField.setAccessible(true);
        Object top = topField.get(config);
        if (top == null) {
            return null;
        }
        Field rowField = findField(top.getClass(), "topTabList");
        if (rowField == null) {
            return null;
        }
        rowField.setAccessible(true);
        Object row = rowField.get(top);
        return row instanceof List ? (List<Object>) row : null;
    }

    /** TikTok's item takes its key first and can go without the rest; the Kotlin defaults constructor is synthetic. */
    private static Object newTopTab(Class<?> type) throws ReflectiveOperationException {
        Constructor<?> widest = null;
        for (Constructor<?> candidate : type.getDeclaredConstructors()) {
            Class<?>[] parameters = candidate.getParameterTypes();
            if (!candidate.isSynthetic() && parameters.length > 0 && parameters[0] == String.class
                    && (widest == null || parameters.length > widest.getParameterTypes().length)) {
                widest = candidate;
            }
        }
        if (widest == null) {
            throw new NoSuchMethodException("a constructor taking the key on " + type.getName());
        }
        widest.setAccessible(true);
        Object[] arguments = new Object[widest.getParameterTypes().length];
        arguments[0] = FRIENDS;
        return widest.newInstance(arguments);
    }

    /**
     * Makes tabs with these keys the only candidates of the second spot. False when the layout has no
     * such spot or no tab to copy the class from, which leaves it as it was.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static boolean putInSecondSpot(Object config, List<String> wanted) throws ReflectiveOperationException {
        Field slotsField = findField(config.getClass(), "bottomTab");
        if (slotsField == null) {
            return false;
        }
        slotsField.setAccessible(true);
        Object slots = slotsField.get(config);
        if (!(slots instanceof Map)) {
            return false;
        }
        Map map = (Map) slots;
        Object spot = map.get(SPOT);
        if (!(spot instanceof List)) {
            return false;
        }
        List<?> candidates = (List<?>) spot;
        List<String> keys = new ArrayList<>();
        for (Object candidate : candidates) keys.add(tabKey(candidate, BOTTOM_KEY_FIELD));
        if (keys.equals(wanted)) return true;
        Object template = anyTab(map);
        if (template == null) {
            return false;
        }
        // A new one rather than TikTok's own Discover candidate, whose rules may be what keeps it
        // out where it is listed. The field is declared as an ArrayList.
        ArrayList<Object> only = new ArrayList<>(wanted.size());
        for (String key : wanted) only.add(newTab(template.getClass(), key));
        try {
            map.put(SPOT, only);
        } catch (UnsupportedOperationException readOnly) {
            Map copy = new LinkedHashMap(map);
            copy.put(SPOT, only);
            slotsField.set(config, copy);
        }
        return true;
    }

    private static Object anyTab(Map<?, ?> slots) {
        for (Object spot : slots.values()) {
            if (spot instanceof List) {
                for (Object tab : (List<?>) spot) {
                    if (tab != null) {
                        return tab;
                    }
                }
            }
        }
        return null;
    }

    private static Object newTab(Class<?> type, String tabKey) throws ReflectiveOperationException {
        try {
            Constructor<?> constructor = type.getDeclaredConstructor(String.class, Map.class);
            constructor.setAccessible(true);
            return constructor.newInstance(tabKey, null);
        } catch (NoSuchMethodException noKeyConstructor) {
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object tab = constructor.newInstance();
            Field key = findField(type, BOTTOM_KEY_FIELD);
            if (key == null) {
                throw new NoSuchFieldException(BOTTOM_KEY_FIELD + " on " + type.getName());
            }
            key.setAccessible(true);
            key.set(tab, tabKey);
            return tab;
        }
    }

    private static String tabKey(Object tab, String keyField) throws IllegalAccessException {
        if (tab == null) {
            return null;
        }
        Field key = findField(tab.getClass(), keyField);
        if (key == null) {
            return null;
        }
        key.setAccessible(true);
        Object value = key.get(tab);
        return value instanceof String ? (String) value : null;
    }

    /** An instance field only: every write above is to the tab layout's own fields, never a static. */
    private static Field findField(Class<?> type, String name) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                if (!Modifier.isStatic(field.getModifiers())) {
                    return field;
                }
            } catch (NoSuchFieldException ignored) {
                // Declared further up, or not at all.
            }
        }
        return null;
    }
}
