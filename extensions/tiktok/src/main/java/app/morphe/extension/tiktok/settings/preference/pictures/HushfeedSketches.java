/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * The sketch style follows HushGram's settings pictures (SysAdminDoc/HushGram), by way of HushPine.
 */
package app.morphe.extension.tiktok.settings.preference.pictures;

import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.HEIGHT;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.NAVIGATION;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.STATUS;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.TABS;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.TAB_COUNT;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.TAB_BAR;
import static app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone.WIDTH;

import app.morphe.extension.tiktok.settings.preference.pictures.PicturePair.Phone;

/**
 * Sketches for Hushfeed's own rows on the Feed tabs and Feed screen pages, which HushPine hides:
 * the bottom bar's names, height, badges and Tako bubble, the tab names over the feed, and the
 * Full screen button under a wide video.
 */
final class HushfeedSketches {
    private HushfeedSketches() {
    }

    /**
     * TikTok's bottom tab bar [tall] units tall, sitting on the navigation bar, in [surface], with
     * each tab's name under its icon in [names] when [named]. The video runs down to its top.
     */
    private static void tabs(Phone p, float tall, boolean named, int names, int surface) {
        float top = HEIGHT - NAVIGATION - tall;
        // The feed drew its bar at the usual height: the video runs on down to a shorter one.
        if (top > TABS) p.video(TABS, top);
        p.rect(0, top, WIDTH, HEIGHT - NAVIGATION, 0, surface);
        float middle = top + tall / 2f - (named ? 1.8f : 0);
        for (int slot = 0; slot < TAB_COUNT; slot++) {
            float center = Phone.tabX(slot, TAB_COUNT);
            if (slot == TAB_COUNT / 2) {
                p.rect(center - 4.5f, middle - 2.8f, center + 4.5f, middle + 2.8f, 1.6f, p.line);
                p.plus(center, middle, 3, surface);
            } else {
                p.circle(center, middle, 1.8f, p.line);
                if (named) p.text(center - 3.5f, middle + 4.4f, 7, names);
            }
        }
    }

    static void hideBottomTabLabels(Phone p, boolean on) {
        FeedSketches.feed(p, FeedSketches.USUAL, 0);
        tabs(p, TAB_BAR, !on, p.accent, p.bar);
    }

    /** From the shortest bar to the tallest, the bar a changed surface in both. */
    static void bottomBarHeight(Phone p, boolean taller) {
        FeedSketches.feed(p, FeedSketches.USUAL, 0);
        tabs(p, taller ? TAB_BAR + 6 : TAB_BAR - 4, false, p.line, p.soft);
    }

    /** The tabs, then the arrow alone in the corner with the buttons and caption in their place. */
    static void collapseBottomBar(Phone p, boolean on) {
        float floor = on ? HEIGHT - NAVIGATION : TABS;
        p.video(0, floor);
        p.statusBar(p.line);
        // The buttons stop over the arrow.
        float last = floor - (on ? TAB_BAR + 3 : 6);
        for (int button = 0; button < 4; button++) {
            p.circle(72, last - button * 9, 2.6f, p.line);
        }
        p.text(4, floor - 16, 18, p.line);
        p.text(4, floor - 11, 50, p.line);
        p.text(4, floor - 6.4f, 34, p.line);
        if (!on) p.tabBar();
        p.navigationBar();
        if (on) p.up(77, floor - TAB_BAR / 2f, 5, p.accent);
    }

    /**
     * The bottom bar with nothing in its second spot yet, and where that spot's middle is down the
     * screen. The tab a switch puts there goes on top in the accent.
     */
    private static float emptySecondSpot(Phone p, int parts) {
        FeedSketches.feed(p, parts, 0);
        tabs(p, TAB_BAR, false, p.line, p.bar);
        float middle = TABS + TAB_BAR / 2f;
        float center = Phone.tabX(1, TAB_COUNT);
        p.rect(center - 3, middle - 3, center + 3, middle + 3, 0, p.bar);
        return middle;
    }

    /** Friends, as TikTok ships the second spot: a head over its shoulders. */
    private static void friendsTab(Phone p, float middle) {
        float center = Phone.tabX(1, TAB_COUNT);
        p.circle(center, middle - 1.7f, 1.6f, p.accent);
        p.rect(center - 2.8f, middle + 0.5f, center + 2.8f, middle + 3.2f, 1.3f, p.accent);
    }

    /** Discover's compass: a ring with its needle's hub. */
    private static void discoverTab(Phone p, float middle) {
        float center = Phone.tabX(1, TAB_COUNT);
        p.ring(center, middle, 3.4f, 0.9f, p.accent);
        p.circle(center, middle, 1.1f, p.accent);
    }

