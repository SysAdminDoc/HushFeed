/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.comment.CommentSearch;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** What's on the bottom bar right now, for a picture of it in the settings. */
public final class BottomBarTabs {
    private static WeakReference<LinearLayout> bar = new WeakReference<>(null);

    private BottomBarTabs() {
    }

    public static final class Tab {
        public final String name;
        /** Whether a tap leaves it picked. Create and Hushfeed's own buttons only open something. */
        public final boolean staysPicked;
        /** The tab's key, or null on one of Hushfeed's buttons. */
        @Nullable
        private final String key;
        private final WeakReference<View> view;
        /** Which button of {@link BottomBarLayout} it is, on a bar that isn't saved yet. */
        @Nullable
        private final String drafted;

        private Tab(@Nullable String key, String name, @Nullable View view) {
            this(key, name, view, null);
        }

        private Tab(@Nullable String key, String name, @Nullable View view, @Nullable String drafted) {
            this.key = key;
            this.name = name;
            this.view = new WeakReference<>(view);
            this.drafted = drafted;
            staysPicked = key != null && !BottomNavigationTabOptions.PUBLISH.equals(key);
        }

        public boolean isHome() {
            return BottomNavigationTabOptions.HOME.equals(key);
        }

        public boolean showsName() {
            return !BottomNavigationTabOptions.PUBLISH.equals(key);
        }

        /** Its icon in one of {@link BottomTabIcons}' sets, for a dark or a light bar. */
        public Drawable icon(Context context, String style, boolean open, boolean dark, int color) {
            if (drafted != null) return BottomBarLayout.icon(context, drafted, style, open, dark, color);
            View shown = view.get();
            if (shown instanceof SearchBottomTab.Cell) {
                ShortcutGlyph mark = ((SearchBottomTab.Cell) shown).shortcut;
                if (mark != null) return new ShortcutGlyph(context, mark.kind(), color);
            }
            if (key == null || isHome() && SearchInsteadOfHome.isOn()) {
                return new CommentSearch.SearchGlyphDrawable(context, color);
            }
            return BottomBarTabs.icon(context, key, shown, style, open, dark, color);
        }
    }

    /** The buttons {@code keys} names in {@link BottomBarLayout}, under the reader's {@code names} for them. */
    public static List<Tab> of(Context context, List<String> keys, Map<String, String> names) {
        List<Tab> tabs = new ArrayList<>();
        for (String key : keys) {
            String own = names.get(key);
            tabs.add(new Tab(BottomBarLayout.isTikToks(key) ? key : null,
                    own == null || own.isEmpty() ? BottomBarLayout.usualName(context, key) : own, null, key));
        }
        return tabs;
    }

    /** Called with the Home tab on each layout pass of the main activity in front. */
    static void follow(@Nullable View home) {
        LinearLayout now = SearchBottomTab.bar(home);
        if (now != null && now != bar.get()) bar = new WeakReference<>(now);
    }

    /** The bar's buttons from its start, or the ones TikTok comes with before a bar was seen. */
    public static List<Tab> now(Context context) {
        try {
            List<Tab> seen = seen(context);
            if (!seen.isEmpty()) return seen;
        } catch (Throwable error) {
            Logger.printException(() -> "Could not read the bottom bar's tabs", error);
        }
        return usual(context);
    }

    private static List<Tab> seen(Context context) {
        LinearLayout now = bar.get();
        if (now == null) return Collections.emptyList();
        // By place: a bar can be laid out in another order than its children's.
        TreeMap<Integer, Tab> tabs = new TreeMap<>();
        for (int i = 0; i < now.getChildCount(); i++) {
            View view = now.getChildAt(i);
            if (view.getVisibility() == View.GONE || view.getWidth() == 0) continue;
            tabs.put(view.getLeft(), tab(context, view));
        }
        List<Tab> found = new ArrayList<>(tabs.values());
        if (now.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) Collections.reverse(found);
        return found;
    }

    private static Tab tab(Context context, View view) {
        if (view instanceof SearchBottomTab.Cell) {
            return new Tab(null, ((SearchBottomTab.Cell) view).name.getText().toString(), view);
        }
        String key = BottomTabLabels.keyOf(view);
        // Create isn't built like the other tabs, so TikTok never names it.
        if (key == null) key = BottomNavigationTabOptions.PUBLISH;
        String name = name(context, key);
        // A tab without a name here still has the one TikTok wrote under it.
        if (name.isEmpty()) {
            Object title = Reflect.invoke(view, "getTabTitleView");
            if (title instanceof TextView) name = ((TextView) title).getText().toString();
        }
        return new Tab(key, name, view);
    }

