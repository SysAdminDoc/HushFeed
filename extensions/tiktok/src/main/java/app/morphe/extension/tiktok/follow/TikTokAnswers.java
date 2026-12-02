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
import java.util.TimeZone;

import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.shared.settings.preference.LogBufferManager;

/**
 * What TikTok answered the last follow and like, in plain words, in the exported report.
 *
 * <p>A follow TikTok takes and then undoes looks on screen like one that worked, and so does a
 * like it drops later (#579, Discussion 553). The answers are read for the refusal notices
 * whether or not diagnostics logging is on, so the last of each is kept here as a few short
 * strings, with whether Hushfeed was paused at the time. Whether TikTok kept a follow is only
 * known from a later profile read of the same account, which the follow probe makes while
 * logging is on. No account id, video id or typed text is kept.
 */
final class TikTokAnswers implements LogBufferManager.ReportSection {
    static final String TITLE = "WHAT TIKTOK ANSWERED";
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
        synchronized (lock) {
            lastFollow = null;
            lastLike = null;
            followsAccepted = followsRefused = followsUndone = followsKept = 0;
            likesAccepted = likesRefused = 0;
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
        } else {
            line.append("TikTok accepted ").append(article).append(noun).append(" at ").append(clock(now))
                    .append(" (status_code ").append(verdict.statusCode).append(')');
        }
        line.append(", ").append(hushfeedState());
        synchronized (lock) {
            lastLike = line.toString();
            if (refused) likesRefused++;
            else if (!failed) likesAccepted++;
        }
    }

    @Override
    public String title() {
        return TITLE;
    }

    @Override
    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        synchronized (lock) {
            if (lastFollow == null && lastLike == null) return lines;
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
            }
        }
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
