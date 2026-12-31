/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.follow;

import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import org.json.JSONObject;

import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.blockauthor.Reflect;

/**
 * What TikTok answered the last follow, like, comment and sign-in step, in plain words, in the
 * exported report.
 *
 * <p>A follow TikTok takes and then undoes looks on screen like one that worked, and so does a
 * like it drops later (#579, Discussion 553). The answers are read for the refusal notices
 * whether or not diagnostics logging is on, so the last of each is kept here as a few short
 * strings, with whether Hushfeed was paused at the time. Whether TikTok kept a follow is only
 * known from a later profile read of the same account, which the follow probe makes while
 * logging is on. A sign-in step TikTok turns down says why only in its answer (error 7, "maximum
 * number of attempts", on a code it won't send, #455), so the last refusal is kept apart from
 * the last answer. A comment that won't post shows only "Tap to retry" (#654, #662), so the last
 * answer to a comment is kept too, or the kind of failure when the call never got one, and the
 * last LIVE comment's answer with which LIVE it went to (#110). Videos TikTok loads by id, as it
 * does for one shared in a chat, are counted with how many came back empty, and the cards a chat
 * shows for shared posts with how TikTok marked them (#523). No account
 * id, video id, phone number, email or typed text is kept, and nothing from a sign-in answer
 * TikTok accepted.
 */
final class TikTokAnswers implements LogBufferManager.ReportSection {
    static final String TITLE = "WHAT TIKTOK ANSWERED";
    /**
     * TikTok's fallback icon types in its own order: Default, ServerError, Moderation, Loading,
     * Restricted and Abnormal. A shared post says "Unavailable" for the last two.
     */
    private static final String[] CHAT_CARD_TYPES =
            {"fine", "server error", "taken down", "loading", "restricted", "abnormal"};
    /** After the names above, whose count it needs. */
    static final TikTokAnswers INSTANCE = new TikTokAnswers();

    private final Object lock = new Object();
    private Follow lastFollow;
    private String lastLike;
    private int followsAccepted;
    private int followsRefused;
    private int followsUndone;
    private int followsKept;
    private int likesAccepted;
    private int likesRefused;
    private String lastSignIn;
    private String lastSignInRefusal;
    private int signInsAccepted;
    private int signInsRefused;
    private String lastComment;
    private int commentsAccepted;
    private int commentsRefused;
    private int commentsFailed;
    private String lastLiveChat;
    private int liveChatsAccepted;
    private int liveChatsRefused;
    private int liveChatsFailed;
    private int liveChatsElsewhere;
    private int videosFound;
    private int videosMissing;
    private String lastMissingVideo;
    /** How many chat cards came back with each of TikTok's fallback icon types, by its number. */
    private final int[] chatCards = new int[CHAT_CARD_TYPES.length];
    private int chatCardsOther;
    private String lastRefusedCard;
    private String lastCardFailure;
    private static final int CARD_RESTRICTED = 4;
    private static final int CARD_ABNORMAL = 5;

    private static final class Follow {
        final FollowDiagnostics.FollowRequestContext context;
        final long atMs;
        final String line;
        final boolean accepted;
        final boolean logging;
        String check;
        Boolean kept;

        Follow(FollowDiagnostics.FollowRequestContext context, long atMs, String line,
               boolean accepted, boolean logging) {
            this.context = context;
            this.atMs = atMs;
            this.line = line;
            this.accepted = accepted;
            this.logging = logging;
        }
    }

    private TikTokAnswers() {}

    static void register() {
        LogBufferManager.registerReportSection(INSTANCE);
    }

