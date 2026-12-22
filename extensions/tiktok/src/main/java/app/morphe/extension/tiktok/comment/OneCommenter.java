/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.BidiFormatter;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import java.lang.ref.WeakReference;

/**
 * Only comments by @name (#763): the open comment section narrowed to one account, from the menu
 * a long press on one of its comments opens.
 *
 * <p>The rows are hidden the way the comment search hides them ({@link CommentSearch}), so
 * TikTok's own list is never touched and Show all comments brings every row straight back. The
 * bar above the list says who it is narrowed to, counts what has loaded and is the way out.
 *
 * <p>Hiding rows can leave the list shorter than the screen, and then nothing scrolls and TikTok
 * never loads the next page, so the bar carries a Load more button ({@link CommentListScreen}).
 */
public final class OneCommenter {
    static final String FAMILY = "one person's comments";
    static final String BAR_TAG = "one_commenter_bar";
    static final String NAME_TAG = "one_commenter_name";
    static final String COUNT_TAG = "one_commenter_count";
    static final String MORE_TAG = "one_commenter_more";
    static final String CLOSE_TAG = "one_commenter_close";

    /** Who the open comment section is narrowed to, or null. */
    private static volatile Shown shown;

    private OneCommenter() {}

    /** Whether the comment menu offers it. */
    static boolean offered() {
        return SettingsStatus.commentToolsEnabled && Settings.FIND_COMMENTER.get();
    }

    /** Whether the open comment section is narrowed to this account. */
    static boolean showing(String uid) {
        Shown now = shown;
        return now != null && now.uid.equals(uid);
    }

    /** Whether a comment stays on screen, which every comment does while nobody is picked. */
    static boolean keeps(Object comment) {
        Shown now = shown;
        return now == null || now.uid.equals(CommentMenuBlock.uidOf(comment));
    }

    /**
     * Narrows the comment section {@code comment} is in to the account that wrote it. False when
     * its list isn't on screen, or has nowhere above it for the bar that undoes this.
     */
    static boolean show(Object comment, String uid, String name) {
        if (uid == null || !offered()) return false;
        clear();
        ViewGroup list = CommentSearch.listShowing(comment);
        View anchor = CommentSearch.anchorAbove(list);
        if (anchor == null) return false;
        // Back on a sheet that was under another, whose rows nothing has bound since.
        CommentSearch.openList(list);
        Shown next = new Shown(uid, postOf(comment), list, bar(list, name));
        LinearLayout column = (LinearLayout) anchor.getParent();
        column.addView(next.bar, column.indexOfChild(anchor));
        list.addOnAttachStateChangeListener(next);
        shown = next;
        CommentSearch.narrowShownRows();
        HookStatus.bound(FAMILY, "narrowed");
        return true;
    }

    /** Every comment is back. */
    static void clear() {
        Shown last = shown;
        if (last == null) return;
        shown = null;
        last.leave(false);
        CommentSearch.narrowShownRows();
    }

    /** Another video's comments in the same list are a different comment section. */
    static void onCellBound(Object comment) {
        Shown now = shown;
        if (now == null || now.post == null) return;
        String post = postOf(comment);
        if (post != null && !post.equals(now.post)) end(now);
    }

    /** The search moved to another list, so the narrowed one is no longer the open one. */
    static void onListChanged(ViewGroup list) {
        Shown now = shown;
        if (now != null && now.list.get() != list) end(now);
    }

    /** TikTok moved the panel this list is in on to another video's comments. */
    static void onListReused(ViewGroup list) {
        Shown now = shown;
        if (now != null && now.list.get() == list) end(now);
    }

    /** The comment section is gone. */
    private static void end(Shown last) {
        if (shown != last) return;
        shown = null;
        last.leave(true);
    }

    /** How many of the comments loaded so far are theirs. */
    static void updateCount(int found) {
        Shown now = shown;
        if (now == null) return;
        TextView count = now.bar.findViewWithTag(COUNT_TAG);
        SettingsUi.setTextIfChanged(count,
                L10n.quantity(count.getContext(), found, "1 result so far", "%1$d results so far"));
    }

