package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import com.ss.android.ugc.aweme.feed.ui.FeedRecommendFragment;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FeedRefreshTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** TikTok's trigger names, which reach the refresh as an enum whose class name R8 assigns. */
    enum Trigger { CLICK_TOP, CLICK_BOTTOM, PULL_DOWN_REFRESH, SOMETHING_NEW }

    /** A For You fragment TikTok might subclass one day. */
    static final class ForYouVariant extends FeedRecommendFragment {}

    /** The Following feed, which shares the refresh panel and keeps its own pull. */
    static final class FeedFollowFragment {}

    @Before public void setUp() {
        resetSwitches();
        HookStatus.clear();
    }

    @After public void tearDown() {
        resetSwitches();
        HookStatus.clear();
    }

    /**
     * A Setting keeps the value it last loaded in memory, whichever test's store it came from, and
     * a wrapper mark one test leaves unspent would answer the next test's first ask.
     */
    private static void resetSwitches() {
        Settings.KEEP_FOR_YOU_ON_TAB_TAP.resetToDefault();
        Settings.KEEP_FOR_YOU_ON_PULL_DOWN.resetToDefault();
        FeedRefresh.resetForTests();
    }

    @Test public void everyRefreshGoesOnWithBothSwitchesOff() {
        for (Trigger trigger : Trigger.values()) assertTrue(trigger.name(), FeedRefresh.allowRefresh(trigger));
    }

    @Test public void aTabTapKeepsForYouWhileAPullDownStillRefreshes() {
        Settings.KEEP_FOR_YOU_ON_TAB_TAP.save(true);
        assertFalse("Home", FeedRefresh.allowRefresh(Trigger.CLICK_BOTTOM));
        assertFalse("For You tab", FeedRefresh.allowRefresh(Trigger.CLICK_TOP));
        assertTrue("pull down", FeedRefresh.allowRefresh(Trigger.PULL_DOWN_REFRESH));
    }

    @Test public void aPullDownOnForYouIsKeptAtThePanelWhileTapsStillRefresh() {
        assertFalse("switch off", FeedRefresh.keepPull(new FeedRecommendFragment()));
        Settings.KEEP_FOR_YOU_ON_PULL_DOWN.save(true);
        assertTrue(FeedRefresh.keepPull(new FeedRecommendFragment()));
        assertTrue("a subclass is still For You", FeedRefresh.keepPull(new ForYouVariant()));
        assertTrue("Home", FeedRefresh.allowRefresh(Trigger.CLICK_BOTTOM));
        assertTrue("For You tab", FeedRefresh.allowRefresh(Trigger.CLICK_TOP));
    }

    @Test public void aPullDownOnAnotherFeedOrWithNoFragmentRefreshes() {
        Settings.KEEP_FOR_YOU_ON_PULL_DOWN.save(true);
        assertFalse("Following", FeedRefresh.keepPull(new FeedFollowFragment()));
        assertFalse("no fragment", FeedRefresh.keepPull(null));
    }

    /** For You's page as the pull layout meets it: a fragment that hands out its view. */
    public static final class ForYouPage extends FeedRecommendFragment {
        private final View view;

        ForYouPage(View view) {
            this.view = view;
        }

        public View getView() {
            return view;
        }
    }

    /** #761: the pull was kept after it let go, so the spinner and Home still moved for nothing. */
    @Test public void aPullOnForYouNeverStartsAndOtherFeedsKeepTheirs() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout forYou = new FrameLayout(activity);
        FrameLayout between = new FrameLayout(activity);
        FrameLayout pull = new FrameLayout(activity);
        forYou.addView(between);
        between.addView(pull);
        FrameLayout following = new FrameLayout(activity);
        FeedRefresh.forYouIs(new ForYouPage(forYou));

        assertTrue("switch off", FeedRefresh.pullMayStart(true, pull));
        Settings.KEEP_FOR_YOU_ON_PULL_DOWN.save(true);
        assertFalse(FeedRefresh.pullMayStart(true, pull));
        assertFalse("and on the next touch", FeedRefresh.pullMayStart(true, pull));
        assertTrue("another feed", FeedRefresh.pullMayStart(true, following));
        assertTrue("no layout", FeedRefresh.pullMayStart(true, null));
        assertFalse("past the first video", FeedRefresh.pullMayStart(false, following));

        FeedRefresh.forYouIs(new ForYouPage(new FrameLayout(activity)));
        assertTrue("the page TikTok let go of", FeedRefresh.pullMayStart(true, pull));
        FeedRefresh.forYouIs(null);
        assertTrue("no page yet", FeedRefresh.pullMayStart(true, pull));
    }

    /**
     * TikTok's accessibility Previous at the top of For You reaches the refresh from the home pager
     * with the pull trigger. A real pull comes from the panel's listener: with the switch on it ends
     * at the listener before it gets here, and with the switch off it goes on.
     */
    @Test public void aPullTheHomePagerHandsOnIsKeptWithThePullSwitch() {
        assertTrue("switch off", FeedRefresh.allowRefresh(Trigger.PULL_DOWN_REFRESH));
        Settings.KEEP_FOR_YOU_ON_PULL_DOWN.save(true);
        assertFalse(FeedRefresh.allowRefresh(Trigger.PULL_DOWN_REFRESH));
        FeedRefresh.refreshFromWrapper();
        assertTrue("TikTok's own reload with the pull trigger", FeedRefresh.allowRefresh(Trigger.PULL_DOWN_REFRESH));
    }

    /** A reload TikTok asks for itself, like the one after you block the creator on screen. */
    @Test public void tikToksOwnReloadGoesOnAndItsMarkIsSpentByOneAsk() {
        Settings.KEEP_FOR_YOU_ON_TAB_TAP.save(true);
        FeedRefresh.refreshFromWrapper();
        assertTrue("the reload after a block", FeedRefresh.allowRefresh(Trigger.CLICK_BOTTOM));
        assertFalse("the next Home tap", FeedRefresh.allowRefresh(Trigger.CLICK_BOTTOM));
    }

    @Test public void aTriggerTheSwitchesDontNameAlwaysRefreshes() {
        Settings.KEEP_FOR_YOU_ON_TAB_TAP.save(true);
        Settings.KEEP_FOR_YOU_ON_PULL_DOWN.save(true);
        assertTrue(FeedRefresh.allowRefresh(Trigger.SOMETHING_NEW));
        assertTrue(FeedRefresh.allowRefresh(null));
        assertTrue("a name alone is not TikTok's trigger", FeedRefresh.allowRefresh("CLICK_BOTTOM"));
    }

    @Test public void theExportCountsEveryKindOfAnswer() {
        int[] found = new int[1];
        HookStatus.setLineWriter((family, count, missing, truncated, firstMiss) -> {
            if (FeedRefresh.FAMILY.equals(family)) found[0] = count;
            return family;
        });
        try {
            Settings.KEEP_FOR_YOU_ON_TAB_TAP.save(true);
            Settings.KEEP_FOR_YOU_ON_PULL_DOWN.save(true);
            FeedRefresh.allowRefresh(Trigger.CLICK_BOTTOM);
            HookStatus.report();
            assertEquals("the ask and the kept tap", 2, found[0]);
            FeedRefresh.allowRefresh(Trigger.PULL_DOWN_REFRESH);
            HookStatus.report();
            assertEquals("and the kept Previous at the top", 3, found[0]);
            FeedRefresh.refreshFromWrapper();
            FeedRefresh.allowRefresh(Trigger.CLICK_BOTTOM);
            HookStatus.report();
            assertEquals("and TikTok's own reload", 4, found[0]);
            FeedRefresh.keepPull(new FeedRecommendFragment());
            HookStatus.report();
            assertEquals("and the pull and the pull kept at the panel", 6, found[0]);
        } finally {
            HookStatus.setLineWriter(null);
        }
    }
}