    void clear() {
        VideoLikeReadback.clear();
        synchronized (lock) {
            lastFollow = null;
            lastLike = null;
            followsAccepted = followsRefused = followsUndone = followsKept = 0;
            likesAccepted = likesRefused = 0;
            lastSignIn = lastSignInRefusal = null;
            signInsAccepted = signInsRefused = 0;
            lastComment = null;
            commentsAccepted = commentsRefused = commentsFailed = 0;
            lastLiveChat = null;
            liveChatsAccepted = liveChatsRefused = liveChatsFailed = liveChatsElsewhere = 0;
            videosFound = videosMissing = 0;
            lastMissingVideo = null;
            java.util.Arrays.fill(chatCards, 0);
            chatCardsOther = 0;
            lastRefusedCard = lastCardFailure = null;
        }
    }

    /** The answer to a follow or unfollow, once its verdict is read into the context. */
    void follow(FollowDiagnostics.FollowRequestContext context, String outcome, boolean logging) {
        long now = System.currentTimeMillis();
        boolean accepted = outcome.startsWith("server_accept_");
        String verb = followVerb(context);
        StringBuilder line = new StringBuilder(verb).append(": ");
        if (accepted) {
            line.append("TikTok accepted it at ").append(clock(now)).append(" (status_code ")
                    .append(context.statusCode).append(", now ")
                    .append(followState(context.bodyFollowStatus)).append(')');
        } else if (outcome.startsWith("server_refused_")) {
            line.append("TikTok refused it at ").append(clock(now)).append(" (status_code ")
                    .append(context.statusCode);
            if (!FollowVerdict.UNKNOWN.equals(context.statusMsg)) {
                line.append(": ").append(context.statusMsg);
            }
            line.append(')');
        } else if (outcome.startsWith("body_missing")) {
            line.append("TikTok answered at ").append(clock(now)).append(" without a follow state (status_code ")
                    .append(context.statusCode).append(')');
        } else {
            line.append("the request failed at ").append(clock(now)).append(" (HTTP ")
                    .append(context.responseCode).append(')');
        }
        if (!"none".equals(context.riskCheck)) {
            line.append(", a risk check was hidden just before");
        }
        line.append(", ").append(hushfeedState());
        synchronized (lock) {
            lastFollow = new Follow(context, now, line.toString(), accepted, logging);
            if (accepted) followsAccepted++;
            else if (outcome.startsWith("server_refused_")) followsRefused++;
        }
    }

    /**
     * A later profile read of the account the last follow named. Only a read that names its
     * state counts: confirmed_N, or observed_N_expected_M when TikTok's own profile disagrees
     * with the answer it gave.
     */
    void followChecked(FollowDiagnostics.FollowRequestContext context, String readbackOutcome) {
        if (context == null || readbackOutcome == null) return;
        boolean kept = readbackOutcome.startsWith("confirmed_");
        boolean undone = readbackOutcome.startsWith("observed_");
        if (!kept && !undone) return;
        synchronized (lock) {
            Follow follow = lastFollow;
            if (follow == null || follow.context != context || !follow.accepted) return;
            long seconds = Math.max(0, (System.currentTimeMillis() - follow.atMs) / 1000);
            String observed = readbackOutcome.substring(readbackOutcome.indexOf('_') + 1);
            int cut = observed.indexOf("_expected_");
            if (cut >= 0) observed = observed.substring(0, cut);
            follow.check = kept
                    ? seconds + " s later TikTok's profile of that account still said "
                            + followState(observed) + ", so it kept it"
                    : seconds + " s later TikTok's profile of that account said "
                            + followState(observed) + ", so TikTok undid it on its side";
            // The latest read wins: a follow kept at first and gone at a later read was undone.
            Boolean previous = follow.kept;
            follow.kept = kept;
            if (previous == null) {
                if (kept) followsKept++;
                else followsUndone++;
            } else if (previous != kept) {
                followsKept += kept ? 1 : -1;
                followsUndone += kept ? -1 : 1;
            }
        }
    }

