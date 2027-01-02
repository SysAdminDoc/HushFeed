/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import android.app.ActivityManager;
import android.content.Context;
import android.view.WindowManager;

import java.lang.ref.WeakReference;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.FollowLists;
import app.morphe.extension.tiktok.privacy.AccountCleanupSources.Comment;
import app.morphe.extension.tiktok.privacy.AccountCleanupSources.Kind;
import app.morphe.extension.tiktok.privacy.CleanupRunner.End;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Failure;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Outcome;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Source;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsActionBanner;

/**
 * Runs one of the Privacy page's removals: a countdown with Cancel, then the removal in the
 * background, then the count it reached.
 *
 * <p>The countdown has no dialog. It's the chance to back out, so it has to be seen to the end:
 * if its banner is tapped away, replaced or the settings window closes, nothing starts. The run
 * itself shows a {@link CleanupBox} with its count, the time left, Cancel and a log (#650), and
 * waits whenever TikTok isn't on screen. Only one removal runs at a time.</p>
 */
public final class AccountCleanup {
    static final int COUNTDOWN_SECONDS = 5;
    /** What a second try at the accounts an unfollow run left multiplies every pause by (#663). */
    static final int RETRY_PACE = 3;

    private static final Object LOCK = new Object();
    /** The run in progress or counting down, or null. */
    private static Run active;
    /** The box of the last run that ended with its box on screen, closed when the next one starts. */
    private static CleanupBox lastBox;

    /** Stand-ins for a test: TikTok's services, the waits, and where a run's thread comes from. */
    static volatile AccountCleanupSources.Services servicesForTests;
    static volatile CleanupRunner.Pacer pacerForTests;
    static volatile Executor executorForTests;

    private AccountCleanup() {
    }

    /** Starts the countdown for {@code kind}, or says why it can't. */
    public static void start(Context context, Kind kind) {
        Utils.runOnMainThreadNowOrLater(() -> begin(context, kind, null, null));
    }

    /**
     * Checks who you follow against your followers, then lets you pick who to unfollow.
     */
    public static void startUnfollow(Context context) {
        Utils.runOnMainThreadNowOrLater(() -> begin(context, Kind.NOT_FOLLOWING_BACK, null, null));
    }

    /**
     * Reads everyone you follow, then lets you pick who to keep; the rest go through the same
     * countdown and paced unfollow run as {@link #startUnfollow} (#839).
     */
    public static void startUnfollowAllExcept(Context context) {
        Utils.runOnMainThreadNowOrLater(() -> begin(context, Kind.NOT_FOLLOWING_BACK, null, null, null, true));
    }

    /** The accounts an unfollow run left, for a second try: id to secure id, handles, what the check said. */
    private static final class Again {
        final Map<String, String> accounts;
        final Map<String, String> handles;
        final List<String> summary;

        Again(Map<String, String> accounts, Map<String, String> handles, List<String> summary) {
            this.accounts = accounts;
            this.handles = handles;
            this.summary = summary;
        }
    }

    /**
     * Counts down to unfollowing the accounts an earlier run left, with every pause
     * {@link #RETRY_PACE} times as long (#663). The follow lists aren't read again: only accounts
     * the check already found are ever unfollowed.
     */
    static void retryUnfollow(Context context, Map<String, String> accounts, Map<String, String> handles,
            List<String> summary) {
        if (accounts == null || accounts.isEmpty()) return;
        Again again = new Again(new LinkedHashMap<>(accounts), handles, summary);
        Utils.runOnMainThreadNowOrLater(() -> begin(context, Kind.NOT_FOLLOWING_BACK, null, null, again));
    }

    /** Stands in for the follow list check in a test. */
    interface Checker {
        FollowLists.NotFollowingBack check(AtomicBoolean stopped, FollowLists.CheckProgress progress);
    }

    static volatile Checker checkerForTests;

    /** Starts the countdown for deleting the comments picked from the history (#442). */
    public static void startPicked(Context context, Collection<String> cids) {
        if (cids == null || cids.isEmpty()) return;
        List<String> picked = new ArrayList<>(cids);
        Utils.runOnMainThreadNowOrLater(() -> begin(context, Kind.COMMENTS, picked, null));
    }

    /** As {@link #startPicked}, with each comment's text and date for the run's log (#650). */
    public static void startPickedComments(Context context, List<Comment> comments) {
        if (comments == null || comments.isEmpty()) return;
        List<String> picked = new ArrayList<>();
        for (Comment comment : comments) picked.add(comment.cid);
        List<Comment> known = new ArrayList<>(comments);
        Utils.runOnMainThreadNowOrLater(() -> begin(context, Kind.COMMENTS, picked, known));
    }

