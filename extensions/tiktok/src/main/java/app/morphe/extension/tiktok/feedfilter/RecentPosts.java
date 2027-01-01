/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feedfilter;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import app.morphe.extension.tiktok.seen.LocalWatchHistory;
import app.morphe.extension.tiktok.settings.L10n;

import com.ss.android.ugc.aweme.feed.model.Aweme;

/**
 * The posts TikTok loaded most recently, and which rule hid each one that's gone. The word list
 * editors count a list being typed against them, and Recently hidden posts lists the hidden ones,
 * each of which opens once without its rule being changed.
 *
 * <p>Held in memory only, {@link #MAX_POSTS} at most, and gone when TikTok closes. Never saved,
 * logged or put in a report. Ads, LIVEs, stories and cards aren't posts to open again, so one a
 * rule took out isn't kept here, and neither are the reader's own posts, which no rule but their
 * own switch takes out.
 */
public final class RecentPosts {
    static final int MAX_POSTS = 200;
    private static final String SEARCH_REASON = "SuggestedSearchFilter";

    /** Reasons whose items have no video page to open. */
    private static final Set<String> NOT_POSTS = Set.of(
            "AdsFilter", "LiveFilter", "HiddenLiveHostFilter", "StoryFilter", "InsertedCardFilter");

    private static final class Post {
        final CreatorIdentity author;
        final String caption;
        final List<String> stickers;
        final List<String> searches;
        final boolean forYou;
        /** The rule that hid it, or null while it's in the feed. */
        @Nullable final String reason;
        final long at;
        /** Off once the reader clears the list, which leaves the count as it was. */
        boolean listed = true;

        Post(Aweme item, @Nullable String reason, boolean forYou, long at) {
            author = CreatorIdentity.of(item);
            String text = Reflect.string(item, "getDesc", "desc");
            caption = text == null ? "" : text;
            stickers = AdvancedFeedRules.stickerTexts(item);
            searches = AdvancedFeedRules.suggestedSearches(item);
            this.forYou = forYou;
            this.reason = reason;
            this.at = at;
        }
    }

    /** By post id, the oldest first. Its own lock, since lists arrive on several threads. */
    private static final Map<String, Post> POSTS = new LinkedHashMap<>();

    /** The list no rule looked at last, and its size then: TikTok reads one list many times over. */
    private static WeakReference<List<?>> lastList = new WeakReference<>(null);
    private static int lastSize;

    private static final AtomicInteger failures = new AtomicInteger();

    private RecentPosts() {
    }