    /** The answer to a like or unlike: whether TikTok took it, and the code it gave. */
    void like(String path, String type, FollowVerdict verdict, String httpCode, boolean refused) {
        long now = System.currentTimeMillis();
        String what = path.contains("/comment/") ? "comment " : path.contains("/item/digg/") ? "video " : "";
        String noun = what + ("0".equals(type) ? "unlike" : "like");
        String article = noun.startsWith("u") ? "an " : "a ";
        boolean failed = !refused && httpCode.matches("[0-9]{3}") && httpCode.charAt(0) != '2';
        StringBuilder line = new StringBuilder("like: ");
        if (refused) {
            line.append("TikTok refused ").append(article).append(noun).append(" at ").append(clock(now))
                    .append(" (status_code ").append(verdict.statusCode);
            if (!FollowVerdict.UNKNOWN.equals(verdict.statusMsg)) line.append(": ").append(verdict.statusMsg);
            line.append(')');
        } else if (failed) {
            line.append(article).append(noun).append(" failed at ").append(clock(now))
                    .append(" (HTTP ").append(httpCode).append(')');
        } else if (!verdict.acceptedStatus()) {
            line.append(article).append(noun).append(" was unconfirmed at ").append(clock(now))
                    .append(" (unreadable status)");
        } else {
            line.append("TikTok accepted ").append(article).append(noun).append(" at ").append(clock(now))
                    .append(" (status_code ").append(verdict.statusCode).append(')');
        }
        line.append(", ").append(hushfeedState());
        synchronized (lock) {
            lastLike = line.toString();
            if (refused) likesRefused++;
            else if (!failed && verdict.acceptedStatus()) likesAccepted++;
        }
    }

    /**
     * The answer to a comment's publish call: whether TikTok took it, the code and message it
     * gave, and whether a risk check was hidden just before. An answer with no status code isn't
     * counted either way.
     */
    void comment(FollowVerdict verdict, String httpCode, boolean refused, boolean riskCheckHidden) {
        long now = System.currentTimeMillis();
        boolean failed = !refused && httpCode != null && httpCode.matches("[0-9]{3}") && httpCode.charAt(0) != '2';
        boolean unread = !refused && !failed && !verdict.acceptedStatus();
        StringBuilder line = new StringBuilder("comment: ");
        if (refused) {
            line.append("TikTok refused it at ").append(clock(now))
                    .append(" (status_code ").append(verdict.statusCode);
            if (!FollowVerdict.UNKNOWN.equals(verdict.statusMsg)) line.append(": ").append(verdict.statusMsg);
            line.append(')');
        } else if (failed) {
            line.append("the request failed at ").append(clock(now)).append(" (HTTP ").append(httpCode).append(')');
        } else if (unread) {
            line.append("TikTok answered at ").append(clock(now)).append(" in a form this report doesn't read");
        } else {
            line.append("TikTok accepted it at ").append(clock(now))
                    .append(" (status_code ").append(verdict.statusCode).append(')');
        }
        if (riskCheckHidden) line.append(", a risk check was hidden just before");
        line.append(", ").append(hushfeedState());
        synchronized (lock) {
            lastComment = line.toString();
            if (refused) commentsRefused++;
            else if (failed) commentsFailed++;
            else if (!unread) commentsAccepted++;
        }
    }

    /** A comment's publish call that ended in an error before TikTok's answer could be read. */
    void commentFailed(String failure, boolean riskCheckHidden) {
        long now = System.currentTimeMillis();
        StringBuilder line = new StringBuilder("comment: the request got no answer at ").append(clock(now))
                .append(" (").append(failure).append(')');
        if (riskCheckHidden) line.append(", a risk check was hidden just before");
        line.append(", ").append(hushfeedState());
        synchronized (lock) {
            lastComment = line.toString();
            commentsFailed++;
        }
    }

