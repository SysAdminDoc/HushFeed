/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import static app.morphe.extension.tiktok.settings.preference.SettingsPageIndex.createCategory;
import static app.morphe.extension.tiktok.settings.preference.SettingsPageList.mark;
import static app.morphe.extension.tiktok.settings.preference.SettingsPageList.markRows;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.EXPORT_KEY;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.FEATURE_GATE_LAB_KEY;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.IMPORT_KEY;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.REPORT_PROBLEM_KEY;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.SUPPORT_KEY;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.SUPPORT_URL;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.SUSPENDED_HELP_URL;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.SUSPENDED_KEY;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceScreen;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.featuregatelab.FeatureGateLabFragment;
import app.morphe.extension.tiktok.featuregatelab.FeatureGateLabRuntime;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.ProblemReport;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.Hub;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.Section;
import app.morphe.extension.tiktok.settings.preference.categories.DebugPreferenceCategory;

import java.util.ArrayList;
import java.util.List;

/** Builds the main settings list and populates each menu when its category first opens. */
@SuppressWarnings("deprecation")
final class SettingsHomePage {
    private final TikTokPreferenceFragment fragment;

    /** The icon, name and version over the rows. The bar above the list names the page once it's gone. */
    SettingsHeader pageHeader;
    private SettingsSearchEntryPreference searchEntry;
    private SettingsViewTogglePreference viewToggle;
    /** Show categories as a grid, beside the list switch while the categories show. */
    private SettingsViewTogglePreference gridToggle;
    /** The categories as tiles, in place of their rows while the grid is picked. */
    private CategoryGrid categoryGrid;
    /** The group names over the categories' cards, which the grid leaves out. */
    private final List<Preference> groupLabels = new ArrayList<>();
    final java.util.Map<Section, SettingsMenuPreference> sectionMenus =
            new java.util.EnumMap<>(Section.class);
    SettingsMenuPreference aboutMenu;
    /** Sections whose rows are built: each the first time it opens, Pause and the looks with the main page. */
    private final java.util.Set<Section> builtSections = java.util.EnumSet.noneOf(Section.class);
    /** The page's chips as a row of the list, under Search. */
    CategoryStrip.Row chipsRow;
    private RiskNoticePreference riskNotice;
    /** Rows of the main page's last part that each start a card of their own. */
    private Preference reportRow, exportRow, suspendedMenu, supportRow;

    SettingsHomePage(TikTokPreferenceFragment fragment) {
        this.fragment = fragment;
    }

    /**
     * The main page's groups, by what the categories are for, each a name over one card. Privacy
     * comes first, with Ghost mode on its page; the Feature Gate Lab and About close the App group.
     */
    private enum Group {
        PRIVACY("Privacy", Section.PRIVACY, Section.REGION),
        CONTENT("Content", Section.FEED_FILTER, Section.FEED_NAVIGATION, Section.COMMENTS,
                Section.INBOX, Section.SHARE),
        MEDIA("Media and storage", Section.PLAYBACK, Section.DOWNLOADS),
        LOOK("Look", Section.INTERFACE, Section.LOOK),
        APP("App", Section.BEHAVIOR, Section.SCREEN_TIME, Section.DIAGNOSTICS, Section.BACKUP);

        final String title;
        final Section[] sections;

        Group(String title, Section... sections) {
            this.title = title;
            this.sections = sections;
        }
    }

