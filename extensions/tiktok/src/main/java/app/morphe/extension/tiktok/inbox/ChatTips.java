/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keeps TikTok's own notes out of a chat (#681). TikTok drops them in among the messages as
 * "fake messages": the new emoji game invite, the hint to keep chatting to unlock a Streak, the
 * nudge to turn on message notifications, and a few feature tours and app promotions of the same
 * kind. Each kind is a FakeMsgProtocol class that keeps its name, and the chat asks its provider
 * whether something intercepts the note before inserting it. The hook adds this class's answer
 * to that check, so a hidden note is never inserted, the same as one TikTok intercepts itself.
 *
 * <p>TikTok's hints about stickers ("Create your own avatar now or in the sticker panel later")
 * aren't fake messages. They fill the notice line under a message somebody sent, all of them
 * through one method, which asks {@link #hideStickerHint()} first.
 *
 * <p>Only the notes listed here are hidden. Typing dots, the unread marker, a Streak that's
 * about to end or has ended, group and business chat notes and anything a person sent stay.
 */
@SuppressWarnings("unused")
public final class ChatTips {
    /** The note kinds that are only tips, tours, nudges and promotions. */
    static final Set<String> TIP_PROTOCOLS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            // "New emoji game: Tap emoji to play ..."
            "com.ss.android.ugc.aweme.socialgame.api.fakemessage.EmojiGameFakeInlineProtocol",
            // "Keep interacting with each other to unlock a Streak"
            "com.ss.android.ugc.aweme.im.streak.impl.inline.StreakInteractionMsgProtocol",
            // "Get notified when ... replies? Turn on direct message notifications"
            "com.ss.android.ugc.aweme.im.sdk.chat.feature.push.DMPushInlineMsgProtocol",
            // The same nudge for Streak notifications.
            "com.ss.android.ugc.aweme.im.sdk.chat.feature.push.StreaksPushRemindFakeInlineProtocol",
            "com.ss.android.ugc.aweme.im.service.impl.closefriend.CloseFriendDmNudgeInlineProtocol",
            // "Find ... more easily", the nudge to give someone a nickname (#758).
            "com.ss.android.ugc.aweme.im.service.impl.alias.AliasDmNudgeInlineProtocol",
            // "Press and hold chat background to live react"
            "com.ss.android.ugc.aweme.im.sdk.chat.feature.inlinenotice.LiveReactOnboardingInlineProtocol",
            // "You both shared lots! Check out the ones you haven't viewed"
            "com.ss.android.ugc.aweme.internalshare.impl.chatroomeasteregg.EasterEggForShareFakeInlineProtocol",
            // "Manage who can send you messages and story replies."
            "com.ss.android.ugc.aweme.im.sdk.chat.feature.story.inline.StoryReactionsSendUnlimitedRemindInlineMsgProtocol",
            "com.ss.android.ugc.aweme.im.messagelist.GuideSetPublicActivityStatusProtocol",
            "com.ss.android.ugc.aweme.im.messagelist.RemindUserToTurnOnActiveStatusProtocol",
            "com.ss.android.ugc.aweme.im.pinned.onboarding.PinnedMessagesOnboardingInlineProtocol",
            "com.ss.android.ugc.aweme.thread.guide.ThreadCreationGuideFakeMsgProtocol",
            "com.ss.android.ugc.aweme.im.fakemessage.VoiceMsgEntranceFakeMsgProtocol",
            "com.ss.android.ugc.aweme.im.sdk.chat.feature.translation.IMTextTranslationInlineTurnOnAutoTranslateFakeMessageProtocol",
            // "Create an avatar to unlock new stickers", the avatar sticker card (S22, 48.2.3).
            "com.ss.android.ugc.aweme.socialavatar.mixstudio.fusion.SaStickerFusionFakeMsgProtocol",
            // Cards for TikTok's Whee app.
            "com.ss.android.ugc.aweme.im.messagelist.whee.WheeDiversionCardFakeMsgProtocol",
            "com.ss.android.ugc.aweme.chatnoticenew.feature.streak.StreakWheeDriveTrafficCardFakeMsgProtocol",
            "com.ss.android.ugc.aweme.chatnoticenew.feature.streak.StreakPetBotWheeOpeningCardFakeMsgProtocol"
    )));

    private ChatTips() {
    }

    /**
     * Asked before the chat inserts the note [protocol] stands for, when TikTok didn't intercept
     * it. Non-zero holds it back.
     */
    public static int hide(Object protocol) {
        if (protocol == null || !Settings.HIDE_CHAT_TIPS.get()) return 0;
        return TIP_PROTOCOLS.contains(protocol.getClass().getName()) ? 1 : 0;
    }

    /**
     * Asked before TikTok writes a sticker hint under a message. The line is empty by then, and
     * true leaves it that way. What else TikTok says there, like why a message wasn't sent, takes
     * another path.
     */
    public static boolean hideStickerHint() {
        return Settings.HIDE_CHAT_TIPS.get();
    }
}
