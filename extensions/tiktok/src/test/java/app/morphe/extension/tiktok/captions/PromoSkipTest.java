/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.SettingsContextRule;
import app.morphe.extension.tiktok.download.AdvancedDownloadsTest;
import app.morphe.extension.tiktok.download.CaptionCues;
import app.morphe.extension.tiktok.feedfilter.KeywordRules;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.FeedFilterPreferenceCategory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Skip promo lines (#493): a caption line holding a word from Promo words is skipped, the way
 * SponsorBlock skips a sponsor read, with an Undo that goes back and lets it play. No captions,
 * no match, the switch off or an empty list all mean the video plays as usual. Skip sponsor reads
 * (#853, based on max-chad's pull request) adds the lines SponsorReads finds, only with its patch
 * and its own switch.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PromoSkipTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    private static final long LENGTH = 60_000;
    private static final Object CONTROLLER = new Object();

    private final Map<String, List<CaptionCues.Cue>> captions = new HashMap<>();
    private final List<Long> seeks = new ArrayList<>();
    private final List<String> banners = new ArrayList<>();
    private Runnable undo;
    private int fetches;
    private boolean sponsorReadsPatched;

    @Before public void setUp() {
        PromoSkip.resetForTests();
        sponsorReadsPatched = SettingsStatus.sponsorReadsEnabled;
        SettingsStatus.sponsorReadsEnabled = false;
        PromoSkip.source = id -> {
            fetches++;
            return captions.getOrDefault(id, new ArrayList<>());
        };
        PromoSkip.seeker = (controller, target, length) -> {
            assertEquals(CONTROLLER, controller);
            assertEquals(LENGTH, length);
            seeks.add(target);
            return true;
        };
        PromoSkip.banner = (message, action) -> {
            banners.add(message);
            undo = action;
        };
        Settings.SKIP_PROMO_LINES.save(true);
        Settings.SKIP_PROMO_WORDS.save("casino, 1win, promo code");
        captions.put("v1", List.of(
            new CaptionCues.Cue(0, 4_000, "Hey everyone, today we cook"),
            new CaptionCues.Cue(10_000, 13_000, "Download 1WIN now and"),
            new CaptionCues.Cue(13_200, 16_000, "use my Promo\nCode for a bonus"),
            new CaptionCues.Cue(16_000, 20_000, "Back to the pasta")));
    }

    @After public void tearDown() {
        PromoSkip.resetForTests();
        PausedProcess.set(false);
        Settings.SKIP_PROMO_LINES.resetToDefault();
        Settings.SKIP_PROMO_WORDS.resetToDefault();
        Settings.SKIP_SPONSOR_READS.resetToDefault();
        SettingsStatus.sponsorReadsEnabled = sponsorReadsPatched;
    }

    private static void tick(String id, long position) throws Exception {
        PromoSkip.onProgress(CONTROLLER, id, position, LENGTH);
        Utils.awaitBackgroundTasksForTests();
    }

    @Test public void matchingLinesThatNearlyTouchAreOneStretch() {
        List<PromoSkip.Span> spans = PromoSkip.spans(captions.get("v1"), KeywordRules.parse("casino, 1win, promo code"));
        assertEquals(1, spans.size());
        assertEquals(10_000, spans.get(0).startMs);
        assertEquals(16_000, spans.get(0).endMs);
        assertEquals("1win", spans.get(0).rule);

        List<CaptionCues.Cue> apart = List.of(
            new CaptionCues.Cue(1_000, 2_000, "casino"),
            new CaptionCues.Cue(5_000, 6_000, "plain"),
            new CaptionCues.Cue(8_000, 9_000, "CASINO again"));
        assertEquals(2, PromoSkip.spans(apart, KeywordRules.parse("casino")).size());
        assertTrue(PromoSkip.spans(apart, KeywordRules.parse("")).isEmpty());
        assertEquals(1, PromoSkip.spans(apart, KeywordRules.parse("\"casino\" !& \"again\"")).size());
    }

    @Test public void aTickInsideAPromoSkipsToItsEndAndUndoGoesBack() throws Exception {
        tick("v1", 1_000);
        tick("v1", 2_000);
        assertTrue("nothing to skip before the promo", seeks.isEmpty());

        tick("v1", 10_300);
        assertEquals(List.of(16_000L), seeks);
        assertEquals(List.of("Skipped a promo line"), banners);

        undo.run();
        assertEquals(List.of(16_000L, 10_000L), seeks);
        tick("v1", 10_100);
        tick("v1", 12_000);
        assertEquals("Undo lets that stretch play", List.of(16_000L, 10_000L), seeks);
        assertEquals("the captions were read once", 1, fetches);
    }

    @Test public void aVideoWithoutCaptionsOrMatchesPlaysAsUsual() throws Exception {
        captions.put("plain", List.of(new CaptionCues.Cue(0, 5_000, "Just a dog")));
        tick("none", 100);
        tick("none", 3_000);
        tick("plain", 100);
        tick("plain", 3_000);
        assertTrue(seeks.isEmpty());
        assertTrue(banners.isEmpty());
    }

    @Test public void theSwitchOffAnEmptyListOrAPauseLeavesEveryVideoAlone() throws Exception {
        Settings.SKIP_PROMO_LINES.save(false);
        tick("v1", 1_000);
        tick("v1", 11_000);
        Settings.SKIP_PROMO_LINES.save(true);
        Settings.SKIP_PROMO_WORDS.save(" ");
        tick("v1", 1_000);
        tick("v1", 11_000);
        Settings.SKIP_PROMO_WORDS.save("casino");
        PausedProcess.set(true);
        tick("v1", 1_000);
        tick("v1", 11_000);
        assertTrue(seeks.isEmpty());
        assertEquals("nothing was fetched either", 0, fetches);
    }

    @Test public void aSponsorReadSkipsWithUndoOnceThePatchAndItsSwitchAreOn() throws Exception {
        Settings.SKIP_PROMO_LINES.save(false);
        captions.put("ad", List.of(
            new CaptionCues.Cue(0, 1_000, "First, open settings"),
            new CaptionCues.Cue(1_000, 2_500, "This video is sponsored by Atlas"),
            new CaptionCues.Cue(2_500, 4_000, "It works on five devices"),
            new CaptionCues.Cue(4_000, 5_000, "Use my promo"),
            new CaptionCues.Cue(5_100, 6_200, "code ATLAS for 20% off"),
            new CaptionCues.Cue(6_200, 8_000, "Back to the tutorial")));
        Settings.SKIP_SPONSOR_READS.save(true);
        tick("ad", 100);
        tick("ad", 1_200);
        assertEquals("without the patch nothing reads the captions", 0, fetches);
        SettingsStatus.sponsorReadsEnabled = true;
        Settings.SKIP_SPONSOR_READS.save(false);
        tick("ad", 100);
        tick("ad", 1_200);
        assertEquals("nor with its switch off", 0, fetches);

        Settings.SKIP_SPONSOR_READS.save(true);
        tick("ad", 100);
        tick("ad", 1_200);
        assertEquals("Skip promo lines can stay off", List.of(6_200L), seeks);
        assertEquals(List.of("Skipped a sponsor read"), banners);
        undo.run();
        tick("ad", 3_900);
        assertEquals(List.of(6_200L, 1_000L), seeks);
    }

    @Test public void promoWordsStillNeedSkipPromoLinesWhileSponsorReadsLooks() throws Exception {
        SettingsStatus.sponsorReadsEnabled = true;
        Settings.SKIP_SPONSOR_READS.save(true);
        Settings.SKIP_PROMO_LINES.save(false);
        Settings.SKIP_PROMO_WORDS.save("casino");
        captions.put("c", List.of(new CaptionCues.Cue(5_000, 7_000, "Casino night at grandma's")));
        tick("c", 100);
        tick("c", 5_500);
        assertTrue("a Promo word alone doesn't skip with Skip promo lines off", seeks.isEmpty());
        Settings.SKIP_PROMO_LINES.save(true);
        tick("c", 5_600);
        tick("c", 5_700);
        assertEquals(List.of(7_000L), seeks);
        assertEquals(List.of("Skipped a promo line"), banners);
        assertEquals("turning a switch on looks again", 2, fetches);
    }

    @Test public void theSwitchSitsUnderPromoWordsOnlyWithItsPatch() {
        boolean promoSkip = SettingsStatus.promoSkipEnabled;
        boolean feedFilter = SettingsStatus.feedFilterEnabled;
        SettingsStatus.promoSkipEnabled = true;
        SettingsStatus.feedFilterEnabled = true;
        try (var controller = Robolectric.buildActivity(AdvancedDownloadsTest.TestActivity.class).setup()) {
            var activity = controller.get();
            Utils.setContext(activity);
            var without = activity.getPreferenceManager().createPreferenceScreen(activity);
            new FeedFilterPreferenceCategory(activity, without);
            assertNotNull(without.findPreference(Settings.SKIP_PROMO_WORDS.key));
            assertNull(without.findPreference(Settings.SKIP_SPONSOR_READS.key));

            SettingsStatus.sponsorReadsEnabled = true;
            var with = activity.getPreferenceManager().createPreferenceScreen(activity);
            new FeedFilterPreferenceCategory(activity, with);
            assertNotNull(with.findPreference(Settings.SKIP_SPONSOR_READS.key));
        } finally {
            SettingsStatus.promoSkipEnabled = promoSkip;
            SettingsStatus.feedFilterEnabled = feedFilter;
        }
    }

    @Test public void russianOffersAndManualRulesAreIndependent() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(5_000, 7_000, "СКИДКА двадцать процентов"),
            new CaptionCues.Cue(1_000, 2_000, "Заставка"),
            new CaptionCues.Cue(3_000, 4_900, "По моей ссылке"));
        List<PromoSkip.Span> found = PromoSkip.spans(lines, KeywordRules.parse("заставка"), true);
        assertEquals(2, found.size());
        assertEquals("заставка", found.get(0).rule);
        assertEquals(3_000, found.get(1).startMs);
        assertEquals(7_000, found.get(1).endMs);
        assertTrue(found.get(1).sponsorRead);
        assertEquals("Promo words alone find only their own line", 1,
            PromoSkip.spans(lines, KeywordRules.parse("заставка")).size());
    }

    @Test public void warningsNegationAndDistantOffersStayVisible() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(0, 1_000, "This video is not"),
            new CaptionCues.Cue(1_000, 2_000, "sponsored by anyone"),
            new CaptionCues.Cue(2_000, 3_000, "Осторожно, по моей ссылке обещали скидку"),
            new CaptionCues.Cue(3_000, 4_000, "I tried the discount code"),
            new CaptionCues.Cue(5_000, 6_000, "Use my code"),
            new CaptionCues.Cue(7_000, 8_000, "20% off"),
            new CaptionCues.Cue(9_000, 10_000, "Use my link for a free trial? It's a scam"));
        assertTrue(PromoSkip.spans(lines, KeywordRules.parse(""), true).isEmpty());
    }

    @Test public void quotingAPitchBeforeCallingItAScamDoesNotSkipIt() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(0, 2_500, "They promise a discount if you use their link."),
            new CaptionCues.Cue(3_300, 5_000, "Be careful, that is a scam."));
        assertTrue(PromoSkip.spans(lines, KeywordRules.parse(""), true).isEmpty());
        assertEquals(1, PromoSkip.spans(lines, KeywordRules.parse("discount"), true).size());
    }

    @Test public void speechPausesCanJoinConfirmedPartsWithoutChangingWordRules() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(1_000, 3_000, "Спонсор этого выпуска — Атлас"),
            new CaptionCues.Cue(3_900, 6_000, "Атлас доставляет свежие продукты"),
            new CaptionCues.Cue(6_800, 9_000, "По моей ссылке вы получите скидку"));
        assertEquals(2, PromoSkip.spans(lines, KeywordRules.parse("Атлас")).size());
        assertTrue("without the switch nothing is a sponsor read", PromoSkip.spans(lines, KeywordRules.parse("")).isEmpty());
        List<PromoSkip.Span> found = PromoSkip.spans(lines, KeywordRules.parse(""), true);
        assertEquals(1, found.size());
        assertEquals(1_000, found.get(0).startMs);
        assertEquals(9_000, found.get(0).endMs);
    }

    @Test public void aSponsorMentionOrAUserInterfaceHintAloneIsNotAPitch() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(0, 2_000, "The festival was sponsored by the city"),
            new CaptionCues.Cue(2_000, 4_000, "How to use the discount code field"),
            new CaptionCues.Cue(4_000, 5_000, "Промокод уже истек"));
        assertTrue(PromoSkip.spans(lines, KeywordRules.parse(""), true).isEmpty());
    }

    @Test public void aLongUnrelatedPassageBetweenTwoPitchesIsKept() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(0, 2_000, "Sponsored by Atlas"),
            new CaptionCues.Cue(2_000, 7_000, "Here's how to change the setting"),
            new CaptionCues.Cue(7_000, 9_000, "Use our link for a free trial"));
        List<PromoSkip.Span> found = PromoSkip.spans(lines, KeywordRules.parse(""), true);
        assertEquals(2, found.size());
        assertNull(PromoSkip.spanAt(found, 4_000));
    }

    @Test public void codeExamplesQuotedAdsAndPastPurchasesAreNotCallsToBuy() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(0, 2_000, "Use my sample code to calculate a discount on every row"),
            new CaptionCues.Cue(2_000, 4_000, "Their ad said use my code for a bonus"),
            new CaptionCues.Cue(4_000, 6_000, "Оплатил со скидкой по ссылке из письма"),
            new CaptionCues.Cue(6_000, 8_000, "В обзоре он говорит, что по его ссылке будет скидка"));
        assertTrue(PromoSkip.spans(lines, KeywordRules.parse(""), true).isEmpty());
    }

    @Test public void talkingAboutUsingALinkIsNotAskingTheViewerToUseIt() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(0, 3_000, "When I click a link promising a bonus I close the tab"),
            new CaptionCues.Cue(3_000, 5_000, "The discount ended before I could use the link"),
            new CaptionCues.Cue(6_000, 8_000, "Tap the link below for a free trial"));
        List<PromoSkip.Span> found = PromoSkip.spans(lines, KeywordRules.parse(""), true);
        assertEquals(1, found.size());
        assertEquals(6_000, found.get(0).startMs);
    }

    @Test public void paidReviewDisclosuresCountInEitherLanguage() {
        List<CaptionCues.Cue> lines = List.of(
            new CaptionCues.Cue(0, 2_000, "North Labs paid me to try this"),
            new CaptionCues.Cue(6_000, 8_000, "За этот обзор мне заплатил производитель"));
        assertEquals(2, PromoSkip.spans(lines, KeywordRules.parse(""), true).size());
    }

    @Test public void pauseAndMissingCaptionsStillWinWithSponsorReads() throws Exception {
        SettingsStatus.sponsorReadsEnabled = true;
        Settings.SKIP_SPONSOR_READS.save(true);
        Settings.SKIP_PROMO_WORDS.save("");
        captions.put("ru", List.of(new CaptionCues.Cue(100, 2_000, "Спонсор этого выпуска — Атлас")));
        PausedProcess.set(true);
        tick("ru", 200);
        assertEquals(0, fetches);
        PausedProcess.set(false);
        tick("none", 200);
        tick("none", 300);
        assertTrue("a video without captions plays as usual", seeks.isEmpty());
        tick("ru", 200);
        tick("ru", 300);
        assertEquals(List.of(2_000L), seeks);
    }

    @Test public void aChangedListLooksAgain() throws Exception {
        Settings.SKIP_PROMO_WORDS.save("pasta");
        tick("v1", 1_000);
        tick("v1", 11_000);
        assertTrue(seeks.isEmpty());
        tick("v1", 17_000);
        assertEquals(List.of(20_000L), seeks);

        Settings.SKIP_PROMO_WORDS.save("casino");
        tick("v1", 17_500);
        tick("v1", 18_000);
        assertEquals(List.of(20_000L), seeks);
    }

    @Test public void theNextVideoGetsItsOwnLines() throws Exception {
        tick("v1", 1_000);
        tick("v2", 1_000);
        tick("v2", 11_000);
        assertTrue("v1's promo isn't in v2", seeks.isEmpty());
        assertEquals(2, fetches);
    }

    @Test public void theDownloadsSrtReadsBackAsCues() throws Exception {
        List<CaptionCues.Cue> cues = CaptionCues.parse(
            "1\n00:00:01,500 --> 00:00:03,000\nUse promo code\nHUSH10\n\n2\n01:00:00,000 --> 01:00:02,250\nBye\n\n");
        assertEquals(2, cues.size());
        assertEquals(1_500, cues.get(0).startMs);
        assertEquals(3_000, cues.get(0).endMs);
        assertEquals("Use promo code\nHUSH10", cues.get(0).text);
        assertEquals(3_600_000, cues.get(1).startMs);
        assertEquals(3_602_250, cues.get(1).endMs);
        assertTrue(CaptionCues.parse("not captions").isEmpty());
        assertTrue(CaptionCues.parse(null).isEmpty());
    }

    @Test public void aTickWithNothingToGoOnIsIgnored() throws Exception {
        PromoSkip.onProgress(null, "v1", 11_000, LENGTH);
        PromoSkip.onProgress(CONTROLLER, null, 11_000, LENGTH);
        PromoSkip.onProgress(CONTROLLER, "v1", 11_000, 0);
        Utils.awaitBackgroundTasksForTests();
        assertEquals(0, fetches);
        assertNull(undo);
    }
}
