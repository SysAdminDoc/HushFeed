package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.text.Editable;
import android.text.InputFilter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.inputmethod.BaseInputConnection;
import android.widget.EditText;

import java.util.Collections;
import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.comment.CommentFonts.Style;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowToast;

/** #832: comments you write can go out in a Unicode style everyone sees. */
@RunWith(RobolectricTestRunner.class)
public class CommentFontsTest {
    private boolean toolsBefore;
    private Activity activity;

    @Before public void setUp() {
        toolsBefore = SettingsStatus.commentToolsEnabled;
        SettingsStatus.commentToolsEnabled = true;
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(activity);
    }

    @After public void tearDown() {
        Settings.COMMENT_FONT.resetToDefault();
        SettingsStatus.commentToolsEnabled = toolsBefore;
    }

    private static String styled(int... codePoints) {
        StringBuilder out = new StringBuilder();
        for (int codePoint : codePoints) out.appendCodePoint(codePoint);
        return out.toString();
    }

    @Test public void eachStyleTakesItsOwnLettersAndTheBlocksHoles() {
        // Code points from Unicode's Mathematical Alphanumeric Symbols chart.
        assertEquals(styled(0x1D400, 0x1D41A, 0x1D7CF), CommentFonts.convert(Style.BOLD, "Aa1"));
        assertEquals("italic has no digits, and its h was encoded first as the Planck constant",
                styled(0x210E, 0x1D456) + "2", CommentFonts.convert(Style.ITALIC, "hi2"));
        assertEquals(styled(0x1D670, 0x1D68A, 0x1D7F6), CommentFonts.convert(Style.MONOSPACE, "Aa0"));
        assertEquals(styled(0x2102, 0x210D, 0x1D538, 0x1D7DD), CommentFonts.convert(Style.DOUBLE_STRUCK, "CHA5"));
        assertEquals(styled(0x1D5D4, 0x1D7F5), CommentFonts.convert(Style.SANS_BOLD, "A9"));
        assertEquals(styled(0x1D468, 0x1D482), CommentFonts.convert(Style.BOLD_ITALIC, "Aa"));
        assertEquals("caf" + (char) 0xE9 + " ?!", CommentFonts.convert(Style.OFF, "caf" + (char) 0xE9 + " ?!"));
    }

    @Test public void mentionsHashtagsLinksAndCodesStayAsTyped() {
        String typed = "hey @sam see #fyp at https://x.com/a and www.y.org [smile] ok";
        String out = CommentFonts.convert(Style.BOLD, typed);
        assertTrue(out, out.contains(" @sam ") && out.contains(" #fyp ") && out.contains(" https://x.com/a ")
                && out.contains(" www.y.org ") && out.contains(" [smile] "));
        assertTrue(out, out.startsWith(styled(0x1D421, 0x1D41E, 0x1D432) + " "));
        assertTrue(out, out.endsWith(" " + styled(0x1D428, 0x1D424)));
    }

    @Test public void theCommentBoxChangesALetterOnceTheKeyboardLetsGoOfIt() {
        EditText input = new EditText(activity);
        BracketEmoji.editor(input);
        input.setText("off by default");
        assertEquals("off by default", input.getText().toString());

        Settings.COMMENT_FONT.save(Style.MONOSPACE.value);
        input.setText("");
        Editable text = input.getText();
        text.append("hi ");
        // The keyboard's word arrives marked as still being composed, and stays as typed.
        android.text.SpannableString composing = new android.text.SpannableString("wor");
        BaseInputConnection.setComposingSpans(composing);
        input.setSelection(text.length());
        text.append(composing);
        assertEquals(styled(0x1D691, 0x1D692) + " wor", text.toString());
        // Committed, it changes with the next letter typed.
        BaseInputConnection.removeComposingSpans(text);
        input.setSelection(text.length());
        text.append("d @sam");
        assertEquals(styled(0x1D691, 0x1D692) + " " + styled(0x1D6A0, 0x1D698, 0x1D69B, 0x1D68D) + " @sam",
                text.toString());
        assertEquals("the cursor stays at the end", text.length(), input.getSelectionEnd());
    }

