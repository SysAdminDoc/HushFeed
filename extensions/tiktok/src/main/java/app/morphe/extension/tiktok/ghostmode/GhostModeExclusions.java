/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Thanks to Anto426 for Excluded accounts and its friends picker (#655).
 */
package app.morphe.extension.tiktok.ghostmode;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.feedfilter.AdvancedFeedRules;
import app.morphe.extension.tiktok.feedfilter.FeedRuleLimits;
import app.morphe.extension.tiktok.inbox.ImContacts;
import app.morphe.extension.tiktok.profile.FollowLists;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Other people's accounts that Ghost mode lets see your activity: story views, profile visits,
 * typing status, LIVE joins, likes and shared links.
 *
 * <p>Entries are exact handles (with or without {@code @}), numeric user IDs, or {@code secUid}s.
 * Regex patterns between slashes and display names containing spaces are refused by the editor
 * and ignored if imported from a backup.
 *
 * <p>Because several TikTok reporters only receive a user ID, a story ID, a LIVE room ID, or a
 * one-to-one chat ID ({@code 0:1:<uid1>:<uid2>}) rather than a handle, this class keeps small
 * bounded in-memory maps from those IDs to the account identities observed when TikTok loads
 * profiles, story rings, posts, and LIVE rooms, plus a lazy read of TikTok's own per-account IM
 * contacts database ({@code db_im_contact-<selfUid>}) when needed.
 *
 * <p>Privacy-first (fail-private): when an identity cannot be resolved, or an error occurs, the
 * target is treated as NOT excluded so Ghost mode keeps hiding you. The signed-in user's own
 * {@code uid} and {@code secUid} are always ignored when matching candidate reporter arguments.
 * Nothing here logs handles or IDs.
 */
public final class GhostModeExclusions {
    private static final int USER_CACHE_LIMIT = 256;
    private static final int STORY_CACHE_LIMIT = 256;
    private static final int POST_CACHE_LIMIT = 64;
    private static final int LIVE_CACHE_LIMIT = 128;
    private static final int CONTACT_CACHE_LIMIT = 256;

    /** Query parameters on a TikTok shared link that identify who shared it. */
    private static final String[] SHARER_PARAMS = {
            "user_id", "sec_user_id", "from_uid", "sec_from_uid"
    };

    /** One target account's normalized identifiers (lowercase, leading @ removed). */
    static final class Identity {
        final String uid;
        final String secUid;
        final String handle;

        Identity(String uid, String secUid, String handle) {
            this.uid = uid;
            this.secUid = secUid;
            this.handle = handle;
        }

        boolean isEmpty() {
            return uid.isEmpty() && secUid.isEmpty() && handle.isEmpty();
        }

        boolean matches(Set<String> names) {
            return (!uid.isEmpty() && names.contains(uid))
                    || (!secUid.isEmpty() && names.contains(secUid))
                    || (!handle.isEmpty() && names.contains(handle));
        }

        Identity merge(@Nullable Identity existing) {
            if (existing == null) return this;
            String mergedUid = !uid.isEmpty() ? uid : existing.uid;
            String mergedSecUid = !secUid.isEmpty() ? secUid : existing.secUid;
            String mergedHandle = !handle.isEmpty() ? handle : existing.handle;
            if (mergedUid.equals(uid) && mergedSecUid.equals(secUid) && mergedHandle.equals(handle)) {
                return this;
            }
            return new Identity(mergedUid, mergedSecUid, mergedHandle);
        }
    }

    private static final Identity NO_CONTACT = new Identity("", "", "");

    /** Cached parsed exclusion list for the last seen setting string. */
    private static final class Parsed {
        final String source;
        final Set<String> names;

        Parsed(String source, Set<String> names) {
            this.source = source;
            this.names = names;
        }
    }

    /** Looks up a DM peer by uid from TikTok's IM contacts DB; swappable in tests. */
    interface ContactLookup {
        @Nullable Identity find(Context context, String selfUid, String peerUid);
    }

    /**
     * The picker's order: by nickname, or by handle for a friend without one, ignoring case.
     * Written out rather than Comparator.comparing, which Android 6 doesn't have.
     */
    private static final Comparator<Friend> BY_NAME = (a, b) -> sortName(a).compareTo(sortName(b));

    private static String sortName(Friend friend) {
        return (friend.nickname.isEmpty() ? friend.entryValue() : friend.nickname).toLowerCase(Locale.ROOT);
    }

    /** One friend from TikTok's local contacts database, for the settings picker. */
    public static final class Friend {
        public final String uid;
        public final String handle;
        public final String nickname;
        public final boolean mutual;

        public Friend(String uid, String handle, String nickname, boolean mutual) {
            this.uid = uid == null ? "" : uid.trim();
            String cleanHandle = handle == null ? "" : handle.trim();
            while (cleanHandle.startsWith("@")) cleanHandle = cleanHandle.substring(1).trim();
            this.handle = cleanHandle;
            this.nickname = nickname == null ? "" : nickname.trim();
            this.mutual = mutual;
        }

        /** Value stored in the exclusion list when this friend is checked: handle, or uid if blank. */
        public String entryValue() {
            return !handle.isEmpty() ? handle : uid;
        }

        /** Primary label shown in the checklist row: "Nickname (@handle)" or "@handle". */
        public String displayLabel() {
            if (!nickname.isEmpty() && !handle.isEmpty() && !nickname.equalsIgnoreCase(handle)) {
                return nickname + " (@" + handle + ")";
            }
            if (!handle.isEmpty()) return "@" + handle;
            if (!nickname.isEmpty()) return nickname + " (" + uid + ")";
            return uid;
        }

        /** Whether this friend matches a lowercased search query by nickname, handle or uid. */
        public boolean matchesQuery(String lowerQuery) {
            if (lowerQuery == null || lowerQuery.isEmpty()) return true;
            return handle.toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || nickname.toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || uid.toLowerCase(Locale.ROOT).contains(lowerQuery);
        }

        /** Whether a normalized exclusion entry refers to this friend (by handle or uid). */
        public boolean matchesEntry(String entry) {
            String normalized = AdvancedFeedRules.normalizedCreator(entry);
            if (normalized.isEmpty()) return false;
            return (!handle.isEmpty() && normalized.equals(handle.toLowerCase(Locale.ROOT)))
                    || (!uid.isEmpty() && normalized.equals(uid.toLowerCase(Locale.ROOT)));
        }
    }

    /** Loads the signed-in account's TikTok friends list; swappable in tests. */
    interface FriendsLoader {
        List<Friend> load(Context context, String selfUid);
    }

    /** Notified on the main thread as live friends pages arrive from TikTok. */
    public interface FriendsUpdateListener {
        void onFriendsUpdated(List<Friend> friends, boolean stillLoading);
    }

    /** Streams mutual friends from TikTok's following list API; swappable in tests. */
    interface LiveFriendsLoader {
        void load(Context context, String selfUid, AtomicBoolean stopped, FriendsUpdateListener listener);
    }

    static volatile ContactLookup contactLookup = GhostModeExclusions::readContactFromDb;
    static volatile FriendsLoader friendsLoader = GhostModeExclusions::readFriendsFromDb;
    static volatile LiveFriendsLoader liveFriendsLoader = GhostModeExclusions::fetchFriendsLive;

    private static final Object FRIENDS_LOCK = new Object();
    private static String fetchedFriendsUid;
    private static final Map<String, Friend> FETCHED_FRIENDS = new LinkedHashMap<>();
    private static boolean fetchedFriendsComplete;

    private static final Object PARSE_LOCK = new Object();
    private static volatile Parsed cachedParsed;

    private static final Object CACHE_LOCK = new Object();
    private static final Map<String, Identity> BY_UID = lru(USER_CACHE_LIMIT);
    private static final Map<String, Identity> BY_SEC_UID = lru(USER_CACHE_LIMIT);
    private static final Map<String, Identity> BY_STORY_AID = lru(STORY_CACHE_LIMIT);
    private static final Map<String, Identity> BY_POST_AID = lru(POST_CACHE_LIMIT);
    private static final Map<String, Identity> BY_LIVE_ROOM = lru(LIVE_CACHE_LIMIT);
    private static final Map<String, Identity> CONTACT_CACHE = lru(CONTACT_CACHE_LIMIT);

    private GhostModeExclusions() {
    }

    private static <K, V> Map<K, V> lru(int limit) {
        return new LinkedHashMap<K, V>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > limit;
            }
        };
    }

    /** Fast check: true only when at least one valid exclusion entry is configured. */
    public static boolean hasAny() {
        try {
            return !excludedNames().isEmpty();
        } catch (Throwable unreadable) {
            return false;
        }
    }

    /**
     * What is wrong with the exclusion list as typed, or null when valid.
     * Rejects patterns between slashes and display names with whitespace.
     */
    @Nullable
    public static String entryProblem(String list) {
        if (list == null) return null;
        String limitProblem = FeedRuleLimits.creatorProblem(list);
        if (limitProblem != null) return limitProblem;
        for (String entry : AdvancedFeedRules.rawTerms(list)) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) continue;
            if (AdvancedFeedRules.isPattern(trimmed)) {
                return L10n.f("An exclusion names one account, so a pattern can't be one: %1$s",
                        L10n.isolate(trimmed));
            }
            if (hasSpace(trimmed)) {
                return L10n.f("An exclusion takes a handle or id, not a display name: %1$s",
                        L10n.isolate(trimmed));
            }
        }
        return null;
    }

    static Set<String> excludedNames() {
        String source = Settings.GHOST_MODE_EXCLUSIONS.get();
        if (source == null || source.isEmpty()) return Collections.emptySet();
        Parsed found = cachedParsed;
        if (found != null && found.source.equals(source)) return found.names;
        synchronized (PARSE_LOCK) {
            found = cachedParsed;
            if (found == null || !found.source.equals(source)) {
                found = new Parsed(source, parse(source));
                cachedParsed = found;
            }
            return found.names;
        }
    }

    private static Set<String> parse(String source) {
        Set<String> exact = new LinkedHashSet<>();
        for (String entry : AdvancedFeedRules.rawTerms(source)) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty() || AdvancedFeedRules.isPattern(trimmed) || hasSpace(trimmed)) continue;
            String normalized = AdvancedFeedRules.normalizedCreator(trimmed);
            if (!normalized.isEmpty()) exact.add(normalized);
        }
        return exact.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(exact);
    }

    private static boolean hasSpace(String entry) {
        for (int index = 0; index < entry.length(); index++) {
            if (Character.isWhitespace(entry.charAt(index))) return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Identity observers (called from TikTok hooks before reporters run)
    // -------------------------------------------------------------------------

    /**
     * Called from TikTok's profile conversion ({@code convert_data_new_2_old}) with the legacy
     * {@code User} and the server-driven {@code ProfileUser} before {@code reportView} runs.
     * Never throws.
     */
    public static void rememberProfile(@Nullable Object legacyUser, @Nullable Object profileUser) {
        try {
            if (!hasAny()) return;
            String uid = null;
            String secUid = null;
            String handle = null;
            if (profileUser != null) {
                Object common = Reflect.property(profileUser, "getCommon", "common");
                Object info = Reflect.property(common, "getUserProfileInfo", "userProfileInfo");
                if (info != null) {
                    uid = Reflect.string(info, "getUid", "uid");
                    secUid = Reflect.string(info, "getSecUid", "secUid");
                    handle = Reflect.string(info, "getUsername", "username");
                }
            }
            if (legacyUser != null) {
                if (uid == null) uid = Reflect.string(legacyUser, "getUid", "uid");
                if (secUid == null) secUid = Reflect.string(legacyUser, "getSecUid", "secUid");
                if (handle == null) {
                    handle = Reflect.firstNonBlank(
                            Reflect.string(legacyUser, "getUniqueId", "uniqueId"),
                            Reflect.string(legacyUser, "getShortId", "shortId"));
                }
            }
            rememberUser(uid, secUid, handle);
        } catch (Throwable ignored) {
            // Never disrupt TikTok's profile load.
        }
    }

    /**
     * Called from {@link StoryReads#markWatched} when TikTok computes a user's story ring.
     * Records the user's identity and maps each story {@code itemID} in their ring to that user.
     * Never throws.
     */
    public static void rememberStoryUser(@Nullable Object user) {
        try {
            if (user == null || !hasAny()) return;
            Identity identity = identityOfUser(user);
            if (identity == null) return;
            Identity stored = storeUser(identity);
            Object metadata = readField(Reflect.invoke(user, "getAllStoryMetadata"), "storyLiteMetadata");
            if (!(metadata instanceof List)) return;
            synchronized (CACHE_LOCK) {
                for (Object entry : (List<?>) metadata) {
                    if (entry == null) continue;
                    Object id = readField(entry, "itemID");
                    String aid = idText(id);
                    if (aid != null) BY_STORY_AID.put(aid, stored);
                }
            }
        } catch (Throwable ignored) {
            // Never disrupt story ring computation.
        }
    }

    /**
     * Records the author identity of an {@code Aweme} (video or story) and maps its {@code aid}
     * to that author. Never throws.
     */
    public static void rememberAweme(@Nullable Object aweme) {
        try {
            if (aweme == null || !hasAny()) return;
            Identity identity = identityOfAweme(aweme);
            if (identity == null) return;
            Identity stored = storeUser(identity);
            String aid = Reflect.string(aweme, "getAid", "aid");
            if (aid == null || aid.isEmpty()) return;
            synchronized (CACHE_LOCK) {
                BY_POST_AID.put(aid, stored);
                if (aweme instanceof Aweme && GhostMode.isStory((Aweme) aweme)) {
                    BY_STORY_AID.put(aid, stored);
                }
            }
        } catch (Throwable ignored) {
            // Fail silently.
        }
    }

    /**
     * Records a LIVE room's host identity so {@link LiveUnseen} and {@link LiveUnseenInbox} can
     * decide before sending {@code /webcast/room/enter/}. Never throws.
     */
    public static void rememberLiveRoom(
            @Nullable String roomId,
            @Nullable String ownerId,
            @Nullable String secOwnerId,
            @Nullable String handle
    ) {
        try {
            if (!hasAny()) return;
            Identity identity = makeIdentity(ownerId, secOwnerId, handle);
            if (identity == null) return;
            Identity stored = storeUser(identity);
            if (roomId != null && !roomId.trim().isEmpty()) {
                synchronized (CACHE_LOCK) {
                    String key = roomId.trim();
                    BY_LIVE_ROOM.put(key, stored.merge(BY_LIVE_ROOM.get(key)));
                }
            }
        } catch (Throwable ignored) {
            // Fail silently.
        }
    }

    /** Records a user's uid, secUid, and handle in the bounded identity cache. */
    public static void rememberUser(@Nullable String uid, @Nullable String secUid, @Nullable String handle) {
        try {
            if (!hasAny()) return;
            Identity identity = makeIdentity(uid, secUid, handle);
            if (identity != null) storeUser(identity);
        } catch (Throwable ignored) {
            // Fail silently.
        }
    }

    // -------------------------------------------------------------------------
    // Exclusion checks (fail-private: return false on unknown or error)
    // -------------------------------------------------------------------------

    /** Whether the author of {@code aweme} is on the Ghost mode exclusion list. */
    public static boolean isExcluded(@Nullable Object aweme) {
        try {
            Set<String> names = excludedNames();
            if (names.isEmpty() || aweme == null) return false;
            Identity identity = identityOfAweme(aweme);
            if (identity == null) return false;
            Identity stored = storeUser(identity);
            return stored.matches(names);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Whether a story identified by {@code storyAid} belongs to an excluded account. */
    public static boolean isStoryExcluded(@Nullable String storyAid) {
        try {
            Set<String> names = excludedNames();
            if (names.isEmpty() || storyAid == null || storyAid.isEmpty()) return false;
            Identity cached;
            synchronized (CACHE_LOCK) {
                cached = BY_STORY_AID.get(storyAid);
                if (cached == null) cached = BY_POST_AID.get(storyAid);
            }
            return matchesWithLookup(cached, names);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Whether a post identified by {@code aid} (for local likes) belongs to an excluded account. */
    public static boolean isPostExcluded(@Nullable String aid) {
        try {
            Set<String> names = excludedNames();
            if (names.isEmpty() || aid == null || aid.isEmpty()) return false;
            Identity cached;
            synchronized (CACHE_LOCK) {
                cached = BY_POST_AID.get(aid);
            }
            return matchesWithLookup(cached, names);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Whether any candidate identifier passed to a profile visit reporter names an excluded
     * account. Always ignores the signed-in user's own {@code uid} and {@code secUid}.
     */
    public static boolean isProfileTargetExcluded(String... candidates) {
        try {
            Set<String> names = excludedNames();
            if (names.isEmpty() || candidates == null) return false;
            String selfUid = normalizedSelfUid();
            String selfSecUid = normalizedSelfSecUid();
            for (String candidate : candidates) {
                if (isCandidateExcluded(candidate, selfUid, selfSecUid, names)) return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Whether a DM conversation (from {@code TypingStatusSenderTimer}) is a 1:1 chat with an
     * excluded account. TikTok 1:1 conversation IDs have the form {@code 0:1:<uid1>:<uid2>}.
     * Group chats or unrecognized IDs fail private (return false).
     */
    public static boolean isTypingConversationExcluded(@Nullable String conversationId) {
        try {
            Set<String> names = excludedNames();
            if (names.isEmpty() || conversationId == null || conversationId.isEmpty()) return false;
            String peerUid = peerUidFromConversation(conversationId, SignedInUser.id());
            if (peerUid == null) return false;
            return isCandidateExcluded(peerUid, normalizedSelfUid(), normalizedSelfSecUid(), names);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Extracts the other participant's UID from a TikTok 1:1 conversation ID
     * ({@code 0:1:<uid1>:<uid2>}), or null for group chats or missing self UID.
     */
    @Nullable
    static String peerUidFromConversation(@Nullable String conversationId, @Nullable String selfUid) {
        if (conversationId == null || !conversationId.startsWith("0:1:")) return null;
        String[] parts = conversationId.split(":");
        if (parts.length != 4) return null;
        String a = parts[2];
        String b = parts[3];
        if (a.isEmpty() || b.isEmpty()) return null;
        if (selfUid == null || selfUid.isEmpty()) return null;
        if (selfUid.equals(a)) return b.equals(selfUid) ? null : b;
        if (selfUid.equals(b)) return a;
        return null;
    }

    /**
     * Whether a LIVE room's host is on the Ghost mode exclusion list, using the room ID and any
     * host identifiers read from the request or enter config.
     */
    public static boolean isLiveRoomExcluded(
            @Nullable String roomId,
            @Nullable String ownerId,
            @Nullable String secOwnerId,
            @Nullable String handle
    ) {
        try {
            Set<String> names = excludedNames();
            if (names.isEmpty()) return false;
            Identity direct = makeIdentity(ownerId, secOwnerId, handle);
            if (direct != null) {
                Identity stored = storeUser(direct);
                if (stored.matches(names)) return true;
                if (roomId != null && !roomId.trim().isEmpty()) {
                    synchronized (CACHE_LOCK) {
                        String key = roomId.trim();
                        BY_LIVE_ROOM.put(key, stored.merge(BY_LIVE_ROOM.get(key)));
                    }
                }
            }
            String selfUid = normalizedSelfUid();
            String selfSecUid = normalizedSelfSecUid();
            if (isCandidateExcluded(ownerId, selfUid, selfSecUid, names)) return true;
            if (isCandidateExcluded(secOwnerId, selfUid, selfSecUid, names)) return true;
            if (roomId != null && !roomId.trim().isEmpty()) {
                Identity cached;
                synchronized (CACHE_LOCK) {
                    cached = BY_LIVE_ROOM.get(roomId.trim());
                }
                if (matchesWithLookup(cached, names)) return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Whether a TikTok shared link's sharer query parameters ({@code user_id},
     * {@code sec_user_id}, {@code from_uid}, {@code sec_from_uid}) identify an excluded account.
     */
    public static boolean isSharedLinkExcluded(@Nullable String link) {
        try {
            Set<String> names = excludedNames();
            if (names.isEmpty() || link == null || link.isEmpty()) return false;
            Uri uri = Uri.parse(link);
            if (uri == null || uri.getEncodedQuery() == null) return false;
            String selfUid = normalizedSelfUid();
            String selfSecUid = normalizedSelfSecUid();
            for (String param : SHARER_PARAMS) {
                String value = uri.getQueryParameter(param);
                if (isCandidateExcluded(value, selfUid, selfSecUid, names)) return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // Internal lookup helpers
    // -------------------------------------------------------------------------

    private static boolean isCandidateExcluded(
            @Nullable String raw,
            String selfUid,
            String selfSecUid,
            Set<String> names
    ) {
        if (raw == null || raw.isEmpty()) return false;
        String normalized = AdvancedFeedRules.normalizedCreator(raw);
        if (normalized.isEmpty()) return false;
        if (normalized.equals(selfUid) || normalized.equals(selfSecUid)) return false;
        if (names.contains(normalized)) return true;
        Identity known;
        synchronized (CACHE_LOCK) {
            known = BY_UID.get(normalized);
            if (known == null) known = BY_SEC_UID.get(normalized);
        }
        if (known != null && known.matches(names)) return true;
        if (isNumericUid(normalized)) {
            Identity contact = lookupContact(normalized);
            if (contact != null && contact.matches(names)) return true;
        }
        return false;
    }

    private static boolean matchesWithLookup(@Nullable Identity identity, Set<String> names) {
        if (identity == null || identity.isEmpty()) return false;
        if (identity.matches(names)) return true;
        if (!identity.uid.isEmpty()) {
            Identity known;
            synchronized (CACHE_LOCK) {
                known = BY_UID.get(identity.uid);
            }
            if (known != null && known.matches(names)) return true;
            if (isNumericUid(identity.uid)) {
                Identity contact = lookupContact(identity.uid);
                if (contact != null && contact.matches(names)) return true;
            }
        }
        if (!identity.secUid.isEmpty()) {
            Identity known;
            synchronized (CACHE_LOCK) {
                known = BY_SEC_UID.get(identity.secUid);
            }
            if (known != null && known.matches(names)) return true;
        }
        return false;
    }

    @Nullable
    private static Identity lookupContact(String peerUid) {
        String selfUid = SignedInUser.id();
        Context context = Utils.getContext();
        if (selfUid == null || selfUid.isEmpty() || context == null) return null;
        String cacheKey = selfUid + "/" + peerUid;
        synchronized (CACHE_LOCK) {
            Identity cached = CONTACT_CACHE.get(cacheKey);
            if (cached != null) return cached == NO_CONTACT ? null : cached;
        }
        Identity found = contactLookup.find(context, selfUid, peerUid);
        synchronized (CACHE_LOCK) {
            CONTACT_CACHE.put(cacheKey, found == null ? NO_CONTACT : found);
        }
        if (found != null && !found.isEmpty()) {
            return storeUser(found);
        }
        return null;
    }

    @Nullable
    private static Identity readContactFromDb(Context context, String selfUid, String peerUid) {
        File file = context.getDatabasePath("db_im_contact-" + selfUid);
        if (!file.isFile()) return null;
        SQLiteDatabase database = null;
        try {
            database = ImContacts.openReadOnly(file);
            try (Cursor row = database.rawQuery(
                    "SELECT UID, UNIQUE_ID FROM IM_USER_BASE_INFO WHERE UID = ? LIMIT 1",
                    new String[]{peerUid})) {
                if (!row.moveToFirst()) return null;
                return makeIdentity(row.getString(0), null, row.getString(1));
            }
        } catch (RuntimeException unreadable) {
            Logger.printDebug(() -> "Ghost mode exclusions: IM contacts unreadable");
            return null;
        } finally {
            if (database != null) database.close();
        }
    }

    private static Identity storeUser(Identity identity) {
        synchronized (CACHE_LOCK) {
            Identity merged = identity;
            if (!merged.uid.isEmpty()) merged = merged.merge(BY_UID.get(merged.uid));
            if (!merged.secUid.isEmpty()) merged = merged.merge(BY_SEC_UID.get(merged.secUid));
            if (!merged.uid.isEmpty()) BY_UID.put(merged.uid, merged);
            if (!merged.secUid.isEmpty()) BY_SEC_UID.put(merged.secUid, merged);
            return merged;
        }
    }

    @Nullable
    private static Identity identityOfAweme(Object aweme) {
        Object author = Reflect.property(aweme, "getAuthor", "author");
        String uid = Reflect.firstNonBlank(
                Reflect.string(author, "getUid", "uid"),
                Reflect.string(aweme, "getAuthorUid", "authorUid"));
        String secUid = Reflect.string(author, "getSecUid", "secUid");
        String handle = Reflect.string(author, "getUniqueId", "uniqueId");
        return makeIdentity(uid, secUid, handle);
    }

    @Nullable
    private static Identity identityOfUser(Object user) {
        String uid = Reflect.string(user, "getUid", "uid");
        String secUid = Reflect.string(user, "getSecUid", "secUid");
        String handle = Reflect.firstNonBlank(
                Reflect.string(user, "getUniqueId", "uniqueId"),
                Reflect.string(user, "getUsername", "username"));
        return makeIdentity(uid, secUid, handle);
    }

    @Nullable
    static Identity makeIdentity(@Nullable String uid, @Nullable String secUid, @Nullable String handle) {
        String nUid = normalize(uid);
        String nSec = normalize(secUid);
        String nHandle = normalize(handle);
        if (nUid.isEmpty() && nSec.isEmpty() && nHandle.isEmpty()) return null;
        return new Identity(nUid, nSec, nHandle);
    }

    private static String normalize(@Nullable String value) {
        if (value == null) return "";
        String normalized = AdvancedFeedRules.normalizedCreator(value);
        return "0".equals(normalized) ? "" : normalized;
    }

    private static String normalizedSelfUid() {
        return normalize(SignedInUser.id());
    }

    private static String normalizedSelfSecUid() {
        return normalize(SignedInUser.secId());
    }

    private static boolean isNumericUid(String value) {
        if (value.isEmpty() || value.length() < 4) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    @Nullable
    private static String idText(@Nullable Object id) {
        if (id instanceof Number) {
            long value = ((Number) id).longValue();
            return value == 0 ? null : String.valueOf(value);
        }
        if (id instanceof String) {
            String trimmed = ((String) id).trim();
            return trimmed.isEmpty() || "0".equals(trimmed) ? null : trimmed;
        }
        return null;
    }

    @Nullable
    private static Object readField(@Nullable Object target, String name) {
        if (target == null) return null;
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException notHere) {
                // Continue up the hierarchy.
            } catch (IllegalAccessException unreadable) {
                return null;
            }
        }
        return null;
    }

    /**
     * Loads the signed-in account's TikTok friends list immediately from TikTok's local IM
     * contacts database ({@code db_im_contact-<selfUid>}) merged with any mutual friends already
     * fetched in this session. Never throws.
     */
    public static List<Friend> loadFriends(@Nullable Context context) {
        try {
            String selfUid = SignedInUser.id();
            if (context == null || selfUid == null || selfUid.isEmpty()) return Collections.emptyList();
            List<Friend> local = friendsLoader.load(context, selfUid);
            return mergeFriends(selfUid, local);
        } catch (Throwable unreadable) {
            return Collections.emptyList();
        }
    }

    /**
     * Fetches the signed-in account's full mutual friends list in the background via TikTok's
     * signed following-list endpoint ({@link FollowLists}), delivering updates page-by-page on
     * the main thread. Returns true when a background fetch started, false when the session cache
     * is already complete or nobody is signed in.
     */
    public static boolean loadFriendsAsync(
            @Nullable Context context,
            AtomicBoolean stopped,
            FriendsUpdateListener listener
    ) {
        try {
            String selfUid = SignedInUser.id();
            if (context == null || selfUid == null || selfUid.isEmpty() || listener == null) return false;
            synchronized (FRIENDS_LOCK) {
                if (selfUid.equals(fetchedFriendsUid) && fetchedFriendsComplete) return false;
            }
            liveFriendsLoader.load(context, selfUid, stopped, listener);
            return true;
        } catch (Throwable unreadable) {
            return false;
        }
    }

    private static List<Friend> mergeFriends(String selfUid, @Nullable List<Friend> local) {
        Map<String, Friend> byUid = new LinkedHashMap<>();
        if (local != null) {
            for (Friend friend : local) {
                if (friend != null && !friend.entryValue().isEmpty()) {
                    byUid.put(friend.uid.isEmpty() ? friend.entryValue() : friend.uid, friend);
                }
            }
        }
        synchronized (FRIENDS_LOCK) {
            if (selfUid.equals(fetchedFriendsUid)) {
                for (Friend friend : FETCHED_FRIENDS.values()) {
                    byUid.put(friend.uid.isEmpty() ? friend.entryValue() : friend.uid, friend);
                }
            }
        }
        List<Friend> merged = new ArrayList<>(byUid.values());
        Collections.sort(merged, BY_NAME);
        return merged;
    }

    private static void fetchFriendsLive(
            Context context,
            String selfUid,
            AtomicBoolean stopped,
            FriendsUpdateListener listener
    ) {
        boolean queued = Utils.runOnBackgroundThread(() -> {
            FollowLists.Result result = FollowLists.read(FollowLists.Kind.FOLLOWING, stopped, null, pageAccounts -> {
                boolean added = false;
                synchronized (FRIENDS_LOCK) {
                    if (!selfUid.equals(fetchedFriendsUid)) {
                        fetchedFriendsUid = selfUid;
                        FETCHED_FRIENDS.clear();
                        fetchedFriendsComplete = false;
                    }
                    for (FollowLists.Account account : pageAccounts) {
                        if (account == null || selfUid.equals(account.uid())) continue;
                        Identity identity = makeIdentity(account.uid(), account.secUid(), account.handle());
                        if (identity != null) storeUser(identity);
                        if (!account.isMutual()) continue;
                        Friend friend = new Friend(account.uid(), account.handle(), account.nickname(), true);
                        if (friend.entryValue().isEmpty()) continue;
                        if (FETCHED_FRIENDS.put(friend.uid, friend) == null) added = true;
                    }
                }
                if (added && !stopped.get()) {
                    List<Friend> snapshot = loadFriends(context);
                    Utils.runOnMainThread(() -> {
                        if (!stopped.get()) listener.onFriendsUpdated(snapshot, true);
                    });
                }
            });
            boolean complete = result.end == FollowLists.End.DONE || result.end == FollowLists.End.CAPPED;
            if (complete) {
                synchronized (FRIENDS_LOCK) {
                    if (selfUid.equals(fetchedFriendsUid) || fetchedFriendsUid == null) {
                        fetchedFriendsUid = selfUid;
                        fetchedFriendsComplete = true;
                    }
                }
            }
            if (!stopped.get()) {
                List<Friend> snapshot = loadFriends(context);
                Utils.runOnMainThread(() -> {
                    if (!stopped.get()) listener.onFriendsUpdated(snapshot, false);
                });
            }
        });
        if (!queued) {
            Utils.runOnMainThread(() -> {
                if (!stopped.get()) listener.onFriendsUpdated(loadFriends(context), false);
            });
        }
    }

    private static List<Friend> readFriendsFromDb(Context context, String selfUid) {
        File file = context.getDatabasePath("db_im_contact-" + selfUid);
        if (!file.isFile()) return Collections.emptyList();
        SQLiteDatabase database = null;
        try {
            database = ImContacts.openReadOnly(file);
            boolean hasFollowStatus = hasColumn(database, "IM_USER_BASE_INFO", "FOLLOW_STATUS");
            String sql = hasFollowStatus
                    ? "SELECT UID, NICK_NAME, UNIQUE_ID, FOLLOW_STATUS FROM IM_USER_BASE_INFO"
                    : "SELECT UID, NICK_NAME, UNIQUE_ID FROM IM_USER_BASE_INFO";
            Map<String, Friend> mutuals = new LinkedHashMap<>();
            Map<String, Friend> all = new LinkedHashMap<>();
            try (Cursor row = database.rawQuery(sql, null)) {
                while (row.moveToNext()) {
                    String uid = row.getString(0);
                    if (uid == null || uid.trim().isEmpty() || selfUid.equals(uid.trim())) continue;
                    String nick = row.getString(1);
                    String handle = row.getString(2);
                    int followStatus = hasFollowStatus && !row.isNull(3) ? row.getInt(3) : -1;
                    boolean mutual = followStatus == 2;
                    Friend friend = new Friend(uid, handle, nick, mutual);
                    if (friend.entryValue().isEmpty()) continue;
                    Identity identity = makeIdentity(friend.uid, null, friend.handle);
                    if (identity != null) storeUser(identity);
                    if (!all.containsKey(friend.uid)) all.put(friend.uid, friend);
                    if (mutual && !mutuals.containsKey(friend.uid)) mutuals.put(friend.uid, friend);
                }
            }
            List<Friend> result = new ArrayList<>(mutuals.isEmpty() ? all.values() : mutuals.values());
            Collections.sort(result, BY_NAME);
            return result;
        } catch (RuntimeException unreadable) {
            Logger.printDebug(() -> "Ghost mode exclusions: friends list unreadable");
            return Collections.emptyList();
        } finally {
            if (database != null) database.close();
        }
    }

    private static boolean hasColumn(SQLiteDatabase database, String table, String column) {
        try (Cursor info = database.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            while (info.moveToNext()) {
                String name = info.getString(1);
                if (column.equalsIgnoreCase(name)) return true;
            }
        } catch (RuntimeException ignored) {
            return false;
        }
        return false;
    }

    /** Clears all in-memory caches and restores the default contact lookup. For tests. */
    static void resetForTests() {
        cachedParsed = null;
        contactLookup = GhostModeExclusions::readContactFromDb;
        friendsLoader = GhostModeExclusions::readFriendsFromDb;
        liveFriendsLoader = GhostModeExclusions::fetchFriendsLive;
        synchronized (FRIENDS_LOCK) {
            fetchedFriendsUid = null;
            FETCHED_FRIENDS.clear();
            fetchedFriendsComplete = false;
        }
        synchronized (CACHE_LOCK) {
            BY_UID.clear();
            BY_SEC_UID.clear();
            BY_STORY_AID.clear();
            BY_POST_AID.clear();
            BY_LIVE_ROOM.clear();
            CONTACT_CACHE.clear();
        }
    }
}
