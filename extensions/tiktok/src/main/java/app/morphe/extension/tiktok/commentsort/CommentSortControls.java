/*
 * Copyright 2026 icysymmetra/tiktok-patches-for-morphe contributors
 * https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/e1fb74c7
 */
package app.morphe.extension.tiktok.commentsort;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * TikTok has a full comment sort sheet with hot, time, media and creator modes, and decides who
 * gets it with a rollout gate and a per-post eligibility check. Both answers are replaced when
 * the switch is on, so the sheet is the one TikTok already builds rather than one of ours.
 *
 * <p>The style is read through a Kotlin lazy, so it is computed once per run and remembered.
 * Turning the switch on part way through a session does nothing until TikTok restarts, which is
 * what the settings row says. The eligibility answer is live on every call.
 *
 * <p>With the switch on, the sheet's options other than Top can be left out, and each page of
 * comments a Top list loads can be put in order of likes (#858). Both read their switches live.
 */
@SuppressWarnings("unused")
public final class CommentSortControls {
    /**
     * The style value that asks for the full sheet rather than the cut-down row. Not an invented
     * constant: TikTok's own eligibility check reads the same setting and compares it against 2
     * before it will offer the sheet, checked in the 46.2.3 host on 2026-09-08.
     */
    private static final int FULL_SORT_SHEET_STYLE = 2;

    /**
     * The names of TikTok's sort modes, the constants of its sort enum (LX/0Kf1 on 48.4.2). They
     * are the enum's own names, passed to its constructor as strings, so they survive R8.
     */
    static final String TOP = "DEFAULT_SORT";
    static final String NEWEST = "TIME_SORT";
    static final String MEDIA = "MEDIA_SORT";
    static final String CREATOR = "CREATOR_SORT";

    /** The loader's sort field, found by type once per loader class, or {@link #NO_FIELD}. */
    private static final Map<Class<?>, Object> SORT_FIELDS = new ConcurrentHashMap<>();
    /** Stands in for a loader class with no sort field, so it's looked at once. */
    private static final Object NO_FIELD = new Object();

    private CommentSortControls() {
    }

    public static int forceOptionStyle(int originalStyle) {
        if (!Settings.COMMENT_SORT_CONTROLS.get()) return originalStyle;
        Logger.printDebug(() -> "Comment sort style " + originalStyle + " to " + FULL_SORT_SHEET_STYLE);
        return FULL_SORT_SHEET_STYLE;
    }

    public static boolean shouldForceSortEligibility() {
        return Settings.COMMENT_SORT_CONTROLS.get();
    }

    /**
     * Whether the sort menu keeps the mode called [name]. Top is TikTok's default and is always
     * kept, so the menu never runs out of choices; with the main switch off nothing is hidden.
     */
    static boolean shows(String name) {
        if (!Settings.COMMENT_SORT_CONTROLS.get() || name == null) return true;
        switch (name) {
            case NEWEST:
                return !Settings.COMMENT_SORT_HIDE_NEWEST.get();
            case MEDIA:
                return !Settings.COMMENT_SORT_HIDE_MEDIA.get();
            case CREATOR:
                return !Settings.COMMENT_SORT_HIDE_CREATOR.get();
            default:
                return true;
        }
    }

    /** The modes of [names] the menu keeps, in their order. */
    static List<String> shownSorts(List<String> names) {
        List<String> kept = new ArrayList<>();
        for (String name : names) {
            if (shows(name)) kept.add(name);
        }
        return kept;
    }

    /**
     * The Newest row of the sort menu, or null to leave it out. TikTok drops the nulls from the
     * menu's list itself, the way it drops the media and creator rows a post has no use for.
     */
    public static Object keepNewestOption(Object row) {
        return shows(NEWEST) ? row : null;
    }

    public static Object keepMediaOption(Object row) {
        return shows(MEDIA) ? row : null;
    }

    public static Object keepCreatorOption(Object row) {
        return shows(CREATOR) ? row : null;
    }

    /**
     * The sort the menu opens with. TikTok keeps the sort for as long as the sheet is open, so one
     * picked before its option was hidden is still on: this moves the list back to Top through
     * [changeSort], the callback the menu's own rows call, and opens the menu with Top ticked.
     */
    public static Object fallBackFromHiddenSort(Object current, Object changeSort) {
        try {
            if (!(current instanceof Enum) || shows(((Enum<?>) current).name())) return current;
            Object top = sortNamed((Enum<?>) current, TOP);
            if (top == null) return current;
            Method invoke = invokeMethod(changeSort);
            if (invoke == null) return current;
            invoke.invoke(changeSort, top);
            Logger.printDebug(() -> "Comment sort " + ((Enum<?>) current).name() + " is hidden, back to Top");
            return top;
        } catch (Throwable ex) {
            Logger.printException(() -> "Comment sort fallback failed", ex);
            return current;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object sortNamed(Enum<?> any, String name) {
        try {
            return Enum.valueOf((Class) any.getDeclaringClass(), name);
        } catch (IllegalArgumentException missing) {
            return null;
        }
    }

    /** Kotlin's Function1.invoke(Object), as the callback's own class declares it. */
    private static Method invokeMethod(Object function) {
        if (function == null) return null;
        for (Class<?> type = function.getClass(); type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.getName().equals("invoke") && method.getParameterTypes().length == 1
                        && method.getParameterTypes()[0] == Object.class) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }
        return null;
    }

    /**
     * A page of comments TikTok's list for one sort mode loaded, before any of it is shown. With
     * the switch on and the list sorted by Top, the page's comments go in order of likes, most
     * first. Only this page moves: the ones above it are on screen already and stay as they are.
     */
    public static void orderPageByLikes(Object loader, Object page) {
        try {
            if (!Settings.COMMENT_SORT_CONTROLS.get() || !Settings.COMMENT_SORT_BY_LIKES.get()) return;
            if (page == null || !TOP.equals(sortOf(loader))) return;
            Object items = Reflect.readField(page, "items");
            if (!(items instanceof List)) return;
            Set<String> inserted = ids(Reflect.readField(page, "newInsertIds"));
            int moved = orderByLikes(castList(items), inserted);
            if (moved > 0) Logger.printDebug(() -> "Comment page put in order of likes, " + moved + " moved");
        } catch (Throwable ex) {
            Logger.printException(() -> "Comment like order failed", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> castList(Object items) {
        return (List<Object>) items;
    }

    /** The name of the sort mode [loader] loads, from its one field of TikTok's sort enum. */
    static String sortOf(Object loader) {
        if (loader == null) return null;
        // Not computeIfAbsent, which is API 24; TikTok runs from 23.
        Object found = SORT_FIELDS.get(loader.getClass());
        if (found == null) {
            found = findSortField(loader.getClass());
            SORT_FIELDS.put(loader.getClass(), found);
        }
        if (!(found instanceof Field)) return null;
        try {
            Object sort = ((Field) found).get(loader);
            return sort instanceof Enum ? ((Enum<?>) sort).name() : null;
        } catch (IllegalAccessException ex) {
            return null;
        }
    }

    private static Object findSortField(Class<?> type) {
        for (Class<?> at = type; at != null && at != Object.class; at = at.getSuperclass()) {
            for (Field field : at.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || !field.getType().isEnum()) continue;
                if (sortNamedIn(field.getType(), TOP)) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }
        return NO_FIELD;
    }

    private static boolean sortNamedIn(Class<?> enumType, String name) {
        Object[] constants = enumType.getEnumConstants();
        if (constants == null) return false;
        for (Object constant : constants) {
            if (((Enum<?>) constant).name().equals(name)) return true;
        }
        return false;
    }

    /** The comment IDs in TikTok's comma separated newInsertIds, the ones it put in on purpose. */
    private static Set<String> ids(Object value) {
        Set<String> ids = new HashSet<>();
        if (value == null) return ids;
        for (String id : value.toString().split(",")) {
            String trimmed = id.trim();
            if (!trimmed.isEmpty()) ids.add(trimmed);
        }
        return ids;
    }

    /**
     * Puts the comments of one page in order of likes, most first, in place. A comment TikTok
     * placed on purpose keeps its spot: the pinned one, an ad, one named in newInsertIds, and
     * anything that isn't a comment. The others fill the remaining spots in like order, ties in
     * the order TikTok gave. Replies ride inside their parent comment, so they stay under it.
     * Returns how many spots changed.
     */
    static int orderByLikes(List<Object> items, Set<String> inserted) {
        List<Integer> spots = new ArrayList<>();
        List<Object> movable = new ArrayList<>();
        List<Integer> likes = new ArrayList<>();
        for (int index = 0; index < items.size(); index++) {
            Object item = items.get(index);
            Integer count = likesOf(item);
            if (count == null || staysPut(item, inserted)) continue;
            spots.add(index);
            movable.add(item);
            likes.add(count);
        }
        if (movable.size() < 2) return 0;

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < movable.size(); i++) order.add(i);
        // Collections.sort is a stable merge sort on every Android version, so equal counts keep
        // TikTok's order.
        Collections.sort(order, (a, b) -> Integer.compare(likes.get(b), likes.get(a)));

        int changed = 0;
        try {
            for (int i = 0; i < spots.size(); i++) {
                Object next = movable.get(order.get(i));
                if (items.get(spots.get(i)) != next) {
                    items.set(spots.get(i), next);
                    changed++;
                }
            }
        } catch (UnsupportedOperationException ex) {
            Logger.printInfo(() -> "Comment page is read only; it keeps TikTok's order");
            return 0;
        }
        return changed;
    }

    /** A comment's like count, or null for a row that isn't a comment. */
    private static Integer likesOf(Object item) {
        if (item == null) return null;
        Object count = Reflect.readField(item, "diggCount");
        return count instanceof Integer ? (Integer) count : null;
    }

    private static boolean staysPut(Object comment, Set<String> inserted) {
        Object pin = Reflect.readField(comment, "authorPin");
        if (Boolean.TRUE.equals(pin)) return true;
        Object stick = Reflect.readField(comment, "stickPosition");
        if (stick instanceof Integer && (Integer) stick != 0) return true;
        if (Reflect.readField(comment, "awemeRawAd") != null) return true;
        Object cid = Reflect.readField(comment, "cid");
        return cid != null && inserted.contains(cid.toString());
    }
}
