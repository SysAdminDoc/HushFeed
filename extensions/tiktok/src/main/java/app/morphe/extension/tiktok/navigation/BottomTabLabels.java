/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.net.Uri;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.theme.OwnColor;

/**
 * The names under TikTok's bottom tab icons.
 *
 * <p>Each tab's icon view is built from icon data that carries the tab's tag, and its name view
 * is made later by the tab's own logic and set on the icon in one place. Each kind of tab then
 * writes its name its own way, some through the icon's setters and some straight into the view,
 * so the switches are held in a check that runs before each frame: a name hidden or renamed here
 * stays that way whatever TikTok writes next, and turning the switch off puts back what TikTok
 * last showed.
 */
public final class BottomTabLabels {
    static final String FAMILY = "bottom tab names";

    /** Each icon view's tab tag, kept only as long as TikTok keeps the view. */
    private static final Map<View, String> TAGS = new WeakHashMap<>();
    /** The name views already held, so a second report adds no second check. */
    private static final Map<TextView, WeakReference<View>> HELD = new WeakHashMap<>();

    /** The tabs whose names had a setting each before the bottom bar editor. */
    private static final Map<String, StringSetting> OWN_SETTING = new LinkedHashMap<>();

    static {
        OWN_SETTING.put(BottomNavigationTabOptions.HOME, Settings.BOTTOM_TAB_NAME_HOME);
        OWN_SETTING.put(BottomNavigationTabOptions.FRIENDS, Settings.BOTTOM_TAB_NAME_FRIENDS);
        OWN_SETTING.put(BottomNavigationTabOptions.INBOX, Settings.BOTTOM_TAB_NAME_INBOX);
        OWN_SETTING.put(BottomNavigationTabOptions.PROFILE, Settings.BOTTOM_TAB_NAME_PROFILE);
        OWN_SETTING.put(BottomNavigationTabOptions.MALL, Settings.BOTTOM_TAB_NAME_SHOP);
    }

    private BottomTabLabels() { }

    /** A bottom tab's icon view was built for the tab with this tag. */
    public static void tabCreated(@Nullable View icon, @Nullable String tag) {
        HookStatus.bound(FAMILY, "tab icon");
        if (icon == null || tag == null) return;
        synchronized (TAGS) {
            TAGS.put(icon, tag);
        }
    }

    /** The key of the tab this icon view is for, or null when TikTok never named it. */
    @Nullable
    static String keyOf(View icon) {
        synchronized (TAGS) {
            return BottomNavigationTabOptions.normalizeRuntimeTag(TAGS.get(icon));
        }
    }

    /** A bottom tab's name view was set on its icon view. */
    public static void labelCreated(@Nullable View icon, @Nullable TextView label) {
        HookStatus.bound(FAMILY, "tab name");
        if (label == null) return;
        synchronized (HELD) {
            if (HELD.put(label, new WeakReference<>(icon)) != null) return;
        }
        String tag;
        synchronized (TAGS) {
            tag = icon == null ? null : TAGS.get(icon);
        }
        Keeper keeper = new Keeper(label, icon, BottomNavigationTabOptions.normalizeRuntimeTag(tag));
        label.addOnAttachStateChangeListener(keeper);
        if (label.isAttachedToWindow()) keeper.onViewAttachedToWindow(label);
        if (keeper.apply()) BottomBarHeight.refitTab(label);
    }

