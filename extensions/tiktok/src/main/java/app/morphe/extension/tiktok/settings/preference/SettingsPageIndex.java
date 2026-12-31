/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference;

import static app.morphe.extension.tiktok.settings.preference.AboutSettingsPage.releaseVersion;
import static app.morphe.extension.tiktok.settings.preference.SettingsHomePage.sectionKey;
import static app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.FEATURE_GATE_LAB_KEY;

import android.content.Context;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;
import android.view.View;

import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.featuregatelab.FeatureGateLabRuntime;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.Hub;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.Section;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment.SettingRow;
import app.morphe.extension.tiktok.settings.preference.categories.CommentsPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.DebugPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.DownloadsPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.ExtensionPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.FeedFilterPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.FeedNavigationPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.InboxPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.InterfacePreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.PlaybackPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.PrivacyPreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.ScreenTimePreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.SharePreferenceCategory;
import app.morphe.extension.tiktok.settings.preference.categories.SimSpoofPreferenceCategory;

import java.util.ArrayList;
import java.util.List;

/** Walks detached copies of the page rows for search, presets, highlights and reports. */
@SuppressWarnings("deprecation")
final class SettingsPageIndex {
    private final TikTokPreferenceFragment fragment;

    SettingsPageIndex(TikTokPreferenceFragment fragment) {
        this.fragment = fragment;
    }

    static final class SearchResult implements app.morphe.extension.tiktok.settings.SearchMatch.Row {
        final Section section;
        final String key;
        final String title;
        final String summary;
        final String category;
        /** The setting key of one box in a checklist row, or null for a row of its own. */
        final String member;
        /** Folded once when the index is built: it never changes, and a query is typed a letter
         *  at a time over about 170 of these. */
        final String normalized;
        /** The title alone, folded the same way, so a hit there ranks above a description hit. */
        final String normalizedTitle;
        /** A plain switch, which the results flip where it stands instead of opening its page. */
        boolean flipsInPlace;
        /** The row's text without its choice labels, folded, to tell a hit on one of those apart. */
        private final String normalizedShown;

        SearchResult(Section section, String key, String title, String summary, String category) {
            this(section, key, title, summary, category, "");
        }

        /** {@code keywords} are searched but never shown: words a reader types for the row that
         *  its title and description don't use. */
        SearchResult(Section section, String key, String title, String summary, String category,
                String keywords) {
            this(section, key, title, summary, category, keywords, "");
        }

        /** {@code choices} are a choice row's options, of which its summary names only the chosen one. */
        SearchResult(Section section, String key, String title, String summary, String category,
                String keywords, String choices) {
            this(section, key, null, title, summary, category,
                    title + " " + summary + " " + category + " " + keywords, choices);
        }

        private SearchResult(Section section, String key, String member, String title,
                String summary, String category, String searched, String choices) {
            this.section = section;
            this.key = key;
            this.member = member;
            this.title = title;
            this.summary = summary;
            this.category = category;
            this.normalizedShown = normalizeSearchText(searched);
            this.normalized = choices.isEmpty() ? normalizedShown : normalizeSearchText(searched + " " + choices);
            this.normalizedTitle = normalizeSearchText(title);
        }

        /** Found by an option other than the chosen one, which only the row's dialog shows. */
        boolean foundByChoiceOnly(String query) {
            String folded = normalizeSearchText(query == null ? "" : query);
            return !folded.isEmpty() && normalized.contains(folded) && !normalizedShown.contains(folded);
        }

        /**
         * One box in a checklist row. Its second line names the row it sits in, but the row's
         * title is not searched: "hide buttons" would otherwise list all seven boxes under the
         * row that already answers it.
         */
        static SearchResult member(Section section, String key, String member, String label,
                String rowTitle, String category) {
            return member(section, key, member, label, rowTitle, category, "");
        }

        /** A box or row inside another row, also found by {@code keywords} it never shows. */
        static SearchResult member(Section section, String key, String member, String label,
                String rowTitle, String category, String keywords) {
            return new SearchResult(section, key, member, label, rowTitle, category,
                    (label + " " + category + " " + keywords).trim(), "");
        }

