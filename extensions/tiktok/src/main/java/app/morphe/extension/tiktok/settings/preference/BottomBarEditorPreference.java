/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Parcelable;
import android.preference.DialogPreference;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.navigation.BottomBarLayout;
import app.morphe.extension.tiktok.navigation.BottomTabLabels;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** The row that opens {@link BottomBarEditorView}. {@link BottomBarLayout} turns the bar into settings. */
@SuppressWarnings("deprecation")
public final class BottomBarEditorPreference extends DialogPreference {
    public static final String KEY = "bottom_bar_editor";
    private static final String DRAFT_BAR = "bar";
    private static final String DRAFT_BLOCK = "block";
    private static final String DRAFT_STYLE = "style";
    private static final String DRAFT_HIDE = "hide";
    private static final String DRAFT_HEIGHT = "height";
    private static final String DRAFT_PICKS = "picks";
    private static final String DRAFT_BEHAVIOR = "behavior";
    private static final String DRAFT_NAMES = "names";
    private static final String DRAFT_RENAMING = "renaming";

    private BottomBarEditorView editor;
    /** The unsaved bar a recreated screen hands back, while it reopens the dialog. */
    private Bundle restoring;

    public BottomBarEditorPreference(Context context) {
        super(context);
        setKey(KEY);
        setTitle(L10n.t(context, "Modify bottom bar"));
    }

    @Override public CharSequence getSummary() {
        List<String> names = new ArrayList<>();
        for (String key : BottomBarLayout.onBar()) names.add(BottomBarLayout.buttonName(getContext(), key));
        String onBar = String.join(", ", names);
        return L10n.t(getContext(), "Pick the buttons on TikTok's bottom bar and put them in your order.") + "\n"
                + L10n.f(getContext(), "On the bar: %1$s", onBar);
    }

    /** The settings behind the row, for whatever counts settings by row. */
    public List<Setting<?>> settings() {
        List<Setting<?>> settings = BottomBarLayout.settings();
        // Left out on a build where the getter for TikTok's icon experiment wasn't found.
        if (SettingsStatus.bottomTabIconsEnabled) settings.add(Settings.BOTTOM_TAB_ICON_STYLE);
        // Left out on a build where the bar's size wasn't found.
        if (SettingsStatus.bottomBarHeightEnabled) settings.add(Settings.BOTTOM_BAR_HEIGHT);
        settings.add(Settings.HIDE_TAB_BADGES);
        settings.addAll(BottomBarBehavior.settings(getContext()).keySet());
        return settings;
    }

    /** Each button's and icon set's name, for the search index. */
    List<String> labels() {
        List<String> labels = new ArrayList<>();
        for (String key : BottomBarLayout.all()) labels.add(BottomBarLayout.buttonName(getContext(), key));
        if (SettingsStatus.bottomTabIconsEnabled) {
            labels.add(L10n.t(getContext(), "Bottom bar icons"));
            for (String name : BottomBarEditorView.STYLE_NAMES) labels.add(L10n.t(getContext(), name));
        }
        labels.add(L10n.t(getContext(), "Block new bottom tabs"));
        labels.add(L10n.t(getContext(), "Hide the unread badges on the bottom tabs"));
        labels.addAll(BottomBarBehavior.settings(getContext()).values());
        if (SettingsStatus.bottomBarHeightEnabled) {
            labels.add(L10n.t(getContext(), "Bottom bar height"));
            for (String name : BottomBarEditorView.HEIGHT_NAMES) labels.add(L10n.t(getContext(), name));
        }
        if (SettingsStatus.bottomTabLabelsEnabled) {
            labels.add(L10n.t(getContext(), "Hide the bottom tab names"));
            labels.add(L10n.t(getContext(), "Rename"));
        }
        return labels;
    }

