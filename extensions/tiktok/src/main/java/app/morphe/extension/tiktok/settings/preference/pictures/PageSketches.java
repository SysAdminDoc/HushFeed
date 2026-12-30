/*
 * Copyright 2026 HushPine contributors
 * https://github.com/SysAdminDoc/HushPine
 *
 * Modified for Hushfeed (TikTok), 2026.
 *
 * The sketch style follows HushGram's settings pictures (SysAdminDoc/HushGram).
 */
package app.morphe.extension.tiktok.settings.preference.pictures;

import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.HEIGHT;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.NAVIGATION;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.STATUS;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.TABS;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.WIDTH;

import app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone;

/**
 * The sketches of TikTok's other screens: the comments, the Inbox and a chat, a profile and its
 * grid, search, the share sheet and a few smaller ones. Like {@link FeedSketches}, each screen takes
 * the parts it shows and the ones the setting changes.
 */
final class PageSketches {
    private PageSketches() {
    }

    private static int color(Phone p, int changed, int part, int quiet) {
        return (changed & part) != 0 ? p.accent : quiet;
    }

    // The comments.

    /** The translate button by the comment count. */
    static final int TRANSLATE = 1;
    /** The full sort menu, open. */
    static final int SORT = 1 << 1;
    /** The sheet at the screen's full height. */
    static final int FULL = 1 << 2;
    /** Each commenter's @handle in place of their name. */
    static final int HANDLE = 1 << 3;
    /** The country after each comment's time. */
    static final int REGION = 1 << 4;
    /** A color of its own for each commenter's name. */
    static final int COLORS = 1 << 5;
    /** The quick emoji row while typing. */
    static final int QUICK = 1 << 6;
    /** A brand's animation over the comments. */
    static final int EGG = 1 << 7;
    /** The button for a spoken comment. */
    static final int VOICE = 1 << 8;
    /** The gallery button in the comment box. */
    static final int PHOTOS = 1 << 9;
    /** Typing, with the keyboard up. */
    static final int TYPING = 1 << 10;
    /** The short sort menu, open. */
    static final int SHORT_SORT = 1 << 11;
    /** One person's comments, under the bar that says so and with the highlight's edge. */
    static final int ONE_PERSON = 1 << 12;
    /** The First comment label under the top comment's text. */
    static final int FIRST = 1 << 13;
    /** The video's shapes showing through the sheet, sharp or blurred. */
    static final int SHARP = 1 << 14;
    static final int BLURRED = 1 << 15;
    /** An @name at the start of every other comment. */
    static final int MENTION = 1 << 16;
    /** The full sort menu with one of its options left out. */
    static final int ONE_FEWER = 1 << 17;

