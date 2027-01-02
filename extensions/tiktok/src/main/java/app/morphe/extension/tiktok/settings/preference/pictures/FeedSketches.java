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
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.STATUS;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.TABS;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.TAB_BAR;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.TAB_COUNT;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.WIDTH;

import app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone;

/**
 * The feed's sketches: a video filling the screen, the names at the top, the column of buttons down
 * the right, the creator's name and caption at the bottom left and the tab bar under it. Each sketch
 * says which of the feed's parts show and which one its setting changes, and {@link #feed} draws
 * them.
 */
final class FeedSketches {
    // The feed's parts, as bits: a sketch shows some and marks the one it changes.
    /** The tab names over the feed. */
    static final int NAMES = 1;
    /** The magnifying glass at the top right. */
    static final int SEARCH = 1 << 1;
    /** The plus under the creator's picture. */
    static final int FOLLOW = 1 << 2;
    /** The save button in the right column. */
    static final int SAVE = 1 << 3;
    /** The publish date by the creator's name. */
    static final int DATE = 1 << 4;
    /** The progress bar along the video's bottom. */
    static final int SEEK = 1 << 5;
    /** The suggested-search strip above the tab bar. */
    static final int SEARCH_BAR = 1 << 6;
    /** A series' playlist bar along the video's bottom. */
    static final int PLAYLIST = 1 << 7;
    /** The floating event badge. */
    static final int EVENT = 1 << 8;
    /** A floating coin. */
    static final int COIN = 1 << 9;
    /** The Check your sources banner across the top. */
    static final int CHECK = 1 << 10;
    /** The Check sources banner on an unverified video, over its caption. */
    static final int UNVERIFIED = 1 << 11;
    /** The Tako bubble over the Profile tab. */
    static final int TAKO = 1 << 12;
    /** The red dots and counts on the tabs. */
    static final int BADGES = 1 << 13;
    /** The play, previous and next buttons. */
    static final int BUTTONS = 1 << 14;
    /** The right column and the caption: what Clear display takes away. */
    static final int CONTROLS = 1 << 15;
    /** The dark strip TikTok leaves under a video on a tall phone. */
    static final int STRIP = 1 << 16;
    /** The count of what the feed filter took out, under the names. */
    static final int COUNT = 1 << 17;
    /** The budget's label of what's left. */
    static final int CUE = 1 << 18;
    /** A small progress bar while a video saves. */
    static final int SAVING = 1 << 19;
    /** Two more tab names over the feed, the ones a filter takes out. */
    static final int MORE_NAMES = 1 << 20;
    /** Friends and Create in the tab bar, the tabs a filter takes out. */
    static final int MORE_TABS = 1 << 21;
    /** The tab bar with only Home, Inbox and Profile, as a bottom-tab filter leaves it. */
    static final int FILTERED_TABS = 1 << 22;
    /** The tag above the creator's name that says what a video is about. */
    static final int TAG = 1 << 23;

    /** What the feed shows when nothing's changed. */
    static final int USUAL = NAMES | SEARCH | FOLLOW | SAVE | CONTROLS;

    private FeedSketches() {
    }

    /** [part]'s color: the accent when it's [changed], else [quiet]. */
    private static int color(Phone p, int changed, int part, int quiet) {
        return (changed & part) != 0 ? p.accent : quiet;
    }

