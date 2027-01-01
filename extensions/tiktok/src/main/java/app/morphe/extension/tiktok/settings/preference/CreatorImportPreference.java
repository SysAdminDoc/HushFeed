/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.preference.Preference;
import android.view.View;

import java.lang.ref.WeakReference;
import java.text.NumberFormat;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.feedfilter.CreatorImport;
import app.morphe.extension.tiktok.feedfilter.RuleEnds;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Import creators to hide (#863), under Creators hidden on this phone: picks a list of accounts
 * and adds them to that list. Nothing is sent to TikTok, so no one is blocked, followed or told.
 * The names already there, or already hidden by Blocked creators, are counted and left out, and
 * the notice offers Undo.
 *
 * <p>The picker answers the settings page and the file is read on a {@link DocumentOperation}
 * worker, as the likes export does, so a file app that keeps it waiting can't hold the row.
 */
@SuppressWarnings("deprecation")
public final class CreatorImportPreference extends Preference {
    static final int REQUEST_PICK = 7381;
    static final String KEY = "action_import_creators_to_hide";

    private static final AtomicBoolean BUSY = new AtomicBoolean();
    private static final CopyOnWriteArrayList<WeakReference<CreatorImportPreference>> ROWS =
            new CopyOnWriteArrayList<>();
    /** The picker is open. Main thread only. */
    private static boolean picking;
    /** The read the row waits on. Main thread only. */
    private static DocumentOperation reading;

    public CreatorImportPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, "Import creators to hide"));
        ROWS.add(new WeakReference<>(this));
        refreshState();
        setOnPreferenceClickListener(preference -> {
            if (offersStop()) stopWaiting(getContext());
            else if (!BUSY.get() && !picking && !heldAfterStop()) TikTokPreferenceFragment.openCreatorImportPicker();
            return true;
        });
    }

    static void pickFile(TikTokPreferenceFragment fragment) {
        if (BUSY.get() || picking) return;
        // A CSV, a text file or TikTok's zip: file apps type them several ways, so every file is
        // offered and the read checks what it is.
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .setType("*/*");
        picking = true;
        refreshRows();
        try {
            fragment.startActivityForResult(intent, REQUEST_PICK);
        } catch (RuntimeException failure) {
            picking = false;
            refreshRows();
            Logger.printException(() -> "Could not open the creator list picker", failure);
            SettingsActionBanner.showNotice(fragment.getActivity(), L10n.t(
                    "This phone has no file picker, so there's no way to choose a file here"));
        }
    }

    static boolean onResult(TikTokPreferenceFragment fragment, int request, int result, Intent data) {
        if (request != REQUEST_PICK) return false;
        picking = false;
        Activity activity = fragment.getActivity();
        if (result != Activity.RESULT_OK || data == null || data.getData() == null
                || activity == null || !BUSY.compareAndSet(false, true)) {
            refreshRows();
            return true;
        }
        Context context = activity.getApplicationContext();
        WeakReference<Activity> window = new WeakReference<>(activity);
        Uri uri = data.getData();
        refreshRows();
        reading = DocumentOperation.start(DocumentOperation.Kind.CREATOR_LIST_FILE, file -> {
            try {
                CreatorImport.Names names = CreatorImport.read(file.openForRead(context.getContentResolver(), uri));
                // Stopped while the file app had it: the stop gave the row back and said so.
                if (!file.commit()) return;
                Utils.runOnMainThread(() -> {
                    finish();
                    add(TikTokPreferenceFragment.reportWindow(window, context), names);
                });
            } catch (Exception failure) {
                if (file.isStopped()) return;
                if (failure instanceof CreatorImport.Rejected) {
                    Logger.printInfo(() -> "Creator list refused: " + failure.getMessage());
                } else {
                    Logger.printException(() -> "Could not read a creator list", failure);
                }
                Utils.runOnMainThread(() -> {
                    finish();
                    SettingsActionBanner.showNotice(TikTokPreferenceFragment.reportWindow(window, context),
                            failureMessage(context, failure));
                });
            }
        }, CreatorImportPreference::refreshRows);
        if (reading == null) {
            boolean held = DocumentOperation.busy(DocumentOperation.Kind.CREATOR_LIST_FILE);
            finish();
            SettingsActionBanner.showNotice(activity, held
                    ? L10n.t(context, "The file app still has the last file. Try again once it lets go, or restart TikTok.")
                    : L10n.t(context, "Couldn't start the import. Try again in a moment."));
        }
        return true;
    }

    /** Adds the names to Creators hidden on this phone and says what came of it, with Undo. */
    static void add(Context window, CreatorImport.Names names) {
        if (names.names.isEmpty() && names.more == 0) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "No accounts found in that file. Choose another one."));
            return;
        }
        String before = Settings.LOCAL_HIDDEN_CREATORS.get();
        CreatorImport.Merge merge = CreatorImport.merge(before, names);
        if (merge.added > 0 && !Settings.LOCAL_HIDDEN_CREATORS.save(merge.value)) {
            SettingsActionBanner.showNotice(window, L10n.t(window, "This change couldn't be saved. Try again."));
            return;
        }
        RuleEnds.saved(Settings.LOCAL_HIDDEN_CREATORS, before, merge.value, 0);
        String said = message(window, merge);
        if (merge.added == 0) {
            SettingsActionBanner.showNotice(window, said);
            return;
        }
        SettingsActionBanner.showUndo(window, said, () -> {
            if (!Settings.LOCAL_HIDDEN_CREATORS.save(before)) {
                throw new IllegalStateException("Creators hidden on this phone couldn't be put back");
            }
        });
    }

    static String message(Context context, CreatorImport.Merge merge) {
        String said = L10n.f(context, "Creators added: %1$d. Already hidden: %2$d.", merge.added, merge.already);
        if (merge.full > 0) said += "\n" + L10n.f(context, "The list is full, so %1$d weren't added.", merge.full);
        return said;
    }

    static String failureMessage(Context context, Exception failure) {
        if (failure instanceof CreatorImport.Rejected
                && ((CreatorImport.Rejected) failure).reason == CreatorImport.Reason.TOO_LARGE) {
            return L10n.f(context, "That file is larger than %1$s MB. Choose the JSON file from the export.",
                    NumberFormat.getIntegerInstance().format(CreatorImport.MAX_BYTES / (1024 * 1024)));
        }
        return L10n.t(context, "Couldn't read that file. Choose it again.");
    }

    private static boolean offersStop() {
        DocumentOperation acting = reading;
        return acting != null && acting.offersStop();
    }

    private static boolean heldAfterStop() {
        return DocumentOperation.heldAfterStop(DocumentOperation.Kind.CREATOR_LIST_FILE);
    }

    /** Stops waiting on a file app that has kept the read waiting. */
    private static void stopWaiting(Context window) {
        DocumentOperation acting = reading;
        if (acting == null || acting.stop() != DocumentOperation.Stage.STOPPED) {
            refreshRows();
            return;
        }
        finish();
        SettingsActionBanner.showNotice(window, L10n.t(window,
                "Stopped waiting for the file app. Nothing was imported."));
    }

    private static void finish() {
        BUSY.set(false);
        reading = null;
        refreshRows();
    }

    private static void refreshRows() {
        for (WeakReference<CreatorImportPreference> held : ROWS) {
            CreatorImportPreference row = held.get();
            if (row == null) ROWS.remove(held);
            else row.refreshState();
        }
    }

    private void refreshState() {
        Context context = getContext();
        boolean stoppable = offersStop();
        boolean held = !BUSY.get() && heldAfterStop();
        setEnabled(stoppable || !BUSY.get() && !picking && !held);
        setSummary(stoppable ? L10n.t(context, "Still waiting for the file app. Tap to stop waiting.")
                : BUSY.get() ? L10n.t(context, "Reading the file")
                : held ? L10n.t(context,
                        "Waiting for the file app to let go of the last file. Restart TikTok if it doesn't.")
                : L10n.t(context, "Adds the accounts in a file to Creators hidden on this phone: a following "
                        + "or blocked list Hushfeed saved, a text file with one @username or profile link "
                        + "per line, or your TikTok data export in JSON format, whose block list is read. "
                        + "Nothing is sent to TikTok."));
    }

    @Override
    protected void onBindView(View view) {
        refreshState();
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }
}
