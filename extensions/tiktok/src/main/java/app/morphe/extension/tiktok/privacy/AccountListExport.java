/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.privacy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.comment.AccountCountry;
import app.morphe.extension.tiktok.comment.CommentExport;
import app.morphe.extension.tiktok.privacy.CleanupRunner.End;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Failure;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Page;
import app.morphe.extension.tiktok.privacy.CleanupRunner.Source;
import app.morphe.extension.tiktok.profile.FollowLists;

/**
 * Reads the lists the Privacy page's removals work through, for a copy to keep (#863): reposts,
 * likes, Favorites and comments through the same sources the removals read, who you follow
 * through the follow list the unfollow check reads, and the accounts you've blocked through the
 * list TikTok's own Blocked accounts page reads ({@link #BLOCK_LIST}). Nothing is removed or
 * changed: only list pages are read, one at a time with a pause between them, and only while
 * TikTok is on screen, since its network layer drops requests once the app has been in the
 * background a while.
 *
 * <p>Each list becomes one CSV file with a header row, in the same RFC 4180 form and with the same
 * spreadsheet formula guard as the comment export.</p>
 */
public final class AccountListExport {
    /** The lists an export can read, in the order the picker shows them. */
    public enum AccountList { REPOSTS, LIKES, FAVORITES, COMMENTS, FOLLOWING, BLOCKED }

    /** What TikTok's Blocked accounts page reads its list with (48.4.2 BlackListModel, BlackList). */
    static final String BLOCK_LIST = "/aweme/v1/user/block/list/";
    /** Accounts asked for a page, what the Blocked accounts page asks for. */
    static final int BLOCK_PAGE = 10;
    /** Shortest pause between two pages of a list, and the most picked afresh on top of it. */
    static final long PAGE_GAP_MS = 1_000L;
    static final long JITTER_MS = 1_000L;
    /** How often a read waiting for TikTok to be on screen looks again. */
    static final long AWAY_CHECK_MS = 1_000L;
    /** Pages in a row of the block list that bring nobody new before the read calls it done. */
    static final int BLOCK_STALE_PAGES = 3;
    /** At most this many items a list, so a runaway list can't fill the memory. */
    public static final int MAX_ROWS = 100_000;

    /** One item of a list. Accounts have a handle and a nickname, videos and comments a time and a text. */
    public static final class Row {
        final String id;
        /** A video's creator, or the account itself, as a handle without the @. */
        final String handle;
        final String nickname;
        /** A video's caption or a comment's text. */
        final String text;
        /** When it was made, posted or reposted, in seconds, or 0 when the list didn't say. */
        final long seconds;

        Row(String id, String handle, String nickname, String text, long seconds) {
            this.id = id == null ? "" : id;
            this.handle = handle == null ? "" : handle;
            this.nickname = nickname == null ? "" : nickname;
            this.text = text == null ? "" : text;
            this.seconds = seconds;
        }
    }

    /** What reading one list gave: its rows, how it ended and whether {@link #MAX_ROWS} cut it short. */
    public static final class Result {
        public final AccountList list;
        public final List<Row> rows;
        public final End end;
        public final boolean capped;

        Result(AccountList list, List<Row> rows, End end, boolean capped) {
            this.list = list;
            this.rows = Collections.unmodifiableList(rows);
            this.end = end;
            this.capped = capped;
        }
    }

    /** Hears the running count after each page, on the reading thread. */
    public interface Progress {
        void read(int count);
    }

    /** One GET for the block list. The tests answer with canned pages. */
    interface Pages {
        String get(String path, Map<String, String> query) throws Exception;
    }

    static volatile Pages pagesForTests;
    /** A pause for the tests, which can't wait a second a page. Negative for the real one. */
    static volatile long gapForTests = -1;

    private static final Random RANDOM = new Random();

    private AccountListExport() {
    }

