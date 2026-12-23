package app.morphe.extension.tiktok.interaction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.interaction.VideoFitTest.PagesViewPager;
import app.morphe.extension.tiktok.interaction.VideoFitTest.Result;
import app.morphe.extension.tiktok.navigation.ForYouTabSettingsShortcut;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.PlaybackPreferenceCategory;

import com.ss.android.ugc.aweme.detail.ui.DetailActivity;
import com.ss.android.ugc.aweme.main.MainActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * #647: with Fit on, a 9:16 video in the main feed was centred in a page that runs up under the
 * status bar, so its top sat behind For You and Following. Keep the video below the top tabs
 * centres it in the room under the tabs instead, and fits it to that room when it's too tall.
 * Where the tabs end is read from a tab TikTok bound. With none showing it's worked out at xxhdpi,
 * where the status bar is 24 dp before the window has insets and the strip of tabs 58 dp, so the
 * tabs end 82 dp, 246 pixels, down the window.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "xxhdpi")
public class FitBelowTopTabsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class TestActivity extends PreferenceActivity {
        @Override public void onCreate(android.os.Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
            super.onCreate(state);
        }
    }

    /** Where the tabs end with no tab to read: (24 dp of status bar + 58 dp of tabs) at 3 pixels a dp. */
    private static final int TABS = (24 + 58) * 3;

    private boolean wasEnabled;

    @Before public void enable() {
        wasEnabled = SettingsStatus.videoFitEnabled;
        SettingsStatus.videoFitEnabled = true;
    }

    @After public void reset() {
        SettingsStatus.videoFitEnabled = wasEnabled;
        Settings.FIT_BELOW_TOP_TABS.resetToDefault();
        Settings.FIT_VIDEO_TO_SCREEN.resetToDefault();
        Settings.FILL_VIDEO_TO_SCREEN.resetToDefault();
        VideoFit.resetReportForTests();
    }

    @Test public void theRoomHeldBackIsThePartOfTheTabsOverTheSpace() {
        assertEquals(246, TABS);
        assertEquals("a page from the top of the window", TABS, VideoFit.topReserve(TABS, 0, 2136));
        assertEquals("a page laid out under the status bar", TABS - 72, VideoFit.topReserve(TABS, 72, 2136));
        assertEquals("a space below the tabs", 0, VideoFit.topReserve(TABS, 300, 2136));
        assertEquals("a space too short to be the feed's page", 0, VideoFit.topReserve(TABS, 0, 600));
        assertEquals(TABS, VideoFit.topReserve(TABS, -50, 2136));
    }

    @Test public void aMainFeedVideoStartsUnderTheTabs() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            FrameLayout container = new FrameLayout(activity);
            View video = new View(activity);
            container.addView(video);
            container.layout(0, 0, 1080, 2136);
            video.setLayoutParams(new FrameLayout.LayoutParams(1080, 1800));
            Settings.FIT_VIDEO_TO_SCREEN.save(true);

            // Off: the video fits the window, so it keeps TikTok's result, its top at 168.
            Result own = new Result(1080, 1800, 0f, 0f, null);
            assertSame(own, VideoFit.fitted(video, own));

            Settings.FIT_BELOW_TOP_TABS.save(true);
            // Centred in the window by gravity, then down by half the 246: its top at 168 + 123,
            // in the middle of the 1890 under the tabs.
            Result lowered = (Result) VideoFit.fitted(video, new Result(1080, 1800, 0f, 0f, null));
            assertEquals(1080, lowered.getWidth());
            assertEquals(1800, lowered.getHeight());
            assertEquals(Float.valueOf(0f), lowered.getTranslateX());
            assertEquals(Float.valueOf(123f), lowered.getTranslateY());
            assertEquals(android.view.Gravity.CENTER,
                    ((FrameLayout.LayoutParams) video.getLayoutParams()).gravity);

            // A 9:16 video is taller than the 1890 under the tabs: fitted to that room, its top
            // right at 246.
            Result nineBySixteen = (Result) VideoFit.fitted(video, new Result(1080, 1920, 0f, 0f, null));
            assertEquals(1063, nineBySixteen.getWidth());
            assertEquals(2136 - TABS, nineBySixteen.getHeight());
            assertEquals(Float.valueOf(123f), nineBySixteen.getTranslateY());
            Result tall = (Result) VideoFit.fitted(video, new Result(1080, 2040, 0f, 0f, null));
            assertEquals(1001, tall.getWidth());
            assertEquals(2136 - TABS, tall.getHeight());

            // A landscape video centred in the window is far below the tabs already.
            Result wide = new Result(1080, 608, 0f, 0f, null);
            assertSame(wide, VideoFit.fitted(video, wide));

            // A container that can't centre: placed by the offsets, in the middle of the room.
            LinearLayout plain = new LinearLayout(activity);
            View inPlain = new View(activity);
            plain.addView(inPlain);
            plain.layout(0, 0, 1080, 2136);
            inPlain.setLayoutParams(new LinearLayout.LayoutParams(1080, 1800));
            Result placed = (Result) VideoFit.fitted(inPlain, new Result(1080, 1800, 0f, 0f, null));
            assertEquals(Float.valueOf(0f), placed.getTranslateX());
            assertEquals(Float.valueOf(TABS + (2136 - TABS - 1800) / 2f), placed.getTranslateY());
        }
    }

    /**
     * The strip TikTok draws decides, not a guess: tabs that end at 238 on a page from the top of
     * the window hold back 238, the S22's figure, and a hidden strip falls back to the guess.
     */
    @Test public void aBoundTabSaysWhereTheTabsEnd() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            // Straight on the decor, as TikTok's home runs from the top of the window, so window
            // positions are the layout's own and not under the stub's bar.
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            FrameLayout home = new FrameLayout(activity);
            PagesViewPager pager = new PagesViewPager(activity);
            FrameLayout page = new FrameLayout(activity);
            FrameLayout space = new FrameLayout(activity);
            View video = new View(activity);
            FrameLayout bar = new FrameLayout(activity);
            FrameLayout strip = new FrameLayout(activity);
            View tab = new View(activity);
            decor.addView(home);
            home.addView(pager);
            pager.addView(page);
            page.addView(space);
            space.addView(video);
            home.addView(bar);
            bar.addView(strip);
            strip.addView(tab);
            decor.layout(0, 0, 1080, 2340);
            home.layout(0, 0, 1080, 2340);
            pager.layout(0, 0, 1080, 2340);
            page.layout(0, 0, 1080, 2340);
            space.layout(0, 0, 1080, 2340);
            // A bar from the top of the window with the strip under its 75 pixel status bar, and
            // the tab's label inside the strip.
            bar.layout(0, 0, 1080, 238);
            strip.layout(0, 75, 1080, 238);
            tab.layout(400, 40, 600, 120);
            video.setLayoutParams(new FrameLayout.LayoutParams(1080, 1920));
            Settings.FIT_VIDEO_TO_SCREEN.save(true);
            Settings.FIT_BELOW_TOP_TABS.save(true);
            ForYouTabSettingsShortcut.onTopTab(tab, "Following");
            assertSame(tab, ForYouTabSettingsShortcut.shownTopTab(video));

            // 1920 fits the 2102 under the tabs, but centred its top is at 210, under them.
            Result lowered = (Result) VideoFit.fitted(video, new Result(1080, 1920, 0f, 0f, null));
            assertEquals(1920, lowered.getHeight());
            assertEquals(Float.valueOf(119f), lowered.getTranslateY());

            tab.setVisibility(View.GONE);
            Result guessed = (Result) VideoFit.fitted(video, new Result(1080, 1920, 0f, 0f, null));
            assertEquals(Float.valueOf(TABS / 2f), guessed.getTranslateY());
        }
    }

    /**
     * The feed sizes the next page before it scrolls in, while that page sits a screen further
     * down the pager, and a page laid out under the status bar holds back only the tabs.
     */
    @Test public void aPageIsMeasuredFromThePagerNotTheWindow() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            PagesViewPager pager = new PagesViewPager(activity);
            FrameLayout page = new FrameLayout(activity);
            FrameLayout space = new FrameLayout(activity);
            View video = new View(activity);
            pager.addView(page);
            page.addView(space);
            space.addView(video);
            pager.layout(0, 0, 1080, 2136);
            page.layout(0, 2136, 1080, 4272);
            space.layout(0, 0, 1080, 2136);
            video.setLayoutParams(new FrameLayout.LayoutParams(1080, 1800));
            Settings.FIT_VIDEO_TO_SCREEN.save(true);
            Settings.FIT_BELOW_TOP_TABS.save(true);

            Result next = (Result) VideoFit.fitted(video, new Result(1080, 1800, 0f, 0f, null));
            assertEquals(Float.valueOf(123f), next.getTranslateY());

            // Under the status bar: 2064 high from 72 down, so 174 of tabs over it. Centred, the
            // video's top would be at 72 + 132; moved down by 87 it starts at 291.
            space.layout(0, 72, 1080, 2136);
            Result under = (Result) VideoFit.fitted(video, new Result(1080, 1800, 0f, 0f, null));
            assertEquals(1800, under.getHeight());
            assertEquals(Float.valueOf(87f), under.getTranslateY());
        }
    }

    /**
     * The feed sizes a page it took out of the pager before putting it back. Out of the pager the
     * page is its own root and still holds the top it had there, two screens down here. Counted,
     * it held nothing back, and TikTok's own placement stayed with the video's top behind the tabs.
     */
    @Test public void aPageOutOfThePagerIsMeasuredFromItsOwnTop() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            FrameLayout cell = new FrameLayout(activity);
            FrameLayout space = new FrameLayout(activity);
            View video = new View(activity);
            cell.addView(space);
            space.addView(video);
            cell.layout(0, 4272, 1080, 6408);
            space.layout(0, 75, 1080, 2136);
            video.setLayoutParams(new FrameLayout.LayoutParams(1080, 1800));
            Settings.FIT_VIDEO_TO_SCREEN.save(true);
            Settings.FIT_BELOW_TOP_TABS.save(true);

            // 2061 high from 75 down, so 171 of the tabs over it. Centred, the video's top would
            // be at 75 + 130, under them, so it moves down by half of 171.
            Result lowered = (Result) VideoFit.fitted(video, new Result(1080, 1800, 0f, 0f, null));
            assertEquals(1800, lowered.getHeight());
            assertEquals(Float.valueOf(85.5f), lowered.getTranslateY());
        }
    }

    @Test public void onlyFitInTheMainFeedHoldsAnythingBack() {
        Settings.FIT_BELOW_TOP_TABS.save(true);
        for (Class<? extends android.app.Activity> type : java.util.List.of(DetailActivity.class, android.app.Activity.class)) {
            try (var controller = Robolectric.buildActivity(type).setup()) {
                var activity = controller.get();
                Utils.setContext(activity);
                FrameLayout container = new FrameLayout(activity);
                View video = new View(activity);
                container.addView(video);
                container.layout(0, 0, 1080, 2136);
                video.setLayoutParams(new FrameLayout.LayoutParams(1080, 1920));
                Settings.FIT_VIDEO_TO_SCREEN.save(true);
                Result own = new Result(1080, 1920, 0f, 0f, null);
                assertSame(type.getName(), own, VideoFit.fitted(video, own));
            }
        }
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            FrameLayout container = new FrameLayout(activity);
            View video = new View(activity);
            container.addView(video);
            container.layout(0, 0, 1080, 2136);
            video.setLayoutParams(new FrameLayout.LayoutParams(1080, 1920));
            // Fill covers the whole page, tabs and all, as it did.
            Settings.FIT_VIDEO_TO_SCREEN.save(false);
            Settings.FILL_VIDEO_TO_SCREEN.save(true);
            Result filled = (Result) VideoFit.fitted(video, new Result(1080, 1920, 0f, 0f, null));
            assertEquals(2136, filled.getHeight());
            assertEquals(Float.valueOf(0f), filled.getTranslateY());
        }
    }

    /** The page laid out at a new size moves the video again, as TikTok hands nothing over. */
    @Test public void aNewPageSizeMovesTheVideoAgain() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            FrameLayout page = new FrameLayout(activity);
            FrameLayout space = new FrameLayout(activity);
            View video = new View(activity);
            page.addView(space);
            space.addView(video);
            page.layout(0, 0, 1080, 2400);
            space.layout(0, 0, 1080, 2136);
            video.setLayoutParams(new FrameLayout.LayoutParams(1080, 1800));
            Settings.FIT_VIDEO_TO_SCREEN.save(true);
            Settings.FIT_BELOW_TOP_TABS.save(true);
            Result lowered = (Result) VideoFit.fitted(video, new Result(1080, 1800, 0f, 0f, null));
            // TikTok writes the copy's offset into the view.
            video.setTranslationY(lowered.getTranslateY());

            // Taller: centred, the video's top is at 300, under the tabs anyway.
            space.layout(0, 0, 1080, 2400);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(0f, video.getTranslationY(), 0f);
            assertEquals(1800, video.getLayoutParams().height);

            // Back to the phone's page: down again.
            space.layout(0, 0, 1080, 2136);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(123f, video.getTranslationY(), 0f);

            // An offset anything else gave the video since is that one's, and stays.
            video.setTranslationY(7f);
            space.layout(0, 0, 1080, 2400);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(7f, video.getTranslationY(), 0f);
        }
    }

    /** TikTok's own way with the video over its comments ({@code LX/1Wkj} on 48.3.3). */
    private static final class OverComments {
        private final View video;
        private Float remembered;

        OverComments(View video) {
            this.video = video;
        }

        /** Where the video stood, read off it once, the first time it's asked for. */
        private float rest() {
            if (remembered == null) remembered = video.getTranslationY();
            return VideoFit.restingOffset(video, remembered);
        }

        /** The sheet {@code open} of the way up, which has the video 400 pixels over its middle at the top. */
        void at(float open) {
            video.setTranslationY(rest() - (rest() + 400f) * open);
        }
    }

    /**
     * The blank TikTok keeps over a video goes while its comments are open, and the fit is worked
     * out again for the taller space. TikTok reads the video's offset once and goes back to it at
     * every close: read after that, the video came back 37 pixels low and stayed there.
     */
    @Test public void aVideoComesBackFromTheCommentsWhereItWas() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            Settings.FIT_VIDEO_TO_SCREEN.save(true);
            Settings.FIT_BELOW_TOP_TABS.save(true);
            var main = Shadows.shadowOf(android.os.Looper.getMainLooper());
            for (boolean readsLate : new boolean[]{true, false}) {
                for (boolean blankBackFirst : new boolean[]{true, false}) {
                    String when = "read late " + readsLate + ", blank back first " + blankBackFirst;
                    FrameLayout page = new FrameLayout(activity);
                    FrameLayout space = new FrameLayout(activity);
                    View video = new View(activity);
                    page.addView(space);
                    space.addView(video);
                    page.layout(0, 0, 1080, 2400);
                    space.layout(0, 75, 1080, 2136);
                    video.setLayoutParams(new FrameLayout.LayoutParams(1080, 1800));
                    Result lowered = (Result) VideoFit.fitted(video, new Result(1080, 1800, 0f, 0f, null));
                    video.setTranslationY(lowered.getTranslateY());
                    float own = (TABS - 75) / 2f;
                    assertEquals(own, video.getTranslationY(), 0f);
                    OverComments comments = new OverComments(video);
                    for (int time = 1; time <= 3; time++) {
                        if (!readsLate) comments.at(0f);
                        space.layout(0, 0, 1080, 2136);
                        main.idle();
                        comments.at(0f);
                        comments.at(0.5f);
                        comments.at(1f);
                        assertEquals(when + ": over the comments", -400f, video.getTranslationY(), 0.01f);
                        comments.at(0.5f);
                        if (blankBackFirst) {
                            space.layout(0, 75, 1080, 2136);
                            main.idle();
                        }
                        comments.at(0f);
                        if (!blankBackFirst) {
                            space.layout(0, 75, 1080, 2136);
                            main.idle();
                        }
                        assertEquals(when + ", time " + time, own, video.getTranslationY(), 0.01f);
                    }
                    // An offset that never came from here is TikTok's own.
                    assertEquals(7f, VideoFit.restingOffset(video, 7f), 0f);
                }
            }
            assertEquals("a video this never fitted", 81.5f, VideoFit.restingOffset(new View(activity), 81.5f), 0f);
        }
    }

    @Test public void theRowSitsUnderFillATallScreenInstead() {
        try (var controller = Robolectric.buildActivity(TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            PreferenceScreen screen = activity.getPreferenceManager().createPreferenceScreen(activity);
            activity.setPreferenceScreen(screen);
            new PlaybackPreferenceCategory(activity, screen);
            android.preference.Preference tall = screen.findPreference(Settings.FIT_FILLS_TALL_SCREEN.key);
            android.preference.Preference row = screen.findPreference("fit_below_top_tabs");
            assertNotNull("the Keep the video below the top tabs row is missing", row);
            assertEquals("Keep the video below the top tabs", String.valueOf(row.getTitle()));
            assertEquals(tall.getOrder() + 1, row.getOrder());
            assertEquals(Boolean.FALSE, Settings.FIT_BELOW_TOP_TABS.defaultValue);
        }
    }
}
