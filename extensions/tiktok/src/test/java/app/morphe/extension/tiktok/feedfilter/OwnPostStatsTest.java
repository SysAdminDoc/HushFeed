/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.ss.android.ugc.aweme.feed.model.AwemeStatistics;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.profile.OwnVideoStats;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Keep stats of your videos (#690) rides the profile list's read: with the switch on, your own
 * posts in your own profile's list are noted with their counts, someone else's profile is passed
 * over, the list keeps every post, and a post that breaks never breaks the read.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OwnPostStatsTest {
    private static final String ME = "100";
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Before public void setUp() throws Exception {
        SignedInUser.idForTests = ME;
        stats("fileForTests").set(null, new File(folder.getRoot(), "stats.json"));
        reset();
        FeedItemsFilter.resetDiagnosticsForTests();
    }

    @After public void tearDown() throws Exception {
        Settings.OWN_VIDEO_STATS.resetToDefault();
        SignedInUser.idForTests = null;
        stats("fileForTests").set(null, null);
        reset();
    }

    private static CreatorExceptionsTest.Item post(String aid, String authorUid, long views) {
        CreatorExceptionsTest.Item item = new CreatorExceptionsTest.Item(aid);
        item.author.uid = authorUid;
        item.stats.views = views;
        item.createTime = 1_700_000_000L;
        return item;
    }

    private static FeedItemList profile(String uid, Object... items) {
        FeedItemList list = new FeedItemList();
        list.items = new ArrayList<>(Arrays.asList(items));
        list.dataUserId = uid;
        return list;
    }

    private static List<String> noted() {
        List<String> out = new ArrayList<>();
        for (OwnVideoStats.Video video : OwnVideoStats.videos(ME)) {
            out.add(video.id + "=" + video.latest().views);
        }
        return out;
    }

    @Test public void yourOwnPostsAreNotedOnlyWithTheSwitchOn() {
        FeedItemsFilter.filter(profile(ME, post("1", ME, 500)));
        assertTrue("off by default, nothing noted", noted().isEmpty());

        Settings.OWN_VIDEO_STATS.save(true);
        FeedItemList list = profile(ME, post("2", ME, 900), post("3", "200", 40));
        FeedItemsFilter.filter(list);
        assertEquals("only your own post, with the count TikTok sent", List.of("2=900"), noted());
        assertEquals("the list keeps every post", 2, list.items.size());
    }

    @Test public void someoneElsesProfileIsPassedOver() {
        Settings.OWN_VIDEO_STATS.save(true);
        FeedItemsFilter.filter(profile("200", post("4", ME, 900)));
        assertTrue(noted().isEmpty());

        SignedInUser.idForTests = null;
        FeedItemsFilter.filter(profile(ME, post("5", ME, 900)));
        assertTrue("signed out, nothing is noted", noted().isEmpty());
    }

    @Test public void aListIsLookedAtOnceAMinuteAndABrokenPostIsSkipped() {
        Settings.OWN_VIDEO_STATS.save(true);
        AtomicInteger reads = new AtomicInteger();
        CreatorExceptionsTest.Item counted = new CreatorExceptionsTest.Item("6") {
            @Override public String getAid() {
                if (calledFromStats()) reads.incrementAndGet();
                return super.getAid();
            }
        };
        counted.author.uid = ME;
        CreatorExceptionsTest.Item broken = new CreatorExceptionsTest.Item("7") {
            @Override public AwemeStatistics getStatistics() {
                if (calledFromStats()) throw new IllegalStateException("not loaded");
                return super.getStatistics();
            }
        };
        broken.author.uid = ME;
        FeedItemList list = profile(ME, broken, counted);
        FeedItemsFilter.filter(list);
        FeedItemsFilter.filter(list);
        assertEquals("the second read within a minute is passed over", 1, reads.get());
        assertEquals("the broken post is skipped, the next one still noted", List.of("6=5000"), noted());
    }

    /** Whether OwnVideoStats is the caller, so the filter's own reads of the post don't count. */
    private static boolean calledFromStats() {
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            if (frame.getClassName().equals(OwnVideoStats.class.getName())) return true;
        }
        return false;
    }

    private static Field stats(String name) throws Exception {
        Field field = OwnVideoStats.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void reset() throws Exception {
        Method reset = OwnVideoStats.class.getDeclaredMethod("resetForTests");
        reset.setAccessible(true);
        reset.invoke(null);
    }
}
