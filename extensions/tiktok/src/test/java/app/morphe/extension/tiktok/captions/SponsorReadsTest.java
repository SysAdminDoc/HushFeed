/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Based on max-chad's pull request #853.
 */
package app.morphe.extension.tiktok.captions;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.tiktok.download.CaptionCues;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/**
 * Skip sponsor reads (#853): the classifier's verdict on each labeled caption line. examples.tsv
 * is what scripts/FitSponsorReads.java fits the weights on; checks.tsv is kept out of the fit and
 * is mostly lines that look like a pitch and aren't, so a false skip there fails the build.
 */
public class SponsorReadsTest {
    /** PromoSkip.JOIN_GAP_MS, without loading PromoSkip and its Android parts outside Robolectric. */
    private static final long JOIN_GAP_MS = 400;
    /** Lines from examples.tsv the classifier still misses: a bare "ad" marker and links "in the description". */
    private static final List<String> KNOWN_MISSES = Arrays.asList(
            "Реклама. Переходите по ссылке в описании.",
            "Код РОЗА в описании даст вам скидку тридцать процентов.",
            "Ссылка в описании, по ней первый месяц бесплатно.");

    private static List<String[]> rows(String name) throws IOException {
        List<String[]> rows = new ArrayList<>();
        try (InputStream in = SponsorReadsTest.class.getResourceAsStream("/sponsor-reads/" + name)) {
            assertTrue(name + " is missing", in != null);
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.trim().isEmpty() || line.startsWith("#")) continue;
                String[] fields = line.split("\t", 3);
                assertEquals("lang, label and text: " + line, 3, fields.length);
                rows.add(fields);
            }
        }
        return rows;
    }

    private static boolean skips(String line) {
        return SponsorReads.detect(List.of(new CaptionCues.Cue(0, 2_000, line)), JOIN_GAP_MS)[0];
    }

    @Test public void theLabeledExamplesGetTheirVerdictsAndNoneIsSkippedByMistake() throws IOException {
        List<String> falseSkips = new ArrayList<>();
        List<String> misses = new ArrayList<>();
        List<String[]> rows = rows("examples.tsv");
        for (String[] row : rows) {
            boolean read = "1".equals(row[1]);
            if (skips(row[2]) == read) continue;
            (read ? misses : falseSkips).add(row[2]);
        }
        assertEquals(156, rows.size());
        assertEquals("skipped lines that aren't a sponsor read", new ArrayList<String>(), falseSkips);
        assertEquals(KNOWN_MISSES, misses);
    }

    @Test public void linesThatLookLikeAPitchButArentPlayOn() throws IOException {
        List<String> wrong = new ArrayList<>();
        int sponsorReads = 0;
        for (String[] row : rows("checks.tsv")) {
            boolean read = "1".equals(row[1]);
            if (read) sponsorReads++;
            if (skips(row[2]) != read) wrong.add(row[1] + " " + row[2]);
        }
        assertTrue("checks.tsv should hold real reads too", sponsorReads >= 15);
        assertEquals(new ArrayList<String>(), wrong);
    }

    @Test public void aPitchSomeoneRetellsOnTheNextOrLastLineIsKept() {
        assertArrayEquals(new boolean[]{false, false}, SponsorReads.detect(List.of(
                new CaptionCues.Cue(0, 1_500, "He said"),
                new CaptionCues.Cue(1_600, 3_500, "use my code for 20% off")), JOIN_GAP_MS));
        assertArrayEquals(new boolean[]{false, false}, SponsorReads.detect(List.of(
                new CaptionCues.Cue(0, 2_000, "Use my code ATLAS for 20% off"),
                new CaptionCues.Cue(2_100, 3_500, "is what the ad says")), JOIN_GAP_MS));
        assertArrayEquals(new boolean[]{false, false}, SponsorReads.detect(List.of(
                new CaptionCues.Cue(0, 1_500, "Блогер сказал:"),
                new CaptionCues.Cue(1_600, 3_500, "по моей ссылке скидка двадцать процентов")), JOIN_GAP_MS));
        assertArrayEquals("the same pitch alone is a read", new boolean[]{true}, SponsorReads.detect(List.of(
                new CaptionCues.Cue(1_600, 3_500, "use my code for 20% off")), JOIN_GAP_MS));
    }

    @Test public void jobsCodeAndOtherLanguagesSplitAcrossLinesPlayOn() {
        assertArrayEquals(new boolean[4], SponsorReads.detect(List.of(
                new CaptionCues.Cue(0, 1_500, "My mom paid me"),
                new CaptionCues.Cue(1_600, 3_000, "to mow the lawn"),
                new CaptionCues.Cue(3_100, 4_500, "I get a commission"),
                new CaptionCues.Cue(4_600, 6_000, "on every house I sell")), JOIN_GAP_MS));
        assertArrayEquals(new boolean[3], SponsorReads.detect(List.of(
                new CaptionCues.Cue(0, 1_500, "Bonus tip: use this"),
                new CaptionCues.Cue(1_600, 3_000, "code to sort the list"),
                new CaptionCues.Cue(3_100, 4_500, "faster than before")), JOIN_GAP_MS));
        assertArrayEquals(new boolean[3], SponsorReads.detect(List.of(
                new CaptionCues.Cue(0, 1_500, "Usa mi código"),
                new CaptionCues.Cue(1_600, 3_000, "para un descuento del veinte por ciento"),
                new CaptionCues.Cue(3_100, 4_500, "Mit meinem Code bekommst du zwanzig Prozent Rabatt")),
                JOIN_GAP_MS));
    }

    @Test public void emptyOrOddCaptionsFindNothing() {
        assertEquals(0, SponsorReads.detect(new ArrayList<>(), JOIN_GAP_MS).length);
        assertArrayEquals(new boolean[5], SponsorReads.detect(List.of(
                new CaptionCues.Cue(0, 1_000, ""),
                new CaptionCues.Cue(1_000, 2_000, "   "),
                new CaptionCues.Cue(2_000, 3_000, "... ♪"),
                new CaptionCues.Cue(3_000, 3_000, "Use my code ATLAS for 20% off"),
                new CaptionCues.Cue(4_000, 30_000, "This video is sponsored by Atlas")), JOIN_GAP_MS));
    }
}
