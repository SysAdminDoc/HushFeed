/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;
import android.view.View;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.inbox.LocalMessageEdits;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * Forgets every change Change messages on this phone made (#833), so each chat shows its
 * messages with their own text and on their own side again.
 */
@SuppressWarnings("deprecation")
public final class ClearLocalMessageEditsPreference extends Preference implements ImmediateAction {
    @Override public boolean actsOnTap() {
        return true;
    }

    public ClearLocalMessageEditsPreference(Context context, Runnable afterClear) {
        super(context);
        // A key so the settings search can index this row; no Setting has it.
        setKey("action_clear_local_message_edits");
        setTitle(L10n.t(context, "Undo message changes"));
        setSummary(L10n.t(context, "Every message you changed on this phone shows its own text and side again."));
        setOnPreferenceClickListener(preference -> {
            int removed = LocalMessageEdits.clearAll();
            Utils.showToastShort(removed == 0 ? L10n.t(context, "Nothing has been changed")
                    : removed < 0 ? L10n.t(context, "Couldn't save these choices. Try again.")
                    : L10n.f(context, "Undone: %1$d. Open the chat again to see it.", removed));
            if (afterClear != null) afterClear.run();
            return true;
        });
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }
}
