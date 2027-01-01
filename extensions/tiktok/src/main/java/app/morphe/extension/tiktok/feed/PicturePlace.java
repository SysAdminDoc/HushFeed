/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.tiktok.interaction.VideoFit;

/**
 * Keeps a picture too short to fill the screen where TikTok puts it over a solid bar (#771).
 *
 * <p>TikTok lays a feed cell out as a column: a blank at the top, the picture's space, a blank at
 * the bottom. Under a 9:16 video the blanks are the status bar's height and nothing. Around a square,
 * a 4:5 or a wide one both are as tall as the tabs at the top (S22, 48.3.3: 238 px each in a cell
 * of 2136), so the picture sits midway between the tabs and the bar. See-through bottom bar took the
 * lower blank away and gave the cell the bar's rows too, and the picture dropped by half of both.
 * Moved back up with a translation it came loose from what the layout places: the still shown while
 * a video loads, the stickers over it, and TikTok's own copy of the translation, which it wrote
 * back after the comments closed so that the move counted twice.
 *
 * <p>So such a cell keeps its blanks, and the rows the bar gave it become padding under the column.
 * TikTok lays everything out as it does over a solid bar, and nothing is moved. The stickers sit in
 * a second column beside the first, with the same blanks, and get the same padding. As the bar is
 * put away (#766) the padding goes with it, and the picture comes down to the middle of the screen.
 *
 * <p>A picture that fills the screen, or is grown to ({@link SeeThroughStatusBar#fill}), gets the
 * whole cell as before. With Videos under the bar on Only shorter stay or None (#582) none is
 * grown, so a picture shorter than its cell keeps its place too, clear of a floating pill. Nor is
 * one grown for a solid bar being put away: that made a 9:16 video a seventh larger in one frame
 * (#795), so it comes down with the bar like a short one.
 *
 * <p>Keep the whole picture (#876) asks for a tall one at its own size from the top edge on. Its
 * column loses the blank over it and is padded under it by the same rows, so its space is as tall as
 * TikTok made it and starts that much higher, with the still and the stickers where TikTok puts them.
 *
 * <p>A photo post holds no video to measure, and its blanks are the 9:16 ones whatever its photos
 * are. TikTok puts each photo in the middle of a frame at the top of its page, and makes the frame
 * a share of the page's height that it works out once, as the photo comes in, from the page as it
 * is then: down to the caption for a photo it shows whole. So the page has to have TikTok's height
 * before that, and gets the bar's rows only once a photo is in that covers all of it.
 *
 * <p>With the comments open TikTok draws the picture smaller and moves it up over the sheet. Read as
 * the picture's own offset, that move took the padding away, the space changed its height, and TikTok
 * answers a new height by putting the picture back in the middle of it: small, and behind the sheet
 * (#791). So a cell keeps whatever it has until its picture is back at the size it rests at.
 */
final class PicturePlace {
    /** A picture within this many px of its space's height fills it. */
    private static final int FILLS_SLACK_PX = 2;
    /** Columns whose picture keeps TikTok's place. */
    private static final Set<View> KEPT = Collections.newSetFromMap(new WeakHashMap<>());
    /** Columns this padded, with the padding TikTok had under them. */
    private static final Map<View, Integer> PADDED = new WeakHashMap<>();
    /** How far TikTok had moved each column's picture when it was last placed. */
    private static final Map<View, Float> RESTS = new WeakHashMap<>();

    /** One overlay pass's say on the bars around the video. */
    static final class Bars {
        /** Whether the blank over each picture goes, for a hidden or see-through status bar. */
        boolean topGoes;
        /** Whether the blank under each picture goes, for a bar that's see-through or put away. */
        boolean bottomGoes;
        /** Whether a picture that nearly fills the cell is grown to. */
        boolean fills;
        /** Whether a picture that nearly fills the cell goes up to the top edge at its own size instead (#876). */
        boolean whole;
        /** Whether the bar is see-through, so the picture ran on under it before it was ever put away. */
        boolean clear;
        /** Whether only videos that fill the screen go under the bars (#582), or none (#793). */
        boolean onlyFull;
        /** The top of the bar the video used to stop at, in the window, or infinity without one. */
        float floor = Float.POSITIVE_INFINITY;
        /** The top of what covers the video at the bottom, a floating pill over the bar included, or infinity. */
        float cover = Float.POSITIVE_INFINITY;
        /** The bottom of the tabs at the top, for a picture Fit the video to the screen shows whole. */
        float tabs;
        /** The feed cell's id, so a cell still sliding in is placed for where it settles; 0 for none. */
        int cellId;
        /** The id of the column that holds the stickers, or 0. */
        int stickersId;
        /** The id of the pager a photo post slides its photos in, or 0. */
        int photosId;
        /** The strips under the pager this app hid. */
        List<View> strips = Collections.emptyList();
    }