    /** Reads {@code list} for the account signed in now, on the caller's thread, until it ends or {@code stopped}. */
    public static Result read(AccountList list, AtomicBoolean stopped, Progress progress) {
        switch (list) {
            case FOLLOWING:
                return following(stopped, progress);
            case BLOCKED:
                Pages pages = pagesForTests;
                return blocked(stopped, progress, pages != null ? pages : AccountCountry::fetch);
            default:
                Source source;
                try {
                    source = AccountCleanupSources.sourceFor(kindOf(list), AccountCleanup.services());
                } catch (Failure failure) {
                    Logger.printInfo(() -> "Account list " + list + " not read: " + failure.getMessage());
                    return new Result(list, new ArrayList<>(), failure.end(), false);
                }
                return walk(list, source, stopped, progress);
        }
    }

    private static AccountCleanupSources.Kind kindOf(AccountList list) {
        switch (list) {
            case REPOSTS:
                return AccountCleanupSources.Kind.REPOSTS;
            case LIKES:
                return AccountCleanupSources.Kind.LIKES;
            case COMMENTS:
                return AccountCleanupSources.Kind.COMMENTS;
            default:
                return AccountCleanupSources.Kind.FAVORITES;
        }
    }

    /**
     * Pages through a removal's source without removing anything: each page is read once, from
     * where the last one said the next starts, until the list says there's no more, stops moving
     * or keeps bringing back what it already gave.
     */
    static Result walk(AccountList list, Source source, AtomicBoolean stopped, Progress progress) {
        List<Row> rows = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        long cursor = 0;
        boolean first = true;
        int stale = 0;
        try {
            while (true) {
                if (!first && !pause(stopped)) return new Result(list, rows, End.STOPPED, false);
                first = false;
                Page page = source.fetch(cursor);
                boolean fresh = false;
                for (String id : page.ids) {
                    if (id == null || id.isEmpty() || !seen.add(id)) continue;
                    fresh = true;
                    rows.add(new Row(id, page.authors.get(id), null, page.labels.get(id), page.timeOf(id)));
                    if (rows.size() >= MAX_ROWS) {
                        if (progress != null) progress.read(rows.size());
                        return new Result(list, rows, End.DONE, true);
                    }
                }
                if (progress != null) progress.read(rows.size());
                stale = fresh ? 0 : stale + 1;
                if (!page.more || page.next == cursor || stale >= CleanupRunner.STALE_PAGES) {
                    return new Result(list, rows, End.DONE, false);
                }
                cursor = page.next;
            }
        } catch (Failure failure) {
            int read = rows.size();
            Logger.printInfo(() -> "Account list " + list + " stopped after " + read + ": " + failure.getMessage());
            return new Result(list, rows, stopped.get() ? End.STOPPED : failure.end(), false);
        } catch (RuntimeException unexpected) {
            Logger.printException(() -> "Account list " + list + " stopped on an error", unexpected);
            return new Result(list, rows, stopped.get() ? End.STOPPED : End.UNSUPPORTED, false);
        }
    }

    /** Everyone you follow, through the follow list the unfollow check reads, at its own pace. */
    private static Result following(AtomicBoolean stopped, Progress progress) {
        FollowLists.Result read = FollowLists.read(FollowLists.Kind.FOLLOWING, stopped,
                count -> {
                    if (progress != null) progress.read(count);
                });
        List<Row> rows = new ArrayList<>();
        for (FollowLists.Account account : read.accounts) {
            rows.add(new Row(account.uid(), account.handle(), account.nickname(), null, 0L));
        }
        switch (read.end) {
            case DONE:
                return new Result(AccountList.FOLLOWING, rows, End.DONE, false);
            case CAPPED:
                return new Result(AccountList.FOLLOWING, rows, End.DONE, true);
            case FAILED:
                return new Result(AccountList.FOLLOWING, rows, End.REFUSED, false);
            default:
                return new Result(AccountList.FOLLOWING, rows, End.STOPPED, false);
        }
    }

    /** One page of the block list: its accounts, where the next page starts and whether there is one. */
    static final class BlockedPage {
        final List<Row> accounts;
        final long next;
        final boolean more;

