/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.profile;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.comment.AccountCountry;
import app.morphe.extension.tiktok.comment.CommentExport;

/**
 * Your followers, or the accounts you follow, read page by page through TikTok's own client (so
 * every request is signed the way the app's follower and following lists sign theirs) and
 * written out as a CSV, JSON or plain text file.
 *
 * <p>The pages are asked for one after another with a pause between them, about as fast as a
 * person scrolls the list, and the run stops at {@link #MAX_ROWS}. Each page says whether there
 * is another and where it starts: older replies by time ({@code min_time}), newer ones by a page
 * token as well. Both are followed, and a page that brings nobody new ends the run, so a reply
 * that keeps pointing at the same page can't loop.</p>
 */
public final class FollowLists {
    static final String FOLLOWERS_PATH = "/aweme/v1/user/follower/list/";
    static final String FOLLOWING_PATH = "/aweme/v1/user/following/list/";
    /** Accounts asked for a page, what TikTok's own lists ask for. */
    static final int PAGE = 20;
    /** At most this many accounts a run: 500 pages, about ten minutes of reading. */
    public static final int MAX_ROWS = 10_000;
    static final long PAGE_GAP_MS = 1000;

    static final String[] COLUMNS = {
            "username", "nickname", "profile_url", "user_id", "sec_uid", "you_follow", "follows_you"
    };

    public enum Kind { FOLLOWERS, FOLLOWING }

    /** The kind of file a list is saved as. */
    public enum Format {
        CSV("csv", "text/csv"),
        JSON("json", "application/json"),
        TEXT("txt", "text/plain");

        public final String extension;
        public final String mimeType;

        Format(String extension, String mimeType) {
            this.extension = extension;
            this.mimeType = mimeType;
        }

        /**
         * The file's text. Only the CSV opens with a byte order mark: Excel needs it to read the
         * names as UTF-8, and a JSON reader refuses a file that starts with one.
         */
        public String file(List<Account> accounts) {
            switch (this) {
                case JSON:
                    return toJson(accounts);
                case TEXT:
                    return toText(accounts);
                default:
                    return (char) 0xFEFF + toCsv(accounts);
            }
        }
    }

    /** How a read ended. */
    public enum End {
        /** The list's last page was read. */
        DONE,
        /** Stop was tapped, or the account changed, before the last page. */
        STOPPED,
        /** The list ran past {@link #MAX_ROWS}. */
        CAPPED,
        /** TikTok's reply was an error or couldn't be read. */
        FAILED,
        /** Nobody is signed in. */
        SIGNED_OUT
    }

    /** One request. The tests answer with canned pages. */
    interface Source {
        String get(String path, Map<String, String> query) throws Exception;
    }

    /** Hears the running count after each page. */
    public interface Progress {
        void read(int count);

        /**
         * As {@link #read}, with TikTok's own count of the whole list when a reply has given one
         * (#663), or -1 until then.
         */
        default void readOf(int count, int total) {
            read(count);
        }
    }

    /** Hears the newly seen accounts from each page as it arrives. */
    public interface PageListener {
        void onPage(List<Account> pageAccounts);
    }

    static volatile Source sourceForTests;
    static volatile long gapForTests = -1;

    /** One account as a follow list sends it. */
    public static final class Account {
        final String uid;
        final String handle;
        final String nickname;
        final String secUid;
        /** Yours towards them: 0 none, 1 following, 2 mutual. */
        final int followStatus;
        /** Theirs towards you: 1 when they follow you. */
        final int followerStatus;
        /** TikTok explicitly marked the returned profile inactive or unavailable. */
        final boolean restricted;

        Account(String uid, String handle, String nickname, String secUid, int followStatus, int followerStatus) {
            this(uid, handle, nickname, secUid, followStatus, followerStatus, false);
        }

        Account(String uid, String handle, String nickname, String secUid, int followStatus, int followerStatus,
                boolean restricted) {
            this.restricted = restricted;
            this.uid = uid;
            this.handle = handle;
            this.nickname = nickname;
            this.secUid = secUid;
            this.followStatus = followStatus;
            this.followerStatus = followerStatus;
        }

        public String uid() {
            return uid;
        }

        public String handle() {
            return handle;
        }

        public String nickname() {
            return nickname;
        }

