/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.SwitchSearch;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.feedfilter.FilteredCountPill;
import app.morphe.extension.tiktok.navigation.FrontWindow;
import app.morphe.extension.tiktok.settings.preference.RestartPendingPreference;
import app.morphe.extension.tiktok.settings.preference.SettingsActionBanner;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment;

/**
 * What the reader sees of {@link SwitchSearch}: a button over TikTok's main screen that asks
 * whether the problem is gone, and what it found at the end.
 *
 * <p>The question is a small button rather than a dialog at the start, because looking for the
 * problem comes first, and that can take a minute and a few screens. A tap on it, or on the row in
 * the settings, opens the dialog with the answers.
 */
public final class SwitchSearchPrompt {
    static final String QUESTION = "Is the problem gone?";
    /**
     * Settings that stay as they are through a search. Resting them would lift a limit somebody
     * set for themselves or send traffic around their proxy, which is no way to look for a bug.
     */
    private static final String[] STAY_ON = {"session_budget", "feed_lock", "network_proxy"};
    private static final String ASK_DIALOG = "switch_search_ask", RESULT_DIALOG = "switch_search_result";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final FrontWindow FRONT = new FrontWindow(false, new FrontWindow.Listener() {
        @Override public void onFront(Activity activity) {
            show(activity);
        }

        @Override public void onGone(Activity activity) {
            takeDown();
        }
    });
    private static WeakReference<TextView> button = new WeakReference<>(null);

    /** The result in the diagnostic report, for a search someone ran before they wrote to us. */
    private static final LogBufferManager.ReportSection REPORT = new LogBufferManager.ReportSection() {
        @Override public String title() {
            return "SWITCH SEARCH";
        }

        @Override public List<String> lines() {
            List<String> lines = new ArrayList<>();
            String result = SwitchSearch.lastResult(Utils.getContext());
            if (result != null) lines.add(result);
            SwitchSearch search = SwitchSearch.current();
            if (search != null) lines.add("A search is on, some switches are resting, try " + search.step());
            return lines;
        }
    };

    private SwitchSearchPrompt() {
    }

    /** Registered once, at settings load. */
    public static void install() {
        LogBufferManager.registerReportSection(REPORT);
    }

    /** From the patched MainActivity.onCreate, before the host's own. Touches no window. */
    public static void onMainActivityCreate(Activity activity) {
        try {
            SwitchSearch.Ended ended = SwitchSearch.takeEnded();
            if (ended != SwitchSearch.Ended.NO) {
                // After the host's onCreate, so the message lands on a screen that is there.
                MAIN.post(() -> Utils.showToastLong(L10n.t(ended == SwitchSearch.Ended.CRASH
                        ? "TikTok closed by itself, so the search stopped. Your switches are back on."
                        : "The search for the switch stopped. Your switches are back on.")));
            }
            if (SwitchSearch.current() != null) FRONT.add(activity);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not prepare the switch search", failure);
        }
    }