    /**
     * The feed with [shown] parts, [changed] ones in the accent. The right column and the caption
     * rise over the strips under the video.
     */
    static void feed(Phone p, int shown, int changed) {
        float videoBottom = (shown & STRIP) != 0 ? TABS - 7 : TABS;
        p.video(0, videoBottom);
        p.statusBar(p.line);
        // What sits along the video's bottom, from the tab bar up.
        float floor = TABS;
        if ((shown & SEARCH_BAR) != 0) {
            p.rect(0, floor - 8, WIDTH, floor, 0, color(p, changed, SEARCH_BAR, p.bar));
            p.magnifier(6, floor - 4, 0.8f, (changed & SEARCH_BAR) != 0 ? p.screen : p.line);
            p.text(11, floor - 4, 26, (changed & SEARCH_BAR) != 0 ? p.screen : p.line);
            floor -= 8;
        }
        if ((shown & PLAYLIST) != 0) {
            p.rect(0, floor - 8, WIDTH, floor, 0, color(p, changed, PLAYLIST, p.bar));
            int marks = (changed & PLAYLIST) != 0 ? p.screen : p.line;
            p.rect(4, floor - 5.5f, 9, floor - 2.5f, 0.6f, marks);
            p.text(12, floor - 4, 30, marks);
            floor -= 8;
        }
        if ((shown & STRIP) != 0) floor = Math.min(floor, videoBottom);
        // The Tako bubble sits over the Profile tab, and the column rises above it.
        if ((shown & TAKO) != 0) floor -= 9;
        if ((shown & SEEK) != 0) {
            int seek = color(p, changed, SEEK, p.line);
            p.rect(6, floor - 2.4f, 78, floor - 1.2f, 0.6f, (changed & SEEK) != 0 ? p.soft : p.bar);
            p.rect(6, floor - 2.4f, 34, floor - 1.2f, 0.6f, seek);
            floor -= 3;
        }
        if ((shown & NAMES) != 0) {
            float middle = STATUS + 6;
            int names = color(p, changed, NAMES, p.line);
            if ((shown & MORE_NAMES) != 0) {
                int more = color(p, changed, MORE_NAMES, p.line);
                p.text(8, middle, 10, more);
                p.text(21, middle, 14, names);
                p.text(38, middle, 12, names);
                p.text(53, middle, 10, more);
                p.text(38, middle + 3.4f, 12, names);
            } else {
                p.text(22, middle, 16, names);
                p.text(42, middle, 14, names);
                p.text(42, middle + 3.4f, 14, names);
            }
        }
        if ((shown & SEARCH) != 0) p.magnifier(77, STATUS + 6, 1, color(p, changed, SEARCH, p.line));
        if ((shown & COUNT) != 0) {
            p.rect(33, STATUS + 11, 51, STATUS + 17, 3, color(p, changed, COUNT, p.bar));
            p.text(37, STATUS + 14, 10, (changed & COUNT) != 0 ? p.screen : p.line);
        }
        if ((shown & CHECK) != 0) {
            float top = STATUS + 13;
            p.rect(4, top, 80, top + 9, 2, color(p, changed, CHECK, p.bar));
            int marks = (changed & CHECK) != 0 ? p.screen : p.line;
            p.circle(9, top + 4.5f, 2, marks);
            p.text(14, top + 4.5f, 40, marks);
        }
        if ((shown & CUE) != 0) {
            p.rect(4, STATUS + 26, 22, STATUS + 32, 3, color(p, changed, CUE, p.bar));
            p.text(7, STATUS + 29, 12, (changed & CUE) != 0 ? p.screen : p.line);
        }
        if ((shown & EVENT) != 0) {
            int event = color(p, changed, EVENT, p.line);
            p.rect(4, 48, 18, 60, 3, event);
            p.circle(11, 54, 3, p.block);
        }
        if ((shown & COIN) != 0) {
            int coin = color(p, changed, COIN, p.line);
            p.circle(75, 50, 5, coin);
            p.ring(75, 50, 3.4f, 0.8f, p.block);
        }
        if ((shown & BUTTONS) != 0) {
            int buttons = color(p, changed, BUTTONS, p.line);
            p.back(26, 72, 6, buttons);
            p.rect(24.6f, 69, 25.8f, 75, 0.4f, buttons);
            p.ring(42, 72, 7, 1.2f, buttons);
            p.rect(39.6f, 68.6f, 41.2f, 75.4f, 0.4f, buttons);
            p.rect(42.8f, 68.6f, 44.4f, 75.4f, 0.4f, buttons);
            p.play(58, 72, 6, buttons);
            p.rect(58.2f, 69, 59.4f, 75, 0.4f, buttons);
        }
        if ((shown & CONTROLS) != 0) {
            int controls = color(p, changed, CONTROLS, p.line);
            // The right column, from the creator's picture down, ending above whatever's at the bottom.
            float bottom = floor - 6;
            float column = 72;
            p.circle(column, bottom - 52, 4, controls);
            p.ring(column, bottom - 52, 4, 0.7f, p.block);
            if ((shown & FOLLOW) != 0) {
                p.circle(column, bottom - 47.6f, 1.9f, color(p, changed, FOLLOW | CONTROLS, p.line));
                p.plus(column, bottom - 47.6f, 2, p.block);
            }
            float at = bottom - 38;
            for (int button = 0; button < 4; button++) {
                if (button == 2 && (shown & SAVE) == 0) continue;
                p.circle(column, at, 2.6f, button == 2 ? color(p, changed, SAVE, controls) : controls);
                at += 9;
            }
            p.ring(column, bottom - 2, 3.2f, 1.2f, controls);
            // The creator's name, the date beside it and two lines of caption.
            float name = bottom - 12;
            p.text(4, name, 18, controls);
            if ((shown & DATE) != 0) p.text(25, name, 12, color(p, changed, DATE, controls));
            p.text(4, name + 5, 52, controls);
            p.text(4, name + 9.6f, 36, controls);
            if ((shown & UNVERIFIED) != 0) {
                int banner = color(p, changed, UNVERIFIED, p.bar);
                p.rect(4, name - 12, 56, name - 4, 2, banner);
                int marks = (changed & UNVERIFIED) != 0 ? p.screen : p.line;
                p.circle(8.5f, name - 8, 1.8f, marks);
                p.text(12.5f, name - 8, 30, marks);
            }
            if ((shown & TAG) != 0) {
                p.rect(4, name - 10, 38, name - 4, 1.6f, color(p, changed, TAG, p.bar));
                p.text(12, name - 7, 22, (changed & TAG) != 0 ? p.screen : p.line);
            }
            if ((shown & SAVING) != 0) {
                float top = name - 26;
                p.rect(18, top, 66, top + 9, 4.5f, p.bar);
                p.rect(23, top + 3.8f, 61, top + 5.2f, 0.7f, p.block);
                p.rect(23, top + 3.8f, 44, top + 5.2f, 0.7f, color(p, changed, SAVING, p.line));
            }
        }
        if ((shown & TAKO) != 0) {
            float center = Phone.tabX(Phone.TAB_COUNT - 1, Phone.TAB_COUNT);
            p.circle(center, TABS - 4.5f, 3.6f, color(p, changed, TAKO, p.line));
            p.circle(center - 1.2f, TABS - 5, 0.7f, p.block);
            p.circle(center + 1.2f, TABS - 5, 0.7f, p.block);
        }
        if ((shown & MORE_TABS) != 0) {
            p.rect(0, TABS, WIDTH, TABS + TAB_BAR, 0, p.bar);
            int more = color(p, changed, MORE_TABS, p.line);
            float middle = TABS + TAB_BAR / 2f;
            for (int slot = 0; slot < Phone.TAB_COUNT; slot++) {
                float center = Phone.tabX(slot, Phone.TAB_COUNT);
                if (slot == 2) {
                    p.rect(center - 4.5f, middle - 2.8f, center + 4.5f, middle + 2.8f, 1.6f, more);
                    p.plus(center, middle, 3, p.bar);
                } else {
                    p.circle(center, middle, 1.8f, slot == 1 ? more : p.line);
                }
            }
        } else if ((shown & FILTERED_TABS) != 0) {
            p.tabBar(3, false, p.line);
        } else {
            p.tabBar();
        }
        if ((shown & BADGES) != 0) {
            int badge = color(p, changed, BADGES, p.line);
            float inbox = Phone.tabX(3, Phone.TAB_COUNT);
            float profile = Phone.tabX(4, Phone.TAB_COUNT);
            p.rect(inbox + 0.8f, TABS + 0.8f, inbox + 7.8f, TABS + 5.4f, 2.3f, badge);
            p.text(inbox + 2.6f, TABS + 3.1f, 3.4f, p.bar);
            p.circle(profile + 2.6f, TABS + 2.4f, 1.6f, badge);
        }
        p.navigationBar();
    }