        BlockedPage(List<Row> accounts, long next, boolean more) {
            this.accounts = accounts;
            this.next = next;
            this.more = more;
        }
    }

    /**
     * The accounts you've blocked, read the way the Blocked accounts page reads them: {@code index}
     * and {@code count} in the query, and the next page from the {@code index} the answer gives.
     */
    static Result blocked(AtomicBoolean stopped, Progress progress, Pages pages) {
        List<Row> rows = new ArrayList<>();
        String owner = SignedInUser.id();
        if (owner == null) return new Result(AccountList.BLOCKED, rows, End.STOPPED, false);
        Set<String> seen = new HashSet<>();
        long index = 0;
        boolean first = true;
        int stale = 0;
        while (true) {
            if (!first && !pause(stopped)) return new Result(AccountList.BLOCKED, rows, End.STOPPED, false);
            first = false;
            if (stopped.get() || !owner.equals(SignedInUser.id())) {
                return new Result(AccountList.BLOCKED, rows, End.STOPPED, false);
            }
            Map<String, String> query = new LinkedHashMap<>();
            query.put("index", Long.toString(index));
            query.put("count", Integer.toString(BLOCK_PAGE));
            BlockedPage page;
            try {
                String json = pages.get(BLOCK_LIST, query);
                if (json == null) throw new JSONException("no reply");
                page = parseBlocked(json, index);
            } catch (Exception failure) {
                int read = rows.size();
                Logger.printException(() -> "Block list stopped after " + read, failure);
                return new Result(AccountList.BLOCKED, rows, stopped.get() ? End.STOPPED : End.REFUSED, false);
            }
            boolean fresh = false;
            for (Row account : page.accounts) {
                if (!seen.add(account.id)) continue;
                fresh = true;
                rows.add(account);
                if (rows.size() >= MAX_ROWS) {
                    if (progress != null) progress.read(rows.size());
                    return new Result(AccountList.BLOCKED, rows, End.DONE, true);
                }
            }
            if (progress != null) progress.read(rows.size());
            stale = fresh ? 0 : stale + 1;
            if (!page.more || stale >= BLOCK_STALE_PAGES) return new Result(AccountList.BLOCKED, rows, End.DONE, false);
            index = page.next;
        }
    }

    /**
     * Reads one answer of the block list. An error status, or an answer without the list, throws:
     * an empty list the answer does carry is a page with nobody on it. An answer whose
     * {@code index} doesn't move past the one asked for goes on past the accounts it gave.
     */
    static BlockedPage parseBlocked(String json, long index) throws JSONException {
        JSONObject root = new JSONObject(json);
        int status = root.optInt("status_code", 0);
        if (status != 0) throw new JSONException("status " + status);
        if (!root.has("block_list")) throw new JSONException("no block_list in the reply");
        JSONArray list = root.isNull("block_list") ? null : root.optJSONArray("block_list");
        if (list == null && !root.isNull("block_list")) throw new JSONException("block_list isn't a list");
        List<Row> accounts = new ArrayList<>();
        int given = list == null ? 0 : list.length();
        for (int at = 0; at < given; at++) {
            JSONObject user = list.optJSONObject(at);
            if (user == null) continue;
            String uid = user.isNull("uid") ? "" : user.optString("uid", "");
            if (uid.isEmpty() || "0".equals(uid) || "null".equals(uid)) continue;
            accounts.add(new Row(uid, user.optString("unique_id", ""), user.optString("nickname", ""), null, 0L));
        }
        long next = root.optLong("index", -1L);
        if (next <= index) next = index + given;
        return new BlockedPage(accounts, next, flag(root.opt("has_more")));
    }

