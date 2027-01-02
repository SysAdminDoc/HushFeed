/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.MovementMethod;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.interaction.FeedSeek;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.wellbeing.SessionPlaybackHold;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Makes a time someone left in a comment, like 0:42 or 1:02:03, move the video there.
 *
 * <p>Only the video that is playing behind the comments can be moved, and its length is what
 * tells a moment in it from a score or a time of day, so a time past its end stays plain text.
 */
public final class CommentTimes {
    private static final String FAMILY = "comment times";
    /** Hours when there are any, minutes and seconds, standing alone and not followed by am or pm. */
    private static final Pattern TIME = Pattern.compile(
            "(?<![\\d:.])(?:(\\d{1,2}):(?=\\d\\d:))?(\\d{1,2}):([0-5]\\d)(?![\\d:])(?!\\s?[AaPp]\\.?[Mm]\\b)");

    private CommentTimes() {
    }

    /** Called from the posted cell bind, with the comment that row is showing. */
    static void apply(View cell, Object comment) {
        if (cell == null || comment == null) return;
        try {
            String text = Reflect.string(comment, "getText", "text");
            if (text == null || !TIME.matcher(text).find()) return;
            String videoId = Reflect.string(comment, "getAwemeId", "awemeId");
            long length = FeedSeek.lengthOf(videoId);
            if (length <= 0) return;
            TextView view = CommentLinks.findCommentTextView(cell, text.trim(), TIME, 0);
            if (view == null) return;

            CharSequence shown = view.getText();
            Spannable marked = new SpannableString(shown);
            boolean any = false;
            for (Matcher times = TIME.matcher(shown); times.find(); ) {
                long at = millis(times);
                // TikTok's own spans and the links keep their taps, and so does a time already marked.
                if (at > length || marked.getSpans(times.start(), times.end(), ClickableSpan.class).length > 0) continue;
                marked.setSpan(new Jump(videoId, at), times.start(), times.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                any = true;
            }
            if (!any) return;
            MovementMethod before = view.getMovementMethod();
            boolean wasClickable = view.isClickable();
            boolean wasLongClickable = view.isLongClickable();
            view.setText(CommentLinks.closed(marked));
            CommentLinks.ensureLinksCanBeTapped(view, before, wasClickable, wasLongClickable);
            HookStatus.bound(FAMILY, "comment text");
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "mark", failure);
            Logger.printException(() -> "Could not make a time in a comment tappable", failure);
        }
    }

    private static long millis(Matcher time) {
        String hours = time.group(1);
        long minutes = Integer.parseInt(time.group(2)) + (hours == null ? 0 : 60L * Integer.parseInt(hours));
        return (60L * minutes + Integer.parseInt(time.group(3))) * 1000L;
    }

    /** One time in a comment. TalkBack reads it out as a link. */
    static final class Jump extends ClickableSpan {
        final String videoId;
        final long at;

        Jump(String videoId, long at) {
            this.videoId = videoId;
            this.at = at;
        }

        @Override
        public void onClick(View widget) {
            if (!FeedSeek.moveTo(videoId, at)) {
                Utils.showToastShort(L10n.t("Nothing is playing to seek"));
                return;
            }
            // A paused video keeps showing its old picture after a move, so the tap looked like
            // it did nothing. TikTok's seekbar plays on when it's let go too.
            if (Boolean.FALSE.equals(SessionPlaybackHold.currentPlaying())) SessionPlaybackHold.setCurrentPlaying(true);
        }
    }
}