    /** The comment sheet over a video, with [shown] parts and [changed] ones in the accent. */
    static void comments(Phone p, int shown, int changed) {
        float top = (shown & FULL) != 0 ? STATUS + 2 : 56;
        p.video(0, HEIGHT);
        p.statusBar(p.line);
        p.sheet(top, HEIGHT, 6, p.bar);
        if ((shown & SHARP) != 0) {
            p.circle(56, top + 34, 15, p.soft);
            p.circle(27, top + 66, 12, p.soft);
        }
        if ((shown & BLURRED) != 0) {
            p.glow(56, top + 34, 26, p.soft);
            p.glow(27, top + 66, 22, p.soft);
        }
        if ((changed & FULL) != 0) p.outline(0, top, WIDTH, HEIGHT + 6, 6, 1, p.accent);
        p.text(WIDTH / 2f - 9, top + 6, 18, p.line);
        if ((shown & TRANSLATE) != 0) {
            int translate = color(p, changed, TRANSLATE, p.line);
            p.rect(WIDTH / 2f + 12, top + 3.4f, WIDTH / 2f + 18, top + 8.6f, 1.2f, translate);
            p.text(WIDTH / 2f + 13.4f, top + 6, 3.2f, p.bar);
        }
        // The sort button at the top right: three lines, the shortest at the bottom.
        p.text(70, top + 4.4f, 8, p.line);
        p.text(71, top + 6.6f, 6, p.line);
        p.text(72, top + 8.8f, 4, p.line);
        int[] colors = {p.accent, p.soft, PicturePair.Palette.blend(p.accent, p.line, 0.5f)};
        float bottom = HEIGHT - NAVIGATION - 12;
        float keyboard = (shown & TYPING) != 0 ? HEIGHT - NAVIGATION - 46 : bottom;
        boolean one = (shown & ONE_PERSON) != 0;
        int person = color(p, changed, ONE_PERSON, p.line);
        if (one) {
            p.rect(5, top + 12, WIDTH - 5, top + 22, 3, p.screen);
            p.text(10, top + 17, 34, person);
            p.circle(WIDTH - 11, top + 17, 2, p.line);
        }
        for (float row = top + (one ? 32 : 18); row < keyboard - 12; row += 20) {
            int index = Math.round((row - top) / 20);
            if (one) p.rect(0, row - 8, 1.6f, row + 8, 0, person);
            p.circle(9, row, 4, one ? person : p.block);
            int name = (changed & COLORS) != 0 ? colors[index % 3] : p.line;
            if ((shown & HANDLE) != 0) {
                int handle = color(p, changed, HANDLE, p.line);
                p.circle(17, row - 4, 1.2f, handle);
                p.text(19.6f, row - 4, 22, handle);
            } else {
                p.text(16, row - 4, 16, name);
            }
            if ((shown & MENTION) != 0 && index % 2 == 0) {
                p.text(16, row, 12, color(p, changed, MENTION, p.line));
                p.text(30, row, 32, p.line);
            } else {
                p.text(16, row, 46, p.line);
            }
            boolean first = index == 1 && (shown & FIRST) != 0;
            if (first) p.rect(16, row + 2.4f, 38, row + 6.4f, 1.2f, color(p, changed, FIRST, p.block));
            p.text(16, row + (first ? 9 : 4), 8, p.block);
            if ((shown & REGION) != 0) p.text(26, row + 4, 7, color(p, changed, REGION, p.block));
            p.circle(76, row, 1.8f, p.line);
        }
        if ((shown & EGG) != 0) {
            p.glow(WIDTH / 2f, top + 52, 26, color(p, changed, EGG, p.line));
            p.circle(WIDTH / 2f, top + 52, 8, color(p, changed, EGG, p.line));
        }
        if ((shown & (SORT | SHORT_SORT)) != 0) {
            int rows = (shown & SORT) == 0 ? 2 : (shown & ONE_FEWER) != 0 ? 3 : 4;
            p.rect(40, top + 12, 80, top + 14 + rows * 9, 3, p.screen);
            p.outline(40, top + 12, 80, top + 14 + rows * 9, 3, 0.6f, p.line);
            for (int at = 0; at < rows; at++) {
                int tone = at >= 2 ? color(p, changed, SORT, p.line) : p.line;
                // The row that goes: in the accent while it's still there.
                if (at == rows - 1 && (shown & ONE_FEWER) == 0) tone = color(p, changed, ONE_FEWER, tone);
                p.text(45, top + 17.5f + at * 9, 22, tone);
            }
        }
        // The comment box, and the keyboard under it while typing.
        float box = keyboard;
        p.rect(0, box, WIDTH, HEIGHT, 0, p.bar);
        float right = 80;
        if ((shown & VOICE) != 0) {
            int voice = color(p, changed, VOICE, p.line);
            p.rect(73.6f, box + 3, 76.4f, box + 7.6f, 1.4f, voice);
            p.ring(75, box + 6, 3, 0.6f, voice);
            right = 70;
        }
        float left = 4;
        if ((shown & PHOTOS) != 0) {
            int photos = color(p, changed, PHOTOS, p.line);
            p.rect(4, box + 2.5f, 11, box + 9.5f, 1.4f, photos);
            p.circle(9, box + 4.6f, 0.8f, p.bar);
            left = 14;
        }
        p.rect(left, box + 2, right, box + 10, 4, p.screen);
        p.text(left + 4, box + 6, 22, p.block);
        if ((shown & TYPING) != 0) {
            if ((shown & QUICK) != 0) {
                int quick = color(p, changed, QUICK, p.line);
                for (int emoji = 0; emoji < 7; emoji++) p.circle(8 + emoji * 11, box - 5, 3, quick);
            }
            p.rect(0, box + 12, WIDTH, HEIGHT, 0, p.block);
            for (int key = 0; key < 3; key++) {
                for (int column = 0; column < 9; column++) {
                    p.rect(2 + column * 9, box + 15 + key * 9, 9.4f + column * 9, box + 22 + key * 9, 1, p.bar);
                }
            }
        }
        p.navigationBar();
    }

    static void commentTranslateButton(Phone p, boolean on) {
        comments(p, on ? TRANSLATE : 0, TRANSLATE);
    }

    static void commentSortOptions(Phone p, boolean on) {
        comments(p, on ? SORT : SHORT_SORT, SORT);
    }

    static void commentSortOneFewer(Phone p, boolean on) {
        comments(p, on ? SORT | ONE_FEWER : SORT, ONE_FEWER);
    }

    static void commentSheetBlur(Phone p, boolean on) {
        comments(p, on ? BLURRED : SHARP, 0);
    }

    static void commentsFullHeight(Phone p, boolean on) {
        comments(p, on ? FULL : 0, FULL);
    }

    static void commenterHandles(Phone p, boolean on) {
        comments(p, on ? HANDLE : 0, HANDLE);
    }

    static void commenterRegions(Phone p, boolean on) {
        comments(p, on ? REGION : 0, REGION);
    }

    static void commenterColors(Phone p, boolean on) {
        comments(p, COLORS, on ? COLORS : 0);
    }

