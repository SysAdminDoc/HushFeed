/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.translation;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.tiktok.settings.L10n;

/**
 * What each comment translation service is asked and how its answer is read (#852): the request
 * for DeepL, Google Cloud Translation or an OpenAI-compatible chat model, and the translations
 * taken back out of the reply, in the order the comments went in. Nothing here opens a
 * connection, so every rule can be checked against a canned reply.
 *
 * <p>The key goes only into the request for the service it belongs to, and never into anything
 * this class says about a failure.
 */
public final class TranslationService {
    /** The saved values of the Translation service row. */
    public static final String TIKTOK = "tiktok";
    public static final String DEEPL = "deepl";
    public static final String GOOGLE = "google";
    public static final String OPENAI = "openai";

    /** DeepL answers a free key (one ending in ":fx") here, and a Pro key at {@link #DEEPL_PRO}. */
    static final String DEEPL_FREE = "https://api-free.deepl.com/v2/translate";
    static final String DEEPL_PRO = "https://api.deepl.com/v2/translate";
    /** Google Cloud Translation's Basic edition, which takes an API key. */
    static final String GOOGLE_BASIC = "https://translation.googleapis.com/language/translate/v2";
    /** Added to an OpenAI-compatible base URL, which ends where the API's version does (/v1). */
    static final String CHAT_COMPLETIONS = "/chat/completions";

    /** Why a translation came from TikTok after all. */
    enum Reason {
        /** DeepL or Google was picked and no key was typed. */
        NO_KEY,
        /** An OpenAI-compatible service without a usable base URL or a model. */
        NOT_SET_UP,
        /** No answer within the time allowed, or no connection at all. */
        NO_ANSWER,
        /** The service answered with an HTTP error. */
        REFUSED,
        /** The service answered with something that isn't the translations asked for. */
        UNREADABLE,
    }

    /** A translation that didn't come back. Its message names the reason and status, never the key. */
    static final class Failure extends Exception {
        final Reason reason;
        final int status;

        Failure(Reason reason, int status) {
            super(status > 0 ? reason + " " + status : reason.toString());
            this.reason = reason;
            this.status = status;
        }

        Failure(Reason reason) {
            this(reason, 0);
        }
    }

    /** One request ready to send. Its headers can hold the key, so it is never printed. */
    static final class Request {
        final String url;
        final Map<String, String> headers;
        final String body;

        Request(String url, Map<String, String> headers, String body) {
            this.url = url;
            this.headers = Collections.unmodifiableMap(headers);
            this.body = body;
        }

        @Override public String toString() {
            return "Request to " + url;
        }
    }

    private TranslationService() {
    }

    /** The service a saved value names, and TikTok for anything else, an imported typo included. */
    public static String named(String saved) {
        if (saved == null) return TIKTOK;
        String value = saved.trim().toLowerCase(Locale.ROOT);
        return value.equals(DEEPL) || value.equals(GOOGLE) || value.equals(OPENAI) ? value : TIKTOK;
    }

    /** What keeps {@code service} from being asked with these settings, or null when nothing does. */
    static Reason problem(String service, String key, String baseUrl, String model) {
        switch (named(service)) {
            case DEEPL:
            case GOOGLE:
                return isBlank(key) ? Reason.NO_KEY : null;
            case OPENAI:
                return chatEndpoint(baseUrl) == null || isBlank(model) ? Reason.NOT_SET_UP : null;
            default:
                return Reason.NOT_SET_UP;
        }
    }

