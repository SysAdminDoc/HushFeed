package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

/** Which requests are held back, and that anything unexpected is sent as TikTok always did. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class HideReadReceiptsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    /** The part of TikTok's request body that says what kind of request it is. */
    public static final class FakeRequestBody {
        public Object mark_conversation_read_body;
        public Object batch_mark_read_body;
        public Object send_message_body;
        public Object send_message_p2p_body;
    }

    /** The chat a message or read mark is for: TikTok's message and read bodies both name it conversation_id. */
    public static final class FakeChatBody {
        public String conversation_id;

        FakeChatBody(String conversationId) {
            conversation_id = conversationId;
        }
    }

    private static FakeRequestBody readMark(String chat) {
        FakeRequestBody body = new FakeRequestBody();
        body.mark_conversation_read_body = new FakeChatBody(chat);
        return body;
    }

    private static FakeRequestBody message(String chat) {
        FakeRequestBody body = new FakeRequestBody();
        body.send_message_body = new FakeChatBody(chat);
        return body;
    }

    /** A body that has none of those fields, as a different build of TikTok might have. */
    public static final class OtherBody {
        public Object something_else;
    }

    /** The whole request the newer chat layer's read use case sends, which carries the body (#595). */
    public static final class FakeRequest {
        public Object body;

        FakeRequest(Object body) {
            this.body = body;
        }
    }

    /** A request type from another build, with its body under the same name. */
    public static final class OtherRequest {
        public Object body;

        OtherRequest(Object body) {
            this.body = body;
        }
    }

    @Before public void start() {
        Settings.HIDE_READ_RECEIPTS.save(false);
        Settings.READ_RECEIPTS_AFTER_REPLY.save(false);
        HideReadReceipts.forgetReplies();
        HookStatus.clear();
    }

    @After public void finish() {
        Settings.HIDE_READ_RECEIPTS.save(false);
        Settings.READ_RECEIPTS_AFTER_REPLY.save(false);
        HideReadReceipts.forgetReplies();
        HookStatus.clear();
    }

    /** Send them once I reply: a chat's read mark is held until you send a message in that chat, then for a while goes out. */
    @Test public void aChatStaysUnreadUntilYouReplyInIt() {
        Settings.HIDE_READ_RECEIPTS.save(true);
        Settings.READ_RECEIPTS_AFTER_REPLY.save(true);
        FakeRequestBody read = readMark("chat-a");
        FakeRequestBody batch = new FakeRequestBody();
        batch.batch_mark_read_body = new Object();

        assertTrue("held before you reply", HideReadReceipts.shouldSkip(read));
        HideReadReceipts.noteSend(message("chat-b"));
        assertTrue("a reply in another chat lets nothing through", HideReadReceipts.shouldSkip(read));

        HideReadReceipts.noteSend(message("chat-a"));
        assertFalse("sent once you've replied", HideReadReceipts.shouldSkip(read));
        assertFalse("the read use case sends it too", HideReadReceipts.shouldSkipRequest(new FakeRequest(read)));
        assertTrue("a batch covers several chats and stays held", HideReadReceipts.shouldSkip(batch));
        assertTrue("so does a read mark with no chat on it", HideReadReceipts.shouldSkip(readMark(null)));

        ShadowSystemClock.advanceBy(HideReadReceipts.RELEASE_MS - 1000, TimeUnit.MILLISECONDS);
        assertFalse("still sent just inside the window", HideReadReceipts.shouldSkip(read));
        ShadowSystemClock.advanceBy(2000, TimeUnit.MILLISECONDS);
        assertTrue("held again once the window is over", HideReadReceipts.shouldSkip(read));

        HideReadReceipts.noteSend(message("chat-a"));
        assertFalse("each message you send opens it again", HideReadReceipts.shouldSkip(read));
        assertEquals(List.of("read receipts: 3 found, 0 missing"), HookStatus.report());
    }

    @Test public void aReplyCountsOnlyWhileBothSwitchesAreOn() {
        FakeRequestBody read = readMark("chat-a");

        Settings.READ_RECEIPTS_AFTER_REPLY.save(true);
        HideReadReceipts.noteSend(message("chat-a"));
        assertFalse("with Hide read receipts off everything is sent", HideReadReceipts.shouldSkip(read));
        Settings.HIDE_READ_RECEIPTS.save(true);
        assertTrue("a message sent while it was off isn't a reply", HideReadReceipts.shouldSkip(read));

        Settings.READ_RECEIPTS_AFTER_REPLY.save(false);
        HideReadReceipts.noteSend(message("chat-a"));
        assertTrue("with only Hide read receipts on a reply changes nothing", HideReadReceipts.shouldSkip(read));
        Settings.READ_RECEIPTS_AFTER_REPLY.save(true);
        assertTrue("nor once the second switch goes on after it", HideReadReceipts.shouldSkip(read));

        FakeRequestBody direct = new FakeRequestBody();
        direct.send_message_p2p_body = new FakeChatBody("chat-a");
        HideReadReceipts.noteSend(direct);
        assertFalse("a direct send is a reply too", HideReadReceipts.shouldSkip(read));
        Settings.READ_RECEIPTS_AFTER_REPLY.save(false);
        assertTrue("turning the second switch off holds it again", HideReadReceipts.shouldSkip(read));
    }

    @Test public void aRequestThatIsntAMessageIsNoReply() {
        Settings.HIDE_READ_RECEIPTS.save(true);
        Settings.READ_RECEIPTS_AFTER_REPLY.save(true);
        FakeRequestBody read = readMark("chat-a");

        HideReadReceipts.noteSend(null);
        HideReadReceipts.noteSend("not a body");
        HideReadReceipts.noteSend(new OtherBody());
        HideReadReceipts.noteSend(read);
        HideReadReceipts.noteSend(message(""));
        FakeRequestBody shapeless = new FakeRequestBody();
        shapeless.send_message_body = new Object();
        HideReadReceipts.noteSend(shapeless);

        assertTrue(HideReadReceipts.shouldSkip(read));
        assertEquals(List.of("read receipts: 1 found, 0 missing"), HookStatus.report());
    }

    @Test public void theReadUseCaseRequestIsHeldBackOnlyWhileTheSwitchIsOn() {
        FakeRequestBody read = new FakeRequestBody();
        read.mark_conversation_read_body = new Object();
        FakeRequest request = new FakeRequest(read);

        assertFalse(HideReadReceipts.shouldSkipRequest(request));
        Settings.HIDE_READ_RECEIPTS.save(true);
        assertTrue(HideReadReceipts.shouldSkipRequest(request));
        assertEquals(List.of("read receipts: 1 found, 0 missing"), HookStatus.report());
        Settings.HIDE_READ_RECEIPTS.save(false);
        assertFalse(HideReadReceipts.shouldSkipRequest(request));
    }

    @Test public void theReadUseCaseSendsEverythingElse() {
        Settings.HIDE_READ_RECEIPTS.save(true);
        FakeRequestBody message = new FakeRequestBody();
        message.send_message_body = new Object();

        assertFalse(HideReadReceipts.shouldSkipRequest(new FakeRequest(message)));
        assertFalse(HideReadReceipts.shouldSkipRequest(new FakeRequest(null)));
        assertFalse(HideReadReceipts.shouldSkipRequest(new FakeRequest(new OtherBody())));
        assertFalse("a request with no body field is sent", HideReadReceipts.shouldSkipRequest(new OtherBody()));
        assertFalse("the send resuming after it went out stays TikTok's", HideReadReceipts.shouldSkipRequest(null));
        assertEquals(List.of(), HookStatus.report());
    }

    @Test public void theReadUseCaseFollowsTheRequestTypeItIsHanded() {
        Settings.HIDE_READ_RECEIPTS.save(true);
        FakeRequestBody read = new FakeRequestBody();
        read.batch_mark_read_body = new Object();

        assertTrue(HideReadReceipts.shouldSkipRequest(new FakeRequest(read)));
        assertTrue(HideReadReceipts.shouldSkipRequest(new OtherRequest(read)));
        assertFalse(HideReadReceipts.shouldSkipRequest(new OtherBody()));
        assertTrue(HideReadReceipts.shouldSkipRequest(new FakeRequest(read)));
    }

    @Test public void theBatchHandlerIsHeldBackOnlyWhileTheSwitchIsOn() {
        List<Object> chats = List.of(new Object(), new Object());

        assertFalse(HideReadReceipts.shouldSkipBatch(chats));
        assertEquals(List.of(), HookStatus.report());
        Settings.HIDE_READ_RECEIPTS.save(true);
        assertTrue(HideReadReceipts.shouldSkipBatch(chats));
        assertFalse("the send resuming after it went out stays TikTok's", HideReadReceipts.shouldSkipBatch(null));
        assertEquals(List.of("read receipts: 1 found, 0 missing"), HookStatus.report());
        Settings.HIDE_READ_RECEIPTS.save(false);
        assertFalse(HideReadReceipts.shouldSkipBatch(chats));
    }

    @Test public void eachWayAReceiptIsHeldIsCountedOnce() {
        Settings.HIDE_READ_RECEIPTS.save(true);
        FakeRequestBody read = new FakeRequestBody();
        read.mark_conversation_read_body = new Object();

        assertTrue(HideReadReceipts.shouldSkip(read));
        assertTrue(HideReadReceipts.shouldSkip(read));
        assertTrue(HideReadReceipts.shouldSkipRequest(new FakeRequest(read)));
        assertTrue(HideReadReceipts.shouldSkipBatch(List.of(new Object())));
        assertTrue(HideReadReceipts.shouldSkipCardOpened());
        assertEquals(List.of("read receipts: 4 found, 0 missing"), HookStatus.report());
    }

    /** Opening a greeting card tells its sender through the card API, which asks here on its own (#644). */
    @Test public void aGreetingCardsOpenedReportIsHeldBackOnlyWhileTheSwitchIsOn() {
        assertFalse(HideReadReceipts.shouldSkipCardOpened());
        assertEquals(List.of(), HookStatus.report());
        Settings.HIDE_READ_RECEIPTS.save(true);
        assertTrue(HideReadReceipts.shouldSkipCardOpened());
        assertEquals(List.of("read receipts: 1 found, 0 missing"), HookStatus.report());
        Settings.HIDE_READ_RECEIPTS.save(false);
        assertFalse(HideReadReceipts.shouldSkipCardOpened());
    }

    @Test public void aReadMarkIsHeldBackOnlyWhileTheSwitchIsOn() {
        FakeRequestBody single = new FakeRequestBody();
        single.mark_conversation_read_body = new Object();
        FakeRequestBody batch = new FakeRequestBody();
        batch.batch_mark_read_body = new Object();

        assertFalse(HideReadReceipts.shouldSkip(single));
        assertFalse(HideReadReceipts.shouldSkip(batch));

        Settings.HIDE_READ_RECEIPTS.save(true);
        assertTrue(HideReadReceipts.shouldSkip(single));
        assertTrue(HideReadReceipts.shouldSkip(batch));

        Settings.HIDE_READ_RECEIPTS.save(false);
        assertFalse(HideReadReceipts.shouldSkip(single));
    }

    @Test public void everyOtherRequestIsSent() {
        Settings.HIDE_READ_RECEIPTS.save(true);
        FakeRequestBody message = new FakeRequestBody();
        message.send_message_body = new Object();

        assertFalse(HideReadReceipts.shouldSkip(message));
        assertFalse(HideReadReceipts.shouldSkip(new FakeRequestBody()));
    }

    @Test public void aBodyShapedDifferentlyOrMissingIsSent() {
        Settings.HIDE_READ_RECEIPTS.save(true);

        assertFalse(HideReadReceipts.shouldSkip(new OtherBody()));
        assertFalse(HideReadReceipts.shouldSkip("not a body"));
        assertFalse(HideReadReceipts.shouldSkip(null));
    }

    @Test public void aReadMarkIsStillRecognisedAfterADifferentBodyWasSeen() {
        Settings.HIDE_READ_RECEIPTS.save(true);
        FakeRequestBody single = new FakeRequestBody();
        single.mark_conversation_read_body = new Object();

        assertFalse(HideReadReceipts.shouldSkip(new OtherBody()));
        assertTrue(HideReadReceipts.shouldSkip(single));
        assertFalse(HideReadReceipts.shouldSkip(new OtherBody()));
        assertTrue(HideReadReceipts.shouldSkip(single));
    }
}
