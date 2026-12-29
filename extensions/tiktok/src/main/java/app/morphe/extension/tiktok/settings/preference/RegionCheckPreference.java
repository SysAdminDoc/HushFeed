/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.preference.Preference;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.feedfilter.RegionFilter;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.spoof.region.RegionSpoof;
import app.morphe.extension.tiktok.spoof.sim.RegionSignals;

/**
 * The card at the top of the Region page (#688): what each region signal says while the SIM or
 * region spoof is on, and the store region TikTok's servers gave, with one button that turns the
 * spoofs off. It states, it doesn't alarm: with TikTok's servers told the real SIM, their store
 * region following the real country is how it's meant to work, so only Hushfeed's own signals
 * naming different countries read as a mismatch. A second button, Force this country (#807),
 * sets every region switch to the SIM's country in one tap.
 *
 * <p>Its words are read each time it's drawn, so a switch or field changed on the page shows on
 * the card at once, and the page hides it while both spoofs are off ({@link #shows()}). Nothing
 * here asks a server anything.
 */
@SuppressWarnings("deprecation")
public final class RegionCheckPreference extends Preference {
    public static final String KEY = "hushfeed_region_check";
    /** Tags the button, for a test to find. */
    static final String BUTTON_TAG = "hushfeed_region_check_off";
    /** Tags the Force this country button (#807). */
    static final String FORCE_TAG = "hushfeed_region_check_force";

    public RegionCheckPreference(Context context) {
        super(context);
        setKey(KEY);
        setPersistent(false);
        // The button is what's pressed. A selectable card would also be a search result.
        setSelectable(false);
        setTitle(L10n.t(context, "Region check"));
    }

    /** Whether the page shows the card: only while the SIM or region spoof is on. */
    public static boolean shows() {
        return RegionSignals.anySpoofOn();
    }

    /** The card's words as they stand now, so a search or a screen reader never gets stale ones. */
    @Override
    public CharSequence getSummary() {
        Context context = getContext();
        return text(context, RegionSignals.read(context));
    }

    /** Each signal on a line of its own, then one sentence on how they read together. */
    static String text(Context context, RegionSignals signals) {
        Locale shown = L10n.shownLocale(context);
        StringBuilder lines = new StringBuilder();
        if (!signals.simCountry.isEmpty()) {
            line(lines, L10n.f(context, "SIM country: %1$s", country(signals.simCountry, shown)));
        }
        if (!signals.operatorCountry.isEmpty()) {
            line(lines, L10n.f(context, "Operator code %1$s: %2$s", signals.operatorCode,
                    country(signals.operatorCountry, shown)));
        }
        if (!signals.regionCountry.isEmpty()) {
            line(lines, L10n.f(context, "Locale and time zone: %1$s", country(signals.regionCountry, shown)));
        }
        if (!signals.timeZoneCountry.isEmpty()) {
            line(lines, L10n.f(context, "Time zone %1$s: %2$s", signals.timeZone,
                    country(signals.timeZoneCountry, shown)));
        }
        line(lines, storeLine(context, signals, shown));
        lines.append("\n\n").append(verdictText(context, signals.verdict));
        return lines.toString();
    }

    private static void line(StringBuilder lines, String line) {
        if (lines.length() > 0) lines.append('\n');
        lines.append(line);
    }

    private static String storeLine(Context context, RegionSignals signals, Locale shown) {
        if (signals.storeRegion.isEmpty()) return L10n.t(context, "TikTok hasn't saved a store region yet");
        String region = country(signals.storeRegion, shown);
        switch (signals.storeSource.toLowerCase(Locale.ROOT)) {
            case "uid": return L10n.f(context, "TikTok's store region: %1$s, from the account", region);
            case "did": return L10n.f(context, "TikTok's store region: %1$s, from the device", region);
            case "local": return L10n.f(context, "TikTok's store region: %1$s, worked out on the phone", region);
            default: return L10n.f(context, "TikTok's store region: %1$s", region);
        }
    }

    static String verdictText(Context context, RegionSignals.Verdict verdict) {
        switch (verdict) {
            case LOCAL_MISMATCH:
                return L10n.t(context, "Your own settings point to more than one country. Set them "
                        + "all to the same country, or turn the overrides off.");
            case NORMAL_DIFFERENCE:
                return L10n.t(context, "TikTok's servers are told your phone's real SIM, so the store "
                        + "region follows the country you're in. That difference is normal with "
                        + "these settings.");
            case SERVERS_KEPT:
                return L10n.t(context, "TikTok's servers are told the SIM above and still kept their "
                        + "own answer. Your IP address or account history can keep a region in place.");
            case MATCH:
            default:
                return L10n.t(context, "These all point to the same country.");
        }
    }

