/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.download.StoryDownloads;
import app.morphe.extension.tiktok.feedfilter.LocationBadgeFilter;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;

/**
 * What the feed says under a caption, kept above the comments (#784): Photo or Live Photo, the
 * effects and templates a video was made with, and See translation. Someone who hides those on
 * the feed still wants them where the caption is read.
 *
 * <p>The row in the comments draws the caption and nothing else of these. The labels come off the
 * post itself. See translation is the one the feed holds for the same post: every video on the
 * feed has a translation row of its own, hidden or not, and a tap here is a tap on that. When
 * TikTok has the translation the caption row is bound again, and {@link CaptionTranslation} puts
 * it there.
 */
public final class CaptionRowLine {
    /** The line's own tag, so a row that comes back for another post finds its old one. */
    static final String TAG = "hushfeed_caption_line";

    /** TikTok's names for a translation row's states that have something to offer. */
    static final String ORIGINAL = "ORIGINAL";
    static final String TRANSLATED = "TRANSLATED";

    /** How often, and for how long, a tapped translation is looked for. */
    static final long LOOK_EVERY_MS = 250;
    static final long LOOK_FOR_MS = 12_000;

    /** The feed's own translation rows, by the calls the patch writes. */
    interface Feed {
        Object state(Object row);

        void translate(Object row);

        void original(Object row);
    }

    private static final Feed NATIVE = new Feed() {
        @Override public Object state(Object row) {
            return nativeState(row);
        }

        @Override public void translate(Object row) {
            nativeTranslate(row);
        }

        @Override public void original(Object row) {
            nativeOriginal(row);
        }
    };

    static volatile Feed feed = NATIVE;

    /** The post each of the feed's translation rows was last bound to, by its id. */
    private static final Map<Object, String> FEED_ROWS = new WeakHashMap<>();

    /** What each caption row above comments was last bound with. */
    private static final Map<Object, Bound> BOUND = new WeakHashMap<>();

    /** A caption row's bind, kept to run it again. */
    private static final class Bound {
        final Aweme aweme;
        final Object params;
        final String more;

        Bound(Aweme aweme, Object params, String more) {
            this.aweme = aweme;
            this.params = params;
            this.more = more;
        }
    }

    private CaptionRowLine() {
    }

    static boolean enabled() {
        return Settings.CAPTION_ROW_LABELS.get();
    }

    /** One of the feed's translation rows is bound to a video. */
    public static void feedRow(Object row, Object params) {
        if (row == null || !enabled()) return;
        HookStatus.bound(CaptionComments.FAMILY, "feed translation row");
        Object aweme = Reflect.property(params, "getAweme", "aweme");
        String aid = aweme instanceof Aweme ? ((Aweme) aweme).getAid() : null;
        synchronized (FEED_ROWS) {
            if (aid == null || aid.isEmpty()) FEED_ROWS.remove(row);
            else FEED_ROWS.put(row, aid);
        }
    }

    /** The caption row above a post's comments, about to bind to it. */
    public static void bound(Object row, Object aweme, Object params, String more) {
        if (!(row instanceof ViewGroup) || !(aweme instanceof Aweme)) return;
        ViewGroup caption = (ViewGroup) row;
        try {
            if (!enabled()) {
                View old = caption.findViewWithTag(TAG);
                if (old != null) ((ViewGroup) old.getParent()).removeView(old);
                return;
            }
            HookStatus.bound(CaptionComments.FAMILY, "caption row line");
            Aweme post = (Aweme) aweme;
            BOUND.put(caption, new Bound(post, params, more));
            fill(caption, post);
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(CaptionComments.FAMILY, "caption row line", failure);
            Logger.printException(() -> "Could not add the labels above comments", failure);
        }
    }

