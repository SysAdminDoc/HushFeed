/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import app.morphe.extension.tiktok.feed.SeeThroughBottomBar;
import app.morphe.extension.tiktok.settings.L10n;
import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.ListView;
import android.widget.SeekBar;
import android.preference.ListPreference;
import android.view.View;
import app.morphe.extension.shared.settings.StringSetting;

@SuppressWarnings("deprecation")
public final class ChoicePreference extends ListPreference {
    private final boolean needsRestart;
    /** A line under the value saying what the choice covers, already translated. */
    private CharSequence note;

    public ChoicePreference(Context context, String title, StringSetting setting, String[] labels, String[] values) {
        super(context);
        needsRestart = setting.rebootApp;
        setTitle(title);
        setDialogTitle(title);
        setKey(setting.key);
        setEntries(labels);
        setEntryValues(values);
        setValue(setting.savedValue());
        showValue();
        // Left unset, the platform's own Cancel shows, in the phone's language rather than the
        // one the rest of the dialog is translated into.
        setNegativeButtonText(L10n.t(context, "Cancel"));
    }

    /**
     * The summary the row starts with, and takes back whenever the settings screen syncs it: a
     * "%s" that ListPreference fills with the label of the chosen value. A choice TikTok reads
     * only as it starts says so under the value, like every other restart-gated row. The note
     * is translated here, so it goes past the lookup.
     */
    void showValue() {
        String summary = "%s";
        if (note != null) summary += "\n" + note;
        if (needsRestart) summary += "\n" + L10n.t(getContext(), TogglePreference.RESTART_SENTENCE);
        super.setSummary(summary);
    }

    /**
     * Keeps {@code note} on a line under the value, where the screen's sync can't write over
     * it. ListPreference formats the summary with the chosen label, so the note can't carry a
     * percent sign.
     */
    public ChoicePreference withNote(CharSequence note) {
        this.note = L10n.t(getContext(), note);
        showValue();
        return this;
    }

    private boolean corners;

    /** Names a value between the choices, which Pill corners' slider in Modify bottom bar can save. */
    public ChoicePreference withCorners() {
        corners = true;
        return this;
    }

    @Override public CharSequence getEntry() {
        CharSequence entry = super.getEntry();
        if (entry != null || !corners || getValue() == null) return entry;
        return BottomBarLookView.cornersName(getContext(), SeeThroughBottomBar.cornerPercent(getValue()));
    }

    private boolean slider;

    /** A second way to pick one of the existing, ordered values, using the same preference key. */
    public ChoicePreference withSlider() {
        slider = true;
        return this;
    }

    @Override protected void onPrepareDialogBuilder(android.app.AlertDialog.Builder builder) {
        super.onPrepareDialogBuilder(builder);
        if (!slider) return;
        SeekBar bar = new SeekBar(getContext());
        bar.setMax(getEntryValues().length - 1);
        bar.setProgress(Math.max(0, findIndexOfValue(getValue())));
        bar.setContentDescription(getTitle());
        ColorStateList tint = ColorStateList.valueOf(SettingsUi.accent());
        bar.setProgressTintList(tint);
        bar.setThumbTintList(tint);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dragging;

            @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }

            @Override public void onProgressChanged(SeekBar bar, int index, boolean fromUser) {
                if (!fromUser || getDialog() == null) return;
                ListView list = ((android.app.AlertDialog) getDialog()).getListView();
                list.setItemChecked(index, true);
                list.smoothScrollToPosition(index);
                if (!dragging) choose(index);
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                choose(bar.getProgress());
            }

            private void choose(int index) {
                if (getDialog() == null) return;
                ListView list = ((android.app.AlertDialog) getDialog()).getListView();
                list.performItemClick(list.getChildAt(index - list.getFirstVisiblePosition()), index,
                        list.getItemIdAtPosition(index));
            }
        });
        builder.setView(bar);
    }

    /** Opens the list of choices, for a search that found this row by one of its labels. */
    void openChoices() {
        if (getDialog() == null || !getDialog().isShowing()) showDialog(null);
    }

    @Override protected void showDialog(android.os.Bundle state) {
        super.showDialog(state);
        SettingsUi.styleStandardAlertDialog((android.app.AlertDialog) getDialog());
    }

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }

    @Override
    public void setTitle(CharSequence title) {
        super.setTitle(L10n.t(getContext(), title));
    }

    @Override
    public void setSummary(CharSequence summary) {
        super.setSummary(L10n.t(getContext(), summary));
    }

    @Override
    public void setDialogTitle(CharSequence title) {
        super.setDialogTitle(L10n.t(getContext(), title));
    }

    @Override
    public void setEntries(CharSequence[] entries) {
        CharSequence[] translated = new CharSequence[entries.length];
        for (int i = 0; i < entries.length; i++) {
            translated[i] = L10n.t(getContext(), entries[i]);
        }
        super.setEntries(translated);
    }
}
