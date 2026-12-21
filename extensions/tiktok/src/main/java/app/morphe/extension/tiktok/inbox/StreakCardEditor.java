/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.morphe.extension.tiktok.settings.preference.SettingsUi.dp;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.app.Fragment;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.comment.StickerCreator;
import app.morphe.extension.tiktok.download.StreakCardVideo;
import app.morphe.extension.tiktok.profile.LocalOtherProfiles;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/** The draft lives only in this dialog. Nothing reads a conversation or dispatches a message. */
@SuppressWarnings("deprecation")
public final class StreakCardEditor implements TextWatcher {
    private static final String KEY = "action_streak_card";
    private final Activity owner;
    private final Dialog dialog;
    private final Preview preview;
    private final Button replay, save;
    private final EditText days, friends, messages, mine, theirs, pet;
    private final Bitmap[] photos = new Bitmap[2];
    private final Button[] picks = new Button[2];
    private final String[] photoNames;
    private boolean saving;

    public static boolean open(Context context) {
        if (SettingsUi.dialogOpen(KEY, context)) return true;
        Context current = context;
        while (current instanceof ContextWrapper && !(current instanceof Activity)) {
            current = ((ContextWrapper) current).getBaseContext();
        }
        if (!(current instanceof Activity)) return false;
        Activity activity = (Activity) current;
        if (activity.isFinishing() || activity.isDestroyed()) return false;
        StreakCardEditor editor = new StreakCardEditor(activity);
        editor.dialog.show();
        SettingsUi.styleFramedDialog(editor.dialog);
        SettingsUi.dialogOpened(KEY, context, editor.dialog);
        return true;
    }