    /** The request that asks {@code service} for {@code texts} in {@code target}, in their order. */
    static Request request(String service, String key, String baseUrl, String model,
            List<String> texts, String target) throws Failure {
        Reason problem = problem(service, key, baseUrl, model);
        if (problem != null) throw new Failure(problem);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json; charset=utf-8");
        headers.put("Accept", "application/json");
        try {
            JSONObject body = new JSONObject();
            switch (named(service)) {
                case DEEPL: {
                    String trimmed = key.trim();
                    headers.put("Authorization", "DeepL-Auth-Key " + trimmed);
                    body.put("text", new JSONArray(texts));
                    body.put("target_lang", deeplTarget(target));
                    return new Request(trimmed.endsWith(":fx") ? DEEPL_FREE : DEEPL_PRO, headers, body.toString());
                }
                case GOOGLE: {
                    // In a header rather than the address's ?key=, so no address this
                    // connection prints or keeps carries it.
                    headers.put("X-Goog-Api-Key", key.trim());
                    body.put("q", new JSONArray(texts));
                    body.put("target", googleTarget(target));
                    body.put("format", "text");
                    return new Request(GOOGLE_BASIC, headers, body.toString());
                }
                default: {
                    // A server on the reader's own network may take no key at all.
                    if (!isBlank(key)) headers.put("Authorization", "Bearer " + key.trim());
                    body.put("model", model.trim());
                    JSONArray messages = new JSONArray();
                    messages.put(new JSONObject().put("role", "system").put("content", instruction(target)));
                    messages.put(new JSONObject().put("role", "user").put("content", numbered(texts)));
                    body.put("messages", messages);
                    return new Request(chatEndpoint(baseUrl), headers, body.toString());
                }
            }
        } catch (JSONException impossible) {
            // Only a NaN or infinite number makes org.json refuse a value, and none is put here.
            throw new Failure(Reason.UNREADABLE);
        }
    }

    /**
     * The translations in a reply from {@code service} with HTTP {@code status}, one for each of
     * the {@code count} texts asked about and in their order. Anything short of that is a
     * failure, so no comment is shown another comment's translation.
     */
    static List<String> answers(String service, int status, String body, int count) throws Failure {
        if (status < 200 || status > 299) throw new Failure(Reason.REFUSED, status);
        if (body == null || count <= 0) throw new Failure(Reason.UNREADABLE);
        try {
            JSONObject root = new JSONObject(body);
            List<String> answers = new ArrayList<>();
            switch (named(service)) {
                case DEEPL: {
                    JSONArray translations = root.getJSONArray("translations");
                    for (int i = 0; i < translations.length(); i++) {
                        answers.add(translations.getJSONObject(i).getString("text"));
                    }
                    break;
                }
                case GOOGLE: {
                    JSONArray translations = root.getJSONObject("data").getJSONArray("translations");
                    for (int i = 0; i < translations.length(); i++) {
                        answers.add(translations.getJSONObject(i).getString("translatedText"));
                    }
                    break;
                }
                case OPENAI: {
                    String content = root.getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("message").getString("content");
                    answers = numberedAnswers(content, count);
                    break;
                }
                default:
                    throw new Failure(Reason.UNREADABLE);
            }
            if (answers.size() != count) throw new Failure(Reason.UNREADABLE);
            for (String answer : answers) {
                if (isBlank(answer)) throw new Failure(Reason.UNREADABLE);
            }
            return answers;
        } catch (JSONException unreadable) {
            throw new Failure(Reason.UNREADABLE);
        }
    }

    /** A numbered line: its number, a stop, bracket or colon, and the translation. */
    private static final Pattern NUMBERED_LINE = Pattern.compile("^(\\d+)\\s*[.):\\]]\\s*(.*)$");
    private static final Pattern THINKING = Pattern.compile("(?s)<think>.*?</think>");