    private static void fill(ViewGroup caption, Aweme post) {
        LinearLayout line = lineOf(caption);
        if (line == null) return;
        line.removeAllViews();
        String labels = labels(post);
        String link = link(post);
        if (labels != null) line.addView(text(caption, labels, false));
        if (link != null) {
            TextView see = text(caption, link, true);
            see.setOnClickListener(tapped -> translate(caption, post));
            line.addView(see);
        }
        line.setVisibility(line.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    /** The line at the end of the row's own column, made the first time. */
    private static LinearLayout lineOf(ViewGroup caption) {
        View made = caption.findViewWithTag(TAG);
        if (made instanceof LinearLayout) return (LinearLayout) made;
        View inner = caption.getChildCount() == 0 ? null : caption.getChildAt(0);
        ViewGroup column = isColumn(inner) ? (ViewGroup) inner : isColumn(caption) ? caption : null;
        if (column == null) return null;
        LinearLayout line = new LinearLayout(caption.getContext());
        line.setTag(TAG);
        line.setOrientation(LinearLayout.VERTICAL);
        column.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return line;
    }

    private static boolean isColumn(View view) {
        return view instanceof LinearLayout && ((LinearLayout) view).getOrientation() == LinearLayout.VERTICAL;
    }

    private static TextView text(ViewGroup caption, String words, boolean link) {
        TextView view = new TextView(caption.getContext());
        view.setText(words);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        view.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        view.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        float density = caption.getResources().getDisplayMetrics().density;
        int space = Math.round((link ? 8 : 4) * density);
        view.setPadding(0, space, 0, space);
        TextView first = firstText(caption);
        int color = first == null ? 0xFFFFFFFF : first.getCurrentTextColor();
        // The caption's own color, held back a little like TikTok's date under it.
        view.setTextColor((color & 0x00FFFFFF) | (link ? 0xE0000000 : 0xA6000000));
        view.setLayoutParams(new LinearLayout.LayoutParams(
                link ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }

    /** The row's caption, for its color: the first text in it that isn't ours. */
    private static TextView firstText(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (TAG.equals(child.getTag())) continue;
            if (child instanceof TextView) return (TextView) child;
            TextView inside = child instanceof ViewGroup ? firstText((ViewGroup) child) : null;
            if (inside != null) return inside;
        }
        return null;
    }

    /** What the feed says a post is made of, or null when it's a plain video. */
    static String labels(Aweme post) {
        List<String> said = new ArrayList<>();
        if (post.getPhotoModeImageInfo() != null) {
            said.add(StoryDownloads.hasLivePhoto(post) ? L10n.t("Live Photo") : L10n.t("Photo"));
        }
        for (String tool : LocationBadgeFilter.toolNames(post)) if (!said.contains(tool)) said.add(tool);
        return said.isEmpty() ? null : android.text.TextUtils.join(" · ", said);
    }

    /** See translation or Show original, whichever the feed's own row for the post would do next. */
    static String link(Aweme post) {
        String caption = post.getDesc();
        if (caption == null || caption.trim().isEmpty()) return null;
        String state = state(feedRowOf(post));
        if (TRANSLATED.equals(state)) return L10n.t("Show original");
        if (!ORIGINAL.equals(state)) return null;
        String from = Reflect.string(post, "getDescLanguage", "descLanguage");
        String to = CaptionTranslation.source.language();
        // TikTok leaves the link out for a caption that's already in the reader's language.
        return from != null && !from.isEmpty() && from.equalsIgnoreCase(to) ? null : L10n.t("See translation");
    }

    private static String state(Object row) {
        Object state = row == null ? null : feed.state(row);
        return state instanceof Enum ? ((Enum<?>) state).name() : null;
    }

    private static Object feedRowOf(Aweme post) {
        String aid = post.getAid();
        if (aid == null) return null;
        synchronized (FEED_ROWS) {
            for (Map.Entry<Object, String> row : FEED_ROWS.entrySet()) {
                if (aid.equals(row.getValue())) return row.getKey();
            }
        }
        return null;
    }

    /** A tap on the link: the feed's own row does it, and the caption follows once TikTok has the text. */
    static void translate(ViewGroup caption, Aweme post) {
        Object row = feedRowOf(post);
        String state = state(row);
        boolean back = TRANSLATED.equals(state);
        if (!back && !ORIGINAL.equals(state)) return;
        try {
            if (back) feed.original(row);
            else feed.translate(row);
            HookStatus.bound(CaptionComments.FAMILY, "translation asked");
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(CaptionComments.FAMILY, "translation asked", failure);
            Logger.printException(() -> "Could not translate from above the comments", failure);
            return;
        }
        look(new WeakReference<>(caption), post, !back, LOOK_FOR_MS);
    }

    private static void look(WeakReference<ViewGroup> row, Aweme post, boolean translated, long left) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            ViewGroup caption = row.get();
            Bound bound = caption == null ? null : BOUND.get(caption);
            if (bound == null || bound.aweme != post) return;
            boolean there = CaptionTranslation.translationOf(post, CaptionTranslation.source) != null;
            if (there != translated && left > LOOK_EVERY_MS) {
                look(row, post, translated, left - LOOK_EVERY_MS);
                return;
            }
            rebind(caption, bound);
        }, LOOK_EVERY_MS);
    }

    /** Runs the row's own bind again, found by what it takes: the video, its event params and a word. */
    private static void rebind(ViewGroup caption, Bound bound) {
        try {
            for (Method method : caption.getClass().getMethods()) {
                Class<?>[] takes = method.getParameterTypes();
                if (method.getReturnType() == void.class && takes.length == 3 && takes[0] == Aweme.class
                        && takes[2] == String.class && (bound.params == null || takes[1].isInstance(bound.params))) {
                    method.setAccessible(true);
                    method.invoke(caption, bound.aweme, bound.params, bound.more);
                    return;
                }
            }
            HookStatus.missingMember(CaptionComments.FAMILY, "method", caption.getClass().getName(), "bind(video, params, word)");
        } catch (ReflectiveOperationException | RuntimeException failure) {
            HookStatus.threw(CaptionComments.FAMILY, "caption row bind again", failure);
            Logger.printException(() -> "Could not bind the caption row again", failure);
        }
    }

    static void resetForTests() {
        synchronized (FEED_ROWS) {
            FEED_ROWS.clear();
        }
        BOUND.clear();
        feed = NATIVE;
    }

    /** Filled in by the patch: the state of one of the feed's translation rows. */
    private static Object nativeState(Object row) {
        return null;
    }

    /** Filled in by the patch: See translation on one of the feed's rows. */
    private static void nativeTranslate(Object row) {
    }

    /** Filled in by the patch: See original on one of the feed's rows. */
    private static void nativeOriginal(Object row) {
    }
}