    /** A country by its name in the settings' language with its code: "Japan (JP)". */
    static String country(String code, Locale shown) {
        String name = new Locale("", code).getDisplayCountry(shown);
        return name.isEmpty() || name.equalsIgnoreCase(code) ? code : name + " (" + code + ")";
    }

    /**
     * Turns the spoofs off in one tap, with Undo. Override SIM details is the switch both spoofs
     * hang on (the region rows follow its availability), so it's the only value changed. The
     * page's switches and its restart button catch up first, the way a preset's apply does.
     */
    void turnOff() {
        Context context = getContext();
        if (!Settings.SIM_SPOOF.savedValue()) return;
        Map<Setting<?>, Object> before = new LinkedHashMap<>();
        Map<Setting<?>, Object> after = new LinkedHashMap<>();
        after.put(Settings.SIM_SPOOF, Boolean.FALSE);
        // The country Force this country added to Only from these countries goes too, or the
        // feed would stay on that country's videos with every override off (#807).
        String forced = Settings.REGION_FORCED_COUNTRY.savedValue();
        if (!forced.isEmpty()) {
            Set<String> only = RegionFilter.countries(Settings.REGION_ONLY_FROM.savedValue());
            if (only.remove(forced)) after.put(Settings.REGION_ONLY_FROM, String.join(", ", only));
            after.put(Settings.REGION_FORCED_COUNTRY, "");
        }
        saveAll(after, before);
        TikTokPreferenceFragment.onSettingsBatchChanged(before);
        notifyChanged();
        SettingsActionBanner.showUndo(context, L10n.t(context, "Overrides turned off"), () -> {
            // Turned back on by hand since, so there's nothing left to undo.
            if (Settings.SIM_SPOOF.savedValue()) return;
            putBack(context, before, after);
        });
    }

    /**
     * Force this country (#807): every region switch on the page set to show only the SIM's
     * country, in one tap with Undo. Match locale and timezone, Override store region, Match
     * region fields in requests and Use the preset for TikTok's servers go on, Keep the For You
     * feed on your real SIM goes off, and the country joins Only from these countries, so videos
     * from anywhere else are hidden. Only the rows this build has are touched. Turn overrides off
     * takes the country out of that list again.
     */
    void force() {
        Context context = getContext();
        if (!Settings.SIM_SPOOF.savedValue()) return;
        String iso = Settings.SIM_SPOOF_ISO.savedValue();
        if (!RegionSpoof.validCountry(iso)) return;
        String country = iso.trim().toUpperCase(Locale.ROOT);
        String name = country(country, L10n.shownLocale(context));
        Map<Setting<?>, Object> after = new LinkedHashMap<>();
        if (SettingsStatus.regionSpoofEnabled) {
            after.put(Settings.REGION_SPOOF, Boolean.TRUE);
            after.put(Settings.REGION_STORE_SPOOF, Boolean.TRUE);
            after.put(Settings.REGION_REQUEST_SPOOF, Boolean.TRUE);
        }
        if (SettingsStatus.simSpoofEnabled) {
            after.put(Settings.SIM_SPOOF_KEEP_NETWORK, Boolean.TRUE);
            after.put(Settings.SIM_SPOOF_FEED_REAL, Boolean.FALSE);
        }
        if (SettingsStatus.feedFilterEnabled) {
            Set<String> only = RegionFilter.countries(Settings.REGION_ONLY_FROM.savedValue());
            if (only.add(country)) {
                after.put(Settings.REGION_ONLY_FROM, String.join(", ", only));
                after.put(Settings.REGION_FORCED_COUNTRY, country);
            }
        }
        Map<Setting<?>, Object> before = new LinkedHashMap<>();
        saveAll(after, before);
        if (before.isEmpty()) {
            SettingsActionBanner.showNotice(context, L10n.f(context, "Already forced to %1$s", name));
            return;
        }
        TikTokPreferenceFragment.onSettingsBatchChanged(before);
        notifyChanged();
        SettingsActionBanner.showUndo(context, L10n.f(context, "Region forced to %1$s", name),
                () -> putBack(context, before, after));
    }