    /** A switch that hides [part]: shown in the accent while off, gone while on. */
    static void hides(Phone p, boolean on, int part) {
        hides(p, on, part, USUAL);
    }

    /** The same, on a feed showing [base] as well. */
    static void hides(Phone p, boolean on, int part, int base) {
        feed(p, on ? base & ~part : base | part, part);
    }

    /** A switch that adds [part]: gone while off, shown in the accent while on. */
    static void adds(Phone p, boolean on, int part) {
        feed(p, on ? USUAL | part : USUAL & ~part, part);
    }

    // The sketches.

    static void hideFollowButton(Phone p, boolean on) {
        hides(p, on, FOLLOW);
    }

    static void hideSaveButton(Phone p, boolean on) {
        hides(p, on, SAVE);
    }

    static void alwaysShowDate(Phone p, boolean on) {
        adds(p, on, DATE);
    }

    /** The date by the creator's name: [wide] long, then a [zone] long piece after it in the accent. */
    private static void dated(Phone p, float first, float second, float zone, boolean changedFirst,
            boolean changedSecond) {
        feed(p, USUAL, 0);
        float name = TABS - 6 - 12;
        p.text(25, name, first, changedFirst ? p.accent : p.line);
        if (second > 0) p.text(27 + first, name, second, changedSecond ? p.accent : p.line);
        if (zone > 0) p.text(29 + first + second, name, zone, p.accent);
    }

