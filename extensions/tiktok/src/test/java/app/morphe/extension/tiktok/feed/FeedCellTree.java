/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * TikTok's feed as 48.3.3 lays it out on the S22, read off a view tree: the pager's column with a
 * strip under it, the bar over the strip, and a cell of two columns side by side. In the first a
 * blank, the video's space and a blank; in the second the same for the stickers over the picture.
 * The blanks are as tall as the tabs at the top around a picture that doesn't fill the screen, and
 * the status bar's height and nothing around a 9:16 one.
 */
final class FeedCellTree {
    static final int CELL_ID = 0x7f0a0311, PLAYER_ID = 0x7f0a6f5e, COVER_ID = 0x7f0a606c;
    static final int BAR_ID = 0x7f0a0c32, STRIP_ID = 0x7f0a0c33, PAGER_ID = 0x7f0a0c34;
    static final int TOP_ID = 0x7f0a0c35, BOTTOM_ID = 0x7f0a0c36, STICKERS_ID = 0x7f0a0c37;
    static final int WIDTH = 1080, HEIGHT = 2274, BAR = 138, BAR_TOP = HEIGHT - BAR;
    /** The blank over and under a short picture, and the one over a 9:16 one (24 dp, the status bar's). */
    static final int BLANK = 238, STATUS = 72;

    private static final String[] NAMES = {"view_rootview", "player_view", "cover", "viewpager_container",
            "48.4.2:qn7", "48.4.2:f3x", "48.4.2:g9i", "48.4.2:g93", "video_sticker_container_area",
            FeedPhotoPost.PAGER_NAME};
    private static final int[] IDS = {CELL_ID, PLAYER_ID, COVER_ID, PAGER_ID, BAR_ID, STRIP_ID, TOP_ID, BOTTOM_ID,
            STICKERS_ID, FeedPhotoPost.PAGER_ID};

    final Activity activity;
    final FrameLayout root;
    final LinearLayout pager;
    final FrameLayout cell;
    final LinearLayout column;
    final LinearLayout stickers;
    final View top;
    final View bottom;
    final FrameLayout space;
    final FrameLayout player;
    final View cover;
    /** What a creator put on the picture, laid over it by the second column. */
    final View sticker;
    final View strip;
    final View bar;
    private final View stickersTop;
    private final View stickersBottom;
    /** The view the video plays in. */
    View surface;
    /** The screen this one is laid out for. */
    private final int width;
    private final int height;

    static void resolve() {
        for (int i = 0; i < NAMES.length; i++) VideoOverlayHider.resolveForTests(NAMES[i], IDS[i]);
    }

    static void forget() {
        for (String name : NAMES) VideoOverlayHider.resolveForTests(name, 0);
    }

    FeedCellTree(Activity activity) {
        this(activity, WIDTH, HEIGHT, BAR);
    }