    private PicturePlace() {
    }

    /** Forgets every cell placed so far, for the tests. */
    static void resetForTests() {
        KEPT.clear();
        PADDED.clear();
        RESTS.clear();
    }

    /** Whether {@code player} is in a cell whose picture keeps TikTok's place, so it isn't grown. */
    static boolean keeps(View player) {
        if (KEPT.isEmpty()) return false;
        ViewParent space = player.getParent();
        return space != null && space.getParent() instanceof View && KEPT.contains((View) space.getParent());
    }

    /** Whether a column still carries padding this wrote, so a pass has to come by to put it back. */
    static boolean holdsAny() {
        return !PADDED.isEmpty();
    }

    /**
     * One overlay pass over the cells in the window of {@code root}: hides the blanks around a
     * picture that takes the whole cell, and keeps them, over the bar's rows, around one that
     * doesn't. A column that changed is laid out again right here, so its picture is never drawn
     * in the wrong place first.
     */
    static void apply(View root, Bars bars, List<View> tops, List<View> bottoms, List<View> players) {
        List<View> columns = new ArrayList<>();
        for (View blank : tops) addColumn(columns, blank);
        for (View blank : bottoms) addColumn(columns, blank);
        for (View column : columns) {
            place((LinearLayout) column, bars, childIn(column, tops), childIn(column, bottoms),
                    playerIn(column, players));
        }
        if (PADDED.isEmpty()) return;
        boolean wanted = bars.topGoes || bars.bottomGoes;
        for (View padded : new ArrayList<>(PADDED.keySet())) {
            if (columns.contains(padded) || isStickers(padded, columns, bars.stickersId)) continue;
            // A cell the pager keeps aside is placed again as it comes back.
            if (padded.isAttachedToWindow() ? padded.getRootView() == root.getRootView() : !wanted) {
                KEPT.remove(padded);
                pad(padded, 0);
            }
        }
    }

    private static void addColumn(List<View> columns, View blank) {
        if (!(blank.getParent() instanceof LinearLayout)) return;
        View column = (View) blank.getParent();
        if (!columns.contains(column)) columns.add(column);
    }

    /** Whether {@code blank} is one kept around a picture, so the switch that hides the others leaves it. */
    static boolean keepsBlank(View blank) {
        return !KEPT.isEmpty() && blank.getParent() instanceof View && KEPT.contains((View) blank.getParent());
    }

    private static void place(LinearLayout column, Bars bars, @Nullable View top, @Nullable View bottom,
                              @Nullable View player) {
        if (shrunk(player) || movedOverComments(column, player)) return;
        View picture = pictureIn(player);
        if (picture == null) RESTS.remove(column);
        else if (!GlassSheets.commentsOver(player)) RESTS.put(column, moved(picture, player));
        int lift = bars.whole && bars.topGoes ? lift(column, bars, top, bottom, player) : -1;
        boolean keep = lift < 0 && (bars.topGoes || bars.bottomGoes) && keep(column, bars, top, bottom, player);
        // With the status bar only hidden, a tall picture has had its rows all along. They stay its
        // own as the bar is put away.
        boolean opened = keep && bars.topGoes && !bars.fills && !bars.whole && !between(column, rows(top));
        if (keep && !opened) KEPT.add(column);
        else KEPT.remove(column);
        int under = lift >= 0 ? lift
                : keep ? under(column, bars, opened ? 0 : rows(top), opened ? 0 : rows(bottom), player) : 0;
        boolean changed = hide(top, bars.topGoes && (!keep || opened))
                | hide(bottom, bars.bottomGoes && (!keep || opened)) | pad(column, under);
        if (changed) layOutAgain(column);
        View stickers = stickersBeside(column, bars.stickersId);
        // The blank over the stickers stays, so around a picture at the top edge their column gives
        // up its rows as well, or they'd sit half of it lower than the picture.
        int beside = lift >= 0 && stickers != null ? lift + blankOver(stickers) : under;
        if (stickers != null && pad(stickers, beside)) layOutAgain(stickers);
    }

