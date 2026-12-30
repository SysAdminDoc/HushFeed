/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** What holding a button on the bottom bar does, in {@link BottomBarEditorView}. Nothing here saves. */
final class BottomBarBehavior {
    /** A switch and the words on its row, already translated. */
    private static final class Choice {
        final BooleanSetting setting;
        final String title;
        final String says;

        Choice(BooleanSetting setting, String title, String says) {
            this.setting = setting;
            this.title = title;
            this.says = says;
        }
    }

    private static final class Menu {
        final String key;
        final String title;
        final List<SwitchListPreference.Item> items;

        Menu(String key, String title, List<SwitchListPreference.Item> items) {
            this.key = key;
            this.title = title;
            this.items = items;
        }
    }

    private final Context context;
    private final BottomBarLookView.Check usable;
    private final Map<BooleanSetting, Switch> switches = new LinkedHashMap<>();
    /** The boxes ticked in the menus' lists. */
    private final Map<BooleanSetting, Boolean> ticked = new LinkedHashMap<>();
    private final Map<Menu, TextView> menus = new LinkedHashMap<>();

    BottomBarBehavior(Context context, LinearLayout into, BottomBarLookView.Check usable) {
        this.context = context;
        this.usable = usable;
        for (Choice choice : choices(context)) buildChoice(into, choice);

        LinearLayout inMenus = new LinearLayout(context);
        inMenus.setOrientation(LinearLayout.VERTICAL);
        into.addView(inMenus, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        for (Menu menu : menus(context)) {
            buildMenu(inMenus, menu);
            if (menu.key.equals("tab_hold_menu_home")) buildChoice(inMenus, hiddenTabs(context));
        }
        Switch menu = switches.get(Settings.TAB_HOLD_MENU);
        menu.setOnCheckedChangeListener((view, on) -> inMenus.setVisibility(on ? View.VISIBLE : View.GONE));
        inMenus.setVisibility(View.GONE);
    }

    private static List<Choice> choices(Context context) {
        List<Choice> choices = new ArrayList<>();
        choices.add(new Choice(Settings.HOME_TAB_OPENS_SETTINGS,
                L10n.t(context, "Long-press Home for Hushfeed settings"),
                L10n.t(context, "Press and hold the Home tab to open these settings. A tap on Home works as before.")));
        choices.add(new Choice(Settings.PROFILE_TAB_OPENS_WATCH_HISTORY,
                L10n.t(context, "Long-press Profile for Watch history"),
                L10n.t(context, "Press and hold the Profile tab to open your Watch history. A tap on Profile works "
                        + "as before. If holding Profile switches accounts for you, this takes that "
                        + "press, and the name at the top of your profile still switches accounts.")));
        choices.add(new Choice(Settings.PROFILE_TAB_OPENS_ACTIVITY_CENTER,
                L10n.t(context, "Long-press Profile for Activity center"),
                L10n.t(context, "Press and hold the Profile tab to open TikTok's Activity center. A tap on Profile "
                        + "works as before. While Long-press Profile for Watch history is on, that one "
                        + "takes the press.")));
        choices.add(new Choice(Settings.PROFILE_TAB_SWITCHES_ACCOUNTS,
                L10n.t(context, "Long-press Profile to switch accounts"),
                L10n.t(context, "Press and hold the Profile tab to pick one of your other accounts, where TikTok "
                        + "left that out. A tap on Profile works as before. While Long-press Profile for "
                        + "Watch history is on, it takes the press. Restart TikTok to apply this.")));
        // The press flips the read receipt patch's switch, so it needs that patch.
        if (SettingsStatus.hideReadReceiptsEnabled) {
            choices.add(new Choice(Settings.INBOX_TAB_FLIPS_READ_RECEIPTS,
                    L10n.t(context, "Long-press Inbox for read receipts"),
                    L10n.t(context, "Press and hold the Inbox tab to turn Hide read receipts on or off. A message says "
                            + "which. A tap on Inbox works as before. If holding Inbox does something for "
                            + "you already, this takes that press.")));
        }
        choices.add(new Choice(Settings.TAB_HOLD_MENU,
                L10n.t(context, "Menu on a held bottom tab"),
                L10n.t(context, "Press and hold Home, Inbox or Profile for a small menu above the tab. Pick what's in each "
                        + "one below. While it's on, it takes the place of the other long presses on those tabs.")));
        return choices;
    }

    private static Choice hiddenTabs(Context context) {
        return new Choice(Settings.HOLD_HOME_HIDDEN_TABS,
                L10n.t(context, "Hidden feed tabs in the Home menu"),
                L10n.t(context, "Feed tabs you turned off stay in the Home menu, with no name above the feed. "
                        + "Swiping between the feeds reaches them too. Restart TikTok to apply this."));
    }

    /** The menu on a held Home, Inbox or Profile tab, and what's in each tab's. */
    private static List<Menu> menus(Context context) {
        List<Menu> menus = new ArrayList<>();
        menus.add(new Menu("tab_hold_menu_home", L10n.t(context, "In the Home menu"), Arrays.asList(
                new SwitchListPreference.Item(L10n.t(context, "Search"), Settings.HOLD_HOME_SEARCH),
                new SwitchListPreference.Item(L10n.t(context, "Following"), Settings.HOLD_HOME_FOLLOWING),
                new SwitchListPreference.Item(L10n.t(context, "Friends"), Settings.HOLD_HOME_FRIENDS),
                new SwitchListPreference.Item(L10n.t(context, "Your other feed tabs"), Settings.HOLD_HOME_OTHER_TABS),
                new SwitchListPreference.Item(L10n.t(context, "Refresh For You"), Settings.HOLD_HOME_REFRESH),
                new SwitchListPreference.Item(L10n.t(context, "Create"), Settings.HOLD_HOME_CREATE),
                new SwitchListPreference.Item(L10n.t(context, "Search this image"), Settings.HOLD_HOME_IMAGE_SEARCH),
                new SwitchListPreference.Item(L10n.t(context, "Hushfeed settings"), Settings.HOLD_HOME_SETTINGS))));
        if (SettingsStatus.hideReadReceiptsEnabled) {
            menus.add(new Menu("tab_hold_menu_inbox", L10n.t(context, "In the Inbox menu"), Collections.singletonList(
                    new SwitchListPreference.Item(L10n.t(context, "Hide read receipts"), Settings.HOLD_INBOX_READ_RECEIPTS))));
        }
        menus.add(new Menu("tab_hold_menu_profile", L10n.t(context, "In the Profile menu"), Arrays.asList(
                new SwitchListPreference.Item(L10n.t(context, "Hushfeed settings"), Settings.HOLD_PROFILE_SETTINGS),
                new SwitchListPreference.Item(L10n.t(context, "Watch history"), Settings.HOLD_PROFILE_WATCH_HISTORY),
                new SwitchListPreference.Item(L10n.t(context, "Activity center"), Settings.HOLD_PROFILE_ACTIVITY_CENTER),
                new SwitchListPreference.Item(L10n.t(context, "Switch account"), Settings.HOLD_PROFILE_SWITCH_ACCOUNT))));
        return menus;
    }

    /** Every setting here with the name of its row or box. */
    static Map<BooleanSetting, String> settings(Context context) {
        Map<BooleanSetting, String> settings = new LinkedHashMap<>();
        for (Choice choice : choices(context)) settings.put(choice.setting, choice.title);
        Choice hidden = hiddenTabs(context);
        settings.put(hidden.setting, hidden.title);
        for (Menu menu : menus(context)) {
            for (SwitchListPreference.Item item : menu.items) settings.put(item.setting, menu.title + " " + item.label);
        }
        return settings;
    }

    /** Each row here by the key it's tagged with, under its name: a menu is one row for all its boxes. */
    static Map<String, BottomBarEditorPreference.Place> places(Context context) {
        Map<String, BottomBarEditorPreference.Place> places = new LinkedHashMap<>();
        for (Choice choice : choices(context)) {
            places.put(choice.setting.key, new BottomBarEditorPreference.Place(choice.title, choice.says));
        }
        Choice hidden = hiddenTabs(context);
        places.put(hidden.setting.key, new BottomBarEditorPreference.Place(hidden.title, hidden.says));
        // A menu's boxes are named only in its list, so "watch history" finds the Profile menu.
        for (Menu menu : menus(context)) {
            StringBuilder boxes = new StringBuilder();
            for (SwitchListPreference.Item item : menu.items) boxes.append(item.label).append(' ');
            places.put(menu.key, new BottomBarEditorPreference.Place(menu.title, boxes.toString().trim()));
        }
        return places;
    }

    private void buildChoice(LinearLayout into, Choice choice) {
        switches.put(choice.setting, BottomBarEditorView.switchRow(context, into, usable, choice.title, choice.says,
                choice.setting.key));
    }

    private void buildMenu(LinearLayout into, Menu menu) {
        LinearLayout row = BottomBarEditorView.helpRow(context, into, menu.title,
                L10n.t(context, "With nothing picked, holding the tab does what it did before."), menu.key);
        TextView picked = SettingsUi.text(context, "", SettingsUi.TEXT_CAPTION, SettingsUi.textSecondary(), Typeface.NORMAL);
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        // The title is as tall as its "?" needs, which is more than its words.
        if (RowMarks.wanted(context)) under.topMargin = -SettingsUi.dp(context, 10);
        ((LinearLayout) row.getChildAt(0)).addView(picked, under);
        picked.setPadding(0, 0, 0, SettingsUi.dp(context, 8));
        row.setTag(menu.key);
        row.setBackground(SettingsUi.pressAndFocusOver(context, SettingsUi.RADIUS_CARD, new ColorDrawable(Color.TRANSPARENT)));
        row.setFocusable(true);
        SettingsUi.markAsButton(row);
        row.setOnClickListener(view -> ask(menu));
        menus.put(menu, picked);
        for (SwitchListPreference.Item item : menu.items) ticked.put(item.setting, item.setting.defaultValue);
        showPicked(menu);
    }

    private void ask(Menu menu) {
        if (!usable.now()) return;
        String[] labels = new String[menu.items.size()];
        boolean[] checked = new boolean[labels.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = menu.items.get(i).label;
            checked[i] = Boolean.TRUE.equals(ticked.get(menu.items.get(i).setting));
        }
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(menu.title)
                .setMultiChoiceItems(labels, checked, (ignored, which, on) -> checked[which] = on)
                .setPositiveButton(L10n.t(context, "Apply"), (ignored, which) -> {
                    for (int i = 0; i < checked.length; i++) ticked.put(menu.items.get(i).setting, checked[i]);
                    showPicked(menu);
                })
                .setNegativeButton(L10n.t(context, "Cancel"), null)
                .show();
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    private void showPicked(Menu menu) {
        List<String> on = new ArrayList<>();
        for (SwitchListPreference.Item item : menu.items) {
            if (Boolean.TRUE.equals(ticked.get(item.setting))) on.add(item.label);
        }
        String joined = String.join(", ", on);
        TextView picked = menus.get(menu);
        picked.setText(on.isEmpty() ? L10n.t(context, "Nothing in the menu.") : L10n.f(context, "In the menu: %1$s", joined));
        ((View) picked.getParent().getParent()).setContentDescription(L10n.f(context, "%1$s, %2$s", menu.title, picked.getText()));
    }

    Map<BooleanSetting, Boolean> picks() {
        Map<BooleanSetting, Boolean> picks = new LinkedHashMap<>(ticked);
        for (Map.Entry<BooleanSetting, Switch> entry : switches.entrySet()) picks.put(entry.getKey(), entry.getValue().isChecked());
        return picks;
    }

    void setPicks(Map<BooleanSetting, Boolean> picks) {
        for (Map.Entry<BooleanSetting, Boolean> pick : picks.entrySet()) {
            Switch control = switches.get(pick.getKey());
            if (control != null) control.setChecked(pick.getValue());
            else if (ticked.containsKey(pick.getKey())) ticked.put(pick.getKey(), pick.getValue());
        }
        for (Menu menu : menus.keySet()) showPicked(menu);
    }
}
