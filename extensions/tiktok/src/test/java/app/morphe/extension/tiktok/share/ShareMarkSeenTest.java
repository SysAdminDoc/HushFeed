/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.share;

import static org.junit.Assert.*;

import android.app.Activity;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.ghostmode.GhostMode;
import app.morphe.extension.tiktok.ghostmode.StorySeen;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.share.improve.pkg.AwemeSharePackage;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Mark as seen in a story's share sheet while Ghost mode hides story views (#875). */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
public class ShareMarkSeenTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    public static final class Post extends Aweme {
        private final String id;
        private final boolean story;
        public String authorUid = "42";

        Post(String id, boolean story) {
            this.id = id;
            this.story = story;
        }
        @Override public String getAid() { return id; }
        @Override public boolean getIsTikTokStory() { return story; }
    }

    /** What TikTok's send got past Ghost mode, each as "story by author". */
    private final List<String> sent = new ArrayList<>();
    private Activity activity;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setActivity(activity);
        Settings.GHOST_MODE.save(true);
        Settings.GHOST_HIDE_STORY_VIEWS.save(true);
        ShareMarkSeen.nativeForTests = (from, post) -> new ShareSaveCoverTest.Action("report");
        // TikTok's own send asks Ghost mode first, and another story's report lands in the middle.
        reporter((story, author) -> {
            assertTrue("another story slipped through", GhostMode.shouldBlockStoryView("other", author));
            if (!GhostMode.shouldBlockStoryView(story, author)) sent.add(story + " by " + author);
        });
    }

    @After public void tearDown() {
        ReflectionHelpers.callStaticMethod(StorySeen.class, "forgetForTests");
        ShareMarkSeen.nativeForTests = null;
        Settings.GHOST_MODE.resetToDefault();
        Settings.GHOST_HIDE_STORY_VIEWS.resetToDefault();
        activity.finish();
    }

    private interface Send { void report(String story, String author); }

    private static void reporter(Send send) {
        Class<?> type = ReflectionHelpers.loadClass(StorySeen.class.getClassLoader(), StorySeen.class.getName() + "$Reporter");
        ReflectionHelpers.setStaticField(StorySeen.class, "reporterForTests", java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
                    send.report((String) args[0], (String) args[1]);
                    return null;
                }));
    }

    private static List<Object> row() {
        return new ArrayList<>(Arrays.asList(new ShareSaveCoverTest.Action("save"), new ShareSaveCoverTest.Action("report")));
    }

    @Test public void aTapSendsThatStoryAloneAndOnce() {
        AwemeSharePackage sheet = new AwemeSharePackage(new Post("7001", true));
        List<?> finished = ShareMarkSeen.actions(sheet, row());
        assertEquals(3, finished.size());
        Object button = finished.get(1);
        assertEquals("Mark as seen", OwnedShareActions.label(button));
        assertTrue("nothing goes out before the tap", sent.isEmpty());
        assertTrue(GhostMode.shouldBlockStoryView("7001", "42"));

        assertTrue(OwnedShareActions.click(button, activity, sheet));
        assertEquals(List.of("7001 by 42"), sent);
        assertEquals("Marked as seen. They can see you watched this story.", ShadowToast.getTextOfLatestToast());
        assertTrue("the story is held back again after it", GhostMode.shouldBlockStoryView("7001", "42"));
        assertFalse("TikTok's own Report keeps its click", OwnedShareActions.click(finished.get(2), activity, sheet));

        List<Object> again = row();
        assertSame("a story they know you saw isn't offered again", again, ShareMarkSeen.actions(sheet, again));
    }

    @Test public void onlyAStoryGhostModeHidesGetsTheRow() {
        List<Object> nativeRow = row();
        assertSame("a video", nativeRow, ShareMarkSeen.actions(new AwemeSharePackage(new Post("1", false)), nativeRow));
        AwemeSharePackage story = new AwemeSharePackage(new Post("2", true));
        Settings.GHOST_HIDE_STORY_VIEWS.save(false);
        assertSame("TikTok told them already", nativeRow, ShareMarkSeen.actions(story, nativeRow));
        Settings.GHOST_HIDE_STORY_VIEWS.save(true);
        Settings.GHOST_MODE.save(false);
        assertSame("Ghost mode is off", nativeRow, ShareMarkSeen.actions(story, nativeRow));
        assertTrue(sent.isEmpty());
    }
}
