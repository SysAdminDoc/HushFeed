/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.inbox;

import app.morphe.extension.tiktok.blockauthor.Reflect;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The reviewed notification text schema, without actions, URLs, identifiers or service calls. */
final class InboxQueryText {
    private static final int MAX_TEXT = 16_384, MAX_PARTS = 128, MAX_NAMES = 5;
    private static final Pattern LINK = Pattern.compile("\\[\\[text_link_([0-9])]]");
    private static final String NOTICE = "com.ss.android.ugc.aweme.notice.repo.list.bean.MusNotice";
    private static final Object NO_NOTICE = new Object();
    private static final Map<Class<?>, Object> NOTICE_FIELDS = new ConcurrentHashMap<>();
    static final LoadedInboxQuery.Matcher MATCHER = new LoadedInboxQuery.Matcher() {
        @Override public boolean notification(Object model) {
            return template(notice(model)) != null;
        }
        @Override public boolean matches(Object model, String query) {
            Object notice = notice(model);
            if (notice == null) throw new IllegalStateException("Missing native notification model");
            return textOfNotice(notice).contains(query);
        }
    };

    private InboxQueryText() {}

    /** The row model's only MusNotice field, found by type because R8 renames the row and the field each build. */
    static Object notice(Object model) {
        if (model == null) return null;
        Class<?> type = model.getClass();
        Object cached = NOTICE_FIELDS.get(type);
        if (cached == null) {
            Field found = null;
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || !field.getType().getName().equals(NOTICE)) continue;
                if (found != null) { found = null; break; }
                found = field;
            }
            try { if (found != null) found.setAccessible(true); }
            catch (RuntimeException inaccessible) { found = null; }
            cached = found != null ? found : NO_NOTICE;
            NOTICE_FIELDS.put(type, cached);
        }
        if (cached == NO_NOTICE) return null;
        try { return ((Field) cached).get(model); }
        catch (IllegalAccessException | RuntimeException unreadable) { return null; }
    }

    static String textOfNotice(Object notice) {
        Object template = template(notice);
        if (template == null) return "";
        StringBuilder text = new StringBuilder();
        add(text, body(template));
        add(text, Reflect.readField(template, "quoteContent"));
        Object title = Reflect.readField(template, "titleTemplate");
        add(text, Reflect.readField(title, "title"));
        Object users = Reflect.readField(title, "fromUsers");
        if (users instanceof List) {
            bounded((List<?>) users);
            int count = 0;
            for (Object user : (List<?>) users) {
                if (count++ == MAX_PARTS) break;
                add(text, Reflect.invoke(user, "getNickname"));
                add(text, Reflect.invoke(user, "getUniqueId"));
            }
        }
        Object pairs = Reflect.readField(template, "textPair");
        if (pairs instanceof List) {
            bounded((List<?>) pairs);
            int count = 0;
            for (Object pair : (List<?>) pairs) {
                if (count++ == MAX_PARTS) break;
                struct(text, Reflect.readField(pair, "title"));
                struct(text, Reflect.readField(pair, "content"));
            }
        }
        return text.toString().toLowerCase(Locale.ROOT);
    }

    /** What a notification row says, with its links' words filled in, or an empty string. */
    static String words(Object notice) {
        Object template = template(notice);
        return template == null ? "" : body(template);
    }

    /** Who a notification row names: its own title, or the first people on it and how many more. */
    static String people(Object notice) {
        Object title = Reflect.readField(template(notice), "titleTemplate");
        Object own = Reflect.readField(title, "title");
        if (own instanceof String && !((String) own).trim().isEmpty()) return ((String) own).trim();
        Object users = Reflect.readField(title, "fromUsers");
        if (!(users instanceof List)) return "";
        StringBuilder names = new StringBuilder();
        int named = 0;
        for (Object user : (List<?>) users) {
            Object nickname = Reflect.invoke(user, "getNickname");
            Object handle = Reflect.invoke(user, "getUniqueId");
            boolean hasHandle = handle instanceof String && !((String) handle).isEmpty();
            boolean hasNickname = nickname instanceof String && !((String) nickname).isEmpty();
            if (!hasHandle && !hasNickname) continue;
            if (names.length() > 0) names.append(", ");
            names.append(!hasHandle ? nickname : hasNickname ? nickname + " (@" + handle + ")" : "@" + handle);
            if (++named == MAX_NAMES) break;
        }
        Object count = Reflect.readField(title, "mergeCount");
        if (named > 0 && count instanceof Integer && (Integer) count > named) names.append(" +").append((Integer) count - named);
        return names.toString();
    }

    private static String body(Object template) {
        Object content = Reflect.readField(template, "content");
        if (!(content instanceof String) || ((String) content).isEmpty()) content = Reflect.readField(template, "event");
        Object links = Reflect.readField(template, "contentTextLinkConfigs");
        String body = content instanceof String ? (String) content : "";
        if (body.length() > MAX_TEXT) throw new IllegalStateException("Native notification text exceeds the query bound");
        Matcher placeholders = LINK.matcher(body);
        StringBuffer expanded = new StringBuffer();
        while (placeholders.find()) {
            int index = Integer.parseInt(placeholders.group(1)) - 1;
            Object link = links instanceof List && index >= 0 && index < ((List<?>) links).size()
                    && index < MAX_PARTS ? ((List<?>) links).get(index) : null;
            Object replacement = Reflect.readField(link, "text");
            if (replacement instanceof String && ((String) replacement).length() > MAX_TEXT - expanded.length()) {
                throw new IllegalStateException("Native notification link text exceeds the query bound");
            }
            placeholders.appendReplacement(expanded, Matcher.quoteReplacement(replacement instanceof String ? (String) replacement : ""));
        }
        placeholders.appendTail(expanded);
        return expanded.toString();
    }

    private static void struct(StringBuilder text, Object value) {
        add(text, Reflect.readField(Reflect.readField(value, "content"), "text"));
        Object configs = Reflect.readField(value, "textConfigs");
        if (configs instanceof List) {
            bounded((List<?>) configs);
            int count = 0;
            for (Object config : (List<?>) configs) {
                if (count++ == MAX_PARTS) break;
                add(text, Reflect.readField(config, "text"));
            }
        }
    }
    private static void add(StringBuilder result, Object value) {
        if (!(value instanceof String)) return;
        String text = (String) value;
        if (text.length() + 1 > MAX_TEXT - result.length()) throw new IllegalStateException("Native notification text exceeds the query bound");
        result.append('\n').append(text);
    }
    private static Object template(Object notice) { return Reflect.readField(Reflect.readField(notice, "templateNotice"), "uiTemplate"); }
    private static void bounded(List<?> parts) {
        if (parts.size() > MAX_PARTS) throw new IllegalStateException("Native notification text parts exceed the query bound");
    }
}