    static void discoverInBottomBar(Phone p, boolean on) {
        float middle = emptySecondSpot(p, FeedSketches.USUAL);
        if (on) discoverTab(p, middle);
        else friendsTab(p, middle);
    }

    /** Friends goes from the bar to the row along the top, and Discover takes its spot. */
    static void friendsInTopTabs(Phone p, boolean on) {
        float middle = emptySecondSpot(p, FeedSketches.USUAL);
        if (!on) {
            friendsTab(p, middle);
            return;
        }
        discoverTab(p, middle);
        p.text(8, STATUS + 6, 10, p.accent);
    }

    /** Community goes the other way: from the row along the top to the bar, a grid with a magnifier. */
    static void communityInBottomBar(Phone p, boolean on) {
        float middle = emptySecondSpot(p, FeedSketches.USUAL);
        if (!on) {
            p.circle(Phone.tabX(1, TAB_COUNT), middle, 1.8f, p.line);
            p.text(8, STATUS + 6, 10, p.accent);
            return;
        }
        float center = Phone.tabX(1, TAB_COUNT);
        p.rect(center - 3.2f, middle - 3.2f, center - 0.4f, middle - 0.4f, 0.6f, p.accent);
        p.rect(center + 0.4f, middle - 3.2f, center + 3.2f, middle - 0.4f, 0.6f, p.accent);
        p.rect(center - 3.2f, middle + 0.4f, center - 0.4f, middle + 3.2f, 0.6f, p.accent);
        p.magnifier(center + 1.7f, middle + 1.7f, 0.6f, p.accent);
    }

    /** A shopping bag where Friends was. */
    static void shopInBottomBar(Phone p, boolean on) {
        float middle = emptySecondSpot(p, FeedSketches.USUAL);
        if (!on) {
            friendsTab(p, middle);
            return;
        }
        float center = Phone.tabX(1, TAB_COUNT);
        p.ring(center, middle - 1.3f, 2, 0.8f, p.accent);
        p.rect(center - 3, middle - 1.3f, center + 3, middle + 3.3f, 0.9f, p.accent);
    }

    static void hideTabBadges(Phone p, boolean on) {
        FeedSketches.hides(p, on, FeedSketches.BADGES);
    }

    static void hideTakoBubble(Phone p, boolean on) {
        FeedSketches.hides(p, on, FeedSketches.TAKO);
    }

    static void hideFeedTabNames(Phone p, boolean on) {
        FeedSketches.hides(p, on, FeedSketches.NAMES);
    }

    /** The menu over a held Home tab, its rows a mark and a name, and the tab pressed under it. */
    static void tabHoldMenu(Phone p, boolean on) {
        FeedSketches.feed(p, FeedSketches.USUAL, 0);
        tabs(p, TAB_BAR, false, p.line, p.bar);
        if (!on) return;
        float bottom = HEIGHT - NAVIGATION - TAB_BAR - 2.5f;
        float left = 3.5f;
        p.rect(left, bottom - 33, left + 42, bottom, 3, p.accent);
        for (int row = 0; row < 3; row++) {
            float middle = bottom - 27.5f + row * 11;
            p.circle(left + 6.5f, middle, 2.2f, p.screen);
            p.text(left + 12, middle, 22, p.screen);
        }
    }

    /**
     * A wide video in the feed, black above and below it, with TikTok's Full screen pill under it
     * in the accent while it shows.
     */
    static void hideFullscreenButton(Phone p, boolean on) {
        p.rect(0, 0, WIDTH, TABS, 0, p.screen);
        p.statusBar(p.line);
        float top = 46;
        float bottom = top + WIDTH * 9 / 16f;
        p.video(top, bottom);
        p.play(WIDTH / 2f, (top + bottom) / 2f, 6, p.line);
        if (!on) {
            float pill = bottom + 5;
            p.rect(WIDTH / 2f - 15, pill, WIDTH / 2f + 15, pill + 8, 4, p.accent);
            p.outline(WIDTH / 2f - 11, pill + 2.4f, WIDTH / 2f - 7, pill + 5.6f, 0.6f, 0.6f, p.screen);
            p.text(WIDTH / 2f - 4, pill + 4, 16, p.screen);
        }
        // The right column and the caption, as on any video.
        for (int button = 0; button < 4; button++) p.circle(72, 104 + button * 9, 2.6f, p.line);
        p.text(4, TABS - 16, 18, p.line);
        p.text(4, TABS - 11, 50, p.line);
        p.text(4, TABS - 6.4f, 34, p.line);
        p.tabBar();
        p.navigationBar();
        p.text(WIDTH / 2f - 6, STATUS + 6, 12, p.line);
    }
}
