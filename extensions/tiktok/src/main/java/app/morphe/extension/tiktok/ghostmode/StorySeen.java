/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.ghostmode;

import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Lets one story's view report through while Ghost mode hides story views (#875).
 *
 * <p>The report is TikTok's own reportStoryViewed for that story, which puts you on its viewer
 * list. Ghost mode asks {@link GhostMode#shouldBlockStoryView(String, String)} inside that call, on
 * this thread, so only the story named here passes and only while it's being sent. Its play report
 * and every other story's reports stay held back.
 */
public final class StorySeen {
    /** The story being sent on this thread. */
    private static final ThreadLocal<String> SENDING = new ThreadLocal<>();
    /** The stories already sent since TikTok started, so one isn't offered twice. */
    private static final Set<String> SENT = Collections.synchronizedSet(new HashSet<>());

    private StorySeen() {}

    /** Whether Ghost mode keeps this story's view from someone else, so you could still tell them. */
    public static boolean offered(Object post) {
        if (!(post instanceof Aweme)) return false;
        Aweme story = (Aweme) post;
        String id = story.getAid();
        if (id == null || id.isEmpty() || SENT.contains(id) || !GhostMode.hidesStoryView(story)) return false;
        String author = author(story);
        return author != null && !author.equals(SignedInUser.id());
    }

    /** Sends the story's view report. False when it isn't one to send or this build can't. */
    public static boolean send(Aweme story) {
        if (!offered(story)) return false;
        String id = story.getAid();
        SENDING.set(id);
        try {
            if (!report(id, author(story))) return false;
        } finally {
            SENDING.remove();
        }
        SENT.add(id);
        return true;
    }

    static boolean sending(String storyAid) {
        return storyAid != null && storyAid.equals(SENDING.get());
    }

    private static String author(Aweme story) {
        return Reflect.firstNonBlank(
                Reflect.string(Reflect.property(story, "getAuthor", "author"), "getUid", "uid"),
                Reflect.string(story, "getAuthorUid", "authorUid"));
    }

    interface Reporter { void report(String storyAid, String authorId); }
    static volatile Reporter reporterForTests;

    /** The patch writes TikTok's own call in front of this, which is for the tests. */
    static boolean report(String storyAid, String authorId) {
        Reporter stand = reporterForTests;
        if (stand == null) return false;
        stand.report(storyAid, authorId);
        return true;
    }

    static void forgetForTests() {
        SENT.clear();
        reporterForTests = null;
    }
}
