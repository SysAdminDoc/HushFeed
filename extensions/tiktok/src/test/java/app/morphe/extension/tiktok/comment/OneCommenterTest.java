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
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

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

import java.time.Duration;

/** Only comments by @name (#763): who stays, how it ends, and how the rest of the comments load. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
public class OneCommenterTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int ROW_HEIGHT = 120;

    /** TikTok's list. */
    public static final class ListView extends LinearLayout {
        ListView(Context context) {
            super(context);
            setOrientation(VERTICAL);
        }
    }

    /** TikTok's screen around one list, with the two flags its scroll listener goes by. */
    private static final class Screen {
        ListView list;
        boolean more = true, loading;
        int pages;

        Screen(ListView list) { this.list = list; }
    }

    /** A video, whose id kept its getter's name. */
    public static final class Video {
        private final String aid;

        Video(String aid) { this.aid = aid; }

        public String getAid() { return aid; }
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
    private Screen screen;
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
        CommentListScreen.host = new CommentListScreen.Host() {
            @Override Object list(Object at) { return ((Screen) at).list; }
            @Override int nextPage(Object at) {
                Screen on = (Screen) at;
                return (on.more ? 1 : 0) | (on.loading ? 2 : 0);
            }
            @Override void load(Object at) {
                ((Screen) at).loading = true;
                ((Screen) at).pages++;
            }
        };
        screen = new Screen(list);
        CommentListScreen.onCreated(screen);
    }

    @After public void tearDown() {
        OneCommenter.clear();
        CommentListScreen.forgetForTests();
        CommentSearch.setQuery("");
        Settings.COMMENT_SEARCH.save(false);
        Settings.FIND_COMMENTER.save(false);
        SettingsStatus.commentToolsEnabled = oldTools;
        // Finishing leaves the views attached, and the next test's comments share these ids.
        column.removeAllViews();
        shadowOf(Looper.getMainLooper()).idle();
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
        assertEquals(0, screen.pages);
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
        assertSame(bar(), column.getChildAt(column.indexOfChild(under) - 1));
        assertCollapsed(stranger);
        assertEquals("1 result so far", words(OneCommenter.COUNT_TAG));

        // And with both still there, the one whose rows bound last.
        OneCommenter.clear();
        column.addView(list);
        rebind(stranger, new Said("2", "300", "v1"));
        assertTrue(OneCommenter.show(theirs, "200", "@name200"));
        assertSame(bar(), column.getChildAt(column.indexOfChild(under) - 1));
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

    private TextView more(String tag) {
        return column.findViewWithTag(tag);
    }

    private static void assertReady(View more) {
        assertEquals(View.VISIBLE, more.getVisibility());
        assertTrue(more.isEnabled());
    }

    private void waitFor(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    /**
     * TikTok loads the next page only as the list scrolls, and a list narrowed shorter than the
     * screen can't. No row is bound and nothing moves here, which is what the reader is looking at.
     */
    @Test public void aListTooShortToScrollOffersTheNextPage() {
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        bind(new Said("2", "300", "v1"));
        OneCommenter.show(theirs, "200", "@name200");
        TextView more = more(OneCommenter.MORE_TAG);
        assertReady(more);
        assertEquals("nothing loads until it is asked for", 0, screen.pages);

        more.performClick();
        assertEquals("one tap, one page", 1, screen.pages);
        assertEquals(View.VISIBLE, more.getVisibility());
        assertFalse("it waits while that page loads", more.isEnabled());
        waitFor(CommentListScreen.LOOK_AGAIN_MS * 3);
        assertFalse(more.isEnabled());

        // The page is in, and none of its comments are theirs, so every row it binds is hidden.
        screen.loading = false;
        bind(new Said("3", "400", "v1"));
        assertReady(more);
        assertEquals("1 result so far", words(OneCommenter.COUNT_TAG));

        // The last page.
        more.performClick();
        screen.loading = screen.more = false;
        bind(new Said("4", "200", "v1"));
        assertEquals("2 results so far", words(OneCommenter.COUNT_TAG));
        assertEquals("there is nothing more to load", View.GONE, more.getVisibility());
        assertEquals(2, screen.pages);
    }

    @Test public void aPageThatFailsBringsTheButtonBack() {
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        OneCommenter.show(theirs, "200", "@name200");
        TextView more = more(OneCommenter.MORE_TAG);
        more.performClick();
        assertFalse(more.isEnabled());
        // No connection: TikTok says it stopped loading, and no row is bound.
        screen.loading = false;
        waitFor(CommentListScreen.LOOK_AGAIN_MS);
        assertReady(more);

        // And one TikTok never finishes doesn't take the button with it.
        more.performClick();
        waitFor(CommentListScreen.LOAD_WAIT_MS - CommentListScreen.LOOK_AGAIN_MS);
        assertFalse(more.isEnabled());
        waitFor(CommentListScreen.LOOK_AGAIN_MS * 2);
        assertReady(more);
        more.performClick();
        assertEquals(3, screen.pages);
        assertFalse("the new try gets its own wait", more.isEnabled());
    }

    @Test public void aTypedNameLoadsMoreTheSameWay() {
        Settings.COMMENT_SEARCH.save(true);
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        bind(new Said("2", "300", "v1"));
        EditText box = column.findViewWithTag(CommentSearch.FIELD_TAG);
        TextView more = more(CommentSearch.MORE_TAG);
        assertEquals("every comment is showing, so the list scrolls", View.GONE, more.getVisibility());

        box.setText("@name200");
        assertReady(more);
        more.performClick();
        assertEquals(1, screen.pages);
        assertFalse(more.isEnabled());
        screen.loading = false;
        waitFor(CommentListScreen.LOOK_AGAIN_MS);
        assertReady(more);

        // Narrowed to one person as well, the bar has the button and the box leaves it to it.
        OneCommenter.show(theirs, "200", "@name200");
        assertReady(more(OneCommenter.MORE_TAG));
        assertEquals(View.GONE, more.getVisibility());
        OneCommenter.clear();
        assertReady(more);

        box.setText("");
        assertEquals(View.GONE, more.getVisibility());
        assertEquals(View.GONE, ((View) more.getParent()).getVisibility());
    }

    /** A list no screen owns, a build whose screen moved: the bar still works, without the button. */
    @Test public void aListOfAnotherScreenHasNoButton() {
        screen.list = new ListView(activity);
        Said theirs = new Said("1", "200", "v1");
        bind(theirs);
        assertTrue(OneCommenter.show(theirs, "200", "@name200"));
        assertEquals(View.GONE, more(OneCommenter.MORE_TAG).getVisibility());
    }

    /** TikTok keeps the panel and moves it to the next video, whose comments it binds later. */
    @Test public void theNextVideoInTheSamePanelStartsOver() {
        Settings.COMMENT_SEARCH.save(true);
        Said theirs = new Said("1", "200", "v1");
        View row = bind(theirs);
        View stranger = bind(new Said("2", "300", "v1"));
        EditText box = column.findViewWithTag(CommentSearch.FIELD_TAG);
        OneCommenter.show(theirs, "200", "@name200");
        box.setText("said");

        // The same video opened again keeps what the reader set up.
        CommentListScreen.onReused(screen, new Video("v1"));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("said", box.getText().toString());
        assertTrue(OneCommenter.showing("200"));

        CommentListScreen.onReused(screen, new Video("v2"));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("", box.getText().toString());
        assertEquals("", CommentSearch.query());
        assertFalse(OneCommenter.showing("200"));
        assertNull(bar());
        assertShown(stranger);

        // One comment on the new video, and the last one's don't count with it.
        rebind(row, new Said("9", "300", "v2"));
        box.setText("said");
        assertShown(row);
        assertEquals("1 result so far", words(CommentSearch.STATUS_TAG));
    }

    /** TikTok hides the panel without taking it apart, so the box kept the keyboard over the video. */
    @Test public void closingThePanelPutsTheKeyboardAway() {
        Settings.COMMENT_SEARCH.save(true);
        bind(new Said("1", "200", "v1"));
        EditText box = column.findViewWithTag(CommentSearch.FIELD_TAG);
        InputMethodManager keyboard = activity.getSystemService(InputMethodManager.class);
        // Out of touch mode Android hands a dropped focus to the first view that takes it, which
        // would be the box again. On a phone it goes nowhere.
        column.setFocusable(true);
        assertTrue(box.requestFocus());
        keyboard.showSoftInput(box, 0);
        assertTrue(shadowOf(keyboard).isSoftInputVisible());
        box.setText("said");

        CommentListScreen.onDismissed(screen);
        assertFalse(shadowOf(keyboard).isSoftInputVisible());
        assertFalse(box.hasFocus());
        assertEquals("what was typed stays for the same video", "said", box.getText().toString());
    }
}
