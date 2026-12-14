/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * The card follows HushGram's risk notice (SysAdminDoc/HushGram, SettingsDialog.riskNotice), the
 * shared settings look of the Hush packages.
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.preference.Preference;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.tiktok.settings.L10n;

/**
 * The card at the top of the main page that says plainly where your TikTok account stands: a red
 * "!", "About your TikTok account" and a short why. Show them lists the switches with the red "!"
 * and Turn them all off turns those off, with Undo (#622). Got it takes the card off for good. It
 * never shows on a category's page.
 */
@SuppressWarnings("deprecation")
public final class RiskNoticePreference extends Preference {
    public static final String KEY = "hushfeed_risk_notice";
    static final String TITLE = "About your TikTok account";
    // Only what reports show: no Hushfeed user has reported a ban, so it says that, not HushGram's
    // ban wording. The app and its company are named in words anyone can follow.
    static final String SUMMARY = "TikTok's terms don't allow changed versions of its app like this one, but so "
            + "far nobody has reported an account banned for using Hushfeed. Switches with a red ! change what "
            + "the app tells ByteDance, the company behind TikTok, so it can see when they're on. Leave those off "
            + "if you'd rather play it safe.";
    static final String GOT_IT = "Got it";
    /** Tags the Got it button, for a test to find. */
    static final String BUTTON_TAG = "hushfeed_risk_notice_got_it";
    /** The About row that shows the notice again. */
    static final String AGAIN_KEY = "hushfeed_risk_notice_again";
    static final String AGAIN_SUMMARY = "Read the warning from the top of these settings again";
    static final String SHOW_THEM = "Show them";
    static final String TURN_THEM_OFF = "Turn them all off";
    /** Tags the card's Show them and Turn them all off, for a test to find. */
    static final String SHOW_TAG = "hushfeed_risk_notice_show_them";
    static final String TURN_OFF_TAG = "hushfeed_risk_notice_turn_off";

    private final Runnable dismiss;
    private final Runnable show;
    private final Runnable turnOff;

    /**
     * The last row of About Hushfeed: the notice again, for whoever tapped Got it without reading
     * it, since Got it takes the card off the top for good. It changes no setting, so the card
     * stays off. The same row HushGram's About has (SysAdminDoc/HushGram, AboutCategory). Its
     * dialog carries the card's Show them and Turn them all off too, [show] and [turnOff] (#622).
     */
    static Preference againRow(Context context, Runnable show, Runnable turnOff) {
        Preference row = new Preference(context);
        row.setKey(AGAIN_KEY);
        row.setPersistent(false);
        row.setTitle(L10n.t(context, TITLE));
        row.setSummary(L10n.t(context, AGAIN_SUMMARY));
        row.setOnPreferenceClickListener(preference -> {
            showAgain(context, show, turnOff);
            return true;
        });
        return row;
    }