    /**
     * Whether the bottom tab with this key is the selected one in a bar on screen. TikTok selects a
     * tab's icon view when it switches to that tab; an icon view left over from an earlier start
     * is no longer attached.
     */
    public static boolean tabSelected(@Nullable String key) {
        if (key == null) return false;
        synchronized (TAGS) {
            for (Map.Entry<View, String> entry : TAGS.entrySet()) {
                View icon = entry.getKey();
                if (icon != null && icon.isSelected() && icon.isAttachedToWindow()
                        && key.equals(BottomNavigationTabOptions.normalizeRuntimeTag(entry.getValue()))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The first button in Inbox is Add people. Its title can speak an account handle.
     * Use the selected tab's own visible name instead, once the start cover has come off.
     */
    static void focusStartTab(View window, String key) {
        AccessibilityManager manager = window.getContext().getSystemService(AccessibilityManager.class);
        if (manager == null || !manager.isTouchExplorationEnabled()) return;
        TextView selected = null;
        synchronized (HELD) {
            for (Map.Entry<TextView, WeakReference<View>> entry : HELD.entrySet()) {
                TextView label = entry.getKey();
                View icon = entry.getValue().get();
                if (label == null || icon == null || !icon.isSelected() || !icon.isAttachedToWindow()
                        || icon.getRootView() != window || label.getRootView() != window
                        || !visible(icon) || !visible(label) || !label.isImportantForAccessibility()
                        || TextUtils.isEmpty(label.getText()) || !label.getGlobalVisibleRect(new android.graphics.Rect())) continue;
                synchronized (TAGS) {
                    if (!key.equals(BottomNavigationTabOptions.normalizeRuntimeTag(TAGS.get(icon)))) continue;
                }
                selected = label;
                break;
            }
        }
        if (selected != null && !selected.isAccessibilityFocused()) {
            selected.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }
    }

    private static boolean visible(View view) {
        if (!view.isShown()) return false;
        for (View current = view; ; ) {
            if (current.getAlpha() <= 0f) return false;
            android.graphics.Rect clip = current.getClipBounds();
            if (clip != null && (clip.isEmpty()
                    || !clip.intersects(0, 0, current.getWidth(), current.getHeight()))) return false;
            ViewParent parent = current.getParent();
            if (!(parent instanceof View)) return true;
            current = (View) parent;
        }
    }

    /** The name a tab should show, or an empty string to keep TikTok's. */
    static String nameFor(@Nullable String key) {
        // Home turned into a search button reads Search, over a name of the reader's own (#338).
        if (BottomNavigationTabOptions.HOME.equals(key) && SearchInsteadOfHome.isOn()) {
            return nameOr(BottomBarLayout.SEARCH, L10n.t("Search"));
        }
        if (key == null) return "";
        StringSetting setting = settingFor(key);
        String name = setting != null ? setting.get() : names(Settings.BOTTOM_BAR_NAMES.get()).get(key);
        return name == null ? "" : name.trim();
    }

    /** The reader's own name for one of Hushfeed's buttons, or {@code usual}. */
    static String nameOr(String key, String usual) {
        String name = SettingsStatus.bottomTabLabelsEnabled ? nameFor(key) : "";
        return name.isEmpty() ? usual : name;
    }

    /** The names in {@link Settings#BOTTOM_BAR_NAMES}, by button. */
    private static Map<String, String> names(@Nullable String saved) {
        Map<String, String> names = new LinkedHashMap<>();
        if (saved == null || saved.isEmpty()) return names;
        for (String pair : saved.split(",")) {
            int at = pair.indexOf('=');
            if (at > 0) names.put(pair.substring(0, at), Uri.decode(pair.substring(at + 1)));
        }
        return names;
    }

    /** Every name of the reader's own, by button, as it's saved. */
    public static Map<String, String> savedNames() {
        Map<String, String> names = names(Settings.BOTTOM_BAR_NAMES.savedValue());
        for (Map.Entry<String, StringSetting> tab : OWN_SETTING.entrySet()) {
            String name = tab.getValue().savedValue().trim();
            if (!name.isEmpty()) names.put(tab.getKey(), name);
        }
        return names;
    }

    static Map<StringSetting, String> settingsFor(Map<String, String> names) {
        Map<StringSetting, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, StringSetting> tab : OWN_SETTING.entrySet()) {
            String name = names.get(tab.getKey());
            values.put(tab.getValue(), name == null ? "" : name);
        }
        StringBuilder rest = new StringBuilder();
        for (Map.Entry<String, String> name : new TreeMap<>(names).entrySet()) {
            if (OWN_SETTING.containsKey(name.getKey()) || name.getValue().isEmpty()) continue;
            if (rest.length() > 0) rest.append(',');
            rest.append(name.getKey()).append('=').append(Uri.encode(name.getValue()));
        }
        values.put(Settings.BOTTOM_BAR_NAMES, rest.toString());
        return values;
    }

    @Nullable
    static StringSetting settingFor(@Nullable String key) {
        return key == null ? null : OWN_SETTING.get(key);
    }

    /** Holds one name view to the switches, checked before each frame while it is on screen. */
    static final class Keeper implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        private final TextView label;
        @Nullable
        private final String key;
        /** Whether the view is hidden because of the switch, so turning it off shows it again. */
        private boolean hidden;
        /** The name of the user's own that is showing, and what TikTok showed before it. */
        @Nullable
        private String renamed;
        @Nullable
        private CharSequence own;
        private final WeakReference<View> icon;
        /** What the name and the icon are drawn in, or 0 for TikTok's own (#732). */
        private int ink;
        private Paint inked;

        Keeper(TextView label, @Nullable View icon, @Nullable String key) {
            this.label = label;
            this.icon = new WeakReference<>(icon);
            this.key = key;
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            view.getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            view.getViewTreeObserver().removeOnPreDrawListener(this);
        }

        /**
         * Always lets the frame draw: a change made here shows on the next one, and a tab that
         * rewrote its name on every frame could never stall the screen.
         */
        @Override
        public boolean onPreDraw() {
            dye();
            if (apply()) BottomBarHeight.refitTab(label);
            return true;
        }

        /**
         * The reader's color over the tab's name and icon (#732), drawn through a layer. TikTok
         * goes on setting its own colors and pictures under it as tabs open and themes change, so
         * the open tab keeps its filled icon and there's nothing to put back but the layer. The
         * create button's picture is a solid shape in two colors, so it keeps its look.
         * The count on Inbox sits in the same cell, so the layer goes on the picture alone.
         */
        void dye() {
            int wanted = BottomNavigationTabOptions.PUBLISH.equals(key) ? 0 : OwnColor.of(Settings.COLOR_BOTTOM_BAR);
            View picture = picture(icon.get());
            if (wanted == 0) {
                if (ink == 0) return;
                ink = 0;
                label.setLayerType(View.LAYER_TYPE_NONE, null);
                if (picture != null) picture.setLayerType(View.LAYER_TYPE_NONE, null);
                return;
            }
            if (ink != wanted) {
                ink = wanted;
                inked = new Paint();
                inked.setColorFilter(new PorterDuffColorFilter(wanted, PorterDuff.Mode.SRC_IN));
            }
            // The same paint again redraws nothing, and an animation can hand the layer back bare.
            label.setLayerType(View.LAYER_TYPE_HARDWARE, inked);
            if (picture != null) picture.setLayerType(View.LAYER_TYPE_HARDWARE, inked);
        }

        /** The icon's picture: TikTok puts it first in the tab's cell, with its count and dot after it. */
        @Nullable
        private static View picture(@Nullable View cell) {
            if (!(cell instanceof ViewGroup)) return cell;
            ViewGroup parts = (ViewGroup) cell;
            for (int i = 0; i < parts.getChildCount(); i++) {
                if (parts.getChildAt(i) instanceof ImageView) return parts.getChildAt(i);
            }
            return null;
        }

        /** Brings the view in line with the switches, and says whether anything changed. */
        boolean apply() {
            boolean changed = false;
            if (Settings.HIDE_BOTTOM_TAB_LABELS.get()) {
                if (label.getVisibility() != View.GONE) {
                    label.setVisibility(View.GONE);
                    hidden = true;
                    changed = true;
                }
            } else if (hidden) {
                hidden = false;
                if (label.getVisibility() == View.GONE) {
                    label.setVisibility(View.VISIBLE);
                    changed = true;
                }
            }

            String name = nameFor(key);
            CharSequence shown = label.getText();
            if (!name.isEmpty()) {
                if (!TextUtils.equals(shown, name)) {
                    if (renamed == null || !TextUtils.equals(shown, renamed)) own = shown;
                    renamed = name;
                    label.setText(name);
                    changed = true;
                }
            } else if (renamed != null) {
                if (TextUtils.equals(shown, renamed)) {
                    label.setText(own);
                    changed = true;
                }
                renamed = null;
                own = null;
            }
            return changed;
        }
    }
}
