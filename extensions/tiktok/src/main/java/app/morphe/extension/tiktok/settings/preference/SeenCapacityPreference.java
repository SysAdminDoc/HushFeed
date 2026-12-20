/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.ListPreference;
import android.view.View;

import app.morphe.extension.tiktok.seen.SeenVideoHistory;
import app.morphe.extension.tiktok.settings.L10n;
import java.text.NumberFormat;

/** Limits belong to the signed-in account's database, not the device's shared settings. */
@SuppressWarnings("deprecation")
public final class SeenCapacityPreference extends ListPreference {
    private final NumberFormat numbers = NumberFormat.getIntegerInstance();
    private final SeenVideoHistory.ImportTarget owner = SeenVideoHistory.captureImportTarget();

    public SeenCapacityPreference(Context context) {
        super(context);
        setKey("action_seen_history_capacity");
        setPersistent(false);
        setTitle(L10n.t(context, "Seen history limit (experimental)"));
        setDialogTitle(getTitle());
        setNegativeButtonText(L10n.t(context, "Cancel"));
        choices(SeenVideoHistory.capacity());
        setEnabled(false);
        SeenVideoHistory.afterCapacityLoaded(this::refresh);
        setOnPreferenceChangeListener((row, value) -> {
            SeenVideoHistory.ImportTarget target = SeenVideoHistory.captureImportTarget();
            if (owner == null || target == null || !owner.accountKey().equals(target.accountKey())) return false;
            int limit = Integer.parseInt(value.toString());
            if (limit == SeenVideoHistory.capacity()) return false;
            setEnabled(false);
            SeenVideoHistory.setCapacity(target, limit, result -> {
                if (!target.isCurrentAccount()) return;
                refresh();
                if (result.status != SeenVideoHistory.CapacityStatus.CHANGED) {
                    failed(result.status == SeenVideoHistory.CapacityStatus.NO_SPACE);
                } else if (result.pruned > 0) {
                    SettingsActionBanner.showUndo(context, SeenHistoryFilePreference.prunedMessage(context, result.pruned, numbers.format(limit), numbers), () -> {
                        setEnabled(false);
                        result.undo(outcome -> {
                            if (!target.isCurrentAccount()) return;
                            refresh();
                            if (outcome.status != SeenVideoHistory.ImportStatus.IMPORTED) {
                                failed(outcome.status == SeenVideoHistory.ImportStatus.NO_SPACE);
                                return;
                            }
                            SettingsActionBanner.showNotice(context, L10n.f(context,
                                    "Seen videos put back: %1$s of %2$s", numbers.format(outcome.imported),
                                    numbers.format(result.pruned)));
                        });
                    });
                }
            });
            return false;
        });
    }

    private void failed(boolean full) {
        Context context = getContext();
        SettingsActionBanner.showNotice(context, full ? L10n.t(context,
                "Seen history is full. Lower a limit.")
                : L10n.t(context, "Couldn't change the seen history limit. Try again."));
    }

    private void choices(int current) {
        int max = Math.max(current, SeenVideoHistory.qualifiedCapacity());
        String[] values = max >= 100_000 ? new String[]{"10000", "50000", "100000"}
                : max >= 50_000 ? new String[]{"10000", "50000"} : new String[]{"10000"};
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) labels[i] = numbers.format(Integer.parseInt(values[i]));
        setEntries(labels);
        setEntryValues(values);
        setValue(String.valueOf(current));
        setSummary("%s\n" + (values.length == 1
                ? L10n.t(getContext(), "Larger limits need more app memory.")
                : L10n.f(getContext(),
                        "All accounts share a limit of %1$s videos. A lower limit removes older videos from this account. "
                                + "You can undo right away.", numbers.format(SeenVideoHistory.TOTAL_CAPACITY))));
    }

    private void refresh() {
        if (owner == null || !owner.isCurrentAccount()) return;
        choices(SeenVideoHistory.capacity());
        setEnabled(getEntryValues().length > 1);
        ClearSeenVideoHistoryPreference.refreshRows();
    }

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }
}