    /**
     * The card's words in a dialog, as HushGram's showRiskNotice puts them, with Show them and
     * Turn them all off beside OK, since the card itself is gone after Got it.
     */
    static void showAgain(Context context, Runnable show, Runnable turnOff) {
        if (SettingsUi.dialogOpen(AGAIN_KEY, context)) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(L10n.t(context, TITLE))
                .setMessage(L10n.t(context, SUMMARY))
                .setPositiveButton(L10n.t(context, "OK"), (target, which) -> target.dismiss());
        if (show != null) builder.setNeutralButton(L10n.t(context, SHOW_THEM), (target, which) -> show.run());
        if (turnOff != null) {
            builder.setNegativeButton(L10n.t(context, TURN_THEM_OFF), (target, which) -> turnOff.run());
        }
        AlertDialog dialog = builder.create();
        dialog.show();
        SettingsUi.dialogOpened(AGAIN_KEY, context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    /**
     * The card. Got it runs [dismiss]; under the words, Show them runs [show], the list of the
     * switches TikTok can see, and Turn them all off runs [turnOff] (#622). A null one has no button.
     */
    public RiskNoticePreference(Context context, Runnable dismiss, Runnable show, Runnable turnOff) {
        super(context);
        this.dismiss = dismiss;
        this.show = show;
        this.turnOff = turnOff;
        setKey(KEY);
        setPersistent(false);
        setSelectable(false);
        setTitle(L10n.t(context, TITLE));
        setSummary(L10n.t(context, SUMMARY));
        // Over the search (-900), under the header (-1000).
        setOrder(-950);
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        Context context = getContext();
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView bang = new ImageView(context);
        bang.setId(android.R.id.icon);
        bang.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = SettingsUi.dp(context, 24);
        LinearLayout.LayoutParams bangRoom = new LinearLayout.LayoutParams(size, size);
        bangRoom.setMarginEnd(SettingsUi.dp(context, 12));
        head.addView(bang, bangRoom);
        TextView title = new TextView(context);
        title.setId(android.R.id.title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(head);

        TextView summary = new TextView(context);
        summary.setId(android.R.id.summary);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        summary.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams summaryRoom = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryRoom.topMargin = SettingsUi.dp(context, 6);
        card.addView(summary, summaryRoom);

        // Show them and Turn them all off under the words (#622): the red ! switches sit on a
        // dozen pages, and the card that points at them is where a reader acts on them. The
        // first one's text starts where the words do. Got it doesn't fit beside them in most
        // languages, so it keeps its own line at the end.
        if (show != null || turnOff != null) {
            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            if (show != null) actions.addView(textButton(context, SHOW_TAG, show, true), wrap());
            if (turnOff != null) actions.addView(textButton(context, TURN_OFF_TAG, turnOff, show == null), wrap());
            LinearLayout.LayoutParams actionsRoom = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actionsRoom.topMargin = SettingsUi.dp(context, 4);
            card.addView(actions, actionsRoom);
        }

        Button gotIt = textButton(context, BUTTON_TAG, () -> {
            if (dismiss != null) dismiss.run();
        }, false);
        LinearLayout.LayoutParams buttonRoom = wrap();
        buttonRoom.gravity = Gravity.END;
        buttonRoom.topMargin = SettingsUi.dp(context, 2);
        card.addView(gotIt, buttonRoom);
        return card;
    }

    /**
     * A text button on the card, as tall as a touch target, read out as a button. One that leads
     * its line ([flush]) has no room before its text, so the text lines up with the words above.
     */
    private static Button textButton(Context context, String tag, Runnable action, boolean flush) {
        Button button = new Button(context);
        button.setTag(tag);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinHeight(SettingsUi.dp(context, 48));
        button.setMinimumHeight(SettingsUi.dp(context, 48));
        button.setMinWidth(SettingsUi.dp(context, 64));
        button.setMinimumWidth(SettingsUi.dp(context, 64));
        button.setPaddingRelative(flush ? 0 : SettingsUi.dp(context, 12), 0, SettingsUi.dp(context, 12), 0);
        if (flush) button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setStateListAnimator(null);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        Context context = getContext();
        ScreenColors colors = ScreenColors.current();
        int side = SettingsUi.dp(context, ScreenColors.CARD_SIDE_DP);
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(colors.card);
        surface.setStroke(SettingsUi.dp(context, 1), colors.outline);
        surface.setCornerRadius(SettingsUi.dp(context, ScreenColors.CARD_RADIUS_DP));
        view.setBackground(new InsetDrawable(surface, side, SettingsUi.dp(context, 4), side, SettingsUi.dp(context, 8)));
        int inside = SettingsUi.dp(context, SettingsHeader.SIDE_DP);
        view.setPaddingRelative(inside, SettingsUi.dp(context, 18), SettingsUi.dp(context, ScreenColors.CARD_SIDE_DP + 4),
                SettingsUi.dp(context, 10));
        int red = RowMarks.red(colors);
        ImageView bang = view.findViewById(android.R.id.icon);
        if (bang != null) {
            bang.setImageDrawable(new RowMarks.Bang(red, SettingsUi.dp(context, 24)));
            // Preference's own bind hides android.R.id.icon when the row has no icon of its own,
            // which left the card without its red ! on the S22.
            bang.setVisibility(View.VISIBLE);
        }
        TextView title = view.findViewById(android.R.id.title);
        if (title != null) {
            title.setText(getTitle());
            title.setTextColor(colors.title);
            if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        }
        TextView summary = view.findViewById(android.R.id.summary);
        if (summary != null) {
            summary.setText(redMarks(getSummary(), red));
            summary.setTextColor(colors.summary);
            summary.setVisibility(TextUtils.isEmpty(getSummary()) ? View.GONE : View.VISIBLE);
        }
        paint(view.findViewWithTag(SHOW_TAG), L10n.t(context, SHOW_THEM), colors);
        paint(view.findViewWithTag(TURN_OFF_TAG), L10n.t(context, TURN_THEM_OFF), colors);
        paint(view.findViewWithTag(BUTTON_TAG), L10n.t(context, GOT_IT), colors);
    }

    /** A card button's words in the accent, pressed in a rounded ripple. */
    private static void paint(View found, String text, ScreenColors colors) {
        if (!(found instanceof Button)) return;
        Button button = (Button) found;
        button.setText(text);
        button.setTextColor(colors.accent);
        GradientDrawable press = new GradientDrawable();
        press.setColor(0xFFFFFFFF);
        press.setCornerRadius(SettingsUi.dp(button.getContext(), 12));
        button.setBackground(new RippleDrawable(ScreenColors.interactionRipple(colors.accent), null, press));
    }

    /**
     * [text] with each "!" in it red and bold, the way the switches show it, so "Switches with a
     * red !" points at a mark the reader can see. Every translation keeps the "!" as the mark.
     */
    static CharSequence redMarks(CharSequence text, int red) {
        if (text == null) return null;
        android.text.SpannableString marked = new android.text.SpannableString(text);
        for (int at = 0; at < text.length(); at++) {
            if (text.charAt(at) != '!') continue;
            marked.setSpan(new android.text.style.ForegroundColorSpan(red), at, at + 1,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            marked.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), at, at + 1,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return marked;
    }
}
