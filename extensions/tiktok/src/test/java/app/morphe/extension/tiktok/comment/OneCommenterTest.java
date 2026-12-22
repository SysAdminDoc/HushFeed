/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.bytedance.ies.powerlist.page.PowerPageLoader;
import com.ss.android.ugc.aweme.comment.model.Comment;
import com.ss.android.ugc.aweme.profile.model.User;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;

/** Only comments by @name (#763): who stays, how it ends, and which pages still load by themselves. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
public class OneCommenterTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int ROW_HEIGHT = 120;

    /** TikTok's list: a RecyclerView, whose adapter and scroll state kept their names. */
    public static final class ListView extends LinearLayout {
        final ListAdapter adapter = new ListAdapter();
        int scrollState;

        ListView(Context context) {
            super(context);
            setOrientation(VERTICAL);
        }

        public Object getAdapter() { return adapter; }
        public int getScrollState() { return scrollState; }
    }

    public static final class ListAdapter {
        final PowerPageLoader loader = new PowerPageLoader();
    }

    /** What the adapter posts for a bound row near the end, hooked where the patch hooks it. */
    public static final class PageLoad implements Runnable {
        final PowerPageLoader loader;

        PageLoad(ListView list) { loader = list.adapter.loader; }

        @Override public void run() {
            if (OneCommenter.holdsNextPage(this)) return;
            loader.next++;
        }
    }

    public static final class Said extends Comment {
        private final User user = new User();
        private final String post;

        Said(String cid, String uid, String post) {
            super(cid, false);
            user.uid = uid;
            user.uniqueId = "name" + uid;
            this.post = post;
        }

        public User getUser() { return user; }
        public String getAwemeId() { return post; }
        public String getText() { return "said " + getCid(); }
    }

    private Activity activity;
    private LinearLayout column;
    private ListView list;
    private boolean oldTools;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        Utils.setActivity(activity);
        oldTools = SettingsStatus.commentToolsEnabled;
        SettingsStatus.commentToolsEnabled = true;
        Settings.FIND_COMMENTER.save(true);
        column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        list = new ListView(activity);
        column.addView(list);
        activity.setContentView(column);
    }

    @After public void tearDown() {
        OneCommenter.clear();
        CommentSearch.setQuery("");
        Settings.COMMENT_SEARCH.save(false);
        Settings.FIND_COMMENTER.save(false);
        SettingsStatus.commentToolsEnabled = oldTools;
        activity.finish();
    }

    private View bind(Said comment) {
        View row = new View(activity);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ROW_HEIGHT));
        list.addView(row);
        rebind(row, comment);
        return row;
    }

    private static void rebind(View row, Said comment) {
        CommentTools.registerCommentCell(row, comment);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void assertShown(View row) {
        assertEquals(View.VISIBLE, row.getVisibility());
        assertEquals(ROW_HEIGHT, row.getLayoutParams().height);
    }

    private static void assertCollapsed(View row) {
        assertEquals(View.GONE, row.getVisibility());
        assertEquals(0, row.getLayoutParams().height);
    }

    private View bar() {
        return column.findViewWithTag(OneCommenter.BAR_TAG);
    }

    private String words(String tag) {
        return ((TextView) column.findViewWithTag(tag)).getText().toString();
    }

    @Test public void onlyThatPersonsLoadedCommentsAndRepliesStay() {
        Said theirs = new Said("1", "200", "v1");
        View comment = bind(theirs);
        View stranger = bind(new Said("2", "300", "v1"));
        View reply = bind(new Said("3", "200", "v1"));

        assertTrue(OneCommenter.show(theirs, "200", "@name200"));

        assertShown(comment);
        assertCollapsed(stranger);
        assertShown(reply);
        assertSame("the bar goes in above the list", bar(), column.getChildAt(0));
        assertEquals("Only comments by @name200", words(OneCommenter.NAME_TAG));
        assertEquals("2 results so far", words(OneCommenter.COUNT_TAG));

        // Rows the reader scrolls to, one of them the stranger's own row handed on.
        View late = bind(new Said("4", "400", "v1"));
        assertCollapsed(late);
        rebind(stranger, new Said("5", "200", "v1"));
        assertShown(stranger);
        assertEquals("3 results so far", words(OneCommenter.COUNT_TAG));

        column.findViewWithTag(OneCommenter.CLOSE_TAG).performClick();
        assertFalse(OneCommenter.showing("200"));
        assertNull(bar());
        for (View row : new View[]{comment, stranger, reply, late}) assertShown(row);
    }

    @Test public void offLeavesTheSectionAndItsPagesAlone() {
        Settings.FIND_COMMENTER.save(false);
        Said theirs = new Said("1", "200", "v1");
        View comment = bind(theirs);
        View stranger = bind(new Said("2", "300", "v1"));
        assertFalse(OneCommenter.show(theirs, "200", "@name200"));
        assertShown(comment);
        assertShown(stranger);
        assertEquals(1, column.getChildCount());
        new PageLoad(list).run();
        assertEquals(1, list.adapter.loader.next);
    }

    @Test public void turningItOffInSettingsBringsEverythingBack() {
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        View stranger = bind(new Said("2", "300", "v1"));
        OneCommenter.show(theirs, "200", "@name200");
        assertCollapsed(stranger);
        Settings.FIND_COMMENTER.save(false);
        CommentSearch.onSettingChanged();
        assertShown(stranger);
        assertNull(bar());
    }

    @Test public void anotherVideosCommentsInTheSameListEndIt() {
        Said theirs = new Said("1", "200", "v1");
        View row = bind(theirs);
        OneCommenter.show(theirs, "200", "@name200");
        rebind(row, new Said("9", "300", "v2"));
        assertShown(row);
        assertFalse(OneCommenter.showing("200"));
        assertNull(bar());
    }

    @Test public void theBarLeavesWithItsSheet() {
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        OneCommenter.show(theirs, "200", "@name200");
        column.removeView(list);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("nothing left over the video", 0, column.getChildCount());
        assertFalse(OneCommenter.showing("200"));
    }

    /** The same video's comments open twice, the second sheet over the first. */
    @Test public void theSheetTheReaderIsInIsTheOneNarrowed() {
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        View stranger = bind(new Said("2", "300", "v1"));
        ListView under = list;
        list = new ListView(activity);
        column.addView(list);
        View again = bind(theirs);
        View strangerAgain = bind(new Said("2", "300", "v1"));

        assertTrue(OneCommenter.show(theirs, "200", "@name200"));
        assertEquals("over the sheet on top", column.indexOfChild(list) - 1, column.indexOfChild(bar()));
        assertShown(again);
        assertCollapsed(strangerAgain);
        assertShown(stranger);

        // Back on the first one, where no row has bound since.
        column.removeView(list);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(bar());
        assertTrue(OneCommenter.show(theirs, "200", "@name200"));
        assertEquals(column.indexOfChild(under) - 1, column.indexOfChild(bar()));
        assertCollapsed(stranger);
        assertEquals("1 result so far", words(OneCommenter.COUNT_TAG));

        // And with both still there, the one whose rows bound last.
        OneCommenter.clear();
        column.addView(list);
        rebind(stranger, new Said("2", "300", "v1"));
        assertTrue(OneCommenter.show(theirs, "200", "@name200"));
        assertEquals(column.indexOfChild(under) - 1, column.indexOfChild(bar()));
        assertCollapsed(stranger);
    }

    @Test public void itWorksWithTheSearchBoxAndNotInsteadOfIt() {
        Settings.COMMENT_SEARCH.save(true);
        Said first = new Said("1", "200", "v1");
        View one = bind(first);
        View two = bind(new Said("2", "200", "v1"));
        View stranger = bind(new Said("3", "300", "v1"));
        EditText box = column.findViewWithTag(CommentSearch.FIELD_TAG);
        assertNotNull(box);
        OneCommenter.show(first, "200", "@name200");
        box.setText("said 2");
        assertCollapsed(one);
        assertShown(two);
        assertCollapsed(stranger);
        OneCommenter.clear();
        assertCollapsed(one);
        assertCollapsed(stranger);
        box.setText("");
        assertShown(one);
        assertShown(stranger);
    }

    @Test public void aListWithNothingAboveItToHoldTheBarIsLeftAlone() {
        column.removeView(list);
        View held = list;
        for (int depth = 0; depth < 4; depth++) {
            FrameLayout frame = new FrameLayout(activity);
            frame.addView(held);
            held = frame;
        }
        activity.setContentView(held);
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        View stranger = bind(new Said("2", "300", "v1"));
        assertFalse(OneCommenter.show(theirs, "200", "@name200"));
        assertShown(stranger);
        assertFalse(OneCommenter.showing("200"));
    }

    /**
     * With most rows collapsed every loaded comment is near the end of the list, so TikTok would
     * load page after page until the section ran out.
     */
    @Test public void aPageWaitsForTheReader() {
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        PowerPageLoader loader = list.adapter.loader;
        PageLoad load = new PageLoad(list);
        load.run();
        assertEquals("nobody is picked, so TikTok pages as it always does", 1, loader.next);

        OneCommenter.show(theirs, "200", "@name200");
        View more = column.findViewWithTag(OneCommenter.MORE_TAG);
        assertEquals("no page is waiting yet", View.GONE, more.getVisibility());
        load.run();
        load.run();
        assertEquals("nothing loads while the list stands still", 1, loader.next);
        assertEquals(View.VISIBLE, more.getVisibility());

        more.performClick();
        assertEquals("one tap, one page", 2, loader.next);
        assertEquals(View.GONE, more.getVisibility());
        load.run();
        assertEquals(2, loader.next);
        assertEquals(View.VISIBLE, more.getVisibility());

        // Scrolling brings a page in, and then not another for a moment.
        ShadowSystemClock.advanceBy(Duration.ofMillis(OneCommenter.PAGE_GAP_MS));
        list.scrollState = 1;
        load.run();
        assertEquals(3, loader.next);
        assertEquals(View.GONE, more.getVisibility());
        load.run();
        assertEquals(3, loader.next);
        ShadowSystemClock.advanceBy(Duration.ofMillis(OneCommenter.PAGE_GAP_MS));
        load.run();
        assertEquals(4, loader.next);

        // Every list in TikTok loads through the same place. The others aren't this one's to hold.
        list.scrollState = 0;
        ListView other = new ListView(activity);
        new PageLoad(other).run();
        assertEquals(1, other.adapter.loader.next);
        assertEquals(4, loader.next);
    }

    @Test public void showingEveryoneAgainLoadsThePageThatWaited() {
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        OneCommenter.show(theirs, "200", "@name200");
        new PageLoad(list).run();
        assertEquals(0, list.adapter.loader.next);
        OneCommenter.clear();
        assertEquals("nothing else would ask for it again", 1, list.adapter.loader.next);
    }
}
