package app.morphe.extension.tiktok.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

/**
 * The translation services a reader can pick for comments (#852): the request each one gets,
 * shaped the way its documentation asks, the reply read back out of the JSON it documents, and the
 * address rule for an OpenAI-compatible server. Nothing here opens a connection.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TranslationServiceTest {
    private static final String KEY = "k-123456789-secret";
    private static final List<String> TWO = Arrays.asList("Hola amigo", "Que bonito\nvideo");

    // -- DeepL ------------------------------------------------------------------------------------

    @Test public void deepLGetsItsDocumentedRequest() throws Exception {
        TranslationService.Request free = TranslationService.request("deepl", " abc:fx ", "", "", TWO, "en");
        assertEquals("a key ending :fx is a free plan key", "https://api-free.deepl.com/v2/translate", free.url);
        assertEquals("DeepL-Auth-Key abc:fx", free.headers.get("Authorization"));
        JSONObject body = new JSONObject(free.body);
        assertEquals(new JSONArray(TWO).toString(), body.getJSONArray("text").toString());
        assertEquals("EN-US", body.getString("target_lang"));

        TranslationService.Request pro = TranslationService.request("deepl", KEY, "", "", TWO, "pt-PT");
        assertEquals("https://api.deepl.com/v2/translate", pro.url);
        assertEquals("PT-PT", new JSONObject(pro.body).getString("target_lang"));
    }

    @Test public void deepLsReplyIsReadInOrder() throws Exception {
        String reply = "{\"translations\":[{\"detected_source_language\":\"ES\",\"text\":\"Hello friend\"},"
                + "{\"detected_source_language\":\"ES\",\"text\":\"What a nice video\"}]}";
        assertEquals(Arrays.asList("Hello friend", "What a nice video"),
                TranslationService.answers("deepl", 200, reply, 2));
    }

    @Test public void deepLsTargetsNeedAVariantOrAScript() {
        assertEquals("EN-GB", TranslationService.deeplTarget("en-GB"));
        assertEquals("EN-US", TranslationService.deeplTarget("en"));
        assertEquals("PT-BR", TranslationService.deeplTarget("pt"));
        assertEquals("ZH-HANS", TranslationService.deeplTarget("zh-Hans"));
        assertEquals("ZH-HANT", TranslationService.deeplTarget("zh-Hant"));
        assertEquals("ZH-HANT", TranslationService.deeplTarget("zh_TW"));
        assertEquals("ID", TranslationService.deeplTarget("in"));
        assertEquals("NB", TranslationService.deeplTarget("no"));
        assertEquals("DE", TranslationService.deeplTarget("de"));
    }

    // -- Google -----------------------------------------------------------------------------------

    @Test public void googleGetsItsDocumentedRequestWithTheKeyInAHeader() throws Exception {
        TranslationService.Request request = TranslationService.request("google", KEY, "", "", TWO, "zh-Hant");
        assertEquals("https://translation.googleapis.com/language/translate/v2", request.url);
        assertEquals(KEY, request.headers.get("X-Goog-Api-Key"));
        assertFalse("the key stays out of the address", request.url.contains(KEY));
        JSONObject body = new JSONObject(request.body);
        assertEquals(new JSONArray(TWO).toString(), body.getJSONArray("q").toString());
        assertEquals("zh-TW", body.getString("target"));
        assertEquals("text", body.getString("format"));
        assertEquals("fil goes out as Google's tl", "tl", TranslationService.googleTarget("fil"));
        assertEquals("he", TranslationService.googleTarget("iw"));
    }

    @Test public void googlesReplyIsReadInOrder() throws Exception {
        String reply = "{\"data\":{\"translations\":[{\"translatedText\":\"Hello friend\",\"detectedSourceLanguage\":\"es\"},"
                + "{\"translatedText\":\"What a nice video\",\"detectedSourceLanguage\":\"es\"}]}}";
        assertEquals(Arrays.asList("Hello friend", "What a nice video"),
                TranslationService.answers("google", 200, reply, 2));
    }

    // -- OpenAI-compatible ------------------------------------------------------------------------

    @Test public void anOpenAiCompatibleServerGetsNumberedLinesAndAnInstruction() throws Exception {
        TranslationService.Request request = TranslationService.request("openai", KEY,
                "https://llm.example.com/v1/", "gpt-4o-mini", TWO, "de");
        assertEquals("https://llm.example.com/v1/chat/completions", request.url);
        assertEquals("Bearer " + KEY, request.headers.get("Authorization"));
        JSONObject body = new JSONObject(request.body);
        assertEquals("gpt-4o-mini", body.getString("model"));
        JSONArray messages = body.getJSONArray("messages");
        assertEquals(2, messages.length());
        assertEquals("system", messages.getJSONObject(0).getString("role"));
        String instruction = messages.getJSONObject(0).getString("content");
        assertTrue(instruction, instruction.contains("German") && instruction.contains("translations only"));
        assertEquals("user", messages.getJSONObject(1).getString("role"));
        assertEquals("a line break inside a comment doesn't start another number",
                "1. Hola amigo\n2. Que bonito video", messages.getJSONObject(1).getString("content"));

        TranslationService.Request keyless = TranslationService.request("openai", "",
                "http://192.168.1.20:11434/v1", "llama3", TWO, "de");
        assertNull("a server at home may take no key", keyless.headers.get("Authorization"));
        assertEquals("http://192.168.1.20:11434/v1/chat/completions", keyless.url);
    }

    @Test public void aChatReplyIsReadDefensively() throws Exception {
        String reply = "{\"id\":\"chatcmpl-1\",\"object\":\"chat.completion\",\"choices\":[{\"index\":0,"
                + "\"message\":{\"role\":\"assistant\",\"content\":"
                + JSONObject.quote("<think>Two lines.</think>\n```\n1. Hello friend\n2) What a nice\nvideo\n```")
                + "},\"finish_reason\":\"stop\"}]}";
        assertEquals(Arrays.asList("Hello friend", "What a nice video"),
                TranslationService.answers("openai", 200, reply, 2));

        assertEquals("one comment may come back without its number", Arrays.asList("Hello friend"),
                TranslationService.numberedAnswers("Hello friend", 1));
        assertEquals(Arrays.asList("a", "b"), TranslationService.numberedAnswers("2. b\n1: a", 2));
    }

    @Test public void aReplyThatDoesNotMatchTheCommentsIsAFailure() {
        refused("openai", 200, chat("1. Hello friend"), 2, TranslationService.Reason.UNREADABLE);
        refused("openai", 200, chat("Sure! Here you go."), 2, TranslationService.Reason.UNREADABLE);
        refused("openai", 200, chat("1. a\n2. "), 2, TranslationService.Reason.UNREADABLE);
        refused("deepl", 200, "{\"translations\":[{\"text\":\"one\"}]}", 2, TranslationService.Reason.UNREADABLE);
        refused("google", 200, "{\"data\":{}}", 1, TranslationService.Reason.UNREADABLE);
        refused("deepl", 200, "<html>Bad gateway</html>", 1, TranslationService.Reason.UNREADABLE);
        refused("deepl", 403, "{\"message\":\"Wrong key\"}", 1, TranslationService.Reason.REFUSED);
        refused("google", 429, "", 1, TranslationService.Reason.REFUSED);
        refused("openai", 500, null, 1, TranslationService.Reason.REFUSED);
    }

    @Test public void aServiceThatIsNotSetUpIsNeverAsked() {
        assertEquals(TranslationService.Reason.NO_KEY, TranslationService.problem("deepl", " ", "", ""));
        assertEquals(TranslationService.Reason.NO_KEY, TranslationService.problem("google", null, "", ""));
        assertEquals(TranslationService.Reason.NOT_SET_UP,
                TranslationService.problem("openai", KEY, "https://llm.example.com/v1", " "));
        assertEquals(TranslationService.Reason.NOT_SET_UP,
                TranslationService.problem("openai", KEY, "http://llm.example.com/v1", "m"));
        assertNull(TranslationService.problem("openai", "", "https://llm.example.com/v1", "m"));
        try {
            TranslationService.request("deepl", "", "", "", TWO, "en");
            fail("asked without a key");
        } catch (TranslationService.Failure failure) {
            assertEquals(TranslationService.Reason.NO_KEY, failure.reason);
        }
    }

    @Test public void anUnknownSavedServiceIsTikToks() {
        assertEquals("tiktok", TranslationService.named(null));
        assertEquals("tiktok", TranslationService.named("bing"));
        assertEquals("deepl", TranslationService.named(" DeepL "));
        assertEquals("openai", TranslationService.named("openai"));
    }

    @Test public void theKeyIsNeverPrinted() throws Exception {
        TranslationService.Request request = TranslationService.request("deepl", KEY, "", "", TWO, "en");
        assertFalse(request.toString().contains(KEY));
        TranslationService.Failure failure = new TranslationService.Failure(TranslationService.Reason.REFUSED, 403);
        assertFalse(String.valueOf(failure.getMessage()).contains(KEY));
    }

    // -- The address rule -------------------------------------------------------------------------

    @Test public void httpsGoesAnywhereAndPlainHttpOnlyToThisPhoneOrHome() {
        for (String allowed : new String[] {"https://api.openai.com/v1", "https://127.0.0.1:9",
                "http://localhost:1234/v1", "http://127.0.0.1:8080", "http://10.0.0.5/v1", "http://172.16.0.1",
                "http://172.31.255.254", "http://192.168.1.20:11434/v1", "http://169.254.1.1",
                "http://[::1]:8080/v1", "http://[fd00::1]/v1", "http://[fe80::1]/v1",
                "https://llm.example.com/v1/chat/completions"}) {
            assertNotNull(allowed, TranslationService.chatEndpoint(allowed));
        }
        assertEquals("an address already ending in the path isn't doubled",
                "https://llm.example.com/v1/chat/completions",
                TranslationService.chatEndpoint("https://llm.example.com/v1/chat/completions/"));
        for (String refused : new String[] {null, "", "llm.example.com/v1", "http://llm.example.com/v1",
                "http://172.32.0.1", "http://11.0.0.1", "http://192.169.0.1", "http://[2001:db8::1]/v1",
                "http://192.168.1.300", "http://localhost.example.com", "ftp://192.168.1.20",
                "https://user:pass@llm.example.com/v1", "https://llm.example.com/v1?key=x",
                "https://llm.example.com/v1#x", "http://0x7f000001"}) {
            assertNull(refused, TranslationService.chatEndpoint(refused));
        }
        assertNull(TranslationService.baseUrlProblem(""));
        assertNull(TranslationService.baseUrlProblem("http://192.168.1.20:11434/v1"));
        assertNotNull(TranslationService.baseUrlProblem("http://llm.example.com/v1"));
    }

    private static String chat(String content) {
        return "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":" + JSONObject.quote(content) + "}}]}";
    }

    private static void refused(String service, int status, String body, int count, TranslationService.Reason reason) {
        try {
            List<String> answers = TranslationService.answers(service, status, body, count);
            fail(service + " " + status + " read as " + answers);
        } catch (TranslationService.Failure failure) {
            assertSame(service + " " + status, reason, failure.reason);
            if (reason == TranslationService.Reason.REFUSED) assertEquals(status, failure.status);
        }
    }
}
