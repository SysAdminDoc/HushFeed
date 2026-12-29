/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Show them and Turn them all off follow Hushfacebook's Switches Meta can see (SysAdminDoc/Hushfacebook,
 * MetaSeesScreen and SettingsNavigation.turnOffMetaSees), the shared settings look of the Hush packages.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Switches TikTok can see (#622): every row {@link RowMarks} gives the red "!" that this build's
 * pages carry, once each, with the page it's on, reached from the About your TikTok account card.
 * A tap on one opens its page at its row. Turn them all off turns off every one of those switches
 * that's on, at once and without a question, and puts Undo on the bar, as Reset to defaults does.
 */
@SuppressWarnings("deprecation")
final class TikTokSeesList {
    static final String TITLE = "Switches TikTok can see";
    /** Keys the open list, so a second tap doesn't open another over it. */
    static final String DIALOG_KEY = "hushfeed_tiktok_sees_list";

    private TikTokSeesList() {
    }

    /** A marked row: its key, its title, the page it's on, and the way to it there. */
    static final class Row {
        final String key;
        final String title;
        final String page;
        final Runnable open;

        Row(String key, String title, String page, Runnable open) {
            this.key = key;
            this.title = title;
            this.page = page;
            this.open = open;
        }

        /** The switch behind the row, or null for a row that isn't one, like New device identity. */
        @Nullable
        BooleanSetting setting() {
            Setting<?> setting = Setting.getSettingFromPath(key);
            return setting instanceof BooleanSetting ? (BooleanSetting) setting : null;
        }
    }

    /**
     * The list of [rows], each with the red "!", its page and whether it's on; a tap closes the
     * list and opens the row's page at the row. With no rows it says the build has none instead.
     */
    @Nullable
    static AlertDialog show(Context context, List<Row> rows) {
        if (rows.isEmpty()) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "None of them are in this build"));
            return null;
        }
        if (SettingsUi.dialogOpen(DIALOG_KEY, context)) return null;
        List<Row> shown = Collections.unmodifiableList(new ArrayList<>(rows));
        // Turn them all off sits here since the risk notice was cut to one sentence and two buttons
        // (HushGram's 2026-12-28 redesign): the list is where the reader sees what it turns off.
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(L10n.t(context, TITLE))
                .setAdapter(new Listing(shown), (list, which) -> shown.get(which).open.run())
                .setPositiveButton(L10n.t(context, "Close"), null)
                .setNegativeButton(L10n.t(context, RiskNoticePreference.TURN_THEM_OFF),
                        (list, which) -> turnOff(context, shown))
                .create();
        dialog.show();
        SettingsUi.dialogOpened(DIALOG_KEY, context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
        return dialog;
    }

    /**
     * Turns off every switch in [rows] that's on and puts Undo on the bar, which gives each one the
     * value it had back. Rows that aren't switches stay as they are. With none on it says so.
     */
    static void turnOff(Context context, List<Row> rows) {
        Map<Setting<?>, Object> before = new LinkedHashMap<>();
        for (Row row : rows) {
            BooleanSetting setting = row.setting();
            if (setting != null && setting.savedValue() && !before.containsKey(setting)) before.put(setting, true);
        }
        if (before.isEmpty()) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "None of them are on"));
            return;
        }
        Map<Setting<?>, Object> turned = new LinkedHashMap<>();
        for (Map.Entry<Setting<?>, Object> entry : before.entrySet()) {
            BooleanSetting setting = (BooleanSetting) entry.getKey();
            if (setting.save(false)) turned.put(setting, entry.getValue());
            else Logger.printInfo(() -> "Switches TikTok can see: " + setting.key + " stayed on");
        }
        if (turned.isEmpty()) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "Couldn't save the change. Try again."));
            return;
        }
        TikTokPreferenceFragment.onSettingsBatchChanged(turned);
        SettingsActionBanner.showUndo(context, L10n.t(context, "Switches TikTok can see are off"), () -> {
            Map<Setting<?>, Object> undone = new LinkedHashMap<>();
            for (Map.Entry<Setting<?>, Object> entry : turned.entrySet()) {
                BooleanSetting setting = (BooleanSetting) entry.getKey();
                undone.put(setting, setting.savedValue());
                setting.save((Boolean) entry.getValue());
            }
            TikTokPreferenceFragment.onSettingsBatchChanged(undone);
        });
    }

    /**
     * One card per row: the red "!", the row's title, and under it its page and whether it's on,
     * the way a page shows a switch's state. The dialog's own styling gives each its card.
     */
    private static final class Listing extends BaseAdapter {
        private final List<Row> rows;

        Listing(List<Row> rows) {
            this.rows = rows;
        }

        @Override public int getCount() { return rows.size(); }
        @Override public Row getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            Context context = parent.getContext();
            TextView text = recycled instanceof TextView ? (TextView) recycled : new TextView(context);
            Row row = rows.get(position);
            ScreenColors colors = ScreenColors.current();
            SpannableStringBuilder words = new SpannableStringBuilder(row.title).append('\n');
            int start = words.length();
            BooleanSetting setting = row.setting();
            words.append(row.page);
            if (setting != null) {
                words.append(" · ").append(L10n.t(context, setting.savedValue() ? "On" : "Off"));
            }
            words.setSpan(new ForegroundColorSpan(colors.summary), start, words.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            words.setSpan(new RelativeSizeSpan(0.875f), start, words.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setText(words);
            text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            RowMarks.Bang bang = new RowMarks.Bang(RowMarks.red(colors), SettingsUi.dp(context, 24));
            bang.setBounds(0, 0, bang.getIntrinsicWidth(), bang.getIntrinsicHeight());
            text.setCompoundDrawablesRelative(bang, null, null, null);
            text.setCompoundDrawablePadding(SettingsUi.dp(context, 12));
            text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            return text;
        }
    }
}
