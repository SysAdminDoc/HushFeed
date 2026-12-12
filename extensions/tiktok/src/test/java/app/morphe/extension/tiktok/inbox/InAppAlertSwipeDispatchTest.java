package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/**
 * Issue #577 through Android's own touch dispatch. {@link Frame} is InnerPushPullUpLayout as the
 * patch leaves it on 48.1.3: each touch method asks {@link InAppAlertSwipe} first, then runs
 * TikTok's code, copied from the dex. TikTok's intercept takes any move over 3 px whose rise
 * beats the touch slop less the status bar's height, and the banner's content is a clickable
 * frame that takes the touch down. A real finger swiping sideways wobbles a few pixels up or
 * down first, and that wobble is what these drags carry.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class InAppAlertSwipeDispatchTest {
    private static final int WIDTH = 1000;
    private static final int HEIGHT = 200;

    private ActivityController<Activity> owner;
    private Frame frame;
    private int clicks;
    private long downTime;

    @Before public void setup() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.SWIPE_IN_APP_ALERTS_AWAY.save(true);
        owner = Robolectric.buildActivity(Activity.class).setup();
    }

    @After public void tearDown() {
        Settings.SWIPE_IN_APP_ALERTS_AWAY.resetToDefault();
        owner.close();
    }

    @Test public void aWobblySidewaysSwipePastAThirdOfTheWayDismissesEitherWay() {
        build(0);
        drag(new float[][] {{500, 100, 0}, {503, 105, 10}, {509, 106, 20}, {560, 107, 40}, {750, 108, 80}, {900, 108, 120}});
        assertEquals("the swipe went to the sideways dismiss", 1, frame.swipeDismissed);
        assertEquals("TikTok's own code saw none of it", List.of(), frame.tiktokSaw);
        assertEquals("the content's tap was cancelled", 0, clicks);
        settle();
        assertEquals(WIDTH, frame.getTranslationX(), 0.01f);

        build(0);
        drag(new float[][] {{500, 100, 0}, {497, 96, 10}, {491, 95, 20}, {440, 94, 40}, {250, 93, 80}, {100, 93, 120}});
        assertEquals(1, frame.swipeDismissed);
        assertEquals(List.of(), frame.tiktokSaw);
        settle();
        assertEquals("to the left this time", -WIDTH, frame.getTranslationX(), 0.01f);
    }

    @Test public void aQuickFlickDismissesAndASlowShortDragSpringsBack() {
        build(0);
        drag(new float[][] {{500, 100, 0}, {504, 104, 5}, {520, 105, 10}, {580, 105, 20}, {620, 105, 30}});
        assertEquals("120 px in 30 ms is a fling", 1, frame.swipeDismissed);

        build(0);
        drag(new float[][] {{500, 100, 0}, {503, 104, 100}, {520, 105, 300}, {560, 106, 700}, {560, 106, 1100}});
        assertEquals("60 px, slowly, isn't enough", 0, frame.swipeDismissed);
        assertEquals(List.of(), frame.tiktokSaw);
        settle();
        assertEquals("it springs back", 0f, frame.getTranslationX(), 0.01f);
        assertEquals(1f, frame.getAlpha(), 0.01f);
    }

    @Test public void upAndDownDragsStayWithTikTokAndAWobblyTapStillOpens() {
        // The drags are measured off the touch slop: Robolectric's is 16 px where a phone's is
        // 8 dp, and a drag written in fixed pixels for one never left the other's slop.
        build(0);
        int slop = ViewConfiguration.get(frame.getContext()).getScaledTouchSlop();
        assertTrue("the wobble has to stay inside the slop", slop > 5);
        drag(new float[][] {{500, 150, 0}, {501, 146, 10}, {502, 150 - slop - 4, 20}, {503, 60, 60}, {503, 20, 100}});
        assertEquals("TikTok took the swipe up at the slop and dismissed it its own way",
                List.of("MOVE", "UP"), frame.tiktokSaw);
        assertEquals(1, frame.tiktokDismissed);
        assertEquals(0, frame.swipeDismissed);
        assertEquals(0f, frame.getTranslationX(), 0.01f);

        build(0);
        drag(new float[][] {{500, 60, 0}, {500, 64, 10}, {501, 60 + slop + 2, 20}, {501, 60 + slop + 20, 40},
                {501, 60 + slop + 40, 60}});
        assertEquals("a drag down is TikTok's too", List.of("MOVE", "UP"), frame.tiktokSaw);
        assertEquals(0, frame.tiktokDismissed);
        assertEquals(0, frame.swipeDismissed);

        build(0);
        drag(new float[][] {{500, 100, 0}, {502, 104, 10}, {503, 105, 20}, {503, 105, 60}});
        assertEquals("a tap inside the slop opens the alert", 1, clicks);
        assertEquals(List.of(), frame.tiktokSaw);
        assertEquals(0, frame.swipeDismissed);
    }

    @Test public void aSwipeStartedBesideTheContentIsDecidedInTheTouchMethod() {
        // The content sits 40 px down; a touch above it is the frame's own, so the moves skip the
        // intercept and come straight to onTouchEvent.
        build(40);
        drag(new float[][] {{500, 20, 0}, {503, 24, 10}, {520, 25, 20}, {800, 26, 60}, {900, 26, 100}});
        assertEquals(1, frame.swipeDismissed);
        assertEquals("TikTok saw only the touch down", List.of("DOWN"), frame.tiktokSaw);
    }

    @Test public void withTheSwitchOffTikTokTakesTheWobbleAsItShips() {
        Settings.SWIPE_IN_APP_ALERTS_AWAY.save(false);
        build(0);
        drag(new float[][] {{500, 100, 0}, {503, 105, 10}, {509, 106, 20}, {560, 107, 40}, {900, 108, 120}});
        assertEquals(0, frame.swipeDismissed);
        assertEquals(List.of("MOVE", "MOVE", "UP"), frame.tiktokSaw);
        assertEquals(0f, frame.getTranslationX(), 0.01f);
    }

    /** A fresh frame in the activity, its clickable content [contentTop] px down. */
    private void build(int contentTop) {
        Activity activity = owner.get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        frame = new Frame(activity);
        View content = new FrameLayout(activity);
        content.setOnClickListener(v -> clicks++);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(WIDTH, HEIGHT - contentTop);
        params.topMargin = contentTop;
        frame.addView(content, params);
        frame.content = content;
        root.addView(frame, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        shadowOf(Looper.getMainLooper()).idle();
        frame.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        frame.layout(0, 0, WIDTH, HEIGHT);
        clicks = 0;
    }

    /** One gesture through dispatchTouchEvent: a down, moves, and an up at the last point. Each row is x, y, ms. */
    private void drag(float[][] points) {
        downTime = android.os.SystemClock.uptimeMillis();
        for (int i = 0; i < points.length; i++) {
            int action = i == 0 ? MotionEvent.ACTION_DOWN
                    : i == points.length - 1 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            MotionEvent event = MotionEvent.obtain(downTime, downTime + (long) points[i][2], action, points[i][0], points[i][1], 0);
            frame.dispatchTouchEvent(event);
            event.recycle();
        }
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(InAppAlertSwipe.SLIDE_MS * 3));
    }

    /** InnerPushPullUpLayout with the patch's two hooks in front of TikTok's own touch code. */
    static final class Frame extends FrameLayout {
        final List<String> tiktokSaw = new ArrayList<>();
        int swipeDismissed;
        int tiktokDismissed;
        View content;
        private float downY;
        private boolean outside;

        Frame(Context context) {
            super(context);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            // The hook: 0 runs TikTok's code, anything else answers the frame with itself less one.
            int answer = InAppAlertSwipe.intercept(this, event);
            if (answer != InAppAlertSwipe.PASS) return answer - 1 != 0;
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downY = event.getY();
                    Rect hit = new Rect();
                    content.getHitRect(hit);
                    outside = !hit.contains((int) event.getX(), (int) event.getY());
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float rise = downY - event.getY();
                    return Math.abs(rise) > 3f && rise > slop() - statusBar();
                default:
                    outside = false;
                    return false;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int answer = InAppAlertSwipe.touch(this, event);
            if (answer == InAppAlertSwipe.DISMISS) {
                // TikTok's pull-up listener, read off the frame.
                swipeDismissed++;
                return true;
            }
            if (answer != InAppAlertSwipe.PASS) return true;
            tiktokSaw.add(MotionEvent.actionToString(event.getActionMasked()).replace("ACTION_", ""));
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downY = event.getY();
                    // Only a touch beside the content is the frame's own.
                    return outside;
                case MotionEvent.ACTION_MOVE:
                    return true;
                default:
                    boolean wasOutside = outside;
                    outside = false;
                    if (!wasOutside && downY - event.getY() > 15 * getResources().getDisplayMetrics().density) tiktokDismissed++;
                    return false;
            }
        }

        private int slop() {
            return ViewConfiguration.get(getContext()).getScaledTouchSlop();
        }

        /**
         * TikTok's status bar height, as a phone has it against the slop: three slops, the 24 dp
         * of the shortest status bar over a phone's 8 dp slop. The framework's own dimen is no
         * use here, since Robolectric keeps the 24 dp bar but doubles the slop to 16, which
         * leaves TikTok's rule a threshold no phone has.
         */
        private int statusBar() {
            return 3 * slop();
        }
    }
}
