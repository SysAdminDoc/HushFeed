/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.comment;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.settings.Settings;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TikTok's own sticker sets in the sticker panel of comments and chats (#640).
 *
 * <p>The panel gets the account's sets as one list and splits it: curated sets (setKind 1) go to
 * the curated sets section, the rest to the sticker sets section. Between them they hold the sets
 * you made, the ones you added from other people, and the ones TikTok puts there itself. The patch
 * hands the whole list here before the split, and with the switch on TikTok's own sets are left
 * out of both sections. Nothing goes to TikTok, so the sets are back the next time the panel opens
 * with the switch off.
 *
 * <p>Up to TikTok 48.2.1 TikTok's own sets came with no author. On 48.2.3 the list leaves setKind
 * out, and TikTok's sets name TikTok's own sticker accounts as their author, so those accounts are
 * how they're known. A set's page greys out Add for a curated set you didn't make, so a curated
 * set someone else made counts as TikTok's too.
 *
 * <p>StickerSetInfo is read with Gson, so its fields keep their names. A set this can't read is
 * kept.
 */
@SuppressWarnings("unused")
public final class StickerSets {
    /** StickerSetInfo's setKind for a curated set (the CURATED kind of TikTok's set kinds). */
    static final int CURATED_KIND = 1;
    /**
     * The accounts TikTok's own sets name as their author on 48.2.3: TikTok Features (six of the
     * seven sets an account with none of its own gets) and the account behind the seventh, Funny
     * Everyday. Both made their sets in December 2022.
     */
    static final Set<Long> TIKTOK_ACCOUNTS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(7176841825176847366L, 7080817764705256454L)));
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
        String self = SignedInUser.id();
        ArrayList<Object> kept = new ArrayList<>(sets.size());
        for (Object set : sets) {
            boolean tikToks = isTikToksOwn(set, self);
            note(set, tikToks, self);
            if (!tikToks) kept.add(set);
        }
        return kept.size() == sets.size() ? sets : kept;
    }

    /**
     * Whether {@code set} is one of TikTok's own for the account {@code self}: a set you didn't
     * add or make that one of TikTok's sticker accounts made, that is curated, or that has no
     * author. A set tied to a creator's subscription is never one, and on any other set an author
     * means someone made it and you added it. A set whose class has no setKind isn't a
     * StickerSetInfo this knows, so it stays.
     */
    static boolean isTikToksOwn(Object set, String self) {
        if (set == null || !has(set, "setKind")) return false;
        if (Boolean.TRUE.equals(read(set, "viewerHasAdded"))) return false;
        Object tier = read(set, "tierId");
        if (tier instanceof String && !((String) tier).isEmpty()) return false;
        Object author = read(set, "authorUid");
        Object creator = creatorUid(set);
        if (isMine(author, self) || isMine(creator, self)) return false;
        if (isPerson(creator)) return false;
        if (isTikTokAccount(author)) return true;
        Object kind = read(set, "setKind");
        if (kind instanceof Integer && (Integer) kind == CURATED_KIND) return true;
        return !isPerson(author);
    }

    /** Whether the set's class has the field at all, whatever it holds. */
    private static boolean has(Object owner, String name) {
        read(owner, name);
        return FIELDS.get(owner.getClass().getName() + '#' + name) != ABSENT;
    }

    private static boolean isPerson(Object uid) {
        return uid instanceof Long && (Long) uid > 0;
    }

    private static boolean isMine(Object uid, String self) {
        return self != null && isPerson(uid) && self.equals(String.valueOf(uid));
    }

    private static boolean isTikTokAccount(Object uid) {
        return uid instanceof Long && TIKTOK_ACCOUNTS.contains(uid);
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

    private static void note(Object set, boolean tikToks, String self) {
        if (set == null) return;
        Object id = read(set, "setId");
        if (!NOTED.add(id + (tikToks ? ":hid" : ":kept"))) return;
        // A key named author or creator makes the log's redactor drop the rest of the line, so who
        // made the set is logged as yes or no, never as an id.
        Object author = read(set, "authorUid");
        Logger.printDebug(() -> "Sticker sets: " + (tikToks ? "hid " : "kept ") + id + " \"" + read(set, "name")
                + "\" kind=" + read(set, "setKind") + " added=" + read(set, "viewerHasAdded")
                + " type=" + read(set, "stickerType") + " status=" + read(set, "setStatus")
                + " tier=" + read(set, "tierId") + " count=" + read(set, "addCount")
                + " entry=" + read(set, "enterMethod") + " sub=" + read(set, "subscribeStatus")
                + " subtype=" + read(set, "stickerSubType") + " meta=" + (read(set, "stickerMeta") != null)
                + " made_by_someone=" + isPerson(author) + " made_by_me=" + isMine(author, self)
                + " made_by_tiktok=" + isTikTokAccount(author)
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
