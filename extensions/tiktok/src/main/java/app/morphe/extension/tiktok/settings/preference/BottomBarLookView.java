/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.StringSetting;
import app.morphe.extension.tiktok.feed.BottomBarPicture;
import app.morphe.extension.tiktok.feed.SeeThroughBottomBar;
import app.morphe.extension.tiktok.navigation.BottomBarHeight;
import app.morphe.extension.tiktok.navigation.BottomBarTabs;
import app.morphe.extension.tiktok.navigation.BottomTabIcons;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/**
 * How the bottom bar looks: the bar itself on top, and under it only the choices that change
 * something in the style picked. Nothing here saves.
 */
final class BottomBarLookView extends LinearLayout {
    /** Whether something holds right now; java.util.function needs API 24. */
    interface Check {
        boolean now();
    }

    /** The step a slider or a row of tiles is on. */
    interface Step {
        int now();
    }

    interface Pick {
        void at(int step);
    }

    interface Name {
        String at(int step);
    }

    /** The video over the bar: enough for a pill and for its lens to swell when held. */
    private static final int VIDEO_DP = 16;

    static final int TIKTOK = 0, SEE_THROUGH = 1, FLOATING = 2, GLASS = 3;
    private static final String[] BAR_STYLES = {"TikTok default", "See-through", "Floating", "Glass"};
    private static final String[] ICONS = {BottomTabIcons.TIKTOK, BottomTabIcons.ORIGINAL,
            BottomTabIcons.NEW_STYLE_1, BottomTabIcons.NEW_STYLE_2};
    private static final String[] ICON_NAMES = {"TikTok default", "Original", "New style 1", "New style 2"};
    private static final String[] HEIGHTS = {BottomBarHeight.SHORTER, BottomBarHeight.SHORT, BottomBarHeight.TIKTOK,
            BottomBarHeight.TALL, BottomBarHeight.TALLER};
    private static final String[] HEIGHT_NAMES = {"Shorter", "Short", "TikTok default", "Tall", "Taller"};
    private static final String[] BLURS = {"light", "standard", "strong"};

    /** A choice on the screen, and when it's there. */
    private static final class Row {
        final View view;
        final Check shown;
        final Runnable refresh;

        Row(View view, Check shown, Runnable refresh) {
            this.view = view;
            this.shown = shown;
            this.refresh = refresh;
        }
    }

    private final Map<Setting<?>, Object> values = new LinkedHashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    /** Each row's setting key and its title, in page order, for settings search. */
    private final Map<String, BottomBarEditorPreference.Place> places = new LinkedHashMap<>();
    private final LinearLayout choices;
    private final BottomBarPreview preview;
    private boolean refreshing;

