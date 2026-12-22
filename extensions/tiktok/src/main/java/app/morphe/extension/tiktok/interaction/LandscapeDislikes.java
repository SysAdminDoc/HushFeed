/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.interaction;

import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.tiktok.settings.Settings;

/**
 * Videos marked Not interested in TikTok's full screen player (#732). TikTok takes one out of the
 * pager only. Its own list keeps it, the next page is the whole list again, and the video isn't in
 * the pager any more, so it went back in at the end as if it were new. They're remembered until
 * TikTok closes and nothing leaves the phone.
 */
public final class LandscapeDislikes {
    private static final String FAMILY = "full screen next videos";
    private static final int MOST = 500;

    private static final Set<String> HIDDEN = Collections.newSetFromMap(new LinkedHashMap<String, Boolean>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > MOST;
        }
    });

    /** The player is taking this video out of its pager. */
    public static void notInterested(Object post) {
        String aid = aid(post, "not interested");
        if (aid == null) return;
        synchronized (HIDDEN) {
            HIDDEN.add(aid);
        }
    }

    /**
     * Whether Not interested moves on to the next video. TikTok decides that by account, and
     * closes the player for the others. With Keep the next videos in full screen on it stays.
     */
    public static boolean staysOpen(boolean stock) {
        return stock || Settings.FULL_SCREEN_NEXT_VIDEOS.get();
    }

    /** The player is opening on this video, so the reader wants to see it after all. */
    public static void opened(Object post) {
        String aid = aid(post, "opened video");
        if (aid == null) return;
        synchronized (HIDDEN) {
            HIDDEN.remove(aid);
        }
    }

    private static String aid(Object post, String hook) {
        try {
            String aid = post instanceof Aweme clip ? clip.getAid() : null;
            return aid == null || aid.isEmpty() ? null : aid;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, hook, failure);
            return null;
        }
    }

    /**
     * The videos TikTok is about to add, less the ones marked Not interested. {@code recommended}
     * is false for a list the reader opened themselves, such as their saved videos, which stays
     * whole. TikTok gets its own list back unless something comes out.
     */
    public static List<?> without(List<?> videos, boolean recommended) {
        if (videos == null || !recommended) return videos;
        try {
            List<Object> kept = new ArrayList<>(videos.size());
            synchronized (HIDDEN) {
                if (HIDDEN.isEmpty()) return videos;
                for (Object video : videos) {
                    if (!(video instanceof Aweme clip) || !HIDDEN.contains(clip.getAid())) kept.add(video);
                }
            }
            return kept.size() == videos.size() ? videos : kept;
        } catch (RuntimeException | LinkageError failure) {
            HookStatus.threw(FAMILY, "next page", failure);
            return videos;
        }
    }

    private LandscapeDislikes() {}
}
