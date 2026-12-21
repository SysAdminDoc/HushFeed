package app.morphe.extension.tiktok.settings;

import static org.junit.Assert.*;
import android.os.Bundle;
import android.preference.SwitchPreference;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.preference.NumberInputPreference;
import app.morphe.extension.tiktok.settings.preference.RestartPendingPreference;
import app.morphe.extension.tiktok.settings.preference.TikTokPreferenceFragment;
import org.junit.Rule;
import org.junit.Test;
import org.junit.After;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "night")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RestartNoticeTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    @After public void tearDownStatus() {
        SettingsStatus.foldableSplitViewEnabled = false;
    }
    @Test public void cachedCommentFiltersOfferApplyUntilTheChangeIsUndone() {
        boolean old = SettingsStatus.commentToolsEnabled;
        SettingsStatus.commentToolsEnabled = true;
        try (var owner = Robolectric.buildActivity(app.morphe.extension.tiktok.captions.CaptionToolsTest.CaptionActivity.class).setup().visible()) {
            var activity = owner.get();
            Utils.setContext(activity);
            var fragment = new TikTokPreferenceFragment();
            Bundle arguments = new Bundle();
            arguments.putString("morphe_settings_section", "COMMENTS");
            fragment.setArguments(arguments);
            activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
            activity.getFragmentManager().executePendingTransactions();
            android.view.View slot = fragment.getView().findViewWithTag("hushfeed_restart_slot");
            for (var filter : java.util.List.of(Settings.HIDE_VOICE_COMMENTS, Settings.HIDE_COMMENT_MEDIA,
                    Settings.HIDE_SPAM_COMMENTS, Settings.HIDE_COMMENT_POLLS, Settings.HIDE_COMMENT_REPLY_PREVIEWS,
                    Settings.HIDE_TRENDING_STICKER_COMMENTS, Settings.COMMENT_KEYWORD_FILTER)) {
                var toggle = (SwitchPreference) fragment.findPreference(filter.key);
                boolean before = toggle.isChecked();
                try {
                    toggle.setChecked(!before);
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                    assertEquals(filter.key, !before, filter.get().booleanValue());
                    assertEquals(filter.key, android.view.View.VISIBLE, slot.getVisibility());
                } finally {
                    toggle.setChecked(before);
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                }
                assertNotEquals(filter.key, android.view.View.VISIBLE, slot.getVisibility());
            }
        } finally {
            SettingsStatus.commentToolsEnabled = old;
        }
    }

    @Test public void preferenceChangesSaveImmediatelyWithoutOpeningRestartDialog() throws Exception {
        try (var owner = Robolectric.buildActivity(app.morphe.extension.tiktok.captions.CaptionToolsTest.CaptionActivity.class).setup().visible()) {
            var activity = owner.get();
            Utils.setContext(activity);
            Settings.FOLDABLE_SPLIT_VIEW.save(false);
            Settings.FOLDABLE_SPLIT_VIEW_MIN_WIDTH_DP.save(600);
            SettingsStatus.foldableSplitViewEnabled = true;
            var fragment = new TikTokPreferenceFragment();
            Bundle arguments = new Bundle();
            arguments.putString("morphe_settings_section", "BEHAVIOR");
            fragment.setArguments(arguments);
            activity.getFragmentManager().beginTransaction().replace(android.R.id.content, fragment).commit();
            activity.getFragmentManager().executePendingTransactions();
            ((SwitchPreference) fragment.findPreference("foldable_split_view")).setChecked(true);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertTrue(Settings.FOLDABLE_SPLIT_VIEW.get());
            assertNull(ShadowDialog.getLatestDialog());
            // The restart a switch owes is the green button pinned under the page. The bar that
            // came up beside it went in the S22 look pass (d04bee005), so nothing else offers it.
            android.view.View slot = fragment.getView().findViewWithTag("hushfeed_restart_slot");
            assertNotNull("the page has no slot for the restart button", slot);
            assertEquals("the restart button isn't under the page", android.view.View.VISIBLE, slot.getVisibility());
            assertTrue("the button doesn't offer the restart: " + textOf(slot),
                    textOf(slot).contains(RestartPendingPreference.BUTTON_TEXT));
            // What the restart applies goes to a screen reader with the button.
            android.view.View button = slot.findViewWithTag(RestartPendingPreference.ROW_TAG);
            assertNotNull("the slot holds no restart button", button);
            assertTrue("the button doesn't say what it applies: " + button.getContentDescription(),
                    String.valueOf(button.getContentDescription()).contains(RestartPendingPreference.label(activity)));
            assertNull("a toast offers the restart beside the button", ShadowToast.getTextOfLatestToast());
            ((NumberInputPreference) fragment.findPreference("foldable_split_view_min_width_dp")).setValue("720");
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(720, (int) Settings.FOLDABLE_SPLIT_VIEW_MIN_WIDTH_DP.get());
            assertNull(ShadowDialog.getLatestDialog());
            assertFalse(activity.isFinishing());
            app.morphe.extension.tiktok.UiCapture.save(activity.getWindow().getDecorView(), "restart-notice-settings.png");
        }
    }

    /** Every line of text under [view], joined. */
    private static String textOf(android.view.View view) {
        if (view instanceof android.widget.TextView) return String.valueOf(((android.widget.TextView) view).getText());
        StringBuilder text = new StringBuilder();
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) text.append(textOf(group.getChildAt(i))).append('\n');
        }
        return text.toString();
    }
}
