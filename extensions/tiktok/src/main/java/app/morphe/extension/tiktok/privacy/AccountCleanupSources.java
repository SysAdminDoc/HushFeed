/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.inbox.NoticeKinds;
import app.morphe.extension.tiktok.privacy.CleanupRunner.End;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Failure;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Page;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Source;

/**
 * The account's reposts, likes and Favorites as lists a {@link CleanupRunner} can empty, read
 * and changed through TikTok's own request services so every request is signed and sent the
 * way TikTok's own screens send it.
 *
 * <p>The repost and like services have real names. The liked-videos list and the Favorites
 * service are renamed in every build, so the patch fills {@link #likedListService()} and
 * {@link #favoritesService()} with the code TikTok itself uses to make them.</p>
 *
 * <p>Comments have no service of their own in the app: the comment history is a web page. Its
 * list and the comment panel's delete go out through TikTok's general request service instead,
 * made on the same client as the liked-videos list (#442). So do the unfollows for the accounts
 * that don't follow you back, with the form a profile's Unfollow posts, and the Activity page's
 * notifications and their delete (#622).</p>
 */
public final class AccountCleanupSources {
    /** Items asked for a page, what TikTok's own lists ask for. */
    static final int PAGE = 20;

    static final String REPOST_LIST = "tiktok/v1/upvote/item/list";
    static final String REPOST_DELETE = "tiktok/v1/upvote/delete";
    static final String LIKED_LIST = "/aweme/v1/aweme/favorite/";
    static final String DIGG = "/aweme/v1/commit/item/digg/";
    static final String FAVORITES_LIST = "/aweme/v1/aweme/listcollection/";
    static final String COLLECT = "/aweme/v1/aweme/collect/";
    static final String REMOVE_UNAVAILABLE = "/aweme/v1/aweme/collect/removeinvalid";
    /** The comment history page's list of the comments you've posted. */
    static final String COMMENT_HISTORY = "/tiktok/comment/history/list/v2/";
    /** What the comment panel's Delete sends. */
    static final String COMMENT_DELETE = "/aweme/v1/comment/delete/";
    /** Comments asked for a page, what the comment history page asks for. */
    static final int COMMENT_PAGE = 15;
    /** What a profile's Follow and Unfollow send. */
    static final String FOLLOW = "/aweme/v1/commit/follow/user/";
    /** What a post's own Delete sends, for a post of yours (#487). */
    static final String POST_DELETE = "/aweme/v1/aweme/delete/";
    /** What the Activity page reads its notifications with (48.2.3 NotificationApi$Api.LJJL, #622). */
    static final String NOTICE_LIST = "/aweme/v1/notice/multi/";
    /** System notifications have a separate box (48.3.3 NotificationApi$Api.LJJJJIZL). */
    static final String SYSTEM_NOTICES = "/tiktok/notice/system_notice_box/v1/";
    /** What deleting one notification sends, its id in the query (48.2.3 NotificationApi$Api.LJJJJJ). */
    static final String NOTICE_DELETE = "/aweme/v1/notice/del/";
    /**
     * The notice group the Activity page's "All activity" list asks for: every kind of
     * notification in one list (48.4.2 X.0Bks.LIZJ, also {@code NoticeKinds}' default group).
     */
    static final int ALL_ACTIVITY_GROUP = 602;

    static final String UPVOTE_API = "com.ss.android.ugc.aweme.upvote.api.UpvoteApi";
    static final String STORY_API = "com.ss.android.ugc.aweme.story.api.StoryApi";
    /** Keeps the service a post's Delete goes out through, in a static field. */
    static final String FEED_ACTION_API = "com.ss.android.ugc.aweme.feed.api.FeedActionApi";

    /** What a run empties. NOT_FOLLOWING_BACK unfollows the accounts a check found first. */
    public enum Kind { REPOSTS, LIKES, FAVORITES, COMMENTS, NOT_FOLLOWING_BACK, NOTIFICATIONS, NOTIFICATIONS_AND_SYSTEM }

    /** One signed-in account's last native System notifications entrance. No notice contents. */
    private static final class SystemBox {
        final String owner;
        final int group;

        SystemBox(String owner, int group) {
            this.owner = owner;
            this.group = group;
        }
    }

    private static volatile SystemBox systemBox;

    public static void rememberSystemBox(int group) {
        String uid = SignedInUser.id();
        systemBox = uid != null && group > 0 && NoticeKinds.ofGroup(group) == NoticeKinds.Kind.OTHER
                ? new SystemBox(uid, group) : null;
    }

    static int systemGroup(String uid) {
        SystemBox box = systemBox;
        return box != null && box.owner.equals(uid) ? box.group : 0;
    }

    /** The services a run talks to, so a test can stand in for TikTok's. */
    interface Services {
        Object reposts() throws Failure;

        /**
         * What TikTok's own Reposts tab adds to its list request on your own profile, by query
         * name. Only a list asked for that way says when you made each repost (#598).
         */
        Map<String, Object> repostTab() throws Failure;

        Object likedList() throws Failure;

        Object likes() throws Failure;

        Object favorites() throws Failure;

        Object unavailableFavorites() throws Failure;

        /** TikTok's general request service, for requests no service of the app declares. */
        Object network() throws Failure;

        /** The service that deletes a post of yours. */
        default Object posts() throws Failure {
            throw new Failure(End.UNSUPPORTED, "no post service");
        }
    }