    /**
     * The main page, in the order every Hush package's settings share (HushGram's SettingsDialog):
     * the header, the risk notice until Got it, Search, each group's name over one card of its
     * categories, then Report a problem, the view switch, Export and Import, If your account gets
     * suspended and Support. A category's row opens its page in place of all this.
     */
    void build(Context context, PreferenceScreen screen) {
        sectionMenus.clear();
        builtSections.clear();
        aboutMenu = null;
        pageHeader = new SettingsHeader(context);
        pageHeader.setOrder(-1000);
        screen.addPreference(pageHeader);
        riskNotice = null;
        if (!Settings.RISK_NOTICE_DISMISSED.savedValue()) {
            riskNotice = new RiskNoticePreference(context, this::dismissRiskNotice, this::showTikTokSees);
            screen.addPreference(riskNotice);
        }
        searchEntry = new SettingsSearchEntryPreference(context, preference -> {
            fragment.openSearch();
            return true;
        });
        searchEntry.setKey("action_search_settings");
        searchEntry.setOrder(-900);
        screen.addPreference(searchEntry);
        // Right under the search, shown only while a page is open: Search, then the chips.
        chipsRow = new CategoryStrip.Row(context, () -> chips(fragment.getActivity(), fragment.currentPage()));
        screen.addPreference(chipsRow);
        viewToggle = new SettingsViewTogglePreference(context, preference -> {
            fragment.toggleListView();
            return true;
        });
        screen.addPreference(viewToggle);
        gridToggle = new SettingsViewTogglePreference(context, SettingsViewTogglePreference.Kind.GRID,
                preference -> {
                    toggleGrid();
                    return true;
                });
        if (!settingsAsList()) screen.addPreference(gridToggle);
        groupLabels.clear();
        categoryGrid = new CategoryGrid(context, this::gridTiles, fragment::categoryListWidthDp);
        // Right before the groups, which it stands in for while the grid is picked.
        categoryGrid.setOrder(9_999);
        screen.addPreference(categoryGrid);

        // Search results occupy the space between the field (-900) and the groups (10000 on).
        int order = 10000;
        for (Group group : Group.values()) {
            List<Section> sections = new ArrayList<>();
            for (Section section : group.sections) if (SettingsPageIndex.isAvailable(section)) sections.add(section);
            boolean app = group == Group.APP;
            if (sections.isEmpty() && !app) continue;
            Preference label = SectionHeadingPreference.group(context, group.title);
            label.setOrder(order++);
            screen.addPreference(label);
            groupLabels.add(label);
            for (Section section : sections) addMenu(screen, section).setOrder(order++);
            if (app && FeatureGateLabRuntime.isInstalled()) addFeatureGateLab(screen).setOrder(order++);
            if (app) addAbout(screen).setOrder(order++);
        }
        // Detailed state and recovery, with Turn Hushfeed back on while paused. A paused start puts
        // it first: the notice on TikTok's screen sends people here for it, and the last row of a
        // long page is no place to find it.
        SettingsStatusPreference status = new SettingsStatusPreference(context,
                () -> fragment.openSection(Section.DIAGNOSTICS));
        status.setTurnBackOnAction(fragment::turnHushfeedBackOn);
        status.setOrder(HushfeedPause.isPaused() ? -960 : order);
        screen.addPreference(status);
        reportRow = addReportProblem(screen);
        reportRow.setOrder(30_000);
        // The view switch takes 30 010 here, or its place under the search in the list view.
        addExportImport(screen);
        suspendedMenu = addSuspended(screen);
        suspendedMenu.setOrder(30_030);
        supportRow = addSupport(screen);
        supportRow.setOrder(30_040);
        // Pause and the looks are on their pages, built now so the rows are always there to find.
        SettingsMenuPreference diagnostics = sectionMenus.get(Section.DIAGNOSTICS);
        if (diagnostics != null) {
            Preference pause = PauseAndDiagnosticsPage.pauseRow(context);
            pause.setOrder(-1);
            diagnostics.addPreference(pause);
        }
        SettingsMenuPreference look = sectionMenus.get(Section.LOOK);
        if (look != null) {
            new ColorsAndLanguagePage(fragment).addTo(context, look);
            builtSections.add(Section.LOOK);
        }
    }

    /** Got it on the risk notice: the card goes, and stays gone. */
    private void dismissRiskNotice() {
        Settings.RISK_NOTICE_DISMISSED.save(true);
        PreferenceScreen screen = fragment.getPreferenceScreen();
        if (screen != null && riskNotice != null) screen.removePreference(riskNotice);
        riskNotice = null;
    }