    /**
     * Saves each value that differs from what's saved, and puts the value it replaced in
     * {@code before}, the way a batch does: the page's own listener leaves the restart notice to
     * {@link TikTokPreferenceFragment#onSettingsBatchChanged}, which records the debt once.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void saveAll(Map<Setting<?>, Object> values, Map<Setting<?>, Object> before) {
        AbstractPreferenceFragment.settingImportInProgress = true;
        try {
            for (Map.Entry<Setting<?>, Object> entry : values.entrySet()) {
                Setting setting = entry.getKey();
                Object was = setting.savedValue();
                if (Objects.equals(was, entry.getValue())) continue;
                before.put(setting, was);
                setting.save(entry.getValue());
            }
        } finally {
            AbstractPreferenceFragment.settingImportInProgress = false;
        }
    }

    /** Undo: each setting still holding what the tap saved gets its old value back. */
    private void putBack(Context context, Map<Setting<?>, Object> before, Map<Setting<?>, Object> after) {
        Map<Setting<?>, Object> back = new LinkedHashMap<>();
        for (Map.Entry<Setting<?>, Object> entry : before.entrySet()) {
            // One changed by hand since keeps what it was changed to.
            if (Objects.equals(entry.getKey().savedValue(), after.get(entry.getKey()))) {
                back.put(entry.getKey(), entry.getValue());
            }
        }
        Map<Setting<?>, Object> undone = new LinkedHashMap<>();
        saveAll(back, undone);
        TikTokPreferenceFragment.onSettingsBatchChanged(undone);
        notifyChanged();
        SettingsActionBanner.showNotice(context, L10n.t(context, "Settings put back"));
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        Context context = getContext();
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(context);
        title.setId(android.R.id.title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView summary = new TextView(context);
        summary.setId(android.R.id.summary);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        summary.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams summaryRoom = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryRoom.topMargin = SettingsUi.dp(context, 6);
        card.addView(summary, summaryRoom);

        // Text buttons at the card's end, as tall as a touch target, read out as buttons.
        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.addView(textButton(context, FORCE_TAG, view -> force()), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        buttons.addView(textButton(context, BUTTON_TAG, view -> turnOff()), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams buttonRoom = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonRoom.topMargin = SettingsUi.dp(context, 2);
        card.addView(buttons, buttonRoom);
        return card;
    }

    private static Button textButton(Context context, String tag, View.OnClickListener tap) {
        Button button = new Button(context);
        button.setTag(tag);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinHeight(SettingsUi.dp(context, 48));
        button.setMinimumHeight(SettingsUi.dp(context, 48));
        button.setMinWidth(SettingsUi.dp(context, 64));
        button.setMinimumWidth(SettingsUi.dp(context, 64));
        button.setPadding(SettingsUi.dp(context, 12), 0, SettingsUi.dp(context, 12), 0);
        button.setStateListAnimator(null);
        button.setOnClickListener(tap);
        return button;
    }

    private static void styleButton(Context context, ScreenColors colors, Button button, String text) {
        button.setText(text);
        button.setTextColor(colors.accent);
        GradientDrawable press = new GradientDrawable();
        press.setColor(0xFFFFFFFF);
        press.setCornerRadius(SettingsUi.dp(context, 12));
        button.setBackground(new RippleDrawable(ScreenColors.interactionRipple(colors.accent), null, press));
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        Context context = getContext();
        ScreenColors colors = ScreenColors.current();
        int side = SettingsUi.dp(context, ScreenColors.CARD_SIDE_DP);
        // A card like the groups under it: the raised grey, no outline of its own.
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(colors.card);
        surface.setCornerRadius(SettingsUi.dp(context, ScreenColors.CARD_RADIUS_DP));
        view.setBackground(new InsetDrawable(surface, side, SettingsUi.dp(context, 4), side, SettingsUi.dp(context, 8)));
        int inside = SettingsUi.dp(context, SettingsHeader.SIDE_DP);
        view.setPaddingRelative(inside, SettingsUi.dp(context, 18), SettingsUi.dp(context, ScreenColors.CARD_SIDE_DP + 4),
                SettingsUi.dp(context, 10));

        RegionSignals signals = RegionSignals.read(context);
        TextView title = view.findViewById(android.R.id.title);
        if (title != null) {
            title.setText(getTitle());
            title.setTextColor(colors.title);
            if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        }
        TextView summary = view.findViewById(android.R.id.summary);
        if (summary != null) {
            String text = text(context, signals);
            summary.setTextColor(colors.summary);
            summary.setVisibility(View.VISIBLE);
            if (signals.verdict == RegionSignals.Verdict.LOCAL_MISMATCH) {
                // The sentence that says the reader's own settings disagree is the one in red.
                SpannableString marked = new SpannableString(text);
                int start = text.lastIndexOf("\n\n") + 2;
                marked.setSpan(new ForegroundColorSpan(RowMarks.red(colors)), start, text.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                summary.setText(marked);
            } else {
                summary.setText(text);
            }
        }
        Button force = view.findViewWithTag(FORCE_TAG);
        if (force != null) styleButton(context, colors, force, L10n.t(context, "Force this country"));
        Button off = view.findViewWithTag(BUTTON_TAG);
        if (off != null) styleButton(context, colors, off, L10n.t(context, "Turn overrides off"));
    }
}