    @Test public void aBoxWithALengthLimitKeepsItsTextWhenTheStyleWouldNotFit() {
        Settings.COMMENT_FONT.save(Style.BOLD.value);
        EditText input = new EditText(activity);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});
        BracketEmoji.editor(input);
        input.append("ab");
        assertEquals(styled(0x1D41A, 0x1D41B), input.getText().toString());
        input.append("cdef");
        assertEquals("nothing cut off", styled(0x1D41A, 0x1D41B) + "cdef", input.getText().toString());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("No room left in this comment for the font", ShadowToast.getTextOfLatestToast());
    }

    @Test public void theLastWordTheKeyboardStillHeldGoesOutStyledAtSend() {
        Settings.COMMENT_FONT.save(Style.BOLD.value);
        EditText input = new EditText(activity);
        BracketEmoji.editor(input);
        Editable box = input.getText();
        box.append("hi @sam ");
        android.text.SpannableString composing = new android.text.SpannableString("wor");
        BaseInputConnection.setComposingSpans(composing);
        box.append(composing);
        String hi = styled(0x1D421, 0x1D422);
        assertEquals("send is tapped while the keyboard still holds wor", hi + " @sam wor", box.toString());
        // TikTok's copy of the box for the send, with @sam its mention: 5 to 9, after the two
        // styled letters' four characters.
        SpannableStringBuilder typed = new SpannableStringBuilder(box);
        Object mentionSpan = new Object();
        typed.setSpan(mentionSpan, 5, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextExtraStruct mention = new TextExtraStruct(5, 9);
        PublishParams params = new PublishParams(typed, Collections.singletonList(mention));

        CommentPublishDiagnostics.onPublishRequested(null, params);

        assertEquals(hi + " @sam " + styled(0x1D430, 0x1D428, 0x1D42B), params.LIZ.toString());
        Spanned sent = (Spanned) params.LIZ;
        assertEquals("the mention's span still covers @sam", 5, sent.getSpanStart(mentionSpan));
        assertEquals(9, sent.getSpanEnd(mentionSpan));
        assertEquals("@sam", sent.subSequence(mention.getStart(), mention.getEnd()).toString());
        assertEquals("a String field isn't taken for the text", "7400000000", params.LJI);
    }

    @Test public void withTheFontOffOrAMentionLastNothingChangesAtSend() {
        CharSequence typed = "nice wor";
        PublishParams off = new PublishParams(typed, Collections.emptyList());
        CommentPublishDiagnostics.onPublishRequested(null, off);
        assertSame(typed, off.LIZ);

        Settings.COMMENT_FONT.save(Style.BOLD.value);
        CharSequence tagged = styled(0x1D427) + " @sam";
        PublishParams mentionLast = new PublishParams(tagged, Collections.singletonList(new TextExtraStruct(3, 7)));
        CommentPublishDiagnostics.onPublishRequested(null, mentionLast);
        assertSame(tagged, mentionLast.LIZ);
    }

    /** TikTok's publish parameters by type, named as 48.4.2's X.0H0j names them. */
    public static final class PublishParams {
        public final CharSequence LIZ;
        public final List<TextExtraStruct> LIZIZ;
        public final List<Object> LIZJ = Collections.emptyList();
        public final String LJI = "7400000000";

        PublishParams(CharSequence text, List<TextExtraStruct> marks) {
            LIZ = text;
            LIZIZ = marks;
        }
    }

    /** TikTok's mention or hashtag mark, com.ss.android.ugc.aweme.model.TextExtraStruct. */
    public static final class TextExtraStruct {
        public int start;
        public int end;

        TextExtraStruct(int start, int end) {
            this.start = start;
            this.end = end;
        }

        public int getStart() {
            return start;
        }

        public int getEnd() {
            return end;
        }
    }
}
