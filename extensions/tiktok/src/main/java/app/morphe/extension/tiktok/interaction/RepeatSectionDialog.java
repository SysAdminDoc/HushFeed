/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * Picks the start and end {@link RepeatSection} loops between. Each has a slider in half seconds and
 * two buttons for one step, and the video moves along, so the picture shows where the section
 * begins and ends. A screen reader hears the time each one is at.
 */
final class RepeatSectionDialog {
    static final long STEP_MS = 500;
    /** How far before the end the video is shown, so the last moments of the section can be seen. */
    private static final long BEFORE_END_MS = 1500;

    private final Context context;
    private final String videoId;
    private final long durationMs;
    private final Edge start;
    private final Edge end;

    /** One end of the section: its time, slider and buttons. */
    private final class Edge {
        final String name;
        final TextView label;
        final SeekBar slider;
        long ms;

        Edge(LinearLayout form, String tag, String name, String earlier, String later) {
            this.name = L10n.t(context, name);
            label = SettingsUi.text(context, "", SettingsUi.TEXT_BODY, SettingsUi.textPrimary(), Typeface.NORMAL);
            label.setTag("repeat_section_" + tag);
            label.setPadding(0, SettingsUi.dp(context, 12), 0, 0);
            form.addView(label);

            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(step(tag + "_earlier", "\u2212", earlier, -STEP_MS));
            slider = new SeekBar(context);
            slider.setTag("repeat_section_" + tag + "_slider");
            slider.setMax((int) (durationMs / STEP_MS));
            slider.setMinimumHeight(SettingsUi.dp(context, 48));
            ColorStateList tint = ColorStateList.valueOf(SettingsUi.accent());
            slider.setProgressTintList(tint);
            slider.setThumbTintList(tint);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                private boolean dragging;

                @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
                    // The last step stands for the whole length, which is rarely an even half second.
                    move(Edge.this, progress == bar.getMax() ? durationMs : progress * STEP_MS);
                    if (!dragging) preview(Edge.this);
                }

                @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }

                @Override public void onStopTrackingTouch(SeekBar bar) {
                    dragging = false;
                    preview(Edge.this);
                }
            });
            row.addView(slider, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(step(tag + "_later", "+", later, STEP_MS));
            // Time runs left to right in every language here, the buttons and the slider together.
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            form.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private Button step(String tag, String sign, String spoken, long byMs) {
            Button button = new Button(context);
            button.setText(sign);
            SettingsUi.styleActionButton(button, false);
            button.setContentDescription(L10n.t(context, spoken));
            button.setTag("repeat_section_" + tag);
            button.setOnClickListener(view -> {
                // The slider isn't what was touched, so the new time is read out from the label.
                label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                move(this, ms + byMs);
                preview(this);
            });
            return button;
        }

        void set(long toMs) {
            ms = toMs;
            String time = time(ms);
            label.setText(L10n.f(context, "%1$s: %2$s", name, time));
            int step = ms >= durationMs ? slider.getMax() : (int) (ms / STEP_MS);
            if (slider.getProgress() != step) slider.setProgress(step);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                slider.setContentDescription(name);
                slider.setStateDescription(time);
            } else {
                slider.setContentDescription(L10n.f(context, "%1$s: %2$s", name, time));
            }
        }
    }

    private RepeatSectionDialog(Context context, LinearLayout form, RepeatSection.Tick tick) {
        this.context = context;
        videoId = tick.id;
        durationMs = tick.durationMs;
        start = new Edge(form, "start", "Section start", "Start earlier", "Start later");
        end = new Edge(form, "end", "Section end", "End earlier", "End later");
        RepeatSection.Section now = RepeatSection.repeating(videoId);
        // Held where the section should begin, most likely. Too near the end leaves the whole video.
        long from = now != null ? now.startMs : tick.positionMs / STEP_MS * STEP_MS;
        long to = now != null ? now.endMs : durationMs;
        if (now != null && to >= durationMs - RepeatSection.END_ROOM_MS) to = durationMs;
        if (from < 0 || from > to - RepeatSection.SHORTEST_MS) from = 0;
        start.set(from);
        end.set(to);
    }

    /** Moves one end, kept inside the video and at least the shortest section from the other. */
    private void move(Edge edge, long toMs) {
        if (edge == start) edge.set(Math.max(0, Math.min(toMs, end.ms - RepeatSection.SHORTEST_MS)));
        else edge.set(Math.min(durationMs, Math.max(toMs, start.ms + RepeatSection.SHORTEST_MS)));
    }

    private void preview(Edge edge) {
        RepeatSection.show(videoId, edge == start ? start.ms : Math.max(start.ms, end.ms - BEFORE_END_MS));
    }

    static AlertDialog show(Activity activity, RepeatSection.Tick tick) {
        SettingsUi.syncDarkMode(activity);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = SettingsUi.dp(activity, 22);
        form.setPadding(padding, padding, padding, 0);
        TextView heading = SettingsUi.text(activity, L10n.t(activity, "Repeat a section"), SettingsUi.TEXT_HEADLINE,
                SettingsUi.textPrimary(), Typeface.BOLD);
        SettingsUi.markDialogHeading(heading);
        form.addView(heading);
        RepeatSectionDialog choice = new RepeatSectionDialog(activity, form, tick);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setView(scroll)
                .setPositiveButton(L10n.t(activity, "Repeat"), (shown, which) -> choice.repeat())
                .setNegativeButton(L10n.t(activity, "Cancel"), null);
        if (RepeatSection.repeating(tick.id) != null) {
            builder.setNeutralButton(L10n.t(activity, "Stop repeating"), (shown, which) -> RepeatSection.stop());
        }
        AlertDialog dialog = builder.create();
        RepeatSection.picking(true);
        dialog.setOnDismissListener(gone -> RepeatSection.picking(false));
        dialog.show();
        SettingsUi.styleStandardAlertDialog(dialog);
        // Low and barely dimmed, so the video stays in view above it.
        if (dialog.getWindow() != null) {
            dialog.getWindow().setGravity(Gravity.BOTTOM);
            dialog.getWindow().setDimAmount(0.2f);
        }
        return dialog;
    }

    private void repeat() {
        if (!RepeatSection.start(videoId, start.ms, end.ms)) {
            RepeatSection.stop();
            Utils.showToastShort(L10n.t("That video isn't playing anymore"));
            return;
        }
        Utils.showToastShort(L10n.f("Repeating %1$s to %2$s", time(start.ms), time(end.ms)));
    }

    /** {@code 1:05.5}, in minutes even past an hour. */
    static String time(long ms) {
        return String.format(Locale.ROOT, "%d:%02d.%d", ms / 60_000, ms / 1000 % 60, ms % 1000 / 100);
    }
}
