/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TikTok's own sticker sets in the sticker panel of comments and chats (#640).
 *
 * <p>The panel gets the account's sets as one list and splits it: curated sets (setKind 1) go to
 * the curated sets section, the rest to the sticker sets section. Between them they hold the sets
 * you made, the ones you added from other people, and the ones TikTok puts there itself. A set's
 * page greys out Add and Remove for a set that you didn't add and nobody made, which is how
 * TikTok's own sets stay on the panel. On TikTok 48.2.3 those come in the sticker sets half, so
 * the patch hands the whole list here before the split, and with the switch on those sets are
 * left out of both sections. Nothing goes to TikTok, so the sets are back the next time the panel
 * opens with the switch off.
 *
 * <p>StickerSetInfo is read with Gson, so its fields keep their names. A set this can't read is
 * kept.
 */
@SuppressWarnings("unused")
public final class StickerSets {
    private static final String FAMILY = "sticker sets";
    private static final Field ABSENT;
    private static final Map<String, Field> FIELDS = new ConcurrentHashMap<>();
    /** The sets already logged, so a panel that rebuilds doesn't repeat them. */
    private static final Set<String> NOTED = Collections.newSetFromMap(new ConcurrentHashMap<>());

    static {
        try {
            ABSENT = StickerSets.class.getDeclaredField("FAMILY");
        } catch (NoSuchFieldException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private StickerSets() {}

    /**
     * The sets the sticker panel should show: all of {@code sets}, or with the switch on, all but
     * TikTok's own. The list TikTok passed is returned when nothing is left out.
     */
    public static List<?> panelSets(List<?> sets) {
        if (sets == null) return null;
        boolean hide = Settings.HIDE_TIKTOK_STICKER_SETS.get();
        HookStatus.bound(FAMILY, hide ? "panel sets filtered" : "panel sets left");
        if (!hide || sets.isEmpty()) return sets;
        ArrayList<Object> kept = new ArrayList<>(sets.size());
        for (Object set : sets) {
            boolean tikToks = isTikToksOwn(set);
            note(set, tikToks);
            if (!tikToks) kept.add(set);
        }
        return kept.size() == sets.size() ? sets : kept;
    }

    /**
     * Whether {@code set} is one of TikTok's own: a set you didn't add, with no author and no
     * creator, curated or not. A set someone made, or one tied to a creator's subscription, is
     * never one. A set whose class has no setKind isn't a StickerSetInfo this knows, so it stays.
     */
    static boolean isTikToksOwn(Object set) {
        if (set == null || !has(set, "setKind")) return false;
        if (Boolean.TRUE.equals(read(set, "viewerHasAdded"))) return false;
        Object tier = read(set, "tierId");
        if (tier instanceof String && !((String) tier).isEmpty()) return false;
        if (isPerson(read(set, "authorUid"))) return false;
        Object creator = read(set, "creatorUserInfo");
        return creator == null || !isPerson(read(creator, "uid"));
    }

    /** Whether the set's class has the field at all, whatever it holds. */
    private static boolean has(Object owner, String name) {
        read(owner, name);
        return FIELDS.get(owner.getClass().getName() + '#' + name) != ABSENT;
    }

    private static boolean isPerson(Object uid) {
        return uid instanceof Long && (Long) uid > 0;
    }

    /**
     * One of the set's fields. A field the class doesn't have reads as null and a set
     * whose kind can't be read is kept, so a renamed field leaves the panel as TikTok built it.
     */
    private static Object read(Object owner, String name) {
        Class<?> type = owner.getClass();
        String key = type.getName() + '#' + name;
        Field field = FIELDS.get(key);
        if (field == null) {
            field = find(type, name);
            FIELDS.put(key, field);
        }
        if (field == ABSENT) return null;
        try {
            return field.get(owner);
        } catch (IllegalAccessException denied) {
            HookStatus.missingMember(FAMILY, "field", type.getName(), name);
            return null;
        }
    }

    private static Field find(Class<?> type, String name) {
        for (Class<?> at = type; at != null && at != Object.class; at = at.getSuperclass()) {
            try {
                Field field = at.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException notHere) {
                // Look in the superclass.
            }
        }
        HookStatus.missingMember(FAMILY, "field", type.getName(), name);
        return ABSENT;
    }

    private static void note(Object set, boolean tikToks) {
        if (set == null) return;
        Object id = read(set, "setId");
        if (!NOTED.add(id + (tikToks ? ":hid" : ":kept"))) return;
        // A key named author or creator makes the log's redactor drop the rest of the line, so who
        // made the set is logged as yes or no, never as an id.
        Logger.printDebug(() -> "Sticker sets: " + (tikToks ? "hid " : "kept ") + id + " \"" + read(set, "name")
                + "\" kind=" + read(set, "setKind") + " added=" + read(set, "viewerHasAdded")
                + " type=" + read(set, "stickerType") + " status=" + read(set, "setStatus")
                + " tier=" + read(set, "tierId") + " count=" + read(set, "addCount")
                + " entry=" + read(set, "enterMethod") + " sub=" + read(set, "subscribeStatus")
                + " subtype=" + read(set, "stickerSubType") + " meta=" + (read(set, "stickerMeta") != null)
                + " made_by_someone=" + isPerson(read(set, "authorUid"))
                + " subscription_set=" + isPerson(creatorUid(set)));
    }

    private static Object creatorUid(Object set) {
        Object creator = read(set, "creatorUserInfo");
        return creator == null ? null : read(creator, "uid");
    }

    /** For tests: forget the sets already logged. */
    static void resetForTests() {
        NOTED.clear();
    }
}