    /**
     * The answer to a LIVE comment and where it went (#110): whether TikTok took it, its code,
     * and {@code where}, the LIVE it was sent to against the one TikTok entered last, in words.
     * A comment from a LIVE opened from the feed was taken and still never showed to anyone
     * else, so the count of those sent anywhere but the LIVE entered last is kept too.
     */
    void liveChat(FollowVerdict verdict, String httpCode, boolean refused, boolean riskCheckHidden,
                  String where, boolean toLastEntered) {
        long now = System.currentTimeMillis();
        boolean failed = !refused && httpCode != null && httpCode.matches("[0-9]{3}") && httpCode.charAt(0) != '2';
        boolean unread = !refused && !failed && !verdict.acceptedStatus();
        StringBuilder line = new StringBuilder("LIVE chat: ");
        if (refused) {
            line.append("TikTok refused a comment at ").append(clock(now))
                    .append(" (status_code ").append(verdict.statusCode);
            if (!FollowVerdict.UNKNOWN.equals(verdict.statusMsg)) line.append(": ").append(verdict.statusMsg);
            line.append(')');
        } else if (failed) {
            line.append("a comment's request failed at ").append(clock(now)).append(" (HTTP ").append(httpCode).append(')');
        } else if (unread) {
            line.append("TikTok answered a comment at ").append(clock(now)).append(" in a form this report doesn't read");
        } else {
            line.append("TikTok accepted a comment at ").append(clock(now))
                    .append(" (status_code ").append(verdict.statusCode).append(')');
        }
        line.append(", sent ").append(where);
        if (riskCheckHidden) line.append(", a risk check was hidden just before");
        line.append(", ").append(hushfeedState());
        synchronized (lock) {
            lastLiveChat = line.toString();
            if (refused) liveChatsRefused++;
            else if (failed) liveChatsFailed++;
            else if (!unread) liveChatsAccepted++;
            if (!toLastEntered) liveChatsElsewhere++;
        }
    }

    /** The answer to a video TikTok asked for by its id, as it does for one shared in a chat (#523). */
    void videoLookup(boolean found, FollowVerdict verdict) {
        String missing = found ? null : "last video TikTok sent nothing for: " + clock(System.currentTimeMillis())
                + " (status_code " + verdict.statusCode
                + (FollowVerdict.UNKNOWN.equals(verdict.statusMsg) ? "" : ": " + verdict.statusMsg)
                + "), " + hushfeedState();
        synchronized (lock) {
            if (found) {
                videosFound++;
            } else {
                videosMissing++;
                lastMissingVideo = missing;
            }
        }
    }

    /**
     * How TikTok marked the cards of an open chat (#523). A card it calls restricted or abnormal is
     * one the chat shows as unavailable, whatever the video itself would answer.
     *
     * @param types each card's fallback icon type, an Integer or null
     */
    void chatCards(List<?> types, FollowVerdict verdict) {
        String answer = clock(System.currentTimeMillis()) + " (status_code " + verdict.statusCode
                + (FollowVerdict.UNKNOWN.equals(verdict.statusMsg) ? "" : ": " + verdict.statusMsg)
                + "), " + hushfeedState();
        synchronized (lock) {
            if (types.isEmpty()) {
                lastCardFailure = "last time TikTok sent no state for a chat's cards: " + answer;
                return;
            }
            for (Object type : types) {
                int number = type instanceof Integer ? (Integer) type : 0;
                if (number < 0 || number >= chatCards.length) chatCardsOther++;
                else chatCards[number]++;
                if (number == CARD_RESTRICTED || number == CARD_ABNORMAL) {
                    lastRefusedCard = "last chat card TikTok marked unavailable: " + answer;
                }
            }
        }
    }

    /** The chat cards counted, or null before any came. The caller holds the lock. */
    private String chatCardLine() {
        StringBuilder line = new StringBuilder();
        for (int type = 0; type < chatCards.length; type++) {
            if (chatCards[type] == 0) continue;
            line.append(line.length() == 0 ? "" : ", ").append(chatCards[type]).append(' ').append(CHAT_CARD_TYPES[type]);
        }
        if (chatCardsOther > 0) {
            line.append(line.length() == 0 ? "" : ", ").append(chatCardsOther).append(" something else");
        }
        return line.length() == 0 ? null
                : "cards in chats (shared posts) TikTok checked since it started: " + line;
    }

