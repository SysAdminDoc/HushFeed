/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.content.Context;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/** What a LIVE recording is made from (#37): the room's own stream file, or the phone's screen. */
public final class LiveRecordSource {
    private LiveRecordSource() {
    }

    public static final String STREAM = "stream";
    public static final String SCREEN = "screen";

    public static final String[] LABELS = {"Stream only", "Screen"};
    public static final String[] VALUES = {STREAM, SCREEN};

    /** True when the stored choice is the screen; anything unknown is the stream, as before. */
    public static boolean screen(String value) {
        return SCREEN.equals(value);
    }

    /**
     * Whether the app's own sound can be part of a screen recording: playback capture exists from
     * Android 10, and it needs the microphone permission TikTok already declares to be granted.
     */
    public static boolean audioAllowed(int sdk, boolean microphoneGranted) {
        return sdk >= 29 && microphoneGranted;
    }

    /** The choice in effect now. */
    public static boolean screen() {
        return screen(Settings.LIVE_RECORD_SOURCE.get());
    }

    /**
     * Lists both choices with the one in effect marked, from holding the Record button in a room
     * (#529). A pick is saved and named in a toast at once, and the next recording is made from it.
     */
    public static void pick(Context context) {
        String[] labels = new String[LABELS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = L10n.t(LABELS[i]);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(L10n.t("LIVE recording source"))
                .setNeutralButton(L10n.t("Timed LIVE recording"), (shown, which) -> timed(context))
                .setSingleChoiceItems(labels, screen() ? 1 : 0, (shown, which) -> {
                    choose(which);
                    shown.dismiss();
                })
                .create();
        dialog.show();
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    private static Spinner minutes(LinearLayout form, String label, int[] values) {
        String[] items = new String[values.length];
        for (int i = 0; i < items.length; i++) {
            items[i] = values[i] == 0 ? L10n.t("Now") : L10n.f("%d min", values[i]);
        }
        return choices(form, label, items);
    }

    private static Spinner choices(LinearLayout form, String label, String[] items) {
        Context context = form.getContext();
        TextView caption = new TextView(context);
        caption.setText(label);
        form.addView(caption);
        Spinner picker = new Spinner(context);
        picker.setContentDescription(label);
        picker.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, items));
        form.addView(picker);
        return picker;
    }

    private static String owner(Object room) {
        String[] ids = room == null ? null : LiveWindowMenu.hostIds(Reflect.readField(room, "owner"));
        return ids == null ? null : ids[0];
    }

    private static void explain(Context context, String text) {
        SettingsUi.styleStandardAlertDialog(new AlertDialog.Builder(context)
                .setMessage(text).setPositiveButton(android.R.string.ok, null).show());
    }

    private static void timed(Context context) {
        Activity activity = context instanceof Activity ? (Activity) context : null;
        Object page = activity == null ? null : LiveRecordChip.pageInFront(activity);
        Object room = LiveRecordChip.roomOf(page);
        String viewer = SignedInUser.id();
        String creator = owner(room);
        LiveRoomStream.Pick pick = LiveRoomStream.fromPage(page, room,
                LiveRoomStream.forRecording(Settings.LIVE_RECORD_QUALITY.get(), LiveControls.lastQualityPick()));
        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(L10n.t("Timed LIVE recording"))
                .setNegativeButton(android.R.string.cancel, null);
        String history = TimedLiveService.history(context);
        if (!LiveRecordChip.enabled() || viewer == null || viewer.isEmpty() || creator == null
                || pick.target == null || pick.target.creator == null || pick.target.creator.isEmpty()
                || pick.target.room == null || !pick.target.room.equals(LiveRecordChip.roomKey(room))) {
            builder.setMessage(L10n.t("Open a LIVE while signed in to schedule a recording.") + history);
        } else if (!TimedLiveService.notifications(context)) {
            builder.setMessage(L10n.t("Allow notifications to see the Stop button.") + history);
        } else {
            LinearLayout form = new LinearLayout(context);
            form.setOrientation(LinearLayout.VERTICAL);
            int inset = Math.round(20 * context.getResources().getDisplayMetrics().density);
            form.setPadding(inset, inset, inset, 0);
            int[] delays = {0, 5, 15, 30};
            int[] durations = {5, 15, 30, 60};
            Spinner delay = minutes(form, L10n.t("Start in"), delays);
            Spinner duration = minutes(form, L10n.t("Record for"), durations);
            String[] labels = LiveRecordQuality.LABELS.clone();
            for (int i = 0; i < labels.length; i++) labels[i] = L10n.t(labels[i]);
            Spinner quality = choices(form, L10n.t("LIVE recording quality"), labels);
            quality.setSelection(LiveRecordQuality.indexOf(Settings.LIVE_RECORD_QUALITY.get()));
            android.widget.ScrollView scroll = new android.widget.ScrollView(context);
            scroll.addView(form);
            builder.setTitle(L10n.f("Record @%s", pick.target.creator))
                    .setMessage(L10n.t("Only this stream will be saved, even if you leave. Use the notification to stop it.")
                            + history)
                    .setView(scroll)
                    .setPositiveButton(L10n.t("Schedule"), (shown, which) -> {
                        Object front = LiveRecordChip.pageInFront(activity);
                        Object current = LiveRecordChip.roomOf(front);
                        String choice = LiveRecordQuality.VALUES[quality.getSelectedItemPosition()];
                        LiveRoomStream.Pick selected = LiveRoomStream.fromPage(front, current,
                                LiveRoomStream.forRecording(choice, LiveControls.lastQualityPick()));
                        if (selected.target == null || !pick.target.room.equals(selected.target.room)
                                || !creator.equals(owner(current)) || !viewer.equals(SignedInUser.id())
                                || !pick.target.room.equals(LiveRecordChip.roomKey(current))) {
                            explain(context, L10n.t("The LIVE changed. Open the recorder again."));
                            return;
                        }
                        TimedLiveService.Window window = new TimedLiveService.Window(viewer, creator, selected.target,
                                delays[delay.getSelectedItemPosition()], durations[duration.getSelectedItemPosition()]);
                        String error = L10n.t("Couldn't schedule this LIVE. You can record up to two different streams.");
                        if (!TimedLiveService.schedule(context, window, accepted -> {
                            if (accepted) Utils.showToastShort(L10n.f("LIVE %1$d scheduled", window.slot + 1));
                            else if (!activity.isDestroyed() && !activity.isFinishing()) explain(activity, error);
                        })) explain(context, error);
                    });
        }
        SettingsUi.styleStandardAlertDialog(builder.show());
    }

    /** Saves choice number {@code which} and says what it is. */
    static void choose(int which) {
        if (which < 0 || which >= VALUES.length) return;
        Settings.LIVE_RECORD_SOURCE.save(VALUES[which]);
        Utils.showToastShort(L10n.t(LABELS[which]));
    }
}
