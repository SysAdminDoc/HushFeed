/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.settings.preference.categories;

import android.content.Context;
import android.preference.Preference;
import android.preference.PreferenceScreen;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.ImmediateAction;
import app.morphe.extension.tiktok.inbox.AutoStreak;
import app.morphe.extension.tiktok.inbox.InboxKinds;
import app.morphe.extension.tiktok.inbox.KeepUnsent;
import app.morphe.extension.tiktok.inbox.LocalMessageEdits;
import app.morphe.extension.tiktok.inbox.NoticeKinds;
import app.morphe.extension.tiktok.inbox.StreakCardEditor;
import app.morphe.extension.tiktok.inbox.StreakPicker;
import app.morphe.extension.tiktok.inbox.UnreadCounts;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.ChoicePreference;
import app.morphe.extension.tiktok.settings.preference.ClearActivityLogPreference;
import app.morphe.extension.tiktok.settings.preference.ClearKeptMessagesPreference;
import app.morphe.extension.tiktok.settings.preference.ClearLocalMessageEditsPreference;
import app.morphe.extension.tiktok.settings.preference.ClearVideoLikesPreference;
import app.morphe.extension.tiktok.settings.preference.ClockTimePreference;
import app.morphe.extension.tiktok.settings.preference.InputTextPreference;
import app.morphe.extension.tiktok.settings.preference.MissedStreakPreference;
import app.morphe.extension.tiktok.settings.preference.NoticeKindChecklistPreference;
import app.morphe.extension.tiktok.settings.preference.RebuildMessageSearchPreference;
import app.morphe.extension.tiktok.settings.preference.SectionHeadingPreference;
import app.morphe.extension.tiktok.settings.preference.SendStreakNowPreference;
import app.morphe.extension.tiktok.settings.preference.ShowActivityLogPreference;
import app.morphe.extension.tiktok.settings.preference.ShowBlocksPreference;
import app.morphe.extension.tiktok.settings.preference.ShowNotificationLogPreference;
import app.morphe.extension.tiktok.settings.preference.TogglePreference;

@SuppressWarnings("deprecation")
public final class InboxPreferenceCategory extends ConditionalPreferenceCategory {
    public InboxPreferenceCategory(Context context, PreferenceScreen screen) {
        super(context, screen);
        setTitle("Inbox");
    }

    /** Whether this page has anything on it. The row into it asks the same question. */
    public static boolean isAvailable() {
        return SettingsStatus.inboxFilterEnabled
                || SettingsStatus.fullActivityTextEnabled
                || SettingsStatus.unreadCountsEnabled
                || SettingsStatus.hideSuggestedAccountsEnabled
                || SettingsStatus.hideInboxStoriesEnabled
                || SettingsStatus.inboxOnThisDayEnabled
                || SettingsStatus.inboxSuggestedLivesEnabled
                || SettingsStatus.inboxSuggestedStoriesEnabled
                || SettingsStatus.inboxWidgetGuideEnabled
                || SettingsStatus.inboxThoughtsEnabled
                || SettingsStatus.storyUploadCardEnabled
                || SettingsStatus.storyTrayLayoutEnabled
                || SettingsStatus.followingStoryOrderEnabled
                || SettingsStatus.storyRingColorEnabled
                || SettingsStatus.storyRingMenuEnabled
                || SettingsStatus.chatDeclutterEnabled
                || SettingsStatus.expandActivityListEnabled
                || SettingsStatus.bundleActivityLikesEnabled
                || SettingsStatus.splitActivityListEnabled
                || SettingsStatus.notificationControlsEnabled
                || SettingsStatus.keepUnsentEnabled
                || SettingsStatus.suggestedVideoPushBlockEnabled
                || SettingsStatus.autoStreakEnabled
                || SettingsStatus.hideReadReceiptsEnabled
                || SettingsStatus.dmTranslationPreviewEnabled
                || SettingsStatus.receivedDmTranslationPreviewEnabled
                || SettingsStatus.badgeKindsEnabled
                || SettingsStatus.activityLogEnabled
                || SettingsStatus.videoLikesEnabled
                || SettingsStatus.blockNoticesEnabled;
    }

    @Override
    public boolean getSettingsStatus() {
        return isAvailable();
    }

