/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Fragment;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.preference.Preference;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.Date;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.SettingsActionBanner;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/** Device-local choices. Settings files and search results never contain a URL or credentials. */
@SuppressWarnings("deprecation")
public final class VideoStoragePreference extends Preference {
    private final VideoStore store;
    private final boolean vault;

    public VideoStoragePreference(Context context, boolean vault) {
        super(context);
        this.vault = vault;
        store = VideoStore.on(context);
        setKey(vault ? "action_locked_videos" : "action_webdav_videos");
        setPersistent(false);
        update();
        setOnPreferenceClickListener(row -> {
            if (vault) showVault();
            else showDestination();
            return true;
        });
    }

    private void update() {
        Context context = getContext();
        boolean enabled = vault ? store.locked() : !store.destination().isEmpty();
        setTitle(vault ? L10n.t(context, "Locked vault") : L10n.t(context, "Upload to WebDAV"));
        setSummary((enabled ? L10n.t(context, "On") : L10n.t(context, "Off")) + "\n" + (vault
                ? L10n.t(context, "Encrypt Hushfeed videos here instead of saving to the gallery or WebDAV. LIVE recordings stay in the gallery. Export before uninstalling.")
                : L10n.t(context, "Upload new gallery videos saved by Hushfeed to an HTTPS folder. Temporary failures get two retries.")));
    }