    static void onePersonsComments(Phone p, boolean on) {
        comments(p, on ? ONE_PERSON : 0, ONE_PERSON);
    }

    static void hideQuickReactions(Phone p, boolean on) {
        comments(p, on ? TYPING : TYPING | QUICK, QUICK);
    }

    static void hideCommentAds(Phone p, boolean on) {
        comments(p, on ? 0 : EGG, EGG);
    }

    static void hideFirstCommentLabel(Phone p, boolean on) {
        comments(p, on ? 0 : FIRST, FIRST);
    }

    static void plainMentions(Phone p, boolean on) {
        comments(p, MENTION, on ? 0 : MENTION);
    }

    static void voiceComments(Phone p, boolean on) {
        comments(p, on ? VOICE : 0, VOICE);
    }

    // The Inbox.

    static final int NEW_FOLLOWERS = 1;
    static final int ACTIVITY = 1 << 1;
    static final int ARCHIVE = 1 << 2;
    static final int TAKO = 1 << 3;
    static final int SHOP = 1 << 4;
    static final int BULLETIN = 1 << 5;
    static final int REQUESTS = 1 << 6;
    static final int CHATS = 1 << 7;
    static final int ADD_PEOPLE = 1 << 8;
    static final int INBOX_SEARCH = 1 << 9;
    static final int STATUS_CONTROL = 1 << 10;
    static final int GROUP_BANNER = 1 << 11;
    static final int SUGGESTED = 1 << 12;
    /** Every row and button the Inbox can show. */
    static final int ALL_INBOX = (1 << 13) - 1;

    /** The Inbox with [shown] rows and buttons, [changed] ones in the accent. Rows close up as they go. */
    static void inbox(Phone p, int shown, int changed) {
        p.statusBar(p.line);
        float header = STATUS + 6;
        if ((shown & ADD_PEOPLE) != 0) {
            int add = color(p, changed, ADD_PEOPLE, p.line);
            p.circle(6, header - 1, 1.8f, add);
            p.rect(3.4f, header + 1, 8.6f, header + 3, 1, add);
            p.plus(11, header, 2.6f, add);
        }
        p.text(WIDTH / 2f - 8, header, 16, p.line);
        if ((shown & STATUS_CONTROL) != 0) {
            int status = color(p, changed, STATUS_CONTROL, p.line);
            p.circle(WIDTH / 2f + 12, header, 1.6f, status);
            p.text(WIDTH / 2f + 15, header, 5, status);
        }
        if ((shown & INBOX_SEARCH) != 0) p.magnifier(77, header, 1, color(p, changed, INBOX_SEARCH, p.line));
        float row = STATUS + 14;
        if ((shown & GROUP_BANNER) != 0) {
            int banner = color(p, changed, GROUP_BANNER, p.bar);
            p.rect(4, row, 80, row + 10, 3, banner);
            int marks = (changed & GROUP_BANNER) != 0 ? p.screen : p.line;
            p.circle(10, row + 5, 2.4f, marks);
            p.text(15, row + 5, 34, marks);
            row += 13;
        }
        int[] rows = {NEW_FOLLOWERS, ACTIVITY, REQUESTS, ARCHIVE, SHOP, BULLETIN, TAKO, SUGGESTED};
        for (int kind : rows) {
            if ((shown & kind) == 0) continue;
            int color = color(p, changed, kind, p.line);
            row += 6.5f;
            if (kind == SUGGESTED) {
                p.circle(9, row, 4.5f, p.block);
                p.text(17, row - 2, 26, p.line);
                p.text(17, row + 2.2f, 18, p.block);
                p.rect(60, row - 3.4f, 78, row + 3.4f, 2, color);
            } else {
                p.circle(9, row, 4.5f, color);
                p.text(17, row - 2, kind == SHOP ? 20 : 26, color);
                p.text(17, row + 2.2f, 40, (changed & kind) != 0 ? p.accent : p.block);
            }
            row += 6.5f;
        }
        if ((shown & CHATS) != 0) {
            int chats = color(p, changed, CHATS, p.line);
            for (; row < TABS - 13; row += 13) {
                p.row(row + 6.5f, chats);
            }
        }
        p.tabBar();
        p.navigationBar();
    }

    /** A switch that hides the Inbox's [part]. */
    static void inboxHides(Phone p, boolean on, int part) {
        int usual = ALL_INBOX & ~TAKO & ~SHOP & ~BULLETIN & ~GROUP_BANNER & ~SUGGESTED;
        inbox(p, on ? usual & ~part : usual | part, part);
    }

    static void hideNewFollowers(Phone p, boolean on) {
        inboxHides(p, on, NEW_FOLLOWERS);
    }

    static void hideActivity(Phone p, boolean on) {
        inboxHides(p, on, ACTIVITY);
    }

    static void hideArchive(Phone p, boolean on) {
        inboxHides(p, on, ARCHIVE);
    }