    @Override
    public void addPreferences(Context context) {
        if (SettingsStatus.hideReadReceiptsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide read receipts",
                    "Stops TikTok telling people you've read their messages. Your own unread badges still clear "
                            + "as usual.",
                    Settings.HIDE_READ_RECEIPTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Send them once I reply",
                    "A chat stays unread for the other person until you send a message in it. For five minutes "
                            + "after each message you send there, they see when you've read the chat.",
                    Settings.READ_RECEIPTS_AFTER_REPLY
            ));
        }
        if (SettingsStatus.receivedDmTranslationPreviewEnabled) {
            addPreference(new TogglePreference(context, "Received message translation",
                    "Preview a translation from a received text message's menu. The original message stays unchanged.",
                    Settings.RECEIVED_DM_TRANSLATION_PREVIEW));
        }
        if (SettingsStatus.dmTranslationPreviewEnabled) {
            addPreference(new TogglePreference(context, "DM translation preview",
                    "Preview a translation of your draft before sending it.",
                    Settings.DM_TRANSLATION_PREVIEW));
        }
        if (SettingsStatus.badgeKindsEnabled) {
            addPreference(new NoticeKindChecklistPreference(context, "badge_kind_checklist",
                    "Leave out of the Inbox badge",
                    "Pick which notifications the Inbox badge and the bubble over it don't count. They still "
                            + "show in your Inbox. This applies the next time a count comes in.",
                    Settings.BADGE_HIDDEN_KINDS, NoticeKinds.BADGE_KINDS));
        }
        if (SettingsStatus.inboxFilterEnabled) {
            addPreference(new TogglePreference(context, "Mark notifications as read",
                    "Opening the Inbox marks Activity and New followers as read. Chats keep their unread counts.",
                    Settings.INBOX_AUTO_READ));
            addPreference(new TogglePreference(context, "Search loaded activity",
                    "Search Activity notifications already loaded on this screen. Loading more pauses while you search.",
                    Settings.INBOX_LOADED_SEARCH));
            if (SettingsStatus.inboxFilterTabsEnabled) {
                addPreference(new TogglePreference(context, "Show inbox filters",
                        "Adds the Main, Requests, Unread and Starred tabs above your chats, the ones TikTok "
                                + "gives creator accounts.",
                        Settings.SHOW_INBOX_FILTERS));
            }
            if (SettingsStatus.pinMoreChatsEnabled) {
                addPreference(new TogglePreference(context, "Pin more chats",
                        "Lifts the app's limit on pinned chats in the Inbox, usually 5, so you can pin more.",
                        Settings.PIN_MORE_CHATS));
            }
            if (SettingsStatus.seenTimesEnabled) {
                addPreference(new TogglePreference(context, "Show when messages were seen",
                        "Seen shows the time your message was read, in the Inbox and inside a one-on-one "
                                + "chat, instead of counting from when you sent it. Seen by 3:40 PM means it was read some time "
                                + "before then, while TikTok was closed or in the background. Messages "
                                + "read before you turn this on only say Seen. The times stay on this phone.",
                        Settings.SHOW_SEEN_TIMES));
            }
        }
        if (SettingsStatus.unreadCountsEnabled) {
            addPreference(new TogglePreference(context, "Edit unread count",
                    "Press and hold a chat to change its count on this phone. Read receipts stay the same.",
                    Settings.UNREAD_COUNT_EDITS));
            addPreference(new ResetCounts(context));
        }
        if (SettingsStatus.inboxFilterEnabled) {
            if (SettingsStatus.messageSearchRebuildEnabled) {
                addPreference(new RebuildMessageSearchPreference(context));
            }
            addPreference(new SectionHeadingPreference(context, "Rows"));
            addPreference(new NoticeKindChecklistPreference(context, "inbox_kind_checklist",
                    "Keep out of the Inbox",
                    "Pick which notifications never show in your Inbox. Their rows leave the Inbox, the "
                            + "Activity page leaves them out of every list but their own tab, and the Inbox "
                            + "badge stops counting them.",
                    Settings.INBOX_HIDDEN_KINDS, InboxKinds.OFFERED));
            addPreference(new TogglePreference(
                    context,
                    "Hide new followers",
                    "The New followers row leaves the top of the Inbox. The accounts still follow you.",
                    Settings.HIDE_INBOX_NEW_FOLLOWERS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide activity",
                    "The Activity row of likes and comments on your posts leaves the Inbox. Notifications about them still arrive.",
                    Settings.HIDE_INBOX_ACTIVITY
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide archive",
                    "The Archive row leaves the Inbox. Archived chats are kept.",
                    Settings.HIDE_INBOX_ARCHIVE
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide Find your contacts",
                    "The Contacts row with its Find button leaves the Inbox. Your phone's contacts permission isn't changed.",
                    Settings.HIDE_INBOX_CONTACTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the Tako chat",
                    "The Tako assistant's conversation leaves the Inbox list. The Tako bubble on the feed has its own switch under Feed tabs.",
                    Settings.HIDE_INBOX_TAKO
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide TikTok Shop",
                    "Shop order updates and coupon messages no longer take up rows in the Inbox. Your orders are unchanged.",
                    Settings.HIDE_INBOX_SHOP
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide Bulletin board",
                    "The Bulletin board rows TikTok adds to the Inbox leave the list. Chats and the other rows stay where they are.",
                    Settings.HIDE_INBOX_BULLETIN_BOARDS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide message requests",
                    "The Message requests row leaves the Inbox. Requests keep arriving and wait there until you turn this off.",
                    Settings.HIDE_INBOX_MESSAGE_REQUESTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide conversations",
                    "Hide every direct message conversation. Leaves the Inbox empty apart from "
                            + "whatever else is still turned on.",
                    Settings.HIDE_INBOX_CONVERSATIONS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the add people icon",
                    "The add people icon leaves the Inbox header. Only the shortcut goes, so friend suggestions elsewhere are unchanged.",
                    Settings.HIDE_INBOX_ADD_PEOPLE
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the Inbox search button",
                    "Hide the magnifying glass at the top of Inbox. Search on the feed and in comments is unchanged.",
                    Settings.HIDE_INBOX_SEARCH
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide activity status",
                    "The activity status control leaves the Inbox header. Whether others see you as active is unchanged.",
                    Settings.HIDE_INBOX_ACTIVITY_STATUS
            ));
            if (SettingsStatus.groupChatBannerEnabled) {
                addPreference(new TogglePreference(
                        context,
                        "Hide the group chat prompt",
                        "The banner at the top of the Inbox that invites you to start a group chat stops showing. Groups you're already in are unchanged.",
                        Settings.HIDE_INBOX_GROUP_CHAT_BANNER
                ));
            }
            if (SettingsStatus.inboxEmailBannerEnabled) {
                addPreference(new TogglePreference(
                        context,
                        "Hide the email prompt",
                        "The banner at the top of the Inbox that asks you to subscribe to emails about your account stops showing, and doesn't come back after a few days.",
                        Settings.HIDE_INBOX_EMAIL_BANNER
                ));
            }
            addPreference(new InputTextPreference(
                    context,
                    "Hide rows by title",
                    "Separate the titles of any other Inbox rows you want to hide with commas, "
                            + "spelled exactly. Use this for anything not listed above.",
                    Settings.HIDE_INBOX_CUSTOM_TITLES
            ));
        }
        if (SettingsStatus.inboxFilterEnabled || SettingsStatus.hideInboxStoriesEnabled) {
        addPreference(new TogglePreference(
                context,
                "Hide stories tray",
                "The row of story avatars across the top of the Inbox goes. Stories still play from the feed and from profiles.",
                Settings.HIDE_INBOX_STORIES
        ));
        }
        if (SettingsStatus.inboxOnThisDayEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide On this day",
                    "The On this day memory at the front of the stories tray goes, and the stories after it move into its place. Nothing is deleted.",
                    Settings.HIDE_INBOX_ON_THIS_DAY
            ));
        }
        if (SettingsStatus.inboxSuggestedLivesEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide LIVEs from accounts you don't follow",
                    "LIVEs from accounts you don't follow leave the stories tray. LIVEs from accounts you follow stay.",
                    Settings.HIDE_INBOX_SUGGESTED_LIVES
            ));
        }
        if (SettingsStatus.inboxSuggestedStoriesEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide stories from accounts you don't follow",
                    "Stories from accounts you don't follow leave the stories tray. Stories from accounts you follow stay.",
                    Settings.HIDE_INBOX_SUGGESTED_STORIES
            ));
        }
        if (SettingsStatus.inboxWidgetGuideEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide the Widget circle",
                    "The Widget circle at the end of the stories tray goes. TikTok's home screen widget still works.",
                    Settings.HIDE_INBOX_WIDGET_GUIDE
            ));
        }
        if (SettingsStatus.inboxThoughtsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide Thoughts in the Inbox",
                    "The Thoughts circles in the stories tray go, note bubbles and all. The note bubbles in the chat list go too, once you restart TikTok. Hide Thoughts on profiles covers the bubble above a profile picture.",
                    Settings.HIDE_INBOX_THOUGHTS
            ));
        }
        if (SettingsStatus.storyUploadCardEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide the Create a story page",
                    "Hide prompts to post a story or add close friends after the last story. Restart TikTok to apply this.",
                    Settings.HIDE_STORY_UPLOAD_CARD
            ));
        }
        if (SettingsStatus.storyTrayLayoutEnabled) {
            addPreference(new ChoicePreference(context, "Stories tray shows", Settings.STORY_TRAY_SHOWS,
                    new String[]{"Stories and LIVEs", "Stories only", "LIVEs only"},
                    new String[]{"all", "stories", "lives"})
                    .withNote("The trays at the top of the Inbox and the Following feed. Your own circle always stays."));
            addPreference(new ChoicePreference(context, "Story circle size", Settings.STORY_CIRCLE_SIZE,
                    new String[]{"TikTok's size", "Small", "Large"},
                    new String[]{"tiktok", "small", "large"})
                    .withNote("The circles in the trays at the top of the Inbox and the Following feed. The names under them keep their size."));
        }
        if (SettingsStatus.followingStoryOrderEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Newest stories first",
                    "Sort the circles in the Inbox and the Following feed by each account's latest story. Your circle and LIVEs stay in place.",
                    Settings.SHOW_NEWEST_FOLLOWING_STORIES
            ));
        }
        if (SettingsStatus.storyRingColorEnabled) {
            addPreference(new ChoicePreference(context, "Story ring color", Settings.STORY_RING_COLOR,
                    new String[]{"TikTok's color", "TikTok red", "Blue", "Green", "Purple", "Orange", "Teal"},
                    new String[]{"stock", "tiktok", "blue", "green", "purple", "orange", "teal"})
                    .withNote("The ring around a story you haven't watched yet. Rings around stories you've seen stay gray."));
        }
        if (SettingsStatus.storyRingMenuEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Visit profile in the story ring menu",
                    "Hold a story circle at the top of the Inbox and the menu with Mute starts with Visit profile, which opens that account's profile.",
                    Settings.STORY_RING_VISIT_PROFILE
            ));
        }
        if (SettingsStatus.inboxFilterEnabled || SettingsStatus.hideSuggestedAccountsEnabled) {
        addPreference(new TogglePreference(
                context,
                "Hide suggested accounts",
                // The Following tab's Trending creators come from Hide suggested accounts alone.
                SettingsStatus.hideSuggestedAccountsEnabled
                        ? "The accounts TikTok suggests you follow no longer take up rows in the Inbox. "
                                + "An empty Following tab no longer shows Trending creators either."
                        : "The accounts TikTok suggests you follow no longer take up rows in the Inbox.",
                Settings.HIDE_INBOX_SUGGESTED_ACCOUNTS
        ));
        }
        if (SettingsStatus.hideSuggestedAccountsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Keep suggestions on profiles",
                    "The Suggested accounts row under a profile's Follow button still shows, so you can find similar accounts after you follow someone.",
                    Settings.KEEP_PROFILE_SUGGESTED_ACCOUNTS
            ));
        }
        if (SettingsStatus.chatDeclutterEnabled) {
            addPreference(new SectionHeadingPreference(context, "In a chat"));
            addPreference(new CreateStreakCard(context));
            addPreference(new TogglePreference(
                    context,
                    "Hide call buttons",
                    "The voice and video call buttons leave the top of a chat. Calls still ring, "
                            + "and the chat details button stays.",
                    Settings.HIDE_CHAT_CALL_BUTTONS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide sticker suggestions",
                    "Hides the stickers TikTok suggests in a chat, in the banner, while you type and "
                            + "when you answer a sticker. Emoji suggestions go too. Your own "
                            + "stickers are still in the sticker picker.",
                    Settings.HIDE_CHAT_STICKER_BANNER
            ));
            addPreference(new TogglePreference(
                    context,
                    "Show shared posts separately",
                    "Reopen a private chat to see each shared post on its own, so you can tell which one a reply goes with.",
                    Settings.SEPARATE_CHAT_POSTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide chat tips",
                    "TikTok's own notes in a chat stop showing, like a new emoji game, how to "
                            + "unlock a Streak or turning on message notifications. Messages "
                            + "people send aren't touched.",
                    Settings.HIDE_CHAT_TIPS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the shortcuts above the message box",
                    "The row of buttons over the message box, like Share post and Saved replies, "
                            + "stops showing. The message box, the + button and your stickers "
                            + "work as before.",
                    Settings.HIDE_CHAT_ACTION_BAR
            ));
            if (SettingsStatus.chatComposerEnabled) {
                addPreference(new TogglePreference(
                        context,
                        "Hide the camera button",
                        "Reopen the chat to update the message box.",
                        Settings.HIDE_CHAT_CAMERA
                ));
                addPreference(new TogglePreference(
                        context,
                        "Hide the gallery button",
                        "Reopen the chat to update the message box.",
                        Settings.HIDE_CHAT_GALLERY
                ));
                addPreference(new TogglePreference(
                        context,
                        "Hide the emoji button",
                        "Reopen the chat to update the message box.",
                        Settings.HIDE_CHAT_EMOJI
                ));
                addPreference(new TogglePreference(
                        context,
                        "Hide the voice message button",
                        "Reopen the chat to update the message box.",
                        Settings.HIDE_CHAT_VOICE
                ));
                addPreference(new TogglePreference(
                        context,
                        "Hide Try effect",
                        "Shared posts stay visible.",
                        Settings.HIDE_CHAT_TRY_EFFECT
                ));
                addPreference(new TogglePreference(
                        context,
                        "Hide the reaction tray",
                        "Long press a message to see the menu without the row of emoji.",
                        Settings.HIDE_CHAT_REACTIONS
                ));
            }
            addPreference(new TogglePreference(
                    context,
                    "Turn off double tap to react",
                    "A double tap on a message no longer adds a heart to it. A single tap and "
                            + "a long press work as before.",
                    Settings.TURN_OFF_CHAT_DOUBLE_TAP
            ));
            addPreference(new TogglePreference(
                    context,
                    "Turn off swipe to reply",
                    "Swiping a message sideways no longer starts a reply to it. Taps and long "
                            + "presses work as before.",
                    Settings.TURN_OFF_CHAT_SWIPE_REPLY
            ));
            if (SettingsStatus.messageTimesEnabled) {
                addPreference(new TogglePreference(
                        context,
                        "Show message times",
                        "Puts the time each message was sent under it in a chat. TikTok's own "
                                + "timestamps stay where they are.",
                        Settings.SHOW_MESSAGE_TIMES
                ));
            }
            if (SettingsStatus.chatRowsEnabled) {
                addPreference(new TogglePreference(
                        context,
                        "Hide the time lines between messages",
                        "Takes out the dates and times TikTok writes in the middle of a chat. Open "
                                + "the chat again to see it. Show message times still puts a time "
                                + "under each message.",
                        Settings.HIDE_CHAT_TIME_LINES
                ));
                addPreference(new TogglePreference(
                        context,
                        "Hide the forward button beside messages",
                        "Hides the small arrow next to photos, videos and other messages. Hold "
                                + "a message to forward it.",
                        Settings.HIDE_CHAT_FORWARD_BUTTON
                ));
            }
            if (SettingsStatus.chatGlassEnabled) {
                addPreference(new TogglePreference(
                        context,
                        "Glass title bar and message box",
                        "Your messages and the wallpaper show through the bar at the top of a chat "
                                + "and the box you type in, blurred on Android 12 and up. Glass "
                                + "opacity on the Feed screen page sets how much. Open the chat "
                                + "again to see it.",
                        Settings.GLASS_CHAT_BARS
                ));
            }
            if (SettingsStatus.keepChatPlaceEnabled) {
                addPreference(new TogglePreference(
                        context,
                        "Keep your place in chats",
                        "A chat you've scrolled up in stays where you were when you come back "
                                + "from a video or send a reply. Sending a regular message or "
                                + "tapping the down arrow still takes you to the newest.",
                        Settings.KEEP_CHAT_PLACE
                ));
            }
        }
        if (SettingsStatus.notificationControlsEnabled || SettingsStatus.expandActivityListEnabled
                || SettingsStatus.bundleActivityLikesEnabled
                || SettingsStatus.splitActivityListEnabled
                || SettingsStatus.suggestedVideoPushBlockEnabled) {
            addPreference(new SectionHeadingPreference(context, "Controls"));
        }
        if (SettingsStatus.suggestedVideoPushBlockEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Block suggested video notifications",
                    "Stop the notifications TikTok sends about popular videos it picked for you. "
                            + "Messages, comments, likes, follows and videos from accounts you "
                            + "follow still come through.",
                    Settings.BLOCK_SUGGESTED_VIDEO_NOTIFICATIONS
            ));
        }
        if (SettingsStatus.notificationControlsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide new follower notifications",
                    "Hide the notification saying somebody new followed you before it reaches "
                            + "the drawer. Every other notification is left alone, and the "
                            + "follower still appears in the Inbox.",
                    Settings.HIDE_FOLLOWER_NOTIFICATIONS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Turn off push notifications",
                    "Turns off TikTok's notification service, so nothing it sends reaches your "
                            + "notification shade and it can't wake your phone. You won't hear "
                            + "about new messages until you open TikTok. Notifications hidden "
                            + "while this is on don't come back. Ongoing ones like media "
                            + "controls stay.",
                    Settings.TURN_OFF_PUSH_NOTIFICATIONS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide message streaks",
                    "Hide the streak button in a chat and the reminder message that goes "
                            + "with it.",
                    Settings.HIDE_MESSAGE_STREAKS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide Streak Pet",
                    "Hide the pet and its shortcuts on this device when you open a chat.",
                    Settings.HIDE_STREAK_PET
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide streak pop-ups",
                    "Stop the streak alerts that slide in over TikTok, the Streak Pet "
                            + "invite in your Inbox, and the streak messages and tips it "
                            + "adds to your chats.",
                    Settings.HIDE_STREAK_POPUPS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Swipe alerts away sideways",
                    "Swipe the alerts that slide in over TikTok, like someone sending you new "
                            + "messages, left or right to close them. Swiping up and tapping work "
                            + "as before.",
                    Settings.SWIPE_IN_APP_ALERTS_AWAY
            ));
            addPreference(new TogglePreference(
                    context,
                    "Keep a notification log",
                    "Keeps what TikTok tells you about on this phone only, with its time: "
                            + "notifications, the alerts that slide in while TikTok is open, and "
                            + "what your Activity list shows. A like or follow request that's taken "
                            + "back stays in the log, unless it was taken back before this phone "
                            + "heard of it.",
                    Settings.NOTIFICATION_LOG
            ));
            addPreference(new ShowNotificationLogPreference(context));
        }
        if (SettingsStatus.expandActivityListEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Expand activity list",
                    "Show the whole Activity and New followers lists instead of stopping at a "
                            + "View all button.",
                    Settings.EXPAND_ACTIVITY_LIST
            ));
        }
        if (SettingsStatus.fullActivityTextEnabled) {
            addPreference(new TogglePreference(context, "Show full Activity text",
                    "Read long notifications in Activity without opening them. The notification "
                            + "rows in the Inbox list get a second line.",
                    Settings.FULL_ACTIVITY_TEXT));
        }
        if (SettingsStatus.bundleActivityLikesEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Group likes per comment",
                    "Show one row for each comment or video people liked, with everyone who "
                            + "liked it counted, instead of a new row for every few likes. Applies "
                            + "the next time the Likes list loads.",
                    Settings.BUNDLE_ACTIVITY_LIKES
            ));
        }
        if (SettingsStatus.splitActivityListEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Split the Activity page",
                    "Show your newest comments at the top of the Activity page and likes below, "
                            + "each scrolling on its own. The bar between them swaps the two lists or "
                            + "hides the lower one until you bring it back. Picking another list from "
                            + "Activity still shows just that list. Applies the next time the page opens.",
                    Settings.SPLIT_ACTIVITY_LIST
            ));
        }
        if (SettingsStatus.videoLikesEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Show who liked a video on it",
                    "Puts a \"Liked by\" line with their names above the creator's name, on videos you "
                            + "posted or reposted. Tap it for the whole list. The names come from your "
                            + "notifications as the Activity page loads them, and stay on this phone after "
                            + "you've read them.",
                    Settings.VIDEO_LIKES
            ));
            addPreference(new ClearVideoLikesPreference(context));
        }
        if (SettingsStatus.autoStreakEnabled) {
            addStreakRows(context);
        }
        if (SettingsStatus.keepUnsentEnabled) {
            addKeepUnsentRows(context);
        }
        if (SettingsStatus.activityLogEnabled) {
            addPreference(new SectionHeadingPreference(context, "Activity status"));
            addPreference(new TogglePreference(
                    context,
                    "Keep an activity log",
                    "Keeps the times TikTok shows people in your inbox as active, on this phone only, "
                            + "so you can look back at them. TikTok only shows this for people who share "
                            + "their activity status with you.",
                    Settings.ACTIVITY_LOG
            ));
            if (SettingsStatus.followStatusEnabled) {
                addPreference(new TogglePreference(
                        context,
                        "Last active on profiles",
                        "Under the @username on a profile, show when that person was last active. "
                                + "TikTok only sends this for people who share their activity status "
                                + "with you, and it shows once your inbox has loaded.",
                        Settings.SHOW_LAST_ACTIVE
                ));
            }
            addPreference(new ShowActivityLogPreference(context));
            addPreference(new ClearActivityLogPreference(context));
        }
        if (SettingsStatus.blockNoticesEnabled) {
            addPreference(new SectionHeadingPreference(context, "Blocks"));
            addPreference(new TogglePreference(
                    context,
                    "Say when someone blocks you",
                    "When someone blocks or unblocks you, a short note says so. It covers people you "
                            + "follow or chat with, and anyone else TikTok has shown you before, like "
                            + "commenters, followers and profiles you opened. It only uses what TikTok "
                            + "loads anyway, so a note can come late, and some blocks never show. "
                            + "Account facts shows it too.",
                    Settings.SAY_WHEN_BLOCKED
            ));
            addPreference(new ShowBlocksPreference(context));
        }
    }

    private void addStreakRows(Context context) {
        addPreference(new SectionHeadingPreference(context, "Streak"));
        TogglePreference keep = new TogglePreference(
                context,
                "Keep a streak going",
                "Sends one message a day to each person below at the time below, so your streaks keep going on days you don't open TikTok.",
                Settings.AUTO_STREAK
        );
        Runnable refresh = () -> keep.showExtraLine(AutoStreak.statusLine(context));
        refresh.run();
        // Each listener runs before the change is saved, so the work waits for the next turn of
        // the main thread, by which time the setting holds the new value.
        keep.setOnPreferenceChangeListener((preference, value) -> {
            boolean on = Boolean.TRUE.equals(value);
            Utils.runOnMainThread(() -> {
                AutoStreak.settingsChanged(context, on);
                refresh.run();
            });
            return true;
        });
        addPreference(keep);

        InputTextPreference who = new InputTextPreference(
                context,
                "Who to message",
                "Usernames or group chat names, separated by commas or new lines. Each chat must already exist. A group is found by the name your Inbox shows for it.",
                Settings.AUTO_STREAK_RECIPIENT
        ).withFreeTextKeyboard().withNote(value -> AutoStreak.recipientNote(context, value));
        who.setOnPreferenceChangeListener((preference, value) -> {
            String before = Settings.AUTO_STREAK_RECIPIENT.get();
            Utils.runOnMainThread(() -> {
                AutoStreak.recipientChanged(context, before);
                refresh.run();
            });
            return true;
        });
        addPreference(who);
        addPreference(new StreakPicker(context, who, refresh));

        TogglePreference everyone = new TogglePreference(
                context,
                "Message every chat with a streak",
                "Adds every friend you have a streak with, so you don't have to pick them. It checks who that is once a day, right before the first message goes out.",
                Settings.AUTO_STREAK_EVERYONE
        );
        everyone.showExtraLine(AutoStreak.everyoneLine(context));
        everyone.setOnPreferenceChangeListener((preference, value) -> {
            Utils.runOnMainThread(() -> AutoStreak.everyoneChanged(context, () -> {
                everyone.showExtraLine(AutoStreak.everyoneLine(context));
                refresh.run();
            }));
            return true;
        });
        addPreference(everyone);

        // A moved time makes one already past today wait for tomorrow.
        Preference.OnPreferenceChangeListener timeMoved = (preference, value) -> {
            Utils.runOnMainThread(() -> {
                AutoStreak.settingsChanged(context, true);
                refresh.run();
            });
            return true;
        };
        ClockTimePreference when = new ClockTimePreference(
                context,
                "When to send",
                "The time of day the message goes out.",
                Settings.AUTO_STREAK_MINUTE
        );
        when.setOnPreferenceChangeListener(timeMoved);
        addPreference(when);

        TogglePreference random = new TogglePreference(
                context,
                "Random time each day",
                "Sends at a different time each day, somewhere between When to send and Latest time.",
                Settings.AUTO_STREAK_RANDOM
        );
        random.setOnPreferenceChangeListener(timeMoved);
        addPreference(random);

        ClockTimePreference latest = new ClockTimePreference(
                context,
                "Latest time",
                "The end of the random window. If it's earlier than When to send, the window runs past midnight.",
                Settings.AUTO_STREAK_LATEST_MINUTE
        );
        latest.setOnPreferenceChangeListener(timeMoved);
        addPreference(latest);

        TogglePreference eachTime = new TogglePreference(
                context,
                "A different time for each chat",
                "Each chat gets a random time of its own in the window, so the messages don't all go out at once.",
                Settings.AUTO_STREAK_RANDOM_EACH
        );
        eachTime.setOnPreferenceChangeListener(timeMoved);
        addPreference(eachTime);

        addPreference(new InputTextPreference(
                context,
                "Message",
                "What gets sent each day.",
                Settings.AUTO_STREAK_MESSAGE
        ));
        addPreference(new TogglePreference(
                context,
                "A different message for each chat",
                "Picks one message a day for each chat from the lines in Message. Put each message on a line of its own.",
                Settings.AUTO_STREAK_MIX
        ));
        addPreference(new TogglePreference(
                context,
                "Add built-in messages",
                "Adds a few short emoji messages that come with Hushfeed to the ones it picks from.",
                Settings.AUTO_STREAK_BUILT_IN
        ));
        TogglePreference spark = new TogglePreference(
                context,
                "Send a spark instead",
                "Sends TikTok's own spark, the one the streak button in a chat sends, in place of the message.",
                Settings.AUTO_STREAK_SPARK
        );
        addPreference(spark);
        addPreference(new StreakPicker(context, spark));
        addPreference(new SendStreakNowPreference(context, refresh));
        addPreference(new MissedStreakPreference(context));
    }

    private static final class CreateStreakCard extends Preference implements ImmediateAction {
        CreateStreakCard(Context context) {
            super(context);
            setKey("action_streak_card");
            setTitle(L10n.t(context, "Create a streak card"));
            setSummary(L10n.t(context, "Make a video for your gallery. You can also hold More in a private chat to open the editor."));
            setOnPreferenceClickListener(row -> StreakCardEditor.open(context));
        }

        @Override public boolean actsOnTap() {
            return true;
        }

        @Override protected void onBindView(android.view.View view) {
            super.onBindView(view);
            app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
        }
    }

    private static final class ResetCounts extends Preference implements ImmediateAction {
        ResetCounts(Context context) {
            super(context);
            setKey("action_reset_unread_counts");
            setTitle(L10n.t(context, "Reset unread counts"));
            setSummary(L10n.t(context, "Restore the real counts for every chat on this account."));
            setOnPreferenceClickListener(row -> {
                Utils.showToastShort(UnreadCounts.reset()
                        ? L10n.t(context, "Refresh your Inbox")
                        : L10n.t(context, "Couldn't save the change. Try again."));
                return true;
            });
        }

        @Override public boolean actsOnTap() {
            return true;
        }

        @Override protected void onBindView(android.view.View view) {
            super.onBindView(view);
            app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
        }
    }

    private void addKeepUnsentRows(Context context) {
        addPreference(new SectionHeadingPreference(context, "Unsent messages"));
        TogglePreference keep = new TogglePreference(
                context,
                "Keep unsent messages",
                "When someone unsends a message, it stays in your chat instead of disappearing. "
                        + "Messages you unsend yourself are still removed.",
                Settings.KEEP_UNSENT_MESSAGES
        );
        Runnable refresh = () -> keep.showExtraLine(KeepUnsent.statusLine());
        refresh.run();
        addPreference(keep);
        addPreference(new TogglePreference(
                context,
                "Mark kept messages",
                "Adds (unsent) after the text of a message that was kept, so you can tell it apart "
                        + "from the rest.",
                Settings.MARK_KEPT_UNSENT_MESSAGES
        ));
        if (SettingsStatus.keptBinEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Mark with a bin instead",
                    "A small red bin sits under a kept message instead, photos and stickers included, "
                            + "and its text stays as it was sent.",
                    Settings.MARK_KEPT_UNSENT_WITH_BIN
            ));
        }
        addPreference(new ClearKeptMessagesPreference(context, refresh));
        TogglePreference edits = new TogglePreference(
                context,
                "Change messages on this phone",
                "Holding a message adds Edit on this phone, and on your own messages Show as theirs. "
                        + "Only this phone shows the changes. Nothing is sent to TikTok.",
                Settings.LOCAL_MESSAGE_EDITS
        );
        Runnable editsRefresh = () -> edits.showExtraLine(LocalMessageEdits.statusLine());
        editsRefresh.run();
        addPreference(edits);
        addPreference(new ClearLocalMessageEditsPreference(context, editsRefresh));
    }
}
