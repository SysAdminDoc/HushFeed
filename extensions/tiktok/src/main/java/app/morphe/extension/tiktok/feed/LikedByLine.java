/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.app.AlertDialog;
import android.content.Context;
import android.text.BidiFormatter;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.inbox.VideoLikes;
import app.morphe.extension.tiktok.navigation.ProfileTabWatchHistory;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * "Liked by Anna, Ben and 3 more" above the creator's name (#879), on a video you posted or
 * reposted whose likes {@link VideoLikes} kept. A tap lists everyone kept, and a name there opens
 * that profile.
 *
 * <p>The line is a row of its own in TikTok's info column, right above the creator's, so it moves
 * with its video and goes with the rest in Clear display. TikTok binds the creator's row for each
 * video, neighbours included, which is when the line is written: it's there before the video
 * scrolls in, and a row reused for another video drops it.
 */
public final class LikedByLine {
    private static final String HOOK_FAMILY = "liked by line";
    private static final String DIALOG = "video_likes_list";
    /** Room above and under the text, so there's something to tap. */
    private static final float PADDING_DP = 4f;

    static final class Line extends TextView {
        final FeedTextStyle.Band band = new FeedTextStyle.Band();

        Line(Context context) {
            super(context);
        }
    }

    /** Each creator's row, by the view TikTok binds it into, with the ID of the video it shows. */
    private static final Map<View, String> ROWS = new WeakHashMap<>();
    private static final Set<Line> LINES = Collections.newSetFromMap(new WeakHashMap<>());

    private static int nameViewId;
    private static int postTimeViewId;

    private LikedByLine() {
    }

    /** Lets a test name the row's views, which the app's own resources would otherwise. */
    static void setIds(int name, int postTime) {
        nameViewId = name;
        postTimeViewId = postTime;
    }

    /** Called as TikTok binds a creator's row, with the row's component and its VideoItemParams. */
    public static void onRowBound(Object row, Object params) {
        try {
            HookStatus.bound(HOOK_FAMILY, "creator's row");
            // With the switch off, only a row that still has a line has anything to do.
            if (!VideoLikes.wanted() && LINES.isEmpty()) return;
            Object view = Reflect.property(row, "getContainerView", "containerView");
            if (!(view instanceof View)) return;
            String video = Reflect.string(Reflect.property(params, "getAweme", "aweme"), "getAid", "aid");
            ROWS.put((View) view, video);
            show((View) view, video);
        } catch (Throwable failure) {
            HookStatus.threw(HOOK_FAMILY, "creator's row", failure);
            Logger.printException(() -> "Could not show who liked a video", failure);
        }
    }

    /** New names were kept, or all of them forgotten: the rows already bound say so right away. */
    public static void refresh() {
        for (View view : new ArrayList<>(ROWS.keySet())) {
            try {
                if (view != null) show(view, ROWS.get(view));
            } catch (RuntimeException failure) {
                Logger.printException(() -> "Could not refresh who liked a video", failure);
            }
        }
    }

    private static void show(View view, @Nullable String video) {
        Context context = view.getContext();
        if (nameViewId == 0 || postTimeViewId == 0) {
            nameViewId = context.getResources().getIdentifier("title", "id", context.getPackageName());
            postTimeViewId = context.getResources().getIdentifier("tv_post_time", "id", context.getPackageName());
        }
        View name = view.findViewById(nameViewId), postTime = view.findViewById(postTimeViewId);
        if (!(name instanceof TextView) || !(postTime instanceof TextView)) return;
        VideoLikes.Likes likes = VideoLikes.wanted() ? VideoLikes.of(context, video) : null;
        View row = CaptionLine.rowOf((TextView) name, (TextView) postTime, null);
        if (row == null) {
            // TikTok can bind a row before it's in its column.
            if (likes != null && !view.isAttachedToWindow()) {
                view.post(() -> {
                    if (video.equals(ROWS.get(view))) show(view, video);
                });
            }
            return;
        }
        LinearLayout column = (LinearLayout) row.getParent();
        int at = column.indexOfChild(row);
        View above = at == 0 ? null : column.getChildAt(at - 1);
        Line line = above instanceof Line ? (Line) above : null;
        if (likes == null) {
            if (line != null) line.setVisibility(View.GONE);
            return;
        }
        if (line == null) {
            line = new Line(context);
            line.setSingleLine(true);
            line.setEllipsize(TextUtils.TruncateAt.END);
            line.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            int padding = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, PADDING_DP,
                    context.getResources().getDisplayMetrics()));
            line.setPadding(0, padding, 0, padding);
            column.addView(line, at, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LINES.add(line);
        }
        style(line, (TextView) name, (TextView) postTime);
        line.setText(text(context, likes));
        line.setOnClickListener(tapped -> list(tapped.getContext(), likes));
        line.setVisibility(View.VISIBLE);
    }

    /** In the post time's size and the name's color and shadow, so it reads as part of the row. */
    private static void style(Line line, TextView name, TextView postTime) {
        line.setTextSize(TypedValue.COMPLEX_UNIT_PX, postTime.getTextSize());
        line.setTypeface(postTime.getTypeface());
        line.setTextColor(name.getCurrentTextColor());
        line.setShadowLayer(name.getShadowRadius(), name.getShadowDx(), name.getShadowDy(), name.getShadowColor());
        line.band.apply(line);
    }

    static String text(Context context, VideoLikes.Likes likes) {
        BidiFormatter names = BidiFormatter.getInstance();
        String first = names.unicodeWrap(likes.people.get(0).name);
        if (likes.people.size() == 1) {
            return likes.count == 1 ? L10n.f(context, "Liked by %1$s", first)
                    : L10n.f(context, "Liked by %1$s and %2$d more", first, likes.count - 1);
        }
        String second = names.unicodeWrap(likes.people.get(1).name);
        return likes.count == 2 ? L10n.f(context, "Liked by %1$s and %2$s", first, second)
                : L10n.f(context, "Liked by %1$s, %2$s and %3$d more", first, second, likes.count - 2);
    }

    /** Everyone kept for the video, newest first. */
    private static void list(Context context, VideoLikes.Likes likes) {
        if (SettingsUi.dialogOpen(DIALOG, context)) return;
        List<String> rows = new ArrayList<>();
        for (VideoLikes.Person person : likes.people) {
            String at = person.handle == null ? null : "@" + person.handle;
            rows.add(at == null || at.equals(person.name) ? person.name : person.name + " (" + at + ")");
        }
        int unnamed = likes.count - likes.people.size();
        if (unnamed > 0) rows.add(L10n.f(context, "People TikTok didn't name: %1$d", unnamed));
        SettingsUi.syncDarkMode(context);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(L10n.t(context, "Liked by"))
                .setItems(rows.toArray(new String[0]), (ignored, which) -> {
                    if (which < likes.people.size()) open(context, likes.people.get(which).uid);
                })
                .setNegativeButton(L10n.t(context, "Close"), null)
                .show();
        SettingsUi.dialogOpened(DIALOG, context, dialog);
        SettingsUi.styleStandardAlertDialog(dialog);
    }

    private static void open(Context context, String uid) {
        try {
            ProfileTabWatchHistory.openRoute(context, "aweme://user/profile/" + uid);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            HookStatus.threw(HOOK_FAMILY, "open profile", failure);
            Logger.printException(() -> "Could not open the profile of someone who liked a video", failure);
            Utils.showToastShort(L10n.t("Couldn't open that profile. Try again."));
        }
    }
}