    BottomBarLookView(Context context) {
        super(context);
        for (Setting<?> setting : settings()) values.put(setting, setting.savedValue());
        setOrientation(VERTICAL);
        preview = new BottomBarPreview(context, VIDEO_DP);
        roundOff(preview);
        addView(preview, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        choices = new LinearLayout(context);
        choices.setOrientation(VERTICAL);
        // Room for the scrollbar beside the switches.
        choices.setPaddingRelative(0, SettingsUi.dp(context, 4), SettingsUi.dp(context, 10), 0);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(choices, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        scroll.setScrollbarFadingEnabled(false);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        fill();
        refresh();
    }

    /** Cuts {@code view}'s corners to a card's. */
    static void roundOff(View view) {
        GradientDrawable round = new GradientDrawable();
        round.setCornerRadius(SettingsUi.dp(view.getContext(), SettingsUi.RADIUS_SETTINGS_CARD));
        view.setBackground(round);
        view.setClipToOutline(true);
    }

    /** What this build and this Android can change. */
    static Collection<Setting<?>> settings() {
        List<Setting<?>> settings = new ArrayList<>();
        // Each is left out on a build where its hook wasn't found.
        if (SettingsStatus.bottomTabIconsEnabled) settings.add(Settings.BOTTOM_TAB_ICON_STYLE);
        if (SettingsStatus.bottomBarHeightEnabled) settings.add(Settings.BOTTOM_BAR_HEIGHT);
        if (SettingsStatus.bottomTabLabelsEnabled) settings.add(Settings.HIDE_BOTTOM_TAB_LABELS);
        if (SettingsStatus.feedNavigationEnabled) settings.add(Settings.HIDE_TAB_BADGES);
        if (SettingsStatus.videoOverlaysEnabled) {
            settings.addAll(Arrays.asList(Settings.SEE_THROUGH_BOTTOM_BAR, Settings.FLOATING_BOTTOM_BAR,
                    Settings.LIQUID_GLASS_BOTTOM_BAR, Settings.GLASS_BAR_HEIGHT, Settings.GLASS_BAR_WIDTH, Settings.GLASS_CORNERS,
                    Settings.GLASS_OPACITY, Settings.GLASS_VIDEO_BLUR, Settings.GLASS_BLUR_STRENGTH,
                    Settings.GLASS_REFRACTION, Settings.GLASS_EDGE_LIGHT, Settings.GLASS_BAR_MOTION, Settings.GLASS_BAR_SHRINK,
                    Settings.HIDE_BOTTOM_BAR_LINE, Settings.COLLAPSE_BOTTOM_BAR, Settings.GLASS_TAB_LENS,
                    Settings.GLASS_TAB_SLIDE, Settings.GLASS_LIQUID_HOLD, Settings.GLASS_HAPTICS,
                    Settings.GLASS_HAPTIC_STYLE, Settings.FEED_VIDEOS_UNDER_BAR, Settings.PAGES_UNDER_BOTTOM_BAR,
                    Settings.SEE_THROUGH_VIDEO_IN_WINDOW));
        }
        return settings;
    }

    private void fill() {
        Context context = getContext();
        if (has(Settings.SEE_THROUGH_BOTTOM_BAR)) {
            TextView style = heading(L10n.t(context, "Bar style"), () -> true);
            explain(style, L10n.t(context, "TikTok default is TikTok's own solid bar. See-through lets the video run on under the tabs. Floating puts them on a dark pill over the video, and Glass turns that pill into frosted glass."),
                    Settings.SEE_THROUGH_BOTTOM_BAR.key);
            List<View> tiles = new ArrayList<>();
            for (int i = 0; i < BAR_STYLES.length; i++) {
                int at = i;
                tiles.add(new Tile(context, L10n.t(context, BAR_STYLES[i]), new StylePicture(context, at), 44,
                        () -> style() == at, () -> setStyle(at)));
            }
            tiles(tiles);
            slider(L10n.t(context, "Pill height"),
                    L10n.t(context, "How tall the main feed's floating pill is inside the bar. Compact leaves more of the video showing around it. The tabs keep their size and their taps."),
                    Settings.GLASS_BAR_HEIGHT, new String[]{"shorter", "short", "compact", "standard"},
                    new String[]{"Shorter", "Short", "Compact", "Standard"}, () -> style() >= FLOATING);
            int least = SeeThroughBottomBar.MIN_WIDTH_PERCENT, standard = SeeThroughBottomBar.standardWidthPercent(
                    getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().density);
            slider(L10n.t(context, "Pill width"),
                    L10n.t(context, "How much of the main feed's width the floating pill takes, folded or unfolded. The tabs move closer together on a narrower pill."),
                    Settings.GLASS_BAR_WIDTH.key, 101 - least,
                    step -> SeeThroughBottomBar.widthPercent(word(Settings.GLASS_BAR_WIDTH)) == 0
                            ? L10n.t(context, "Standard") : percentName(least + step),
                    () -> style() >= FLOATING,
                    () -> {
                        int percent = SeeThroughBottomBar.widthPercent(word(Settings.GLASS_BAR_WIDTH));
                        return (percent == 0 ? standard : percent) - least;
                    },
                    step -> values.put(Settings.GLASS_BAR_WIDTH,
                            least + step == standard ? "standard" : Integer.toString(least + step)));
            slider(L10n.t(context, "Pill corners"),
                    L10n.t(context, "Round the corners of glass sheets, the floating bar and its lens. LIVE panels stay as they are."),
                    Settings.GLASS_CORNERS.key, 101, percent -> cornersName(context, percent),
                    () -> style() >= FLOATING || highlights(),
                    () -> SeeThroughBottomBar.cornerPercent(word(Settings.GLASS_CORNERS)),
                    percent -> values.put(Settings.GLASS_CORNERS, SeeThroughBottomBar.cornersAt(percent)));
            slider(L10n.t(context, "Glass opacity"),
                    L10n.t(context, "Choose how much shows through glass sheets and the bottom bar. LIVE panels stay as they are."),
                    Settings.GLASS_OPACITY,
                    new String[]{"clear", "light", "standard", "frosted"},
                    new String[]{"Most see-through", "More see-through", "Standard", "Frosted"}, () -> style() == GLASS);
            if (BottomBarPicture.canBlur()) {
                slider(L10n.t(context, "Blur the video behind the bar"),
                        L10n.t(context, "Blur the part of the video that sits behind the glass pill on the main feed, so it looks like frosted glass."),
                        Settings.GLASS_VIDEO_BLUR.key,
                        new String[]{"Off", "Soft blur", "Standard", "Strong blur"}, () -> style() == GLASS,
                        () -> on(Settings.GLASS_VIDEO_BLUR)
                                ? 1 + Math.max(0, Arrays.asList(BLURS).indexOf(word(Settings.GLASS_BLUR_STRENGTH))) : 0,
                        picked -> {
                            values.put(Settings.GLASS_VIDEO_BLUR, picked > 0);
                            if (picked > 0) values.put(Settings.GLASS_BLUR_STRENGTH, BLURS[picked - 1]);
                        });
            }
            if (BottomBarPicture.canBend()) {
                toggle(Settings.GLASS_REFRACTION, L10n.t(context, "Bend the video at the edges"),
                        L10n.t(context, "The glass pill's edges bend the blurred feed video behind them, like the rim of real glass, and its colors come through a little richer."),
                        () -> style() == GLASS && on(Settings.GLASS_VIDEO_BLUR));
                toggle(Settings.GLASS_EDGE_LIGHT, L10n.t(context, "Light the glass rim"),
                        L10n.t(context, "Light the main feed's glass pill from the top left, so its rim shines on the curve facing the light and stays faint where it turns away, in place of the plain bright line along the top."),
                        () -> style() == GLASS);
                toggle(Settings.GLASS_BAR_MOTION, L10n.t(context, "Glass bar motion"),
                        L10n.t(context, "The main feed's glass pill swells a little when you press and hold anywhere on it, lighting up under your finger, and squishes while the feed scrolls, then springs back."),
                        () -> style() == GLASS);
                toggle(Settings.GLASS_BAR_SHRINK, L10n.t(context, "Smaller bar while you scroll"),
                        L10n.t(context, "The whole bar gets smaller while you swipe through videos or scroll a page, then springs back to full size when it stops."),
                        () -> style() == GLASS && on(Settings.GLASS_BAR_MOTION));
            }
            toggle(Settings.HIDE_BOTTOM_BAR_LINE, L10n.t(context, "Hide the line above the bottom bar"),
                    L10n.t(context, "Hide the thin light line along the top edge of the bottom bar, on the feed and on every other tab."),
                    () -> style() == TIKTOK);
        }
        if (has(Settings.BOTTOM_TAB_ICON_STYLE)) {
            TextView icons = heading(L10n.t(context, "Bottom bar icons"), () -> true);
            icons.setTag(Settings.BOTTOM_TAB_ICON_STYLE.key);
            StringBuilder sets = new StringBuilder();
            for (String set : ICON_NAMES) sets.append(L10n.t(context, set)).append(' ');
            places.put(Settings.BOTTOM_TAB_ICON_STYLE.key,
                    new BottomBarEditorPreference.Place(icons.getText().toString(), sets.toString().trim()));
            List<View> tiles = new ArrayList<>();
            for (int i = 0; i < ICONS.length; i++) {
                String set = ICONS[i];
                ImageView icon = new ImageView(context);
                icon.setImageDrawable(BottomBarTabs.homeIcon(context, set, SettingsUi.isDarkMode(), SettingsUi.textPrimary()));
                tiles.add(new Tile(context, L10n.t(context, ICON_NAMES[i]), icon, 22,
                        () -> set.equals(word(Settings.BOTTOM_TAB_ICON_STYLE)),
                        () -> pick(Settings.BOTTOM_TAB_ICON_STYLE, set)));
            }
            tiles(tiles);
        }
        if (has(Settings.BOTTOM_BAR_HEIGHT) || has(Settings.HIDE_BOTTOM_TAB_LABELS) || has(Settings.HIDE_TAB_BADGES)) {
            heading(L10n.t(context, "Size and names"), () -> true);
        }
        if (has(Settings.BOTTOM_BAR_HEIGHT)) {
            slider(L10n.t(context, "Bottom bar height"),
                    L10n.t(context, "Videos and the other tabs make room for the bar at its new height. With the tab names hidden, the icons fit the shorter bars best."),
                    Settings.BOTTOM_BAR_HEIGHT, HEIGHTS, HEIGHT_NAMES, () -> true);
        }
        if (has(Settings.HIDE_BOTTOM_TAB_LABELS)) {
            toggle(Settings.HIDE_BOTTOM_TAB_LABELS, L10n.t(context, "Hide the bottom tab names"),
                    L10n.t(context, "The words under the bottom tab icons go away. The icons stay, and each tab "
                            + "opens what it always did."), () -> true);
        }
        if (has(Settings.HIDE_TAB_BADGES)) {
            toggle(Settings.HIDE_TAB_BADGES, L10n.t(context, "Hide the unread badges on the bottom tabs"),
                    L10n.t(context, "Hide the red counts and dots on every bottom tab, Inbox and Profile included, and the "
                            + "bubble over Inbox that counts new likes, followers, comments and who's LIVE. "
                            + "The inbox itself still shows what came in."), () -> true);
        }
        if (!has(Settings.SEE_THROUGH_BOTTOM_BAR)) return;
        toggle(Settings.COLLAPSE_BOTTOM_BAR, L10n.t(context, "Collapse the bottom bar"),
                L10n.t(context, "Tap a small arrow beside Profile to slide the bottom bar away, on the feed and on every other tab. What's on the page moves down into the bar's place. The arrow brings the bar back."),
                () -> true);

        heading(L10n.t(context, "Highlight"), () -> true);
        toggle(Settings.GLASS_TAB_LENS, L10n.t(context, "Glass lens on the current tab"),
                L10n.t(context, "On the main feed, a raised bubble of glass sits behind the tab you're on and slides to the next tab you pick."),
                () -> true);
        toggle(Settings.GLASS_TAB_SLIDE, L10n.t(context, "Slide across the tabs"),
                L10n.t(context, "On the main feed, slide a finger along the tabs and the lens follows it. Let go and that tab opens. Taps and long presses work as before."),
                this::highlights);
        toggle(Settings.GLASS_LIQUID_HOLD, L10n.t(context, "Liquid glass when held"),
                L10n.t(context, "On the main feed, hold a finger on the tabs and the glass lens slides under it and swells, the tab beneath it grows, and they wobble back when you let go. On Android 13 and up the tabs bend at the lens's edge and split into color, and with Blur the video behind the bar so does the video."),
                this::highlights);
        toggle(Settings.GLASS_HAPTICS, L10n.t(context, "Haptics on the tabs"),
                L10n.t(context, "On the main feed, a light tick each time the glass lens passes a tab, as it slides after a tap or under your finger."),
                this::highlights);
        choiceRow(L10n.t(context, "Haptic style"),
                L10n.t(context, "The tick on the main feed's tabs. Short pulse is one quick tap of the motor. Phone's click is the click your phone makes elsewhere. Soft tick rings a little longer. Full tick is the phone's strongest tick."),
                Settings.GLASS_HAPTIC_STYLE, new String[]{"short", "system", "soft", "full"},
                new String[]{"Short pulse", "Phone's click", "Soft tick", "Full tick"},
                () -> highlights() && on(Settings.GLASS_HAPTICS));

        Check seeThrough = () -> style() >= SEE_THROUGH;
        heading(L10n.t(context, "Behind the bar"), seeThrough);
        choiceRow(L10n.t(context, "Videos under the bar"),
                L10n.t(context, "Which videos run on under the see-through bar on the main feed. Only ones that fill the screen keeps a shorter video between the status bar and the tabs, the way TikTok shows it on an iPhone. None go under leaves every video where a solid bar has it, and only the bar turns see-through."),
                Settings.FEED_VIDEOS_UNDER_BAR, new String[]{"all", "shorter_stay", "none"},
                new String[]{"All go under", "Only ones that fill the screen", "None go under"}, seeThrough);
        toggle(Settings.PAGES_UNDER_BOTTOM_BAR, L10n.t(context, "Pages under the bar"),
                L10n.t(context, "Lets Profile, Inbox, Home's Community grid and other pages that stop above the tabs run on under the see-through bar, so they show through it in place of the black or white band. Their last row still scrolls up clear of the tabs."),
                seeThrough);
        toggle(Settings.SEE_THROUGH_VIDEO_IN_WINDOW, L10n.t(context, "Stop the blink under the bar"),
                L10n.t(context, "If the feed's video blinks as you swipe, this draws it inside TikTok instead of on a layer of its own. It can use a little more battery."),
                seeThrough);
    }

    private boolean has(Setting<?> setting) {
        return values.containsKey(setting);
    }

    private boolean on(BooleanSetting setting) {
        return BottomBarPreview.on(values, setting);
    }

    private String word(StringSetting setting) {
        return BottomBarPreview.word(values, setting);
    }

    private boolean highlights() {
        return on(Settings.GLASS_TAB_LENS);
    }

    int style() {
        BottomBarPicture.Look look = BottomBarPreview.look(values);
        return look.glass ? GLASS : look.floating ? FLOATING : look.seeThrough ? SEE_THROUGH : TIKTOK;
    }

    /** Each style is one of the switches on top of the one before it. */
    void setStyle(int style) {
        values.put(Settings.SEE_THROUGH_BOTTOM_BAR, style >= SEE_THROUGH);
        values.put(Settings.FLOATING_BOTTOM_BAR, style >= FLOATING);
        values.put(Settings.LIQUID_GLASS_BOTTOM_BAR, style == GLASS);
        refresh();
    }

    void pick(Setting<?> setting, Object value) {
        if (!has(setting)) return;
        values.put(setting, value);
        refresh();
    }

    Map<Setting<?>, Object> values() {
        return new LinkedHashMap<>(values);
    }

    Map<Setting<?>, Object> changes() {
        Map<Setting<?>, Object> changes = values();
        // Collection.removeIf and Map.replaceAll are API 24; the floor is 23.
        for (Iterator<Map.Entry<Setting<?>, Object>> it = changes.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Setting<?>, Object> entry = it.next();
            if (entry.getValue().equals(entry.getKey().savedValue())) it.remove();
        }
        return changes;
    }

    void reset() {
        for (Map.Entry<Setting<?>, Object> entry : values.entrySet()) entry.setValue(entry.getKey().defaultValue);
        refresh();
    }

    List<String> labels() {
        return labels;
    }

    /** Each row's setting key and title in page order, for settings search to open the editor at. */
    Map<String, BottomBarEditorPreference.Place> places() {
        return new LinkedHashMap<>(places);
    }

    /** Puts the buttons {@code keys} names on the bar at the top, under the reader's {@code names}. */
    void showBar(List<String> keys, Map<String, String> names) {
        preview.setTabs(BottomBarTabs.of(getContext(), keys, names));
    }

    BottomBarPreview preview() {
        return preview;
    }

    private void refresh() {
        if (refreshing) return;
        refreshing = true;
        for (Row row : rows) {
            row.view.setVisibility(row.shown.now() ? VISIBLE : GONE);
            row.refresh.run();
        }
        refreshing = false;
        preview.show(values);
    }

    private TextView heading(String words, Check shown) {
        Context context = getContext();
        TextView heading = SettingsUi.text(context, words, SettingsUi.TEXT_LABEL, SettingsUi.heading(), Typeface.BOLD);
        SettingsUi.markHeading(heading);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.setMargins(0, SettingsUi.dp(context, 18), 0, SettingsUi.dp(context, 6));
        choices.addView(heading, params);
        labels.add(words);
        rows.add(new Row(heading, shown, () -> { }));
        return heading;
    }

    /** Gives a heading over tiles its help and sketches after a "?", or the words under it. */
    private void explain(TextView heading, String says, String key) {
        heading.setTag(key);
        places.put(key, new BottomBarEditorPreference.Place(heading.getText().toString(), says));
        if (RowMarks.wanted(getContext())) {
            // As wide as its words, so the "?" sits right after them as it does on the other rows.
            heading.getLayoutParams().width = LayoutParams.WRAP_CONTENT;
            heading.setMinHeight(SettingsUi.dp(getContext(), 48));
            heading.setGravity(Gravity.CENTER_VERTICAL);
            RowMarks.help(null, heading, says, key);
            return;
        }
        TextView words = SettingsUi.text(getContext(), says, SettingsUi.TEXT_CAPTION, SettingsUi.textSecondary(), Typeface.NORMAL);
        choices.addView(words, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        rows.add(new Row(words, () -> true, () -> { }));
    }

    private void tiles(List<View> tiles) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        for (int i = 0; i < tiles.size(); i++) {
            Tile tile = (Tile) tiles.get(i);
            LayoutParams params = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) params.setMarginStart(SettingsUi.dp(context, 6));
            row.addView(tile, params);
            labels.add(tile.getContentDescription().toString());
            rows.add(new Row(tile, () -> true, tile::showPicked));
        }
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.bottomMargin = SettingsUi.dp(context, 8);
        choices.addView(row, params);
    }

    private void toggle(BooleanSetting setting, String title, String says, Check shown) {
        Context context = getContext();
        LinearLayout row = helpRow(choices, title, says, setting.key);
        Switch control = new Switch(context);
        control.setTag(setting.key);
        control.setContentDescription(RowMarks.wanted(context) ? title : L10n.f(context, "%1$s, %2$s", title, says));
        SettingsUi.styleSwitch(control);
        LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        params.setMarginStart(SettingsUi.dp(context, 12));
        row.addView(control, params);
        row.setOnClickListener(view -> control.toggle());
        row.setFocusable(false);
        control.setOnCheckedChangeListener((view, checked) -> {
            if (!refreshing) pick(setting, checked);
        });
        labels.add(title);
        places.put(setting.key, new BottomBarEditorPreference.Place(title, says));
        rows.add(new Row(row, shown, () -> control.setChecked(on(setting))));
    }

    private void slider(String title, String says, StringSetting setting, String[] words, String[] names, Check shown) {
        slider(title, says, setting.key, names, shown, () -> Math.max(0, Arrays.asList(words).indexOf(word(setting))),
                picked -> values.put(setting, words[picked]));
    }

    private void slider(String title, String says, String key, String[] names, Check shown, Step now,
            Pick pick) {
        slider(title, says, key, names.length, step -> L10n.t(getContext(), names[step]), shown, now, pick);
    }

    private void slider(String title, String says, String key, int steps, Name names, Check shown, Step now,
            Pick pick) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(VERTICAL);
        LinearLayout words = helpRow(row, title, says, key);
        TextView name = pickedName(context);
        words.addView(name);

        SeekBar bar = new StepSlider(context, steps);
        bar.setTag(key);
        bar.setMinimumHeight(SettingsUi.dp(context, 48));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar moved, int picked, boolean fromUser) {
                if (refreshing) return;
                pick.at(picked);
                refresh();
            }