    /** Show them, on the account card and in its copy under About (#622). */
    private void showTikTokSees() {
        Activity activity = fragment.getActivity();
        if (activity != null && fragment.isAdded()) TikTokSeesList.show(activity, fragment.tiktokSees(RowMarks.TIKTOK_SEES));
    }

    /** Turn them all off, in the notice's copy under About (#622); the card's list has its own. */
    private void turnOffTikTokSees() {
        Activity activity = fragment.getActivity();
        if (activity != null && fragment.isAdded()) TikTokSeesList.turnOff(activity, fragment.tiktokSees(RowMarks.TIKTOK_SEES));
    }

    /** Where a card ends early on the main page: each row of its last part is a card of its own. */
    boolean startsCard(Object item, Preference resetRow) {
        // The two view switches share a small card: the list switch starts it, the grid one joins.
        return item != null && (item == reportRow || item == viewToggle || item == exportRow
                || item == suspendedMenu || item == supportRow || item == resetRow);
    }

    /** A tab per category, the open page's underlined, each opening its page in place. */
    List<CategoryStrip.Chip> chips(Context context, Section openPage) {
        List<CategoryStrip.Chip> chips = new ArrayList<>();
        if (context == null || openPage == null) return chips;
        for (Group group : Group.values()) {
            for (Section section : group.sections) {
                SettingsMenuPreference menu = sectionMenus.get(section);
                if (menu == null) continue;
                chips.add(new CategoryStrip.Chip(sectionKey(section), L10n.t(context, section.title),
                        section == openPage, () -> fragment.openPage(section)));
            }
        }
        return chips;
    }

    /** Whether the home page shows every page's rows in one list. Pause doesn't change it. */
    static boolean settingsAsList() {
        return Settings.SETTINGS_AS_LIST.savedValue();
    }

    /**
     * Every page open in place and fixed open, its row a heading over its rows, or every page
     * folded back under its row. About stays a fold either way: it's links and notes, not settings.
     */
    void showAsList(boolean list) {
        if (list) fragment.closePage();
        for (java.util.Map.Entry<Section, SettingsMenuPreference> entry : sectionMenus.entrySet()) {
            SettingsMenuPreference menu = entry.getValue();
            if (list) {
                expandSection(entry.getKey());
                menu.setExpandable(false);
            } else {
                // Each page opens on its own again, with nothing left open under its row.
                menu.setExpandable(true);
                menu.setExpanded(false);
            }
            menu.setSelectable(!list);
        }
    }

    /** Whether the main page shows the categories as tiles now: picked, and not the list view. */
    static boolean gridShown() {
        return SettingsViewTogglePreference.grid();
    }

    /** The grid switch: the categories as tiles, or as rows on cards again. Saved for next time. */
    private void toggleGrid() {
        Settings.SETTINGS_CATEGORY_GRID.save(!Settings.SETTINGS_CATEGORY_GRID.savedValue());
        if (gridToggle != null) gridToggle.refresh();
        if (categoryGrid != null) categoryGrid.refresh();
        fragment.refreshShownRows();
    }

    /**
     * The category at the top of the list, in the groups' order, or null when none has a page: the
     * one a wide screen opens beside the list when no page was open yet (#856).
     */
    Section firstSection() {
        for (Group group : Group.values()) {
            for (Section section : group.sections) {
                if (sectionMenus.containsKey(section)) return section;
            }
        }
        return null;
    }

    /**
     * The list beside the open page on a wide screen (#856): the main page as it shows with no
     * page open, less every category's own rows, which the pane beside it shows. Every category's,
     * not only the open one's: the platform hands the rows over a message after a page changes,
     * and the page left behind still had its rows in the list until then (#857).
     */
    boolean showsInList(Object item, SettingsListAdapter adapter) {
        if (adapter != null && sectionMenus.containsValue(adapter.menuOf(item))) return false;
        return showsRow(item, null, adapter);
    }

