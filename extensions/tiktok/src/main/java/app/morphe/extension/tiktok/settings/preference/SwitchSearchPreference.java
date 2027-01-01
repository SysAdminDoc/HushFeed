/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.Activity;
import android.content.Context;
import android.preference.Preference;
import android.view.View;

import java.util.HashMap;
import java.util.Map;

import app.morphe.extension.shared.settings.SwitchSearch;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.SwitchSearchPrompt;

/**
 * Starts a {@link SwitchSearch}, and asks its question while one is on, for a problem that keeps
 * the main screen and its button out of reach.
 */
@SuppressWarnings("deprecation")
public final class SwitchSearchPreference extends Preference
        implements app.morphe.extension.shared.settings.preference.ImmediateAction {
    public static final String KEY = "action_switch_search";
    static final String TITLE = "Find the switch causing this";
    static final String SUMMARY = "Restarts TikTok a few times with some of your switches off and asks if the "
            + "problem is gone, until it knows which one it is. Your settings stay saved. Ghost mode can be "
            + "off while it looks.";

    /** A tap restarts TikTok, or opens the question while a search is on. */
    @Override public boolean actsOnTap() {
        return SwitchSearch.current() == null;
    }

    public SwitchSearchPreference(Context context) {
        super(context);
        setKey(KEY);
        setTitle(L10n.t(context, TITLE));
        applyState();
        setOnPreferenceClickListener(preference -> {
            TikTokPreferenceFragment open = TikTokPreferenceFragment.active();
            Activity activity = open == null ? null : open.getActivity();
            if (activity == null) return true;
            if (SwitchSearch.current() != null) SwitchSearchPrompt.ask(activity);
            else SwitchSearchPrompt.start(activity, titles(open));
            return true;
        });
    }

    private static Map<String, String> titles(TikTokPreferenceFragment open) {
        Map<String, String> titles = new HashMap<>();
        for (Map.Entry<String, TikTokPreferenceFragment.SettingRow> row : open.settingRows().entrySet()) {
            titles.put(row.getKey(), row.getValue().title);
        }
        return titles;
    }

    private void applyState() {
        SwitchSearch search = SwitchSearch.current();
        setSummary(search == null ? L10n.t(getContext(), SUMMARY)
                : L10n.f(getContext(), "Try %1$d of about %2$d is on. Tap to answer or stop.",
                        search.step(), search.steps()));
    }

    @Override
    protected void onBindView(View view) {
        applyState();
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