    static void hideTakoChat(Phone p, boolean on) {
        inboxHides(p, on, TAKO);
    }

    static void hideShop(Phone p, boolean on) {
        inboxHides(p, on, SHOP);
    }

    static void hideBulletinBoard(Phone p, boolean on) {
        inboxHides(p, on, BULLETIN);
    }

    static void hideMessageRequests(Phone p, boolean on) {
        inboxHides(p, on, REQUESTS);
    }

    static void hideConversations(Phone p, boolean on) {
        inboxHides(p, on, CHATS);
    }

    static void hideAddPeople(Phone p, boolean on) {
        inboxHides(p, on, ADD_PEOPLE);
    }

    static void hideInboxSearch(Phone p, boolean on) {
        inboxHides(p, on, INBOX_SEARCH);
    }

    static void hideActivityStatus(Phone p, boolean on) {
        inboxHides(p, on, STATUS_CONTROL);
    }

    static void hideGroupChatPrompt(Phone p, boolean on) {
        inboxHides(p, on, GROUP_BANNER);
    }

    static void hideSuggestedAccounts(Phone p, boolean on) {
        inboxHides(p, on, SUGGESTED);
    }

    /** The Activity list stopping at View all, then the whole list. */
    static void expandActivityList(Phone p, boolean on) {
        p.statusBar(p.line);
        p.titleBar(STATUS + 6);
        float row = STATUS + 14;
        int rows = on ? 9 : 4;
        for (int at = 0; at < rows && row < TABS; at++, row += 13) {
            p.row(row + 6.5f, at >= 4 ? p.accent : p.line);
            p.rect(66, row + 2, 78, row + 11, 1, p.block);
        }
        if (!on) {
            p.rect(26, row + 3, 58, row + 11, 4, p.accent);
            p.text(32, row + 7, 20, p.screen);
        }
        p.navigationBar();
    }

    /** The chats, with a clock in the Seen line of the first where a count of hours was. */
    static void seenTimes(Phone p, boolean on) {
        int usual = ALL_INBOX & ~TAKO & ~SHOP & ~BULLETIN & ~GROUP_BANNER & ~SUGGESTED;
        inbox(p, usual & ~NEW_FOLLOWERS & ~ACTIVITY & ~REQUESTS & ~ARCHIVE, 0);
        float line = STATUS + 14 + 6.5f + 2.2f;
        p.rect(16, line - 1.8f, 60, line + 1.8f, 0, p.screen);
        p.text(17, line, 10, p.accent);
        if (on) {
            p.ring(31, line, 1.9f, 0.7f, p.accent);
            p.text(35, line, 14, p.accent);
        } else {
            p.text(29, line, 5, p.accent);
        }
    }

    // A chat.

    static final int CALLS = 1;
    static final int STREAK = 1 << 1;
    static final int STICKERS = 1 << 2;
    static final int REPLIES = 1 << 3;

    /** A chat with [shown] parts, [changed] ones in the accent. */
    static void chat(Phone p, int shown, int changed) {
        p.statusBar(p.line);
        float header = STATUS + 6;
        p.back(5, header, 4, p.line);
        p.circle(14, header, 3.4f, p.block);
        p.text(20, header, 18, p.line);
        if ((shown & STREAK) != 0) {
            int streak = color(p, changed, STREAK, p.line);
            p.circle(48, header + 0.6f, 2.2f, streak);
            p.circle(48, header - 1.6f, 1.2f, streak);
        }
        if ((shown & CALLS) != 0) {
            int calls = color(p, changed, CALLS, p.line);
            p.circle(64, header, 2.2f, calls);
            p.rect(69, header - 2, 74, header + 2, 0.8f, calls);
        }
        p.circle(79, header, 1.6f, p.line);
        // The messages, theirs on the left and yours on the right.
        p.rect(4, 28, 44, 36, 4, p.bar);
        p.rect(36, 40, 80, 48, 4, p.block);
        p.rect(4, 52, 52, 60, 4, p.bar);
        if ((shown & STREAK) != 0) p.text(22, 68, 40, color(p, changed, STREAK, p.block));
        p.rect(44, 74, 80, 82, 4, p.block);
        float bar = HEIGHT - NAVIGATION - 12;
        float above = bar;
        if ((shown & REPLIES) != 0) {
            int replies = color(p, changed, REPLIES, p.line);
            above -= 11;
            p.text(4, above + 1, 30, replies);
            for (int chip = 0; chip < 3; chip++) {
                p.outline(4 + chip * 26, above + 3.5f, 26 + chip * 26, above + 10, 3, 0.7f, replies);
            }
        }
        if ((shown & STICKERS) != 0) {
            int stickers = color(p, changed, STICKERS, p.line);
            above -= 13;
            p.rect(0, above, WIDTH, above + 12, 0, p.bar);
            for (int sticker = 0; sticker < 6; sticker++) {
                p.rect(4 + sticker * 13, above + 2, 13 + sticker * 13, above + 10, 2, stickers);
            }
        }
        p.rect(0, bar, WIDTH, HEIGHT, 0, p.bar);
        p.rect(4, bar + 2, 70, bar + 10, 4, p.screen);
        p.circle(76, bar + 6, 2.6f, p.line);
        p.navigationBar();
    }

