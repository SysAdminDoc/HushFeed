/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import static app.morphe.extension.tiktok.navigation.ProfileTabWatchHistory.WATCH_HISTORY_URI;

import android.content.Context;
import android.content.SharedPreferences;

import com.ss.android.ugc.profile.platform.base.data.Action;
import com.ss.android.ugc.profile.platform.base.data.ProfileComponents;
import com.ss.android.ugc.profile.platform.base.data.ProfileUser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * A history shortcut stays a native advanced feature (#49). The global checklist has only
 * labels, so it is never a source of components. Remember at most two per account separately
 * from settings backups, with just their local presentation and one observed history action.
 */
public final class ProfileHistoryShortcuts {
    public static final String PREFS_NAME = "hushfeed_history_shortcuts";
    private static final String BASE = "advanced_feature_base_item";
    private static final String WATCH = "watch_history";
    private static final String SEARCH = "search_history";

    private ProfileHistoryShortcuts() {}

    /** A converted row can be handed back to us, even under a different account. */
    private static final class Origin extends WeakReference<ProfileComponents> {
        final String key;
        final String restoredRecord;
        Origin(ProfileComponents item, String key, String restoredRecord) {
            super(item);
            this.key = key;
            this.restoredRecord = restoredRecord;
        }
    }
    private static final List<Origin> origins = new ArrayList<>();

    private static Origin origin(Object item) {
        Origin match = null;
        for (int i = origins.size() - 1; i >= 0; i--) {
            Origin entry = origins.get(i);
            if (entry.get() == null) origins.remove(i);
            else if (entry.get() == item) match = entry;
        }
        return match;
    }

    static synchronized boolean restored(ProfileComponents item) {
        Origin entry = origin(item);
        if (entry == null || entry.restoredRecord == null) return false;
        // Do not undo a withdrawal made in place on a restored component.
        Context context = Utils.getContext();
        if (context != null) {
            String kind = entry.key.substring(entry.key.indexOf('.') + 1);
            if (!entry.restoredRecord.equals(record(item, kind))) {
                SharedPreferences store = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                if (entry.restoredRecord.equals(store.getAll().get(entry.key))) store.edit().remove(entry.key).apply();
            }
        }
        return true;
    }

    static synchronized void keep(ProfileUser user, Class<?> reader, List<?> children,
                                  Set<String> hidden, List<Object> kept) {
        boolean watch = Settings.KEEP_PROFILE_WATCH_HISTORY.get();
        boolean search = Settings.KEEP_PROFILE_SEARCH_HISTORY.get();
        if (children.isEmpty() && (!watch && !search || reader == null)) return;
        try {
            String owner = SignedInUser.id();
            Context context = Utils.getContext();
            if (owner == null || !owner.matches("[1-9][0-9]{0,19}") || context == null) return;
            Object common = Reflect.property(user, "getCommon", "common");
            Object info = Reflect.property(common, "getUserProfileInfo", "userProfileInfo");
            if (!owner.equals(Reflect.string(info, "getUid", "uid"))) return;
            SharedPreferences store = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            List<Object> pending = new ArrayList<>(2);
            reconcile(store, owner, WATCH, watch ? reader : null, children, hidden, pending);
            reconcile(store, owner, SEARCH, search ? reader : null, children, hidden, pending);
            if (pending.isEmpty() || !owner.equals(SignedInUser.id())
                    || !owner.equals(Reflect.string(info, "getUid", "uid"))) return;
            kept.addAll(pending);
        } catch (RuntimeException unavailable) {
            Logger.printDebug(() -> "Profile shortcuts: unable to read this account's shortcuts");
        }
    }

    private static void reconcile(SharedPreferences store, String owner, String kind, Class<?> reader,
                                  List<?> children, Set<String> hidden, List<Object> kept) {
        String key = owner + "." + kind;
        String saved = store.getString(key, null);
        try {
            JSONObject known = saved == null ? null : new JSONObject(saved);
            boolean superseded = false;
            for (Object item : children) {
                if (!(item instanceof ProfileComponents)) continue;
                ProfileComponents child = (ProfileComponents) item;
                String name = child.componentName;
                // A native model can survive a switch of accounts or settings. Track its
                // provenance in memory even when this account has not opted in to saving it.
                if (BASE.equals(child.componentId) && allowedName(name, kind) && allowedPage(route(child), kind)) {
                    Origin source = origin(child);
                    if (source == null) {
                        source = new Origin(child, key, null);
                        origins.add(source);
                    }
                    if (source.key.equals(key) && reader != null) {
                        String next = record(child, kind);
                        if (next != null && owner.equals(SignedInUser.id())) {
                            if (!next.equals(saved)) store.edit().putString(key, next).apply();
                            return;
                        }
                    }
                }
                // Never put back an action TikTok changed or removed from the same feature.
                if (known != null && (!BASE.equals(name) && allowedName(name, kind)
                        || Integer.valueOf(known.getJSONObject("biz_data").getInt("feature_id"))
                                .equals(ProfileShortcuts.read(child).featureId)
                        || sameLabel(child, known.getJSONObject("biz_data").getJSONObject("describe"))
                        || containsPage(child, kind))) superseded = true;
            }
            if (known == null) return;
            String name = known.getString("name");
            String url = known.getString("url");
            JSONObject data = display(known.getJSONObject("biz_data"));
            if (superseded || data == null || !allowedName(name, kind) || !allowedPage(url, kind)) {
                store.edit().remove(key).apply();
                return;
            }
            if (reader == null) return;
            Method decode = LocalOtherProfiles.jsonReader(reader);
            if (decode == null) return;
            JSONObject action = new JSONObject().put("type", "router").put("router", new JSONObject().put("url", url));
            JSONObject model = new JSONObject().put("component_id", BASE).put("name", name)
                    .put("biz_data", data).put("actions", new JSONArray().put(action));
            Object made = decode.invoke(null, model.toString(), ProfileComponents.class);
            if (!(made instanceof ProfileComponents)) return;
            ProfileComponents copy = (ProfileComponents) made;
            ProfileShortcuts.Shortcut shortcut = ProfileShortcuts.read(copy);
            if (name.equals(copy.componentName) && BASE.equals(copy.componentId) && url.equals(route(copy))
                    && Integer.valueOf(data.getInt("feature_id")).equals(shortcut.featureId)
                    && !shortcut.title.isEmpty() && !shortcut.matches(hidden) && saved.equals(record(copy, kind))) {
                origins.add(new Origin(copy, key, saved));
                kept.add(copy);
            }
        } catch (JSONException invalid) {
            store.edit().remove(key).apply();
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            Logger.printDebug(() -> "Profile shortcuts: native shortcut reader unavailable");
        }
    }

    private static String record(ProfileComponents child, String kind) {
        String url = route(child);
        if (!BASE.equals(child.componentId) || !allowedName(child.componentName, kind)
                || !allowedPage(url, kind)) return null;
        try {
            String raw = ProfileShortcuts.bizDataJson(child);
            if (raw == null || raw.length() >= 16384) return null;
            JSONObject data = display(new JSONObject(raw));
            return data == null ? null : new JSONObject().put("name", child.componentName).put("url", url)
                    .put("biz_data", data).toString();
        } catch (JSONException invalid) {
            return null;
        }
    }

    private static boolean sameLabel(ProfileComponents child, JSONObject expected) {
        String raw = ProfileShortcuts.bizDataJson(child);
        if (raw == null || raw.length() >= 16384) return false;
        try {
            JSONObject label = new JSONObject(raw).optJSONObject("describe");
            return label != null && (expected.has("starling_key")
                    && expected.optString("starling_key").equals(label.optString("starling_key"))
                    || expected.has("text") && expected.optString("text").equals(label.optString("text")));
        } catch (JSONException invalid) {
            return false;
        }
    }

    private static boolean containsPage(ProfileComponents item, String kind) {
        if (item.actions == null) return false;
        for (Object value : item.actions) {
            if (!(value instanceof Action)) continue;
            Action action = (Action) value;
            if (action.router != null && allowedPage(action.router.url, kind)) return true;
        }
        return false;
    }

    private static String route(ProfileComponents item) {
        if (item.actions == null || item.actions.size() != 1 || !(item.actions.get(0) instanceof Action)) return null;
        Action action = (Action) item.actions.get(0);
        return "router".equals(action.type) && action.router != null ? action.router.url : null;
    }

    private static boolean allowedName(String name, String kind) {
        return BASE.equals(name) || (BASE + "_" + kind).equals(name) || ("advanced_feature_" + kind).equals(name);
    }

    /** Compare only. Always hand the original URL to TikTok, including its biometric checks. */
    private static boolean allowedPage(String url, String kind) {
        String page = kind + ".html";
        return url != null && url.length() < 1024 && url.contains(page)
                && WATCH_HISTORY_URI.equals(url.replace(page, WATCH + ".html"));
    }

    /** No remote icons, event parameters, nested components, tooltips or other actions. */
    private static JSONObject display(JSONObject raw) throws JSONException {
        Object id = raw.opt("feature_id");
        JSONObject description = raw.optJSONObject("describe");
        if (!(id instanceof Integer) || (Integer) id <= 0 || description == null) return null;
        JSONObject title = new JSONObject();
        copyLabel(description, title, "text");
        copyLabel(description, title, "starling_key");
        if (title.length() == 0) return null;
        JSONObject data = new JSONObject().put("feature_id", id).put("describe", title);
        JSONObject icon = raw.optJSONObject("icon");
        if (icon != null) {
            String local = icon.optString("icon_key", "");
            if (local.matches("[A-Za-z0-9_]{1,100}")) {
                data.put("icon", new JSONObject().put("icon_key", local));
            }
        }
        return data;
    }

    private static void copyLabel(JSONObject from, JSONObject to, String key) throws JSONException {
        Object label = from.opt(key);
        if (label instanceof String && ((String) label).trim().length() > 0 && ((String) label).length() <= 100) {
            to.put(key, label);
        }
    }
}