    /** Whether the bar over this list has the Load more button, which the search box leaves to it. */
    static boolean narrows(ViewGroup list) {
        Shown now = shown;
        return now != null && list != null && now.list.get() == list;
    }

    static void refreshMore() {
        Shown now = shown;
        if (now == null) return;
        CommentListScreen.showMore(now.bar.findViewWithTag(MORE_TAG), now.list.get(), true);
    }

    // ---- the bar ----------------------------------------------------------------------

    /** Who is shown and how many comments of theirs have loaded, Load more, and the X. */
    private static LinearLayout bar(ViewGroup list, String name) {
        Context context = list.getContext();
        boolean dark = SettingsUi.isDarkContext(context);
        int gap = SettingsUi.dp(context, 12);
        LinearLayout bar = new LinearLayout(context);
        bar.setTag(BAR_TAG);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(gap, 0, 0, 0);
        GradientDrawable card = new GradientDrawable();
        card.setColor(SettingsUi.surfaceOn(dark));
        card.setCornerRadius(SettingsUi.dp(context, SettingsUi.RADIUS_FIELD));
        card.setStroke(Math.max(1, SettingsUi.dp(context, 1)), SettingsUi.borderOn(dark));
        bar.setBackground(card);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int side = SettingsUi.dp(context, 16);
        place.setMargins(side, SettingsUi.dp(context, 8), side, SettingsUi.dp(context, 8));
        bar.setLayoutParams(place);

        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(0, SettingsUi.dp(context, 6), 0, SettingsUi.dp(context, 6));
        TextView title = new TextView(context);
        title.setTag(NAME_TAG);
        title.setText(label(context, name));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, SettingsUi.TEXT_BODY_SMALL);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setTextColor(SettingsUi.textPrimaryOn(dark));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        TextView count = SettingsUi.resultCount(context, COUNT_TAG);
        count.setTextColor(SettingsUi.textSecondaryOn(dark));
        words.addView(title);
        words.addView(count);
        bar.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int touch = SettingsUi.dp(context, 48);
        bar.addView(CommentListScreen.moreButton(context, dark, MORE_TAG, list));

        ImageView close = new ImageView(context);
        close.setTag(CLOSE_TAG);
        close.setImageDrawable(new SettingsUi.ClearGlyphDrawable(context, SettingsUi.textSecondaryOn(dark)));
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setContentDescription(L10n.t(context, "Show all comments"));
        close.setClickable(true);
        close.setFocusable(true);
        close.setOnClickListener(view -> clear());
        bar.addView(close, new LinearLayout.LayoutParams(touch, touch));
        return bar;
    }

    /** The menu row and the bar say the same thing. */
    static String label(Context context, String name) {
        return L10n.f(context, "Only comments by %1$s", BidiFormatter.getInstance().unicodeWrap(name));
    }

    /** The video a comment is on, or null. */
    static String postOf(Object comment) {
        String id = Reflect.string(comment, "getAwemeId", "awemeId");
        return id == null || id.isEmpty() ? null : id;
    }

    /** One narrowed comment section: whose comments, in which list, under which bar. */
    private static final class Shown implements View.OnAttachStateChangeListener {
        final String uid;
        final String post;
        final WeakReference<ViewGroup> list;
        final LinearLayout bar;

        Shown(String uid, String post, ViewGroup list, LinearLayout bar) {
            this.uid = uid;
            this.post = post;
            this.list = new WeakReference<>(list);
            this.bar = bar;
        }

        /** Takes the bar away. During a detach that waits, since the parent is walking its children. */
        void leave(boolean later) {
            ViewGroup from = list.get();
            if (from != null) from.removeOnAttachStateChangeListener(this);
            Runnable away = () -> {
                if (bar.getParent() instanceof ViewGroup) ((ViewGroup) bar.getParent()).removeView(bar);
            };
            if (later) new Handler(Looper.getMainLooper()).post(away);
            else away.run();
        }

        @Override public void onViewAttachedToWindow(View view) {}

        @Override public void onViewDetachedFromWindow(View view) {
            end(this);
        }
    }
}
