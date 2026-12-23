/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.inbox;

import androidx.annotation.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.tiktok.blockauthor.Reflect;

/**
 * The people in one of TikTok's answers (#550): a video's creator, whoever wrote a comment or a
 * reply, the rows of a follower list, the people behind an activity notice. All of them are the
 * same account model, whose {@code is_blocked} says that person has blocked you.
 *
 * <p>An answer is walked down its lists and the few models that hold a person, by the fields'
 * types, which are looked up once per class. What a walk may cost is capped, since it runs on the
 * thread TikTok reads the answer on.</p>
 */
final class AnsweredPeople {
    private static final String MODELS = "com.ss.android.ugc.";
    private static final String USER = "com.ss.android.ugc.aweme.profile.model.User";
    private static final String VIDEO = "com.ss.android.ugc.aweme.feed.model.Aweme";
    private static final String COMMENT = "com.ss.android.ugc.aweme.comment.model.Comment";
    /** An activity notice keeps its people a few models down, all of them in here. */
    private static final String NOTICES = "com.ss.android.ugc.aweme.notice.repo.list.bean.";
    /** The answer, its message, the message's notices, one notice, its comment, the commenter. */
    private static final int MAX_DEPTH = 7;
    static final int MAX_VISITED = 2000;

    /** Answers about people you've dealt with, or who've dealt with you, by a part of their path. */
    private static final String[] DEALT_WITH = {
            "/notice/", "/user/follower/list", "/user/following/list", "/user/profile/", "/story/viewer/",
    };

    private static final Field[] NONE = {};
    /** Per class, the fields that can lead to a person. */
    private static final Map<Class<?>, Field[]> FIELDS = new ConcurrentHashMap<>();

    /** One person as an answer has them. */
    static final class Person {
        final String uid;
        @Nullable final String handle;
        final boolean blocksYou;
        final boolean followed;
        /** Somebody you've had to do with, rather than one who went by in a feed. */
        final boolean dealtWith;

        Person(String uid, @Nullable String handle, boolean blocksYou, boolean followed, boolean dealtWith) {
            this.uid = uid;
            this.handle = handle;
            this.blocksYou = blocksYou;
            this.followed = followed;
            this.dealtWith = dealtWith;
        }
    }

    private final String self;
    private final Map<String, Person> found = new LinkedHashMap<>();
    private int visited;

    private AnsweredPeople(String self) {
        this.self = self;
    }

    /** Everyone in {@code body} but you and deleted accounts, once each. */
    static List<Person> in(@Nullable String path, @Nullable Object body, String self) throws IllegalAccessException {
        AnsweredPeople people = new AnsweredPeople(self);
        people.walk(body, 0, dealtWith(path));
        return new ArrayList<>(people.found.values());
    }

    private static boolean dealtWith(@Nullable String path) {
        if (path == null) return false;
        for (String part : DEALT_WITH) if (path.contains(part)) return true;
        return false;
    }

    private void walk(@Nullable Object holder, int depth, boolean dealtWith) throws IllegalAccessException {
        if (holder == null || depth > MAX_DEPTH || ++visited > MAX_VISITED) return;
        if (holder instanceof List) {
            for (Object item : (List<?>) holder) walk(item, depth, dealtWith);
            return;
        }
        Class<?> type = holder.getClass();
        if (is(type, USER)) {
            add(holder, dealtWith);
            return;
        }
        if (is(type, VIDEO)) dealtWith |= yes(Reflect.property(holder, "getUserDigg", "userDigg"));
        boolean comment = is(type, COMMENT);
        for (Field field : fields(type)) {
            // A comment you liked or that answers you. The replies under it are other people's.
            boolean yours = comment && field.getName().equals("user")
                    && (yes(Reflect.readField(holder, "userDigged")) || self.equals(Reflect.readField(holder, "replyToUserId")));
            walk(field.get(holder), depth + 1, dealtWith || yours);
        }
    }

    private void add(Object user, boolean dealtWith) {
        String uid = Reflect.string(user, "getUid", "uid");
        Object blocksYou = Reflect.property(user, "isBlocked", "isBlocked");
        if (uid == null || uid.equals("0") || uid.equals(self) || !(blocksYou instanceof Boolean)) return;
        // A deleted account looks the same on screen and isn't a block.
        if (yes(Reflect.property(user, "isUserCancelled", "isUserCancelled"))) return;
        Person before = found.get(uid);
        found.put(uid, new Person(uid, Reflect.string(user, "getUniqueId", "uniqueId"),
                (Boolean) blocksYou || before != null && before.blocksYou,
                yes(Reflect.property(user, "getFollowStatus", "followStatus")),
                dealtWith || before != null && before.dealtWith));
    }

    private static Field[] fields(Class<?> type) {
        Field[] known = FIELDS.get(type);
        if (known != null) return known;
        List<Field> leading = new ArrayList<>();
        if (is(type, VIDEO)) {
            named(leading, type, "author");
        } else if (is(type, COMMENT)) {
            named(leading, type, "user");
            named(leading, type, "replyComments");
        } else if (type.getName().startsWith(MODELS)) {
            for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
                try {
                    for (Field field : current.getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers()) || !leads(field.getType())) continue;
                        field.setAccessible(true);
                        leading.add(field);
                    }
                } catch (Throwable unreadable) {
                    // This build can't list the class's fields, so nobody is read from them.
                }
            }
        }
        known = leading.toArray(NONE);
        FIELDS.put(type, known);
        return known;
    }

    private static boolean leads(Class<?> type) {
        return List.class.isAssignableFrom(type) || type.getName().startsWith(NOTICES) || is(type, USER) || is(type, VIDEO) || is(type, COMMENT);
    }

    private static void named(List<Field> into, Class<?> type, String name) {
        Field field = Reflect.field(type, name);
        if (field != null) into.add(field);
    }

    private static boolean is(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (current.getName().equals(name)) return true;
        }
        return false;
    }

    /** TikTok's flags are booleans on some models and 0 or 1 on others. */
    private static boolean yes(@Nullable Object flag) {
        return flag instanceof Boolean ? (Boolean) flag : flag instanceof Number && ((Number) flag).intValue() > 0;
    }
}