    /** A LIVE comment's send that ended in an error before TikTok's answer could be read (#110). */
    void liveChatFailed(String failure, boolean riskCheckHidden, String where, boolean toLastEntered) {
        long now = System.currentTimeMillis();
        StringBuilder line = new StringBuilder("LIVE chat: a comment got no answer at ").append(clock(now))
                .append(" (").append(failure).append("), sent ").append(where);
        if (riskCheckHidden) line.append(", a risk check was hidden just before");
        line.append(", ").append(hushfeedState());
        synchronized (lock) {
            lastLiveChat = line.toString();
            liveChatsFailed++;
            if (!toLastEntered) liveChatsElsewhere++;
        }
    }

    /**
     * The answer to a sign-in step the user took (a code sent or checked, a password, a phone
     * or email change). TikTok's account calls answer {"message":"error","data":{"error_code":
     * N,"description":"..."}} when they turn one down; error 7 on a code is "maximum number of
     * attempts" (#455). Only a refusal's code, its description and whether TikTok asked for a
     * puzzle or an extra check are read. Any other answer is described by its HTTP code, content
     * type and shape, never by what it said (#817). Returns the line kept, for the probe's own log.
     */
    String signIn(String path, Object body, String httpCode, String contentType) {
        long now = System.currentTimeMillis();
        JSONObject json = asJson(body);
        JSONObject data = json == null ? null : json.optJSONObject("data");
        String errorCode = data == null ? null : number(data, "error_code");
        if (errorCode == null && json != null) errorCode = number(json, "error_code");
        boolean refused = json != null && ("error".equalsIgnoreCase(json.optString("message"))
                || (errorCode != null && !"0".equals(errorCode)));
        boolean failed = !refused && httpCode != null && httpCode.matches("[0-9]{3}")
                && httpCode.charAt(0) != '2';
        StringBuilder line = new StringBuilder("sign-in: ");
        if (refused) {
            String description = data == null ? null : text(data);
            if (description == null) description = text(json);
            line.append("TikTok turned down ").append(path).append(" at ").append(clock(now))
                    .append(" (error_code ").append(errorCode == null ? "none" : errorCode);
            if (description != null) line.append(": ").append(description);
            line.append(')');
            if (present(data, "captcha")) line.append(", TikTok asked for a puzzle");
            if (present(data, "verify_center_decision_conf")) line.append(", TikTok asked for an extra check");
        } else if (failed) {
            line.append(path).append(" failed at ").append(clock(now))
                    .append(" (HTTP ").append(httpCode).append(')');
        } else if (json != null) {
            line.append("TikTok accepted ").append(path).append(" at ").append(clock(now));
        } else {
            line.append("TikTok answered ").append(path).append(" at ").append(clock(now))
                    .append(" in a form this report doesn't read (HTTP ")
                    .append(httpCode != null && httpCode.matches("[0-9]{3}") ? httpCode : "code unknown")
                    .append(", ").append(contentType == null ? "no content type" : contentType)
                    .append(", ").append(shape(body)).append(')');
        }
        line.append(", ").append(hushfeedState());
        String kept = line.toString();
        synchronized (lock) {
            lastSignIn = kept;
            if (refused) {
                lastSignInRefusal = kept;
                signInsRefused++;
            } else if (!failed && json != null) {
                signInsAccepted++;
            }
        }
        return kept;
    }

