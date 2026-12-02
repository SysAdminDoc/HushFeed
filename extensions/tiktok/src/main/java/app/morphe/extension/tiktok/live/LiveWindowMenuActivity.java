/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.playback.PictureInPicture;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import java.util.List;

/**
 * The menu a LIVE's small window opens (#413): a dark sheet of rows at the bottom of the screen,
 * one tap each, over a see-through screen in a task of its own, so TikTok's window stays where it
 * is and keeps playing. A tap outside the sheet, Back, or leaving it closes it; a row does its
 * thing and closes it. What the rows are and do is {@link LiveWindowMenu}'s. A video's small
 * window opens it too ({@link #feedIntent}), with that window's rows.
 */
public final class LiveWindowMenuActivity extends Activity {
    /** Set when a video's small window opened the menu rather than a LIVE's. */
    public static final String EXTRA_FEED ="app.morphe.extension.tiktok.WINDOW_MENU_FEED";
    private static final int SCRIM = 0x99000000;
    private static final int SHEET = 0xFF161616;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int MUTED = 0xFF9A9A9A;
    /** TikTok's cyan, for the quality playing now and the one recordings are saved at. */
    private static final int ACCENT = 0xFF25F4EE;
    private static final String CHECK = String.valueOf((char) 0x2713);

    private Object room;
    private List<LiveWindowMenu.Row> rows;

    /** Opens the menu in a task of its own, from any context. */
    static Intent intent(Context context) {
        return new Intent(context, LiveWindowMenuActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Opens the menu for a video's small window, in a task of its own (#413). */
    public static Intent feedIntent(Context context) {
        return intent(context).putExtra(EXTRA_FEED, true);
    }

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_Translucent_NoTitleBar);
        super.onCreate(state);
        setTitle(L10n.t("Hushfeed menu"));
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_FEED, false)) {
            if (LiveWindowMenu.windowPost() == null) {
                Utils.showToastShort(L10n.t("No video selected. Open a video first."));
                finish();
                return;
            }
            rows = LiveWindowMenu.feedRows(SettingsStatus.advancedDownloadsEnabled,
                    PictureInPicture.menuHasPrevious(), PictureInPicture.menuHasNext());
            setContentView(sheet());
            return;
        }
        room = LiveRecordChip.pipRoom(LivePipRecord.windowActivity());
        Object player = LiveWindowMenu.player();
        rows = LiveWindowMenu.rows(room, LiveRecordChip.pipButtonState(), player != null,
                LiveWindowMenu.playing(player));
        if (rows.isEmpty()) {
            Utils.showToastShort(L10n.t("No LIVE found. Reopen the LIVE."));
            finish();
            return;
        }
        setContentView(sheet());
    }

    @Override
    protected void onStop() {
        super.onStop();
        // The menu is for the window it was opened from; going home or elsewhere ends it.
        if (!isFinishing()) finish();
    }

    /** The rows the menu shows, for the tests. */
    List<LiveWindowMenu.Row> rows() {
        return rows;
    }

    private View sheet() {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(SCRIM);
        screen.setOnClickListener(outside -> finish());

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(8), 0, dp(8));
        for (LiveWindowMenu.Row row : rows) list.addView(row.kind == LiveWindowMenu.HEADER ? heading(row) : line(row));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        GradientDrawable background = new GradientDrawable();
        background.setColor(SHEET);
        float corner = dp(16);
        background.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        scroll.setBackground(background);
        scroll.setClipToOutline(true);
        // A tap between rows stays in the sheet rather than closing it.
        scroll.setClickable(true);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        // The sheet takes three quarters of the screen at most and scrolls past that.
        place.topMargin = getResources().getDisplayMetrics().heightPixels / 4;
        screen.addView(scroll, place);
        screen.setOnApplyWindowInsetsListener((view, insets) -> {
            @SuppressWarnings("deprecation") int bottom = insets.getSystemWindowInsetBottom();
            list.setPadding(0, dp(8), 0, dp(8) + bottom);
            return insets;
        });
        return screen;
    }

    private View heading(LiveWindowMenu.Row row) {
        TextView heading = text(row.label, 13, MUTED);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(dp(20), dp(14), dp(20), dp(6));
        return heading;
    }

    private View line(LiveWindowMenu.Row row) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(52));
        line.setPadding(dp(20), 0, dp(20), 0);
        line.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, new ColorDrawable(Color.WHITE)));
        line.addView(text(row.label, 16, row.current ? ACCENT : TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (row.detail != null) line.addView(text(row.detail, 14, MUTED));
        if (row.current) {
            TextView check = text(CHECK, 18, ACCENT);
            check.setPadding(dp(12), 0, 0, 0);
            line.addView(check);
        }
        line.setSelected(row.current);
        line.setEnabled(row.enabled);
        line.setAlpha(row.enabled ? 1f : 0.4f);
        line.setTag(row);
        line.setOnClickListener(tapped -> tap(row));
        return line;
    }

    /** A row was tapped: the menu closes and the row does its thing. */
    void tap(LiveWindowMenu.Row row) {
        if (!row.enabled) return;
        finish();
        LiveWindowMenu.act(getApplicationContext(), room, row);
    }

    private TextView text(String value, int sp, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(color);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        text.setPadding(0, dp(14), 0, dp(14));
        return text;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