    /**
     * What the run's log calls a comment with no text, from what the history says it holds, the way
     * TikTok's own Comment history page marks them (#650). Translated as the log shows them.
     */
    static final String STICKER_LABEL = "[Sticker]";
    static final String VOICE_LABEL = "[Voice comment]";
    static final String NO_TEXT_LABEL = "[No text]";

    static boolean mediaLabel(String label) {
        return STICKER_LABEL.equals(label) || VOICE_LABEL.equals(label) || NO_TEXT_LABEL.equals(label);
    }

    /** One of your comments as the comment history lists it. */
    public static final class Comment {
        public final String cid;
        public final String text;
        /** When it was posted, in seconds, or 0 when the list didn't say. */
        public final long postedSeconds;
        /** For one with no text, what it holds (one of the labels above), or null. */
        final String media;

        Comment(String cid, String text, long postedSeconds) {
            this(cid, text, postedSeconds, null);
        }

        Comment(String cid, String text, long postedSeconds, String media) {
            this.cid = cid;
            this.text = text;
            this.postedSeconds = postedSeconds;
            this.media = media;
        }

        /** What the run's log calls it: its text, or what it holds when it has none. */
        String label() {
            return text == null || text.trim().isEmpty() ? media : text;
        }
    }

    /** One page of the comment history: its comments, where the next page starts and whether there is one. */
    public static final class Comments {
        public final List<Comment> comments;
        public final long next;
        public final boolean more;

        Comments(List<Comment> comments, long next, boolean more) {
            this.comments = comments;
            this.next = next;
            this.more = more;
        }
    }

    private AccountCleanupSources() {
    }

    /**
     * Filled by the patch: TikTok's liked-videos list service, made the way TikTok makes it.
     * Null on an unpatched build.
     */
    public static Object likedListService() {
        return null;
    }

    /** Filled by the patch: TikTok's Favorites service, which lists and removes. Null unpatched. */
    public static Object favoritesService() {
        return null;
    }

    /**
     * Filled by the patch: the service behind the Favorites page's "unavailable" notice, whose
     * Remove clears saved videos that were deleted since. Null unpatched.
     */
    public static Object unavailableFavoritesService() {
        return null;
    }

    /**
     * Filled by the patch: TikTok's general request service ({@code doGet}, {@code doPost}) on
     * the API host, made the way the liked-videos list service is. Null unpatched.
     */
    public static Object networkService() {
        return null;
    }

    /**
     * Filled by the patch: the upvote_scene the Reposts tab sends on your own profile, read from
     * TikTok's own scene list. 0 unpatched.
     */
    public static int ownRepostsTabScene() {
        return 0;
    }

    /** Filled by the patch: the carrier_type list the Reposts tab sends, as TikTok works it out. Null unpatched. */
    public static String repostsTabCarriers() {
        return null;
    }

    /** Filled by the patch: the experiment_map the Reposts tab sends, as TikTok works it out. Null unpatched. */
    public static String repostsTabExperiments() {
        return null;
    }

    static final Services TIKTOK = new Services() {
        @Override
        public Object reposts() throws Failure {
            return TikTokCalls.singleton(UPVOTE_API);
        }

        @Override
        public Map<String, Object> repostTab() throws Failure {
            int scene = ownRepostsTabScene();
            if (scene == 0) throw new Failure(End.UNSUPPORTED, "no Reposts tab scene");
            Map<String, Object> tab = new HashMap<>();
            tab.put("upvote_scene", scene);
            tab.put("carrier_type", repostsTabCarriers());
            tab.put("experiment_map", repostsTabExperiments());
            return tab;
        }

        @Override
        public Object likedList() throws Failure {
            return built(likedListService(), "liked videos");
        }

        @Override
        public Object likes() throws Failure {
            return TikTokCalls.singleton(STORY_API);
        }

        @Override
        public Object favorites() throws Failure {
            return built(favoritesService(), "Favorites");
        }

        @Override
        public Object unavailableFavorites() throws Failure {
            return built(unavailableFavoritesService(), "unavailable Favorites");
        }

        @Override
        public Object network() throws Failure {
            return built(networkService(), "general request");
        }

        @Override
        public Object posts() throws Failure {
            return TikTokCalls.serviceIn(FEED_ACTION_API, POST_DELETE);
        }
    };

    private static Object built(Object service, String what) throws Failure {
        if (service == null) throw new Failure(End.UNSUPPORTED, "no " + what + " service");
        return service;
    }

    /**
     * The list {@code kind} names for the account signed in now, or a failure when nobody is.
     * Every request first checks the account is still the same one, so a switch mid-run stops it.
     */
    static Source sourceFor(Kind kind, Services services) throws Failure {
        String uid = SignedInUser.id();
        if (uid == null) throw new Failure(End.STOPPED, "signed out");
        Source source;
        switch (kind) {
            case REPOSTS:
                source = reposts(services, uid);
                break;
            case LIKES:
                String secUid = SignedInUser.secId();
                if (secUid == null) throw new Failure(End.UNSUPPORTED, "no secure uid");
                source = likes(services, secUid);
                break;
            case COMMENTS:
                source = comments(services);
                break;
            case NOTIFICATIONS_AND_SYSTEM:
                source = bothNoticeBoxes(services, systemGroup(uid));
                break;
            case NOTIFICATIONS:
                source = notifications(services);
                break;
            case NOT_FOLLOWING_BACK:
                // Only the accounts a check found are ever unfollowed: see unfollowFor.
                throw new Failure(End.UNSUPPORTED, "unfollowing needs the checked accounts");
            default:
                source = favorites(services);
                break;
        }
        return sameAccount(uid, source);
    }

