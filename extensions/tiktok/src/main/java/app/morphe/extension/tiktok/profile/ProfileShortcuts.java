/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import androidx.annotation.Nullable;

import com.ss.android.ugc.profile.platform.base.data.ProfileComponents;
import com.ss.android.ugc.profile.platform.base.data.ProfileUser;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hides the shortcuts you pick from the row under a profile's bio (#49): TikTok Studio, Your
 * orders, Shop, LIVE events and the rest.
 *
 * <p>The profile header is laid out by TikTok's server. The row is a component named
 * {@code advanced_feature}, and each shortcut is a child component named
 * {@code advanced_feature_<kind>} whose data carries a feature id and the title on screen.
 * Generic ones are {@code advanced_feature_base_item} and are told apart by id and title.
 * TikTok turns the response into its profile model before the header is built, and that is
 * where the chosen children are taken out of the row.
 */
public final class ProfileShortcuts {
    static final String ROW = "advanced_feature";
    static final String PREFIX = "advanced_feature_";
    static final String GENERIC_KIND = "base_item";
    private static final int MAX_DEPTH = 8;

    private static volatile Class<?> bizDataOwner;
    private static volatile Field bizDataField;

    private ProfileShortcuts() {
    }

    /** One shortcut in the row, as TikTok sent it. */
    static final class Shortcut {
        final String kind;
        @Nullable final Integer featureId;
        final String title;

        Shortcut(String kind, @Nullable Integer featureId, String title) {
            this.kind = kind;
            this.featureId = featureId;
            this.title = title;
        }

        /** What the checklist saves: the kind, or for a generic shortcut its feature id. */
        String key() {
            if (!kind.isEmpty() && !kind.equals(GENERIC_KIND)) return kind;
            if (featureId != null) return "feature " + featureId;
            return canonical(title);
        }

        /** What the checklist shows: the title on screen, or the key when there is none. */
        String label() {
            return title.isEmpty() ? key() : title;
        }

        boolean matches(Set<String> hidden) {
            if (hidden.isEmpty()) return false;
            return hidden.contains(canonical(key()))
                    || (!title.isEmpty() && hidden.contains(canonical(title)));
        }

        @Override
        public String toString() {
            return kind + " #" + featureId + " \"" + title + "\"";
        }
    }

    public static void onProfileData(ProfileUser user) {
        onProfileData(user, null);
    }

    private static final String HIGHLIGHTS = "story_highlight";

    /** #750. Never write to the profile response. TikTok owns the picker, collections and limits. */
    public static List<ProfileComponents> highlights(Object container, List<ProfileComponents> rows) {
        if (rows == null || rows.isEmpty() || !Settings.STORY_HIGHLIGHTS.get()) return rows;
        try {
            int insert = rows.size();
            boolean header = false;
            for (int i = 0; i < rows.size(); i++) {
                ProfileComponents item = rows.get(i);
                if (item == null || hasHighlights(item, 0)) return rows;
                if (ROW.equals(item.componentName) || "bio".equals(item.componentName)) header = true;
                if ("recommend".equals(item.componentName)) insert = Math.min(i, insert);
            }
            if (!header || !Boolean.TRUE.equals(Reflect.readField(container, "LLJL"))) return rows;
            String viewer = SignedInUser.id();
            if (viewer == null || !viewer.matches("[1-9][0-9]{0,19}")) return rows;
            Object registry = Reflect.readField(container, "LLJJJIL");
            if (!(registry instanceof Map) || ((Map<?, ?>) registry).get(HIGHLIGHTS) == null) {
                HookStatus.bound("Story Highlights", "not offered");
                return rows;
            }
            // The self flag can outlive an account switch. Read the owner from the bound profile.
            Object root = Reflect.invoke(Reflect.readField(container, "LLLFF"), "getValue");
            Object bound = Reflect.readField(root, "LLJLLIL");
            if (!(bound instanceof ProfileUser)) return rows;
            ProfileComponents headerTree = ((ProfileUser) bound).headerComponents;
            if (headerTree == null || headerTree.components != rows) return rows;
            Object info = Reflect.property(Reflect.invoke(root, "ri1"), "getUserProfileInfo", "userProfileInfo");
            if (!viewer.equals(Reflect.string(info, "getUid", "uid")) || !viewer.equals(SignedInUser.id())) return rows;
            ProfileComponents collection = new ProfileComponents();
            collection.componentName = "story_highlight_collection_list";
            collection.componentId = "story_highlight_collection_base_item";
            ProfileComponents row = new ProfileComponents();
            row.componentName = HIGHLIGHTS;
            row.componentId = HIGHLIGHTS;
            row.components = new ArrayList<>(java.util.Collections.singletonList(collection));
            List<ProfileComponents> copy = new ArrayList<>(rows);
            if (bound != Reflect.readField(root, "LLJLLIL") || !viewer.equals(SignedInUser.id())) return rows;
            copy.add(insert, row);
            HookStatus.bound("Story Highlights", "row added");
            return copy;
        } catch (RuntimeException | LinkageError unavailable) {
            Logger.printDebug(() -> "Story Highlights: header unavailable");
            return rows;
        }
    }