        public boolean matches(String query) {
            String term = query.trim().toLowerCase(Locale.ROOT);
            if (term.startsWith("@")) return handle.toLowerCase(Locale.ROOT).contains(term.substring(1));
            return term.isEmpty() || handle.toLowerCase(Locale.ROOT).contains(term)
                    || nickname.toLowerCase(Locale.ROOT).contains(term);
        }

        public String secUid() {
            return secUid;
        }

        public boolean isMutual() {
            return followStatus == FollowStatus.MUTUAL || (youFollow() && followsYou());
        }

        boolean youFollow() {
            return followStatus == FollowStatus.FOLLOWING || followStatus == FollowStatus.MUTUAL;
        }

        boolean followsYou() {
            return followerStatus == FollowStatus.FOLLOWING || followStatus == FollowStatus.MUTUAL;
        }
    }

    /** One reply: its accounts and where the next page starts. */
    static final class Page {
        final List<Account> accounts;
        final boolean more;
        final long minTime;
        @Nullable final String pageToken;
        final int offset;
        /** TikTok's own count of the whole list ({@code total}), or -1 when the reply gave none. */
        final int total;

        Page(List<Account> accounts, boolean more, long minTime, @Nullable String pageToken) {
            this(accounts, more, minTime, pageToken, -1);
        }

        Page(List<Account> accounts, boolean more, long minTime, @Nullable String pageToken, int total) {
            this(accounts, more, minTime, pageToken, total, -1);
        }

        Page(List<Account> accounts, boolean more, long minTime, @Nullable String pageToken, int total, int offset) {
            this.accounts = accounts;
            this.more = more;
            this.minTime = minTime;
            this.pageToken = pageToken;
            this.total = total;
            this.offset = offset;
        }
    }

    /** What a run read and how it ended. */
    public static final class Result {
        public final List<Account> accounts;
        public final End end;
        /**
         * TikTok's own count of the whole list, from the last reply that gave one, or -1 when none
         * did (#663). It can be more than {@link #accounts} holds: TikTok counts accounts that are
         * banned, deactivated or hidden from you and leaves them out of the pages.
         */
        public final int total;

        Result(List<Account> accounts, End end) {
            this(accounts, end, -1);
        }

        Result(List<Account> accounts, End end, int total) {
            this.accounts = accounts;
            this.end = end;
            this.total = total;
        }
    }

    private FollowLists() {
    }

    static String pathOf(Kind kind) {
        return kind == Kind.FOLLOWERS ? FOLLOWERS_PATH : FOLLOWING_PATH;
    }

    /**
     * Reads one reply. A reply with an error status, or without the list, throws: an empty list
     * the reply does carry is a page with nobody on it.
     */
    static Page parse(String json, Kind kind) throws JSONException {
        JSONObject root = new JSONObject(json);
        int status = root.optInt("status_code", 0);
        if (status != 0) throw new JSONException("status " + status);
        JSONArray list = null;
        boolean found = false;
        for (String key : kind == Kind.FOLLOWERS
                ? new String[] {"followers", "users", "user_list"}
                : new String[] {"followings", "following", "users", "user_list"}) {
            if (!root.has(key)) continue;
            found = true;
            if (!root.isNull(key)) {
                list = root.optJSONArray(key);
                if (list == null) throw new JSONException(key + " isn't a list");
            }
            break;
        }
        if (!found) throw new JSONException("no list in the reply");
        List<Account> accounts = new ArrayList<>();
        if (list != null) {
            for (int index = 0; index < list.length(); index++) {
                JSONObject user = list.optJSONObject(index);
                if (user == null) continue;
                // The User model's flags, not a guess from a missing name, private profile or block.
                boolean restricted = flag(user.opt("user_canceled")) || flag(user.opt("user_inactive"))
                        || flag(user.opt("is_geo_blocked_profile")) || flag(user.opt("show_user_ban_dialog"));
                String uid = user.isNull("uid") ? "" : user.optString("uid", "");
                if (restricted && (uid.isEmpty() || "0".equals(uid) || "null".equals(uid))) {
                    uid = user.optString("user_id", "");
                }
                if (uid.isEmpty() || "0".equals(uid) || "null".equals(uid)) continue;
                if (restricted && !uid.matches("[1-9][0-9]{0,19}")) continue;
                accounts.add(new Account(uid, user.optString("unique_id", ""), user.optString("nickname", ""),
                        user.optString("sec_uid", ""), user.optInt("follow_status", 0),
                        user.optInt("follower_status", 0), restricted));
            }
        }
        String token = root.optString("next_page_token", "");
        int total = root.optInt("total", -1);
        return new Page(accounts, flag(root.opt("has_more")), root.optLong("min_time", 0),
                token.isEmpty() ? null : token, total > 0 ? total : -1, root.optInt("offset", -1));
    }

