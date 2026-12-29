package app.morphe.extension.tiktok.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Auto translate on TikTok's newer comment path (#282): the cell's translation controller is asked
 * to translate once it is switched on, only for a foreign comment nobody flipped by hand.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AttachedCommentTranslationTest {
    private boolean savedSwitch;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        savedSwitch = Settings.COMMENT_BATCH_TRANSLATION.get();
        Settings.COMMENT_BATCH_TRANSLATION.save(true);
        CommentBatchTranslator.forgetAsked();
    }

    @After public void tearDown() {
        Settings.COMMENT_BATCH_TRANSLATION.save(savedSwitch);
        Settings.COMMENT_TRANSLATION_TURNED_OFF.save(false);
        Settings.COMMENT_TRANSLATE_BUTTON_TURNED_ON.save(false);
        Settings.COMMENT_TRANSLATE_BUTTON.resetToDefault();
        CommentTranslateButton.toggleOn(false);
    }

    /**
     * #815 on 48.4.2: with Auto translate comments off, the header's translate button turned
     * TikTok's toggle on and nothing translated, not even after the sheet was opened again. On this
     * path a comment waits for its controller to be asked, and only Auto translate asked.
     */
    @Test public void theHeadersButtonTranslatesTheCommentsOnScreenAndTheOnesAfter() {
        Settings.COMMENT_BATCH_TRANSLATION.save(false);
        CommentTranslateButton.onAutoTranslateChanged();
        Settings.COMMENT_TRANSLATE_BUTTON.save(true);
        Controller shown = new Controller(new Comment("es", false));
        assertFalse(CommentTranslateButton.toggleOn(false));
        CommentBatchTranslator.onTranslationControllerAttached(shown);
        assertEquals("nothing asked while translation is off", 0, shown.translates);

        // The header's tap: TikTok reads the toggle, reports the write, stores it and reads again.
        CommentTranslateButton.toggleOn(false);
        CommentTranslateButton.onToggleWritten(Boolean.TRUE, null);
        assertTrue(CommentTranslateButton.toggleOn(true));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("the comment already on screen is asked", 1, shown.translates);

        Controller next = new Controller(new Comment("es", false));
        CommentBatchTranslator.onTranslationControllerAttached(next);
        assertEquals("a comment that attaches after it is asked too", 1, next.translates);

        // Off from the header: TikTok resets the cells, and the next ones stay as written.
        CommentTranslateButton.onToggleWritten(Boolean.FALSE, null);
        assertFalse(CommentTranslateButton.toggleOn(false));
        Controller after = new Controller(new Comment("es", false));
        CommentBatchTranslator.onTranslationControllerAttached(after);
        assertEquals(0, after.translates);

        Settings.COMMENT_TRANSLATE_BUTTON.save(false);
        assertFalse("the switch off leaves the header nothing to turn on", CommentTranslateButton.headerTranslates());
    }

    @Test public void aForeignCommentIsTranslatedOnceAndNotAskedAgainWhenItScrollsBackIn() {
        Controller controller = new Controller(new Comment("zh", false));

        CommentBatchTranslator.onTranslationControllerAttached(controller);
        CommentBatchTranslator.onTranslationControllerAttached(controller);

        assertEquals(1, controller.translates);
    }

    /**
     * #815 on the S22: after the header's translate went off and on, four Spanish rows that
     * scrolled in stayed as written. TikTok keeps each comment's override by cid and its off reset
     * only the rows on screen, so those came back marked translated with no translation.
     */
    @Test public void aRowStillMarkedFromBeforeTheHeadersOffAndOnIsAskedAgain() {
        Comment spanish = new Comment("es", false);
        Controller first = new Controller(spanish);
        CommentBatchTranslator.onTranslationControllerAttached(first);
        assertEquals(1, first.translates);

        // Off and on from TikTok's toggle while the row is scrolled away.
        CommentTranslateButton.onToggleWritten(Boolean.FALSE, null);
        CommentTranslateButton.onToggleWritten(Boolean.TRUE, null);

        Controller back = new Controller(spanish);
        back.override = Override.OVERRIDE_TO_TRANSLATED;
        CommentBatchTranslator.onTranslationControllerAttached(back);
        assertEquals("the stale mark is asked again", 1, back.translates);

        CommentBatchTranslator.onTranslationControllerAttached(back);
        assertEquals("once, while that translation is on its way", 1, back.translates);
    }

    @Test public void seeOriginalSticks() {
        Controller controller = new Controller(new Comment("zh", false));
        controller.override = Override.OVERRIDE_TO_ORIGINAL;

        CommentBatchTranslator.onTranslationControllerAttached(controller);

        assertEquals(0, controller.translates);
    }

    @Test public void anAlreadyTranslatedCommentIsLeftAlone() {
        Controller controller = new Controller(new Comment("zh", true));

        CommentBatchTranslator.onTranslationControllerAttached(controller);

        assertEquals(0, controller.translates);
    }

    @Test public void aCommentInTheViewersLanguageOrWithNoLanguageIsLeftAlone() {
        Controller same = new Controller(new Comment("en", false));
        Controller unknown = new Controller(new Comment("", false));

        CommentBatchTranslator.onTranslationControllerAttached(same);
        CommentBatchTranslator.onTranslationControllerAttached(unknown);

        assertEquals(0, same.translates);
        assertEquals(0, unknown.translates);
    }

    /**
     * #815 on the S22: one Spanish row stayed as written among translated ones, and the log never
     * said why. With Debug logging on, a row left alone says why once, however often it scrolls in.
     */
    @Test public void aRowLeftAloneSaysWhyOnceInTheDebugLog() {
        BaseSettings.DEBUG.save(true);
        LogBufferManager.clearLogBuffer();
        try {
            Controller unknown = new Controller(new Comment("", false));
            CommentBatchTranslator.onTranslationControllerAttached(unknown);
            CommentBatchTranslator.onTranslationControllerAttached(unknown);
            Controller asked = new Controller(new Comment("es", false));
            CommentBatchTranslator.onTranslationControllerAttached(asked);
            CommentBatchTranslator.onTranslationControllerAttached(asked);
            CommentBatchTranslator.onTranslationControllerAttached(asked);

            String log = LogBufferManager.buildExportText();
            assertEquals(0, unknown.translates);
            assertEquals(1, asked.translates);
            assertEquals(1, count(log, "row left alone: TikTok gave it no language"));
            assertEquals("asked, its translation still on its way", 1,
                    count(log, "row left alone: it was asked already and its translation hasn't landed, language=es"));
        } finally {
            BaseSettings.DEBUG.resetToDefault();
            LogBufferManager.clearLogBuffer();
        }
    }

    private static int count(String text, String part) {
        int found = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) found++;
        return found;
    }

    @Test public void nothingHappensWithTheSwitchOff() {
        Settings.COMMENT_BATCH_TRANSLATION.save(false);
        Controller controller = new Controller(new Comment("zh", false));

        CommentBatchTranslator.onTranslationControllerAttached(controller);

        assertEquals(0, controller.translates);
    }

    @Test public void nothingHappensOnceTheReaderTurnedTranslationOff() {
        // The header's toggle off resets every cell to no override, so the override can't say it.
        CommentTranslateButton.onToggleWritten(Boolean.FALSE, null);
        Controller controller = new Controller(new Comment("zh", false));

        CommentBatchTranslator.onTranslationControllerAttached(controller);
        assertEquals(0, controller.translates);

        CommentTranslateButton.onToggleWritten(Boolean.TRUE, null);
        CommentBatchTranslator.onTranslationControllerAttached(controller);
        assertEquals("turned back on, it translates again", 1, controller.translates);
    }

    @Test public void aControllerWithoutAnOverrideStatusIsNeverAsked() {
        // Without the override there is no telling whether the viewer chose See original.
        ControllerWithoutOverride controller = new ControllerWithoutOverride(new Comment("zh", false));

        CommentBatchTranslator.onTranslationControllerAttached(controller);
        CommentBatchTranslator.onTranslationControllerAttached(null);
        CommentBatchTranslator.onTranslationControllerAttached(new Controller(null));

        assertEquals(0, controller.translates);
    }

    enum Override { NOT_OVERWRITTEN, OVERRIDE_TO_TRANSLATED, OVERRIDE_TO_ORIGINAL }

    public static final class Comment {
        private final String language;
        private final boolean translated;

        Comment(String language, boolean translated) {
            this.language = language;
            this.translated = translated;
        }

        public String getCid() { return "cid-" + language; }
        public String getCommentLanguage() { return language; }
        public boolean isTranslated() { return translated; }
    }

    /** TikTok's controller in the shape the extension reads: a tag, the comment, an override and translate(). */
    public static final class Controller {
        private final String tag = "OverallCommentTranslationStateMachine";
        private final Comment comment;
        Override override = Override.NOT_OVERWRITTEN;
        int translates;

        Controller(Comment comment) {
            this.comment = comment;
        }

        public final Override status() { return override; }

        /** Like TikTok's, a translate marks the comment translated by hand. */
        public void translate() {
            translates++;
            override = Override.OVERRIDE_TO_TRANSLATED;
        }
    }

    public static final class ControllerWithoutOverride {
        private final Comment comment;
        int translates;

        ControllerWithoutOverride(Comment comment) {
            this.comment = comment;
        }

        public void translate() { translates++; }
    }
}
