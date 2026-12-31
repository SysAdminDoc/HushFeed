/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorOverlay;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import app.morphe.extension.tiktok.blockauthor.OverlayGlyphDrawable;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

/**
 * Find song and Translate on either side of TikTok's play icon while a video is paused (#765).
 *
 * <p>TikTok's play button hands its icon over each time a pause shows it. The buttons sit in the
 * activity's own content rather than in the video's cell, follow the icon while it's up, and leave
 * with it. The space between them is empty, so a tap on the icon still plays the video.
 *
 * <p>Under them go the words TikTok suggests searching for on that video (#784), the ones its strip
 * below videos holds, for people who hide that strip and still want the words now and then.
 */
public final class PausedVideoButtons {
    static final String FAMILY = "paused video buttons";
    /** One button with its label. Both are this wide, so the pair stays centered on the icon. */
    private static final int CELL_DP = 76;
    /** The space on each side of the play icon. */
    private static final int ICON_MARGIN_DP = 12;
    /** Where TikTok's strip below videos finds its words. */
    private static final String FEED_STRIP = "feed_bar";
    /** The widest the suggested words get before they end in three dots. */
    private static final int WORDS_DP = 240;

    private static WeakReference<Row> showing = new WeakReference<>(null);

    private PausedVideoButtons() {
    }

    /** From MainActivity's onCreate, so the picture crop screen can be told from the others. */
    public static void install(Activity activity) {
        try {
            CropTranslateButton.follow(activity);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not watch for the crop screen", failure);
        }
    }

    /** TikTok is about to fade {@code icon}, the play icon, in over a video it has just paused. */
    public static void shown(View icon) {
        try {
            boolean song = Settings.PAUSED_FIND_SONG.get();
            boolean translate = Settings.PAUSED_TRANSLATE.get();
            String words = Settings.PAUSED_SEARCH_WORDS.get() ? suggested(GestureActions.onScreenAweme()) : null;
            HookStatus.bound(FAMILY, song || translate || words != null ? "play icon shown" : "off");
            if (icon == null || !song && !translate && words == null) return;
            Activity activity = activityOf(icon);
            ViewGroup content = activity == null ? null : activity.findViewById(android.R.id.content);
            if (content == null || inPictureInPicture(activity)) return;

            Row old = showing.get();
            if (old != null) old.leave();
            Row row = new Row(activity, icon, song, translate);
            // TOP and LEFT, never START: the row is placed by its distance from the left edge.
            content.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
            if (words != null) row.suggest(content, words);
            showing = new WeakReference<>(row);
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not show the paused video's buttons", failure);
        }
    }

    /**
     * The words TikTok suggests searching for on a video: the first of its strip's own, or of any
     * other place it suggests them, like above the comments. Null when it suggests none.
     */
    static String suggested(Object aweme) {
        Object list = Reflect.property(aweme, "getCommentSuggestWordList", "commentSuggestWordList");
        Object places = Reflect.property(list, "getSuggestWords", "suggestWords");
        if (!(places instanceof List<?>)) return null;
        String other = null;
        for (Object place : (List<?>) places) {
            Object words = Reflect.property(place, "getWords", "words");
            if (!(words instanceof List<?>) || ((List<?>) words).isEmpty()) continue;
            String first = Reflect.string(((List<?>) words).get(0), "getWord", "word");
            if (first == null || first.trim().isEmpty()) continue;
            if (FEED_STRIP.equals(Reflect.string(place, "getScene", "scene"))) return first.trim();
            if (other == null) other = first.trim();
        }
        return other;
    }

