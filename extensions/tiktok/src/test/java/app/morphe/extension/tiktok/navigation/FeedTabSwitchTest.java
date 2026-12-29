/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Bundle;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** For You and Following trade places from the video hold menu (#732). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FeedTabSwitchTest {
    /** TikTok's tab host: its static getter, the shown tab's tag and the switch, named as obfuscated. */
    public static class Host {
        static String shown = "";
        static final List<String> opened = new ArrayList<>();

        // As 48.4.2 names them, with a String look-alike that takes a tag.
        static Host Gb3(Activity activity) { return new Host(); }
        String Hb3() { return shown; }
        String Nb3(String tag) { return tag; }
        void ac3(Bundle extras, String tag, boolean animated) { opened.add(tag); }
    }

    private Activity activity;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        FeedTabs.classes = name -> {
            if (name.equals(FeedTabs.HOST_CLASS)) return Host.class;
            throw new ClassNotFoundException(name);
        };
        Map<String, String> home = new LinkedHashMap<>();
        home.put(NavigationTabOptions.FOLLOWING, "homepage_follow");
        home.put(NavigationTabOptions.HOT, "homepage_hot");
        FeedTabs.note(home, Collections.emptySet());
    }

    @After public void tearDown() {
        FeedTabs.resetForTests();
        Host.opened.clear();
        Host.shown = "";
        activity.finish();
    }

    @Test public void forYouAndFollowingTradePlacesThroughTikToksOwnSwitch() {
        Host.shown = "homepage_hot";
        assertEquals(NavigationTabOptions.FOLLOWING, FeedTabSwitch.otherFeed(activity, null));
        assertTrue(FeedTabSwitch.open(activity, NavigationTabOptions.FOLLOWING));
        assertEquals(List.of("homepage_follow"), Host.opened);
        Host.shown = "homepage_follow";
        assertEquals(NavigationTabOptions.HOT, FeedTabSwitch.otherFeed(activity, "homepage_hot"));

        // A host that names no feed tab leaves it to where the held video's cell came from.
        Host.shown = "";
        assertEquals(NavigationTabOptions.HOT, FeedTabSwitch.otherFeed(activity, "homepage_follow"));
        assertNull(FeedTabSwitch.otherFeed(activity, null));
        assertNull("a profile's video", FeedTabSwitch.otherFeed(activity, "others_homepage"));
        Host.shown = "homepage_friends";
        assertNull(FeedTabSwitch.otherFeed(activity, null));

        // Home with no Following page has nowhere to go.
        FeedTabs.note(Map.of(NavigationTabOptions.HOT, "homepage_hot"), Collections.emptySet());
        Host.shown = "homepage_hot";
        assertNull(FeedTabSwitch.otherFeed(activity, null));
        assertNull(FeedTabSwitch.otherFeed(null, "homepage_hot"));
    }
}
