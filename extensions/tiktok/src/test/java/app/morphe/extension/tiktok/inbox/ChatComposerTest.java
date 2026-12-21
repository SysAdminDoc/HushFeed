/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ChatComposerTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static BooleanSetting[] switches() {
        return new BooleanSetting[]{Settings.HIDE_CHAT_CAMERA, Settings.HIDE_CHAT_GALLERY,
                Settings.HIDE_CHAT_EMOJI, Settings.HIDE_CHAT_VOICE, Settings.HIDE_CHAT_TRY_EFFECT,
                Settings.HIDE_CHAT_REACTIONS};
    }

    @After public void reset() {
        for (BooleanSetting setting : switches()) setting.resetToDefault();
    }

    @Test public void eachChoiceOnlyAffectsItsButtonAcrossBothNativeInputVariants() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout chat = new FrameLayout(activity);
        activity.setContentView(chat);
        EditText draft = new EditText(activity);
        draft.setText("draft");
        chat.addView(draft);
        View[] buttons = new View[9];
        for (int i = 0; i < buttons.length; i++) chat.addView(buttons[i] = new View(activity));
        BooleanSetting[] choices = switches();
        for (BooleanSetting choice : choices) assertFalse(choice.get());
        for (int hidden = -1; hidden < choices.length; hidden++) {
            if (hidden >= 0) choices[hidden].save(true);
            ChatComposer.camera(buttons[0]);
            ChatComposer.icon("InputIconBtn_scaling_album_btn", buttons[1]);
            ChatComposer.emoji(buttons[2]);
            ChatComposer.voice(buttons[3]);
            ChatComposer.effect(buttons[4], true);
            ChatComposer.reaction(buttons[5]);
            ChatComposer.icon("InputIconBtn_camera_btn", buttons[6]);
            ChatComposer.icon("InputIconBtn_emoji_btn", buttons[7]);
            ChatComposer.icon("InputIconBtn_voice_record_btn", buttons[8]);
            int[] roles = {0, 1, 2, 3, 4, 5, 0, 2, 3};
            for (int i = 0; i < buttons.length; i++) {
                assertEquals("role " + roles[i], hidden == roles[i] ? View.GONE : View.VISIBLE,
                        buttons[i].getVisibility());
            }
            assertEquals("draft", draft.getText().toString());
            assertEquals(View.VISIBLE, chat.getVisibility());
            assertEquals(View.VISIBLE, draft.getVisibility());
            if (hidden >= 0) choices[hidden].resetToDefault();
        }
    }

    @Test public void nativeRebindsAndReattachmentRespectTheCurrentRoleWithoutChangingSend() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout chat = new FrameLayout(activity);
        activity.setContentView(chat);
        View button = new View(activity);
        chat.addView(button);
        for (BooleanSetting choice : switches()) choice.save(true);
        ChatComposer.icon("InputIconBtn_scaling_album_btn", button);
        chat.removeView(button);
        button.setVisibility(View.VISIBLE);
        chat.addView(button);
        button.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(View.GONE, button.getVisibility());
        button.setVisibility(View.VISIBLE);
        button.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(View.GONE, button.getVisibility());

        int[] clicks = {0};
        button.setOnClickListener(v -> clicks[0]++);
        for (String role : new String[]{"InputIconBtn_scaling_send_btn", "InputIconBtn_scaling_mention_btn",
                "InputIconBtn_voice_record_delete_btn", "InputIconBtn", "InputIconBtn_camera_btn_old", null}) {
            ChatComposer.icon(role, button);
            button.getViewTreeObserver().dispatchOnPreDraw();
            assertEquals(View.VISIBLE, button.getVisibility());
        }
        assertTrue(button.performClick());
        assertEquals(1, clicks[0]);
    }

    @Test public void recycledCardKeepsItsMessageAndNextActionAndRespectsNativeVisibility() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout message = new FrameLayout(activity);
        View action = new View(activity);
        message.addView(action);
        activity.setContentView(message);
        Settings.HIDE_CHAT_TRY_EFFECT.save(true);
        ChatComposer.effect(action, true);
        assertEquals(View.GONE, action.getVisibility());
        assertEquals(View.VISIBLE, message.getVisibility());
        ChatComposer.effect(action, false);
        action.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(View.VISIBLE, action.getVisibility());

        action.setVisibility(View.INVISIBLE);
        ChatComposer.effect(action, true);
        Settings.HIDE_CHAT_TRY_EFFECT.save(false);
        action.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(View.INVISIBLE, action.getVisibility());
        action.setVisibility(View.GONE);
        Settings.HIDE_CHAT_TRY_EFFECT.save(true);
        ChatComposer.effect(action, true);
        ChatComposer.effect(action, false);
        assertEquals(View.GONE, action.getVisibility());
    }
}
