/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ListView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.ss.android.ugc.aweme.comment.model.Comment;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Show all replies, against a list that pages the way TikTok's does. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "en")
public class AllRepliesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final int VIEW_REPLIES = 0, VIEW_MORE = 1, HIDE = 2, LOADING = 3;

    /** The row under a comment. TikTok puts a new one in the list for every change. */
    private static final class More {
        final Comment parent;
        final int shown, state;

        More(Comment parent, int shown, int state) {
            this.parent = parent;
            this.shown = shown;
            this.state = state;
        }
    }

    /** What a page of replies answers with. */
    public static final class Answer {
        public Integer status_code;

        Answer(int status) { status_code = status; }
    }

    /** TikTok's list: one thread, its replies in pages, each taking a moment to arrive. */
    private final class Sheet {
        final ListView list;
        final Comment thread;
        final List<Object> rows = new ArrayList<>();
        final List<Long> taps = new ArrayList<>();
        final int total;
        int loaded;
        /** The page number that fails, or none. */
        int failsAt = -1;
        /** Pages from here on hold only replies the reader's filters take out. */
        int filteredFrom = Integer.MAX_VALUE;
        boolean guest;

        Sheet(ListView list, String cid, int total) {
            this.list = list;
            this.total = total;
            thread = new Comment(cid, false);
            rows.add(thread);
            rows.add(new More(thread, 0, VIEW_REPLIES));
        }

        int at() {
            for (int i = 0; i < rows.size(); i++) if (rows.get(i) instanceof More) return i;
            return -1;
        }

        More more() { return (More) rows.get(at()); }

        void tap(Object row) {
            assertSame("the row that is in the list now", more(), row);
            taps.add(SystemClock.uptimeMillis());
            if (guest) {
                AllReplies.onIntercepted(row);
                return;
            }
            int page = taps.size();
            More before = more();
            rows.set(at(), new More(thread, before.shown, LOADING));
            new Handler(Looper.getMainLooper()).postDelayed(() -> arrive(page, before), 400);
        }

        private void arrive(int page, More before) {
            if (page == failsAt) {
                AllReplies.onResult(before, new IOException("no answer"));
                rows.set(at(), new More(thread, before.shown, before.state));
                return;
            }
            AllReplies.onResult(before, new Answer(0));
            int fresh = page >= filteredFrom ? 0 : Math.min(10, total - loaded);
            for (int i = 0; i < fresh; i++) rows.add(at(), new Comment("r" + loaded++, true));
            rows.set(at(), new More(thread, before.shown + fresh, loaded >= total ? HIDE : VIEW_MORE));
        }
    }

    private Activity activity;
    private Sheet sheet;
    private boolean oldTools;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        Utils.setActivity(activity);
        oldTools = SettingsStatus.commentToolsEnabled;
        SettingsStatus.commentToolsEnabled = true;
        Settings.OPEN_ALL_REPLIES.save(true);
        FrameLayout panel = new FrameLayout(activity);
        ListView list = shownList(activity);
        panel.addView(list);
        activity.setContentView(panel);
        sheet = new Sheet(list, "c1", 40);
        CommentListScreen.host = new CommentListScreen.Host() {
            @Override Object list(Object screen) { return ((Sheet) screen).list; }
        };
        AllReplies.host = new AllReplies.Host() {
            @Override List<?> rows(Object screen) { return ((Sheet) screen).rows; }
            @Override Object parent(Object row) { return row instanceof More ? ((More) row).parent : null; }
            @Override int state(Object row) { return ((More) row).state; }
            @Override int shown(Object row) { return ((More) row).shown; }
            @Override void open(Object screen, Object row) { ((Sheet) screen).tap(row); }
        };
        CommentListScreen.onCreated(sheet);
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        AllReplies.forgetForTests();
        CommentListScreen.forgetForTests();
        Settings.OPEN_ALL_REPLIES.resetToDefault();
        SettingsStatus.commentToolsEnabled = oldTools;
        shadowOf(Looper.getMainLooper()).idle();
        ShadowToast.reset();
        activity.finish();
    }

    /** A list in a window the reader can see. Robolectric's own windows always say they're gone. */
    static ListView shownList(Activity activity) {
        return new ListView(activity) {
            @Override public int getWindowVisibility() { return View.VISIBLE; }
        };
    }

    private static void pass(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }

    private static String said() {
        return ShadowToast.getTextOfLatestToast();
    }

    @Test public void fortyRepliesOpenFromOneTapAtTheExportsPace() {
        assertTrue(AllReplies.offered(sheet.thread));
        assertEquals("Show all replies", AllReplies.label(sheet.thread));
        AllReplies.toggle(sheet.thread);
        assertEquals("the first page is asked for at once", 1, sheet.taps.size());
        assertEquals("Stop opening replies", AllReplies.label(sheet.thread));
        pass(10_000);
        assertEquals(40, sheet.loaded);
        assertEquals("forty replies in tens", 4, sheet.taps.size());
        for (int i = 1; i < sheet.taps.size(); i++) {
            assertTrue("a page only after the one before it and the export's gap",
                    sheet.taps.get(i) - sheet.taps.get(i - 1) >= 400 + AllReplies.STEP_MS);
        }
        assertEquals("All replies are open", said());
        assertFalse(AllReplies.runningForTests());
        assertFalse("nothing left to offer", AllReplies.offered(sheet.thread));
    }

    @Test public void onlyACommentWithClosedRepliesIsOffered() {
        assertFalse("a comment with no row under it", AllReplies.offered(new Comment("c2", false)));
        assertFalse("a comment without an id", AllReplies.offered(new Comment(null, false)));
        Settings.OPEN_ALL_REPLIES.save(false);
        assertFalse(AllReplies.offered(sheet.thread));
        Settings.OPEN_ALL_REPLIES.save(true);
        PausedProcess.set(true);
        assertFalse("paused", AllReplies.offered(sheet.thread));
        PausedProcess.set(false);
        CommentListScreen.onDismissed(sheet);
        ((FrameLayout) sheet.list.getParent()).removeView(sheet.list);
        assertFalse("a list that is off screen", AllReplies.offered(sheet.thread));
    }

    @Test public void aPageThatFailsEndsItAndKeepsWhatLoaded() {
        sheet.failsAt = 3;
        AllReplies.toggle(sheet.thread);
        pass(10_000);
        assertEquals(3, sheet.taps.size());
        assertEquals(20, sheet.loaded);
        assertEquals("TikTok didn't send the rest of the replies", said());
        assertTrue("and it can be asked for again", AllReplies.offered(sheet.thread));
        assertEquals("Show all replies", AllReplies.label(sheet.thread));
    }

    @Test public void aRefusedPageEndsItTheWayVerifyToContinueLeavesOne() {
        AllReplies.toggle(sheet.thread);
        AllReplies.onResult(sheet.more(), new Answer(3002290));
        pass(10_000);
        assertEquals(1, sheet.taps.size());
        assertEquals("TikTok didn't send the rest of the replies", said());
    }

    @Test public void aPageThatNeverComesEndsItToo() {
        AllReplies.toggle(sheet.thread);
        pass(400);
        // The answer is taken back, so the row goes on saying it is loading.
        sheet.rows.set(sheet.at(), new More(sheet.thread, 0, LOADING));
        pass(AllReplies.LOAD_WAIT_MS + 1_000);
        assertEquals(1, sheet.taps.size());
        assertEquals("TikTok didn't send the rest of the replies", said());
        assertFalse(AllReplies.runningForTests());
    }

    @Test public void closingTheCommentsStopsIt() {
        AllReplies.toggle(sheet.thread);
        pass(1_000);
        int before = sheet.taps.size();
        CommentListScreen.onDismissed(sheet);
        pass(10_000);
        assertEquals(before, sheet.taps.size());
        assertNull("the reader closed it, so there's nothing to say", said());
    }

    @Test public void anotherVideosCommentsStopIt() {
        AllReplies.toggle(sheet.thread);
        pass(1_000);
        int before = sheet.taps.size();
        CommentListScreen.onReused(sheet, new Object());
        pass(10_000);
        assertEquals(before, sheet.taps.size());
        assertFalse(AllReplies.runningForTests());
    }

    @Test public void theRowStopsAThreadThatIsBeingOpened() {
        AllReplies.toggle(sheet.thread);
        pass(1_000);
        int before = sheet.taps.size();
        assertTrue(AllReplies.offered(sheet.thread));
        AllReplies.toggle(sheet.thread);
        pass(10_000);
        assertEquals(before, sheet.taps.size());
        assertNull(said());
    }

    @Test public void foldingTheThreadStopsIt() {
        AllReplies.toggle(sheet.thread);
        // Three taps in, with the third page landed.
        pass(1_901);
        assertEquals(30, sheet.more().shown);
        sheet.rows.removeIf(row -> row instanceof Comment && row != sheet.thread);
        sheet.rows.set(sheet.at(), new More(sheet.thread, 0, VIEW_REPLIES));
        int before = sheet.taps.size();
        pass(5_000);
        assertEquals(before, sheet.taps.size());
        assertFalse(AllReplies.runningForTests());
        assertNull(said());
    }

    @Test public void itStopsAtTwoThousandLoadedComments() {
        for (int i = 0; sheet.rows.size() < CommentSearch.MAX_LOADED_COMMENTS - 5; i++) {
            sheet.rows.add(new Comment("other" + i, false));
        }
        AllReplies.toggle(sheet.thread);
        pass(10_000);
        assertEquals("the page that crossed the line is the last", 1, sheet.taps.size());
        assertEquals(10, sheet.loaded);
        assertEquals("Stopped at 2,000 loaded comments", said());
    }

    @Test public void pagesTheFiltersEmptyAreGoneThroughAndARunOfThemEndsIt() {
        sheet.filteredFrom = 2;
        AllReplies.toggle(sheet.thread);
        pass(30_000);
        assertEquals(1 + AllReplies.MAX_EMPTY_PAGES, sheet.taps.size());
        assertEquals(10, sheet.loaded);
        assertEquals("TikTok didn't send the rest of the replies", said());
    }

    @Test public void aGuestSentToSignInIsLeftThere() {
        sheet.guest = true;
        AllReplies.toggle(sheet.thread);
        pass(5_000);
        assertEquals(1, sheet.taps.size());
        assertNull(said());
        assertFalse(AllReplies.runningForTests());
    }
}
