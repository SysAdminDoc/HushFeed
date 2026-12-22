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

    /** What TikTok 48.3.3 answered for Amharic, Persian and Nepali on a phone (D#704). */
    @Test public void anAnswerWithNoTextSaysTikTokHasNoTranslation() throws Exception {
        CommentLanguages.Translator works = CommentLanguages.translator;
        CommentLanguages.translator = (value, language, group) -> language.equals("en")
                ? new Response(((Comment) value).cid, "") : works.request(value, language, group);
        bind("c1", "Bonjour");
        find(row, "Translate").performClick();
        await("¿Cómo estás hoy?");
        TextView empty = await("TikTok has no translation for this comment.");
        assertFalse("asking again changes nothing", empty.isClickable());
        assertFalse(empty.isFocusable());
        assertNull(find(row, "Couldn't translate this message. Try again."));
        find(row, "Show original").performClick();
        idle();
        assertNull(find(row, "TikTok has no translation for this comment."));
    }

    @Test public void anEmptyAnswerIsDescribedByItsCodesAlone() {
        Response value = new Response("one", "Private words");
        value.status_code = 7;
        value.results.get(0).translationStatusCode = 3;
        assertEquals("status 7, 1 results, item status 3", CommentLanguages.codes(value));
        value.results = List.of();
        assertEquals("status 7, 0 results, item status null", CommentLanguages.codes(value));
        assertEquals("status null, 0 results, item status null", CommentLanguages.codes(null));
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

    /** TikTok's reply row (48.3.3 res/b/aht.xml): the comment, and a grey thread line as tall as the row. */
    private android.widget.FrameLayout replyRow(TextView text, int start) {
        android.widget.FrameLayout reply = new android.widget.FrameLayout(activity.get());
        android.widget.FrameLayout comment = new android.widget.FrameLayout(activity.get());
        ViewGroup.MarginLayoutParams at = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        at.setMarginStart(start);
        comment.addView(text, at);
        reply.addView(comment, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ViewGroup.MarginLayoutParams thread = new android.widget.FrameLayout.LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT);
        thread.topMargin = 12;
        thread.setMarginStart(66);
        reply.addView(new View(activity.get()), thread);
        return reply;
    }

    /** One pass the way a list lays a row out, with no limit on its height. */
    private static void layOut(View reply) {
        reply.measure(View.MeasureSpec.makeMeasureSpec(310, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        reply.layout(0, 0, 310, reply.getMeasuredHeight());
    }

    @Test public void aReplysThreadLineLeavesTheTranslationInsideItsRow() throws Exception {
        TextView text = new TextView(activity.get());
        text.setText("Hola");
        android.widget.FrameLayout reply = replyRow(text, 94);
        row.addView(reply);
        layOut(reply);
        int alone = reply.getHeight();
        CommentLanguages.bind(reply, new Comment("reply", "Hola"));
        View panel = reply.getChildAt(2);
        for (String shown : new String[]{"Translate", "¿Cómo estás hoy?"}) {
            await(shown);
            // New words mark the lines for a fresh measure, which every pass of the row's then gives them.
            panel.requestLayout();
            for (int pass = 0; pass < 2; pass++) {
                layOut(reply);
                assertEquals(shown + ": right under the reply", alone, panel.getTop());
                assertEquals(shown + ": and in its row", reply.getHeight(), panel.getBottom());
                assertEquals("the thread line runs on beside it", reply.getHeight(), reply.getChildAt(1).getBottom());
            }
            if (shown.equals("Translate")) find(reply, "Translate").performClick();
        }
    }

    @Test public void theLinesStartWhereTheCommentTextDoes() {
        for (int direction : new int[]{View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL}) {
            TextView text = new TextView(activity.get());
            text.setText("Hola");
            android.widget.FrameLayout reply = replyRow(text, 94);
            reply.setLayoutDirection(direction);
            row.addView(reply);
            CommentLanguages.bind(reply, new Comment("reply", "Hola"));
            for (int pass = 0; pass < 2; pass++) {
                idle();
                layOut(reply);
            }
            TextView translate = find(reply, "Translate");
            android.graphics.Rect line = new android.graphics.Rect(0, 0, translate.getWidth(), translate.getHeight());
            reply.offsetDescendantRectToMyCoords(translate, line);
            int start = direction == View.LAYOUT_DIRECTION_RTL ? 310 - line.right : line.left;
            assertEquals("direction " + direction, 94, start + translate.getPaddingStart());
            assertTrue(line.left >= 0 && line.right <= 310);
            row.removeView(reply);
        }
    }

    @Test public void tryAgainAsksForThatLanguageOnly() throws Exception {
        CommentLanguages.Translator works = CommentLanguages.translator;
        java.util.concurrent.atomic.AtomicBoolean refused = new java.util.concurrent.atomic.AtomicBoolean();
        CommentLanguages.translator = (value, language, group) -> {
            Object answer = works.request(value, language, group);
            return refused.getAndSet(true) ? answer : new Response("another", "?");
        };
        bind("c1", "Bonjour");
        find(row, "Translate").performClick();
        await("¿Cómo estás hoy?");
        assertFalse("a translation isn't a button", find(row, "¿Cómo estás hoy?").isClickable());
        TextView failed = await("Couldn't translate this message. Try again.");
        requests.clear();
        assertTrue(failed.performClick());
        await("How are you today?");
        assertEquals(List.of("c1/item/en"), requests);
        assertFalse(failed.isClickable());
        assertNotNull(find(row, "¿Cómo estás hoy?"));
    }

    @Test public void languagesChangedInSettingsShowWhenTheCommentsAreBack() throws Exception {
        bind("c1", "Bonjour");
        find(row, "Translate").performClick();
        await("¿Cómo estás hoy?");
        row.dispatchWindowVisibilityChanged(View.GONE);
        row.dispatchWindowVisibilityChanged(View.VISIBLE);
        idle();
        assertNotNull("nothing changed, so the answers stay", find(row, "¿Cómo estás hoy?"));
        row.dispatchWindowVisibilityChanged(View.GONE);
        Settings.COMMENT_TRANSLATION_LANGUAGES.save("en");
        row.dispatchWindowVisibilityChanged(View.VISIBLE);
        idle();
        assertNull(find(row, "¿Cómo estás hoy?"));
        requests.clear();
        find(row, "Translate").performClick();
        await("How are you today?");
        assertEquals(List.of("c1/item/en"), requests);
        row.dispatchWindowVisibilityChanged(View.GONE);
        Settings.COMMENT_TRANSLATION_LANGUAGES.save("");
        row.dispatchWindowVisibilityChanged(View.VISIBLE);
        idle();
        assertEquals("no languages, no line", 1, row.getChildCount());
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
