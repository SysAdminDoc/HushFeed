/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.content.Context;
import android.graphics.drawable.Drawable;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.comment.CommentSearch;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * What Modify bottom bar edits: the buttons on the bar from left to right, and the ones that can go on it.
 * It reads the settings of the switches it replaced, so a bar set up with those opens as it was.
 */
public final class BottomBarLayout {
    public static final String HOME = BottomNavigationTabOptions.HOME;
    public static final String PROFILE = BottomNavigationTabOptions.PROFILE;
    static final String FRIENDS = BottomNavigationTabOptions.FRIENDS;
    static final String SHOP = BottomNavigationTabOptions.MALL;
    static final String DISCOVER = DiscoverTab.FILTER_KEY;
    static final String COMMUNITY = DiscoverTab.COMMUNITY_FILTER_KEY;
    public static final String SEARCH = "search";

    /** The tabs TikTok picks one of, for its second spot. */
    private static final List<String> SHARED_SPOT = Arrays.asList(FRIENDS, DISCOVER, COMMUNITY, SHOP);
    private static final List<String> PAGES = Arrays.asList(ShortcutBottomTab.WATCH_HISTORY,
            ShortcutBottomTab.ACTIVITY_CENTER, ShortcutBottomTab.FAVORITES, ShortcutBottomTab.TIKTOK_SETTINGS);

    private BottomBarLayout() {
    }

    /** Whether TikTok makes this button, rather than Hushfeed. */
    static boolean isTikToks(String key) {
        return !SEARCH.equals(key) && !PAGES.contains(key) && !VideoBottomButtons.SETTINGS.containsKey(key);
    }

    /** Whether the button acts on the video, and so only shows over a feed. */
    public static boolean isForVideo(String key) {
        return VideoBottomButtons.SETTINGS.containsKey(key);
    }

    static List<String> split(@Nullable String keys) {
        LinkedHashSet<String> list = new LinkedHashSet<>();
        if (keys != null) for (String key : keys.split(",")) if (!key.trim().isEmpty()) list.add(key.trim());
        return new ArrayList<>(list);
    }

    /** {@code keys} as {@code order} has them. One it doesn't name stays behind the one before it. */
    static List<String> sort(List<String> keys, List<String> order) {
        List<String> sorted = new ArrayList<>(order);
        sorted.retainAll(keys);
        for (int i = 0; i < keys.size(); i++) {
            if (sorted.contains(keys.get(i))) continue;
            sorted.add(i == 0 ? 0 : sorted.indexOf(keys.get(i - 1)) + 1, keys.get(i));
        }
        return sorted;
    }

    static boolean sharesASpot(@Nullable String key) {
        return SHARED_SPOT.contains(key);
    }

    /** Whether the tab was taken off the bar. Home never is, and Profile only while Settings is on it. */
    static boolean isRemoved(@Nullable String key) {
        List<String> removed = split(Settings.BOTTOM_BAR_REMOVED.get());
        if (key == null || HOME.equals(key) || !removed.contains(key)) return false;
        return !PROFILE.equals(key) || Settings.BOTTOM_SHORTCUT_TAB.get().contains(ShortcutBottomTab.TIKTOK_SETTINGS);
    }

    /** The tab's key here, from its key in TikTok's layout. */
    static String keyOf(String layoutKey) {
        return DiscoverTab.EXPLORE.equals(layoutKey) ? COMMUNITY : DiscoverTab.MALL.equals(layoutKey) ? SHOP
                : DiscoverTab.DISCOVER.equals(layoutKey) ? DISCOVER : FRIENDS;
    }

    /** The tabs TikTok made its bar from, before the filter, or its usual ones when it hasn't made one yet. */
    private static List<String> tikToks() {
        List<String> made = NavigationTabsFilter.madeBottomTabs();
        // A backup from before this editor asks for its tab by the switch alone.
        boolean restored = split(Settings.BOTTOM_BAR_ORDER.savedValue()).isEmpty() && NavigationTabsFilter.asksForOtherTabs();
        if (!made.isEmpty() && !restored) return made;
        List<String> tabs = new ArrayList<>();
        tabs.add(HOME);
        for (String tab : DiscoverTab.spotTabs()) tabs.add(keyOf(tab));
        if (tabs.size() == 1) tabs.add(FRIENDS);
        List<String> others = new ArrayList<>(made.isEmpty() ? Arrays.asList(BottomNavigationTabOptions.PUBLISH,
                BottomNavigationTabOptions.INBOX, PROFILE) : made);
        others.removeAll(SHARED_SPOT);
        others.remove(HOME);
        tabs.addAll(others);
        return tabs;
    }

