package app.morphe.extension.tiktok.translation;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.UiCapture;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.CommentsPreferenceCategory;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "en-rUS-w360dp-h680dp-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CommentLanguagesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private ActivityController<Activity> activity;
    private LinearLayout row;
    private TextView body;
    private final CommentLanguages.Translator nativeService = CommentLanguages.translator;

    public static final class Comment {
        public String cid, text;
        public String awemeId = "item";
        Comment(String cid, String text) { this.cid = cid; this.text = text; }
    }

    public static final class Result {
        public String contentId, translatedContent;
        public int translationStatusCode;
        Result(String id, String text) { contentId = id; translatedContent = text; }
    }

    public static final class Response {
        public List<Result> results;
        public int status_code;
        Response(String id, String text) { results = List.of(new Result(id, text)); }
    }

    @Before public void open() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible();
        row = new LinearLayout(activity.get());
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundColor(Color.rgb(25, 25, 25));
        row.setPadding(18, 16, 18, 12);
        body = new TextView(activity.get());
        body.setTextColor(Color.WHITE);
        body.setTextSize(16);
        row.addView(body);
        activity.get().setContentView(row);
        Settings.COMMENT_TRANSLATION_LANGUAGES.save("en, es, EN");
        CommentLanguages.translator = (value, language, group) -> {
            Comment comment = (Comment) value;
            requests.add(comment.cid + "/" + group + "/" + language);
            return new Response(comment.cid, language.equals("en") ? "How are you today?" : "¿Cómo estás hoy?");
        };
    }

    @After public void close() {
        CommentLanguages.translator = nativeService;
        Settings.COMMENT_TRANSLATION_LANGUAGES.resetToDefault();
        activity.close();
    }

    private void bind(String id, String source) {
        body.setText(source);
        CommentLanguages.bind(row, new Comment(id, source));
        idle();
    }

    private static void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }

    private static TextView find(View view, String label) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView && label.contentEquals(((TextView) view).getText())) return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) view;
            for (int i = 0; i < parent.getChildCount(); i++) {
                TextView found = find(parent.getChildAt(i), label);
                if (found != null) return found;
            }
        }
        return null;
    }

    private TextView await(String label) throws Exception {
        for (int i = 0; i < 200; i++) {
            idle();
            TextView found = find(row, label);
            if (found != null) return found;
            Thread.sleep(10);
        }
        throw new AssertionError("Missing " + label);
    }

    @Test public void oneTapTranslatesOnlyThatCommentAndKeepsTheOriginal() throws Exception {
        String text = "Comment allez-vous aujourd’hui ?";
        bind("c1", text);
        assertTrue(requests.isEmpty());
        assertNotNull(find(row, "Translate"));
        find(row, "Translate").performClick();
        await("¿Cómo estás hoy?");
        assertEquals(List.of("c1/item/en", "c1/item/es"), requests);
        assertEquals(text, body.getText().toString());
        assertEquals(body.getCurrentTextColor(), await("How are you today?").getCurrentTextColor());
        assertEquals(body.getCurrentTextColor(), await("English").getCurrentTextColor());
        UiCapture.save(row, "comment-languages.png", 340, 278);
        await("English").performClick();
        assertNull(find(row, "How are you today?"));
        assertNotNull(find(row, "¿Cómo estás hoy?"));
        UiCapture.save(row, "comment-collapsed.png", 310, 238);
        await("English").performClick();
        assertNotNull(find(row, "How are you today?"));
        await("Show original").performClick();
        assertNull(find(row, "¿Cómo estás hoy?"));
        assertEquals(text, body.getText().toString());
        assertEquals(2, requests.size());
        assertNotNull(find(row, "Translate"));
    }

    @Test public void refreshingTheSameRowPreservesPendingAndFoldedResults() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        CommentLanguages.Translator original = CommentLanguages.translator;
        CommentLanguages.translator = (comment, language, group) -> {
            started.countDown();
            try { finish.await(2, TimeUnit.SECONDS); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            return original.request(comment, language, group);
        };
        bind("reply", "Hola");
        find(row, "Translate").performClick();
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            bind("reply", "Hola");
            assertNotNull(find(row, "Show original"));
        } finally { finish.countDown(); }
        await("¿Cómo estás hoy?");
        await("English").performClick();
        bind("reply", "Hola");
        assertNull(find(row, "How are you today?"));
        assertNotNull(find(row, "¿Cómo estás hoy?"));
        assertEquals(2, requests.size());
        bind("reply", "Edited");
        assertNotNull(find(row, "Translate"));
        assertNull(find(row, "¿Cómo estás hoy?"));
    }

    @Test public void recyclingAReplyWhileLoadingDiscardsItsResult() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        CommentLanguages.translator = (comment, language, group) -> {
            started.countDown();
            try { finish.await(2, TimeUnit.SECONDS); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            return new Response("reply", "old reply");
        };
        bind("reply", "A reply");
        assertNotNull(find(row, "Translate"));
        find(row, "Translate").performClick();
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            bind("next", "A new comment");
        } finally { finish.countDown(); }
        Utils.awaitBackgroundTasksForTests();
        idle();
        assertEquals("A new comment", body.getText().toString());
        assertNull(find(row, "old reply"));
        assertNotNull(find(row, "Translate"));
        Settings.COMMENT_TRANSLATION_LANGUAGES.save("");
        bind("another", "No requests");
        assertNull(find(row, "Translate"));
        assertEquals(1, row.getChildCount());
    }

    @Test public void wrongItemAndFailedResponsesAreNeverShown() {
        Response value = new Response("one", "Hola");
        assertEquals("Hola", CommentLanguages.result(value, "one"));
        assertNull(CommentLanguages.result(value, "two"));
        value.status_code = 1;
        assertNull(CommentLanguages.result(value, "one"));
        value.status_code = 0;
        value.results.get(0).translationStatusCode = 1;
        assertNull(CommentLanguages.result(value, "one"));
        value.results = List.of(new Result("one", "Hola"), new Result("one", "Olá"));
        assertNull(CommentLanguages.result(value, "one"));
    }

    @Test public void configuredLanguagesAllowAmharicAndRejectInvalidCodes() {
        assertNull(CommentLanguages.problem("am, en, zh-TW"));
        assertNull(CommentLanguages.problem(""));
        assertNotNull(CommentLanguages.problem("am, not-a-language-code-12345"));
        assertNotNull(CommentLanguages.problem("en, !"));
    }

    @Test public void noActionForMediaOnlyRowsOrMissingComment() {
        bind("media", "  ");
        assertNull(find(row, "Translate"));
        CommentLanguages.bind(row, null);
        idle();
        assertEquals(1, row.getChildCount());
        assertTrue(requests.isEmpty());
    }

    @Test public void theIndependentPatchAloneCanExposeTheLanguageList() {
        boolean previous = SettingsStatus.commentLanguagesEnabled;
        try (var controller = Robolectric.buildActivity(DoNotAutoTranslateTest.TestActivity.class).setup()) {
            var host = controller.get();
            SettingsStatus.commentLanguagesEnabled = false;
            var without = host.getPreferenceManager().createPreferenceScreen(host);
            new CommentsPreferenceCategory(host, without);
            assertNull(without.findPreference(Settings.COMMENT_TRANSLATION_LANGUAGES.key));
            SettingsStatus.enableCommentLanguages();
            assertTrue(CommentsPreferenceCategory.isAvailable());
            var with = host.getPreferenceManager().createPreferenceScreen(host);
            new CommentsPreferenceCategory(host, with);
            assertNotNull(with.findPreference(Settings.COMMENT_TRANSLATION_LANGUAGES.key));
        } finally {
            SettingsStatus.commentLanguagesEnabled = previous;
        }
    }

    @Test public void aFrameRowLeavesRoomForTranslationsAndRestoresItsInsets() throws Exception {
        android.widget.FrameLayout frame = new android.widget.FrameLayout(activity.get());
        frame.setPadding(8, 4, 8, 10);
        frame.setClipToPadding(true);
        frame.setBackgroundColor(Color.WHITE);
        TextView original = new TextView(activity.get());
        original.setText("Hola");
        original.setTextColor(Color.BLACK);
        frame.addView(original, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row.addView(frame);
        CommentLanguages.bind(frame, new Comment("reply", "Hola"));
        for (int i = 0; i < 2; i++) {
            frame.measure(View.MeasureSpec.makeMeasureSpec(310, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.AT_MOST));
            frame.layout(0, 0, 310, frame.getMeasuredHeight());
        }
        View controls = frame.getChildAt(1);
        assertTrue(controls.getY() >= original.getBottom());
        assertEquals(Color.BLACK, find(frame, "Translate").getCurrentTextColor());
        find(frame, "Translate").performClick();
        await("¿Cómo estás hoy?");
        frame.measure(View.MeasureSpec.makeMeasureSpec(310, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.AT_MOST));
        frame.layout(0, 0, 310, frame.getMeasuredHeight());
        assertTrue(controls.getY() >= original.getBottom());
        assertTrue(controls.getY() + controls.getHeight() <= frame.getHeight() - 10);
        assertEquals(Color.BLACK, find(frame, "How are you today?").getCurrentTextColor());
        CommentLanguages.bind(frame, null);
        assertEquals(10, frame.getPaddingBottom());
        assertTrue(frame.getClipToPadding());
        assertEquals(1, frame.getChildCount());
    }
}