    /** The comments picked from the history, for the account signed in now. */
    static Source pickedCommentsFor(Collection<String> cids, Services services) throws Failure {
        return pickedCommentsFor(cids, null, null, services);
    }

    /** As above, with each comment's time and text when the picker had them. */
    static Source pickedCommentsFor(Collection<String> cids, Map<String, Long> times, Map<String, String> texts,
            Services services) throws Failure {
        String uid = SignedInUser.id();
        if (uid == null) throw new Failure(End.STOPPED, "signed out");
        return sameAccount(uid, pickedComments(services, cids, times, texts));
    }

    /** Posts of yours picked on a grid, for the account signed in now. */
    static Source pickedPostsFor(Collection<String> ids, Services services) throws Failure {
        String uid = SignedInUser.id();
        if (uid == null) throw new Failure(End.STOPPED, "signed out");
        List<String> picked = Collections.unmodifiableList(new ArrayList<>(ids));
        return sameAccount(uid, new Source() {
            @Override
            public Page fetch(long cursor) {
                return new Page(picked, cursor, false);
            }

            @Override
            public void remove(String id) throws Failure {
                deletePost(services, id);
            }
        });
    }

    /** Deletes a post of yours with the request its own Delete sends. */
    static void deletePost(Services services, String id) throws Failure {
        Map<String, Object> query = new HashMap<>();
        query.put("aweme_id", id);
        Object body = TikTokCalls.await(TikTokCalls.call(services.posts(), POST_DELETE, "deleteItem", query));
        TikTokCalls.checkStatus(body);
    }

    /** The accounts a check found not following back (id to secure id), for the account signed in now. */
    static Source unfollowFor(Map<String, String> accounts, Services services) throws Failure {
        return unfollowFor(accounts, null, services);
    }

    /** As above, with each account's handle by id for the run's log, when the check had them. */
    static Source unfollowFor(Map<String, String> accounts, Map<String, String> handles, Services services)
            throws Failure {
        String uid = SignedInUser.id();
        if (uid == null) throw new Failure(End.STOPPED, "signed out");
        return sameAccount(uid, unfollow(services, accounts, handles));
    }

    static Source sameAccount(String uid, Source source) {
        return new Source() {
            @Override
            public Page fetch(long cursor) throws Failure {
                check();
                return source.fetch(cursor);
            }

            @Override
            public void remove(String id) throws Failure {
                check();
                source.remove(id);
            }

            @Override
            public CleanupRunner.Request again(String id) {
                CleanupRunner.Request again = source.again(id);
                if (again == null) return null;
                return () -> {
                    check();
                    again.send();
                };
            }

            @Override
            public CleanupRunner.Request last() {
                CleanupRunner.Request last = source.last();
                if (last == null) return null;
                return () -> {
                    check();
                    last.send();
                };
            }

            private void check() throws Failure {
                if (!uid.equals(SignedInUser.id())) throw new Failure(End.STOPPED, "the account changed");
            }
        };
    }

    /**
     * Reposts are listed by offset with the request the profile's Reposts tab sends on your own
     * profile, the one list that says when you made each repost (the plain list leaves that out,
     * #598), and taken back with the delete TikTok's own Remove repost sends for a video.
     */
    static Source reposts(Services services, String uid) {
        return new Source() {
            @Override
            public Page fetch(long offset) throws Failure {
                Map<String, Object> query = new HashMap<>(services.repostTab());
                query.put("user_id", uid);
                query.put("offset", offset);
                query.put("count", PAGE);
                query.put("scene", 0);
                Object body = TikTokCalls.await(TikTokCalls.call(
                        services.reposts(), REPOST_LIST, "getRepostVideoListMerged", query));
                TikTokCalls.checkStatus(body);
                List<?> videos = TikTokCalls.listIn(body, "repostList");
                return new Page(ids(videos), repostTimes(body, uid), captions(videos), authors(videos),
                        offset + PAGE, TikTokCalls.flagIn(body, "hasMore"));
            }

            @Override
            public void remove(String id) throws Failure {
                Map<String, Object> form = new HashMap<>();
                form.put("item_id", id);
                // A video, as opposed to a comment (1).
                form.put("carrier_type", 0);
                Object body = TikTokCalls.await(TikTokCalls.call(
                        services.reposts(), REPOST_DELETE, "deleteUpvote", form));
                TikTokCalls.checkStatus(body);
            }
        };
    }

