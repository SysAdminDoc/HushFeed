/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.feedfilter.HiddenPostsFixture;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class HiddenPostsPreferenceTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    /** A tap opens the hidden post's own page, and the feed rules let it onto that page. */
    @Test public void aTapOpensTheHiddenPostPastItsRule() {
        Activity page = Robolectric.buildActivity(Activity.class).setup().get();
        Settings.BLOCKED_CAPTION_WORDS.save("dance");
        HiddenPostsFixture.hideOne("7701777817456987405");
        try {
            HiddenPostsPreference row = new HiddenPostsPreference(page);
            row.getOnPreferenceClickListener().onPreferenceClick(row);
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            ListView list = list(dialog.getWindow().getDecorView());
            assertNotNull(list);
            assertEquals(1, list.getAdapter().getCount());

            list.performItemClick(list.getAdapter().getView(0, null, list), 0, 0);
            Intent started = Shadows.shadowOf(page).getNextStartedActivity();
            assertEquals("7701777817456987405", started.getStringExtra("id"));
            assertEquals("the rule took it off its own page", 1, HiddenPostsFixture.loadAgain("7701777817456987405"));
        } finally {
            Settings.BLOCKED_CAPTION_WORDS.resetToDefault();
            HiddenPostsFixture.reset();
        }
    }

    private static ListView list(View view) {
        if (view instanceof ListView) return (ListView) view;
        if (!(view instanceof ViewGroup)) return null;
        for (int at = 0; at < ((ViewGroup) view).getChildCount(); at++) {
            ListView found = list(((ViewGroup) view).getChildAt(at));
            if (found != null) return found;
        }
        return null;
    }
}
