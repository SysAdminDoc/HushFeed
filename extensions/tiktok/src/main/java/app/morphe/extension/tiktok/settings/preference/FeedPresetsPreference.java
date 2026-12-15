/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.preference.Preference;
import android.preference.PreferenceGroup;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.settings.FeedPresets;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * The four preset rows on Backup and restore (#685): apply a preset after a preview of what it
 * changes, save the current settings as one, and move one in and out as a file. A preset changes
 * only its own settings, and only those a page shows; the banner's Undo puts them back.
 */
@SuppressWarnings("deprecation")
public final class FeedPresetsPreference extends Preference {
    static final String APPLY = "action_preset_apply";
    static final String SAVE = "action_preset_save";
    static final String EXPORT = "action_preset_export";
    static final String IMPORT = "action_preset_import";
    static final int REQUEST_IMPORT = 7371;

    private static volatile boolean busy;

    private FeedPresetsPreference(TikTokPreferenceFragment fragment, String key, String title, String summary) {
        super(fragment.getActivity());
        setKey(key);
        setPersistent(false);
        setTitle(L10n.t(fragment.getActivity(), title));
        setSummary(L10n.t(fragment.getActivity(), summary));
        WeakReference<TikTokPreferenceFragment> owner = new WeakReference<>(fragment);
        setOnPreferenceClickListener(preference -> {
            TikTokPreferenceFragment page = owner.get();
            if (page != null && page.getActivity() != null) act(page, key);
            return true;
        });
    }

    /** The heading and the four rows, at the end of [group]. */
    public static void addTo(TikTokPreferenceFragment fragment, PreferenceGroup group) {
        Preference[] rows = {
                new SectionHeadingPreference(fragment.getActivity(), "Presets"),
                new FeedPresetsPreference(fragment, APPLY, "Apply a preset",
                        "Viewer, Privacy, Creator, Research or one of yours. Only its own settings change, "
                                + "and you see each change first."),
                new FeedPresetsPreference(fragment, SAVE, "Save current settings as a preset",
                        "Keeps every setting you changed from its default under a name, to apply later or share."),
                new FeedPresetsPreference(fragment, EXPORT, "Export a preset",
                        "Saves a preset as a file in Download/Hushfeed, for another phone or a friend."),
                new FeedPresetsPreference(fragment, IMPORT, "Import a preset",
                        "Choose a preset file. It's added to your presets, and you see what it changes before anything does."),
        };
        for (Preference row : rows) {
            row.setOrder(group.getPreferenceCount());
            group.addPreference(row);
        }
    }

    private static void act(TikTokPreferenceFragment fragment, String key) {
        Activity window = fragment.getActivity();
        switch (key) {
            case APPLY:
                pick(window, L10n.t(window, "Apply a preset"), preset -> preview(fragment, preset));
                break;
            case SAVE:
                askName(fragment);
                break;
            case EXPORT:
                pick(window, L10n.t(window, "Export a preset"),
                        preset -> SettingsActionBanner.showNotice(window, export(window, preset)));
                break;
            default:
                pickFile(fragment);
                break;
        }
    }

    private interface Picked {
        void on(FeedPresets.Preset preset);
    }

    /** Every preset to choose from: the four built in, then the ones saved here. */
    static List<FeedPresets.Preset> choices() {
        List<FeedPresets.Preset> presets = new ArrayList<>(FeedPresets.builtIns());
        presets.addAll(FeedPresets.saved());
        return presets;
    }

    /** How a preset is named on screen: a built-in one in the settings' language, a saved one as typed. */
    static String shownName(Context context, FeedPresets.Preset preset) {
        return preset.builtIn ? L10n.t(context, preset.name) : preset.name;
    }

    private static void pick(Activity window, String title, Picked picked) {
        List<FeedPresets.Preset> presets = choices();
        CharSequence[] names = new CharSequence[presets.size()];
        for (int index = 0; index < names.length; index++) names[index] = shownName(window, presets.get(index));
        AlertDialog dialog = new AlertDialog.Builder(window)
                .setTitle(title)
                .setItems(names, (ignored, which) -> picked.on(presets.get(which)))
                .setNegativeButton(L10n.t(window, "Cancel"), null)
                .show();
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    /**
     * The preview: each setting the preset would change, as its row names it, with the value it
     * would take. A switch TikTok's servers can tell apart is marked as its row is. Apply makes
     * the changes, and a saved preset can be deleted from here.
     */
    static void preview(TikTokPreferenceFragment fragment, FeedPresets.Preset preset) {
        Activity window = fragment.getActivity();
        if (window == null) return;
        Map<String, TikTokPreferenceFragment.SettingRow> rows = fragment.settingRows();
        List<FeedPresets.Change> changes = FeedPresets.changes(preset, rows.keySet());
        String name = shownName(window, preset);
        AlertDialog.Builder builder = new AlertDialog.Builder(window).setTitle(name);
        if (changes.isEmpty()) {
            builder.setMessage(L10n.t(window, "Your settings already match this preset"))
                    .setPositiveButton(L10n.t(window, "Close"), null);
        } else {
            builder.setMessage(previewText(window, changes, rows))
                    .setPositiveButton(L10n.t(window, "Apply"), (ignored, which) -> apply(fragment, preset, rows))
                    .setNegativeButton(L10n.t(window, "Cancel"), null);
        }
        if (!preset.builtIn) {
            builder.setNeutralButton(L10n.t(window, "Delete"), (ignored, which) ->
                    SettingsActionBanner.showNotice(window, FeedPresets.delete(preset.name)
                            ? L10n.f(window, "%1$s deleted", name)
                            : L10n.t(window, "Couldn't delete that preset. Try again.")));
        }
        AlertDialog dialog = builder.show();
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    /**
     * The changes under the page each is on, pages in the order the settings list them, one line
     * per change ("Title: value"), and a closing line when TikTok can see any of them. Two pages
     * can each have a row called Hide TikTok Shop, and the page under it tells them apart.
     */
    static String previewText(Context context, List<FeedPresets.Change> changes,
            Map<String, TikTokPreferenceFragment.SettingRow> rows) {
        Map<String, StringBuilder> pages = new java.util.LinkedHashMap<>();
        for (TikTokPreferenceFragment.SettingRow row : rows.values()) {
            if (!pages.containsKey(row.page)) pages.put(row.page, new StringBuilder());
        }
        boolean seen = false;
        for (FeedPresets.Change change : changes) {
            TikTokPreferenceFragment.SettingRow row = rows.get(change.setting.key);
            if (row == null) continue;
            boolean marked = RowMarks.TIKTOK_SEES.contains(change.setting.key);
            seen |= marked;
            pages.get(row.page).append('\n').append(marked ? "! " : "").append(row.title).append(": ")
                    .append(valueText(context, change.to, row));
        }
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, StringBuilder> page : pages.entrySet()) {
            if (page.getValue().length() == 0) continue;
            if (text.length() > 0) text.append("\n\n");
            text.append(page.getKey()).append(page.getValue());
        }
        if (seen) text.append("\n\n! ").append(L10n.t(context, "TikTok can see this."));
        return text.toString();
    }

    /** A value the way its row shows it: On or Off, a choice's label, a number, or that text changes. */
    static String valueText(Context context, Object value, @Nullable TikTokPreferenceFragment.SettingRow row) {
        if (value instanceof Boolean) return L10n.t(context, (Boolean) value ? "On" : "Off");
        String raw = value instanceof Enum<?> ? ((Enum<?>) value).name() : String.valueOf(value);
        if (row != null && row.labels != null && row.labels.containsKey(raw)) return row.labels.get(raw);
        if (value instanceof Number) return raw;
        return L10n.t(context, "your text");
    }

    private static void apply(TikTokPreferenceFragment fragment, FeedPresets.Preset preset,
            Map<String, TikTokPreferenceFragment.SettingRow> rows) {
        Activity activity = fragment.getActivity();
        if (activity == null || busy) return;
        Context context = activity.getApplicationContext();
        WeakReference<Activity> window = new WeakReference<>(activity);
        java.util.Set<String> onPages = new java.util.HashSet<>(rows.keySet());
        busy = true;
        AbstractPreferenceFragment.settingImportInProgress = true;
        boolean accepted = Utils.runOnBackgroundThread(() -> {
            FeedPresets.Result result = null;
            Exception failure = null;
            try {
                result = FeedPresets.apply(preset, onPages);
            } catch (Exception error) {
                failure = error;
            }
            FeedPresets.Result done = result;
            Exception failed = failure;
            Utils.runOnMainThread(() -> applied(TikTokPreferenceFragment.reportWindow(window, context), done, failed));
        });
        if (!accepted) {
            busy = false;
            AbstractPreferenceFragment.settingImportInProgress = false;
            SettingsActionBanner.showNotice(activity, L10n.t(activity, "That preset couldn't be applied. Nothing was changed."));
        }
    }

    private static void applied(Context context, @Nullable FeedPresets.Result result, @Nullable Exception error) {
        busy = false;
        AbstractPreferenceFragment.settingImportInProgress = false;
        if (result == null) {
            Logger.printException(() -> "Could not apply the preset", error);
            SettingsActionBanner.showNotice(context, L10n.t(context, "That preset couldn't be applied. Nothing was changed."));
            return;
        }
        if (result.changedCount() == 0) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "Your settings already match this preset"));
            return;
        }
        // The rows and the restart row catch up first, so a switch that needs a restart has its
        // button on the page before the banner offers Undo.
        TikTokPreferenceFragment.onSettingsBatchChanged(result.previousValues);
        SettingsActionBanner.showUndo(context, L10n.t(context, "Preset applied"), () -> undo(context, result));
    }

    private static void undo(Context context, FeedPresets.Result result) {
        AbstractPreferenceFragment.settingImportInProgress = true;
        boolean accepted = Utils.runOnBackgroundThread(() -> {
            try {
                FeedPresets.Result undone = FeedPresets.undo(result);
                Utils.runOnMainThread(() -> {
                    AbstractPreferenceFragment.settingImportInProgress = false;
                    TikTokPreferenceFragment.onSettingsBatchChanged(undone.previousValues);
                    SettingsActionBanner.showNotice(context, L10n.t(context, "Settings put back"));
                });
            } catch (Exception error) {
                Utils.runOnMainThread(() -> {
                    AbstractPreferenceFragment.settingImportInProgress = false;
                    Logger.printException(() -> "Could not undo the preset", error);
                    SettingsActionBanner.showNotice(context, L10n.t(context, "Couldn't undo that. Try again."));
                });
            }
        });
        if (!accepted) {
            AbstractPreferenceFragment.settingImportInProgress = false;
            SettingsActionBanner.showNotice(context, L10n.t(context, "Couldn't undo that. Try again."));
        }
    }

    // ---- Save current settings ----------------------------------------------------------------

    private static void askName(TikTokPreferenceFragment fragment) {
        Activity window = fragment.getActivity();
        EditText field = new EditText(window);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setHint(L10n.t(window, "Preset name"));
        SettingsUi.styleEditText(field);
        SettingsUi.labelEditor(field, L10n.t(window, "Preset name"));
        // The field in a column inset like the title, as the other text dialogs have it, so the
        // reason a name is refused goes under the field. Handed over bare, the field ran to the
        // dialog's edges and the reason was drawn over the typed name.
        LinearLayout form = new LinearLayout(window);
        form.setOrientation(LinearLayout.VERTICAL);
        int inset = SettingsUi.dp(window, 22);
        form.setPadding(inset, SettingsUi.dp(window, 8), inset, 0);
        form.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(window)
                .setTitle(L10n.t(window, "Save current settings as a preset"))
                .setView(form)
                .setPositiveButton(L10n.t(window, "Save"), null)
                .setNegativeButton(L10n.t(window, "Cancel"), null)
                .create();
        // The dialog is for typing a name, so the keyboard comes up with it, as it does for
        // every other text setting. Without this the field took focus and the keyboard stayed down.
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
        SettingsUi.styleStandardAlertDialog(dialog);
        SettingsUi.submitOnDone(field, dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String problem = saveCurrent(field.getText().toString());
            if (problem != null) {
                SettingsUi.reportFieldError(field, problem);
                return;
            }
            dialog.dismiss();
            SettingsActionBanner.showNotice(window, L10n.t(window, "Preset saved"));
        });
        field.requestFocus();
    }

    /** Saves the current settings under [typed], or says in the settings' language why it can't. */
    @Nullable
    static String saveCurrent(String typed) {
        String name = FeedPresets.cleanName(typed);
        if (name.isEmpty()) return L10n.t("Type a name for the preset");
        for (FeedPresets.Preset builtIn : FeedPresets.builtIns()) {
            if (builtIn.name.equalsIgnoreCase(name) || L10n.t(builtIn.name).equalsIgnoreCase(name)) {
                return L10n.t("A built-in preset has that name. Pick another.");
            }
        }
        FeedPresets.Preset preset = FeedPresets.fromCurrent(name);
        if (preset.size() == 0) return L10n.t("Every setting is at its default, so there's nothing to save.");
        if (FeedPresets.savedNamed(name) == null && FeedPresets.saved().size() >= FeedPresets.MAX_SAVED) {
            return L10n.f("You can keep %1$d presets. Delete one first.", FeedPresets.MAX_SAVED);
        }
        return FeedPresets.save(preset) ? null : L10n.t("The preset couldn't be saved. Try again.");
    }

    // ---- Files --------------------------------------------------------------------------------

    /** Writes the preset to Download/Hushfeed and says where it went, or that it couldn't. */
    static String export(Context context, FeedPresets.Preset preset) {
        try {
            String where = GateReportExport.write(context, FeedPresets.toFile(preset),
                    fileName(shownName(context, preset)), "application/json");
            return L10n.f(context, "Preset saved to %1$s", where);
        } catch (IOException | org.json.JSONException | RuntimeException failure) {
            Logger.printException(() -> "Could not save the preset file", failure);
            return L10n.t(context, "The file couldn't be saved. Try again.");
        }
    }

    /** hushfeed-preset-<name>-<time>.json, the name cut down to letters, digits and dashes. */
    static String fileName(String name) {
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{Nd}]+", "-").replaceAll("^-+|-+$", "");
        if (slug.length() > 24) slug = slug.substring(0, 24).replaceAll("-+$", "");
        return "hushfeed-preset-" + (slug.isEmpty() ? "" : slug + "-") + LogBufferManager.fileTimestamp() + ".json";
    }

    private static void pickFile(TikTokPreferenceFragment fragment) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        try {
            fragment.startActivityForResult(intent, REQUEST_IMPORT);
        } catch (RuntimeException noPicker) {
            Logger.printException(() -> "No file picker for a preset", noPicker);
            SettingsActionBanner.showNotice(fragment.getActivity(),
                    L10n.t(fragment.getActivity(), "Couldn't open the file picker to import. Try again."));
        }
    }

    /** The picked preset file: read off the main thread, kept, then previewed. */
    static boolean onResult(TikTokPreferenceFragment fragment, int request, int result, Intent data) {
        if (request != REQUEST_IMPORT) return false;
        Activity activity = fragment.getActivity();
        Uri uri = data == null ? null : data.getData();
        if (result != Activity.RESULT_OK || uri == null || activity == null) return true;
        Context context = activity.getApplicationContext();
        WeakReference<Activity> window = new WeakReference<>(activity);
        boolean accepted = Utils.runOnBackgroundThread(() -> {
            String message;
            FeedPresets.Preset kept = null;
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                FeedPresets.Imported imported = FeedPresets.fromFile(read(input));
                FeedPresets.Preset preset = uniqueName(imported.preset);
                if (FeedPresets.savedNamed(preset.name) == null
                        && FeedPresets.saved().size() >= FeedPresets.MAX_SAVED) {
                    message = L10n.f(context, "You can keep %1$d presets. Delete one first.", FeedPresets.MAX_SAVED);
                } else if (!FeedPresets.save(preset)) {
                    message = L10n.t(context, "The preset couldn't be saved. Try again.");
                } else {
                    kept = FeedPresets.savedNamed(preset.name);
                    message = imported.leftOut == 0 ? L10n.f(context, "%1$s added", preset.name)
                            : L10n.f(context, "%1$s added. Settings a preset can't change were left out: %2$d",
                            preset.name, imported.leftOut);
                }
            } catch (FeedPresets.RejectedFile rejected) {
                message = L10n.t(context, rejected.reason);
            } catch (IOException | RuntimeException unreadable) {
                Logger.printException(() -> "Could not read the preset file", unreadable);
                message = L10n.t(context, "That file couldn't be read. Try again.");
            }
            String said = message;
            FeedPresets.Preset added = kept;
            Utils.runOnMainThread(() -> {
                SettingsActionBanner.showNotice(TikTokPreferenceFragment.reportWindow(window, context), said);
                TikTokPreferenceFragment open = TikTokPreferenceFragment.active();
                if (added != null && open != null && open.getActivity() != null) preview(open, added);
            });
        });
        if (!accepted) SettingsActionBanner.showNotice(activity, L10n.t(activity, "That file couldn't be read. Try again."));
        return true;
    }

    /** An imported preset keeps its name, unless that's a built-in one's, which gets "(2)" after it. */
    static FeedPresets.Preset uniqueName(FeedPresets.Preset preset) {
        for (FeedPresets.Preset builtIn : FeedPresets.builtIns()) {
            if (builtIn.name.equalsIgnoreCase(preset.name)) {
                return FeedPresets.renamed(preset, FeedPresets.cleanName(preset.name + " (2)"));
            }
        }
        return preset;
    }

    private static String read(@Nullable InputStream input) throws IOException {
        if (input == null) throw new IOException("No preset file");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (bytes.size() + count > FeedPresets.MAX_FILE_BYTES) {
                throw new FeedPresets.RejectedFile("That file is too large to be a preset");
            }
            bytes.write(buffer, 0, count);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