    private StreakCardEditor(Activity activity) {
        owner = activity;
        dialog = new Dialog(owner);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        int pad = dp(owner, 16);
        LinearLayout sheet = column();
        sheet.setPadding(pad, dp(owner, 8), pad, dp(owner, 6));
        sheet.setBackground(SettingsUi.roundedSurface(owner, 22, true));
        LinearLayout title = row(sheet);
        TextView heading = SettingsUi.dialogTitle(owner, L10n.t(owner, "Create a streak card"));
        heading.setPadding(0, 0, 0, 0);
        title.addView(heading, weighted());
        Button close = button(L10n.t(owner, "Close"), false);
        title.addView(close);
        close.setOnClickListener(v -> dialog.dismiss());

        ScrollView scroll = new ScrollView(owner);
        sheet.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f));
        LinearLayout form = column();
        scroll.addView(form);
        preview = new Preview(owner);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(owner, 144), dp(owner, 256));
        size.gravity = Gravity.CENTER_HORIZONTAL;
        size.topMargin = size.bottomMargin = dp(owner, 8);
        form.addView(preview, size);
        form.addView(SettingsUi.text(owner, L10n.t(owner,
                "Use the video from your gallery to add it to your Story. Only streak days are required."),
                14, SettingsUi.textSecondary(), Typeface.NORMAL));
        days = editorField(form, L10n.t(owner, "Streak days"), 5, true);
        LinearLayout stats = row(form);
        friends = editorField(stats, L10n.t(owner, "Days as friends"), 5, true);
        messages = editorField(stats, L10n.t(owner, "Messages"), 9, true);
        LinearLayout names = row(form);
        mine = editorField(names, L10n.t(owner, "Your handle"), 25, false);
        theirs = editorField(names, L10n.t(owner, "Friend's handle"), 25, false);

        photoNames = new String[]{L10n.t(owner, "Your photo"), L10n.t(owner, "Friend's photo")};
        LinearLayout pictures = row(form);
        for (int i = 0; i < 2; i++) {
            int slot = i;
            Button pick = picks[i] = button(photoNames[i], false);
            pictures.addView(pick, weighted());
            pick.setOnClickListener(v -> {
                if (photos[slot] != null) setPhoto(slot, null);
                else choose(slot);
            });
        }
        pet = editorField(form, L10n.t(owner, "Streak Pet"), 28, false);

        LinearLayout actions = row(sheet);
        replay = button(L10n.t(owner, "Replay"), false);
        save = button(L10n.t(owner, "Save video"), true);
        actions.addView(replay, weighted());
        actions.addView(save, weighted());
        replay.setOnClickListener(v -> {
            scroll.scrollTo(0, 0);
            preview.play();
        });
        save.setOnClickListener(v -> export());
        days.setText("100");
        dialog.setContentView(sheet);
        dialog.setOnDismissListener(ignored -> preview.timer.cancel());
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(owner);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(owner);
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, MATCH_PARENT, WRAP_CONTENT);
        return row;
    }

    private static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(owner);
        button.setText(label);
        SettingsUi.styleActionButton(button, primary);
        return button;
    }

    private EditText editorField(LinearLayout parent, String name, int length, boolean number) {
        LinearLayout box = column();
        if (parent.getOrientation() == LinearLayout.HORIZONTAL) {
            LinearLayout.LayoutParams params = weighted();
            if (parent.getChildCount() > 0) params.setMarginStart(dp(owner, 10));
            parent.addView(box, params);
        } else parent.addView(box);
        TextView label = SettingsUi.text(owner, name, 13, SettingsUi.textSecondary(), Typeface.BOLD);
        label.setPadding(0, dp(owner, 8), 0, dp(owner, 3));
        box.addView(label);
        EditText input = new EditText(owner);
        input.setSingleLine(true);
        input.setHint(name);
        input.setInputType(number ? InputType.TYPE_CLASS_NUMBER
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});
        SettingsUi.styleEditText(input);
        SettingsUi.labelEditor(label, input);
        input.addTextChangedListener(this);
        box.addView(input);
        return input;
    }

    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
    @Override public void afterTextChanged(Editable value) { refresh(); }

    private static String text(EditText field) { return field.getText().toString().trim(); }

    // A slot stays disabled from the tap through the picker and its background decode.
    private boolean canSave() {
        return !saving && picks[0].isEnabled() && picks[1].isEnabled();
    }

    private void refresh() {
        String input = text(days);
        int count = input.isEmpty() ? 0 : Integer.parseInt(input);
        save.setEnabled(count > 0 && canSave());
        replay.setEnabled(count > 0);
        preview.timer.cancel();
        preview.elapsed = StreakCard.ANIMATION_MS;
        preview.card = count > 0 ? new StreakCard(owner, count, text(friends), text(messages),
                text(mine), text(theirs), text(pet), photos[0], photos[1]) : null;
        preview.setContentDescription(preview.card == null ? null : preview.card.description());
        preview.invalidate();
    }

    private void export() {
        StreakCard snapshot = preview.card;
        if (snapshot == null || !canSave()) return;
        saving = true;
        save.setEnabled(false);
        save.setText(L10n.t(owner, "Saving video"));
        Context app = owner.getApplicationContext();
        if (!Utils.runOnBackgroundThread(() -> {
            String name = null;
            try {
                name = StreakCardVideo.export(app, snapshot);
            } catch (IOException | RuntimeException | OutOfMemoryError failure) {
                Logger.printException(() -> "Could not save the streak video", failure);
            }
            String result = name;
            Utils.runOnMainThread(() -> finished(result));
        })) finished(null);
    }

    private void finished(String name) {
        saving = false;
        if (dialog.isShowing()) {
            save.setText(L10n.t(owner, "Save video"));
            save.setEnabled(preview.card != null && canSave());
        }
        Utils.showToastShort(name == null ? L10n.t(owner, "Couldn't save this one. Try again.")
                : L10n.f(owner, "Saved %1$s", name));
    }

    static final class Preview extends View {
        StreakCard card;
        int elapsed;
        final ValueAnimator timer = ValueAnimator.ofInt(0, StreakCard.ANIMATION_MS);

        Preview(Context context) {
            super(context);
            timer.setInterpolator(new LinearInterpolator());
            timer.setDuration(StreakCard.ANIMATION_MS);
            timer.addUpdateListener(animation -> {
                elapsed = (int) animation.getAnimatedValue();
                invalidate();
            });
        }

        void play() {
            timer.cancel();
            timer.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (card != null) card.draw(canvas, getWidth(), getHeight(), elapsed);
        }
    }

    private void choose(int slot) {
        if (!picks[0].isEnabled() || !picks[1].isEnabled()) return;
        if (owner.getFragmentManager().findFragmentByTag(KEY) != null) return;
        picks[slot].setEnabled(false);
        save.setEnabled(false);
        Picker picker = new Picker();
        picker.editor = new WeakReference<>(this);
        picker.slot = slot;
        owner.getFragmentManager().beginTransaction().add(picker, KEY).commitAllowingStateLoss();
    }

    /** Only the editor which launched the picker can accept a photo. */
    public static final class Picker extends Fragment {
        private static final int REQUEST = 747;
        private WeakReference<StreakCardEditor> editor;
        private int slot;

        @Override public void onCreate(Bundle state) {
            super.onCreate(state);
            if (editor == null) {
                leave();
                return;
            }
            try {
                startActivityForResult(StickerCreator.pickIntent(), REQUEST);
            } catch (RuntimeException error) {
                leave();
                StreakCardEditor target = editor.get();
                if (target != null) target.cancelPhoto(slot);
                Logger.printException(() -> "Could not open the streak photo picker", error);
                Utils.showToastShort(L10n.t("Couldn't open your photos. Try again."));
            }
        }

        @Override public void onActivityResult(int request, int result, Intent data) {
            if (request != REQUEST) return;
            leave();
            StreakCardEditor target = editor == null ? null : editor.get();
            if (target == null || !target.dialog.isShowing()) return;
            if (result != Activity.RESULT_OK) {
                target.cancelPhoto(slot);
                return;
            }
            target.loadPhoto(slot, data == null ? null : data.getData());
        }

        private void leave() {
            if (getFragmentManager() != null) {
                getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
            }
        }
    }

    private void cancelPhoto(int slot) {
        picks[slot].setEnabled(true);
        save.setEnabled(preview.card != null && canSave());
    }

    private void loadPhoto(int slot, Uri uri) {
        if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                || !Utils.runOnBackgroundThread(() -> {
                    Bitmap photo = null;
                    try {
                        photo = LocalOtherProfiles.prepareAvatar(owner.getContentResolver().openInputStream(uri));
                    } catch (IOException | RuntimeException | OutOfMemoryError failure) {
                        Logger.printInfo(() -> "Could not read a streak photo");
                    }
                    Bitmap result = photo;
                    Utils.runOnMainThread(() -> loaded(slot, result));
                })) loaded(slot, null);
    }

    private void loaded(int slot, Bitmap photo) {
        if (!dialog.isShowing()) return;
        picks[slot].setEnabled(true);
        if (photo == null) {
            save.setEnabled(preview.card != null && canSave());
            Utils.showToastShort(L10n.t(owner, "Couldn't use that picture. Pick another."));
        } else setPhoto(slot, photo);
    }

    private void setPhoto(int slot, Bitmap photo) {
        photos[slot] = photo;
        Button pick = picks[slot];
        pick.setText(photo == null ? photoNames[slot] : L10n.t(owner, "Remove"));
        pick.setContentDescription(photo == null ? null : L10n.f(owner, "%1$s, %2$s", pick.getText(), photoNames[slot]));
        refresh();
    }
}
