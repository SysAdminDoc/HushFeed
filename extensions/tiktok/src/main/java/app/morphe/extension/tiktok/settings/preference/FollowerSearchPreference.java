/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.preference.Preference;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.FollowLists;
import app.morphe.extension.tiktok.profile.FollowLists.Account;
import app.morphe.extension.tiktok.profile.FollowLists.End;
import app.morphe.extension.tiktok.settings.L10n;

/** Searches only the signed-in account's returned followers. TikTok's server search stays separate. */
@SuppressWarnings("deprecation")
public final class FollowerSearchPreference extends Preference {
    private static final String KEY = "action_search_followers";

    public FollowerSearchPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        setTitle(L10n.t(context, "Search your followers"));
        setSummary(L10n.f(context, "Search up to %1$s followers on this phone by name or @username.",
                NumberFormat.getIntegerInstance().format(FollowLists.MAX_ROWS)));
        setOnPreferenceClickListener(row -> {
            open(context);
            return true;
        });
    }

    static String notice(Context context, End end, int loaded, int total) {
        switch (end) {
            case CAPPED:
                return L10n.f(context, "Search stopped at %1$s followers.", NumberFormat.getIntegerInstance().format(loaded));
            case DONE:
                return total > loaded ? L10n.t(context, "TikTok returned fewer followers than it counted.") : "";
            case STOPPED:
                return L10n.t(context, "Stopped before the end of the list");
            case SIGNED_OUT:
                return L10n.t(context, "Sign in to TikTok first");
            default:
                return L10n.t(context, "Couldn't read the list. Try again in a moment.");
        }
    }

    private void open(Context context) {
        if (SettingsUi.dialogOpen(KEY, context)) return;
        String owner = SignedInUser.id();
        if (owner == null) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "Sign in to TikTok first"));
            return;
        }
        if (FollowListExportPreference.RUNNING.get()) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "A list is already being read"));
            return;
        }

        int gap = SettingsUi.dp(context, 20);
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(gap, 0, gap, 0);
        EditText search = new EditText(context);
        search.setHint(L10n.t(context, "Search"));
        search.setSingleLine(true);
        SettingsUi.styleEditText(search);
        page.addView(search);
        TextView counts = SettingsUi.text(context, "", SettingsUi.TEXT_BODY_SMALL, SettingsUi.textSecondary(), Typeface.NORMAL);
        page.addView(counts);
        ListView list = new ListView(context);
        page.addView(list, ViewGroup.LayoutParams.MATCH_PARENT, SettingsUi.dialogListHeight(context, 350));
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle(getTitle()).setView(page)
                .setPositiveButton(L10n.t(context, "Close"), null)
                .setNeutralButton(L10n.t(context, "Stop"), null).show();
        SettingsUi.dialogOpened(KEY, context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
        AtomicBoolean stopped = new AtomicBoolean();
        Rows rows = new Rows(owner, dialog, counts);
        list.setAdapter(rows);
        search.addTextChangedListener(rows);
        page.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
            if (focused) rows.current();
        });
        dialog.setOnDismissListener(ignored -> {
            stopped.set(true);
            rows.all.clear();
            rows.matches.clear();
        });
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
            stopped.set(true);
            view.setEnabled(false);
        });
        rows.refresh();
        if (!FollowListExportPreference.RUNNING.compareAndSet(false, true)) {
            dialog.dismiss();
            SettingsActionBanner.showNotice(context, L10n.t(context, "A list is already being read"));
            return;
        }
        WeakReference<Rows> shown = new WeakReference<>(rows);
        if (!Utils.runOnOwnThread("Hushfeed-follower-search", () -> read(owner, stopped, shown))) {
            FollowListExportPreference.RUNNING.set(false);
            rows.finish(End.FAILED, -1);
        }
    }

    private static void read(String owner, AtomicBoolean stopped, WeakReference<Rows> shown) {
        try {
            FollowLists.Result result = FollowLists.readFollowersForSearch(owner, stopped, page ->
                    Utils.runOnMainThread(() -> {
                        Rows rows = shown.get();
                        if (rows != null && rows.current()) rows.add(page);
                    }));
            Utils.runOnMainThread(() -> {
                Rows rows = shown.get();
                if (rows != null) rows.finish(result.end, result.total);
            });
        } catch (RuntimeException | LinkageError failure) {
            Logger.printException(() -> "Follower search stopped", failure);
            Utils.runOnMainThread(() -> {
                Rows rows = shown.get();
                if (rows != null) rows.finish(End.FAILED, -1);
            });
        } finally {
            FollowListExportPreference.RUNNING.set(false);
        }
    }

    private static final class Rows extends BaseAdapter implements TextWatcher {
        final List<Account> all = new ArrayList<>();
        final List<Account> matches = new ArrayList<>();
        final String owner;
        final AlertDialog dialog;
        final TextView counts;
        String query = "";
        String notice;

        Rows(String owner, AlertDialog dialog, TextView counts) {
            this.owner = owner;
            this.dialog = dialog;
            this.counts = counts;
        }

        boolean current() {
            if (!dialog.isShowing()) return false;
            if (owner.equals(SignedInUser.id())) return true;
            dialog.dismiss();
            return false;
        }

        void add(List<Account> page) {
            all.addAll(page);
            for (Account account : page) if (account.matches(query)) matches.add(account);
            refresh();
        }

        void finish(End end, int total) {
            if (!current()) return;
            notice = notice(counts.getContext(), end, all.size(), total);
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setVisibility(View.GONE);
            refresh();
        }

        void refresh() {
            Context context = counts.getContext();
            NumberFormat numbers = NumberFormat.getIntegerInstance();
            String loaded = numbers.format(all.size());
            String progress = notice == null ? L10n.f(context, "Reading your followers (%1$s)", loaded)
                    : L10n.f(context, "%1$s (%2$s)", L10n.t(context, "Followers"), loaded);
            String found = L10n.f(context, "Matches (%1$s)", numbers.format(matches.size()));
            counts.setText(progress + " · " + found + (notice == null || notice.isEmpty() ? "" : "\n" + notice));
            notifyDataSetChanged();
        }

        @Override public void afterTextChanged(Editable text) {
            if (!current()) return;
            query = text.toString();
            matches.clear();
            for (Account account : all) if (account.matches(query)) matches.add(account);
            refresh();
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
        @Override public int getCount() { return matches.size(); }
        @Override public Account getItem(int position) { return matches.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return false; }

        @Override public View getView(int position, View reused, ViewGroup parent) {
            Context context = parent.getContext();
            TextView row = (TextView) reused;
            if (row == null) {
                row = SettingsUi.text(context, "", SettingsUi.TEXT_BODY, SettingsUi.textPrimary(), Typeface.NORMAL);
                int gap = SettingsUi.dp(context, 8);
                row.setPadding(0, gap, 0, gap);
            }
            Account account = getItem(position);
            String label = account.nickname();
            if (!account.handle().isEmpty()) label += (label.isEmpty() ? "" : "\n") + "@" + account.handle();
            row.setText(label.isEmpty() ? L10n.t(context, "Unavailable") : label);
            return row;
        }
    }
}