        String displaySummary() {
            if (summary.isEmpty()) {
                return category;
            }
            return category + " · " + summary;
        }

        @Override public String searchedText() {
            return normalized;
        }

        @Override public String titleText() {
            return normalizedTitle;
        }
    }

    /**
     * A result whose setting waits on another one (#413). Its page greys the row and says which
     * switch to turn on, and the result read as a row ready to use and said nothing of it. It's
     * greyed here the same way, yet stays a row to tap, since its page is where that switch is.
     */
    static final class WaitingResultPreference extends Preference {
        WaitingResultPreference(Context context) {
            super(context);
        }

        @Override
        protected void onBindView(View view) {
            super.onBindView(view);
            greyInside(view);
        }

        private static void greyInside(View view) {
            if (!(view instanceof android.view.ViewGroup)) return;
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                child.setEnabled(false);
                greyInside(child);
            }
        }
    }

    static List<Preference> allRows(PreferenceGroup group) {
        List<Preference> rows = new ArrayList<>();
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference row = group.getPreference(index);
            rows.add(row);
            if (row instanceof PreferenceGroup) rows.addAll(allRows((PreferenceGroup) row));
        }
        return rows;
    }

    List<SearchResult> buildSearchIndex(Context context, boolean featureGateLabInstalled) {
        List<SearchResult> results = new ArrayList<>();
        PreferenceScreen scratch = fragment.getPreferenceManager().createPreferenceScreen(context);
        for (Section section : Section.values()) {
            // Back up, Restore, Reset and Undo are added straight to their page rather than
            // through a category, so walking categories alone never saw them: searching
            // "backup" or "restore" answered "No matching settings" for four rows one page away.
            if (section == Section.BACKUP) {
                PreferenceScreen backupRows = fragment.getPreferenceManager().createPreferenceScreen(context);
                BackupAndRestorePage.addActions(fragment, backupRows);
                indexRows(results, backupRows, section, L10n.t(context, section.title));
                continue;
            }
            if (section == Section.LOOK) {
                PreferenceScreen lookRows = fragment.getPreferenceManager().createPreferenceScreen(context);
                new ColorsAndLanguagePage(fragment).addTo(context, lookRows);
                indexRows(results, lookRows, section, L10n.t(context, section.title));
                continue;
            }
            PreferenceCategory category = createCategory(context, scratch, section);
            if (category == null) {
                continue;
            }
            String categoryTitle = String.valueOf(category.getTitle());
            indexRows(results, category, section, categoryTitle);
            scratch.removePreference(category);
        }
        // The rows below sit on the home page and the About Hushfeed page, outside the section
        // categories walked above, so each is indexed by hand. Their category line names where
        // a reader finds them, the home heading or the page; it said "Settings" for all of
        // them, which is no page.
        String homeTitle = "Hushfeed";
        String about = L10n.t(context, Hub.ABOUT.title);
        // Without an explicit entry, the Lab's title and summary returned zero results on a
        // patched phone even though the row was visible.
        if (featureGateLabInstalled) {
            results.add(new SearchResult(
                    null,
                    FEATURE_GATE_LAB_KEY,
                    L10n.t(context, "Feature Gate Lab"),
                    L10n.t(context, "Advanced. Find and force the hidden switches TikTok uses "
                            + "to test features."),
                    homeTitle,
                    "override gates"
            ));
        }
        // Pause Hushfeed is what a reader asking whether a problem is Hushfeed's searches for.
        results.add(new SearchResult(
                Section.DIAGNOSTICS,
                BaseSettings.PAUSED.key,
                L10n.t(context, "Pause Hushfeed"),
                L10n.t(context, PauseAndDiagnosticsPage.PAUSE_SUMMARY),
                L10n.t(context, Section.DIAGNOSTICS.title)
        ));
        // Its summary carries the bundle version, which is what a reporter searches for.
        results.add(new SearchResult(
                null,
                MorpheTikTokAboutPreference.KEY,
                "Hushfeed",
                MorpheTikTokAboutPreference.currentSummary(context).toString(),
                about
        ));
        // Searching "build" or "patches" found nothing, and the empty state then blamed patches
        // left unticked in Morphe Manager, while the row that lists them sat on About Hushfeed.
        results.add(new SearchResult(
                null,
                BuildDetailsPreference.KEY,
                L10n.t(context, "Build details"),
                L10n.t(context, BuildDetailsPreference.SUMMARY),
                about,
                "version"
        ));
        // What's new is on About Hushfeed only until its notes are read, and so is its result.
        String releaseVersion = releaseVersion();
        if (ReleaseNotes.pending(context, releaseVersion)) {
            results.add(new SearchResult(
                    null,
                    ReleaseNotes.KEY,
                    L10n.t(context, "What's new"),
                    L10n.f(context, "Changes in Hushfeed %1$s", ReleaseNotes.rowVersion(context, releaseVersion)),
                    about,
                    "release notes changelog"
            ));
        }
        // The home page's last rows. Whoever wants to say thanks types "coffee" or "donate", and a
        // banned account is what brings a reader to the suspended card.
        results.add(new SearchResult(
                null,
                TikTokPreferenceFragment.REPORT_PROBLEM_KEY,
                L10n.t(context, "Report a problem"),
                L10n.t(context, SettingsHomePage.REPORT_SUMMARY),
                homeTitle,
                L10n.t(context, "bug issue broken crash")
        ));
        results.add(new SearchResult(
                null,
                TikTokPreferenceFragment.SUSPENDED_KEY,
                L10n.t(context, "If your account gets suspended"),
                "",
                homeTitle,
                L10n.t(context, "banned ban appeal")
        ));
        results.add(new SearchResult(
                null,
                TikTokPreferenceFragment.SUPPORT_KEY,
                L10n.t(context, "Support"),
                "",
                homeTitle,
                "Ko-fi " + L10n.t(context, "buy me a coffee donate donation")
        ));
        // Somebody looking for "licence" or "notice" is looking for exactly one thing.
        results.add(new SearchResult(
                null,
                LicensesPreference.KEY,
                LicensesPreference.title(context),
                LicensesPreference.summary(context),
                about
        ));
        return results;
    }

    /**
     * Every setting a page shows, by key, with its row's title and a choice row's labels: what a
     * preset may change and how its preview names each change (#685). A setting from a patch left
     * out has no row, so a preset never changes it out of sight. A box in a checklist row is named
     * by its own label. The pages are walked the way the search index walks them.
     */
    java.util.Map<String, SettingRow> settingRows() {
        java.util.Map<String, SettingRow> rows = new java.util.LinkedHashMap<>();
        Context context = fragment.getActivity();
        if (context == null) return rows;
        PreferenceScreen scratch = fragment.getPreferenceManager().createPreferenceScreen(context);
        for (Section section : Section.values()) {
            // Backup and restore holds actions, never a setting.
            if (section == Section.BACKUP) continue;
            String page = L10n.t(context, section.title);
            try {
                if (section == Section.LOOK) {
                    PreferenceScreen lookRows = fragment.getPreferenceManager().createPreferenceScreen(context);
                    new ColorsAndLanguagePage(fragment).addTo(context, lookRows);
                    collectSettingRows(lookRows, page, rows);
                    continue;
                }
                PreferenceCategory category = createCategory(context, scratch, section);
                if (category == null) continue;
                collectSettingRows(category, page, rows);
                scratch.removePreference(category);
            } catch (RuntimeException unreadable) {
                app.morphe.extension.shared.Logger.printException(
                        () -> "Couldn't read the rows on " + section + " for a preset", unreadable);
            }
        }
        return rows;
    }

    private static void collectSettingRows(PreferenceGroup group, String page, java.util.Map<String, SettingRow> rows) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference preference = group.getPreference(index);
            if (preference instanceof PreferenceGroup) {
                collectSettingRows((PreferenceGroup) preference, page, rows);
                continue;
            }
            if (preference instanceof SwitchListPreference) {
                for (SwitchListPreference.Item item : ((SwitchListPreference) preference).items()) {
                    if (!rows.containsKey(item.setting.key)) {
                        rows.put(item.setting.key, new SettingRow(item.label, page, null));
                    }
                }
                continue;
            }
            if (preference instanceof BottomBarEditorPreference) {
                for (Setting<?> setting : ((BottomBarEditorPreference) preference).settings()) {
                    if (!rows.containsKey(setting.key)) {
                        rows.put(setting.key, new SettingRow(preference.getTitle().toString(), page, null));
                    }
                }
                continue;
            }
            String key = preference.getKey();
            CharSequence title = preference.getTitle();
            if (key == null || title == null || title.length() == 0 || rows.containsKey(key)
                    || Setting.getSettingFromPath(key) == null) {
                continue;
            }
            java.util.Map<String, String> labels = null;
            if (preference instanceof android.preference.ListPreference) {
                CharSequence[] entries = ((android.preference.ListPreference) preference).getEntries();
                CharSequence[] values = ((android.preference.ListPreference) preference).getEntryValues();
                if (entries != null && values != null && entries.length == values.length) {
                    labels = new java.util.HashMap<>();
                    for (int choice = 0; choice < values.length; choice++) {
                        labels.put(String.valueOf(values[choice]), String.valueOf(entries[choice]));
                    }
                }
            }
            rows.put(key, new SettingRow(title.toString(), page, labels));
        }
    }

    private void indexRows(List<SearchResult> results, PreferenceGroup group, Section section,
            String categoryTitle) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference preference = group.getPreference(index);
            if (!preference.hasKey() || !preference.isSelectable()) {
                continue;
            }
            // A row greyed until its parent switch is on is still found: its page shows it with
            // the switch to turn on first, where leaving it out sent the reader to an empty
            // result that blamed patches not ticked in Morphe Manager.
            CharSequence title = preference.getTitle();
            if (title == null || title.length() == 0) {
                continue;
            }
            CharSequence summary = preference.getSummary();
            // A choice row's summary names only the chosen option, so "save the frame" found
            // nothing while Double tap was set to anything else.
            StringBuilder choices = new StringBuilder();
            if (preference instanceof android.preference.ListPreference
                    && ((android.preference.ListPreference) preference).getEntries() != null) {
                for (CharSequence choice : ((android.preference.ListPreference) preference).getEntries())
                    choices.append(choice).append(' ');
            }
            // The buttons are only named inside the editor, and the row's summary has those on the bar.
            // A row with a result of its own below isn't one of them, or it would be listed twice.
            java.util.Map<String, BottomBarEditorPreference.Place> places = java.util.Collections.emptyMap();
            if (preference instanceof BottomBarEditorPreference) {
                places = ((BottomBarEditorPreference) preference).places();
                java.util.Set<String> own = new java.util.HashSet<>();
                for (BottomBarEditorPreference.Place place : places.values()) own.add(place.title);
                for (String label : ((BottomBarEditorPreference) preference).labels()) {
                    if (!own.contains(label)) choices.append(label).append(' ');
                }
            }
            SearchResult result = new SearchResult(
                    section,
                    preference.getKey(),
                    title.toString(),
                    summary == null ? "" : summary.toString(),
                    categoryTitle,
                    searchKeywords(preference.getContext(), preference.getKey()),
                    choices.toString().trim()
            );
            result.flipsInPlace = flipsInPlace(preference);
            results.add(result);
            // The row's summary names only the boxes that are ticked, so "counts" found nothing
            // while Counts under the buttons sat unticked inside it. Every box is a result of
            // its own, in the row's place, and opening one opens the row's dialog on that box.
            if (preference instanceof SwitchListPreference) {
                for (SwitchListPreference.Item item : ((SwitchListPreference) preference).items()) {
                    results.add(SearchResult.member(section, preference.getKey(), item.setting.key,
                            item.label, title.toString(), categoryTitle));
                }
            }
            // The profile tabs picker names its tabs only inside its dialog, so "stickers" found
            // the sticker features and never the Stickers tab (#456). Each tab is a result too.
            if (preference instanceof ProfileTabChecklistPreference) {
                for (app.morphe.extension.tiktok.profile.ProfileTabs.Row tab
                        : app.morphe.extension.tiktok.profile.ProfileTabs.ROWS) {
                    results.add(SearchResult.member(section, preference.getKey(),
                            ProfileTabChecklistPreference.memberKey(tab.key),
                            L10n.t(preference.getContext(), tab.label), title.toString(), categoryTitle));
                }
            }
            // The bar's look, its tab menus and new-tab blocking moved into Modify bottom bar.
            // Each is still found by its own name, and opening one opens the editor at its row.
            for (java.util.Map.Entry<String, BottomBarEditorPreference.Place> place : places.entrySet()) {
                results.add(SearchResult.member(section, preference.getKey(), place.getKey(),
                        place.getValue().title, title.toString(), categoryTitle,
                        place.getValue().says + " " + searchKeywords(preference.getContext(), place.getKey())));
            }
        }
    }

    /**
     * Whether a found row can be flipped in the results. Only a plain switch: one with a handler
     * of its own (a locked day's refusal, Ghost mode's status line, a background job to stop) or
     * a parent switch it waits on still opens its page, where that logic lives.
     */
    static boolean flipsInPlace(Preference preference) {
        return preference.getClass() == TogglePreference.class
                && preference.getOnPreferenceChangeListener() == null
                && preference.getDependency() == null
                && Setting.getSettingFromPath(preference.getKey())
                        instanceof app.morphe.extension.shared.settings.BooleanSetting;
    }

    /** Bug report templates ask for "debug logs", and "debug" found nothing: Log diagnostics never
     *  says the word. English stays searchable beside the translation, since that's the word
     *  the templates and guides use. */
    static final String LOG_DIAGNOSTICS_KEYWORDS = "debug debugging logs logging";

    /** What people call a see-through bar. */
    static final String TRANSPARENT_BAR_KEYWORDS = "transparent navigation bar transparent bottom bar translucent bar";

    /**
     * The words people use for a feature that its row never says, by setting key: "autoplay"
     * found nothing, and "picture in picture" missed Keep watching in a small window. Title hits
     * still rank first, so an alias can't push an exact title down. A setting moved to another
     * page gets its old page's name here, so the name people remember still finds it. Each
     * alias needs a row in every l10n table.
     */
    static final java.util.Map<String, String> SEARCH_ALIASES = searchAliases();

    /**
     * The name of the patch that adds the battery governor's two rows (#828). Their descriptions
     * stopped saying "battery", so someone who remembered the patch from Morphe Manager found
     * neither switch.
     */
    static final String BATTERY_GOVERNOR_KEYWORDS = "Resource and battery governor, battery saver";

    /** What the app icon's menu is called (#717): its row says "app icon", and "launcher" found only the other one. */
    static final String LAUNCHER_KEYWORDS = "launcher shortcut, home screen shortcut";

    /** What people call the trouble Allow hardware decoding at startup fixes. */
    static final String AUDIO_SYNC_KEYWORDS = "audio delay, audio drift, out of sync, lip sync";

    private static java.util.Map<String, String> searchAliases() {
        // More than Map.of takes.
        java.util.Map<String, String> aliases = new java.util.HashMap<>();
        aliases.put(BaseSettings.DEBUG.key, LOG_DIAGNOSTICS_KEYWORDS);
        aliases.put(Settings.STOP_SEARCH_AUTOPLAY.key, "autoplay auto play");
        aliases.put(Settings.PICTURE_IN_PICTURE.key, "picture in picture PiP");
        aliases.put(Settings.HIDE_SEARCH_SUGGESTIONS.key, "search suggestions");
        aliases.put(Settings.HIDE_INBOX_TAKO.key, "AI chat");
        // Asked for as a new option by someone who had both (#776).
        // These three moved into Modify bottom bar, which is found by the same words.
        aliases.put(BottomBarEditorPreference.KEY, TRANSPARENT_BAR_KEYWORDS);
        aliases.put(Settings.SEE_THROUGH_BOTTOM_BAR.key, TRANSPARENT_BAR_KEYWORDS);
        aliases.put(Settings.PAGES_UNDER_BOTTOM_BAR.key, TRANSPARENT_BAR_KEYWORDS);
        // Asked for as transparent bottom tabs that leave the videos where they are (#793).
        aliases.put(Settings.FEED_VIDEOS_UNDER_BAR.key, TRANSPARENT_BAR_KEYWORDS);
        aliases.put(Settings.DOWNLOAD_ORIGINAL_PHOTOS.key, "save photos");
        // The save button's switch sits with the other buttons on videos, on Feed screen, and
        // people who call it the download button looked for it there in vain (#299).
        aliases.put(Settings.DOWNLOAD_BUTTON.key, "download button");
        aliases.put(Settings.STARTUP_MESSAGE.key, "dialog popup greeting");
        aliases.put(Settings.BLOCK_MOTION_SENSORS.key, BATTERY_GOVERNOR_KEYWORDS);
        aliases.put(Settings.STOP_BENCHMARK_RUNS.key, BATTERY_GOVERNOR_KEYWORDS);
        aliases.put(Settings.LAUNCHER_SAVED_COLLECTIONS.key, LAUNCHER_KEYWORDS);
        aliases.put(Settings.HIDE_LAUNCHER_SHORTCUTS.key, LAUNCHER_KEYWORDS);
        // The switch people are told to try for sound that runs behind the picture, and looked
        // for under the symptom's name.
        aliases.put(Settings.HARDWARE_DECODE.key, AUDIO_SYNC_KEYWORDS);
        return java.util.Collections.unmodifiableMap(aliases);
    }

    /** The red line under a switch TikTok can see, in English, which stays searchable beside its translation. */
    static final String TIKTOK_SEES_KEYWORDS = "TikTok can see this.";

    private static String searchKeywords(Context context, String key) {
        StringBuilder words = new StringBuilder();
        String aliases = SEARCH_ALIASES.get(key);
        if (aliases != null) words.append(aliases).append(' ').append(L10n.t(context, aliases));
        // A switch TikTok can see wears that red line on its page, never in its description, so
        // searching the line found none of them (#635).
        if (key != null && RowMarks.TIKTOK_SEES.contains(key)) {
            words.append(' ').append(TIKTOK_SEES_KEYWORDS).append(' ').append(RowMarks.line(context));
        }
        return words.toString().trim();
    }

    static String normalizeSearchText(String value) {
        return app.morphe.extension.tiktok.settings.SearchText.normalize(value);
    }

    /** Whether the bundle carries the patches behind this page. */
    static boolean isAvailable(Section section) {
        switch (section) {
            case FEED_FILTER: return FeedFilterPreferenceCategory.isAvailable();
            case FEED_NAVIGATION: return FeedNavigationPreferenceCategory.isAvailable();
            case INTERFACE: return InterfacePreferenceCategory.isAvailable();
            case PLAYBACK: return PlaybackPreferenceCategory.isAvailable();
            case SCREEN_TIME: return ScreenTimePreferenceCategory.isAvailable();
            case COMMENTS: return CommentsPreferenceCategory.isAvailable();
            case DOWNLOADS: return DownloadsPreferenceCategory.isAvailable();
            case SHARE: return SharePreferenceCategory.isAvailable();
            case INBOX: return InboxPreferenceCategory.isAvailable();
            case PRIVACY: return PrivacyPreferenceCategory.isAvailable();
            case REGION: return SimSpoofPreferenceCategory.isAvailable();
            case BEHAVIOR: return ExtensionPreferenceCategory.isAvailable();
            // Pause Hushfeed lives here, so the page is there whatever the bundle carries.
            case DIAGNOSTICS:
            case LOOK:
            case BACKUP:
            default: return true;
        }
    }

    static PreferenceCategory createCategory(
            Context context,
            PreferenceScreen screen,
            Section section
    ) {
        switch (section) {
            case FEED_FILTER:
                return new FeedFilterPreferenceCategory(context, screen);
            case FEED_NAVIGATION:
                return new FeedNavigationPreferenceCategory(context, screen);
            case INTERFACE:
                return new InterfacePreferenceCategory(context, screen);
            case COMMENTS:
                return new CommentsPreferenceCategory(context, screen);
            case DOWNLOADS:
                return new DownloadsPreferenceCategory(context, screen);
            case PLAYBACK:
                return new PlaybackPreferenceCategory(context, screen);
            case SCREEN_TIME:
                return new ScreenTimePreferenceCategory(context, screen);
            case BACKUP:
                // Its four actions are added by expandSection.
                return null;
            case INBOX:
                return new InboxPreferenceCategory(context, screen);
            case SHARE:
                return new SharePreferenceCategory(context, screen);
            case REGION:
                return new SimSpoofPreferenceCategory(context, screen);
            case PRIVACY:
                return new PrivacyPreferenceCategory(context, screen);
            case DIAGNOSTICS:
                return new DebugPreferenceCategory(context, screen);
            case BEHAVIOR:
            default:
                return new ExtensionPreferenceCategory(context, screen);
        }
    }

    /**
     * The title of every switch that's on, page by page, for a problem report. Read in English,
     * which is what the tracker is written in, whatever language the phone shows.
     */
    List<String> switchesOnInEnglish(Context context) {
        Context english = context;
        try {
            android.content.res.Configuration configuration =
                    new android.content.res.Configuration(context.getResources().getConfiguration());
            configuration.setLocale(java.util.Locale.ENGLISH);
            english = context.createConfigurationContext(configuration);
        } catch (RuntimeException unavailable) {
            // The phone's own language then: a report in German still says which switches are on.
        }
        List<String> titles = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        PreferenceScreen scratch = fragment.getPreferenceManager().createPreferenceScreen(context);
        for (Section section : Section.values()) {
            try {
                PreferenceCategory category = createCategory(english, scratch, section);
                if (category == null) continue;
                collectSwitchesOn(category, titles, seen);
                scratch.removePreference(category);
            } catch (RuntimeException unreadable) {
                app.morphe.extension.shared.Logger.printException(
                        () -> "Couldn't read the switches on " + section + " for the report", unreadable);
            }
        }
        return titles;
    }

    private static void collectSwitchesOn(PreferenceGroup group, List<String> titles,
            java.util.Set<String> seen) {
        for (int index = 0; index < group.getPreferenceCount(); index++) {
            Preference preference = group.getPreference(index);
            if (preference instanceof PreferenceGroup) {
                collectSwitchesOn((PreferenceGroup) preference, titles, seen);
                continue;
            }
            if (preference instanceof SwitchListPreference) {
                for (SwitchListPreference.Item item : ((SwitchListPreference) preference).items()) {
                    if (item.setting.savedValue() && seen.add(item.setting.key)) {
                        titles.add(preference.getTitle() + ": " + item.label);
                    }
                }
                continue;
            }
            if (!(preference instanceof android.preference.SwitchPreference) || !preference.hasKey()) continue;
            Setting<?> setting = Setting.getSettingFromPath(preference.getKey());
            if (setting instanceof app.morphe.extension.shared.settings.BooleanSetting
                    && Boolean.TRUE.equals(setting.savedValue()) && seen.add(setting.key)) {
                titles.add(String.valueOf(preference.getTitle()));
            }
        }
    }

    /**
     * Every row the settings show, with the section row it sits under, for the dots on new
     * settings (#349). A checklist row's boxes are settings of their own, each on that row.
     */
    List<NewSettingDots.Row> newSettingRows() {
        List<NewSettingDots.Row> rows = new ArrayList<>();
        for (SearchResult result : buildSearchIndex(fragment.getActivity(), FeatureGateLabRuntime.isInstalled())) {
            rows.add(new NewSettingDots.Row(
                    result.section == null ? null : sectionKey(result.section),
                    result.key,
                    result.member != null ? result.member : result.key));
        }
        return rows;
    }
}