    /**
     * Liked videos are listed by cursor the way the profile's Liked tab reads them, with the
     * videos that are gone left out (they can't be unliked from here either), and unliked with
     * the same request the heart sends.
     */
    static Source likes(Services services, String secUid) {
        return new Source() {
            @Override
            public Page fetch(long cursor) throws Failure {
                Map<String, Object> query = new HashMap<>();
                query.put("max_cursor", cursor);
                query.put("sec_user_id", secUid);
                query.put("count", PAGE);
                query.put("invalid_item_count", 0);
                query.put("is_hiding_invalid_item", 1);
                Object body = TikTokCalls.await(TikTokCalls.call(
                        services.likedList(), LIKED_LIST, null, query));
                TikTokCalls.checkStatus(body);
                List<?> items = TikTokCalls.listIn(body, "items");
                return new Page(ids(items), videoTimes(items), captions(items), authors(items),
                        TikTokCalls.longIn(body, "maxCursor", cursor), TikTokCalls.flagIn(body, "hasMore"));
            }

            @Override
            public void remove(String id) throws Failure {
                Map<String, Object> query = new HashMap<>();
                query.put("aweme_id", id);
                // 1 likes, 0 takes the like back.
                query.put("type", 0);
                Object body = TikTokCalls.await(TikTokCalls.call(services.likes(), DIGG, "likeFeed", query));
                TikTokCalls.checkStatus(body);
            }
        };
    }

    /**
     * Favorites are listed and removed through the one service the Favorites page uses. Saved
     * videos that were deleted since never come back from that list, and the page shows them as
     * a notice with a Remove button instead, so the run ends with the request that Remove sends.
     */
    static Source favorites(Services services) {
        return new Source() {
            @Override
            public Page fetch(long cursor) throws Failure {
                Map<String, Object> query = new HashMap<>();
                query.put("cursor", cursor);
                query.put("count", PAGE);
                Object body = TikTokCalls.await(TikTokCalls.call(
                        services.favorites(), FAVORITES_LIST, null, query));
                TikTokCalls.checkStatus(body);
                List<?> items = TikTokCalls.listIn(body, "items");
                return new Page(ids(items), videoTimes(items), captions(items), authors(items),
                        TikTokCalls.longIn(body, "maxCursor", cursor), TikTokCalls.flagIn(body, "hasMore"));
            }

            @Override
            public void remove(String id) throws Failure {
                Map<String, Object> query = new HashMap<>();
                query.put("aweme_id", id);
                // 1 adds to Favorites, 0 removes.
                query.put("action", 0);
                Object body = TikTokCalls.await(TikTokCalls.call(services.favorites(), COLLECT, null, query));
                TikTokCalls.checkStatus(body);
            }

            @Override
            public CleanupRunner.Request last() {
                return () -> {
                    Map<String, Object> query = new HashMap<>();
                    // Where TikTok's own Remove starts once it has cleared them: the whole list.
                    query.put("cursor", 0L);
                    Object body = TikTokCalls.await(TikTokCalls.call(
                            services.unavailableFavorites(), REMOVE_UNAVAILABLE, null, query));
                    TikTokCalls.checkStatus(body);
                };
            }
        };
    }

    /**
     * Comments are listed by offset the way the comment history page reads them, newest first,
     * and deleted with the request the comment panel's Delete sends. Comments TikTok already
     * took down are listed apart and left alone.
     */
    static Source comments(Services services) {
        return new Source() {
            @Override
            public Page fetch(long offset) throws Failure {
                Comments page = commentPage(services, offset);
                List<String> cids = new ArrayList<>();
                Map<String, Long> times = new HashMap<>();
                Map<String, String> texts = new HashMap<>();
                for (Comment comment : page.comments) {
                    cids.add(comment.cid);
                    if (comment.postedSeconds > 0) times.put(comment.cid, comment.postedSeconds);
                    texts.put(comment.cid, comment.label());
                }
                return new Page(cids, times, texts, page.next, page.more);
            }

            @Override
            public void remove(String cid) throws Failure {
                deleteComment(services, cid);
            }

            @Override
            public CleanupRunner.Request again(String cid) {
                return () -> deleteCommentYouCantSee(services, cid);
            }
        };
    }

    /**
     * Notifications are listed newest first the way the Activity page's "All activity" list reads
     * them, a page at a time by the time of the oldest one so far, and deleted one at a time with
     * the request TikTok's own delete sends (#622). TikTok has no request that clears them all.
     */
    static Source notifications(Services services) {
        return new Source() {
            @Override
            public Page fetch(long maxTime) throws Failure {
                return noticePage(activityNotices(services, maxTime));
            }

            @Override
            public void remove(String nid) throws Failure {
                deleteNotice(services, nid);
            }
        };
    }

    private static JSONObject activityNotices(Services services, long maxTime) throws Failure {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("group_list", noticeGroupList(ALL_ACTIVITY_GROUP, maxTime));
        query.put("scenario", "0");
        return noticeGroup(answered(get(services.network(), NOTICE_LIST, query)), ALL_ACTIVITY_GROUP);
    }

    private static Page noticePage(JSONObject group) {
        List<String> nids = new ArrayList<>();
        Map<String, Long> times = new HashMap<>();
        long oldest = 0L;
        JSONArray list = group == null ? null : group.optJSONArray("notice_list");
        if (list != null) {
            for (int index = 0; index < list.length(); index++) {
                JSONObject notice = list.optJSONObject(index);
                if (notice == null) continue;
                String nid = notice.optString("nid", "");
                if (nid.isEmpty()) continue;
                nids.add(nid);
                long time = noticeSeconds(notice.optLong("create_time", 0L));
                if (time <= 0) continue;
                times.put(nid, time);
                if (oldest == 0L || time < oldest) oldest = time;
            }
        }
        if (group == null) return new Page(nids, times, 0, false);
        // The next page starts where this one's oldest left off, as the page's own Load more asks.
        long next = group.optLong("min_time", 0L);
        if (next <= 0) next = oldest;
        return new Page(nids, times, next, flag(group.opt("has_more")));
    }

