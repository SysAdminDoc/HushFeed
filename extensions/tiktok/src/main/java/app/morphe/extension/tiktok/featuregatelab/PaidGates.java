/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.featuregatelab;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Gates the Lab never changes: TikTok's paid space. That covers subscriptions, Super Fan and
 * fan clubs, paid content and paywalls, LIVE gifts, coins and wallets, payments, Promote,
 * ad-free, AI credits and quotas, and rewards. Changing one could open something TikTok sells,
 * so these gates are left out of the catalogue, refused on save and import, dropped from
 * backups and stored rules, and never applied.
 *
 * <p>The match is on words of the key: split at anything not a letter, where camelCase starts a
 * new word and where letters meet digits (vip2), so a new build's gates are covered without a
 * list of names. A word that only starts or ends with a paid word counts too (gifting,
 * paidcontent, webpay), and so does one holding a long paid word anywhere (xpremiumx), because
 * server keys glue words together. It errs wide: a few unrelated gates that share a word are
 * left out too.
 *
 * <p>A structured rule names fields inside TikTok's config object as well as the gate, so its
 * field names go through the same match ({@link #namesPaidField}): a harmless gate can carry a
 * paid switch one level down.
 */
public final class PaidGates {
    private static final Set<String> WORDS = new HashSet<>(Arrays.asList(
            "paid", "prepaid", "unpaid", "paywall", "premium", "vip", "pgc", "iap",
            "purchase", "repurchase",
            "subscription", "subscriptions", "subscribe", "subscribing", "subscriber",
            "subscribers", "superfan", "privilege", "privileges", "membership",
            "gift", "gifts", "coin", "coins", "diamond", "diamonds", "recharge", "wallet",
            "pay", "payment", "payments", "credit", "credits", "coupon", "coupons",
            "voucher", "vouchers", "promote", "monetization", "m10n",
            "entitlement", "entitlements", "unlock", "unlocked",
            "reward", "rewards", "bonus", "benefit", "benefits"
    ));

    /**
     * Paid words a glued word may start or end with. Short ones match only at an end, since
     * three or four letters turn up inside unrelated words (miniapp holds iap).
     */
    private static final String[] STEMS = {
            "paid", "pay", "vip", "pgc", "iap", "gift", "coin",
            "paywall", "premium", "purchase", "subscription", "subscribe", "subscriber",
            "superfan", "privilege", "membership", "diamond", "recharge", "wallet",
            "credit", "coupon", "voucher", "promote", "monetization", "entitlement",
            "unlock", "reward", "bonus", "benefit"
    };

    /** A stem this long counts anywhere inside a glued word. */
    private static final int ANYWHERE_LENGTH = 5;

    /**
     * Glued words that start or end with a paid stem and are not about money: a payload is
     * data, and TikTok's unsubscribe keys drop event listeners and notification mail.
     */
    private static final Set<String> HARMLESS = new HashSet<>(Arrays.asList(
            "payload", "payloads", "unsubscribe", "unsubscribed", "unsubscribes"
    ));

    /** Two words that name a paid thing only together ("trial" or "quota" alone is often not). */
    private static final String[][] PAIRS = {
            {"super", "fan"}, {"fans", "club"}, {"fan", "club"}, {"ad", "free"},
            {"sub", "only"}, {"free", "trial"}, {"ai", "quota"}
    };

    /** How deep {@link #namesPaidField} looks, the same bound a stored structured value has. */
    private static final int MAX_DEPTH = 32;

    private PaidGates() {
    }

    public static boolean isPaid(String key) {
        if (key == null || key.isEmpty()) return false;
        for (String token : tokens(key, false)) {
            // m10n keeps its digits, so it is read before letters and digits part.
            if (WORDS.contains(token)) return true;
        }
        String[] words = tokens(key, true);
        for (String word : words) {
            if (WORDS.contains(word) || gluedPaid(word)) return true;
        }
        for (int i = 0; i + 1 < words.length; i++) {
            for (String[] pair : PAIRS) {
                if (pair[0].equals(words[i]) && pair[1].equals(words[i + 1])) return true;
            }
        }
        return false;
    }

    /**
     * Whether a structured value names a paid field at any depth: an object's own names, and
     * the names inside every object it holds, arrays included. The first such name, or null.
     */
    public static String namesPaidField(Object value) {
        return namesPaidField(value, 0);
    }

    private static String namesPaidField(Object value, int depth) {
        if (depth > MAX_DEPTH) return null;
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            Iterator<String> names = object.keys();
            while (names.hasNext()) {
                String name = names.next();
                // "__class" and its kin are the Lab's own markers, not TikTok's fields.
                if (!name.startsWith("__") && isPaid(name)) return name;
                String nested = namesPaidField(object.opt(name), depth + 1);
                if (nested != null) return nested;
            }
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) {
                String nested = namesPaidField(array.opt(i), depth + 1);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    /**
     * First paid field in a structured rule. The apply step reports malformed values separately.
     */
    static String namesPaidField(String type, String value) {
        if (value == null || !"OBJECT".equals(FeatureGateLabStore.normalizeType(type))) return null;
        return namesPaidField(FeatureGateLabStore.readStructuredValue(value));
    }

    /** Whether a rule stays out: its gate is paid, or its structured value names a paid field. */
    public static boolean isPaidRule(String key, String type, String value) {
        return isPaid(key) || namesPaidField(type, value) != null;
    }

    private static boolean gluedPaid(String word) {
        if (word.length() < 4 || HARMLESS.contains(word)) return false;
        for (String stem : STEMS) {
            if (word.length() <= stem.length()) continue;
            if (word.startsWith(stem) || word.endsWith(stem)) return true;
            if (stem.length() >= ANYWHERE_LENGTH && word.contains(stem)) return true;
        }
        for (String[] pair : PAIRS) {
            String glued = pair[0] + pair[1];
            if (word.startsWith(glued)) return true;
            // "ad" and "ai" end too many words (download, thai) to match a glued pair's end.
            if (pair[0].length() > 2 && word.endsWith(glued)) return true;
        }
        return false;
    }

    /**
     * The key's words, lower case. With {@code lettersOnly} digits split words and are dropped
     * (vip2 is vip); without, a run of letters and digits stays one word (m10n).
     */
    private static String[] tokens(String key, boolean lettersOnly) {
        StringBuilder spaced = new StringBuilder(key.length() + 8);
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (i > 0 && Character.isUpperCase(c)) {
                char before = key.charAt(i - 1);
                if (Character.isLowerCase(before) || Character.isDigit(before)) spaced.append('_');
            }
            spaced.append(c);
        }
        String lower = spaced.toString().toLowerCase(Locale.ROOT);
        String[] parts = lower.split(lettersOnly ? "[^a-z]+" : "[^a-z0-9]+");
        List<String> result = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (!part.isEmpty()) result.add(part);
        }
        return result.toArray(new String[0]);
    }
}
