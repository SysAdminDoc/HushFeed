/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Based on max-chad's pull request #853.
 */
package app.morphe.extension.tiktok.captions;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import app.morphe.extension.tiktok.download.CaptionCues;

/**
 * Skip sponsor reads (#853): which caption lines are a sponsor read. TikTok can split "Use my
 * promo" and "code ATLAS for 20% off" into two lines, and neither says enough alone, so up to three
 * lines that touch are scored together, the shortest group that scores winning, so the speech
 * around it stays. A warning or a line reporting someone else's words keeps the line before and
 * after it, since a pitch quoted to warn about it, or to retell it, isn't one to skip.
 */
final class SponsorReads {
    private static final long MAX_WINDOW_MS = 12_000;
    // Allow a natural pause between confirmed parts of a read, not between weak signals.
    static final long PAUSE_MS = 1_000;
    private static final Pattern RESUME = Pattern.compile("(?:^| )(?:back to|moving on|возвращаемся|вернемся)(?= |$)");

    private SponsorReads() {
    }

    /** One answer per line of {@code cues}, sorted by start: true for a line to skip. */
    static boolean[] detect(List<CaptionCues.Cue> cues, long joinGapMs) {
        boolean[] skip = new boolean[cues.size()];
        String[] words = new String[cues.size()];
        int[] signals = new int[cues.size()];
        int blocked = -1;
        for (int i = 0; i < cues.size(); i++) {
            CaptionCues.Cue cue = cues.get(i);
            if (cue.text == null || cue.text.length() > 320 || cue.startMs < 0
                    || cue.endMs <= cue.startMs || cue.endMs - cue.startMs > MAX_WINDOW_MS) continue;
            String line = SponsorClassifier.normalize(cue.text);
            if (line.isEmpty()) continue;
            signals[i] = SponsorClassifier.features(line);
            if (SponsorClassifier.warning(signals[i]) || SponsorClassifier.reported(line)) {
                // A warning, or someone else's words, may precede or follow the pitch it quotes.
                if (i > 0 && adjacent(cues, i - 1, PAUSE_MS)) words[i - 1] = null;
                if (i + 1 < cues.size() && adjacent(cues, i, PAUSE_MS)) blocked = i + 1;
            } else if (i != blocked && !SponsorClassifier.caution(signals[i]) && !RESUME.matcher(line).find()) {
                words[i] = line;
            }
        }

        int disclosureEnd = -1;
        for (int i = 0; i < cues.size(); i++) {
            if (words[i] == null) {
                disclosureEnd = -1;
                continue;
            }
            CaptionCues.Cue cue = cues.get(i);
            String window = words[i];
            int mask = signals[i];
            for (int j = i; j >= 0 && j >= i - 2; j--) {
                if (j < i) {
                    if (words[j] == null || skip[j] || !adjacent(cues, j, joinGapMs)
                            || cue.endMs - cues.get(j).startMs > MAX_WINDOW_MS) break;
                    window = words[j] + " " + window;
                    mask = SponsorClassifier.features(window);
                }
                if (!SponsorClassifier.promotion(mask)) continue;
                if (SponsorClassifier.disclosure(mask)) {
                    disclosureEnd = i;
                } else if (j >= 2 && disclosureEnd == j - 2 && adjacent(cues, j - 2, PAUSE_MS)
                        && adjacent(cues, j - 1, PAUSE_MS)
                        && cues.get(j - 1).endMs - cues.get(j - 1).startMs <= 3_000
                        && cue.endMs - cues.get(j - 2).startMs <= MAX_WINDOW_MS) {
                    // A brief product description between the disclosure and the offer.
                    skip[j - 1] = true;
                }
                Arrays.fill(skip, j, i + 1, true);
                break;
            }
        }
        return skip;
    }

    private static boolean adjacent(List<CaptionCues.Cue> cues, int index, long joinGapMs) {
        long gap = cues.get(index + 1).startMs - cues.get(index).endMs;
        return gap >= 0 && gap <= joinGapMs;
    }
}