    /** TikTok's own search page with the words typed in, inside the app being used. */
    private static void search(Activity activity, String words) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(BioMentions.SEARCH_URL + Uri.encode(words)))
                    .setPackage(activity.getPackageName()));
            HookStatus.bound(FAMILY, "suggested search opened");
        } catch (RuntimeException failure) {
            HookStatus.threw(FAMILY, "suggested search", failure);
            Logger.printException(() -> "Could not open the suggested search", failure);
        }
    }

    private static Activity activityOf(View view) {
        Context context = view.getContext();
        while (context instanceof ContextWrapper wrapper) {
            if (context instanceof Activity activity) return activity;
            context = wrapper.getBaseContext();
        }
        return Utils.getVisibleActivity();
    }

    private static boolean inPictureInPicture(Activity activity) {
        return Build.VERSION.SDK_INT >= 24 && activity.isInPictureInPictureMode();
    }

    /** The two buttons and the gap the play icon shows through. */
    static final class Row extends LinearLayout implements ViewTreeObserver.OnPreDrawListener {
        private final Activity activity;
        private final WeakReference<View> icon;
        private final int[] at = new int[2];
        private final int[] contentAt = new int[2];
        private ViewTreeObserver watched;
        private boolean leaving;
        /** The suggested search under the buttons, a view of its own so they stay where they are. */
        private TextView words;

        Row(Activity activity, View icon, boolean song, boolean translate) {
            super(activity);
            this.activity = activity;
            this.icon = new WeakReference<>(icon);
            setOrientation(HORIZONTAL);
            View songButton = button(activity, L10n.t(activity, "Find song"), OverlayGlyphDrawable.Shape.NOTE,
                    () -> SongLookup.start(GestureActions.onScreenAweme(), activity));
            View translateButton = button(activity, L10n.t(activity, "Translate"), OverlayGlyphDrawable.Shape.TRANSLATE,
                    () -> PictureTranslate.pausedPost(activity, this.icon.get()));
            // A switched off button keeps its place, or the other one would slide over the icon.
            if (!song) songButton.setVisibility(INVISIBLE);
            if (!translate) translateButton.setVisibility(INVISIBLE);
            addView(songButton);
            int gap = Math.max(icon.getWidth(), icon.getLayoutParams() == null ? 0 : icon.getLayoutParams().width)
                    + 2 * SettingsUi.dp(activity, ICON_MARGIN_DP);
            addView(new View(activity), new LayoutParams(gap, 1));
            addView(translateButton);
            setAlpha(0f);
            animate().alpha(1f).setDuration(150);
        }

        void suggest(ViewGroup content, String suggestion) {
            words = new TextView(activity);
            words.setText(L10n.t(activity, "Search") + " · " + suggestion);
            words.setTextColor(SettingsUi.OVERLAY_TEXT);
            words.setTextSize(14);
            words.setSingleLine(true);
            words.setEllipsize(TextUtils.TruncateAt.END);
            words.setMaxWidth(SettingsUi.dp(activity, WORDS_DP));
            words.setMinHeight(SettingsUi.dp(activity, 48));
            words.setGravity(Gravity.CENTER);
            int side = SettingsUi.dp(activity, 16), edge = SettingsUi.dp(activity, 6);
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(SettingsUi.dp(activity, 18));
            pill.setColor(SettingsUi.OVERLAY_SCRIM);
            // The pill is 36dp tall inside a 48dp touch target.
            words.setBackground(new InsetDrawable(pill, 0, edge, 0, edge));
            words.setPadding(side, 0, side, 0);
            SettingsUi.markAsButton(words);
            words.setOnClickListener(view -> {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                search(activity, suggestion);
            });
            words.setAlpha(0f);
            words.animate().alpha(1f).setDuration(150);
            content.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            watched = getViewTreeObserver();
            watched.addOnPreDrawListener(this);
        }

        @Override protected void onDetachedFromWindow() {
            // The observer taken on attach is merged into the window's own and dies with it.
            if (watched != null && watched.isAlive()) watched.removeOnPreDrawListener(this);
            getViewTreeObserver().removeOnPreDrawListener(this);
            watched = null;
            super.onDetachedFromWindow();
        }

        @Override public boolean onPreDraw() {
            if (leaving) return true;
            View icon = this.icon.get();
            ViewGroup content = getParent() instanceof ViewGroup parent ? parent : null;
            // Hide the pause icon leaves it VISIBLE at no alpha, so only its visibility is read.
            if (content == null || icon == null || !icon.isAttachedToWindow() || !icon.isShown()
                    || inPictureInPicture(activity)) {
                leave();
                return true;
            }
            icon.getLocationInWindow(at);
            content.getLocationInWindow(contentAt);
            // The icon shrinks into place around its middle, and its corner already counts that.
            float middleX = at[0] - contentAt[0] + icon.getWidth() * icon.getScaleX() / 2f;
            float middleY = at[1] - contentAt[1] + icon.getHeight() * icon.getScaleY() / 2f;
            if (middleX < 0 || middleY < 0 || middleX > content.getWidth() || middleY > content.getHeight()) {
                // Swiped away: the next video plays, and coming back plays this one.
                leave();
                return true;
            }
            int visibility = FeedVisibility.isCommentSheetVisible(activity) ? INVISIBLE : VISIBLE;
            if (getVisibility() != visibility) setVisibility(visibility);
            // On the icon's middle, not the row's: the labels hang below the round buttons.
            setTranslationX(middleX - getWidth() / 2f - getLeft());
            setTranslationY(middleY - buttonSize(activity) / 2f - getTop());
            if (words != null) {
                if (words.getVisibility() != visibility) words.setVisibility(visibility);
                words.setTranslationX(middleX - words.getWidth() / 2f - words.getLeft());
                words.setTranslationY(getTop() + getTranslationY() + getHeight()
                        + SettingsUi.dp(activity, ICON_MARGIN_DP) - words.getTop());
            }
            return true;
        }

        /** Out of sight at once, and out of the tree after the frame being drawn. */
        void leave() {
            if (leaving) return;
            leaving = true;
            setVisibility(INVISIBLE);
            if (words != null) words.setVisibility(INVISIBLE);
            if (!post(this::detach)) detach();
        }

        private void detach() {
            if (getParent() instanceof ViewGroup parent) parent.removeView(this);
            if (words != null && words.getParent() instanceof ViewGroup parent) parent.removeView(words);
        }
    }

    static int buttonSize(Context context) {
        return SettingsUi.dp(context, BlockAuthorOverlay.buttonSizeDp());
    }

    /** A round button with its translated name under it. The whole cell takes the tap. */
    private static View button(Activity activity, String name, OverlayGlyphDrawable.Shape shape, Runnable action) {
        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setLayoutParams(new LinearLayout.LayoutParams(SettingsUi.dp(activity, CELL_DP),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        View chip = new View(activity);
        chip.setBackground(chip(activity, shape));
        // The cell is what's pressed; the chip shows it.
        chip.setDuplicateParentStateEnabled(true);
        int size = buttonSize(activity);
        cell.addView(chip, new LinearLayout.LayoutParams(size, size));

        TextView label = new TextView(activity);
        label.setText(name);
        label.setTextColor(SettingsUi.OVERLAY_TEXT);
        label.setTextSize(12);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        // A shadow alone left white names next to unreadable over a white picture.
        GradientDrawable band = new GradientDrawable();
        band.setCornerRadius(SettingsUi.dp(activity, SettingsUi.RADIUS_CONTROL));
        band.setColor(SettingsUi.OVERLAY_SCRIM);
        label.setBackground(band);
        int side = SettingsUi.dp(activity, 5);
        int edge = SettingsUi.dp(activity, 1);
        label.setPadding(side, edge, side, edge);
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        under.topMargin = SettingsUi.dp(activity, 4);
        cell.addView(label, under);

        cell.setContentDescription(name);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.setFocusable(true);
        SettingsUi.markAsButton(cell);
        cell.setOnClickListener(view -> {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            action.run();
        });
        return cell;
    }

    static Drawable chip(Context context, OverlayGlyphDrawable.Shape shape) {
        return SettingsUi.overlayControl(context, SettingsUi.RADIUS_OVERLAY,
                new OverlayGlyphDrawable(shape, SettingsUi.OVERLAY_TEXT, SettingsUi.dp(context, 2)));
    }
}
