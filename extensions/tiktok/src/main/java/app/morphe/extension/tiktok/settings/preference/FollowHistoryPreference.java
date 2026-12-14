/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.preference.Preference;
import android.view.View;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.FollowHistory;
import app.morphe.extension.tiktok.profile.FollowLists;
import app.morphe.extension.tiktok.profile.FollowLists.End;
import app.morphe.extension.tiktok.profile.FollowLists.Kind;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Follow history (#689): what Keep a follow history noted, for the signed-in account. New
 * followers, the ones who stopped following you and the new followers you follow too, each
 * with the date the change was first seen. Update now reads both lists through
 * {@link FollowLists} at the pace Export followers and following reads them, Save as CSV writes
 * the whole history to Download/Hushfeed, and Clear takes it off the phone with Undo.
 */
@SuppressWarnings("deprecation")
public final class FollowHistoryPreference extends Preference {
    static final String KEY = "action_follow_history";
    static final String TITLE = "Follow history";
    static final String SUMMARY = "Who followed you or stopped since the history started, with dates, and who "
            + "followed you back. It can be saved as a CSV from here.";
    /** The accounts a section names before it says how many more there are. */
    static final int SHOWN = 8;

    /** The update on screen now: Stop sets it. */
    private static volatile AtomicBoolean stop;
    private static final Runnable STOP = () -> {
        AtomicBoolean running = stop;
        if (running != null) running.set(true);
    };

    public FollowHistoryPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, TITLE));
        setSummary(L10n.t(context, SUMMARY));
        setOnPreferenceClickListener(preference -> {
            open(getContext());
            return true;
        });
    }

    /** The history for whoever is signed in, with what can be done with it. */
    static void open(Context window) {
        String owner = SignedInUser.id();
        if (owner == null) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "Sign in to TikTok first"));
            return;
        }
        if (SettingsUi.dialogOpen(KEY, window)) return;
        FollowHistory.Summary summary = FollowHistory.summary(owner);
        boolean on = Settings.FOLLOW_HISTORY.get();
        AlertDialog.Builder builder = new AlertDialog.Builder(window)
                .setTitle(L10n.t(window, TITLE))
                .setMessage(text(window, summary, on));
        if (on) builder.setPositiveButton(L10n.t(window, "Update now"), (shown, which) -> update(window));
        else builder.setPositiveButton(L10n.t(window, "OK"), (shown, which) -> shown.dismiss());
        if (!summary.empty()) {
            builder.setNegativeButton(L10n.t(window, "Save as CSV"), (shown, which) -> save(window, owner));
            builder.setNeutralButton(L10n.t(window, "Clear"), (shown, which) -> clear(window, owner));
        }
        AlertDialog dialog = builder.create();
        dialog.show();
        SettingsUi.dialogOpened(KEY, window, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    /** The dialog's words: when the history started, then each change with its accounts. */
    static String text(Context context, FollowHistory.Summary summary, boolean on) {
        if (summary.empty()) {
            return on ? L10n.t(context, "Nothing is in the history yet. Update now reads both of your lists to start it.")
                    : L10n.t(context, "Turn on Keep a follow history to start one.");
        }
        Locale locale = L10n.shownLocale(context);
        DateFormat moment = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale);
        DateFormat day = DateFormat.getDateInstance(DateFormat.MEDIUM, locale);
        StringBuilder out = new StringBuilder();
        long started = earliest(summary.followersStarted, summary.followingStarted);
        long read = Math.max(summary.followersRead, summary.followingRead);
        out.append(L10n.f(context, "History started %1$s, last read %2$s",
                moment.format(new Date(started)), moment.format(new Date(read))));
        if (summary.followersStarted > 0) {
            section(context, out, "New followers: %1$s", summary.newFollowers, false, day);
            section(context, out, "Unfollowed you: %1$s", summary.unfollowedYou, true, day);
            if (summary.followingStarted > 0) {
                section(context, out, "Followed you back: %1$s", summary.followedBack, false, day);
            }
        }
        if (summary.notFollowingBack >= 0) {
            out.append("\n\n").append(L10n.f(context, "Not following you back: %1$s",
                    NumberFormat.getIntegerInstance(locale).format(summary.notFollowingBack)));
        }
        if (!on) out.append("\n\n").append(L10n.t(context, "Keep a follow history is off, so new reads aren't noted."));
        return out.toString();
    }

    private static long earliest(long first, long second) {
        if (first <= 0) return second;
        if (second <= 0) return first;
        return Math.min(first, second);
    }

    /** A heading with the count, then the first {@link #SHOWN} accounts with their dates. */
    private static void section(Context context, StringBuilder out, String heading, List<FollowHistory.Entry> entries,
            boolean byGone, DateFormat day) {
        NumberFormat count = NumberFormat.getIntegerInstance(L10n.shownLocale(context));
        out.append("\n\n").append(L10n.f(context, heading, count.format(entries.size())));
        int shown = Math.min(SHOWN, entries.size());
        for (int index = 0; index < shown; index++) {
            FollowHistory.Entry entry = entries.get(index);
            out.append('\n').append(entry.label()).append("  ")
                    .append(day.format(new Date(byGone ? entry.gone : entry.since)));
        }
        if (entries.size() > shown) {
            out.append('\n').append(L10n.f(context, "And %1$s more", count.format(entries.size() - shown)));
        }
    }

    /** Reads your followers, then who you follow, and shows the history again. */
    static void update(Context window) {
        if (SignedInUser.id() == null) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "Sign in to TikTok first"));
            return;
        }
        if (!FollowListExportPreference.RUNNING.compareAndSet(false, true)) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "A list is already being read"));
            return;
        }
        AtomicBoolean stopped = new AtomicBoolean();
        stop = stopped;
        Context app = window.getApplicationContext() != null ? window.getApplicationContext() : window;
        WeakReference<Context> shown = new WeakReference<>(window);
        String owner = SignedInUser.id();
        boolean first = owner != null && FollowHistory.summary(owner).empty();
        SettingsActionBanner.showProgress(window, FollowListExportPreference.progressText(window, Kind.FOLLOWERS, 0),
                L10n.t(window, "Stop"), STOP, true);
        boolean started = Utils.runOnOwnThread("Hushfeed-follow-history", () -> {
            String notice;
            boolean reopen = false;
            try {
                FollowLists.Result followers = FollowLists.read(Kind.FOLLOWERS, stopped, progress(shown, app, stopped, Kind.FOLLOWERS));
                FollowLists.Result following = followers.end == End.DONE || followers.end == End.CAPPED
                        ? FollowLists.read(Kind.FOLLOWING, stopped, progress(shown, app, stopped, Kind.FOLLOWING))
                        : followers;
                notice = ended(app, followers.end, following.end, first);
                reopen = following.end == End.DONE || following.end == End.CAPPED;
            } catch (Throwable unexpected) {
                Logger.printException(() -> "Follow history update stopped on an error", unexpected);
                notice = L10n.t(app, "Couldn't read the list. Try again in a moment.");
            }
            String said = notice;
            boolean again = reopen;
            Utils.runOnMainThread(() -> {
                SettingsActionBanner.dismissProgress(STOP);
                if (stop == stopped) stop = null;
                FollowListExportPreference.RUNNING.set(false);
                Context where = where(shown, app);
                SettingsActionBanner.showNotice(where, said);
                if (again && where instanceof Activity && !((Activity) where).isFinishing()) open(where);
            });
        });
        if (!started) {
            SettingsActionBanner.dismissProgress(STOP);
            stop = null;
            FollowListExportPreference.RUNNING.set(false);
            SettingsActionBanner.showNotice(window, L10n.t(window, "Couldn't read the list. Try again in a moment."));
        }
    }

    private static FollowLists.Progress progress(WeakReference<Context> shown, Context app, AtomicBoolean stopped,
            Kind kind) {
        return count -> Utils.runOnMainThread(() -> {
            Context where = where(shown, app);
            if (stop == stopped && !stopped.get()) {
                SettingsActionBanner.showProgress(where, FollowListExportPreference.progressText(where, kind, count),
                        L10n.t(where, "Stop"), STOP, false);
            }
        });
    }

    /** What the update says when it's done, from how each list's read ended. */
    static String ended(Context context, End followers, End following, boolean first) {
        if (followers == End.SIGNED_OUT || following == End.SIGNED_OUT) return L10n.t(context, "Sign in to TikTok first");
        if (followers == End.FAILED || following == End.FAILED) {
            return L10n.t(context, "Couldn't read the list. Try again in a moment.");
        }
        if (followers == End.STOPPED || following == End.STOPPED) return L10n.t(context, "Stopped before the end of the list");
        return first ? L10n.t(context, "Follow history started") : L10n.t(context, "Follow history updated");
    }

    /** Writes the whole history as a CSV in Download/Hushfeed, off the main thread. */
    static void save(Context window, String owner) {
        Context app = window.getApplicationContext() != null ? window.getApplicationContext() : window;
        WeakReference<Context> shown = new WeakReference<>(window);
        String handle = SignedInUser.handle();
        boolean started = Utils.runOnOwnThread("Hushfeed-follow-history-save", () -> {
            String message;
            try {
                int count = FollowHistory.size(owner);
                String where = GateReportExport.write(app, FollowHistory.csv(owner), fileName(handle), "text/csv");
                message = L10n.quantity(app, count, "Saved one account to %2$s", "Saved %1$s accounts to %2$s",
                        NumberFormat.getIntegerInstance().format(count), where);
            } catch (IOException | RuntimeException failure) {
                Logger.printException(() -> "Could not save the follow history", failure);
                message = L10n.t(app, "The file couldn't be saved. Try again.");
            }
            String said = message;
            Utils.runOnMainThread(() -> SettingsActionBanner.showNotice(where(shown, app), said));
        });
        if (!started) SettingsActionBanner.showNotice(window, L10n.t(window, "The file couldn't be saved. Try again."));
    }

    /** tiktok-follow-history-<handle>-<time>.csv, so two accounts' histories can't be mixed up. */
    static String fileName(@Nullable String handle) {
        String who = handle == null ? "" : handle.replaceAll("[^A-Za-z0-9._-]", "");
        return "tiktok-follow-history" + (who.isEmpty() ? "" : "-" + who.toLowerCase(Locale.ROOT))
                + "-" + LogBufferManager.fileTimestamp() + ".csv";
    }

    /** Takes the signed-in account's history off the phone at once, with Undo. */
    static void clear(Context window, String owner) {
        String taken = FollowHistory.clear(owner);
        if (taken == null) return;
        SettingsActionBanner.showUndo(window, L10n.t(window, "Follow history cleared"),
                () -> FollowHistory.restore(owner, taken));
    }

    private static Context where(WeakReference<Context> shown, Context app) {
        Context window = shown.get();
        return window != null ? window : app;
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }

    static void resetForTests() {
        stop = null;
    }
}
