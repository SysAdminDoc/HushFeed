/*
 * Forked from:
 * https://github.com/ReVanced/revanced-patches/blob/377d4e15016296b45d809697f7f69bce74badd3a/extensions/tiktok/src/main/java/app/revanced/extension/tiktok/settings/preference/TikTokPreferenceFragment.java
 * Mirror, since GitHub blocks the original: https://gitlab.com/ReVanced/revanced-patches/-/blob/main/extensions/tiktok/src/main/java/app/revanced/extension/tiktok/settings/preference/TikTokPreferenceFragment.java
 */

package app.morphe.extension.tiktok.settings.preference;

import static app.morphe.extension.tiktok.settings.preference.SettingsHomePage.gridShown;
import static app.morphe.extension.tiktok.settings.preference.SettingsHomePage.settingsAsList;
import static app.morphe.extension.tiktok.settings.preference.SettingsPageIndex.allRows;
import static app.morphe.extension.tiktok.settings.preference.SettingsPageIndex.normalizeSearchText;
import static app.morphe.extension.tiktok.settings.preference.SettingsPageList.mark;
import static app.morphe.extension.tiktok.settings.preference.SettingsPageList.scrollToPreference;
import static app.morphe.extension.tiktok.settings.preference.SettingsPageList.scrollUntilLaidOut;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceScreen;
import android.provider.DocumentsContract;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ListView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.featuregatelab.FeatureGateLabFragment;
import app.morphe.extension.tiktok.featuregatelab.FeatureGateLabRuntime;
import app.morphe.extension.tiktok.foldable.FoldableSplitView;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SystemBarInsets;
import app.morphe.extension.tiktok.settings.preference.SettingsPageIndex.SearchResult;
import app.morphe.extension.tiktok.settings.preference.SettingsPageIndex.WaitingResultPreference;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings("deprecation")
public class TikTokPreferenceFragment extends TikTokPreferenceBinding {
    static final String FEATURE_GATE_LAB_KEY = "action_feature_gate_lab";
    /** A switch from a patch left unticked in the Manager is on no page and in no index, and
     *  nothing else on the screen says so (#29 looked for Fill without its patch). */
    private static final String NO_MATCHES_SUMMARY = "Try a different word or clear the search. "
            + "Switches from patches you didn't tick in Morphe Manager aren't listed.";
    private static final int REQUEST_DOWNLOAD_PATH_FOLDER = 8841;
    private static final String ARG_SECTION = "morphe_settings_section";
    private static final String ARG_HUB = "morphe_settings_hub";
    private static final String ARG_SEARCH = "morphe_settings_search";
    private static final String ARG_TARGET_KEY = "morphe_settings_target_key";
    /** A checklist row's one box: the setting key of the member search landed on. */
    private static final String ARG_TARGET_MEMBER = "morphe_settings_target_member";
    /**
     * The row a restart was pressed with at the top of the screen. The page comes back scrolled
     * to it, quietly: unlike a search result's target it isn't flashed and changes nothing else.
     */
    private static final String ARG_RETURN_ROW = "morphe_settings_return_row";
    /** Between the page and the row in a return marker: "home#hushfeed_paused". */
    private static final char ROW_MARK = '#';
    /** The page names a restart's return marker carries ({@link #pageKey}). */
    public static final String PAGE_HOME = "home";
    /** The Feature Gate Lab, which the settings screen opens over home after a restart from it. */
    public static final String PAGE_LAB = "lab";
    /** Home with Report a problem pressed on it. */
    public static final String PAGE_REPORT = "report";
    static final String REPORT_PROBLEM_KEY = "action_report_problem";
    static final String SUPPORT_KEY = "action_support_hushfeed";
    static final String SUPPORT_URL = "https://ko-fi.com/X8K126YVER";
    static final String PAGE_SEARCH = "search";
    private static final String PAGE_HUB = "hub:";
    private static final String PAGE_SECTION = "section:";
    // Volatile: a file read or write's worker looks it up to report in the page open now.
    private static volatile TikTokPreferenceFragment activeFragment;
    /**
     * In the screen while a restart is owed, off it otherwise. The list never draws it: its button
     * is pinned under the page in {@link #restartSlot}.
     */
    private RestartPendingPreference restartPending;
    /** Rows on this page whose sentence was swapped for "Restart pending.", to swap back. */
    private final java.util.Set<Preference> pendingSummaries =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    /**
     * Which folder setting the picker was opened for, by key rather than by the preference
     * itself. The picker is a separate activity, so this one is routinely destroyed behind it
     * and the object that was waiting no longer belongs to the screen that comes back.
     */
    private static String pendingDownloadPathKey;
    private static final String PENDING_DOWNLOAD_PATH_STATE = "morphe_pending_download_path";
    private static final String SEARCH_QUERY_STATE = "morphe_search_query";
    private static final String SEARCH_POSITION_STATE = "morphe_search_position";
    private static final String SEARCH_OFFSET_STATE = "morphe_search_offset";
    private static final String SEARCH_POSITION_QUERY_STATE = "morphe_search_position_query";
    private int searchPosition = -1, searchOffset;
    private String searchPositionQuery;
    private SettingsListAdapter styledAdapter;
    /**
     * Set once this page has scrolled to where it was opened for. Back to a page another one
     * opened over brings this same instance back with a new view and no saved state, which
     * looks like an arrival; the page keeps where the reader left it instead.
     */
    private boolean arrived;
    private PreferenceScreen searchScreen;
    private List<SearchResult> searchIndex;
    /** Set when a search result opens its page, where its setting may change. */
    private boolean searchIndexStale;
    private final List<Preference> searchRows = new ArrayList<>();
    /** The search the rows below the box show, trimmed. */
    private String shownSearch = "";
    private SettingsSearchInputPreference searchInput;
    private SettingsHeaderPreference masterHeader;
    /** The bar pinned above the list: the main header, once the page it heads is fully built. */
    private SettingsHeaderPreference barHeader;
    private android.widget.FrameLayout barSlot;
    private final SettingsHomePage home = new SettingsHomePage(this);
    final SettingsPageIndex pages = new SettingsPageIndex(this);
    /** The category whose page shows in place of the main page, or null on the main page. */
    private Section openPage;
    /**
     * The chips' pinned copy, over the top of the list: shown once the page's own chips, the row
     * right under Search, have scrolled away, so the chips stay in reach on a long page.
     */
    private android.widget.FrameLayout chipSlot;
    /** The page the pinned copy was built for, so a chip tap builds it again. */
    private Section pinnedChipsFor;
    /** The green Tap to apply changes button, pinned under the page while a restart is owed. */
    private android.widget.FrameLayout restartSlot;
    /** Tags the slot the restart button is pinned in, for tests. */
    static final String RESTART_SLOT_TAG = "hushfeed_restart_slot";
    /** Tags the slot the chips' pinned copy goes in, for tests. */
    static final String PINNED_CHIPS_TAG = "hushfeed_pinned_chips";
    /** Reset to defaults, at the end of the open page. */
    private Preference resetRow;
    static final String RESET_PAGE_KEY = "action_reset_page";
    static final String EXPORT_KEY = "action_export_settings";
    static final String IMPORT_KEY = "action_import_settings";
    static final String SUSPENDED_KEY = "hushfeed_suspended";
    /** TikTok's own help page for banned accounts, from its help center's list of articles. */
    static final String SUSPENDED_HELP_URL =
            "https://support.tiktok.com/en/safety-hc/account-and-user-safety/content-violations-and-bans";
    private static final String EXPANDED_STATE = "morphe_expanded_settings";
    private static final String SEARCH_ACTIVE_STATE = "morphe_inline_search_active";
    private static final String ARG_EXPANDED = "morphe_initial_expanded_settings";
    private ArrayList<String> restoredExpanded;
    private ArrayList<String> searchExpanded;
    private boolean restoringState, restoredSearch;
    /** From this width on, the categories show beside the open page (#856): a tablet, an unfolded phone. */
    static final int TWO_PANES_MIN_DP = 600;
    /** The list's and the page's shares of the width while both show. */
    static final int LIST_SHARE = 45, PAGE_SHARE = 55;
    /** Tags the categories' list beside the page, and the page's name over the pane beside it, for tests. */
    static final String LIST_PANE_TAG = "hushfeed_settings_list_pane";
    static final String PANE_TITLE_TAG = "hushfeed_pane_page_name";
    private static final String LAST_PAGE_STATE = "hushfeed_last_page";
    /**
     * Whether the categories show beside the open page now. Settled from the window's width when
     * the page is built and again on each configuration change, since TikTok's settings screen
     * takes a fold or unfold without being made again. Never by the phone's model.
     */
    private boolean twoPane;
    /** The width the panes were last settled for, in dp. */
    private int paneWidthDp;
    /** The page open last, which the pane beside the list opens on when none is open. */
    private Section lastPage;
    /** The page opened from the main page, and how far down the screen its row was. Null for none. */
    private Section leftFrom;
    private int leftTop;
    /**
     * The categories' list beside the page: a second list over the same rows, with an adapter
     * of its own only while it shows, so a phone's settings run exactly as they did.
     */
    private ListView listPane;
    private android.widget.FrameLayout listPaneFrame;
    private View paneDivider;
    private android.widget.TextView paneTitle;
    private SettingsListAdapter listPaneAdapter;
    /** Fixed, so Android puts the categories' scroll back after the screen is made again (#857). */
    static final int LIST_PANE_ID = 0x7f7f4009;
    /**
     * Whether the reader picked the page beside the list, rather than a wide screen filling the
     * pane by itself (#857). A fold keeps a picked page and shows the main page in place of the
     * other, and a recreation or restart forgets the other.
     */
    private boolean pagePicked;
    /**
     * Where the categories' list and the page's stood when the panes last changed in place
     * (#857). A list keeps its scroll by position, which only holds while the panes stay as they were.
     */
    private SettingsPageList.Place leftList, leftPage;
    /** The rows whose mark changes while a page turned beside the list waits for its rows (#857), else null. */
    private java.util.Set<Preference> turned;
    private int arrivedLists;
    private final Runnable finishTurn = this::finishTurn;

    @Override public void onCreate(Bundle state) {
        restoringState = state != null;
        if (state != null) {
            restoredExpanded = state.getStringArrayList(EXPANDED_STATE);
            restoredSearch = state.getBoolean(SEARCH_ACTIVE_STATE);
            lastPage = sectionNamed(state.getString(LAST_PAGE_STATE));
        }
        super.onCreate(state);
    }

