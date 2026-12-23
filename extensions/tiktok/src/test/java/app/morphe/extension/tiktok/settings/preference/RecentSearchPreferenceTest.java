/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */

package app.morphe.extension.tiktok.settings.preference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.morphe.extension.tiktok.SettingsContextRule;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RecentSearchPreferenceTest {
    @Rule public final SettingsContextRule context = new SettingsContextRule();

    /** The settings list gives a row's view to another row once one is gone, as after its bin is tapped. */
    @Test public void aRowTakenOverByAnotherSearchSaysAndForgetsThatOne() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup list = new FrameLayout(activity);
        List<String> done = new ArrayList<>();
        RecentSearchPreference first = row(activity, "new collection", done);
        RecentSearchPreference second = row(activity, "bottom bar", done);

        View view = first.getView(null, list);
        assertEquals("new collection", says((ViewGroup) view));
        assertSame(view, second.getView(view, list));
        assertEquals("bottom bar", says((ViewGroup) view));
        ((ViewGroup) view).getChildAt(2).performClick();
        view.performClick();
        assertEquals(Arrays.asList("forgot bottom bar", "searched bottom bar"), done);
    }

    private static RecentSearchPreference row(Activity activity, String query, List<String> done) {
        return new RecentSearchPreference(activity, query,
                picked -> done.add("searched " + picked), gone -> done.add("forgot " + gone));
    }

    private static String says(ViewGroup row) {
        return ((TextView) row.getChildAt(1)).getText().toString();
    }
}