    static void hideCallButtons(Phone p, boolean on) {
        chat(p, on ? 0 : CALLS, CALLS);
    }

    static void hideStickerSuggestions(Phone p, boolean on) {
        chat(p, on ? CALLS : CALLS | STICKERS, STICKERS);
    }


    static void hideMessageStreaks(Phone p, boolean on) {
        chat(p, on ? CALLS : CALLS | STREAK, STREAK);
    }

    // A profile.

    static final int THOUGHTS = 1;
    static final int REWARDS = 1 << 1;
    static final int BACKGROUND = 1 << 2;
    /** The view count on each tile. */
    static final int VIEWS = 1 << 3;
    static final int GRID_DATE = 1 << 4;
    static final int GRID_LENGTH = 1 << 5;
    static final int SAVED_MARK = 1 << 6;
    static final int PICK = 1 << 7;
    /** The Favorites tab picked, and empty. */
    static final int EMPTY_FAVORITES = 1 << 8;
    /** The Favorites tab picked, with its videos. */
    static final int FAVORITES = 1 << 9;
    /** The "+" at the corner of your own picture. */
    static final int PHOTO_PLUS = 1 << 10;

    /** A profile with [shown] parts, [changed] ones in the accent: its header, tabs and grid. */
    static void profile(Phone p, int shown, int changed) {
        if ((shown & BACKGROUND) != 0) {
            p.rect(0, 0, WIDTH, 52, 0, (changed & BACKGROUND) != 0 ? p.soft : p.bar);
        }
        p.statusBar(p.line);
        float picture = STATUS + 18;
        if ((shown & THOUGHTS) != 0) {
            int thoughts = color(p, changed, THOUGHTS, p.line);
            p.rect(WIDTH / 2f - 2, STATUS + 1, WIDTH / 2f + 18, STATUS + 7, 3, thoughts);
            p.circle(WIDTH / 2f + 3, STATUS + 8.4f, 1, thoughts);
        }
        p.circle(WIDTH / 2f, picture, 8, p.block);
        if ((shown & PHOTO_PLUS) != 0) {
            float plus = WIDTH / 2f + 6;
            p.circle(plus, picture + 5.5f, 3.4f, color(p, changed, PHOTO_PLUS, p.line));
            p.rect(plus - 1.8f, picture + 5.1f, plus + 1.8f, picture + 5.9f, 0, p.screen);
            p.rect(plus - 0.4f, picture + 3.7f, plus + 0.4f, picture + 7.3f, 0, p.screen);
        }
        p.text(WIDTH / 2f - 10, picture + 12, 20, p.line);
        for (int stat = 0; stat < 3; stat++) p.text(16 + stat * 20, picture + 18, 12, p.line);
        float buttons = picture + 24;
        // Edit profile and Share, moved over to make room for the rewards button.
        boolean rewards = (shown & REWARDS) != 0;
        float shift = rewards ? -6 : 0;
        p.rect(20 + shift, buttons, 52 + shift, buttons + 7, 2, p.bar);
        p.rect(54 + shift, buttons, 64 + shift, buttons + 7, 2, p.bar);
        if (rewards) {
            p.rect(66 + shift, buttons, 78 + shift, buttons + 7, 2, color(p, changed, REWARDS, p.line));
            p.circle(72 + shift, buttons + 3.5f, 1.8f, (changed & REWARDS) != 0 ? p.screen : p.bar);
        }
        // The tabs: videos, Favorites and Liked, with a line under the one picked.
        float tabs = buttons + 12;
        boolean favorites = (shown & (FAVORITES | EMPTY_FAVORITES)) != 0;
        for (int tab = 0; tab < 3; tab++) {
            float center = WIDTH / 6f * (tab * 2 + 1);
            p.rect(center - 2.4f, tabs - 2.4f, center + 2.4f, tabs + 2.4f, 0.8f, p.line);
            if ((favorites ? 1 : 0) == tab) p.rect(center - 8, tabs + 4, center + 8, tabs + 5, 0.5f, p.line);
        }
        float top = tabs + 7;
        float bottom = HEIGHT - NAVIGATION;
        if ((shown & EMPTY_FAVORITES) != 0) {
            p.ring(WIDTH / 2f, top + 28, 6, 1.2f, color(p, changed, EMPTY_FAVORITES, p.line));
            p.text(WIDTH / 2f - 14, top + 40, 28, p.line);
        } else {
            p.grid(top, bottom);
            if ((changed & FAVORITES) != 0) p.tint(top, bottom);
            tileMarks(p, top, bottom, shown, changed);
        }
        if ((shown & PICK) != 0) {
            p.rect(0, bottom - 12, WIDTH, bottom, 0, p.bar);
            p.rect(56, bottom - 10, 80, bottom - 2, 3, color(p, changed, PICK, p.line));
            p.text(4, bottom - 6, 20, p.line);
        }
        p.navigationBar();
    }