    private static boolean flag(Object value) {
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).intValue() != 0;
        return "true".equals(value) || "1".equals(value);
    }

    /**
     * Waits between two pages, then for as long as TikTok isn't on screen. False when Stop came
     * during the wait.
     */
    private static boolean pause(AtomicBoolean stopped) {
        long gap = gapForTests >= 0 ? gapForTests : PAGE_GAP_MS + (long) (RANDOM.nextDouble() * JITTER_MS);
        if (!sleep(stopped, gap)) return false;
        if (gapForTests >= 0) return !stopped.get();
        while (!stopped.get() && !AccountCleanup.onScreen()) {
            if (!sleep(stopped, AWAY_CHECK_MS)) return false;
        }
        return !stopped.get();
    }

    private static boolean sleep(AtomicBoolean stopped, long ms) {
        long until = System.currentTimeMillis() + ms;
        while (!stopped.get()) {
            long left = until - System.currentTimeMillis();
            if (left <= 0) return true;
            try {
                // Short steps, so Stop ends a wait within a moment.
                Thread.sleep(Math.min(left, 100L));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    // ---- the file -----------------------------------------------------------------------

    /** The header row of {@code list}'s file. */
    static String[] columns(AccountList list) {
        switch (list) {
            case REPOSTS:
                return new String[]{"link", "video_id", "author_username", "reposted_at", "caption"};
            case LIKES:
            case FAVORITES:
                return new String[]{"link", "video_id", "author_username", "posted_at", "caption"};
            case COMMENTS:
                return new String[]{"comment_id", "posted_at", "text"};
            default:
                // The same first columns as the follow list export, so the creator import reads both.
                return new String[]{"username", "nickname", "profile_url", "user_id"};
        }
    }

    /**
     * The file's text: a byte order mark so a spreadsheet reads emoji and other scripts as UTF-8,
     * the header row, then one row per item, CRLF between records (RFC 4180).
     */
    public static String csv(AccountList list, List<Row> rows) {
        StringBuilder out = new StringBuilder();
        out.append((char) 0xFEFF);
        String[] columns = columns(list);
        for (int index = 0; index < columns.length; index++) {
            if (index > 0) out.append(',');
            out.append(columns[index]);
        }
        out.append("\r\n");
        for (Row row : rows) {
            switch (list) {
                case COMMENTS:
                    CommentExport.appendField(out, row.id).append(',');
                    CommentExport.appendField(out, iso(row.seconds)).append(',');
                    CommentExport.appendField(out, row.text);
                    break;
                case FOLLOWING:
                case BLOCKED:
                    CommentExport.appendField(out, row.handle).append(',');
                    CommentExport.appendField(out, row.nickname).append(',');
                    CommentExport.appendField(out, FollowLists.profileUrl(row.handle)).append(',');
                    CommentExport.appendField(out, row.id);
                    break;
                default:
                    CommentExport.appendField(out, videoLink(row.handle, row.id)).append(',');
                    CommentExport.appendField(out, row.id).append(',');
                    CommentExport.appendField(out, row.handle).append(',');
                    CommentExport.appendField(out, iso(row.seconds)).append(',');
                    CommentExport.appendField(out, row.text);
                    break;
            }
            out.append("\r\n");
        }
        return out.toString();
    }

    /**
     * A video's web link on its creator's profile, or nothing when the list didn't name the
     * creator: the video_id column still has it then.
     */
    static String videoLink(String handle, String id) {
        if (id == null || id.isEmpty() || handle == null || handle.isEmpty()) return "";
        return FollowLists.profileUrl(handle) + "/video/" + id;
    }

    /** A time as the comment export writes it, ISO 8601 in UTC, or nothing when the list gave none. */
    static String iso(long seconds) {
        if (seconds <= 0) return "";
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(seconds * 1000L));
    }

    /** tiktok-<list>-<handle>-<time>.csv, so two accounts' lists can't be mixed up. */
    public static String fileName(AccountList list, String handle, String stamp) {
        String who = handle == null ? "" : handle.replaceAll("[^A-Za-z0-9._-]", "");
        return "tiktok-" + list.name().toLowerCase(Locale.ROOT)
                + (who.isEmpty() ? "" : "-" + who.toLowerCase(Locale.ROOT))
                + "-" + stamp + ".csv";
    }
}