    private static boolean flag(Object value) {
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).intValue() != 0;
        return "true".equals(value) || "1".equals(value);
    }

    /** The signed-in account's list, read through TikTok's client. */
    public static Result read(Kind kind, AtomicBoolean stopped, Progress progress) {
        return read(kind, stopped, progress, null);
    }

    /** The signed-in account's list, also delivering each page's new accounts as they arrive. */
    public static Result read(Kind kind, AtomicBoolean stopped, @Nullable Progress progress,
            @Nullable PageListener onPage) {
        String uid = SignedInUser.id();
        if (uid == null) return new Result(Collections.emptyList(), End.SIGNED_OUT);
        Result result = readOwn(kind, uid, stopped, progress, onPage);
        FollowHistory.readEnded(kind, uid, result);
        return result;
    }

    /** A temporary list for local searches. No query leaves the dialog and no history is written. */
    public static Result readFollowersForSearch(String owner, AtomicBoolean stopped, PageListener onPage) {
        return readOwn(Kind.FOLLOWERS, owner, stopped, null, onPage);
    }

    private static Result readOwn(Kind kind, String uid, AtomicBoolean stopped, @Nullable Progress progress,
            @Nullable PageListener onPage) {
        if (!uid.equals(SignedInUser.id())) return new Result(Collections.emptyList(), End.STOPPED);
        String secUid = SignedInUser.secId();
        Source forTests = sourceForTests;
        long gap = gapForTests >= 0 ? gapForTests : PAGE_GAP_MS;
        return read(kind, uid, secUid, forTests != null ? forTests : AccountCountry::fetch, gap, stopped,
                progress, onPage);
    }

    static Result read(Kind kind, String uid, @Nullable String secUid, Source source, long gap,
            AtomicBoolean stopped, @Nullable Progress progress) {
        return read(kind, uid, secUid, source, gap, stopped, progress, null);
    }

    static Result read(Kind kind, String uid, @Nullable String secUid, Source source, long gap,
            AtomicBoolean stopped, @Nullable Progress progress, @Nullable PageListener onPage) {
        List<Account> accounts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        long maxTime = System.currentTimeMillis() / 1000L;
        String token = null;
        int offset = 0;
        boolean first = true;
        int idle = 0;
        int total = -1;
        while (true) {
            if (stopped.get() || !uid.equals(SignedInUser.id())) return new Result(accounts, End.STOPPED, total);
            if (!first && gap > 0) {
                try {
                    Thread.sleep(gap);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return new Result(accounts, End.STOPPED, total);
                }
                if (stopped.get() || !uid.equals(SignedInUser.id())) return new Result(accounts, End.STOPPED, total);
            }
            Map<String, String> query = new LinkedHashMap<>();
            query.put("user_id", uid);
            if (secUid != null && !secUid.isEmpty()) query.put("sec_user_id", secUid);
            query.put("count", String.valueOf(PAGE));
            query.put("max_time", String.valueOf(maxTime));
            query.put("offset", String.valueOf(offset));
            query.put("source_type", "1");
            query.put("address_book_access", "2");
            if (token != null) query.put("page_token", token);
            Page page;
            try {
                String json = source.get(pathOf(kind), query);
                if (stopped.get() || !uid.equals(SignedInUser.id())) return new Result(accounts, End.STOPPED, total);
                if (json == null) throw new JSONException("no reply");
                if (first) logShape(kind, json);
                page = parse(json, kind);
            } catch (Exception failure) {
                int read = accounts.size();
                Logger.printException(() -> "Follow list " + kind + " stopped after " + read, failure);
                return new Result(accounts, End.FAILED, total);
            }
            first = false;
            if (page.total > 0) total = page.total;
            int before = accounts.size();
            List<Account> fresh = onPage != null ? new ArrayList<>(page.accounts.size()) : null;
            for (Account account : page.accounts) {
                if (!seen.add(account.uid)) continue;
                if (accounts.size() >= MAX_ROWS) {
                    if (fresh != null && !fresh.isEmpty()) onPage.onPage(fresh);
                    return new Result(accounts, End.CAPPED, total);
                }
                accounts.add(account);
                if (fresh != null) fresh.add(account);
            }
            if (fresh != null && !fresh.isEmpty()) onPage.onPage(fresh);
            if (progress != null) progress.readOf(accounts.size(), total);
            if (stopped.get() || !uid.equals(SignedInUser.id())) return new Result(accounts, End.STOPPED, total);
            if (!page.more) return new Result(accounts, End.DONE, total);
            long nextTime = page.minTime > 0 ? page.minTime : maxTime;
            // TikTok's offset can include rows it omitted or sent twice. Older replies only gave a time.
            int nextOffset = page.offset >= 0 ? page.offset : offset + (accounts.size() - before);
            boolean moved = nextTime != maxTime || nextOffset != offset || !java.util.Objects.equals(page.pageToken, token);
            // A page of nobody new ends the run when it points back at itself, or the third
            // time in a row: TikTok leaves out accounts it hides, so one empty page can be real.
            idle = accounts.size() == before ? idle + 1 : 0;
            // has_more is still set. Neither follow history nor the unfollow check can treat
            // accounts missing from this partial read as gone.
            if (idle > 0 && (!moved || idle >= 3)) return new Result(accounts, End.FAILED, total);
            maxTime = nextTime;
            offset = nextOffset;
            token = page.pageToken;
        }
    }

    /** Who the check found that doesn't follow you back, and how the check ended. */
    public static final class NotFollowingBack {
        /** Each account's id with its secure id (empty when the list had none), in following-list order. */
        public final Map<String, String> accounts;
        /** DONE when both lists were read far enough to trust, otherwise why the check stopped. */
        public final End end;
        /** Each account's handle by id, for the unfollow run's log; empty when the list gave none. */
        public final Map<String, String> handles;
        /**
         * How many accounts your profile shows you follow, or the list's total when the profile
         * count is missing. -1 when neither is known (#663).
         */
        public final int counted;
        /** How many accounts the following list actually gave, or -1 when it wasn't read through. */
        public final int listed;
        /** The following list ran past {@link #MAX_ROWS}, so only its first accounts were checked. */
        public final boolean capped;
        /** Only these returned IDs require a separate opt-in before they can be picked. */
        public final Set<String> restricted;
        /** Your profile's follower count and the full list size, or -1 for unknown. */
        public final int followersCounted;
        public final int followersListed;

        public NotFollowingBack(Map<String, String> accounts, End end) {
            this(accounts, end, Collections.emptyMap());
        }

        public NotFollowingBack(Map<String, String> accounts, End end, Map<String, String> handles) {
            this(accounts, end, handles, -1, -1, false);
        }

        public NotFollowingBack(Map<String, String> accounts, End end, Map<String, String> handles,
                int counted, int listed, boolean capped) {
            this(accounts, end, handles, counted, listed, capped, Collections.emptySet(), -1, -1);
        }

        public NotFollowingBack(Map<String, String> accounts, End end, Map<String, String> handles,
                int counted, int listed, boolean capped, Set<String> restricted, int followersCounted, int followersListed) {
            this.restricted = Collections.unmodifiableSet(restricted);
            this.followersCounted = followersCounted;
            this.followersListed = followersListed;
            this.accounts = Collections.unmodifiableMap(accounts);
            this.end = end;
            this.handles = Collections.unmodifiableMap(handles);
            this.counted = counted;
            this.listed = listed;
            this.capped = capped;
        }

        /**
         * How many accounts TikTok counts that its list never gave, so the check never saw them:
         * banned, deactivated or hidden ones. 0 when the numbers aren't known, when the list was
         * cut at the cap (the rest were simply not read), or when the list gave as many or more.
         */
        public int unlisted() {
            return end != End.DONE || capped || listed < 0 || counted <= listed ? 0 : counted - listed;
        }
    }

    /** Hears the count as the following list, then the followers list, is read. */
    public interface CheckProgress {
        void following(int count);

        void followers(int count);

        /** The following scan reached its last page. Only now is a discrepancy meaningful. */
        default void followingDone(int listed, int counted) {
        }

        /**
         * As {@link #following}, with TikTok's own count of the accounts you follow once a reply
         * has given it (#663), or -1 until then.
         */
        default void followingOf(int count, int total) {
            following(count);
        }
    }

    /**
     * Reads who you follow and then your followers, and keeps the accounts that don't follow you
     * back. The followers list is only read when the following list has someone to check.
     */
    public static NotFollowingBack notFollowingBack(AtomicBoolean stopped, CheckProgress progress) {
        // A page total can count only visible accounts. Use the same profile value throughout
        // this scan, including progress, even if that total is present (#663).
        int profile = SignedInUser.followingCount();
        Result following = read(Kind.FOLLOWING, stopped, followingProgress(profile, progress));
        if (following.end != End.DONE && following.end != End.CAPPED) {
            return new NotFollowingBack(new LinkedHashMap<>(), following.end);
        }
        int counted = profile > 0 ? profile : following.total;
        int listed = following.accounts.size();
        boolean capped = following.end == End.CAPPED;
        Logger.printInfo(() -> "Follow back check: TikTok counts " + counted + ", the list gave " + listed
                + (capped ? " (capped)" : ""));
        Map<String, String> candidates = notFollowingBack(following.accounts, Collections.emptyList());
        if (candidates.isEmpty()) {
            return new NotFollowingBack(candidates, End.DONE, Collections.emptyMap(), counted, listed, capped);
        }
        if (!capped) progress.followingDone(listed, counted);
        int followerCount = SignedInUser.followerCount();
        progress.followers(0);
        Result followers = read(Kind.FOLLOWERS, stopped, progress::followers);
        // An unread follower could spare someone on the following list, even at the cap.
        if (followers.end != End.DONE) return new NotFollowingBack(new LinkedHashMap<>(), followers.end);
        Map<String, String> found = notFollowingBack(following.accounts, followers.accounts);
        Map<String, String> handles = new HashMap<>();
        Set<String> restricted = new HashSet<>();
        for (Account account : following.accounts) {
            if (!found.containsKey(account.uid)) continue;
            if (account.handle != null && !account.handle.isEmpty()) handles.put(account.uid, account.handle);
            if (account.restricted) {
                restricted.add(account.uid);
                // The normal unfollow form sends user_id when the secure id is empty.
                found.put(account.uid, "");
            }
        }
        return new NotFollowingBack(found, End.DONE, handles, counted, listed, capped, restricted,
                followerCount, followers.accounts.size());
    }

    /**
     * Reads who you follow for "unfollow everyone except the ones you keep" (#839): every account
     * the list marks as followed, mutual ones included, in following-list order. Your followers
     * aren't read, since who follows you back doesn't matter here. Inactive or restricted accounts
     * are in it too, flagged, with an empty secure id so their unfollow sends the user id.
     */
    public static NotFollowingBack everyoneYouFollow(AtomicBoolean stopped, CheckProgress progress) {
        int profile = SignedInUser.followingCount();
        Result following = read(Kind.FOLLOWING, stopped, followingProgress(profile, progress));
        if (following.end != End.DONE && following.end != End.CAPPED) {
            return new NotFollowingBack(new LinkedHashMap<>(), following.end);
        }
        return everyoneIn(following, profile);
    }

    /** The followed accounts of a read following list, for {@link #everyoneYouFollow}. */
    static NotFollowingBack everyoneIn(Result following, int profile) {
        int counted = profile > 0 ? profile : following.total;
        int listed = following.accounts.size();
        boolean capped = following.end == End.CAPPED;
        Map<String, String> found = new LinkedHashMap<>();
        Map<String, String> handles = new HashMap<>();
        Set<String> restricted = new HashSet<>();
        for (Account account : following.accounts) {
            if (!account.youFollow() || found.containsKey(account.uid)) continue;
            found.put(account.uid, account.restricted ? "" : account.secUid);
            if (account.handle != null && !account.handle.isEmpty()) handles.put(account.uid, account.handle);
            if (account.restricted) restricted.add(account.uid);
        }
        Logger.printInfo(() -> "Following list for keep picks: TikTok counts " + counted + ", the list gave "
                + listed + (capped ? " (capped)" : "") + ", " + found.size() + " followed");
        return new NotFollowingBack(found, End.DONE, handles, counted, listed, capped, restricted, -1, -1);
    }

    /** Hands a following list read's count to a check, out of the profile's count once known. */
    private static Progress followingProgress(int profile, CheckProgress progress) {
        return new Progress() {
            @Override
            public void read(int count) {
                progress.following(count);
            }

            @Override
            public void readOf(int count, int total) {
                progress.followingOf(count, profile > 0 ? profile : total);
            }
        };
    }

    /**
     * The accounts on your following list that the list itself marks as followed and not
     * mutual, and that aren't on your followers list. The caller must finish the follower
     * scan before offering these accounts in the picker.
     */
    static Map<String, String> notFollowingBack(List<Account> following, List<Account> followers) {
        Set<String> fans = new HashSet<>();
        for (Account follower : followers) fans.add(follower.uid);
        Map<String, String> out = new LinkedHashMap<>();
        for (Account account : following) {
            if (account.followStatus != FollowStatus.FOLLOWING || account.followsYou()) continue;
            if (fans.contains(account.uid)) continue;
            out.put(account.uid, account.secUid);
        }
        return out;
    }

    /** The first reply's top-level names and paging fields, never its accounts, for a report. */
    private static void logShape(Kind kind, String json) {
        try {
            JSONObject root = new JSONObject(json);
            Set<String> keys = new TreeSet<>();
            for (Iterator<String> names = root.keys(); names.hasNext(); ) keys.add(names.next());
            Logger.printInfo(() -> "Follow list " + kind + " first reply: status=" + root.optInt("status_code", -1)
                    + " has_more=" + root.opt("has_more") + " min_time=" + (root.optLong("min_time", 0) > 0)
                    + " offset=" + root.opt("offset") + " total=" + root.opt("total")
                    + " page_token=" + root.has("next_page_token") + " keys=" + keys);
        } catch (JSONException unreadable) {
            Logger.printInfo(() -> "Follow list " + kind + " first reply isn't JSON");
        }
    }

    /** RFC 4180 rows, one an account, behind a header; the fields are quoted as the comment export quotes them. */
    public static String toCsv(List<Account> accounts) {
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < COLUMNS.length; index++) {
            if (index > 0) out.append(',');
            out.append(COLUMNS[index]);
        }
        out.append("\r\n");
        for (Account account : accounts) {
            CommentExport.appendField(out, account.handle).append(',');
            CommentExport.appendField(out, account.nickname).append(',');
            CommentExport.appendField(out, profileUrl(account)).append(',');
            CommentExport.appendField(out, account.uid).append(',');
            CommentExport.appendField(out, account.secUid).append(',');
            CommentExport.appendField(out, Boolean.toString(account.youFollow())).append(',');
            CommentExport.appendField(out, Boolean.toString(account.followsYou()));
            out.append("\r\n");
        }
        return out.toString();
    }

    /** A JSON array with one object an account, under the CSV's column names and in its order. */
    public static String toJson(List<Account> accounts) {
        StringBuilder out = new StringBuilder("[");
        boolean first = true;
        for (Account account : accounts) {
            out.append(first ? "\n  {" : ",\n  {");
            first = false;
            String[] text = {account.handle, account.nickname, profileUrl(account), account.uid, account.secUid};
            for (int column = 0; column < text.length; column++) {
                appendJsonString(out, COLUMNS[column]).append(": ");
                appendJsonString(out, text[column]).append(", ");
            }
            appendJsonString(out, COLUMNS[5]).append(": ").append(account.youFollow()).append(", ");
            appendJsonString(out, COLUMNS[6]).append(": ").append(account.followsYou()).append('}');
        }
        return out.append(first ? "]\n" : "\n]\n").toString();
    }

    /** One line an account: its @username, or its user id when TikTok sent no username. */
    public static String toText(List<Account> accounts) {
        StringBuilder out = new StringBuilder();
        for (Account account : accounts) {
            out.append(account.handle.isEmpty() ? account.uid : "@" + account.handle).append('\n');
        }
        return out.toString();
    }

    private static String profileUrl(Account account) {
        return profileUrl(account.handle);
    }

    /** The account's web address, or an empty string for an account with no username. */
    public static String profileUrl(String handle) {
        return handle == null || handle.isEmpty() ? "" : "https://www.tiktok.com/@" + handle;
    }

    /**
     * Written by hand so the keys keep their order and a profile link keeps its plain slashes,
     * which Android's own JSON writer escapes.
     */
    public static StringBuilder appendJsonString(StringBuilder out, String value) {
        out.append('"');
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            switch (c) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    // Control characters, and the two line separators some JSON readers stop on.
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) {
                        out.append('\\').append('u').append(String.format(Locale.ROOT, "%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        return out.append('"');
    }
}