    /**
     * What an unreadable answer looks like, without a word of it: how long a text is and whether
     * it's a web page or cut-off JSON, or the kind of object TikTok's own code made of it.
     */
    private static String shape(Object body) {
        if (body == null) return "nothing in it";
        if (body instanceof CharSequence) {
            String text = body.toString().trim();
            if (text.isEmpty()) return "an empty text";
            String kind = text.startsWith("<") ? "a web page" : text.startsWith("{") ? "JSON that doesn't parse"
                    : text.startsWith("[") ? "a JSON list" : "a text";
            return kind + " of " + text.length() + " characters";
        }
        if (body instanceof byte[]) return ((byte[]) body).length + " bytes";
        return "an object of " + body.getClass().getName();
    }

    /** A JSON answer TikTok sent as text or as a parsed object; null for anything else. */
    private static JSONObject asJson(Object body) {
        if (body instanceof JSONObject) return (JSONObject) body;
        if (!(body instanceof String)) return fromModel(body);
        String text = ((String) body).trim();
        if (!text.startsWith("{") || text.length() > 64 * 1024) return null;
        try {
            return new JSONObject(text);
        } catch (Exception notJson) {
            return null;
        }
    }

    /**
     * Two-step, passkey and password steps come back as TikTok's own classes, which keep the
     * answer's message and data by name (#817: GetNonceResponse on 48.4.2). Only the message and
     * the data's error code, description and puzzle are copied out. Null for any other object.
     */
    private static JSONObject fromModel(Object body) {
        if (body == null) return null;
        String message = Reflect.string(body, "getMessage", "message");
        Object data = Reflect.property(body, "getData", "data");
        if (message == null && data == null) return null;
        try {
            JSONObject json = new JSONObject();
            json.put("message", message);
            JSONObject read = new JSONObject();
            json.put("data", read);
            // The data is a class of its own, a map, or a Gson tree that prints as its JSON.
            JSONObject tree = data instanceof Map ? new JSONObject((Map<?, ?>) data)
                    : data == null ? null : asJson(String.valueOf(data));
            for (String[] names : MODEL_FIELDS) {
                Object value = tree != null ? tree.opt(names[0]) : data == null ? null
                        : Reflect.property(data, "get" + Character.toUpperCase(names[1].charAt(0)) + names[1].substring(1), names[1]);
                if (value instanceof Number || value instanceof String) read.put(names[0], value);
            }
            return json;
        } catch (Exception unreadable) {
            return null;
        }
    }

    /** What's read of a sign-in answer's data: its name in TikTok's JSON and in TikTok's classes. */
    private static final String[][] MODEL_FIELDS = {
            {"error_code", "errorCode"}, {"captcha", "captcha"}, {"description", "description"},
            {"error_description", "errorDescription"}, {"error_msg", "errorMsg"},
    };

    /** A whole number TikTok sent as a number or as digits; null when it sent neither. */
    private static String number(JSONObject json, String key) {
        Object value = json.opt(key);
        if (value instanceof Number) return String.valueOf(((Number) value).longValue());
        if (value instanceof String && ((String) value).matches("-?[0-9]{1,9}")) return (String) value;
        return null;
    }

    /** Whether TikTok filled a field in: an empty string, an empty object and null all say no. */
    private static boolean present(JSONObject json, String key) {
        Object value = json == null ? null : json.opt(key);
        if (value == null || value == JSONObject.NULL) return false;
        String text = String.valueOf(value).trim();
        return !text.isEmpty() && !"null".equals(text) && !"{}".equals(text);
    }

