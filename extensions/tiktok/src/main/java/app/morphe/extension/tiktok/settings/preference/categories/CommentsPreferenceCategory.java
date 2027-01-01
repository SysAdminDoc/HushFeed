/*
 * Copyright 2026 icysymmetra/tiktok-patches-for-morphe contributors
 * https://github.com/icysymmetra/tiktok-patches-for-morphe
 */
package app.morphe.extension.tiktok.settings.preference.categories;

import android.content.Context;
import android.preference.PreferenceScreen;

import app.morphe.extension.tiktok.comment.CommentFonts;
import app.morphe.extension.tiktok.feed.GlassSheets;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.ChoicePreference;
import app.morphe.extension.tiktok.settings.preference.ColorPickPreference;
import app.morphe.extension.tiktok.settings.preference.InputTextPreference;
import app.morphe.extension.tiktok.settings.preference.NumberInputPreference;
import app.morphe.extension.tiktok.settings.preference.SectionHeadingPreference;
import app.morphe.extension.tiktok.settings.preference.TogglePreference;
import app.morphe.extension.tiktok.translation.ServiceTranslations;
import app.morphe.extension.tiktok.translation.TranslationService;

/**
 * Reading comments, hiding some of them, and blocking who wrote them. The page was one card
 * of thirteen rows in the order the patches arrived.
 */
@SuppressWarnings("deprecation")
public class CommentsPreferenceCategory extends ConditionalPreferenceCategory {
    public CommentsPreferenceCategory(Context context, PreferenceScreen screen) {
        super(context, screen);
        setTitle("Comments");
    }

    /** Whether this page has anything on it. The row into it asks the same question. */
    public static boolean isAvailable() {
        return SettingsStatus.commentToolsEnabled
                || SettingsStatus.commentTranslationEnabled
                || SettingsStatus.commentLanguagesEnabled
                || SettingsStatus.doNotAutoTranslateEnabled
                || SettingsStatus.videoAutoTranslateEnabled
                || SettingsStatus.translateIntoEnabled
                || SettingsStatus.commentTranslateButtonEnabled
                || SettingsStatus.translationServiceEnabled
                || SettingsStatus.languagePageTranslationsEnabled
                || SettingsStatus.feedTranslationsEnabled
                || SettingsStatus.hideCommentQuickReactionsEnabled
                || SettingsStatus.copyCommentsWithoutUsernameEnabled
                || SettingsStatus.hideCommentEggsEnabled
                || SettingsStatus.hideTikTokStickerSetsEnabled
                || SettingsStatus.commentSortControlsEnabled
                || SettingsStatus.commentsFullHeightEnabled
                || GlassSheets.canAdjustComments()
                || SettingsStatus.lengthLimitsEnabled
                || SettingsStatus.voiceCommentsEnabled
                || SettingsStatus.commenterDetailsEnabled;
    }

    @Override
    public boolean getSettingsStatus() {
        return isAvailable();
    }