    /** The marks on each tile of a grid from [top] to [bottom]. */
    private static void tileMarks(Phone p, float top, float bottom, int shown, int changed) {
        float tile = Phone.gridTile();
        float tall = tile * 4 / 3f;
        for (float row = top; row + tall <= bottom + 0.1f; row += tall + 1) {
            for (int column = 0; column < 3; column++) {
                float left = column * (tile + 1);
                float floor = row + tall - 3;
                if ((shown & GRID_LENGTH) != 0) {
                    p.text(left + 3, floor, 10, color(p, changed, GRID_LENGTH, p.line));
                    floor -= 4;
                }
                if ((shown & GRID_DATE) != 0) {
                    p.text(left + 3, floor, 14, color(p, changed, GRID_DATE, p.line));
                    floor -= 4;
                }
                p.play(left + 4, floor, 3, p.line);
                p.text(left + 6.5f, floor, 8, p.line);
                if ((shown & SAVED_MARK) != 0 && column != 1) {
                    p.circle(left + tile - 4.5f, row + 4.5f, 3, color(p, changed, SAVED_MARK, p.line));
                    p.check(left + tile - 4.5f, row + 4.5f, 3, p.block);
                }
                if ((shown & PICK) != 0) {
                    p.ring(left + tile - 4.5f, row + 4.5f, 3, 0.8f, color(p, changed, PICK, p.line));
                }
            }
        }
    }

    static void datesOnGrid(Phone p, boolean on) {
        profile(p, on ? GRID_DATE : 0, GRID_DATE);
    }

    static void lengthOnGrid(Phone p, boolean on) {
        profile(p, on ? GRID_LENGTH : 0, GRID_LENGTH);
    }

    static void markSavedVideos(Phone p, boolean on) {
        profile(p, on ? SAVED_MARK : 0, SAVED_MARK);
    }

    static void pickGridVideos(Phone p, boolean on) {
        profile(p, on ? PICK : 0, PICK);
    }

    static void hideRewardsShortcut(Phone p, boolean on) {
        profile(p, on ? 0 : REWARDS, REWARDS);
    }

    static void hideThoughts(Phone p, boolean on) {
        profile(p, on ? 0 : THOUGHTS, THOUGHTS);
    }

    static void hidePhotoPlus(Phone p, boolean on) {
        profile(p, on ? 0 : PHOTO_PLUS, PHOTO_PLUS);
    }

    /** Edit profile under TikTok's Change photo sheet: Take photo, Upload photo, View photo, then Use default photo. */
    static void defaultPhotoRow(Phone p, boolean on) {
        p.statusBar(p.line);
        p.titleBar(STATUS + 6);
        p.circle(WIDTH / 2f, STATUS + 28, 11, p.block);
        p.text(WIDTH / 2f - 10, STATUS + 45, 20, p.line);
        for (int field = 0; field < 4; field++) p.text(6, STATUS + 58 + field * 11, 30, p.line);
        p.dim(0, HEIGHT);
        int rows = on ? 4 : 3;
        float top = HEIGHT - NAVIGATION - 8 - rows * 12;
        p.sheet(top, HEIGHT, 6, p.bar);
        p.handle(top + 3, p.block);
        float row = top + 8;
        for (int at = 0; at < rows; at++, row += 12) {
            int color = at == 3 ? p.accent : p.line;
            p.circle(10, row + 5, 2.6f, color);
            p.text(17, row + 5, at == 3 ? 30 : 22 + at * 4, color);
        }
        p.navigationBar();
    }

    static void turnOnThoughts(Phone p, boolean on) {
        profile(p, on ? THOUGHTS : 0, THOUGHTS);
    }

    static void profileBackground(Phone p, boolean on) {
        profile(p, on ? BACKGROUND : 0, BACKGROUND);
    }

    static void keepFavoritesTab(Phone p, boolean on) {
        profile(p, on ? FAVORITES : EMPTY_FAVORITES, on ? FAVORITES : EMPTY_FAVORITES);
    }

    // Search.

    static final int SUGGESTIONS = 1;
    static final int SEARCH_REWARDS = 1 << 1;

