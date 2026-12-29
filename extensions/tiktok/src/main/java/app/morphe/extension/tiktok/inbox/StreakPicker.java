/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.preference.Preference;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.download.SavedStickerSaves;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.InputTextPreference;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;
import app.morphe.extension.tiktok.settings.preference.TogglePreference;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static app.morphe.extension.tiktok.settings.preference.SettingsUi.dp;

/** A tap edits the schedule only. Sending still goes through AutoStreak. */
@SuppressWarnings("deprecation")
public final class StreakPicker extends Preference implements ImmediateAction {
    private final InputTextPreference who;
    private final TogglePreference spark;
    private final Runnable refresh;

    public StreakPicker(Context context, InputTextPreference who, Runnable refresh) {
        this(context, who, null, refresh);
    }

    public StreakPicker(Context context, TogglePreference spark) {
        this(context, null, spark, null);
    }

    private StreakPicker(Context context, InputTextPreference who, TogglePreference spark, Runnable refresh) {
        super(context);
        this.who = who;
        this.spark = spark;
        this.refresh = refresh;
        setPersistent(false);
        setKey(who != null ? "action_pick_streak_friends" : Settings.AUTO_STREAK_STICKER.key);
        if (who != null) {
            setTitle(L10n.t(context, "Choose streak friends"));
            setSummary(L10n.t(context, "Pick from your message contacts. Chats with a streak come first, then recent ones."));
        } else {
            setTitle(L10n.t(context, "Saved sticker"));
            refreshStickerSummary();
        }
        setOnPreferenceClickListener(preference -> {
            open();
            return true;
        });
    }

    @Override public boolean actsOnTap() { return true; }

    @Override protected void onBindView(View view) {
        super.onBindView(view);
        SettingsUi.styleTitleAndSummary(view);
    }

    public void refreshStickerSummary() {
        if (who != null) return;
        setSummary(Settings.AUTO_STREAK_STICKER.get().isEmpty()
                ? L10n.t(getContext(), "Choose a saved sticker for your streaks.")
                : L10n.t(getContext(), "Your sticker replaces the message while sparks are off."));
    }

    static boolean canPick(ImageView image) {
        if (!(image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable drawable)) return false;
        Bitmap bitmap = drawable.getBitmap();
        return bitmap != null && !bitmap.isRecycled();
    }

