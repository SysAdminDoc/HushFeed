package app.morphe.extension.tiktok.settings;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.preference.Preference;
import android.preference.PreferenceScreen;
import android.preference.TwoStatePreference;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.preference.SectionHeadingPreference;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The settings screen in the look every Hush package shares (HushGram's SettingsDialog): the
 * grouped main page with its risk notice and tools, categories that open as pages of their own
 * with chips and Reset to defaults, the red mark on what TikTok can see, and the green restart
 * button. Everything is found by key and shown text, the way a reader finds it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w480dp-h960dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class SettingsRedesignTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private static final String RISK_NOTICE = "hushfeed_risk_notice";
    private static final String RISK_AGAIN = "hushfeed_risk_notice_again";
    private static final String RISK_LINE = "TikTok can see this.";
    private static final String RISK_TITLE = "About your TikTok account";
    private final Map<Field, Boolean> statuses = new LinkedHashMap<>();

    public static class ThemeActivity extends Activity {
        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
            // Where the settings screen's Undo bar goes, as TikTokActivityHook marks it.
            findViewById(android.R.id.content).setTag(
                    app.morphe.extension.tiktok.settings.preference.SettingsActionBanner.CONTENT_ROOT_TAG);
        }
    }

    @Before public void installEveryPatch() throws Exception {
        for (Field field : SettingsStatus.class.getDeclaredFields()) {
            if (field.getType() == boolean.class && Modifier.isStatic(field.getModifiers())) {
                field.setAccessible(true);
                statuses.put(field, field.getBoolean(null));
                field.setBoolean(null, true);
            }
        }
    }

    @After public void restoreStatuses() throws Exception {
        for (var entry : statuses.entrySet()) entry.getKey().setBoolean(null, entry.getValue());
        Setting<?> dismissed = Setting.getSettingFromPath("hushfeed_risk_notice_dismissed");
        if (dismissed != null) dismissed.resetToDefault();
    }

    @Test public void theMainPageGroupsItsCategoriesAndEndsWithItsTools() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attach(activity, null);
            PreferenceScreen screen = home.getPreferenceScreen();
            List<String> groups = new ArrayList<>();
            for (int index = 0; index < screen.getPreferenceCount(); index++) {
                Preference row = screen.getPreference(index);
                if (row instanceof SectionHeadingPreference) groups.add(String.valueOf(row.getTitle()));
            }
            assertEquals(Arrays.asList("Privacy", "Content", "Media and storage", "Look", "App"), groups);
            // Colors and language and Pause and diagnostics are categories of their own now.
            assertEquals("Colors and language", String.valueOf(home.findPreference("section_look").getTitle()));
            assertEquals("Pause and diagnostics",
                    String.valueOf(home.findPreference("section_diagnostics").getTitle()));
            ListView list = list(home);
            int report = positionOf(list, "action_report_problem");
            int export = positionOf(list, "action_export_settings");
            int restore = positionOf(list, "action_import_settings");
            int suspended = positionOf(list, "hushfeed_suspended");
            int support = positionOf(list, "action_support_hushfeed");
            assertTrue("Export settings isn't on the main page", export >= 0);
            assertEquals("Export settings", String.valueOf(home.findPreference("action_export_settings").getTitle()));
            assertEquals("Import settings", String.valueOf(home.findPreference("action_import_settings").getTitle()));
            assertTrue("the tools aren't in their order: report " + report + ", export " + export
                            + ", import " + restore + ", suspended " + suspended + ", support " + support,
                    report < export && export < restore && restore < suspended && suspended < support);
        }
    }

    @Test public void theRiskNoticeLeadsTheMainPageUntilGotIt() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attach(activity, null);
            ListView list = list(home);
            int notice = positionOf(list, RISK_NOTICE);
            assertTrue("the risk notice isn't on the main page", notice >= 0);
            assertTrue("the risk notice sits under the search", notice < positionOf(list, "action_search_settings"));
            View card = rendered(list, notice);
            assertNotNull(findText(card, RISK_TITLE));
            View gotIt = card.findViewWithTag("hushfeed_risk_notice_got_it");
            assertNotNull("the notice has no Got it", gotIt);
            assertEquals("Got it", String.valueOf(((TextView) gotIt).getText()));
            assertTrue(gotIt.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull("Got it left the notice up", home.findPreference(RISK_NOTICE));
            assertEquals(-1, positionOf(list, RISK_NOTICE));

            TikTokPreferenceFragment again = attach(activity, null);
            assertNull("the notice came back after Got it", again.findPreference(RISK_NOTICE));
        }
    }

    /**
     * After Got it, About Hushfeed still has the notice: its last row shows the same words in a
     * dialog and turns nothing back on. While the notice still shows, About has the row too.
     */
    @Test public void aboutReadsTheNoticeAgainAfterGotIt() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.RISK_NOTICE_DISMISSED.save(true);
            TikTokPreferenceFragment home = attach(activity, null);
            assertNull("the notice stays off the top", home.findPreference(RISK_NOTICE));
            Preference about = home.findPreference("hub_about");
            assertTrue(about.getOnPreferenceClickListener().onPreferenceClick(about));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Preference again = home.findPreference(RISK_AGAIN);
            assertNotNull("About has no row for the notice", again);
            assertSame("the row isn't in About", about, again.getParent());
            assertEquals(RISK_TITLE, String.valueOf(again.getTitle()));
            assertEquals("Read the warning from the top of these settings again", String.valueOf(again.getSummary()));
            assertFalse(again.isPersistent());
            assertTrue("the row isn't on screen in About", positionOf(list(home), RISK_AGAIN) >= 0);

            assertTrue(again.getOnPreferenceClickListener().onPreferenceClick(again));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            android.app.AlertDialog shown = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull("a tap showed nothing", shown);
            assertTrue(shown.isShowing());
            assertEquals(RISK_TITLE, String.valueOf(Shadows.shadowOf(shown).getTitle()));
            String message = String.valueOf(Shadows.shadowOf(shown).getMessage());
            assertTrue("not the notice's words: " + message,
                    message.startsWith("TikTok's terms don't allow changed versions of its app like this one")
                            && message.contains("so far nobody has reported an account banned for using Hushfeed.")
                            && message.endsWith("Leave those off if you'd rather play it safe."));
            assertTrue("reading it again turned the notice back on", Settings.RISK_NOTICE_DISMISSED.get());
            assertNull(home.findPreference(RISK_NOTICE));
            shown.dismiss();

            Settings.RISK_NOTICE_DISMISSED.save(false);
            TikTokPreferenceFragment fresh = attach(activity, null);
            assertNotNull("the notice on top", fresh.findPreference(RISK_NOTICE));
            Preference freshAbout = fresh.findPreference("hub_about");
            assertTrue(freshAbout.getOnPreferenceClickListener().onPreferenceClick(freshAbout));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNotNull("and About has it too", fresh.findPreference(RISK_AGAIN));
        } finally {
            Settings.RISK_NOTICE_DISMISSED.save(false);
        }
    }

    @Test public void whatTikTokCanSeeIsMarkedRedAndSaysSo() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attach(activity, "PRIVACY");
            ListView list = list(page);
            View marked = rendered(list, positionOf(list, Settings.STOP_WATCH_HISTORY.key));
            TextView summary = marked.findViewById(android.R.id.summary);
            assertNotNull(summary);
            assertEquals(View.VISIBLE, summary.getVisibility());
            assertTrue("Keep videos out of Watch history doesn't say TikTok sees it: " + summary.getText(),
                    String.valueOf(summary.getText()).contains(RISK_LINE));
            // HushGram's 2026-12-28 rows: no icon at the start; the red ! leads the line itself.
            ImageView icon = marked.findViewById(android.R.id.icon);
            assertTrue("a page row kept a leading icon", icon == null || !icon.isShown());
            CharSequence line = summary.getText();
            int bang = String.valueOf(line).lastIndexOf("! " + RISK_LINE);
            assertTrue("the line doesn't start with the red !: " + line, bang >= 0);
            assertEquals("the ! isn't drawn as the mark", 1, ((android.text.Spanned) line)
                    .getSpans(bang, bang + 1, android.text.style.ReplacementSpan.class).length);

            View plain = rendered(list, positionOf(list, Settings.HIDE_VPN.key));
            TextView plainSummary = plain.findViewById(android.R.id.summary);
            assertFalse("Hide a VPN connection got the line TikTok-visible switches carry",
                    plainSummary != null && String.valueOf(plainSummary.getText()).contains(RISK_LINE));
        }
    }

    @Test public void aCategoryOpensAsAPageWithChipsAndBackReturnsToTheMainPage() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attach(activity, null);
            ListView list = list(home);
            assertNull("chips show on the main page", home.getView().findViewWithTag("hushfeed_category_strip"));
            Preference playback = home.findPreference("section_playback");
            assertTrue(playback.getOnPreferenceClickListener().onPreferenceClick(playback));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertSame("the page replaced the settings fragment", home,
                    activity.getFragmentManager().findFragmentById(android.R.id.content));
            assertTrue("Playback's rows aren't on its page", positionOf(list, Settings.AUTO_ADVANCE.key) >= 0);
            assertEquals("the other categories stayed under Playback's page", -1, positionOf(list, "section_downloads"));
            assertEquals(-1, positionOf(list, "action_report_problem"));
            // The page is a filter over the whole list, so each row it draws has to be its own
            // and not the one at the same place on the main page.
            Preference autoAdvance = home.findPreference(Settings.AUTO_ADVANCE.key);
            TextView drawn = rendered(list, positionOf(list, Settings.AUTO_ADVANCE.key))
                    .findViewById(android.R.id.title);
            assertNotNull("Auto scroll's row has no title", drawn);
            assertEquals("the page drew another row in Auto scroll's place",
                    String.valueOf(autoAdvance.getTitle()), String.valueOf(drawn.getText()));

            View strip = home.getView().findViewWithTag("hushfeed_category_strip");
            assertNotNull("an open page has no chips", strip);
            View downloads = strip.findViewWithTag("section_downloads");
            assertNotNull("there's no Downloads chip", downloads);
            assertTrue(strip.findViewWithTag("section_playback").isSelected());
            assertTrue(downloads.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue("the chip didn't open Downloads", positionOf(list, "download_video_quality") >= 0);
            assertEquals("Playback's rows stayed on the Downloads page", -1, positionOf(list, Settings.AUTO_ADVANCE.key));

            ViewGroup toolbar = home.getView().findViewWithTag("hushfeed_toolbar");
            assertTrue(toolbar.getChildAt(0).performClick());
            activity.getFragmentManager().executePendingTransactions();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse("Back on a page left settings", activity.isFinishing());
            assertTrue("Back didn't bring the categories back", positionOf(list, "section_playback") >= 0
                    && positionOf(list, "section_downloads") >= 0);
            assertEquals(-1, positionOf(list, "download_video_quality"));
            assertNull("chips stayed on the main page", home.getView().findViewWithTag("hushfeed_category_strip"));
        }
    }

    @Test public void resetToDefaultsPutsThePageBackAndUndoRestoresIt() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.AUTO_ADVANCE.save(true);
            Settings.FIT_VIDEO_TO_SCREEN.save(!Settings.FIT_VIDEO_TO_SCREEN.defaultValue);
            TikTokPreferenceFragment page = attach(activity, "PLAYBACK");
            Preference reset = page.findPreference("action_reset_page");
            assertNotNull("the page has no Reset to defaults", reset);
            assertEquals("Reset to defaults", String.valueOf(reset.getTitle()));
            ListView list = list(page);
            int last = -1;
            for (int position = 0; position < list.getAdapter().getCount(); position++) {
                if (list.getAdapter().getItem(position) instanceof Preference) last = position;
            }
            assertSame("Reset to defaults isn't the page's last row", reset, list.getAdapter().getItem(last));

            assertTrue(reset.getOnPreferenceClickListener().onPreferenceClick(reset));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Settings.AUTO_ADVANCE.defaultValue, Settings.AUTO_ADVANCE.get());
            assertEquals(Settings.FIT_VIDEO_TO_SCREEN.defaultValue, Settings.FIT_VIDEO_TO_SCREEN.get());
            assertTrue(((TwoStatePreference) page.findPreference(Settings.AUTO_ADVANCE.key)).isChecked()
                    == Settings.AUTO_ADVANCE.defaultValue);
            View decor = activity.getWindow().getDecorView();
            TextView message = decor.findViewWithTag("hushfeed_settings_action_message");
            assertNotNull("the reset said nothing", message);
            assertEquals("Page reset to defaults", String.valueOf(message.getText()));
            TextView undo = decor.findViewWithTag("hushfeed_settings_action_button");
            assertEquals("Undo", String.valueOf(undo.getText()));
            assertTrue(undo.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue("Undo didn't put Auto scroll back", Settings.AUTO_ADVANCE.get());
            assertEquals(!Settings.FIT_VIDEO_TO_SCREEN.defaultValue, Settings.FIT_VIDEO_TO_SCREEN.get());

            // Undo also brought back anything an earlier test left off its default on this page,
            // so reset it once more; a reset right after a reset has nothing left to change.
            assertTrue(reset.getOnPreferenceClickListener().onPreferenceClick(reset));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(reset.getOnPreferenceClickListener().onPreferenceClick(reset));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            message = decor.findViewWithTag("hushfeed_settings_action_message");
            assertEquals("a reset left these off their defaults: " + offDefaults(list),
                    "This page is already at its defaults", String.valueOf(message.getText()));
        } finally {
            Settings.AUTO_ADVANCE.resetToDefault();
            Settings.FIT_VIDEO_TO_SCREEN.resetToDefault();
        }
    }

    /**
     * ST13 on the S22: after Reset to defaults and then Undo, "Tap to apply changes" stayed up
     * though nothing differed from what TikTok ran, and flipping the switch away from that made
     * it go. The button follows "differs from what's running" after the reset, after Undo and
     * after a later flip.
     */
    @Test public void aResetAndItsUndoOweARestartOnlyWhileTheyDifferFromWhatRuns() throws Exception {
        String key = Settings.AUTO_ADVANCE_HIDE_INDICATOR.key;
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            // TikTok started with the switch on.
            Settings.AUTO_ADVANCE_HIDE_INDICATOR.save(true);
            TikTokPreferenceFragment page = attach(activity, "PLAYBACK");
            assertTrue(Settings.AUTO_ADVANCE_HIDE_INDICATOR.rebootApp);
            Preference reset = page.findPreference("action_reset_page");
            assertNotNull(page.findPreference(key));

            assertTrue(reset.getOnPreferenceClickListener().onPreferenceClick(reset));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(Settings.AUTO_ADVANCE_HIDE_INDICATOR.get());
            assertTrue("the reset owes no restart",
                    app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment.restartPending.contains(key));
            assertNotNull("no button after the reset", page.findPreference("hushfeed_restart_pending"));

            TextView undo = activity.getWindow().getDecorView().findViewWithTag("hushfeed_settings_action_button");
            assertEquals("Undo", String.valueOf(undo.getText()));
            assertTrue(undo.performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(Settings.AUTO_ADVANCE_HIDE_INDICATOR.get());
            assertFalse("Undo left a restart owed with nothing changed",
                    app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment.restartPending.contains(key));
            assertNull("the button stayed up after Undo", page.findPreference("hushfeed_restart_pending"));

            // Off now differs from what runs, so the button comes back.
            ((TwoStatePreference) page.findPreference(key)).setChecked(false);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue("a flip away from what runs owes no restart",
                    app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment.restartPending.contains(key));
            assertNotNull("no button after the flip", page.findPreference("hushfeed_restart_pending"));
        } finally {
            Settings.AUTO_ADVANCE_HIDE_INDICATOR.resetToDefault();
        }
    }

    @Test public void aPendingRestartIsAGreenTapToApplyButton() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            Settings.FOLDABLE_SPLIT_VIEW.save(false);
            TikTokPreferenceFragment page = attach(activity, "BEHAVIOR");
            ((TwoStatePreference) page.findPreference(Settings.FOLDABLE_SPLIT_VIEW.key)).setChecked(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ListView list = list(page);
            assertNotNull("a restart-gated switch owes no restart", page.findPreference("hushfeed_restart_pending"));
            assertEquals("the button is a row between the chips and Search", -1,
                    positionOf(list, "hushfeed_restart_pending"));
            ViewGroup slot = page.getView().findViewWithTag("hushfeed_restart_slot");
            assertNotNull("nothing pinned under the page", slot);
            assertEquals(View.VISIBLE, slot.getVisibility());
            TextView button = slot.findViewWithTag("hushfeed_restart_pending_row");
            assertNotNull(button);
            // The button is the restart: no white Restart now bar comes up beside it.
            View banner = activity.getWindow().getDecorView().findViewWithTag("hushfeed_settings_action_button");
            assertTrue("a Restart now bar came up beside the button: "
                            + (banner == null ? "" : ((TextView) banner).getText()),
                    banner == null || !banner.isShown());
            assertEquals("Tap to apply changes", String.valueOf(button.getText()));
            Drawable background = button.getBackground();
            assertTrue("the button has no ripple", background instanceof RippleDrawable);
            Drawable surface = ((RippleDrawable) background).getDrawable(0);
            assertTrue(surface instanceof GradientDrawable);
            assertEquals("the button isn't green", 0xFF2E7D32,
                    ((GradientDrawable) surface).getColor().getDefaultColor());
            Drawable[] ends = button.getCompoundDrawablesRelative();
            assertNotNull("the button has no restart glyph", ends[0]);
            assertNotNull("the button has no chevron", ends[2]);
            assertTrue(String.valueOf(button.getContentDescription()).startsWith("Tap to apply changes"));
        } finally {
            Settings.FOLDABLE_SPLIT_VIEW.resetToDefault();
        }
    }

    /**
     * The risk card wears the red ! its words point at, and the "!" in its words is red too
     * (S22, 12-12: no mark showed, and the "!" in the sentence was plain grey).
     */
    @Test public void theRiskNoticeShowsTheRedMarkItsWordsPointAt() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attach(activity, null);
            ListView list = list(home);
            View card = rendered(list, positionOf(list, RISK_NOTICE));
            ImageView bang = card.findViewById(android.R.id.icon);
            assertNotNull("the card has no mark", bang == null ? null : bang.getDrawable());
            assertEquals("the card's red ! is hidden", View.VISIBLE, bang.getVisibility());
            assertTrue("the mark has no room", bang.getWidth() > 0 && bang.getHeight() > 0);
            TextView words = card.findViewById(android.R.id.summary);
            CharSequence text = words.getText();
            int mark = String.valueOf(text).indexOf('!');
            assertTrue("the card's words name no red !: " + text, mark >= 0);
            assertTrue("the words carry no color of their own", text instanceof android.text.Spanned);
            android.text.style.ForegroundColorSpan[] colors = ((android.text.Spanned) text)
                    .getSpans(mark, mark + 1, android.text.style.ForegroundColorSpan.class);
            assertEquals("the ! in the words is plain grey", 1, colors.length);
            int red = colors[0].getForegroundColor();
            assertTrue("the ! isn't red: " + Integer.toHexString(red),
                    android.graphics.Color.red(red) > 180 && android.graphics.Color.green(red) < 120);
            assertNotEquals(words.getCurrentTextColor(), red);
        }
    }

    /**
     * A category's page names itself in the bar by Back, in plain text, however far it scrolls,
     * with search at the bar's end; the main page's bar carries Hushfeed's logo and name instead
     * (HushGram's 2026-12-28 bar).
     */
    @Test public void aPagesBarNamesThePageAndTheMainPagesNamesHushfeed() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attach(activity, "PLAYBACK");
            ListView list = list(page);
            assertTrue(positionOf(list, Settings.AUTO_ADVANCE.key) >= 0);
            View brand = page.getView().findViewWithTag("hushfeed_bar_brand");
            assertNotEquals("the page's bar shows Hushfeed's name", View.VISIBLE, brand.getVisibility());
            TextView name = page.getView().findViewWithTag("hushfeed_bar_page_name");
            assertEquals(View.VISIBLE, name.getVisibility());
            assertEquals("Playback", String.valueOf(name.getText()));
            assertFalse("the page's name wears the gradient", app.morphe.extension.tiktok.settings.preference.ShimmerTitle.wears(name));
            rendered(list, list.getAdapter().getCount() - 1);
            assertEquals("the bar lost the page's name once it scrolled", View.VISIBLE, name.getVisibility());
            ViewGroup toolbar = page.getView().findViewWithTag("hushfeed_toolbar");
            assertTrue("the bar has no back arrow", toolbar.getChildAt(0).isShown());
            View search = page.getView().findViewWithTag("hushfeed_bar_search");
            assertTrue("the page's bar has no search", search.isShown());
            assertSame(search, toolbar.getChildAt(toolbar.getChildCount() - 1));

            TikTokPreferenceFragment home = attach(activity, null);
            rendered(list(home), list(home).getAdapter().getCount() - 1);
            assertEquals("the main page's bar lost its name", View.VISIBLE,
                    ((TextView) home.getView().findViewWithTag("hushfeed_page_title")).getVisibility());
            assertEquals(View.VISIBLE, home.getView().findViewWithTag("hushfeed_bar_brand").getVisibility());
            assertNotEquals(View.VISIBLE, home.getView().findViewWithTag("hushfeed_bar_page_name").getVisibility());
        }
    }

    /**
     * On a page, Search comes first and the chips right under it, as a row of the page; once they
     * scroll away a copy with a hairline under it stays pinned over the rows (S22, 12-12: the
     * chips sat above Search).
     */
    @Test public void aPageShowsSearchThenItsChipsAndPinsThemOnceTheyScrollAway() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment page = attach(activity, "PLAYBACK");
            ListView list = list(page);
            int search = positionOf(list, "action_search_settings");
            int chips = positionOf(list, "hushfeed_category_chips");
            assertTrue("the page has no Search", search >= 0);
            assertEquals("the chips aren't right under Search", search + 1, chips);
            View strip = rendered(list, chips).findViewWithTag("hushfeed_category_strip");
            assertNotNull("the chips' row shows no chips", strip);
            assertTrue(strip.findViewWithTag("section_playback").isSelected());
            assertNull("the row under Search has a hairline", strip.findViewWithTag("hushfeed_category_strip_hairline"));
            ViewGroup pinned = page.getView().findViewWithTag("hushfeed_pinned_chips");
            assertNotNull(pinned);
            assertEquals("a pinned copy shows while the chips are in sight", 0, pinned.getChildCount());

            rendered(list, list.getAdapter().getCount() - 1);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue("the chips scrolled away and nothing pinned them", pinned.getChildCount() > 0);
            View copy = pinned.getChildAt(0);
            assertNotNull("the pinned copy has no hairline", copy.findViewWithTag("hushfeed_category_strip_hairline"));
            assertNotNull(copy.findViewWithTag("section_downloads"));
            int[] listAt = new int[2];
            int[] copyAt = new int[2];
            list.getLocationInWindow(listAt);
            copy.getLocationInWindow(copyAt);
            assertEquals("the copy isn't over the list's top", listAt[1], copyAt[1]);

            rendered(list, 0);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("the copy stayed with the chips back in sight", 0, pinned.getChildCount());
        }
    }

    @Test public void theSuspendedStepsOpenInPlaceAndLinkToTikToksHelp() throws Exception {
        try (var owner = Robolectric.buildActivity(ThemeActivity.class).setup().visible()) {
            Activity activity = owner.get();
            Utils.setContext(activity);
            TikTokPreferenceFragment home = attach(activity, null);
            ListView list = list(home);
            Preference suspended = home.findPreference("hushfeed_suspended");
            assertNotNull("there's no If your account gets suspended row", suspended);
            assertEquals("If your account gets suspended", String.valueOf(suspended.getTitle()));
            assertEquals(-1, positionOf(list, "hushfeed_suspended_steps"));
            assertTrue(suspended.getOnPreferenceClickListener().onPreferenceClick(suspended));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertSame(home, activity.getFragmentManager().findFragmentById(android.R.id.content));
            int steps = positionOf(list, "hushfeed_suspended_steps");
            assertEquals("the steps don't open right under the row", positionOf(list, "hushfeed_suspended") + 1, steps);
            Preference help = home.findPreference("hushfeed_suspended_help");
            assertEquals("TikTok's help page for banned accounts", String.valueOf(help.getTitle()));
            assertTrue(help.getOnPreferenceClickListener().onPreferenceClick(help));
            Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull("the help link opened nothing", opened);
            assertEquals(Intent.ACTION_VIEW, opened.getAction());
            assertEquals("https://support.tiktok.com/en/safety-hc/account-and-user-safety/content-violations-and-bans",
                    String.valueOf(opened.getData()));
        }
    }

    private static TikTokPreferenceFragment attach(Activity activity, String section) {
        TikTokPreferenceFragment fragment = new TikTokPreferenceFragment();
        if (section != null) {
            Bundle arguments = new Bundle();
            arguments.putString("morphe_settings_section", section);
            fragment.setArguments(arguments);
        }
        activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
        activity.getFragmentManager().executePendingTransactions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return fragment;
    }

    private static ListView list(TikTokPreferenceFragment fragment) {
        return fragment.getView().findViewById(android.R.id.list);
    }

    /** The settings behind the list's rows that aren't at their defaults, for a failure message. */
    private static List<String> offDefaults(ListView list) {
        List<String> off = new ArrayList<>();
        for (int position = 0; position < list.getAdapter().getCount(); position++) {
            Object item = list.getAdapter().getItem(position);
            if (!(item instanceof Preference) || ((Preference) item).getKey() == null) continue;
            Setting<?> setting = Setting.getSettingFromPath(((Preference) item).getKey());
            if (setting != null && !java.util.Objects.equals(setting.savedValue(), setting.defaultValue)) {
                off.add(setting.key + "=" + setting.savedValue());
            }
        }
        return off;
    }

    private static int positionOf(ListView list, String key) {
        for (int position = 0; position < list.getAdapter().getCount(); position++) {
            Object item = list.getAdapter().getItem(position);
            if (item instanceof Preference && key.equals(((Preference) item).getKey())) return position;
        }
        return -1;
    }

    private static View rendered(ListView list, int position) {
        assertTrue("the row isn't in the list", position >= 0);
        list.setSelectionFromTop(position, 0);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        View row = list.getChildAt(position - list.getFirstVisiblePosition());
        assertNotNull("the row didn't render", row);
        return row;
    }

    private static TextView findText(View view, String text) {
        if (view instanceof TextView && text.equals(String.valueOf(((TextView) view).getText()))) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findText(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