    /**
     * The translations a chat model wrote as numbered lines. Read defensively: a model's own
     * thinking and code fences are dropped, a line without a number continues the one above,
     * and a single comment may come back without its number. Every number from 1 to
     * {@code count} has to be there.
     */
    static List<String> numberedAnswers(String content, int count) throws Failure {
        if (content == null) throw new Failure(Reason.UNREADABLE);
        String text = THINKING.matcher(content).replaceAll("").trim();
        Map<Integer, StringBuilder> lines = new LinkedHashMap<>();
        Integer current = null;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("```")) continue;
            Matcher numbered = NUMBERED_LINE.matcher(line);
            if (numbered.matches()) {
                int number = parseNumber(numbered.group(1));
                if (number >= 1 && number <= count && !lines.containsKey(number)) {
                    lines.put(number, new StringBuilder(numbered.group(2).trim()));
                    current = number;
                    continue;
                }
            }
            if (current != null) lines.get(current).append(' ').append(line);
        }
        if (lines.isEmpty() && count == 1 && !text.isEmpty() && !text.startsWith("```")) {
            return Collections.singletonList(text);
        }
        List<String> answers = new ArrayList<>();
        for (int number = 1; number <= count; number++) {
            StringBuilder answer = lines.get(number);
            if (answer == null || answer.toString().trim().isEmpty()) throw new Failure(Reason.UNREADABLE);
            answers.add(answer.toString().trim());
        }
        return answers;
    }

    private static int parseNumber(String digits) {
        if (digits.length() > 4) return -1;
        return Integer.parseInt(digits);
    }

    /** What the chat model is told: translate each numbered line, and say nothing else. */
    static String instruction(String target) {
        String language = languageName(target);
        return "You translate comments from a video app into " + language + " (" + target + "). "
                + "The user sends numbered lines, one comment each. Reply with the translations only: "
                + "one line per number, in the same order, each starting with its number, a period and "
                + "a space. Keep @mentions, #hashtags, emoji and links as they are. A comment already in "
                + language + " comes back unchanged. Never add notes, quotes or explanations.";
    }

    /** The comments as numbered lines. A line break inside one would read as the next number. */
    static String numbered(List<String> texts) {
        StringBuilder lines = new StringBuilder();
        for (int i = 0; i < texts.size(); i++) {
            if (i > 0) lines.append('\n');
            lines.append(i + 1).append(". ").append(texts.get(i).replaceAll("\\s*[\\r\\n]+\\s*", " ").trim());
        }
        return lines.toString();
    }

    /** DeepL's code for a target language: English and Portuguese need a variant, Chinese a script. */
    static String deeplTarget(String target) {
        String primary = primary(target);
        String region = region(target);
        switch (primary) {
            case "zh":
                return traditional(target) ? "ZH-HANT" : "ZH-HANS";
            case "en":
                return region.equals("gb") ? "EN-GB" : "EN-US";
            case "pt":
                return region.equals("pt") ? "PT-PT" : "PT-BR";
            case "no":
                return "NB";
            default:
                return primary.toUpperCase(Locale.ROOT);
        }
    }

    /** Google's code for a target language: Chinese by region, Filipino by its older code. */
    static String googleTarget(String target) {
        String primary = primary(target);
        switch (primary) {
            case "zh":
                return traditional(target) ? "zh-TW" : "zh-CN";
            case "fil":
                return "tl";
            default:
                return primary;
        }
    }

    /** The language's English name, for the chat model. */
    static String languageName(String target) {
        String primary = primary(target);
        if (primary.equals("zh")) return traditional(target) ? "Traditional Chinese" : "Simplified Chinese";
        String name = new Locale(primary).getDisplayLanguage(Locale.ENGLISH);
        return name.isEmpty() ? target : name;
    }

    /** The language subtag in lower case, with the three codes Java still renames put back. */
    static String primary(String target) {
        String tag = target == null ? "" : target.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        int dash = tag.indexOf('-');
        String primary = dash < 0 ? tag : tag.substring(0, dash);
        switch (primary) {
            case "in":
                return "id";
            case "iw":
                return "he";
            case "ji":
                return "yi";
            default:
                return primary;
        }
    }

    private static String region(String target) {
        String tag = target == null ? "" : target.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        String[] parts = tag.split("-");
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].length() == 2) return parts[i];
        }
        return "";
    }

    private static boolean traditional(String target) {
        String tag = target == null ? "" : target.toLowerCase(Locale.ROOT);
        return tag.contains("hant") || tag.contains("-tw") || tag.contains("-hk") || tag.contains("-mo")
                || tag.contains("_tw") || tag.contains("_hk") || tag.contains("_mo");
    }

    /**
     * The chat completions address for an OpenAI-compatible base URL, or null when it isn't one
     * this sends a comment to: https anywhere, plain http only to this phone or an address on a
     * private network, and nothing with a user name, a query or a fragment in it.
     */
    public static String chatEndpoint(String baseUrl) {
        if (isBlank(baseUrl)) return null;
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        if (trimmed.toLowerCase(Locale.ROOT).endsWith(CHAT_COMPLETIONS)) {
            trimmed = trimmed.substring(0, trimmed.length() - CHAT_COMPLETIONS.length());
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (Exception malformed) {
            return null;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();
        if (host == null || host.isEmpty() || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            return null;
        }
        if (scheme.equals("https") || (scheme.equals("http") && isLocal(host))) {
            return trimmed + CHAT_COMPLETIONS;
        }
        return null;
    }

    /** What the Base URL row says about a typed address before it saves, or null. */
    public static String baseUrlProblem(String value) {
        if (isBlank(value) || chatEndpoint(value) != null) return null;
        return L10n.t("Use an https address. Plain http works only for this phone or your home network.");
    }

    /**
     * Whether {@code host} is this phone or a private network address, written as one: localhost,
     * a loopback, private (10/8, 172.16/12, 192.168/16) or link-local IPv4 address, or IPv6's
     * loopback, unique local or link-local range. A name other than localhost isn't looked up,
     * since what it resolves to can change after the check.
     */
    static boolean isLocal(String host) {
        String name = host.toLowerCase(Locale.ROOT);
        if (name.startsWith("[") && name.endsWith("]")) name = name.substring(1, name.length() - 1);
        if (name.equals("localhost")) return true;
        if (name.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
            String[] parts = name.split("\\.");
            int[] octets = new int[4];
            for (int i = 0; i < 4; i++) {
                if (parts[i].length() > 3) return false;
                octets[i] = Integer.parseInt(parts[i]);
                if (octets[i] > 255) return false;
            }
            return octets[0] == 127 || octets[0] == 10
                    || (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31)
                    || (octets[0] == 192 && octets[1] == 168)
                    || (octets[0] == 169 && octets[1] == 254);
        }
        // Read by hand rather than by InetAddress, which on Android looks a name up when it
        // isn't a literal, and the row's check runs on the main thread.
        int zone = name.indexOf('%');
        int[] groups = ipv6Groups(zone < 0 ? name : name.substring(0, zone));
        if (groups == null) return false;
        boolean loopback = groups[7] == 1;
        for (int i = 0; i < 7; i++) loopback &= groups[i] == 0;
        return loopback || (groups[0] & 0xfe00) == 0xfc00 || (groups[0] & 0xffc0) == 0xfe80;
    }

    /** The eight groups of an IPv6 literal written in hex groups, or null when it isn't one. */
    static int[] ipv6Groups(String address) {
        if (address.indexOf(':') < 0 || !address.matches("[0-9a-f:]+")) return null;
        int gap = address.indexOf("::");
        if (gap >= 0 && gap != address.lastIndexOf("::")) return null;
        String[] head = groups(gap < 0 ? address : address.substring(0, gap));
        String[] tail = gap < 0 ? new String[0] : groups(address.substring(gap + 2));
        if (head == null || tail == null) return null;
        int written = head.length + tail.length;
        if (gap < 0 ? written != 8 : written > 7) return null;
        int[] groups = new int[8];
        for (int i = 0; i < head.length; i++) groups[i] = Integer.parseInt(head[i], 16);
        for (int i = 0; i < tail.length; i++) groups[8 - tail.length + i] = Integer.parseInt(tail[i], 16);
        return groups;
    }

    private static String[] groups(String part) {
        if (part.isEmpty()) return new String[0];
        String[] groups = part.split(":", -1);
        for (String group : groups) {
            if (group.isEmpty() || group.length() > 4) return null;
        }
        return groups;
    }

    static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
