/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONException;
import org.json.JSONObject;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * Watch LIVEs signed out (#823). Signed out, every way into a LIVE room (a link, a For You
 * preview, a search result, the LIVE feed) opens TikTok's sign-in screen, and letting the room
 * open anyway doesn't help: TikTok's server answers a signed-out viewer "Please login first" and
 * closes the room within half a minute. tiktok.com plays the same room signed out, so with the
 * switch on a signed-out tap opens the room's web page instead: in a full-screen page of
 * Hushfeed's own ({@link LiveWebView}), or in the phone's browser when that can't open.
 *
 * <p>The patch calls {@link #enterRoom}, {@link #enterRoomWith} or {@link #enterLiveFeed} first
 * thing in each way in, with what that way was handed, and {@link #signedOutTap} on the branch
 * TikTok takes when its own sign-in check says no, right where it would build the sign-in
 * screen. Signed in, that branch never runs, so nothing changes. When the host can't be told
 * from what the tap carried, TikTok's sign-in screen shows as before.
 *
 * <p>Some ways in carry no handle in the enter config. A link names the host only in the
 * string LiveHostWatch is handed beside it ({@link #nameHost}), a profile's LIVE ring in the
 * person it opens from ({@link #nameHostFrom}), and a search Users row only by the person's id,
 * which {@link #noteSearchUser} pairs with the handle as each row is shown.
 */
@SuppressWarnings("unused")
public final class LiveWebPage {
    /** The LIVE page on tiktok.com, which TikTok's own app doesn't claim, so it opens a browser. */
    static final String LIVE_FEED_PAGE = "https://www.tiktok.com/live";
    private static final String PROFILE_PAGES = "https://www.tiktok.com/@";
    /** Stands for the LIVE feed, which has no one room, in a pending entry. */
    private static final Object LIVE_FEED = new Object();
    /** The longest handle accepted; TikTok's own limit is shorter. */
    private static final int LONGEST_HANDLE = 64;

    /** How many enter configs a host is kept named for, newest last. */
    private static final int NAMED_KEPT = 16;
    /** How many people's handles are kept by their user id, newest last. */
    private static final int PEOPLE_KEPT = 64;

    /** What the last way into a room on this thread was handed, until its sign-in branch reads it. */
    private static final ThreadLocal<Object[]> PENDING = new ThreadLocal<>();
    /** Enter configs (held weakly) and the host something named for each before it was opened. */
    private static final List<Named> NAMED = new ArrayList<>();
    /** Handles by user id, of the people search rows and profiles showed while signed out. */
    private static final Map<String, String> PEOPLE = new LinkedHashMap<String, String>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > PEOPLE_KEPT;
        }
    };
    private static volatile boolean loggedOpen;
    private static volatile boolean loggedNoHost;

    private LiveWebPage() {
    }

    /** True while the switch is on. Paused, or without the patch, it answers off. */
    public static boolean enabled() {
        return SettingsStatus.liveSignedOutEnabled && Settings.LIVE_SIGNED_OUT.get();
    }

    /** A way into a room that was handed a context and the room's enter config. */
    public static void enterRoom(Context context, Object config) {
        hold(context, config, null);
    }

    /**
     * A way into a room that was handed a context, the room's enter config and one more thing:
     * the feed's LIVE item, the room as a list carried it, or a string the opener passed along.
     */
    public static void enterRoomWith(Context context, Object config, Object item) {
        hold(context, config, item);
    }

    /** The way into the LIVE feed, which TikTok also keeps behind its sign-in screen. */
    public static void enterLiveFeed(Context context) {
        hold(context, LIVE_FEED, null);
    }

    /**
     * A link's way in (LiveHostWatch's watchLive and watchLiveFromSchemaNoLogin): {@code handle}
     * is the unique_id the link named, which the enter config handed on with it never carries.
     */
    public static void nameHost(Object config, String handle) {
        try {
            if (watching()) name(config, handle(handle));
        } catch (Throwable problem) {
            Logger.printException(() -> "Watch LIVEs signed out: couldn't note the link's host", problem);
        }
    }

    /** A profile's LIVE ring: {@code user} is the person whose LIVE {@code config} opens. */
    public static void nameHostFrom(Object user, Object config) {
        try {
            if (!watching()) return;
            String host = handle(Reflect.string(user, "getUniqueId", "uniqueId"));
            name(config, host);
            rememberPerson(user, host);
        } catch (Throwable problem) {
            Logger.printException(() -> "Watch LIVEs signed out: couldn't note the profile's host", problem);
        }
    }

    /**
     * A search Users row was shown. Its LIVE ring opens the room with only the person's id in the
     * enter config, so the handle is kept by that id for the tap.
     */
    public static void noteSearchUser(Object searchUser) {
        try {
            if (!watching()) return;
            Object user = Reflect.property(searchUser, "getUser", "user");
            rememberPerson(user, handle(Reflect.string(user, "getUniqueId", "uniqueId")));
        } catch (Throwable problem) {
            Logger.printException(() -> "Watch LIVEs signed out: couldn't note a search row's person", problem);
        }
    }

    /** True while a signed-out tap would open a LIVE's page, the only time a host is worth noting. */
    private static boolean watching() {
        return enabled() && SignedInUser.confirmedGuest();
    }

    private static void name(Object config, String host) {
        if (config == null || host == null) return;
        synchronized (NAMED) {
            for (Iterator<Named> each = NAMED.iterator(); each.hasNext(); ) {
                Object held = each.next().config.get();
                if (held == null || held == config) each.remove();
            }
            NAMED.add(new Named(config, host));
            while (NAMED.size() > NAMED_KEPT) NAMED.remove(0);
        }
    }

    /** The host named for this very enter config, or null. */
    private static String named(Object config) {
        if (config == null) return null;
        synchronized (NAMED) {
            for (int i = NAMED.size() - 1; i >= 0; i--) {
                Named entry = NAMED.get(i);
                if (entry.config.get() == config) return entry.host;
            }
        }
        return null;
    }

    private static void rememberPerson(Object user, String host) {
        if (host == null) return;
        String id = Reflect.string(user, "getUid", "uid");
        if (id == null) return;
        synchronized (PEOPLE) {
            PEOPLE.put(id, host);
        }
    }

    /** The handle of the person the enter config names by id (the room's host), if one was shown. */
    private static String person(Object config) {
        Object rooms = Reflect.readField(config, "mRoomsData");
        String id = text(Reflect.readField(rooms, "userId"));
        if (id == null) id = text(Reflect.readField(Reflect.readField(config, "mSearchData"), "uid"));
        if (id == null) return null;
        synchronized (PEOPLE) {
            return PEOPLE.get(id);
        }
    }

    private static String text(Object value) {
        if (value == null) return null;
        String text = value.toString().trim();
        return text.isEmpty() ? null : text;
    }

    /** An enter config, held weakly so a room never opened is let go, and its host. */
    private static final class Named {
        final WeakReference<Object> config;
        final String host;

        Named(Object config, String host) {
            this.config = new WeakReference<>(config);
            this.host = host;
        }
    }

    private static void hold(Context context, Object config, Object item) {
        try {
            // Only a signed-out viewer reaches the branch that reads this; anyone else would leave
            // the context and the room held here until the next tap.
            if (enabled() && SignedInUser.confirmedGuest()) {
                PENDING.set(new Object[]{context, config, item});
            } else {
                PENDING.remove();
            }
        } catch (Throwable problem) {
            PENDING.remove();
            Logger.printException(() -> "Watch LIVEs signed out: couldn't note the LIVE tapped", problem);
        }
    }

    /**
     * TikTok's sign-in check said no on a way into a room, and it's about to open its sign-in
     * screen. True when the room's web page opened instead, and TikTok returns without the
     * sign-in screen; false leaves TikTok to show it.
     */
    public static boolean signedOutTap() {
        Object[] entry = PENDING.get();
        PENDING.remove();
        if (entry == null) return false;
        try {
            if (!enabled()) return false;
            Uri page = entry[1] == LIVE_FEED ? Uri.parse(LIVE_FEED_PAGE) : pageFor(hostOf(entry[1], entry[2]));
            if (page == null) {
                if (!loggedNoHost) {
                    loggedNoHost = true;
                    String carried = carried(entry[1], entry[2]);
                    Logger.printInfo(() -> "Watch LIVEs signed out: the LIVE tapped named no host (it carried "
                            + carried + "), so TikTok's sign-in shows");
                }
                return false;
            }
            Context context = entry[0] instanceof Context ? (Context) entry[0] : Utils.getContext();
            boolean opened = open(context, page);
            if (opened && !loggedOpen) {
                loggedOpen = true;
                Logger.printInfo(() -> "Watch LIVEs signed out: opened " + page);
            }
            return opened;
        } catch (Throwable problem) {
            Logger.printException(() -> "Watch LIVEs signed out: couldn't open the LIVE's web page", problem);
            return false;
        }
    }

    /** The web page of the LIVE {@code handle} hosts, or null when it isn't a TikTok handle. */
    static Uri pageFor(String handle) {
        String clean = handle(handle);
        return clean == null ? null : Uri.parse(PROFILE_PAGES + clean + "/live");
    }

    /**
     * The host's handle from what a way into a room was handed: the room the enter config was
     * opened with, the host details its opener passed along, the room data it came with, a host
     * named for the config before it got here, the item beside it, then the person the config
     * names by id. Null when none of them names the host.
     */
    static String hostOf(Object config, Object item) {
        String host = fromEnterConfig(config);
        if (host == null) host = named(config);
        if (host == null) host = fromItem(item);
        if (host == null) host = person(config);
        return host;
    }

    /** What a tap that named no host carried, by field name only, for the log. */
    static String carried(Object config, Object item) {
        StringBuilder out = new StringBuilder();
        Object rooms = Reflect.readField(config, "mRoomsData");
        if (config == null) out.append("no enter config");
        else if (rooms == null) out.append("no mRoomsData");
        else {
            for (String field : new String[]{"enterRoomCache", "configRoomExtraInfo", "preLoadRoomInfo", "userId"}) {
                Object value = Reflect.readField(rooms, field);
                boolean present = value != null && !(value instanceof String && ((String) value).trim().isEmpty());
                if (present) out.append(out.length() == 0 ? "" : ", ").append(field);
            }
            if (out.length() == 0) out.append("an empty mRoomsData");
        }
        out.append("; item ").append(item == null ? "none" : item.getClass().getSimpleName());
        return out.toString();
    }

    private static String fromEnterConfig(Object config) {
        Object rooms = Reflect.readField(config, "mRoomsData");
        if (rooms == null) return null;
        Object cached = Reflect.readField(rooms, "enterRoomCache");
        String host = fromLiveUser(Reflect.readField(cached, "owner"));
        if (host != null) return host;
        host = handle(Reflect.string(Reflect.readField(rooms, "configRoomExtraInfo"), "getUsername", "username"));
        if (host != null) return host;
        Object json = Reflect.readField(rooms, "preLoadRoomInfo");
        return json instanceof String ? fromRoomJson((String) json) : null;
    }

    /** A LIVE user: the room's owner as the LIVE side loads it. */
    private static String fromLiveUser(Object owner) {
        if (owner == null) return null;
        String host = handle(Reflect.string(owner, "getUsername", "username"));
        return host != null ? host : handle(Reflect.string(owner, "getDisplayId", "displayId"));
    }

    /** The room as TikTok's server sends it, whose owner carries the handle as display_id. */
    private static String fromRoomJson(String json) {
        if (json.trim().isEmpty()) return null;
        try {
            JSONObject owner = new JSONObject(json).optJSONObject("owner");
            if (owner == null) return null;
            String host = handle(owner.optString("display_id", null));
            return host != null ? host : handle(owner.optString("unique_id", null));
        } catch (JSONException unreadable) {
            return null;
        }
    }

    /**
     * The item beside the enter config: the feed's LIVE post (its author hosts it), the room as
     * a LIVE list carried it (its owner), or a link to a profile or its LIVE.
     */
    private static String fromItem(Object item) {
        if (item == null) return null;
        if (item instanceof String) return fromLink((String) item);
        Object author = Reflect.invoke(item, "getAuthor");
        if (author != null) return handle(Reflect.string(author, "getUniqueId", "uniqueId"));
        Object owner = Reflect.readField(item, "owner");
        if (owner == null) return null;
        String host = handle(Reflect.string(owner, "getUniqueId", "uniqueId"));
        return host != null ? host : fromLiveUser(owner);
    }

    /** The handle in a tiktok.com link to a profile or its LIVE, or null. */
    static String fromLink(String link) {
        if (link == null) return null;
        Uri uri;
        try {
            uri = Uri.parse(link.trim());
        } catch (RuntimeException unreadable) {
            return null;
        }
        String host = uri.getHost();
        if (host == null || !(host.equalsIgnoreCase("www.tiktok.com") || host.equalsIgnoreCase("tiktok.com")
                || host.equalsIgnoreCase("m.tiktok.com"))) return null;
        List<String> parts = uri.getPathSegments();
        if (parts == null || parts.isEmpty() || !parts.get(0).startsWith("@")) return null;
        return handle(parts.get(0));
    }

    /** {@code text} as a TikTok handle without its @, or null: letters, digits, _ and . only. */
    static String handle(String text) {
        if (text == null) return null;
        String value = text.trim();
        if (value.startsWith("@")) value = value.substring(1);
        if (value.isEmpty() || value.length() > LONGEST_HANDLE) return null;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '.';
            if (!allowed) return null;
        }
        return value;
    }

    /** Opens {@code page} in a page of Hushfeed's own, else the browser. False when neither opened. */
    static boolean open(Context context, Uri page) {
        if (LiveWebView.show(context, page)) return true;
        return openInBrowser(context, page);
    }

    /**
     * Opens {@code page} in a browser. TikTok claims tiktok.com/@... addresses for itself, so the
     * view is sent to a browser by name: the one that opens TikTok's LIVE page (an address TikTok
     * doesn't claim) by default, else the first that can. False when the phone has none.
     */
    static boolean openInBrowser(Context context, Uri page) {
        if (context == null) return false;
        String browser = browser(context);
        if (browser == null) {
            Logger.printInfo(() -> "Watch LIVEs signed out: no browser to open the LIVE in");
            return false;
        }
        Intent view = new Intent(Intent.ACTION_VIEW, page)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .setPackage(browser);
        if (!(context instanceof Activity)) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(view);
            return true;
        } catch (ActivityNotFoundException | SecurityException refused) {
            Logger.printInfo(() -> "Watch LIVEs signed out: " + browser + " refused the LIVE's page", refused);
            return false;
        }
    }

    /** The browser's package, never TikTok itself or Android's app chooser, or null. */
    static String browser(Context context) {
        PackageManager packages = context.getPackageManager();
        String own = context.getPackageName();
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(LIVE_FEED_PAGE)).addCategory(Intent.CATEGORY_BROWSABLE);
        String chosen = packageOf(packages.resolveActivity(web, PackageManager.MATCH_DEFAULT_ONLY), own);
        if (chosen != null) return chosen;
        List<ResolveInfo> all = packages.queryIntentActivities(web, 0);
        for (ResolveInfo info : all) {
            chosen = packageOf(info, own);
            if (chosen != null) return chosen;
        }
        return null;
    }

    private static String packageOf(ResolveInfo info, String own) {
        if (info == null || info.activityInfo == null) return null;
        String name = info.activityInfo.packageName;
        return name == null || name.equals(own) || "android".equals(name) ? null : name;
    }
}
