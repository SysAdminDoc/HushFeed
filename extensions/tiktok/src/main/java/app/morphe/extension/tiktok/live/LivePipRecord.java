/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.chooser.ChooserAction;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.RequiresApi;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.ghostmode.LiveUnseenRoomBar;
import app.morphe.extension.tiktok.interaction.BioMentions;
import app.morphe.extension.tiktok.playback.PictureInPicture;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Record button in TikTok's own picture-in-picture window for a LIVE (#413). TikTok builds
 * that window's buttons itself (one, play and pause) and the hook adds this one to its list just
 * before handing it over. Starting, stopping and saving change the button, so the window then
 * gets TikTok's buttons back with the new one. Only stream recordings show it, since a screen
 * recording would film the home screen behind the window.
 *
 * <p>With {@code Keep watching in a small window} on, the window also gets previous and next
 * arrows that move to the LIVE above or below, the way a swipe does in the room (#413). They sit
 * either side of TikTok's own button, or of Record when that shows, since a window holds three.
 * They stay whatever size the window is made (#413): Previous moving into the menu in a narrow
 * window read as Previous going missing. Only a phone that allows two buttons gets the middle one
 * and Next, with Previous LIVE in Hushfeed's menu. A LIVE opened on its own, outside TikTok's
 * pager of rooms, gets no arrows.
 *
 * <p>With {@code Share in a LIVE's small window} on, the window gets Share too (#554, #413). It
 * opens Android's share sheet with the room's link over the window, which keeps playing, and on
 * Android 14 the sheet carries Record or Stop as well. Between the arrows it takes the middle when
 * Record isn't there, or when the sheet has Record; a recording's Stop keeps its place. Nothing
 * goes to TikTok, so a room watched unseen stays unseen. Main thread only.
 *
 * <p>By default that button opens Hushfeed's menu for the LIVE instead (#413): the room's stream
 * qualities, Record or Stop, Copy username, Share and the recording quality, in a task of its own
 * so the window keeps playing. The menu always carries Record, so there it takes Record's place
 * the way the Android 14 sheet does, and keeps it while a recording runs (#413): Stop is the
 * menu's first row then, and the menu's dots turn red. A phone that allows four buttons gets
 * Record or Stop beside the menu as well.
 */
@SuppressWarnings("unused")
public final class LivePipRecord {
    private LivePipRecord() {
    }

    static final String ACTION = "app.morphe.extension.tiktok.LIVE_PIP_RECORD";
    static final String ACTION_PREVIOUS = "app.morphe.extension.tiktok.LIVE_PIP_PREVIOUS";
    static final String ACTION_NEXT = "app.morphe.extension.tiktok.LIVE_PIP_NEXT";
    static final String ACTION_SHARE = "app.morphe.extension.tiktok.LIVE_PIP_SHARE";
    /**
     * The window's buttons are broadcasts inside TikTok, which any app could send. Only the
     * buttons' PendingIntents carry this, so only a button starts a recording or changes the room.
     */
    static final String EXTRA_TOKEN = "app.morphe.extension.tiktok.LIVE_PIP_RECORD_TOKEN";
    private static final String TOKEN = UUID.randomUUID().toString();

    static final int HIDDEN = 0;
    static final int RECORD = 1;
    static final int STOP = 2;
    static final int SAVING = 3;

    /**
     * The window's spots, left to right, as {@link #layout} lays them out: TikTok's own buttons by
     * their place in its list (0 and up), or one of these.
     */
    static final int SLOT_PREVIOUS = -1;
    static final int SLOT_NEXT = -2;
    static final int SLOT_RECORD = -3;
    static final int SLOT_SHARE = -4;

    /** Phones allow three buttons; this is the count when the activity can't say. */
    private static final int ROOM = 3;
    private static final int ICON_PX = 72;
    /**
     * TikTok's red, for the share sheet's Record, which sits on a light or a dark sheet, and the
     * menu's dots while a recording runs.
     */
    private static final int SHEET_RED = 0xFFFE2C55;
    /** How long a room change takes before the arrows are checked again. */
    private static final long SETTLED_MS = 700;

    /** What the Share switch's button opens (#413): Hushfeed's menu, or the phone's share sheet. */
    public static final String[] OPENS_LABELS = {"Hushfeed menu", "Your phone's share sheet"};
    public static final String[] OPENS_VALUES = {"menu", "sheet"};
    static final String OPENS_SHEET = "sheet";

    /** No arrows: a LIVE outside a pager, the small window switch off, or no room for them. */
    static final Rooms NO_ARROWS = new Rooms(false, false, false);

    /** Whether the window shows arrows, and which way there's a LIVE to go to. */
    static final class Rooms {
        final boolean arrows;
        final boolean back;
        final boolean forward;

        Rooms(boolean arrows, boolean back, boolean forward) {
            this.arrows = arrows;
            this.back = back;
            this.forward = forward;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Rooms)) return false;
            Rooms that = (Rooms) other;
            return arrows == that.arrows && back == that.back && forward == that.forward;
        }

        @Override public int hashCode() {
            return (arrows ? 4 : 0) | (back ? 2 : 0) | (forward ? 1 : 0);
        }
    }

    /** Whether a view class is TikTok's pager of LIVE rooms, by the methods only it carries. */
    private static final Map<Class<?>, Boolean> PAGER_CLASSES = new WeakHashMap<>();

    /** TikTok's own buttons, as it last set them, and the activity it set them on. */
    private static List<Object> theirs = Collections.emptyList();
    private static WeakReference<Activity> theirsOn = new WeakReference<>(null);
    /**
     * The room pages the window's arrows moved off, on the activity they belong to, until the
     * window grows back into a room (#554). Each can still hold TikTok's window dialog.
     */
    private static final Map<Object, Boolean> LEFT_PAGES = new WeakHashMap<>();
    private static WeakReference<Activity> leftOn = new WeakReference<>(null);
    /** Which time the window grew back, so the looks from an earlier time stand down. */
    private static int leftRound;
    /** How long after the window grows back each look for a left page's window dialog comes. */
    static final long[] LEFT_DIALOG_CHECKS_MS = {300, 1000, 2500};
    /** How wide the window was as its arrows moved: the screen's width to every room made meanwhile. */
    private static final Set<Integer> WINDOW_WIDTHS = new HashSet<>();
    /** What the window's buttons were last laid out for, so a tick that changes nothing sends nothing. */
    private static int shown = HIDDEN;
    private static Rooms shownRooms = NO_ARROWS;
    private static boolean shownShare;
    private static boolean shownMenu;
    private static int shownRoom;
    /** Whether the window's buttons left Previous LIVE to the menu, as last laid out, and whether there's a room above. */
    private static boolean previousInMenu;
    private static boolean previousBack;
    private static BroadcastReceiver receiver;
    private static SharedPreferences choicesWatched;
    /**
     * Changing what the window's button opens, or Share, while a window is up gives it the new
     * buttons then, icon and all (#413). Held here, since SharedPreferences keeps its listeners
     * weakly.
     */
    private static final SharedPreferences.OnSharedPreferenceChangeListener CHOICES = (preferences, key) -> {
        if (key != null && !key.equals(Settings.LIVE_WINDOW_SHARE_OPENS.key)
                && !key.equals(Settings.LIVE_WINDOW_SHARE.key)) {
            return;
        }
        Activity activity = theirsOn.get();
        if (activity != null) update(activity);
    };

    /** Called with TikTok's buttons just before it sets them on the window. */
    public static void addTo(List<Object> actions) {
        try {
            if (actions == null || Build.VERSION.SDK_INT < 26) return;
            watchChoices();
            Activity activity = LiveRecordChip.hostActivity();
            theirs = new ArrayList<>(actions);
            theirsOn = new WeakReference<>(activity);
            shown = HIDDEN;
            shownRooms = NO_ARROWS;
            shownShare = false;
            shownMenu = false;
            previousInMenu = false;
            int state = LiveRecordChip.pipButtonState();
            Rooms rooms = rooms(activity);
            boolean share = shareWanted();
            boolean menu = menuWanted();
            Context context = activity != null ? activity : Utils.getContext();
            if (context == null) return;
            int room = room(activity);
            List<Integer> slots = layout(remoteActions(theirs).size(), state, room, rooms, share,
                    sheetRecords(state));
            shown = state;
            shownRooms = rooms;
            shownShare = share;
            shownMenu = menu;
            shownRoom = room;
            notePrevious(slots, rooms);
            if (!ours(slots)) return;
            List<RemoteAction> mine = buttons(context, theirs, slots, state, rooms);
            listen(context);
            actions.clear();
            actions.addAll(mine);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not add Record to the LIVE window", failure);
        }
    }

    private static void watchChoices() {
        try {
            SharedPreferences store = Setting.preferences.preferences;
            if (store == choicesWatched) return;
            if (choicesWatched != null) choicesWatched.unregisterOnSharedPreferenceChangeListener(CHOICES);
            store.registerOnSharedPreferenceChangeListener(CHOICES);
            choicesWatched = store;
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not watch the LIVE window's button choice", failure);
        }
    }

    /**
     * Gives the window the button for the recording's state now, with TikTok's own ones. Only
     * the buttons are sent, so the window keeps its shape and everything else TikTok set.
     */
    static void update(Activity activity) {
        if (Build.VERSION.SDK_INT < 26 || activity == null || activity != theirsOn.get()) return;
        try {
            int state = LiveRecordChip.pipButtonState();
            Rooms rooms = rooms(activity);
            boolean share = shareWanted();
            boolean menu = menuWanted();
            int room = room(activity);
            if ((state == shown && rooms.equals(shownRooms) && share == shownShare && menu == shownMenu
                    && room == shownRoom) || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            List<Integer> slots = layout(remoteActions(theirs).size(), state, room, rooms, share,
                    sheetRecords(state));
            if (ours(slots)) listen(activity);
            activity.setPictureInPictureParams(new PictureInPictureParams.Builder()
                    .setActions(buttons(activity, theirs, slots, state, rooms)).build());
            shown = state;
            shownRooms = rooms;
            shownShare = share;
            shownMenu = menu;
            shownRoom = room;
            notePrevious(slots, rooms);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not update Record in the LIVE window", failure);
        }
    }

    /**
     * The window's spots, left to right. Without arrows, TikTok's buttons, then the one for
     * {@code state} and Share while there's room; with one spot left for the two, Share when what
     * it opens has the button for {@code state} ({@code shareRecords}), else that button. With
     * arrows, previous and next either side of the middle: Share when Record isn't there or what
     * Share opens has it, else the one for {@code state}, else TikTok's first. A phone with room for
     * four has both Share and the one for {@code state} there (#413). With room for two, that
     * middle button and next, since moving on is what the arrows are for; when the middle one
     * opens Hushfeed's menu, the menu carries Previous LIVE (#413).
     */
    static List<Integer> layout(int theirs, int state, int room, Rooms rooms, boolean share, boolean shareRecords) {
        List<Integer> slots = new ArrayList<>(Math.max(room, theirs) + 1);
        boolean record = state != HIDDEN;
        if (!rooms.arrows || room < 2) {
            for (int i = 0; i < theirs; i++) slots.add(i);
            // One spot left for the two: Share when what it opens has Record, else Record.
            if (record && share && room - theirs == 1) {
                if (shareRecords) record = false;
                else share = false;
            }
            if (record && fits(state, slots.size(), room)) slots.add(SLOT_RECORD);
            if (share && slots.size() < room) slots.add(SLOT_SHARE);
            return slots;
        }
        if (room >= 3) slots.add(SLOT_PREVIOUS);
        if (share && record && room >= 4) {
            slots.add(SLOT_SHARE);
            slots.add(SLOT_RECORD);
        } else if (share && (!record || shareRecords)) slots.add(SLOT_SHARE);
        else if (record) slots.add(SLOT_RECORD);
        else if (theirs > 0) slots.add(0);
        slots.add(SLOT_NEXT);
        return slots;
    }

    /** Whether {@code slots} hold any button of ours, so TikTok's own list won't do. */
    static boolean ours(List<Integer> slots) {
        for (int slot : slots) {
            if (slot < 0) return true;
        }
        return false;
    }

    /**
     * The buttons for {@code slots}. An arrow with no LIVE its way shows dimmed, so the buttons
     * don't shift between rooms.
     */
    @RequiresApi(26)
    static List<RemoteAction> buttons(Context context, List<?> theirs, List<Integer> slots, int state, Rooms rooms) {
        List<RemoteAction> own = remoteActions(theirs);
        List<RemoteAction> actions = new ArrayList<>(slots.size());
        for (int slot : slots) {
            if (slot == SLOT_PREVIOUS) actions.add(arrow(context, ACTION_PREVIOUS, rooms.back));
            else if (slot == SLOT_NEXT) actions.add(arrow(context, ACTION_NEXT, rooms.forward));
            else if (slot == SLOT_RECORD) actions.add(button(context, state));
            else if (slot == SLOT_SHARE) actions.add(shareButton(context, state));
            else if (slot < own.size()) actions.add(own.get(slot));
        }
        return actions;
    }

    @RequiresApi(26)
    private static List<RemoteAction> remoteActions(List<?> theirs) {
        List<RemoteAction> own = new ArrayList<>();
        for (Object action : theirs) {
            if (action instanceof RemoteAction) own.add((RemoteAction) action);
        }
        return own;
    }

    /**
     * Notes whether {@code slots} left Previous LIVE to Hushfeed's menu: the window has arrows,
     * too little room for Previous, and the menu's button in the middle (#413).
     */
    private static void notePrevious(List<Integer> slots, Rooms rooms) {
        previousInMenu = rooms.arrows && !slots.contains(SLOT_PREVIOUS) && slots.contains(SLOT_SHARE) && menuWanted();
        previousBack = rooms.back;
    }

    /** Whether the LIVE window's menu carries Previous LIVE, as the window's buttons were last laid out. */
    static boolean menuHasPrevious() {
        return previousInMenu;
    }

    /** Whether there's a room above for the menu's Previous LIVE to go to. */
    static boolean previousEnabled() {
        return previousBack;
    }

    /** Whether the window offers Share: the switch is on and Hushfeed isn't paused. */
    static boolean shareWanted() {
        return SettingsStatus.liveControlsEnabled && Settings.LIVE_WINDOW_SHARE.get() && !Setting.isPaused();
    }

    /** Whether the button opens Hushfeed's menu (the default) rather than the phone's share sheet. */
    static boolean menuWanted() {
        return !OPENS_SHEET.equals(Settings.LIVE_WINDOW_SHARE_OPENS.get());
    }

    /**
     * Whether what the button opens stands in for the window's button for {@code state}: the menu
     * always does, Record, Stop or the save under way as its first row, so it keeps the middle
     * while a recording runs (#413). The share sheet does for Record from Android 14, which lets
     * it hold one; a recording's Stop keeps a button of its own there.
     */
    static boolean sheetRecords(int state) {
        if (state == HIDDEN) return false;
        return menuWanted() || state == RECORD && Build.VERSION.SDK_INT >= 34;
    }

    /** The activity TikTok's small window belongs to, while it has one. */
    static Activity windowActivity() {
        return theirsOn.get();
    }

    /**
     * Share, or the menu's button, which open the share sheet or the menu for the LIVE in the
     * window. The menu's button is a shape of its own while a recording runs or saves, since
     * its Stop is inside.
     */
    @RequiresApi(26)
    static RemoteAction shareButton(Context context, int state) {
        Intent intent = new Intent(ACTION_SHARE).setPackage(context.getPackageName()).putExtra(EXTRA_TOKEN, TOKEN);
        PendingIntent pending = PendingIntent.getBroadcast(context, 3, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (menuWanted()) {
            String label = L10n.t("Hushfeed menu");
            boolean recording = state == STOP || state == SAVING;
            String description = recording ? L10n.t("Hushfeed menu, recording") : label;
            return new RemoteAction(menuIcon(recording), label, description, pending);
        }
        return new RemoteAction(Icon.createWithResource("android", android.R.drawable.ic_menu_share),
                L10n.t("Share"), L10n.t("Share this LIVE"), pending);
    }

    /**
     * The button was pressed: Hushfeed's menu or the share sheet for the room the window shows
     * now, opened as its own task so the window stays where it is and keeps playing.
     */
    static void onShare() {
        Activity activity = theirsOn.get();
        Context context = activity != null ? activity : Utils.getContext();
        if (context == null) return;
        Object room = LiveRecordChip.pipRoom(activity);
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (menuWanted()) {
            if (room == null) {
                Logger.printInfo(() -> "LIVE window menu: no room in the window");
                Utils.showToastShort(L10n.t("No LIVE found. Reopen the LIVE."));
                return;
            }
            try {
                app.startActivity(LiveWindowMenuActivity.intent(app));
            } catch (RuntimeException failure) {
                Logger.printException(() -> "Could not open the menu for the LIVE window", failure);
            }
            return;
        }
        String link = liveLink(room);
        if (link == null) {
            Logger.printInfo(() -> "LIVE window share: no room with a host's username in the window");
            Utils.showToastShort(L10n.t("No LIVE found to share. Reopen the LIVE."));
            return;
        }
        try {
            app.startActivity(shareSheet(app, link, LiveRecordChip.pipButtonState()));
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not open the share sheet for the LIVE window", failure);
        }
    }

    /**
     * Android's share sheet for {@code link}, in a task of its own. On Android 14 it also carries
     * the window's Record or Stop, the same broadcast the window's own button sends. It opens as
     * no user action, so the room it opens over hears no onUserLeaveHint: TikTok's LIVE window
     * opens from there, and the full-screen room's Share dropped the room into the small window
     * behind the sheet (#554).
     */
    static Intent shareSheet(Context context, String link, int state) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link);
        Intent sheet = Intent.createChooser(send, null)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        if (Build.VERSION.SDK_INT >= 34 && (state == RECORD || state == STOP)) addRecord(context, sheet, state);
        return sheet;
    }

    @RequiresApi(34)
    private static void addRecord(Context context, Intent sheet, int state) {
        String label = state == STOP ? L10n.t("Stop") : L10n.t("Record");
        sheet.putExtra(Intent.EXTRA_CHOOSER_CUSTOM_ACTIONS, new ChooserAction[]{
                new ChooserAction.Builder(icon(state, SHEET_RED), label, recordIntent(context)).build()});
    }

    /** The LIVE's own link, the host's profile with /live, or null when the room names no username. */
    static String liveLink(Object room) {
        String profile = BioMentions.profileLink(hostUsername(room));
        return profile == null ? null : profile + "/live";
    }

    /**
     * The room's host's username: the room's own, else the one Ghost mode's host bar found for
     * the room elsewhere when it names no one (#554). Null when neither knows it.
     */
    static String hostUsername(Object room) {
        if (room == null) return null;
        String username = Reflect.string(Reflect.readField(room, "owner"), "getUsername", "username");
        if (username != null && !username.trim().isEmpty()) return username;
        return LiveUnseenRoomBar.knownUsername(room);
    }

    /** Previous or next LIVE, dimmed when there's none that way. */
    @RequiresApi(26)
    static RemoteAction arrow(Context context, String name, boolean enabled) {
        boolean next = ACTION_NEXT.equals(name);
        Intent intent = new Intent(name).setPackage(context.getPackageName()).putExtra(EXTRA_TOKEN, TOKEN);
        PendingIntent pending = PendingIntent.getBroadcast(context, next ? 2 : 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String label = next ? L10n.t("Next LIVE") : L10n.t("Previous LIVE");
        RemoteAction action = new RemoteAction(Icon.createWithResource("android",
                next ? android.R.drawable.ic_media_next : android.R.drawable.ic_media_previous), label, label, pending);
        action.setEnabled(enabled);
        return action;
    }

    /** Whether arrows go in this activity's window, and which way they can go. */
    static Rooms rooms(Activity activity) {
        if (activity == null || !SettingsStatus.pictureInPictureEnabled || !Settings.PICTURE_IN_PICTURE.get()) {
            return NO_ARROWS;
        }
        View pager = pagerIn(activity);
        if (pager == null) return NO_ARROWS;
        int current = currentItem(pager);
        int count = pageCount(pager);
        if (current < 0 || count <= 1) return NO_ARROWS;
        return new Rooms(true, current > 0, current < count - 1);
    }

    /** TikTok's pager of LIVE rooms in the activity, or null when the LIVE isn't in one. */
    static View pagerIn(Activity activity) {
        try {
            return pagerIn(activity.getWindow().getDecorView());
        } catch (RuntimeException noWindow) {
            return null;
        }
    }

    private static View pagerIn(View view) {
        if (view == null) return null;
        if (isPager(view.getClass())) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = pagerIn(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /**
     * TikTok renames the LIVE pager's class (47.9.3's is a bare ViewGroup), but it keeps the pager
     * methods and two of its own, which no other pager in the app has.
     */
    static boolean isPager(Class<?> type) {
        Boolean known = PAGER_CLASSES.get(type);
        if (known != null) return known;
        boolean pager;
        try {
            type.getMethod("setIsCanChangePage", boolean.class);
            type.getMethod("setCurrentItemWithDefaultVelocity", int.class);
            type.getMethod("setCurrentItem", int.class);
            pager = type.getMethod("getCurrentItem").getReturnType() == int.class;
        } catch (NoSuchMethodException | RuntimeException notIt) {
            pager = false;
        }
        PAGER_CLASSES.put(type, pager);
        return pager;
    }

    private static int currentItem(View pager) {
        try {
            Object item = pager.getClass().getMethod("getCurrentItem").invoke(pager);
            return item instanceof Integer ? (Integer) item : -1;
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return -1;
        }
    }

    private static int pageCount(View pager) {
        try {
            Object adapter = pager.getClass().getMethod("getAdapter").invoke(pager);
            if (adapter == null) return 0;
            Method count = adapter.getClass().getMethod("getCount");
            count.setAccessible(true);
            Object pages = count.invoke(adapter);
            return pages instanceof Integer ? (Integer) pages : 0;
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return 0;
        }
    }

    /** The pager an arrow's room hasn't settled in yet, or null. */
    private static WeakReference<View> settlingIn = new WeakReference<>(null);
    /** The room that arrow left, and whether an arrow before it that hadn't settled either moved the pager. */
    private static int settlingFrom;
    private static boolean settlingMoved;
    /** The latest arrow. Only its wait ends in a room to keep. */
    private static int arrow;

    /** An arrow was pressed: the room above ({@code -1}) or below ({@code 1}), as a swipe would. */
    static void onMove(int direction) {
        Activity activity = theirsOn.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        View pager = pagerIn(activity);
        if (pager == null) {
            Logger.printDebug(() -> "LIVE window arrow: no pager of rooms");
            return;
        }
        int from = currentItem(pager);
        int count = pageCount(pager);
        int target = from + direction;
        Logger.printDebug(() -> "LIVE window arrow: " + direction + " from room " + from + " of " + count
                + ", pager " + pager.getWidth() + "x" + pager.getHeight() + " shown " + pager.isShown());
        if (target < 0 || target >= count) return;
        noteLeaving(activity, LiveRecordChip.currentPipPage(activity));
        boolean quick = settlingIn.get() == pager;
        // The window keeps the room's video alone, with the rooms beside it set aside (#413).
        PictureInPicture.liveRoomMoving(activity, pager);
        try {
            pager.getClass().getMethod("setCurrentItem", int.class).invoke(pager, target);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Logger.printException(() -> "Could not move the LIVE window to another room", failure);
            // The arrow before this one still ends its wait, and picks the room then.
            if (!quick) PictureInPicture.liveRoomStayed(activity);
            return;
        }
        boolean moved = quick && (settlingMoved || from != settlingFrom);
        settlingIn = new WeakReference<>(pager);
        settlingFrom = from;
        settlingMoved = moved;
        int turn = ++arrow;
        Logger.printDebug(() -> "LIVE window arrow: asked for room " + target + ", pager now on " + currentItem(pager));
        // The new room may set TikTok's buttons again, and either way the arrows follow it. Its
        // video is then kept alone in the window, as the last room's was, and watched for a
        // picture (#554). A pager that stayed put keeps the room it shows. A quicker second arrow
        // has the pager on its way again, so only the last one's wait picks a room: the first's
        // kept the room sliding out and hid the one coming in, a black window for good (#413).
        Utils.runOnMainThreadDelayed(() -> {
            update(activity);
            if (turn != arrow) return;
            settlingIn = new WeakReference<>(null);
            if (!moved && currentItem(pager) == from) PictureInPicture.liveRoomStayed(activity);
            else PictureInPicture.liveRoomSettled(activity);
        }, SETTLED_MS);
    }

    static boolean fits(int state, int taken, int room) {
        return state != HIDDEN && taken < room;
    }

    /** The window's arrows are moving {@code activity}'s window off {@code page}, the room it shows. */
    private static void noteLeaving(Activity activity, Object page) {
        if (page == null) return;
        if (leftOn.get() != activity) {
            LEFT_PAGES.clear();
            WINDOW_WIDTHS.clear();
        }
        leftOn = new WeakReference<>(activity);
        LEFT_PAGES.put(page, Boolean.TRUE);
        noteWindowWidth(activity);
    }

    private static void noteWindowWidth(Activity activity) {
        int width = activity.getWindow().getDecorView().getWidth();
        if (width > 0) WINDOW_WIDTHS.add(width);
    }

    /**
     * TikTok's LIVE window grew back into its room or closed (#554). TikTok takes its window dialog
     * down only for the room the window grows back into, so after Next LIVE and Expand the first
     * room's dialog stayed up over the new room: a transparent window with that room's last frame,
     * until Back took it down. A little after the window grows back, each room page the arrows
     * moved off loses its dialog the way that Back took it. A LIVE the window's menu muted gets
     * its sound back first (#413). Main thread only. Never throws.
     */
    public static void liveWindowLeft(Activity activity) {
        LiveWindowMenu.windowLeft();
        try {
            if (activity == null || leftOn.get() != activity || LEFT_PAGES.isEmpty()) return;
            // The window may have been resized since the last arrow. At its full size already, the
            // width it has now is one no video is smaller than.
            noteWindowWidth(activity);
            WeakReference<Activity> owner = new WeakReference<>(activity);
            int round = ++leftRound;
            for (int i = 0; i < LEFT_DIALOG_CHECKS_MS.length; i++) {
                boolean last = i == LEFT_DIALOG_CHECKS_MS.length - 1;
                Utils.runOnMainThreadDelayed(() -> takeDownLeftDialogs(owner.get(), round, last),
                        LEFT_DIALOG_CHECKS_MS[i]);
            }
        } catch (RuntimeException failure) {
            Logger.printException(() -> "LIVE window couldn't look for the rooms it moved off", failure);
        }
    }

    /**
     * The room's activity came back to the front (#413). Out of the small window, a LIVE the
     * window's menu muted gets its sound back here as well: the window leaving is reported by the
     * Picture-in-picture patch's hook, which a build with LIVE controls alone doesn't have.
     * Never throws.
     */
    static void roomResumed(Activity activity) {
        try {
            if (activity == null || Build.VERSION.SDK_INT < 24 || activity.isInPictureInPictureMode()) return;
            LiveWindowMenu.windowLeft();
        } catch (RuntimeException failure) {
            Logger.printException(() -> "LIVE window couldn't tell whether its room came back", failure);
        }
    }

    /**
     * A look once the window has grown back: takes down the window dialog of each room page the
     * arrows moved off that's still up, unless the window shows that room again or is small again.
     * The last look forgets the pages.
     */
    static void takeDownLeftDialogs(Activity activity, int round, boolean last) {
        try {
            if (round != leftRound || activity == null || leftOn.get() != activity) return;
            if (activity.isFinishing() || activity.isDestroyed()) {
                LEFT_PAGES.clear();
                return;
            }
            // Small again: the pages wait for the window to grow back once more.
            if (Build.VERSION.SDK_INT >= 24 && activity.isInPictureInPictureMode()) return;
            growRoomVideos(activity);
            // TikTok takes down the dialog of the room the window grew back into itself, so a
            // look that can't tell which room that is leaves every dialog be.
            if (dismissLeftDialogs(activity, false) && last) LEFT_PAGES.clear();
        } catch (RuntimeException failure) {
            Logger.printException(() -> "LIVE window couldn't take down a room's window dialog", failure);
        }
    }

    /**
     * The room an arrow moved the small window to shows its picture, or has had long enough to
     * (#413). TikTok shows a LIVE in the small window in a dialog that covers all of it, and only
     * the room the window opened with has one: the next room plays in the activity's own window,
     * under the last room's dialog and the last frame in it. So the dialogs of the rooms the
     * arrows moved off come down, as they do once the window has grown back. With the picture
     * seen, that of a room the arrows came back to goes too, since what was seen is under it.
     * Main thread only. Never throws.
     */
    public static void nextRoomShown(Activity activity, boolean pictureSeen) {
        dismissLeftDialogs(activity, pictureSeen);
    }

    /** Whether a room page the arrows moved off still has its window dialog up. Never throws. */
    public static boolean leftDialogUp(Activity activity) {
        try {
            if (activity == null || leftOn.get() != activity) return false;
            for (Object page : new ArrayList<>(LEFT_PAGES.keySet())) {
                if (dialogUp(LiveUnseenRoomBar.liveWindowDialog(page))) return true;
            }
        } catch (RuntimeException failure) {
            Logger.printException(() -> "LIVE window couldn't look for a room's window dialog", failure);
        }
        return false;
    }

    private static boolean dialogUp(Object dialog) {
        return dialog != null && (Boolean.TRUE.equals(Reflect.invoke(dialog, "isShowing"))
                || Boolean.TRUE.equals(Reflect.invoke(dialog, "isAdded")));
    }

    /**
     * Takes down the window dialog of each room page the arrows moved off that's still up, but for
     * the room shown now unless {@code shownToo}. TikTok's page forgets a dialog it takes down
     * itself and only then makes another, so the page forgets this one as well. False when it
     * can't tell which room is shown and has to spare that one, and then every dialog stays.
     * Never throws.
     */
    private static boolean dismissLeftDialogs(Activity activity, boolean shownToo) {
        try {
            if (activity == null || leftOn.get() != activity) return false;
            Object current = LiveRecordChip.currentPipPage(activity);
            String shown = LiveRecordChip.roomKey(LiveRecordChip.roomOf(current));
            if (shown == null && !shownToo) return false;
            int taken = 0;
            for (Object page : new ArrayList<>(LEFT_PAGES.keySet())) {
                if (page == null) continue;
                if (!shownToo && (page == current
                        || shown.equals(LiveRecordChip.roomKey(LiveRecordChip.roomOf(page))))) continue;
                Object dialog = LiveUnseenRoomBar.liveWindowDialog(page);
                if (!dialogUp(dialog)) continue;
                Reflect.invoke(dialog, "dismissAllowingStateLoss");
                LiveUnseenRoomBar.forgetLiveWindowDialog(page);
                taken++;
            }
            if (taken > 0) {
                int count = taken;
                int pages = LEFT_PAGES.size();
                Logger.printDebug(() -> "LIVE window took down " + count + " window dialog(s) left up by the "
                        + pages + " room(s) its arrows moved off");
            }
            return true;
        } catch (RuntimeException failure) {
            Logger.printException(() -> "LIVE window couldn't take down a room's window dialog", failure);
            return false;
        }
    }

    /**
     * Gives each room the arrows opened in the small window its full size once the window has grown
     * back (#413). TikTok sizes a guest or co-host room's video from the screen's width, which was
     * the window's while the room loaded, and it leaves the size alone in the window and after it,
     * so the room showed at 495x880 px in a corner of a black screen. A video whose layout is as
     * wide as the window was, in a box that's wider now, takes the box's width and keeps its shape
     * and its place from the top, which is what the same sum gives at full size.
     */
    private static void growRoomVideos(Activity activity) {
        int grown = 0;
        for (View video : PictureInPicture.everyVideo(activity.getWindow().getDecorView())) {
            ViewGroup.LayoutParams params = video.getLayoutParams();
            if (params == null || params.width <= 0 || params.height <= 0) continue;
            if (!(video.getParent() instanceof View) || !windowWide(params.width)) continue;
            int room = ((View) video.getParent()).getWidth();
            if (room <= params.width * 1.2f) continue;
            params.height = Math.round(params.height * (float) room / params.width);
            params.width = room;
            video.setLayoutParams(params);
            grown++;
        }
        if (grown == 0) return;
        int count = grown;
        Logger.printDebug(() -> "LIVE window gave " + count + " room(s) loaded in it their full size, from "
                + WINDOW_WIDTHS + " px wide");
    }

    private static boolean windowWide(int width) {
        for (int window : WINDOW_WIDTHS) {
            if (Math.abs(window - width) <= 2) return true;
        }
        return false;
    }

    /** The activity went away, and with it the window TikTok set its buttons on. */
    static void forget(Activity activity) {
        PictureInPicture.liveWindowGone(activity);
        if (activity != null && leftOn.get() == activity) {
            LEFT_PAGES.clear();
            WINDOW_WIDTHS.clear();
            leftOn = new WeakReference<>(null);
        }
        if (activity != theirsOn.get()) return;
        theirs = Collections.emptyList();
        theirsOn = new WeakReference<>(null);
        shown = HIDDEN;
        shownRooms = NO_ARROWS;
        shownShare = false;
        shownMenu = false;
        shownRoom = 0;
        previousInMenu = false;
        previousBack = false;
    }

    /**
     * How many buttons the window shows: as many as Android allows, whatever the window's size
     * (#413). Two in a narrow window moved Previous LIVE into the menu, which read as Previous
     * going missing, and making the window bigger didn't always bring it back. A tap on a narrow
     * window has Android grow it to fit three; it grows upright, since the window was asked for
     * its own shape as it opened ({@link PictureInPicture}'s settleShape), and one that still
     * turns sideways is turned upright again.
     */
    @RequiresApi(26)
    private static int room(Activity activity) {
        if (activity == null) return ROOM;
        try {
            return activity.getMaxNumPictureInPictureActions();
        } catch (RuntimeException unknown) {
            return ROOM;
        }
    }

    /** The button for {@code state}: Record, Stop, or a dimmed one while the last one saves. */
    @RequiresApi(26)
    static RemoteAction button(Context context, int state) {
        PendingIntent pending = recordIntent(context);
        String title;
        String description;
        if (state == STOP) {
            title = L10n.t("Stop");
            description = L10n.t("Stop recording this LIVE");
        } else if (state == SAVING) {
            title = L10n.t("Saving the recording");
            description = title;
        } else {
            title = L10n.t("Record");
            description = L10n.t("Record this LIVE from now");
        }
        RemoteAction action = new RemoteAction(icon(state, Color.WHITE), title, description, pending);
        action.setEnabled(state != SAVING);
        return action;
    }

    /** What the window's Record or Stop sends, which only it and the share sheet's carry. */
    private static PendingIntent recordIntent(Context context) {
        Intent intent = new Intent(ACTION).setPackage(context.getPackageName()).putExtra(EXTRA_TOKEN, TOKEN);
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** A dot to record and a square to stop, white like the window's other buttons, red in the sheet. */
    private static Icon icon(int state, int color) {
        Bitmap bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        float middle = ICON_PX / 2f;
        if (state == STOP) {
            float half = ICON_PX * 0.23f;
            canvas.drawRoundRect(new RectF(middle - half, middle - half, middle + half, middle + half),
                    ICON_PX * 0.04f, ICON_PX * 0.04f, paint);
        } else {
            canvas.drawCircle(middle, middle, ICON_PX * 0.3f, paint);
        }
        return Icon.createWithBitmap(bitmap);
    }

    /**
     * Three white dots in a row, the menu's button, drawn like Record's dot. A video's small
     * window uses it too.
     */
    public static Icon menuIcon() {
        return menuIcon(false);
    }

    /**
     * The menu's three dots. While a recording runs or saves they're cut out of a disc, Record's
     * dot grown to fill the button (#413): Android paints every button in the window white, so
     * red dots looked just like the idle ones there and only a shape is left to say so. The disc
     * is TikTok's red wherever its color is kept.
     */
    static Icon menuIcon(boolean recording) {
        Bitmap bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float middle = ICON_PX / 2f;
        if (recording) {
            paint.setColor(SHEET_RED);
            canvas.drawCircle(middle, middle, ICON_PX * 0.44f, paint);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        } else {
            paint.setColor(Color.WHITE);
        }
        float gap = ICON_PX * 0.25f;
        for (int dot = -1; dot <= 1; dot++) {
            canvas.drawCircle(middle + dot * gap, middle, ICON_PX * 0.08f, paint);
        }
        return Icon.createWithBitmap(bitmap);
    }

    static boolean fromTheButton(Intent intent) {
        try {
            if (intent == null) return false;
            String action = intent.getAction();
            return (ACTION.equals(action) || ACTION_PREVIOUS.equals(action) || ACTION_NEXT.equals(action)
                    || ACTION_SHARE.equals(action))
                    && TOKEN.equals(intent.getStringExtra(EXTRA_TOKEN));
        } catch (RuntimeException unreadable) {
            // Another app's extras can name a class this process can't unparcel.
            return false;
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private static void listen(Context context) {
        if (receiver != null) return;
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context received, Intent intent) {
                if (!fromTheButton(intent)) return;
                String action = intent.getAction();
                if (ACTION_PREVIOUS.equals(action)) Utils.runOnMainThread(() -> onMove(-1));
                else if (ACTION_NEXT.equals(action)) Utils.runOnMainThread(() -> onMove(1));
                else if (ACTION_SHARE.equals(action)) Utils.runOnMainThread(LivePipRecord::onShare);
                else Utils.runOnMainThread(LiveRecordChip::onPipButton);
            }
        };
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        IntentFilter filter = new IntentFilter(ACTION);
        filter.addAction(ACTION_PREVIOUS);
        filter.addAction(ACTION_NEXT);
        filter.addAction(ACTION_SHARE);
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.registerReceiver(receiver, filter);
        }
    }
}