    /**
     * One post of a list the feed rules went through: {@code reason} is the rule that hid it, or
     * null when it stayed. A post read again with the same answer costs one look in the map.
     */
    static void saw(@Nullable Aweme item, @Nullable String reason, boolean forYou) {
        if (item == null) return;
        try {
            String aid = item.getAid();
            if (aid == null || aid.isEmpty()) return;
            boolean gone = reason != null && NOT_POSTS.contains(reason);
            synchronized (POSTS) {
                if (gone) {
                    POSTS.remove(aid);
                    return;
                }
                Post known = POSTS.get(aid);
                if (known != null && (known.forYou || !forYou)
                        && (reason == null ? known.reason == null : reason.equals(known.reason))) return;
            }
            Post post = new Post(item, reason, forYou, System.currentTimeMillis());
            synchronized (POSTS) {
                POSTS.remove(aid);
                POSTS.put(aid, post);
                for (Iterator<String> oldest = POSTS.keySet().iterator(); POSTS.size() > MAX_POSTS; ) {
                    oldest.next();
                    oldest.remove();
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            // The rules have had their say already. Three lines, then quiet.
            if (failures.getAndIncrement() < 3) {
                Logger.printException(() -> "Could not note a loaded post", failure);
            }
        }
    }

    /** Every post of a list while no rule is on, once per list and size. */
    static void sawAll(List<?> list, FeedItemsFilter.AwemeExtractor extractor, boolean forYou) {
        synchronized (POSTS) {
            if (lastList.get() == list && lastSize == list.size()) return;
            lastList = new WeakReference<>(list);
            lastSize = list.size();
        }
        // A copy, since TikTok may add a page to the list meanwhile.
        for (Object container : list.toArray()) {
            if (container != null) saw(extractor.extract(container), null, forYou);
        }
    }

    /** How many posts matched, out of how many the list could have decided on. */
    static final class Count {
        final int matched;
        final int of;

        Count(int matched, int of) {
            this.matched = matched;
            this.of = of;
        }
    }

    /**
     * How many recent posts Blocked caption words would hide with {@code rules} on it. A post
     * another rule hid isn't counted: it's gone whatever this list says.
     */
    static Count hiddenBy(List<KeywordRules.Rule> rules, boolean stickersToo, boolean searchesToo) {
        int matched = 0;
        int of = 0;
        for (Post post : recent()) {
            if (post.reason != null && !post.reason.equals("KeywordFilter")
                    && !post.reason.equals("StickerTextFilter")
                    && !post.reason.equals(SEARCH_REASON)) continue;
            of++;
            boolean hides = KeywordRules.anyMatches(rules, post.caption);
            if (!hides && stickersToo) {
                for (String text : post.stickers) hides |= KeywordRules.anyMatches(rules, text);
            }
            if (!hides && searchesToo) {
                for (String text : post.searches) hides |= KeywordRules.anyMatches(rules, text);
            }
            if (hides) matched++;
        }
        return new Count(matched, of);
    }

    /** How many recent For You posts Only show videos with these words would keep with {@code rules}. */
    static Count keptBy(List<KeywordRules.Rule> rules) {
        int matched = 0;
        int of = 0;
        for (Post post : recent()) {
            if (!post.forYou || post.reason != null
                    && !post.reason.equals(FeedItemsFilter.KEPT_WORDS_REASON)) continue;
            of++;
            if (KeywordRules.anyMatches(rules, post.caption) || CreatorExceptions.excepted(post.author)) matched++;
        }
        return new Count(matched, of);
    }

    private static List<Post> recent() {
        synchronized (POSTS) {
            return new ArrayList<>(POSTS.values());
        }
    }

    /** The posts a rule hid, the latest first, each with the rule's name over its caption. */
    public static List<LocalWatchHistory.Entry> hidden() {
        List<LocalWatchHistory.Entry> rows = new ArrayList<>();
        synchronized (POSTS) {
            for (Map.Entry<String, Post> entry : POSTS.entrySet()) {
                Post post = entry.getValue();
                if (post.reason == null || !post.listed) continue;
                String who = Reflect.firstNonBlank(post.author.nickname, post.author.handle);
                String caption = LocalWatchHistory.shorten(post.caption);
                String why = L10n.t(FeedFilterFeedback.reasonLabel(post.reason));
                // The words that hid it aren't in the caption, so the row says them.
                if (SEARCH_REASON.equals(post.reason)) {
                    why += ": " + LocalWatchHistory.shorten(String.join(", ", post.searches));
                }
                rows.add(new LocalWatchHistory.Entry(entry.getKey(), who == null ? "" : who,
                        caption.isEmpty() ? why : why + "\n" + caption, post.at));
            }
        }
        Collections.reverse(rows);
        return rows;
    }

    /** Empties the list of hidden posts and hands back what was in it. */
    public static List<LocalWatchHistory.Entry> clearHidden() {
        List<LocalWatchHistory.Entry> rows = hidden();
        list(rows, false);
        return rows;
    }

    public static void restoreHidden(List<LocalWatchHistory.Entry> rows) {
        list(rows, true);
    }

    private static void list(List<LocalWatchHistory.Entry> rows, boolean listed) {
        synchronized (POSTS) {
            for (LocalWatchHistory.Entry row : rows) {
                Post post = POSTS.get(row.aid);
                if (post != null) post.listed = listed;
            }
        }
    }

    static void forgetForTests() {
        synchronized (POSTS) {
            POSTS.clear();
            lastList = new WeakReference<>(null);
            lastSize = 0;
        }
        failures.set(0);
    }
}