    /**
     * Whether TikTok is on screen. Its network layer drops the requests a removal sends once the
     * app has been in the background a minute (48.1.3's background request filter), so a run waits
     * while it isn't, screen off included (#650).
     */
    static boolean onScreen() {
        ActivityManager.RunningAppProcessInfo state = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(state);
        return state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    /** TikTok's services, or a test's stand-ins. */
    static AccountCleanupSources.Services services() {
        AccountCleanupSources.Services services = servicesForTests;
        return services != null ? services : AccountCleanupSources.TIKTOK;
    }

    /** Hears, on the main thread, a page of the comment history or why it couldn't be read. */
    public interface CommentsLoaded {
        void loaded(AccountCleanupSources.Comments page);

        void failed(End end);
    }

    /** Reads one page of the comment history from {@code offset} off the main thread, for the picker. */
    public static void loadComments(long offset, CommentsLoaded callback) {
        background(() -> {
            try {
                if (SignedInUser.id() == null) throw new Failure(End.STOPPED, "signed out");
                AccountCleanupSources.Comments page = AccountCleanupSources.commentPage(services(), offset);
                Utils.runOnMainThread(() -> callback.loaded(page));
            } catch (Failure failure) {
                Logger.printInfo(() -> "Comment history not read: " + failure.getMessage());
                Utils.runOnMainThread(() -> callback.failed(failure.end()));
            } catch (Throwable unexpected) {
                Logger.printException(() -> "Comment history not read", unexpected);
                Utils.runOnMainThread(() -> callback.failed(End.UNSUPPORTED));
            }
        });
    }

    /** What the picker says when the comment history couldn't be read. */
    public static String loadFailedText(Context context, End end) {
        switch (end) {
            case STOPPED:
                return L10n.t(context, "Sign in to TikTok first");
            case UNSUPPORTED:
                return L10n.t(context, "Not available on this TikTok version");
            case REFUSED:
                return L10n.t(context, "TikTok refused to list your comments");
            default:
                return L10n.t(context, "Couldn't load your comments. Try again.");
        }
    }

    private static void background(Runnable work) {
        Executor executor = executorForTests;
        if (executor != null) {
            executor.execute(work);
            return;
        }
        Thread thread = new Thread(work, "Hushfeed account cleanup");
        thread.setDaemon(true);
        thread.start();
    }

    private static void begin(Context context, Kind kind, List<String> picked, List<Comment> pickedComments) {
        begin(context, kind, picked, pickedComments, null);
    }

    private static void begin(Context context, Kind kind, List<String> picked, List<Comment> pickedComments,
            Again again) {
        begin(context, kind, picked, pickedComments, again, false);
    }

    /** {@code keep}: the unfollow check lists everyone you follow to keep from (#839). */
    private static void begin(Context context, Kind kind, List<String> picked, List<Comment> pickedComments,
            Again again, boolean keep) {
        String owner = SignedInUser.id();
        if (owner == null) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "Sign in to TikTok first"));
            return;
        }
        if (PostDelete.running()) {
            // Picked posts are being deleted from a grid, which has its own Stop.
            SettingsActionBanner.showNotice(context, L10n.t(context, "A removal is already running"));
            return;
        }
        Run run;
        synchronized (LOCK) {
            if (active != null) {
                Run running = active;
                // A countdown is on screen with its own Cancel. A running removal brings its box
                // back, or gets a Stop here when the box can't show.
                if (running.launched()) {
                    CleanupBox box = running.box;
                    if (box == null || !box.show(context)) {
                        SettingsActionBanner.showAction(context, L10n.t(context, "A removal is already running"),
                                L10n.t(context, "Stop"), running::stop, null);
                    }
                }
                return;
            }
            if (kind == Kind.NOTIFICATIONS_AND_SYSTEM
                    && (!SettingsStatus.accountCleanupEnabled || !SettingsStatus.inboxFilterEnabled)) {
                SettingsActionBanner.showNotice(context, L10n.t(context, "Not available on this TikTok version"));
                return;
            }
            if (kind == Kind.NOTIFICATIONS_AND_SYSTEM && AccountCleanupSources.systemGroup(owner) == 0) {
                SettingsActionBanner.showNotice(context, L10n.t(context, "Open Inbox first to load System notifications"));
                return;
            }
            run = new Run(context, owner, kind, picked, pickedComments);
            run.keep = keep;
            active = run;
        }
        CleanupBox last = lastBox;
        lastBox = null;
        if (last != null) last.close();
        if (again != null) {
            run.again(again);
            run.tick(COUNTDOWN_SECONDS);
        } else if (kind == Kind.NOT_FOLLOWING_BACK) {
            run.check();
        } else {
            run.tick(COUNTDOWN_SECONDS);
        }
    }

    /** Whether a removal is counting down or running. */
    public static boolean running() {
        synchronized (LOCK) {
            return active != null;
        }
    }

    private static void finished(Run run) {
        synchronized (LOCK) {
            if (active == run) active = null;
        }
    }

    /**
     * The countdown, and with a date range a line under it saying which items go (#598). Picked
     * comments and the unfollows take no range.
     */
    static String countdownText(Context context, Kind kind, boolean picked, int seconds, CleanupRange range) {
        if (picked || range.everything()) return countdownText(context, kind, picked, seconds);
        String first;
        switch (kind) {
            case REPOSTS:
                first = L10n.f(context, "Removing reposts in %1$d", seconds);
                break;
            case LIKES:
                first = L10n.f(context, "Removing likes in %1$d", seconds);
                break;
            case COMMENTS:
                first = L10n.f(context, "Removing comments in %1$d", seconds);
                break;
            case NOTIFICATIONS_AND_SYSTEM:
                first = L10n.f(context, "Deleting Activity and system notifications in %1$d", seconds);
                break;
            case NOTIFICATIONS:
                first = L10n.f(context, "Removing notifications in %1$d", seconds);
                break;
            default:
                first = L10n.f(context, "Removing Favorites in %1$d", seconds);
                break;
        }
        return first + "\n" + range.countdownLine(context, kind);
    }

    static String countdownText(Context context, Kind kind, boolean picked, int seconds) {
        if (picked) return L10n.f(context, "Removing the picked comments in %1$d", seconds);
        switch (kind) {
            case REPOSTS:
                return L10n.f(context, "Removing all reposts in %1$d", seconds);
            case LIKES:
                return L10n.f(context, "Removing all likes in %1$d", seconds);
            case COMMENTS:
                return L10n.f(context, "Removing all comments in %1$d", seconds);
            case NOTIFICATIONS_AND_SYSTEM:
                return L10n.f(context, "Deleting Activity and system notifications in %1$d", seconds);
            case NOTIFICATIONS:
                return L10n.f(context, "Removing all notifications in %1$d", seconds);
            default:
                return L10n.f(context, "Clearing Favorites in %1$d", seconds);
        }
    }

    /** The countdown to unfollowing, with how many accounts the check found. */
    static String unfollowCountdownText(Context context, int accounts, int seconds) {
        return L10n.f(context, "Accounts to unfollow: %1$d. Starting in %2$d", accounts, seconds);
    }

    /** What the check says when it found nobody to unfollow or couldn't finish. */
    static String checkEndText(Context context, FollowLists.End end) {
        switch (end) {
            case DONE:
                return L10n.t(context, "Everyone you follow follows you back");
            case STOPPED:
                return L10n.t(context, "Cancelled");
            case SIGNED_OUT:
                return L10n.t(context, "Sign in to TikTok first");
            default:
                return L10n.t(context, "Couldn't check who follows you back. Try again.");
        }
    }

    /** As {@link #checkEndText}, when the check read everyone you follow to keep from (#839). */
    static String keepCheckEndText(Context context, FollowLists.End end) {
        switch (end) {
            case DONE:
                return L10n.t(context, "You don't follow anyone");
            case FAILED:
                return L10n.t(context, "Couldn't read who you follow. Try again.");
            default:
                return checkEndText(context, end);
        }
    }

    /**
     * Completed scan totals shared by the preview and the run's box (#663). A missing
     * profile counter and an incomplete scan are different from a hidden account.
     */
    static List<String> checkSummary(Context context, FollowLists.NotFollowingBack found, boolean why) {
        List<String> lines = new ArrayList<>();
        if (found.end != FollowLists.End.DONE) return lines;
        if (found.capped && found.listed > 0) {
            lines.add(L10n.f(context, "Only the first %1$d accounts you follow were checked.", found.listed));
        } else if (found.unlisted() > 0) {
            lines.add(followingGap(context, found.counted, found.listed));
            if (why) {
                lines.add(L10n.t(context, "TikTok leaves banned, deactivated and hidden accounts out of its list."));
            }
        } else if (found.listed >= 0) {
            lines.add(found.counted > 0
                    ? L10n.f(context, "Following: %1$d reported, %2$d scanned.", found.counted, found.listed)
                    : L10n.f(context, "Following scanned: %1$d", found.listed));
        }
        if (found.followersListed >= 0 && found.followersCounted > found.followersListed) {
            lines.add(L10n.f(context, "Followers: %1$d on your profile, %2$d scanned. %3$d missing.",
                    found.followersCounted, found.followersListed, found.followersCounted - found.followersListed));
        }
        return lines;
    }

    private static String followingGap(Context context, int counted, int listed) {
        return L10n.f(context, "TikTok counts %1$d but listed %2$d. %3$d couldn't be checked.",
                counted, listed, counted - listed);
    }

    /** The check's running count, out of TikTok's own count once a reply has given it (#663). */
    static String checkingText(Context context, boolean followers, int count, int counted) {
        if (followers) return L10n.f(context, "Checking your followers: %1$d", count);
        return counted > 0 && counted >= count
                ? L10n.f(context, "Checking who you follow: %1$d of %2$d", count, counted)
                : L10n.f(context, "Checking who you follow: %1$d", count);
    }

    static String progressText(Context context, Kind kind, int count) {
        switch (kind) {
            case NOT_FOLLOWING_BACK:
                return L10n.f(context, "Unfollowed: %1$d", count);
            case REPOSTS:
                return L10n.f(context, "Reposts removed: %1$d", count);
            case LIKES:
                return L10n.f(context, "Likes removed: %1$d", count);
            case COMMENTS:
                return L10n.f(context, "Comments removed: %1$d", count);
            case NOTIFICATIONS_AND_SYSTEM:
            case NOTIFICATIONS:
                return L10n.f(context, "Notifications removed: %1$d", count);
            default:
                return L10n.f(context, "Favorites removed: %1$d", count);
        }
    }

    /**
     * The run box's log line for one item (#650): what it is (a comment's text, a video's caption,
     * an account's handle, or its id when the list gave nothing better) with its date, and what
     * became of it. Null for an item a date range left for its date, which would only crowd the
     * log; the box counts it as checked all the same.
     */
    static String logLine(Context context, Kind kind, Outcome outcome, String id, String label, long seconds,
            int code) {
        String what = label == null ? id : kind == Kind.NOT_FOLLOWING_BACK ? label
                : AccountCleanupSources.mediaLabel(label) ? L10n.t(context, label) : CleanupBox.quoted(label);
        if (seconds > 0) {
            what += " (" + DateFormat.getDateInstance(DateFormat.MEDIUM, L10n.shownLocale(context))
                    .format(new Date(seconds * 1000L)) + ")";
        }
        switch (outcome) {
            case REMOVED:
                return kind == Kind.NOT_FOLLOWING_BACK ? L10n.f(context, "Unfollowed: %1$s", what)
                        : L10n.f(context, "Removed: %1$s", what);
            case SKIPPED:
                return L10n.f(context, "Skipped %1$s: %2$s", what, code != 0
                        ? L10n.f(context, "TikTok refused it (code %1$d)", code)
                        : L10n.t(context, "TikTok refused it"));
            case NO_DATE:
                return L10n.f(context, "Left %1$s: no date", what);
            default:
                return null;
        }
    }

    static String endText(Context context, Kind kind, End end, int count) {
        if (kind != Kind.NOT_FOLLOWING_BACK) return endText(context, end, count);
        switch (end) {
            case DONE:
                return L10n.f(context, "Done. %1$d unfollowed.", count);
            case STOPPED:
                return L10n.f(context, "Stopped. %1$d unfollowed.", count);
            case REFUSED:
                return L10n.f(context, "TikTok refused. %1$d unfollowed.", count);
            case NETWORK:
                return L10n.f(context, "Network error. %1$d unfollowed.", count);
            default:
                return L10n.t(context, "Not available on this TikTok version");
        }
    }

    /**
     * The last word with the items TikTok wouldn't remove one by one, which the run went past
     * (#557). With none skipped it's the same as {@link #endText(Context, Kind, End, int)}.
     */
    static String endText(Context context, Kind kind, End end, int count, int skipped) {
        if (kind == Kind.NOTIFICATIONS_AND_SYSTEM && end == End.UNSUPPORTED) {
            return L10n.f(context, "A notification list is unavailable. Removed %1$d.", count);
        }
        if (skipped <= 0 || kind == Kind.NOT_FOLLOWING_BACK) return endText(context, kind, end, count);
        switch (end) {
            case DONE:
                return L10n.f(context, "Done. %1$d removed, %2$d skipped.", count, skipped);
            case STOPPED:
                return L10n.f(context, "Stopped. %1$d removed, %2$d skipped.", count, skipped);
            case REFUSED:
                return L10n.f(context, "TikTok refused. %1$d removed, %2$d skipped.", count, skipped);
            case NETWORK:
                return L10n.f(context, "Network error. %1$d removed, %2$d skipped.", count, skipped);
            default:
                return L10n.t(context, "Not available on this TikTok version");
        }
    }

    /**
     * As above, with a line for the items a date range left because their list gave no time
     * (#598). With none it's the same.
     */
    static String endText(Context context, Kind kind, End end, int count, int skipped, int undated) {
        String text = endText(context, kind, end, count, skipped);
        if (undated <= 0 || kind == Kind.NOT_FOLLOWING_BACK || end == End.UNSUPPORTED) return text;
        return text + "\n" + L10n.quantity(context, undated, "Skipped one with no date",
                "Skipped %1$s with no date", String.valueOf(undated));
    }

    static String endText(Context context, End end, int count) {
        switch (end) {
            case DONE:
                return count == 0 ? L10n.t(context, "Nothing to remove")
                        : L10n.f(context, "Done. %1$d removed.", count);
            case STOPPED:
                return L10n.f(context, "Stopped. %1$d removed.", count);
            case REFUSED:
                return L10n.f(context, "TikTok refused. %1$d removed.", count);
            case NETWORK:
                return L10n.f(context, "Network error. %1$d removed.", count);
            default:
                return L10n.t(context, "Not available on this TikTok version");
        }
    }

    /** One removal, from its countdown to its last word. */
    private static final class Run {
        private final WeakReference<Context> context;
        /** For text once the settings window is gone; never a screen. */
        private final Context application;
        private final String owner;
        private final Kind kind;
        /** The comments picked from the history, or null for a whole list. */
        private final List<String> picked;
        /** The picked comments' times and texts by cid, for the log, when the picker had them. */
        private final Map<String, Long> pickedTimes = new HashMap<>();
        private final Map<String, String> pickedTexts = new HashMap<>();
        /** The date range, read once as the countdown starts so the run takes what it said. */
        private final CleanupRange range;
        private final Runnable cancel = this::cancel;
        private final Runnable stop = this::stop;
        private volatile CleanupRunner runner;
        /** The running removal's box, from launch on; main thread. */
        CleanupBox box;
        private boolean cancelled;
        /** Set while the follow lists are being checked; Stop sets it. */
        private volatile AtomicBoolean checking;
        /** The check's banner went out of sight, so the check ends without a word. */
        private volatile boolean checkHidden;
        /** Stop was tapped during the check. */
        private volatile boolean checkStopped;
        /** The accounts picked from the check, id to secure id. */
        private Map<String, String> unfollow;
        /** Their handles by id, for the log. */
        private Map<String, String> unfollowHandles = Collections.emptyMap();
        /** The ones this run unfollowed, by id, added on the run's own thread (#663). */
        private final Set<String> unfollowed = Collections.synchronizedSet(new HashSet<>());
        /** What the check couldn't see, for the box (#663). */
        private List<String> summary = Collections.emptyList();
        /** TikTok's own count of the accounts you follow, once the check has heard it. */
        private volatile int counted = -1;
        /** Only a complete following list can report a gap while the followers are read. */
        private volatile int listed = -1;
        /** What every pause of the run is multiplied by: more than 1 for a second try. */
        private int pace = 1;
        /** The check lists everyone you follow and the picks are who stays (#839); main thread. */
        boolean keep;

        Run(Context context, String owner, Kind kind, List<String> picked, List<Comment> pickedComments) {
            this.context = new WeakReference<>(context);
            this.owner = owner;
            Context app = context.getApplicationContext();
            this.application = app != null ? app : context;
            this.kind = kind;
            this.picked = picked;
            if (pickedComments != null) {
                for (Comment comment : pickedComments) {
                    if (comment.postedSeconds > 0) pickedTimes.put(comment.cid, comment.postedSeconds);
                    pickedTexts.put(comment.cid, comment.text);
                }
            }
            this.range = picked == null && kind != Kind.NOT_FOLLOWING_BACK ? CleanupRange.saved()
                    : CleanupRange.EVERYTHING;
        }

        private Context ui() {
            Context shown = context.get();
            return shown != null ? shown : application;
        }

        /** Makes this a second, slower try at the accounts an earlier run left (#663). */
        void again(Again again) {
            unfollow = again.accounts;
            unfollowHandles = again.handles == null ? Collections.emptyMap() : again.handles;
            summary = again.summary == null ? Collections.emptyList() : again.summary;
            pace = RETRY_PACE;
        }

        void tick(int seconds) {
            if (cancelled) return;
            Context ui = ui();
            // The first second puts the banner up; after that the countdown only goes on while
            // its banner is still in sight, so a run never starts unseen.
            boolean first = seconds == COUNTDOWN_SECONDS;
            if (!first && !SettingsActionBanner.showingProgressOf(cancel)) {
                cancelled = true;
                finished(this);
                return;
            }
            if ((first || seconds == 0) && !owner.equals(SignedInUser.id())) {
                if (!first) SettingsActionBanner.dismissProgress(cancel);
                cancel();
                return;
            }
            if (seconds == 0) {
                launch();
                return;
            }
            String text = kind == Kind.NOT_FOLLOWING_BACK ? unfollowCountdownText(ui, unfollow.size(), seconds)
                    : countdownText(ui, kind, picked != null, seconds, range);
            if (!SettingsActionBanner.showProgress(ui, text, L10n.t(ui, "Cancel"), cancel, first)) {
                cancelled = true;
                finished(this);
                return;
            }
            Utils.runOnMainThreadDelayed(() -> tick(seconds - 1), 1_000L);
        }

        private void cancel() {
            if (cancelled || runner != null) return;
            cancelled = true;
            finished(this);
            SettingsActionBanner.showNotice(ui(), L10n.t(ui(), "Cancelled"));
        }

        boolean launched() {
            return runner != null;
        }

        void stop() {
            CleanupRunner started = runner;
            AtomicBoolean check = checking;
            if (started != null) {
                started.stop();
            } else if (check != null) {
                // The check ends on its own thread and says so.
                checkStopped = true;
                check.set(true);
            } else {
                cancel();
            }
        }

        /**
         * Reads the follow lists in the background behind a banner with the running count and
         * Stop. Like the countdown, the check stops once its banner is out of sight.
         */
        void check() {
            Context ui = ui();
            try {
                // A build that can't send the unfollows says so before the lists are read.
                services().network();
            } catch (Failure missing) {
                finished(this);
                SettingsActionBanner.showNotice(ui, endText(ui, kind, missing.end(), 0));
                return;
            }
            AtomicBoolean stopped = new AtomicBoolean();
            checking = stopped;
            if (!SettingsActionBanner.showProgress(ui, checkText(ui, false, 0), L10n.t(ui, "Stop"), stop, true)) {
                checking = null;
                finished(this);
                return;
            }
            FollowLists.CheckProgress progress = new FollowLists.CheckProgress() {
                @Override
                public void following(int count) {
                    checked(stopped, false, count);
                }

                @Override
                public void followingOf(int count, int total) {
                    counted = total;
                    checked(stopped, false, count);
                }

                @Override
                public void followingDone(int count, int total) {
                    listed = count;
                    counted = total;
                }

                @Override
                public void followers(int count) {
                    checked(stopped, true, count);
                }
            };
            boolean everyone = keep;
            background(() -> {
                FollowLists.NotFollowingBack found;
                try {
                    Checker checker = checkerForTests;
                    found = checker != null ? checker.check(stopped, progress)
                            : everyone ? FollowLists.everyoneYouFollow(stopped, progress)
                            : FollowLists.notFollowingBack(stopped, progress);
                } catch (Throwable unexpected) {
                    Logger.printException(() -> "Follow back check stopped on an error", unexpected);
                    found = new FollowLists.NotFollowingBack(new LinkedHashMap<>(), FollowLists.End.FAILED);
                }
                FollowLists.NotFollowingBack result = found;
                Logger.printInfo(() -> "Follow back check ended " + result.end + " with " + result.accounts.size()
                        + ", " + result.unlisted() + " not listed");
                Utils.runOnMainThread(() -> checkEnded(result));
            });
        }

        /**
         * The check's count, and that nobody has gone yet: a climbing number beside a Stop reads
         * as an unfollow run that began before anything was picked (#839).
         */
        private String checkText(Context ui, boolean followers, int count) {
            return checkingText(ui, followers, count, counted) + "\n"
                    + L10n.t(ui, "Nobody is unfollowed until you pick.");
        }

        private void checked(AtomicBoolean stopped, boolean followers, int count) {
            Utils.runOnMainThread(() -> {
                if (stopped.get()) return;
                Context ui = ui();
                String text = checkText(ui, followers, count);
                if (followers && listed >= 0 && counted > listed) text += "\n" + followingGap(ui, counted, listed);
                if (!SettingsActionBanner.showProgress(ui, text, L10n.t(ui, "Stop"), stop, false)) {
                    checkHidden = true;
                    stopped.set(true);
                }
            });
        }

        private void checkEnded(FollowLists.NotFollowingBack found) {
            checking = null;
            boolean inSight = !checkHidden && SettingsActionBanner.showingProgressOf(stop);
            SettingsActionBanner.dismissProgress(stop);
            if (inSight && !checkStopped && found.end == FollowLists.End.DONE && !found.accounts.isEmpty()) {
                if (!owner.equals(SignedInUser.id())) {
                    cancel();
                    return;
                }
                try {
                    UnfollowPicker.Result onPicked = selected -> {
                        if (selected.isEmpty()) {
                            finished(this);
                            return;
                        }
                        unfollow = selected;
                        unfollowHandles = new HashMap<>();
                        for (String id : selected.keySet()) {
                            if (found.handles.containsKey(id)) unfollowHandles.put(id, found.handles.get(id));
                        }
                        summary = checkSummary(ui(), found, true);
                        tick(COUNTDOWN_SECONDS);
                    };
                    if (keep) {
                        UnfollowPicker.showKeep(ui(), found, onPicked);
                    } else {
                        UnfollowPicker.show(ui(), found, onPicked);
                    }
                } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException gone) {
                    Logger.printException(() -> "Could not open the unfollow list", gone);
                    finished(this);
                }
                return;
            }
            finished(this);
            // Stop takes its banner down, so it gets its word; a banner put away any other way
            // ends the check quietly, as a countdown out of sight does.
            if (inSight || checkStopped) {
                Context ui = ui();
                String text = keep ? keepCheckEndText(ui, checkStopped ? FollowLists.End.STOPPED : found.end)
                        : checkEndText(ui, checkStopped ? FollowLists.End.STOPPED : found.end);
                if (!checkStopped && found.end == FollowLists.End.DONE && !keep) {
                    // A partial view of the list can't establish that everyone follows you back.
                    if (found.capped || found.unlisted() > 0) {
                        text = L10n.t(ui, "No one to unfollow in the scanned list.");
                    }
                    for (String line : checkSummary(ui, found, false)) text += "\n" + line;
                }
                SettingsActionBanner.showNotice(ui, text);
            }
        }

        private void launch() {
            Source source;
            try {
                source = kind == Kind.NOT_FOLLOWING_BACK
                        ? AccountCleanupSources.unfollowFor(unfollow, unfollowHandles, services())
                        : picked != null ? AccountCleanupSources.pickedCommentsFor(picked, pickedTimes, pickedTexts, services())
                        : AccountCleanupSources.sourceFor(kind, services());
            } catch (Failure failure) {
                end(failure.end(), 0);
                return;
            }
            int total = kind == Kind.NOT_FOLLOWING_BACK ? unfollow.size() : picked != null ? picked.size() : -1;
            CleanupBox shown = new CleanupBox(kind, picked != null, total, stop);
            box = shown;
            shown.summary(summary);
            if (pace > 1) shown.note(L10n.t(ui(), "Going slower this time"));
            CleanupRunner.Listener heard = new CleanupRunner.Listener() {
                @Override
                public void removed(int count) {
                    Utils.runOnMainThread(() -> {
                        shown.removed(count);
                        // The banner a run falls back on when its box can't show.
                        Context ui = ui();
                        SettingsActionBanner.showProgress(ui, progressText(ui, kind, count),
                                L10n.t(ui, "Stop"), stop, false);
                    });
                }

                @Override
                public void item(String id, String label, Outcome outcome, long seconds, int code) {
                    if (outcome == Outcome.REMOVED && kind == Kind.NOT_FOLLOWING_BACK) unfollowed.add(id);
                    Utils.runOnMainThread(() -> shown.checked(logLine(ui(), kind, outcome, id, label, seconds, code)));
                }

                @Override
                public void away() {
                    Logger.printInfo(() -> "Account cleanup " + kind + " waits for TikTok to be on screen");
                    Utils.runOnMainThread(() -> shown.note(L10n.t(ui(), "Paused while TikTok wasn't on screen")));
                }
            };
            CleanupRunner.Pacer pacer = pacerForTests;
            CleanupRunner started = new CleanupRunner(source,
                    pacer != null ? pacer : new CleanupRunner.LockPacer(), new Random(), heard,
                    range.everything() ? null : range, AccountCleanup::onScreen).slowedBy(pace);
            runner = started;
            Context ui = ui();
            // The countdown's banner gives way to the box, or to a banner with Stop when the box
            // can't show.
            SettingsActionBanner.dismissProgress(cancel);
            if (!shown.show(ui)) {
                SettingsActionBanner.showProgress(ui, progressText(ui, kind, 0), L10n.t(ui, "Stop"), stop, true);
            }
            Runnable work = () -> {
                End end;
                try {
                    end = started.run();
                } catch (Throwable unexpected) {
                    Logger.printException(() -> "Account cleanup stopped on an error", unexpected);
                    end = End.UNSUPPORTED;
                }
                End result = end;
                String refusal = started.lastRefusal();
                // What TikTok answered goes in the log, so a report shows why a run stopped.
                Logger.printInfo(() -> "Account cleanup " + kind + " ended " + result
                        + " after " + started.removed()
                        + (started.skipped() > 0 ? ", " + started.skipped() + " skipped" : "")
                        + (range.everything() ? "" : ", range " + range.saveText()
                        + ", " + started.undated() + " with no time")
                        + (refusal != null ? " (" + refusal + ")" : ""));
                Utils.runOnMainThread(() -> {
                    if (refusal != null && (result == End.REFUSED || result == End.NETWORK)) {
                        shown.note(L10n.f(ui(), "TikTok's answer: %1$s", refusal));
                    }
                    end(result, started.removed(), started.skipped(), started.undated());
                });
            };
            background(work);
        }

        private void end(End end, int count) {
            end(end, count, 0, 0);
        }

        private void end(End end, int count, int skipped, int undated) {
            finished(this);
            SettingsActionBanner.dismissProgress(stop);
            Context ui = ui();
            String text = end == End.STOPPED && count == 0 && skipped == 0 && SignedInUser.id() == null
                    ? L10n.t(ui, "Sign in to TikTok first") : endText(ui, kind, end, count, skipped, undated);
            // The box says it where the run was watched, and stays until it's closed.
            CleanupBox shown = box;
            if (shown != null && kind == Kind.NOT_FOLLOWING_BACK && unfollow != null) leftOver(shown, ui, end);
            if (shown != null && shown.end(text)) {
                lastBox = shown;
                return;
            }
            notice(ui, text);
        }

        /**
         * Says in the box how many of the accounts the check found are still followed, and when
         * TikTok's refusal or the network ended the run, offers a second, slower try at them
         * (#663). A run the reader stopped offers none: the row starts a fresh check.
         */
        private void leftOver(CleanupBox shown, Context ui, End end) {
            Map<String, String> left = new LinkedHashMap<>(unfollow);
            synchronized (unfollowed) {
                left.keySet().removeAll(unfollowed);
            }
            if (left.isEmpty()) return;
            List<String> lines = new ArrayList<>(summary);
            lines.add(L10n.f(ui, "Not unfollowed: %1$d", left.size()));
            shown.summary(lines);
            Logger.printInfo(() -> "Unfollow run left " + left.size() + " of " + unfollow.size());
            if (end != End.REFUSED && end != End.NETWORK) return;
            if (end == End.REFUSED && left.size() > 1) {
                // The run goes in order and stopped at the account TikTok refused, the first one
                // left. It goes last in the second try, so the others get their turn before it.
                String refused = left.keySet().iterator().next();
                left.put(refused, left.remove(refused));
            }
            Map<String, String> handles = unfollowHandles;
            List<String> carried = summary;
            shown.retry(() -> {
                if (owner.equals(SignedInUser.id())) retryUnfollow(ui(), left, handles, carried);
                else notice(ui(), L10n.t(ui(), "Cancelled"));
            });
        }
    }

    /**
     * A notice in the settings window when it's open, a toast anywhere else, one toast for each
     * line so none is cut off.
     */
    private static void notice(Context ui, String text) {
        if (text.indexOf('\n') < 0 || SettingsActionBanner.isOpen(ui)) {
            SettingsActionBanner.showNotice(ui, text);
            return;
        }
        for (String line : text.split("\n")) Utils.showToastShort(line);
    }

    static void resetForTests() {
        synchronized (LOCK) {
            active = null;
        }
        CleanupBox last = lastBox;
        lastBox = null;
        if (last != null) last.close();
        servicesForTests = null;
        pacerForTests = null;
        executorForTests = null;
        checkerForTests = null;
    }
}
