/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.feed.ExactCounts;

/**
 * Whole supporter scores in the LIVE sheets TikTok draws as web pages (#552): Viewer rankings and
 * a battle's contributors. Such a page asks TikTok's server for its own list through the LIVE
 * fetch bridge, so nothing the app's Java code formats or decodes is on its way. What the page
 * gets passes here first, as the server's own JSON. Viewer rankings opens with
 * a list a worker fetched for it beforehand, and that one comes by {@link #prefetched}.
 *
 * <p>Two things cut a score there. A battle's answer carries the high score rule
 * (normal_control_applied) the page applies itself, which turns a big score into 1M+ although the
 * whole one sits beside the rule. And a ranking row carries a text to show (gap_description, 100+)
 * next to the row's own score. The rule is cleared, and the text becomes the row's score. Where a
 * row's score is cut too, the room's header still has the whole one for the same viewer, from
 * RoomUserSeqMessage, and that is used in the same room's viewer ranking.
 *
 * <p>Only what is shown changes. A battle's hidden scores (the Enigma and smoke power-ups) are
 * marked by other fields and stay hidden.
 */
public final class LivePageScores {
    static final String HOOK_FAMILY = "LIVE page scores";
    static final String VIEWERS_MESSAGE = "com.bytedance.android.livesdk.model.message.RoomUserSeqMessage";
    /** Viewer rankings' list. Its scores are the room's, the same ones the header shows. */
    private static final String VIEWER_RANKING = "/ranklist/online_audience";
    /** The viewer's own block. Its gap_description is a sentence about the next place up. */
    private static final String OWN_ROW = "self_info";
    /** What a list with scores of either kind has, by TikTok's names. */
    private static final String[] SCORE_LISTS = {"ranks", "normal_control_applied", "normalControlApplied",
            "fuzzy_display_config", "fuzzyDisplayConfig"};
    private static final int DEEPEST = 32;
    private static final int HEADER_LIMIT = 200;

    /** 100+, 1K+, 1M+ or 1.2M. A plain number isn't one: nothing says it was cut. */
    private static final Pattern CUT = Pattern.compile("([0-9]{1,9})(?:[.,]([0-9]{1,2}))? ?([KMBkmb]?)([+]?)");

    // The viewers and scores of the room whose header came last. Guarded by the map itself.
    private static final Map<String, Long> HEADER = new HashMap<>();
    private static String headerRoom = "";

    private LivePageScores() {
    }

    /** Whether either switch asks for a supporter's whole score. */
    private static boolean on() {
        return ExactCounts.supporterScore(1) != null;
    }

    /** Called with each answer a LIVE page's own request got, before it is read. */
    public static byte[] body(String url, byte[] body) {
        try {
            if (body == null || url == null || !url.contains("/webcast/") || !on() || !isJson(body)) return body;
            String text = new String(body, StandardCharsets.UTF_8);
            if (!text.contains("score") && !text.contains("normal_control_applied")) return body;
            JSONObject answer = new JSONObject(text);
            return edit(url, answer) ? answer.toString().getBytes(StandardCharsets.UTF_8) : body;
        } catch (Throwable failure) {
            HookStatus.threw(HOOK_FAMILY, "page answer", failure);
            return body;
        }
    }

    /** The same for an answer that came as protobuf, once TikTok has made JSON of it. */
    public static void json(String url, Object answer) {
        try {
            if (!(answer instanceof JSONObject) || url == null || !url.contains("/webcast/") || !on()) return;
            edit(url, (JSONObject) answer);
        } catch (Throwable failure) {
            HookStatus.threw(HOOK_FAMILY, "page answer", failure);
        }
    }

    /**
     * The same for what a page's list was fetched as before the page opened. TikTok's prefetch
     * worker hands it over as maps and lists, which keep their types here: only the values the
     * walk changed are written back.
     */
    public static void prefetched(Map<?, ?> saved) {
        try {
            if (saved == null || !on() || !hasScores(saved, 0)) return;
            JSONObject answer = new JSONObject(saved);
            if (edit("prefetched", answer)) writeBack(answer, saved);
        } catch (Throwable failure) {
            HookStatus.threw(HOOK_FAMILY, "prefetched list", failure);
        }
    }

