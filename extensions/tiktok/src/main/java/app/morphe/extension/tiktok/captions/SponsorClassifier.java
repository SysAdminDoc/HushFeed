/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Based on max-chad's pull request #853.
 */
package app.morphe.extension.tiktok.captions;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Skip sponsor reads (#853): a small linear score over English and Russian promotion signals in
 * one caption line or a few joined ones. A warning or a line that talks about a pitch rather than
 * making one (a question, a quote, code or a game, a past purchase) never scores.
 */
final class SponsorClassifier {
    private static final Pattern PUNCTUATION = Pattern.compile("[^\\p{L}\\p{N}%']+");
    static final int DISCLOSURE = 0, CODE_OR_LINK = 1, INCENTIVE = 2, ACTION = 3, OWNERSHIP = 4,
            COMMISSION = 5, WARNING = 6, DISCUSSION = 7;
    private static final Pattern[] SIGNALS = {
        words("(?:^|(?:this|today's) (?:video|episode|post|ad) (?:(?:is|was) )?)sponsored by|"
                + "(?:episode|video|show) (?:is )?brought to you by|paid partnership|"
                + "(?:thanks|thank you) to (?:our|my) sponsor|"
                + "for sponsoring (?:this|the|today's) (?:video|episode|show)|"
                + "(?:our |the )?sponsor (?:today is|of today's)|"
                + "(?:видео|выпуск|ролик) спонсирует|"
                + "(?:партнер|спонсор) (?:этого |сегодняшнего )?(?:ролика|видео|выпуска)|"
                + "(?:ролик|видео|выпуск) (?:создан\\p{L}* |подготовлен\\p{L}* |снят\\p{L}* |выходит )?при поддержке|"
                + "(?:спасибо|благодарю) (?:нашему )?спонсор[уа]"),
        words("(?:(?:our|my|the|this) )?(?:(?:promo|referral|affiliate|discount|coupon) )?(?:code|link|links)|"
                + "промокод\\p{L}*|(?:мой |наш )?код|ссылк\\p{L}*"),
        // A bonus tip, level or round is part of the video, and saving minutes isn't a price.
        words("discount(?! code)|free (?:month|trial|gift|access)|(?:months?|weeks?) free|"
                + "bonus(?! (?:tip|tips|point|points|level|levels|round|rounds|chapter|track|tracks|episode|"
                + "question|questions|quiz|scene|stage|life|lives))|"
                + "save (?:\\d{1,3}|ten|fifteen|twenty|thirty|forty|fifty) ?(?:%|percent|dollars?|bucks)|"
                + "(?:percent|\\d{1,2} ?%|half) off|"
                + "скидк\\p{L}*|бонус\\p{L}*|подар\\p{L}*|(?:недел\\p{L}*|месяц(?:а|ев)?|доставка) бесплатно|"
                + "бесплатн\\p{L}* (?:период|доступ|месяц)"),
        // Going through, following or signing up with something only asks the viewer to act
        // when the something is a link or a code.
        words("use|using|tap|enter|entering|apply|click|sign up|gets you|"
                + "through (?:my|our|the|this|that|these|those) (?:\\p{L}+ )?links?|"
                + "with (?:my|our|the|this) (?:\\p{L}+ )?(?:code|link|links)|with code|"
                + "via (?:my|our|the|this|these) (?:\\p{L}+ )?links?|follow (?:the|my|our|this) links?|"
                + "по (?:моему|моей|нашей|нашему|ссылке в)|с моим|с промокодом|дает|"
                + "вводите|введите|переходи\\p{L}*|используй(?:те)?|воспользуйтесь"),
        words("my (?:referral |promo |affiliate |discount |coupon )?(?:code|link)|our (?:coupon )?(?:code|link)|"
                + "(?:мой|моему|моей|моим|нашему|нашей) (?:реферальной )?(?:промокод\\p{L}*|код|ссылке)"),
        // Paid to make this video, or a cut of what the viewer buys. Being paid for a job or a
        // sale of one's own isn't an ad; that kind of commission counts only beside shopping.
        words("paid me to (?:show|say|review|try|test|promote|feature|post|make|mention|share|talk about)|"
                + "paid me for (?:this|the|my) (?:video|review|post|shoutout|mention)|"
                + "paid to (?:show|say|review|try|promote)|paid for this (?:video|review|post)|"
                + "i may (?:get|receive|earn|make) (?:a )?(?:small )?commission|"
                + "(?:i )?(?:earn|make|get) (?:money|a commission|a cut) when you (?:shop|buy|order|purchase|sign up)|"
                + "(?:заплатил\\p{L}* мне|мне заплатил\\p{L}*) за (?:этот |это )?"
                + "(?:обзор|ролик|видео|рекламу|интеграцию|упоминание|пост)|"
                + "за (?:этот )?обзор мне заплатил\\p{L}*"),
        words("not|never|no sponsor|don't|isn't|wasn't|nobody|avoid|scams?|warning|fake|beware|"
                + "unsafe|suspicious|phishing|"
                + "red flag|no longer|не|нет|никак\\p{L}*|никогда|отменили|без рекламы|"
                + "обман\\p{L}*|развод|мошенник\\p{L}*|осторожно|берегитесь|фишинг"),
        // Someone else's pitch, a question about one, code, a game or a purchase already made.
        // Reported speech (REPORTED) counts here too.
        words("how to|what is|should you|where do|does the|example|explain\\p{L}*|label|"
                + "(?:their|his|her) (?:promo |referral |affiliate |discount |coupon )?(?:code|link|links)|"
                + "(?:a|any) (?:promo |referral |discount |coupon )?code|"
                + "i (?:paid|use|used|bought|click|clicked|could|would|tried|applied|entered)|"
                + "i (?:got|received|ordered|saved|redeemed)(?! you)|"
                + "(?:sample|source|example|my own) code|github|calculator|calculate|"
                + "snippet|variable|function|script|syntax|compiler?|debug\\p{L}*|python|javascript|terminal|"
                + "console|repository|repo|game|games|gameplay|in game|"
                + "исходн\\p{L}* код|расчет\\p{L}*|скрипт\\p{L}*|функци\\p{L}*|переменн\\p{L}*|консол\\p{L}*|"
                + "игр\\p{L}*|уровень|уровн\\p{L}*|"
                + "(?:их|его|ее) (?:\\p{L}+ )?(?:промокод\\p{L}*|код\\p{L}*|ссылк\\p{L}*)|"
                + "оплатил\\p{L}*|купил\\p{L}*|"
                + "объясняю|почему|кто|как работает|пример\\p{L}*|"
                + "покажу где|расскажу как|что значит|как распознать|нашел|рассказать")
    };
    /**
     * Someone else's words. TikTok can put "He said" and the pitch he said on two lines, so a line
     * like this keeps the lines on either side of it the way a warning does.
     */
    private static final Pattern REPORTED = words(
            "(?:she|they|he|ad|app|it) (?:promises?|claims?)|said|says|told (?:me|us)|wrote|claimed|"
                    + "пишут|говорит|сказал\\p{L}*|обещают|обещали");
    /** A commission of one's own counts as a disclosure only beside something the viewer buys. */
    private static final Pattern OWN_COMMISSION = words(
            "i (?:get|receive|earn|make) (?:a )?(?:small )?commission|earn me a commission|"
                    + "(?:я получ\\p{L}*|мне начисляют) (?:небольш(?:ой|ую) )?(?:процент|комиссию)");
    private static final Pattern SHOPPING = words(
            "purchases?|orders?|buy|buying|shop|shopping|links?|affiliate|покуп\\p{L}*|заказ\\p{L}*|ссылк\\p{L}*");

    // Quantized logistic regression on the 156 labeled sentences in the extension's test resources
    // (sponsor-reads/examples.tsv), written for the purpose, not taken from TikTok. Order: bias,
    // disclosure, code/link, incentive, action, ownership, commission, warning, discussion,
    // code/link with incentive. scripts/FitSponsorReads.java fits them, scaled by 16. Past the
    // warning and discussion gate, only a disclosure, a commission or a code or link with a
    // benefit and a call to use it reaches the cutoff.
    private static final byte[] WEIGHTS = {-40, 76, -6, 4, 34, 6, 66, -63, -55, 43};
    /** The score a window needs. */
    static final int CUTOFF = 18;
    private static final int CODE_AND_BENEFIT = (1 << CODE_OR_LINK) | (1 << INCENTIVE);
    private static final int WARNING_OR_DISCUSSION = (1 << WARNING) | (1 << DISCUSSION);

    private SponsorClassifier() {
    }

    static boolean warning(int mask) {
        return (mask & (1 << WARNING)) != 0;
    }

    static boolean caution(int mask) {
        return (mask & WARNING_OR_DISCUSSION) != 0;
    }

    static boolean promotion(int mask) {
        if (caution(mask)) return false;
        return score(mask) >= CUTOFF;
    }

    /** The window's score before the cutoff, warnings and talk about pitches included. */
    static int score(int mask) {
        int score = WEIGHTS[0];
        for (int i = 0; i < SIGNALS.length; i++) {
            if ((mask & (1 << i)) != 0) score += WEIGHTS[i + 1];
        }
        if ((mask & CODE_AND_BENEFIT) == CODE_AND_BENEFIT) score += WEIGHTS[9];
        return score;
    }

    static boolean disclosure(int mask) {
        return (mask & (1 << DISCLOSURE)) != 0;
    }

    private static Pattern words(String pattern) {
        // JDK versions disagree about Cyrillic word boundaries. Normalization gives us spaces.
        return Pattern.compile("(?:^| )(?:" + pattern + ")(?= |$)");
    }

    static String normalize(String text) {
        return PUNCTUATION.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е')
                .replace('’', '\'')).replaceAll(" ").trim();
    }

    /** The signals in a normalized line, one bit each in {@link #SIGNALS}' order. */
    static int features(String text) {
        int mask = 0;
        for (int i = 0; i < SIGNALS.length; i++) {
            if (SIGNALS[i].matcher(text).find()) mask |= 1 << i;
        }
        if (OWN_COMMISSION.matcher(text).find() && SHOPPING.matcher(text).find()) mask |= 1 << COMMISSION;
        if (reported(text)) mask |= 1 << DISCUSSION;
        return mask;
    }

    /** Whether a normalized line reports what someone else said or promised. */
    static boolean reported(String text) {
        return REPORTED.matcher(text).find();
    }
}