    private static EditText credentialInput(LinearLayout page, String hint, int type) {
        EditText field = new EditText(page.getContext());
        field.setHint(hint);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | type);
        if (Build.VERSION.SDK_INT >= 26) {
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            field.setImeOptions(field.getImeOptions() | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        SettingsUi.styleEditText(field);
        page.addView(field);
        return field;
    }

    private void showDestination() {
        Context context = getContext();
        if (SettingsUi.dialogOpen(getKey(), context)) return;
        String owner = SignedInUser.id();
        LinearLayout page = new LinearLayout(context);
        int gap = SettingsUi.dp(context, 20);
        page.setPadding(gap, 0, gap, 0);
        page.setOrientation(LinearLayout.VERTICAL);
        EditText folder = credentialInput(page, L10n.t(context, "WebDAV folder (HTTPS)"), InputType.TYPE_TEXT_VARIATION_URI);
        EditText user = credentialInput(page, L10n.t(context, "Username"), InputType.TYPE_TEXT_VARIATION_NORMAL);
        EditText password = credentialInput(page, L10n.t(context, "Password"), InputType.TYPE_TEXT_VARIATION_PASSWORD);
        AlertDialog.Builder builder = new AlertDialog.Builder(context).setTitle(getTitle()).setView(page)
                .setNegativeButton(L10n.t(context, "Cancel"), null)
                .setPositiveButton(L10n.t(context, "Enable"), (dialog, which) -> {
                    if (owner == null || !owner.equals(SignedInUser.id())) {
                        SettingsActionBanner.showNotice(context, L10n.t(context, "Sign in to TikTok first"));
                        return;
                    }
                    String url = folder.getText().toString().trim();
                    String username = user.getText().toString();
                    String secret = password.getText().toString();
                    change(() -> store.configure(owner, url, username, secret));
                });
        if (!store.destination(owner).isEmpty()) builder.setNeutralButton(L10n.t(context, "Disable"), (dialog, which) -> {
            store.disconnect(owner);
            update();
        });
        AlertDialog dialog = builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(ignored -> {
            password.setText("");
            user.setText("");
            folder.setText("");
        });
        dialog.show();
        SettingsUi.dialogOpened(getKey(), context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    private interface Change { void run() throws IOException; }

    private void change(Change task) {
        setEnabled(false);
        if (!Utils.runOnOwnThread("Hushfeed-video-storage", () -> {
            try {
                task.run();
                Utils.runOnMainThread(() -> finish(true));
            } catch (IOException | RuntimeException failure) {
                Utils.runOnMainThread(() -> finish(false));
            }
        })) finish(false);
    }

    private void finish(boolean success) {
        setEnabled(true);
        update();
        Context context = getContext();
        String notice = success ? L10n.t(context, "Saved") : vault
                ? L10n.t(context, "Couldn't save this one. Try again.")
                : L10n.t(context, "Couldn't set up WebDAV. Check the folder and credentials.");
        SettingsActionBanner.showNotice(context, notice);
    }

    private void showVault() {
        Context context = getContext();
        if (SettingsUi.dialogOpen(getKey(), context)) return;
        setEnabled(false);
        if (!Utils.runOnOwnThread("Hushfeed-vault-list", () -> {
            try {
                File[] entries = store.entries();
                String[] labels = new String[entries.length];
                DateFormat time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM);
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = time.format(new Date(entries[i].lastModified())) + " · "
                            + android.text.format.Formatter.formatShortFileSize(context, entries[i].length());
                }
                Utils.runOnMainThread(() -> {
                    setEnabled(true);
                    Activity owner = activity(getContext());
                    if (owner != null && !owner.isFinishing() && !owner.isDestroyed()) showEntries(owner, entries, labels);
                });
            } catch (RuntimeException failure) {
                Utils.runOnMainThread(() -> finish(false));
            }
        })) finish(false);
    }

    private static Activity activity(Context context) {
        for (int depth = 0; depth < 8 && context instanceof ContextWrapper; depth++) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    private void showEntries(Activity activity, File[] entries, String[] labels) {
        Context context = getContext();
        boolean enabled = store.locked();
        KeyguardManager guard = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(getTitle()).setNegativeButton(L10n.t(context, "Close"), null)
                .setPositiveButton(enabled ? L10n.t(context, "Disable") : L10n.t(context, "Enable"), (dialog, which) -> {
                    if (!enabled && (guard == null || !guard.isDeviceSecure())) {
                        SettingsActionBanner.showNotice(context, L10n.t(context, "TikTok can't lock without a phone screen lock"));
                        return;
                    }
                    change(() -> store.lock(!enabled));
                });
        if (entries.length == 0) {
            builder.setMessage(getSummary());
        } else {
            String title = L10n.t(context, "Copy a video to your gallery");
            builder.setTitle(title).setItems(labels, (dialog, index) -> {
                try {
                    Intent ask = guard == null ? null : guard.createConfirmDeviceCredentialIntent(title, null);
                    if (ask == null || !guard.isDeviceSecure()) {
                        SettingsActionBanner.showNotice(context, L10n.t(context, "TikTok can't lock without a phone screen lock"));
                        return;
                    }
                    Export request = new Export();
                    request.entry = entries[index];
                    request.prompt = ask;
                    activity.getFragmentManager().beginTransaction().add(request, null).commit();
                } catch (RuntimeException unavailable) {
                    SettingsActionBanner.showNotice(context, L10n.t(context, "Settings couldn't open"));
                }
            });
        }
        AlertDialog dialog = builder.show();
        SettingsUi.dialogOpened(getKey(), context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    /** The selected entry is held only in memory. A restored or cancelled request never exports. */
    public static final class Export extends Fragment {
        private static final int REQUEST = 0x5641;
        private File entry;
        private Intent prompt;

        @Override public void onCreate(Bundle state) {
            super.onCreate(state);
            if (state == null && entry != null && prompt != null) {
                try {
                    startActivityForResult(prompt, REQUEST);
                    return;
                } catch (RuntimeException failure) {
                    Utils.showToastShort(L10n.t("Settings couldn't open"));
                }
            }
            leave();
        }

        @Override public void onActivityResult(int request, int result, Intent data) {
            if (request != REQUEST) return;
            File selected = entry;
            Activity owner = getActivity();
            leave();
            if (result != Activity.RESULT_OK || selected == null || owner == null) return;
            Context app = owner.getApplicationContext();
            if (!Utils.runOnOwnThread("Hushfeed-vault-export", () -> {
                try {
                    boolean copied = VideoStore.on(app).export(selected, result, (file, name) ->
                            MediaFileWriter.publishForResult(app, file, name, "video/mp4",
                                    DownloadsPatch.getVideoDownloadPath(), true, MediaBudget.MAX_TRANSFER_BYTES));
                    if (copied) {
                        Utils.showToastShort(L10n.t("Video saved"));
                        return;
                    }
                } catch (IOException | RuntimeException failure) {
                    // The encrypted original stays in the vault, including on failed publication.
                }
                failed();
            })) failed();
        }

        private static void failed() {
            Utils.showToastLong(L10n.t("Couldn't save this one. Try again."));
        }

        private void leave() {
            entry = null;
            prompt = null;
            if (getFragmentManager() != null) {
                getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
            }
        }
    }
}
