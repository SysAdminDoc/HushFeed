package app.morphe.extension.tiktok.settings;

import static org.junit.Assert.*;
import app.morphe.extension.tiktok.SettingsContextRule;
import android.app.Activity;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.preference.PreferenceGroup;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.UiCapture;
import app.morphe.extension.tiktok.settings.preference.RegionCheckPreference;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment;
import app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference;
import app.morphe.extension.tiktok.settings.preference.SettingsSearchEntryPreference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Rule;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w480dp-h960dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class SettingsPagesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private static final String[] SECTIONS = {"FEED_FILTER", "FEED_NAVIGATION", "INTERFACE", "PLAYBACK",
            "SCREEN_TIME", "COMMENTS", "DOWNLOADS", "SHARE", "INBOX", "PRIVACY", "REGION", "BEHAVIOR",
            "DIAGNOSTICS", "BACKUP"};
    private static final String[] TITLES = {"Feed filter", "Feed tabs", "Feed screen", "Playback",
            "Screen time", "Comments", "Downloads", "Share sheet", "Inbox", "Privacy", "Region", "App",
            "Pause and diagnostics", "Backup and restore"};
    /**
     * The home list under search: each group's name over its categories, About at the end of
     * App, then Hushfeed's status and the tools, with Ko-fi last. Pause Hushfeed leads its own
     * page now.
     */
    private static final String[] HOME_LAYOUT = {
            "# Privacy", "Privacy", "Region",
            "# Content", "Feed filter", "Feed tabs", "Comments", "Inbox", "Share sheet",
            "# Media and storage", "Playback", "Downloads",
            "# Look", "Feed screen", "Colors and language",
            "# App", "App", "Screen time", "Pause and diagnostics", "Backup and restore", "About Hushfeed",
            "[status card]", "Report a problem", "Export settings", "Import settings",
            "If your account gets suspended", "Support"};
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();

    public static class PageActivity extends Activity {
        @Override public void onCreate(Bundle state) {
            boolean dark = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
            setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
            super.onCreate(state);
        }
    }
    @Before public void installControls() throws Exception {
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                statuses.put(field, field.getBoolean(null));
                field.setBoolean(null, true);
            }
        }
    }
    @After public void restoreControls() throws Exception {
        for (var entry : statuses.entrySet()) entry.getKey().setBoolean(null, entry.getValue());
    }
    @Test public void aBundleWithOnlyTheSettingsPatchOffersNoEmptyPages() throws Exception {
        // The @Before turns every status flag on, which is the opposite of the case that
        // matters here: a user who selected Settings and nothing else must not be given rows
        // that lead nowhere.
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                field.setBoolean(null, false);
            }
        }
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = new TikTokPreferenceFragment();
            activity.getFragmentManager().beginTransaction()
                    .replace(android.R.id.content, home).commit();
            activity.getFragmentManager().executePendingTransactions();

            java.util.Set<String> routes = reachableMenuTitles(home);
            for (String title : new String[]{"Feed filter", "Feed tabs", "Feed screen",
                    "Playback", "Privacy", "Comments", "Inbox", "Downloads", "Share sheet",
                    "Screen time", "Region", "App"}) {
                assertFalse(title + " has nothing in it without its patches", routes.contains(title));
            }
            assertTrue(routes.contains("About Hushfeed"));
            assertTrue(routes.contains("Backup and restore"));
            // A heading with every page under it left out of the bundle isn't shown either.
            var screen = home.getPreferenceScreen();
            for (int index = 0; index < screen.getPreferenceCount(); index++) {
                Preference row = screen.getPreference(index);
                if (!(row instanceof app.morphe.extension.tiktok.settings.preference.SectionHeadingPreference)) continue;
                String heading = String.valueOf(row.getTitle());
                assertFalse(heading + " heads nothing without its patches", heading.equals("Your feed")
                        || heading.equals("Conversations") || heading.equals("Saving and sharing"));
            }
        }
    }

    @Test public void highlightsAloneStillHasAProfileHeadingInApp() throws Exception {
        for (Field flag : statuses.keySet()) flag.setBoolean(null, false);
        SettingsStatus.storyHighlightsEnabled = true;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            assertTrue(reachableMenuTitles(home).contains("App"));
            openMenu(activity, home, "section_behavior");
            ListView list = home.getView().findViewById(android.R.id.list);
            int row = positionOf(list, Settings.STORY_HIGHLIGHTS.key);
            assertTrue(row > 0);
            assertEquals("Profile", ((Preference) list.getItemAtPosition(row - 1)).getTitle());
        }
    }

    @Test public void everyPageWithSomethingOnItHasARowIntoIt() throws Exception {
        // The page and the row into it used to keep separate copies of the same condition, and
        // two of them drifted: the Playback page grew the daily budget behind the block author
        // patch while its row stayed on the four playback patches, so a bundle with only that
        // patch could reach the budget through search and nowhere else.
        Class<?>[] pages = {
            app.morphe.extension.tiktok.settings.preference.categories.FeedFilterPreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.FeedNavigationPreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.InterfacePreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.CommentsPreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.DownloadsPreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.PlaybackPreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.ScreenTimePreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.InboxPreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.SharePreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.SimSpoofPreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.PrivacyPreferenceCategory.class,
            // Left out until 2026-09-14, and it was the one that had drifted: its row asked a
            // copy of the question kept in the fragment, and the copy was missing the launcher
            // shortcuts flag. A page this sweep does not walk is a page the drift can hide in.
            app.morphe.extension.tiktok.settings.preference.categories.ExtensionPreferenceCategory.class,
            app.morphe.extension.tiktok.settings.preference.categories.DebugPreferenceCategory.class,
        };
        String[] titles = {"Feed filter", "Feed tabs", "Feed screen", "Comments",
            "Downloads", "Playback", "Screen time", "Inbox", "Share sheet", "Region", "Privacy", "App",
            "Pause and diagnostics"};

        // What each page builds with nothing in the bundle at all. Those rows are unconditional
        // and show whenever something else opens the page, so they are the floor to compare
        // against rather than a finding.
        int[] baseline = new int[pages.length];
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                field.setBoolean(null, false);
            }
        }
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = new TikTokPreferenceFragment();
            activity.getFragmentManager().beginTransaction()
                    .replace(android.R.id.content, home).commit();
            activity.getFragmentManager().executePendingTransactions();
            for (int page = 0; page < pages.length; page++) {
                baseline[page] = rowsBuiltBy(pages[page], activity, home);
            }
        }

        // One patch at a time, which is the shape that finds a drifted gate.
        for (Field flag : SettingsStatus.class.getDeclaredFields()) {
            if (flag.getType() != boolean.class || !Modifier.isStatic(flag.getModifiers())) continue;
            for (Field other : SettingsStatus.class.getDeclaredFields()) {
                if (other.getType() == boolean.class && Modifier.isStatic(other.getModifiers())) {
                    other.setAccessible(true);
                    other.setBoolean(null, false);
                }
            }
            flag.setAccessible(true);
            flag.setBoolean(null, true);

            try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
                Activity activity = owner.get();
                Utils.setContext(activity);
                TikTokPreferenceFragment home = new TikTokPreferenceFragment();
                activity.getFragmentManager().beginTransaction()
                        .replace(android.R.id.content, home).commit();
                activity.getFragmentManager().executePendingTransactions();

                java.util.Set<String> rows = reachableMenuTitles(home);
                for (int page = 0; page < pages.length; page++) {
                    boolean available = (Boolean) pages[page].getMethod("isAvailable").invoke(null);
                    if (available) {
                        assertTrue(titles[page] + " has rows to show with only " + flag.getName()
                                + " set, but the menu hierarchy offers no way in",
                                rows.contains(titles[page]));
                        continue;
                    }

                    // The other direction, which is where the drift actually hides. Asking only
                    // "available means a row" is a page answering its own question. What matters
                    // is whether this flag makes the page build anything it would not have built
                    // without it, because a switch behind a flag the page does not know about
                    // appears nowhere at all: no row, no page, and not in search either, since
                    // search builds the same category. Rows the page builds whatever is in the
                    // bundle are not this: they only ever show when something else opens it.
                    assertEquals(titles[page] + " builds settings behind " + flag.getName()
                            + " but does not count it as making the page available, so they are"
                            + " unreachable", baseline[page], rowsBuiltBy(pages[page], activity, home));
                }
            }
        }
    }

    /** Hide CAPTCHA popups is a switch again, for its own setting, with the old notice row gone. */
    @Test public void theCaptchaRowSwitchesItsOwnSetting() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            assertNull(page.findPreference("hushfeed_captcha_unavailable"));
            Preference row = page.findPreference(Settings.HIDE_CAPTCHA_POPUPS.key);
            assertNotNull(row);
            assertTrue(row instanceof android.preference.SwitchPreference);
            assertTrue(row.isEnabled());
            assertSame(Settings.HIDE_CAPTCHA_POPUPS,
                    app.morphe.extension.shared.settings.Setting.getSettingFromPath(row.getKey()));
        } finally {
            Settings.HIDE_CAPTCHA_POPUPS.resetToDefault();
        }
    }

    @Test @Config(fontScale = 2f)
    public void independentNativeTextSizesRenderAndSpeakTheirDefaultsInDarkTheme() throws Exception {
        assertNativeTextSizeRows("dark");
    }

    @Test @Config(qualifiers = "w480dp-h960dp-notnight-mdpi", fontScale = 2f)
    public void independentNativeTextSizesRenderAndSpeakTheirDefaultsInLightTheme() throws Exception {
        assertNativeTextSizeRows("light");
    }

    private void assertNativeTextSizeRows(String theme) throws Exception {
        int previousDescription = Settings.FEED_DESCRIPTION_TEXT_SIZE.savedValue();
        int previousAuthor = Settings.FEED_AUTHOR_TEXT_SIZE.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            for (Field field : statuses.keySet()) field.setBoolean(null, false);
            Settings.FEED_DESCRIPTION_TEXT_SIZE.save(0);
            Settings.FEED_AUTHOR_TEXT_SIZE.save(0);
            TikTokPreferenceFragment absent = attachSection(activity, "INTERFACE");
            assertNull(absent.findPreference(Settings.FEED_DESCRIPTION_TEXT_SIZE.key));
            assertNull(absent.findPreference(Settings.FEED_AUTHOR_TEXT_SIZE.key));
            SettingsStatus.feedTextSizeEnabled = true;
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            String[] keys = {Settings.FEED_DESCRIPTION_TEXT_SIZE.key, Settings.FEED_AUTHOR_TEXT_SIZE.key};
            String[] titles = {"Description text size", "Author text size"};
            String[] images = {"description", "author"};
            ListView list = page.getView().findViewById(android.R.id.list);
            for (int i = 0; i < keys.length; i++) {
                Preference row = page.findPreference(keys[i]);
                assertNotNull(row);
                assertTrue(row instanceof app.morphe.extension.tiktok.settings.preference.NumberInputPreference);
                assertTrue(row.isEnabled());
                assertTrue(row.getSummary().toString().contains(L10n.t(activity, "TikTok's size")));
                int position = positionOf(list, keys[i]);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 30);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                View rendered = list.getChildAt(position - list.getFirstVisiblePosition());
                assertNotNull(rendered);
                android.widget.TextView title = rendered.findViewById(android.R.id.title);
                android.widget.TextView summary = rendered.findViewById(android.R.id.summary);
                assertNotNull(title);
                assertNotNull(summary);
                assertEquals(L10n.t(activity, titles[i]),
                        String.valueOf(title.createAccessibilityNodeInfo().getText()));
                assertTrue(String.valueOf(summary.createAccessibilityNodeInfo().getText())
                        .contains(L10n.t(activity, "TikTok's size")));
                UiCapture.save(page.getView(), "pages/" + theme + "/feed-text-size-" + images[i] + ".png");
            }
            assertNull(page.findPreference(Settings.CAPTION_TEXT_SIZE.key));
        } finally {
            Settings.FEED_DESCRIPTION_TEXT_SIZE.save(previousDescription);
            Settings.FEED_AUTHOR_TEXT_SIZE.save(previousAuthor);
        }
    }

    @Test public void noPageGatesItsRowsOnAnEarlyReturn() throws Exception {
        // The other half of the same bug, and one a rendering test cannot see. An early return on
        // one patch's flag takes every later patch's rows with it: the offline videos limit set
        // its own flag, gated its own rows on it, and still put nothing on the page because an
        // "if (!downloadEnabled) return;" sat above them. Blocks, not returns.
        java.util.List<String> offenders = new java.util.ArrayList<>();
        int scanned = 0;
        for (java.io.File file : categorySources()) {
            String source = new String(java.nio.file.Files.readAllBytes(file.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
            scanned++;
            for (String found : earlyReturns(source)) {
                offenders.add(file.getName() + ": " + found);
            }
        }
        assertTrue("no categories were read at all", scanned > 5);
        assertEquals("a flag returning early from a settings page hides every flag below it: "
                + offenders, 0, offenders.size());
    }

    @Test public void theEarlyReturnScanCanActuallyFail() {
        // A scan with nothing to find proves nothing, and the first version of this one was
        // defeated by a brace, a line break and a trailing comment. Every shape it has to catch
        // is put in front of it here, along with the ones it must leave alone.
        String source = "class Sample {\n"
                + "    void addPreferences(Context context) {\n"
                + "        char quote = '\"';\n"
                + "        if (!SettingsStatus.bare) return;\n"
                + "        if (!SettingsStatus.braced) { return; }\n"
                + "        if (!SettingsStatus.wrapped)\n            return;\n"
                + "        if (!SettingsStatus.commented) return; // and a note\n"
                + "        if (!isAvailable()) return;\n"
                + "        if (!Settings.SOME_TOGGLE.get()) return;\n"
                + "        if (context == null) return;\n"
                + "        // if (!SettingsStatus.inAComment) return;\n"
                + "        String text = \"if (!SettingsStatus.inAString) return;\";\n"
                + "        if (SettingsStatus.positive) { addPreference(null); }\n"
                + "    }\n"
                + "}\n";

        java.util.List<String> found = earlyReturns(source);
        assertEquals("the scan missed one of the shapes it exists for: " + found, 6, found.size());
        for (String shape : new String[]{"bare", "braced", "wrapped", "commented",
                "isAvailable()", "SOME_TOGGLE"}) {
            assertTrue(shape + " walked past the scan: " + found,
                    found.toString().contains(shape));
        }
        assertFalse("an ordinary null guard was reported: " + found,
                found.toString().contains("context"));
        assertFalse("a commented-out line was reported: " + found,
                found.toString().contains("inAComment"));
        assertFalse("a string literal was reported: " + found,
                found.toString().contains("inAString"));
    }

    /** Every preference category source, wherever a page is built from. */
    private static java.io.File[] categorySources() {
        java.io.File directory = new java.io.File(
                "src/main/java/app/morphe/extension/tiktok/settings/preference/categories");
        if (!directory.isDirectory()) directory = new java.io.File(
                "extensions/tiktok/src/main/java/app/morphe/extension/tiktok/settings/preference/categories");
        assertTrue("could not find " + directory.getAbsolutePath(), directory.isDirectory());
        java.io.File[] files = directory.listFiles(
                (dir, name) -> name.endsWith(".java"));
        return java.util.Objects.requireNonNull(files);
    }

    /**
     * Guards that end a page's build early on something a patch decides. Comments and both kinds
     * of literal go first and then all whitespace, so the shape is caught however it is written:
     * on one line or two, braced or bare, with a note after it.
     */
    private static java.util.List<String> earlyReturns(String source) {
        java.util.List<String> found = new java.util.ArrayList<>();
        String packed = withoutCommentsOrLiterals(source).replaceAll("\\s+", "");
        int at = 0;
        while ((at = packed.indexOf("if(", at)) >= 0) {
            int close = matchingBracket(packed, at + 2);
            if (close < 0) break;
            String condition = packed.substring(at + 3, close);
            String rest = packed.substring(close + 1);
            boolean returnsNow = rest.startsWith("return;") || rest.startsWith("{return;}");
            boolean aboutAPatch = condition.startsWith("!")
                    && (condition.contains("SettingsStatus.") || condition.contains("isAvailable()")
                            || condition.contains("Settings."));
            if (returnsNow && aboutAPatch) found.add("if (" + condition + ") return;");
            at = close + 1;
        }
        return found;
    }

    /** Index of the ')' matching the '(' at {@code open}, or -1. */
    private static int matchingBracket(String text, int open) {
        int depth = 0;
        for (int at = open; at < text.length(); at++) {
            char c = text.charAt(at);
            if (c == '(') depth++;
            if (c == ')' && --depth == 0) return at;
        }
        return -1;
    }

    /** Source with comments and both kinds of literal removed, so their text is not read as code. */
    private static String withoutCommentsOrLiterals(String source) {
        StringBuilder out = new StringBuilder(source.length());
        for (int at = 0; at < source.length(); ) {
            char c = source.charAt(at);
            if (source.startsWith("//", at)) {
                while (at < source.length() && source.charAt(at) != '\n') at++;
            } else if (source.startsWith("/*", at)) {
                int end = source.indexOf("*/", at + 2);
                at = end < 0 ? source.length() : end + 2;
            } else if (c == '"' || c == '\'') {
                // A char literal holding a quote used to leave the scanner reading the rest of
                // the file as one string, which swallowed any real finding after it.
                char quote = c;
                at++;
                while (at < source.length() && source.charAt(at) != quote) {
                    if (source.charAt(at) == '\\') at++;
                    at++;
                }
                at++;
            } else {
                out.append(c);
                at++;
            }
        }
        return out.toString();
    }

    /** How many rows a page's own addPreferences puts on it under the flags set right now. */
    private static int rowsBuiltBy(Class<?> page, Activity activity, TikTokPreferenceFragment home)
            throws Exception {
        android.preference.PreferenceScreen scratch =
                home.getPreferenceManager().createPreferenceScreen(activity);
        var built = (app.morphe.extension.tiktok.settings.preference.categories
                .ConditionalPreferenceCategory) page.getConstructor(android.content.Context.class,
                        android.preference.PreferenceScreen.class).newInstance(activity, scratch);
        if (!built.getSettingsStatus()) {
            // The gate kept it off the screen, so it has no preference manager yet and nothing
            // could be added to it. Attaching it is what makes addPreferences work.
            scratch.addPreference(built);
            built.addPreferences(activity);
        }
        return built.getPreferenceCount();
    }

    /** Every category stays on the main list, followed by Hushfeed's status and actions. */
    @Test @Config(qualifiers = "w390dp-h708dp-night-mdpi")
    public void theHomePageListsEveryPageUnderItsHeading() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = new TikTokPreferenceFragment();
            activity.getFragmentManager().beginTransaction()
                    .replace(android.R.id.content, home).commit();
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            android.preference.PreferenceScreen screen = home.getPreferenceScreen();
            assertNull("duplicate quick routes returned to the home menu", screen.findPreference("hushfeed_quick_routes"));
            java.util.List<String> layout = new java.util.ArrayList<>();
            for (int index = 0; index < screen.getPreferenceCount(); index++) {
                Preference row = screen.getPreference(index);
                if (row instanceof app.morphe.extension.tiktok.settings.preference.SectionHeadingPreference) {
                    layout.add("# " + row.getTitle());
                } else if (row instanceof app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference) {
                    layout.add(String.valueOf(row.getTitle()));
                } else if (row instanceof app.morphe.extension.tiktok.settings.preference.SettingsStatusPreference) {
                    layout.add("[status card]");
                } else if (app.morphe.extension.shared.settings.BaseSettings.PAUSED.key.equals(row.getKey())) {
                    layout.add("[Pause Hushfeed]");
                }
            }
            assertEquals(java.util.Arrays.asList(HOME_LAYOUT), layout);
            for (var row : menuRows(home)) {
                assertTrue(row.getTitle() + " opens a menu of more menus", row.getKey().startsWith("section_")
                        || "hub_about".equals(row.getKey()) || row.getKey().startsWith("action_")
                        || "hushfeed_suspended".equals(row.getKey()));
            }
            Preference search = screen.findPreference("action_search_settings");
            assertNotNull("the home menu has no search field", search);
            assertEquals("Search settings", String.valueOf(search.getTitle()));
            assertTrue("Search is not above the first destination",
                    preferenceIndex(screen, search) < preferenceIndex(screen, menuRows(home).get(0)));
            TextView heading = home.getView().findViewWithTag("hushfeed_page_title");
            assertEquals("Hushfeed", heading.getText().toString());
            TextView subtitle = home.getView().findViewWithTag("hushfeed_home_subtitle");
            assertNull("the removed promotional introduction returned", subtitle);
            assertNull("Quick setups returned to home", home.findPreference("quick_setups"));

            // The bar carries the back arrow alone, the way every Hush package's does; the
            // status card on the page says whether Hushfeed is on.
            layout(home.getView(), 390, 708);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ListView list = home.getView().findViewById(android.R.id.list);
            assertTrue("the status card left the home page", positionOf(list, "hushfeed_status") >= 0);
            View status = home.getView().findViewWithTag("hushfeed_compact_status");
            assertTrue("the bar still carries a status line", status == null || !status.isShown());
        }
    }

    @Test public void everyCategoryShowsAllItsRowsInOrderUnderItsHeading() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            ListView list = home.getView().findViewById(android.R.id.list);
            int opened = 0;
            for (var menu : menuRows(home)) {
                String key = menu.getKey();
                if (!key.startsWith("section_")) continue;
                openMenu(activity, home, key);
                int position = positionOf(list, key) + 1;
                for (int i = 0; i < menu.getPreferenceCount(); i++) {
                    Preference row = menu.getPreference(i);
                    if (row instanceof RegionCheckPreference && !RegionCheckPreference.shows()) continue;
                    assertSame(key + " row " + i, row, list.getItemAtPosition(position++));
                }
                assertEquals(key + " has extra rows", position, list.getCount());
                collapseMenu(activity, home, key);
                opened++;
            }
            assertEquals(15, opened);
        }
    }

    @Test public void theFeedScreenKeepsFullScreenAndClearDisplayChoicesTogether() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            ListView list = page.getView().findViewById(android.R.id.list);
            int button = positionOf(list, Settings.HIDE_FULLSCREEN_BUTTON.key);
            assertTrue(button > 0);
            assertEquals(button + 1, positionOf(list, Settings.FULL_SCREEN_IN_HOLD_MENU.key));
            assertEquals(button + 2, positionOf(list, Settings.HIDE_FEED_REPORT_BUTTON.key));
            int keep = positionOf(list, Settings.KEEP_CLEAR_DISPLAY_SEEK_BAR.key);
            assertTrue(keep > 0);
            assertEquals(keep + 1, positionOf(list, Settings.HIDE_VIDEO_PROGRESS_BAR.key));
            assertEquals(keep + 2, positionOf(list, Settings.HIDE_LOADING_LINE.key));
            assertEquals(keep + 3, positionOf(list, Settings.HIDE_STATUS_BAR_IN_CLEAR_DISPLAY.key));
            assertEquals(keep + 4, positionOf(list, Settings.REMEMBER_CLEAR_DISPLAY_ON_SCROLL.key));
        }
    }

    @Test public void aCategoryPageShowsItsRowsUnderItsHeadAndTheNextPageFoldsIt() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            ListView list = home.getView().findViewById(android.R.id.list);
            SettingsMenuPreference playback = menuGroup(home, "section_playback");
            SettingsMenuPreference downloads = menuGroup(home, "section_downloads");
            assertFalse(playback.isExpanded());
            assertFalse(downloads.isExpanded());
            assertEquals(-1, positionOf(list, Settings.AUTO_ADVANCE.key));
            assertEquals(-1, positionOf(list, "download_video_quality"));

            openMenu(activity, home, playback.getKey());
            assertTrue(positionOf(list, Settings.AUTO_ADVANCE.key) > positionOf(list, playback.getKey()));
            assertSame("a page's rows are not directly under its head", playback.getPreference(0),
                    list.getItemAtPosition(positionOf(list, playback.getKey()) + 1));

            View strip = home.getView().findViewWithTag("hushfeed_category_strip");
            assertNotNull("an open page has no chips", strip);
            assertTrue(strip.findViewWithTag(downloads.getKey()).performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(downloads.isExpanded());
            assertFalse("Playback stayed open under the Downloads page", playback.isExpanded());
            assertEquals(-1, positionOf(list, Settings.AUTO_ADVANCE.key));
            assertTrue(positionOf(list, "download_video_quality") > positionOf(list, downloads.getKey()));
            assertSame(home, activity.getFragmentManager().findFragmentById(android.R.id.content));
            assertEquals(0, activity.getFragmentManager().getBackStackEntryCount());
        }
    }

    /**
     * A category's row tapped during a search opens what it shows outside one. The search folds
     * the page it started on and goes back to it when it ends, and a tap on that page's own row
     * used to toggle the page the search was about to put back.
     */
    @Test public void tappingACategoryDuringSearchOpensItsVisibleRow() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            openMenu(activity, home, "section_playback");
            startSearch(home);
            assertFalse("search did not fold the open page", menuGroup(home, "section_playback").isExpanded());
            openMenu(activity, home, "section_playback");
            assertTrue(home.findPreference("action_search_settings") instanceof SettingsSearchEntryPreference);

            // Another category's row opens its page in place of the one the search started on.
            startSearch(home);
            openMenu(activity, home, "section_downloads");
            assertFalse("Playback stayed open under Downloads", menuGroup(home, "section_playback").isExpanded());
            assertTrue(home.findPreference("action_search_settings") instanceof SettingsSearchEntryPreference);

            // About folds open under its row on the main page, during a search as outside one.
            collapseMenu(activity, home, "section_downloads");
            openMenu(activity, home, "hub_about");
            startSearch(home);
            assertFalse("search did not fold About", menuGroup(home, "hub_about").isExpanded());
            openMenu(activity, home, "hub_about");
            assertTrue(home.findPreference("action_search_settings") instanceof SettingsSearchEntryPreference);
            assertEquals(0, activity.getFragmentManager().getBackStackEntryCount());
        }
    }

    private static void startSearch(TikTokPreferenceFragment page) {
        Preference search = page.findPreference("action_search_settings");
        assertTrue(search instanceof SettingsSearchEntryPreference);
        assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static int preferenceIndex(
            android.preference.PreferenceScreen screen,
            Preference wanted
    ) {
        for (int index = 0; index < screen.getPreferenceCount(); index++) {
            if (screen.getPreference(index) == wanted) return index;
        }
        throw new AssertionError("preference is not on the screen: " + wanted);
    }

    private static void assertAccessibleButton(Activity activity, View button, String label) {
        assertNotNull(label + " is missing", button);
        int minimum = app.morphe.extension.tiktok.settings.preference.SettingsUi
                .dp(activity, 48);
        assertTrue(label + " is shorter than 48dp", button.getMinimumHeight() >= minimum);
        assertTrue(label + " is narrower than 48dp", button.getMinimumWidth() >= minimum);
        android.view.accessibility.AccessibilityNodeInfo node = button.createAccessibilityNodeInfo();
        assertEquals(label + " is not announced as a button",
                android.widget.Button.class.getName(), String.valueOf(node.getClassName()));
        assertTrue(label + " cannot be activated", node.isClickable());
        assertEquals(label, String.valueOf(button.getContentDescription()));
    }

    @Test
    @Config(qualifiers = "w480dp-h960dp-night-mdpi", fontScale = 2f)
    public void advancedStatusActionsStackInsteadOfClippingAtLargeText() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Preference status = new app.morphe.extension.tiktok.settings.preference
                    .SettingsStatusPreference(activity, () -> {});
            View statusView = status.getView(null, null);
            android.widget.LinearLayout statusCard = statusView.findViewWithTag(
                    "hushfeed_status_card");
            assertEquals("large text kept Diagnostics beside the version sentence",
                    android.widget.LinearLayout.VERTICAL, statusCard.getOrientation());
            assertAccessibleButton(activity,
                    statusView.findViewWithTag("hushfeed_status_diagnostics"), "Diagnostics");
        }
    }

    @Test
    @Config(qualifiers = "w480dp-h960dp-night-mdpi", fontScale = 1.3f)
    public void theHomeHeaderAndRowsStayReadableAtLargeText() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = new TikTokPreferenceFragment();
            activity.getFragmentManager().beginTransaction()
                    .replace(android.R.id.content, home).commit();
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            layout(home.getView(), 480, 960);
            TextView title = home.getView().findViewWithTag("hushfeed_page_title");
            assertTextFits(title);
            assertRootRowsReadable(home.getView().findViewById(android.R.id.list));
        }
    }

    // The published pages are captured on Android 10, the first version every row is available on,
    // so none of them is shown greyed out. Keep a paused video paused needs it.
    @Test @Config(sdk = 29)
    public void darkPagesNavigateAndRender() throws Exception { capturePages("dark"); }
    @Test @Config(sdk = 29, qualifiers = "w480dp-h960dp-notnight-mdpi")
    public void lightPagesNavigateAndRender() throws Exception { capturePages("light"); }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void theQuietIndexFitsAStandardPhoneInDarkTheme() throws Exception {
        captureQuietIndex("dark");
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-notnight-mdpi")
    public void theQuietIndexFitsAStandardPhoneInLightTheme() throws Exception {
        captureQuietIndex("light");
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void compactReferencePagesRenderInDarkTheme() throws Exception { captureReferencePages("dark"); }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-notnight-mdpi")
    public void compactReferencePagesRenderInLightTheme() throws Exception { captureReferencePages("light"); }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void commentSheetOpacitySliderOnlyNeedsVideoOverlays() throws Exception {
        var opacity = Settings.COMMENT_SHEET_OPACITY;
        int before = opacity.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.videoOverlaysEnabled = false;
            assertNull(attachSection(activity, "COMMENTS").findPreference(opacity.key));
            SettingsStatus.videoOverlaysEnabled = true;
            SettingsStatus.commentToolsEnabled = false;
            opacity.save(70);
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            var row = (android.preference.EditTextPreference) page.findPreference(opacity.key);
            assertNotNull(row);
            assertTrue(row.isEnabled());
            ListView list = page.getView().findViewById(android.R.id.list);
            int position = positionOf(list, opacity.key);
            assertTrue(position >= 0);
            list.setSelection(position);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(list.performItemClick(list.getChildAt(position - list.getFirstVisiblePosition()),
                    position, list.getAdapter().getItemId(position)));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            var dialog = (android.app.AlertDialog) row.getDialog();
            View decor = dialog.getWindow().getDecorView();
            var slider = (SeekBar) viewWithContentDescription(decor, row.getTitle().toString());
            assertNotNull(slider);
            assertEquals(60, slider.getMax());
            assertEquals(30, slider.getProgress());
            UiCapture.save(decor, "comment-sheet-opacity.png", 390, 844);
            row.getEditText().setText("85");
            assertEquals(45, slider.getProgress());
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(85, opacity.savedValue().intValue());
        } finally {
            opacity.save(before);
        }
    }

    @Test @Config(sdk = 33, qualifiers = "w390dp-h844dp-night-mdpi")
    public void commentSheetBlurSitsUnderTheOpacityWithASliderFromOff() throws Exception {
        var blur = Settings.COMMENT_SHEET_BLUR;
        int before = blur.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.videoOverlaysEnabled = false;
            assertNull(attachSection(activity, "COMMENTS").findPreference(blur.key));
            SettingsStatus.videoOverlaysEnabled = true;
            blur.save(0);
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            var row = (android.preference.EditTextPreference) page.findPreference(blur.key);
            assertNotNull(row);
            assertTrue(row.isEnabled());
            assertTrue(row.getSummary().toString(), row.getSummary().toString().endsWith("Current: Off"));
            ListView list = page.getView().findViewById(android.R.id.list);
            int position = positionOf(list, blur.key);
            assertEquals("right under the opacity", positionOf(list, Settings.COMMENT_SHEET_OPACITY.key) + 1, position);
            list.setSelection(position);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(list.performItemClick(list.getChildAt(position - list.getFirstVisiblePosition()),
                    position, list.getAdapter().getItemId(position)));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            var dialog = (android.app.AlertDialog) row.getDialog();
            View decor = dialog.getWindow().getDecorView();
            var slider = (SeekBar) viewWithContentDescription(decor, row.getTitle().toString());
            assertNotNull(slider);
            assertEquals(100, slider.getMax());
            assertEquals(0, slider.getProgress());
            UiCapture.save(decor, "comment-sheet-blur.png", 390, 844);
            row.getEditText().setText("45");
            assertEquals(45, slider.getProgress());
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(45, blur.savedValue().intValue());
        } finally {
            blur.save(before);
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void sharePanelIsAvailableOnlyWithCommentTools() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            String key = Settings.COMMENT_SHARE_PANEL.key;
            SettingsStatus.commentToolsEnabled = false;
            assertNull(attachSection(activity, "COMMENTS").findPreference(key));
            SettingsStatus.commentToolsEnabled = true;
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            ListView list = page.getView().findViewById(android.R.id.list);
            int position = positionOf(list, key);
            assertTrue(position >= 0);
            list.setSelectionFromTop(position, 120);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(page.findPreference(key).isEnabled());
            UiCapture.save(page.getView(), "comment-share.png", 390, 844);
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void theBattleSwitchFollowsTheLiveFeedFilter() throws Exception {
        boolean before = Settings.LIVE_FEED_FILTER.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            String key = Settings.LIVE_HIDE_BATTLES.key;
            for (boolean active : new boolean[]{false, true}) {
                Settings.LIVE_FEED_FILTER.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "FEED_FILTER");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 166);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertEquals(active, page.findPreference(key).isEnabled());
                UiCapture.save(page.getView(), "battles-" + active + ".png", 390, 844);
            }
        } finally {
            Settings.LIVE_FEED_FILTER.save(before);
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void videoControlsFadeSliderAndNumberShareOneSavedValue() throws Exception {
        var opacity = Settings.FADE_CONTROLS_OPACITY;
        int before = opacity.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            opacity.save(40);
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            var row = (android.preference.EditTextPreference) page.findPreference(opacity.key);
            ListView list = page.getView().findViewById(android.R.id.list);
            int position = positionOf(list, opacity.key);
            assertTrue(position >= 0);
            list.setSelection(position);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(list.performItemClick(list.getChildAt(position - list.getFirstVisiblePosition()),
                    position, list.getAdapter().getItemId(position)));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            var dialog = (android.app.AlertDialog) row.getDialog();
            View decor = dialog.getWindow().getDecorView();
            View control = viewWithContentDescription(decor, row.getTitle().toString());
            assertTrue("Fade the video controls needs a labeled slider", control instanceof SeekBar);
            SeekBar slider = (SeekBar) control;
            assertEquals(100, slider.getMax());
            assertEquals(40, slider.getProgress());
            UiCapture.save(decor, "fade-video-controls.png", 390, 844);

            EditText field = row.getEditText();
            field.setText("63");
            assertEquals(63, slider.getProgress());
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(40, opacity.savedValue().intValue());

            assertTrue(list.performItemClick(list.getChildAt(position - list.getFirstVisiblePosition()),
                    position, list.getAdapter().getItemId(position)));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            dialog = (android.app.AlertDialog) row.getDialog();
            slider = (SeekBar) viewWithContentDescription(dialog.getWindow().getDecorView(), row.getTitle().toString());
            assertEquals(40, slider.getProgress());
            Bundle move = new Bundle();
            move.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 25f);
            assertTrue(slider.performAccessibilityAction(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), move));
            assertEquals("25", field.getText().toString());
            assertEquals(40, opacity.savedValue().intValue());
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(25, opacity.savedValue().intValue());
        } finally {
            opacity.save(before);
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void theEyeFadeRequiresTheButton() throws Exception {
        boolean before = Settings.INVISIBLE_CONTROLS_BUTTON.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            String key = Settings.INVISIBLE_CONTROLS_FADE_EYE.key;
            for (boolean active : new boolean[]{false, true}) {
                Settings.INVISIBLE_CONTROLS_BUTTON.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 180);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertEquals(active, page.findPreference(key).isEnabled());
                UiCapture.save(page.getView(), "eye-" + active + ".png", 390, 844);
            }
        } finally {
            Settings.INVISIBLE_CONTROLS_BUTTON.save(before);
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void gestureChoicesOnlyOfferClearDisplayWithTheHook() throws Exception {
        boolean taps = SettingsStatus.doubleTapEnabled;
        boolean swipes = SettingsStatus.swipeLeftEnabled;
        boolean clears = SettingsStatus.automaticClearDisplayEnabled;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.doubleTapEnabled = true;
            SettingsStatus.swipeLeftEnabled = true;
            for (boolean active : new boolean[]{true, false}) {
                SettingsStatus.automaticClearDisplayEnabled = active;
                TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
                assertNotNull(page.findPreference(Settings.DOUBLE_TAP_PROFILE.key));
                assertNotNull(page.findPreference(Settings.SWIPE_LEFT_PROFILE.key));
                assertNotNull(page.findPreference(Settings.COLLECTION_POPUP_CORNER.key));
                assertEquals(active, page.findPreference(Settings.DOUBLE_TAP_WHEN.key) != null);
                assertEquals(active, page.findPreference(Settings.SWIPE_LEFT_WHEN.key) != null);
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, Settings.DOUBLE_TAP_PROFILE.key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 90);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                UiCapture.save(page.getView(), "gestures-" + active + ".png", 390, 844);
            }
        } finally {
            SettingsStatus.doubleTapEnabled = taps;
            SettingsStatus.swipeLeftEnabled = swipes;
            SettingsStatus.automaticClearDisplayEnabled = clears;
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void watermarkChoicesCanBeTurnedOnAndOff() throws Exception {
        boolean enabled = SettingsStatus.advancedDownloadsEnabled;
        boolean before = Settings.DOWNLOAD_WATERMARK_BUTTONS.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.advancedDownloadsEnabled = true;
            String key = Settings.DOWNLOAD_WATERMARK_BUTTONS.key;
            for (boolean active : new boolean[]{false, true}) {
                Settings.DOWNLOAD_WATERMARK_BUTTONS.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "DOWNLOADS");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 220);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertTrue(page.findPreference(key).isEnabled());
                UiCapture.save(page.getView(), "watermark-" + active + ".png", 390, 844);
            }
        } finally {
            Settings.DOWNLOAD_WATERMARK_BUTTONS.save(before);
            SettingsStatus.advancedDownloadsEnabled = enabled;
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void menuChoicesStaySeparate() throws Exception {
        boolean enabled = SettingsStatus.shareSheetEnabled;
        boolean before = Settings.LONG_PRESS_FULL_HEIGHT.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.shareSheetEnabled = true;
            String key = Settings.LONG_PRESS_FULL_HEIGHT.key;
            for (boolean active : new boolean[]{false, true}) {
                Settings.LONG_PRESS_FULL_HEIGHT.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "SHARE");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 220);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertTrue(page.findPreference(key).isEnabled());
                UiCapture.save(page.getView(), "menu-layout-" + active + ".png", 390, 844);
            }
        } finally {
            Settings.LONG_PRESS_FULL_HEIGHT.save(before);
            SettingsStatus.shareSheetEnabled = enabled;
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void hashtagButtonCanBeHiddenSeparately() throws Exception {
        boolean enabled = SettingsStatus.hideSoundPageButtonsEnabled;
        boolean before = Settings.HIDE_HASHTAG_BUTTON.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.hideSoundPageButtonsEnabled = true;
            String key = Settings.HIDE_HASHTAG_BUTTON.key;
            for (boolean active : new boolean[]{false, true}) {
                Settings.HIDE_HASHTAG_BUTTON.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 220);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertTrue(page.findPreference(key).isEnabled());
                UiCapture.save(page.getView(), "hashtag-" + active + ".png", 390, 844);
            }
        } finally {
            Settings.HIDE_HASHTAG_BUTTON.save(before);
            SettingsStatus.hideSoundPageButtonsEnabled = enabled;
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void followingStoryOrderHasItsOwnInboxSwitch() throws Exception {
        var setting = Settings.SHOW_NEWEST_FOLLOWING_STORIES;
        boolean before = setting.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.storyTrayLayoutEnabled = true;
            SettingsStatus.followingStoryOrderEnabled = false;
            assertNull(attachSection(activity, "INBOX").findPreference(setting.key));
            SettingsStatus.followingStoryOrderEnabled = true;
            for (boolean active : new boolean[]{false, true}) {
                setting.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "INBOX");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, setting.key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 220);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertEquals(active, ((android.preference.SwitchPreference) page.findPreference(setting.key)).isChecked());
                UiCapture.save(page.getView(), "following-stories-" + active + ".png", 390, 844);
            }
        } finally {
            setting.save(before);
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void storyEndCardsUseOneInboxSwitch() throws Exception {
        boolean enabled = SettingsStatus.storyUploadCardEnabled;
        boolean before = Settings.HIDE_STORY_UPLOAD_CARD.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.storyUploadCardEnabled = true;
            String key = Settings.HIDE_STORY_UPLOAD_CARD.key;
            for (boolean active : new boolean[]{false, true}) {
                Settings.HIDE_STORY_UPLOAD_CARD.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "INBOX");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 220);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertTrue(page.findPreference(key).isEnabled());
                assertEquals(active, app.morphe.extension.tiktok.inbox.InboxFilter.dropStoryUploadCard("homepage_follow"));
                assertEquals(active, app.morphe.extension.tiktok.inbox.InboxFilter.dropStoryUploadCard(new Object()));
                UiCapture.save(page.getView(), "story-end-" + active + ".png", 390, 844);
            }
        } finally {
            Settings.HIDE_STORY_UPLOAD_CARD.save(before);
            SettingsStatus.storyUploadCardEnabled = enabled;
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void musicCanPlayWithOrWithoutTheVideoSound() throws Exception {
        boolean enabled = SettingsStatus.feedMuteEnabled;
        boolean before = Settings.MIX_AUDIO.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.feedMuteEnabled = true;
            String key = Settings.MIX_AUDIO.key;
            for (boolean active : new boolean[]{false, true}) {
                Settings.MIX_AUDIO.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "PLAYBACK");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 220);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertTrue(page.findPreference(key).isEnabled());
                UiCapture.save(page.getView(), "mix-" + active + ".png", 390, 844);
            }
        } finally {
            Settings.MIX_AUDIO.save(before);
            SettingsStatus.feedMuteEnabled = enabled;
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void ownLikeCountsRequireHidingCommentLikes() throws Exception {
        boolean enabled = SettingsStatus.commentToolsEnabled;
        boolean before = Settings.HIDE_COMMENT_LIKE_COUNT.savedValue();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.commentToolsEnabled = true;
            String key = Settings.KEEP_OWN_COMMENT_LIKE_COUNT.key;
            for (boolean active : new boolean[]{false, true}) {
                Settings.HIDE_COMMENT_LIKE_COUNT.save(active);
                TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
                ListView list = page.getView().findViewById(android.R.id.list);
                int position = positionOf(list, key);
                assertTrue(position >= 0);
                list.setSelectionFromTop(position, 200);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertEquals(active, page.findPreference(key).isEnabled());
                UiCapture.save(page.getView(), "own-likes-" + active + ".png", 390, 844);
            }
        } finally {
            Settings.HIDE_COMMENT_LIKE_COUNT.save(before);
            SettingsStatus.commentToolsEnabled = enabled;
        }
    }

    @Test @Config(sdk = 29, qualifiers = "w390dp-h844dp-night-mdpi")
    public void stickerFiltersAreTogetherInCommentTools() throws Exception {
        boolean enabled = SettingsStatus.commentToolsEnabled;
        String[] keys = {"block_sticker_from_comment", "blocked_sticker_ids",
                "hide_trending_sticker_tab", "hide_trending_sticker_comments"};
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.commentToolsEnabled = false;
            TikTokPreferenceFragment without = attachSection(activity, "COMMENTS");
            for (String key : keys) assertNull(without.findPreference(key));
            SettingsStatus.commentToolsEnabled = true;
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            ListView list = page.getView().findViewById(android.R.id.list);
            for (String key : keys) assertNotNull(key, page.findPreference(key));
            list.setSelectionFromTop(positionOf(list, keys[0]), 80);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            for (String key : keys) {
                int index = positionOf(list, key);
                assertNotNull(key, list.getChildAt(index - list.getFirstVisiblePosition()));
            }
            UiCapture.save(page.getView(), "comment-stickers.png", 390, 844);
        } finally {
            SettingsStatus.commentToolsEnabled = enabled;
        }
    }

    private void captureReferencePages(String theme) throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            layout(home.getView(), 390, 844);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(home.findPreference("quick_setups"));
            View header = home.getView().findViewWithTag("hushfeed_page_header");
            assertTrue("the oversized home header returned", header.getHeight() <= 64);
            UiCapture.save(home.getView(), "reference/" + theme + "/home.png", 390, 844);
            TikTokPreferenceFragment playback = openMenu(activity, home, "section_playback");
            layout(playback.getView(), 390, 844);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            UiCapture.save(playback.getView(), "reference/" + theme + "/playback.png", 390, 844);
            collapseMenu(activity, home, "section_playback");
        }
    }

    private void captureQuietIndex(String theme) throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            layout(home.getView(), 390, 844);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ListView list = home.getView().findViewById(android.R.id.list);
            assertNull("Quick setups returned to home", home.findPreference("quick_setups"));
            assertEquals("the removed preset row still occupies the list", -1, positionOf(list, "quick_setups"));
            assertTrue("the first destination no longer shows without scrolling",
                    positionOf(list, menuRows(home).get(0).getKey()) <= list.getLastVisiblePosition());
            for (var row : menuRows(home)) {
                assertTrue("the root row returned to the oversized card layout", row.isCompact());
            }
            TextView heading = home.getView().findViewWithTag("hushfeed_page_title");
            assertTextFits(heading);
            assertRootRowsReadable(list);
            assertTrue("the saving and sharing destinations still need a scroll on a standard phone",
                    positionOf(list, "section_share") <= list.getLastVisiblePosition());
            UiCapture.save(home.getView(), "pages/" + theme + "/settings-quiet-index.png", 390, 844);
        }
    }

    private void capturePages(String theme) throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.DEFAULT_SPEED_ENABLED.get();
            for (var setting : app.morphe.extension.shared.settings.Setting.allLoadedSettings()) setting.resetToDefault();
            Settings.AUTO_ADVANCE.save(false);
            Settings.DEFAULT_SPEED_ENABLED.save(true);
            Settings.DEFAULT_SPEED.save("1.5");
            // The Diagnostics capture is meant to show what a hook report looks like. An empty
            // registry renders "nothing has been looked up yet", which is the one state that
            // says nothing about the feature, so the surfaces are seeded the way a few minutes
            // of use would leave them.
            HookStatus.clear();
            HookStatus.bound("overlay", "cover");
            HookStatus.bound("overlay", "caption");
            HookStatus.bound("comments", "like_button");
            HookStatus.missingViewId("comments", "jlk");
            TikTokPreferenceFragment home = new TikTokPreferenceFragment();
            activity.getFragmentManager().beginTransaction().replace(android.R.id.content, home).commit();
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            UiCapture.save(home.getView(), "pages/" + theme + "/settings.png");
            // The rest of the home page: the headings further down, the Hushfeed group with the
            // status card and Pause, and the report and Ko-fi rows at the end.
            ListView homeList = home.getView().findViewById(android.R.id.list);
            homeList.setSelection(homeList.getCount() - 1);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            UiCapture.save(home.getView(), "pages/" + theme + "/settings-end.png");
            homeList.setSelection(0);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            TikTokPreferenceFragment about = openMenu(activity, home, "hub_about");
            assertTrue(menuGroup(about, "hub_about").isExpanded());
            UiCapture.save(about.getView(), "pages/" + theme + "/hub-about.png");
            collapseMenu(activity, home, "hub_about");
            for (int i = 0; i < SECTIONS.length; i++) {
                Preference menu = home.findPreference("section_" + SECTIONS[i].toLowerCase(java.util.Locale.ROOT));
                assertNotNull("Missing menu: " + SECTIONS[i], menu);
                assertEquals(TITLES[i], String.valueOf(menu.getTitle()));
                TikTokPreferenceFragment page = openMenu(activity, home, menu.getKey());
                SettingsMenuPreference group = menuGroup(page, menu.getKey());
                assertTrue(group.isExpanded());
                assertTrue(group.getPreferenceCount() > 0);
                if ("BACKUP".equals(SECTIONS[i])) {
                    assertNull("Quick setups recovery returned to Backup", page.findPreference("action_quick_setups_home"));
                    for (int action = 7311; action <= 7314; action++)
                        assertNotNull("a backup action was removed", page.findPreference("settings_backup_" + action));
                }
                String name = "pages/" + theme + "/" + SECTIONS[i].toLowerCase(java.util.Locale.ROOT);
                UiCapture.save(page.getView(), name + ".png");
                ListView list = page.getView().findViewById(android.R.id.list);
                if ("PRIVACY".equals(SECTIONS[i])) {
                    int root = positionOf(list, Settings.HIDE_ROOT.key);
                    assertTrue("the root privacy control is missing", root > 0);
                    list.setSelectionFromTop(Math.max(0, root - 2), 70);
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    UiCapture.save(page.getView(), name + "-device.png");
                }
                if ("SHARE".equals(SECTIONS[i])) {
                    for (int row = 0; row < list.getCount(); row++) {
                        Object item = list.getAdapter().getItem(row);
                        if (item instanceof Preference) {
                            assertNotEquals("The removed friend-send confirmation returned to the tour",
                                    "Confirm before sending to a friend",
                                    String.valueOf(((Preference) item).getTitle()));
                        }
                    }
                }
                if ("PLAYBACK".equals(SECTIONS[i])) {
                    // The Player card, from its heading: the bar, the frame, the sound and
                    // background play. The file keeps its old name so the README link holds.
                    int player = positionOf(list, Settings.SHOW_SEEKBAR.key);
                    assertTrue("the Player controls are missing", player > 0);
                    list.setSelectionFromTop(player - 1, 70);
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    UiCapture.save(page.getView(), name + "-sound.png");
                }
                list.setSelection(positionOf(list, group.getKey()) + group.getPreferenceCount());
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                UiCapture.save(page.getView(), name + "-end.png");
                collapseMenu(activity, home, menu.getKey());
            }
        }
    }

    @Test public void aPressStaysInsideTheCardTheRowIsPartOf() throws Exception {
        // The ripple mask was an opaque rectangle while the row draws a rounded card, so a press
        // at the corner of a card's first or last row filled the transparent notch outside it.
        // The mask has to be the shape the row draws: rounded where the card is, square where
        // the row meets its neighbour.
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            float radius = app.morphe.extension.tiktok.settings.preference.SettingsUi
                    .dp(activity, 0);

            for (boolean[] ends : new boolean[][]{{true, false}, {false, true},
                    {true, true}, {false, false}}) {
                var mask = (android.graphics.drawable.GradientDrawable)
                        app.morphe.extension.tiktok.settings.preference.SettingsUi
                                .groupRowMask(activity, ends[0], ends[1]);
                float[] radii = mask.getCornerRadii();
                assertNotNull("the flat row mask is missing", radii);
                float top = ends[0] ? radius : 0f;
                float bottom = ends[1] ? radius : 0f;
                assertEquals("the top of a first=" + ends[0] + " row", top, radii[0], 0.01f);
                assertEquals(top, radii[3], 0.01f);
                assertEquals("the bottom of a last=" + ends[1] + " row", bottom, radii[4], 0.01f);
                assertEquals(bottom, radii[7], 0.01f);
            }
        }
    }

    @Test
    @Config(sdk = 28, qualifiers = "xhdpi")
    public void theHandDrawnGlyphsMirrorAndAreDrawnInDp() throws Exception {
        // Two things, both invisible on the captured screenshots because those are density 1.
        // The containers mirror by margin and gravity, so an Arabic or Hebrew reader had a left
        // pointing back arrow at the right edge and chevrons pointing back into the text. And
        // Paint.setStrokeWidth takes canvas pixels, so on a dense screen the menu tile's lines
        // came out under a dp wide beside 40sp type.
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            float density = activity.getResources().getDisplayMetrics().density;
            assertTrue("the fixture is not a dense screen, so this proves nothing", density >= 2f);

            var back = new app.morphe.extension.tiktok.settings.preference
                    .SettingsHeaderPreference.BackDrawable(activity);
            var chevron = new app.morphe.extension.tiktok.settings.preference
                    .SettingsMenuPreference.ChevronDrawable(activity);

            assertTrue("the back arrow does not mirror", back.isAutoMirrored());
            assertTrue("the chevron does not mirror", chevron.isAutoMirrored());

            assertEquals("the back arrow is a hairline on a dense screen",
                    2.1f * density, strokeOf(back), 0.01f);
            assertEquals("the chevron is a hairline on a dense screen",
                    1.8f * density, strokeOf(chevron), 0.01f);
            assertTrue("the chevron is under 2dp wide", strokeOf(chevron) >= 2f);

            // And the glyph itself turns round, rather than only its container. Declaring
            // isAutoMirrored is a promise; this is the drawing that keeps it. Drawn both ways
            // and compared against its own mirror image, which is what turning round means and
            // needs no opinion about which end is the point.
            assertTrue("the back arrow draws the same picture in both directions",
                    isHorizontalMirror(back));
            assertTrue("the chevron draws the same picture in both directions",
                    isHorizontalMirror(chevron));
        }
    }

    @Test
    public void everyMenuIconIsItsOwnPicture() {
        // Feed screen and App wore the same sliders glyph for a release, which defeats the point
        // of an icon column. Every tile is drawn and compared with every other one.
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            java.util.Map<String, int[]> pictures = new java.util.LinkedHashMap<>();
            for (var icon : app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference.Icon.values()) {
                var row = new app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference(
                        activity, "row", "summary", icon, preference -> true);
                pictures.put(icon.name(), render(row.getIcon(), View.LAYOUT_DIRECTION_LTR, 48));
            }
            for (var first : pictures.entrySet()) {
                for (var second : pictures.entrySet()) {
                    if (first.getKey().compareTo(second.getKey()) >= 0) continue;
                    assertTrue(first.getKey() + " and " + second.getKey() + " draw the same picture",
                            !java.util.Arrays.equals(first.getValue(), second.getValue()));
                }
            }
        }
    }

    /** The stroke the drawable's own paint carries. */
    private static float strokeOf(android.graphics.drawable.Drawable drawable) throws Exception {
        var field = drawable.getClass().getDeclaredField("paint");
        field.setAccessible(true);
        return ((android.graphics.Paint) field.get(drawable)).getStrokeWidth();
    }

    /**
     * Whether the glyph drawn in a mirrored layout is the mirror image of the one drawn plainly.
     *
     * <p>That is what turning round means, and it holds whichever end is the point, so the test
     * does not have to have an opinion about the shape. Fails if either the negation in draw()
     * or the mirroring itself is taken out.
     */
    private static boolean isHorizontalMirror(android.graphics.drawable.Drawable glyph) {
        int size = 48;
        int[] ltr = render(glyph, View.LAYOUT_DIRECTION_LTR, size);
        int[] rtl = render(glyph, View.LAYOUT_DIRECTION_RTL, size);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int drawn = android.graphics.Color.alpha(ltr[y * size + x]);
                int mirrored = android.graphics.Color.alpha(rtl[y * size + (size - 1 - x)]);
                // Anti-aliasing along the diagonal costs a few levels. Measured on
                // this fixture: 2302 of the 2304 pixels match exactly and the worst
                // pair is 16 apart, so 24 is antialiasing and anything above it is
                // a different picture.
                if (Math.abs(drawn - mirrored) > 24) return false;
            }
        }
        // And the two are not simply the same picture, which they would be for a glyph that
        // never turned round and happens to be symmetric.
        for (int index = 0; index < ltr.length; index++) {
            if (ltr[index] != rtl[index]) return true;
        }
        return false;
    }

    private static int[] render(
            android.graphics.drawable.Drawable glyph, int direction, int size) {
        glyph.setBounds(0, 0, size, size);
        glyph.setLayoutDirection(direction);
        var bitmap = android.graphics.Bitmap.createBitmap(
                size, size, android.graphics.Bitmap.Config.ARGB_8888);
        glyph.draw(new android.graphics.Canvas(bitmap));
        int[] pixels = new int[size * size];
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size);
        bitmap.recycle();
        return pixels;
    }

    @Test public void aLongPageTitleLeavesRoomForThePageAtAnyTextScale() throws Exception {
        // Display headings cap their rendered growth so that the page stays reachable at 2x.
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            float original = configuration.fontScale;
            try {
                configuration.fontScale = 1.0f;
                assertEquals("the ordinary scale should match the compact heading", 22,
                        app.morphe.extension.tiktok.settings.preference.SettingsHeaderPreference
                                .headingSizeSp(activity));

                configuration.fontScale = 2.0f;
                int large = app.morphe.extension.tiktok.settings.preference
                        .SettingsHeaderPreference.headingSizeSp(activity);
                assertTrue("the title still fills the screen at 2x: " + large, large <= 22);
                assertTrue("the title shrank past readable: " + large, large >= 20);
                assertTrue("the rendered height grew by more than a third",
                        large * 2.0f <= 34 * 1.35f);
            } finally {
                configuration.fontScale = original;
            }
        }
    }

    @Test public void theSimSwitchOnlyPromisesTheRowsThatArePresent() throws Exception {
        // The operator rows are added only when the SIM spoof patch is in the bundle, and the
        // switch's summary promised "the selected country and operator values" either way.
        try (var owner = Robolectric.buildActivity(
                app.morphe.extension.tiktok.interaction.GestureActionsTest.TestActivity.class)
                .setup()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            boolean original = app.morphe.extension.tiktok.settings.SettingsStatus
                    .simSpoofEnabled;
            try {
                app.morphe.extension.tiktok.settings.SettingsStatus.simSpoofEnabled = false;
                assertTrue("a bundle without the patch still promised the carrier rows",
                        !summaryOfSimSwitch(activity).contains("carrier"));

                app.morphe.extension.tiktok.settings.SettingsStatus.simSpoofEnabled = true;
                assertTrue("a bundle with the patch stopped naming the carrier rows",
                        summaryOfSimSwitch(activity).contains("carrier"));
            } finally {
                app.morphe.extension.tiktok.settings.SettingsStatus.simSpoofEnabled = original;
            }
        }
    }

    private static String summaryOfSimSwitch(Activity activity) {
        var host = (android.preference.PreferenceActivity) activity;
        var screen = host.getPreferenceManager().createPreferenceScreen(activity);
        new app.morphe.extension.tiktok.settings.preference.categories
                .SimSpoofPreferenceCategory(activity, screen);
        var row = screen.findPreference(
                app.morphe.extension.tiktok.settings.Settings.SIM_SPOOF.key);
        assertNotNull("the SIM switch is not on the page", row);
        return String.valueOf(row.getSummary());
    }

    @Test public void everyDialogActionIsPressableAndReadsAsAButton() throws Exception {
        // The flat actions in the hand built dialogs are TextViews with a click listener, so
        // TalkBack read them as labels rather than as something to press, and the two pickers
        // gave them about 35dp of touch height against a 48dp guideline. Asserted at the one
        // point every one of them goes through.
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);

            for (boolean primary : new boolean[]{true, false}) {
                android.widget.TextView action = new android.widget.TextView(activity);
                action.setText("Save");
                app.morphe.extension.tiktok.settings.preference.SettingsUi
                        .styleTextAction(action, primary);

                int expected = app.morphe.extension.tiktok.settings.preference.SettingsUi
                        .dp(activity, 48);
                assertEquals("a dialog action under the touch guideline",
                        expected, action.getMinimumHeight());
                assertEquals(expected, action.getMinimumWidth());

                var info = android.view.accessibility.AccessibilityNodeInfo.obtain();
                action.onInitializeAccessibilityNodeInfo(info);
                assertEquals("a screen reader would read this as text",
                        android.widget.Button.class.getName(),
                        String.valueOf(info.getClassName()));

                // Weight has to follow rank from whatever face the caller built. The hand-built
                // actions are made bold and then styled, and setTypeface(tf, NORMAL) keeps the
                // face it is handed, so a secondary action stayed as heavy as a primary one and
                // went on reading as the action to take.
                android.widget.TextView built = app.morphe.extension.tiktok.settings.preference
                        .SettingsUi.text(activity, "Save", 14, 0xFFFFFFFF,
                                android.graphics.Typeface.BOLD);
                assertTrue("the fixture did not start from a bold face",
                        built.getTypeface().isBold());
                app.morphe.extension.tiktok.settings.preference.SettingsUi
                        .styleTextAction(built, primary);
                assertEquals("a " + (primary ? "primary" : "secondary")
                                + " action is not the weight its rank calls for",
                        primary, built.getTypeface().isBold());
                assertFalse("a secondary action was faked bold instead",
                        !primary && built.getPaint().isFakeBoldText());
            }
        }
    }

    @Test public void renderedControlsSaveAndOpenTheirNativeEditors() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.AUTO_ADVANCE.save(false);
            // The speed picker is live only while its switch is on; it greys with it off.
            Settings.DEFAULT_SPEED_ENABLED.save(true);
            TikTokPreferenceFragment page = attachSection(activity, "PLAYBACK");
            UiCapture.save(page.getView(), "pages/dark/playback-controls.png");
            ListView list = page.getView().findViewById(android.R.id.list);
            int autoAdvancePosition = positionOf(list, "auto_advance");
            assertTrue(autoAdvancePosition >= 0);
            list.setSelection(autoAdvancePosition);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(list.performItemClick(list.getChildAt(autoAdvancePosition - list.getFirstVisiblePosition()), autoAdvancePosition,
                    list.getAdapter().getItemId(autoAdvancePosition)));
            // Restart feedback changes the root hierarchy. Let the adapter rebuild before
            // looking up the next row's position.
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(Settings.AUTO_ADVANCE.get());
            int defaultSpeedPosition = positionOf(list, "default_speed");
            assertTrue(defaultSpeedPosition >= 0);
            list.setSelection(defaultSpeedPosition);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Preference speed = (Preference) list.getItemAtPosition(defaultSpeedPosition);
            assertEquals("default_speed", speed.getKey());
            assertTrue(speed instanceof android.preference.ListPreference);
            assertTrue("the speed picker is disabled despite its enabled parent", speed.isEnabled());
            View speedRow = list.getChildAt(defaultSpeedPosition - list.getFirstVisiblePosition());
            assertNotNull("the speed picker was not laid out", speedRow);
            assertTrue(list.performItemClick(speedRow, defaultSpeedPosition,
                    list.getAdapter().getItemId(defaultSpeedPosition)));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            android.app.AlertDialog dialog = (android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull("the speed picker did not open its native dialog", dialog);
            assertTrue(dialog.isShowing());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            UiCapture.save(dialog.getWindow().getDecorView(), "pages/dark/speed-picker.png");
            ListView choices = dialog.getListView();
            int selected = -1;
            int unselected = -1;
            for (int position = 0; position < choices.getChildCount(); position++) {
                CheckedTextView row = findCheckedTextView(choices.getChildAt(position));
                if (row != null && row.isChecked()) selected = position;
                if (row != null && !row.isChecked() && unselected < 0) unselected = position;
            }
            assertTrue(selected >= 0);
            assertTrue(unselected >= 0);
            assertChoiceIndicator(choices, selected, true, true);
            assertChoiceIndicator(choices, unselected, false, true);
            choices.performItemClick(null, 0, choices.getAdapter().getItemId(0));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("0.5", Settings.DEFAULT_SPEED.get());
            assertFalse(dialog.isShowing());
        } finally {
            Settings.DEFAULT_SPEED_ENABLED.resetToDefault();
        }
    }

    @Test public void settingsSearchFindsTranslatedControlAndOpensOriginal() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Search settings");
            assertNotNull(search);
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            EditText input = (EditText) page.getView().findViewWithTag("settings_search_input");
            assertNotNull(input);
            input.setText("video length");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            UiCapture.save(page.getView(), "pages/dark/search.png");
            java.util.List<android.widget.EditText> editors = new java.util.ArrayList<>();
            collectEditors(page.getView(), editors);
            assertEquals(1, editors.size());
            Preference result = findPreference(page.getPreferenceScreen(), "Maximum video length");
            assertNotNull(result);
            assertTrue(String.valueOf(result.getSummary()).startsWith("Feed filter"));

            assertTrue(result.getOnPreferenceClickListener().onPreferenceClick(result));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            TikTokPreferenceFragment targetPage = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            assertSame(home, targetPage);
            assertTrue(menuGroup(targetPage, "section_feed_filter").isExpanded());
            assertTrue(targetPage.findPreference("action_search_settings") instanceof SettingsSearchEntryPreference);
            assertEquals(0, activity.getFragmentManager().getBackStackEntryCount());
            ListView list = targetPage.getView().findViewById(android.R.id.list);
            int targetPosition = positionOf(list, "max_video_seconds");
            assertTrue(targetPosition >= 0);
            assertTrue(list.getFirstVisiblePosition() <= targetPosition);
            assertTrue(list.getLastVisiblePosition() >= targetPosition);
            int childIndex = targetPosition - list.getFirstVisiblePosition();
            if (childIndex >= 0 && childIndex < list.getChildCount()) {
                View row = list.getChildAt(childIndex);
                assertTrue("the target row sits flush at the top with no context above it",
                        row.getTop() > list.getPaddingTop());
            }
        }
    }

    /** A row greyed until its switch is on is found too; its page says which switch that is. */
    @Test public void settingsSearchFindsARowWaitingOnItsSwitch() throws Exception {
        Settings.AUTO_ADVANCE.save(false);
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Search settings");
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            ((EditText) page.getView().findViewWithTag("settings_search_input")).setText("session limit");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNotNull("a row greyed by its switch dropped out of search",
                    findPreference(page.getPreferenceScreen(), "Auto-advance session limit"));
        } finally {
            Settings.AUTO_ADVANCE.resetToDefault();
        }
    }

    /**
     * Pause keeps its stable setting key, and locating it closes search and opens Pause and
     * diagnostics, the page it's on, on the same list.
     */
    @Test public void settingsSearchOpensPauseHushfeedOnItsPage() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Search settings");
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            EditText input = (EditText) page.getView().findViewWithTag("settings_search_input");
            input.setText("pause");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Preference result = findPreference(page.getPreferenceScreen(), "Pause Hushfeed");
            assertNotNull(result);

            assertTrue(result.getOnPreferenceClickListener().onPreferenceClick(result));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            TikTokPreferenceFragment targetPage = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            assertSame(home, targetPage);
            assertTrue(targetPage.findPreference("action_search_settings") instanceof SettingsSearchEntryPreference);
            assertEquals(0, activity.getFragmentManager().getBackStackEntryCount());
            ListView list = targetPage.getView().findViewById(android.R.id.list);
            assertTrue(positionOf(list, app.morphe.extension.shared.settings.BaseSettings.PAUSED.key) >= 0);
            assertTrue("Pause and diagnostics didn't open", menuGroup(targetPage, "section_diagnostics").isExpanded());

            // Search has closed: Back leaves the page for the main page, and Back there leaves settings.
            list.setSelection(0);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            android.view.ViewGroup toolbar = targetPage.getView().findViewWithTag("hushfeed_toolbar");
            assertTrue(toolbar.getChildAt(0).performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse("Back on the page left settings", activity.isFinishing());
            assertFalse(menuGroup(targetPage, "section_diagnostics").isExpanded());
            assertTrue(toolbar.getChildAt(0).performClick());
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue("the Back arrow returned to a stale search destination", activity.isFinishing());
        }
    }

    @Test @Config(qualifiers = "de-rDE-w480dp-h960dp-night-mdpi")
    public void settingsSearchUsesGermanTextAndClearState() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Einstellungen durchsuchen");
            assertNotNull(search);
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            EditText input = (EditText) page.getView().findViewWithTag("settings_search_input");
            assertNotNull(input);
            input.setText("Videolänge");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Preference result = findPreference(page.getPreferenceScreen(), "Maximale Videolänge");
            assertNotNull(result);
            assertTrue(String.valueOf(result.getSummary()).startsWith("Feed-Filter"));

            input.setText("kein Treffer");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNotNull(findPreference(page.getPreferenceScreen(), "Keine passenden Einstellungen"));
            View clear = page.getView().findViewWithTag("settings_search_clear");
            assertNotNull(clear);
            assertTrue(clear.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("", input.getText().toString());
            assertNotNull(findPreference(page.getPreferenceScreen(), "Tippe zum Suchen"));
            ((ListView) page.getView().findViewById(android.R.id.list)).setSelection(0);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            View toolbar = page.getView().findViewWithTag("hushfeed_toolbar");
            assertNotNull(toolbar);
            assertTrue(((android.view.ViewGroup) toolbar).getChildAt(0).performClick());
            activity.getFragmentManager().executePendingTransactions();
            assertSame(home, activity.getFragmentManager().findFragmentById(android.R.id.content));
        }
    }

    @Test @Config(qualifiers = "in-rID-w480dp-h960dp-night-mdpi")
    public void settingsSearchUsesIndonesianTextAndCategoryContext() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Cari setelan");
            assertNotNull(search);
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            EditText input = (EditText) page.getView().findViewWithTag("settings_search_input");
            assertNotNull(input);
            input.setText("Durasi video maksimum");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Preference result = findPreference(page.getPreferenceScreen(), "Durasi video maksimum");
            assertNotNull(result);
            assertTrue(String.valueOf(result.getSummary()).startsWith("Filter feed"));
        }
    }

    @Test public void settingsSearchExcludesStatusGatedControls() throws Exception {
        SettingsStatus.feedFilterEnabled = false;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Search settings");
            assertNotNull(search);
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            EditText input = (EditText) page.getView().findViewWithTag("settings_search_input");
            // Not just "video length": Show video length on profile grids matches that, and its patch is present here.
            input.setText("maximum video length");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(findPreference(page.getPreferenceScreen(), "Maximum video length"));
            assertNotNull(findPreference(page.getPreferenceScreen(), "No matching settings"));
        }
    }

    @Test public void theFeedFilterPageOpensOnItsFiltersWithNoPreset() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "FEED_FILTER");
            assertNull("the Calm feed preset is back on the page", page.findPreference("calm_feed_preset"));
            assertNull("the Quick setup heading is back on the page",
                    findPreference(page.getPreferenceScreen(), "Quick setup"));
            assertNotNull(page.findPreference(Settings.REMOVE_ADS.key));
        }
    }

    @Test public void adControlsStayTogetherBeforeOtherPostKinds() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "FEED_FILTER");
            ListView list = page.getView().findViewById(android.R.id.list);

            int removeAds = positionOf(list, Settings.REMOVE_ADS.key);
            int commission = positionOf(list, Settings.HIDE_CREATOR_COMMISSION.key);
            int partnerships = positionOf(list, Settings.HIDE_PAID_PARTNERSHIP.key);
            int promotionalMusic = positionOf(list, Settings.HIDE_PROMOTIONAL_MUSIC.key);
            int onProfiles = positionOf(list, Settings.HIDE_PROMOTION_ON_PROFILES.key);
            int shop = positionOf(list, Settings.HIDE_SHOP.key);
            assertTrue(removeAds >= 0);
            assertEquals(removeAds + 1, commission);
            assertEquals(commission + 1, partnerships);
            assertEquals(partnerships + 1, promotionalMusic);
            assertEquals(promotionalMusic + 1, onProfiles);
            assertTrue("the ad controls were scattered among unrelated post types",
                    onProfiles < shop);
        }
    }

    @Test public void appProfileSectionOffersTheRewardsShortcutDeclutterControl() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "BEHAVIOR");
            Preference rewards = page.findPreference(Settings.HIDE_PROFILE_REWARDS_SHORTCUT.key);
            assertNotNull(rewards);
            assertEquals("Hide the rewards shortcut", rewards.getTitle());
            assertTrue(String.valueOf(rewards.getSummary()).contains("Add friends"));
        }
    }

    @Test public void localCreatorEditorFiltersAndRemovesIndividualEntries() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.LOCAL_HIDDEN_CREATORS.save("alpha, beta");
            TikTokPreferenceFragment page = attachSection(activity, "FEED_FILTER");
            Preference preference = page.findPreference("local_hidden_creators");
            assertNotNull(preference);
            ListView list = page.getView().findViewById(android.R.id.list);
            int position = positionOf(list, "local_hidden_creators");
            assertTrue(position >= 0);
            list.setSelection(position);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(list.performItemClick(list.getChildAt(position - list.getFirstVisiblePosition()), position,
                    list.getAdapter().getItemId(position)));
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            android.app.AlertDialog dialog = (android.app.AlertDialog)
                    org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            EditText search = dialog.getWindow().getDecorView().findViewWithTag("creator_list_search");
            assertNotNull(search);
            search.setText("beta");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            UiCapture.save(dialog.getWindow().getDecorView(), "pages/dark/creator-list.png");
            View remove = dialog.getWindow().getDecorView().findViewWithTag("creator_remove_beta");
            assertNotNull(remove);
            assertTrue(remove.performClick());
            EditText add = dialog.getWindow().getDecorView().findViewWithTag("creator_list_add");
            assertNotNull(add);
            add.setText("gamma");
            View addButton = dialog.getWindow().getDecorView().findViewWithTag("creator_list_add_button");
            assertNotNull(addButton);
            assertTrue(addButton.performClick());
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("alpha, gamma", Settings.LOCAL_HIDDEN_CREATORS.get());
            Settings.LOCAL_HIDDEN_CREATORS.save("");
        }
    }

    @Test @Config(qualifiers = "de-rDE-w480dp-h960dp-night-mdpi", fontScale = 2f)
    public void aPagesHeadIsASpacerAndGivesARecycledMenuRowItsLayoutBack() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsMenuPreference menu = new SettingsMenuPreference(activity, "Kommentare", "",
                    SettingsMenuPreference.Icon.COMMENTS, row -> true);
            menu.setHero(true);
            menu.setSelectable(false);
            View row = menu.getView(null, null);
            TextView title = row.findViewById(android.R.id.title);
            View labels = (View) title.getParent();
            View frame = row.findViewById(android.R.id.icon_frame);
            // HushGram's 2026-12-28 pages: the bar names the page, so its head is about 10 dp of air.
            row.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            row.layout(0, 0, 480, row.getMeasuredHeight());
            assertEquals("the page's head isn't a 10 dp spacer", 10, row.getHeight());
            assertEquals(View.GONE, title.getVisibility());
            assertEquals(View.GONE, frame.getVisibility());
            menu.setHero(false);
            menu.setSelectable(true);
            menu.setCompact(true);
            assertSame(row, menu.getView(row, null));
            layout(row, 320, 140);
            assertTrue(frame.getRight() <= labels.getLeft());
            assertEquals(android.view.Gravity.START, title.getGravity() & android.view.Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK);
            assertEquals(View.VISIBLE, row.findViewById(android.R.id.widget_frame).getVisibility());
        }
    }

    @Test @Config(qualifiers = "de-rDE-w360dp-h800dp-night-mdpi")
    public void longGermanLabelsStayReadableAtLargeTextSize() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            configuration.fontScale = 1.3f;
            activity.getResources().updateConfiguration(configuration, activity.getResources().getDisplayMetrics());
            TikTokPreferenceFragment page = attachSection(activity, "BACKUP");
            layout(page.getView(), 360, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            UiCapture.save(page.getView(), "pages/dark/backup-german-large.png", 360, 800);
            TextView heading = barPageName(page);
            assertNotNull(heading);
            assertEquals("the page title is not in German, so this proves nothing",
                    "Sichern und wiederherstellen", heading.getText().toString());
            assertPageName(heading);
            assertNoPurposeLine(page, "section_backup");
            TextView caption = findTextViewContaining(page.getView(), "Einstellungen sichern");
            assertNotNull(caption);
            assertTextFits(caption);
            assertRowsReadable(page.getView().findViewById(android.R.id.list), 48);
        }
    }

    /**
     * The same page in Spanish at twice the text size. Spanish and Portuguese run about a fifth
     * longer than English, so a row that fits in English and in German still has to be looked
     * at once in a Romance language: "Silenciar el feed mientras los comentarios están abiertos"
     * is not a line German would have produced.
     */
    @Test @Config(qualifiers = "es-rES-w320dp-h800dp-night-mdpi")
    public void longSpanishLabelsStayReadableAtTwoTimesTextSize() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            configuration.fontScale = 2.0f;
            activity.getResources().updateConfiguration(
                    configuration, activity.getResources().getDisplayMetrics());
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            layout(page.getView(), 320, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            TextView heading = barPageName(page);
            assertNotNull(heading);
            assertEquals("the page title is not in Spanish, so this proves nothing",
                    "Comentarios", heading.getText().toString());
            assertPageName(heading);
            assertNoPurposeLine(page, "section_comments");
            assertRowsReadable(page.getView().findViewById(android.R.id.list), 48);
            assertTrue("no switch row was on screen, so this proves nothing",
                    assertSwitchRowsReflowed(page.getView().findViewById(android.R.id.list), false) > 0);
            UiCapture.save(page.getView(), "pages/dark/comments-spanish-large.png", 320, 800);
        }
    }

    @Test @Config(qualifiers = "de-rDE-w320dp-h800dp-notnight-mdpi")
    public void controlsAndEditorsStayReadableAtTwoTimesTextSize() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            configuration.fontScale = 2.0f;
            activity.getResources().updateConfiguration(configuration, activity.getResources().getDisplayMetrics());
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            layout(page.getView(), 320, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNoPurposeLine(page, "section_comments");
            TextView title = barPageName(page);
            assertNotNull(title);
            assertPageName(title);
            assertRowsReadable(page.getView().findViewById(android.R.id.list), 48);
            assertTrue("no switch row was on screen, so this proves nothing",
                    assertSwitchRowsReflowed(page.getView().findViewById(android.R.id.list), false) > 0);
            UiCapture.save(page.getView(), "pages/light/two-times-text.png", 320, 800);
            assertEditorRowFits(page, "comment_blocked_keywords", activity, 320, 800, 1);
            TikTokPreferenceFragment filterPage = attachSection(activity, "FEED_FILTER");
            layout(filterPage.getView(), 320, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEditorRowFits(filterPage, "max_video_seconds", activity, 320, 800, 1);
            filterPage = attachSection(activity, "FEED_FILTER");
            layout(filterPage.getView(), 320, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEditorRowFits(filterPage, "min_max_views", activity, 320, 800, 2);
        }
    }

    /**
     * The same at twice the text size in the dark theme, which is what most readers are on. A
     * capture of one theme says nothing about the other: the row backgrounds, the dividers and
     * the disabled colours are all different, and a caption that fits on white can still be
     * unreadable on black.
     */
    @Test @Config(qualifiers = "de-rDE-w320dp-h800dp-night-mdpi")
    public void controlsAndEditorsStayReadableAtTwoTimesTextSizeInTheDark() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            configuration.fontScale = 2.0f;
            activity.getResources().updateConfiguration(configuration, activity.getResources().getDisplayMetrics());

            for (String section : MAIN_PAGES) {
                TikTokPreferenceFragment page = attachSection(activity, section);
                layout(page.getView(), 320, 800);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                TextView heading = barPageName(page);
                assertNotNull(section, heading);
                assertPageName(heading);
                assertRowsReadable(page.getView().findViewById(android.R.id.list), 48);
                assertSwitchRowsReflowed(page.getView().findViewById(android.R.id.list), false);
                if ("COMMENTS".equals(section)) {
                    UiCapture.save(page.getView(), "pages/dark/two-times-text.png", 320, 800);
                }
            }
        }
    }

    @Test @Config(qualifiers = "ar-rXB-w320dp-h800dp-night-mdpi")
    public void rtlLargeTextKeepsLabelsOrderedAndTouchTargetsUsable() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            configuration.fontScale = 2.0f;
            configuration.setLayoutDirection(new java.util.Locale("ar", "XB"));
            activity.getResources().updateConfiguration(configuration, activity.getResources().getDisplayMetrics());
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            // Robolectric keeps the activity root's direction from its creation configuration;
            // apply the pseudolocale direction to the fragment tree before measuring its rows.
            forceRtl(page.getView());
            layout(page.getView(), 320, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            forceRtl(page.getView());
            // setLayoutDirection throws away the resolved direction and asks for another
            // layout. Turning the tree round and then capturing it gave every view the left
            // to right default back, and a view hands that on to its drawables, so the arrow
            // in the picture pointed the way it came.
            layout(page.getView(), 320, 800);
assertEquals(View.LAYOUT_DIRECTION_RTL, configuration.getLayoutDirection());
            assertBackArrowPointsTheWayTheReaderReads(page.getView());
            assertRowsReadable(page.getView().findViewById(android.R.id.list), 48);
            assertTrue("no switch row was on screen, so this proves nothing",
                    assertSwitchRowsReflowed(page.getView().findViewById(android.R.id.list), true) > 0);
            TextView heading = barPageName(page);
            assertNotNull(heading);
            assertPageName(heading);
            UiCapture.save(page.getView(), "pages/dark/rtl-large.png", 320, 800);

            // One page proves the row shape; the rest are where a caption written for one
            // language quietly runs off the edge in a mirrored layout.
            for (String section : MAIN_PAGES) {
                TikTokPreferenceFragment other = attachSection(activity, section);
                forceRtl(other.getView());
                layout(other.getView(), 320, 800);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                forceRtl(other.getView());
                TextView title = barPageName(other);
                assertNotNull(section, title);
                assertPageName(title);
                assertRowsReadable(other.getView().findViewById(android.R.id.list), 48);
                assertSwitchRowsReflowed(other.getView().findViewById(android.R.id.list), true);
            }
        }
    }

    /**
     * The mirrored layout in the light theme. Both themes are captured because the two are laid
     * out from the same code but read very differently, and the only way to know a label has not
     * run off the edge in one of them is to have both.
     */
    @Test @Config(qualifiers = "ar-rXB-w320dp-h800dp-notnight-mdpi")
    public void rtlLargeTextIsReadableInTheLightThemeToo() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            configuration.fontScale = 2.0f;
            configuration.setLayoutDirection(new java.util.Locale("ar", "XB"));
            activity.getResources().updateConfiguration(configuration, activity.getResources().getDisplayMetrics());
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            forceRtl(page.getView());
            layout(page.getView(), 320, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            forceRtl(page.getView());
            // setLayoutDirection throws away the resolved direction and asks for another
            // layout. Turning the tree round and then capturing it gave every view the left
            // to right default back, and a view hands that on to its drawables, so the arrow
            // in the picture pointed the way it came.
            layout(page.getView(), 320, 800);
assertEquals(View.LAYOUT_DIRECTION_RTL, configuration.getLayoutDirection());
            assertBackArrowPointsTheWayTheReaderReads(page.getView());
            TextView heading = barPageName(page);
            assertNotNull(heading);
            assertPageName(heading);
            assertRowsReadable(page.getView().findViewById(android.R.id.list), 48);
            assertTrue("no switch row was on screen, so this proves nothing",
                    assertSwitchRowsReflowed(page.getView().findViewById(android.R.id.list), true) > 0);
            UiCapture.save(page.getView(), "pages/light/rtl-large.png", 320, 800);
        }
    }

    /**
     * At twice the text size a 320 dp phone leaves a title about a dozen characters a line
     * beside its switch, and the German Comments page read Kom-, mentare, automatisch,
     * übersetzen with the description wrapped in the same column. The switch now moves under
     * the text, at the end of the row, and the title and description take the whole width.
     * Checked on the rows, not the picture: the frame sits below the text at the row's end, a
     * title or description that wraps runs into the switch's old column, and no title breaks
     * inside a word that fits.
     */
    @Test @Config(qualifiers = "de-rDE-w320dp-h800dp-night-mdpi")
    public void narrowSwitchRowsPutTheSwitchUnderTheTextAndGiveTheTextTheRow() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            configuration.fontScale = 2.0f;
            activity.getResources().updateConfiguration(configuration, activity.getResources().getDisplayMetrics());
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            layout(page.getView(), 320, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ListView list = page.getView().findViewById(android.R.id.list);
            assertTrue("no switch row was on screen, so this proves nothing",
                    assertSwitchRowsReflowed(list, false) > 0);
            assertRowsReadable(list, 48);

            // The row still works as a switch with the control inside the text block.
            int position = firstSwitchPosition(list);
            View row = list.getChildAt(position - list.getFirstVisiblePosition());
            android.preference.TwoStatePreference toggle =
                    (android.preference.TwoStatePreference) list.getAdapter().getItem(position);
            boolean before = toggle.isChecked();
            try {
                assertTrue(list.performItemClick(row, position, list.getAdapter().getItemId(position)));
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertEquals("the tap did not flip the setting", !before, toggle.isChecked());
                assertEquals("the switch does not show the new state", !before, findSwitch(row).isChecked());
            } finally {
                toggle.setChecked(before);
            }

            // A row recycled into a wide list goes back to the usual shape, and back again.
            app.morphe.extension.tiktok.settings.preference.SettingsUi.reflowSwitchRow(row, 2000);
            assertSwitchRowBesideTheText(row);
            app.morphe.extension.tiktok.settings.preference.SettingsUi.reflowSwitchRow(row, 320);
            layout(page.getView(), 320, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(assertSwitchRowsReflowed(list, false) > 0);
        }
    }

    /** The same on Android 14, whose text scaling is a curve rather than a factor. */
    @Test @Config(sdk = 34, qualifiers = "de-rDE-w320dp-h800dp-night-mdpi")
    public void narrowSwitchRowsReflowUnderAndroid14TextScalingToo() throws Exception {
        narrowSwitchRowsPutTheSwitchUnderTheTextAndGiveTheTextTheRow();
    }

    /**
     * A wide list keeps the switch beside the whole text block, at twice the text size too. At
     * the normal size even a 320 dp list keeps this shape, so only the large size shows the width
     * deciding: the same rows at a 320 dp phone's width move the switch under the text. At this
     * width the page shows beside the categories (#856), so its list is the page's 55%.
     */
    @Test @Config(qualifiers = "de-rDE-w960dp-h800dp-night-mdpi")
    public void wideSwitchRowsKeepTheSwitchBesideTheText() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            var configuration = activity.getResources().getConfiguration();
            configuration.fontScale = 2.0f;
            activity.getResources().updateConfiguration(configuration, activity.getResources().getDisplayMetrics());
            TikTokPreferenceFragment page = attachSection(activity, "COMMENTS");
            layout(page.getView(), 960, 800);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ListView list = page.getView().findViewById(android.R.id.list);
            int rows = 0;
            for (int i = 0; i < list.getChildCount(); i++) {
                View row = list.getChildAt(i);
                if (findSwitch(row) == null) continue;
                assertSwitchRowBesideTheText(row);
                View text = (View) row.findViewById(android.R.id.title).getParent();
                View widget = row.findViewById(android.R.id.widget_frame);
                assertTrue("the text block runs under the switch", text.getRight() <= widget.getLeft());

                app.morphe.extension.tiktok.settings.preference.SettingsUi.reflowSwitchRow(row, 320);
                assertSame("at a 320 dp phone's width this text size keeps the switch beside the text, "
                        + "so the wide list proved nothing", text, widget.getParent());
                app.morphe.extension.tiktok.settings.preference.SettingsUi.reflowSwitchRow(row, list.getWidth());
                assertSwitchRowBesideTheText(row);
                rows++;
            }
            assertTrue("no switch row was on screen, so this proves nothing", rows > 0);
        }
    }

    private static int firstSwitchPosition(ListView list) {
        for (int i = 0; i < list.getChildCount(); i++) {
            if (findSwitch(list.getChildAt(i)) != null) return list.getFirstVisiblePosition() + i;
        }
        throw new AssertionError("no switch row on screen");
    }

    private static android.widget.Switch findSwitch(View view) {
        if (view instanceof android.widget.Switch) return (android.widget.Switch) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.widget.Switch found = findSwitch(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Every switch row on screen is in the narrow shape; returns how many there were. */
    private static int assertSwitchRowsReflowed(ListView list, boolean rtl) {
        float density = list.getResources().getDisplayMetrics().density;
        int rows = 0;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            android.widget.Switch control = findSwitch(row);
            if (control == null) continue;
            rows++;
            TextView title = row.findViewById(android.R.id.title);
            TextView summary = row.findViewById(android.R.id.summary);
            View widget = row.findViewById(android.R.id.widget_frame);
            View text = (View) title.getParent();
            String name = String.valueOf(title.getText());
            assertSame("the switch of " + name + " is still beside the whole text block", text, widget.getParent());
            View last = summary != null && summary.getVisibility() == View.VISIBLE ? summary : title;
            assertTrue(name + ": the switch frame is not under the text", widget.getTop() >= last.getBottom());
            assertEquals(name + ": the switch is not at the end of the row",
                    rtl ? text.getPaddingLeft() : text.getWidth() - text.getPaddingRight(),
                    rtl ? widget.getLeft() : widget.getRight());
            // Only text that needs more than a line has a reason to reach the switch's old column.
            for (TextView line : new TextView[]{title, summary}) {
                if (line == null || line.getVisibility() != View.VISIBLE || line.getLineCount() < 2) continue;
                assertTrue(name + ": wrapped text still stops short of the switch's old column",
                        rtl ? line.getLeft() < widget.getRight() : line.getRight() > widget.getLeft());
            }
            assertTrue(name + ": the switch is smaller than its touch target",
                    control.getHeight() >= Math.round(48 * density));
            assertTrue(name + ": the switch is clipped by its frame",
                    control.getTop() >= 0 && control.getBottom() <= widget.getHeight());
            assertTrue(name + ": the switch frame leaves the row",
                    widget.getLeft() >= 0 && widget.getRight() <= text.getWidth()
                            && widget.getBottom() <= text.getHeight());
            assertNoBreakInsideAWordThatFits(title);
        }
        return rows;
    }

    private static void assertSwitchRowBesideTheText(View row) {
        TextView title = row.findViewById(android.R.id.title);
        View widget = row.findViewById(android.R.id.widget_frame);
        android.view.ViewGroup group = (android.view.ViewGroup) row;
        assertSame(title.getText() + ": the switch is not back beside the text block", row, widget.getParent());
        assertSame(title.getText() + ": the switch is back in the row but not at its end",
                widget, group.getChildAt(group.getChildCount() - 1));
    }

    /** A line may end inside a word only when that word is wider than the text's own width. */
    private static void assertNoBreakInsideAWordThatFits(TextView text) {
        android.text.Layout layout = text.getLayout();
        assertNotNull(layout);
        CharSequence chars = layout.getText();
        int width = text.getWidth() - text.getCompoundPaddingLeft() - text.getCompoundPaddingRight();
        for (int line = 0; line < layout.getLineCount() - 1; line++) {
            int end = layout.getLineEnd(line);
            if (end <= 0 || end >= chars.length()) continue;
            if (Character.isWhitespace(chars.charAt(end - 1)) || Character.isWhitespace(chars.charAt(end))) continue;
            int start = end;
            while (start > 0 && !Character.isWhitespace(chars.charAt(start - 1))) start--;
            int stop = end;
            while (stop < chars.length() && !Character.isWhitespace(chars.charAt(stop))) stop++;
            String word = chars.subSequence(start, stop).toString();
            assertTrue("\"" + text.getText() + "\" breaks inside \"" + word + "\", which fits its " + width + " px",
                    text.getPaint().measureText(word) > width);
        }
    }

    /**
     * The pages a reader actually opens. Not every section: the Lab and the gate editors have
     * their own capture suite, and walking them here would double this test's runtime for
     * coverage that already exists.
     */
    private static final String[] MAIN_PAGES = {"FEED_FILTER", "INTERFACE", "COMMENTS",
            "DOWNLOADS", "PLAYBACK", "SCREEN_TIME", "INBOX", "SHARE", "PRIVACY", "BEHAVIOR",
            "DIAGNOSTICS", "BACKUP"};

    /**
     * Building a page to read what's on it doesn't change it. The search index builds every
     * page, and one row wrote the tidied form of its own stored value the moment it was built,
     * so opening the settings rewrote a setting the reader had never touched. (The home page's
     * changed-setting badges, which found this, went with the groups they were shown on.)
     */
    @Test public void buildingThePagesForSearchWritesNothing() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            for (var setting : app.morphe.extension.shared.settings.Setting.allLoadedSettings()) {
                setting.resetToDefault();
            }
            // Stored in an order the row would tidy, which is what made the write visible.
            Settings.FEED_NAVIGATION_TABS.save("MALL,HOT");

            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Search settings");
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            ((EditText) page.getView().findViewWithTag("settings_search_input")).setText("feed tabs to keep");
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertNotNull("the Feed tabs page wasn't indexed, so this proves nothing",
                    findPreference(page.getPreferenceScreen(), "Feed tabs to keep"));
            assertEquals("opening the settings search rewrote a setting nobody touched",
                    "MALL,HOT", Settings.FEED_NAVIGATION_TABS.get());
            Settings.FEED_NAVIGATION_TABS.resetToDefault();
        }
    }

    private static java.util.List<app.morphe.extension.tiktok.settings.preference
            .SettingsMenuPreference> menuRows(TikTokPreferenceFragment fragment) {
        var found = new java.util.ArrayList<app.morphe.extension.tiktok.settings.preference
                .SettingsMenuPreference>();
        var screen = fragment.getPreferenceScreen();
        assertNotNull("the master menu was never built", screen);
        for (int index = 0; index < screen.getPreferenceCount(); index++) {
            Preference row = screen.getPreference(index);
            if (row instanceof app.morphe.extension.tiktok.settings.preference
                    .SettingsMenuPreference) {
                found.add((app.morphe.extension.tiktok.settings.preference
                        .SettingsMenuPreference) row);
            }
        }
        assertFalse("the menu has no rows, so this proves nothing", found.isEmpty());
        return found;
    }

    /**
     * A restart-gated change pins a row that restarts TikTok, on this page and on the master
     * menu after Back, and the row is absent on a fresh open.
     *
     * <p>Three restart-gated switches gave three identical toasts and then nothing: come back
     * later and nothing said a restart was still owed, and there was no way to do it although
     * the app can relaunch itself. Two of the "this does not work" reports on the tracker are
     * restart-gated switches.
     */
    @Test public void aRestartGatedChangePinsARowThatRestartsTikTok() throws Exception {
        app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment
                .restartPending.clear();
        java.util.List<android.content.Context> restarted = new java.util.ArrayList<>();
        app.morphe.extension.tiktok.settings.preference.RestartPendingPreference
                .setRestarterForTests(restarted::add);
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "BEHAVIOR");
            String key = app.morphe.extension.tiktok.settings.preference
                    .RestartPendingPreference.KEY;
            assertNull("a fresh page owes a restart", page.findPreference(key));

            android.preference.SwitchPreference toggle = (android.preference.SwitchPreference)
                    page.findPreference(Settings.FOLDABLE_SPLIT_VIEW.key);
            assertNotNull("the fixture switch is not on this page", toggle);
            assertTrue("the fixture switch does not need a restart",
                    Settings.FOLDABLE_SPLIT_VIEW.rebootApp);
            toggle.setChecked(!toggle.isChecked());
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            Preference pinned = page.findPreference(key);
            assertNotNull("the change did not pin a restart row", pinned);
            assertEquals("the row is not at the top of the page", -950, pinned.getOrder());
            // With its full stop: the sentence it replaces sits inside prose on the S22's
            // App behavior page, and without one it read "Restart pending If the old layout".
            assertTrue("the toggled row does not say its change is waiting",
                    String.valueOf(toggle.getSummary()).contains("Restart pending."));
            assertFalse("the toggled row still carries the generic sentence",
                    String.valueOf(toggle.getSummary()).contains("Restart TikTok to apply this."));

            View row = pinned.getView(null, null).findViewWithTag("hushfeed_restart_pending_row");
            assertNotNull("the pinned row draws no button", row);
            assertEquals("Tap to apply changes",
                    ((android.widget.TextView) row).getText().toString());
            android.view.accessibility.AccessibilityNodeInfo node =
                    row.createAccessibilityNodeInfo();
            assertEquals("a screen reader would read the restart as text",
                    android.widget.Button.class.getName(), String.valueOf(node.getClassName()));
            assertTrue("the count is not what a screen reader hears",
                    String.valueOf(row.getContentDescription()).contains("this change"));

            // Flipped back: the process already runs the value the store holds, so nothing
            // is owed, the row goes, and the switch says what it said before.
            toggle.setChecked(!toggle.isChecked());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull("a switch flipped back still owes a restart", page.findPreference(key));
            assertTrue("the row kept saying its change was waiting",
                    String.valueOf(toggle.getSummary()).contains("Restart TikTok to apply this."));
            assertFalse(String.valueOf(toggle.getSummary()).contains("Restart pending."));

            // And on: owed again.
            toggle.setChecked(!toggle.isChecked());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNotNull(page.findPreference(key));

            // Back to the master menu: the debt is owed there as well.
            TikTokPreferenceFragment home = attachHome(activity);
            Preference onHome = home.findPreference(key);
            assertNotNull("the master menu does not show the restart owed", onHome);

            // Two changes: the count follows.
            app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment
                    .restartPending.add(Settings.REGION_SPOOF.key);
            home.onResume();
            View homeRow = home.findPreference(key).getView(null, null)
                    .findViewWithTag("hushfeed_restart_pending_row");
            // The button says Tap to apply changes; the count is what a screen reader hears after it.
            assertEquals("Tap to apply changes", ((android.widget.TextView) homeRow).getText().toString());
            assertTrue("the count is not what a screen reader hears: " + homeRow.getContentDescription(),
                    String.valueOf(homeRow.getContentDescription()).endsWith("Restart TikTok to apply 2 changes"));

            assertTrue(homeRow.performClick());
            assertEquals("the press did not restart TikTok", 1, restarted.size());
        } finally {
            app.morphe.extension.tiktok.settings.preference.RestartPendingPreference
                    .setRestarterForTests(null);
            app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment
                    .restartPending.clear();
            Settings.FOLDABLE_SPLIT_VIEW.resetToDefault();
        }
    }

    /**
     * Pause and the status card sit near the end of the home page, so a restart pressed there,
     * from the banner, comes back scrolled to where it was rather than at the top of the page.
     * Pressed at the top, it comes back at the top.
     */
    @Test public void aRestartFromFarDownTheHomePageComesBackThere() throws Exception {
        var restartPending = app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment.restartPending;
        restartPending.clear();
        restartPending.add(Settings.FOLDABLE_SPLIT_VIEW.key);
        java.util.List<android.content.Context> restarted = new java.util.ArrayList<>();
        app.morphe.extension.tiktok.settings.preference.RestartPendingPreference
                .setRestarterForTests(restarted::add);
        android.content.SharedPreferences preferences =
                app.morphe.extension.shared.settings.Setting.preferences.preferences;
        String rowKey = app.morphe.extension.tiktok.settings.preference.RestartPendingPreference.KEY;
        try {
            String marker;
            try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
                Activity activity = owner.get();
                Utils.setContext(activity);
                TikTokPreferenceFragment home = attachHome(activity);
                layout(home.getView(), 480, 960);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                View restart = home.findPreference(rowKey).getView(null, null)
                        .findViewWithTag("hushfeed_restart_pending_row");

                assertTrue(restart.performClick());
                assertEquals("home", preferences.getString(SettingsReturn.PAGE_KEY, null));

                ListView list = home.getView().findViewById(android.R.id.list);
                list.setSelection(list.getAdapter().getCount() - 1);
                layout(home.getView(), 480, 960);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertTrue(restart.performClick());
                assertEquals(2, restarted.size());
                marker = preferences.getString(SettingsReturn.PAGE_KEY, null);
                assertTrue("the marker doesn't say how far down the page was: " + marker,
                        marker != null && marker.startsWith("home#"));
            }

            String row = marker.substring("home#".length());
            try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
                Activity activity = owner.get();
                Utils.setContext(activity);
                TikTokPreferenceFragment home = TikTokPreferenceFragment.home(marker);
                activity.getFragmentManager().beginTransaction()
                        .replace(android.R.id.content, home).commit();
                activity.getFragmentManager().executePendingTransactions();
                layout(home.getView(), 480, 960);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                layout(home.getView(), 480, 960);
                ListView list = home.getView().findViewById(android.R.id.list);
                int position = positionOf(list, row);
                assertTrue("the marker names a row this page doesn't have: " + row, position > 0);
                assertTrue("the page came back at its top", list.getFirstVisiblePosition() > 0);
                assertTrue("the row the restart was pressed at is off screen",
                        position >= list.getFirstVisiblePosition() && position <= list.getLastVisiblePosition());
                // The restart's saved row is used once, not after later category changes.
                list.setSelection(0);
                layout(home.getView(), 480, 960);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                openMenu(activity, home, "section_privacy");
                collapseMenu(activity, home, "section_privacy");
                assertSame(home, activity.getFragmentManager().findFragmentById(android.R.id.content));
                list.setSelection(0);
                home.onResume();
                layout(home.getView(), 480, 960);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                layout(home.getView(), 480, 960);
                assertEquals("changing a category jumped down to the restart's row again", 0,
                        ((ListView) home.getView().findViewById(android.R.id.list)).getFirstVisiblePosition());
                // Still the page settings opened on: its Back arrow closes settings.
                android.view.ViewGroup toolbar = home.getView().findViewWithTag("hushfeed_toolbar");
                assertTrue(toolbar.getChildAt(0).performClick());
                assertTrue("the returned home page lost its way out of settings", activity.isFinishing());
            }
        } finally {
            app.morphe.extension.tiktok.settings.preference.RestartPendingPreference.setRestarterForTests(null);
            restartPending.clear();
            preferences.edit().remove(SettingsReturn.PAGE_KEY).remove(SettingsReturn.AT_KEY).commit();
        }
    }

    @Test public void tabPickerChangesJoinThePersistentRestartDebt() throws Exception {
        String original = Settings.FEED_NAVIGATION_TABS.get();
        app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment
                .restartPending.clear();
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "FEED_NAVIGATION");
            app.morphe.extension.tiktok.settings.preference.TabSelectionPreference tabs =
                    (app.morphe.extension.tiktok.settings.preference.TabSelectionPreference)
                            page.findPreference(Settings.FEED_NAVIGATION_TABS.key);
            assertNotNull("the feed-tab picker is not on Feed tabs", tabs);
            assertTrue("the feed-tab picker does not require a restart",
                    Settings.FEED_NAVIGATION_TABS.rebootApp);

            String next = tabs.getValue().contains("LIVE")
                    ? "HOT,FOLLOWING" : "HOT,FOLLOWING,LIVE";
            assertTrue("the test did not change the selected tabs", tabs.setValue(next));
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertEquals("the picker and Setting disagree", tabs.getValue(),
                    Settings.FEED_NAVIGATION_TABS.get());
            assertTrue("the custom picker bypassed the restart tracker",
                    app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment
                            .restartPending.contains(Settings.FEED_NAVIGATION_TABS.key));
            assertNotNull("the change did not pin the restart action",
                    page.findPreference(app.morphe.extension.tiktok.settings.preference
                            .RestartPendingPreference.KEY));
        } finally {
            Settings.FEED_NAVIGATION_TABS.save(original);
            app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment
                    .restartPending.clear();
        }
    }

    private static TikTokPreferenceFragment attachSection(Activity activity, String section) {
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        Bundle arguments = new Bundle();
        arguments.putString("morphe_settings_section", section);
        fragment.setArguments(arguments);
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        String key = "section_" + section.toLowerCase(java.util.Locale.ROOT);
        if (fragment.findPreference(key) instanceof SettingsMenuPreference) {
            assertTrue(menuGroup(fragment, key).isExpanded());
            // On a wide screen the page's row is in the categories' list beside it (#856).
            View categories = fragment.getView().findViewWithTag("hushfeed_settings_list_pane");
            if (categories == null || ((View) categories.getParent()).getVisibility() != View.VISIBLE) {
                scrollToMenu(fragment, key);
            }
        }
        return fragment;
    }

    private static TikTokPreferenceFragment attachHome(Activity activity) {
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return fragment;
    }

    private static TikTokPreferenceFragment openMenu(Activity activity,
            TikTokPreferenceFragment parent, String key) {
        Preference route = parent.findPreference(key);
        assertNotNull("missing navigation row " + key, route);
        assertNotNull("navigation row has no action " + key, route.getOnPreferenceClickListener());
        assertTrue("navigation row ignored the press " + key,
                route.getOnPreferenceClickListener().onPreferenceClick(route));
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertSame("category expansion replaced the main fragment", parent,
                activity.getFragmentManager().findFragmentById(android.R.id.content));
        assertEquals(0, activity.getFragmentManager().getBackStackEntryCount());
        assertTrue(menuGroup(parent, key).isExpanded());
        scrollToMenu(parent, key);
        return parent;
    }

    private static SettingsMenuPreference menuGroup(TikTokPreferenceFragment page, String key) {
        Preference row = page.findPreference(key);
        assertTrue("missing category " + key, row instanceof SettingsMenuPreference);
        return (SettingsMenuPreference) row;
    }

    private static void collapseMenu(Activity activity, TikTokPreferenceFragment page, String key) {
        SettingsMenuPreference group = menuGroup(page, key);
        assertTrue(group.isExpanded());
        if (key.startsWith("section_")) {
            // A category opens as a page: Back folds it and brings the main page back.
            android.view.ViewGroup toolbar = page.getView().findViewWithTag("hushfeed_toolbar");
            assertTrue(toolbar.getChildAt(0).performClick());
        } else {
            assertTrue(group.getOnPreferenceClickListener().onPreferenceClick(group));
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(group.isExpanded());
        assertSame(page, activity.getFragmentManager().findFragmentById(android.R.id.content));
        assertEquals(0, activity.getFragmentManager().getBackStackEntryCount());
    }

    private static void scrollToMenu(TikTokPreferenceFragment page, String key) {
        ListView list = page.getView().findViewById(android.R.id.list);
        int position = positionOf(list, key);
        assertTrue("category is missing from the list " + key, position >= 0);
        list.setSelectionFromTop(position, 0);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static TextView menuTitle(TikTokPreferenceFragment page, String key) {
        ListView list = page.getView().findViewById(android.R.id.list);
        View row = list.getChildAt(positionOf(list, key) - list.getFirstVisiblePosition());
        assertNotNull("the expanded category header is outside the viewport " + key, row);
        TextView title = row.findViewById(android.R.id.title);
        assertNotNull("the expanded category has no title " + key, title);
        return title;
    }

    /** The titles of the home page's rows, which is every page there is a way into. */
    private static java.util.Set<String> reachableMenuTitles(TikTokPreferenceFragment home) {
        java.util.Set<String> titles = new java.util.HashSet<>();
        for (var route : menuRows(home)) titles.add(String.valueOf(route.getTitle()));
        return titles;
    }

    private static Preference findPreference(PreferenceGroup screen, String title) {
        for (int index = 0; index < screen.getPreferenceCount(); index++) {
            Preference preference = screen.getPreference(index);
            if (title.equals(String.valueOf(preference.getTitle()))) {
                return preference;
            }
            if (preference instanceof PreferenceGroup) {
                Preference child = findPreference((PreferenceGroup) preference, title);
                if (child != null) return child;
            }
        }
        return null;
    }

    private static int positionOf(ListView list, String key) {
        for (int position = 0; position < list.getAdapter().getCount(); position++) {
            Object item = list.getAdapter().getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) {
                return position;
            }
        }
        return -1;
    }

    private static void layout(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    private static TextView findTextViewContaining(View view, String token) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView && String.valueOf(((TextView) view).getText()).contains(token)) {
            return (TextView) view;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView result = findTextViewContaining(group.getChildAt(i), token);
                if (result != null) return result;
            }
        }
        return null;
    }

    /** The open page's name, which the bar carries now that the page's head is only air. */
    private static TextView barPageName(TikTokPreferenceFragment page) {
        TextView name = page.getView().findViewWithTag("hushfeed_bar_page_name");
        assertNotNull("the bar has no page name", name);
        return name;
    }

    /**
     * The bar names the open page on one line, shown, inside the bar and not cut at the top or
     * bottom at any text size. A name longer than the bar ends in an ellipsis, as HushGram's
     * does, and TalkBack still reads the whole of it.
     */
    private static void assertPageName(TextView name) {
        assertNotNull(name);
        String label = String.valueOf(name.getText());
        assertEquals(label + " is not shown in the bar", View.VISIBLE, name.getVisibility());
        assertNotNull(label, name.getLayout());
        assertEquals(label, 1, name.getLineCount());
        assertTrue(label, name.getWidth() > 0);
        assertTrue(label + " is cut at the top or bottom", name.getHeight() >= name.getCompoundPaddingTop()
                + name.getLayout().getHeight() + name.getCompoundPaddingBottom());
        View bar = (View) name.getParent();
        assertTrue(label, name.getLeft() >= 0 && name.getRight() <= bar.getWidth());
        assertTrue(label, name.getTop() >= 0 && name.getBottom() <= bar.getHeight());
    }

    /** An open page's head is its tile and name only: the purpose line stays on the main page. */
    private static void assertNoPurposeLine(TikTokPreferenceFragment page, String key) {
        View head = (View) menuTitle(page, key).getParent();
        while (head.getParent() instanceof View && !(head.getParent() instanceof ListView)) {
            head = (View) head.getParent();
        }
        TextView purpose = head.findViewById(android.R.id.summary);
        assertTrue("the page's head kept its purpose line",
                purpose == null || purpose.getVisibility() != View.VISIBLE);
    }

    private static void assertTextFits(TextView text) {
        assertNotNull(text.getLayout());
        int lastLine = Math.max(0, text.getLineCount() - 1);
        assertEquals(0, text.getLayout().getEllipsisCount(lastLine));
        assertTrue(text.getHeight() >= text.getCompoundPaddingTop()
                + text.getLayout().getHeight() + text.getCompoundPaddingBottom());
        assertTrue(text.getBottom() <= ((View) text.getParent()).getHeight());
    }

    private static void assertRowsReadable(ListView list, int minTouchDp) {
        assertNotNull(list);
        int minTouch = Math.round(minTouchDp * list.getResources().getDisplayMetrics().density);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            Object item = list.getAdapter().getItem(i + list.getFirstVisiblePosition());
            // Section labels have heading semantics, not a touch action. Keep the target floor
            // for every selectable preference, including disabled actions, and unknown rows.
            if (!(item instanceof Preference) || ((Preference) item).isSelectable()) {
                assertTrue("row " + i + " is smaller than its touch target", row.getHeight() >= minTouch);
            }
            TextView title = row.findViewById(android.R.id.title);
            if (item instanceof app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference
                    && ((app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference) item).isHero()) {
                // The page names itself in the bar; its head row is a bare spacer.
                assertTrue("the page's head row still shows its name", title == null || !title.isShown());
                continue;
            }
            if (title != null && title.getLayout() != null) assertTextFits(title);
            TextView summary = row.findViewById(android.R.id.summary);
            if (summary != null && summary.getLayout() != null) assertTextFits(summary);
        }
    }

    private static void assertRootRowsReadable(ListView list) {
        assertNotNull(list);
        int target = app.morphe.extension.tiktok.settings.preference.SettingsUi.dp(list.getContext(), 48);
        for (int index = 0; index < list.getChildCount(); index++) {
            View view = list.getChildAt(index);
            Object item = list.getAdapter().getItem(index + list.getFirstVisiblePosition());
            if (item instanceof Preference && ((Preference) item).isSelectable()) {
                assertTrue("a home action is smaller than 48dp", view.getHeight() >= target);
            }
            TextView title = view.findViewById(android.R.id.title);
            TextView summary = view.findViewById(android.R.id.summary);
            if (title != null && title.getVisibility() == View.VISIBLE) assertTextFits(title);
            if (summary != null && summary.getVisibility() == View.VISIBLE) assertTextFits(summary);
        }
    }

    private static void assertEditorRowFits(TikTokPreferenceFragment page, String key,
                                            Activity activity, int width, int height,
                                            int expectedEditors) {
        Preference target = page.findPreference(key);
        assertNotNull(target);
        ListView list = page.getView().findViewById(android.R.id.list);
        int position = -1;
        for (int i = 0; i < list.getAdapter().getCount(); i++) {
            if (list.getAdapter().getItem(i) == target) position = i;
        }
        assertTrue(position >= 0);
        list.setSelection(position);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(list.performItemClick(list.getChildAt(position - list.getFirstVisiblePosition()), position, list.getAdapter().getItemId(position)));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        layout(dialog.getWindow().getDecorView(), width, height);
        TextView dialogTitle = findTextViewContaining(dialog.getWindow().getDecorView(),
                String.valueOf(target.getTitle()));
        assertNotNull(dialogTitle);
        assertTextFits(dialogTitle);
        java.util.List<android.widget.EditText> editors = new java.util.ArrayList<>();
        collectEditors(dialog.getWindow().getDecorView(), editors);
        assertEquals(expectedEditors, editors.size());
        for (android.widget.EditText editor : editors) {
            assertTrue(editor.isFocusable());
            assertTrue(editor.getHeight() >= Math.round(48 * activity.getResources().getDisplayMetrics().density));
        }
        dialog.dismiss();
    }

    private static void collectEditors(View view, java.util.List<android.widget.EditText> editors) {
        if (view instanceof android.widget.EditText) editors.add((android.widget.EditText) view);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectEditors(group.getChildAt(i), editors);
        }
    }

    /**
     * The back arrow in the picture about to be captured turns round with the layout.
     *
     * <p>Turning the views round is not enough on its own. The glyph is a drawable, and a
     * drawable takes its direction from the view it hangs off only once that view resolves,
     * which is a thing a fixture assembled by hand does not always do. Without this the
     * mirroring item's acceptance clause, which is about the captured picture, rested on
     * nothing.
     */
    private static void assertBackArrowPointsTheWayTheReaderReads(View root) {
        ListView list = root.findViewById(android.R.id.list);
        int first = list.getFirstVisiblePosition();
        int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
        list.setSelection(0);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        forceRtl(root);
        layout(root, root.getWidth(), root.getHeight());
        View toolbar = root.findViewWithTag("hushfeed_toolbar");
        assertNotNull("the page has no toolbar, so this proves nothing", toolbar);
        View back = ((android.view.ViewGroup) toolbar).getChildAt(0);
        assertTrue("the first thing in the toolbar is not the back button",
                back instanceof android.widget.ImageView);
        Drawable arrow = ((android.widget.ImageView) back).getDrawable();
        assertNotNull("the back button carries no glyph", arrow);
        assertEquals("the arrow in the captured picture still points the other way",
                View.LAYOUT_DIRECTION_RTL, arrow.getLayoutDirection());
        list.setSelectionFromTop(first, top);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        forceRtl(root);
        layout(root, root.getWidth(), root.getHeight());
    }

    private static void forceRtl(View view) {
        view.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) forceRtl(group.getChildAt(i));
        }
    }

    @Config(fontScale = 2.0f, qualifiers = "w320dp-h320dp")
    @Test public void aDiagnosticsRowReachedByScrollingKeepsItsCheckMark() throws Exception {
        // Eight rows at about 48dp is taller than the dialog on a small screen, and taller than
        // any screen at this font scale. The rows past the fold are built after the styling pass
        // has run, so they used to arrive with the platform's end-side check mark and TikTok's
        // text colour.
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "DIAGNOSTICS");
            ListView list = page.getView().findViewById(android.R.id.list);
            int position = positionOf(list, "action_included_diagnostics");
            assertTrue("the Included diagnostics row is gone", position >= 0);
            list.setSelection(position);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            list.performItemClick(list.getChildAt(position - list.getFirstVisiblePosition()), position,
                    list.getAdapter().getItemId(position));

            android.app.AlertDialog dialog =
                    (android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            ListView choices = dialog.getListView();
            assertNotNull(choices);
            int rows = choices.getAdapter().getCount();
            assertTrue("nothing to scroll through", rows >= 6);

            // Short before anything is idled, so the styling pass sees only the top of the list.
            // Laying it out at its natural height first would build every row while the styling
            // is still to come, and then nothing would ever be built unstyled.
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            int styled = choices.getChildCount();
            assertTrue("the whole list fits, so no row is ever built later",
                    styled > 0 && styled < rows);

            choices.setSelection(rows - 1);
            layout(choices, choices.getWidth(), choices.getHeight());
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            int last = choices.getChildCount() - 1;
            assertTrue("no rows after scrolling to the end", last >= 0);
            assertEquals("did not reach the last row", rows - 1,
                    choices.getFirstVisiblePosition() + last);
            CheckedTextView row = findCheckedTextView(choices.getChildAt(last));
            assertNotNull("the last row is not a choice row", row);
            assertNull("the platform check mark came back on a scrolled row",
                    row.getCheckMarkDrawable());
            Drawable indicator = row.getCompoundDrawablesRelative()[0];
            assertNotNull("a scrolled row has no check mark at all", indicator);
            assertEquals("DialogCheckMarkDrawable", indicator.getClass().getSimpleName());
            assertEquals("a scrolled row kept TikTok's text colour",
                    app.morphe.extension.tiktok.settings.preference.SettingsUi.textPrimary(),
                    row.getCurrentTextColor());
        }
    }

    private static void assertChoiceIndicator(ListView list, int position, boolean checked, boolean radio)
            throws Exception {
        CheckedTextView row = findCheckedTextView(list.getChildAt(position));
        assertNotNull(row);
        assertEquals(checked, row.isChecked());
        assertNull(row.getCheckMarkDrawable());
        Drawable indicator = row.getCompoundDrawablesRelative()[0];
        assertNotNull(indicator);
        assertEquals("DialogCheckMarkDrawable", indicator.getClass().getSimpleName());
        Field field = indicator.getClass().getDeclaredField("radio");
        field.setAccessible(true);
        assertEquals(radio, field.getBoolean(indicator));
    }

    private static CheckedTextView findCheckedTextView(android.view.View view) {
        if (view instanceof CheckedTextView) return (CheckedTextView) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                CheckedTextView result = findCheckedTextView(group.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }

    @Test public void theResetHourReadsAsATimeOfDay() throws Exception {
        // The row used "o'clock" as its unit for both singular and plural, so it said
        // "Current: 13 o'clock" and, at midnight, "Current: 0 o'clock".
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.SESSION_BUDGET_RESET_HOUR.save(4);
            var row = new app.morphe.extension.tiktok.settings.preference.ClockHourPreference(
                    activity, "Start the day at", "The hour both budgets reset.",
                    Settings.SESSION_BUDGET_RESET_HOUR);

            String summary = String.valueOf(row.getSummary());
            assertTrue("the hour does not read as a time: " + summary, summary.contains("04:00"));
            assertTrue("the unit is still there: " + summary, summary.indexOf("o'clock") < 0);

            // The two values the old wording actually broke on.
            Settings.SESSION_BUDGET_RESET_HOUR.save(13);
            row.setValue("13");
            assertTrue("an afternoon hour: " + row.getSummary(),
                    String.valueOf(row.getSummary()).contains("13:00"));

            Settings.SESSION_BUDGET_RESET_HOUR.save(0);
            row.setValue("0");
            assertTrue("midnight: " + row.getSummary(),
                    String.valueOf(row.getSummary()).contains("00:00"));
            Settings.SESSION_BUDGET_RESET_HOUR.resetToDefault();
        }
    }

    /**
     * Opening Search lands in the field with the keyboard up, the way every native search does.
     *
     * <p>The page used to open with the box unfocused and no keyboard, so the reader tapped
     * it first, and the keyboard's action key was the generic one with autocorrect free to
     * rewrite a setting's name.
     */
    @Test public void openingSearchLandsInTheFieldWithTheKeyboardUp() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Search settings");
            assertNotNull(search);
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            EditText input = (EditText) page.getView().findViewWithTag("settings_search_input");
            assertNotNull(input);
            assertTrue("the field is not focused on entry", input.isFocused());
            org.robolectric.shadows.ShadowInputMethodManager keyboard = Shadows.shadowOf(
                    (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                            android.content.Context.INPUT_METHOD_SERVICE));
            assertTrue("the keyboard was not asked for", keyboard.isSoftInputVisible());
            assertEquals(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH,
                    input.getImeOptions() & android.view.inputmethod.EditorInfo.IME_MASK_ACTION);
            assertTrue("autocorrect can rewrite a setting's name",
                    (input.getInputType() & android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0);

            // The search key takes the keyboard down so the results can be read.
            input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            assertFalse("the search key left the keyboard up", keyboard.isSoftInputVisible());
        }
    }

    /**
     * The header's Back takes the keyboard down with the search page.
     *
     * <p>Popping the page left the keyboard up over the settings home and every page opened
     * after it, until Back was pressed once more and closed the keyboard instead of navigating
     * (S22, 2026-09-21: the Diagnostics page opened under it).
     */
    @Test public void leavingSearchWithTheHeadersBackTakesTheKeyboardDown() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attachHome(activity);
            Preference search = findPreference(home.getPreferenceScreen(), "Search settings");
            assertTrue(search.getOnPreferenceClickListener().onPreferenceClick(search));
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            TikTokPreferenceFragment page = (TikTokPreferenceFragment) activity.getFragmentManager()
                    .findFragmentById(android.R.id.content);
            org.robolectric.shadows.ShadowInputMethodManager keyboard = Shadows.shadowOf(
                    (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                            android.content.Context.INPUT_METHOD_SERVICE));
            assertTrue("the keyboard was not asked for", keyboard.isSoftInputVisible());

            ((ListView) page.getView().findViewById(android.R.id.list)).setSelection(0);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            View back = viewWithContentDescription(page.getView(), "Back");
            assertNotNull("the search page has no Back in its header", back);
            assertTrue(back.performClick());
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            assertFalse("Back left the keyboard up over the next page", keyboard.isSoftInputVisible());
            assertFalse("Back left settings instead of closing inline search", activity.isFinishing());
            assertTrue(home.findPreference("action_search_settings") instanceof SettingsSearchEntryPreference);
            assertEquals(0, activity.getFragmentManager().getBackStackEntryCount());
            assertSame("Back did not return to the settings home", home,
                    activity.getFragmentManager().findFragmentById(android.R.id.content));
        }
    }

    private static View viewWithContentDescription(View root, String description) {
        if (root == null) return null;
        if (description.contentEquals(root.getContentDescription() == null ? "" : root.getContentDescription())) return root;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = viewWithContentDescription(group.getChildAt(i), description);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * A row greyed by its parent says which switch would turn it on, and takes the reason back
     * off when it does.
     *
     * <p>Four rows grey out when their parent is off and said nothing about it, so the row read
     * as broken and a screen reader announced only "dimmed". The two Region rows were worse:
     * they said in prose that they needed another switch and were not wired to it at all, so
     * either could be switched on while doing nothing.
     */
    @Test public void aRowItsParentGreyedSaysWhichSwitchWouldTurnItOn() throws Exception {
        boolean sim = SettingsStatus.simSpoofEnabled;
        boolean region = SettingsStatus.regionSpoofEnabled;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.simSpoofEnabled = true;
            SettingsStatus.regionSpoofEnabled = true;
            Settings.SIM_SPOOF.save(false);
            Settings.REGION_SPOOF.save(false);

            TikTokPreferenceFragment page = attachSection(activity, "REGION");
            Preference dependent = findPreference(page.getPreferenceScreen(),
                    "Match locale and timezone to country");
            Preference parent = findPreference(page.getPreferenceScreen(), "Override SIM details");
            assertNotNull("the Region row is not on the page", dependent);
            assertNotNull("the SIM row is not on the page", parent);

            assertFalse("a row whose parent is off is not greyed", dependent.isEnabled());
            String greyed = String.valueOf(dependent.getSummary());
            assertTrue("the greyed row does not say what would turn it on: " + greyed,
                    greyed.endsWith("Turn on " + parent.getTitle() + " first."));

            // A second pass while it is still off adds the reason once, not twice.
            refreshAvailability(page);
            assertEquals("the reason was appended twice", greyed,
                    String.valueOf(dependent.getSummary()));

            // Turning the parent on takes the reason off rather than leaving it stacked.
            Settings.SIM_SPOOF.save(true);
            refreshAvailability(page);
            assertTrue("the row stayed greyed after its parent was turned on", dependent.isEnabled());
            String live = String.valueOf(dependent.getSummary());
            assertFalse("the reason is still on the row: " + live, live.contains("Turn on "));
            assertEquals("the row lost more than the reason", greyed,
                    live + " Turn on " + parent.getTitle() + " first.");
        } finally {
            Settings.SIM_SPOOF.resetToDefault();
            Settings.REGION_SPOOF.resetToDefault();
            SettingsStatus.simSpoofEnabled = sim;
            SettingsStatus.regionSpoofEnabled = region;
        }
    }

    /**
     * The store-region row names the switch that is off. It always named Match locale, so with
     * Match locale on and Override SIM details off it sent the reader to a switch already on.
     */
    @Test public void theStoreRegionRowNamesTheSwitchThatIsActuallyOff() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.SIM_SPOOF.save(false);
            Settings.REGION_SPOOF.save(true);
            TikTokPreferenceFragment page = attachSection(activity, "REGION");
            Preference store = findPreference(page.getPreferenceScreen(), "Override store region (experimental)");
            assertNotNull("the store region row is not on the page", store);
            assertFalse(store.isEnabled());
            String simOff = String.valueOf(store.getSummary());
            assertTrue("the row named a switch that is already on: " + simOff,
                    simOff.endsWith("Turn on Override SIM details first."));

            Settings.REGION_SPOOF.save(false);
            refreshAvailability(page);
            String bothOff = String.valueOf(store.getSummary());
            assertTrue("with both off the nearer switch is the one named: " + bothOff,
                    bothOff.endsWith("Turn on Match locale and timezone to country first."));
        } finally {
            Settings.SIM_SPOOF.resetToDefault();
            Settings.REGION_SPOOF.resetToDefault();
        }
    }

    /** #507: Latest time waits on two switches and names the one still off, the same way. */
    @Test public void theLatestTimeRowNamesTheStreakSwitchThatIsActuallyOff() throws Exception {
        boolean streak = SettingsStatus.autoStreakEnabled;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.autoStreakEnabled = true;
            Settings.AUTO_STREAK.save(true);
            Settings.AUTO_STREAK_RANDOM.save(false);
            TikTokPreferenceFragment page = attachSection(activity, "INBOX");
            Preference latest = findPreference(page.getPreferenceScreen(), "Latest time");
            assertNotNull("the Latest time row is not on the page", latest);
            assertNotNull("the Random time row is not on the page",
                    findPreference(page.getPreferenceScreen(), "Random time each day"));
            assertFalse(latest.isEnabled());
            String randomOff = String.valueOf(latest.getSummary());
            assertTrue("the row named a switch that is already on: " + randomOff,
                    randomOff.endsWith("Turn on Random time each day first."));

            Settings.AUTO_STREAK_RANDOM.save(true);
            Settings.AUTO_STREAK.save(false);
            refreshAvailability(page);
            String streakOff = String.valueOf(latest.getSummary());
            assertTrue("with Random on, the streak switch is the one named: " + streakOff,
                    streakOff.endsWith("Turn on Keep a streak going first."));

            Settings.AUTO_STREAK.save(true);
            refreshAvailability(page);
            assertTrue("both on and the row is still greyed", latest.isEnabled());
        } finally {
            Settings.AUTO_STREAK.resetToDefault();
            Settings.AUTO_STREAK_RANDOM.resetToDefault();
            SettingsStatus.autoStreakEnabled = streak;
        }
    }

    /** #637: the per-chat time and the built-in messages each wait on two switches, like Latest time. */
    @Test public void theNewStreakRowsNameTheSwitchThatIsStillOff() throws Exception {
        boolean streak = SettingsStatus.autoStreakEnabled;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.autoStreakEnabled = true;
            Settings.AUTO_STREAK.save(true);
            TikTokPreferenceFragment page = attachSection(activity, "INBOX");
            Preference eachTime = findPreference(page.getPreferenceScreen(), "A different time for each chat");
            Preference builtIn = findPreference(page.getPreferenceScreen(), "Add built-in messages");
            assertNotNull("the per-chat time row is not on the page", eachTime);
            assertNotNull("the built-in messages row is not on the page", builtIn);
            assertNotNull(findPreference(page.getPreferenceScreen(), "A different message for each chat"));
            assertNotNull(findPreference(page.getPreferenceScreen(), "Missed messages"));
            assertFalse(eachTime.isEnabled());
            assertTrue(String.valueOf(eachTime.getSummary()),
                    String.valueOf(eachTime.getSummary()).endsWith("Turn on Random time each day first."));
            assertFalse(builtIn.isEnabled());
            assertTrue(String.valueOf(builtIn.getSummary()),
                    String.valueOf(builtIn.getSummary()).endsWith("Turn on A different message for each chat first."));

            Settings.AUTO_STREAK_RANDOM.save(true);
            Settings.AUTO_STREAK_MIX.save(true);
            Settings.AUTO_STREAK.save(false);
            refreshAvailability(page);
            assertTrue(String.valueOf(eachTime.getSummary()).endsWith("Turn on Keep a streak going first."));
            assertTrue(String.valueOf(builtIn.getSummary()).endsWith("Turn on Keep a streak going first."));

            Settings.AUTO_STREAK.save(true);
            refreshAvailability(page);
            assertTrue(eachTime.isEnabled());
            assertTrue(builtIn.isEnabled());
        } finally {
            Settings.AUTO_STREAK.resetToDefault();
            Settings.AUTO_STREAK_RANDOM.resetToDefault();
            Settings.AUTO_STREAK_MIX.resetToDefault();
            SettingsStatus.autoStreakEnabled = streak;
        }
    }

    /** A row waiting on a text field says what to put in it, not which switch to turn on. */
    @Test public void theYtdlnisRowsSayWhatToPutInTheField() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.EXTERNAL_DOWNLOADER_PACKAGE.save("");
            TikTokPreferenceFragment page = attachSection(activity, "DOWNLOADS");
            for (String title : new String[]{"YTDLnis download type", "YTDLnis background mode"}) {
                Preference row = findPreference(page.getPreferenceScreen(), title);
                assertNotNull(title + " is not on the page", row);
                assertFalse(title + " is not greyed", row.isEnabled());
                String summary = String.valueOf(row.getSummary());
                assertTrue(title + " asked for a switch: " + summary, summary.endsWith(
                        "Put " + Settings.YTDLNIS_PACKAGE_NAME + " in Send links to another app first."));
            }
        } finally {
            Settings.EXTERNAL_DOWNLOADER_PACKAGE.resetToDefault();
        }
    }

    /** Two rows that aren't auto-advance no longer sit under its heading. */
    @Test public void onlyAutoAdvanceRowsSitUnderItsHeading() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            PreferenceGroup screen = menuGroup(attachSection(activity, "PLAYBACK"), "section_playback");
            for (String title : new String[]{"Pause the video while comments are open", "Stay on the video in full screen"}) {
                String heading = null;
                for (int index = 0; index < screen.getPreferenceCount(); index++) {
                    Preference row = screen.getPreference(index);
                    if (row instanceof app.morphe.extension.tiktok.settings.preference.SectionHeadingPreference) {
                        heading = String.valueOf(row.getTitle());
                    }
                    if (title.equals(String.valueOf(row.getTitle()))) break;
                }
                assertEquals(title + " sits under the wrong heading", "Staying on a video", heading);
            }
        }
    }

    @Test public void automaticLiveRecordingDefaultsOffAndNeedsRecordLiveEnabled() throws Exception {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.RECORD_LIVE.save(false);
            Settings.AUTO_RECORD_LIVE.resetToDefault();
            TikTokPreferenceFragment page = attachSection(activity, "PLAYBACK");
            Preference row = findPreference(page.getPreferenceScreen(), "Automatically record LIVEs you enter");
            assertNotNull(row);
            assertFalse(((android.preference.SwitchPreference) row).isChecked());
            assertFalse("the automatic option must wait for Record LIVEs you watch", row.isEnabled());
            Settings.RECORD_LIVE.save(true);
            assertTrue(Settings.AUTO_RECORD_LIVE.isAvailable());
        } finally {
            Settings.AUTO_RECORD_LIVE.resetToDefault();
            Settings.RECORD_LIVE.resetToDefault();
        }
    }

    /**
     * The default speed is read only while its switch is on. Its row took a choice that did
     * nothing and said so nowhere; now it greys, and the note sits under the value on its own
     * line rather than running on from it.
     */
    @Test public void aChoiceWaitingOnItsSwitchGreysAndSaysSoOnItsOwnLine() throws Exception {
        boolean speed = SettingsStatus.playbackSpeedEnabled;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.playbackSpeedEnabled = true;
            Settings.DEFAULT_SPEED_ENABLED.save(false);
            TikTokPreferenceFragment page = attachSection(activity, "PLAYBACK");
            Preference choice = findPreference(page.getPreferenceScreen(), "Default playback speed");
            assertNotNull(choice);
            assertFalse("the default speed stayed live with its switch off", choice.isEnabled());
            String[] lines = String.valueOf(choice.getSummary()).split("\n");
            assertEquals("Turn on Use a default playback speed first.", lines[lines.length - 1]);
            assertTrue("the value lost its own line", lines.length >= 2);
        } finally {
            Settings.DEFAULT_SPEED_ENABLED.resetToDefault();
            SettingsStatus.playbackSpeedEnabled = speed;
        }
    }

    /**
     * #555: Double tap greys while Double tap by corner is on, since each corner has its own choice
     * then. Its note said "Turn on Double tap by corner first." over a switch that was already on.
     */
    @Test public void aRowGreyedByASwitchBeingOnSaysToTurnItOff() throws Exception {
        boolean doubleTap = SettingsStatus.doubleTapEnabled;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.doubleTapEnabled = true;
            Settings.DOUBLE_TAP_SPLIT_ZONES.save(true);
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            Preference plain = findPreference(page.getPreferenceScreen(), "Double tap");
            Preference corners = findPreference(page.getPreferenceScreen(), "Double tap by corner");
            assertNotNull("the Double tap row is not on the page", plain);
            assertNotNull("the Double tap by corner row is not on the page", corners);
            assertFalse("Double tap stayed live with the corners on", plain.isEnabled());
            String[] lines = String.valueOf(plain.getSummary()).split("\n");
            assertEquals("Turn off " + corners.getTitle() + " first.", lines[lines.length - 1]);

            Settings.DOUBLE_TAP_SPLIT_ZONES.save(false);
            refreshAvailability(page);
            assertTrue("Double tap stayed greyed with the corners off", plain.isEnabled());
            String live = String.valueOf(plain.getSummary());
            assertFalse("the note is still on the row: " + live, live.contains(" first."));
        } finally {
            Settings.DOUBLE_TAP_SPLIT_ZONES.resetToDefault();
            SettingsStatus.doubleTapEnabled = doubleTap;
        }
    }

    /** #755: the switch that takes the pull-down lock out and the one that forces it on can't both stay on. */
    @Test public void theTwoSpeedLockSwitchesTurnEachOtherOff() throws Exception {
        boolean lock = SettingsStatus.longPressSpeedLockEnabled;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.longPressSpeedLockEnabled = true;
            Settings.ENABLE_LONG_PRESS_SPEED_LOCK.save(true);
            Preference off = findPreference(attachSection(activity, "PLAYBACK").getPreferenceScreen(),
                    "Turn off the pull-down speed lock");
            assertNotNull("the row is not on Playback", off);
            off.getOnPreferenceChangeListener().onPreferenceChange(off, true);
            assertFalse(Settings.ENABLE_LONG_PRESS_SPEED_LOCK.savedValue());

            Settings.DISABLE_LONG_PRESS_SPEED_LOCK.save(true);
            Preference on = findPreference(attachSection(activity, "INTERFACE").getPreferenceScreen(),
                    "Lock the hold speed with a pull down");
            assertNotNull("the row is not on Feed screen", on);
            on.getOnPreferenceChangeListener().onPreferenceChange(on, true);
            assertFalse(Settings.DISABLE_LONG_PRESS_SPEED_LOCK.savedValue());
        } finally {
            Settings.ENABLE_LONG_PRESS_SPEED_LOCK.resetToDefault();
            Settings.DISABLE_LONG_PRESS_SPEED_LOCK.resetToDefault();
            SettingsStatus.longPressSpeedLockEnabled = lock;
        }
    }

    /**
     * #630, #631: TikTok Lite's Feed screen. Its Double tap offers only TikTok default and Do
     * nothing, and Keep Clear display across videos shows without the automatic clear display
     * Lite doesn't get.
     */
    @Test public void liteFeedScreenOffersItsDoubleTapAndKeepClearDisplay() throws Exception {
        for (Field field : statuses.keySet()) field.setBoolean(null, false);
        SettingsStatus.liteDoubleTapEnabled = true;
        SettingsStatus.liteClearDisplayEnabled = true;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            Preference tap = findPreference(page.getPreferenceScreen(), "Double tap");
            assertNotNull("Lite's Double tap row is not on the page", tap);
            assertEquals(Settings.DOUBLE_TAP_ACTION.key, tap.getKey());
            android.preference.ListPreference choice = (android.preference.ListPreference) tap;
            assertArrayEquals(new CharSequence[]{"default", "nothing"}, choice.getEntryValues());
            assertNull("the corners are TikTok's only", findPreference(page.getPreferenceScreen(), "Double tap by corner"));
            Preference keep = findPreference(page.getPreferenceScreen(), "Keep Clear display across videos");
            assertNotNull("Keep Clear display across videos is not on Lite's page", keep);
            assertEquals(Settings.REMEMBER_CLEAR_DISPLAY_ON_SCROLL.key, keep.getKey());
            assertNull("automatic clear display is TikTok's only", findPreference(page.getPreferenceScreen(), "Automatic Clear display"));
        }
    }

    /**
     * #456: the opened video's search bar has its own row with only the overlay patch, no longer
     * under the feed's search button, which is a restart switch that hides that button too.
     */
    @Test public void theOpenedVideoSearchBarRowStandsWithoutTheFeedSearchButton() throws Exception {
        for (Field field : statuses.keySet()) field.setBoolean(null, false);
        SettingsStatus.videoOverlaysEnabled = true;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            Preference row = findPreference(page.getPreferenceScreen(), "Hide the search bar on opened videos");
            assertNotNull("the opened video's search bar row is not on the page", row);
            assertEquals(Settings.HIDE_OPENED_VIDEO_SEARCH.key, row.getKey());
            Preference back = findPreference(page.getPreferenceScreen(), "Hide the Back button there too");
            assertNotNull("its Back row is not on the page", back);
            assertEquals(Settings.HIDE_OPENED_VIDEO_BACK.key, back.getKey());
            assertNull("the feed's search button is its own patch's row",
                    findPreference(page.getPreferenceScreen(), "Hide the search button on the feed"));
        }
    }

    /**
     * #629: TikTok Lite's Feed tabs page has the two tab filters and their pickers, with the
     * summary that says For You stays, Lite's own Search tab (#860), and none of TikTok's other rows.
     */
    @Test public void liteFeedTabsPageHasOnlyTheTwoTabFiltersAndSearch() throws Exception {
        for (Field field : statuses.keySet()) field.setBoolean(null, false);
        SettingsStatus.liteFeedTabsEnabled = true;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "FEED_NAVIGATION");
            PreferenceGroup screen = page.getPreferenceScreen();
            Preference top = findPreference(screen, "Filter feed tabs");
            assertNotNull("Lite's feed tab filter is not on the page", top);
            assertEquals(Settings.FEED_NAVIGATION.key, top.getKey());
            // The filter takes a restart, and the row says so after its own summary.
            assertEquals("Choose which feed tabs stay visible. For You always stays. Restart TikTok to apply this.",
                    String.valueOf(top.getSummary()));
            assertNotNull("the feed tab picker", page.findPreference(Settings.FEED_NAVIGATION_TABS.key));
            Preference bottom = findPreference(screen, "Filter bottom tabs");
            assertNotNull("Lite's bottom tab filter is not on the page", bottom);
            assertEquals(Settings.BOTTOM_NAVIGATION.key, bottom.getKey());
            assertNotNull("the bottom tab picker", page.findPreference(Settings.BOTTOM_NAVIGATION_TABS.key));
            assertNotNull(findPreference(screen, "Block new feed tabs"));
            assertNotNull(findPreference(screen, "Block new bottom tabs"));
            Preference search = findPreference(screen, "Search in place of Explore");
            assertNotNull("Lite's Search tab is not on the page", search);
            assertEquals(Settings.LITE_SEARCH_TAB.key, search.getKey());
            for (String tikTokOnly : new String[]{"Open TikTok on", "Hide the tab names above the feed",
                    "Keep For You on a Home tap", "Long-press Home for Hushfeed settings"}) {
                assertNull(tikTokOnly + " is TikTok's only", findPreference(screen, tikTokOnly));
            }
        }
    }

    /**
     * #628: TikTok Lite's Feed screen has the right column's hides, the caption and the search
     * suggestion, each on the switch TikTok's rows use, and none of TikTok's other overlay rows.
     */
    @Test public void liteFeedScreenHasTheRightColumnCaptionAndSearchHides() throws Exception {
        for (Field field : statuses.keySet()) field.setBoolean(null, false);
        SettingsStatus.liteFeedOverlaysEnabled = true;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            PreferenceGroup screen = page.getPreferenceScreen();
            Preference hides = findPreference(screen, "Hide buttons in the right column");
            assertNotNull("the right column's hides are not on Lite's page", hides);
            assertEquals("feed_right_column_hides", hides.getKey());
            java.util.List<String> keys = new java.util.ArrayList<>();
            for (app.morphe.extension.shared.settings.BooleanSetting setting
                    : ((app.morphe.extension.tiktok.settings.preference.SwitchListPreference) hides).settings()) {
                keys.add(setting.key);
            }
            assertEquals(java.util.Arrays.asList(Settings.HIDE_RAIL_FOLLOW.key, Settings.HIDE_RAIL_LIKE.key,
                    Settings.HIDE_RAIL_COMMENTS.key, Settings.HIDE_RAIL_FAVOURITE.key, Settings.HIDE_RAIL_SHARE.key,
                    Settings.HIDE_RAIL_MUSIC.key, Settings.HIDE_RAIL_COUNTS.key), keys);
            Preference caption = findPreference(screen, "Hide the caption");
            assertNotNull("Hide the caption is not on Lite's page", caption);
            assertEquals(Settings.HIDE_FEED_CAPTION.key, caption.getKey());
            Preference search = findPreference(screen, "Hide the search bar below videos");
            assertNotNull("Hide the search bar below videos is not on Lite's page", search);
            assertEquals(Settings.HIDE_BOTTOM_SEARCH_BAR.key, search.getKey());
            for (String tikTokOnly : new String[]{"Hide the right column", "Feed button size",
                    "Hide the music line", "Hide the LIVE button", "Hide the playlist bar"}) {
                assertNull(tikTokOnly + " is TikTok's only", findPreference(screen, tikTokOnly));
            }
        }
    }

    /** #860: TikTok Lite's Feed screen has the two text sizes, and none of TikTok's color, backdrop or name rows. */
    @Test public void liteFeedScreenHasTheTwoTextSizesOnly() throws Exception {
        for (Field field : statuses.keySet()) field.setBoolean(null, false);
        SettingsStatus.liteFeedTextSizeEnabled = true;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "INTERFACE");
            assertNotNull(page.findPreference(Settings.FEED_DESCRIPTION_TEXT_SIZE.key));
            assertNotNull(page.findPreference(Settings.FEED_AUTHOR_TEXT_SIZE.key));
            for (String tikTokOnly : new String[]{Settings.FEED_TEXT_COLOR.key, Settings.FEED_TEXT_BACKDROP.key,
                    Settings.HIDE_FEED_AUTHOR.key}) {
                assertNull(tikTokOnly + " is TikTok's only", page.findPreference(tikTokOnly));
            }
        }
    }

    @Test public void liteSeekbarHasTheSwitchAndTheTimeOnly() throws Exception {
        for (Field field : statuses.keySet()) field.setBoolean(null, false);
        SettingsStatus.showSeekbarEnabled = true;
        SettingsStatus.liteSeekbarTimeEnabled = true;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attachSection(activity, "PLAYBACK");
            assertNotNull(page.findPreference(Settings.SHOW_SEEKBAR.key));
            assertNotNull(page.findPreference(Settings.SEEKBAR_TIME.key));
            for (String tikTokOnly : new String[]{Settings.SEEKBAR_TIME_PLACEMENT.key,
                    Settings.SEEKBAR_FULL_WIDTH.key, Settings.SEEKBAR_BIG_HANDLE.key,
                    Settings.GLASS_SEEKBAR.key}) {
                assertNull(tikTokOnly + " is TikTok's only", page.findPreference(tikTokOnly));
            }
        }
    }

    /** A greyed number row puts the note on its own line; it ran into "Current: Off" before. */
    @Test public void aGreyedNumberRowPutsTheNoteOnALineOfItsOwn() throws Exception {
        boolean autoAdvance = SettingsStatus.autoAdvanceEnabled;
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            SettingsStatus.autoAdvanceEnabled = true;
            Settings.AUTO_ADVANCE.save(false);
            Settings.AUTO_ADVANCE_LIMIT.save(0);
            TikTokPreferenceFragment page = attachSection(activity, "PLAYBACK");
            Preference limit = findPreference(page.getPreferenceScreen(), "Auto-advance session limit");
            Preference parent = findPreference(page.getPreferenceScreen(), "Auto-advance videos");
            assertNotNull(limit);
            assertNotNull(parent);
            String[] lines = String.valueOf(limit.getSummary()).split("\n");
            assertEquals("Turn on " + parent.getTitle() + " first.", lines[lines.length - 1]);
            assertEquals("Current: Off", lines[lines.length - 2]);

            Settings.AUTO_ADVANCE.save(true);
            refreshAvailability(page);
            assertTrue(String.valueOf(limit.getSummary()).endsWith("Current: Off"));
        } finally {
            Settings.AUTO_ADVANCE.resetToDefault();
            Settings.AUTO_ADVANCE_LIMIT.resetToDefault();
            SettingsStatus.autoAdvanceEnabled = autoAdvance;
        }
    }

    /** The pass the settings screen makes over every row when it opens. */
    private static void refreshAvailability(TikTokPreferenceFragment page) throws Exception {
        java.lang.reflect.Method method = app.morphe.extension.shared.settings.preference
                .AbstractPreferenceFragment.class.getDeclaredMethod("updateUIToSettingValues");
        method.setAccessible(true);
        method.invoke(page);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * A switch greyed by its parent still shows whether it is on. The track put -state_enabled
     * first, so a disabled switch never reached the checked entry and looked the same on as
     * off: a reader could not see what it would come back as.
     */
    @Test public void aGreyedSwitchStillShowsWhetherItIsOn() {
        try (var owner = Robolectric.buildActivity(PageActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            android.widget.Switch control = new android.widget.Switch(activity);
            app.morphe.extension.tiktok.settings.preference.SettingsUi.styleSwitch(control);
            android.graphics.drawable.Drawable track = control.getTrackDrawable();

            int offEnabled = trackColour(track, new int[]{android.R.attr.state_enabled});
            int onEnabled = trackColour(track,
                    new int[]{android.R.attr.state_enabled, android.R.attr.state_checked});
            int offDisabled = trackColour(track, new int[]{-android.R.attr.state_enabled});
            int onDisabled = trackColour(track,
                    new int[]{-android.R.attr.state_enabled, android.R.attr.state_checked});

            assertNotEquals("on and off look the same while enabled", offEnabled, onEnabled);
            assertNotEquals("a greyed switch looks the same on as off", offDisabled, onDisabled);
            assertNotEquals("a greyed switch that is on looks live", onEnabled, onDisabled);
        }
    }

    /** What the track paints in the state given, at its centre. */
    private static int trackColour(android.graphics.drawable.Drawable track, int[] state) {
        track.setState(state);
        android.graphics.drawable.Drawable current = track.getCurrent();
        int width = Math.max(1, current.getIntrinsicWidth());
        int height = Math.max(1, current.getIntrinsicHeight());
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
                width, height, android.graphics.Bitmap.Config.ARGB_8888);
        current.setBounds(0, 0, width, height);
        current.draw(new android.graphics.Canvas(bitmap));
        return bitmap.getPixel(width / 2, height / 2);
    }
}