    private static List<Tab> usual(Context context) {
        String second = Settings.SHOP_BOTTOM_TAB.get() ? BottomNavigationTabOptions.MALL
                : Settings.COMMUNITY_BOTTOM_TAB.get() ? DiscoverTab.COMMUNITY_FILTER_KEY
                : Settings.DISCOVER_BOTTOM_TAB.get() || Settings.FRIENDS_TOP_TAB.get() ? DiscoverTab.FILTER_KEY
                : BottomNavigationTabOptions.FRIENDS;
        Set<String> kept = Settings.BOTTOM_NAVIGATION.get()
                ? BottomNavigationTabOptions.parseEnabledKeys(Settings.BOTTOM_NAVIGATION_TABS.get()) : null;
        List<Tab> tabs = new ArrayList<>();
        for (String key : new String[]{BottomNavigationTabOptions.HOME, second, BottomNavigationTabOptions.PUBLISH,
                BottomNavigationTabOptions.INBOX, BottomNavigationTabOptions.PROFILE}) {
            if (kept == null || kept.contains(key)) tabs.add(new Tab(key, name(context, key), null));
        }
        return tabs;
    }

    /** The reader's own name for a tab, or the one it comes with. Empty for a tab no option knows. */
    private static String name(Context context, String key) {
        String own = SettingsStatus.bottomTabLabelsEnabled ? BottomTabLabels.nameFor(key) : "";
        if (!own.isEmpty()) return own;
        if (DiscoverTab.FILTER_KEY.equals(key)) return L10n.t(context, "Discover");
        if (DiscoverTab.COMMUNITY_FILTER_KEY.equals(key)) return L10n.t(context, "Community");
        TabOption option = BottomNavigationTabOptions.findOption(key);
        return option == null ? "" : L10n.t(context, option.label);
    }

    /** Home's icon in {@code style}, for picking a set by. */
    public static Drawable homeIcon(Context context, String style, boolean dark, int color) {
        View home = null;
        LinearLayout now = bar.get();
        for (int i = 0; now != null && i < now.getChildCount(); i++) {
            View view = now.getChildAt(i);
            if (BottomNavigationTabOptions.HOME.equals(BottomTabLabels.keyOf(view))) home = view;
        }
        if (SearchInsteadOfHome.isOn()) home = null;
        return icon(context, BottomNavigationTabOptions.HOME, home, style, false, dark, color);
    }

    private static Drawable icon(Context context, String key, @Nullable View shown, String style, boolean open,
            boolean dark, int color) {
        Drawable found = BottomTabPictures.of(context, key, style, open, dark, color);
        if (found == null && shown != null && BottomTabIcons.isDrawn(style)) found = copy(context, key, shown, color);
        // TikTok's pick is the original set wherever it isn't trying out another.
        if (found == null && BottomTabIcons.TIKTOK.equals(style)) {
            found = BottomTabPictures.of(context, key, BottomTabIcons.ORIGINAL, open, dark, color);
        }
        return found != null ? found : new ShortcutGlyph(context, kindOf(key), color);
    }

    private static ShortcutGlyph.Kind kindOf(String key) {
        switch (key) {
            case BottomNavigationTabOptions.PUBLISH: return ShortcutGlyph.Kind.PLUS;
            case BottomNavigationTabOptions.FRIENDS: return ShortcutGlyph.Kind.PEOPLE;
            case BottomNavigationTabOptions.INBOX: return ShortcutGlyph.Kind.BELL;
            case BottomNavigationTabOptions.PROFILE: return ShortcutGlyph.Kind.PERSON;
            default: return ShortcutGlyph.Kind.FEED;
        }
    }

    /** The icon {@code tab} shows in one color, or null when there's none to copy. */
    @Nullable
    private static Drawable copy(Context context, String key, View tab, int color) {
        // Create's icon is a filled shape, a plain block in one color.
        if (BottomNavigationTabOptions.PUBLISH.equals(key)) return null;
        try {
            Object icon = Reflect.invoke(tab, "getTabIcon");
            if (!(icon instanceof View)) return null;
            View view = (View) icon;
            if (view.getWidth() <= 0 || view.getHeight() <= 0) return null;
            Bitmap image = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(image));
            return looksLikeAnIcon(image) ? BottomTabPictures.trimmed(context, image, color) : null;
        } catch (Throwable error) {
            Logger.printException(() -> "Could not copy a bottom tab's icon", error);
            return null;
        }
    }

    /** Neither empty nor a filled box, going by every fourth pixel. */
    private static boolean looksLikeAnIcon(Bitmap image) {
        int drawn = 0;
        int looked = 0;
        for (int y = 0; y < image.getHeight(); y += 4) {
            for (int x = 0; x < image.getWidth(); x += 4) {
                looked++;
                if (Color.alpha(image.getPixel(x, y)) > 127) drawn++;
            }
        }
        return drawn > looked / 50 && drawn < looked * 4 / 5;
    }

    static void resetForTests() {
        bar = new WeakReference<>(null);
    }
}