    /**
     * #622. TikTok gives System notifications their own list. Read both first pages before
     * deleting anything. Each fetch makes at most one request, so the runner can stop, pace
     * and recheck the account between them. The two lists share the same notice ids.
     */
    private static Source bothNoticeBoxes(Services services, int group) throws Failure {
        if (group == 0) throw new Failure(End.UNSUPPORTED, "no system notification group");
        return new Source() {
            // Positive cursors are Activity timestamps. System pages have their own string cursor.
            private static final long ACTIVITY = -1L, SYSTEM = -2L;
            private JSONObject system;
            private boolean startedSystem;

            @Override
            public Page fetch(long cursor) throws Failure {
                if (cursor == 0) {
                    system = systemNotices(services, group, null);
                    return new Page(Collections.emptyList(), ACTIVITY, true);
                }
                if (cursor >= ACTIVITY) {
                    long maxTime = cursor == ACTIVITY ? 0 : cursor;
                    JSONObject activity = activityNotices(services, maxTime);
                    requireGroup(activity, ALL_ACTIVITY_GROUP);
                    Page page = noticePage(activity);
                    if (page.more && (page.next <= 0 || (maxTime > 0 && page.next >= maxTime))) {
                        throw new Failure(End.UNSUPPORTED, "Activity list didn't advance");
                    }
                    return new Page(page.ids, page.times, page.more ? page.next : SYSTEM, true);
                }
                // CleanupRunner re-reads a page after successful removals. Unlike an offset,
                // the server's system cursor points past the whole page even after a delete.
                if (startedSystem) {
                    if (!flag(system.opt("has_more"))) return new Page(Collections.emptyList(), cursor, false);
                    system = systemNotices(services, group, system);
                }
                startedSystem = true;
                Page page = noticePage(system);
                return new Page(page.ids, page.times, cursor - 1, page.more);
            }

            @Override
            public void remove(String nid) throws Failure {
                deleteNotice(services, nid);
            }
        };
    }

