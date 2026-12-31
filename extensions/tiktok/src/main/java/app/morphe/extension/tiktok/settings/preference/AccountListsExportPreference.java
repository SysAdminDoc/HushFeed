/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.preference.Preference;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.privacy.AccountCleanup;
import app.morphe.extension.tiktok.privacy.AccountListExport;
import app.morphe.extension.tiktok.privacy.AccountListExport.AccountList;
import app.morphe.extension.tiktok.privacy.CleanupRunner.End;
import app.morphe.extension.tiktok.privacy.PostDelete;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Export your account lists (#863), beside the Privacy page's removals: a tap lists what the
 * removals can read, all picked, and Export reads each picked list in the background with a
 * running count and Stop, then saves it as a CSV file in Download/Hushfeed. Nothing is removed,
 * so there's no countdown. A stop or a refusal keeps what was read, and the notice says the file
 * is partial.
 */
@SuppressWarnings("deprecation")
public final class AccountListsExportPreference extends Preference {
    static final String KEY = "action_export_account_lists";

    /** The run on screen now: Stop sets it. */
    private static volatile AtomicBoolean stop;
    /** The running count the banner said last, for a tap that brings the banner back. */
    private static volatile String lastProgress;
    private static final Runnable STOP = () -> {
        AtomicBoolean running = stop;
        if (running != null) running.set(true);
    };

    public AccountListsExportPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, "Export your account lists"));
        setSummary(L10n.t(context, "Saves your reposts, likes, Favorites, comments, following and blocked "
                + "accounts as CSV files in Download/Hushfeed, one per list. Nothing is removed."));
        setOnPreferenceClickListener(preference -> {
            choose(getContext());
            return true;
        });
    }

    /** The picker, or the running export's banner with its Stop when one is under way. */
    static void choose(Context window) {
        if (stop != null) {
            String shown = lastProgress;
            if (shown != null) SettingsActionBanner.showProgress(window, shown, L10n.t(window, "Stop"), STOP, true);
            return;
        }
        if (SignedInUser.id() == null) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "Sign in to TikTok first"));
            return;
        }
        if (FollowListExportPreference.RUNNING.get()) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "A list is already being read"));
            return;
        }
        if (AccountCleanup.running() || PostDelete.running()) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "A removal is already running"));
            return;
        }
        AccountList[] lists = AccountList.values();
        List<String> labels = new ArrayList<>();
        for (AccountList list : lists) labels.add(label(window, list));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(window, android.R.layout.simple_list_item_multiple_choice, labels);
        AlertDialog dialog = new AlertDialog.Builder(window)
                .setCustomTitle(SettingsUi.dialogTitle(window, L10n.t(window, "Pick the lists to export")))
                .setAdapter(adapter, null)
                .setNegativeButton(L10n.t(window, "Cancel"), null)
                .setNeutralButton(L10n.t(window, "Pick all"), null)
                .setPositiveButton(exportLabel(window, lists.length), null)
                .create();
        dialog.show();
        SettingsUi.dialogOpened("hushfeed_account_lists_picker", window, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);

        ListView rows = dialog.getListView();
        rows.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        // Every list starts picked: a copy of everything is what the row is for.
        for (int i = 0; i < lists.length; i++) rows.setItemChecked(i, true);
        Button all = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        Button export = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Runnable refresh = () -> {
            int count = rows.getCheckedItemCount();
            export.setEnabled(count > 0);
            export.setText(exportLabel(window, count));
            all.setText(count == lists.length ? L10n.t(window, "Clear all") : L10n.t(window, "Pick all"));
        };
        refresh.run();
        rows.setOnItemClickListener((parent, row, position, id) -> refresh.run());
        all.setOnClickListener(view -> {
            boolean check = rows.getCheckedItemCount() != lists.length;
            for (int i = 0; i < lists.length; i++) rows.setItemChecked(i, check);
            refresh.run();
        });
        export.setOnClickListener(view -> {
            List<AccountList> picked = new ArrayList<>();
            for (int i = 0; i < lists.length; i++) if (rows.isItemChecked(i)) picked.add(lists[i]);
            if (picked.isEmpty()) return;
            dialog.dismiss();
            start(window, picked);
        });
    }

    private static String exportLabel(Context context, int count) {
        return L10n.f(context, "Export (%1$d)", count);
    }

    /** What the picker, the banner and the notice call a list. */
    static String label(Context context, AccountList list) {
        switch (list) {
            case REPOSTS:
                return L10n.t(context, "Reposts");
            case LIKES:
                return L10n.t(context, "Likes");
            case FAVORITES:
                return L10n.t(context, "Favorites");
            case COMMENTS:
                return L10n.t(context, "Comments");
            case FOLLOWING:
                return L10n.t(context, "Following");
            default:
                return L10n.t(context, "Blocked accounts");
        }
    }

    static String progressText(Context context, AccountList list, int count) {
        return L10n.f(context, "Exporting: %1$s (%2$s)", label(context, list),
                NumberFormat.getIntegerInstance().format(count));
    }

    /** Reads and saves each picked list in turn on a thread of its own. */
    static void start(Context window, List<AccountList> lists) {
        if (SignedInUser.id() == null) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "Sign in to TikTok first"));
            return;
        }
        // The follow list export and Follow history's Update now share this, so the following
        // list is never read twice at once.
        if (!FollowListExportPreference.RUNNING.compareAndSet(false, true)) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "A list is already being read"));
            return;
        }
        AtomicBoolean stopped = new AtomicBoolean();
        stop = stopped;
        Context app = window.getApplicationContext() != null ? window.getApplicationContext() : window;
        WeakReference<Context> shown = new WeakReference<>(window);
        String handle = SignedInUser.handle();
        String stamp = LogBufferManager.fileTimestamp();
        lastProgress = progressText(window, lists.get(0), 0);
        SettingsActionBanner.showProgress(window, lastProgress, L10n.t(window, "Stop"), STOP, true);
        boolean started = Utils.runOnOwnThread("Hushfeed-account-lists", () -> {
            String notice;
            try {
                notice = run(app, lists, handle, stamp, stopped, (list, count) -> Utils.runOnMainThread(() -> {
                    Context where = where(shown, app);
                    if (stop == stopped && !stopped.get()) {
                        lastProgress = progressText(where, list, count);
                        SettingsActionBanner.showProgress(where, lastProgress, L10n.t(where, "Stop"), STOP, false);
                    }
                }));
            } catch (Throwable unexpected) {
                Logger.printException(() -> "Account list export stopped on an error", unexpected);
                notice = L10n.t(app, "Couldn't read the list. Try again in a moment.");
            }
            String said = notice;
            Utils.runOnMainThread(() -> {
                SettingsActionBanner.dismissProgress(STOP);
                if (stop == stopped) {
                    stop = null;
                    lastProgress = null;
                }
                FollowListExportPreference.RUNNING.set(false);
                notice(where(shown, app), said);
            });
        });
        if (!started) {
            SettingsActionBanner.dismissProgress(STOP);
            stop = null;
            lastProgress = null;
            FollowListExportPreference.RUNNING.set(false);
            SettingsActionBanner.showNotice(window, L10n.t(window, "Couldn't read the list. Try again in a moment."));
        }
    }

    /** Hears each list's running count, on the reading thread. */
    interface Counted {
        void read(AccountList list, int count);
    }

    /**
     * Reads and saves the lists on the caller's thread and says how it went. A list that this
     * TikTok build can't read is said and passed over; a stop, a refusal or a file that couldn't
     * be written ends the run, keeping what was read of the list it was on.
     */
    static String run(Context context, List<AccountList> lists, String handle, String stamp, AtomicBoolean stopped,
            Counted counted) {
        List<String> saved = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        String folder = null;
        for (AccountList list : lists) {
            if (stopped.get()) break;
            counted.read(list, 0);
            AccountListExport.Result result = AccountListExport.read(list, stopped, count -> counted.read(list, count));
            String name = label(context, list);
            if (result.rows.isEmpty() && result.end != End.DONE) {
                if (result.end == End.STOPPED) {
                    if (SignedInUser.id() == null) notes.add(L10n.t(context, "Sign in to TikTok first"));
                    break;
                }
                notes.add(L10n.f(context, "%1$s couldn't be read. Try again in a moment.", name));
                if (result.end == End.UNSUPPORTED) continue;
                break;
            }
            String where;
            try {
                where = GateReportExport.write(context, AccountListExport.csv(list, result.rows),
                        AccountListExport.fileName(list, handle, stamp), "text/csv");
            } catch (IOException | RuntimeException failure) {
                Logger.printException(() -> "Could not save the " + list + " list", failure);
                notes.add(L10n.t(context, "The file couldn't be saved. Try again."));
                break;
            }
            int slash = where.lastIndexOf('/');
            folder = slash > 0 ? where.substring(0, slash) : where;
            saved.add(L10n.f(context, "%1$s (%2$s)", name, NumberFormat.getIntegerInstance().format(result.rows.size())));
            if (result.capped) {
                String first = NumberFormat.getIntegerInstance().format(result.rows.size());
                // The older line is worded for accounts in some languages, so the video lists get their own.
                notes.add(list == AccountList.FOLLOWING || list == AccountList.BLOCKED
                        ? L10n.f(context, "Only the first %1$s are in the file.", first)
                        : L10n.f(context, "Only the first %1$s rows are in the file.", first));
            }
            if (result.end == End.STOPPED) {
                notes.add(L10n.t(context, "It stopped before the end of the list, so the file is partial."));
                break;
            }
            if (result.end != End.DONE) {
                notes.add(L10n.t(context, "TikTok stopped answering before the end of the list, so the file is partial."));
                if (result.end != End.UNSUPPORTED) break;
            }
        }
        List<String> lines = new ArrayList<>();
        if (folder != null) {
            lines.add(L10n.f(context, "Saved to %1$s", folder));
            lines.add(TextUtils.join(", ", saved));
        }
        lines.addAll(notes);
        if (lines.isEmpty()) lines.add(L10n.t(context, "Cancelled"));
        return TextUtils.join("\n", lines);
    }

    private static Context where(WeakReference<Context> shown, Context app) {
        Context window = shown.get();
        return window != null ? window : app;
    }

    /**
     * A notice in the settings window when it's open, a toast anywhere else, one toast for each
     * line so none is cut off.
     */
    private static void notice(Context window, String text) {
        if (text.indexOf('\n') < 0 || SettingsActionBanner.isOpen(window)) {
            SettingsActionBanner.showNotice(window, text);
            return;
        }
        for (String line : text.split("\n")) Utils.showToastShort(line);
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }

    static void resetForTests() {
        stop = null;
        lastProgress = null;
    }
}