    static void exactTime(Phone p, boolean on) {
        if (on) dated(p, 12, 16, 0, false, true);
        else dated(p, 12, 0, 0, false, false);
    }

    static void timeZone(Phone p, boolean on) {
        dated(p, 12, 16, on ? 6 : 0, false, false);
    }

    static void shortDate(Phone p, boolean on) {
        dated(p, on ? 8 : 14, 14, 0, true, false);
    }

    /** Where the mark in front of a tag's words sits. */
    private static final float TAG_MARK_X = 8;
    private static final float TAG_MARK_Y = TABS - 6 - 12 - 7;

    /** The tag naming a place, with a dot for its pin, then none. */
    static void hidePlaceTag(Phone p, boolean on) {
        hides(p, on, TAG);
        if (!on) p.circle(TAG_MARK_X, TAG_MARK_Y, 1.7f, p.screen);
    }

    /** The tag offering an effect, with a plus in front, then none. */
    static void hideEffectTag(Phone p, boolean on) {
        hides(p, on, TAG);
        if (!on) p.plus(TAG_MARK_X, TAG_MARK_Y, 3.6f, p.screen);
    }

    /** The tag naming a film or a game, with a play mark in front, then none. */
    static void hideTitleTag(Phone p, boolean on) {
        hides(p, on, TAG);
        if (!on) p.play(TAG_MARK_X, TAG_MARK_Y, 3.4f, p.screen);
    }

    static void hideSearchButton(Phone p, boolean on) {
        hides(p, on, SEARCH);
    }

    static void hideBottomSearchBar(Phone p, boolean on) {
        hides(p, on, SEARCH_BAR);
    }

    /** The search bar on its band, then its words alone over the video. */
    static void seeThroughSearchBar(Phone p, boolean on) {
        feed(p, USUAL | SEARCH_BAR, on ? 0 : SEARCH_BAR);
        if (!on) return;
        p.video(TABS - 8, TABS);
        p.magnifier(6, TABS - 4, 0.8f, p.accent);
        p.text(11, TABS - 4, 26, p.accent);
    }

    /** The line growing from the middle of the video's bottom edge, then none. */
    static void hideLoadingLine(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (!on) p.rect(WIDTH / 2f - 24, TABS - 1.4f, WIDTH / 2f + 24, TABS, 0, p.accent);
    }

    /** The dots under a few words of the caption's first line. */
    static void hideCaptionSearchWords(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (on) return;
        for (float x = 20; x < 42; x += 2.4f) p.circle(x, TABS - 11, 0.6f, p.accent);
    }

    /** A third line of the caption, three hashtags long. */
    static void hideCaptionHashtags(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (on) return;
        p.text(4, TABS - 4, 13, p.accent);
        p.text(20, TABS - 4, 10, p.accent);
        p.text(33, TABS - 4, 14, p.accent);
    }

    /** The link on a line of its own under the caption. */
    static void hideCaptionTranslateLink(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (!on) p.text(4, TABS - 4, 24, p.accent);
    }

    /** The small line under the caption that says a video holds AI media, then none. */
    static void hideAiLabel(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (on) return;
        p.circle(5.4f, TABS - 4, 1.4f, p.accent);
        p.text(9, TABS - 4, 32, p.accent);
    }