    @Override protected View onCreateDialogView() {
        Context context = getContext();
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = SettingsUi.dp(context, 22);
        root.setPadding(padding, padding, padding, SettingsUi.dp(context, 8));

        TextView title = SettingsUi.text(context, getTitle().toString(), SettingsUi.TEXT_HEADLINE,
                SettingsUi.textPrimary(), Typeface.BOLD);
        SettingsUi.markDialogHeading(title);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView help = SettingsUi.text(context, L10n.t(context,
                "Hold a button and drag it onto the bar. Drag it back up to take it off."),
                SettingsUi.TEXT_BODY_SMALL, SettingsUi.textSecondary(), Typeface.NORMAL);
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        helpParams.setMargins(0, SettingsUi.dp(context, 14), 0, SettingsUi.dp(context, 14));
        root.addView(help, helpParams);

        editor = new BottomBarEditorView(context, BottomBarLayout.all(), BottomBarLayout.onBar(),
                Settings.BOTTOM_TAB_ICON_STYLE.savedValue(), SettingsStatus.bottomTabIconsEnabled,
                BottomTabLabels.savedNames(), SettingsStatus.bottomTabLabelsEnabled, SettingsStatus.bottomBarHeightEnabled);
        editor.setBarHeight(Settings.BOTTOM_BAR_HEIGHT.savedValue());
        editor.setHidesNames(Settings.HIDE_BOTTOM_TAB_LABELS.savedValue());
        editor.setBlocksNew(BottomBarLayout.blocksNewTabs());
        Map<BooleanSetting, Boolean> picks = editor.picks();
        picks.replaceAll((setting, on) -> setting.savedValue());
        editor.setPicks(picks);
        root.addView(editor, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return root;
    }

    @Override protected void onPrepareDialogBuilder(AlertDialog.Builder builder) {
        // The title is the panel's own, and the buttons get their taps once they're on screen.
        builder.setTitle(null);
        builder.setPositiveButton(L10n.t(getContext(), "Save"), null);
        builder.setNegativeButton(L10n.t(getContext(), "Cancel"), null);
        builder.setNeutralButton(L10n.t(getContext(), "Reset"), null);
    }

    @Override protected void showDialog(Bundle state) {
        super.showDialog(state);
        Bundle draft = restoring;
        if (draft != null) {
            List<String> bar = draft.getStringArrayList(DRAFT_BAR);
            if (bar != null) editor.setBar(bar);
            editor.setBlocksNew(draft.getBoolean(DRAFT_BLOCK));
            Bundle picked = draft.getBundle(DRAFT_PICKS);
            if (picked != null) {
                Map<BooleanSetting, Boolean> picks = editor.picks();
                picks.replaceAll((setting, on) -> picked.getBoolean(setting.key, on));
                editor.setPicks(picks);
            }
            editor.showBehavior(draft.getBoolean(DRAFT_BEHAVIOR));
            editor.setBarHeight(draft.getString(DRAFT_HEIGHT, editor.barHeight()));
            editor.setHidesNames(draft.getBoolean(DRAFT_HIDE));
            Bundle named = draft.getBundle(DRAFT_NAMES);
            if (named != null) {
                Map<String, String> names = new LinkedHashMap<>();
                for (String key : named.keySet()) names.put(key, named.getString(key, ""));
                editor.setNames(names);
            }
            editor.setRenaming(draft.getBoolean(DRAFT_RENAMING));
            editor.setStyle(draft.getString(DRAFT_STYLE, editor.style()));
        }
        AlertDialog dialog = (AlertDialog) getDialog();
        SettingsUi.styleFramedDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
            editor.setBar(BottomBarLayout.tikToksOwn());
            editor.setBlocksNew(false);
            Map<BooleanSetting, Boolean> picks = editor.picks();
            picks.replaceAll((setting, on) -> setting.defaultValue);
            editor.setPicks(picks);
            editor.setBarHeight(Settings.BOTTOM_BAR_HEIGHT.defaultValue);
            editor.setHidesNames(false);
            editor.setNames(Collections.emptyMap());
            editor.setStyle(Settings.BOTTOM_TAB_ICON_STYLE.defaultValue);
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> save(dialog));
    }