    /** The reason TikTok gave, on one line and at most 120 characters. */
    private static String text(JSONObject json) {
        if (json == null) return null;
        for (String key : new String[]{"description", "error_description", "error_msg"}) {
            if (!present(json, key)) continue;
            String value = String.valueOf(json.opt(key)).replace('\n', ' ').replace('\r', ' ').trim();
            return value.length() > 120 ? value.substring(0, 120) + "..." : value;
        }
        return null;
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        // What Hushfeed let through to TikTok's puzzle check, or changed for it (#612).
        List<String> puzzle = VerifyTraffic.reportLines();
        // The two counts Count my likes and follows keeps, numbers only (#619).
        String counted = app.morphe.extension.tiktok.interaction.LikeFollowCount.reportLine();
        String videoCheck = VideoLikeReadback.line();
        synchronized (lock) {
            String chatCardLine = chatCardLine();
            if (lastFollow == null && lastLike == null && lastComment == null && lastLiveChat == null
                    && lastSignIn == null && lastMissingVideo == null && chatCardLine == null
                    && lastCardFailure == null && puzzle.isEmpty() && counted == null) return lines;
            if (counted != null) lines.add(counted);
            if (lastFollow != null) {
                lines.add(lastFollow.line);
                lines.add("follow check: " + (lastFollow.check != null ? lastFollow.check
                        : !lastFollow.accepted ? "none, TikTok didn't take it"
                        : lastFollow.logging ? "no profile read of that account came back yet"
                        : "not made, Log diagnostics was off or had used up its 160 events"));
                lines.add("follows since TikTok started: " + followsAccepted + " accepted, "
                        + followsRefused + " refused, " + followsUndone + " undone afterwards, "
                        + followsKept + " confirmed kept");
            }
            if (lastLike != null) {
                lines.add(lastLike);
                lines.add("likes since TikTok started: " + likesAccepted + " accepted, "
                        + likesRefused + " refused");
                if (videoCheck != null) lines.add(videoCheck);
            }
            if (lastComment != null) {
                lines.add(lastComment);
                lines.add("comments since TikTok started: " + commentsAccepted + " accepted, "
                        + commentsRefused + " refused, " + commentsFailed + " failed");
            }
            if (lastLiveChat != null) {
                lines.add(lastLiveChat);
                lines.add("LIVE chat since TikTok started: " + liveChatsAccepted + " accepted, "
                        + liveChatsRefused + " refused, " + liveChatsFailed + " failed, "
                        + liveChatsElsewhere + " sent anywhere but the LIVE entered last");
            }
            if (lastSignIn != null) {
                lines.add(lastSignIn);
                if (lastSignInRefusal != null && !lastSignInRefusal.equals(lastSignIn)) {
                    lines.add("last sign-in step TikTok turned down: "
                            + lastSignInRefusal.substring("sign-in: ".length()));
                }
                lines.add("sign-in steps since TikTok started: " + signInsAccepted + " accepted, "
                        + signInsRefused + " turned down");
            }
            if (lastMissingVideo != null) {
                lines.add("videos loaded by ID (chats, links) since TikTok started: " + videosFound
                        + " came back, " + videosMissing + " came back empty");
                lines.add(lastMissingVideo);
            }
            if (chatCardLine != null) lines.add(chatCardLine);
            if (lastRefusedCard != null) lines.add(lastRefusedCard);
            if (lastCardFailure != null) lines.add(lastCardFailure);
        }
        lines.addAll(puzzle);
        lines.add("android: " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")");
        return lines;
    }

    private static String followVerb(FollowDiagnostics.FollowRequestContext context) {
        if ("1".equals(context.action)) return "follow";
        if ("0".equals(context.action)) return "unfollow";
        if ("0".equals(context.bodyFollowStatus)) return "unfollow";
        return "follow";
    }

    /** TikTok's follow_status in words: 0 none, 1 following, 2 each other, 4 a request sent. */
    static String followState(String code) {
        if (code == null) return "no follow state";
        switch (code) {
            case "0": return "not following";
            case "1": return "following";
            case "2": return "following each other";
            case "4": return "follow requested";
            default: return "follow_status " + code;
        }
    }

    private static String hushfeedState() {
        return HushfeedPause.isPaused() ? "with Hushfeed paused" : "with Hushfeed on";
    }

    private static String clock(long ms) {
        SimpleDateFormat format = new SimpleDateFormat("HH:mm:ss 'UTC'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(ms));
    }
}
