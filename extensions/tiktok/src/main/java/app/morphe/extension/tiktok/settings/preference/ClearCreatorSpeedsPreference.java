/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.view.View;

import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.speed.CreatorSpeeds;

/** Says how many creators have a speed of their own, and clears them, with an Undo. */
@SuppressWarnings("deprecation")
public final class ClearCreatorSpeedsPreference extends Preference
        implements app.morphe.extension.shared.settings.preference.ImmediateAction {
    @Override public boolean actsOnTap() { return true; }

    public ClearCreatorSpeedsPreference(Context context) {
        super(context);
        setKey("action_clear_creator_speeds");
        setTitle(L10n.t(context, "Clear creator speeds"));
        applyState();
        setOnPreferenceClickListener(preference -> {
            String before = Settings.CREATOR_SPEEDS.get();
            Settings.CREATOR_SPEEDS.resetToDefault();
            applyState();
            SettingsActionBanner.showUndo(context, L10n.t(context, "Creator speeds cleared"), () -> {
                Settings.CREATOR_SPEEDS.save(before);
                applyState();
            });
            return true;
        });
    }

    private void applyState() {
        int count = CreatorSpeeds.count();
        setEnabled(count > 0);
        setSummary(count == 0 ? L10n.t(getContext(), "No creator has a speed of their own yet")
                : L10n.f(getContext(), "Creators with a speed of their own: %1$d", count));
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