    /**
     * Each section carries one sentence, used both as the subtitle on the home row and as the
     * caption at the top of its own page. There used to be two, and they disagreed: the
     * Downloads row promised quality and subtitles while its page said path and watermark.
     */
    enum Section {
        FEED_FILTER("Feed filter", "Choose what reaches your feed", SettingsMenuPreference.Icon.FILTER),
        FEED_NAVIGATION("Feed tabs", "Arrange your feed and bottom tabs", SettingsMenuPreference.Icon.TABS),
        INTERFACE("Feed screen", "Captions, gestures and on-screen controls", SettingsMenuPreference.Icon.LAYOUT),
        PLAYBACK("Playback", "Quality, speed and auto-advance", SettingsMenuPreference.Icon.PLAYBACK),
        SCREEN_TIME("Screen time", "Daily budgets, reminders and the hold", SettingsMenuPreference.Icon.SCREEN_TIME),
        COMMENTS("Comments", "Filters, translation and copy options", SettingsMenuPreference.Icon.COMMENTS),
        DOWNLOADS("Downloads", "Quality, files, subtitles and hand-off", SettingsMenuPreference.Icon.DOWNLOADS),
        SHARE("Share sheet", "People, shortcuts and sending controls", SettingsMenuPreference.Icon.SHARE),
        INBOX("Inbox", "Choose which rows and controls appear", SettingsMenuPreference.Icon.INBOX),
        PRIVACY("Privacy", "Tracking, device access and links", SettingsMenuPreference.Icon.PRIVACY),
        REGION("Region", "Country and network preferences", SettingsMenuPreference.Icon.REGION),
        BEHAVIOR("App", "Layout, search, profile and system", SettingsMenuPreference.Icon.BEHAVIOR),
        LOOK("Colors and language", "Theme, animated text and language", SettingsMenuPreference.Icon.PALETTE),
        DIAGNOSTICS("Pause and diagnostics", "Pause Hushfeed, logging, hook status and reports", SettingsMenuPreference.Icon.DIAGNOSTICS),
        BACKUP("Backup and restore", "Save, restore, reset and undo your settings", SettingsMenuPreference.Icon.BACKUP);

        final String title;
        final String description;
        final SettingsMenuPreference.Icon icon;

        Section(String title, String description, SettingsMenuPreference.Icon icon) {
            this.title = title;
            this.description = description;
            this.icon = icon;
        }
    }

    /**
     * The one page that isn't a section. Every section is a row on the home page (Matt,
     * 2026-10-12: at most one level below it), so the four groups that used to sit between them
     * are gone, and a restart marker naming one of those opens the home page.
     */
    enum Hub {
        ABOUT("About Hushfeed", "Version, changes and licenses");

        final String title;
        final String description;

        Hub(String title, String description) {
            this.title = title;
            this.description = description;
        }
    }

    public static void openSeenVideoHistoryPicker() {
        if (activeFragment != null && activeFragment.isAdded()) {
            ImportSeenVideoHistoryPreference.pickFile(activeFragment);
        } else {
            SettingsActionBanner.showNotice(Utils.getContext(), L10n.t(
                    "Reopen Hushfeed settings, then choose the file"));
        }
    }

    /** Import a font file, whose picker answers the page that asked. */
    public static void openImportedFontPicker(boolean emoji) {
        if (activeFragment != null && activeFragment.isAdded()) {
            ImportedFontPreference.pickFile(activeFragment, emoji);
        } else {
            SettingsActionBanner.showNotice(Utils.getContext(), L10n.t(
                    "Reopen Hushfeed settings, then choose the file"));
        }
    }

    /** Pick a badge picture (#549), whose picker answers the page that asked. */
    public static void openBadgePicturePicker() {
        if (activeFragment != null && activeFragment.isAdded()) {
            CustomBadgePreference.pickFile(activeFragment);
        } else {
            SettingsActionBanner.showNotice(Utils.getContext(), L10n.t(
                    "Reopen Hushfeed settings, then choose the file"));
        }
    }

    /** Save your likes from a TikTok data export, whose picker answers the page that asked. */
    public static void openLikesExportPicker() {
        if (activeFragment != null && activeFragment.isAdded()) {
            LikesExportPreference.pickFile(activeFragment);
        } else {
            SettingsActionBanner.showNotice(Utils.getContext(), L10n.t(
                    "Reopen Hushfeed settings, then choose the file"));
        }
    }

    /** Import creators to hide, whose picker answers the page that asked. */
    public static void openCreatorImportPicker() {
        if (activeFragment != null && activeFragment.isAdded()) {
            CreatorImportPreference.pickFile(activeFragment);
        } else {
            SettingsActionBanner.showNotice(Utils.getContext(), L10n.t(
                    "Reopen Hushfeed settings, then choose the file"));
        }
    }

    /**
     * Owes a restart for a file the next start reads rather than a setting, the way turning
     * Hushfeed back on owes one for its marker file, and says so on the page open now.
     */
    static void noteFileRestartPending(String key) {
        AbstractPreferenceFragment.restartPending.add(key);
        TikTokPreferenceFragment open = active();
        if (open != null) open.refreshRestartPending();
    }

    /** Takes back a restart {@link #noteFileRestartPending} owed, once what needed it is undone. */
    static void noteFileRestartSettled(String key) {
        AbstractPreferenceFragment.restartPending.remove(key);
        TikTokPreferenceFragment open = active();
        if (open != null) open.refreshRestartPending();
    }

    /** Save or Restore seen history, whose picker answers the page that asked. */
    public static void openSeenHistoryFilePicker(int request) {
        if (activeFragment != null && activeFragment.isAdded()) {
            SeenHistoryFilePreference.pickFile(activeFragment, request);
        } else {
            SettingsActionBanner.showNotice(Utils.getContext(), L10n.t(
                    "Reopen Hushfeed settings, then choose the file"));
        }
    }