    /** Whether a ranking's rows or a battle's score rule are in there. Other pages' data is left alone. */
    private static boolean hasScores(Object node, int depth) {
        if (depth > 8) return false;
        if (node instanceof Map) {
            for (String name : SCORE_LISTS) {
                if (((Map<?, ?>) node).containsKey(name)) return true;
            }
            for (Object value : ((Map<?, ?>) node).values()) {
                if (hasScores(value, depth + 1)) return true;
            }
        } else if (node instanceof List) {
            for (Object item : (List<?>) node) {
                if (hasScores(item, depth + 1)) return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static void writeBack(Object edited, Object saved) {
        if (edited instanceof JSONObject && saved instanceof Map) {
            for (Map.Entry<String, Object> entry : ((Map<String, Object>) saved).entrySet()) {
                Object value = ((JSONObject) edited).opt(entry.getKey());
                if (value instanceof JSONObject || value instanceof JSONArray) writeBack(value, entry.getValue());
                else if (value != null && value != JSONObject.NULL && !value.equals(entry.getValue())) entry.setValue(value);
            }
        } else if (edited instanceof JSONArray && saved instanceof List) {
            for (int i = 0; i < ((List<?>) saved).size(); i++) {
                writeBack(((JSONArray) edited).opt(i), ((List<?>) saved).get(i));
            }
        }
    }

    /** Keeps the whole scores a room's header came with, for a ranking row that has none. */
    static void header(Object message) {
        if (!on()) return;
        Object viewers = Reflect.readField(message, "mContributors");
        String room = LiveMentions.roomOf(message);
        if (!(viewers instanceof List) || room.isEmpty()) return;
        synchronized (HEADER) {
            // A viewer who left the header keeps the last score it had there.
            if (!room.equals(headerRoom) || HEADER.size() > HEADER_LIMIT) HEADER.clear();
            headerRoom = room;
            for (Object viewer : new ArrayList<>((List<?>) viewers)) {
                String id = LiveMentions.userId(Reflect.readField(viewer, "mUser"));
                Object score = Reflect.readField(viewer, "mScore");
                if (id != null && score instanceof Long && (Long) score > 0) HEADER.put(id, (Long) score);
            }
        }
    }

    static void clearForTests() {
        synchronized (HEADER) {
            HEADER.clear();
            headerRoom = "";
        }
    }

    private static boolean isJson(byte[] body) {
        for (byte b : body) {
            if (b != ' ' && b != '\n' && b != '\r' && b != '\t') return b == '{';
        }
        return false;
    }

    private static boolean edit(String url, JSONObject answer) throws JSONException {
        HookStatus.bound(HOOK_FAMILY, "page answer");
        Pass pass = new Pass(LiveControls.exactBattleScores(), header(url));
        pass.object(answer, 0);
        if (pass.rules > 0) HookStatus.bound(HOOK_FAMILY, "battle score rule");
        if (pass.rows > 0) HookStatus.bound(HOOK_FAMILY, "row score");
        if (pass.fromHeader > 0) HookStatus.bound(HOOK_FAMILY, "row score from the header");
        if (pass.rules + pass.rows + pass.left.size() > 0) {
            Logger.printDebug(() -> "LIVE page scores: " + Uri.parse(url).getPath() + ", rules cleared " + pass.rules
                    + ", rows " + pass.rows + ", from the header " + pass.fromHeader + ", left " + pass.left);
        }
        return pass.rules + pass.rows > 0;
    }

    /** The header's scores when {@code url} asks for the ranking of the room they belong to. */
    private static Map<String, Long> header(String url) {
        if (!url.contains(VIEWER_RANKING)) return Collections.emptyMap();
        String room = Uri.parse(url).getQueryParameter("room_id");
        synchronized (HEADER) {
            return headerRoom.isEmpty() || !headerRoom.equals(room) ? Collections.emptyMap() : new HashMap<>(HEADER);
        }
    }

    /** One walk through an answer, and what it changed. */
    private static final class Pass {
        final boolean battleRule;
        final Map<String, Long> header;
        int rules;
        int rows;
        int fromHeader;
        /** The names of the cut texts nothing better was found for. No values and no people. */
        final List<String> left = new ArrayList<>();

        Pass(boolean battleRule, Map<String, Long> header) {
            this.battleRule = battleRule;
            this.header = header;
        }

        void object(JSONObject node, int depth) throws JSONException {
            if (depth > DEEPEST) return;
            if (battleRule) clearRule(node);
            // The names first, since a text is replaced while going through them.
            List<String> names = new ArrayList<>();
            for (Iterator<String> all = node.keys(); all.hasNext(); ) names.add(all.next());
            for (String name : names) {
                Object value = node.opt(name);
                if (value instanceof JSONObject) {
                    if (!OWN_ROW.equals(name)) object((JSONObject) value, depth + 1);
                } else if (value instanceof JSONArray) {
                    array((JSONArray) value, depth + 1);
                } else if (value instanceof String && showsScore(name)) {
                    text(node, name, (String) value);
                }
            }
        }

        private void array(JSONArray items, int depth) throws JSONException {
            if (depth > DEEPEST) return;
            for (int i = 0; i < items.length(); i++) {
                Object item = items.opt(i);
                if (item instanceof JSONObject) object((JSONObject) item, depth + 1);
                else if (item instanceof JSONArray) array((JSONArray) item, depth + 1);
            }
        }

        /**
         * TikTok's high score rule, in both forms a battle's answer has it: the flag the pages
         * read now, and the older block with the text to show from a threshold on. The older
         * block's diff_threshold belongs to a power-up and stays.
         */
        private void clearRule(JSONObject node) throws JSONException {
            for (String name : new String[] {"normal_control_applied", "normalControlApplied"}) {
                Object applied = node.opt(name);
                if (Boolean.TRUE.equals(applied) || number(applied) > 0) {
                    node.put(name, false);
                    rules++;
                }
            }
            for (String name : new String[] {"fuzzy_display_config", "fuzzyDisplayConfig"}) {
                JSONObject config = node.optJSONObject(name);
                long threshold = config == null ? 0 : number(config.opt("threshold"));
                if (threshold > 0 && threshold < Integer.MAX_VALUE) {
                    config.put("threshold", Integer.MAX_VALUE);
                    rules++;
                }
            }
        }

        private void text(JSONObject row, String name, String shown) throws JSONException {
            long[] range = range(shown);
            if (range == null) return;
            long score = number(row.opt("score"));
            String whole = null;
            if (score > range[0] && score < range[1]) {
                whole = ExactCounts.supporterScore(score);
            } else if (score <= range[0]) {
                // The row's score is no more than its text says, so it was cut as well.
                Long known = header.get(viewer(row));
                if (known != null && known > range[0] && known < range[1]) {
                    whole = ExactCounts.supporterScore(known);
                    if (whole != null) fromHeader++;
                }
            }
            if (whole != null) {
                row.put(name, whole);
                rows++;
            } else if (left.size() < 8 && !left.contains(name)) {
                left.add(name);
            }
        }
    }

    /** Whether a text of this name says what its row scored. */
    private static boolean showsScore(String name) {
        return "gap_description".equals(name) || "gapDescription".equals(name)
                || name.toLowerCase(Locale.ROOT).contains("score");
    }

    /** The numbers a cut text can stand for, between the two given ones, or null when it isn't one. */
    static long[] range(String shown) {
        Matcher cut = CUT.matcher(shown.trim());
        if (!cut.matches()) return null;
        String unit = cut.group(3).toUpperCase(Locale.ROOT);
        String fraction = cut.group(2);
        boolean open = !cut.group(4).isEmpty();
        if (unit.isEmpty() && (!open || fraction != null)) return null;
        long step = "K".equals(unit) ? 1_000L : "M".equals(unit) ? 1_000_000L : "B".equals(unit) ? 1_000_000_000L : 1;
        long floor = Long.parseLong(cut.group(1)) * step;
        if (fraction != null) {
            for (int i = 0; i < fraction.length(); i++) step /= 10;
            floor += Long.parseLong(fraction) * step;
        }
        // 1M+ is more than a million. 1.2M may be rounded either way.
        return open ? new long[] {floor, Long.MAX_VALUE} : new long[] {floor - step, floor + step};
    }

    /** A whole number, sent as one or as a text of digits, or 0. */
    private static long number(Object value) {
        if (value instanceof Number) return ((Number) value).longValue();
        if (!(value instanceof String) || !((String) value).matches("[0-9]{1,18}")) return 0;
        return Long.parseLong((String) value);
    }

    /** The row's viewer, by the ID the header's scores are kept under. */
    private static String viewer(JSONObject row) {
        for (String name : new String[] {"user", "rank_user", "rankUser"}) {
            JSONObject user = row.optJSONObject(name);
            if (user == null) continue;
            for (String id : new String[] {"id_str", "idStr", "id"}) {
                Object value = user.opt(id);
                if (value instanceof String && !((String) value).isEmpty()) return (String) value;
                if (value instanceof Long || value instanceof Integer) return String.valueOf(value);
            }
        }
        return null;
    }
}
