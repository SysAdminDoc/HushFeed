/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.text.Spanned;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.interaction.FeedSeek;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A time in a comment moves the video playing behind it, and nothing else becomes tappable. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class CommentTimesTest {
    private static final String VIDEO = "7412345678901234567";
    private static final long LENGTH = 65 * 60_000L;

    private Context context;
    private final List<Float> seeks = new ArrayList<>();

    /** Stands in for TikTok's Comment. */
    public static final class Comment {
        public final String text, awemeId;

        Comment(String text, String awemeId) {
            this.text = text;
            this.awemeId = awemeId;
        }
    }

    /** Stands in for PlayerController and the player its manager hands out. */
    public final class Player {
        public Player getPlayerManager() {
            return this;
        }

        public void seek(float percentage) {
            seeks.add(percentage);
        }
    }

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
    }

    private TextView bind(String text, String videoId) {
        LinearLayout cell = new LinearLayout(context);
        TextView view = new TextView(context);
        view.setText(text);
        cell.addView(view);
        CommentTimes.apply(cell, new Comment(text, videoId));
        return view;
    }

    private static List<String> times(TextView view) {
        if (!(view.getText() instanceof Spanned)) return Collections.emptyList();
        Spanned text = (Spanned) view.getText();
        List<String> found = new ArrayList<>();
        for (CommentTimes.Jump jump : text.getSpans(0, text.length(), CommentTimes.Jump.class)) {
            found.add(text.subSequence(text.getSpanStart(jump), text.getSpanEnd(jump)) + "=" + jump.at / 1000);
        }
        return found;
    }

    @Test public void aTimeInsideTheVideoMovesItThere() {
        Player player = new Player();
        FeedSeek.recordProgress(player, VIDEO, 5_000, LENGTH);

        TextView view = bind("the drop at 0:42 and again at 1:02:03, 12:05 too", VIDEO);
        assertEquals(Arrays.asList("0:42=42", "1:02:03=3723", "12:05=725"), times(view));
        assertFalse("the row lost its own tap", view.isClickable());

        Spanned text = (Spanned) view.getText();
        text.getSpans(0, text.length(), CommentTimes.Jump.class)[0].onClick(view);
        assertEquals(Collections.singletonList(42_000f / LENGTH * 100f), seeks);

        // A hold beside a comment that ends in a time still has to reach the row.
        Spanned ending = (Spanned) bind("the drop at 0:42", VIDEO).getText();
        assertEquals(0, ending.getSpans(ending.length(), ending.length(), CommentTimes.Jump.class).length);

        // Past the end, a time of day, part of a longer number, and a comment on another video.
        assertEquals(Collections.emptyList(), times(bind("see you at 1:30:00", VIDEO)));
        assertEquals(Collections.emptyList(), times(bind("posted 10:30 PM, ratio 1:2, id 4:123", VIDEO)));
        assertEquals(Collections.emptyList(), times(bind("0:42", "7400000000000000001")));
    }
}
