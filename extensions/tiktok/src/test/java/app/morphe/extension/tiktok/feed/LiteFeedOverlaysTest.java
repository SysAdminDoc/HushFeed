/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * #628: the Feed screen's hide switches on a TikTok Lite feed cell. Each button in the right
 * column goes with its own switch, a count goes on its own with the counts switch, the caption
 * and the search suggestion go with theirs, and turning a switch off puts back only what was
 * hidden here.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiteFeedOverlaysTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /**
     * The switches, the right column's six first in its order. Built once the settings context is
     * up, never in a static field, whose failed start would break Settings for the whole sandbox.
     */
    private static BooleanSetting[] switches() {
        return new BooleanSetting[]{
                Settings.HIDE_RAIL_FOLLOW, Settings.HIDE_RAIL_LIKE, Settings.HIDE_RAIL_COMMENTS,
                Settings.HIDE_RAIL_FAVOURITE, Settings.HIDE_RAIL_SHARE, Settings.HIDE_RAIL_MUSIC,
                Settings.HIDE_RAIL_COUNTS, Settings.HIDE_FEED_CAPTION, Settings.HIDE_BOTTOM_SEARCH_BAR,
                Settings.HIDE_DETAIL_COMMENT_BAR, Settings.LITE_FAVORITES_FOR_SAVE
        };
    }

    private BooleanSetting[] switches;
    private Context context;
    private FrameLayout cell;
    private View avatar, like, comment, favorite, save, share, disc, caption, search;
    private TextView likeCount, commentCount;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        switches = switches();
        for (BooleanSetting setting : switches) setting.save(false);
        String main = context.getPackageName();
        // Lite's edit filter module: the app's own package with the module's name after it.
        String module = main + ".df_edit_filter";
        LiteFeedOverlays.resolveForTests(module, LiteFeedOverlays.AVATAR_ID, 0x790a0478);
        LiteFeedOverlays.resolveForTests(main, LiteFeedOverlays.LIKE_ID, 0x7f0900fc);
        LiteFeedOverlays.resolveForTests(main, LiteFeedOverlays.COMMENT_ID, 0x7f0900d7);
        LiteFeedOverlays.resolveForTests(module, LiteFeedOverlays.FAVORITE_ID, 0x790a0241);
        LiteFeedOverlays.resolveForTests(module, LiteFeedOverlays.SAVE_ID, 0x790a0242);
        LiteFeedOverlays.resolveForTests(module, LiteFeedOverlays.SHARE_ID, 0x790a0444);
        LiteFeedOverlays.resolveForTests(module, LiteFeedOverlays.MUSIC_DISC_ID, 0x790a07cc);
        LiteFeedOverlays.resolveForTests(module, LiteFeedOverlays.COUNT_ID, 0x790a0284);
        LiteFeedOverlays.resolveForTests(module, LiteFeedOverlays.CAPTION_ID, 0x790a030b);
        LiteFeedOverlays.resolveForTests(module, LiteFeedOverlays.RELATED_SEARCH_ID, 0x790a044d);

        // Lite's cell: a right column of buttons, each an icon over a count, then the caption
        // and the search suggestion line.
        cell = new FrameLayout(context);
        LinearLayout rail = new LinearLayout(context);
        rail.setOrientation(LinearLayout.VERTICAL);
        cell.addView(rail);
        avatar = button(rail, 0x790a0478, null);
        likeCount = new TextView(context);
        like = button(rail, 0x7f0900fc, likeCount);
        commentCount = new TextView(context);
        comment = button(rail, 0x7f0900d7, commentCount);
        favorite = button(rail, 0x790a0241, new TextView(context));
        save = button(rail, 0x790a0242, new TextView(context));
        share = button(rail, 0x790a0444, new TextView(context));
        disc = button(rail, 0x790a07cc, null);
        caption = new TextView(context);
        caption.setId(0x790a030b);
        cell.addView(caption);
        search = new LinearLayout(context);
        search.setId(0x790a044d);
        cell.addView(search);
    }

    @After
    public void tearDown() {
        for (BooleanSetting setting : switches) setting.save(false);
        LiteFeedOverlays.apply(cell);
    }

    private View button(LinearLayout rail, int id, TextView count) {
        FrameLayout button = new FrameLayout(context);
        button.setId(id);
        button.addView(new View(context));
        if (count != null) {
            count.setId(0x790a0284);
            button.addView(count);
        }
        rail.addView(button);
        return button;
    }

    private void assertShown(String what, View view, boolean shown) {
        assertEquals(what, shown ? View.VISIBLE : View.GONE, view.getVisibility());
    }

    @Test
    public void nothingIsHiddenWithEverySwitchOff() {
        LiteFeedOverlays.apply(cell);
        for (View view : new View[]{avatar, like, comment, favorite, share, disc, caption, search, likeCount}) {
            assertShown("a view went with every switch off", view, true);
        }
    }

    @Test
    public void eachRightColumnButtonGoesWithItsOwnSwitchAndComesBack() {
        View[] buttons = {avatar, like, comment, favorite, share, disc};
        for (int i = 0; i < buttons.length; i++) {
            switches[i].save(true);
            LiteFeedOverlays.apply(cell);
            for (int j = 0; j < buttons.length; j++) {
                assertShown(switches[i].key + " on, button " + j, buttons[j], i != j);
            }
            switches[i].save(false);
            LiteFeedOverlays.apply(cell);
            assertShown(switches[i].key + " off again", buttons[i], true);
        }
    }

    /** Lite puts one of the two in the column, by account, and one switch takes either (#860). */
    @Test
    public void saveGoesWithTheFavoritesSwitch() {
        favorite.setVisibility(View.GONE);
        Settings.HIDE_RAIL_FAVOURITE.save(true);
        LiteFeedOverlays.apply(cell);
        assertShown("the Save button", save, false);
        Settings.HIDE_RAIL_FAVOURITE.save(false);
        LiteFeedOverlays.apply(cell);
        assertShown("the Save button", save, true);
        assertShown("Favorites, which Lite hadn't shown", favorite, false);
    }

    @Test
    public void favoritesTakeSavesPlaceOnlyWithTheSwitchOn() {
        for (int mode = 0; mode <= 5; mode++) assertEquals(mode, LiteFeedOverlays.saveMode(mode));
        Settings.LITE_FAVORITES_FOR_SAVE.save(true);
        int[] answered = {0, 1, 3, 3, 3, 5};
        for (int mode = 0; mode <= 5; mode++) {
            assertEquals("mode " + mode, answered[mode], LiteFeedOverlays.saveMode(mode));
        }
    }

    @Test
    public void theCommentBarGoesAgainEachTimeLiteShowsItAndComesBackWithTheSwitchOff() {
        LinearLayout bar = new LinearLayout(context);
        LiteFeedOverlays.commentBar(bar);
        assertShown("the bar with the switch off", bar, true);
        Settings.HIDE_DETAIL_COMMENT_BAR.save(true);
        LiteFeedOverlays.commentBar(bar);
        assertShown("the bar as Lite makes it", bar, false);

        // The video allows comments, so Lite shows the bar and lays it out.
        bar.setVisibility(View.VISIBLE);
        bar.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(150, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, 1080, 150);
        assertShown("the bar after Lite showed it", bar, false);

        Settings.HIDE_DETAIL_COMMENT_BAR.save(false);
        bar.layout(0, 0, 1080, 160);
        assertShown("the bar with the switch off again", bar, true);
        LiteFeedOverlays.commentBar(null);
    }

    @Test
    public void countsGoOnTheirOwnAndTheButtonsStay() {
        Settings.HIDE_RAIL_COUNTS.save(true);
        LiteFeedOverlays.apply(cell);
        assertShown("the like count", likeCount, false);
        assertShown("the comment count", commentCount, false);
        assertShown("the like button", like, true);
        assertShown("the comment button", comment, true);

        // A hidden button takes its count along, so the count isn't hidden a second time and
        // comes back with the button.
        Settings.HIDE_RAIL_COUNTS.save(false);
        Settings.HIDE_RAIL_LIKE.save(true);
        LiteFeedOverlays.apply(cell);
        assertShown("the like button", like, false);
        assertShown("the like count, under its hidden button", likeCount, true);
        assertShown("the comment count", commentCount, true);
    }

    @Test
    public void theCaptionAndTheSearchSuggestionGoWithTheirSwitches() {
        Settings.HIDE_FEED_CAPTION.save(true);
        LiteFeedOverlays.apply(cell);
        assertShown("the caption", caption, false);
        assertShown("the search suggestion", search, true);

        Settings.HIDE_BOTTOM_SEARCH_BAR.save(true);
        LiteFeedOverlays.apply(cell);
        assertShown("the search suggestion", search, false);

        Settings.HIDE_FEED_CAPTION.save(false);
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(false);
        LiteFeedOverlays.apply(cell);
        assertShown("the caption", caption, true);
        assertShown("the search suggestion", search, true);
    }

    @Test
    public void aViewLiteHadPutAwayIsLeftAsLiteLeftIt() {
        search.setVisibility(View.GONE);
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(true);
        LiteFeedOverlays.apply(cell);
        Settings.HIDE_BOTTOM_SEARCH_BAR.save(false);
        LiteFeedOverlays.apply(cell);
        assertShown("a suggestion Lite had nothing for came back", search, false);
    }

    @Test
    public void aButtonLiteShowsAgainOnTheNextVideoGoesAgainOnTheCellsNextLayout() {
        Settings.HIDE_RAIL_SHARE.save(true);
        LiteFeedOverlays.install(cell);
        assertShown("the share button, as the cell is built", share, false);

        // Lite binds the next video and shows the button again.
        share.setVisibility(View.VISIBLE);
        cell.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        cell.layout(0, 0, 1080, 1920);
        assertShown("the share button after the cell's next layout", share, false);
    }
}
