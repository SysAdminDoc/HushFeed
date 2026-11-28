// Forked from: https://github.com/MidTano/metra-tiktok-sponsorblock/blob/0830bb4f05cc2499250241fe105922007910492e/extensions/tiktok/src/main/java/app/morphe/extension/tiktok/adskip/AdSegmentList.java
/*
 * Copyright 2026 Metra contributors
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.adskip;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.L10n;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/** The marked ads: switch each on or off, rename, delete, and the recent scan log. */
final class AdSegmentList {
    private final Activity activity;
    private final Dialog dialog;
    private LinearLayout list;
    private boolean logOpen;

    private AdSegmentList(Activity activity) {
        this.activity = activity;
        this.dialog = new Dialog(activity, AdSkipUi.fullscreenTheme(activity));
    }

    static void open(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        Utils.runOnMainThread(() -> new AdSegmentList(activity).show());
    }

    private void show() {
        Context c = activity;
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(AdSkipUi.bg());

        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(12), dp(8));
        ImageView close = AdSkipUi.iconButton(c, AdIcons.Icon.CLOSE, L10n.t(activity, "Close"), 40);
        close.setOnClickListener(v -> dialog.dismiss());
        bar.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView title = AdSkipUi.text(c, L10n.t(activity, "Marked ads"), 18, AdSkipUi.text(), true);
        title.setPadding(dp(12), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(bar);

        ScrollView scroll = new ScrollView(c);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(4), dp(12), dp(24));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        AdSkipUi.padForSystemBars(root);

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setStatusBarColor(AdSkipUi.bg());
            window.setNavigationBarColor(AdSkipUi.bg());
            AdSkipUi.styleSystemBars(window);
        }
        refresh();
        dialog.show();
    }

    private void refresh() {
        Context c = activity;
        list.removeAllViews();
        List<AdSegment> segments = AdSegmentStore.all();

        list.addView(statistics());
        if (segments.isEmpty()) list.addView(empty());

        for (int i = segments.size() - 1; i >= 0; i--) list.addView(card(segments.get(i)));

        list.addView(sectionTitle(L10n.t(activity, "Backup")));
        LinearLayout backup = section();
        int count = segments.size();
        View export = actionRow(AdIcons.Icon.DOWNLOAD, AdSkipUi.good(), L10n.t(activity, "Export"),
                count == 0 ? L10n.t(activity, "There are no ads to export yet")
                        : L10n.f(activity, "Save %1$s ads to a file", String.valueOf(count)), AdSkipUi.text());
        export.setOnClickListener(v -> AdBackup.export(activity));
        AdSkipUi.enable(export, count > 0);
        backup.addView(export);
        backup.addView(rule());
        View importRow = actionRow(AdIcons.Icon.UPLOAD, AdSkipUi.good(), L10n.t(activity, "Import"),
                L10n.t(activity, "Add ads from a backup file"), AdSkipUi.text());
        importRow.setOnClickListener(v -> AdBackup.importFile(activity, () -> {
            if (dialog.isShowing()) refresh();
        }));
        backup.addView(importRow);
        list.addView(backup);

        if (!segments.isEmpty()) {
            LinearLayout danger = section();
            View clear = actionRow(AdIcons.Icon.DELETE, AdSkipUi.accent(), L10n.t(activity, "Delete all"),
                    L10n.t(activity, "Remove every marked ad from this phone"), AdSkipUi.accent());
            clear.setOnClickListener(v -> confirm(L10n.t(activity, "Delete every marked ad?"), () -> {
                AdSegmentStore.clear();
                AdScanner.clearAll();
                refresh();
            }));
            danger.addView(clear);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = dp(10);
            list.addView(danger, p);
        }

        List<String> log = AdSkipLog.lines();
        if (!log.isEmpty()) {
            // The log is for troubleshooting, so it stays folded until asked for.
            TextView heading = AdSkipUi.text(c, L10n.t(activity, "Recent checks"), 13, AdSkipUi.text_2(), true);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            heading.setPadding(dp(6), dp(10), dp(6), dp(10));
            heading.setCompoundDrawablePadding(dp(6));
            LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
            headingParams.topMargin = dp(16);
            list.addView(heading, headingParams);
            StringBuilder text = new StringBuilder();
            for (String line : log) text.append(line).append('\n');
            TextView lines = AdSkipUi.text(c, text.toString().trim(), 11, AdSkipUi.text_2(), false);
            lines.setTypeface(android.graphics.Typeface.MONOSPACE);
            lines.setBackground(AdSkipUi.round(AdSkipUi.surface(), dp(12)));
            lines.setPadding(dp(12), dp(10), dp(12), dp(10));
            lines.setTextIsSelectable(true);
            lines.setVisibility(logOpen ? View.VISIBLE : View.GONE);
            list.addView(lines);
            Runnable showState = () -> heading.setCompoundDrawablesRelative(null, null,
                    AdIcons.of(c, logOpen ? AdIcons.Icon.EXPAND_LESS : AdIcons.Icon.EXPAND_MORE, AdSkipUi.text_2(), 18), null);
            showState.run();
            heading.setOnClickListener(v -> {
                logOpen = !logOpen;
                lines.setVisibility(logOpen ? View.VISIBLE : View.GONE);
                showState.run();
            });
        }
    }

    /** Builds the local and shared skip-statistics summary card. */
    private View statistics() {
        Context c = activity;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(AdSkipUi.round(AdSkipUi.surface(), dp(16)));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(-1, -2);
        boxParams.bottomMargin = dp(12);
        box.setLayoutParams(boxParams);

        LinearLayout tiles = new LinearLayout(c);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        tiles.addView(tile(String.valueOf(AdSkipStats.skips()), L10n.t(activity, "Ads skipped")),
                new LinearLayout.LayoutParams(0, -2, 1f));
        tiles.addView(tile(AdSkipStats.duration(AdSkipStats.savedMs()), L10n.t(activity, "Time saved")),
                new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(tiles);

        return box;
    }

    private View sectionTitle(String text) {
        TextView title = AdSkipUi.text(activity, text, 13, AdSkipUi.text_2(), true);
        title.setPadding(dp(6), dp(22), dp(6), dp(8));
        return title;
    }

    private LinearLayout section() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(AdSkipUi.round(AdSkipUi.surface(), dp(14)));
        box.setClipToOutline(true);
        return box;
    }

    private View rule() {
        View line = new View(activity);
        line.setBackgroundColor(AdSkipUi.divider());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.75f)));
        p.leftMargin = dp(64);
        line.setLayoutParams(p);
        return line;
    }

    private View actionRow(AdIcons.Icon icon, int iconColor, String title, String detail, int titleColor) {
        Context c = activity;
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(64));
        row.setPadding(dp(14), dp(10), dp(12), dp(10));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(AdSkipUi.ripple()), null, AdSkipUi.round(Color.WHITE, dp(14))));
        row.setClickable(true);
        row.setFocusable(true);
        ImageView tile = new ImageView(c);
        tile.setScaleType(ImageView.ScaleType.CENTER);
        tile.setImageDrawable(AdIcons.of(c, icon, iconColor, 20));
        tile.setBackground(AdSkipUi.round(AdSkipUi.surface_hi(), dp(10)));
        row.addView(tile, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(dp(12), 0, dp(8), 0);
        text.addView(AdSkipUi.text(c, title, 15, titleColor, true));
        TextView line = AdSkipUi.text(c, detail, 12, AdSkipUi.text_2(), false);
        line.setPadding(0, dp(2), 0, 0);
        text.addView(line);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView chevron = new ImageView(c);
        chevron.setImageDrawable(AdIcons.of(c, AdIcons.Icon.CHEVRON_RIGHT, AdSkipUi.text_2(), 18));
        row.addView(chevron, new LinearLayout.LayoutParams(dp(18), dp(18)));
        return row;
    }

    private View empty() {
        Context c = activity;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(28), dp(24), dp(28));
        ImageView icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setImageDrawable(AdIcons.of(c, AdIcons.Icon.GRAPHIC_EQ, AdSkipUi.good(), 28));
        icon.setBackground(AdSkipUi.round(AdSkipUi.surface(), dp(32)));
        box.addView(icon, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView title = AdSkipUi.text(c, L10n.t(activity, "No ads marked yet"), 16, AdSkipUi.text(), true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(14), 0, dp(4));
        box.addView(title);
        TextView how = AdSkipUi.text(c, L10n.t(activity, "Open a video's share sheet and tap Mark ad."), 13, AdSkipUi.text_2(), false);
        how.setGravity(Gravity.CENTER);
        box.addView(how);
        return box;
    }

    private View tile(String value, String label) {
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.addView(AdSkipUi.text(activity, value, 26, AdSkipUi.good(), true));
        TextView caption = AdSkipUi.text(activity, label, 12, AdSkipUi.text_2(), false);
        caption.setPadding(0, dp(2), dp(8), 0);
        tile.addView(caption);
        return tile;
    }

    /** A captioned row of three small figures, each on its own raised cell. */

    private View card(AdSegment segment) {
        Context c = activity;
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(AdSkipUi.round(AdSkipUi.surface(), dp(14)));
        card.setPadding(dp(12), dp(12), dp(6), dp(12));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(8);
        card.setLayoutParams(cardParams);

        ImageView glyph = new ImageView(c);
        glyph.setScaleType(ImageView.ScaleType.CENTER);
        glyph.setBackground(AdSkipUi.round(AdSkipUi.surface_hi(), dp(12)));
        LinearLayout.LayoutParams glyphParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        glyphParams.rightMargin = dp(12);
        card.addView(glyph, glyphParams);
        paintGlyph(glyph, segment.enabled);

        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView name = AdSkipUi.text(c, segment.name, 15, segment.enabled ? AdSkipUi.text() : AdSkipUi.text_2(), true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(name);
        String details = L10n.f(activity, "%1$s s · skipped %2$s times · %3$s",
                AdSkipUi.seconds(segment.durationMs), String.valueOf(segment.skips),
                DateFormat.getDateInstance(DateFormat.SHORT).format(new Date(segment.createdAt)));
        TextView detailsView = AdSkipUi.text(c, details, 12, AdSkipUi.text_2(), false);
        text.addView(detailsView);
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));

        Switch toggle = new Switch(c);
        AdSkipUi.tint(toggle, AdSkipUi.good());
        toggle.setChecked(segment.enabled);
        toggle.setContentDescription(L10n.t(activity, "Skip this ad"));
        toggle.setOnCheckedChangeListener((b, on) -> {
            AdSegmentStore.setEnabled(segment.id, on);
            name.setTextColor(on ? AdSkipUi.text() : AdSkipUi.text_2());
            paintGlyph(glyph, on);
        });
        card.addView(toggle);

        ImageView more = AdSkipUi.iconButton(c, AdIcons.Icon.MORE, L10n.t(activity, "More options"), 36);
        more.setOnClickListener(v -> menu(segment));
        LinearLayout.LayoutParams moreParams = new LinearLayout.LayoutParams(dp(36), dp(36));
        moreParams.leftMargin = dp(6);
        card.addView(more, moreParams);
        card.setOnClickListener(v -> menu(segment));
        return card;
    }

    /** The card's waveform sign: green while the ad is skipped, grey while it is not. */
    private void paintGlyph(ImageView glyph, boolean on) {
        glyph.setImageDrawable(AdIcons.of(activity, AdIcons.Icon.GRAPHIC_EQ, on ? AdSkipUi.good() : AdSkipUi.text_2(), 20));
    }

    private void menu(AdSegment segment) {
        String[] items = {L10n.t(activity, "Rename"), L10n.t(activity, "Delete")};
        new AlertDialog.Builder(activity, AdSkipUi.alertTheme())
                .setTitle(segment.name)
                .setItems(items, (d, which) -> {
                    if (which == 0) rename(segment);
                    else confirm(L10n.f(activity, "Delete \"%1$s\"?", segment.name), () -> {
                        AdSegmentStore.remove(segment.id);
                        refresh();
                    });
                })
                .show();
    }

    private void rename(AdSegment segment) {
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setText(segment.name);
        field.setSelection(field.getText().length());
        LinearLayout box = new LinearLayout(activity);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(field, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(activity, AdSkipUi.alertTheme())
                .setTitle(L10n.t(activity, "Rename"))
                .setView(box)
                .setPositiveButton(L10n.t(activity, "Save"), (d, w) -> {
                    String value = field.getText().toString().trim();
                    if (!value.isEmpty()) AdSegmentStore.rename(segment.id, value);
                    refresh();
                })
                .setNegativeButton(L10n.t(activity, "Cancel"), null)
                .show();
    }

    private void confirm(String message, Runnable yes) {
        new AlertDialog.Builder(activity, AdSkipUi.alertTheme())
                .setMessage(message)
                .setPositiveButton(L10n.t(activity, "Delete"), (d, w) -> yes.run())
                .setNegativeButton(L10n.t(activity, "Cancel"), null)
                .show();
    }

    private int dp(float v) {
        return AdSkipUi.dp(activity, v);
    }
}
