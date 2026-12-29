/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.captions;

import java.util.Locale;
import java.util.regex.Pattern;

/** A small linear classifier over English and Russian promotion signals. */
final class SponsorClassifier {
    private static final Pattern PUNCTUATION = Pattern.compile("[^\\p{L}\\p{N}%']+");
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
        words("discount(?! code)|free (?:month|trial|gift|access)|(?:months?|weeks?) free|bonus|"
                + "save (?:\\d{1,2}|ten|twenty|thirty)|(?:percent|\\d{1,2} ?%|half) off|"
                + "скидк\\p{L}*|бонус\\p{L}*|подар\\p{L}*|(?:недел\\p{L}*|месяц(?:а|ев)?|доставка) бесплатно|"
                + "бесплатн\\p{L}* (?:период|доступ|месяц)"),
        words("use|using|tap|enter|entering|apply|click|through|with (?:my|our|code|the)|via|follow|sign up|gets you|"
                + "по (?:моему|моей|нашей|нашему|ссылке в)|с моим|с промокодом|дает|"
                + "вводите|введите|переходи\\p{L}*|используй(?:те)?|воспользуйтесь"),
        words("my (?:referral |promo |affiliate |discount |coupon )?(?:code|link)|our (?:coupon )?(?:code|link)|"
                + "(?:мой|моему|моей|моим|нашему|нашей) (?:реферальной )?(?:промокод\\p{L}*|код|ссылке)"),
        words("i (?:may )?(?:get|receive|earn) (?:a |a small )?commission|earn me a commission|"
                + "paid me to|paid me for|paid to (?:show|say|review|try|promote)|paid for this (?:video|review)|"
                + "заплатил\\p{L}* мне за|мне заплатил\\p{L}* за|за (?:этот )?обзор мне заплатил\\p{L}*|"
                + "(?:я получ\\p{L}*|мне начисляют) (?:небольш(?:ой|ую) )?(?:процент|комиссию)"),
        words("not|never|no sponsor|don't|isn't|wasn't|nobody|avoid|scams?|warning|fake|beware|"
                + "unsafe|suspicious|phishing|"
                + "red flag|no longer|не|нет|никак\\p{L}*|никогда|отменили|без рекламы|"
                + "обман\\p{L}*|развод|мошенник\\p{L}*|осторожно|берегитесь|фишинг"),
        words("how to|what is|should you|where do|does the|example|explain\\p{L}*|label|"
                + "(?:she|they|he|ad|app|it) (?:said|says|promises?|claims?)|"
                + "i (?:paid|use|used|bought|click|clicked|could|would|tried|applied|entered)|"
                + "(?:sample|source|example|my own) code|github|calculator|calculate|исходн\\p{L}* код|расчет\\p{L}*|"
                + "оплатил\\p{L}*|купил\\p{L}*|пишут|говорит|сказал\\p{L}*|обещают|"
                + "объясняю|почему|кто|как работает|пример\\p{L}*|"
                + "покажу где|расскажу как|обещали|что значит|как распознать|нашел|рассказать")
    };

    // Quantized logistic regression on the synthetic examples in tools/sponsor-reads.
    // Order: bias, disclosure, code/link, incentive, action, ownership, commission,
    // warning, discussion, code/link with incentive. FitSponsorReads scales them by 16.
    private static final byte[] WEIGHTS = {-42, 78, 0, -1, 34, 10, 65, -61, -47, 40};
    private static final int CODE_AND_BENEFIT = (1 << 1) | (1 << 2);
    private static final int WARNING_OR_DISCUSSION = (1 << 6) | (1 << 7);

    private SponsorClassifier() {}

    static boolean warning(int mask) {
        return (mask & (1 << 6)) != 0;
    }

    static boolean caution(int mask) {
        return (mask & WARNING_OR_DISCUSSION) != 0;
    }

    static boolean promotion(int mask) {
        if (caution(mask)) return false;
        int score = WEIGHTS[0];
        for (int i = 0; i < SIGNALS.length; i++) {
            if ((mask & (1 << i)) != 0) score += WEIGHTS[i + 1];
        }
        if ((mask & CODE_AND_BENEFIT) == CODE_AND_BENEFIT) score += WEIGHTS[9];
        return score >= 18;
    }

    static boolean disclosure(int mask) {
        return (mask & 1) != 0;
    }

    private static Pattern words(String pattern) {
        // JDK versions disagree about Cyrillic word boundaries. Normalization gives us spaces.
        return Pattern.compile("(?:^| )(?:" + pattern + ")(?= |$)");
    }

    static String normalize(String text) {
        return PUNCTUATION.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е')
                .replace('’', '\'')).replaceAll(" ").trim();
    }

    static int features(String text) {
        int mask = 0;
        for (int i = 0; i < SIGNALS.length; i++) {
            if (SIGNALS[i].matcher(text).find()) mask |= 1 << i;
        }
        return mask;
    }
}