    /**
     * The pane beside the list on a wide screen (#856): the open page's own rows and Reset to
     * defaults, with no head and no chips, since the list beside it names and switches the page.
     */
    boolean showsInPagePane(Object item, Section page, SettingsListAdapter adapter) {
        if (item instanceof RegionCheckPreference && !RegionCheckPreference.shows()) return false;
        SettingsMenuPreference menu = page == null ? null : sectionMenus.get(page);
        return menu != null && adapter != null && adapter.menuOf(item) == menu;
    }

    /** The categories the grid shows, in the groups' order: every one with a page. */
    private List<SettingsMenuPreference> gridTiles() {
        List<SettingsMenuPreference> tiles = new ArrayList<>();
        for (Group group : Group.values()) {
            for (Section section : group.sections) {
                SettingsMenuPreference menu = sectionMenus.get(section);
                if (menu != null) tiles.add(menu);
            }
        }
        return tiles;
    }

    static final String REPORT_SUMMARY =
            "Saves a diagnostic report and opens a GitHub form with your versions and settings "
                    + "filled in. Add what happened and attach the file.";

    /** Report a problem, after the groups: a GitHub bug report with the facts filled in. */
    private Preference addReportProblem(PreferenceScreen screen) {
        SettingsMenuPreference row = new SettingsMenuPreference(fragment.getActivity(), "Report a problem",
                REPORT_SUMMARY, SettingsMenuPreference.Icon.REPORT, preference -> {
                    reportProblem();
                    return true;
                });
        row.setKey(REPORT_PROBLEM_KEY);
        row.setCompact(true);
        row.setTileColor(CategoryTiles.ORANGE);
        screen.addPreference(row);
        return row;
    }

    /** Export settings and Import settings: the backup page's file actions, a tap from the main page. */
    private void addExportImport(PreferenceScreen screen) {
        Context context = fragment.getActivity();
        SettingsMenuPreference export = new SettingsMenuPreference(context, "Export settings",
                "", SettingsMenuPreference.Icon.BACKUP, preference -> {
                    if (!SettingsBackupPreference.start(fragment, true)) fragment.openSection(Section.BACKUP);
                    return true;
                });
        export.setKey(EXPORT_KEY);
        export.setCompact(true);
        export.setTileColor(CategoryTiles.GREEN);
        export.setOrder(30_020);
        screen.addPreference(export);
        exportRow = export;
        SettingsMenuPreference restore = new SettingsMenuPreference(context, "Import settings",
                "", SettingsMenuPreference.Icon.DOWNLOADS, preference -> {
                    if (!SettingsBackupPreference.start(fragment, false)) fragment.openSection(Section.BACKUP);
                    return true;
                });
        restore.setKey(IMPORT_KEY);
        restore.setCompact(true);
        restore.setTileColor(CategoryTiles.GREEN);
        restore.setOrder(30_021);
        screen.addPreference(restore);
    }

    /**
     * If your account gets suspended: a red card of its own that opens where it stands, with
     * TikTok's appeal steps and a link to TikTok's help page for banned accounts.
     */
    private Preference addSuspended(PreferenceScreen screen) {
        Context context = fragment.getActivity();
        SettingsMenuPreference row = new SettingsMenuPreference(context, "If your account gets suspended",
                "", SettingsMenuPreference.Icon.BLOCKED, null);
        row.setOnPreferenceClickListener(preference -> {
            row.setExpanded(!row.isExpanded());
            return true;
        });
        row.setKey(SUSPENDED_KEY);
        row.setCompact(true);
        row.setExpandable(true);
        row.setTileColor(CategoryTiles.RED);
        screen.addPreference(row);
        Preference steps = new Preference(context);
        steps.setKey("hushfeed_suspended_steps");
        steps.setPersistent(false);
        steps.setSelectable(false);
        steps.setTitle(L10n.t(context, "What to do"));
        steps.setSummary(L10n.t(context, "Open the ban notice in TikTok and tap Appeal. If it's gone, go to Settings and privacy, then Report a problem, and ask for a review. Pause Hushfeed while you wait."));
        // An icon like every row in a category, so the two line up (HushGram's first step wears PHONE).
        mark(steps, SettingsIcons.PHONE);
        steps.setOrder(0);
        row.addPreference(steps);
        Preference help = new Preference(context);
        help.setKey("hushfeed_suspended_help");
        help.setPersistent(false);
        help.setTitle(L10n.t(context, "TikTok's help page for banned accounts"));
        help.setSummary("support.tiktok.com");
        mark(help, SettingsIcons.LINKS);
        help.setOrder(1);
        help.setOnPreferenceClickListener(preference -> {
            openWebPage(fragment.getActivity(), SUSPENDED_HELP_URL);
            return true;
        });
        row.addPreference(help);
        return row;
    }