    /**
     * Starts a search over the settings that do something now, and restarts TikTok for its first
     * question.
     *
     * @param titles what the settings screen calls each setting, by key
     */
    public static void start(Context context, Map<String, String> titles) {
        if (HushfeedPause.isPaused()) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "Hushfeed is paused"));
            return;
        }
        List<Setting<?>> changed = new ArrayList<>(), others = new ArrayList<>();
        sort(Setting.allLoadedSettings(), changed, others);
        if (!SwitchSearch.begin(context, changed, others, titles)) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "No switch is on, so there's nothing to look through."));
            return;
        }
        restart(context);
    }

    /** The reader's own choices and the costly switches first, then what is on by default. */
    static void sort(List<Setting<?>> settings, List<Setting<?>> changed, List<Setting<?>> others) {
        for (Setting<?> setting : settings) {
            if (!ChangedSettingsReport.isChoice(setting) || staysOn(setting.key)) continue;
            boolean first = !setting.isSetToDefault() || ChangedSettingsReport.HEAVY.contains(setting.key);
            (first ? changed : others).add(setting);
        }
    }

    private static boolean staysOn(String key) {
        for (String prefix : STAY_ON) {
            if (key.startsWith(prefix)) return true;
        }
        return false;
    }

    /** The button over the main screen, or the result once the last question is answered. */
    private static void show(Activity activity) {
        try {
            SwitchSearch search = SwitchSearch.current();
            if (search == null) {
                takeDown();
                return;
            }
            if (search.isOver()) {
                takeDown();
                MAIN.post(() -> showResult(activity));
                return;
            }
            View content = activity.findViewById(android.R.id.content);
            if (!(content instanceof FrameLayout)) return;
            FrameLayout root = (FrameLayout) content;
            TextView shown = button.get();
            if (shown != null && shown.getParent() == root) return;
            takeDown();
            TextView ask = create(activity);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            // Under TikTok's top tabs and the two things Hushfeed can put there itself.
            params.topMargin = FilteredCountPill.freeTop(root) + SettingsUi.dp(activity, 56);
            params.setMarginStart(SettingsUi.dp(activity, 12));
            root.addView(ask, params);
            button = new WeakReference<>(ask);
        } catch (RuntimeException failure) {
            Logger.printException(() -> "Could not show the switch search", failure);
        }
    }

    private static TextView create(Activity activity) {
        TextView ask = new TextView(activity);
        ask.setText(L10n.t(activity, QUESTION));
        ask.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        ask.setTextColor(0xFFFFFFFF);
        ask.setGravity(Gravity.CENTER);
        ask.setMinHeight(SettingsUi.dp(activity, 48));
        int across = SettingsUi.dp(activity, 16);
        ask.setPadding(across, 0, across, 0);
        ask.setBackground(SettingsUi.overlayAction(activity, 24));
        ask.setOnClickListener(view -> ask(activity));
        SettingsUi.markAsButton(ask);
        // Read out once it's there, so a screen reader user knows there is something to answer.
        ask.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return ask;
    }

    private static void takeDown() {
        TextView shown = button.get();
        button = new WeakReference<>(null);
        if (shown != null && shown.getParent() instanceof ViewGroup) {
            ((ViewGroup) shown.getParent()).removeView(shown);
        }
    }

    /** Yes, No and Stop. Back leaves the question for later. */
    public static void ask(Activity activity) {
        SwitchSearch search = SwitchSearch.current();
        if (search == null || closed(activity)) return;
        if (search.isOver()) {
            showResult(activity);
            return;
        }
        if (SettingsUi.dialogOpen(ASK_DIALOG, activity)) return;
        SettingsUi.syncDarkMode(activity);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(L10n.t(activity, QUESTION))
                .setMessage(L10n.f(activity, "Try %1$d of about %2$d. Some of your switches are off for now. "
                        + "Look where the problem was, then answer.", search.step(), search.steps()))
                .setPositiveButton(L10n.t(activity, "Yes"), (shown, which) -> answer(activity, search, true))
                .setNegativeButton(L10n.t(activity, "No"), (shown, which) -> answer(activity, search, false))
                .setNeutralButton(L10n.t(activity, "Stop"), (shown, which) -> leave(activity, null))
                .create();
        display(activity, dialog, ASK_DIALOG);
    }

    private static void answer(Activity activity, SwitchSearch search, boolean gone) {
        if (!search.answer(activity, gone)) {
            Utils.showToastLong(L10n.t(activity, "Couldn't save the change. Try again."));
            return;
        }
        if (search.isOver()) {
            takeDown();
            showResult(activity);
        } else {
            restart(activity);
        }
    }

    /**
     * Names what the search found. Every way out of it drops the search and restarts TikTok, which
     * is what brings the resting switches back, so Back does nothing here.
     */
    private static void showResult(Activity activity) {
        SwitchSearch search = SwitchSearch.current();
        if (search == null || !search.isOver() || closed(activity)) return;
        if (SettingsUi.dialogOpen(RESULT_DIALOG, activity)) return;
        SettingsUi.syncDarkMode(activity);
        List<String> titles = search.foundTitles();
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setCancelable(false)
                .setNegativeButton(L10n.t(activity, "Close"), (shown, which) -> leave(activity, null))
                .setNeutralButton(L10n.t(activity, "Report a problem"),
                        (shown, which) -> leave(activity, TikTokPreferenceFragment.PAGE_REPORT));
        if (titles.isEmpty()) {
            builder.setTitle(L10n.t(activity, "It isn't one of your switches"))
                    .setMessage(L10n.t(activity, "The problem stayed with your switches off."));
        } else {
            boolean one = titles.size() == 1;
            StringBuilder message = new StringBuilder(L10n.t(activity, one
                    ? "The problem went away with this off:"
                    : "The problem only went away with all of these off:")).append('\n');
            for (String title : titles) message.append('\n').append(title);
            builder.setTitle(L10n.t(activity, "Found it"))
                    .setMessage(message)
                    .setPositiveButton(L10n.t(activity, one ? "Turn it off" : "Turn them off"), (shown, which) -> {
                        if (!search.turnOffFound()) {
                            Utils.showToastLong(L10n.t(activity, "Couldn't save the change. Try again."));
                        }
                        leave(activity, null);
                    });
        }
        display(activity, builder.create(), RESULT_DIALOG);
    }

    private static void display(Activity activity, AlertDialog dialog, String key) {
        dialog.setOnShowListener(shown -> SettingsUi.styleStandardAlertDialog(dialog));
        dialog.show();
        SettingsUi.dialogOpened(key, activity, dialog);
    }

    /** Drops the search and restarts TikTok, on {@code page} of the settings when there is one. */
    private static void leave(Activity activity, String page) {
        takeDown();
        SwitchSearch.finish(activity);
        RestartPendingPreference.restartTo(activity, page);
    }

    private static void restart(Context context) {
        RestartPendingPreference.restartTo(context, null);
    }

    private static boolean closed(Activity activity) {
        return activity == null || activity.isFinishing() || activity.isDestroyed();
    }
}