    /** The search page before typing: the box, your history, then suggestions and a rewards banner. */
    static void search(Phone p, boolean suggestions, boolean rewards, int changed) {
        p.statusBar(p.line);
        float box = STATUS + 2;
        p.back(5, box + 4.5f, 4, p.line);
        p.rect(10, box, 70, box + 9, 4.5f, p.bar);
        p.magnifier(15, box + 4.5f, 0.8f, p.line);
        p.text(74, box + 4.5f, 7, p.line);
        float row = box + 13;
        if (rewards) {
            boolean marked = (changed & SEARCH_REWARDS) != 0;
            p.rect(4, row, 80, row + 10, 3, marked ? p.accent : p.bar);
            p.circle(10, row + 5, 2.6f, marked ? p.screen : p.line);
            p.text(15, row + 5, 36, marked ? p.screen : p.line);
            row += 13;
        }
        for (int history = 0; history < 3; history++) {
            float middle = row + 4 + history * 9;
            p.ring(8, middle, 2.4f, 0.6f, p.line);
            p.text(14, middle, 30 - history * 6, p.line);
            p.text(74, middle, 5, p.block);
        }
        row += 30;
        if (suggestions) {
            int color = color(p, changed, SUGGESTIONS, p.line);
            p.text(4, row + 4, 24, color);
            for (int suggestion = 0; suggestion < 6; suggestion++) {
                float middle = row + 12 + suggestion * 9;
                p.circle(8, middle, 1.2f, color);
                p.text(13, middle, 44 - (suggestion % 3) * 8, color);
            }
        }
        if (rewards) {
            p.circle(72, TABS - 10, 5, color(p, changed, SEARCH_REWARDS, p.line));
            p.ring(72, TABS - 10, 3.4f, 0.8f, p.screen);
        }
        p.navigationBar();
    }

    static void hideSearchSuggestions(Phone p, boolean on) {
        search(p, !on, false, SUGGESTIONS);
    }

    static void hideSearchRewards(Phone p, boolean on) {
        search(p, true, !on, SEARCH_REWARDS);
    }

    /** The LIVE drawer of rooms, then the same with a search entry at its top. */
    static void liveSearch(Phone p, boolean on) {
        p.video(0, HEIGHT);
        p.rect(0, 0, 58, HEIGHT, 0, p.bar);
        p.statusBar(p.line);
        float row = STATUS + 4;
        if (on) {
            p.rect(4, row, 54, row + 9, 4.5f, p.soft);
            p.magnifier(9, row + 4.5f, 0.8f, p.accent);
            p.text(14, row + 4.5f, 22, p.accent);
            row += 13;
        } else {
            p.text(4, row + 4.5f, 24, p.line);
            row += 13;
        }
        for (; row < HEIGHT - NAVIGATION - 20; row += 22) {
            p.rect(4, row, 22, row + 18, 2, p.block);
            p.text(26, row + 5, 26, p.line);
            p.text(26, row + 10, 18, p.block);
        }
        p.navigationBar();
    }

    // The share sheet.

    static final int DUET = 1;
    static final int STORY = 1 << 1;
    static final int COVER = 1 << 2;
    static final int DOWNLOADS = 1 << 3;

    /** The share sheet over a video, its actions in a row: [shown] extras, [changed] ones in the accent. */
    static void share(Phone p, int shown, int changed) {
        p.video(0, HEIGHT);
        p.statusBar(p.line);
        p.dim(0, HEIGHT);
        float top = 96;
        p.sheet(top, HEIGHT, 6, p.bar);
        p.text(WIDTH / 2f - 10, top + 6, 20, p.line);
        for (int friend = 0; friend < 5; friend++) p.circle(10 + friend * 16, top + 18, 5, p.block);
        // The actions: Report and Download first, then whatever the setting adds.
        float x = 10;
        x = action(p, x, top + 38, p.line);
        x = action(p, x, top + 38, color(p, changed, DOWNLOADS, p.line));
        if ((shown & DOWNLOADS) != 0) x = action(p, x, top + 38, color(p, changed, DOWNLOADS, p.line));
        if ((shown & COVER) != 0) x = action(p, x, top + 38, color(p, changed, COVER, p.line));
        if ((shown & STORY) != 0) x = action(p, x, top + 38, color(p, changed, STORY, p.line));
        if ((shown & DUET) != 0) {
            x = action(p, x, top + 38, color(p, changed, DUET, p.line));
            x = action(p, x, top + 38, color(p, changed, DUET, p.line));
        }
        if (x < WIDTH) action(p, x, top + 38, p.line);
        p.navigationBar();
    }

    /** One action of the share sheet at [x]: a round button and its name. Returns where the next goes. */
    private static float action(Phone p, float x, float middle, int color) {
        p.circle(x, middle, 5, color == p.line ? p.block : color);
        p.text(x - 4.5f, middle + 9, 9, color);
        return x + 16;
    }

    static void allowDuetAndStitch(Phone p, boolean on) {
        share(p, on ? DUET : 0, DUET);
    }

    static void allowAddToStory(Phone p, boolean on) {
        share(p, on ? STORY : 0, STORY);
    }

    static void downloadButtons(Phone p, boolean on) {
        share(p, on ? DOWNLOADS : 0, DOWNLOADS);
    }

    static void saveCoverButton(Phone p, boolean on) {
        share(p, on ? COVER : 0, COVER);
    }