    public static void openDownloadPathFolderPicker(DownloadPathPreference preference) {
        if (activeFragment == null) {
            app.morphe.extension.shared.Utils.showToastLong(L10n.t(
                    "No folder picker here. Type the folder in the row."));
            return;
        }

        pendingDownloadPathKey = preference.getKey();
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            activeFragment.startActivityForResult(intent, REQUEST_DOWNLOAD_PATH_FOLDER);
        } catch (ActivityNotFoundException exception) {
            pendingDownloadPathKey = null;
            app.morphe.extension.shared.Utils.showToastLong(L10n.t(
                    "No folder picker here. Type the folder in the row."));
        }
    }

    @Override
    protected void initialize() {
        final var context = getActivity();
        activeFragment = this;
        // Set again at the end. A page that fails to build shows its error rows with no bar.
        barHeader = null;

        // Nothing sets one. The framework only raises that dialog for a setting carrying a
        // userDialogMessage, and no setting in this bundle has one, so this was a translated
        // string for a screen nobody could reach. The safety net Reset and Undo do want is its
        // own item on the roadmap.
        confirmDialogTitle = null;

        // The two sentences the shared library says on this bundle's behalf. It cannot reach a
        // translation table itself, so they are handed to it once, from here, where the
        // settings screen is being built and a context is at hand.
        savedMessage = L10n.t(context, "Saved. Restart TikTok to apply this.");
        // The green button pinned under the page is the restart a switch owes. A white bar with
        // Restart now came up beside it as well, and went after a few seconds while the button
        // stayed (S22, 12-12), so the bar is only for a page that can't show the button.
        AbstractPreferenceFragment.setRestartFeedbackPresenter((feedbackContext, ignored) -> {
            TikTokPreferenceFragment open = active();
            if (open != null && open.restartButtonShown()) return;
            SettingsActionBanner.showRestart(feedbackContext,
                    RestartPendingPreference.label(feedbackContext));
        });
        PauseAndDiagnosticsPage.localize(context);

        SettingsUi.syncDarkMode(context);

        PreferenceScreen preferenceScreen = getPreferenceManager().createPreferenceScreen(context);
        setPreferenceScreen(preferenceScreen);

        openPage = null;
        pagePicked = false;
        resetRow = null;
        searchScreen = null;
        searchInput = null;
        searchRows.clear();
        pendingSummaries.clear();
        reasonSummaries.clear();
        // Before any page opens, so the open one is drawn for the layout it shows in (#856).
        paneWidthDp = FoldableSplitView.currentWidthDp(context, null);
        twoPane = !settingsAsList() && paneWidthDp >= TWO_PANES_MIN_DP;
        // The bar isn't a row: onCreateView pins it above the list, so it stays as the rows scroll.
        masterHeader = SettingsHeaderPreference.master(context, this::navigateBack, this::openSearch);
        createMasterMenu(context, preferenceScreen);
        if (settingsAsList()) home.showAsList(true);
        Bundle arguments = getArguments();
        ArrayList<String> expanded = restoringState ? restoredExpanded
                : arguments == null ? null : arguments.getStringArrayList(ARG_EXPANDED);
        restoreExpanded(expanded);
        if (!restoringState) {
            openPage(getRequestedSection());
            if (getRequestedHub() == Hub.ABOUT) home.expandAbout();
            String row = getTargetKey();
            if (row == null && arguments != null) row = arguments.getString(ARG_RETURN_ROW);
            if (row != null) expandOwner(row);
        }
        if (restoringState ? restoredSearch
                : arguments != null && arguments.getBoolean(ARG_SEARCH, false)) {
            createSearchMenu(context, preferenceScreen);
        }
        // The pane beside the list always holds a page: the one picked last, else the first.
        if (twoPane && openPage == null) {
            if (home.firstSection() == null) twoPane = false;
            else openDefaultPage();
        }
        restartPending = new RestartPendingPreference(context);
        refreshRestartPending();
        barHeader = masterHeader;
        pinBar();
        showChips();
    }

    @Override
    protected void onRestartPendingChanged() {
        refreshRestartPending();
    }

    /** The title of {@code key}'s own row in the search index, or null when no page shows it. */
    private CharSequence indexedTitle(String key) {
        if (searchIndex == null || key == null) return null;
        for (SearchResult result : searchIndex) {
            if (result.member == null && key.equals(result.key)) return result.title;
        }
        return null;
    }

    /**
     * Pins the restart row while a restart is owed and takes it away when nothing is, and lets
     * the rows that owe it say "Restart pending" in place of the sentence every restart-gated
     * row carries, so the reader can see which of their changes are still waiting.
     */
    private void refreshRestartPending() {
        PreferenceScreen screen = getPreferenceScreen();
        Context context = getActivity();
        if (screen == null || restartPending == null || context == null) return;
        boolean owed = !restartPendingKeys().isEmpty();
        boolean shown = screen.findPreference(RestartPendingPreference.KEY) != null;
        // Only touched while something is owed or shown. removePreference notifies the
        // hierarchy whether or not the row was there, which rebuilt every page's list once
        // more at open and moved twenty captures by a switch frame. While owed, the row is
        // taken out and put back so the list rebinds the count.
        if (shown) screen.removePreference(restartPending);
        if (owed) screen.addPreference(restartPending);
        showRestartButton(owed);

        String generic = L10n.t(context, TogglePreference.RESTART_SENTENCE);
        // The sentence it replaces ends in a full stop and sits inside prose ("... Restart
        // pending. If the old layout is still there, unfold again."), so this keeps one.
        String pending = L10n.t(context, "Restart pending") + ".";
        java.util.List<String> owedKeys = restartPendingKeys();
        for (Preference row : allRows(screen)) {
            if (!owedKeys.contains(row.getKey())) continue;
            CharSequence summary = row == null ? null : row.getSummary();
            if (summary == null || !summary.toString().contains(generic)) continue;
            row.setSummary(summary.toString().replace(generic, pending));
            pendingSummaries.add(row);
        }
        // A switch flipped back owes nothing, so its row says what it said before.
        for (Preference row : new java.util.ArrayList<>(pendingSummaries)) {
            if (owedKeys.contains(row.getKey())) continue;
            pendingSummaries.remove(row);
            CharSequence summary = row == null ? null : row.getSummary();
            if (summary == null || !summary.toString().contains(pending)) continue;
            row.setSummary(summary.toString().replace(pending, generic));
        }
    }

    /**
     * The green button pinned under the page while a restart is owed, gone otherwise. It was a row
     * at the top of the list, between the chips and Search, which pushed the page down, and a
     * white bar with Restart now came up beside it as well (S22, 12-07 and 12-12).
     */
    private void showRestartButton(boolean owed) {
        if (restartSlot == null || restartPending == null) return;
        restartSlot.removeAllViews();
        if (owed) {
            restartSlot.addView(restartPending.getView(null, restartSlot),
                    new android.widget.FrameLayout.LayoutParams(-1, -2));
        }
        restartSlot.setVisibility(owed ? View.VISIBLE : View.GONE);
    }

    /** Whether the green button shows under this page now, so nothing else need offer a restart. */
    boolean restartButtonShown() {
        return restartSlot != null && restartSlot.getVisibility() == View.VISIBLE && isAdded();
    }

    private void removeSearchRows() {
        for (Preference row : searchRows) {
            searchScreen.removePreference(row);
            reasonSummaries.remove(row);
            pendingSummaries.remove(row);
        }
        searchRows.clear();
    }

    private void updateSearchLongClicks() {
        ListView page = pageList();
        ListView search = searchList();
        // A held result shows its setting in place; only the list holding the results offers it.
        if (page != null) page.setLongClickable(searchScreen != null && search == page);
        if (search != null && search != page) search.setLongClickable(searchScreen != null);
    }

    /** The list a page's rows show in: the whole screen's, or the pane's beside the categories (#856). */
    private ListView pageList() {
        View view = getView();
        return view == null ? null : view.findViewById(android.R.id.list);
    }

    /** The list the main page and the search show in: the categories' beside a page, else the page list. */
    private ListView searchList() {
        return twoPanes() && listPane != null && listPaneAdapter != null ? listPane : pageList();
    }

    /** The list showing [key]'s row now; the page list when the other doesn't. */
    private ListView listShowing(String key) {
        ListView page = pageList();
        ListView other = searchList();
        if (key == null || other == null || other == page || other.getAdapter() == null) return page;
        for (int position = 0; position < other.getAdapter().getCount(); position++) {
            Object item = other.getAdapter().getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return other;
        }
        return page;
    }

    /** Whether the categories show beside the open page now, on a page that built (#856). */
    boolean twoPanes() {
        return twoPane && barHeader != null;
    }

    /** The page the pane beside the list opens on: the one picked last, else the first category. */
    private Section defaultPage() {
        return lastPage != null && home.sectionMenus.containsKey(lastPage) ? lastPage : home.firstSection();
    }

    /** Fills the pane beside the list when no page is open: the page picked last is still the reader's own. */
    private void openDefaultPage() {
        Section page = defaultPage();
        openPage(page, page != null && page == lastPage);
    }

    /** A row used on the page a wide screen opened by itself makes it the reader's own (#857). */
    private void markPagePicked() {
        if (openPage == null || pagePicked) return;
        pagePicked = true;
        lastPage = openPage;
    }

    /** The recovery page a failed build shows stands on its own, in one column (#857). */
    private boolean failedToBuild() {
        PreferenceScreen screen = getPreferenceScreen();
        return screen == null || screen.findPreference(INITIALIZATION_ERROR_KEY) != null;
    }

    private static Section sectionNamed(String name) {
        if (name == null) return null;
        try {
            return Section.valueOf(name);
        } catch (IllegalArgumentException gone) {
            return null;
        }
    }

    /**
     * How wide the list holding the categories is, in dp, for the grid's columns: its share of the
     * window beside a page, and 0 in one column, where the grid reads the screen's width as before.
     */
    int categoryListWidthDp() {
        return twoPanes() ? paneWidthDp * LIST_SHARE / 100 : 0;
    }

    /**
     * Two panes from 600 dp wide, one column below it and in the list view, settled again on every
     * configuration change (#856). The page open stays open across the change: one column shows it
     * with its chips, two show it beside the list, which opens the page open last, or the first,
     * when none is. A search open in one column covers every category, so the page waits for it.
     * A page the wide screen opened by itself, which nobody picked, gives way to the main page in
     * one column (#857).
     */
    private void applyPanes(int widthDp) {
        if (widthDp > 0) paneWidthDp = widthDp;
        boolean wanted = barHeader != null && !settingsAsList() && paneWidthDp >= TWO_PANES_MIN_DP
                && home.firstSection() != null && !failedToBuild();
        if (wanted != twoPane) {
            twoPane = wanted;
            SettingsMenuPreference open = openPage == null ? null : home.sectionMenus.get(openPage);
            if (wanted && open == null) {
                openDefaultPage();
            } else if (!wanted && openPage != null && (searchScreen != null || !pagePicked)) {
                // Ending the search comes back to a page the reader picked, as one started on it does.
                if (searchExpanded != null) {
                    searchExpanded.remove(openPage.name());
                    if (pagePicked) searchExpanded.add(openPage.name());
                }
                closePage();
            } else if (open != null) {
                styleOpenMenu(open);
            }
            showChips();
            showTitle();
        }
        layoutPanes();
        refreshShownRows();
        updateSearchLongClicks();
    }

    /** The open page's row: its page's head in one column, its row in the list beside it marked in two. */
    private void styleOpenMenu(SettingsMenuPreference menu) {
        menu.setHero(!twoPane);
        menu.setSelectable(twoPane);
        menu.setCurrent(twoPane);
    }

    /** Shows or hides the list beside the page, and gives it its adapter only while it shows. */
    private void layoutPanes() {
        boolean panes = twoPanes();
        if (listPaneFrame != null) {
            int visibility = panes ? View.VISIBLE : View.GONE;
            listPaneFrame.setVisibility(visibility);
            paneDivider.setVisibility(visibility);
            paneTitle.setVisibility(visibility);
        }
        if (panes && listPane != null && listPaneAdapter == null && styledAdapter != null) {
            listPaneAdapter = new SettingsListAdapter(styledAdapter.getWrappedAdapter(), searchRows);
            listPaneAdapter.setCardBreaks(item -> home.startsCard(item, resetRow));
            listPaneAdapter.setShown(this::shownInList);
            listPane.setAdapter(listPaneAdapter);
        } else if (!panes && listPaneAdapter != null) {
            if (listPane != null) listPane.setAdapter(null);
            listPaneAdapter.dispose();
            listPaneAdapter = null;
        }
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        Activity activity = getActivity();
        if (activity == null || !isAdded()) return;
        applyPanesInPlace(FoldableSplitView.currentWidthDp(activity, newConfig));
    }

    /** {@link #applyPanes} on the screen showing now, with each list kept at the row it was on (#857). */
    private void applyPanesInPlace(int widthDp) {
        boolean before = twoPanes();
        if (getView() != null) rememberPlaces();
        applyPanes(widthDp);
        if (twoPanes() != before) restorePlaces();
    }

    /**
     * A fold or unfold while another screen was in front of this one reaches it here, when the
     * window's width now asks for the other layout (#857).
     */
    private void followWindowWidth() {
        Activity activity = getActivity();
        if (activity == null || styledAdapter == null || getView() == null) return;
        int width = FoldableSplitView.currentWidthDp(activity, null);
        if (width > 0 && (width >= TWO_PANES_MIN_DP) != (paneWidthDp >= TWO_PANES_MIN_DP)) {
            applyPanesInPlace(width);
        }
    }

    /** Where each list stands now, for {@link #restorePlaces}. */
    private void rememberPlaces() {
        ListView page = pageList();
        if (page == null) return;
        boolean two = twoPanes();
        SettingsPageList.Place here = SettingsPageList.place(page);
        boolean pageShows = two || openPage != null;
        leftPage = pageShows ? here : null;
        leftList = two ? SettingsPageList.place(listPane) : pageShows ? null : here;
    }

    /**
     * Puts each list back at the row it stood on, once the panes changed around them: the main
     * page's place goes to whichever list shows the main page now, the page's to the page's.
     */
    private void restorePlaces() {
        boolean two = twoPanes();
        if (two || openPage == null) SettingsPageList.restore(two ? listPane : pageList(), leftList);
        if (openPage != null) SettingsPageList.restore(pageList(), leftPage);
        if (leftList == null) revealCurrent();
    }

    /** Brings the open category's row, or the grid holding it, into sight beside its page (#857). */
    private void revealCurrent() {
        SettingsMenuPreference menu = openPage == null ? null : home.sectionMenus.get(openPage);
        ListView list = listPane;
        if (!twoPanes() || menu == null || list == null || listPaneAdapter == null) return;
        SettingsPageList.reveal(list, gridShown() ? CategoryGrid.KEY : menu.getKey());
    }

    /**
     * Beside the list a search result's switch and the open page's own row of the same setting
     * show at once, and the change handler updates only the one it finds first, so both follow
     * the setting (#857).
     */
    @Override protected void updateUIAvailability() {
        super.updateUIAvailability();
        if (!twoPanes() || searchScreen == null) return;
        updateUIToSettingValues();
        searchIndexStale = true;
    }

    private static java.util.List<String> restartPendingKeys() {
        synchronized (AbstractPreferenceFragment.restartPending) {
            return new java.util.ArrayList<>(AbstractPreferenceFragment.restartPending);
        }
    }

    /**
     * The list under a bar that stays put, with the chips' pinned copy laid over the list's top
     * and the green restart button pinned under it.
     */
    @Override
    public View onCreateView(android.view.LayoutInflater inflater, android.view.ViewGroup container,
                             Bundle savedInstanceState) {
        View rows = super.onCreateView(inflater, container, savedInstanceState);
        Context context = inflater.getContext();
        // A page that failed after the wide screen opened its first page shows the recovery rows
        // alone, in one column, whatever was open (#857).
        if (failedToBuild()) {
            twoPane = false;
            openPage = null;
        }
        android.widget.LinearLayout page = new android.widget.LinearLayout(context);
        page.setOrientation(android.widget.LinearLayout.VERTICAL);
        barSlot = new android.widget.FrameLayout(context);
        page.addView(barSlot, new android.widget.LinearLayout.LayoutParams(-1, -2));
        // Under the bar, the categories' list beside the page on a wide screen (#856), then the
        // page's own column. In one column the list is gone and the page's column takes the width.
        android.widget.LinearLayout panes = new android.widget.LinearLayout(context);
        panes.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        page.addView(panes, new android.widget.LinearLayout.LayoutParams(-1, 0, 1f));
        listPane = new ListView(context);
        listPane.setTag(LIST_PANE_TAG);
        listPane.setId(LIST_PANE_ID);
        Activity activity = getActivity();
        if (activity != null) SettingsPageList.styleList(activity, listPane);
        listenForTaps(listPane);
        SettingsPageList.enableSearchLongClick(listPane);
        listPaneFrame = new android.widget.FrameLayout(context);
        listPaneFrame.addView(listPane, new android.widget.FrameLayout.LayoutParams(-1, -1));
        panes.addView(listPaneFrame, new android.widget.LinearLayout.LayoutParams(0, -1, LIST_SHARE));
        paneDivider = new View(context);
        paneDivider.setBackgroundColor(ScreenColors.current().divider);
        panes.addView(paneDivider, new android.widget.LinearLayout.LayoutParams(
                Math.max(1, SettingsUi.dp(context, 1) / 2), -1));
        android.widget.LinearLayout column = new android.widget.LinearLayout(context);
        column.setOrientation(android.widget.LinearLayout.VERTICAL);
        panes.addView(column, new android.widget.LinearLayout.LayoutParams(0, -1, PAGE_SHARE));
        paneTitle = paneTitle(context);
        column.addView(paneTitle, new android.widget.LinearLayout.LayoutParams(-1, -2));
        // Over the list rather than above it, so the copy coming and going never moves the rows.
        android.widget.FrameLayout stack = new android.widget.FrameLayout(context);
        stack.addView(rows, new android.widget.FrameLayout.LayoutParams(-1, -1));
        chipSlot = new android.widget.FrameLayout(context);
        chipSlot.setTag(PINNED_CHIPS_TAG);
        stack.addView(chipSlot, new android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.TOP));
        column.addView(stack, new android.widget.LinearLayout.LayoutParams(-1, 0, 1f));
        restartSlot = new android.widget.FrameLayout(context);
        restartSlot.setTag(RESTART_SLOT_TAG);
        restartSlot.setBackgroundColor(SettingsUi.background());
        restartSlot.setVisibility(View.GONE);
        // Above the gesture bar: the page around it runs on underneath, the button doesn't. Under
        // both panes on a wide screen, since a restart applies every page's changes.
        SystemBarInsets.padUnderBottomBar(restartSlot, 0);
        page.addView(restartSlot, new android.widget.LinearLayout.LayoutParams(-1, -2));
        layoutPanes();
        pinBar();
        showChips();
        PreferenceScreen screen = getPreferenceScreen();
        showRestartButton(screen != null && screen.findPreference(RestartPendingPreference.KEY) != null);
        return page;
    }

    /** The open page's name over the pane beside the list, in the bar's type, since the bar names Hushfeed there. */
    private static android.widget.TextView paneTitle(Context context) {
        android.widget.TextView title = new android.widget.TextView(context);
        title.setTag(PANE_TITLE_TAG);
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, SettingsHeader.NAME_SP);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        title.setTextColor(SettingsUi.textPrimary());
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        title.setMinHeight(SettingsUi.dp(context, 48));
        title.setPaddingRelative(SettingsUi.dp(context, ScreenColors.LABEL_SIDE_DP), 0,
                SettingsUi.dp(context, 16), 0);
        title.setBackgroundColor(SettingsUi.background());
        SettingsUi.markHeading(title);
        title.setVisibility(View.GONE);
        return title;
    }

    /**
     * A tap on a row goes on to the screen with the row's place in the platform's own list, which
     * each list here filters: the page's, and the categories' beside it (#856).
     */
    private void listenForTaps(ListView list) {
        list.setOnItemClickListener((parent, row, position, id) -> {
            PreferenceScreen screen = getPreferenceScreen();
            SettingsListAdapter adapter = parent == listPane ? listPaneAdapter : styledAdapter;
            if (screen == null || adapter == null) return;
            // A row used on the page a wide screen opened by itself makes it the reader's own (#857).
            if (parent != listPane && twoPanes()) markPagePicked();
            int headers = ((ListView) parent).getHeaderViewsCount();
            screen.onItemClick(parent, row, adapter.rootPosition(position - headers) + headers, id);
        });
    }

    /** Puts the main header's bar in its slot, again if the page was built anew under it. */
    private void pinBar() {
        if (barSlot == null) return;
        barSlot.removeAllViews();
        if (barHeader == null) return;
        barSlot.addView(barHeader.getView(null, barSlot), new android.widget.FrameLayout.LayoutParams(-1, -2));
        showTitle();
    }

    /**
     * The bar's title: Search settings while the search is open, else the page's name on a
     * category's page, else Hushfeed's logo and name (HushGram's SettingsListCore.showTitle, the
     * 2026-12-28 redesign: the page used to name itself beside its tile under the chips).
     */
    private void showTitle() {
        if (barHeader == null) return;
        SettingsMenuPreference page = openPage == null ? null : home.sectionMenus.get(openPage);
        // Beside the list (#856) the bar heads the list, as on the main page, and the page's own
        // name heads its pane.
        boolean panes = twoPanes();
        barHeader.showTitle(searchScreen != null ? L10n.t(getActivity(), "Search settings") : null,
                page == null || panes ? null : page.getTitle());
        if (paneTitle != null) {
            CharSequence name = page == null ? null : page.getTitle();
            if (!android.text.TextUtils.equals(paneTitle.getText(), name)) paneTitle.setText(name);
        }
    }

    /**
     * The chips' pinned copy over the list's top, once the page's own chips have scrolled up out
     * of sight, and nothing while they show or on the main page.
     */
    private void showPinnedChips() {
        if (chipSlot == null) return;
        Context context = getActivity();
        View view = getView();
        ListView list = view == null ? null : view.findViewById(android.R.id.list);
        boolean pin = false;
        if (openPage != null && list != null && home.chipsRow != null && list.getAdapter() != null) {
            int at = -1;
            for (int position = 0; position < list.getAdapter().getCount(); position++) {
                if (list.getAdapter().getItem(position) == home.chipsRow) {
                    at = position;
                    break;
                }
            }
            int first = list.getFirstVisiblePosition();
            View top = list.getChildAt(0);
            pin = at >= 0 && (at < first || at == first && top != null && top.getTop() < list.getPaddingTop());
        }
        boolean show = pin && context != null;
        boolean shown = chipSlot.getChildCount() > 0;
        if (show ? shown && pinnedChipsFor == openPage : !shown) return;
        // The list calls this from inside a layout too, after the slot was measured. Chips added
        // then stay 0 px high until something else lays the page out, so they wait for its end.
        if (chipSlot.isInLayout()) {
            chipSlot.post(this::showPinnedChips);
            return;
        }
        chipSlot.removeAllViews();
        pinnedChipsFor = show ? openPage : null;
        if (show) {
            chipSlot.addView(CategoryStrip.build(context, home.chips(context, openPage), true),
                    new android.widget.FrameLayout.LayoutParams(-1, -2));
        }
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        ListView list = view.findViewById(android.R.id.list);
        if (list != null) {
            // A layout calls this too, so the pinned chips come and go as the page's own ones do.
            list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
                @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {
                }

                @Override public void onScroll(android.widget.AbsListView view, int first, int count, int total) {
                    showPinnedChips();
                }
            });
            SettingsPageList.styleList(getActivity(), list);
        }
        Activity activity = getActivity();
        if (activity != null) SettingsPageList.styleWindow(activity, view);
    }

    @SuppressWarnings("deprecation")
    @Override public android.animation.Animator onCreateAnimator(
            int transit, boolean enter, int nextAnim) {
        if ((transit == 0 && nextAnim == 0) || getActivity() == null) {
            return super.onCreateAnimator(transit, enter, nextAnim);
        }
        return SettingsPageList.transition(getActivity(), transit, enter);
    }

    @Override public void onSaveInstanceState(Bundle outState) {
        outState.putStringArrayList(EXPANDED_STATE, openGroups());
        outState.putBoolean(SEARCH_ACTIVE_STATE, searchScreen != null);
        if (lastPage != null) outState.putString(LAST_PAGE_STATE, lastPage.name());
        super.onSaveInstanceState(outState);
        rememberSearchPosition();
        outState.putInt(SEARCH_POSITION_STATE, searchPosition);
        outState.putInt(SEARCH_OFFSET_STATE, searchOffset);
        outState.putString(SEARCH_POSITION_QUERY_STATE, searchPositionQuery);
        ImportSeenVideoHistoryPreference.savePickerState(outState);
        SeenHistoryFilePreference.savePickerState(outState);
        outState.putString(PENDING_DOWNLOAD_PATH_STATE, pendingDownloadPathKey);
        if (searchInput != null) {
            String query = searchInput.getQuery();
            if (!query.isEmpty()) outState.putString(SEARCH_QUERY_STATE, query);
        }
    }

    @Override public void onActivityCreated(Bundle state) {
        super.onActivityCreated(state);
        ImportSeenVideoHistoryPreference.restorePickerState(state);
        SeenHistoryFilePreference.restorePickerState(state);
        if (pendingDownloadPathKey == null && state != null) {
            pendingDownloadPathKey = state.getString(PENDING_DOWNLOAD_PATH_STATE);
        }
        if (state != null && searchInput != null) {
            searchPosition = state.getInt(SEARCH_POSITION_STATE, -1);
            searchOffset = state.getInt(SEARCH_OFFSET_STATE);
            searchPositionQuery = state.getString(SEARCH_POSITION_QUERY_STATE);
            String savedQuery = state.getString(SEARCH_QUERY_STATE);
            if (savedQuery != null && !savedQuery.isEmpty()) {
                searchInput.setQuery(savedQuery);
                updateSearchResults(savedQuery);
            }
        }
        // Before the rows bind, so the first frame already has its dots.
        if (getActivity() != null) NewSettingDots.start(getActivity(), pages::newSettingRows);
        ListView list = getView().findViewById(android.R.id.list);
        if (list != null && list.getAdapter() != null) {
            styledAdapter = new SettingsListAdapter(list.getAdapter(), searchRows);
            styledAdapter.setCardBreaks(item -> home.startsCard(item, resetRow));
            styledAdapter.setShown(this::shownOnPage);
            list.setAdapter(styledAdapter);
            // The platform reads a tap's row from its own list, which an open page filters, so
            // each tap goes on with the row's place in that list.
            listenForTaps(list);
            SettingsPageList.enableSearchLongClick(list);
            boolean returning = arrived;
            // The window may have changed width while another page covered this one (#856).
            Activity activity = getActivity();
            applyPanes(activity == null ? 0 : FoldableSplitView.currentWidthDp(activity, null));
            // A link or a search hit can open a category far down the list (#857).
            if (state == null && !returning) revealCurrent();
            restoreSearchPosition(searchList());
            String targetKey = getTargetKey();
            String returnRow = getArguments() == null ? null : getArguments().getString(ARG_RETURN_ROW);
            arrived = true;
            if (!returning && targetKey == null && returnRow != null && state == null) {
                // Only on arrival: a recreated page keeps the scroll the list saved for it.
                ListView rowList = listShowing(returnRow);
                scrollToPreference(rowList, returnRow, false);
                rowList.post(() -> scrollToPreference(rowList, returnRow, false));
            }
            if (!returning && targetKey != null && state == null) {
                ListView targetList = listShowing(targetKey);
                scrollToPreference(targetList, targetKey, false);
                targetList.post(() -> {
                    if (!isAdded() || getView() == null) return;
                    if (findPreference(targetKey) == null) {
                        SettingsActionBanner.showNotice(getActivity(), L10n.t(getActivity(),
                                "This setting isn't available. Search for another setting."));
                    } else scrollToPreference(targetList, targetKey);
                });
                // Only on arrival. A recreated page brings back the dialog it had open, with the
                // boxes as they were, and one closed before the recreation stays closed.
                String member = getArguments().getString(ARG_TARGET_MEMBER);
                Preference row = findPreference(targetKey);
                if (state == null && member != null && row instanceof SwitchListPreference) {
                    list.post(() -> {
                        if (isAdded()) ((SwitchListPreference) row).showChoicesAt(member);
                    });
                } else if (state == null && member != null && row instanceof ProfileTabChecklistPreference) {
                    list.post(() -> {
                        if (isAdded()) ((ProfileTabChecklistPreference) row).showRowsAt(member);
                    });
                } else if (state == null && member != null && row instanceof BottomBarEditorPreference) {
                    list.post(() -> {
                        if (isAdded()) ((BottomBarEditorPreference) row).openAt(member);
                    });
                }
            }
        }
    }

    @Override public void onDestroyView() {
        // The search page raises the keyboard for its field, and popping the page left it up
        // over whatever page came next until Back was pressed once more. The system Back closes
        // it because the field still has focus; taking it down with the view covers the header's
        // Back and a tapped result alike, since both replace this view.
        rememberSearchPosition();
        hideKeyboard();
        turned = null;
        budgetTicks.removeCallbacks(finishTurn);
        if (styledAdapter != null) {
            styledAdapter.dispose();
            styledAdapter = null;
        }
        if (listPaneAdapter != null) {
            listPaneAdapter.dispose();
            listPaneAdapter = null;
        }
        listPane = null;
        listPaneFrame = null;
        paneDivider = null;
        paneTitle = null;
        // A page another one opened over (a section, the Lab) stays on the back stack with no
        // view, and these held its whole old view tree there until it came back. The rows are
        // the screen's and stay; the next onCreateView builds the slots and the bar's title again.
        barSlot = null;
        chipSlot = null;
        restartSlot = null;
        if (masterHeader != null) masterHeader.forgetViews();
        super.onDestroyView();
    }

    private void rememberSearchPosition() {
        ListView list = searchList();
        if (searchInput == null || list == null || list.getChildCount() == 0) return;
        searchPosition = list.getFirstVisiblePosition();
        searchOffset = list.getChildAt(0).getTop() - list.getPaddingTop();
        searchPositionQuery = searchInput.getQuery();
    }

    private void restoreSearchPosition(ListView list) {
        int position = searchPosition, offset = searchOffset;
        String query = searchPositionQuery;
        if (list == null || position < 0 || query == null) return;
        searchPosition = -1;
        list.post(() -> {
            if (getView() != null && searchList() == list
                    && searchInput != null && query.equals(searchInput.getQuery()) && list.getCount() > 0)
                list.setSelectionFromTop(Math.min(position, list.getCount() - 1), offset);
        });
    }

    private Section getRequestedSection() {
        Bundle arguments = getArguments();
        if (arguments == null) {
            return null;
        }
        String name = arguments.getString(ARG_SECTION);
        if (name == null) {
            return null;
        }
        try {
            return Section.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private boolean isSearchRequested() {
        return searchScreen != null;
    }

    private Hub getRequestedHub() {
        Bundle arguments = getArguments();
        String name = arguments == null ? null : arguments.getString(ARG_HUB);
        if (name == null) return null;
        try {
            return Hub.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** Sections stay on this screen; home() accepts old section-page markers too. */
    String pageKey() {
        return isSearchRequested() ? PAGE_SEARCH : PAGE_HOME;
    }

    /**
     * What's open, for a recreation or a restart to open again: the folds open now, or the ones a
     * search will put back. Beside the list a search leaves the page open, and a result can open
     * another, so the page named is the one showing (#856). A page the wide screen opened by
     * itself is left out, so the next start fills the pane the way it would (#857).
     */
    private ArrayList<String> openGroups() {
        String unpicked = twoPane && openPage != null && !pagePicked ? openPage.name() : null;
        if (searchExpanded == null) {
            ArrayList<String> groups = home.expandedGroups();
            if (unpicked != null) groups.remove(unpicked);
            return groups;
        }
        ArrayList<String> groups = new ArrayList<>();
        for (String name : searchExpanded) {
            if (!twoPane || sectionNamed(name) == null) groups.add(name);
        }
        if (twoPane && openPage != null && unpicked == null) groups.add(openPage.name());
        return groups;
    }

    String returnMarker() {
        ArrayList<String> expanded = openGroups();
        String page = pageKey();
        if (!expanded.isEmpty()) page += ":" + android.text.TextUtils.join(",", expanded);
        String row = rowInView();
        return row == null ? page : page + ROW_MARK + row;
    }

    /** The first row whole on screen, or null while the page is at its top. */
    private String rowInView() {
        View view = getView();
        ListView list = view == null ? null : view.findViewById(android.R.id.list);
        if (list == null || list.getAdapter() == null || list.getFirstVisiblePosition() == 0) return null;
        int first = list.getFirstVisiblePosition();
        for (int index = 0; index < list.getChildCount(); index++) {
            Object item = list.getAdapter().getItem(first + index);
            if (list.getChildAt(index).getTop() < 0 || !(item instanceof Preference)) continue;
            String key = ((Preference) item).getKey();
            if (key != null && !key.isEmpty() && key.indexOf(ROW_MARK) < 0) return key;
        }
        return null;
    }

    /** Restores current inline markers and older section-page links on the main screen. */
    public static TikTokPreferenceFragment home(String marker) {
        TikTokPreferenceFragment home = new TikTokPreferenceFragment();
        Bundle arguments = new Bundle();
        if (marker != null) {
            int mark = marker.indexOf(ROW_MARK);
            String page = mark < 0 ? marker : marker.substring(0, mark);
            if (mark >= 0 && mark < marker.length() - 1)
                arguments.putString(ARG_RETURN_ROW, marker.substring(mark + 1));
            if (page.equals(PAGE_SEARCH) || page.startsWith(PAGE_SEARCH + ":"))
                arguments.putBoolean(ARG_SEARCH, true);
            if (page.startsWith(PAGE_SECTION)) {
                arguments.putString(ARG_SECTION, page.substring(PAGE_SECTION.length()));
            } else if (page.equals(PAGE_HUB + Hub.ABOUT.name())) {
                arguments.putString(ARG_HUB, Hub.ABOUT.name());
            } else if (page.startsWith(PAGE_HOME + ":") || page.startsWith(PAGE_SEARCH + ":")) {
                arguments.putStringArrayList(ARG_EXPANDED,
                        new ArrayList<>(java.util.Arrays.asList(
                                page.substring(page.indexOf(':') + 1).split(","))));
            }
        }
        if (!arguments.isEmpty()) home.setArguments(arguments);
        return home;
    }

    /** Legacy callers resolve a page marker to a configured main screen. */
    public static TikTokPreferenceFragment forPage(String page) {
        if (page == null || page.equals(PAGE_HOME) || page.startsWith(PAGE_HOME + "#")) return null;
        String name = page.split("#", 2)[0];
        if (name.equals(PAGE_SEARCH) || name.startsWith(PAGE_SEARCH + ":")
                || name.startsWith(PAGE_HOME + ":") || name.equals(PAGE_HUB + Hub.ABOUT.name()))
            return home(page);
        if (name.startsWith(PAGE_SECTION)) {
            try {
                Section.valueOf(name.substring(PAGE_SECTION.length()));
                return home(page);
            } catch (IllegalArgumentException gone) {
                return null;
            }
        }
        return null;
    }

    private String getTargetKey() {
        Bundle arguments = getArguments();
        if (arguments == null) {
            return null;
        }
        String key = arguments.getString(ARG_TARGET_KEY);
        return key == null || key.isEmpty() ? null : key;
    }

    private void createSearchMenu(Context context, PreferenceScreen screen) {
        if (searchScreen != null) return;
        // The results show over every category, and ending the search goes back to the page it
        // started on, as HushGram's does. Beside the list (#856) they take the list's place and
        // the page stays open beside them.
        Section from = openPage;
        if (!twoPane) closePage();
        // The list view's pages are fixed open, so they fold first like every other page does.
        if (settingsAsList()) home.showAsList(false);
        searchExpanded = home.expandedGroups();
        if (from != null && !searchExpanded.contains(from.name())) searchExpanded.add(from.name());
        SettingsMenuPreference stays = twoPane && openPage != null ? home.sectionMenus.get(openPage) : null;
        for (SettingsMenuPreference menu : home.sectionMenus.values()) {
            if (menu != stays) menu.setExpanded(false);
        }
        if (home.aboutMenu != null) home.aboutMenu.setExpanded(false);
        searchScreen = screen;
        home.hideSearchControls(screen);
        searchInput = new SettingsSearchInputPreference(context, this::updateSearchResults);
        searchInput.setKey("action_search_settings");
        searchInput.setOrder(-900);
        screen.addPreference(searchInput);
        searchIndex = buildSearchIndex(context, FeatureGateLabRuntime.isInstalled());
        updateSearchResults("");
        updateSearchLongClicks();
    }

    private void updateSearchResults(String query) {
        if (searchScreen == null) {
            return;
        }
        removeSearchRows();
        // Beside the list a result's page opens next to the results, with no pause to read them
        // again on the way back, so the next search reads them first (#856).
        if (searchIndexStale && twoPanes()) {
            searchIndexStale = false;
            searchIndex = buildSearchIndex(getActivity(), FeatureGateLabRuntime.isInstalled());
        }

        // Folding happens before the empty check: a query of nothing but accent marks is not
        // empty as typed but folds away to nothing, and every setting contains "".
        String typed = query == null ? "" : query.trim();
        shownSearch = typed;
        showTitle();
        String normalizedQuery = normalizeSearchText(typed);
        if (normalizedQuery.isEmpty()) {
            if (typed.isEmpty()) {
                if (searchInput != null) searchInput.hideResultCount();
                if (!addRecentSearches()) {
                    addSearchState("Start typing", "Search by name, description or category.");
                }
            } else {
                // "???" folds to nothing as well. Start typing, under a box with text in it,
                // read as if the search had ignored it.
                if (searchInput != null) searchInput.showResultCount(0);
                addSearchState("No matching settings", NO_MATCHES_SUMMARY);
            }
            return;
        }

        // Whole-word hits first, title hits ahead of description hits: SearchMatch has the why.
        List<SearchResult> matches = app.morphe.extension.tiktok.settings.SearchMatch.rank(searchIndex, typed);
        if (searchInput != null) searchInput.showResultCount(matches.size());
        if (matches.isEmpty()) {
            addSearchState("No matching settings", NO_MATCHES_SUMMARY);
            return;
        }

        int order = -700;
        java.util.Set<String> flipped = new java.util.HashSet<>();
        for (SearchResult result : matches) {
            // A plain switch is flipped right here, the way it is on its page, and the page's
            // change handling does the rest: the restart row, availability, the saved value.
            // One row per setting, so two pages binding the same switch can't disagree.
            Setting<?> setting = result.flipsInPlace ? Setting.getSettingFromPath(result.key) : null;
            if (setting instanceof app.morphe.extension.shared.settings.BooleanSetting
                    && setting.isAvailable() && flipped.add(setting.key)) {
                SearchTogglePreference toggle = new SearchTogglePreference(getActivity(), result.title,
                        result.displaySummary(), (app.morphe.extension.shared.settings.BooleanSetting) setting, typed, () -> {
                            searchIndexStale = true;
                            openSection(result.section, result.key, null);
                        });
                toggle.setOrder(order++);
                mark(toggle, resultIcon(result));
                searchRows.add(toggle);
                searchScreen.addPreference(toggle);
                continue;
            }
            // A row its parent holds back reads as its page shows it: greyed, with the switch to
            // turn on first (#413).
            Setting<?> own = result.member == null ? Setting.getSettingFromPath(result.key) : null;
            String note = own == null || own.isAvailable() ? null
                    : waitingNote(getActivity(), own, this::indexedTitle);
            Preference row = note == null ? new Preference(getActivity())
                    : new WaitingResultPreference(getActivity());
            row.setTitle(result.title);
            String summary = result.displaySummary();
            if (note != null && !summary.endsWith(note)) {
                boolean ownLine = summary.contains("\n")
                        || !(own instanceof app.morphe.extension.shared.settings.BooleanSetting);
                summary = summary.isEmpty() ? note : summary + (ownLine ? "\n" : " ") + note;
            }
            row.setSummary(summary);
            row.setOrder(order++);
            mark(row, resultIcon(result));
            row.setOnPreferenceClickListener(preference -> {
                app.morphe.extension.tiktok.settings.SettingsSearchHistory.add(typed);
                // A result's page can change what the rows show, so they read again on the way back.
                // A dialog or a link can't, and a plain pause (the screen going off) leaves them be.
                searchIndexStale = !LicensesPreference.KEY.equals(result.key)
                        && !MorpheTikTokAboutPreference.KEY.equals(result.key)
                        && !SUPPORT_KEY.equals(result.key)
                        && !REPORT_PROBLEM_KEY.equals(result.key);
                if (FEATURE_GATE_LAB_KEY.equals(result.key)) {
                    FeatureGateLabFragment.open(getActivity());
                } else if (LicensesPreference.KEY.equals(result.key)) {
                    LicensesPreference.show(getActivity());
                } else if (MorpheTikTokAboutPreference.KEY.equals(result.key)) {
                    Utils.openLink(MorpheTikTokAboutPreference.SOURCE_URL);
                } else if (SUPPORT_KEY.equals(result.key)) {
                    SettingsHomePage.openWebPage(getActivity(), SUPPORT_URL);
                } else if (REPORT_PROBLEM_KEY.equals(result.key)) {
                    home.reportProblem();
                } else if (SUSPENDED_KEY.equals(result.key)) {
                    openSuspended();
                } else if (BuildDetailsPreference.KEY.equals(result.key)
                        || ReleaseNotes.KEY.equals(result.key)) {
                    openHub(Hub.ABOUT, result.key);
                } else if (result.foundByChoiceOnly(typed)) {
                    openChoices(result.section, result.key);
                } else {
                    openSection(result.section, result.key, result.member);
                }
                return true;
            });
            searchRows.add(row);
            searchScreen.addPreference(row);
        }
    }

    /**
     * Recent searches under the empty box, with a row that forgets them all (#232, after
     * OmerKurdi79's version). False when there are none, for Start typing to show instead.
     */
    private boolean addRecentSearches() {
        List<String> recent = app.morphe.extension.tiktok.settings.SettingsSearchHistory.recent();
        if (recent.isEmpty()) return false;
        Context context = getActivity();
        int order = -700;
        Preference heading = new SectionHeadingPreference(context, "Recent searches");
        heading.setOrder(order++);
        searchRows.add(heading);
        searchScreen.addPreference(heading);
        for (String item : recent) {
            RecentSearchPreference row = new RecentSearchPreference(context, item,
                    picked -> {
                        // A bound box searches through its own text watcher; one not yet bound doesn't.
                        if (searchInput != null) searchInput.setQuery(picked);
                        if (!picked.equals(shownSearch)) updateSearchResults(picked);
                    },
                    forgotten -> {
                        app.morphe.extension.tiktok.settings.SettingsSearchHistory.remove(forgotten);
                        updateSearchResults("");
                    });
            row.setOrder(order++);
            mark(row, SettingsIcons.SEARCH);
            searchRows.add(row);
            searchScreen.addPreference(row);
        }
        Preference clear = new ClearSearchHistoryRow(context);
        clear.setTitle(L10n.t(context, "Clear search history"));
        clear.setOrder(order);
        mark(clear, SettingsIcons.DELETE);
        clear.setOnPreferenceClickListener(preference -> {
            app.morphe.extension.tiktok.settings.SettingsSearchHistory.clear();
            updateSearchResults("");
            return true;
        });
        searchRows.add(clear);
        searchScreen.addPreference(clear);
        return true;
    }

    /** Forgets the recent searches where it stands, so it goes without the chevron. */
    private static final class ClearSearchHistoryRow extends Preference
            implements app.morphe.extension.shared.settings.preference.ImmediateAction {
        ClearSearchHistoryRow(Context context) {
            super(context);
        }

        @Override public boolean actsOnTap() {
            return true;
        }
    }

    private void addSearchState(String title, String summary) {
        Preference state = new Preference(getActivity());
        state.setTitle(L10n.t(getActivity(), title));
        state.setSummary(L10n.t(getActivity(), summary));
        state.setSelectable(false);
        state.setOrder(-700);
        mark(state, SettingsIcons.SEARCH);
        searchRows.add(state);
        searchScreen.addPreference(state);
    }

    /** A result's icon: one its key's words call for, or its section's. */
    private static String resultIcon(SearchResult result) {
        return SettingsIcons.forKey(result.key, result.section == null
                ? SettingsIcons.SETTINGS : SettingsIcons.forMenu(result.section.icon));
    }

    public static void setReleaseVersionForTests(String version) {
        AboutSettingsPage.setReleaseVersionForTests(version);
    }

    private List<SearchResult> buildSearchIndex(Context context, boolean featureGateLabInstalled) {
        return pages.buildSearchIndex(context, featureGateLabInstalled);
    }

    /** A setting's row on a page, the way a preset's preview names it (#685). */
    static final class SettingRow {
        final String title;
        /** The page the row is on, as its menu names it. */
        final String page;
        /** A choice row's labels by value, or null for any other row. */
        @androidx.annotation.Nullable final java.util.Map<String, String> labels;

        SettingRow(String title, String page, @androidx.annotation.Nullable java.util.Map<String, String> labels) {
            this.title = title;
            this.page = page;
            this.labels = labels;
        }
    }

    /** What a tap on Report a problem does. */
    public void reportProblem() {
        if (isAdded() && home != null) home.reportProblem();
    }

    java.util.Map<String, SettingRow> settingRows() {
        return pages.settingRows();
    }

    static void highlightRow(ListView list, int position) {
        SettingsPageList.highlightRow(list, position);
    }

    static void clearRecycledHighlight(View row, Object preference) {
        SettingsPageList.clearRecycledHighlight(row, preference);
    }

    static Intent anyWebPageIntent() {
        return SettingsHomePage.anyWebPageIntent();
    }

    static Intent browserPageIntent(Context context, String url) {
        return SettingsHomePage.browserPageIntent(context, url);
    }

    static String browserPackage(Context context) {
        return SettingsHomePage.browserPackage(context);
    }

    /**
     * The rows [marks] names that this build's pages carry, each once, in the pages' order, with
     * the page each is on and a way to it there: what Show them lists and Turn them all off turns
     * off (#622). The pages are walked the way search walks them, so a switch whose patch was left
     * out of the bundle has no row here either, and a box in a checklist row counts by its own key.
     */
    List<TikTokSeesList.Row> tiktokSees(java.util.Set<String> marks) {
        List<TikTokSeesList.Row> rows = new ArrayList<>();
        Activity activity = getActivity();
        if (activity == null) return rows;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (SearchResult result : buildSearchIndex(activity, FeatureGateLabRuntime.isInstalled())) {
            String key = result.member != null ? result.member : result.key;
            if (result.section == null || key == null || !marks.contains(key) || !seen.add(key)) continue;
            Section section = result.section;
            String rowKey = result.key;
            String member = result.member;
            rows.add(new TikTokSeesList.Row(key, result.title, L10n.t(activity, section.title),
                    () -> openSection(section, rowKey, member)));
        }
        return rows;
    }

    void resetPage(Section section) {
        SettingsPageReset.reset(getActivity(), home.sectionMenus.get(section), section);
    }

    Section currentPage() {
        return openPage;
    }

    void selectSection(Section section) {
        closeSearch();
        openPage(section);
        updateUIToSettingValues();
        refreshRestartPending();
    }

    void refreshShownRows() {
        finishTurn();
        if (styledAdapter != null) styledAdapter.setShown(this::shownOnPage);
        if (listPaneAdapter != null) listPaneAdapter.setShown(this::shownInList);
    }

    /**
     * Opens [section]'s page in place of the main page: its tile and name at the top, its rows on
     * one card, Reset to defaults at the end and the chips pinned under the bar. The list view has
     * every page open already, so there it only makes sure this one's rows are built.
     */
    void openPage(Section section) {
        openPage(section, true);
    }

    /** [picked] is false for the page a wide screen opens by itself beside the list (#857). */
    private void openPage(Section section, boolean picked) {
        if (section == null) return;
        SettingsMenuPreference menu = home.sectionMenus.get(section);
        if (menu == null) return;
        if (settingsAsList()) {
            syncBuiltRows(home.expandSection(section));
            return;
        }
        if (openPage == section) {
            if (picked) markPagePicked();
            return;
        }
        // Beside the list both lists keep their frame until the platform hands over the next
        // page's rows, then change in one (#857).
        boolean turning = twoPanes() && openPage != null && styledAdapter != null
                && listPaneAdapter != null && listPane != null && getView() != null;
        if (turning) holdRows(home.sectionMenus.get(openPage), menu);
        if (openPage == null) rememberRow(section);
        else leavePage();
        syncBuiltRows(home.expandSection(section));
        openPage = section;
        pagePicked = picked;
        if (picked) lastPage = section;
        styleOpenMenu(menu);
        resetRow = SettingsPageReset.create(this, section);
        if (resetRow != null) menu.addPreference(resetRow);
        if (turning) return;
        refreshShownRows();
        showChips();
        showTitle();
        ListView list = pageList();
        if (list == null) return;
        list.setSelection(0);
        if (!twoPanes()) return;
        // The page's rows reach the list a message later, and it would keep the last one's scroll.
        list.post(() -> {
            if (openPage == section && pageList() == list) list.setSelection(0);
        });
        revealCurrent();
    }

    /**
     * Rows a page builds the first time it opens start at their defaults, live and with no "Turn
     * on ... first." line. A home row's tap synced them after opening, but a chip and the page a
     * wide screen opens by itself didn't, so a row whose switch is off stayed live (S22, 12-30).
     * Syncing here covers every way in.
     */
    private void syncBuiltRows(boolean built) {
        if (built && getPreferenceScreen() != null) updateUIToSettingValues();
    }

    /** Leaves both lists as they are until the platform's list has the next page's rows (#857). */
    private void holdRows(Preference from, Preference to) {
        if (turned == null) {
            turned = new java.util.HashSet<>();
            arrivedLists = 0;
        }
        turned.add(from);
        turned.add(to);
        // One change reaches both lists in turn. Finishing on the first would tell the second
        // again, which loses the page's scroll to the top.
        Runnable arrived = () -> {
            if (++arrivedLists == 2) finishTurn();
        };
        styledAdapter.hold(arrived);
        listPaneAdapter.hold(arrived);
        // A turn that moves no rows of the platform's list ends anyway.
        budgetTicks.removeCallbacks(finishTurn);
        budgetTicks.postDelayed(finishTurn, 100);
    }

    /** The next page's rows, its name and the categories' marks, all in one frame. */
    private void finishTurn() {
        if (turned == null) return;
        java.util.Set<Preference> marks = turned;
        turned = null;
        budgetTicks.removeCallbacks(finishTurn);
        if (styledAdapter == null || getView() == null) return;
        styledAdapter.setShown(this::shownOnPage);
        if (listPaneAdapter != null && listPane != null) listPaneAdapter.settle(listPane, marks);
        showTitle();
        ListView list = pageList();
        if (list != null) list.setSelection(0);
        revealCurrent();
    }

    /**
     * Back on an open page: the main page again. False when none is open, and beside the list
     * (#856), where the pane always holds a page.
     */
    boolean closePage() {
        if (openPage == null || twoPane) return false;
        Section was = openPage;
        leavePage();
        refreshShownRows();
        showChips();
        showTitle();
        // The main page comes back as it was left, or at the page's category when a chip led there.
        SettingsMenuPreference menu = home.sectionMenus.get(was);
        View view = getView();
        ListView list = view == null ? null : view.findViewById(android.R.id.list);
        String back = homeRowKey(menu);
        int top = was == leftFrom ? leftTop : 0;
        leftFrom = null;
        if (list != null && back != null) list.post(() -> scrollToPreference(list, back, top, false));
        return true;
    }

    /** The main page's row for a page: its category, or the tiles in the grid. */
    private String homeRowKey(SettingsMenuPreference menu) {
        return gridShown() ? CategoryGrid.KEY : menu == null ? null : menu.getKey();
    }

    /** Keeps where [section]'s row sits on the main page, so Back shows the page as it was left. */
    private void rememberRow(Section section) {
        leftFrom = null;
        ListView list = pageList();
        String key = homeRowKey(home.sectionMenus.get(section));
        if (twoPanes() || list == null || list.getAdapter() == null || key == null) return;
        int first = list.getFirstVisiblePosition();
        for (int index = 0; index < list.getChildCount(); index++) {
            if (first + index >= list.getAdapter().getCount()) return;
            Object item = list.getAdapter().getItem(first + index);
            if (!(item instanceof Preference) || !key.equals(((Preference) item).getKey())) continue;
            leftFrom = section;
            leftTop = list.getChildAt(index).getTop() - list.getPaddingTop();
            return;
        }
    }

    private void leavePage() {
        SettingsMenuPreference menu = home.sectionMenus.get(openPage);
        openPage = null;
        if (menu != null) {
            if (resetRow != null) menu.removePreference(resetRow);
            menu.setHero(false);
            menu.setCurrent(false);
            menu.setSelectable(true);
            menu.setExpanded(false);
        }
        resetRow = null;
    }

    /**
     * What the list shows: on an open page the search, the chips, its own head and its rows; on
     * the main page everything but the chips. The restart button is never a row of the list, it's
     * pinned under it.
     */
    private boolean shownOnPage(Object item) {
        if (item == restartPending && restartPending != null) return false;
        if (twoPanes()) return home.showsInPagePane(item, openPage, styledAdapter);
        return home.showsRow(item, openPage, styledAdapter);
    }

    /** What the categories' list beside the page shows (#856): the main page, less the pages' rows. */
    private boolean shownInList(Object item) {
        if (item == restartPending && restartPending != null) return false;
        return home.showsInList(item, listPaneAdapter);
    }

    /**
     * The chips while a page is open: a row of the list right under Search, and its pinned copy
     * over the list once that row scrolls away. Nothing on the main page.
     */
    private void showChips() {
        if (home.chipsRow != null) home.chipsRow.refresh();
        pinnedChipsFor = null;
        if (chipSlot != null) chipSlot.removeAllViews();
        View view = getView();
        if (view != null) view.post(this::showPinnedChips);
    }

    /** The row under the search: switches the view, saves it, and says what the next tap gives. */
    void toggleListView() {
        boolean list = !settingsAsList();
        Settings.SETTINGS_AS_LIST.save(list);
        closeSearch();
        // The list view is one column at any width (#856), so the panes go before it comes in.
        if (list) applyPanes(0);
        home.showAsList(list);
        if (list) {
            updateUIToSettingValues();
            refreshRestartPending();
        }
        home.refreshViewToggles(list);
        refreshShownRows();
        // And back beside the list on a wide screen once it's off, at the page open last.
        if (!list) applyPanes(0);
    }

    private void restoreExpanded(List<String> groups) {
        if (groups == null) return;
        for (String name : groups) {
            if (Hub.ABOUT.name().equals(name)) home.expandAbout();
            else {
                Section section;
                try { section = Section.valueOf(name); }
                catch (IllegalArgumentException gone) { continue; /* Removed sections stay absent. */ }
                if (settingsAsList()) home.expandSection(section);
                else openPage(section);
            }
        }
    }

    private void expandOwner(String key) {
        if (BuildDetailsPreference.KEY.equals(key) || ReleaseNotes.KEY.equals(key)
                || MorpheTikTokAboutPreference.KEY.equals(key) || LicensesPreference.KEY.equals(key)) {
            home.expandAbout();
            return;
        }
        if (findPreference(key) != null) return;
        for (SearchResult result : buildSearchIndex(getActivity(), FeatureGateLabRuntime.isInstalled())) {
            if (key.equals(result.key) || key.equals(result.member)) {
                openPage(result.section);
                return;
            }
        }
    }

    void refreshBackupSettings() { updateUIToSettingValues(); }

    /**
     * The settings page in front now, or null. After a rotation or a return from the file picker
     * it is not the page a file read or write started on, and that page is gone.
     */
    static TikTokPreferenceFragment active() {
        TikTokPreferenceFragment current = activeFragment;
        return current != null && current.isAdded() ? current : null;
    }

    /**
     * Opens Feed screen at one of its rows, for a row on another page that points there. The
     * page the pointer sits on is the one in front, so it opens in place, scrolls and flashes.
     */
    public static void openFeedScreenRow(String key) {
        TikTokPreferenceFragment open = active();
        if (open != null) open.openSection(Section.INTERFACE, key, null);
    }

    /**
     * Where a file read or write reports its outcome: the page open now, else the window it
     * started in, else the fallback, which the banner turns into a toast.
     */
    static Context reportWindow(java.lang.ref.WeakReference<Activity> started, Context fallback) {
        TikTokPreferenceFragment open = active();
        Activity activity = open != null ? open.getActivity() : null;
        if (activity == null) activity = started.get();
        return activity != null ? activity : fallback;
    }

    /** Reconciles a preset's batch write with the controls and restart debt on this screen. */
    static void onSettingsBatchChanged(java.util.Map<Setting<?>, Object> previousValues) {
        app.morphe.extension.tiktok.feed.FeedTextSize.onSettingChanged();
        app.morphe.extension.tiktok.comment.CommenterDetails.onSettingChanged();
        app.morphe.extension.tiktok.feed.GridSearch.onSettingChanged();
        TikTokPreferenceFragment current = activeFragment;
        if (current == null || !current.isAdded()) return;
        for (java.util.Map.Entry<Setting<?>, Object> entry : previousValues.entrySet()) {
            Setting<?> setting = entry.getKey();
            if (setting.rebootApp && !java.util.Objects.equals(entry.getValue(), setting.savedValue())) {
                current.noteRestartPending(setting, entry.getValue());
            }
        }
        current.updateUIToSettingValues();
        current.refreshRestartPending();
    }

    void openSearch() {
        if (searchScreen != null) return;
        createSearchMenu(getActivity(), getPreferenceScreen());
        ListView list = searchList();
        if (list != null) list.post(() -> scrollToPreference(list, "action_search_settings", false));
    }

    boolean closeSearch() {
        if (searchScreen == null) return false;
        hideKeyboard();
        removeSearchRows();
        searchScreen.removePreference(searchInput);
        home.restoreSearchControls(searchScreen);
        searchScreen = null;
        updateSearchLongClicks();
        searchInput = null;
        searchIndex = null;
        shownSearch = "";
        // Beside the list the page a result opened stays; only About folds back as it was (#856).
        ArrayList<String> reopen = searchExpanded;
        if (twoPane && reopen != null) {
            reopen = new ArrayList<>();
            for (String name : searchExpanded) if (sectionNamed(name) == null) reopen.add(name);
        }
        restoreExpanded(reopen);
        searchExpanded = null;
        if (settingsAsList()) home.showAsList(true);
        updateUIToSettingValues();
        refreshRestartPending();
        showTitle();
        return true;
    }

    void openSection(Section section) { openSection(section, null, null); }

    /** A row found by a choice it isn't set to opens with that list showing, so the match is visible. */
    private void openChoices(Section section, String key) {
        openSection(section, key, null);
        View view = getView();
        if (view == null) return;
        view.post(() -> {
            if (!isAdded() || getView() == null) return;
            Preference row = findPreference(key);
            if (row instanceof ChoicePreference) ((ChoicePreference) row).openChoices();
        });
    }

    private void openSuspended() {
        closeSearch();
        closePage();
        Preference card = findPreference(SUSPENDED_KEY);
        if (card instanceof SettingsMenuPreference) ((SettingsMenuPreference) card).setExpanded(true);
        revealInline(SUSPENDED_KEY, null);
    }

    private void openHub(Hub hub, String targetKey) {
        closeSearch();
        // A search started on a category's page ends on that page, which shows none of About's rows.
        closePage();
        home.expandAbout();
        revealInline(targetKey == null ? home.aboutMenu.getKey() : targetKey, null);
    }

    private void openSection(Section section, String targetKey, String targetMember) {
        // Beside the list the results stay where they are and the page opens next to them (#856).
        if (!twoPanes()) closeSearch();
        openPage(section);
        updateUIToSettingValues();
        refreshRestartPending();
        SettingsMenuPreference menu = home.sectionMenus.get(section);
        revealInline(targetKey == null && menu != null ? menu.getKey() : targetKey, targetMember);
    }

    private void revealInline(String key, String member) {
        if (key == null) return;
        ListView page = pageList();
        if (page == null) return;
        page.post(() -> {
            if (!isAdded() || getView() == null) return;
            // Read once the rows the page opened are in: beside the list (#856) the row may be
            // the list's, About's or the suspended card's, rather than the page's.
            ListView list = listShowing(key);
            if (list == null) return;
            scrollToPreference(list, key);
            scrollUntilLaidOut(list, key);
            Preference row = findPreference(key);
            if (row == null) {
                SettingsActionBanner.showNotice(getActivity(), L10n.t(getActivity(),
                        "This setting isn't available. Search for another setting."));
                return;
            }
            if (member != null && row instanceof SwitchListPreference)
                ((SwitchListPreference) row).showChoicesAt(member);
            else if (member != null && row instanceof ProfileTabChecklistPreference)
                ((ProfileTabChecklistPreference) row).showRowsAt(member);
            // A setting inside Modify bottom bar opens the editor on its tab, scrolled to its row.
            else if (member != null && row instanceof BottomBarEditorPreference)
                ((BottomBarEditorPreference) row).openAt(member);
        });
    }

    /**
     * Search consumes Back; expanded categories never create a navigation history. Beside the list
     * (#856) there's no page to go back from, so Back after the search leaves settings.
     */
    public boolean closeInlineSearch() { return closeSearch() || !twoPanes() && closePage(); }

    private void navigateBack() {
        if (!closeInlineSearch()) closeSettings();
    }

    private void hideKeyboard() {
        View view = getView();
        if (view == null) return;
        InputMethodManager manager = (InputMethodManager) view.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    private void closeSettings() {
        Activity activity = getActivity();
        if (activity != null) {
            activity.finish();
        }
    }

    /** Redraws the Screen time rows as this screen comes to the front and once a minute after. */
    private final android.os.Handler budgetTicks = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable budgetTick = new Runnable() {
        @Override public void run() {
            app.morphe.extension.tiktok.settings.preference.categories.ScreenTimePreferenceCategory.redrawOpenPages();
            budgetTicks.postDelayed(this, 60_000L);
        }
    };

    /**
     * Builds the home page. An add-on bundle wraps this method by name to put its own row on the
     * page (Add-on bundles in the README), so it stays on the fragment with this signature.
     */
    private void createMasterMenu(Context context, PreferenceScreen screen) {
        home.build(context, screen);
    }

    @Override
    public void onResume() {
        super.onResume();
        activeFragment = this;
        refreshStatusCard();
        // Back from TikTok's Switch account: the live settings can be another account's (#864).
        AccountSettingsPreference.refreshOwed(getActivity());
        // Back from a section onto the master menu: whatever was changed there is owed here.
        refreshRestartPending();
        // Back from a result's page onto the search: the index copied each row's summary when it
        // was built, so a list, number or text setting changed there still read its old value
        // (Caption background said Dark after it was set to TikTok default, S25 2026-10-18).
        if (searchIndexStale && searchScreen != null) {
            searchIndexStale = false;
            searchIndex = buildSearchIndex(getActivity(), FeatureGateLabRuntime.isInstalled());
            updateSearchResults(searchInput == null ? "" : searchInput.getQuery());
        }
        // A phone asleep over the day's start pauses this screen, so coming back is when the
        // Screen time rows are most likely to be out of date.
        budgetTicks.removeCallbacks(budgetTick);
        budgetTick.run();
        followWindowWidth();
    }

    @Override
    public void onPause() {
        budgetTicks.removeCallbacks(budgetTick);
        // The new rows the person has had on screen are no longer new next time.
        NewSettingDots.commit();
        super.onPause();
    }

    @Override
    public void onDestroy() {
        budgetTicks.removeCallbacks(budgetTick);
        if (activeFragment == this) {
            activeFragment = null;
            // The pending key deliberately survives: the picker destroys this fragment while it
            // is open, and clearing it here dropped the folder the reader had just chosen.
        }
        super.onDestroy();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (ImportSeenVideoHistoryPreference.onResult(this, requestCode, resultCode, data)) return;
        if (SeenHistoryFilePreference.onResult(this, requestCode, resultCode, data)) return;
        if (SettingsBackupPreference.onResult(this, requestCode, resultCode, data)) return;
        if (FeedPresetsPreference.onResult(this, requestCode, resultCode, data)) return;
        if (ImportedFontPreference.onResult(this, requestCode, resultCode, data)) return;
        if (LikesExportPreference.onResult(this, requestCode, resultCode, data)) return;
        if (CreatorImportPreference.onResult(this, requestCode, resultCode, data)) return;
        if (CustomBadgePreference.onResult(this, requestCode, resultCode, data)) return;
        if (requestCode != REQUEST_DOWNLOAD_PATH_FOLDER) {
            return;
        }

        String pendingKey = pendingDownloadPathKey;
        pendingDownloadPathKey = null;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }

        Preference found = pendingKey == null ? null : findPreference(pendingKey);
        if (!(found instanceof DownloadPathPreference)) {
            app.morphe.extension.shared.Utils.showToastLong(
                    L10n.t("Couldn't tell which folder to update. Choose it again."));
            return;
        }
        DownloadPathPreference preference = (DownloadPathPreference) found;

        String relativePath = getRelativePrimaryStoragePath(data.getData());
        if (relativePath == null) {
            preference.applyPickedPath(null);
            return;
        }

        preference.applyPickedPath(relativePath);
    }

    private static String getRelativePrimaryStoragePath(Uri uri) {
        try {
            String treeDocumentId = DocumentsContract.getTreeDocumentId(uri);
            if (treeDocumentId == null) {
                return null;
            }

            String prefix = "primary:";
            if (!treeDocumentId.startsWith(prefix)) {
                return null;
            }

            return treeDocumentId.substring(prefix.length());
        } catch (Exception ignored) {
            return null;
        }
    }
}
