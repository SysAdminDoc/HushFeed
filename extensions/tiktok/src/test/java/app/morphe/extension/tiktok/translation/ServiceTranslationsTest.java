package app.morphe.extension.tiktok.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.preference.LogBufferManager;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.download.SealedText;
import app.morphe.extension.tiktok.settings.ChangedSettingsReport;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsBackup;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Comment translations from the picked service (#852) in TikTok's own places: the store the newer
 * comment path keeps a translation in, and the older path's batch completion, which is held until
 * the service answers and then run again. Every failure leaves TikTok's translation, says why once,
 * and the key never reaches a backup, the diagnostic report or the log.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ServiceTranslationsTest {
    private static final String KEY = "dl-7f3c9a1e-secret:fx";

    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private final List<TranslationService.Request> sent = new CopyOnWriteArrayList<>();
    private final List<String> toasts = new CopyOnWriteArrayList<>();
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private boolean wasEnabled;
    private long wasGather;

    @Before public void setUp() {
        wasEnabled = SettingsStatus.translationServiceEnabled;
        wasGather = ServiceTranslations.gatherMs;
        SettingsStatus.translationServiceEnabled = true;
        ServiceTranslations.gatherMs = 0;
        ServiceTranslations.sealer = new FakeSealer();
        ServiceTranslations.forgetForTests();
        Utils.setToastObserver(toasts::add);
    }

    @After public void tearDown() {
        background.shutdownNow();
        Utils.setToastObserver(null);
        SettingsStatus.translationServiceEnabled = wasEnabled;
        ServiceTranslations.gatherMs = wasGather;
        ServiceTranslations.transport = TranslationClient.HTTP;
        ServiceTranslations.forgetForTests();
        HookStatus.clear();
        BaseSettings.DEBUG.resetToDefault();
        Settings.COMMENT_TRANSLATION_SERVICE.resetToDefault();
        Settings.COMMENT_TRANSLATION_KEY.resetToDefault();
        Settings.COMMENT_TRANSLATION_BASE_URL.resetToDefault();
        Settings.COMMENT_TRANSLATION_MODEL.resetToDefault();
    }

    // -- The newer comment path -------------------------------------------------------------------

    @Test public void theStoreKeepsThePickedServicesTranslationAndAsksOnce() throws Exception {
        pickDeepL();
        BaseSettings.DEBUG.save(true);
        answer(200, "{\"translations\":[{\"text\":\"Hello friend\"}]}");
        Comment comment = new Comment("c1", "Hola amigo");

        assertEquals("Hello friend", offMain(() -> ServiceTranslations.storedText(comment, "Hi friend", "en")));
        assertEquals(1, sent.size());
        assertEquals("https://api-free.deepl.com/v2/translate", sent.get(0).url);
        List<Object> spans = new ArrayList<>(Collections.singletonList("TikTok's span"));
        assertTrue("TikTok's spans mark places in its own text", ServiceTranslations.storedExtras(comment, "en", spans).isEmpty());

        assertEquals("Hello friend", offMain(() -> ServiceTranslations.storedText(comment, "Hi friend", "en")));
        assertEquals("the second time comes from memory", 1, sent.size());
        assertTrue(toasts.isEmpty());
        assertFalse("the key reached the log", LogBufferManager.buildExportText().contains(KEY));
    }

    @Test public void aBatchTikTokJustFinishedGoesInOneRequest() throws Exception {
        pickDeepL();
        answer(200, "{\"translations\":[{\"text\":\"one\"},{\"text\":\"two\"},{\"text\":\"three\"}]}");
        Comment first = new Comment("c1", "uno");
        ServiceTranslations.noteBatch(Arrays.asList(new Pair(first), new Pair(new Comment("c2", "dos")),
                new Pair(new Comment("c3", "tres"))));

        assertEquals("one", offMain(() -> ServiceTranslations.storedText(first, "One", "en")));
        assertEquals(1, sent.size());
        assertEquals("[\"uno\",\"dos\",\"tres\"]", new JSONObject(sent.get(0).body).getJSONArray("text").toString());
        assertEquals("three", offMain(() -> ServiceTranslations.storedText(new Comment("c3", "tres"), "Three", "en")));
        assertEquals(1, sent.size());
    }

    @Test public void withTikTokPickedNothingIsSent() throws Exception {
        answer(200, "{}");
        Comment comment = new Comment("c1", "Hola");
        assertEquals("Hi", offMain(() -> ServiceTranslations.storedText(comment, "Hi", "en")));
        Settings.COMMENT_TRANSLATION_SERVICE.save("deepl");
        Settings.COMMENT_TRANSLATION_KEY.save(KEY);
        SettingsStatus.translationServiceEnabled = false;
        assertEquals("a build without the hooks leaves it to TikTok", "Hi",
                offMain(() -> ServiceTranslations.storedText(comment, "Hi", "en")));
        assertTrue(sent.isEmpty());
    }

    // -- Falling back to TikTok -------------------------------------------------------------------

    @Test public void noKeyKeepsTikToksTranslationAndSaysSoOnce() throws Exception {
        Settings.COMMENT_TRANSLATION_SERVICE.save("deepl");
        answer(200, "{}");

        assertEquals("Hi", offMain(() -> ServiceTranslations.storedText(new Comment("c1", "Hola"), "Hi", "en")));
        assertEquals("Bye", offMain(() -> ServiceTranslations.storedText(new Comment("c2", "Adios"), "Bye", "en")));
        assertTrue(sent.isEmpty());
        assertEquals(Collections.singletonList("No API key set. Using TikTok."), toasts);
    }

    @Test public void anUnreachableServiceKeepsTikToksTranslation() throws Exception {
        pickDeepL();
        ServiceTranslations.transport = (request, timeoutMs) -> {
            sent.add(request);
            throw new IOException("Connection refused");
        };
        assertEquals("Hi", offMain(() -> ServiceTranslations.storedText(new Comment("c1", "Hola"), "Hi", "en")));
        assertEquals(Collections.singletonList("Translator didn't answer. Using TikTok."), toasts);
        assertEquals("Bye", offMain(() -> ServiceTranslations.storedText(new Comment("c2", "Adios"), "Bye", "en")));
        assertEquals("the same settings rest after a failure", 1, sent.size());
    }

    @Test public void anOpenAiBaseUrlThatRefusesKeepsTikToksTranslation() throws Exception {
        Settings.COMMENT_TRANSLATION_SERVICE.save("openai");
        Settings.COMMENT_TRANSLATION_BASE_URL.save("https://127.0.0.1:9");
        Settings.COMMENT_TRANSLATION_MODEL.save("gpt-4o-mini");
        answer(500, "{\"error\":{\"message\":\"boom\"}}");
        assertEquals("Hi", offMain(() -> ServiceTranslations.storedText(new Comment("c1", "Hola"), "Hi", "en")));
        assertEquals("https://127.0.0.1:9/chat/completions", sent.get(0).url);
        assertEquals(Collections.singletonList("Translator error 500. Using TikTok."), toasts);
    }

    // -- The older batch path ---------------------------------------------------------------------

    @Test public void theOlderPathWaitsForTheServiceThenShowsItsTranslation() throws Exception {
        pickDeepL();
        answer(200, "{\"translations\":[{\"text\":\"Hello friend\"}]}");
        Comment comment = new Comment("c1", "Hola amigo");
        Runner runner = new Runner(Collections.singletonList(new Result("c1", "Hi friend")),
                Collections.singletonList(comment));

        runner.run();
        assertEquals("the batch waits for the service", 0, runner.runs);
        assertTrue("the comment filter waits with it", ServiceTranslations.holds(runner));

        long deadline = System.currentTimeMillis() + 5_000;
        while (runner.runs == 0 && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertEquals("the batch ran again once the answer came", 1, runner.runs);
        assertEquals(Collections.singletonList("Hello friend"), runner.shown);
        assertEquals(Collections.singletonList(0), runner.spans);
        assertFalse(ServiceTranslations.holds(runner));
        assertEquals(1, sent.size());
    }

    @Test public void theOlderPathGoesStraightThroughWhenNothingIsMissing() {
        Runner runner = new Runner(Collections.singletonList(new Result("c1", "Hi friend")),
                Collections.singletonList(new Comment("c1", "Hola amigo")));
        runner.run();
        assertEquals("TikTok's own picked: nothing waits", 1, runner.runs);
        assertEquals(Collections.singletonList("Hi friend"), runner.shown);
        assertEquals(Collections.singletonList(1), runner.spans);
    }

    // -- The key ----------------------------------------------------------------------------------

    @Test public void theKeyIsSealedAndStaysOutOfEveryExport() throws Exception {
        assertFalse(Settings.COMMENT_TRANSLATION_KEY.includeWithImportExport);
        pickDeepL();
        assertEquals(KEY, ServiceTranslations.key());
        String stored = Settings.COMMENT_TRANSLATION_KEY.get();
        assertTrue("the key was kept as typed", SealedText.isSealed(stored));
        assertFalse(stored.contains(KEY));

        String backup = SettingsBackup.create(false);
        assertTrue(backup.contains("comment_translation_service"));
        assertFalse(backup.contains("comment_translation_key"));
        assertFalse(backup.contains(KEY));
        assertFalse(backup.contains(stored));

        ChangedSettingsReport.install();
        String report = LogBufferManager.buildExportText();
        assertTrue(report, report.contains("comment_translation_service deepl"));
        assertFalse(report.contains("comment_translation_key"));
        assertFalse(report.contains(KEY));
        assertFalse(report.contains(stored));
    }

    @Test public void theKeyRowShowsWhatWasTypedAndSavesItSealed() throws Exception {
        String saved = ServiceTranslations.keySealing().seal(" " + KEY + " ");
        assertTrue(SealedText.isSealed(saved));
        assertFalse(saved.contains(KEY));
        assertEquals(KEY, ServiceTranslations.keySealing().reveal(saved));
        assertEquals("something that can't be opened shows nothing", "",
                ServiceTranslations.keySealing().reveal(SealedText.PREFIX + "not ours"));
    }

    // -- Helpers ----------------------------------------------------------------------------------

    private void pickDeepL() {
        Settings.COMMENT_TRANSLATION_SERVICE.save("deepl");
        Settings.COMMENT_TRANSLATION_KEY.save(KEY);
    }

    private void answer(int status, String body) {
        ServiceTranslations.transport = (request, timeoutMs) -> {
            sent.add(request);
            return new TranslationClient.Reply(status, body);
        };
    }

    /** The store runs on TikTok's background threads; Robolectric's test thread is the main one. */
    private <T> T offMain(java.util.concurrent.Callable<T> call) throws Exception {
        Future<T> result = background.submit(call);
        T value = result.get(15, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        return value;
    }

    /** Stands in for the keystore: the sealed form is the text backwards behind the prefix. */
    private static final class FakeSealer implements ServiceTranslations.Sealer {
        @Override public String seal(String plain) {
            return SealedText.PREFIX + new StringBuilder(plain).reverse();
        }

        @Override public String unseal(String stored) throws IOException {
            if (!SealedText.isSealed(stored) || stored.endsWith("not ours")) throw new IOException("not this phone's");
            return new StringBuilder(stored.substring(SealedText.PREFIX.length())).reverse().toString();
        }
    }

    /** TikTok's comment model, by the getters the comment code reads. */
    public static final class Comment {
        private final String cid;
        private final String text;

        Comment(String cid, String text) {
            this.cid = cid;
            this.text = text;
        }

        public String getCid() { return cid; }

        public String getText() { return text; }
    }

    /** kotlin.Pair, as the batch map hands the store its comments. */
    public static final class Pair {
        private final Object first;

        Pair(Object first) {
            this.first = first;
        }

        public Object getFirst() { return first; }
    }

    /** TranslationResult: public fields and nothing else. */
    public static final class Result {
        public final String contentId;
        public final String translatedContent;
        public final List<Object> textExtra = new ArrayList<>(Collections.singletonList("TikTok's span"));

        Result(String contentId, String translatedContent) {
            this.contentId = contentId;
            this.translatedContent = translatedContent;
        }
    }

    public static final class Task {
        public final List<Comment> LIZ;

        Task(List<Comment> comments) {
            LIZ = new ArrayList<>(comments);
        }
    }

    /**
     * The older path's completion as the patch leaves it: the hold first, then each result's
     * translation and spans read through the service's hooks.
     */
    public static final class Runner implements Runnable {
        public final Object l0;
        public final Task l1;
        int runs;
        final List<String> shown = new ArrayList<>();
        final List<Integer> spans = new ArrayList<>();

        Runner(List<Result> results, List<Comment> requested) {
            l0 = results;
            l1 = new Task(requested);
        }

        @Override public void run() {
            if (ServiceTranslations.holds(this)) return;
            runs++;
            for (Object each : (List<?>) l0) {
                Result result = (Result) each;
                shown.add(ServiceTranslations.shownText(result, result.translatedContent));
                spans.add(ServiceTranslations.shownExtras(result.textExtra).size());
            }
        }
    }
}
