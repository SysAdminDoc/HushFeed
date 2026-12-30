/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Parcelable;
import android.preference.DialogPreference;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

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
    private static final String DRAFT_PICKS = "picks";
    private static final String DRAFT_NAMES = "names";
    private static final String DRAFT_RENAMING = "renaming";

    private static final String DRAFT_LOOK = "look";
    private static final String DRAFT_SHOWS_LOOK = "shows_look";

    static final int SIDE_DP = 22;

    /** Whether this build can change which buttons are on the bar. Without that there's only the look. */
    private final boolean arranges = SettingsStatus.feedNavigationEnabled;
    private BottomBarEditorView editor;
    private BottomBarLookView look;
    private View arranging;
    private TextView[] tabs;
    private boolean showsLook;
    /** The unsaved bar a recreated screen hands back, while it reopens the dialog. */
    private Bundle restoring;

    public BottomBarEditorPreference(Context context) {
        super(context);
        setKey(KEY);
        setTitle(L10n.t(context, arranges ? "Modify bottom bar" : "Bottom bar appearance"));
    }

    @Override public CharSequence getSummary() {
        String looks = L10n.t(getContext(), "Pick how TikTok's bottom bar looks and see it change as you go.");
        if (!arranges) return looks;
        List<String> names = new ArrayList<>();
        for (String key : BottomBarLayout.onBar()) names.add(BottomBarLayout.buttonName(getContext(), key));
        String onBar = String.join(", ", names);
        return L10n.t(getContext(), "Pick the buttons on TikTok's bottom bar and put them in your order.")
                + " " + looks + "\n"
                + L10n.f(getContext(), "On the bar: %1$s", onBar);
    }

    /** The settings behind the row, for whatever counts settings by row. */
    public List<Setting<?>> settings() {
        List<Setting<?>> settings = new ArrayList<>(BottomBarLookView.settings());
        if (!arranges) return settings;
        settings.addAll(BottomBarLayout.settings());
        settings.addAll(BottomBarBehavior.settings(getContext()).keySet());
        return settings;
    }

    /** The name of each button and choice, for the search index. */
    List<String> labels() {
        List<String> labels = new ArrayList<>(new BottomBarLookView(getContext()).labels());
        if (!arranges) return labels;
        labels.add(L10n.t(getContext(), "Appearance"));
        for (String key : BottomBarLayout.all()) labels.add(BottomBarLayout.buttonName(getContext(), key));
        labels.add(L10n.t(getContext(), "Block new bottom tabs"));
        labels.addAll(BottomBarBehavior.settings(getContext()).values());
        if (SettingsStatus.bottomTabLabelsEnabled) labels.add(L10n.t(getContext(), "Rename"));
        return labels;
    }

    /**
     * Each row in the editor by the key its control is tagged with, under its own name, so search
     * lists it by that name and {@link #openAt} opens it. Pill corners and Glass opacity keep their
     * own rows on Feed screen, which search finds there.
     */
    public Map<String, Place> places() {
        Map<String, Place> places = new LinkedHashMap<>(new BottomBarLookView(getContext()).places());
        places.remove(Settings.GLASS_CORNERS.key);
        places.remove(Settings.GLASS_OPACITY.key);
        if (!arranges) return places;
        places.put(Settings.BOTTOM_NAVIGATION_BLOCK_NEW_TABS.key, new Place(
                L10n.t(getContext(), "Block new bottom tabs"),
                L10n.t(getContext(), "Hide bottom tabs TikTok adds later unless you allow them.")));
        places.putAll(BottomBarBehavior.places(getContext()));
        return places;
    }

    /** A row inside the editor: its name, and its help, which search reads as it did on the old pages. */
    public static final class Place {
        public final String title;
        public final String says;

        Place(String title, String says) {
            this.title = title;
            this.says = says;
        }
    }

    /** Opens the editor on the tab that holds {@code key}'s row, scrolled to it, for a search result. */
    public void openAt(String key) {
        if (getDialog() == null || !getDialog().isShowing()) showDialog(null);
        if (look == null) return;
        boolean onLook = !arranges || look.findViewWithTag(key) != null;
        showLook(onLook);
        View page = onLook ? look : arranging;
        View row = page == null ? null : page.findViewWithTag(key);
        if (row == null) return;
        // Once the dialog is laid out: the scroll view above the row brings it into sight.
        row.post(() -> row.requestRectangleOnScreen(new Rect(0, 0, row.getWidth(), row.getHeight()), true));
    }

    @Override protected View onCreateDialogView() {
        Context context = getContext();
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = SettingsUi.dp(context, SIDE_DP);
        root.setPadding(padding, padding, padding, SettingsUi.dp(context, 8));

        look = new BottomBarLookView(context);
        Pages pages = new Pages(context);
        if (arranges) {
            tabs = new TextView[]{tab(context, "Modify bottom bar", false), tab(context, "Appearance", true)};
            LinearLayout strip = new LinearLayout(context);
            for (TextView tab : tabs) {
                strip.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            strip.setBackground(SettingsUi.roundedSurface(context, SettingsUi.RADIUS_SETTINGS_CARD, false));
            root.addView(strip, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            arranging = arranging(context);
            pages.addView(arranging);
        } else {
            TextView title = SettingsUi.text(context, getTitle().toString(), SettingsUi.TEXT_HEADLINE,
                    SettingsUi.textPrimary(), Typeface.BOLD);
            SettingsUi.markDialogHeading(title);
            root.addView(title, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        pages.addView(look);
        LinearLayout.LayoutParams pagesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pagesParams.topMargin = SettingsUi.dp(context, 14);
        root.addView(pages, pagesParams);
        showLook(!arranges);
        return root;
    }

    private View arranging(Context context) {
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        TextView help = SettingsUi.text(context, L10n.t(context,
                "Hold a button and drag it onto the bar. Drag it back up to take it off."),
                SettingsUi.TEXT_BODY_SMALL, SettingsUi.textSecondary(), Typeface.NORMAL);
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        helpParams.bottomMargin = SettingsUi.dp(context, 14);
        page.addView(help, helpParams);

        editor = new BottomBarEditorView(context, BottomBarLayout.all(), BottomBarLayout.onBar(), look.values(),
                BottomTabLabels.savedNames(), SettingsStatus.bottomTabLabelsEnabled);
        editor.setBlocksNew(BottomBarLayout.blocksNewTabs());
        Map<BooleanSetting, Boolean> picks = editor.picks();
        // Map.replaceAll is API 24; the floor is 23.
        for (Map.Entry<BooleanSetting, Boolean> pick : picks.entrySet()) pick.setValue(pick.getKey().savedValue());
        editor.setPicks(picks);
        page.addView(editor, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return page;
    }

    private TextView tab(Context context, String name, boolean opensLook) {
        TextView tab = SettingsUi.text(context, L10n.t(context, name), SettingsUi.TEXT_BODY_SMALL,
                SettingsUi.textPrimary(), Typeface.BOLD);
        tab.setGravity(Gravity.CENTER);
        tab.setMinHeight(SettingsUi.dp(context, 48));
        int side = SettingsUi.dp(context, 8);
        tab.setPadding(side, side, side, side);
        tab.setFocusable(true);
        tab.setOnClickListener(view -> showLook(opensLook));
        return tab;
    }

    /** Opens one of the two pages, with what was changed on the other already on it. */
    private void showLook(boolean show) {
        showsLook = show;
        if (!arranges) return;
        if (show) look.showBar(editor.bar(), editor.names());
        else editor.setLook(look.values());
        look.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        arranging.setVisibility(show ? View.INVISIBLE : View.VISIBLE);
        for (int i = 0; i < tabs.length; i++) {
            boolean open = show == (i == 1);
            GradientDrawable surface = SettingsUi.roundedSurface(getContext(), SettingsUi.RADIUS_SETTINGS_CARD, false);
            if (open) surface.setStroke(SettingsUi.dp(getContext(), 2), SettingsUi.accent());
            tabs[i].setBackground(SettingsUi.pressAndFocusOver(getContext(), SettingsUi.RADIUS_SETTINGS_CARD, surface));
            tabs[i].setTextColor(open ? SettingsUi.textPrimary() : SettingsUi.textSecondary());
            tabs[i].setSelected(open);
        }
    }

    /** The two pages over each other, as tall as the first, so the dialog keeps its size between them. */
    private static final class Pages extends FrameLayout {
        Pages(Context context) {
            super(context);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            View first = getChildAt(0);
            first.measure(widthSpec, heightSpec);
            int height = first.getMeasuredHeight();
            for (int i = 1; i < getChildCount(); i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(first.getMeasuredWidth(), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(first.getMeasuredWidth(), height);
        }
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
        if (draft != null) restore(draft);
        AlertDialog dialog = (AlertDialog) getDialog();
        SettingsUi.styleFramedDialog(dialog);
        // With no title of its own, this is what a screen reader calls it.
        dialog.getWindow().setTitle(getTitle());
        // A stray tap beside it can't throw a bar away. Back leaves like Cancel, with nothing asked.
        dialog.setCanceledOnTouchOutside(false);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> reset());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> save(dialog));
    }

    private void restore(Bundle draft) {
        Bundle looks = draft.getBundle(DRAFT_LOOK);
        if (looks != null) {
            for (Setting<?> setting : look.values().keySet()) {
                Object picked = looks.get(setting.key);
                if (picked != null) look.pick(setting, picked);
            }
        }
        if (!arranges) return;
        List<String> bar = draft.getStringArrayList(DRAFT_BAR);
        if (bar != null) editor.setBar(bar);
        editor.setBlocksNew(draft.getBoolean(DRAFT_BLOCK));
        Bundle picked = draft.getBundle(DRAFT_PICKS);
        if (picked != null) {
            Map<BooleanSetting, Boolean> picks = editor.picks();
            for (Map.Entry<BooleanSetting, Boolean> pick : picks.entrySet()) {
                pick.setValue(picked.getBoolean(pick.getKey().key, pick.getValue()));
            }
            editor.setPicks(picks);
        }
        Bundle named = draft.getBundle(DRAFT_NAMES);
        if (named != null) {
            Map<String, String> names = new LinkedHashMap<>();
            for (String key : named.keySet()) names.put(key, named.getString(key, ""));
            editor.setNames(names);
        }
        editor.setRenaming(draft.getBoolean(DRAFT_RENAMING));
        showLook(draft.getBoolean(DRAFT_SHOWS_LOOK));
    }

    /** Puts the open page back, and leaves the other as it is. */
    private void reset() {
        if (showsLook) {
            look.reset();
            return;
        }
        editor.setBar(BottomBarLayout.tikToksOwn());
        editor.setBlocksNew(false);
        Map<BooleanSetting, Boolean> picks = editor.picks();
        for (Map.Entry<BooleanSetting, Boolean> pick : picks.entrySet()) pick.setValue(pick.getKey().defaultValue);
        editor.setPicks(picks);
        editor.setNames(Collections.emptyMap());
    }

    private Map<Setting<?>, Object> changes() {
        Map<Setting<?>, Object> changes = look.changes();
        if (!arranges) return changes;
        // A bar left as it is isn't written down, so TikTok can still change its own.
        if (!editor.bar().equals(BottomBarLayout.onBar()) || editor.blocksNew() != BottomBarLayout.blocksNewTabs()) {
            changes.putAll(BottomBarLayout.changes(editor.bar(), editor.blocksNew()));
        }
        if (SettingsStatus.bottomTabLabelsEnabled) changes.putAll(BottomBarLayout.nameChanges(editor.names()));
        for (Map.Entry<BooleanSetting, Boolean> pick : editor.picks().entrySet()) {
            if (!pick.getValue().equals(pick.getKey().savedValue())) changes.put(pick.getKey(), pick.getValue());
        }
        return changes;
    }

    private void save(AlertDialog dialog) {
        List<String> bar = arranges ? editor.bar() : null;
        Map<Setting<?>, Object> changes = changes();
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

    private void saved(@Nullable List<String> bar, Map<Setting<?>, Object> before) {
        if (bar != null) BottomBarLayout.saved(bar);
        // Some of it shows right away. A restart has the whole bar as it was saved.
        TikTokPreferenceFragment.noteFileRestartPending(Settings.BOTTOM_BAR_ORDER.key);
        TikTokPreferenceFragment.onSettingsBatchChanged(before);
        notifyChanged();
        // The page's restart row is what to tap next. This only says the save went through.
        Utils.showToastShort(L10n.t(getContext(), "Saved"));
    }

    private void setEnabled(AlertDialog dialog, boolean enabled) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(enabled);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(enabled);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(enabled);
        if (arranges) editor.setEnabled(enabled);
    }

    private void reportSaveFailure() {
        Utils.showToastShort(L10n.t(getContext(), "Couldn't save these choices. Try again."));
    }

    @Override protected Parcelable onSaveInstanceState() {
        Parcelable superState = super.onSaveInstanceState();
        if (!DialogDraft.open(getDialog()) || look == null) return superState;
        Bundle values = new Bundle();
        Bundle looks = new Bundle();
        for (Map.Entry<Setting<?>, Object> value : look.values().entrySet()) {
            if (value.getValue() instanceof Boolean) looks.putBoolean(value.getKey().key, (Boolean) value.getValue());
            else looks.putString(value.getKey().key, (String) value.getValue());
        }
        values.putBundle(DRAFT_LOOK, looks);
        if (!arranges) return new DialogDraft(superState, values);
        values.putBoolean(DRAFT_SHOWS_LOOK, showsLook);
        values.putStringArrayList(DRAFT_BAR, new ArrayList<>(editor.bar()));
        values.putBoolean(DRAFT_BLOCK, editor.blocksNew());
        Bundle picked = new Bundle();
        for (Map.Entry<BooleanSetting, Boolean> pick : editor.picks().entrySet()) {
            picked.putBoolean(pick.getKey().key, pick.getValue());
        }
        values.putBundle(DRAFT_PICKS, picked);
        Bundle named = new Bundle();
        for (Map.Entry<String, String> name : editor.names().entrySet()) named.putString(name.getKey(), name.getValue());
        values.putBundle(DRAFT_NAMES, named);
        values.putBoolean(DRAFT_RENAMING, editor.isRenaming());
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

    BottomBarLookView lookForTests() {
        return look;
    }
}