    private static boolean validNoticeId(Object id) {
        if (id instanceof Integer || id instanceof Long) return true;
        if (!(id instanceof String value) || value.isEmpty() || "null".equalsIgnoreCase(value)) return false;
        // A notice id is opaque. Reject blank or broken values without rewriting valid punctuation.
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c)) return false;
        }
        return true;
    }

    private static void requireGroup(JSONObject list, int group) throws Failure {
        if (list == null || list.optInt("group", -1) != group || list.optJSONArray("notice_list") == null) {
            throw new Failure(End.UNSUPPORTED, "notification list missing or wrong group");
        }
        JSONArray notices = list.optJSONArray("notice_list");
        for (int index = 0; index < notices.length(); index++) {
            JSONObject notice = notices.optJSONObject(index);
            Object id = notice == null ? null : notice.opt("nid");
            if (!validNoticeId(id)) {
                throw new Failure(End.UNSUPPORTED, "invalid notification id");
            }
        }
    }

    /** 48.4.2 SystemNotificationListViewModel.onRefresh and Pb3 use a single MultiNotice. */
    private static JSONObject systemNotices(Services services, int group, JSONObject previous) throws Failure {
        Map<String, String> query = new LinkedHashMap<>();
        try {
            JSONObject request = new JSONObject();
            request.put("group", group);
            request.put("count", PAGE);
            request.put("is_mark_read", 0);
            request.put("max_time", previous == null ? 0 : previous.optLong("max_time"));
            request.put("min_time", previous == null ? 0 : previous.optLong("min_time"));
            request.put("cursor", previous == null ? "" : previous.optString("cursor"));
            long read = previous == null ? 0 : previous.optLong("common_last_read_time");
            if (read > 0) request.put("first_read_time_in_session", read);
            query.put("group", request.toString());
            // 48.4.2 X.0qzf always requests the tabbed box. Leave optional presentation flags alone.
            query.put("experiment_params", "[{\"key\":\"system_notice_unsubscribe_experiment\",\"value\":\"1\"},"
                    + "{\"key\":\"enable_system_notice_box_tab\",\"value\":\"1\"}]");
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        JSONObject list = answered(get(services.network(), SYSTEM_NOTICES, query)).optJSONObject("notice_list");
        requireGroup(list, group);
        if (flag(list.opt("has_more"))) {
            String cursor = list.optString("cursor", "");
            long min = list.optLong("min_time");
            if ((cursor.isEmpty() || (previous != null && cursor.equals(previous.optString("cursor"))))
                    && (min <= 0 || (previous != null && min >= previous.optLong("min_time")))) {
                throw new Failure(End.UNSUPPORTED, "system notification list didn't advance");
            }
        }
        return list;
    }

    /**
     * The {@code group_list} the Activity page sends: one group's request as a JSON list, newest
     * first from {@code maxTime} (0 for the newest), with the page size its own list asks for.
     * Listing items for a date range must not mark the rest read.
     */
    static String noticeGroupList(int group, long maxTime) {
        try {
            JSONObject request = new JSONObject();
            request.put("count", PAGE);
            request.put("group", group);
            request.put("is_mark_read", 0);
            request.put("max_time", maxTime);
            request.put("min_time", 0);
            return new JSONArray().put(request).toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The answer's list for {@code group}, or its only list when none names a group. */
    static JSONObject noticeGroup(JSONObject body, int group) {
        JSONArray lists = body.optJSONArray("notice_lists");
        if (lists == null) return null;
        JSONObject unnamed = null;
        for (int index = 0; index < lists.length(); index++) {
            JSONObject list = lists.optJSONObject(index);
            if (list == null) continue;
            if (list.optInt("group", -1) == group) return list;
            if (!list.has("group") && unnamed == null) unnamed = list;
        }
        return unnamed;
    }

    /** A notification's time in seconds, from seconds or, should a list give them, milliseconds. */
    static long noticeSeconds(long time) {
        return time > 100_000_000_000L ? time / 1000L : time;
    }

    /** The comments picked from the history, as one page that's gone once each is deleted. */
    static Source pickedComments(Services services, Collection<String> cids) {
        return pickedComments(services, cids, null, null);
    }

    /** As above, with each comment's text and time from the history, for the run's log (#650). */
    static Source pickedComments(Services services, Collection<String> cids, Map<String, Long> times,
            Map<String, String> texts) {
        List<String> picked = Collections.unmodifiableList(new ArrayList<>(cids));
        return new Source() {
            @Override
            public Page fetch(long cursor) {
                return new Page(picked, times, texts, cursor, false);
            }

            @Override
            public void remove(String cid) throws Failure {
                deleteComment(services, cid);
            }

            @Override
            public CleanupRunner.Request again(String cid) {
                return () -> deleteCommentYouCantSee(services, cid);
            }
        };
    }

    /** The accounts to unfollow as one page that's gone once each is unfollowed. */
    static Source unfollow(Services services, Map<String, String> accounts) {
        return unfollow(services, accounts, null);
    }

    /** As above, with each account's handle by id, shown in the run's log as @handle. */
    static Source unfollow(Services services, Map<String, String> accounts, Map<String, String> handles) {
        Map<String, String> secUids = new LinkedHashMap<>(accounts);
        List<String> uids = Collections.unmodifiableList(new ArrayList<>(secUids.keySet()));
        Map<String, String> labels = new HashMap<>();
        if (handles != null) {
            for (Map.Entry<String, String> handle : handles.entrySet()) {
                String name = handle.getValue();
                if (name != null && !name.isEmpty()) labels.put(handle.getKey(), "@" + name);
            }
        }
        return new Source() {
            @Override
            public Page fetch(long cursor) {
                return new Page(uids, null, labels, cursor, false);
            }

            @Override
            public void remove(String uid) throws Failure {
                unfollowOne(services, uid, secUids.get(uid));
            }
        };
    }

    /**
     * Unfollows one account with the form TikTok's own Unfollow posts: the account by its secure
     * id when there is one (its plain id otherwise), type 0, and no channel or city.
     */
    static void unfollowOne(Services services, String uid, String secUid) throws Failure {
        // The form goes in by name: SettingsL10nTest reads a String parameter inside a call named
        // post, StartupMessage's, as text put on a view.
        Map<String, String> form = followForm(uid, secUid, "0");
        JSONObject body = answered(post(services.network(), FOLLOW, form));
        // The answer carries the follow as it stands now: still following means it didn't take.
        int now = body.optInt("follow_status", 0);
        if (now == 1 || now == 2) throw new Failure(End.REFUSED, "still following after unfollow");
    }

    /**
     * Follows one account with the same form as {@link #unfollowOne} with type 1, what TikTok's
     * own Follow posts (#413, #554). An answer that says the account still isn't followed is a
     * refusal; one that leaves the follow out counts as taken, as TikTok's status code says.
     */
    static void followOne(Services services, String uid, String secUid) throws Failure {
        Map<String, String> form = followForm(uid, secUid, "1");
        JSONObject body = answered(post(services.network(), FOLLOW, form));
        if (body.has("follow_status") && body.optInt("follow_status", 0) == 0) {
            throw new Failure(End.REFUSED, "not following after follow");
        }
    }

    /** The account by its secure id when there is one (its plain id otherwise), the type, and no channel or city. */
    private static Map<String, String> followForm(String uid, String secUid, String type) {
        Map<String, String> form = new LinkedHashMap<>();
        if (secUid == null || secUid.isEmpty()) {
            form.put("user_id", uid);
        } else {
            form.put("sec_user_id", secUid);
        }
        // 1 follows, 0 unfollows.
        form.put("type", type);
        form.put("channel_id", "-1");
        form.put("city", "");
        return form;
    }

    /** One page of the comment history from {@code offset}, newest first. */
    static Comments commentPage(Services services, long offset) throws Failure {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("offset", Long.toString(offset));
        query.put("count", Integer.toString(COMMENT_PAGE));
        // Newest first, as the history page opens.
        query.put("sort_type", "0");
        JSONObject body = answered(get(services.network(), COMMENT_HISTORY, query));
        List<Comment> comments = new ArrayList<>();
        JSONArray list = body.optJSONArray("comment_list");
        if (list != null) {
            for (int index = 0; index < list.length(); index++) {
                JSONObject entry = list.optJSONObject(index);
                if (entry == null) continue;
                String cid = entry.optString("cid", "");
                if (cid.isEmpty()) continue;
                String text = entry.optString("text", "");
                comments.add(new Comment(cid, text, postedSeconds(entry, cid),
                        text.trim().isEmpty() ? mediaOf(entry) : null));
            }
        }
        long next = body.has("offset") ? body.optLong("offset", offset) : offset + COMMENT_PAGE;
        return new Comments(comments, next, flag(body.opt("has_more")));
    }

    /** Whether the history's entry keys went to the log yet, once a run, for a report. */
    private static volatile boolean entryKeysLogged;

    /**
     * When a comment was posted, in seconds: the history entry's {@code create_time} when it has
     * one, at the top or in a nested {@code comment}, and otherwise the time in the comment's own
     * id. The 48.1.3 history leaves {@code create_time} out of its entries, so a date range left
     * every comment as having no date and removed none (#650).
     */
    static long postedSeconds(JSONObject entry, String cid) {
        long time = entry.optLong("create_time", 0L);
        JSONObject inner = entry.optJSONObject("comment");
        if (time <= 0 && inner != null) time = inner.optLong("create_time", 0L);
        if (time > 0) return time;
        if (!entryKeysLogged) {
            entryKeysLogged = true;
            // Key names only, never what's in them.
            List<String> keys = new ArrayList<>();
            for (Iterator<String> names = entry.keys(); names.hasNext(); ) keys.add(names.next());
            Logger.printInfo(() -> "Comment history entry has no create_time; keys " + keys);
        }
        return idSeconds(cid);
    }

    /** The earliest time an id is read as: 2014, before TikTok and musical.ly's ids carried one. */
    static final long EARLIEST_ID_SECONDS = 1_388_534_400L;

    /**
     * The time TikTok's ids carry in their top 32 bits, in seconds: the moment the comment, video
     * or account was made. 0 for an id that isn't a number or holds no believable time.
     */
    static long idSeconds(String id) {
        if (id == null || id.isEmpty() || id.length() > 19) return 0L;
        long value;
        try {
            value = Long.parseLong(id);
        } catch (NumberFormatException notNumber) {
            return 0L;
        }
        if (value <= 0) return 0L;
        long seconds = value >>> 32;
        long latest = System.currentTimeMillis() / 1000L + 86_400L;
        return seconds >= EARLIEST_ID_SECONDS && seconds <= latest ? seconds : 0L;
    }

    /**
     * Deletes one comment with the comment panel's request. A status code TikTok answers for the
     * comment itself, as it does for a comment on a video that's been deleted or made private
     * since, marks the refusal as about this comment only, so a run asks once more with
     * {@link #deleteCommentYouCantSee} and skips it if that's refused too (#557). A captcha or
     * verify check, a 401, 403 or 429, an answer that isn't JSON and the signed-out code still
     * stop the run.
     */
    static void deleteComment(Services services, String cid) throws Failure {
        deleteComment(services, cid, null);
    }

    /**
     * Deletes one comment the way TikTok's comment panel does when it's opened from the comment
     * history on a video you can't see anymore: a video made private since, or another account's
     * Story that has expired. Comment history opens those with {@code no_permission_in_ch=1}, and
     * the panel then adds {@link #NO_PERMISSION_SCENARIO}, which TikTok accepts where it refuses
     * the plain delete (48.0.2 {@code CommentDeleteVM.aa3}, #557).
     */
    static void deleteCommentYouCantSee(Services services, String cid) throws Failure {
        deleteComment(services, cid, NO_PERMISSION_SCENARIO);
    }

    /** The {@code scenario} the comment panel's Delete sends for a comment on a video you can't see. */
    static final String NO_PERMISSION_SCENARIO = "5";

    private static void deleteComment(Services services, String cid, String scenario) throws Failure {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("cid", cid);
        if (scenario != null) form.put("scenario", scenario);
        try {
            answered(post(services.network(), COMMENT_DELETE, form));
        } catch (Failure refused) {
            throw aboutThisItemOnly(refused) ? refused.forThisItemOnly() : refused;
        }
    }

    /**
     * Deletes one notification with the request TikTok's own delete sends: a POST with the
     * notification's id in the query and no form. A code TikTok answers for that notification
     * alone lets the run skip it, as a comment's does.
     */
    static void deleteNotice(Services services, String nid) throws Failure {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("notice_id", nid);
        try {
            answered(post(services.network(), NOTICE_DELETE, query, new HashMap<>()));
        } catch (Failure refused) {
            throw aboutThisItemOnly(refused) ? refused.forThisItemOnly() : refused;
        }
    }

    /** The status code TikTok answers a request with when nobody is signed in. */
    static final int SIGNED_OUT_STATUS = 8;

    /** Whether TikTok's refusal names a code about the comment or notification asked for, not the account. */
    static boolean aboutThisItemOnly(Failure refused) {
        return refused.end() == End.REFUSED && refused.code() != 0 && refused.code() != SIGNED_OUT_STATUS;
    }

    /** A GET through the general request service, with the app's usual query added. */
    private static Object get(Object network, String path, Map<String, String> query) throws Failure {
        // addCommonParam, maxLength (none), url, query, headers, extra info.
        return TikTokCalls.await(invoke(network, "doGet", true, -1, path, query, null, null));
    }

    /** A form POST through the general request service. */
    private static Object post(Object network, String path, Map<String, String> form) throws Failure {
        return post(network, path, new HashMap<>(), form);
    }

    /** A POST through the general request service with a query and a form. */
    private static Object post(Object network, String path, Map<String, String> query, Map<String, String> form)
            throws Failure {
        // maxLength (none), url, query, form fields, headers, extra info.
        return TikTokCalls.await(invoke(network, "doPost", -1, path, query, form, null, null));
    }

    private static Object invoke(Object service, String name, Object... arguments) throws Failure {
        Method method = null;
        for (Method candidate : service.getClass().getMethods()) {
            if (candidate.getName().equals(name) && candidate.getParameterTypes().length == arguments.length) {
                method = candidate;
                break;
            }
        }
        if (method == null) throw new Failure(End.UNSUPPORTED, "no " + name + " on " + service.getClass().getName());
        try {
            method.setAccessible(true);
            return method.invoke(service, arguments);
        } catch (InvocationTargetException thrown) {
            throw TikTokCalls.failureOf(thrown.getTargetException());
        } catch (IllegalAccessException | IllegalArgumentException wrongShape) {
            throw new Failure(End.UNSUPPORTED, "couldn't call " + name + ": " + wrongShape);
        }
    }

    /** A JSON answer whose status code is zero, or the refusal it says instead. */
    static JSONObject answered(Object body) throws Failure {
        JSONObject json;
        try {
            json = new JSONObject(String.valueOf(body));
        } catch (JSONException notJson) {
            throw new Failure(End.REFUSED, "the answer wasn't JSON");
        }
        int status = json.optInt("status_code", 0);
        if (status != 0) {
            throw new Failure(End.REFUSED, "status code " + status + " " + json.optString("status_msg", ""), status);
        }
        return json;
    }

    /** A history entry with no text: a sticker, a voice comment, or something else (a photo). */
    private static String mediaOf(JSONObject entry) {
        if (flag(entry.opt("has_sticker"))) return STICKER_LABEL;
        if (flag(entry.opt("has_audio"))) return VOICE_LABEL;
        return NO_TEXT_LABEL;
    }

    private static boolean flag(Object value) {
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).intValue() != 0;
        return value instanceof String && ("true".equals(value) || "1".equals(value));
    }

    static List<String> ids(List<?> items) {
        List<String> ids = new ArrayList<>();
        if (items == null) return ids;
        for (Object item : items) {
            String id = TikTokCalls.idOf(item);
            if (id != null) ids.add(id);
        }
        return ids;
    }

    /**
     * When each video was posted, by id. The liked and Favorites lists say nothing of when you
     * liked or saved a video, so a date range goes by this for them (#598). A video whose object
     * gives no time goes by the time in its id, as comments do (#650).
     */
    static Map<String, Long> videoTimes(List<?> items) {
        Map<String, Long> times = new HashMap<>();
        if (items == null) return times;
        for (Object item : items) {
            String id = TikTokCalls.idOf(item);
            if (id == null) continue;
            Object video = Reflect.property(item, "getAweme", "aweme");
            long time = seconds(Reflect.property(video != null ? video : item, "getCreateTime", "createTime"));
            if (time <= 0) time = idSeconds(id);
            if (time > 0) times.put(id, time);
        }
        return times;
    }

    /** Each video's caption by id, for the run's log (#650). Videos with none are left out. */
    static Map<String, String> captions(List<?> items) {
        Map<String, String> captions = new HashMap<>();
        if (items == null) return captions;
        for (Object item : items) {
            String id = TikTokCalls.idOf(item);
            if (id == null) continue;
            Object video = Reflect.property(item, "getAweme", "aweme");
            String caption = Reflect.string(video != null ? video : item, "getDesc", "desc");
            if (caption != null) captions.put(id, caption);
        }
        return captions;
    }

    /** Each video's creator handle by id, for an export of the list (#863). Videos with none are left out. */
    static Map<String, String> authors(List<?> items) {
        Map<String, String> authors = new HashMap<>();
        if (items == null) return authors;
        for (Object item : items) {
            String id = TikTokCalls.idOf(item);
            if (id == null) continue;
            Object video = Reflect.property(item, "getAweme", "aweme");
            Object author = Reflect.property(video != null ? video : item, "getAuthor", "author");
            String handle = Reflect.string(author, "getUniqueId", "uniqueId");
            if (handle != null) authors.put(id, handle);
        }
        return authors;
    }

    /**
     * When you reposted each video, by id. The list's {@code upvoteLists} hold each video's
     * reposts with the time each was made, which is what the Reposts tab reads, and yours is the
     * one by your account; the latest when there's more than one. A video with none of yours
     * there has no time.
     */
    static Map<String, Long> repostTimes(Object body, String uid) {
        Map<String, Long> times = new HashMap<>();
        Object lists = Reflect.readField(body, "upvoteLists");
        if (!(lists instanceof List)) return times;
        for (Object list : (List<?>) lists) {
            String id = Reflect.string(list, "getItemId", "itemId");
            Object upvotes = Reflect.property(list, "getUpvotes", "upvotes");
            if (id == null || !(upvotes instanceof List)) continue;
            for (Object upvote : (List<?>) upvotes) {
                Object user = Reflect.property(upvote, "getUser", "user");
                if (user == null || !uid.equals(Reflect.string(user, "getUid", "uid"))) continue;
                long time = seconds(Reflect.property(upvote, "getCreateTime", "createTime"));
                Long known = times.get(id);
                if (time > 0 && (known == null || time > known)) times.put(id, time);
            }
        }
        return times;
    }

    private static long seconds(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }
}
