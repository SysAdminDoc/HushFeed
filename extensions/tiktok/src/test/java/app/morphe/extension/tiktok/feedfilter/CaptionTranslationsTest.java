package app.morphe.extension.tiktok.feedfilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import app.morphe.extension.shared.diagnostics.FeedFilterCounters;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.translation.DoNotAutoTranslate;
import app.morphe.extension.tiktok.translation.TranslateInto;
import com.ss.android.ugc.aweme.feed.model.Aweme;
import com.ss.android.ugc.aweme.feed.model.FeedItemList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The export's Caption translation line (#786): what TikTok sent to translate each For You video's
 * captions with, for the language it translates into.
 */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class CaptionTranslationsTest {
    @Rule public final SettingsContextRule context = new SettingsContextRule();

    /** CaptionLanguage as 48.3.3 has it, the server's word on live translation included. */
    public static final class Language {
        public final String languageCode;
        public final long languageId;
        public final Boolean canTranslateRealtimeSkipTranslationLangCheck;
        Language(String code, Boolean live) {
            languageCode = code;
            languageId = code.hashCode();
            canTranslateRealtimeSkipTranslationLangCheck = live;
        }
    }

    public static final class Track {
        public final String languageCode;
        public final long languageId;
        Track(String code) {
            languageCode = code;
            languageId = code.hashCode();
        }
    }

    public static final class Model {
        public final Language originalCaptionLanguage;
        public final List<Object> captionList = new ArrayList<>();
        Model(Language original, String... tracks) {
            originalCaptionLanguage = original;
            for (String code : tracks) captionList.add(new Track(code));
        }
    }

    public static final class Video {
        final Model model;
        Video(Model model) { this.model = model; }
        public Object getCaptionModel() { return model; }
    }

    public static final class Item extends Aweme {
        final String aid;
        final Video video;
        Item(String aid, Model model) {
            this.aid = aid;
            this.video = new Video(model);
        }
        @Override public String getAid() { return aid; }
        @Override public String getShareUrl() { return null; }
        public Object getVideo() { return video; }
        public String getDesc() { return ""; }
    }

    @Before public void setUp() {
        forget();
    }

    @After public void tearDown() {
        forget();
    }

    private static void forget() {
        FeedItemsFilter.resetDiagnosticsForTests();
        Settings.TRANSLATE_INTO.resetToDefault();
        Settings.DONT_AUTO_TRANSLATE_LANGUAGES.resetToDefault();
        TranslateInto.resetForTests();
        DoNotAutoTranslate.withExcluded(null);
    }

    private static void page(Item... items) {
        FeedItemList page = new FeedItemList();
        page.items = new ArrayList<>(Arrays.asList(items));
        FeedItemsFilter.filter(page);
    }

    private static String line() {
        for (String line : FeedFilterCounters.report()) {
            if (line.startsWith(CaptionTranslations.SOURCE + ":")) return line;
        }
        return null;
    }

    @Test public void eachVideoSaysWhatTikTokOffersForTheReadersLanguage() {
        TranslateInto.target("zh-Hans");

        page(new Item("ready", new Model(new Language("en", false), "en", "zh-Hans")),
                new Item("live", new Model(new Language("ja", true), "ja")),
                new Item("neither", new Model(new Language("en", false), "en")),
                new Item("unset", new Model(new Language("en", null), "en", "zh-Hant")),
                new Item("same", new Model(new Language("zh-Hans", true), "zh-Hans")),
                // No captions to translate: the Captions line has these.
                new Item("empty", new Model(new Language("en", true))),
                new Item("noLanguage", new Model(null, "en")),
                new Item("bare", null));

        assertEquals("Caption translation: 1 lists, 5 items, 0 removed. "
                + "Kinds: notOffered 2, liveAllowed 1, ready 1, sameLanguage 1", line());
    }

    @Test public void theFirstPageWaitsForTikToksLanguage() {
        page(new Item("one", new Model(new Language("en", true), "en")));
        assertNull("TikTok hasn't said which language it translates into", line());

        TranslateInto.target("es");
        page(new Item("two", new Model(new Language("en", false), "en", "es")));

        assertEquals("Caption translation: 1 lists, 2 items, 0 removed. Kinds: liveAllowed 1, ready 1", line());
    }

    @Test public void aLanguageOnTheDontTranslateListIsMarked() {
        TranslateInto.target("zh-Hans");
        DoNotAutoTranslate.withExcluded(new String[]{"en"});

        page(new Item("kept", new Model(new Language("en", true), "en")),
                new Item("other", new Model(new Language("ja", true), "ja")));

        assertEquals("Caption translation: 1 lists, 2 items, 0 removed. "
                + "Kinds: liveAllowed 1, liveAllowed:dontTranslateList 1", line());
    }

    /**
     * The server's word on a video isn't all TikTok asks before it translates its captions live. An
     * account whose language isn't on its list had every such video down as liveAllowed, and the
     * export put on the app what TikTok's server had turned down.
     */
    @Test public void aLanguageTikTokDoesntTranslateLiveIntoIsSaid() {
        TranslateInto.target("zh-Hans");
        TranslateInto.liveLanguagesForTests(Collections.singletonMap("en", "en-US"));
        page(new Item("live", new Model(new Language("ja", true), "ja")),
                new Item("ready", new Model(new Language("ja", true), "ja", "zh-Hans")),
                new Item("neither", new Model(new Language("ja", false), "ja")));

        assertEquals("Caption translation: 1 lists, 3 items, 0 removed. "
                + "Kinds: liveLanguageNotOffered 1, notOffered 1, ready 1", line());
    }

    @Test public void anAccountThatGotNoListIsSaidToo() {
        TranslateInto.target("en");
        TranslateInto.liveLanguagesForTests(null);
        page(new Item("live", new Model(new Language("ja", true), "ja")));

        assertEquals("Caption translation: 1 lists, 1 items, 0 removed. Kinds: liveLanguageNotOffered 1", line());
    }

    /** TikTok looks through the keys and the values both, capitals or not. */
    @Test public void aLanguageOnTikToksLiveListCountsAsAllowed() {
        TranslateInto.target("zh-Hans");
        TranslateInto.liveLanguagesForTests(Collections.singletonMap("zh", "ZH-HANS"));
        page(new Item("value", new Model(new Language("ja", true), "ja")));
        TranslateInto.liveLanguagesForTests(Collections.singletonMap("zh-hans", "cmn"));
        page(new Item("key", new Model(new Language("ko", true), "ko")));

        assertEquals("Caption translation: 2 lists, 2 items, 0 removed. Kinds: liveAllowed 2", line());
    }

    /** Without a track in the original language there's nothing for TikTok to translate from. */
    @Test public void aVideoWithNoOriginalTrackIsSaid() {
        TranslateInto.target("es");
        page(new Item("other", new Model(new Language("en", true), "de")));

        assertEquals("Caption translation: 1 lists, 1 items, 0 removed. Kinds: noOriginalTrack 1", line());
    }

    @Test public void theReadersOwnChoiceInHushfeedIsTheLanguageCounted() {
        Settings.TRANSLATE_INTO.save("es");
        TranslateInto.target("en");

        page(new Item("spanish", new Model(new Language("en", false), "en", "es")));

        assertEquals("Caption translation: 1 lists, 1 items, 0 removed. Kinds: ready 1", line());
    }

    @Test public void videosThatWaitAreBounded() {
        for (int index = 0; index < CaptionTranslations.WAITING + 10; index++) {
            page(new Item("video" + index, new Model(new Language("en", true), "en")));
        }
        TranslateInto.target("es");
        page(new Item("last", new Model(new Language("en", true), "en")));

        assertEquals("Caption translation: 1 lists, 64 items, 0 removed. Kinds: liveAllowed 64", line());
    }
}
