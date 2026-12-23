/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;

import androidx.annotation.Nullable;

import com.ss.android.ugc.aweme.model.TextExtraStruct;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Hide hashtags in captions (#777), on videos and photo posts.
 *
 * <p>A caption is stripped where TikTok finishes its text, before it's measured, so the lines,
 * "more" and "less" are all worked out from what's left. The spaces around a hashtag and a line
 * that held nothing else go with it. Everything else keeps its links: a feed caption carries them
 * as spans, which move along with the text, and a photo post keeps them as a list of offsets,
 * which are moved here.
 *
 * <p>TikTok's own copy of the caption isn't touched, so search, sharing and the filters still see
 * the hashtags.
 */
public final class CaptionHashtags {
    static final String FAMILY = "caption hashtags";

    /** What may stand between two hashtags of one row, "#a, #b" or "#a | #b", and go with them. */
    private static final String SEPARATORS = ",，、|·•/&+";
    /** What a word is never kept apart from by a space. */
    private static final String CLOSING = ",.!?;:)]…，。！？；：）";
    /** In front of a "#", these make it part of a web address that isn't written whole. */
    private static final String ADDRESS = "/=?&";

    private CaptionHashtags() {
    }

    /** The caption without its hashtags, or the same text with the switch off or none in it. */
    @Nullable
    public static CharSequence captionText(@Nullable CharSequence text) {
        return photoText(text, null);
    }

    /** {@link #captionText} for a photo post, whose hashtags TikTok lists by offset. */
    @Nullable
    public static CharSequence photoText(@Nullable CharSequence text, @Nullable List<?> links) {
        HookStatus.bound(FAMILY, "caption text");
        if (text == null || !Settings.HIDE_CAPTION_HASHTAGS.get()) return text;
        List<int[]> cuts = cuts(text, links);
        if (cuts.isEmpty()) return text;
        SpannableStringBuilder rest = new SpannableStringBuilder(text);
        for (int i = cuts.size() - 1; i >= 0; i--) {
            int[] cut = cuts.get(i);
            // A link over nothing would still take a tap at the spot.
            for (Object span : rest.getSpans(cut[0], cut[1], Object.class)) {
                if (rest.getSpanStart(span) >= cut[0] && rest.getSpanEnd(span) <= cut[1]) rest.removeSpan(span);
            }
            rest.delete(cut[0], cut[1]);
        }
        HookStatus.bound(FAMILY, "hashtags taken out");
        return rest;
    }

    /** A photo post's links, moved to where their words are in {@link #photoText}, the hashtags' own left out. */
    @Nullable
    public static List<?> photoLinks(@Nullable CharSequence text, @Nullable List<?> links) {
        if (text == null || links == null || links.isEmpty() || !Settings.HIDE_CAPTION_HASHTAGS.get()) return links;
        List<int[]> cuts = cuts(text, links);
        if (cuts.isEmpty()) return links;
        List<Object> kept = new ArrayList<>(links.size());
        for (Object link : links) {
            if (!(link instanceof TextExtraStruct)) {
                kept.add(link);
                continue;
            }
            TextExtraStruct own = (TextExtraStruct) link;
            int start = moved(own.start, cuts);
            int end = moved(own.end, cuts);
            if (end <= start && own.end > own.start) continue;
            TextExtraStruct copy = own.clone();
            copy.start = start;
            copy.end = end;
            kept.add(copy);
        }
        return kept;
    }

    /**
     * The short text TikTok folds a caption to, without its hashtags, or none when there's nothing
     * behind "more" that the short text leaves out: the hashtags were all there was.
     */
    @Nullable
    public static CharSequence shortCaption(@Nullable CharSequence full, @Nullable CharSequence folded) {
        if (full == null || folded == null || !Settings.HIDE_CAPTION_HASHTAGS.get()) return folded;
        CharSequence rest = captionText(folded);
        String words = rest.toString().trim();
        return words.isEmpty() || words.equals(full.toString().trim()) ? null : rest;
    }

    /** Whether the caption's view takes no room: nothing is left to draw in it. */
    public static boolean hidesCaption(@Nullable Layout lines) {
        return lines != null && Settings.HIDE_CAPTION_HASHTAGS.get() && TextUtils.isEmpty(lines.getText());
    }

    private static int moved(int offset, List<int[]> cuts) {
        int gone = 0;
        for (int[] cut : cuts) {
            if (offset <= cut[0]) break;
            gone += Math.min(offset, cut[1]) - cut[0];
        }
        return offset - gone;
    }

    /** What to take out, as {start, end} pairs in order that don't touch. */
    private static List<int[]> cuts(CharSequence text, @Nullable List<?> links) {
        List<int[]> cuts = new ArrayList<>();
        int length = text.length();
        for (int at = next(text, 0); at < length; at = next(text, at)) {
            int end = tagEnd(text, at, links);
            if (end < 0) {
                at++;
                continue;
            }
            // A row of hashtags goes as one.
            int from = at;
            for (int more = end; ; ) {
                while (more < length && (isSpace(text.charAt(more)) || SEPARATORS.indexOf(text.charAt(more)) >= 0)) more++;
                int further = more < length && isHash(text.charAt(more)) ? tagEnd(text, more, links) : -1;
                if (further < 0) break;
                more = end = further;
            }
            add(cuts, withRoom(text, from, end));
            at = end;
        }
        if (cuts.isEmpty()) return cuts;
        int[] last = cuts.get(cuts.size() - 1);
        if (blank(text, last[1], length)) {
            last[1] = length;
            while (last[0] > 0 && isBlank(text.charAt(last[0] - 1))) last[0]--;
            // The step back may have reached the cut before it.
            if (cuts.size() > 1 && cuts.get(cuts.size() - 2)[1] >= last[0]) {
                last[0] = Math.min(last[0], cuts.get(cuts.size() - 2)[0]);
                cuts.remove(cuts.size() - 2);
            }
        }
        int[] first = cuts.get(0);
        if (blank(text, 0, first[0])) {
            first[0] = 0;
            while (first[1] < length && isBlank(text.charAt(first[1]))) first[1]++;
            if (cuts.size() > 1 && first[1] >= cuts.get(1)[0]) {
                first[1] = Math.max(first[1], cuts.get(1)[1]);
                cuts.remove(1);
            }
        }
        return cuts;
    }

    private static void add(List<int[]> cuts, int[] cut) {
        int[] last = cuts.isEmpty() ? null : cuts.get(cuts.size() - 1);
        if (last != null && cut[0] <= last[1]) {
            last[0] = Math.min(last[0], cut[0]);
            last[1] = Math.max(last[1], cut[1]);
        } else {
            cuts.add(cut);
        }
    }

    /** The hashtags from {@code start} to {@code end} with the room around them that would be left over. */
    private static int[] withRoom(CharSequence text, int start, int end) {
        int length = text.length();
        int left = start;
        int right = end;
        while (left > 0 && isSpace(text.charAt(left - 1))) left--;
        while (right < length && isSpace(text.charAt(right))) right++;
        if (left > 0 && right < length && (text.charAt(left - 1) == '(' && text.charAt(right) == ')'
                || text.charAt(left - 1) == '[' && text.charAt(right) == ']')) {
            return withRoom(text, left - 1, right + 1);
        }
        boolean lineStarts = left == 0 || text.charAt(left - 1) == '\n';
        boolean lineEnds = right == length || text.charAt(right) == '\n';
        if (lineStarts && lineEnds) {
            // The line goes, and with an empty one above it the empty ones below, so two
            // paragraphs stay one empty line apart.
            if (right == length) return new int[]{Math.max(0, left - 1), right};
            boolean emptyAbove = left < 2 || text.charAt(left - 2) == '\n';
            right++;
            while (emptyAbove && right < length && text.charAt(right) == '\n') right++;
            return new int[]{left, right};
        }
        if (lineStarts || lineEnds || CLOSING.indexOf(text.charAt(right)) >= 0) return new int[]{left, right};
        // Between two words one space stays, and it's one of their own.
        return left < start ? new int[]{left + 1, right} : new int[]{start, end};
    }

    private static int next(CharSequence text, int from) {
        while (from < text.length() && !isHash(text.charAt(from))) from++;
        return from;
    }

    /**
     * Where the hashtag at {@code start} ends, or -1 when that "#" isn't one. TikTok's own link says
     * so for any hashtag, one of digits or emoji too. Without a link it's a "#" with a word behind
     * it that has a letter, so "#1" and a bare "#" stay.
     */
    private static int tagEnd(CharSequence text, int start, @Nullable List<?> links) {
        int word = start + 1;
        boolean letter = false;
        while (word < text.length()) {
            int code = Character.codePointAt(text, word);
            boolean isLetter = Character.isLetter(code);
            if (!isLetter && code != '_' && !Character.isDigit(code) && !isMark(code)) break;
            letter |= isLetter;
            word += Character.charCount(code);
        }
        int linked = linkEnd(text, start, links);
        if (linked > start + 1) return Math.max(linked, word);
        return letter && !inAddress(text, start) ? word : -1;
    }

    /** Whether the "#" belongs to a web address, "https://a.com/page#top" or "a.com/?b=#top". */
    private static boolean inAddress(CharSequence text, int hash) {
        int start = hash;
        while (start > 0 && !isBlank(text.charAt(start - 1))) start--;
        String before = text.subSequence(start, hash).toString();
        return before.contains("://") || before.startsWith("www.")
                || before.indexOf('.') >= 0 && ADDRESS.indexOf(before.charAt(before.length() - 1)) >= 0;
    }

    private static int linkEnd(CharSequence text, int start, @Nullable List<?> links) {
        int end = -1;
        if (text instanceof Spanned) {
            Spanned spanned = (Spanned) text;
            for (ClickableSpan span : spanned.getSpans(start, start + 1, ClickableSpan.class)) {
                if (spanned.getSpanStart(span) == start) end = Math.max(end, spanned.getSpanEnd(span));
            }
        }
        if (links != null) {
            for (Object link : links) {
                if (link instanceof TextExtraStruct && ((TextExtraStruct) link).start == start) {
                    end = Math.max(end, Math.min(((TextExtraStruct) link).end, text.length()));
                }
            }
        }
        return end;
    }

    private static boolean isHash(char c) {
        return c == '#' || c == '\uFF03';
    }

    /** The vowel signs and accents that belong to the letter before them. */
    private static boolean isMark(int code) {
        int type = Character.getType(code);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private static boolean isSpace(char c) {
        return c != '\n' && isBlank(c);
    }

    private static boolean isBlank(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\u200B';
    }

    private static boolean blank(CharSequence text, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!isBlank(text.charAt(i))) return false;
        }
        return true;
    }
}
