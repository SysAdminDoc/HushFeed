package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.InboxPreferenceCategory;

import com.ss.android.ugc.aweme.socialgame.api.fakemessage.EmojiGameFakeInlineProtocol;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The chat switches: the answers the hooks read, the call buttons, the gestures and the settings rows. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ChatDeclutterTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class TestActivity extends PreferenceActivity {
        @Override public void onCreate(android.os.Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    @After public void restore() {
        PausedProcess.set(false);
        Settings.HIDE_CHAT_CALL_BUTTONS.save(false);
        Settings.HIDE_CHAT_STICKER_BANNER.save(false);
        Settings.SEPARATE_CHAT_POSTS.resetToDefault();
        Settings.HIDE_CHAT_TIPS.resetToDefault();
        Settings.HIDE_CHAT_ACTION_BAR.resetToDefault();
        Settings.TURN_OFF_CHAT_DOUBLE_TAP.resetToDefault();
        Settings.TURN_OFF_CHAT_SWIPE_REPLY.resetToDefault();
        SettingsStatus.chatDeclutterEnabled = false;
    }

    @Test public void everySwitchIsOffByDefault() {
        assertFalse(Settings.HIDE_CHAT_CALL_BUTTONS.defaultValue);
        assertFalse(Settings.HIDE_CHAT_STICKER_BANNER.defaultValue);
        assertFalse(InboxControls.hideChatStickerBanner());
    }

    @Test public void stickerSuggestionsFollowTheirSwitchOnly() {
        Settings.HIDE_CHAT_STICKER_BANNER.save(true);
        assertTrue(InboxControls.hideChatStickerBanner());
        assertTrue(InboxControls.hideChatTypingStickers());
        assertTrue(InboxControls.hideChatReplyStickers(1));
        // A tap on a sticker's own reply button still gets its stickers.
        assertFalse(InboxControls.hideChatReplyStickers(0));
        Settings.HIDE_CHAT_STICKER_BANNER.save(false);
        assertFalse(InboxControls.hideChatStickerBanner());
        assertFalse(InboxControls.hideChatTypingStickers());
        assertFalse(InboxControls.hideChatReplyStickers(1));
    }

    @Test public void keepSharedPostsSeparateOnlyInUnpausedChatsWithTheSwitchOn() {
        assertFalse(Settings.SEPARATE_CHAT_POSTS.defaultValue);
        assertTrue(InboxControls.shouldStackChatPosts());

        Settings.SEPARATE_CHAT_POSTS.save(true);
        assertFalse(InboxControls.shouldStackChatPosts());
        assertFalse(InboxControls.hideChatStickerBanner());
        PausedProcess.set(true);
        assertTrue(InboxControls.shouldStackChatPosts());
        PausedProcess.set(false);
        assertFalse(InboxControls.shouldStackChatPosts());
        Settings.SEPARATE_CHAT_POSTS.save(false);
        assertTrue(InboxControls.shouldStackChatPosts());
    }

    @Test public void pausedEveryChatAnswerIsTikToks() {
        Settings.HIDE_CHAT_STICKER_BANNER.save(true);
        Settings.HIDE_CHAT_CALL_BUTTONS.save(true);
        PausedProcess.set(true);
        assertFalse(InboxControls.hideChatStickerBanner());
        assertFalse(InboxControls.hideChatTypingStickers());
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            View button = new View(owner.get());
            ChatTitleBar.hideCallButton(button);
            assertEquals(View.VISIBLE, button.getVisibility());
        }
    }

    @Test public void aCallButtonIsHiddenOnlyWhileItsSwitchIsOn() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            View button = new View(owner.get());

            Settings.HIDE_CHAT_CALL_BUTTONS.save(false);
            ChatTitleBar.hideCallButton(button);
            assertEquals("a button was hidden with the switch off", View.VISIBLE, button.getVisibility());

            Settings.HIDE_CHAT_CALL_BUTTONS.save(true);
            ChatTitleBar.hideCallButton(button);
            assertEquals(View.GONE, button.getVisibility());
        }
    }

    @Test public void aButtonTikTokShowsAgainIsPutBackOutOfSightBeforeItDraws() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = owner.get();
            FrameLayout root = new FrameLayout(activity);
            View button = new View(activity);
            root.addView(button);
            activity.setContentView(root);

            Settings.HIDE_CHAT_CALL_BUTTONS.save(true);
            ChatTitleBar.hideCallButton(button);
            assertEquals(View.GONE, button.getVisibility());

            // TikTok's state callback shows the button again.
            button.setVisibility(View.VISIBLE);
            assertFalse("the draw went ahead with the button showing",
                    ChatTitleBar.enforce(button));
            assertEquals(View.GONE, button.getVisibility());
            assertTrue(ChatTitleBar.enforce(button));

            // With the switch off the button is left however TikTok has it.
            Settings.HIDE_CHAT_CALL_BUTTONS.save(false);
            button.setVisibility(View.VISIBLE);
            assertTrue(ChatTitleBar.enforce(button));
            assertEquals(View.VISIBLE, button.getVisibility());
        }
    }

    /** Stands in for a note class: ChatTips reads only the class name. */
    private static final class NotATip {
    }

    @Test public void chatTipsAreHiddenByKindOnlyWhileTheSwitchIsOn() {
        assertFalse(Settings.HIDE_CHAT_TIPS.defaultValue);
        assertTrue(ChatTips.TIP_PROTOCOLS.contains(
                "com.ss.android.ugc.aweme.socialgame.api.fakemessage.EmojiGameFakeInlineProtocol"));
        assertTrue(ChatTips.TIP_PROTOCOLS.contains(
                "com.ss.android.ugc.aweme.im.streak.impl.inline.StreakInteractionMsgProtocol"));
        assertTrue(ChatTips.TIP_PROTOCOLS.contains(
                "com.ss.android.ugc.aweme.im.sdk.chat.feature.push.DMPushInlineMsgProtocol"));
        // The ones that stayed with the switch on (#758).
        for (String left : new String[]{
                "com.ss.android.ugc.aweme.im.service.impl.alias.AliasDmNudgeInlineProtocol",
                "com.ss.android.ugc.aweme.im.sdk.chat.feature.inlinenotice.LiveReactOnboardingInlineProtocol",
                "com.ss.android.ugc.aweme.internalshare.impl.chatroomeasteregg.EasterEggForShareFakeInlineProtocol",
                "com.ss.android.ugc.aweme.im.sdk.chat.feature.story.inline.StoryReactionsSendUnlimitedRemindInlineMsgProtocol"}) {
            assertTrue(left, ChatTips.TIP_PROTOCOLS.contains(left));
        }
        // What your activity status shows other people is a fact about your account, not a tip.
        assertFalse(ChatTips.TIP_PROTOCOLS.contains(
                "com.ss.android.ugc.aweme.im.messagelist.ExplainPublicActivityStatusProtocol"));
        // A Streak that's about to end is news, not a tip.
        assertFalse(ChatTips.TIP_PROTOCOLS.contains(
                "com.ss.android.ugc.aweme.im.streak.impl.inline.StreakRemindMsgProtocol"));

        Object game = new EmojiGameFakeInlineProtocol();
        Object other = new NotATip();
        assertEquals("hidden with the switch off", 0, ChatTips.hide(game));
        Settings.HIDE_CHAT_TIPS.save(true);
        assertEquals(1, ChatTips.hide(game));
        assertEquals("a note that isn't a tip stays", 0, ChatTips.hide(other));
        assertEquals(0, ChatTips.hide(null));
    }

    /**
     * TikTok's "Create an avatar to unlock new stickers" card sits among the messages as its own
     * note kind, and it stayed with Hide chat tips on (S22, 48.2.3). It goes with the other tips.
     */
    @Test public void theAvatarStickerCardGoesWithTheTips() {
        Object card = new com.ss.android.ugc.aweme.socialavatar.mixstudio.fusion.SaStickerFusionFakeMsgProtocol();
        assertEquals(0, ChatTips.hide(card));
        Settings.HIDE_CHAT_TIPS.save(true);
        assertEquals("the avatar sticker card stayed with Hide chat tips on", 1, ChatTips.hide(card));
    }

    /**
     * "Create your own avatar now or in the sticker panel later" stayed under a sticker with Hide
     * chat tips on (S22, 48.3.2): it's the message's own notice line, not a note of its own.
     */
    @Test public void theStickerHintsUnderAMessageGoWithTheTips() {
        assertFalse("hidden with the switch off", ChatTips.hideStickerHint());
        Settings.HIDE_CHAT_TIPS.save(true);
        assertTrue(ChatTips.hideStickerHint());
        PausedProcess.set(true);
        assertFalse("hidden while Hushfeed is paused", ChatTips.hideStickerHint());
    }

    @Test public void theShortcutRowIsKeptOutOfSightOnlyWhileItsSwitchIsOn() {
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = owner.get();
            FrameLayout root = new FrameLayout(activity);
            View bar = new View(activity);
            root.addView(bar);
            activity.setContentView(root);

            ChatActionBar.hide(bar);
            assertEquals("hidden with the switch off", View.VISIBLE, bar.getVisibility());

            Settings.HIDE_CHAT_ACTION_BAR.save(true);
            ChatActionBar.hide(bar);
            assertEquals(View.GONE, bar.getVisibility());

            // TikTok shows the row again as its buttons arrive.
            bar.setVisibility(View.VISIBLE);
            assertFalse("the draw went ahead with the row showing", ChatActionBar.enforce(bar));
            assertEquals(View.GONE, bar.getVisibility());
            assertTrue(ChatActionBar.enforce(bar));

            Settings.HIDE_CHAT_ACTION_BAR.save(false);
            bar.setVisibility(View.VISIBLE);
            assertTrue(ChatActionBar.enforce(bar));
            assertEquals(View.VISIBLE, bar.getVisibility());
            ChatActionBar.hide(null);
        }
    }

    @Test public void pausedTheChatTipsAndShortcutsStay() {
        Settings.HIDE_CHAT_TIPS.save(true);
        Settings.HIDE_CHAT_ACTION_BAR.save(true);
        PausedProcess.set(true);
        try (var owner = Robolectric.buildActivity(Activity.class).setup()) {
            View bar = new View(owner.get());
            ChatActionBar.hide(bar);
            assertEquals(View.VISIBLE, bar.getVisibility());
        }
        assertEquals(0, ChatTips.hide(new EmojiGameFakeInlineProtocol()));
    }

    /** The dispatcher's gesture enum, by the constant names it keeps on every declared build. */
    private enum Gesture { SINGLE_TAP, DOUBLE_TAP, LONG_PRESS, SWIPE }

    @Test public void everyGestureGoesThroughWithBothSwitchesOff() {
        assertFalse(Settings.TURN_OFF_CHAT_DOUBLE_TAP.defaultValue);
        assertFalse(Settings.TURN_OFF_CHAT_SWIPE_REPLY.defaultValue);
        for (Gesture gesture : Gesture.values()) assertFalse(gesture.name(), ChatGestures.skip(gesture));
        assertFalse(ChatGestures.skip(null));
    }

    @Test public void eachGestureSwitchStopsItsOwnGestureOnly() {
        Settings.TURN_OFF_CHAT_DOUBLE_TAP.save(true);
        assertTrue(ChatGestures.skip(Gesture.DOUBLE_TAP));
        assertFalse(ChatGestures.skip(Gesture.SWIPE));
        assertFalse(ChatGestures.skip(Gesture.SINGLE_TAP));
        assertFalse(ChatGestures.skip(Gesture.LONG_PRESS));

        Settings.TURN_OFF_CHAT_DOUBLE_TAP.save(false);
        Settings.TURN_OFF_CHAT_SWIPE_REPLY.save(true);
        assertTrue(ChatGestures.skip(Gesture.SWIPE));
        assertFalse(ChatGestures.skip(Gesture.DOUBLE_TAP));
        assertFalse(ChatGestures.skip(Gesture.SINGLE_TAP));
        assertFalse(ChatGestures.skip(Gesture.LONG_PRESS));
    }

    @Test public void pausedEveryGestureGoesThrough() {
        Settings.TURN_OFF_CHAT_DOUBLE_TAP.save(true);
        Settings.TURN_OFF_CHAT_SWIPE_REPLY.save(true);
        PausedProcess.set(true);
        assertFalse(ChatGestures.skip(Gesture.DOUBLE_TAP));
        assertFalse(ChatGestures.skip(Gesture.SWIPE));
    }

    @Test public void aMissingButtonIsSkipped() {
        Settings.HIDE_CHAT_CALL_BUTTONS.save(true);
        ChatTitleBar.hideCallButton(null);
    }

    @Test public void theRowsAreOnThePageOnlyWhenThePatchReportsIn() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);

            SettingsStatus.chatDeclutterEnabled = false;
            PreferenceScreen absent = activity.getPreferenceManager().createPreferenceScreen(activity);
            new InboxPreferenceCategory(activity, absent);
            assertNull(absent.findPreference("hide_chat_call_buttons"));
            assertNull(absent.findPreference("hide_chat_sticker_banner"));
            assertNull(absent.findPreference("separate_chat_posts"));
            assertNull(absent.findPreference("hide_chat_tips"));
            assertNull(absent.findPreference("hide_chat_action_bar"));
            assertNull(absent.findPreference("turn_off_chat_double_tap"));
            assertNull(absent.findPreference("turn_off_chat_swipe_reply"));

            SettingsStatus.chatDeclutterEnabled = true;
            PreferenceScreen present = activity.getPreferenceManager().createPreferenceScreen(activity);
            new InboxPreferenceCategory(activity, present);
            assertNotNull(present.findPreference("hide_chat_call_buttons"));
            assertNotNull(present.findPreference("hide_chat_sticker_banner"));
            assertNotNull(present.findPreference("separate_chat_posts"));
            assertNotNull(present.findPreference("hide_chat_tips"));
            assertNotNull(present.findPreference("hide_chat_action_bar"));
            assertNotNull(present.findPreference("turn_off_chat_double_tap"));
            assertNotNull(present.findPreference("turn_off_chat_swipe_reply"));
            assertTrue(InboxPreferenceCategory.isAvailable());
        }
    }
}
