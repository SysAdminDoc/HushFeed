package app.morphe.extension.tiktok.inbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;

/** Changes only this phone shows (#833): what is kept, what the chat draws, and which side a message goes on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LocalMessageEditsTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private String previousUser;
    private File file;

    /** The part of TikTok's message the chat reads: its server id. */
    public static final class FakeMessage {
        private final long id;
        FakeMessage(long id) { this.id = id; }
        public long getMsgId() { return id; }
    }

    @Before public void start() throws Exception {
        previousUser = SignedInUser.idForTests;
        SignedInUser.idForTests = "1000";
        file = new File(folder.newFolder(), "edits.json");
        LocalMessageEdits.fileForTests = file;
        LocalMessageEdits.resetForTests();
        KeptUnsentStore.fileForTests = new File(folder.newFolder(), "kept.json");
        KeptUnsentStore.resetForTests();
        Settings.LOCAL_MESSAGE_EDITS.save(true);
        Settings.MARK_KEPT_UNSENT_MESSAGES.save(true);
    }

    @After public void finish() {
        Settings.LOCAL_MESSAGE_EDITS.save(false);
        Settings.MARK_KEPT_UNSENT_MESSAGES.save(true);
        SignedInUser.idForTests = previousUser;
        LocalMessageEdits.fileForTests = null;
        LocalMessageEdits.resetForTests();
        KeptUnsentStore.fileForTests = null;
        KeptUnsentStore.resetForTests();
    }

    private static String text(String content) throws Exception {
        return new JSONObject(content).optString("text");
    }

    @Test public void anEditedTextIsDrawnInPlaceOfTheMessagesOwnAndOnlyForThatMessage() throws Exception {
        String content = "{\"text\":\"see you at 5\",\"aweType\":700}";
        assertTrue(LocalMessageEdits.put("0:1:1000:2000", 7001, "see you at 6", false));

        String drawn = KeepUnsent.markContent(new FakeMessage(7001), content);
        assertEquals("see you at 6", text(drawn));
        assertEquals(700, new JSONObject(drawn).optInt("aweType"));
        assertEquals(content, KeepUnsent.markContent(new FakeMessage(7002), content));
        // Only text has a text to change: a sticker's content is left as it came.
        assertEquals("{\"uri\":\"x\"}", KeepUnsent.markContent(new FakeMessage(7001), "{\"uri\":\"x\"}"));
        assertNull(KeepUnsent.markContent(new FakeMessage(7001), null));

        // The switch off shows TikTok's text again, and the change is still there when it's back on.
        Settings.LOCAL_MESSAGE_EDITS.save(false);
        assertEquals(content, KeepUnsent.markContent(new FakeMessage(7001), content));
        Settings.LOCAL_MESSAGE_EDITS.save(true);
        assertEquals("see you at 6", text(KeepUnsent.markContent(new FakeMessage(7001), content)));
    }

    @Test public void aKeptMessageThatWasEditedStillSaysItWasUnsent() throws Exception {
        KeptUnsentStore.add(new KeptUnsentStore.Entry("7001", "2000", 7, "", 1L));
        LocalMessageEdits.put("0:1:1000:2000", 7001, "changed", false);
        assertEquals("changed  (unsent)", text(KeepUnsent.markContent(new FakeMessage(7001), "{\"text\":\"real\"}")));
    }

    @Test public void changesAreKeptByChatInTheFileAndReadBackAfterARestart() throws Exception {
        LocalMessageEdits.put("0:1:1000:2000", 7001, "first", false);
        LocalMessageEdits.put("0:1:1000:2000", 7002, null, true);
        LocalMessageEdits.put("0:1:1000:3000", 8001, "other chat", true);

        JSONObject saved = new JSONObject(new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8"));
        assertEquals(2, saved.getJSONArray("0:1:1000:2000").length());
        assertEquals(1, saved.getJSONArray("0:1:1000:3000").length());

        LocalMessageEdits.resetForTests();
        assertEquals(3, LocalMessageEdits.count());
        LocalMessageEdits.Entry first = LocalMessageEdits.snapshot().get(7001L);
        assertEquals("first", first.text);
        assertFalse(first.theirs);
        LocalMessageEdits.Entry moved = LocalMessageEdits.snapshot().get(7002L);
        assertNull(moved.text);
        assertTrue(moved.theirs);
        assertEquals("0:1:1000:3000", LocalMessageEdits.snapshot().get(8001L).chat);

        // Nothing left to change forgets the message.
        LocalMessageEdits.put("0:1:1000:2000", 7002, null, false);
        assertEquals(2, LocalMessageEdits.count());
        assertEquals(2, LocalMessageEdits.clearAll());
        LocalMessageEdits.resetForTests();
        assertEquals(0, LocalMessageEdits.count());
        assertEquals(0, LocalMessageEdits.clearAll());
    }

    @Test public void onlyYourOwnMessageSetToShowAsTheirsChangesSides() {
        LocalMessageEdits.put("0:1:1000:2000", 7001, null, true);
        LocalMessageEdits.put("0:1:1000:2000", 7002, "text only", false);

        // TikTok says 1 for your own side. A message set to show as theirs goes to the other side.
        assertFalse(LocalMessageEdits.sideOf(new FakeMessage(7001), 1));
        assertTrue(LocalMessageEdits.sideOf(new FakeMessage(7002), 1));
        assertTrue(LocalMessageEdits.sideOf(new FakeMessage(7003), 1));
        // Someone else's message never moves to your side.
        assertFalse(LocalMessageEdits.sideOf(new FakeMessage(7001), 0));
        assertFalse(LocalMessageEdits.sideOf(new FakeMessage(7003), 0));

        Settings.LOCAL_MESSAGE_EDITS.save(false);
        assertTrue(LocalMessageEdits.sideOf(new FakeMessage(7001), 1));
    }

    @Test public void theTextOfAMessageIsReadOnlyFromTextContent() {
        assertEquals("hi", LocalMessageEdits.textOf("{\"text\":\"hi\"}"));
        assertNull(LocalMessageEdits.textOf("{\"uri\":\"x\"}"));
        assertNull(LocalMessageEdits.textOf("not json"));
        assertNull(LocalMessageEdits.textOf(null));
    }
}