    // Smaller screens.

    /** TikTok's Settings and privacy with the Hushfeed row among its rows, then without it. */
    static void hideSettingsRow(Phone p, boolean on) {
        p.statusBar(p.line);
        p.titleBar(STATUS + 6);
        float row = STATUS + 14;
        p.text(4, row + 3, 16, p.block);
        row += 7;
        if (!on) {
            p.rect(0, row, WIDTH, row + 11, 0, p.soft);
            p.circle(8, row + 5.5f, 2.6f, p.accent);
            p.text(14, row + 5.5f, 26, p.accent);
            row += 11;
        }
        for (int at = 0; at < 9; at++, row += 11) {
            p.circle(8, row + 5.5f, 2.6f, p.line);
            p.text(14, row + 5.5f, 22 + (at % 3) * 8, p.line);
        }
        p.navigationBar();
    }

    /** The camera with its side toolbar: AI Cast among the buttons, then gone. */
    static void hideAiCast(Phone p, boolean on) {
        p.video(0, HEIGHT);
        p.statusBar(p.line);
        p.circle(8, STATUS + 6, 2.4f, p.line);
        p.rect(28, STATUS + 2, 56, STATUS + 10, 4, p.bar);
        float button = STATUS + 22;
        for (int at = 0; at < 6; at++) {
            if (at == 3 && on) continue;
            boolean cast = at == 3;
            p.circle(76, button, 2.8f, cast ? p.accent : p.line);
            button += 10;
        }
        p.ring(WIDTH / 2f, HEIGHT - 30, 9, 2, p.line);
        p.circle(WIDTH / 2f, HEIGHT - 30, 6, p.line);
        p.navigationBar();
    }

    /** TikTok's icon held on the home screen: its menu of shortcuts, then the menu emptied. */
    static void hideLauncherShortcuts(Phone p, boolean on) {
        p.statusBar(p.line);
        for (int row = 0; row < 5; row++) {
            for (int column = 0; column < 4; column++) {
                float x = 12 + column * 20;
                float y = STATUS + 16 + row * 22;
                p.rect(x - 6, y - 6, x + 6, y + 6, 3, p.block);
            }
        }
        p.dim(0, HEIGHT);
        float icon = STATUS + 104;
        p.rect(26, icon - 6, 38, icon + 6, 3, p.line);
        float menu = icon - 12;
        int rows = on ? 1 : 4;
        p.rect(14, menu - rows * 10 - 2, 70, menu, 4, p.bar);
        for (int at = 0; at < rows; at++) {
            float middle = menu - 6 - at * 10;
            // App info stays at the bottom; the shortcuts above it are what goes.
            int color = at > 0 ? p.accent : p.line;
            p.circle(20, middle, 2, color);
            p.text(25, middle, 28, color);
        }
        p.navigationBar();
    }

    /** The collections popup from holding Favorites: white, then dark like the app. */
    static void darkFavoritesPopup(Phone p, boolean on) {
        FeedSketches.feed(p, FeedSketches.USUAL, 0);
        p.dim(0, HEIGHT);
        int surface = on ? 0xFF1F1F23 : 0xFFF4F4F6;
        int ink = on ? 0xFF8A8A92 : 0xFF6E6E76;
        p.rect(8, 70, 76, 132, 5, surface);
        p.outline(8, 70, 76, 132, 5, 1, p.accent);
        p.text(14, 78, 30, ink);
        for (int collection = 0; collection < 4; collection++) {
            float middle = 89 + collection * 11;
            p.rect(14, middle - 4, 22, middle + 4, 1.4f, on ? 0xFF33333A : 0xFFDDDDE2);
            p.text(26, middle, 30, ink);
        }
    }

    /** A saved video in the gallery: TikTok's logo moving over it, then the video clean. */
    static void removeWatermark(Phone p, boolean on) {
        savedVideo(p);
        if (on) return;
        p.rect(6, 40, 16, 48, 2, p.accent);
        p.text(18, 44, 20, p.accent);
        p.rect(52, 110, 62, 118, 2, p.accent);
        p.text(64, 114, 14, p.accent);
    }

    /** A saved video, then the same with the @username and the caption's first line in its corner. */
    static void burnCaption(Phone p, boolean on) {
        savedVideo(p);
        if (!on) return;
        p.text(5, 124, 22, p.accent);
        p.text(5, 129, 44, p.accent);
    }

    /** A video in a gallery viewer, its bar of controls under it. */
    private static void savedVideo(Phone p) {
        p.statusBar(p.line);
        p.rect(0, 20, WIDTH, 136, 0, p.block);
        p.play(WIDTH / 2f, 78, 8, p.line);
        p.rect(0, 140, WIDTH, HEIGHT - NAVIGATION, 0, p.bar);
        for (int button = 0; button < 4; button++) p.circle(12 + button * 20, 150, 2.4f, p.line);
        p.navigationBar();
    }
}