    static void hideBottomBarLine(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (!on) p.rect(0, TABS - 0.6f, WIDTH, TABS + 0.6f, 0, p.accent);
    }

    /**
     * Videos under the bar: the video running on under the see-through tabs, then stopping at their
     * top, where a solid bar has it, with the tabs still see-through.
     */
    static void videosUnderBar(Phone p, boolean none) {
        float bottom = none ? TABS : HEIGHT - Phone.NAVIGATION;
        p.video(0, bottom);
        p.statusBar(p.line);
        if (none) {
            p.rect(0, TABS - 0.8f, WIDTH, TABS, 0, p.accent);
        } else {
            p.tint(TABS, bottom);
        }
        float middle = TABS + TAB_BAR / 2f;
        for (int slot = 0; slot < Phone.TAB_COUNT; slot++) {
            float center = Phone.tabX(slot, Phone.TAB_COUNT);
            if (slot == Phone.TAB_COUNT / 2) {
                p.rect(center - 4.5f, middle - 2.8f, center + 4.5f, middle + 2.8f, 1.6f, p.line);
                p.plus(center, middle, 3, p.screen);
            } else {
                p.circle(center, middle, 1.8f, p.line);
            }
        }
        p.navigationBar();
    }

    static void hidePlaylistBar(Phone p, boolean on) {
        hides(p, on, PLAYLIST);
    }

    static void hideEventBadge(Phone p, boolean on) {
        hides(p, on, EVENT);
    }

    static void hideFloatingPromotions(Phone p, boolean on) {
        hides(p, on, COIN);
    }

    static void hideUnverifiedNotices(Phone p, boolean on) {
        hides(p, on, UNVERIFIED);
    }

    static void hideCheckYourSources(Phone p, boolean on) {
        hides(p, on, CHECK);
    }

    /** Clear display: the column and the caption go and leave the video. */
    static void clearDisplay(Phone p, boolean on) {
        hides(p, on, CONTROLS);
    }

    /** A recommendation card between videos, then a video in its place. */
    static void hideInsertedCards(Phone p, boolean on) {
        if (on) {
            feed(p, USUAL, 0);
            return;
        }
        p.rect(0, 0, WIDTH, TABS, 0, p.screen);
        p.statusBar(p.line);
        p.rect(8, 30, 76, 120, 5, p.soft);
        p.outline(8, 30, 76, 120, 5, 0.8f, p.accent);
        p.text(24, 40, 36, p.accent);
        for (int person = 0; person < 3; person++) {
            float middle = 54 + person * 20;
            p.circle(18, middle, 5, p.block);
            p.text(26, middle - 2, 22, p.line);
            p.text(26, middle + 2.2f, 16, p.block);
            p.rect(56, middle - 3.5f, 71, middle + 3.5f, 2, p.accent);
        }
        p.tabBar();
        p.navigationBar();
    }

    /** A video behind a warning cover, then the video playing. */
    static void skipContentWarnings(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (on) return;
        p.rect(0, 0, WIDTH, TABS, 0, p.soft);
        p.statusBar(p.line);
        p.ring(WIDTH / 2f, 62, 7, 1.4f, p.accent);
        p.rect(WIDTH / 2f - 0.7f, 58, WIDTH / 2f + 0.7f, 63.5f, 0.6f, p.accent);
        p.circle(WIDTH / 2f, 66, 0.9f, p.accent);
        p.text(22, 78, 40, p.line);
        p.text(28, 83, 28, p.line);
        p.rect(24, 92, 60, 101, 4.5f, p.accent);
        p.text(32, 96.5f, 20, p.screen);
    }

    static void filteredCount(Phone p, boolean on) {
        adds(p, on, COUNT);
    }

    static void downloadProgress(Phone p, boolean on) {
        adds(p, on, SAVING);
    }

    // The progress bar.

    /** The progress bar from [left] to [right], [thick] high with a handle of [knob], on the feed. */
    private static void seekBar(Phone p, float left, float right, float thick, float knob, int color) {
        float middle = TABS - 2;
        p.rect(left, middle - thick / 2f, right, middle + thick / 2f, thick / 2f, p.bar);
        float played = left + (right - left) * 0.4f;
        p.rect(left, middle - thick / 2f, played, middle + thick / 2f, thick / 2f, color);
        if (knob > 0) p.circle(played, middle, knob, color);
    }