    private static boolean replacesHome() {
        return Settings.SEARCH_INSTEAD_OF_HOME.savedValue();
    }

    /** The buttons on the bar, left to right, as they're saved. */
    public static List<String> onBar() {
        List<String> order = split(Settings.BOTTOM_BAR_ORDER.savedValue());
        List<String> removed = split(Settings.BOTTOM_BAR_REMOVED.savedValue());
        removed.remove(HOME);
        if (!isRemoved(PROFILE)) removed.remove(PROFILE);
        Set<String> listed = BottomNavigationTabOptions.parseEnabledKeys(Settings.BOTTOM_NAVIGATION_TABS.savedValue());
        boolean filtered = Settings.BOTTOM_NAVIGATION.savedValue();
        List<String> made = tikToks();
        List<String> keys = new ArrayList<>();
        for (String key : made) {
            if (HOME.equals(key) && replacesHome()) {
                keys.add(SEARCH);
                continue;
            }
            BooleanSetting asked = switchOf(key);
            boolean switched = (asked != null && asked.savedValue())
                    || (DISCOVER.equals(key) && Settings.FRIENDS_TOP_TAB.savedValue());
            if (!removed.contains(key) && (!filtered || listed.contains(key) || switched)) keys.add(key);
        }
        // Put on the bar just now, and there after a restart.
        for (String key : order) {
            if (isTikToks(key) && !made.contains(key) && !removed.contains(key)
                    && !NavigationTabsFilter.madeBottomTabs().isEmpty()
                    && (waitsForRestart || NavigationTabsFilter.asksForOtherTabs())) keys.add(key);
        }
        if (Settings.SEARCH_BOTTOM_TAB.savedValue() && !keys.contains(SEARCH)) keys.add(SEARCH);
        for (String page : split(Settings.BOTTOM_SHORTCUT_TAB.savedValue())) if (PAGES.contains(page)) keys.add(page);
        for (Map.Entry<String, BooleanSetting> button : VideoBottomButtons.SETTINGS.entrySet()) {
            if (button.getValue().savedValue()) keys.add(button.getKey());
        }
        return sort(keys, order);
    }

    /** Every button there is to pick, on the bar or not. */
    public static List<String> all() {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        Set<String> seen = BottomNavigationTabOptions.parseObservedKeys(
                Settings.BOTTOM_NAVIGATION_OBSERVED_TABS.savedValue());
        List<String> made = tikToks();
        keys.add(HOME);
        // Friends can't be asked for, so it's here only where TikTok has shown it.
        if (seen.contains(FRIENDS) || made.contains(FRIENDS)
                || NavigationTabsFilter.madeBottomTabs().contains(FRIENDS)) keys.add(FRIENDS);
        if (SettingsStatus.discoverTabEnabled) keys.addAll(Arrays.asList(DISCOVER, COMMUNITY, SHOP));
        keys.addAll(Arrays.asList(BottomNavigationTabOptions.PUBLISH, BottomNavigationTabOptions.INBOX, PROFILE));
        keys.addAll(seen);
        keys.addAll(made);
        keys.add(SEARCH);
        keys.addAll(VideoBottomButtons.SETTINGS.keySet());
        keys.addAll(PAGES);
        return new ArrayList<>(keys);
    }

    /** TikTok's own bar, with nothing of Hushfeed's on it. */
    public static List<String> tikToksOwn() {
        List<String> keys = new ArrayList<>(tikToks());
        for (String key : SHARED_SPOT) {
            BooleanSetting asked = switchOf(key);
            if (asked != null && asked.savedValue() && keys.contains(key) && all().contains(FRIENDS)) {
                if (keys.contains(FRIENDS)) keys.remove(key);
                else keys.set(keys.indexOf(key), FRIENDS);
            }
        }
        return keys;
    }

    /** The tab on {@code bar} that {@code key} has to take the place of, or null. */
    @Nullable
    public static String pushedOffBy(String key, Collection<String> bar) {
        if (SettingsStatus.severalBottomTabsEnabled || !SHARED_SPOT.contains(key)) return null;
        for (String other : bar) if (!other.equals(key) && SHARED_SPOT.contains(other)) return other;
        return null;
    }

    /** Whether {@code bar} has Home, or the Search button an older switch put in its place. */
    public static boolean keepsHome(Collection<String> bar) {
        return bar.contains(HOME) || (replacesHome() && bar.contains(SEARCH));
    }

