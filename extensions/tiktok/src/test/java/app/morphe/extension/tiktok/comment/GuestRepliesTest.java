/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;

import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class GuestRepliesTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();

    private final Object tapped = new Object();
    private Class<?> replies;

    @Before public void guest() throws Exception {
        SignedInUser.idForTests = "";
        ShadowToast.reset();
        replies = Class.forName("app.morphe.extension.tiktok.comment.GuestReplies");
    }

    @After public void restore() {
        SignedInUser.idForTests = null;
        ShadowToast.reset();
    }

    @Test public void aPageStaysWithTikTokAndOnlyItsCountIsReported() throws Exception {
        Object row = new Object() {
            @Override public String toString() { throw new AssertionError("read a reply"); }
        };
        Page page = new Page(0, List.of(row));
        tap(false);
        result(tapped, page, false);
        assertEquals("rows=1", outcome());
        assertSame(row, page.items.get(0));
        assertEquals(0, ShadowToast.shownToastCount());
    }

    @Test public void interceptIsNotAnEmptyServerResponse() throws Exception {
        tap(true);
        result(tapped, new Page(0, List.of()), false);
        assertEquals("intercepted", outcome());
        assertEquals(0, ShadowToast.shownToastCount());
    }

    @Test public void emptyRefusedAndFailedLoadsStayDistinctAndNeverCountRefusedRows() throws Exception {
        tap(false);
        result(tapped, new Page(0, List.of()), false);
        assertEquals("empty", outcome());
        assertEquals("No more replies loaded", ShadowToast.getTextOfLatestToast());
        tap(false);
        result(tapped, new Page(8, List.of("not a public reply")), false);
        assertEquals("refused", outcome());
        tap(false);
        result(tapped, new IllegalStateException("private"), false);
        assertEquals("failed", outcome());
        assertEquals(3, ShadowToast.shownToastCount());
    }

    @Test public void onlyOneCurrentForegroundResultCounts() throws Exception {
        Page empty = new Page(0, List.of());
        tap(false);
        result(new Object(), empty, false);
        result(tapped, empty, true);
        assertEquals("no-page", outcome());
        result(tapped, empty, false);
        result(tapped, empty, false);
        assertEquals(1, ShadowToast.shownToastCount());
    }

    @Test public void signedInUnknownAndChangingAccountsStayQuiet() throws Exception {
        Page empty = new Page(0, List.of());
        for (String account : new String[]{"member", null}) {
            SignedInUser.idForTests = account;
            tap(false);
            SignedInUser.idForTests = "";
            result(tapped, empty, false);
            tap(false);
            SignedInUser.idForTests = account;
            result(tapped, empty, false);
        }
        assertEquals(0, ShadowToast.shownToastCount());
    }

    @Test public void unrecognizedPagesAreNotReportedAsEmpty() throws Exception {
        Object noStatus = new Object() { public final List<?> items = List.of("visible"); };
        Object noRows = new Object() { public final int status_code = 0; };
        for (Object unknown : List.of(noStatus, noRows, new Page(0, null))) {
            tap(false);
            result(tapped, unknown, false);
            assertEquals("unknown", outcome());
            assertEquals(0, ShadowToast.shownToastCount());
        }
    }

    private void tap(boolean intercepted) throws Exception {
        replies.getMethod("onTap", Object.class, boolean.class).invoke(null, tapped, intercepted);
    }

    private void result(Object model, Object page, boolean preload) throws Exception {
        replies.getMethod("onResult", Object.class, Object.class, boolean.class)
                .invoke(null, model, page, preload);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private Object outcome() throws Exception {
        return replies.getMethod("outcome").invoke(null);
    }

    public static final class Page {
        public final int status_code;
        public final List<?> items;

        Page(int status, List<?> items) {
            this.status_code = status;
            this.items = items;
        }
    }
}
