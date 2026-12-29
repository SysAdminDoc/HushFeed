/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.ghostmode;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.OverlayGlyphDrawable;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.interaction.BioMentions;
import app.morphe.extension.tiktok.live.LiveControls;
import app.morphe.extension.tiktok.live.LiveMenuSheet;
import app.morphe.extension.tiktok.live.LivePipRecord;
import app.morphe.extension.tiktok.live.LiveRecordChip;
import app.morphe.extension.tiktok.live.LiveRoomInfo;
import app.morphe.extension.tiktok.live.LiveRoomStream;
import app.morphe.extension.tiktok.playback.PictureInPicture;
import app.morphe.extension.tiktok.publishdate.AlwaysShowPublishDatePatch;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * What a LIVE watched unseen still says about itself (#554). TikTok builds a room's host bar, with
 * the host's picture and name and how many are watching, from the answer to the room's enter, so a
 * room Watch LIVEs unseen holds back has none of it. This draws the same from the room TikTok
 * already loaded with the feed, and sends nothing: the host's picture and name at the top left,
 * which open Hushfeed's own card for the host ({@link LiveHostCard}), and under them how long the
 * LIVE has been on and how many people are watching. In the small window only that line stays,
 * beside the video.
 *
 * <p>The room's own start time is read first. A room from the feed often has none until its enter
 * is answered, and then the start comes from the room's ID, which carries the time the room was
 * made in its top 32 bits, the way a post ID does. The viewer count is the one TikTok loaded with
 * the room, or in a room TikTok entered the one its own room widget counted last, so it moves
 * there (#413); a room watched unseen asks TikTok for nothing new and keeps its loaded count. It's
 * written whole when Show exact counts or Show exact LIVE viewer counts is on.
 *
 * <p>With the LIVE controls patch in the build, the pill ends in the small window's three dots,
 * which open Hushfeed's LIVE menu over the room (#554): stream quality, Record, Copy username and
 * Share. TikTok's own room buttons need the enter, so a room watched unseen has none of them.
 *
 * <p>Redrawn with Ghost mode's eye ({@link LiveUnseenButton}), once a second. Main thread only.
 */
public final class LiveUnseenRoomBar {
    private LiveUnseenRoomBar() {
    }

    /** TikTok's own image view, which loads a picture through TikTok's image loader and its cache. */
    static final String IMAGE_VIEW = "com.bytedance.lighten.loader.SmartImageView";
    /** The dialog TikTok's LIVE window shows the room in on its phone layout. */
    static final String LIVE_WINDOW_DIALOG = "com.bytedance.android.livesdk.pip.PipVideoViewContainDialog";
    /** A start read from the room's ID longer ago than this is taken as a misread, not a LIVE. */
    static final long LONGEST_FROM_ID_MS = 7L * 24 * 60 * 60 * 1000;
    /** The host's picture, smallest first: the bar shows it 28dp across. */
    private static final String[][] PICTURES = {
            {"getAvatarThumb", "avatarThumb"},
            {"getAvatarMedium", "avatarMedium"},
    };
    private static final String SEPARATOR = " · ";
    private static final int SIDE_DP = 12;
    private static final int TOP_DP = 8;
    private static final int GAP_DP = 6;
    private static final int PICTURE_DP = 28;
    /** The menu button at the pill's end, a tap target as tall as the host's picture. */
    private static final int MENU_DP = 28;
    private static final int NAME_MAX_DP = 160;
    private static final int NAME_SP = 13;
    private static final int LINE_SP = 11;
    /** The close button: drawn 36dp across like the pill, in a tap target as wide as the eye's. */
    private static final int CLOSE_DP = 48;
    private static final int CLOSE_INSET_DP = 6;
    /** The hook that reads the host off a profile picture's LIVE, by its name in the diagnostics. */
    static final String PROFILE_HOST = "profile LIVE host";
    private static final int SMALL_SIDE_DP = 4;
    private static final int SMALL_LINE_SP = 9;

    // Everything below is touched on the main thread only.
    private static WeakReference<LinearLayout> barReference = new WeakReference<>(null);
    private static WeakReference<ImageView> closeReference = new WeakReference<>(null);
    /** The room's activity while it's paused, when the bar stays off unless it's the small window. */
    private static WeakReference<Activity> pausedOn = new WeakReference<>(null);
    /** The host the bar on screen shows, which a tap opens. */
    private static Host drawnHost;
    /** A pager may reuse the same room object when it changes the playing stream. */
    private static String drawnKey;
    private static WeakReference<Object> drawnPage = new WeakReference<>(null);
    /** Whether the bar on screen is laid out for the small window, or null before it's laid out. */
    private static Boolean drawnSmall;
    private static boolean noImageView;

    /** How many hosts {@link #KNOWN_HOSTS} keeps. */
    static final int KNOWN_HOSTS_KEPT = 64;
    /**
     * Hosts the bar showed, by "room:" and the room's key and by "user:" and the host's ID, for a
     * room page that names no one (#554). Newest last.
     */
    private static final Map<String, Host> KNOWN_HOSTS = new LinkedHashMap<String, Host>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Host> eldest) {
            return size() > KNOWN_HOSTS_KEPT;
        }
    };
    /** How many rooms of a LIVE list {@link #noteLiveList} reads. */
    static final int LISTED_READ = 32;
    /** How many hosts {@link #LISTED_HOSTS} keeps: two keys each for two lists' rooms. */
    static final int LISTED_KEPT = 4 * LISTED_READ;
    /**
     * Hosts of the rooms in the LIVE lists TikTok opened a room from (#554), by "room:" and the
     * room's key and by "user:" and the host's ID. Newest last.
     */
    private static final Map<String, Host> LISTED_HOSTS = new LinkedHashMap<String, Host>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Host> eldest) {
            return size() > LISTED_KEPT;
        }
    };
    /**
     * How many watched each room TikTok turned into a room page's enter config from outside the
     * LIVE screens, a search result's room among them (#834), by the room's key. Newest last.
     */
    private static final Map<String, Long> LISTED_VIEWERS = new LinkedHashMap<String, Long>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > LISTED_KEPT;
        }
    };
    /** The hook that reads the host off a LIVE TikTok opens from outside the LIVE screens (#834). */
    static final String ROOM_STRUCT_HOST = "LIVE host from search";
    private static final String ROOM_CLASS = "com.bytedance.android.livesdkapi.depend.model.live.Room";
    /** Rooms the log said where their host came from, or that none was found, once each. */
    private static final Set<String> HOST_NOTED = new HashSet<>();

    /**
     * The host of the LIVE last opened from the Inbox or from someone's profile picture. Just the
     * display data for this visit: don't retain the notice or the profile, or add it to the host
     * history.
     */
    private static volatile OpenedHost openedHost;

    private static final class OpenedHost {
        final String room;
        final String owner;
        final Host host;

        OpenedHost(String room, String owner, Host host) {
            this.room = room;
            this.owner = owner;
            this.host = host;
        }
    }

    /**
     * The room's host as the bar and its card show them; 0 followers when the room doesn't say,
     * and no bio when it holds none.
     */
    static final class Host {
        final String name;
        final String handle;
        final String picture;
        final long followers;
        final String bio;

        Host(String name, String handle, String picture) {
            this(name, handle, picture, 0);
        }

        Host(String name, String handle, String picture, long followers) {
            this(name, handle, picture, followers, null);
        }

        Host(String name, String handle, String picture, long followers, String bio) {
            this.name = name;
            this.handle = handle;
            this.picture = picture;
            this.followers = Math.max(0, followers);
            this.bio = bio == null || bio.trim().isEmpty() ? null : bio.trim();
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Host)) return false;
            Host host = (Host) other;
            return name.equals(host.name) && Objects.equals(handle, host.handle)
                    && Objects.equals(picture, host.picture) && followers == host.followers
                    && Objects.equals(bio, host.bio);
        }

        @Override public int hashCode() {
            return Objects.hash(name, handle, picture, followers, bio);
        }
    }

    /** Shows, hides or redraws the bar for {@code page}, the room page in front. Never throws. */
    static void refresh(Activity activity, Object page) {
        try {
            draw(activity, page, System.currentTimeMillis());
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not draw the LIVE's host and viewers for Ghost mode", failure);
            remove();
        }
    }

    private static void draw(Activity activity, Object page, long nowMs) {
        if (activity == null) return;
        Object room = page == null ? null : LiveRecordChip.roomOf(page);
        // A LIVE opened from search on 48.4.2 has no room on its page until its enter is
        // answered, only the room ID it was opened with (#834).
        String key = LiveRecordChip.pageRoomKey(page);
        boolean small = inPictureInPicture(activity);
        // A LIVE opened from search plays in the detail pager, which is a feed window (#834).
        boolean inRoom = LiveUnseenButton.roomWindow(activity, page);
        boolean unseen = LiveUnseenButton.enabled() && LiveUnseen.unbuilt(key)
                && inRoom && (small || pausedOn.get() != activity);
        // The small window keeps only the video, so a room TikTok entered loses its own count
        // there too: the line stands in for it when asked (#554).
        boolean wanted = unseen || (small && inRoom && lineInEveryWindow());
        // A held room's video keeps its full screen size in the small window, which then shows
        // only its top left corner, so it's fit into the window (#554). The window fits an
        // ordinary room's itself, so only full size undoes a fit.
        if (small && unseen) PictureInPicture.fitLiveVideos(activity.getWindow().getDecorView());
        else if (!small) PictureInPicture.unfitLiveVideos();
        Host host = unseen && !small ? host(room, page) : null;
        // The profile shortcut can supply just a room ID and a playing stream. Its menu
        // still works even if TikTok never supplies a name or viewer count (#744). The menu's
        // rows act on the room, so a page with only its room ID offers none.
        boolean offerMenu = unseen && !small && room != null && menuOffered();
        String line = wanted ? line(room, page, nowMs, small ? "\n" : SEPARATOR) : "";
        // Clear screen hides the room's controls, and a screen recording hides Hushfeed's own
        // buttons so they aren't filmed (#265); the bar and the close button go with them.
        boolean hidden = LiveRecordChip.clearScreenOn() || LiveRecordChip.filmingScreen();
        boolean closes = unseen && !small;
        if (!offerMenu && host == null && line.isEmpty()) {
            removeBar();
            drawClose(activity, closes, hidden);
            return;
        }
        if (drawnKey != null && !drawnKey.equals(key)) removeBar();
        FrameLayout window = small ? liveWindowContent(activity, page) : null;
        FrameLayout content = window != null ? window : roomContent(activity);
        LinearLayout bar = barReference.get();
        boolean placed = false;
        if (bar == null || bar.getContext() != activity || bar.getParent() == null) {
            removeBar();
            bar = showBar(activity, content);
            if (bar == null) {
                drawClose(activity, closes, hidden);
                return;
            }
            placed = true;
        } else if (content != null && bar.getParent() != content) {
            ((ViewGroup) bar.getParent()).removeView(bar);
            content.addView(bar, bar.getLayoutParams());
            placed = true;
        }
        if (placed && window != null) {
            HookStatus.bound(LiveUnseen.HOOK_FAMILY, "LIVE line in TikTok's LIVE window");
            Logger.printDebug(() -> "The LIVE's line goes in TikTok's LIVE window, over the room");
        }
        LinearLayout pill = (LinearLayout) bar.getChildAt(0);
        TextView text = (TextView) bar.getChildAt(1);
        if (!Boolean.valueOf(small).equals(drawnSmall)) shape(text, small);
        if (placed || !Objects.equals(host, drawnHost)) drawHost(pill, host);
        pill.setVisibility(host != null || offerMenu ? View.VISIBLE : View.GONE);
        drawnKey = key;
        if (drawnPage.get() != page) drawnPage = new WeakReference<>(page);
        View menu = pill.getChildAt(2);
        int menuShown = offerMenu ? View.VISIBLE : View.GONE;
        if (menu.getVisibility() != menuShown) menu.setVisibility(menuShown);
        if (!line.contentEquals(text.getText())) text.setText(line);
        text.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
        place(bar, small);
        bar.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
        drawClose(activity, closes, hidden);
    }

    /**
     * The room's close button, where TikTok's own room has it. TikTok builds that one from the
     * answer to the enter, so a room watched unseen had no way out but Back (#744). It does what
     * Back does. A room TikTok entered has its own, so this one leaves with the hold.
     */
    private static void drawClose(Activity activity, boolean wanted, boolean hidden) {
        ImageView close = closeReference.get();
        FrameLayout content = wanted ? roomContent(activity) : null;
        if (content == null) {
            removeClose();
            return;
        }
        if (close == null || close.getParent() != content) {
            removeClose();
            close = new ImageView(activity);
            int inset = SettingsUi.dp(activity, CLOSE_INSET_DP);
            OverlayGlyphDrawable cross = new OverlayGlyphDrawable(OverlayGlyphDrawable.Shape.CROSS,
                    SettingsUi.OVERLAY_TEXT, SettingsUi.dp(activity, 2));
            close.setBackground(new InsetDrawable(
                    SettingsUi.overlayControl(activity, SettingsUi.RADIUS_ROUND_ENDS, cross), inset));
            close.setContentDescription(L10n.t(activity, "Close"));
            close.setFocusable(true);
            SettingsUi.markAsButton(close);
            close.setOnClickListener(LiveUnseenRoomBar::closeRoom);
            int size = SettingsUi.dp(activity, CLOSE_DP);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.END);
            params.setMarginEnd(SettingsUi.dp(activity, SIDE_DP));
            content.addView(close, params);
            closeReference = new WeakReference<>(close);
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) close.getLayoutParams();
        // Its drawn circle is centered on the pill, which a large text size makes taller than the
        // circle, and its tap target starts a little higher than the circle.
        int inset = SettingsUi.dp(activity, CLOSE_INSET_DP);
        int circle = params.height - 2 * inset;
        LinearLayout bar = barReference.get();
        View pill = bar == null ? null : bar.getChildAt(0);
        int row = pill == null || pill.getVisibility() != View.VISIBLE ? circle : Math.max(circle, pill.getMeasuredHeight());
        int top = Math.max(0, clearTop(close, params.getMarginEnd(), true) + (row - circle) / 2 - inset);
        if (params.topMargin != top) {
            params.topMargin = top;
            close.setLayoutParams(params);
        }
        close.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
    }

    private static void closeRoom(View button) {
        Context context = button.getContext();
        if (!(context instanceof Activity)) return;
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        ((Activity) context).onBackPressed();
    }

    /** Whether {@code view} is one of this class's own controls over the room, not TikTok's. */
    static boolean isOwn(View view) {
        return view != null && (view == barReference.get() || view == closeReference.get());
    }

    private static void removeClose() {
        View close = closeReference.get();
        closeReference = new WeakReference<>(null);
        if (close != null && close.getParent() instanceof ViewGroup) ((ViewGroup) close.getParent()).removeView(close);
    }

    /**
     * The room's activity is pausing: the bar goes, unless the room carries on in the small window,
     * and its menu closes either way.
     */
    static void paused(Activity activity) {
        pausedOn = new WeakReference<>(activity);
        LiveMenuSheet.dismiss();
        LiveHostCard.dismiss();
        if (!inPictureInPicture(activity)) remove();
    }

    static void resumed(Activity activity) {
        if (pausedOn.get() == activity) pausedOn = new WeakReference<>(null);
    }

    static void remove() {
        removeClose();
        removeBar();
    }

    private static void removeBar() {
        View bar = barReference.get();
        barReference = new WeakReference<>(null);
        drawnHost = null;
        drawnKey = null;
        drawnPage = new WeakReference<>(null);
        drawnSmall = null;
        // Its menu and its host's card act on the room the bar showed, which has left the screen.
        if (bar != null) {
            LiveMenuSheet.dismiss();
            LiveHostCard.dismiss();
        }
        if (bar != null && bar.getParent() instanceof ViewGroup) ((ViewGroup) bar.getParent()).removeView(bar);
    }

    private static boolean inPictureInPicture(Activity activity) {
        return activity != null && Build.VERSION.SDK_INT >= 24 && activity.isInPictureInPictureMode();
    }

    /** Whether every LIVE in the small window gets the line, Ghost mode or not (#554). */
    static boolean lineInEveryWindow() {
        return SettingsStatus.pictureInPictureEnabled && Settings.PICTURE_IN_PICTURE.get()
                && Settings.LIVE_WINDOW_LINE.get();
    }

    private static FrameLayout roomContent(Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        return content instanceof FrameLayout ? (FrameLayout) content : null;
    }

    /**
     * Where TikTok's LIVE window shows the room on its phone layout, or null when the room's own
     * window shows it. There TikTok moves the LIVE into a dialog of its own, which the room page
     * keeps while it's up and which covers the room's window, so a line drawn in the room was
     * hidden under it and the window showed only the video (#554, 48.0.2 on the S22).
     */
    static FrameLayout liveWindowContent(Activity activity, Object page) {
        Object view = Reflect.invoke(liveWindowDialog(page), "getView");
        if (!(view instanceof View) || !((View) view).isAttachedToWindow()) return null;
        View root = ((View) view).getRootView();
        if (root == activity.getWindow().getDecorView()) return null;
        View content = root.findViewById(android.R.id.content);
        return content instanceof FrameLayout ? (FrameLayout) content : null;
    }

    /** The room page's {@link #LIVE_WINDOW_DIALOG}, or null when it has none up. */
    public static Object liveWindowDialog(Object page) {
        if (page == null) return null;
        try {
            Field field = liveWindowDialogField(page);
            return field == null ? null : field.get(page);
        } catch (Throwable ignored) {
            // no dialog readable, so the room's own window
            return null;
        }
    }

    /** The room page lets go of the dialog it had up, as TikTok's own does as it takes one down (#413). */
    public static void forgetLiveWindowDialog(Object page) {
        if (page == null) return;
        try {
            Field field = liveWindowDialogField(page);
            if (field != null) field.set(page, null);
        } catch (Throwable ignored) {
            // the page keeps a dialog that's down, and shows its next small window without one
        }
    }

    private static Field liveWindowDialogField(Object page) {
        for (Class<?> type = page.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                if (field.getType().getName().equals(LIVE_WINDOW_DIALOG)) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }
        return null;
    }

    /** The host as the room TikTok loaded has them, or null when it names no one. */
    static Host host(Object room) {
        return hostOf(room == null ? null : Reflect.readField(room, "owner"));
    }

    /** The host as one of TikTok's LIVE users has them, or null when it names no one. */
    private static Host hostOf(Object owner) {
        if (owner == null) return null;
        String handle = Reflect.string(owner, "getUsername", "username");
        String name = Reflect.firstNonBlank(Reflect.string(owner, "getNickName", "nickName"), handle);
        if (name == null) return null;
        // The LIVE user's bio is its signature field, with no getter (#554).
        Object bio = Reflect.readField(owner, "signature");
        return new Host(name, handle, picture(owner), followers(owner), bio instanceof String ? (String) bio : null);
    }

    /** The follower count the LIVE user came with (its follow_info), or 0 when it has none. */
    private static long followers(Object owner) {
        Object info = Reflect.property(owner, "getFollowInfo", "followInfo");
        Object count = Reflect.property(info, "getFollowerCount", "followerCount");
        return count instanceof Number ? ((Number) count).longValue() : 0;
    }

    /**
     * The host of {@code room} on {@code page}, its room page (#554). Rooms opened from the For
     * You page's LIVE button came with no host, and with Ghost mode holding back their enter
     * TikTok never filled one in, so the bar showed no pill and no menu. When the room names no
     * one, the page's enter config is read too: the room it was opened with as TikTok loaded it,
     * the host details its opener passed along, and the room data it was opened with. Then the
     * room as the LIVE list or the search results it was opened from had it ({@link #noteLiveList},
     * {@link #noteLiveRoomStruct}), and last the host
     * the bar showed for this room, or for this host's ID, before. Read again each
     * second, so the pill shows as soon as any of them has the host. Main thread only.
     */
    static Host host(Object room, Object page) {
        Host own = host(room);
        String key = LiveRecordChip.roomKey(room);
        String ownerId = ownerIdOf(room);
        if (own != null) {
            know(key, ownerId, own);
            return own;
        }
        // A page with no room yet still names the room it was opened with (#834).
        if (room == null) key = LiveRecordChip.pageRoomKey(page);
        if (room == null && key == null) return null;
        String[] source = new String[1];
        Host found = fromEnterConfig(LiveRoomStream.enterConfigOf(page), room, key, ownerId, source);
        if (found == null) {
            found = listed(key, ownerId);
            source[0] = "the LIVE list or search results it was opened from";
        }
        if (found == null) {
            found = known(key, ownerId);
            source[0] = "the host shown for it before";
        }
        if (found == null) {
            Host opened = openedHost(key, ownerId);
            if (opened != null) return opened;
            source[0] = room != null ? "the room names no one"
                    : LiveRoomStream.enterConfigOf(page) == null ? "its page has no room and no enter config yet"
                    : "its page has no room yet and its enter config names no one";
        }
        noteSource(key, found, source[0]);
        if (found != null) know(key, ownerId, found);
        return found;
    }

    /**
     * The Inbox copies the room and owner IDs into the enter config, but leaves the name on
     * the tapped notice's profile user (#744). A recycled row must agree with both IDs.
     */
    static void noteInboxHost(String room, Object config, Object notice) {
        if (room == null || notice == null) return;
        Object user = Reflect.readField(notice, "user");
        if (!room.equals(idText(Reflect.readField(user, "roomId")))) return;
        String owner = idText(Reflect.readField(user, "uid"));
        Object rooms = Reflect.readField(config, "mRoomsData");
        if (owner == null || !owner.equals(idText(Reflect.readField(rooms, "userId")))) return;
        Object info = Reflect.readField(notice, "roomInfo");
        if (info != null) {
            String id = idText(LiveRecordChip.roomKey(info));
            String host = ownerIdOf(info);
            if ((id != null && !room.equals(id)) || (host != null && !owner.equals(host))) return;
        }
        Host host = profileHost(user);
        if (host != null) openedHost = new OpenedHost(room, owner, host);
    }

    /**
     * TikTok is opening someone's LIVE from their picture, on their profile, on a video or in a
     * list, with that person and the enter config it's about to fill in (#744). It copies only the
     * room's and the host's IDs and a stream into that config, so the room page it opens names no
     * host until its enter is answered, which Watch LIVEs unseen holds back. The For You page's
     * LIVE button and the Inbox bring theirs ({@link #noteLiveList}, {@link #noteInboxHost}).
     * Reads only the person TikTok already loaded and sends nothing. Called first in that open.
     * Never throws.
     */
    public static void noteProfileHost(Object user, Object config) {
        try {
            forgetOpenedHost(null);
            if (user == null || !LiveUnseen.enabled()) return;
            String room = idText(Reflect.readField(user, "roomId"));
            String owner = idText(Reflect.readField(user, "uid"));
            if (room == null || owner == null) return;
            String expected = idText(Reflect.readField(Reflect.readField(config, "mRoomsData"), "userId"));
            if (expected != null && !expected.equals(owner)) return;
            Host host = profileHost(user);
            if (host == null) return;
            openedHost = new OpenedHost(room, owner, host);
            HookStatus.bound(LiveUnseen.HOOK_FAMILY, PROFILE_HOST);
        } catch (Throwable unreadable) {
            HookStatus.threw(LiveUnseen.HOOK_FAMILY, PROFILE_HOST, unreadable);
        }
    }

    /** The host as one of TikTok's profile users has them, or null when it names no one. */
    private static Host profileHost(Object user) {
        String handle = Reflect.string(user, "getUniqueId", "uniqueId");
        String name = Reflect.firstNonBlank(Reflect.string(user, "getNickname", "nickname"), handle);
        if (name == null) return null;
        Object avatar = Reflect.property(user, "getAvatarThumb", "avatarThumb");
        Object urls = Reflect.property(avatar, "getUrlList", "urlList");
        String picture = secure(urls instanceof List ? (List<?>) urls : null);
        Object count = Reflect.property(user, "getFollowerCount", "followerCount");
        long followers = count instanceof Number ? ((Number) count).longValue() : 0;
        String bio = Reflect.string(user, "getSignature", "signature");
        return new Host(name, handle, picture, followers, bio);
    }

    /** Drops the opened host kept for {@code room}, or whichever one is kept for null. */
    static void forgetOpenedHost(String room) {
        OpenedHost opened = openedHost;
        if (room == null || (opened != null && opened.room.equals(room))) openedHost = null;
    }

    private static Host openedHost(String room, String owner) {
        OpenedHost opened = openedHost;
        return opened != null && opened.room.equals(room) && (owner == null || opened.owner.equals(owner))
                && LiveUnseen.unbuilt(room) ? opened.host : null;
    }

    /** The host's ID as {@code room} has it: its owner's, else the room's own owner_user_id. */
    private static String ownerIdOf(Object room) {
        Object owner = Reflect.readField(room, "owner");
        String id = idText(Reflect.readField(owner, "idStr"));
        if (id == null) id = idText(Reflect.readField(owner, "id"));
        return id != null ? id : idText(Reflect.readField(room, "ownerUserId"));
    }

    /** An ID as text, or null when it's missing, blank or 0. */
    private static String idText(Object id) {
        if (id instanceof Number) {
            long value = ((Number) id).longValue();
            return value == 0 ? null : String.valueOf(value);
        }
        if (!(id instanceof String)) return null;
        String text = ((String) id).trim();
        return text.isEmpty() || "0".equals(text) ? null : text;
    }

    /** The host from the page's enter config, naming where it came from in {@code source}. */
    private static Host fromEnterConfig(Object config, Object room, String key, String ownerId, String[] source) {
        Object rooms = Reflect.readField(config, "mRoomsData");
        if (rooms == null) return null;
        Object cached = Reflect.readField(rooms, "enterRoomCache");
        if (cached != null && cached != room && key != null && key.equals(LiveRecordChip.roomKey(cached))) {
            Host host = host(cached);
            if (host != null) {
                source[0] = "the room its page was opened with";
                return host;
            }
        }
        boolean entered = names(rooms, key, "roomId", "enterRoomId")
                || names(rooms, ownerId, "userId", "enterUserId");
        if (entered) {
            Host host = fromExtraInfo(Reflect.readField(rooms, "configRoomExtraInfo"));
            if (host != null) {
                source[0] = "the host details its page was opened with";
                return host;
            }
        }
        Object json = Reflect.readField(rooms, "preLoadRoomInfo");
        Host host = json instanceof String ? fromRoomJson((String) json, key, ownerId, entered) : null;
        if (host != null) source[0] = "the room data its page was opened with";
        return host;
    }

    /** Whether one of {@code fields} of the enter config's rooms data is {@code id}. */
    private static boolean names(Object rooms, String id, String... fields) {
        if (id == null) return false;
        for (String field : fields) {
            if (id.equals(idText(Reflect.readField(rooms, field)))) return true;
        }
        return false;
    }

    /** The host from the details a room's opener passes along: name, username and picture. */
    private static Host fromExtraInfo(Object extra) {
        if (extra == null) return null;
        String handle = Reflect.string(extra, "getUsername", "username");
        String name = Reflect.firstNonBlank(Reflect.string(extra, "getNickName", "nickName"), handle);
        if (name == null) return null;
        Object urls = Reflect.readField(extra, "avatarThumbUrls");
        return new Host(name, handle, secure(urls instanceof List ? (List<?>) urls : null));
    }

    /**
     * The host from the room data a page was opened with, the room as TikTok's server sends it.
     * Only when it's this room's: its ID or its owner's is this room's, or it carries neither and
     * the page was opened for this room.
     */
    static Host fromRoomJson(String json, String key, String ownerId, boolean entered) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            JSONObject data = new JSONObject(json);
            JSONObject owner = data.optJSONObject("owner");
            if (owner == null) return null;
            String roomId = Reflect.firstNonBlank(data.optString("id_str", null), jsonId(data, "id"));
            String hostId = Reflect.firstNonBlank(owner.optString("id_str", null), jsonId(owner, "id"),
                    jsonId(data, "owner_user_id"));
            boolean ours = roomId != null ? roomId.equals(key)
                    : hostId != null ? hostId.equals(ownerId) : entered;
            if (!ours) return null;
            String handle = Reflect.firstNonBlank(owner.optString("display_id", null), owner.optString("unique_id", null));
            String name = Reflect.firstNonBlank(owner.optString("nickname", null), handle);
            if (name == null) return null;
            JSONObject avatar = owner.optJSONObject("avatar_thumb");
            JSONArray urls = avatar == null ? null : avatar.optJSONArray("url_list");
            List<Object> list = new ArrayList<>();
            for (int i = 0; urls != null && i < urls.length(); i++) list.add(urls.opt(i));
            JSONObject follow = owner.optJSONObject("follow_info");
            long followers = follow == null ? 0 : follow.optLong("follower_count", 0);
            String bio = Reflect.firstNonBlank(owner.optString("bio_description", null), owner.optString("signature", null));
            return new Host(name.trim(), handle == null ? null : handle.trim(), secure(list), followers, bio);
        } catch (JSONException unreadable) {
            return null;
        }
    }

    /** A JSON ID field as text, or null when it's missing or 0. */
    private static String jsonId(JSONObject object, String field) {
        Object id = object.opt(field);
        return id == null || id == JSONObject.NULL ? null : idText(id instanceof Number ? id : String.valueOf(id));
    }

    /** The first secure address of {@code urls}, or null. */
    private static String secure(List<?> urls) {
        if (urls == null) return null;
        for (Object url : urls) {
            if (url instanceof String && "https".equalsIgnoreCase(Uri.parse((String) url).getScheme())) {
                return (String) url;
            }
        }
        return null;
    }

    private static void know(String key, String ownerId, Host host) {
        synchronized (KNOWN_HOSTS) {
            if (key != null) KNOWN_HOSTS.put("room:" + key, host);
            if (ownerId != null) KNOWN_HOSTS.put("user:" + ownerId, host);
        }
        GhostModeExclusions.rememberLiveRoom(key, ownerId, null, host == null ? null : host.handle);
    }

    /**
     * Notes the host carried by an Inbox LIVE's enter config and checks whether that host is on
     * the Ghost mode exclusion list, so the Inbox opens excluded LIVEs normally.
     */
    static boolean isEnterConfigExcluded(Object config, String roomKey) {
        if (!GhostModeExclusions.hasAny()) return false;
        Object rooms = Reflect.readField(config, "mRoomsData");
        if (rooms == null) return false;
        Object cached = Reflect.readField(rooms, "enterRoomCache");
        String ownerId = cached != null ? ownerIdOf(cached) : null;
        if (ownerId == null) ownerId = idText(Reflect.readField(rooms, "userId"));
        if (ownerId == null) ownerId = idText(Reflect.readField(rooms, "enterUserId"));
        Host host = cached != null ? host(cached) : null;
        if (host == null) host = fromEnterConfig(config, null, roomKey, ownerId, new String[1]);
        String handle = host == null ? null : host.handle;
        GhostModeExclusions.rememberLiveRoom(roomKey, ownerId, null, handle);
        return GhostModeExclusions.isLiveRoomExcluded(roomKey, ownerId, null, handle);
    }

    private static Host known(String key, String ownerId) {
        synchronized (KNOWN_HOSTS) {
            Host host = key == null ? null : KNOWN_HOSTS.get("room:" + key);
            if (host == null && ownerId != null) host = KNOWN_HOSTS.get("user:" + ownerId);
            return host;
        }
    }

    private static Host listed(String key, String ownerId) {
        synchronized (LISTED_HOSTS) {
            Host host = key == null ? null : LISTED_HOSTS.get("room:" + key);
            if (host == null && ownerId != null) host = LISTED_HOSTS.get("user:" + ownerId);
            return host;
        }
    }

    /**
     * TikTok is building the enter for a LIVE opened from {@code list}, the LIVE feed's items as
     * it loaded them (#554). The For You page's LIVE button opens its rooms this way. The room page
     * that opens names no host until its enter is answered, which Watch LIVEs unseen holds back,
     * while the list's rooms come with theirs: TikTok reads the first one's host for its follow
     * status right after this. So the hosts of the list's first {@link #LISTED_READ} rooms are
     * kept, by room and by host ID, for {@link #host(Object, Object)}. Reads only what TikTok
     * already loaded and sends nothing. Called first in that enter, on TikTok's thread. Never throws.
     */
    public static void noteLiveList(Object list) {
        try {
            if (!(list instanceof List) || !LiveUnseenButton.enabled()) return;
            List<?> items = (List<?>) list;
            int size = items.size();
            int read = Math.min(size, LISTED_READ);
            int named = 0;
            boolean firstNamed = false;
            for (int i = 0; i < read; i++) {
                Object item = items.get(i);
                Object room = listedRoom(item);
                String key = LiveRecordChip.roomKey(room);
                String ownerId = room == null ? null : ownerIdOf(room);
                if (key == null && ownerId == null) continue;
                Host host = host(room);
                if (host == null) {
                    // The item's own copy of the room as TikTok's server sent it.
                    Object data = Reflect.readField(item, "data");
                    if (data != null) host = fromRoomJson(String.valueOf(data), key, ownerId, false);
                }
                if (host == null) continue;
                named++;
                if (i == 0) firstNamed = true;
                synchronized (LISTED_HOSTS) {
                    if (key != null) LISTED_HOSTS.put("room:" + key, host);
                    if (ownerId != null) LISTED_HOSTS.put("user:" + ownerId, host);
                }
                GhostModeExclusions.rememberLiveRoom(key, ownerId, null, host.handle);
            }
            int rooms = read;
            int hosts = named;
            boolean first = firstNamed;
            Logger.printDebug(() -> "LIVE host: a room opens from a LIVE list of " + size + ", and " + hosts
                    + " of the " + rooms + " read name their host, the first " + (first ? "among them" : "not"));
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not read the hosts of the LIVE list a room opens from", failure);
        }
    }

    /**
     * TikTok is turning {@code struct}, a LIVE it loaded outside the LIVE screens, into the enter
     * config a room page opens with (#834). A LIVE opened from search's LIVE tab goes through this
     * for the room tapped and for each room of the results the room page can swipe to. Only the
     * room's and the host's IDs and the stream go into the config, so the room page names no host
     * and no viewer count until its enter is answered, which Watch LIVEs unseen holds back, while
     * the room TikTok loaded with the results has both. So its host and viewer count are kept by
     * the room's key and the host's ID, for {@link #host(Object, Object)} and the line. Reads only
     * what TikTok already loaded and sends nothing. Called first in that conversion. Never throws.
     */
    public static void noteLiveRoomStruct(Object struct) {
        try {
            if (struct == null || !LiveUnseenButton.enabled()) return;
            String key = idText(Reflect.readField(struct, "idStr"));
            if (key == null) key = idText(Reflect.readField(struct, "id"));
            if (key == null) return;
            Object owner = Reflect.readField(struct, "owner");
            String ownerId = idText(Reflect.readField(owner, "uid"));
            if (ownerId == null) ownerId = idText(Reflect.readField(struct, "ownerUserId"));
            Host host = owner == null ? null : profileHost(owner);
            Object count = Reflect.readField(struct, "user_count");
            long viewers = count instanceof Number ? ((Number) count).longValue() : 0;
            if (viewers > 0) {
                synchronized (LISTED_VIEWERS) {
                    LISTED_VIEWERS.put(key, viewers);
                }
            }
            if (host != null) {
                synchronized (LISTED_HOSTS) {
                    LISTED_HOSTS.put("room:" + key, host);
                    if (ownerId != null) LISTED_HOSTS.put("user:" + ownerId, host);
                }
                GhostModeExclusions.rememberLiveRoom(key, ownerId, null, host.handle);
            }
            HookStatus.bound(LiveUnseen.HOOK_FAMILY, ROOM_STRUCT_HOST);
        } catch (Throwable unreadable) {
            HookStatus.threw(LiveUnseen.HOOK_FAMILY, ROOM_STRUCT_HOST, unreadable);
        }
    }

    /** How many watched the room with {@code key} when TikTok loaded it outside the LIVE screens, or 0. */
    static long listedViewers(String key) {
        if (key == null) return 0;
        synchronized (LISTED_VIEWERS) {
            Long viewers = LISTED_VIEWERS.get(key);
            return viewers == null ? 0 : viewers;
        }
    }

    /** The room a LIVE list's item holds, or null when it holds none. */
    private static Object listedRoom(Object item) {
        if (item == null) return null;
        Object room = Reflect.invoke(item, "getRoom");
        if (room == null) room = Reflect.readField(item, "room");
        if (room == null) {
            Object held = Reflect.readField(item, "item");
            if (isRoom(held)) room = held;
        }
        return isRoom(room) ? room : null;
    }

    private static boolean isRoom(Object value) {
        for (Class<?> type = value == null ? null : value.getClass(); type != null; type = type.getSuperclass()) {
            if (ROOM_CLASS.equals(type.getName())) return true;
        }
        return false;
    }

    /**
     * The username of {@code room}'s host as the bar found it when the room itself names no one,
     * for the menu's Copy username and Share (#554). Null when the bar has none.
     */
    public static String knownUsername(Object room) {
        String key = LiveRecordChip.roomKey(room);
        String ownerId = ownerIdOf(room);
        Host host = known(key, ownerId);
        if (host == null) host = openedHost(key, ownerId);
        return host == null || host.handle == null || host.handle.trim().isEmpty() ? null : host.handle;
    }

    /**
     * Says once per room where a host the room didn't name came from, or why none was found. The
     * second is an info line, so it's there with Log diagnostics off and in the diagnostics
     * report even when the phone's own log has dropped it (#834).
     */
    private static void noteSource(String key, Host host, String source) {
        String room = key == null ? "?" : key;
        String note = room + (host == null ? "" : " " + host.name);
        synchronized (HOST_NOTED) {
            if (HOST_NOTED.size() > KNOWN_HOSTS_KEPT) HOST_NOTED.clear();
            if (!HOST_NOTED.add(note)) return;
        }
        if (host == null) {
            Logger.printInfo(() -> "LIVE host: room " + room + " names no host: " + source
                    + ", and no LIVE list, search result, earlier visit or profile it was opened from named one");
        } else {
            Logger.printDebug(() -> "LIVE host: room " + room + " names no host, so the pill shows "
                    + host.name + " from " + source);
        }
    }

    /** The address of the host's picture, or null when the room has none. */
    static String picture(Object owner) {
        for (String[] size : PICTURES) {
            Object image = Reflect.property(owner, size[0], size[1]);
            Object urls = image == null ? null : Reflect.readField(image, "mUrls");
            String url = urls instanceof List ? secure((List<?>) urls) : null;
            if (url != null) return url;
        }
        return null;
    }

    /**
     * "LIVE for 12:05 · 1.2K watching", each part only when the room has it, joined by
     * {@code separator}. Empty when it has neither.
     */
    static String line(Object room, long nowMs, String separator) {
        return line(room, null, nowMs, separator);
    }

    private static String line(Object room, Object page, long nowMs, String separator) {
        List<String> parts = new ArrayList<>(2);
        long started = LiveRoomInfo.startedAtMs(room);
        long viewers = viewers(room);
        // Re-read the matching cache on each tick. A widget count, including zero, wins.
        if (page != null && (started == 0 || viewers <= 0)) {
            Object cached = LiveRoomStream.cachedRoom(page, room);
            if (started == 0) started = LiveRoomInfo.startedAtMs(cached);
            if (viewers <= 0 && cached != null) viewers = viewers(cached);
            // A page with no room yet, opened from search: the count the results loaded it with (#834).
            if (viewers <= 0 && room == null) viewers = listedViewers(LiveRecordChip.pageRoomKey(page));
        }
        if (started == 0) {
            // A page with no room yet: the time its ID was made, the ID it was opened with (#834).
            started = room != null || page == null ? startedAtMs(room, nowMs)
                    : startedFromId(LiveRecordChip.pageRoomKey(page), nowMs);
        }
        if (started > 0) parts.add(L10n.f("LIVE for %1$s", LiveRoomInfo.runningTime(nowMs - started)));
        if (viewers > 0) {
            parts.add(L10n.f("%1$s watching", viewerCount(viewers, exactViewers(), Locale.getDefault())));
        }
        return TextUtils.join(separator, parts);
    }

    /**
     * When the LIVE started, in milliseconds, or 0 when nothing says. The room's own start time
     * first, then the time its ID was made, when that's within the last week. The LIVE feed's
     * filter reads it too (#57). Never throws.
     */
    public static long startedAtMs(Object room, long nowMs) {
        long started = LiveRoomInfo.startedAtMs(room);
        if (started > 0) return started;
        return startedFromId(LiveRecordChip.roomKey(room), nowMs);
    }

    /** The time a room ID was made, in milliseconds, when that's within the last week, else 0. */
    private static long startedFromId(String key, long nowMs) {
        long fromId = AlwaysShowPublishDatePatch.fromId(key, nowMs) * 1000L;
        return fromId > 0 && nowMs - fromId <= LONGEST_FROM_ID_MS ? fromId : 0;
    }

    /**
     * How many are watching: in a room TikTok entered, the count its own room widget made last
     * (#413), else the one the room was loaded with, or 0 when neither says.
     */
    static long viewers(Object room) {
        long counted = LiveControls.countedViewers(room);
        if (counted >= 0) return counted;
        Object count = Reflect.readField(room, "userCount");
        return count instanceof Number ? ((Number) count).longValue() : 0;
    }

    private static boolean exactViewers() {
        return Settings.SHOW_EXACT_COUNTS.get()
                || (SettingsStatus.liveControlsEnabled && Settings.SHOW_EXACT_LIVE_VIEWERS.get());
    }

    /**
     * {@code count} whole and grouped ("1,234"), or the way TikTok shortens it ("1.2K", "12.3K",
     * "1M"), cut to a tenth and never rounded up past what's there.
     */
    static String viewerCount(long count, boolean exact, Locale locale) {
        if (exact || count < 1_000) return NumberFormat.getIntegerInstance(locale).format(count);
        long unit = count >= 1_000_000_000L ? 1_000_000_000L : count >= 1_000_000L ? 1_000_000L : 1_000L;
        String suffix = unit == 1_000_000_000L ? "B" : unit == 1_000_000L ? "M" : "K";
        NumberFormat tenths = NumberFormat.getNumberInstance(locale);
        tenths.setMinimumFractionDigits(0);
        tenths.setMaximumFractionDigits(1);
        return tenths.format(BigDecimal.valueOf(count / (unit / 10), 1)) + suffix;
    }

    /** TikTok's own link to {@code handle}'s profile, opened inside TikTok, or null for no username. */
    static Intent profileIntent(Context context, String handle) {
        String link = BioMentions.profileLink(handle);
        if (context == null || link == null) return null;
        // No user action: otherwise leaving for the profile reads as leaving TikTok, and the LIVE
        // shrinks into its small window.
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(link))
                .setPackage(context.getPackageName())
                .addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    /**
     * Opens Hushfeed's own card for the host over the room, not the profile card a room TikTok
     * entered shows (#554). That card is built on the room's DataChannel, which only the enter
     * fills, and the first thing it does is ask TikTok's LIVE server for
     * {@code /webcast/room/profile_card/} with the room's ID, the host's ID and the viewer's own
     * account, then log {@code livesdk_live_profile_card_show} for the room: a request only someone
     * in the room makes. Hushfeed's card shows what the room already holds and sends nothing.
     */
    private static void openHost(View pill) {
        Host host = drawnHost;
        if (host == null || LiveHostCard.username(host) == null) return;
        Context context = pill.getContext();
        if (!(context instanceof Activity)) return;
        pill.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        LiveHostCard.showOver((Activity) context, host);
    }

    /**
     * Opens {@code handle}'s profile page in TikTok, the host card's Open profile. The page asks
     * for the profile with no room attached, and Ghost mode's profile visit switch covers it.
     */
    static void openProfile(Context context, String handle) {
        Intent intent = profileIntent(context, handle);
        if (intent == null) return;
        try {
            context.startActivity(intent);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not open the LIVE host's profile", failure);
        }
    }

    /**
     * Whether the host's pill carries the button for Hushfeed's LIVE menu (#554), the one the small
     * window's button opens (#413): with the LIVE controls patch in the build, which brings the
     * menu. Full screen only, since the pill is.
     */
    static boolean menuOffered() {
        return SettingsStatus.liveControlsEnabled;
    }

    /**
     * Opens Hushfeed's menu for the room the bar shows, over the room in its own window: stream
     * quality, Record, Copy username and Share. TikTok draws none of its own room buttons for a
     * room watched unseen, and the menu sends nothing, so the room stays unentered.
     */
    private static void openMenu(View button) {
        Object page = drawnPage.get();
        Object room = LiveRecordChip.roomOf(page);
        Context context = button.getContext();
        if (drawnKey == null || !drawnKey.equals(LiveRecordChip.roomKey(room))
                || !LiveUnseen.unbuilt(drawnKey) || !(context instanceof Activity)) return;
        button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (LiveMenuSheet.showOver((Activity) context, room, page)) {
            HookStatus.bound(LiveUnseen.HOOK_FAMILY, "LIVE menu over a room watched unseen");
        }
    }

    private static LinearLayout showBar(Activity activity, FrameLayout content) {
        if (content == null) return null;
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.START);

        LinearLayout pill = new LinearLayout(activity);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        int inset = SettingsUi.dp(activity, 4);
        pill.setPaddingRelative(inset, inset, SettingsUi.dp(activity, 12), inset);
        pill.setBackground(SettingsUi.overlayControl(activity, SettingsUi.RADIUS_ROUND_ENDS));
        pill.setFocusable(true);
        SettingsUi.markAsButton(pill);
        pill.setOnClickListener(LiveUnseenRoomBar::openHost);

        FrameLayout picture = new FrameLayout(activity);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(SettingsUi.OVERLAY_ACCENT);
        picture.setBackground(circle);
        picture.setClipToOutline(true);
        TextView initial = new TextView(activity);
        initial.setGravity(Gravity.CENTER);
        initial.setTextColor(SettingsUi.OVERLAY_TEXT);
        initial.setTypeface(Typeface.DEFAULT_BOLD);
        initial.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
        picture.addView(initial, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int side = SettingsUi.dp(activity, PICTURE_DP);
        pill.addView(picture, new LinearLayout.LayoutParams(side, side));

        TextView name = new TextView(activity);
        name.setTextColor(SettingsUi.OVERLAY_TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        // The rest of the pill and the close button across from it take 170dp of a narrow screen.
        name.setMaxWidth(Math.max(SettingsUi.dp(activity, 40), Math.min(SettingsUi.dp(activity, NAME_MAX_DP),
                activity.getResources().getDisplayMetrics().widthPixels - SettingsUi.dp(activity, 170))));
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.setMarginStart(SettingsUi.dp(activity, 8));
        pill.addView(name, nameParams);

        // Hushfeed's LIVE menu, the small window's three dots, at the pill's end where TikTok's
        // own room has its Follow button. A tap on it is its own, not the profile's.
        ImageView menu = new ImageView(activity);
        menu.setImageDrawable(LivePipRecord.menuIcon().loadDrawable(activity));
        menu.setScaleType(ImageView.ScaleType.FIT_CENTER);
        menu.setContentDescription(L10n.t("Hushfeed menu"));
        SettingsUi.markAsButton(menu);
        menu.setOnClickListener(LiveUnseenRoomBar::openMenu);
        menu.setVisibility(View.GONE);
        int dots = SettingsUi.dp(activity, MENU_DP);
        LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(dots, dots);
        menuParams.setMarginStart(SettingsUi.dp(activity, 6));
        pill.addView(menu, menuParams);
        bar.addView(pill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView line = new TextView(activity);
        line.setTextColor(SettingsUi.OVERLAY_TEXT);
        line.setMaxLines(3);
        line.setBackground(SettingsUi.overlayChip(activity, SettingsUi.RADIUS_OVERLAY));
        bar.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // The line stays beside the video when Keep watching in a small window keeps the rest out.
        PictureInPicture.keepInLiveWindow(line);

        content.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        barReference = new WeakReference<>(bar);
        drawnHost = null;
        drawnSmall = null;
        return bar;
    }

    /** The line full size under the host, or smaller and alone in the small window. */
    private static void shape(TextView line, boolean small) {
        drawnSmall = small;
        Context context = line.getContext();
        line.setTextSize(TypedValue.COMPLEX_UNIT_SP, small ? SMALL_LINE_SP : LINE_SP);
        int padding = SettingsUi.dp(context, small ? 2 : 3);
        line.setPadding(padding * 3, padding, padding * 3, padding);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) line.getLayoutParams();
        params.topMargin = small ? 0 : SettingsUi.dp(context, GAP_DP);
        line.setLayoutParams(params);
    }

    private static void drawHost(LinearLayout pill, Host host) {
        drawnHost = host;
        Context context = pill.getContext();
        FrameLayout picture = (FrameLayout) pill.getChildAt(0);
        TextView name = (TextView) pill.getChildAt(1);
        picture.setVisibility(host == null ? View.GONE : View.VISIBLE);
        name.setVisibility(host == null ? View.GONE : View.VISIBLE);
        name.setText(host == null ? null : host.name);
        while (picture.getChildCount() > 1) picture.removeViewAt(1);
        if (host == null) {
            pill.setClickable(false);
            pill.setFocusable(false);
            pill.setContentDescription(null);
            return;
        }
        ((TextView) picture.getChildAt(0)).setText(initial(host.name));
        View image = pictureView(context, host.picture);
        if (image != null) {
            picture.addView(image, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        boolean opens = LiveHostCard.username(host) != null;
        pill.setFocusable(opens);
        pill.setClickable(opens);
        pill.setContentDescription(opens ? L10n.f(context, "Show %1$s's profile card", host.name) : host.name);
    }

    /** The first letter of the host's name, shown until or instead of their picture. */
    static String initial(String name) {
        if (name == null || name.isEmpty()) return "";
        return new String(Character.toChars(Character.toUpperCase(name.codePointAt(0))));
    }

    /**
     * TikTok's own image view loading {@code url}, or null when there's no picture or this TikTok
     * has no such view; the initial shows then.
     */
    static View pictureView(Context context, String url) {
        if (url == null || noImageView) return null;
        try {
            Object view = Class.forName(IMAGE_VIEW, true, context.getClassLoader())
                    .getConstructor(Context.class).newInstance(context);
            if (!(view instanceof ImageView)) return null;
            ((ImageView) view).setImageURI(Uri.parse(url));
            return (View) view;
        } catch (Throwable unavailable) {
            noImageView = true;
            Logger.printInfo(() -> "No TikTok image view for the LIVE host's picture: " + unavailable);
            return null;
        }
    }

    /** Where the bar sits: in the corner in the small window, else {@link #clearTop}. */
    private static void place(LinearLayout bar, boolean small) {
        Context context = bar.getContext();
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) bar.getLayoutParams();
        int side = SettingsUi.dp(context, small ? SMALL_SIDE_DP : SIDE_DP);
        int top = small ? side : clearTop(bar, side, false);
        if (params.getMarginStart() == side && params.topMargin == top) return;
        params.setMarginStart(side);
        params.topMargin = top;
        bar.setLayoutParams(params);
    }

    /**
     * The top of the bar full size, or of the close button at the {@code end} side: under the
     * status bar and the top of the room's video, and below anything of TikTok's to tap there. The
     * Discover panel pushes the video down when it opens, and its Event button sat under the
     * line (#554).
     */
    private static int clearTop(View bar, int side, boolean end) {
        View content = (View) bar.getParent();
        int gap = SettingsUi.dp(bar.getContext(), TOP_DP);
        int top = belowStatusBar(content);
        Rect area = new Rect();
        if (content == null || !content.isShown() || !content.getGlobalVisibleRect(area)) return top + gap;
        List<View> videos = PictureInPicture.videoViews(content);
        if (!videos.isEmpty() && videos.get(0).getParent() instanceof View) {
            int[] video = new int[2];
            int[] from = new int[2];
            ((View) videos.get(0).getParent()).getLocationInWindow(video);
            content.getLocationInWindow(from);
            int videoTop = video[1] - from[1];
            // A video starting further down was placed there, not pushed down by a panel.
            if (videoTop > top && videoTop < area.height() / 3) top = videoTop;
        }
        top += gap;
        int width;
        int height;
        if (end) {
            width = height = SettingsUi.dp(bar.getContext(), CLOSE_DP);
        } else {
            bar.measure(View.MeasureSpec.makeMeasureSpec(area.width(), View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(area.height(), View.MeasureSpec.AT_MOST));
            width = bar.getMeasuredWidth();
            height = bar.getMeasuredHeight();
        }
        boolean rtl = content.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int left = rtl != end ? area.width() - side - width : side;
        List<Rect> taken = new ArrayList<>();
        ViewGroup over = (ViewGroup) content;
        for (int i = 0; i < over.getChildCount(); i++) {
            // The bar and the close button share the top row and never push each other down.
            if (!isOwn(over.getChildAt(i))) {
                LiveRecordChip.tapTargets(over.getChildAt(i), bar, area, (long) area.width() * area.height() / 4, taken);
            }
        }
        return LiveRecordChip.freeTop(top, height, left, left + width, taken, gap,
                area.height() * 2 / 3);
    }

    /** How far down {@code content} the status bar reaches, 0 when the room starts below it. */
    private static int belowStatusBar(View content) {
        if (content == null) return 0;
        WindowInsets insets = content.getRootWindowInsets();
        if (insets == null) return 0;
        int[] at = new int[2];
        content.getLocationInWindow(at);
        return Math.max(0, insets.getSystemWindowInsetTop() - at[1]);
    }

    static void resetForTests() {
        forgetOpenedHost(null);
        remove();
        pausedOn = new WeakReference<>(null);
        noImageView = false;
        synchronized (KNOWN_HOSTS) {
            KNOWN_HOSTS.clear();
        }
        synchronized (LISTED_HOSTS) {
            LISTED_HOSTS.clear();
        }
        synchronized (LISTED_VIEWERS) {
            LISTED_VIEWERS.clear();
        }
        synchronized (HOST_NOTED) {
            HOST_NOTED.clear();
        }
    }
}