    /** The last row of the home page: the Ko-fi page, under its title alone. */
    private Preference addSupport(PreferenceScreen screen) {
        SettingsMenuPreference row = new SettingsMenuPreference(fragment.getActivity(), "Support",
                "", SettingsMenuPreference.Icon.SUPPORT, preference -> {
                    openWebPage(fragment.getActivity(), SUPPORT_URL);
                    return true;
                });
        row.setKey(SUPPORT_KEY);
        row.setCompact(true);
        row.setTileColor(CategoryTiles.PINK);
        screen.addPreference(row);
        return row;
    }

    /** True from a tap on Report a problem until its form opens. */
    private boolean reporting;

    /** Saves the diagnostic report, then opens the GitHub form with the file named in it. */
    void reportProblem() {
        Activity activity = fragment.getActivity();
        if (activity == null) return;
        // A second tap while the first one's file is being saved would open the form twice.
        if (reporting) return;
        ProblemReport.Facts facts = ProblemReport.collect(activity, fragment.pages.switchesOnInEnglish(activity));
        reporting = true;
        LogBufferManager.saveThen(savedTo -> {
            reporting = false;
            // Said before the browser covers TikTok, and once more by the line in the form.
            if (savedTo != null) {
                Utils.showToastLong(L10n.f(activity, "Report saved to %1$s. Attach it to the GitHub form.", savedTo));
            }
            openInBrowser(activity, ProblemReport.url(facts, savedTo));
        });
    }

    /** A web page in the reader's browser, in a task of its own so it never opens inside TikTok's. */
    static Intent webPageIntent(String url) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static void openWebPage(Context context, String url) {
        if (context == null) return;
        try {
            context.startActivity(webPageIntent(url));
        } catch (ActivityNotFoundException | SecurityException missing) {
            // No browser, or none switched on. Uncaught, Android's exception would close TikTok.
            SettingsActionBanner.showNotice(context, L10n.t(context, "No app on this phone opens web links"));
        }
    }

    /**
     * What Android itself asks to find a browser: a web link with no address on it, which only
     * an app that opens every link answers. An app that claims one site's links doesn't.
     */
    static Intent anyWebPageIntent() {
        return new Intent(Intent.ACTION_VIEW, Uri.fromParts("https", "", null))
                .addCategory(Intent.CATEGORY_BROWSABLE);
    }

    /**
     * A web page in a browser even when an app claims its address. GitHub's app takes a new-issue
     * link into its own composer, which keeps the title and drops every field the bug form is
     * filled through (S25, 2026-10-13), so the report names the browser it goes to: the default
     * one, or the first that answers when none is the default. With no browser found the link is
     * left to open the way any other does.
     */
    static Intent browserPageIntent(Context context, String url) {
        Intent page = webPageIntent(url);
        String browser = browserPackage(context);
        if (browser != null) page.setPackage(browser);
        return page;
    }

    static String browserPackage(Context context) {
        try {
            PackageManager packages = context.getPackageManager();
            Intent anyPage = anyWebPageIntent();
            String chosen = browserNamed(packages.resolveActivity(anyPage, PackageManager.MATCH_DEFAULT_ONLY));
            if (chosen != null) return chosen;
            for (ResolveInfo candidate : packages.queryIntentActivities(anyPage, PackageManager.MATCH_DEFAULT_ONLY)) {
                String name = browserNamed(candidate);
                if (name != null) return name;
            }
        } catch (RuntimeException unreadable) {
            // The plain link still opens somewhere.
        }
        return null;
    }