    @Override
    public void addPreferences(Context context) {
        boolean reading = SettingsStatus.commentTranslationEnabled
                || SettingsStatus.commentLanguagesEnabled
                || SettingsStatus.doNotAutoTranslateEnabled
                || SettingsStatus.videoAutoTranslateEnabled
                || SettingsStatus.translateIntoEnabled
                || SettingsStatus.commentTranslateButtonEnabled
                || SettingsStatus.translationServiceEnabled
                || SettingsStatus.languagePageTranslationsEnabled
                || SettingsStatus.feedTranslationsEnabled
                || SettingsStatus.commentSortControlsEnabled
                || SettingsStatus.commentsFullHeightEnabled
                || GlassSheets.canAdjustComments()
                || SettingsStatus.commentToolsEnabled
                || SettingsStatus.copyCommentsWithoutUsernameEnabled
                || SettingsStatus.commenterDetailsEnabled;
        if (reading) {
            addPreference(new SectionHeadingPreference(context, "Reading"));
        }
        if (SettingsStatus.commentTranslationEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Auto translate comments",
                    "Translate comments as they load, using TikTok's own translator.",
                    Settings.COMMENT_BATCH_TRANSLATION
            ));
        }
        if (SettingsStatus.commentLanguagesEnabled) {
            addPreference(new InputTextPreference(
                    context,
                    "Comment translation languages",
                    "Enter codes like es, en. Tap Translate under a comment or reply to see each language. "
                            + "Leave blank to turn it off.",
                    Settings.COMMENT_TRANSLATION_LANGUAGES)
                    .withCheck(app.morphe.extension.tiktok.translation.CommentLanguages::problem)
                    .withNameKeyboard());
        }
        if (SettingsStatus.doNotAutoTranslateEnabled) {
            addPreference(new InputTextPreference(
                    context,
                    "Don't auto translate these languages",
                    "Separate language codes with commas, like es, de. When TikTok translates for you, "
                            + "captions and comments in these languages stay as they were written. "
                            + "See translation still works when you tap it. TikTok's own Don't translate "
                            + "list stays the way it is.",
                    Settings.DONT_AUTO_TRANSLATE_LANGUAGES)
                    .withCheck(app.morphe.extension.tiktok.translation.DoNotAutoTranslate::languageProblem)
                    .withNameKeyboard());
        }
        if (SettingsStatus.videoAutoTranslateEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Don't auto translate videos",
                    "Descriptions, captions and text on videos stay in the language they were made in, "
                            + "even with TikTok's Always translate on. See translation still works when "
                            + "you tap it. Comments have their own switch above.",
                    Settings.NO_VIDEO_AUTO_TRANSLATE
            ));
        }
        if (SettingsStatus.translateIntoEnabled) {
            addPreference(new InputTextPreference(
                    context,
                    "Translate into",
                    "One language code, like en or es. Comments and captions TikTok translates come out in "
                            + "this language instead of the app's. Leave it empty to keep TikTok's choice.",
                    Settings.TRANSLATE_INTO)
                    .withCheck(app.morphe.extension.tiktok.translation.TranslateInto::languageProblem)
                    .withNameKeyboard());
        }
        if (SettingsStatus.commentTranslateButtonEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Translate button in comments",
                    "Adds TikTok's translate button next to the comment count. One tap translates "
                            + "every comment, and another shows the originals again.",
                    Settings.COMMENT_TRANSLATE_BUTTON
            ));
        }
        if (SettingsStatus.translationServiceEnabled) {
            addTranslationServiceRows(context);
        }
        if (SettingsStatus.languagePageTranslationsEnabled || SettingsStatus.feedTranslationsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Bring back TikTok's translation",
                    translationSummary(),
                    Settings.SHOW_TRANSLATION_SETTINGS
            ));
        }
        if (SettingsStatus.commentSortControlsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Full comment sort options",
                    "Shows TikTok's full sort menu on every post, with hot, newest, media and "
                            + "creator options, instead of the shorter one your account got. "
                            + "Restart TikTok to see the change.",
                    Settings.COMMENT_SORT_CONTROLS
            ));
            // The menu's own options, read each time it opens, so these need no restart (#858).
            addPreference(new TogglePreference(
                    context,
                    "Hide sorting by newest",
                    "Takes Newest out of the comment sort menu. Top always stays. If the comments "
                            + "are sorted by Newest, they go back to Top the next time you open the menu.",
                    Settings.COMMENT_SORT_HIDE_NEWEST
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide sorting by media",
                    "Takes With media out of the comment sort menu. Top always stays. If the comments "
                            + "are sorted that way, they go back to Top the next time you open the menu.",
                    Settings.COMMENT_SORT_HIDE_MEDIA
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide sorting by creator",
                    "Takes From creator out of the comment sort menu. Top always stays. If the comments "
                            + "are sorted that way, they go back to Top the next time you open the menu.",
                    Settings.COMMENT_SORT_HIDE_CREATOR
            ));
            addPreference(new TogglePreference(
                    context,
                    "Order Top by likes",
                    "While the comments are sorted by Top, each batch that loads goes from most to "
                            + "fewest likes. Comments already on screen don't move, a pinned comment "
                            + "stays where TikTok put it, and nothing extra is loaded.",
                    Settings.COMMENT_SORT_BY_LIKES
            ));
        }
        if (GlassSheets.canAdjustComments()) {
            addPreference(new NumberInputPreference(
                    context,
                    "Comment sheet opacity",
                    "Lower this to see the full-size video behind comments. At 100 the sheet keeps its usual look.",
                    Settings.COMMENT_SHEET_OPACITY, "%1$s%%"
            ).withSlider());
            addPreference(new NumberInputPreference(
                    context,
                    "Comment sheet blur",
                    "Blurs the video behind the comments, more as you raise it. It shows best with a "
                            + "lower Comment sheet opacity. If that's at 100, the sheet turns a little "
                            + "see-through while this is above 0. Needs Android 12 and up.",
                    Settings.COMMENT_SHEET_BLUR, "%1$s%%"
            ).withSlider().zeroMeansOff());
        }
        if (SettingsStatus.commentsFullHeightEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Open the comments at full height",
                    "Opens the comment sheet at the full height of the screen instead of part "
                            + "way up. Drag it down to close it, as before.",
                    Settings.COMMENTS_FULL_HEIGHT
            ));
            // The labels are numbers with a percent sign, written the way the shown language
            // writes a percentage (%40 in Turkish), so they need no table entry. The note can't
            // carry one (ListPreference formats the summary), so it names no number.
            String[] shares = {"off", "40", "50", "60", "70", "80", "90"};
            String[] labels = new String[shares.length];
            labels[0] = "TikTok's height";
            java.text.NumberFormat percent = java.text.NumberFormat.getPercentInstance(
                    app.morphe.extension.tiktok.settings.L10n.shownLocale(context));
            for (int i = 1; i < shares.length; i++) {
                labels[i] = percent.format(Integer.parseInt(shares[i]) / 100.0);
            }
            addPreference(new ChoicePreference(context, "Comment sheet height", Settings.COMMENT_SHEET_HEIGHT,
                    labels, shares)
                    .withNote("How much of the screen the comment sheet opens at. Open the comments "
                            + "at full height wins while it's on."));
        }
        if (SettingsStatus.commentToolsEnabled) {
            java.text.NumberFormat number = java.text.NumberFormat.getIntegerInstance(
                    app.morphe.extension.tiktok.settings.L10n.shownLocale(context));
            String[] labels = {"TikTok default", number.format(20), number.format(50)};
            String[] limits = {"off", "20", "50"};
            addPreference(new ChoicePreference(context, "Replies per tap", Settings.COMMENT_REPLY_PAGE_SIZE,
                    labels, limits)
                    .withNote("TikTok may show fewer replies."));
            addPreference(new TogglePreference(
                    context,
                    "Easier comment likes",
                    "Makes the heart easier to tap by using the empty space around it. The icon "
                            + "and spacing look the same, and Reply and other buttons keep "
                            + "their own space.",
                    Settings.LARGER_COMMENT_LIKE_TARGET
            ));
            addPreference(new TogglePreference(
                    context,
                    "Reply only from the Reply button",
                    "A tap on a comment's text, or one that misses the heart, no longer opens "
                            + "the reply box. Tap Reply under the comment to answer it. Holding a "
                            + "comment still opens its menu, and with a screen reader on, rows work "
                            + "as before.",
                    Settings.REPLY_ONLY_FROM_REPLY_BUTTON
            ));
            addPreference(new TogglePreference(
                    context,
                    "Search within comments",
                    "Adds a search box that finds comments already loaded on this video, by "
                            + "words or username. It doesn't search all of TikTok.",
                    Settings.COMMENT_SEARCH
            ));
            addPreference(new TogglePreference(
                    context,
                    "Fold the search into a button",
                    "Shows a search button at the top left of the comments instead of the box, "
                            + "so the comments get that room back. Tap it to search, and tap it "
                            + "again to put the box away. Search within comments must be on.",
                    Settings.COMMENT_SEARCH_FOLDED
            ));
            addPreference(new TogglePreference(
                    context,
                    "Export comments",
                    "Adds Export CSV and Export JSON buttons under the search box, so Search "
                            + "within comments must be on. They save the comments loaded so far "
                            + "to a file you pick, and load every reply under them first.",
                    Settings.COMMENT_EXPORT
            ));
            addPreference(new TogglePreference(
                    context,
                    "Classic comment emoji",
                    "Hold the emoji button while writing a comment to pick a face. Codes like [proud] "
                            + "show as emoji on your phone. Other people may see the code.",
                    Settings.COMMENT_BRACKET_EMOJI
            ));
            addCommentFontRow(context);
            addPreference(new TogglePreference(
                    context,
                    "Links in comments open",
                    "A web address someone left in a comment can be tapped instead of copied "
                            + "out by hand. Tapping anywhere else in the comment still does what "
                            + "it did.",
                    Settings.COMMENT_LINKS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Times in comments jump there",
                    "Tap a time someone wrote in a comment, like 0:42, and the video moves to that "
                            + "moment with the comments still open. A time past the video's end "
                            + "stays plain text.",
                    Settings.COMMENT_TIMES
            ));
            addPreference(new TogglePreference(
                    context,
                    "Plain names in comments",
                    "An @name in a comment is drawn in the same color as the rest of the "
                            + "comment instead of TikTok's blue. A tap on it still opens the profile.",
                    Settings.COMMENT_PLAIN_MENTIONS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Fold long comments",
                    "A long comment shows its first few lines and more. Tap more to read the rest "
                            + "right where it is.",
                    Settings.FOLD_LONG_COMMENTS
            ));
            addPreference(new NumberInputPreference(
                    context,
                    "Fold after",
                    "How many lines of a long comment show before more.",
                    Settings.FOLD_LONG_COMMENTS_LINES,
                    "%1$s line",
                    "%1$s lines"
            ));
            addPreference(new TogglePreference(
                    context,
                    "More opens the comments",
                    "Tapping more under a video opens its comments with the whole caption at the top instead of "
                            + "spreading the caption over the video. A tap on the caption itself does the same. "
                            + "Photo posts keep TikTok's own page for this.",
                    Settings.CAPTION_OPENS_COMMENTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Caption above comments",
                    "The comment button also opens a video's comments with its caption at the top. The caption over the video goes away while this is on.",
                    Settings.CAPTION_ABOVE_COMMENTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Caption labels above comments",
                    "Photo or Live Photo, effects and templates like CapCut, and See translation, even when they're hidden on the feed.",
                    Settings.CAPTION_ROW_LABELS
            ));
        }
        if (SettingsStatus.copyCommentsWithoutUsernameEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Copy comments without username",
                    "Copy only the comment text when using TikTok's copy comment action.",
                    Settings.COPY_COMMENTS_WITHOUT_USERNAME
            ));
        }
        if (SettingsStatus.commenterDetailsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Show commenters' handles",
                    "Show each commenter's @username instead of the display name they chose. A reply "
                            + "to a reply names the person it answers the same way once their own "
                            + "comment has loaded.",
                    Settings.SHOW_COMMENTER_HANDLE
            ));
            addPreference(new TogglePreference(
                    context,
                    "Show where commenters are from",
                    "Show the country a commenter's account is set to after the comment's time. "
                            + "Comments from accounts TikTok sends no country for stay as they are.",
                    Settings.SHOW_COMMENTER_REGION
            ));
            addPreference(new TogglePreference(
                    context,
                    "Color commenter names",
                    "Give each commenter's name a color of its own, the same one every time you see "
                            + "that account, so a long thread is easier to follow.",
                    Settings.COLOR_COMMENTER_NAMES
            ));
            addPreference(ColorPickPreference.own(context, "Commenter name color",
                    "One color for every commenter's name. Goes before Color commenter names.",
                    Settings.COLOR_COMMENT_NAMES));
        }
        if (SettingsStatus.commentToolsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Look up a commenter's country",
                    "Press and hold a comment to find Show account country in its menu. It asks "
                            + "TikTok where that account is based, or where its latest videos were posted from.",
                    Settings.COUNTRY_FROM_COMMENT_MENU
            ));
            addPreference(new TogglePreference(
                    context,
                    "Find one person's comments",
                    "Press and hold a comment, then tap Only comments by that person. It covers the "
                            + "comments that have loaded, so open a thread to include its replies. "
                            + "Highlight, in the same menu, marks their comments on every video.",
                    Settings.FIND_COMMENTER
            ));
            addPreference(new InputTextPreference(
                    context,
                    "Highlighted commenters",
                    "Separate usernames with commas. Their comments and replies get a colored edge on every video.",
                    Settings.HIGHLIGHTED_COMMENTERS
            ).withNameKeyboard());
            addPreference(new TogglePreference(
                    context,
                    "Open every reply at once",
                    "Press and hold a comment with replies, then tap Show all replies. The rest of the "
                            + "thread opens page by page, up to 2,000 loaded comments.",
                    Settings.OPEN_ALL_REPLIES
            ));
            addPreference(new TogglePreference(
                    context,
                    "Share any comment",
                    "Share a comment or send it in a chat even when TikTok says it can't be shared.",
                    Settings.SHARE_ANY_COMMENT
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hold a comment to share",
                    "Always open TikTok's full menu when you hold a comment, so you can send it to a "
                            + "chat. The rows Hushfeed adds stay there.",
                    Settings.COMMENT_SHARE_PANEL
            ));
            addPreference(new TogglePreference(
                    context,
                    "Repost from a comment's menu",
                    "Press and hold a comment to find TikTok's Repost in its menu, on accounts "
                            + "TikTok doesn't offer it to. TikTok can still turn a repost down.",
                    Settings.REPOST_FROM_COMMENT_MENU
            ));
        }

        boolean hiding = SettingsStatus.hideCommentQuickReactionsEnabled
                || SettingsStatus.hideCommentEggsEnabled
                || SettingsStatus.hideTikTokStickerSetsEnabled
                || SettingsStatus.commentToolsEnabled;
        if (hiding) {
            addPreference(new SectionHeadingPreference(context, "Hiding"));
        }
        if (SettingsStatus.hideCommentQuickReactionsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide comment typing suggestions",
                    "Hide the quick emoji row and automatic sticker suggestions that appear while you type. The emoji and sticker buttons still work.",
                    Settings.HIDE_COMMENT_QUICK_REACTIONS
            ));
        }
        if (SettingsStatus.hideCommentEggsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide comment popup ads",
                    "Stop the brand animation that plays over the comments when what someone typed matches an advertiser's trigger.",
                    Settings.HIDE_COMMENT_EGGS
            ));
        }
        if (SettingsStatus.hideTikTokStickerSetsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide TikTok's sticker sets",
                    "TikTok's own sticker sets stop showing in the sticker panel in comments and chats, the ones it adds for you and any from its sticker store. Sets you made stay.",
                    Settings.HIDE_TIKTOK_STICKER_SETS
            ));
        }
        if (SettingsStatus.commentToolsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Hide search suggestions above comments",
                    "Hide TikTok's \"Search: ...\" banner above the comment count. "
                            + "This doesn't hide the comments or Hushfeed's comment-search box.",
                    Settings.HIDE_COMMENT_SEARCH_SUGGESTIONS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Compact comment header",
                    "Hides the comment count, the sort, translate and close buttons and the "
                            + "suggestions above them. Use Back or swipe down to close comments.",
                    Settings.COMPACT_COMMENT_HEADER
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the close button in comments",
                    "Hides the X at the top of the comments, and the buttons next to it move over "
                            + "to fill the gap. Use Back or swipe down to close comments.",
                    Settings.HIDE_COMMENT_CLOSE_BUTTON
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the expand button in comments",
                    "Hides the button that stretches the comments over the whole screen. Turn on "
                            + "Open the comments at full height to have them open that way.",
                    Settings.HIDE_COMMENT_EXPAND_BUTTON
            ));
            addPreference(new TogglePreference(
                    context,
                    "Always show the expand button in comments",
                    "Puts the button that stretches the comments over the whole screen on every "
                            + "video. TikTok only gives it to some accounts. Hide the expand button "
                            + "in comments wins if both are on.",
                    Settings.SHOW_COMMENT_EXPAND_BUTTON
            ));
            addPreference(new TogglePreference(
                    context,
                    "Remember expanded comments",
                    "Once you stretch the comments over the whole screen with the expand button, "
                            + "they open that way on the next videos too, until you shrink them again.",
                    Settings.REMEMBER_COMMENTS_EXPANDED
            ));
            addPreference(new TogglePreference(
                    context,
                    "Keep the video full size under comments",
                    "The video keeps its size when you open the comments, and the comments cover "
                            + "its lower part instead of pushing it up into a smaller box.",
                    Settings.KEEP_VIDEO_SIZE_UNDER_COMMENTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Filter comments by keyword",
                    "Hide comments that contain any of the words below, or that come from the accounts below.",
                    Settings.COMMENT_KEYWORD_FILTER
            ));
            addPreference(new InputTextPreference(
                    context,
                    "Blocked comment words",
                    "Separate words with commas. A comment is hidden if it contains any of "
                            + "them. Capital letters don't matter. Write \"a\" & \"b\" to need "
                            + "both phrases, or \"a\" !& \"b\" to need the first without the "
                            + "second.",
                    Settings.COMMENT_BLOCKED_KEYWORDS
            ).withCheck(app.morphe.extension.tiktok.feedfilter.KeywordRules::problem));
            addPreference(new InputTextPreference(
                    context,
                    "Hidden commenters",
                    "Separate usernames or display names with commas. Their comments are hidden.",
                    Settings.COMMENT_BLOCKED_USERS
            ).withNameKeyboard());
            addPreference(new TogglePreference(
                    context,
                    "Hide picture comments",
                    "Hide comments made of an image or a sticker instead of words.",
                    Settings.HIDE_COMMENT_MEDIA
            ));
            addPreference(new TogglePreference(
                    context,
                    "Block stickers from comments",
                    "Press and hold a comment to block its sticker. Other comments by that person stay.",
                    Settings.BLOCK_STICKER_FROM_COMMENT
            ));
            addPreference(new InputTextPreference(
                    context,
                    "Blocked sticker IDs",
                    "Remove an ID to unblock a sticker. Separate IDs with commas.",
                    Settings.BLOCKED_STICKER_IDS
            ).withNameKeyboard());
            addPreference(new TogglePreference(
                    context,
                    "Hide the Trending stickers tab",
                    "Remove Trending from the sticker panel in comments and chats.",
                    Settings.HIDE_TRENDING_STICKER_TAB
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide comments with trending stickers",
                    "Hide comments and replies with stickers TikTok marks as trending or loads in Trending. Your own stay.",
                    Settings.HIDE_TRENDING_STICKER_COMMENTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide voice comments",
                    "Hide comments made of a voice recording instead of words.",
                    Settings.HIDE_VOICE_COMMENTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide spam comments",
                    "Hide comments that send you to a profile, a bio link, a website or a "
                            + "messenger, or offer free followers. Your own comments stay, and so "
                            + "do the creator's and the ones they pinned or liked.",
                    Settings.HIDE_SPAM_COMMENTS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide comment polls",
                    "Hide voting cards and poll results above the comments, including polls that have ended.",
                    Settings.HIDE_COMMENT_POLLS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide reply previews",
                    "Don't open a reply under each comment. View replies still shows all of them.",
                    Settings.HIDE_COMMENT_REPLY_PREVIEWS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide comment surveys",
                    "Hide the question cards TikTok sometimes puts in a comment list to ask what you think.",
                    Settings.HIDE_COMMENT_SURVEYS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the Post to feed prompt",
                    "Hide the box TikTok sometimes puts under a comment you just posted, with an AI "
                            + "rewrite of it and a Post to feed button, and the Post to get answers "
                            + "line it leaves once closed. Your comment posts as usual.",
                    Settings.HIDE_COMMENT_TO_POST_PROMPT
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the First comment label",
                    "Hide the label TikTok puts under the first comment on a video. The comment stays.",
                    Settings.HIDE_FIRST_COMMENT_LABEL
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide comment box buttons",
                    "Hide the photo, @ and gift buttons in the box where you write a comment. "
                            + "Emoji and sending work as before.",
                    Settings.HIDE_COMMENT_BOX_BUTTONS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the comment bar",
                    "Hide the Add comment bar at the bottom of the comments, so the list fills the sheet.",
                    Settings.HIDE_COMMENT_BAR
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide like counts on comments",
                    "Hide the number beside the heart on each comment. The heart still works.",
                    Settings.HIDE_COMMENT_LIKE_COUNT
            ));
            addPreference(new TogglePreference(context, "Keep counts on my comments",
                    "Show likes on your own comments and replies.", Settings.KEEP_OWN_COMMENT_LIKE_COUNT));
            addPreference(new TogglePreference(
                    context,
                    "Hide the heart on comments",
                    "Hide the heart and the number beside it on each comment and reply. The thumbs down stays.",
                    Settings.HIDE_COMMENT_LIKE_BUTTON
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide the thumbs down on comments",
                    "Hide the thumbs down beside the heart on each comment. It stays while "
                            + "Thumbs down blocks the commenter is on.",
                    Settings.HIDE_COMMENT_DISLIKE
            ));
            addPreference(new TogglePreference(
                    context,
                    "Hide profile pictures in comments",
                    "Hide the picture beside each comment and reply. The name and the comment "
                            + "move over to fill its place.",
                    Settings.HIDE_COMMENT_AVATARS
            ));
            addPreference(new TogglePreference(
                    context,
                    "Show poll results before voting",
                    "A comment poll shows how many picked each answer before you vote. Tapping an answer still votes.",
                    Settings.SHOW_POLL_RESULTS
            ));

            addPreference(new SectionHeadingPreference(context, "Blocking"));
            addPreference(new TogglePreference(
                    context,
                    "Thumbs down blocks the commenter",
                    "The thumbs down on each comment blocks the commenter instead of "
                            + "disliking. Their comments leave the list right away and an undo "
                            + "banner follows.",
                    Settings.BLOCK_FROM_COMMENT
            ));
            addPreference(new TogglePreference(
                    context,
                    "Block from a comment's menu",
                    "Press and hold a comment to find Block this commenter in its menu. Their "
                            + "comments leave the list right away and an undo banner follows.",
                    Settings.BLOCK_FROM_COMMENT_MENU
            ));
        }
        if (SettingsStatus.lengthLimitsEnabled || SettingsStatus.voiceCommentsEnabled) {
            addPreference(new SectionHeadingPreference(context, "Writing"));
        }
        if (SettingsStatus.lengthLimitsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Lift text length limits",
                    "Let comments, repost notes and your bio run past the length TikTok's app stops at, "
                            + "and captions carry more hashtags than its cap. TikTok's servers can still "
                            + "turn down a long text or a post with many hashtags.",
                    Settings.LIFT_LENGTH_LIMITS
            ));
        }
        if (SettingsStatus.voiceCommentsEnabled) {
            addPreference(new TogglePreference(
                    context,
                    "Allow voice comments",
                    "Show TikTok's button for recording a spoken comment, on accounts that don't "
                            + "have it yet. Other people can play what you post.",
                    Settings.ENABLE_VOICE_COMMENTS
            ));
        }
    }

    /** The comment font (#832): each style's name, with a sample written in it. */
    private void addCommentFontRow(Context context) {
        CommentFonts.Style[] styles = CommentFonts.Style.values();
        String[] names = {
                L10n.t(context, "Normal"),
                L10n.t(context, "Bold"),
                L10n.t(context, "Italic"),
                L10n.t(context, "Bold italic"),
                L10n.t(context, "Bold without serifs"),
                L10n.t(context, "Typewriter"),
                L10n.t(context, "Outlined"),
        };
        String[] labels = new String[styles.length];
        String[] values = new String[styles.length];
        for (int index = 0; index < styles.length; index++) {
            values[index] = styles[index].value;
            // The sample goes on its own line: the name is a table entry and the sample a value.
            labels[index] = index == 0 ? names[index]
                    : names[index] + "\n" + CommentFonts.convert(styles[index], "Abc 123");
        }
        addPreference(ColorPickPreference.own(context, "Comment text color",
                "Colors the words of comments and replies. Links and @names keep their own color.",
                Settings.COLOR_COMMENT_TEXT));
        addPreference(new ChoicePreference(context, "Comment font", Settings.COMMENT_FONT, labels, values)
                .withNote("Letters and numbers you type in a comment change to this style as you write, "
                        + "and everyone sees them that way. @mentions, #hashtags and links stay as typed. "
                        + "Styled letters take twice the room, so a long comment fits less."));
    }

    /**
     * Which service translates comments, and what it's asked with (#852). The key row waits,
     * greyed, until a service other than TikTok's is picked, and the base URL and model rows
     * until OpenAI-compatible is.
     */
    private void addTranslationServiceRows(Context context) {
        String[] labels = {"TikTok", "DeepL", "Google Cloud Translation", "OpenAI-compatible"};
        String[] values = {TranslationService.TIKTOK, TranslationService.DEEPL, TranslationService.GOOGLE,
                TranslationService.OPENAI};
        addPreference(new ChoicePreference(context, "Translation service", Settings.COMMENT_TRANSLATION_SERVICE,
                labels, values)
                .withNote("TikTok's own translator is the default. With another service picked, the text of "
                        + "each comment you translate goes to that service with your key, and nothing else does."));
        addPreference(new InputTextPreference(context, "API key",
                "Your key for the service picked above. It isn't shown, logged or put in a backup.",
                Settings.COMMENT_TRANSLATION_KEY)
                .withSecret()
                .withSealing(ServiceTranslations.keySealing()));
        addPreference(new InputTextPreference(context, "Base URL",
                "Where your OpenAI-compatible service answers, up to /v1. Use https, or plain http only "
                        + "for this phone or your home network.",
                Settings.COMMENT_TRANSLATION_BASE_URL)
                .withCheck(TranslationService::baseUrlProblem)
                .withNameKeyboard());
        addPreference(new InputTextPreference(context, "Model",
                "The model name your service expects, like gpt-4o-mini.",
                Settings.COMMENT_TRANSLATION_MODEL)
                .withNameKeyboard());
    }

    /** What the translation switch brings back, by which of its two hooks this build has. */
    static String translationSummary() {
        // Each one whole, so the translation tables' check finds it in the source as written.
        if (!SettingsStatus.feedTranslationsEnabled) {
            return "Brings back the translation rows on TikTok's Language page, under Settings and privacy, "
                    + "for accounts that only see App language there.";
        }
        if (!SettingsStatus.languagePageTranslationsEnabled) {
            return "For accounts TikTok took translation away from. Brings back See translation under video "
                    + "descriptions and in captions. Restart TikTok to see the change.";
        }
        return "For accounts TikTok took translation away from. Brings back See translation under video "
                + "descriptions and in captions, and the translation rows on the Language page in Settings "
                + "and privacy. Restart TikTok to see it on videos.";
    }
}
