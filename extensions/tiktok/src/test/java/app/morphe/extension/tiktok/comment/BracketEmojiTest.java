package app.morphe.extension.tiktok.comment;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.os.Looper;
import android.text.InputFilter;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BracketEmojiTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private LinearLayout root;
    private BooleanSetting enabled;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new LinearLayout(activity);
        activity.setContentView(root);
        enabled = Settings.COMMENT_BRACKET_EMOJI;
        enabled.resetToDefault();
    }

    @After public void reset() {
        PausedProcess.set(false);
        enabled.resetToDefault();
    }

    public static class Comment {
        public String cid = "81";
        public String text;
        public Object getUser() { return null; }
        Comment(String text) { this.text = text; }
    }

    private static ReplacementSpan[] faces(TextView text) {
        CharSequence content = text.getText();
        return content instanceof Spanned
                ? ((Spanned) content).getSpans(0, content.length(), ReplacementSpan.class)
                : new ReplacementSpan[0];
    }

    private void bind(Comment comment) {
        CommentTools.registerCommentCell(root, comment);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void postedTokensKeepTheirTextAndFormattingAcrossBinds() {
        Comment comment = new Comment("@sam [proud][cry] [unknown] [happy]");
        TextView name = new TextView(root.getContext());
        name.setText("[cry]");
        TextView body = new TextView(root.getContext());
        SpannableString said = new SpannableString(comment.text);
        StyleSpan bold = new StyleSpan(android.graphics.Typeface.BOLD);
        said.setSpan(bold, 0, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        body.setText(said);
        root.addView(name);
        root.addView(body);
        bind(comment);
        assertEquals(0, faces(body).length);
        enabled.save(true);
        bind(comment);
        bind(comment);
        assertEquals(3, faces(body).length);
        assertEquals(comment.text, body.getText().toString());
        assertEquals(4, ((Spanned) body.getText()).getSpanEnd(bold));
        assertEquals(0, faces(name).length);
        PausedProcess.set(true);
        bind(comment);
        assertEquals(0, faces(body).length);
    }

    @Test public void editorUpdatesOnlyWholeTokensAndPickerRespectsSelectionAndTypingLimit() {
        enabled.save(true);
        EditText editor = new EditText(root.getContext());
        View button = new View(root.getContext());
        root.addView(editor);
        root.addView(button);
        editor.requestFocus();
        button.setOnClickListener(v -> v.setSelected(true));
        BracketEmoji.editor(editor);
        BracketEmoji.button(button);
        editor.setText("Hi [cry");
        assertEquals(0, faces(editor).length);
        editor.append("]");
        assertEquals(1, faces(editor).length);
        editor.getText().delete(6, 7);
        assertEquals(0, faces(editor).length);
        button.performClick();
        assertTrue(button.isSelected());
        editor.setSelection(3, 7);
        pick(button, "[proud]");
        assertEquals("Hi [proud]", editor.getText().toString());
        assertEquals(10, editor.getSelectionStart());
        assertEquals(1, faces(editor).length);
        editor.setFilters(new InputFilter[] { new InputFilter.LengthFilter(12) });
        pick(button, "[happy]");
        assertEquals("Hi [proud]", editor.getText().toString());
        // TikTok also has a character-counting filter that returns just the part that fits.
        editor.setFilters(new InputFilter[] { (source, from, to, dest, start, end) -> source.subSequence(0, 2) });
        editor.setSelection(0, 2);
        pick(button, "[cry]");
        assertEquals("Hi [proud]", editor.getText().toString());
        editor.setFilters(new InputFilter[0]);
        PausedProcess.set(true);
        assertFalse(button.performLongClick());
        editor.setText("[happy]");
        assertEquals(0, faces(editor).length);
    }

    @Test public void aRetainedEditorGetsThePickerWhenTheSettingChanges() {
        EditText editor = new EditText(root.getContext());
        View button = new View(root.getContext());
        root.addView(editor);
        root.addView(button);
        editor.requestFocus();
        BracketEmoji.editor(editor);
        BracketEmoji.button(button);
        assertFalse(button.performLongClick());
        enabled.save(true);
        pick(button, "[cry]");
        assertEquals("[cry]", editor.getText().toString());
    }

    @Test public void pickingRunsEachNativeFilterOnlyOnce() {
        enabled.save(true);
        EditText editor = new EditText(root.getContext());
        View button = new View(root.getContext());
        root.addView(editor);
        root.addView(button);
        editor.requestFocus();
        BracketEmoji.editor(editor);
        BracketEmoji.button(button);
        editor.setText("word");
        editor.selectAll();
        int[] calls = {0};
        editor.setFilters(new InputFilter[] { (source, from, to, dest, start, end) ->
                ++calls[0] == 1 ? null : "" });
        pick(button, "[happy]");
        assertEquals("[happy]", editor.getText().toString());
        assertEquals(1, calls[0]);
    }

    @Test public void theComposerCanEditTextAfterAnEmojiHasBeenInserted() {
        enabled.save(true);
        EditText editor = new EditText(root.getContext());
        View button = new View(root.getContext());
        root.addView(editor);
        root.addView(button);
        editor.requestFocus();
        BracketEmoji.editor(editor);
        BracketEmoji.button(button);
        editor.addTextChangedListener(new android.text.TextWatcher() {
            boolean added;
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable text) {
                if (!added) {
                    added = true;
                    text.append(" ");
                }
            }
        });
        pick(button, "[proud]");
        assertEquals("[proud] ", editor.getText().toString());
    }

    public static class LocalPack {
        String path;
        public boolean installed() { return path != null; }
        public Object lookup(String file) {
            // A missing entry returns a Kotlin failure object. Only a local file can be used.
            if ("im_e37.webp".equals(file)) return path;
            if ("im_e2.webp".equals(file)) return "https://example.invalid/missing";
            return new Object();
        }
    }

    @Test public void allCodesWorkOfflineAndOnlyInstalledPicturesOverrideThePhone() throws Exception {
        assertEquals(46, BracketFaces.GLYPHS.size());
        assertEquals("im_e46.png", BracketFaces.file(46));
        enabled.save(true);
        EditText input = new EditText(root.getContext());
        BracketEmoji.editor(input);
        String codes = String.join("", BracketFaces.GLYPHS.keySet());
        input.setText(codes);
        assertEquals(46, faces(input).length);
        assertEquals(codes, input.getText().toString());
        LocalPack pack = new LocalPack();
        Map<String, Bitmap> images = new HashMap<>();
        BracketFaces.readPack(pack, images);
        assertTrue(images.isEmpty());
        File file = new File(root.getContext().getCacheDir(), "face.png");
        try (FileOutputStream stream = new FileOutputStream(file)) {
            Bitmap picture = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            assertTrue(picture.compress(Bitmap.CompressFormat.PNG, 100, stream));
        }
        pack.path = file.getAbsolutePath();
        BracketFaces.readPack(pack, images);
        assertEquals(1, images.size());
        assertNotNull(images.get("[proud]"));
    }

    private static void pick(View button, String token) {
        assertTrue(button.performLongClick());
        Dialog picker = ShadowDialog.getLatestDialog();
        assertTrue(picker.isShowing());
        View face = picker.getWindow().getDecorView().findViewWithTag(token);
        assertNotNull(token, face);
        assertTrue(face.performClick());
        assertFalse(picker.isShowing());
    }
}