    /** The package that answered, unless it's Android's own chooser standing in for several. */
    private static String browserNamed(ResolveInfo answer) {
        if (answer == null || answer.activityInfo == null) return null;
        String name = answer.activityInfo.packageName;
        return name == null || "android".equals(name) ? null : name;
    }

    static void openInBrowser(Context context, String url) {
        if (context == null) return;
        try {
            context.startActivity(browserPageIntent(context, url));
        } catch (ActivityNotFoundException | SecurityException refused) {
            // The browser that answered a moment ago is gone or switched off.
            openWebPage(context, url);
        }
    }

    private Preference addAbout(PreferenceScreen screen) {
        SettingsMenuPreference row = new SettingsMenuPreference(fragment.getActivity(), Hub.ABOUT.title,
                "", SettingsMenuPreference.Icon.ABOUT, preference -> {
                    boolean wasExpanded = aboutMenu.isExpanded();
                    fragment.closeSearch();
                    if (wasExpanded) aboutMenu.setExpanded(false);
                    else expandAbout();
                    return true;
                });
        row.setKey("hub_" + Hub.ABOUT.name().toLowerCase(java.util.Locale.ROOT));
        row.setCompact(true);
        row.setExpandable(true);
        row.setTileColor(CategoryTiles.INDIGO);
        aboutMenu = row;
        screen.addPreference(row);
        return row;
    }

    private Preference addFeatureGateLab(PreferenceScreen screen) {
        SettingsMenuPreference lab = new SettingsMenuPreference(fragment.getActivity(), "Feature Gate Lab",
                "Advanced. Find and force the hidden switches TikTok uses to test features.",
                SettingsMenuPreference.Icon.LAB, preference -> {
                    FeatureGateLabFragment.open(fragment.getActivity());
                    return true;
                });
        lab.setKey(FEATURE_GATE_LAB_KEY);
        lab.setCompact(true);
        lab.setTileColor(CategoryTiles.TEAL);
        screen.addPreference(lab);
        return lab;
    }

    /** A category's row on the main page: its tile and name, opening its page. */
    private SettingsMenuPreference addMenu(PreferenceScreen screen, Section section) {
        String description = L10n.t(fragment.getActivity(), section == Section.SCREEN_TIME
                ? "Budgets and reminders" : section.description);
        if (description.endsWith(".")) {
            description = description.substring(0, description.length() - 1);
        }
        SettingsMenuPreference row = new SettingsMenuPreference(
                fragment.getActivity(),
                section.title,
                description,
                section.icon,
                preference -> {
                    fragment.selectSection(section);
                    return true;
                }
        );
        row.setKey(sectionKey(section));
        row.setCompact(true);
        row.setExpandable(true);
        row.setOpensPage(true);
        row.setTileColor(tile(section));
        sectionMenus.put(section, row);
        screen.addPreference(row);
        return row;
    }

    /** Opens [section]'s rows under its row, building them the first time. True when it built them now. */
    boolean expandSection(Section section) {
        SettingsMenuPreference menu = sectionMenus.get(section);
        if (menu == null) return false;
        boolean built = builtSections.add(section);
        if (built) {
            PreferenceScreen scratch = fragment.getPreferenceManager().createPreferenceScreen(fragment.getActivity());
            PreferenceCategory category = section == Section.DIAGNOSTICS && !DebugPreferenceCategory.isAvailable()
                    ? null : createCategory(fragment.getActivity(), scratch, section);
            if (category != null) {
                while (category.getPreferenceCount() > 0) {
                    Preference child = category.getPreference(0);
                    category.removePreference(child);
                    child.setOrder(menu.getPreferenceCount());
                    menu.addPreference(child);
                }
                scratch.removePreference(category);
            }
            if (section == Section.BACKUP) {
                BackupAndRestorePage.addTo(fragment, menu);
            }
        }
        // Each time it opens: a row a section adds while it's closed gets its icon too.
        markRows(menu, SettingsIcons.forMenu(section.icon));
        menu.setExpanded(true);
        return built;
    }