    /**
     * Whether {@code bar} still leads to Hushfeed's settings, through Profile or TikTok's settings.
     * A held Home doesn't count: its switch can be turned off later.
     */
    public static boolean leadsToSettings(Collection<String> bar) {
        return bar.contains(PROFILE) || bar.contains(ShortcutBottomTab.TIKTOK_SETTINGS);
    }

    public static boolean blocksNewTabs() {
        return Settings.BOTTOM_NAVIGATION.savedValue() && Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.savedValue();
    }

    public static Map<Setting<?>, Object> nameChanges(Map<String, String> names) {
        Map<Setting<?>, Object> changes = new LinkedHashMap<>();
        for (Map.Entry<StringSetting, String> name : BottomTabLabels.settingsFor(names).entrySet()) {
            put(changes, name.getKey(), name.getValue());
        }
        return changes;
    }

    /** Whether the bar shows a name for the button: Create is a picture alone. */
    public static boolean hasName(String key) {
        return !BottomNavigationTabOptions.PUBLISH.equals(key);
    }

    public static Map<Setting<?>, Object> changes(List<String> bar, boolean blockNew) {
        Map<Setting<?>, Object> changes = new LinkedHashMap<>();
        List<String> made = tikToks();
        List<String> removed = new ArrayList<>();
        Set<String> known = BottomNavigationTabOptions.parseEnabledKeys(Settings.BOTTOM_NAVIGATION_TABS.savedValue());
        for (String key : all()) {
            if (!isTikToks(key)) continue;
            known.add(key);
            if (!bar.contains(key) && !HOME.equals(key)) removed.add(key);
        }
        put(changes, Settings.BOTTOM_BAR_ORDER, String.join(",", bar));
        put(changes, Settings.BOTTOM_BAR_REMOVED, String.join(",", removed));

        // The old list of tabs is taken over by the removed ones, and only still tells new tabs apart.
        if (Settings.BOTTOM_NAVIGATION.savedValue() || blockNew) {
            put(changes, Settings.BOTTOM_NAVIGATION_TABS, BottomNavigationTabOptions.serializeEnabledKeys(known));
        }
        put(changes, Settings.BOTTOM_NAVIGATION, blockNew);
        put(changes, Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS, blockNew);

        List<String> sharing = new ArrayList<>(bar);
        sharing.retainAll(SHARED_SPOT);
        for (String key : SHARED_SPOT) {
            BooleanSetting asked = switchOf(key);
            // One TikTok shows by itself is still asked for next to another, which would take its spot.
            if (asked != null) put(changes, asked, bar.contains(key)
                    && (asked.savedValue() || !made.contains(key) || sharing.size() > 1));
        }
        if (bar.contains(FRIENDS) && !made.contains(FRIENDS)) put(changes, Settings.FRIENDS_TOP_TAB, false);

        boolean replacesHome = replacesHome() && bar.contains(SEARCH) && !bar.contains(HOME);
        put(changes, Settings.SEARCH_INSTEAD_OF_HOME, replacesHome);
        put(changes, Settings.SEARCH_BOTTOM_TAB, bar.contains(SEARCH) && !replacesHome);
        List<String> pages = new ArrayList<>(bar);
        pages.retainAll(PAGES);
        put(changes, Settings.BOTTOM_SHORTCUT_TAB, pages.isEmpty() ? ShortcutBottomTab.OFF : String.join(",", pages));
        for (Map.Entry<String, BooleanSetting> button : VideoBottomButtons.SETTINGS.entrySet()) {
            put(changes, button.getValue(), bar.contains(button.getKey()));
        }
        return changes;
    }

    private static void put(Map<Setting<?>, Object> changes, Setting<?> setting, Object value) {
        if (!setting.savedValue().equals(value)) changes.put(setting, value);
    }

    /** Set while a tab TikTok hasn't made is on the saved bar. A restart clears it with the process. */
    private static volatile boolean waitsForRestart;

    /** Notes that {@code bar} was saved, and whether it has a tab TikTok only makes at its next start. */
    public static void saved(List<String> bar) {
        List<String> kept = NavigationTabsFilter.keptBottomTabs();
        boolean needed = false;
        for (String key : bar) needed |= isTikToks(key) && !kept.isEmpty() && !kept.contains(key);
        waitsForRestart = needed;
    }

    /** The switch that asks TikTok for the tab, or null for one without. */
    @Nullable
    private static BooleanSetting switchOf(String key) {
        return SHOP.equals(key) ? Settings.SHOP_BOTTOM_TAB : COMMUNITY.equals(key) ? Settings.COMMUNITY_BOTTOM_TAB
                : DISCOVER.equals(key) ? Settings.DISCOVER_BOTTOM_TAB : null;
    }