    private void open() {
        Context context = getContext();
        if (SettingsUi.dialogOpen(getKey(), context)) return;
        String account = SignedInUser.id();
        if (account == null || account.isEmpty()) {
            Utils.showToastShort(L10n.t(context, "Sign in to TikTok first"));
            return;
        }
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        int gap = dp(context, 12);
        body.setPadding(gap, 0, gap, 0);
        body.addView(new ProgressBar(context), -1, dp(context, 72));
        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(getTitle()).setView(body).setNegativeButton(L10n.t(context, "Cancel"), null);
        if (who != null) builder.setPositiveButton(L10n.t(context, "Done"), null);
        else builder.setNeutralButton(L10n.t(context, "Use message instead"), (dialog, which) -> saveSticker(account, ""));
        AlertDialog dialog = builder.show();
        SettingsUi.dialogOpened(getKey(), context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
        if (who != null) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        boolean started = Utils.runOnBackgroundThread(() -> {
            try {
                List<StreakContacts.Friend> contacts = who == null ? null : StreakContacts.friends(context, account);
                List<SavedStickerSaves.Item> saved = who != null ? null : SavedStickerSaves.streakChoices();
                Utils.runOnMainThread(() -> {
                    if (!dialog.isShowing()) return;
                    if (!account.equals(SignedInUser.id()) || (contacts == null && saved == null)) {
                        unavailable(dialog);
                        return;
                    }
                    body.removeAllViews();
                    if (contacts != null) chooseFriends(account, dialog, body, contacts);
                    else chooseSticker(account, dialog, body, saved);
                });
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                Utils.runOnMainThread(() -> unavailable(dialog));
            } catch (RuntimeException failure) {
                Logger.printException(() -> "Could not load streak choices", failure);
                Utils.runOnMainThread(() -> unavailable(dialog));
            }
        });
        if (!started) unavailable(dialog);
    }

    private void unavailable(AlertDialog dialog) {
        if (!dialog.isShowing()) return;
        dialog.dismiss();
        Utils.showToastShort(L10n.t(getContext(), "Couldn't load the list. Try again."));
    }

    private void chooseFriends(String account, AlertDialog dialog, LinearLayout body,
                               List<StreakContacts.Friend> contacts) {
        Context context = getContext();
        if (contacts.isEmpty()) {
            dialog.dismiss();
            Utils.showToastShort(L10n.t(context, "Open your Inbox first"));
            return;
        }
        String before = Settings.AUTO_STREAK_RECIPIENT.get();
        Set<String> selected = new HashSet<>(StreakMessenger.handlesOf(before));
        List<StreakContacts.Friend> shown = new ArrayList<>(contacts);
        EditText search = new EditText(context);
        search.setSingleLine();
        search.setHint(L10n.t(context, "Search"));
        body.addView(search, -1, -2);
        GridView grid = grid(body);
        BaseAdapter adapter = new Tiles(shown) {
            @Override public View getView(int index, View recycled, ViewGroup parent) {
                StreakContacts.Friend friend = shown.get(index);
                boolean picked = selected.contains(friend.handle);
                TextView cell = recycled instanceof TextView ? (TextView) recycled : new TextView(context);
                // The streak TikTok already keeps for the chat, so a friend with one is easy to spot.
                cell.setText((picked ? "✓ " : "") + friend.name + "\n@" + friend.handle
                        + (friend.streak > 0 ? "\n🔥 " + friend.streak : ""));
                cell.setMaxLines(3);
                cell.setGravity(Gravity.CENTER);
                cell.setTextSize(13);
                cell.setTextColor(SettingsUi.textPrimary());
                return tile(cell, picked);
            }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> {
            String handle = shown.get(position).handle;
            if (!selected.add(handle)) selected.remove(handle);
            adapter.notifyDataSetChanged();
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) {
                String q = value.toString().trim().toLowerCase(Locale.ROOT);
                shown.clear();
                for (StreakContacts.Friend friend : contacts) {
                    if (friend.name.toLowerCase(Locale.ROOT).contains(q) || ("@" + friend.handle).contains(q)) {
                        shown.add(friend);
                    }
                }
                adapter.notifyDataSetChanged();
            }
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!account.equals(SignedInUser.id()) || !before.equals(Settings.AUTO_STREAK_RECIPIENT.get())) {
                unavailable(dialog);
                return;
            }
            String after = StreakContacts.update(before, contacts, selected);
            if (!after.equals(before)) {
                if (!Settings.AUTO_STREAK_RECIPIENT.save(after)) {
                    Utils.showToastShort(L10n.t(context, "Couldn't save the change. Try again."));
                    return;
                }
                who.setText(after);
                AutoStreak.recipientChanged(context, before);
                refresh.run();
            }
            dialog.dismiss();
        });
    }

    private void saveSticker(String account, String key) {
        if (!account.equals(SignedInUser.id()) || !Settings.AUTO_STREAK_STICKER.save(key)) {
            Utils.showToastShort(L10n.t(getContext(), "Couldn't save the change. Try again."));
            return;
        }
        if (Settings.AUTO_STREAK_SPARK.get() && Settings.AUTO_STREAK_SPARK.save(false)) spark.setChecked(false);
        refreshStickerSummary();
    }

    private void chooseSticker(String account, AlertDialog dialog, LinearLayout body, List<SavedStickerSaves.Item> saved) {
        if (saved.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText(L10n.t(getContext(), "You have no saved stickers"));
            body.addView(empty);
            return;
        }
        GridView grid = grid(body);
        String current = Settings.AUTO_STREAK_STICKER.get();
        LruCache<String, Bitmap> images = new LruCache<>(32);
        grid.setAdapter(new Tiles(saved) {
            @Override public View getView(int index, View recycled, ViewGroup parent) {
                ImageView image = recycled instanceof ImageView ? (ImageView) recycled : new ImageView(getContext());
                SavedStickerSaves.Item item = saved.get(index);
                image.setTag(item);
                image.setContentDescription(L10n.f(getContext(), "Sticker %1$d", index + 1));
                Bitmap cached = images.get(item.key);
                if (cached == null) image.setImageDrawable(null);
                else image.setImageBitmap(cached);
                if (cached == null) Utils.runOnBackgroundThread(() -> {
                    try {
                        Bitmap preview = item.preview(getContext().getApplicationContext());
                        images.put(item.key, preview);
                        Utils.runOnMainThread(() -> {
                            if (dialog.isShowing() && image.getTag() == item) image.setImageBitmap(preview);
                        });
                    } catch (IOException | RuntimeException failed) {
                        Logger.printInfo(() -> "Could not load a sticker preview", failed);
                    }
                });
                return tile(image, current.equals(item.key));
            }
        });
        grid.setOnItemClickListener((parent, view, position, id) -> {
            if (view.getTag() != saved.get(position) || !canPick((ImageView) view)) return;
            saveSticker(account, saved.get(position).key);
            dialog.dismiss();
        });
    }

    private GridView grid(LinearLayout body) {
        GridView grid = new GridView(getContext());
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(getContext(), 92));
        grid.setHorizontalSpacing(dp(getContext(), 6));
        grid.setVerticalSpacing(dp(getContext(), 6));
        body.addView(grid, -1, SettingsUi.dialogListHeight(getContext(), 360));
        return grid;
    }

    private abstract static class Tiles extends BaseAdapter {
        private final List<?> entries;
        Tiles(List<?> entries) { this.entries = entries; }
        @Override public int getCount() { return entries.size(); }
        @Override public Object getItem(int index) { return entries.get(index); }
        @Override public long getItemId(int index) { return index; }

        View tile(View view, boolean picked) {
            Context context = view.getContext();
            GradientDrawable background = new GradientDrawable();
            background.setColor(SettingsUi.surface());
            background.setCornerRadius(dp(context, 14));
            if (picked) background.setStroke(dp(context, 2), SettingsUi.accent());
            view.setBackground(background);
            view.setSelected(picked);
            int padding = dp(context, 6);
            view.setPadding(padding, padding, padding, padding);
            view.setLayoutParams(new AbsListView.LayoutParams(-1, dp(context, 92)));
            return view;
        }
    }
}