    void expandAbout() {
        if (aboutMenu == null) return;
        if (aboutMenu.getPreferenceCount() == 0) {
            AboutSettingsPage.addTo(fragment.getActivity(), aboutMenu, this::showTikTokSees, this::turnOffTikTokSees);
        }
        markRows(aboutMenu, SettingsIcons.ABOUT);
        aboutMenu.setExpanded(true);
    }

    ArrayList<String> expandedGroups() {
        ArrayList<String> result = new ArrayList<>();
        for (Section section : Section.values()) {
            SettingsMenuPreference menu = sectionMenus.get(section);
            if (menu != null && menu.isExpanded()) result.add(section.name());
        }
        if (aboutMenu != null && aboutMenu.isExpanded()) result.add(Hub.ABOUT.name());
        return result;
    }

    /** Its tile's colour, from the palette every Hush package shares (HushGram's CategoryTiles). */
    private static int tile(Section section) {
        switch (section) {
            case PRIVACY: case FEED_NAVIGATION: case BEHAVIOR: return CategoryTiles.INDIGO;
            case SCREEN_TIME: return CategoryTiles.PURPLE;
            case INBOX: case DOWNLOADS: case DIAGNOSTICS: case BACKUP: return CategoryTiles.GREEN;
            case FEED_FILTER: case COMMENTS: case LOOK: return CategoryTiles.CYAN;
            case REGION: case SHARE: return CategoryTiles.TEAL;
            case INTERFACE: return CategoryTiles.PINK;
            case PLAYBACK: return CategoryTiles.ORANGE;
            default: return CategoryTiles.INDIGO;
        }
    }

    static String sectionKey(Section section) {
        return "section_" + section.name().toLowerCase(java.util.Locale.ROOT);
    }

    void hideSearchControls(PreferenceScreen screen) {
        screen.removePreference(searchEntry);
        // The results come right under the field, and the view a tap gives means nothing there.
        if (viewToggle != null) screen.removePreference(viewToggle);
        if (gridToggle != null) screen.removePreference(gridToggle);
    }

    void restoreSearchControls(PreferenceScreen screen) {
        screen.addPreference(searchEntry);
        if (viewToggle != null) screen.addPreference(viewToggle);
        if (gridToggle != null && !settingsAsList()) screen.addPreference(gridToggle);
    }

    void refreshViewToggles(boolean list) {
        if (viewToggle != null) viewToggle.refresh();
        PreferenceScreen screen = fragment.getPreferenceScreen();
        if (gridToggle != null && screen != null) {
            if (list) screen.removePreference(gridToggle);
            else if (screen.findPreference(SettingsViewTogglePreference.GRID_KEY) == null) screen.addPreference(gridToggle);
            gridToggle.refresh();
        }
    }

    boolean showsRow(Object item, Section page, SettingsListAdapter adapter) {
        // The Region page's check card (#688) has nothing to say while both spoofs are off. Read
        // each time the list changes, so flipping the SIM switch brings it or takes it away.
        if (item instanceof RegionCheckPreference && !RegionCheckPreference.shows()) return false;
        if (item == chipsRow && chipsRow != null) return page != null;
        if (item == categoryGrid && categoryGrid != null) return page == null && gridShown();
        if (page == null) {
            // The grid stands in for the categories' rows and their group names.
            if (!gridShown()) return true;
            return !(item instanceof SettingsMenuPreference && sectionMenus.containsValue(item)
                    || groupLabels.contains(item));
        }
        SettingsMenuPreference menu = sectionMenus.get(page);
        if (item == menu || item == searchEntry) return true;
        return adapter != null && adapter.menuOf(item) == menu;
    }
}