    private static boolean hasHighlights(ProfileComponents item, int depth) {
        if (depth > MAX_DEPTH || highlightPart(item.componentId) || highlightPart(item.componentName)) return true;
        if (item.components != null) {
            for (Object child : item.components) {
                if (child instanceof ProfileComponents && hasHighlights((ProfileComponents) child, depth + 1)) return true;
            }
        }
        return false;
    }

    private static boolean highlightPart(String key) {
        return key != null && (HIGHLIGHTS.equals(key) || key.startsWith(HIGHLIGHTS + "_"));
    }

    /** From TikTok's conversion of a profile response, before the header is built. */
    public static void onProfileData(ProfileUser user, @Nullable Class<?> reader) {
        try {
            if (user == null || user.headerComponents == null) return;
            List<ProfileComponents> rows = new ArrayList<>();
            collect(user.headerComponents, rows, 0);
            Set<String> hidden = hiddenKeys();
            for (ProfileComponents row : rows) {
                filterRow(row, row.components, hidden, user, rows.size() == 1 ? reader : null);
            }
        } catch (Throwable error) {
            Logger.printException(() -> "Profile shortcuts: could not read the profile header", error);
        }
    }

    private static void collect(ProfileComponents node, List<ProfileComponents> rows, int depth) {
        if (node == null || depth > MAX_DEPTH) return;
        List<?> children = node.components;
        if (children == null) return;
        if (ROW.equals(node.componentName)) {
            rows.add(node);
            return;
        }
        for (Object child : children) {
            if (child instanceof ProfileComponents) {
                collect((ProfileComponents) child, rows, depth + 1);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void filterRow(ProfileComponents row, List<?> children, Set<String> hidden,
                                  ProfileUser user, @Nullable Class<?> reader) {
        List<Shortcut> seen = new ArrayList<>();
        List<ProfileComponents> nativeItems = new ArrayList<>();
        List<Object> kept = new ArrayList<>(children.size());
        for (Object child : children) {
            if (!(child instanceof ProfileComponents)) {
                kept.add(child);
                continue;
            }
            ProfileComponents item = (ProfileComponents) child;
            if (ProfileHistoryShortcuts.restored(item)) continue;
            nativeItems.add(item);
            Shortcut shortcut = read(item);
            seen.add(shortcut);
            boolean hide = shortcut.matches(hidden);
            Logger.printDebug(() -> "Profile shortcuts: " + shortcut + (hide ? " hidden" : " kept"));
            if (!hide) kept.add(child);
        }
        ProfileShortcutCatalog.observe(seen);
        int retained = kept.size();
        ProfileHistoryShortcuts.keep(user, reader, nativeItems, hidden, kept);
        if (retained == children.size() && retained == kept.size()) return;
        try {
            // In place first, so anything already holding the row's list sees the change.
            children.clear();
            ((List) children).addAll(kept);
        } catch (UnsupportedOperationException fixed) {
            row.components = kept;
        }
    }

    static Shortcut read(ProfileComponents component) {
        String name = component.componentName == null ? "" : component.componentName;
        String kind = name.startsWith(PREFIX) ? name.substring(PREFIX.length()) : name;
        Integer featureId = null;
        String title = "";
        String json = bizDataJson(component);
        if (json != null) {
            try {
                JSONObject data = new JSONObject(json);
                if (data.has("feature_id")) featureId = data.optInt("feature_id");
                JSONObject describe = data.optJSONObject("describe");
                if (describe != null) {
                    title = describe.optString("text", "").trim();
                    if (title.isEmpty()) title = describe.optString("starling_key", "").trim();
                }
            } catch (Exception malformed) {
                // A shortcut with unreadable data is still named by its kind.
            }
        }
        return new Shortcut(kind, featureId, title);
    }

    /** TikTok's bizData is a shrunk gson JsonObject; its toString is the JSON text. */
    @Nullable
    static String bizDataJson(ProfileComponents component) {
        try {
            Class<?> owner = component.getClass();
            Field field = bizDataField;
            if (field == null || bizDataOwner != owner) {
                field = owner.getField("bizData");
                bizDataField = field;
                bizDataOwner = owner;
            }
            Object value = field.get(component);
            return value == null ? null : String.valueOf(value);
        } catch (ReflectiveOperationException | RuntimeException missing) {
            return null;
        }
    }

    /** Typed names and checklist picks hide alike. */
    static Set<String> hiddenKeys() {
        Set<String> keys = new HashSet<>();
        addTokens(keys, Settings.HIDDEN_PROFILE_SHORTCUTS.get());
        addTokens(keys, Settings.PROFILE_SHORTCUT_PICKS.get());
        return keys;
    }

    /** What the reader has saved to hide, paused or not, so the catalog never drops one of them. */
    static Set<String> savedHiddenKeys() {
        Set<String> keys = new HashSet<>();
        addTokens(keys, Settings.HIDDEN_PROFILE_SHORTCUTS.savedValue());
        addTokens(keys, Settings.PROFILE_SHORTCUT_PICKS.savedValue());
        return keys;
    }

    private static void addTokens(Set<String> keys, String stored) {
        if (stored == null) return;
        for (String token : stored.split("[,\\n]")) {
            String key = canonical(token);
            if (!key.isEmpty()) keys.add(key);
        }
    }

    public static String canonical(String value) {
        if (value == null) return "";
        return value.trim().toLowerCase(Locale.ROOT).replace('_', ' ').replaceAll("\\s+", " ");
    }
}