            @Override public void onStartTrackingTouch(SeekBar moved) {
            }

            @Override public void onStopTrackingTouch(SeekBar moved) {
            }
        });
        row.addView(bar, new LayoutParams(LayoutParams.MATCH_PARENT, SettingsUi.dp(context, 48)));
        choices.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        labels.add(title);
        places.put(key, new BottomBarEditorPreference.Place(title, says));
        rows.add(new Row(row, shown, () -> {
            int at = now.now();
            bar.setProgress(at);
            String picked = names.at(at);
            name.setText(picked);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bar.setContentDescription(title);
                bar.setStateDescription(picked);
            } else {
                bar.setContentDescription(L10n.f(context, "%1$s, %2$s", title, picked));
            }
        }));
    }

    /** The words at both ends of Pill corners, and how far along it is between them. */
    static String cornersName(Context context, int percent) {
        if (percent <= 0) return L10n.t(context, "Standard");
        if (percent >= 100) return L10n.t(context, "Fully round");
        return percentName(percent);
    }

    private static String percentName(int percent) {
        return NumberFormat.getPercentInstance().format(percent / 100.0);
    }

    private void choiceRow(String title, String says, StringSetting setting, String[] words, String[] names, Check shown) {
        Context context = getContext();
        LinearLayout row = helpRow(choices, title, says, setting.key);
        TextView name = pickedName(context);
        row.addView(name);
        row.setTag(setting.key);
        row.setBackground(SettingsUi.pressAndFocusOver(context, SettingsUi.RADIUS_CARD, new ColorDrawable(Color.TRANSPARENT)));
        row.setFocusable(true);
        SettingsUi.markAsButton(row);
        String[] shownNames = new String[names.length];
        for (int i = 0; i < names.length; i++) shownNames[i] = L10n.t(context, names[i]);
        Step now = () -> Math.max(0, Arrays.asList(words).indexOf(word(setting)));
        row.setOnClickListener(view -> {
            AlertDialog dialog = new AlertDialog.Builder(context)
                    .setTitle(title)
                    .setSingleChoiceItems(shownNames, now.now(), (asks, which) -> {
                        pick(setting, words[which]);
                        asks.dismiss();
                    })
                    .setNegativeButton(L10n.t(context, "Cancel"), null)
                    .show();
            SettingsUi.styleStandardAlertDialog(dialog);
        });
        labels.add(title);
        places.put(setting.key, new BottomBarEditorPreference.Place(title, says));
        rows.add(new Row(row, shown, () -> {
            name.setText(shownNames[now.now()]);
            row.setContentDescription(L10n.f(context, "%1$s, %2$s", title, name.getText()));
        }));
    }

    /** A row with its name, its help after a "?" and room at the end for a control. */
    private static LinearLayout helpRow(LinearLayout into, String title, String says, String key) {
        Context context = into.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(SettingsUi.dp(context, 52));
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        TextView name = SettingsUi.text(context, title, SettingsUi.TEXT_BODY_SMALL, SettingsUi.textPrimary(), Typeface.NORMAL);
        words.addView(name, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        if (RowMarks.wanted(context)) {
            name.setMinHeight(SettingsUi.dp(context, 48));
            name.setGravity(Gravity.CENTER_VERTICAL);
            RowMarks.help(row, name, says, key);
        } else {
            words.addView(SettingsUi.text(context, says, SettingsUi.TEXT_CAPTION, SettingsUi.textSecondary(), Typeface.NORMAL),
                    new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
        words.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        into.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** The end of a row that says what's picked. */
    private static TextView pickedName(Context context) {
        TextView name = SettingsUi.text(context, "", SettingsUi.TEXT_BODY_SMALL, SettingsUi.accent(), Typeface.BOLD);
        name.setGravity(Gravity.END);
        name.setMaxWidth(SettingsUi.dp(context, 160));
        name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        params.setMarginStart(SettingsUi.dp(context, 12));
        name.setLayoutParams(params);
        return name;
    }

    /** A picture over its name, one picked out of a row of them. */
    private static final class Tile extends LinearLayout {
        private final Check picked;

        Tile(Context context, String label, View picture, int pictureDp, Check picked, Runnable pick) {
            super(context);
            this.picked = picked;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            int side = SettingsUi.dp(context, 6);
            int end = SettingsUi.dp(context, 8);
            setPadding(side, end, side, end);
            setMinimumHeight(SettingsUi.dp(context, 48));
            picture.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(picture, new LayoutParams(LayoutParams.MATCH_PARENT, SettingsUi.dp(context, pictureDp)));
            TextView name = SettingsUi.text(context, label, 11, SettingsUi.textPrimary(), Typeface.NORMAL);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            params.topMargin = SettingsUi.dp(context, 4);
            addView(name, params);
            setContentDescription(label);
            setFocusable(true);
            setOnClickListener(view -> pick.run());
        }

        void showPicked() {
            GradientDrawable surface = SettingsUi.borderedSurface(getContext(), SettingsUi.RADIUS_CARD, false);
            if (picked.now()) surface.setStroke(SettingsUi.dp(getContext(), 2), SettingsUi.accent());
            setBackground(SettingsUi.pressAndFocusOver(getContext(), SettingsUi.RADIUS_CARD, surface));
            setSelected(picked.now());
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(RadioButton.class.getName());
            info.setCheckable(true);
            info.setChecked(picked.now());
        }
    }

    /** A bar style, small, with dots for its tabs. */
    private static final class StylePicture extends View {
        private static final int DOTS = 5;
        private final BottomBarPicture picture;
        private final BottomBarPicture.Look look = new BottomBarPicture.Look();
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect all = new Rect();
        private final Rect bar = new Rect();
        private final Rect room = new Rect();

        StylePicture(Context context, int style) {
            super(context);
            picture = new BottomBarPicture(getResources().getDisplayMetrics().density * 0.4f);
            look.seeThrough = style >= SEE_THROUGH;
            look.floating = style >= FLOATING;
            look.glass = look.blur = style == GLASS;
            dot.setColor(Color.WHITE);
            setClipToOutline(true);
            GradientDrawable round = new GradientDrawable();
            round.setCornerRadius(SettingsUi.dp(context, SettingsUi.RADIUS_CONTROL));
            setBackground(round);
        }

        @Override protected void onDraw(Canvas canvas) {
            all.set(0, 0, getWidth(), getHeight());
            bar.set(0, getHeight() * 11 / 20, getWidth(), getHeight());
            picture.draw(canvas, all, bar, look, null, 0f, 0f);
            picture.tabRoom(bar, look, room);
            float each = room.width() / (float) DOTS;
            for (int i = 0; i < DOTS; i++) {
                canvas.drawCircle(room.left + (i + 0.5f) * each, room.exactCenterY(), SettingsUi.dp(getContext(), 2) * 0.8f, dot);
            }
        }
    }

    /** A slider with a notch at each step, or only at its ends with too many to tell apart. */
    static final class StepSlider extends SeekBar {
        private static final int MOST_NOTCHES = 12;

        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

        StepSlider(Context context, int steps) {
            super(context);
            setMax(steps - 1);
            // What an arrow key or TalkBack moves it by.
            if (steps > MOST_NOTCHES) setKeyProgressIncrement(5);
            setProgressDrawable(new ColorDrawable(Color.TRANSPARENT));
            setSplitTrack(false);
            setThumbTintList(ColorStateList.valueOf(SettingsUi.accent()));
            line.setStrokeWidth(SettingsUi.dp(context, 2));
            line.setStrokeCap(Paint.Cap.ROUND);
        }

        /** The thumb's middle at {@code step}, counted from the left. */
        float stepX(int step) {
            Drawable thumb = getThumb();
            float inset = thumb == null ? 0f : thumb.getIntrinsicWidth() / 2f - getThumbOffset();
            float from = getPaddingLeft() + inset;
            return from + (getWidth() - getPaddingRight() - inset - from) * step / Math.max(1, getMax());
        }

        @Override protected synchronized void onDraw(Canvas canvas) {
            float middle = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            line.setColor(SettingsUi.textSecondary());
            canvas.drawLine(stepX(0), middle, stepX(getMax()), middle, line);
            line.setColor(SettingsUi.accent());
            canvas.drawLine(stepX(rtl ? getMax() : 0), middle, stepX(rtl ? getMax() - getProgress() : getProgress()), middle, line);
            float half = SettingsUi.dp(getContext(), 6);
            for (int step = 0; step <= getMax(); step += getMax() < MOST_NOTCHES ? 1 : getMax()) {
                canvas.drawLine(stepX(step), middle - half, stepX(step), middle + half, line);
            }
            super.onDraw(canvas);
        }
    }
}