    private void save(AlertDialog dialog) {
        List<String> bar = editor.bar();
        Map<Setting<?>, Object> changes = BottomBarLayout.changes(bar, editor.blocksNew());
        if (!editor.style().equals(Settings.BOTTOM_TAB_ICON_STYLE.savedValue())) {
            changes.put(Settings.BOTTOM_TAB_ICON_STYLE, editor.style());
        }
        if (SettingsStatus.bottomBarHeightEnabled && !editor.barHeight().equals(Settings.BOTTOM_BAR_HEIGHT.savedValue())) {
            changes.put(Settings.BOTTOM_BAR_HEIGHT, editor.barHeight());
        }
        if (SettingsStatus.bottomTabLabelsEnabled) {
            changes.putAll(BottomBarLayout.nameChanges(editor.names()));
            if (editor.hidesNames() != Settings.HIDE_BOTTOM_TAB_LABELS.savedValue()) {
                changes.put(Settings.HIDE_BOTTOM_TAB_LABELS, editor.hidesNames());
            }
        }
        for (Map.Entry<BooleanSetting, Boolean> pick : editor.picks().entrySet()) {
            if (!pick.getValue().equals(pick.getKey().savedValue())) changes.put(pick.getKey(), pick.getValue());
        }
        if (changes.isEmpty()) {
            dialog.dismiss();
            return;
        }
        Map<Setting<?>, Object> before = new LinkedHashMap<>();
        for (Setting<?> setting : changes.keySet()) before.put(setting, setting.savedValue());
        setEnabled(dialog, false);
        boolean accepted = Utils.runOnBackgroundThread(() -> {
            boolean saved = false;
            try {
                Setting.saveAll(changes);
                saved = true;
            } catch (IOException failure) {
                Logger.printException(() -> "Could not save the bottom bar", failure);
            }
            boolean success = saved;
            Utils.runOnMainThread(() -> {
                if (success) saved(bar, before);
                else reportSaveFailure();
                if (getDialog() != dialog || !dialog.isShowing()) return;
                setEnabled(dialog, true);
                if (success) dialog.dismiss();
            });
        });
        if (!accepted) {
            setEnabled(dialog, true);
            reportSaveFailure();
        }
    }

    private void saved(List<String> bar, Map<Setting<?>, Object> before) {
        BottomBarLayout.saved(bar);
        // Some of it shows right away. A restart has the whole bar as it was saved.
        TikTokPreferenceFragment.noteFileRestartPending(Settings.BOTTOM_BAR_ORDER.key);
        TikTokPreferenceFragment.onSettingsBatchChanged(before);
        notifyChanged();
    }

    private void setEnabled(AlertDialog dialog, boolean enabled) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(enabled);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(enabled);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(enabled);
        editor.setEnabled(enabled);
    }

    private void reportSaveFailure() {
        Utils.showToastShort(L10n.t(getContext(), "Couldn't save these choices. Try again."));
    }

    @Override protected Parcelable onSaveInstanceState() {
        Parcelable superState = super.onSaveInstanceState();
        if (!DialogDraft.open(getDialog()) || editor == null) return superState;
        Bundle values = new Bundle();
        values.putStringArrayList(DRAFT_BAR, new ArrayList<>(editor.bar()));
        values.putBoolean(DRAFT_BLOCK, editor.blocksNew());
        Bundle picked = new Bundle();
        for (Map.Entry<BooleanSetting, Boolean> pick : editor.picks().entrySet()) {
            picked.putBoolean(pick.getKey().key, pick.getValue());
        }
        values.putBundle(DRAFT_PICKS, picked);
        values.putBoolean(DRAFT_BEHAVIOR, editor.showsBehavior());
        values.putString(DRAFT_HEIGHT, editor.barHeight());
        values.putBoolean(DRAFT_HIDE, editor.hidesNames());
        Bundle named = new Bundle();
        for (Map.Entry<String, String> name : editor.names().entrySet()) named.putString(name.getKey(), name.getValue());
        values.putBundle(DRAFT_NAMES, named);
        values.putBoolean(DRAFT_RENAMING, editor.isRenaming());
        values.putString(DRAFT_STYLE, editor.style());
        return new DialogDraft(superState, values);
    }

    @Override protected void onRestoreInstanceState(Parcelable state) {
        if (!(state instanceof DialogDraft)) {
            super.onRestoreInstanceState(state);
            return;
        }
        // DialogPreference reopens the dialog from inside this call.
        restoring = ((DialogDraft) state).values;
        try {
            super.onRestoreInstanceState(((DialogDraft) state).getSuperState());
        } finally {
            restoring = null;
        }
    }

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }

    BottomBarEditorView editorForTests() {
        return editor;
    }
}
