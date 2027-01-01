/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.preference.Preference;

import java.util.List;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.feedfilter.LinkedVideo;
import app.morphe.extension.tiktok.feedfilter.RecentPosts;
import app.morphe.extension.tiktok.seen.LocalWatchHistory;
import app.morphe.extension.tiktok.settings.L10n;

/**
 * The posts a feed filter hid since TikTok started, the latest first, each with the rule that hid
 * it. A tap opens the post over the list that once, and the rule stays as it is.
 */
@SuppressWarnings("deprecation")
public final class HiddenPostsPreference extends Preference {
    /** A stable key, so the settings search can find the row. */
    public static final String KEY = "action_hidden_posts";

    private static final VideoListDialog.Source HIDDEN = new VideoListDialog.Source() {
        @Override
        public String title(Context context) {
            return L10n.t(context, "Recently hidden posts");
        }

        @Override
        public String empty(Context context) {
            return L10n.t(context, "Posts your feed filters hide show up here");
        }

        @Override
        public void cleared(Context context) {
            Utils.showToastShort(L10n.t(context, "List cleared"));
        }

        @Override
        public void load(LocalWatchHistory.Listener listener) {
            listener.onRows(RecentPosts.hidden());
        }

        @Override
        public void clear(LocalWatchHistory.Listener listener) {
            listener.onRows(RecentPosts.clearHidden());
        }

        @Override
        public void restore(List<LocalWatchHistory.Entry> rows) {
            RecentPosts.restoreHidden(rows);
        }

        @Override
        public void open(Context context, LocalWatchHistory.Entry row) {
            LinkedVideo.letThrough(row.aid);
            LocalWatchHistoryPreference.open(context, row.aid);
        }
    };

    public HiddenPostsPreference(Context context) {
        super(context);
        setKey(KEY);
        setTitle(L10n.t(context, "Recently hidden posts"));
        setSummary(L10n.t(context, "See which rule hid a post, and open it once without changing the rule. "
                + "The list empties when TikTok closes and leaves out ads and LIVEs."));
        setOnPreferenceClickListener(preference -> {
            VideoListDialog.show(context, KEY, HIDDEN, false);
            return true;
        });
    }
}