    /**
     * How many rows go under a tall picture so it starts at the top edge at its own size, or -1 for
     * one that isn't: a picture TikTok keeps between the tabs and the bar, a wide one in a tall
     * view, and a photo post. What TikTok moved the picture up by is room it still needs. Before the
     * video has a view of its own it's the blank's rows and the bar's, which put the still there.
     */
    private static int lift(LinearLayout column, Bars bars, @Nullable View top, @Nullable View bottom,
                            @Nullable View player) {
        int height = column.getHeight();
        View picture = pictureIn(player);
        if (height <= 0 || picture == null || between(column, rows(top))
                || bars.photosId != 0 && player.findViewById(bars.photosId) != null) return -1;
        int tall = tall(picture, player);
        if (tall <= 0) return rows(top) + under(column, bars, 0, 0, player);
        int spare = height - (bars.bottomGoes ? 0 : rows(bottom)) - tall;
        if (tall < picture.getHeight() || spare <= 0) return -1;
        float up = 2f * Math.max(0f, -moved(picture, player));
        // A player as tall as its space says nothing about its picture, so it's left a little shorter.
        if (picture == player) up = Math.max(up, FILLS_SLACK_PX + 1f);
        return Math.max(0, (int) Math.ceil(spare - up));
    }

    /** Whether TikTok has the picture in {@code player} drawn small, over its comments. */
    private static boolean shrunk(@Nullable View player) {
        View picture = pictureIn(player);
        return picture != null && (SeeThroughStatusBar.shrunk(picture)
                || picture != player && SeeThroughStatusBar.shrunk(player));
    }

    /**
     * Whether TikTok has the picture in {@code player} moved up over its comments. One that's short
     * enough for the room above the sheet goes up without being drawn any smaller. A cell first
     * placed with its comments already open has no rest to go by, so one moved up at all counts.
     */
    private static boolean movedOverComments(View column, @Nullable View player) {
        Float rest = RESTS.get(column);
        View picture = pictureIn(player);
        return picture != null && moved(picture, player) < (rest != null ? rest : 0f) - 1f
                && GlassSheets.commentsOver(player);
    }

    /**
     * Whether the picture in {@code column} is one TikTok's own place is kept for: it's shorter
     * than the cell and isn't grown to fill it. Judged by the space it would have with the blanks
     * gone, never by the one it has now, or keeping the blanks would answer for keeping them.
     *
     * <p>Before a video's own view is there the blanks tell: TikTok makes the upper one taller than
     * the status bar only for a picture it keeps between the tabs and the bar. They tell for a
     * photo too, and with only the status bar hidden, where nothing is grown.
     */
    private static boolean keep(LinearLayout column, Bars bars, @Nullable View top, @Nullable View bottom,
                                @Nullable View player) {
        int height = column.getHeight();
        if (height <= 0) return KEPT.contains(column);
        int over = rows(top);
        int below = rows(bottom);
        boolean between = between(column, over);
        View picture = pictureIn(player);
        int tall = tall(picture, player);
        if (tall <= 0) return (between || photosKeep(player, bars.photosId)) && !VideoFit.fillsScreen();
        if (!bars.fills && !bars.whole && !bars.bottomGoes) return between;
        int most = height - (bars.topGoes ? 0 : over) - (bars.bottomGoes ? 0 : below);
        if (tall + FILLS_SLACK_PX >= most) return false;
        View space = (View) player.getParent();
        if (VideoFit.fitsWhole()) {
            // As tall as its space with room beside it, it takes the larger one too once that's
            // there. One TikTok moved to the edge of its space isn't: read as that, it had its
            // blank taken and given back on every pass, and shook by half of it (#794).
            if (picture.getWidth() + FILLS_SLACK_PX < space.getWidth()) return false;
        } else if (VideoFit.fillsScreen()) {
            // Grown to the larger space once that's there. Stretch, blend and Keep the middle take
            // a video only into a space near its own shape, so one grown between its blanks may be
            // left alone in the whole cell: judged by the space it has now, its blanks were taken
            // and given back on every pass, and it changed size each time (#821).
            if (VideoFit.growsInto(picture, space.getWidth(), most)) return false;
            tall = VideoFit.ownHeight(picture, tall);
            if (tall + FILLS_SLACK_PX >= space.getHeight()) return false;
        } else if (bars.fills && !bars.onlyFull
                && SeeThroughStatusBar.coverScale(most, picture, picture == player) > 1f) {
            return false;
        }
        return tall + FILLS_SLACK_PX < height - over - below;
    }