    public static List<Setting<?>> settings() {
        List<Setting<?>> settings = new ArrayList<>(Arrays.asList(Settings.BOTTOM_BAR_ORDER, Settings.BOTTOM_BAR_REMOVED,
                Settings.BOTTOM_NAVIGATION, Settings.BOTTOM_NAVIGATION_TABS, Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS,
                Settings.DISCOVER_BOTTOM_TAB, Settings.COMMUNITY_BOTTOM_TAB, Settings.SHOP_BOTTOM_TAB,
                Settings.SEARCH_BOTTOM_TAB, Settings.SEARCH_INSTEAD_OF_HOME, Settings.BOTTOM_SHORTCUT_TAB));
        settings.addAll(VideoBottomButtons.SETTINGS.values());
        // Left out with their hooks on a build where the tab icons' names weren't found.
        if (SettingsStatus.bottomTabLabelsEnabled) {
            settings.addAll(BottomTabLabels.settingsFor(Collections.emptyMap()).keySet());
        }
        return settings;
    }

    /** The reader's own name for the button, or the one it comes with. */
    public static String buttonName(Context context, String key) {
        String own = SettingsStatus.bottomTabLabelsEnabled ? BottomTabLabels.savedNames().get(key) : null;
        return own == null || own.isEmpty() ? usualName(context, key) : own;
    }

    public static String usualName(Context context, String key) {
        if (SEARCH.equals(key)) return L10n.t(context, "Search");
        if (DISCOVER.equals(key)) return L10n.t(context, "Discover");
        if (COMMUNITY.equals(key)) return L10n.t(context, "Community");
        if (PAGES.contains(key)) return ShortcutBottomTab.buttonName(key);
        // The bar calls both this and the page Favorites. Side by side they need telling apart.
        if (VideoBottomButtons.SAVE.equals(key)) return L10n.t(context, "Favorite video");
        String button = VideoBottomButtons.buttonName(key);
        if (button != null) return button;
        List<TabOption> found = BottomNavigationTabOptions.optionsForKeys(Collections.singleton(key));
        return found.isEmpty() ? key : L10n.t(context, found.get(0).label);
    }

    /**
     * {@code key}'s icon in one of {@link BottomTabIcons}' sets: TikTok's picture of it, a copy of the
     * one on its bar, or a mark like it.
     */
    public static Drawable icon(Context context, String key, String style, boolean open, boolean dark, int color) {
        if (SEARCH.equals(key)) return new CommentSearch.SearchGlyphDrawable(context, color);
        if (isTikToks(key)) {
            Drawable found = BottomTabPictures.of(context, key, style, open, dark, color);
            if (found == null && BottomTabIcons.isDrawn(style)) found = BottomBarArranger.copyIcon(context, key, color);
            // TikTok's pick is the original set wherever it isn't trying out another.
            if (found == null && BottomTabIcons.TIKTOK.equals(style)) {
                found = BottomTabPictures.of(context, key, BottomTabIcons.ORIGINAL, open, dark, color);
            }
            if (found != null) return found;
        }
        return new ShortcutGlyph(context, kindOf(key), color);
    }

    private static ShortcutGlyph.Kind kindOf(String key) {
        if (PAGES.contains(key)) return ShortcutBottomTab.glyph(key);
        ShortcutGlyph.Kind button = VideoBottomButtons.kindOf(key);
        if (button != null) return button;
        if (DISCOVER.equals(key)) return ShortcutGlyph.Kind.COMPASS;
        if (COMMUNITY.equals(key)) return ShortcutGlyph.Kind.PLANET;
        switch (key) {
            case BottomNavigationTabOptions.HOME: return ShortcutGlyph.Kind.HOUSE;
            case BottomNavigationTabOptions.FRIENDS: return ShortcutGlyph.Kind.PEOPLE;
            case BottomNavigationTabOptions.PUBLISH: return ShortcutGlyph.Kind.PLUS;
            case BottomNavigationTabOptions.INBOX: return ShortcutGlyph.Kind.INBOX;
            case BottomNavigationTabOptions.PROFILE: return ShortcutGlyph.Kind.PERSON;
            case BottomNavigationTabOptions.MALL: return ShortcutGlyph.Kind.BAG;
            default: return ShortcutGlyph.Kind.FEED;
        }
    }

    static void resetForTests() {
        waitsForRestart = false;
    }
}
