/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * A photo post in {@link FeedCellTree}'s cell as 48.3.3 lays one out on the S22, read off a view
 * tree: the player holds a pager and no video, and each page a frame at its top with the photo in
 * the middle of it. TikTok makes the frame a share of the page's height, which it works out once,
 * from the page as it is when the photo comes in: down to the caption for a photo shown whole
 * (1485 of 2061 px), all of it for one cropped to the page.
 */
final class FeedPhotoPost {
    static final String PAGER_NAME = "48.3.3:srx";
    static final int PAGER_ID = 0x7f0a5b5e;
    /** What a photo shown whole leaves under its frame for the caption. */
    private static final int CAPTION = 576;

    private final FeedCellTree feed;
    private final Page[] pages;

    FeedPhotoPost(FeedCellTree feed, int count) {
        this.feed = feed;
        FrameLayout pager = new FrameLayout(feed.activity);
        pager.setId(PAGER_ID);
        pages = new Page[count];
        for (int i = 0; i < count; i++) {
            pages[i] = new Page(feed.activity);
            pages[i].setTranslationX(i * FeedCellTree.WIDTH);
            pager.addView(pages[i], match());
        }
        feed.player.removeAllViews();
        feed.player.addView(pager, match());
        feed.blanks(FeedCellTree.STATUS, 0);
        feed.layOut();
    }

    /** The photo of page {@code at} comes in, {@code height} px tall at the width of the screen. */
    ImageView load(int at, int height) {
        Page page = pages[at];
        boolean crop = height * 9 >= FeedCellTree.WIDTH * 16;
        page.share = crop ? 1f : (page.getHeight() - CAPTION) / (float) page.getHeight();
        page.photo.setScaleType(crop ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
        page.photo.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                crop ? ViewGroup.LayoutParams.MATCH_PARENT : height, Gravity.CENTER));
        feed.layOut();
        return page.photo;
    }

    int pageHeight() {
        return pages[0].getHeight();
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static final class Page extends FrameLayout {
        final ImageView photo;
        private final FrameLayout frame;
        float share = 1f;

        Page(Context context) {
            super(context);
            addView(new View(context), match());
            frame = new FrameLayout(context);
            photo = new ImageView(context);
            frame.addView(photo, match());
            addView(frame, new LayoutParams(LayoutParams.MATCH_PARENT, 0));
        }

        @Override
        protected void onMeasure(int width, int height) {
            frame.getLayoutParams().height = Math.round(share * MeasureSpec.getSize(height));
            super.onMeasure(width, height);
        }
    }
}