    static void showSeekbar(Phone p, boolean on) {
        adds(p, on, SEEK);
    }

    static void seekbarTime(Phone p, boolean on) {
        feed(p, USUAL, 0);
        seekBar(p, 6, on ? 60 : 78, 1.2f, 1.4f, p.line);
        if (on) {
            p.text(63, TABS - 2, 7, p.accent);
            p.text(71.5f, TABS - 2, 7, p.accent);
        }
    }

    /** The time beside the bar's end, then over its right end with the caption moved up. */
    static void seekbarTimePlacement(Phone p, boolean above) {
        feed(p, USUAL, 0);
        if (above) {
            seekBar(p, 6, 78, 1.2f, 1.4f, p.line);
            p.rect(60, TABS - 9, 80, TABS - 4.5f, 2, p.bar);
            p.text(62, TABS - 6.75f, 7, p.accent);
            p.text(70.5f, TABS - 6.75f, 7, p.accent);
        } else {
            seekBar(p, 6, 60, 1.2f, 1.4f, p.line);
            p.text(63, TABS - 2, 7, p.accent);
            p.text(71.5f, TABS - 2, 7, p.accent);
        }
    }

    static void seekbarFullWidth(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (on) seekBar(p, 0, WIDTH, 1.2f, 1.4f, p.accent);
        else seekBar(p, 6, 78, 1.2f, 1.4f, p.line);
    }

    static void seekbarBigHandle(Phone p, boolean on) {
        feed(p, USUAL, 0);
        if (on) seekBar(p, 6, 78, 2, 3, p.accent);
        else seekBar(p, 6, 78, 1.2f, 1.4f, p.line);
    }

    /** Dragging the bar: the handle alone, then a frame of the video over it. */
    static void seekbarThumbnail(Phone p, boolean on) {
        feed(p, NAMES | SEARCH, 0);
        seekBar(p, 6, 78, 2, 2.6f, p.line);
        if (on) {
            float center = 6 + 72 * 0.4f;
            p.rect(center - 12, TABS - 40, center + 12, TABS - 8, 2, p.soft);
            p.outline(center - 12, TABS - 40, center + 12, TABS - 8, 2, 1, p.accent);
        }
    }

    /** A video story with its reply bar, and a line along its bottom with the setting on. */
    static void storySeekbar(Phone p, boolean on) {
        p.video(0, HEIGHT);
        for (int segment = 0; segment < 3; segment++) {
            p.rect(4 + segment * 26, STATUS + 2, 28 + segment * 26, STATUS + 3, 0.5f,
                    segment == 0 ? p.line : p.bar);
        }
        p.circle(9, STATUS + 10, 3.4f, p.line);
        p.text(15, STATUS + 10, 18, p.line);
        p.rect(4, HEIGHT - 26, 66, HEIGHT - 17, 4.5f, p.bar);
        p.circle(74, HEIGHT - 21.5f, 2.6f, p.line);
        if (on) {
            p.rect(0, HEIGHT - 13, WIDTH, HEIGHT - 11.8f, 0.6f, p.soft);
            p.rect(0, HEIGHT - 13, 34, HEIGHT - 11.8f, 0.6f, p.accent);
            p.circle(34, HEIGHT - 12.4f, 1.6f, p.accent);
        }
        p.navigationBar();
    }

    /** A sound's page: its cover, the line along the cover's bottom, and the videos that use it. */
    static void soundSeekbar(Phone p, boolean on) {
        p.statusBar(p.line);
        p.titleBar(STATUS + 6);
        p.rect(4, STATUS + 14, 32, STATUS + 42, 3, p.block);
        p.play(18, STATUS + 28, 7, p.line);
        p.text(36, STATUS + 18, 30, p.line);
        p.text(36, STATUS + 23, 20, p.block);
        p.rect(36, STATUS + 34, 60, STATUS + 41, 3.5f, p.bar);
        if (on) {
            p.rect(4, STATUS + 38.5f, 32, STATUS + 42, 0, p.soft);
            p.rect(4, STATUS + 38.5f, 15, STATUS + 42, 0, p.accent);
            p.text(6, STATUS + 35.5f, 6, p.accent);
            p.text(24, STATUS + 35.5f, 6, p.accent);
        }
        p.grid(STATUS + 48, HEIGHT - Phone.NAVIGATION);
        p.navigationBar();
    }

