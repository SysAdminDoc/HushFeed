/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.content.Context;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.blockauthor.CurrentVideoAuthor;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.ExternalDownloader;
import app.morphe.extension.tiktok.download.OriginalPhotos;
import app.morphe.extension.tiktok.playback.PictureInPicture;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.share.ShareUrlSanitizer;
import app.morphe.extension.tiktok.wellbeing.SessionPlaybackHold;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What the menu a LIVE's small window opens holds, and what each of its rows does (#413). The
 * window plays on while it's open, so it saves going back to full screen for the things TikTok's
 * own share sheet there holds: the room's stream qualities (a tap switches the playing stream,
 * the way TikTok's picker ends up doing), Record or Stop, the host's username, Share, and the
 * quality recordings are saved at. Nothing goes to TikTok: the switch is the player's own, and
 * the rest stays on the phone. A video's small window opens the same menu with its own rows
 * ({@link #feedRows}). Main thread only.
 */
final class LiveWindowMenu {
    private LiveWindowMenu() {
    }

    static final int HEADER = 0;
    static final int QUALITY = 1;
    static final int RECORD = 2;
    static final int COPY = 3;
    static final int SHARE = 4;
    static final int RECORD_QUALITY = 5;
    /** A video's small window's rows, each on the video playing there when it's tapped. */
    static final int SAVE = 6;
    static final int COPY_POST = 7;
    static final int SHARE_POST = 8;
    static final int PREVIOUS = 9;

    /** TikTok's own quality keys, best first, for a room whose quality list can't be read. */
    private static final String[] KEYS = {"origin", "uhd", "hd", "sd", "ld"};

    /** The player the tests hand in, in place of TikTok's. */
    static Object playerForTests;

    /** One line of the menu: a section's heading, or a row a tap acts on. */
    static final class Row {
        final int kind;
        final String label;
        /** Shown after the label in grey, or null. */
        final String detail;
        /** The quality key, the setting's value, the username or the link the row acts on. */
        final String value;
        final boolean current;
        final boolean enabled;

        Row(int kind, String label, String detail, String value, boolean current, boolean enabled) {
            this.kind = kind;
            this.label = label;
            this.detail = detail;
            this.value = value;
            this.current = current;
            this.enabled = enabled;
        }

        /** The row as the tests read it: its label, its detail, and a mark on the current one. */
        @Override public String toString() {
            return (kind == HEADER ? "# " : "") + label + (detail == null ? "" : " " + detail) + (current ? " *" : "");
        }
    }

    /**
     * The menu for {@code room} with the recording in {@code state}. Stream quality first, while
     * the room has a player to switch: the qualities its stream offers, the one {@code playing}
     * marked. Then Record or Stop (only while the room can be recorded from its stream), Copy
     * username and Share (only when the room names its host), and last the recording quality,
     * the setting's own choices with the saved one marked.
     */
    static List<Row> rows(Object room, int state, boolean canSwitch, String playing) {
        List<Row> rows = new ArrayList<>();
        if (room == null) return rows;
        List<String[]> qualities = canSwitch ? qualities(room) : new ArrayList<>();
        if (!qualities.isEmpty()) {
            rows.add(new Row(HEADER, L10n.t("Stream quality"), null, null, false, false));
            for (String[] quality : qualities) {
                rows.add(new Row(QUALITY, quality[1], null, quality[0], quality[0].equals(playing), true));
            }
        }
        boolean records = state != LivePipRecord.HIDDEN;
        if (records) rows.add(recordRow(state));
        String username = Reflect.string(Reflect.readField(room, "owner"), "getUsername", "username");
        if (username != null && !username.isEmpty()) {
            rows.add(new Row(COPY, L10n.t("Copy username"), "@" + username, username, false, true));
        }
        String link = LivePipRecord.liveLink(room);
        if (link != null) rows.add(new Row(SHARE, L10n.t("Share"), null, link, false, true));
        if (records) {
            rows.add(new Row(HEADER, L10n.t("Recording quality"), null, null, false, false));
            int saved = LiveRecordQuality.indexOf(Settings.LIVE_RECORD_QUALITY.get());
            for (int i = 0; i < LiveRecordQuality.VALUES.length; i++) {
                rows.add(new Row(RECORD_QUALITY, L10n.t(LiveRecordQuality.LABELS[i]), null,
                        LiveRecordQuality.VALUES[i], i == saved, true));
            }
        }
        return rows;
    }

    /**
     * The menu for a video's small window: Save video (with Hushfeed's downloads in the build),
     * Copy username, Share, and Previous when the menu button took its place. The rows name no
     * video, since the window can move on while the menu is up; each acts on the video playing
     * there when it's tapped.
     */
    static List<Row> feedRows(boolean canSave, boolean previous) {
        List<Row> rows = new ArrayList<>();
        if (canSave) rows.add(new Row(SAVE, L10n.t("Save video"), null, null, false, true));
        rows.add(new Row(COPY_POST, L10n.t("Copy username"), null, null, false, true));
        rows.add(new Row(SHARE_POST, L10n.t("Share"), null, null, false, true));
        if (previous) rows.add(new Row(PREVIOUS, L10n.t("Previous video"), null, null, false, true));
        return rows;
    }

    /**
     * The video playing in a video's small window now: the one its player has, else the one the
     * player last named. Read as a row is tapped rather than as the menu opens, so a window that
     * moved on in between gets the video it shows.
     */
    static Object windowPost() {
        Object post = SessionPlaybackHold.currentPlayingAweme();
        return post != null ? post : CurrentVideoAuthor.getAweme();
    }

    private static Row recordRow(int state) {
        if (state == LivePipRecord.STOP) return new Row(RECORD, L10n.t("Stop"), null, null, false, true);
        if (state == LivePipRecord.SAVING) {
            return new Row(RECORD, L10n.t("Saving the recording"), null, null, false, false);
        }
        return new Row(RECORD, L10n.t("Record"), null, null, false, true);
    }

    /**
     * The qualities {@code room}'s stream offers as {key, name}, in the order TikTok's picker
     * lists them, with TikTok's own names: the room's quality list, kept to the keys its stream
     * data carries, or those keys alone when the list can't be read. Audio only comes last while
     * that switch is on and the stream has it, as in TikTok's picker.
     */
    static List<String[]> qualities(Object room) {
        List<String[]> qualities = new ArrayList<>();
        String data = LiveRoomStream.streamData(room);
        Set<String> seen = new HashSet<>();
        Object options = read(room, "streamUrl", "liveCoreSDKData", "pullData", "options");
        Object list = Reflect.readField(options, "qualityList");
        if (list instanceof List) {
            for (Object quality : (List<?>) list) {
                Object key = Reflect.readField(quality, "sdkKey");
                if (!(key instanceof String) || ((String) key).isEmpty() || LiveAudioOnly.KEY.equals(key)) continue;
                if (data != null && !LiveControls.streamHas(data, (String) key)) continue;
                if (!seen.add((String) key)) continue;
                Object name = Reflect.readField(quality, "name");
                qualities.add(new String[]{(String) key, label((String) key, name instanceof String ? (String) name : null)});
            }
        }
        if (qualities.isEmpty()) {
            for (String key : KEYS) {
                if (LiveControls.streamHas(data, key)) qualities.add(new String[]{key, label(key, null)});
            }
        }
        if (!qualities.isEmpty() && LiveAudioOnly.enabled() && LiveControls.streamHas(data, LiveAudioOnly.KEY)) {
            qualities.add(new String[]{LiveAudioOnly.KEY, L10n.t("Audio only")});
        }
        return qualities;
    }

    /** TikTok's name for a quality, else Hushfeed's for its key, else the key. */
    static String label(String key, String tiktokName) {
        if (tiktokName != null && !tiktokName.trim().isEmpty()) return tiktokName.trim();
        for (int i = 1; i < LiveControls.START_QUALITY_VALUES.length; i++) {
            if (LiveControls.START_QUALITY_VALUES[i].equals(key)) return L10n.t(LiveControls.START_QUALITY_LABELS[i]);
        }
        return key;
    }

    private static Object read(Object from, String... fields) {
        Object value = from;
        for (String field : fields) value = Reflect.readField(value, field);
        return value;
    }

    /** TikTok's current LIVE player, or null when there's none or the patch couldn't reach it. */
    static Object player() {
        if (playerForTests != null) return playerForTests;
        try {
            return LiveRoomInfo.nativePlayer();
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not reach the LIVE player", failure);
            return null;
        }
    }

    /** The quality key {@code player} plays now, or null. */
    static String playing(Object player) {
        Object current = Reflect.invoke(player, "getCurrentResolution");
        return current instanceof String ? (String) current : null;
    }

    /**
     * Switches the playing stream to {@code key} through the player, the call TikTok's quality
     * picker ends on, and notes it as a pick in {@code room}, so a kept quality and the recording
     * at the quality being watched follow it. False when there's no player or it refused.
     */
    static boolean switchQuality(Object room, String key) {
        Object player = player();
        if (player == null || key == null) return false;
        try {
            Method change = player.getClass().getMethod("switchResolution", String.class);
            change.setAccessible(true);
            change.invoke(player, key);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not switch the LIVE to " + key, failure);
            return false;
        }
        Logger.printDebug(() -> "LIVE window menu: switched the stream to " + key);
        LiveAudioOnly.pickingIn(room);
        LiveControls.noteLiveQualityPick(key);
        return true;
    }

    /** What a tap on {@code row} does. Headings and a dimmed row do nothing. */
    static void act(Context context, Object room, Row row) {
        if (row == null || !row.enabled) return;
        switch (row.kind) {
            case QUALITY:
                if (switchQuality(room, row.value)) {
                    Utils.showToastShort(L10n.f("Switched to %1$s", row.label));
                } else {
                    Utils.showToastShort(L10n.t("Couldn't change the quality. Reopen the LIVE."));
                }
                break;
            case RECORD:
                LiveRecordChip.onPipButton();
                break;
            case COPY:
                copy(context, row.value);
                break;
            case SHARE:
                share(context, row.value);
                break;
            case RECORD_QUALITY:
                Settings.LIVE_RECORD_QUALITY.save(row.value);
                Utils.showToastShort(L10n.f("Recording quality: %1$s", row.label));
                break;
            case SAVE:
                // The save button's own save, so a tap is never one that did nothing: it says
                // where the video goes, or why it can't.
                OriginalPhotos.startFromWindow(windowPost(), context);
                break;
            case COPY_POST: {
                Object author = Reflect.property(windowPost(), "getAuthor", "author");
                String username = Reflect.string(author, "getUniqueId", "uniqueId");
                if (username == null || username.isEmpty()) {
                    noVideo("copy");
                    break;
                }
                copy(context, username);
                break;
            }
            case SHARE_POST: {
                Object post = windowPost();
                String link = post == null ? null : ExternalDownloader.shareUrl(post);
                if (link == null) {
                    noVideo("share");
                    break;
                }
                // The way a shared link goes everywhere else: Clean up shared links and the
                // chosen website apply here too.
                share(context, ShareUrlSanitizer.rewriteShareUrl(link));
                break;
            }
            case PREVIOUS:
                PictureInPicture.previousFromMenu();
                break;
            default:
                break;
        }
    }

    private static void copy(Context context, String username) {
        try {
            Utils.setClipboard(context, "Username", username);
            Utils.showToastShort(L10n.t("Username copied"));
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not copy the username from the small window", failure);
        }
    }

    private static void share(Context context, String link) {
        try {
            context.startActivity(LivePipRecord.shareSheet(context, link, LivePipRecord.HIDDEN));
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not open the share sheet for the small window", failure);
        }
    }

    private static void noVideo(String action) {
        Logger.printInfo(() -> "Video window menu: no video in the window to " + action);
        Utils.showToastShort(L10n.t("No video selected. Open a video first."));
    }
}
