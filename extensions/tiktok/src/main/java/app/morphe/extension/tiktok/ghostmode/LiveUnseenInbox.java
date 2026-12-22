/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.ghostmode;

import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.DiagnosticCategory;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;

/**
 * A LIVE opened from the LIVE row at the top of the Inbox while Watch LIVEs unseen is on (#620).
 *
 * <p>The Inbox opens a LIVE with what its row already holds: the room, and the stream the row's
 * notice carried. Under one of TikTok's experiments it also starts that stream in a player of its
 * own, over the Inbox, and hands that player to the room page as the page comes up. The page
 * starts see-through and takes the player over on its first drawn frame; when it hasn't after
 * five seconds, the Inbox stops the player and takes it away. A profile opens the room with no
 * handover at all, and that is the route that plays a hidden room. So for a room Ghost mode hides,
 * the Inbox opens it the way a profile does, and the room page plays the stream itself. Nothing
 * more goes out: the room enter is still held.
 *
 * <p>Each such open writes one line to the diagnostics: whether TikTok asked for the handover,
 * whether the room came with a stream of its own, and where the Inbox had the row from. No ids.
 */
public final class LiveUnseenInbox {
    static final String HANDOVER = "inbox LIVE handover";
    /** TikTok's key for where the Inbox had its LIVE row from, in the enter's log fields. */
    static final String ROW_SOURCE = "skylight_data_from";

    private LiveUnseenInbox() {
    }

    /**
     * Called by the Inbox as it opens a LIVE from its LIVE row, with the room's enter config and
     * whether TikTok's handover experiment asks to hand the Inbox's player to the room (1) or not
     * (0). Returns 0 for a room Ghost mode hides, and {@code asked} for one the eye was tapped in,
     * with the switch off, or when the config can't be read.
     */
    public static int handover(Object config, int asked, Object notice) {
        LiveUnseenRoomBar.forgetOpenedHost(null);
        if (!LiveUnseen.enabled()) return asked;
        String room;
        String stream;
        String source;
        try {
            room = idText(Reflect.readField(Reflect.readField(config, "mRoomsData"), "roomId"));
            if (LiveUnseen.revealed(room) || LiveUnseenRoomBar.isEnterConfigExcluded(config, room)) return asked;
            stream = streamOf(config, room);
            source = sourceOf(config);
        } catch (Throwable unreadable) {
            HookStatus.threw(LiveUnseen.HOOK_FAMILY, HANDOVER, unreadable);
            return asked;
        }
        HookStatus.bound(LiveUnseen.HOOK_FAMILY, HANDOVER);
        try {
            LiveUnseenRoomBar.noteInboxHost(room, config, notice);
        } catch (RuntimeException | LinkageError unreadable) {
            HookStatus.threw(LiveUnseen.HOOK_FAMILY, "Inbox LIVE host", unreadable);
        }
        Logger.diagnosticInfo(DiagnosticCategory.OTHER, "GhostMode",
                () -> "Ghost mode opened a LIVE from the Inbox the way a profile opens it (TikTok's player handover "
                        + (asked != 0 ? "was asked for" : "wasn't asked for") + "). The room came with "
                        + stream + ", and the Inbox had its row from " + source + ".");
        return 0;
    }

    /** Whether the config carries a stream to play before any enter, and whose. */
    static String streamOf(Object config, String room) {
        Object data = Reflect.readField(config, "mStreamData");
        if (blank(Reflect.readField(data, "pullStreamData")) && blank(Reflect.readField(data, "pullStreamUrl"))) {
            return "no stream";
        }
        String streamRoom = idText(Reflect.readField(data, "streamRoomId"));
        if (streamRoom == null || room == null) return "a stream for no named room";
        return streamRoom.equals(room) ? "its own stream" : "another room's stream";
    }

    /** Where the Inbox had its row from, in words of our own rather than TikTok's value. */
    static String sourceOf(Object config) {
        Object fields = Reflect.readField(Reflect.readField(config, "mLogData"), "logMap");
        Object source = fields instanceof Map ? ((Map<?, ?>) fields).get(ROW_SOURCE) : null;
        if ("preload".equals(source)) return "a preload";
        if ("disk_cache".equals(source)) return "the phone's cache";
        if ("request".equals(source)) return "a fresh request";
        return "an unknown source";
    }

    private static boolean blank(Object text) {
        return !(text instanceof String) || ((String) text).isEmpty();
    }

    /** A room id as the rest of Watch LIVEs unseen keys it, or null for none. */
    private static String idText(Object id) {
        if (!(id instanceof Number)) return null;
        long value = ((Number) id).longValue();
        return value == 0 ? null : String.valueOf(value);
    }
}
