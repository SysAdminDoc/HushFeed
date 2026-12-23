/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import com.bytedance.android.live.base.model.user.User;
import com.bytedance.android.livesdk.model.message.ChatMessage;
import com.bytedance.android.livesdk.model.message.ImDeleteMessage;

import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** #798: a comment a moderator deletes keeps its row in the room's chat, marked, and only with the switch on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LiveDeletedCommentsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final long ROOM = 7571234567890123456L;
    private static final long ANNA = 7200000000000000011L;
    private static final long BEN = 7200000000000000012L;
    /** The chat's first message id. TikTok's grow with time. */
    private static final long FIRST = 7571234600000000000L;

    private boolean installed;
    private Activity room;
    private FrameLayout chat;

    /** The public screen's row, with the fields used in 48.3.3. */
    private static final class Model {
        ChatMessage LJIL;
    }

    private static final class Holder {
        final Model LLJJJIL = new Model();
        final View itemView;
        final TextView LLL;

        Holder(View row, TextView line) {
            itemView = row;
            LLL = line;
        }

        /** What TikTok does as it hands a row to a comment. */
        void bind(ChatMessage message) {
            LLJJJIL.LJIL = message;
            LLL.setText(message.userInfo.nickName + ": " + message.content);
        }
    }

    private static final class RowParams extends FrameLayout.LayoutParams {
        final Holder mViewHolder;

        RowParams(Holder holder) {
            super(240, 60);
            mViewHolder = holder;
        }
    }

    @Before public void setUp() {
        installed = SettingsStatus.liveControlsEnabled;
        SettingsStatus.liveControlsEnabled = true;
        LiveChat.resetForTests();
        LiveDeletedComments.resetForTests();
        room = Robolectric.buildActivity(Activity.class).setup().get();
        chat = new FrameLayout(room);
        room.setContentView(chat);
    }

    @After public void tearDown() {
        PausedProcess.set(false);
        Settings.KEEP_DELETED_LIVE_COMMENTS.resetToDefault();
        LiveChat.resetForTests();
        LiveDeletedComments.resetForTests();
        SettingsStatus.liveControlsEnabled = installed;
    }

    private void turnOn() {
        Settings.KEEP_DELETED_LIVE_COMMENTS.save(true);
        LiveChat.onLoad(chat, new Object());
    }

    private static ChatMessage comment(long id, long sender, String text) {
        return new ChatMessage(ROOM, id, new User(sender, sender == ANNA ? "Anna" : "Ben"), text);
    }

    /** A comment as it arrives: past the message hook, then into a row of the chat. */
    private Holder arrives(ChatMessage message) {
        LiveMentions.onMessage(message);
        FrameLayout row = new FrameLayout(room);
        Holder holder = new Holder(row, new TextView(room));
        // The comment view sits a few layouts deep in its row.
        FrameLayout inner = new FrameLayout(room);
        inner.addView(holder.LLL);
        row.addView(inner);
        chat.addView(row, new RowParams(holder));
        holder.bind(message);
        return holder;
    }

    private static ImDeleteMessage delete(long id, List<Long> comments, List<Long> senders) {
        ImDeleteMessage message = new ImDeleteMessage(ROOM, id);
        message.deleteMsgIds.addAll(comments);
        message.deleteUserIds.addAll(senders);
        return message;
    }

    private void nextFrame() {
        chat.getViewTreeObserver().dispatchOnPreDraw();
    }

    private static void assertStock(String text, Holder row) {
        assertEquals(text, row.LLL.getText().toString());
        assertEquals(1f, row.LLL.getAlpha(), 0f);
    }

    private static void assertMarked(String text, Holder row) {
        assertEquals("Deleted · " + text, row.LLL.getText().toString());
        assertEquals(LiveDeletedComments.DIM, row.LLL.getAlpha(), 0.001f);
    }

    @Test public void aDeletedCommentStaysDimmedWithDeletedInFront() {
        turnOn();
        Holder first = arrives(comment(FIRST, ANNA, "hello"));
        Holder second = arrives(comment(FIRST + 1, BEN, "buy followers"));
        nextFrame();
        assertStock("Ben: buy followers", second);

        ImDeleteMessage delete = delete(FIRST + 2, List.of(FIRST + 1), List.of());
        LiveMentions.onMessage(delete);
        // What TikTok's chat reads next names nothing to take out.
        assertTrue(delete.deleteMsgIds.isEmpty());
        nextFrame();
        assertMarked("Ben: buy followers", second);
        assertStock("Anna: hello", first);

        nextFrame();
        assertMarked("Ben: buy followers", second);
        // TikTok sets a row's text once more when its badges have loaded.
        second.bind(second.LLJJJIL.LJIL);
        nextFrame();
        assertMarked("Ben: buy followers", second);
    }

    @Test public void aRemovedPersonsEarlierCommentsAreMarkedAndNobodyElses() {
        turnOn();
        Holder early = arrives(comment(FIRST, ANNA, "one"));
        Holder other = arrives(comment(FIRST + 1, BEN, "two"));
        ImDeleteMessage delete = delete(FIRST + 5, List.of(), List.of(ANNA));
        LiveMentions.onMessage(delete);
        assertTrue(delete.deleteUserIds.isEmpty());
        // Let back in, they comment again.
        Holder late = arrives(comment(FIRST + 9, ANNA, "three"));
        // The same person in another room, whose comments nobody deleted.
        ChatMessage elsewhere = new ChatMessage(ROOM + 1, FIRST + 2, new User(ANNA, "Anna"), "four");
        Holder next = arrives(elsewhere);
        nextFrame();
        assertMarked("Anna: one", early);
        assertStock("Ben: two", other);
        assertStock("Anna: three", late);
        assertStock("Anna: four", next);
    }

    @Test public void aDeleteWithNoIdOfItsOwnCoversWhatCameBeforeIt() {
        turnOn();
        Holder early = arrives(comment(FIRST + 3, ANNA, "one"));
        LiveMentions.onMessage(delete(0, List.of(), List.of(ANNA)));
        Holder late = arrives(comment(FIRST + 4, ANNA, "two"));
        nextFrame();
        assertMarked("Anna: one", early);
        assertStock("Anna: two", late);
    }

    @Test public void aRowHandedToAnotherCommentLooksLikeTikToksAgain() {
        turnOn();
        Holder row = arrives(comment(FIRST, ANNA, "one"));
        row.LLL.setAlpha(0.8f);
        LiveMentions.onMessage(delete(FIRST + 1, List.of(FIRST), List.of()));
        nextFrame();
        assertEquals(0.8f * LiveDeletedComments.DIM, row.LLL.getAlpha(), 0.001f);
        row.bind(comment(FIRST + 2, BEN, "two"));
        nextFrame();
        assertEquals("Ben: two", row.LLL.getText().toString());
        assertEquals(0.8f, row.LLL.getAlpha(), 0.001f);
        // And back, scrolled up to the deleted one.
        row.bind(comment(FIRST, ANNA, "one"));
        nextFrame();
        assertEquals("Deleted · Anna: one", row.LLL.getText().toString());
    }

    @Test public void offOrPausedTikTokDeletesAsUsual() {
        assertEquals(false, Settings.KEEP_DELETED_LIVE_COMMENTS.defaultValue);
        LiveChat.onLoad(chat, new Object());
        Holder row = arrives(comment(FIRST, ANNA, "one"));
        ImDeleteMessage delete = delete(FIRST + 1, List.of(FIRST), List.of(BEN));
        LiveMentions.onMessage(delete);
        Settings.KEEP_DELETED_LIVE_COMMENTS.save(true);
        PausedProcess.set(true);
        LiveMentions.onMessage(delete);
        PausedProcess.set(false);
        SettingsStatus.liveControlsEnabled = false;
        LiveMentions.onMessage(delete);
        assertEquals(List.of(FIRST), delete.deleteMsgIds);
        assertEquals(List.of(BEN), delete.deleteUserIds);
        nextFrame();
        assertStock("Anna: one", row);
    }

    @Test public void withNoChatToMarkThemInTikTokDeletesAsUsual() {
        Settings.KEEP_DELETED_LIVE_COMMENTS.save(true);
        assertFalse(LiveChat.watching());
        ImDeleteMessage delete = delete(FIRST + 1, List.of(FIRST), List.of());
        LiveMentions.onMessage(delete);
        assertEquals(List.of(FIRST), delete.deleteMsgIds);
    }

    @Test public void listsThatCantBeEmptiedAreLeftToTikTok() {
        turnOn();
        Holder row = arrives(comment(FIRST, ANNA, "one"));
        ImDeleteMessage delete = new ImDeleteMessage(ROOM, FIRST + 1);
        delete.deleteMsgIds = Collections.unmodifiableList(List.of(FIRST));
        LiveMentions.onMessage(delete);
        assertEquals(List.of(FIRST), delete.deleteMsgIds);
        delete.deleteMsgIds = null;
        delete.deleteUserIds = null;
        LiveMentions.onMessage(delete);
        nextFrame();
        assertTrue(row.LLL.getText().toString().endsWith("Anna: one"));
    }
}