    /**
     * Whether {@code player} holds a photo post that keeps TikTok's page: until a photo that covers
     * its page is in, and for good with one that doesn't, since the pages share one height.
     */
    private static boolean photosKeep(@Nullable View player, int photosId) {
        if (player == null || photosId == 0) return false;
        View pager = player.findViewById(photosId);
        if (!(pager instanceof ViewGroup)) return false;
        boolean covered = false;
        for (int i = 0; i < ((ViewGroup) pager).getChildCount(); i++) {
            View page = ((ViewGroup) pager).getChildAt(i);
            ImageView photo = photoIn(page);
            if (photo == null) continue;
            int frame = ((View) photo.getParent()).getHeight();
            if (frame <= 0 || page.getHeight() <= 0) continue;
            if (frame + FILLS_SLACK_PX < page.getHeight()) return true;
            covered |= photo.getScaleType() == ImageView.ScaleType.CENTER_CROP;
        }
        return !covered;
    }

    /** The photo of {@code page}: the picture in the frame laid straight into it. */
    @Nullable
    private static ImageView photoIn(View page) {
        if (!(page instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) page).getChildCount(); i++) {
            View frame = ((ViewGroup) page).getChildAt(i);
            if (!(frame instanceof FrameLayout) || ((ViewGroup) frame).getChildCount() == 0) continue;
            View first = ((ViewGroup) frame).getChildAt(0);
            if (first instanceof ImageView) return (ImageView) first;
        }
        return null;
    }

    /** Whether TikTok keeps the picture between the tabs at the top and the bar, by the blank {@code over} it. */
    private static boolean between(View column, int over) {
        return over > SeeThroughStatusBar.statusBarHeight(column) + FILLS_SLACK_PX;
    }

    /**
     * How many rows {@code column} is padded by: what the bar's rows gave its cell, as far as the
     * bar still stands over them. A picture stays inside its space, and over a see-through bar one
     * that Fit the video to the screen shows whole never goes up under the tabs at the top.
     *
     * <p>TikTok moves most 9:16 pictures to the top of the space it reckons them to have, by half
     * the rows left over: 70.5 px over a solid bar, and 91.5 in a cell that also runs on under the
     * gesture bar (S22, 48.3.3). So a picture moved further than the padded space has room for is
     * one at its edge, and the padding is less by the rest.
     */
    private static int under(LinearLayout column, Bars bars, int over, int below, @Nullable View player) {
        float at = settledTop(column, bars.cellId);
        float end = at + column.getHeight();
        float gained = VideoUnderGestureBar.reachOver(column);
        float strip = 0f;
        for (View view : bars.strips) strip = Math.max(strip, VideoOverlayHider.roomReached(view, column));
        float under = Math.max(0f, Math.min(gained + strip, end - bars.floor));
        if (bars.onlyFull) under = Math.max(under, end - bars.cover - below);
        View picture = pictureIn(player);
        int tall = tall(picture, player);
        // The rows go by TikTok's own size for it: one grown into the space they leave would take
        // them away bit by bit (#821).
        if (tall > 0 && VideoFit.fillsScreen()) tall = VideoFit.ownHeight(picture, tall);
        if (tall > 0) {
            int spare = column.getHeight() - over - below - tall;
            float moved = moved(picture, player);
            float room = Math.max(0f, (spare - under) / 2f);
            under += 2f * (moved - Math.max(-room, Math.min(room, moved)));
            if (bars.clear && VideoFit.fitsWhole()) under = Math.min(under, spare + 2f * (at + over + moved - bars.tabs));
            under = Math.min(under, spare - Math.max(2f * Math.abs(moved), FILLS_SLACK_PX + 1f));
        }
        return Math.max(0, Math.round(under));
    }

    /** The rows TikTok gives a blank, there or hidden here; 0 for one it took away itself. */
    private static int rows(@Nullable View blank) {
        if (blank == null || blank.getVisibility() == View.GONE && !VideoOverlayHider.hidesHere(blank)) return 0;
        ViewGroup.LayoutParams params = blank.getLayoutParams();
        if (params != null && params.height >= 0) return params.height;
        return blank.getVisibility() == View.GONE ? 0 : blank.getHeight();
    }

    /** The video's own view in {@code player}, or the player itself when it is the picture. */
    @Nullable
    private static View pictureIn(@Nullable View player) {
        if (!(player instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) player;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (SeeThroughStatusBar.isSurface(group.getChildAt(i))) return group.getChildAt(i);
        }
        return player;
    }

    /** How tall the picture is, or 0 while nothing says: a player with no video in it is as tall as its space. */
    private static int tall(@Nullable View picture, @Nullable View player) {
        if (picture == null || picture.getWidth() <= 0) return 0;
        int tall = SeeThroughStatusBar.pictureHeight(picture);
        if (picture == player && player.getParent() instanceof View
                && tall + FILLS_SLACK_PX >= ((View) player.getParent()).getHeight()) return 0;
        return tall;
    }

    /** How far TikTok moved the picture from where the layout puts it. */
    private static float moved(View picture, View player) {
        return picture.getTranslationY() + (picture == player ? 0f : player.getTranslationY());
    }

    private static boolean hide(@Nullable View blank, boolean hidden) {
        if (blank == null) return false;
        int before = blank.getVisibility();
        VideoOverlayHider.setHidden(blank, hidden);
        return blank.getVisibility() != before;
    }

    /** Pads {@code column} by {@code under} over TikTok's own padding, and answers whether that changed it. */
    private static boolean pad(View column, int under) {
        Integer own = PADDED.get(column);
        if (own == null) {
            if (under == 0) return false;
            own = column.getPaddingBottom();
            PADDED.put(column, own);
        }
        if (under == 0) PADDED.remove(column);
        if (column.getPaddingBottom() == own + under) return false;
        column.setPadding(column.getPaddingLeft(), column.getPaddingTop(), column.getPaddingRight(), own + under);
        return true;
    }

    /** Measures and lays {@code column} out again inside the bounds it has. */
    private static void layOutAgain(View column) {
        if (!column.isAttachedToWindow() || column.getWidth() <= 0 || column.getHeight() <= 0) return;
        if (column.isInLayout()) {
            column.requestLayout();
            return;
        }
        column.forceLayout();
        column.measure(View.MeasureSpec.makeMeasureSpec(column.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(column.getHeight(), View.MeasureSpec.EXACTLY));
        column.layout(column.getLeft(), column.getTop(), column.getRight(), column.getBottom());
        column.invalidate();
    }

    @Nullable
    private static View childIn(View column, List<View> views) {
        for (View view : views) {
            if (view.getParent() == column) return view;
        }
        return null;
    }

    /** The player in {@code column}: a child of the space between its blanks. */
    @Nullable
    private static View playerIn(View column, List<View> players) {
        for (View player : players) {
            ViewParent space = player.getParent();
            if (space instanceof View && space.getParent() == column) return player;
        }
        return null;
    }

    @Nullable
    private static View stickersBeside(View column, int stickersId) {
        if (stickersId == 0 || !(column.getParent() instanceof ViewGroup)) return null;
        ViewGroup cell = (ViewGroup) column.getParent();
        for (int i = 0; i < cell.getChildCount(); i++) {
            if (cell.getChildAt(i).getId() == stickersId) return cell.getChildAt(i);
        }
        return null;
    }

    /** The rows of the blank at the top of {@code stickers}, or 0 when its first view is something else. */
    private static int blankOver(View stickers) {
        View first = stickers instanceof ViewGroup ? ((ViewGroup) stickers).getChildAt(0) : null;
        return first instanceof ViewGroup ? 0 : rows(first);
    }

    private static boolean isStickers(View view, List<View> columns, int stickersId) {
        if (stickersId == 0 || view.getId() != stickersId) return false;
        for (View column : columns) {
            if (column.getParent() != null && column.getParent() == view.getParent()) return true;
        }
        return false;
    }

    /** The top of {@code view} in its window once the feed cell ({@code cellId}) it's in has settled in its pager. */
    private static float settledTop(View view, int cellId) {
        float top = SeeThroughBottomBar.topInWindow(view);
        if (cellId == 0) return top;
        for (View at = view; ; ) {
            ViewParent parent = at.getParent();
            if (!(parent instanceof View)) return top;
            if (at.getId() == cellId) {
                View pager = (View) parent;
                return top - (at.getTop() + at.getTranslationY() - pager.getScrollY() - pager.getPaddingTop());
            }
            at = (View) parent;
        }
    }
}
