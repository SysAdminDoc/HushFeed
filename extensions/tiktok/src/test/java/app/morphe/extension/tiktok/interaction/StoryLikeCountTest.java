package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;
import com.ss.android.ugc.aweme.feed.model.VideoItemParams;

import java.util.Locale;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/**
 * Show likes on stories (#586): the story like button's bind puts the story's like count under
 * the heart, a like of your own moves it on the next frame, and nothing shows with the switch
 * off or without a count.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StoryLikeCountTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class Stats extends AwemeStatistics {
        long likes;

        Stats(long likes) { this.likes = likes; }

        @Override public long getDiggCount() { return likes; }
    }

    /** A story as the bind's VideoItemParams hands it over. */
    public static final class Story extends Aweme {
        final Stats stats;

        Story(Stats stats) { this.stats = stats; }

        @Override public AwemeStatistics getStatistics() { return stats; }
    }

    /** Stands in for the like button component: its view comes from the real-named getter. */
    public static final class LikeButton {
        View contentView;

        public View getContentView() { return contentView; }
    }

    private ActivityController<Activity> controller;
    private LinearLayout column;
    private FrameLayout heart;
    private LikeButton button;
    private Locale locale;

    @Before public void setUp() {
        locale = Locale.getDefault();
        Locale.setDefault(Locale.US);
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        Activity activity = controller.get();
        // The story_video_digg layout: a vertical column whose one child is the heart's 44dp frame.
        column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        heart = new FrameLayout(activity);
        LinearLayout.LayoutParams frame = new LinearLayout.LayoutParams(132, 132);
        frame.gravity = Gravity.END;
        column.addView(heart, frame);
        FrameLayout slot = new FrameLayout(activity);
        slot.addView(column);
        activity.setContentView(slot);
        button = new LikeButton();
        button.contentView = slot;
    }

    @After public void tearDown() {
        controller.close();
        Locale.setDefault(locale);
        Settings.STORY_LIKE_COUNT.resetToDefault();
        Settings.SHOW_EXACT_COUNTS.resetToDefault();
    }

    private TextView label() {
        return column.findViewWithTag(StoryLikeCount.TAG);
    }

    private void frame() {
        controller.get().getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
    }

    @Test public void offByDefaultAndAddsNothing() {
        StoryLikeCount.onBound(button, new VideoItemParams(new Story(new Stats(41))));
        assertEquals(1, column.getChildCount());
        assertNull(label());
    }

    @Test public void theCountGoesUnderTheHeartAndALikeMovesIt() {
        Settings.STORY_LIKE_COUNT.save(true);
        Stats stats = new Stats(41);
        StoryLikeCount.onBound(button, new VideoItemParams(new Story(stats)));

        TextView label = label();
        assertNotNull("no count under the heart", label);
        assertSame(label, column.getChildAt(1));
        assertEquals(View.VISIBLE, label.getVisibility());
        assertEquals("41", label.getText().toString());
        assertEquals(132, label.getMinWidth());
        assertEquals(Gravity.END, ((LinearLayout.LayoutParams) label.getLayoutParams()).gravity);

        // TikTok's like adds one to the story's statistics; the next frame shows it.
        stats.likes = 42;
        frame();
        assertEquals("42", label.getText().toString());
    }

    @Test public void eachStoryGetsItsOwnCountAndNoCountShowsNothing() {
        Settings.STORY_LIKE_COUNT.save(true);
        StoryLikeCount.onBound(button, new VideoItemParams(new Story(new Stats(12_345))));
        TextView label = label();
        assertEquals("12.3K", label.getText().toString());

        StoryLikeCount.onBound(button, new VideoItemParams(new Story(new Stats(0))));
        assertSame("the label is reused on a rebind", label, label());
        assertEquals(2, column.getChildCount());
        assertEquals(View.GONE, label.getVisibility());

        StoryLikeCount.onBound(button, new VideoItemParams(new Story(null)));
        assertEquals(View.GONE, label.getVisibility());

        StoryLikeCount.onBound(button, new VideoItemParams(new Story(new Stats(7))));
        assertEquals(View.VISIBLE, label.getVisibility());
        assertEquals("7", label.getText().toString());
    }

    @Test public void turningTheSwitchOffHidesTheCountOnTheNextFrame() {
        Settings.STORY_LIKE_COUNT.save(true);
        StoryLikeCount.onBound(button, new VideoItemParams(new Story(new Stats(5))));
        TextView label = label();
        assertEquals(View.VISIBLE, label.getVisibility());

        Settings.STORY_LIKE_COUNT.save(false);
        frame();
        assertEquals(View.GONE, label.getVisibility());
    }

    @Test public void aBindBeforeTheViewExistsLooksAgainAfterIt() {
        Settings.STORY_LIKE_COUNT.save(true);
        View view = button.contentView;
        button.contentView = null;
        StoryLikeCount.onBound(button, new VideoItemParams(new Story(new Stats(3))));
        assertNull(label());

        button.contentView = view;
        Shadows.shadowOf(controller.get().getMainLooper()).idle();
        assertNotNull("no count after the view was made", label());
        assertEquals("3", label().getText().toString());
    }

    @Test public void countsReadTheWayTikTokWritesThem() {
        assertEquals("9999", StoryLikeCount.format(9_999));
        assertEquals("10K", StoryLikeCount.format(10_000));
        assertEquals("12.3K", StoryLikeCount.format(12_399));
        assertEquals("999.9K", StoryLikeCount.format(999_999));
        assertEquals("1.2M", StoryLikeCount.format(1_250_000));
        assertEquals("3B", StoryLikeCount.format(3_000_000_000L));
        assertEquals("1500B", StoryLikeCount.format(1_500_000_000_000L));

        Settings.SHOW_EXACT_COUNTS.save(true);
        assertEquals("12,399", StoryLikeCount.format(12_399));
    }

    @Test public void theColumnIsFoundUnderTheComponentView() {
        assertSame(column, StoryLikeCount.column(button.contentView));
        assertSame(column, StoryLikeCount.column(column));
        assertNull(StoryLikeCount.column(heart));
    }
}
