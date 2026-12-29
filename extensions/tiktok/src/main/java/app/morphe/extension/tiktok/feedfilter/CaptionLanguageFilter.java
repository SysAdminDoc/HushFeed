/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.feedfilter;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

import com.ss.android.ugc.aweme.feed.model.Aweme;

/**
 * Keeps only videos whose original caption is in a language on the reader's list. TikTok marks
 * one caption track as the original ({@code isOriginalCaption}); the others are its translations.
 * A video with no original track, a tag that isn't a language, or two originals that disagree
 * is always kept: the list says which languages to keep, not what to do when nothing says.
 *
 * <p>Read on every batch rather than once when the feed path is built, so a change takes effect
 * without a restart. The parse is cached by the setting's text.
 */
public final class CaptionLanguageFilter implements IFilter {
    /** How many entries of a list and how many caption tracks of a video are looked at. */
    public static final int MAX_ENTRIES = 32;

    private static final String SEPARATOR = "\\s*[,\\n]\\s*";
    /** A BCP 47 primary language subtag: two or three letters. */
    private static final Pattern PRIMARY = Pattern.compile("[a-z]{2,3}");
    /**
     * Every ISO 639-1 code, carried here because the phone's list can't be trusted to hold them
     * all: Android 17's has no "tl", so Tagalog was refused with advice to type what it refused
     * (#815). Whatever the phone's list adds is taken as well.
     */
    private static final String ISO_639_1 = "aa ab ae af ak am an ar as av ay az ba be bg bh bi bm bn bo"
            + " br bs ca ce ch co cr cs cu cv cy da de dv dz ee el en eo es et eu fa ff fi fj fo fr fy ga"
            + " gd gl gn gu gv ha he hi ho hr ht hu hy hz ia id ie ig ii ik io is it iu ja jv ka kg ki kj"
            + " kk kl km kn ko kr ks ku kv kw ky la lb lg li ln lo lt lu lv mg mh mi mk ml mn mr ms mt my"
            + " na nb nd ne ng nl nn no nr nv ny oc oj om or os pa pi pl ps pt qu rm rn ro ru rw sa sc sd"
            + " se sg si sk sl sm sn so sq sr ss st su sv sw ta te tg th ti tk tl tn to tr ts tt tw ty ug"
            + " uk ur uz ve vi vo wa wo xh yi yo za zh zu";
    /**
     * Three-letter codes of the languages that have two-letter ones, mapped to those. TikTok
     * tags captions with the two letters, so "eng, spa" matched nothing and hid every English
     * and Spanish video the list was meant to keep.
     */
    private static final java.util.Map<String, String> TWO_LETTER = twoLetterCodes(Locale.getISOLanguages());

    static java.util.Map<String, String> twoLetterCodes(String[] platform) {
        java.util.Map<String, String> codes = new java.util.HashMap<>();
        // The carried codes first, so a language with an old spelling too ("he" and "iw") maps
        // to the same one on every phone.
        for (String two : isoLanguages(platform)) {
            try {
                String three = new Locale(two).getISO3Language();
                if (three.length() == 3 && !codes.containsKey(three)) codes.put(three, two);
            } catch (java.util.MissingResourceException ignored) {
                // No three-letter form for this one; its two letters are the only spelling.
            }
        }
        // A phone without "tl" may have no three-letter form for it either.
        if (!codes.containsKey("tgl")) codes.put("tgl", "tl");
        // ISO 639-2 spells twenty of them a second way, the bibliographic codes, which the
        // platform's tables don't give: "ger" and "fre" are as likely to be typed as "deu".
        String[][] bibliographic = {{"alb", "sq"}, {"arm", "hy"}, {"baq", "eu"}, {"bur", "my"},
                {"chi", "zh"}, {"cze", "cs"}, {"dut", "nl"}, {"fre", "fr"}, {"geo", "ka"},
                {"ger", "de"}, {"gre", "el"}, {"ice", "is"}, {"mac", "mk"}, {"mao", "mi"},
                {"may", "ms"}, {"per", "fa"}, {"rum", "ro"}, {"slo", "sk"}, {"tib", "bo"},
                {"wel", "cy"}};
        for (String[] pair : bibliographic) codes.put(pair[0], pair[1]);
        return codes;
    }

    private static String parsedFrom;
    private static Set<String> parsed = Collections.emptySet();

