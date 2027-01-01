/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.preference.Preference;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorOverlay;
import app.morphe.extension.tiktok.feedfilter.RuleEnds;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/** Every blocked word, creator and sound that has an end, with the ones that ended greyed out. */
@SuppressWarnings("deprecation")
public final class RuleEndsPreference extends Preference {
    private static final String KEY = "action_rule_ends";

    public RuleEndsPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, "Rules that end"));
        applyState();
        setOnPreferenceClickListener(preference -> {
            open();
            return true;
        });
    }

    /** The line under a list's own row while some of its entries have ended, or null. */
    static String note(Context context, StringSetting list) {
        int ended = RuleEnds.endedIn(list);
        return ended == 0 ? null
                : L10n.f(context, "Ended: %1$d. Turn them on again under Rules that end.", ended);
    }

    /** "Ends Jan 8, 2027, 3:15 PM", or the same with Ended, or null for an entry with no end. */
    static String when(Context context, long end, boolean ended) {
        if (end == 0) return null;
        String moment = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT,
                L10n.shownLocale(context)).format(new Date(end));
        return ended ? L10n.f(context, "Ended %1$s", moment) : L10n.f(context, "Ends %1$s", moment);
    }

    private void applyState() {
        List<RuleEnds.Ending> endings = RuleEnds.all();
        int ended = 0;
        for (RuleEnds.Ending ending : endings) if (ending.ended()) ended++;
        setEnabled(!endings.isEmpty());
        setSummary(endings.isEmpty()
                ? L10n.t(getContext(), "No rule has an end yet. Pick one when you add a blocked word, creator or sound.")
                : L10n.f(getContext(), "Still on: %1$d. Ended: %2$d.", endings.size() - ended, ended));
    }

    @Override
    protected void onBindView(View view) {
        applyState();
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }

    private void open() {
        Context context = getContext();
        if (SettingsUi.dialogOpen(KEY, context)) return;
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        int side = SettingsUi.dp(context, 22);
        rows.setPadding(side, SettingsUi.dp(context, 8), side, SettingsUi.dp(context, 8));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(rows);
        fill(rows);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(getTitle())
                .setView(scroll)
                .setPositiveButton(L10n.t(context, "Close"), null)
                .create();
        dialog.setOnDismissListener(shown -> applyState());
        dialog.show();
        SettingsUi.dialogOpened(KEY, context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    /** Draws the rows again, each with what can be done to it. */
    void fill(LinearLayout rows) {
        Context context = getContext();
        rows.removeAllViews();
        for (RuleEnds.Ending ending : RuleEnds.all()) {
            boolean ended = ending.ended();
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPaddingRelative(SettingsUi.dp(context, 12), SettingsUi.dp(context, 10),
                    SettingsUi.dp(context, 4), 0);
            card.setBackground(SettingsUi.borderedSurface(context, SettingsUi.RADIUS_SETTINGS_FIELD, true));
            card.addView(SettingsUi.text(context, ending.entry, SettingsUi.TEXT_BODY,
                    ended ? SettingsUi.textDisabled() : SettingsUi.textPrimary(), Typeface.NORMAL));
            card.addView(SettingsUi.text(context,
                    L10n.t(context, listName(ending.list)) + "\n" + when(context, ending.end, ended),
                    SettingsUi.TEXT_BODY_SMALL, SettingsUi.textSecondary(), Typeface.NORMAL));

            ViewGroup actions = SettingsUi.actionRow(context);
            actions.addView(action(L10n.t(context, "Remove"),
                    L10n.f(context, "Remove %1$s", L10n.isolate(ending.entry)), false, () -> {
                        remove(ending);
                        fill(rows);
                    }));
            actions.addView(action(ended ? L10n.t(context, "Turn on again") : L10n.t(context, "Change"),
                    ended ? L10n.f(context, "Turn on %1$s again", L10n.isolate(ending.entry))
                            : L10n.f(context, "Change when %1$s ends", L10n.isolate(ending.entry)), true,
                    () -> RuleEndChoice.pick(context, -1, days -> {
                        if (!RuleEnds.set(ending.list, ending.entry, days)) couldNotSave();
                        fill(rows);
                    })));
            card.addView(actions, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, SettingsUi.dp(context, 6), 0, 0);
            rows.addView(card, params);
        }
        if (rows.getChildCount() == 0) {
            rows.addView(SettingsUi.text(context, L10n.t(context, "No rule has an end yet. Pick one when you add a blocked word, creator or sound."),
                    SettingsUi.TEXT_BODY, SettingsUi.textSecondary(), Typeface.NORMAL));
        }
    }

    private TextView action(String label, String spoken, boolean primary, Runnable run) {
        TextView button = new TextView(getContext());
        button.setText(label);
        button.setContentDescription(spoken);
        button.setTextSize(SettingsUi.TEXT_BODY);
        button.setPadding(SettingsUi.dp(getContext(), 10), 0, SettingsUi.dp(getContext(), 10), 0);
        SettingsUi.styleTextAction(button, primary);
        button.setGravity(Gravity.CENTER);
        button.setOnClickListener(view -> run.run());
        return button;
    }

    private void remove(RuleEnds.Ending ending) {
        String after = RuleEnds.without(ending.list, ending.entry);
        if (!BlockAuthorOverlay.saveAction(ending.list, after)) return;
        Utils.showToastShort(L10n.f(getContext(), "Removed %1$s", L10n.isolate(ending.entry)));
    }

    private void couldNotSave() {
        Utils.showToastLong(L10n.t(getContext(), "This change couldn't be saved. Try again."));
    }

    private static String listName(StringSetting list) {
        if (list == Settings.BLOCKED_CAPTION_WORDS) return "Blocked caption words";
        if (list == Settings.BLOCKED_CREATORS) return "Blocked creators";
        if (list == Settings.LOCAL_HIDDEN_CREATORS) return "Creators hidden on this phone";
        return list == Settings.BLOCKED_SOUND_NAMES ? "Blocked sound names" : "Blocked sound ids";
    }
}