    /** A wide video cropped to fill the window, then shown whole with room above and below. */
    static void fitVideo(Phone p, boolean on) {
        if (!on) {
            feed(p, USUAL, 0);
            return;
        }
        p.rect(0, 0, WIDTH, TABS, 0, p.screen);
        p.rect(0, 48, WIDTH, 96, 0, p.soft);
        p.outline(0, 48, WIDTH, 96, 0, 1, p.accent);
        p.statusBar(p.line);
        p.text(22, STATUS + 6, 16, p.line);
        p.text(42, STATUS + 6, 14, p.line);
        p.circle(72, 110, 2.6f, p.line);
        p.circle(72, 119, 2.6f, p.line);
        p.text(4, 132, 52, p.line);
        p.tabBar();
        p.navigationBar();
    }

    /** A tall video with all of its black under it, then with half above and half below. */
    static void centerTallVideos(Phone p, boolean on) {
        float gap = 16;
        float top = STATUS + (on ? gap / 2 : 0);
        float bottom = TABS - (on ? gap / 2 : gap);
        p.rect(0, 0, WIDTH, TABS, 0, p.screen);
        p.rect(0, top, WIDTH, bottom, 0, p.soft);
        if (on) {
            p.outline(0, top, WIDTH, bottom, 0, 1, p.accent);
        } else {
            p.outline(0, bottom, WIDTH, TABS, 0, 1, p.accent);
        }
        p.play(WIDTH / 2f, (top + bottom) / 2, 7, p.line);
        p.statusBar(p.line);
        p.circle(72, 94, 2.6f, p.line);
        p.circle(72, 103, 2.6f, p.line);
        p.text(4, bottom - 10, 52, p.line);
        p.tabBar();
        p.navigationBar();
    }

    /** A tall video grown past both sides of the screen, then whole from the top edge with its black under it. */
    static void keepWholePicture(Phone p, boolean on) {
        float bottom = on ? TABS - 16 : TABS;
        p.rect(0, 0, WIDTH, TABS, 0, p.screen);
        p.rect(0, 0, WIDTH, bottom, 0, p.soft);
        if (on) {
            p.outline(0, 0, WIDTH, bottom, 0, 1, p.accent);
        } else {
            p.rect(0, 0, 3, TABS, 0, p.accent);
            p.rect(WIDTH - 3, 0, WIDTH, TABS, 0, p.accent);
        }
        p.play(WIDTH / 2f, bottom / 2, on ? 7 : 8, p.line);
        p.statusBar(p.line);
        p.circle(72, 94, 2.6f, p.line);
        p.circle(72, 103, 2.6f, p.line);
        p.text(6, bottom - 10, 50, p.line);
        p.tabBar();
        p.navigationBar();
    }

    /** A landscape video in the middle of its black bars, then lower than where it was. */
    static void shiftWideVideos(Phone p, boolean on) {
        wideVideo(p, on ? 65 : 57);
        if (on) p.outline(0, 57, WIDTH, 87, 0, 1, p.accent);
    }

    /** The same video over black bars, then over a dim copy of itself. */
    static void wideVideoBackdrop(Phone p, boolean on) {
        wideVideo(p, 57);
        if (on) {
            p.tint(0, 57);
            p.tint(87, TABS);
        }
    }

    /** The bars around a wide video lit from its edges, weaker further out. */
    static void ambientLight(Phone p, boolean on) {
        wideVideo(p, 57);
        if (!on) return;
        for (float reach : new float[]{10, 22, 36}) {
            p.tint(57 - reach, 57);
            p.tint(87, 87 + reach);
        }
    }

    /** Who liked the video, as a line above the creator's name. */
    static void likedBy(Phone p, boolean on) {
        feed(p, on ? USUAL | TAG : USUAL, TAG);
    }