    /** The languages to keep, as lower-case primary subtags. */
    static synchronized Set<String> languages(String value) {
        if (value == null) value = "";
        if (value.equals(parsedFrom)) return parsed;
        Set<String> codes = new LinkedHashSet<>();
        for (String entry : value.trim().split(SEPARATOR)) {
            if (codes.size() >= MAX_ENTRIES) break;
            String code = primary(entry);
            if (code != null) codes.add(code);
        }
        parsedFrom = value;
        parsed = Collections.unmodifiableSet(codes);
        return parsed;
    }

    /**
     * What is wrong with a language list, for the row to say before it saves one, or null when
     * every entry is a language code. A misspelt entry would match no video, so the feed would
     * lose every captioned video in the languages the reader meant to keep.
     */
    public static String languageProblem(String value) {
        String bad = firstBadEntry(value);
        return bad == null ? null : L10n.f(
                "%1$s isn't a language code, so no video would ever match it. Use a code like en, es or fil.",
                bad);
    }

    /** The first entry of a language list that isn't a language code, or null. */
    public static String firstBadEntry(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;
        for (String entry : trimmed.split(SEPARATOR)) {
            // "en,,es" left a blank entry, which the filter skips, and the check refused the list
            // with an empty name in its message. The country check skips blanks the same way.
            if (entry.isEmpty() || isLanguage(primary(entry))) continue;
            return entry.trim();
        }
        return null;
    }

    /** The two-letter codes Android or TikTok may still spell the old way (Hebrew, Indonesian, Yiddish...). */
    private static final Set<String> OLD_TWO_LETTER = new java.util.HashSet<>(
            java.util.Arrays.asList("iw", "in", "ji", "jw", "mo", "sh"));
    private static final Set<String> TWO_LETTER_LANGUAGES = twoLetterLanguages(Locale.getISOLanguages());

    /** The carried ISO 639-1 codes, then any the phone's list adds. */
    private static Set<String> isoLanguages(String[] platform) {
        Set<String> codes = new LinkedHashSet<>(java.util.Arrays.asList(ISO_639_1.split(" ")));
        if (platform != null) codes.addAll(java.util.Arrays.asList(platform));
        return codes;
    }

    /** Every two-letter code a language list takes, given the phone's own list. */
    static Set<String> twoLetterLanguages(String[] platform) {
        Set<String> codes = isoLanguages(platform);
        codes.addAll(OLD_TWO_LETTER);
        return Collections.unmodifiableSet(codes);
    }

    /** Whether two letters are a language code; Translate into takes the same ones. */
    public static boolean isTwoLetterLanguage(String code) {
        return code != null && TWO_LETTER_LANGUAGES.contains(code);
    }

    /**
     * Whether a primary subtag names a language: any three letters, and two only when they're an
     * ISO 639-1 code. A country's two letters read as a language before, so "ph" for the
     * Philippines was taken and matched nothing, and Tagalog comments still got translated (#815).
     */
    static boolean isLanguage(String primary) {
        return primary != null && (primary.length() != 2 || TWO_LETTER_LANGUAGES.contains(primary));
    }

    /** The primary subtag of a tag like "en", "en-US" or "pt_BR", lower case, or null. */
    public static String primary(String tag) {
        if (tag == null) return null;
        String value = tag.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        int dash = value.indexOf('-');
        String first = dash < 0 ? value : value.substring(0, dash);
        if (!PRIMARY.matcher(first).matches()) return null;
        String two = TWO_LETTER.get(first);
        return two != null ? two : first;
    }

    @Override
    public boolean getEnabled() {
        return !languages(Settings.CAPTION_LANGUAGES.get()).isEmpty();
    }

    @Override
    public boolean getFiltered(Aweme item) {
        Set<String> keep = languages(Settings.CAPTION_LANGUAGES.get());
        if (keep.isEmpty()) return false;
        String language = originalLanguage(item);
        return language != null && !keep.contains(language);
    }

    /**
     * The primary language of the video's original caption track, or null when there is none,
     * its tag isn't a language, or two original tracks disagree.
     */
    static String originalLanguage(Aweme item) {
        Object video = Reflect.property(item, "getVideo", "video");
        Object model = Reflect.property(video, "getCaptionModel", "captionModel");
        Object list = Reflect.readField(model, "captionList");
        if (!(list instanceof List<?>)) return null;
        String found = null;
        int seen = 0;
        for (Object caption : (List<?>) list) {
            if (++seen > MAX_ENTRIES) break;
            if (!Boolean.TRUE.equals(Reflect.property(caption, "isOriginalCaption", "isOriginalCaption"))) continue;
            String language = primary(Reflect.string(caption, "getLanguageCode", "languageCode"));
            if (language == null) return null;
            if (found != null && !found.equals(language)) return null;
            found = language;
        }
        return found;
    }
}
