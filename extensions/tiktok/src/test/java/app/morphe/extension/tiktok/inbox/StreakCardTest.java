/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.*;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.preference.Preference;
import android.preference.PreferenceScreen;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Button;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.UiCapture;
import app.morphe.extension.tiktok.inbox.ChatDeclutterTest.TestActivity;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.InboxPreferenceCategory;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 29, qualifiers = "en-rUS-w480dp-h960dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StreakCardTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Test public void inboxCanReplayAMissedMilestoneWithoutTurningOnAutoSend() throws Exception {
        boolean previous = SettingsStatus.chatDeclutterEnabled;
        boolean auto = SettingsStatus.autoStreakEnabled;
        try (var owner = Robolectric.buildActivity(TestActivity.class).setup()) {
            TestActivity screen = owner.get();
            SettingsStatus.chatDeclutterEnabled = true;
            SettingsStatus.autoStreakEnabled = false;
            PausedProcess.set(false);
            PreferenceScreen rows = screen.getPreferenceManager().createPreferenceScreen(screen);
            new InboxPreferenceCategory(screen, rows);
            Preference row = rows.findPreference("action_streak_card");
            assertNotNull("The card should be available even without a milestone popup", row);
            assertTrue(row.getOnPreferenceClickListener().onPreferenceClick(row));
            Dialog dialog = ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            View content = dialog.findViewById(android.R.id.content);
            EditText days = (EditText) named(content, "Streak days");
            days.setText("0");
            assertFalse(named(content, "Save video").isEnabled());
            days.setText("365");
            ((EditText) named(content, "Days as friends")).setText("507");
            ((EditText) named(content, "Messages")).setText("12458");
            ((EditText) named(content, "Your handle")).setText("@sky");
            ((EditText) named(content, "Friend's handle")).setText("sun");
            ((EditText) named(content, "Streak Pet")).setText("Level 7");
            assertTrue(named(content, "Save video").isEnabled());
            UiCapture.save(content, "streak-card-editor.png");
            assertTrue(named(content, "Replay").performClick());
            assertEquals("365", days.getText().toString());
            assertTrue(dialog.isShowing());
            dialog.dismiss();
        } finally {
            SettingsStatus.chatDeclutterEnabled = previous;
            SettingsStatus.autoStreakEnabled = auto;
        }
    }

    @Test public void saveWaitsForThePhotoEvenWhenTheCounterChanges() {
        try (var owner = Robolectric.buildActivity(TestActivity.class).setup()) {
            TestActivity activity = owner.get();
            assertTrue(StreakCardEditor.open(activity));
            Dialog dialog = ShadowDialog.getLatestDialog();
            View content = dialog.findViewById(android.R.id.content);
            assertTrue(named(content, "Your photo").performClick());
            assertFalse(named(content, "Save video").isEnabled());
            activity.getFragmentManager().executePendingTransactions();
            android.app.Fragment first = activity.getFragmentManager().findFragmentByTag("action_streak_card");
            first.onActivityResult(747, android.app.Activity.RESULT_CANCELED, null);
            activity.getFragmentManager().executePendingTransactions();
            assertTrue(named(content, "Your photo").isEnabled());
            assertTrue(named(content, "Save video").isEnabled());
            assertTrue(named(content, "Your photo").performClick());
            activity.getFragmentManager().executePendingTransactions();
            android.app.Fragment picker = activity.getFragmentManager().findFragmentByTag("action_streak_card");
            picker.onActivityResult(747, android.app.Activity.RESULT_OK, new android.content.Intent()
                    .setData(android.net.Uri.parse("content://example.test/photo")));
            assertFalse(named(content, "Your photo").isEnabled());
            assertFalse(named(content, "Save video").isEnabled());
            ((EditText) named(content, "Streak days")).setText("98");
            assertFalse(named(content, "Save video").isEnabled());
            dialog.dismiss();
        }
    }

    @Test public void normalTapAndNativeLongPressStayIntact() {
        try (var owner = Robolectric.buildActivity(TestActivity.class).setup()) {
            boolean[] tapped = {false};
            View details = new View(owner.get());
            details.setOnClickListener(view -> tapped[0] = true);
            ChatTitleBar.bindDetails(details);
            assertTrue(details.performClick());
            assertTrue(tapped[0]);
            assertTrue(details.performLongClick());
            Dialog dialog = ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            assertNotNull(named(dialog.findViewById(android.R.id.content), "Streak days"));
            dialog.dismiss();

            View occupied = new View(owner.get());
            ((ViewGroup) owner.get().findViewById(android.R.id.content)).addView(occupied);
            boolean[] held = {false};
            occupied.setOnLongClickListener(view -> {
                held[0] = true;
                return false; // Android passes an unconsumed hold up to the view's parent.
            });
            ChatTitleBar.bindDetails(occupied);
            assertFalse(occupied.performLongClick());
            assertTrue(held[0]);

            PausedProcess.set(true);
            View paused = new View(owner.get());
            ChatTitleBar.bindDetails(paused);
            assertFalse(paused.isLongClickable());
        } finally {
            PausedProcess.set(false);
        }
    }

    @Test public void counterReachesTheEditedValueAndOptionalStatsCanBeRemoved() throws Exception {
        try (var owner = Robolectric.buildActivity(TestActivity.class).setup()) {
            TestActivity activity = owner.get();
            StreakCard card = new StreakCard(activity, 365, "507", "12458", "@sky", "sun", "Level 7", null, null);
            assertEquals(0, card.countAt(0));
            assertTrue(card.countAt(750) > 0 && card.countAt(750) < 365);
            assertEquals(365, card.countAt(StreakCard.ANIMATION_MS));
            assertEquals(365, card.countAt(4000));
            assertTrue(card.description().contains("@sun"));
            assertTrue(card.description().contains("12458"));
            StreakCardEditor.Preview preview = new StreakCardEditor.Preview(activity);
            preview.card = card;
            preview.elapsed = StreakCard.ANIMATION_MS;
            UiCapture.save(preview, "streak-card.png", 360, 640);

            Bitmap avatar = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
            avatar.eraseColor(0xff00bb66);
            StreakCard one = new StreakCard(activity, 1, "", "", "", "", "", avatar, null);
            assertEquals("Streak days 1", one.description());
            Bitmap frame = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888);
            one.draw(new Canvas(frame), 360, 640, StreakCard.ANIMATION_MS);
            // With no stats or pet, the avatar moves down to center the shorter layout.
            assertEquals(0xff00bb66, frame.getPixel(180, 168));
            assertNotEquals(0xff00bb66, frame.getPixel(180, 110));
            frame.recycle();
            avatar.recycle();
        }
    }

    private static View named(View root, String name) {
        if (root instanceof EditText && name.contentEquals(((EditText) root).getHint())) return root;
        if (root instanceof Button && name.contentEquals(((Button) root).getText())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int index = 0; index < group.getChildCount(); index++) {
                View found = named(group.getChildAt(index), name);
                if (found != null) return found;
            }
        }
        return null;
    }
}