    /** The video under see-through bars, then blurred at both ends, strongest at the edge. */
    static void fadingBlur(Phone p, boolean on) {
        p.video(0, TABS + TAB_BAR);
        if (on) {
            for (float reach : new float[]{5, 10, 16}) {
                p.tint(0, STATUS + reach);
                p.tint(TABS - reach, TABS + TAB_BAR);
            }
        }
        p.statusBar(p.line);
        p.text(22, STATUS + 6, 16, p.line);
        p.text(42, STATUS + 6, 14, p.line);
        p.circle(72, 110, 2.6f, p.line);
        p.circle(72, 119, 2.6f, p.line);
        p.text(4, TABS - 6, 40, p.line);
        for (int slot = 0; slot < TAB_COUNT; slot++) {
            p.circle(WIDTH * (slot + 0.5f) / TAB_COUNT, TABS + TAB_BAR / 2f, 1.6f, p.line);
        }
        p.navigationBar();
    }

    private static void wideVideo(Phone p, float top) {
        p.rect(0, 0, WIDTH, TABS, 0, p.screen);
        p.rect(0, top, WIDTH, top + 30, 0, p.soft);
        p.play(WIDTH / 2f, top + 15, 7, p.line);
        p.statusBar(p.line);
        p.text(22, STATUS + 6, 16, p.line);
        p.text(42, STATUS + 6, 14, p.line);
        p.circle(72, 110, 2.6f, p.line);
        p.circle(72, 119, 2.6f, p.line);
        p.text(4, 132, 52, p.line);
        p.tabBar();
        p.navigationBar();
    }

    /** The four buttons down the right, solid, then as rings with the video showing through. */
    static void outlineButtons(Phone p, boolean on) {
        feed(p, USUAL, 0);
        for (int button = 0; button < 4; button++) {
            float middle = TABS - 44 + button * 9;
            p.circle(72, middle, 3.2f, on ? p.block : p.accent);
            if (on) p.ring(72, middle, 3.2f, 1, p.accent);
        }
    }

    static void fillVideo(Phone p, boolean on) {
        if (on) {
            feed(p, USUAL, 0);
            p.tint(TABS - 7, TABS);
        } else {
            feed(p, USUAL | STRIP, STRIP);
        }
    }

    /** Holding a video: the speed in a pill, then a bubble stepping through the speed menu. */
    static void holdSpeedSlide(Phone p, boolean on) {
        feed(p, CONTROLS, 0);
        if (on) {
            p.rect(14, 26, 70, 36, 5, p.soft);
            for (int speed = 0; speed < 5; speed++) {
                p.circle(22 + speed * 10, 31, speed == 2 ? 2.4f : 1.4f, speed == 2 ? p.accent : p.line);
            }
        } else {
            p.rect(30, 26, 54, 36, 5, p.bar);
            p.text(36, 31, 12, p.line);
        }
    }

    /** The video's panel of actions, with TikTok's Auto scroll among them, then without it. */
    static void hideAutoScroll(Phone p, boolean on) {
        feed(p, USUAL, 0);
        p.dim(0, HEIGHT);
        p.sheet(100, HEIGHT, 6, p.bar);
        p.handle(104, p.line);
        int tiles = on ? 3 : 4;
        for (int tile = 0; tile < tiles; tile++) {
            float center = 12 + tile * 20;
            boolean auto = !on && tile == 2;
            p.rect(center - 7, 112, center + 7, 126, 3, auto ? p.accent : p.block);
            p.text(center - 6, 131, 12, auto ? p.accent : p.line);
        }
        p.text(6, 142, 40, p.line);
        p.text(6, 150, 30, p.line);
        p.navigationBar();
    }

    static void pausedFindSong(Phone p, boolean on) {
        paused(p, on, WIDTH / 2f - 21);
    }

    static void pausedTranslate(Phone p, boolean on) {
        paused(p, on, WIDTH / 2f + 21);
    }

    /** A paused video's play icon, with a button and its name [on] one side of it. */
    private static void paused(Phone p, boolean on, float center) {
        feed(p, USUAL, 0);
        p.play(WIDTH / 2f, 76, 14, p.line);
        if (!on) return;
        p.circle(center, 76, 6, p.accent);
        p.text(center - 6, 86, 12, p.accent);
    }
}