    FeedCellTree(Activity activity, int width, int height, int barHeight) {
        this.activity = activity;
        this.width = width;
        this.height = height;
        root = new FrameLayout(activity);
        pager = column(activity, PAGER_ID);
        cell = new FrameLayout(activity);
        cell.setId(CELL_ID);
        column = column(activity, View.NO_ID);
        top = blank(column, TOP_ID);
        space = space(column);
        player = new FrameLayout(activity);
        player.setId(PLAYER_ID);
        space.addView(player, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout wrapper = new FrameLayout(activity);
        cover = new View(activity);
        cover.setId(COVER_ID);
        wrapper.addView(cover);
        space.addView(wrapper);
        bottom = blank(column, BOTTOM_ID);
        cell.addView(column, fill());
        stickers = column(activity, STICKERS_ID);
        stickersTop = blank(stickers, View.NO_ID);
        FrameLayout over = space(stickers);
        sticker = new View(activity);
        over.addView(sticker);
        stickersBottom = blank(stickers, View.NO_ID);
        cell.addView(stickers, fill());
        pager.addView(cell, new LinearLayout.LayoutParams(width, 0, 1f));
        strip = new View(activity);
        strip.setId(STRIP_ID);
        pager.addView(strip, new LinearLayout.LayoutParams(width, barHeight));
        root.addView(pager, new FrameLayout.LayoutParams(width, height));
        bar = new FrameLayout(activity);
        bar.setId(BAR_ID);
        bar.setBackgroundColor(android.graphics.Color.BLACK);
        root.addView(bar, new FrameLayout.LayoutParams(width, barHeight, Gravity.BOTTOM));
        activity.setContentView(root, new ViewGroup.LayoutParams(width, height));
    }

    private static LinearLayout column(Activity activity, int id) {
        LinearLayout column = new LinearLayout(activity);
        column.setId(id);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    /** Just the video's column around {@code player}, with a short picture's blanks, for a test with a page of its own. */
    static LinearLayout videoColumn(Activity activity, View player) {
        return videoColumn(activity, player, BLANK, BLANK);
    }

    static LinearLayout videoColumn(Activity activity, View player, int above, int below) {
        LinearLayout column = column(activity, View.NO_ID);
        height(blank(column, TOP_ID), above);
        space(column).addView(player, fill());
        height(blank(column, BOTTOM_ID), below);
        return column;
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static View blank(LinearLayout column, int id) {
        View blank = new View(column.getContext());
        blank.setId(id);
        blank.setVisibility(View.INVISIBLE);
        column.addView(blank, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        return blank;
    }

    private static FrameLayout space(LinearLayout column) {
        FrameLayout space = new FrameLayout(column.getContext());
        column.addView(space, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return space;
    }

    /** A picture that doesn't fill the screen, between the tabs at the top and the bar. */
    void playShort(int width, int height) {
        play(new SurfaceView(activity), width, height, BLANK, BLANK);
    }

    /** One TikTok gives the whole cell under the status bar. */
    void playFull(int width, int height) {
        play(new SurfaceView(activity), width, height, STATUS, 0);
    }

    /** TikTok sizes the video's view, the still and the stickers' frame to the picture, and centers each in its space. */
    void play(View video, int width, int height, int above, int below) {
        if (surface != null) player.removeView(surface);
        surface = video;
        player.addView(surface, new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
        blanks(above, below);
        cover.setLayoutParams(new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
        sticker.setLayoutParams(new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
        layOut();
    }

    /** TikTok writes the blanks' heights alone, never whether they're there. */
    void blanks(int above, int below) {
        height(top, above);
        height(stickersTop, above);
        height(bottom, below);
        height(stickersBottom, below);
    }

    private static void height(View view, int height) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        params.height = height;
        view.setLayoutParams(params);
    }

    void layOut() {
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
    }

    /** The pass runs on each layout in the app; here by hand, until what it asked for is laid out. */
    void settle() {
        for (int i = 0; i < 3; i++) {
            VideoOverlayHider.applyTo(activity);
            layOut();
        }
    }

    /** Where the middle of {@code view} is in the frame, moves included. */
    float middle(View view) {
        return SeeThroughBottomBar.topInWindow(view) - SeeThroughBottomBar.topInWindow(root) + view.getHeight() / 2f;
    }

    /** Where the bottom of the video's own view is drawn in the frame, its growth included. */
    float drawnBottom() {
        float top = SeeThroughBottomBar.topInWindow(surface) - SeeThroughBottomBar.topInWindow(root);
        return top + surface.getPivotY() + (surface.getHeight() - surface.getPivotY()) * surface.getScaleY();
    }

    float drawnTop() {
        float top = SeeThroughBottomBar.topInWindow(surface) - SeeThroughBottomBar.topInWindow(root);
        return top + surface.getPivotY() * (1f - surface.getScaleY());
    }

    /** Whether everything is back where TikTok has it. */
    boolean asTikTokHasIt() {
        for (View view : new View[] {surface, cover, player, sticker}) {
            if (view.getScaleX() != 1f || view.getScaleY() != 1f) return false;
        }
        for (View blank : new View[] {top, bottom, stickersTop, stickersBottom}) {
            if (blank.getVisibility() != View.INVISIBLE) return false;
        }
        return column.getPaddingBottom() == 0 && stickers.getPaddingBottom() == 0;
    }
}
